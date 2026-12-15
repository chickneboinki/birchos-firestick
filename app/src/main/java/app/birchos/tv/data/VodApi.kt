package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy

data class NativeVodStream(val url: String, val mimeType: String)

/** Custom Player 1 direct sources, without requiring an iframe or a relay account. */
object VodApi {
    fun resolve(id: String, movie: Boolean): List<NativeVodStream> {
        val streams = mutableListOf<NativeVodStream>()
        for (provider in listOf("Super Barbarian XVI", "Royal Champion I")) {
            runCatching {
                val json = Http.getJson("https://api.framextv.tech", EndpointPolicy.streamPath(id, movie, provider))
                if (!json.optBoolean("success", true)) return@runCatching
                val sources = json.optJSONArray("sources") ?: return@runCatching
                for (index in 0 until minOf(sources.length(), 30)) {
                    val row = sources.optJSONObject(index) ?: continue
                    val url = row.optString("url")
                    val kind = row.optString("type")
                    if (kind != "hls" && kind != "mp4") continue
                    if (runCatching { EndpointPolicy.hls(url) }.isFailure) continue
                    streams.add(NativeVodStream(url, if (kind == "mp4") "video/mp4" else "application/x-mpegURL"))
                    if (streams.size >= 8) break
                }
            }.getOrNull()
        }
        return streams.distinctBy { it.url }
    }
}
