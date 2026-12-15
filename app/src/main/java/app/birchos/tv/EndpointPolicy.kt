package app.birchos.tv

import java.net.URI
import java.net.URLEncoder

object EndpointPolicy {
    fun origin(value: String): String {
        val uri = URI(value.trim())
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null && (uri.path.isNullOrEmpty() || uri.path == "/")) { "Enter only your published HTTPS website address" }
        return uri.toASCIIString().trimEnd('/')
    }

    /** All embed URLs to try when native HLS is empty. */
    fun embeds(id: String, movie: Boolean): List<Pair<String, String>> {
        require(Regex("[1-9][0-9]{0,9}(:[1-9][0-9]{0,3}:[1-9][0-9]{0,3})?").matches(id)) { "Invalid title or episode" }
        val list = mutableListOf<Pair<String, String>>()
        if (movie) {
            require(!id.contains(':')) { "Invalid movie" }
            list += "AutoEmbed" to "https://player.autoembed.cc/embed/movie/$id?autoplay=1"
            list += "VidLink" to "https://vidlink.pro/movie/$id"
            list += "VidSrc" to "https://vidsrc.xyz/embed/movie/$id"
            list += "VidSrc.to" to "https://vidsrc.to/embed/movie/$id"
            list += "MultiEmbed" to "https://multiembed.mov/?video_id=$id&tmdb=1"
        } else {
            val parts = id.split(':')
            val show = parts[0]
            val season = parts.getOrNull(1) ?: "1"
            val episode = parts.getOrNull(2) ?: "1"
            list += "AutoEmbed" to "https://player.autoembed.cc/embed/tv/$show/$season/$episode?autoplay=1"
            list += "VidLink" to "https://vidlink.pro/tv/$show/$season/$episode"
            list += "VidSrc" to "https://vidsrc.xyz/embed/tv?tmdb=$show&season=$season&episode=$episode"
            list += "VidSrc.to" to "https://vidsrc.to/embed/tv/$show/$season/$episode"
            list += "MultiEmbed" to "https://multiembed.mov/?video_id=$show&tmdb=1&s=$season&e=$episode"
        }
        return list
    }

    fun embed(id: String, movie: Boolean): String = embeds(id, movie).first().second

    fun streamPath(id: String, movie: Boolean, provider: String): String {
        embed(id, movie)
        val parts = id.split(':')
        val base = "/api/stream?id=${parts[0]}&type=${if (movie) "movie" else "tv"}&provider=${URLEncoder.encode(provider, "UTF-8")}"
        return if (movie) base else "$base&season=${parts.getOrNull(1) ?: "1"}&episode=${parts.getOrNull(2) ?: "1"}"
    }

    fun allowedEmbedNavigation(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        val host = uri.host ?: return false
        return uri.scheme == "https" && uri.rawUserInfo == null && (
            host == "player.autoembed.cc" ||
                host == "vidlink.pro" ||
                host.endsWith("vidsrc.xyz") ||
                host.endsWith("vidsrc.to") ||
                host.endsWith("vidsrc.me") ||
                host.endsWith("vidsrc.pro") ||
                host == "multiembed.mov" ||
                host.endsWith("2embed.cc") ||
                host.endsWith("2embed.org") ||
                host.endsWith("embed.su")
            )
    }

    fun hls(value: String): String {
        val uri = URI(value)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null) { "Only secure public streams can play" }
        return value
    }
}
