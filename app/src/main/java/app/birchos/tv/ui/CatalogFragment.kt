package app.birchos.tv.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.*
import app.birchos.tv.data.CatalogItem
import app.birchos.tv.data.Session

/** section is "home" | "movies" | "tv" | "anime" — one fragment class covers all four tabs. */
class CatalogFragment(private val section: String) : RowsSupportFragment() {
    private val main = Handler(Looper.getMainLooper())
    private val rowsAdapter = ArrayObjectAdapter(ListRowPresenter())
    private var generation = 0

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        adapter = rowsAdapter
        onItemViewClickedListener = OnItemViewClickedListener { _, item, _, _ ->
            if (item is CatalogItem) openDetail(item)
        }
        load()
    }

    override fun onResume() {
        super.onResume()
        if (rowsAdapter.size() == 0) load()
    }

    private fun openDetail(item: CatalogItem) {
        val context = requireContext()
        context.startActivity(Intent(context, DetailActivity::class.java).apply {
            putExtra(DetailActivity.EXTRA_ID, item.id)
            putExtra(DetailActivity.EXTRA_TYPE, item.type.name)
        })
    }

    private fun load() {
        if (!Session.isConnected) return
        val request = ++generation
        Session.worker.execute {
            runCatching { Session.catalogApi.section(section, "", 0) }.onSuccess { page ->
                main.post {
                    if (request != generation || !isAdded) return@post
                    rowsAdapter.clear()
                    page.hero?.let { hero ->
                        val heroAdapter = ArrayObjectAdapter(HeroPresenter(::openDetail))
                        heroAdapter.add(hero)
                        rowsAdapter.add(ListRow(heroAdapter))
                    }
                    page.rows.forEach { row ->
                        if (row.items.isEmpty()) return@forEach
                        val itemsAdapter = ArrayObjectAdapter(CardPresenter())
                        row.items.forEach { itemsAdapter.add(it) }
                        rowsAdapter.add(ListRow(HeaderItem(row.title), itemsAdapter))
                    }
                }
            }
        }
    }
}
