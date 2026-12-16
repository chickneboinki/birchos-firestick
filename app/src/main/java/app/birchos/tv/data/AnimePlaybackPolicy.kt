package app.birchos.tv.data

/** Preserve anime identity without treating anime films as TV episodes. */
object AnimePlaybackPolicy {
    fun catalogType(section: String, wireType: String): ContentType {
        val type = wireType.lowercase()
        val movie = type == "movie" || type == "anime_movie"
        val anime = section == "anime" || type == "anime" || type == "anime_movie"
        return when {
            anime && movie -> ContentType.ANIME_MOVIE
            anime -> ContentType.ANIME
            type in listOf("tv", "series", "show") -> ContentType.SERIES
            else -> ContentType.MOVIE
        }
    }

    /** Automatic retries must not silently switch Dub to Sub (or vice versa). */
    fun mayAutoPlay(type: ContentType?, quality: String, preferredAudio: String): Boolean =
        type?.isAnime != true || quality !in listOf("sub", "dub") || quality == preferredAudio
}
