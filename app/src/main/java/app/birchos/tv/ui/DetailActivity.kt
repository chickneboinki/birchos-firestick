package app.birchos.tv.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HorizontalGridView
import androidx.leanback.widget.ItemBridgeAdapter
import androidx.leanback.widget.VerticalGridView
import app.birchos.tv.R
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.DetailInfo
import app.birchos.tv.data.Episode
import app.birchos.tv.data.ImageLoader
import app.birchos.tv.data.Season
import app.birchos.tv.data.Session
import app.birchos.tv.player.PlaybackActivity
import kotlin.math.round

class DetailActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var detail: DetailInfo? = null
    private var selectedSeason = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)
        val id = intent.getStringExtra(EXTRA_ID) ?: return finish()
        val type = ContentType.valueOf(intent.getStringExtra(EXTRA_TYPE) ?: return finish())
        findViewById<TextView>(R.id.detail_title).text = resources.getString(R.string.loading)
        Session.worker.execute {
            runCatching { Session.catalogApi.detail(id, type) }
                .onSuccess { info -> main.post { if (!isFinishing) bind(info) } }
                .onFailure { error -> main.post { if (!isFinishing) findViewById<TextView>(R.id.detail_title).text = error.message ?: "Unavailable" } }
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
        findViewById<TextView>(R.id.detail_overview).text = info.overview
        findViewById<TextView>(R.id.detail_watch_now).setOnClickListener { watchNow() }

        if (info.seasons.isEmpty()) return
        findViewById<TextView>(R.id.detail_season_label).visibility = View.VISIBLE
        val seasonGrid = findViewById<HorizontalGridView>(R.id.detail_seasons).apply { visibility = View.VISIBLE }
        val episodeGrid = findViewById<VerticalGridView>(R.id.detail_episodes).apply { visibility = View.VISIBLE; setNumColumns(1) }

        val seasonAdapter = ArrayObjectAdapter(SeasonPresenter { season -> selectedSeason = info.seasons.indexOf(season); renderEpisodes(info, episodeGrid) })
        info.seasons.forEach { seasonAdapter.add(it) }
        seasonGrid.adapter = ItemBridgeAdapter(seasonAdapter)
        renderEpisodes(info, episodeGrid)
    }

    private fun renderEpisodes(info: DetailInfo, grid: VerticalGridView) {
        val selected = info.seasons[selectedSeason]
        if (selected.episodes.isEmpty()) {
            val requestedSeason = selected.number
            Session.worker.execute {
                runCatching { Session.catalogApi.detail(info.id, info.type, requestedSeason) }
                    .onSuccess { loaded -> main.post {
                        if (!isFinishing && info.seasons[selectedSeason].number == requestedSeason) {
                            detail = loaded
                            val adapter = ArrayObjectAdapter(EpisodePresenter { episode -> watchEpisode(episode) })
                            loaded.seasons.find { it.number == requestedSeason }?.episodes?.forEach { adapter.add(it) }
                            grid.adapter = ItemBridgeAdapter(adapter)
                        }
                    } }
                    .onFailure { error -> main.post { if (!isFinishing) findViewById<TextView>(R.id.detail_overview).text = error.message ?: "Episodes unavailable" } }
            }
        }
        val episodesAdapter = ArrayObjectAdapter(EpisodePresenter { episode -> watchEpisode(episode) })
        info.seasons[selectedSeason].episodes.forEach { episodesAdapter.add(it) }
        grid.adapter = ItemBridgeAdapter(episodesAdapter)
    }

    private fun watchNow() {
        val info = detail ?: return
        if (info.seasons.isEmpty()) {
            launchPlayback(info.id, info.type, info.title)
        } else {
            val episode = info.seasons[selectedSeason].episodes.firstOrNull() ?: return
            watchEpisode(episode)
        }
    }

    private fun watchEpisode(episode: Episode) {
        val info = detail ?: return
        launchPlayback(episode.id, info.type, "${info.title} · ${episode.title}")
    }

    private fun launchPlayback(id: String, type: ContentType, title: String) {
        startActivity(Intent(this, PlaybackActivity::class.java).apply {
            putExtra(PlaybackActivity.EXTRA_VOD_ID, id)
            putExtra(PlaybackActivity.EXTRA_VOD_TYPE, type.name)
            putExtra(PlaybackActivity.EXTRA_TITLE, title)
        })
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TYPE = "type"
    }
}
