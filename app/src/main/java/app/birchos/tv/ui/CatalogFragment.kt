package app.birchos.tv.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.leanback.widget.OnItemViewSelectedListener
import app.birchos.tv.data.CatalogItem
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.ProgressEntry
import app.birchos.tv.data.Session
import app.birchos.tv.data.WatchProgress
import app.birchos.tv.player.PlaybackActivity

class CatalogFragment : RowsSupportFragment() {
    private val main = Handler(Looper.getMainLooper())
    private val rowsAdapter = ArrayObjectAdapter(ListRowPresenter())
    private var generation = 0
    private var offset = 0
    private var loadingMore = false
    private var query: String = ""
    private var hasMore = true

    private val section: String
        get() = arguments?.getString(ARG_SECTION) ?: "home"

    companion object {
        private const val ARG_SECTION = "section"
        private const val GRID_COLUMNS = 5
        fun newInstance(section: String) = CatalogFragment().apply {
            arguments = Bundle().apply { putString(ARG_SECTION, section) }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        adapter = rowsAdapter
        onItemViewClickedListener = OnItemViewClickedListener { _, item, _, _ ->
            when (item) {
                is CatalogItem -> openDetail(item)
                is ProgressEntry -> openProgress(item)
            }
        }
        onItemViewSelectedListener = OnItemViewSelectedListener { _, _, _, row ->
            if (!hasMore || loadingMore) return@OnItemViewSelectedListener
            val rowIndex = rowsAdapter.indexOf(row)
            if (rowIndex >= rowsAdapter.size() - 2) loadMore()
        }
        load(reset = true)
    }

    override fun onResume() {
        super.onResume()
        if (section == "home") injectContinueWatching()
    }

    /** Re-render with the saved Rows/Grid preference. */
    fun reloadLayout() {
        if (isAdded) load(reset = true)
    }

    private fun gridMode() = app.birchos.tv.data.AppPreferences.load(requireContext()).layoutMode == "grid"

    fun applySearch(q: String) {
        query = q.trim()
        load(reset = true)
    }

    private fun openDetail(item: CatalogItem) {
        val context = requireContext()
        context.startActivity(Intent(context, DetailActivity::class.java).apply {
            putExtra(DetailActivity.EXTRA_ID, item.id)
            putExtra(DetailActivity.EXTRA_TYPE, item.type.name)
        })
    }

    /** Hero Watch Now — movies play immediately, series open detail for episode pick. */
    private fun playOrDetail(item: CatalogItem) {
        if (item.type == ContentType.MOVIE) {
            val context = requireContext()
            context.startActivity(Intent(context, PlaybackActivity::class.java).apply {
                putExtra(PlaybackActivity.EXTRA_VOD_ID, item.id)
                putExtra(PlaybackActivity.EXTRA_VOD_TYPE, item.type.name)
                putExtra(PlaybackActivity.EXTRA_TITLE, item.title)
                putExtra(PlaybackActivity.EXTRA_POSTER, item.poster)
            })
        } else {
            openDetail(item)
        }
    }

    private fun openProgress(entry: ProgressEntry) {
        val context = requireContext()
        context.startActivity(Intent(context, DetailActivity::class.java).apply {
            putExtra(DetailActivity.EXTRA_ID, entry.id)
            putExtra(DetailActivity.EXTRA_TYPE, entry.type.name)
        })
    }

    private fun injectContinueWatching() {
        if (!isAdded) return
        val entries = WatchProgress.load(requireContext())
        for (i in rowsAdapter.size() - 1 downTo 0) {
            val row = rowsAdapter[i] as? ListRow ?: continue
            if (row.headerItem?.name == "Continue Watching") rowsAdapter.removeItems(i, 1)
        }
        if (entries.isEmpty()) return
        val adapter = ArrayObjectAdapter(CardPresenter())
        entries.forEach { e ->
            adapter.add(
                CatalogItem(
                    id = e.id,
                    title = e.title + if (e.progress > 0.05f) " · ${(e.progress * 100).toInt()}%" else "",
                    type = e.type,
                    poster = e.poster,
                    backdrop = null,
                    rating = 0.0,
                    overview = ""
                )
            )
        }
        val insertAt = if (rowsAdapter.size() > 0) 1.coerceAtMost(rowsAdapter.size()) else 0
        rowsAdapter.add(insertAt, ListRow(HeaderItem("Continue Watching"), adapter))
    }

    private fun load(reset: Boolean) {
        if (!Session.isConnected) return
        if (reset) {
            offset = 0
            hasMore = true
            rowsAdapter.clear()
        }
        val request = ++generation
        val pageOffset = offset
        loadingMore = true
        val sec = section
        Session.worker.execute {
            runCatching { Session.catalogApi.section(sec, query, pageOffset) }.onSuccess { page ->
                main.post {
                    if (request != generation || !isAdded) return@post
                    if (reset) {
                        rowsAdapter.clear()
                        page.hero?.let { hero ->
                            val heroAdapter = ArrayObjectAdapter(
                                HeroPresenter(
                                    onOpen = ::openDetail,
                                    onPlay = ::playOrDetail
                                )
                            )
                            heroAdapter.add(hero)
                            rowsAdapter.add(ListRow(heroAdapter))
                        }
                        if (sec == "home") injectContinueWatching()
                    }
                    var added = 0
                    val grid = gridMode()
                    page.rows.forEach { row ->
                        if (row.items.isEmpty()) return@forEach
                        if (grid) {
                            // Grid mode: poster wall, 5 columns per row, vertical D-pad navigation
                            row.items.chunked(GRID_COLUMNS).forEachIndexed { n, chunk ->
                                val chunkAdapter = ArrayObjectAdapter(CardPresenter())
                                chunk.forEach { chunkAdapter.add(it) }
                                rowsAdapter.add(
                                    if (n == 0) ListRow(HeaderItem(row.title), chunkAdapter) else ListRow(chunkAdapter)
                                )
                            }
                        } else {
                            val itemsAdapter = ArrayObjectAdapter(CardPresenter())
                            row.items.forEach { itemsAdapter.add(it) }
                            rowsAdapter.add(ListRow(HeaderItem(row.title), itemsAdapter))
                        }
                        added += row.items.size
                    }
                    offset += 20
                    hasMore = added > 0
                    loadingMore = false
                }
            }.onFailure { error ->
                main.post {
                    loadingMore = false
                    if (isAdded && reset) android.widget.Toast.makeText(
                        requireContext(), "Catalog error: ${error.message ?: error.javaClass.simpleName}", android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun loadMore() {
        if (loadingMore || !hasMore) return
        load(reset = false)
    }
}
