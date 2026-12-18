package app.birchos.tv.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HorizontalGridView
import androidx.leanback.widget.ItemBridgeAdapter
import app.birchos.tv.R
import app.birchos.tv.data.AppPreferences
import app.birchos.tv.data.AppPrefs
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.DetailInfo
import app.birchos.tv.data.Episode
import app.birchos.tv.data.ImageLoader
import app.birchos.tv.data.Session
import app.birchos.tv.data.WatchProgress
import app.birchos.tv.player.PlaybackActivity
import kotlin.math.roundToInt

class DetailActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var detail: DetailInfo? = null
    private var selectedSeason = 0
    private var prefs: AppPrefs = AppPrefs()
    private var progressMap: Map<String, app.birchos.tv.data.ProgressEntry> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)
        window.decorView.setBackgroundColor(0xFF0F171E.toInt())
        prefs = AppPreferences.load(this)
        progressMap = WatchProgress.load(this).associateBy { it.id }

        val id = intent.getStringExtra(EXTRA_ID)
        if (id.isNullOrBlank()) {
            Toast.makeText(this, "Missing title id", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val type = runCatching { ContentType.valueOf(intent.getStringExtra(EXTRA_TYPE) ?: "") }.getOrNull()
        if (type == null) {
            Toast.makeText(this, "Unknown title type", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        findViewById<TextView>(R.id.detail_title).text = getString(R.string.loading)
        Session.worker.execute {
            runCatching { Session.catalogApi.detail(id, type) }
                .onSuccess { info -> main.post { if (!isFinishing) bind(info) } }
                .onFailure { error -> main.post {
                    if (!isFinishing) findViewById<TextView>(R.id.detail_title).text =
                        error.message ?: "Unavailable"
                } }
        }
    }

    private fun chip(text: String): TextView {
        val tv = TextView(this)
        val padH = (10 * resources.displayMetrics.density).toInt()
        val padV = (4 * resources.displayMetrics.density).toInt()
        tv.text = text
        tv.setTextColor(0xFFC8C6D0.toInt())
        tv.textSize = 12f
        tv.setTypeface(null, Typeface.NORMAL)
        tv.setBackgroundResource(R.drawable.chip_bg)
        tv.setPadding(padH, padV, padH, padV)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.marginEnd = (8 * resources.displayMetrics.density).toInt()
        tv.layoutParams = lp
        return tv
    }

    private fun bindToggles(series: Boolean) {
        val row = findViewById<LinearLayout>(R.id.detail_toggle_row)
        if (!series) {
            row.visibility = View.GONE
            return
        }
        // Anime sub/dub preference chips
        val isAnime = detail?.type?.isAnime == true
        if (!isAnime) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        row.removeAllViews()
        listOf("sub" to "Sub", "dub" to "Dub").forEach { (code, label) ->
            val tv = chip(label)
            tv.isFocusable = true
            tv.isClickable = true
            if (prefs.animeAudio == code) {
                tv.setTextColor(0xFF0F171E.toInt())
                tv.setBackgroundResource(R.drawable.btn_primary)
            }
            tv.setOnClickListener {
                prefs = prefs.copy(animeAudio = code)
                AppPreferences.save(this, prefs)
                bindToggles(true)
            }
            row.addView(tv)
        }
    }

    private fun bind(info: DetailInfo) {
        detail = info
        val series = info.seasons.isNotEmpty()
        findViewById<TextView>(R.id.detail_title).text = info.title
        findViewById<TextView>(R.id.detail_overview).text =
            info.overview.ifBlank { "No description available." }

        val rating = findViewById<TextView>(R.id.detail_rating)
        if (info.rating > 0) {
            rating.text = getString(R.string.rating_fmt, info.rating)
            rating.visibility = View.VISIBLE
        } else rating.visibility = View.GONE

        val metaParts = mutableListOf<String>()
        if (info.year.isNotBlank()) metaParts += info.year
        when (info.type) {
            ContentType.MOVIE, ContentType.ANIME_MOVIE -> metaParts += "Movie"
            ContentType.SERIES -> metaParts += "TV Series"
            ContentType.ANIME -> metaParts += "Anime"
        }
        if (info.runtime.isNotBlank()) metaParts += info.runtime
        if (info.status.isNotBlank()) metaParts += info.status
        if (series) {
            val epCount = info.seasons.sumOf { it.episodes.size }
            metaParts += "${info.seasons.size} seasons"
            if (epCount > 0) metaParts += getString(R.string.episodes_count, epCount)
        }
        findViewById<TextView>(R.id.detail_meta).text = metaParts.joinToString("  ·  ")

        val chips = findViewById<LinearLayout>(R.id.detail_chips)
        chips.removeAllViews()
        info.genres.take(5).forEach { chips.addView(chip(it)) }
        if (info.type.isAnime) chips.addView(chip("Anime"))

        ImageLoader.load(findViewById(R.id.detail_backdrop), info.backdrop ?: info.poster)
        ImageLoader.load(findViewById(R.id.detail_poster), info.poster ?: info.backdrop)

        val play = findViewById<TextView>(R.id.detail_play)
        val resume = findViewById<TextView>(R.id.detail_resume)
        // Prime-style CTA label
        if (series) {
            val firstEp = info.seasons.getOrNull(selectedSeason)?.episodes?.firstOrNull()
            play.text = if (firstEp != null) "Play Episode ${firstEp.number}" else getString(R.string.watch_now)
        } else {
            play.text = getString(R.string.watch_now)
        }
        play.setOnClickListener { watchNow(resume = false) }
        play.setOnFocusChangeListener { v, f ->
            v.animate().scaleX(if (f) 1.05f else 1f).scaleY(if (f) 1.05f else 1f).setDuration(120).start()
        }

        // Resume: prefer in-progress episode or title progress
        val resumeTarget = findResumeTarget(info)
        if (resumeTarget != null) {
            resume.visibility = View.VISIBLE
            resume.text = getString(R.string.resume)
            resume.setOnClickListener { watchNow(resume = true) }
            resume.setOnFocusChangeListener { v, f ->
                v.animate().scaleX(if (f) 1.05f else 1f).scaleY(if (f) 1.05f else 1f).setDuration(120).start()
            }
        } else {
            resume.visibility = View.GONE
        }

        bindToggles(series)

        val seasonsLabel = findViewById<TextView>(R.id.detail_seasons_label)
        val episodesLabel = findViewById<TextView>(R.id.detail_episodes_label)
        val seasonGrid = findViewById<HorizontalGridView>(R.id.detail_seasons)
        val episodeGrid = findViewById<HorizontalGridView>(R.id.detail_episodes)

        if (!series) {
            seasonsLabel.visibility = View.GONE
            episodesLabel.visibility = View.GONE
            seasonGrid.visibility = View.GONE
            episodeGrid.visibility = View.GONE
            play.post { play.requestFocus() }
            return
        }

        seasonsLabel.visibility = View.VISIBLE
        seasonsLabel.text = "Episodes"
        episodesLabel.visibility = View.VISIBLE
        seasonGrid.visibility = View.VISIBLE
        episodeGrid.visibility = View.VISIBLE
        // Ensure row is tall enough for still + title + overview
        episodeGrid.layoutParams = episodeGrid.layoutParams.apply { height = (260 * resources.displayMetrics.density).toInt() }

        // Prefer season that has continue-watching progress
        val progressSeason = info.seasons.indexOfFirst { season ->
            season.episodes.any { progressMap[it.id]?.let { p -> p.progress in 0.03f..0.95f } == true }
        }
        if (progressSeason >= 0) selectedSeason = progressSeason

        val seasonAdapter = ArrayObjectAdapter(SeasonPresenter { season ->
            selectedSeason = info.seasons.indexOfFirst { it.number == season.number }.coerceAtLeast(0)
            renderEpisodes(info, episodeGrid)
        })
        info.seasons.forEach { seasonAdapter.add(it) }
        seasonGrid.adapter = ItemBridgeAdapter(seasonAdapter)
        renderEpisodes(info, episodeGrid)
        play.post { play.requestFocus() }
    }

    private fun findResumeTarget(info: DetailInfo): Episode? {
        // Episode-level progress first
        info.seasons.forEach { season ->
            season.episodes.forEach { ep ->
                val p = progressMap[ep.id]
                if (p != null && p.progress in 0.03f..0.95f) return ep
            }
        }
        // Title-level progress for movies
        if (info.seasons.isEmpty()) {
            val p = progressMap[info.id]
            if (p != null && p.progress in 0.03f..0.95f) return Episode(info.id, 0, info.title, info.overview, info.poster)
        }
        return null
    }

    private fun renderEpisodes(info: DetailInfo, grid: HorizontalGridView) {
        val selected = info.seasons.getOrNull(selectedSeason) ?: return
        val label = findViewById<TextView>(R.id.detail_episodes_label)
        label.text = getString(R.string.season_fmt, selected.number) +
            if (selected.episodes.isNotEmpty()) "  ·  ${selected.episodes.size} episodes" else ""

        if (selected.episodes.isEmpty()) {
            val requestedSeason = selected.number
            Session.worker.execute {
                runCatching { Session.catalogApi.detail(info.id, info.type, requestedSeason) }
                    .onSuccess { loaded -> main.post {
                        if (!isFinishing && info.seasons.getOrNull(selectedSeason)?.number == requestedSeason) {
                            detail = loaded
                            bindEpisodeAdapter(grid, loaded.seasons.find { it.number == requestedSeason }?.episodes.orEmpty())
                        }
                    } }
                    .onFailure { error -> main.post {
                        if (!isFinishing) findViewById<TextView>(R.id.detail_overview).text =
                            error.message ?: "Episodes unavailable"
                    } }
            }
        }
        bindEpisodeAdapter(grid, selected.episodes)
    }

    private fun bindEpisodeAdapter(grid: HorizontalGridView, episodes: List<Episode>) {
        val info = detail
        val seasonNum = info?.seasons?.getOrNull(selectedSeason)?.number ?: (selectedSeason + 1)
        val adapter = ArrayObjectAdapter(
            EpisodePresenter(
                seasonNumber = seasonNum,
                fallbackStill = info?.backdrop ?: info?.poster,
                progressById = progressMap
            ) { episode ->
                watchEpisode(episode, episodes)
            }
        )
        episodes.forEach { adapter.add(it) }
        grid.adapter = ItemBridgeAdapter(adapter)
        grid.visibility = View.VISIBLE
        if (episodes.isNotEmpty()) {
            grid.post { grid.requestFocus() }
        }
    }

    private fun watchNow(resume: Boolean) {
        val info = detail
        if (info == null) {
            Toast.makeText(this, "Still loading…", Toast.LENGTH_SHORT).show()
            return
        }
        if (info.seasons.isEmpty()) {
            launchPlayback(info.id, info.type, info.title, info.poster, null, null)
            return
        }
        if (resume) {
            val target = findResumeTarget(info)
            if (target != null) {
                val season = info.seasons.firstOrNull { s -> s.episodes.any { it.id == target.id } }
                val episodes = season?.episodes.orEmpty()
                if (episodes.isNotEmpty()) {
                    watchEpisode(target, episodes)
                    return
                }
            }
        }
        val episodes = info.seasons.getOrNull(selectedSeason)?.episodes.orEmpty()
        val episode = episodes.firstOrNull()
        if (episode != null) watchEpisode(episode, episodes)
        else Toast.makeText(this, "Pick a season / episode first", Toast.LENGTH_SHORT).show()
    }

    private fun watchEpisode(episode: Episode, episodes: List<Episode>) {
        val info = detail ?: return
        val idx = episodes.indexOfFirst { it.id == episode.id }
        val next = episodes.getOrNull(idx + 1)
        val queue = episodes.drop(idx.coerceAtLeast(0))
        val ids = ArrayList(queue.map { it.id })
        val titles = ArrayList(queue.map { "${info.title} · ${it.title}" })
        val posters = ArrayList(queue.map { it.still ?: info.poster.orEmpty() })
        launchPlayback(
            queueIds = ids,
            queueTitles = titles,
            queuePosters = posters,
            id = episode.id,
            type = info.type,
            title = "${info.title} · ${episode.title}",
            poster = info.poster,
            nextId = next?.id,
            nextTitle = next?.let { "${info.title} · ${it.title}" }
        )
    }

    private fun launchPlayback(
        id: String,
        type: ContentType,
        title: String,
        poster: String?,
        nextId: String?,
        nextTitle: String?,
        queueIds: ArrayList<String>? = null,
        queueTitles: ArrayList<String>? = null,
        queuePosters: ArrayList<String>? = null
    ) {
        if (id.isBlank()) {
            Toast.makeText(this, "No stream id for this title", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(this, PlaybackActivity::class.java).apply {
            putExtra(PlaybackActivity.EXTRA_VOD_ID, id)
            putExtra(PlaybackActivity.EXTRA_VOD_TYPE, type.name)
            putExtra(PlaybackActivity.EXTRA_TITLE, title)
            putExtra(PlaybackActivity.EXTRA_POSTER, poster)
            if (queueIds != null && queueTitles != null) {
                putStringArrayListExtra(PlaybackActivity.EXTRA_QUEUE_IDS, queueIds)
                putStringArrayListExtra(PlaybackActivity.EXTRA_QUEUE_TITLES, queueTitles)
                putStringArrayListExtra(PlaybackActivity.EXTRA_QUEUE_POSTERS, queuePosters)
            }
            if (!nextId.isNullOrBlank()) {
                putExtra(PlaybackActivity.EXTRA_NEXT_EPISODE_ID, nextId)
                putExtra(PlaybackActivity.EXTRA_NEXT_EPISODE_TITLE, nextTitle)
            }
        })
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TYPE = "type"
    }
}
