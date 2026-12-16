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
    val subtitles: List<VodSubtitle> = emptyList()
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

    fun resolve(id: String, movie: Boolean): List<NativeVodStream> {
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
                        found.add(
                            NativeVodStream(
                                url = url,
                                mimeType = if (kind == "mp4") "video/mp4" else "application/x-mpegURL",
                                label = listOf(provider, quality).filter { it.isNotBlank() }.joinToString(" · "),
                                quality = quality,
                                subtitles = subs
                            )
                        )
                        if (found.size >= 3) break
                    }
                }
                found
            }
        }
        // Start playing as soon as one provider answers, then give the others a short grace period
        val done = java.util.concurrent.ExecutorCompletionService<MutableList<NativeVodStream>>(pool)
        val futures = tasks.map { done.submit(it) }
        val streams = mutableListOf<NativeVodStream>()
        var deadline = System.currentTimeMillis() + 12_000
        var left = futures.size
        while (left > 0) {
            val wait = deadline - System.currentTimeMillis()
            if (wait <= 0) break
            val future = done.poll(wait, TimeUnit.MILLISECONDS) ?: break
            left--
            val batch = runCatching { future.get() }.getOrNull().orEmpty()
            if (batch.isNotEmpty() && streams.isEmpty()) deadline = minOf(deadline, System.currentTimeMillis() + 1_200)
            streams.addAll(batch)
        }
        futures.forEach { it.cancel(true) }
        return streams.distinctBy { it.url }
    }
}
