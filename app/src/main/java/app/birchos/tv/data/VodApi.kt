package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class NativeVodStream(val url: String, val mimeType: String, val label: String = "")

/** Parallel provider resolve — first working sources win. */
object VodApi {
    private val pool = Executors.newFixedThreadPool(4)

    private val providers = listOf(
        "Super Barbarian XVI",
        "Royal Champion I",
        "FLIXHQ",
        "FLIXER",
        "BRAVO",
        "VIDCLOUD"
    )

    fun resolve(id: String, movie: Boolean): List<NativeVodStream> {
        val tasks = providers.map { provider ->
            Callable {
                val found = mutableListOf<NativeVodStream>()
                runCatching {
                    val json = Http.getJson("https://api.framextv.tech", EndpointPolicy.streamPath(id, movie, provider))
                    if (!json.optBoolean("success", true)) return@runCatching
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
                                label = listOf(provider, quality).filter { it.isNotBlank() }.joinToString(" · ")
                            )
                        )
                        if (found.size >= 3) break
                    }
                }
                found
            }
        }
        val futures = tasks.map { pool.submit(it) }
        val streams = mutableListOf<NativeVodStream>()
        for (future in futures) {
            runCatching {
                val batch = future.get(10, TimeUnit.SECONDS)
                streams.addAll(batch)
            }
            if (streams.size >= 6) break
        }
        for (future in futures) {
            if (!future.isDone) future.cancel(true)
            else runCatching { streams.addAll(future.get()) }
        }
        return streams.distinctBy { it.url }
    }
}
