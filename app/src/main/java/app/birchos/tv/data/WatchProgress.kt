package app.birchos.tv.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ProgressEntry(
    val id: String,
    val type: ContentType,
    val title: String,
    val poster: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
) {
    val progress: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/** Last 20 titles the remote left mid-stream. Home row reads this. */
object WatchProgress {
    private const val PREFS = "birch_progress"
    private const val KEY = "entries"

    fun load(ctx: Context): List<ProgressEntry> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val type = runCatching { ContentType.valueOf(o.getString("type")) }.getOrNull() ?: return@mapNotNull null
                ProgressEntry(
                    id = o.getString("id"),
                    type = type,
                    title = o.getString("title"),
                    poster = o.optString("poster").ifBlank { null },
                    positionMs = o.optLong("positionMs"),
                    durationMs = o.optLong("durationMs"),
                    updatedAt = o.optLong("updatedAt")
                )
            }.sortedByDescending { it.updatedAt }.take(20)
        }.getOrDefault(emptyList())
    }

    fun save(ctx: Context, entry: ProgressEntry) {
        val current = load(ctx).filterNot { it.id == entry.id && it.type == entry.type }.toMutableList()
        current.add(0, entry)
        val arr = JSONArray()
        current.take(20).forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("type", e.type.name)
                put("title", e.title)
                put("poster", e.poster ?: "")
                put("positionMs", e.positionMs)
                put("durationMs", e.durationMs)
                put("updatedAt", e.updatedAt)
            })
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun clear(ctx: Context, id: String, type: ContentType) {
        val filtered = load(ctx).filterNot { it.id == id && it.type == type }
        val arr = JSONArray()
        filtered.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("type", e.type.name)
                put("title", e.title)
                put("poster", e.poster ?: "")
                put("positionMs", e.positionMs)
                put("durationMs", e.durationMs)
                put("updatedAt", e.updatedAt)
            })
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
