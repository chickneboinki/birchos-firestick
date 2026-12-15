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
        if (movie) { require(!id.contains(':')) { "Invalid movie" }; return "https://framextv.cc/embed/$id?autoplay=1" }
        val parts = id.split(':')
        val season = parts.getOrNull(1) ?: "1"
        val episode = parts.getOrNull(2) ?: "1"
        return "https://framextv.cc/embed/tv/${parts[0]}/$season/$episode?autoplay=1"
    }
    fun hls(value: String): String {
        val uri = URI(value)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null) { "Only secure public streams can play" }
        return value
    }
}
