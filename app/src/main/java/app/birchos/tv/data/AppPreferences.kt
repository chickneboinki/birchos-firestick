package app.birchos.tv.data

import android.content.Context

data class SubtitlePrefs(
    val size: String = "medium",
    val color: String = "white",
    val position: String = "bottom",
    val background: Boolean = true,
    val backgroundOpacity: Float = 0.65f,
    val offset: Float = 0f
)

data class AppPrefs(
    val autoStart: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val audioLanguage: String = "original",
    val subtitleLanguage: String = "en",
    val subtitlesEnabled: Boolean = false,
    val subtitle: SubtitlePrefs = SubtitlePrefs(),
    val preferredQuality: String = "best",
    val defaultPlayer: String = "framextv",
    val animeAudio: String = "sub",
    val animeServer: String = "megaplay",
    val accent: String = "gold",
    val layoutMode: String = "rows",
    val skipIntro: Boolean = true,
    val skipOutro: Boolean = true,
    val autoNextEpisode: Boolean = true,
    val introSkipSeconds: Int = 90,
    val outroSkipSeconds: Int = 90
)

object AppPreferences {
    private const val PREFS = "birch_prefs"

    val LANGUAGES = listOf(
        "original" to "Original audio",
        "en" to "English",
        "es" to "Spanish",
        "fr" to "French",
        "de" to "German",
        "it" to "Italian",
        "pt" to "Portuguese",
        "ja" to "Japanese",
        "ko" to "Korean",
        "zh" to "Chinese",
        "ar" to "Arabic",
        "hi" to "Hindi",
        "ru" to "Russian"
    )

    val SUBTITLE_LANGS = LANGUAGES.filter { it.first != "original" }
    val SUBTITLE_SIZES = listOf("small" to "Small", "medium" to "Medium", "large" to "Large", "xlarge" to "Extra large")
    val SUBTITLE_COLORS = listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan", "green" to "Green")
    val SUBTITLE_POSITIONS = listOf("bottom" to "Bottom", "middle" to "Middle", "top" to "Top")
    val QUALITIES = listOf("best" to "Best", "1080" to "1080p", "720" to "720p", "480" to "480p")
    val PLAYERS = listOf("framextv" to "FrameXTV / Custom 1", "autoembed" to "AutoEmbed", "vidlink" to "VidLink")
    val ANIME_AUDIO = listOf("sub" to "Sub (Japanese)", "dub" to "Dub (English)")
    val ANIME_SERVERS = listOf(
        "megaplay" to "MegaPlay",
        "vidlink" to "VidLink Anime",
        "videasy" to "Videasy Anime",
        "framextv" to "FrameXTV"
    )
    val LAYOUTS = listOf("rows" to "Rows", "grid" to "Grid")
    val ACCENTS = listOf("gold" to "Gold", "blue" to "Blue", "mint" to "Mint", "rose" to "Rose", "violet" to "Violet")

    fun load(context: Context): AppPrefs {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AppPrefs(
            autoStart = p.getBoolean("autoStart", true),
            autoCheckUpdates = p.getBoolean("autoCheckUpdates", true),
            audioLanguage = p.getString("audioLanguage", "original") ?: "original",
            subtitleLanguage = p.getString("subtitleLanguage", "en") ?: "en",
            subtitlesEnabled = p.getBoolean("subtitlesEnabled", false),
            subtitle = SubtitlePrefs(
                size = p.getString("subSize", "medium") ?: "medium",
                color = p.getString("subColor", "white") ?: "white",
                position = p.getString("subPosition", "bottom") ?: "bottom",
                background = p.getBoolean("subBackground", true),
                backgroundOpacity = p.getFloat("subBgOpacity", 0.65f),
                offset = p.getFloat("subOffset", 0f)
            ),
            preferredQuality = p.getString("preferredQuality", "best") ?: "best",
            defaultPlayer = p.getString("defaultPlayer", "framextv") ?: "framextv",
            animeAudio = p.getString("animeAudio", "sub") ?: "sub",
            animeServer = p.getString("animeServer", "megaplay") ?: "megaplay",
            accent = p.getString("accent", "gold") ?: "gold",
            layoutMode = p.getString("layoutMode", "rows") ?: "rows",
            skipIntro = p.getBoolean("skipIntro", true),
            skipOutro = p.getBoolean("skipOutro", true),
            autoNextEpisode = p.getBoolean("autoNextEpisode", true),
            introSkipSeconds = p.getInt("introSkipSeconds", 90),
            outroSkipSeconds = p.getInt("outroSkipSeconds", 90)
        )
    }

    fun save(context: Context, prefs: AppPrefs) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("autoStart", prefs.autoStart)
            .putBoolean("autoCheckUpdates", prefs.autoCheckUpdates)
            .putString("audioLanguage", prefs.audioLanguage)
            .putString("subtitleLanguage", prefs.subtitleLanguage)
            .putBoolean("subtitlesEnabled", prefs.subtitlesEnabled)
            .putString("subSize", prefs.subtitle.size)
            .putString("subColor", prefs.subtitle.color)
            .putString("subPosition", prefs.subtitle.position)
            .putBoolean("subBackground", prefs.subtitle.background)
            .putFloat("subBgOpacity", prefs.subtitle.backgroundOpacity)
            .putFloat("subOffset", prefs.subtitle.offset)
            .putString("preferredQuality", prefs.preferredQuality)
            .putString("defaultPlayer", prefs.defaultPlayer)
            .putString("animeAudio", prefs.animeAudio)
            .putString("animeServer", prefs.animeServer)
            .putString("accent", prefs.accent)
            .putString("layoutMode", prefs.layoutMode)
            .putBoolean("skipIntro", prefs.skipIntro)
            .putBoolean("skipOutro", prefs.skipOutro)
            .putBoolean("autoNextEpisode", prefs.autoNextEpisode)
            .putInt("introSkipSeconds", prefs.introSkipSeconds)
            .putInt("outroSkipSeconds", prefs.outroSkipSeconds)
            .apply()
    }

    fun reset(context: Context) = save(context, AppPrefs())

    fun label(options: List<Pair<String, String>>, code: String): String =
        options.firstOrNull { it.first == code }?.second ?: code
}
