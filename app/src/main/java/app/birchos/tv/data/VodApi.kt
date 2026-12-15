package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy

data class VodStream(val url: String, val mimeType: String)

/** Custom Player 1 direct sources, without requiring an iframe or a relay account. */
object VodApi {
    fun resolve(id: String, movie: Boolean): VodStream? {
        for (provider in listOf("Super Barbarian XVI", "Royal Champion I")) {
            val stream = runCatching {
                val json = Http.getJson("https://api.framextv.tech", EndpointPolicy.streamPath(id, movie, provider))
                if (!json.optBoolean("success", true)) return@runCatching null
                val sources = json.optJSONArray("sources") ?: return@runCatching null
                for (index in 0 until minOf(sources.length(), 30)) {
                    val row = sources.optJSONObject(index) ?: continue
                    val url = row.optString("url")
                    val kind = row.optString("type")
                    if (kind != "hls" && kind != "mp4") continue
                    if (runCatching { EndpointPolicy.hls(url) }.isFailure) continue
                    return@runCatching VodStream(url, if (kind == "mp4") "video/mp4" else "application/x-mpegURL")
                }
                null
            }.getOrNull()
            if (stream != null) return stream
        }
        return null
    }
}
