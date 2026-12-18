package app.birchos.tv.data

import app.birchos.tv.EndpointPolicy
import org.json.JSONArray
import org.json.JSONObject

enum class ContentType { MOVIE, SERIES, ANIME, ANIME_MOVIE;
    val isMovie: Boolean get() = this == MOVIE || this == ANIME_MOVIE
    val isAnime: Boolean get() = this == ANIME || this == ANIME_MOVIE
    fun wire() = name.lowercase()
}

data class CatalogItem(
    val id: String,
    val title: String,
    val type: ContentType,
    val poster: String?,
    val backdrop: String?,
    val rating: Double,
    val overview: String
)

data class CatalogRow(val title: String, val items: List<CatalogItem>)
data class CatalogPage(val hero: CatalogItem?, val rows: List<CatalogRow>)

data class Episode(val id: String, val number: Int, val title: String, val overview: String, val still: String? = null)
data class Season(val number: Int, val episodes: List<Episode>)
data class DetailInfo(
    val id: String,
    val title: String,
    val type: ContentType,
    val overview: String,
    val backdrop: String?,
    val poster: String?,
    val rating: Double,
    val year: String = "",
    val runtime: String = "",
    val genres: List<String> = emptyList(),
    val status: String = "",
    val seasons: List<Season>
)

data class VodStream(val url: String, val headers: Map<String, String>)

/**
 * section is one of: home, movies, tv, anime — matches the top-bar tabs.
 * Public read-only catalog and detail requests share /api/public/catalog.
 * Movies and TV use embed playback; they are never passed to ExoPlayer as HLS.
 */
class CatalogApi(private val origin: String) {
    fun section(section: String, query: String, offset: Int): CatalogPage {
        val json = Http.getJson(origin, "/api/public/catalog?section=${Http.encode(section)}&q=${Http.encode(query)}&offset=$offset&limit=20")
        val hero = json.optJSONObject("hero")?.let { runCatching { parseItem(it, section) }.getOrNull() }
        val rowsArray = json.getJSONArray("rows")
        val rows = (0 until rowsArray.length()).map { index ->
            val row = rowsArray.getJSONObject(index)
            val items = row.getJSONArray("items")
            CatalogRow(row.getString("title"), (0 until items.length()).mapNotNull { runCatching { parseItem(items.getJSONObject(it), section) }.getOrNull() })
        }
        return CatalogPage(hero, rows)
    }

    fun detail(id: String, type: ContentType, season: Int? = null): DetailInfo {
        val json = Http.getJson(origin, "/api/public/catalog?id=${Http.encode(id)}&type=${if (type.isMovie) "movie" else "tv"}${season?.let { "&season=$it" } ?: ""}")
        val seasonsArray = json.optJSONArray("seasons") ?: JSONArray()
        val seasons = (0 until seasonsArray.length()).map { index ->
            val season = seasonsArray.getJSONObject(index)
            val episodesArray = season.getJSONArray("episodes")
            Season(season.getInt("number"), (0 until episodesArray.length()).map { episode ->
                val item = episodesArray.getJSONObject(episode)
                Episode(item.getString("id"), item.getInt("number"), item.getString("title"), item.optString("overview", ""), item.optString("still").ifBlank { null })
            })
        }
        val genresArr = json.optJSONArray("genres")
        val genres = if (genresArr != null) {
            (0 until genresArr.length()).mapNotNull { i ->
                when (val g = genresArr.opt(i)) {
                    is String -> g.takeIf { it.isNotBlank() }
                    is JSONObject -> g.optString("name").ifBlank { null }
                    else -> null
                }
            }
        } else emptyList()
        val year = json.optString("year").ifBlank {
            json.optString("release_date").take(4)
        }.ifBlank { json.optString("first_air_date").take(4) }
        val runtime = json.optString("runtime").ifBlank {
            val mins = json.optInt("runtime_minutes", 0)
            if (mins > 0) "${mins}m" else ""
        }
        return DetailInfo(
            id = json.getString("id"),
            title = json.getString("title"),
            type = type,
            overview = json.optString("overview", ""),
            backdrop = json.optString("backdrop").ifBlank { null },
            poster = json.optString("poster").ifBlank { null },
            rating = json.optDouble("rating", 0.0),
            year = year,
            runtime = runtime,
            genres = genres,
            status = json.optString("status", ""),
            seasons = seasons
        )
    }

    private fun parseItem(item: JSONObject, section: String): CatalogItem = CatalogItem(
        id = item.getString("id"),
        title = item.getString("title"),
        type = AnimePlaybackPolicy.catalogType(section, item.optString("type", item.optString("media_type", "movie"))),
        poster = item.optString("poster").ifBlank { null },
        backdrop = item.optString("backdrop").ifBlank { null },
        rating = item.optDouble("rating", 0.0),
        overview = item.optString("overview", "")
    )
}
