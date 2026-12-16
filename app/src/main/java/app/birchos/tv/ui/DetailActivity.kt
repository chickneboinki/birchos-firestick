package app.birchos.tv.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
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
import app.birchos.tv.player.PlaybackActivity
import kotlin.math.round

class DetailActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var detail: DetailInfo? = null
    private var selectedSeason = 0
    private var prefs: AppPrefs = AppPrefs()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)
        window.decorView.setBackgroundColor(0xFF0B0F14.toInt())
        prefs = AppPreferences.load(this)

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
        findViewById<TextView>(R.id.detail_title).text = resources.getString(R.string.loading)
        Session.worker.execute {
            runCatching { Session.catalogApi.detail(id, type) }
                .onSuccess { info -> main.post { if (!isFinishing) bind(info) } }
                .onFailure { error -> main.post {
                    if (!isFinishing) findViewById<TextView>(R.id.detail_title).text =
                        error.message ?: "Unavailable"
                } }
        }
    }

    private fun bindToggles(series: Boolean) {
        val row = findViewById<LinearLayout>(R.id.detail_toggle_row)
        if (!series) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        val intro = findViewById<TextView>(R.id.detail_skip_intro)
        val outro = findViewById<TextView>(R.id.detail_skip_outro)
        val next = findViewById<TextView>(R.id.detail_auto_next)

        fun paint() {
            intro.text = "Skip Intro: ${if (prefs.skipIntro) "On" else "Off"}"
            outro.text = "Skip Outro: ${if (prefs.skipOutro) "On" else "Off"}"
            next.text = "Next Ep: ${if (prefs.autoNextEpisode) "On" else "Off"}"
        }
        paint()
        listOf(intro, outro, next).forEach { Glow.attach(it, 10) }

        intro.setOnClickListener {
            prefs = prefs.copy(skipIntro = !prefs.skipIntro)
            AppPreferences.save(this, prefs)
            paint()
        }
        outro.setOnClickListener {
            prefs = prefs.copy(skipOutro = !prefs.skipOutro)
            AppPreferences.save(this, prefs)
            paint()
        }
        next.setOnClickListener {
            prefs = prefs.copy(autoNextEpisode = !prefs.autoNextEpisode)
            AppPreferences.save(this, prefs)
            paint()
        }
    }

    private fun bind(info: DetailInfo) {
        detail = info
        ImageLoader.load(findViewById(R.id.detail_backdrop), info.backdrop ?: info.poster)
        findViewById<TextView>(R.id.detail_title).text = info.title
        findViewById<TextView>(R.id.detail_rating).apply {
            text = "★ ${round(info.rating * 10) / 10}"
            visibility = if (info.rating > 0) View.VISIBLE else View.GONE
        }
        findViewById<TextView>(R.id.detail_meta).text = info.type.wire().replaceFirstChar { it.uppercase() }
        findViewById<TextView>(R.id.detail_overview).text = info.overview.ifBlank { "No overview" }

        val watch = findViewById<TextView>(R.id.detail_watch_now)
        watch.isFocusable = true
        watch.isFocusableInTouchMode = true
        watch.isClickable = true
        watch.setOnClickListener { watchNow() }
        watch.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_BUTTON_A)
            ) {
                watchNow()
                true
            } else false
        }
        Glow.attach(watch, 14)
        watch.requestFocus()

        bindToggles(info.seasons.isNotEmpty())

        if (info.seasons.isEmpty()) return

        findViewById<TextView>(R.id.detail_season_label).apply {
            visibility = View.VISIBLE
            text = "Seasons"
        }
        val seasonGrid = findViewById<HorizontalGridView>(R.id.detail_seasons).apply {
            visibility = View.VISIBLE
            setHasFixedSize(true)
        }
        val episodeGrid = findViewById<HorizontalGridView>(R.id.detail_episodes).apply {
            visibility = View.VISIBLE
            setHasFixedSize(true)
        }

        val seasonAdapter = ArrayObjectAdapter(SeasonPresenter { season ->
            selectedSeason = info.seasons.indexOf(season).coerceAtLeast(0)
            renderEpisodes(info, episodeGrid)
        })
        info.seasons.forEach { seasonAdapter.add(it) }
        seasonGrid.adapter = ItemBridgeAdapter(seasonAdapter)
        renderEpisodes(info, episodeGrid)
    }

    private fun renderEpisodes(info: DetailInfo, grid: HorizontalGridView) {
        val selected = info.seasons.getOrNull(selectedSeason) ?: return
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
        val adapter = ArrayObjectAdapter(EpisodePresenter { episode -> watchEpisode(episode, episodes) })
        episodes.forEach { adapter.add(it) }
        grid.adapter = ItemBridgeAdapter(adapter)
        if (episodes.isNotEmpty()) grid.post { grid.requestFocus() }
    }

    private fun watchNow() {
        val info = detail
        if (info == null) {
            Toast.makeText(this, "Still loading…", Toast.LENGTH_SHORT).show()
            return
        }
        if (info.seasons.isEmpty()) {
            launchPlayback(info.id, info.type, info.title, info.poster, null, null)
            return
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
        // Queue only known episodes; final episode returns to season selection.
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
