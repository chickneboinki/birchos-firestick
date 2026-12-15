package app.birchos.tv.data

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Http {
    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun getJson(origin: String, path: String): JSONObject {
        val connection = URL(origin + path).openConnection() as HttpURLConnection
        connection.connectTimeout = 12_000
        connection.readTimeout = 18_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "BirchOS-TV/0.4")
        try {
            val code = connection.responseCode
            check(code in 200..299) { "Service unavailable ($code)" }
            val bytes = connection.inputStream.use { it.readBytesBounded(2_000_000) }
            return JSONObject(String(bytes, Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }

    fun getBitmap(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = true
        try {
            check(connection.responseCode == 200) { "Image unavailable (${connection.responseCode})" }
            return connection.inputStream.use { it.readBytesBounded(8_000_000) }
        } finally {
            connection.disconnect()
        }
    }
}

private fun InputStream.readBytesBounded(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        check(out.size() + count <= max) { "Response too large" }
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
