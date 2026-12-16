package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class VodSubtitle(val url: String, val label: String, val lang: String)

data class NativeVodStream(
    val url: String,
    val mimeType: String,
    val label: String = "",
    val quality: String = "",
    val audioLang: String = "",
    val subtitles: List<VodSubtitle> = emptyList(),
    val audioLanguages: List<String> = emptyList()
)

/** Parallel provider resolve — all available framextv movie_tv providers. */
object VodApi {
    private val pool = Executors.newFixedThreadPool(6)

    // Names must match framextv /api/providers "name" field
    private val providers = listOf(
        "Super Barbarian XVI",
        "Royal Champion I",
        "Bowler XVIII",
        "Giant XI",
        "Musketeer I",
        "Electro Dragon I",
        "Executioner I",
        "Skeleton King I",
        "Goblin I",
        "Root Rider I",
        "Big Daddy I",
        "Ice Wizard I",
        "Archer Queen I"
    )

    fun resolve(id: String, movie: Boolean, onUpdate: ((List<NativeVodStream>, Boolean) -> Unit)? = null): List<NativeVodStream> {
        val tasks = providers.map { provider ->
            Callable {
                val found = mutableListOf<NativeVodStream>()
                runCatching {
                    val json = Http.getJson("https://api.framextv.tech", EndpointPolicy.streamPath(id, movie, provider))
                    if (!json.optBoolean("success", true)) return@runCatching
                    val subs = mutableListOf<VodSubtitle>()
                    val subArr = json.optJSONArray("subtitles")
                    if (subArr != null) {
                        for (i in 0 until minOf(subArr.length(), 40)) {
                            val s = subArr.optJSONObject(i) ?: continue
                            val u = s.optString("url")
                            if (u.isBlank()) continue
                            if (runCatching { EndpointPolicy.hls(u) }.isFailure) continue
                            subs += VodSubtitle(
                                url = u,
                                label = s.optString("label").ifBlank { s.optString("language") }.ifBlank { s.optString("lang") },
                                lang = s.optString("lang").ifBlank { s.optString("language") }
                            )
                        }
                    }
                    val sources = json.optJSONArray("sources") ?: return@runCatching
                    for (index in 0 until minOf(sources.length(), 16)) {
                        val row = sources.optJSONObject(index) ?: continue
                        val url = row.optString("url")
                        if (url.isBlank()) continue
                        val kind = row.optString("type").lowercase()
                        if (kind != "hls" && kind != "mp4" && kind != "m3u8") continue
                        if (runCatching { EndpointPolicy.hls(url) }.isFailure) continue
                        val quality = row.optString("quality").ifBlank { row.optString("label") }
                            .ifBlank { row.optString("server") }
                        val audioLang = row.optString("language").ifBlank { row.optString("lang") }
                            .ifBlank { row.optString("audio") }.ifBlank { row.optString("audioLang") }
                            .ifBlank {
                                val blob = "$quality ${row.optString("label")} ${row.optString("server")}"
                                when {
                                    Regex("\\b(hindi|hin|hind)\\b", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> "hi"
                                    Regex("\\b(english|eng)\\b", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> "en"
                                    Regex("\\b(spanish|esp|spa|es)\\b", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> "es"
                                    Regex("\\b(japanese|jpn|jp)\\b", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> "ja"
                                    Regex("\\b(tamil|tam)\\b", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> "ta"
                                    Regex("\\b(telugu|tel)\\b", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> "te"
                                    else -> ""
                                }
                            }.lowercase()
                        val langTag = when (audioLang) {
                            "hi", "hin", "hindi" -> "hi"
                            "en", "eng", "english" -> "en"
                            "es", "spa", "spanish" -> "es"
                            "ja", "jpn", "jp", "japanese" -> "ja"
                            "ta", "tam", "tamil" -> "ta"
                            "te", "tel", "telugu" -> "te"
                            else -> audioLang.take(8)
                        }
                        val displayLang = when (langTag) {
                            "hi" -> "Hindi"
                            "en" -> "English"
                            "es" -> "Spanish"
                            "ja" -> "Japanese"
                            "ta" -> "Tamil"
                            "te" -> "Telugu"
                            "" -> ""
                            else -> langTag
                        }
                        val baseLabel = listOf(provider, quality).filter { it.isNotBlank() }.joinToString(" · ")
                        val fullLabel = if (displayLang.isNotBlank() && !baseLabel.contains(displayLang, true))
                            "$baseLabel · $displayLang" else baseLabel
                        found.add(
                            NativeVodStream(
                                url = url,
                                mimeType = if (kind == "mp4") "video/mp4" else "application/x-mpegURL",
                                label = fullLabel,
                                quality = quality,
                                audioLang = langTag,
                                subtitles = subs,
                                audioLanguages = AudioLanguages.advertised(row.optString("language"), row.optString("lang"), row.optString("audio"), row.optString("audioLang"), row.optString("languages"), row.optString("audioLanguages"), row.optString("label"), row.optString("server"))
                            )
                        )
                    }
                }
                found
            }
        }
        return collect(tasks.map { task -> Callable<List<NativeVodStream>> { task.call() } }, onUpdate)
    }

    internal fun collect(tasks: List<Callable<List<NativeVodStream>>>, onUpdate: ((List<NativeVodStream>, Boolean) -> Unit)? = null): List<NativeVodStream> {
        val done = java.util.concurrent.ExecutorCompletionService<List<NativeVodStream>>(pool)
        val futures = tasks.map { done.submit(it) }.toMutableList()
        val streams = linkedMapOf<String, NativeVodStream>()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        var left = futures.size
        try {
            while (left > 0) {
                val wait = deadline - System.nanoTime()
                if (wait <= 0) break
                val future = done.poll(wait, TimeUnit.NANOSECONDS) ?: break
                left--
                val batch = runCatching { future.get() }.getOrNull().orEmpty()
                val fresh = batch.filter { !streams.containsKey(it.url) }
                batch.forEach { stream ->
                    val previous = streams[stream.url]
                    streams[stream.url] = if (previous == null) stream else stream.copy(
                        audioLanguages = (previous.audioLanguages + stream.audioLanguages).distinct(),
                        subtitles = (previous.subtitles + stream.subtitles).distinctBy { it.url }
                    )
                }
                if (batch.isNotEmpty()) onUpdate?.invoke(streams.values.toList(), false)
                fresh.filter { it.mimeType != "video/mp4" }.forEach { stream ->
                    futures += done.submit(Callable<List<NativeVodStream>> {
                        val languages = runCatching { playlistAudioLanguages(stream.url) }.getOrDefault(emptyList())
                        listOf(stream.copy(audioLanguages = (stream.audioLanguages + languages).distinct()))
                    })
                    left++
                }
            }
        } finally { futures.forEach { it.cancel(true) } }
        val result = streams.values.toList()
        onUpdate?.invoke(result, true)
        return result
    }

    private fun playlistAudioLanguages(url: String): List<String> {
        val connection = java.net.URL(EndpointPolicy.hls(url)).openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 2_000
        connection.readTimeout = 2_000
        connection.setRequestProperty("Range", "bytes=0-131071")
        try {
            if (connection.responseCode !in 200..299) return emptyList()
            return connection.inputStream.use { input ->
                val bytes = ByteArray(131072)
                var size = 0
                while (size < bytes.size) {
                    val count = input.read(bytes, size, bytes.size - size)
                    if (count < 0) break
                    size += count
                }
                AudioLanguages.playlistLanguages(String(bytes, 0, size, Charsets.UTF_8))
            }
        } finally { connection.disconnect() }
    }
}
