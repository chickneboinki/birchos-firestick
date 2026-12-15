package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class NativeVodStream(val url: String, val mimeType: String, val label: String = "")

/** Custom Player 1 direct sources — parallel provider resolve for faster first frame. */
object VodApi {
    private val pool = Executors.newFixedThreadPool(2)

    fun resolve(id: String, movie: Boolean): List<NativeVodStream> {
        val providers = listOf("Super Barbarian XVI", "Royal Champion I")
        val tasks = providers.map { provider ->
            Callable {
                val found = mutableListOf<NativeVodStream>()
                runCatching {
                    val json = Http.getJson("https://api.framextv.tech", EndpointPolicy.streamPath(id, movie, provider))
                    if (!json.optBoolean("success", true)) return@runCatching
                    val sources = json.optJSONArray("sources") ?: return@runCatching
                    for (index in 0 until minOf(sources.length(), 12)) {
                        val row = sources.optJSONObject(index) ?: continue
                        val url = row.optString("url")
                        val kind = row.optString("type")
                        if (kind != "hls" && kind != "mp4") continue
                        if (runCatching { EndpointPolicy.hls(url) }.isFailure) continue
                        val quality = row.optString("quality").ifBlank { row.optString("label") }
                        found.add(
                            NativeVodStream(
                                url = url,
                                mimeType = if (kind == "mp4") "video/mp4" else "application/x-mpegURL",
                                label = listOf(provider, quality).filter { it.isNotBlank() }.joinToString(" · ")
                            )
                        )
                        if (found.size >= 4) break
                    }
                }
                found
            }
        }
        val futures = tasks.map { pool.submit(it) }
        val streams = mutableListOf<NativeVodStream>()
        // Prefer first provider that returns anything within a short window, then merge the rest
        for (future in futures) {
            runCatching {
                val batch = future.get(8, TimeUnit.SECONDS)
                streams.addAll(batch)
            }
            if (streams.size >= 4) break
        }
        // Drain remaining quickly without blocking forever
        for (future in futures) {
            if (!future.isDone) future.cancel(true)
            else runCatching { streams.addAll(future.get()) }
        }
        return streams.distinctBy { it.url }
    }
}
