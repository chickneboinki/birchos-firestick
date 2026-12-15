package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy

data class Channel(val id: String, val name: String, val category: String, val availability: String)
data class ChannelCatalog(val channels: List<Channel>, val next: Int?, val categories: List<String>)
data class Program(val start: Long, val end: Long, val title: String)
data class LiveStream(val name: String, val url: String, val headers: Map<String, String>)

class TvApi(private val origin: String) {
    fun catalog(query: String, category: String, offset: Int): ChannelCatalog {
        val json = Http.getJson(origin, "/api/public/tv/channels?q=${Http.encode(query)}&category=${Http.encode(category)}&offset=$offset&limit=60")
        val items = json.getJSONArray("channels")
        val channels = (0 until items.length()).map { index ->
            val item = items.getJSONObject(index)
            Channel(item.getString("id"), item.getString("name"), item.getString("category"), item.getString("availability"))
        }
        val categories = json.getJSONArray("categories")
        return ChannelCatalog(channels, if (json.isNull("nextOffset")) null else json.getInt("nextOffset"), (0 until categories.length()).map { categories.getString(it) })
    }

    fun stream(id: String): LiveStream {
        val json = Http.getJson(origin, "/api/public/tv/stream?id=${Http.encode(id)}")
        check(json.getString("type") == "hls") { "Unsupported stream format" }
        val rawHeaders = json.getJSONObject("headers")
        return LiveStream(json.getString("name"), EndpointPolicy.hls(json.getString("url")), rawHeaders.keys().asSequence().associateWith { rawHeaders.getString(it) })
    }

    fun schedule(id: String): String {
        val json = Http.getJson(origin, "/api/public/tv/epg?ids=${Http.encode(id)}")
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

    fun programs(id: String): List<Program> {
        val json = Http.getJson(origin, "/api/public/tv/epg?ids=${Http.encode(id)}")
        val schedules = json.optJSONArray("schedules") ?: return emptyList()
        if (schedules.length() == 0) return emptyList()
        val arr = schedules.getJSONObject(0).optJSONArray("programs") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val start = o.optLong("start")
            val end = o.optLong("end")
            if (end <= start) null else Program(start, end, o.optString("title").ifBlank { "Live programming" })
        }.sortedBy { it.start }
    }
}
