package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy

/**
 * Public, unauthenticated MegaPlay anime endpoint deployed on the BirchOS backend.
 * GET /api/public/anime/stream?tmdbId=&season=&episode=  (or aniId / malId + episode)
 * Returns { sub: { url, subtitles[] }, dub: { url, subtitles[] } } where url is a direct HLS stream.
 */
object AnimeStreamApi {
    private const val ORIGIN = "https://birchostvv22.lovable.app"

    /** Returns streams ordered with the preferred audio ("sub" or "dub") first; empty on 404 / no stream. */
    fun resolve(id: String, preferAudio: String): List<NativeVodStream> {
        val parts = id.split(':')
        val tmdb = parts[0].toIntOrNull() ?: return emptyList()
        val season = parts.getOrNull(1)?.toIntOrNull() ?: 1
        val episode = parts.getOrNull(2)?.toIntOrNull() ?: 1
        val json = Http.getJson(ORIGIN, "/api/public/anime/stream?tmdbId=$tmdb&season=$season&episode=$episode")
        val out = mutableListOf<NativeVodStream>()
        listOf("sub", "dub").forEach { kind ->
            val node = json.optJSONObject(kind) ?: return@forEach
            val url = node.optString("url")
            if (url.isBlank() || runCatching { EndpointPolicy.hls(url) }.isFailure) return@forEach
            val subs = mutableListOf<VodSubtitle>()
            val arr = node.optJSONArray("subtitles")
            if (arr != null) {
                for (i in 0 until minOf(arr.length(), 40)) {
                    val s = arr.optJSONObject(i) ?: continue
                    val u = s.optString("url")
                    if (u.isBlank() || runCatching { EndpointPolicy.hls(u) }.isFailure) continue
                    val lang = s.optString("lang").ifBlank { s.optString("language") }
                    subs += VodSubtitle(u, s.optString("label").ifBlank { lang }.ifBlank { "Subtitle" }, lang)
                }
            }
            out += NativeVodStream(
                url = url,
                mimeType = "application/x-mpegURL",
                label = "MegaPlay · " + if (kind == "dub") "English Dub" else "Japanese Sub",
                quality = kind,
                subtitles = subs
            )
        }
        return out.sortedByDescending { it.quality == preferAudio }
    }
}
