package app.birchos.tv

import java.net.URI

object EndpointPolicy {
    fun origin(value: String): String {
        val uri = URI(value.trim())
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null && (uri.path.isNullOrEmpty() || uri.path == "/")) { "Enter only your published HTTPS website address" }
        return uri.toASCIIString().trimEnd('/')
    }
    fun hls(value: String): String {
        val uri = URI(value)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null) { "Only secure public streams can play" }
        return value
    }
}
