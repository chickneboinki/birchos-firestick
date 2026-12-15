package app.birchos.tv

import java.net.URI

object EndpointPolicy {
    fun origin(value: String): String {
        val uri = URI(value.trim())
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null && (uri.path.isNullOrEmpty() || uri.path == "/")) { "Enter only your published HTTPS website address" }
        return uri.toASCIIString().trimEnd('/')
    }
    fun embed(id: String, movie: Boolean): String {
        require(Regex("[1-9][0-9]{0,9}(:[1-9][0-9]{0,3}:[1-9][0-9]{0,3})?").matches(id)) { "Invalid title or episode" }
        if (movie) { require(!id.contains(':')) { "Invalid movie" }; return "https://player.autoembed.cc/embed/movie/$id?autoplay=1" }
        val parts = id.split(':')
        val season = parts.getOrNull(1) ?: "1"
        val episode = parts.getOrNull(2) ?: "1"
        return "https://player.autoembed.cc/embed/tv/${parts[0]}/$season/$episode?autoplay=1"
    }
    fun streamPath(id: String, movie: Boolean, provider: String): String {
        embed(id, movie)
        val parts = id.split(':')
        val base = "/api/stream?id=${parts[0]}&type=${if (movie) "movie" else "tv"}&provider=${java.net.URLEncoder.encode(provider, "UTF-8")}" 
        return if (movie) base else "$base&season=${parts.getOrNull(1) ?: "1"}&episode=${parts.getOrNull(2) ?: "1"}"
    }
    fun allowedEmbedNavigation(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return uri.scheme == "https" && uri.rawUserInfo == null &&
            uri.host in listOf("player.autoembed.cc", "vidlink.pro")
    }
    fun hls(value: String): String {
        val uri = URI(value)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null) { "Only secure public streams can play" }
        return value
    }
}
