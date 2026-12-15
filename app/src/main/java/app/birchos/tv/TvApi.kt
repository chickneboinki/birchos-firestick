package app.birchos.tv

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Channel(val id: String, val name: String, val category: String, val availability: String)
data class Catalog(val channels: List<Channel>, val next: Int?, val categories: List<String>)
data class Stream(val name: String, val url: String, val headers: Map<String, String>)

data class NowNext(val now: String, val next: String, val progress: Int)

class TvApi(private val origin: String) {
    fun guide(ids: List<String>): Map<String, NowNext> {
        if (ids.isEmpty()) return emptyMap()
        val json = read("/api/public/tv/epg?ids=${encode(ids.take(60).joinToString(","))}")
        val schedules = json.getJSONArray("schedules")
        val now = System.currentTimeMillis()
        val result = mutableMapOf<String, NowNext>()
        val fmt = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US)
        for (i in 0 until schedules.length()) {
            val s = schedules.getJSONObject(i)
            val programs = s.getJSONArray("programs")
            val list = (0 until programs.length()).map { programs.getJSONObject(it) }.filter { it.getLong("end") > now }
            val current = list.firstOrNull { it.getLong("start") <= now }
            val upcoming = list.firstOrNull { it.getLong("start") > now }
            if (current == null && upcoming == null) continue
            val progress = current?.let { ((now - it.getLong("start")) * 100 / (it.getLong("end") - it.getLong("start")).coerceAtLeast(1)).toInt() } ?: 0
            result[s.getString("channelId")] = NowNext(current?.getString("title") ?: "", upcoming?.let { "Next ${fmt.format(java.util.Date(it.getLong("start")))} · ${it.getString("title")}" } ?: "", progress)
        }
        return result
    }
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun read(path: String): JSONObject {
        val connection = URL(origin + path).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        try {
            check(connection.responseCode == 200) { "TV service unavailable (${connection.responseCode}); check the published website address" }
            val bytes = connection.inputStream.use { it.readBytesBounded(2_000_000) }
            return JSONObject(String(bytes, Charsets.UTF_8))
        } finally { connection.disconnect() }
    }
    fun catalog(query: String, category: String, offset: Int): Catalog {
        val json = read("/api/public/tv/channels?q=${encode(query)}&category=${encode(category)}&offset=$offset&limit=60")
        val items = json.getJSONArray("channels")
        val channels = (0 until items.length()).map { index ->
            val item = items.getJSONObject(index)
            Channel(item.getString("id"), item.getString("name"), item.getString("category"), item.getString("availability"))
        }
        val categories = json.getJSONArray("categories")
        return Catalog(channels, if (json.isNull("nextOffset")) null else json.getInt("nextOffset"), (0 until categories.length()).map { categories.getString(it) })
    }
    fun stream(id: String): Stream {
        val json = read("/api/public/tv/stream?id=${encode(id)}")
        check(json.getString("type") == "hls") { "Unsupported stream format" }
        val rawHeaders = json.getJSONObject("headers")
        return Stream(json.getString("name"), EndpointPolicy.hls(json.getString("url")), rawHeaders.keys().asSequence().associateWith { rawHeaders.getString(it) })
    }
    fun schedule(id: String): String {
        val json = read("/api/public/tv/epg?ids=${encode(id)}")
        val schedules = json.getJSONArray("schedules")
        if (schedules.length() == 0) return "Schedule unavailable"
        val programs = schedules.getJSONObject(0).getJSONArray("programs")
        val now = System.currentTimeMillis()
        val upcoming = (0 until programs.length()).map { programs.getJSONObject(it) }.filter { it.getLong("end") > now }.take(2)
        if (upcoming.isEmpty()) return "Schedule unavailable"
        return upcoming.joinToString("\n") { program ->
            val start = program.getLong("start")
            val time = if (start <= now) "Now" else java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date(start))
            "$time: ${program.getString("title")}"
        }
    }
}

private fun java.io.InputStream.readBytesBounded(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        check(out.size() + count <= max) { "TV service response too large" }
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
