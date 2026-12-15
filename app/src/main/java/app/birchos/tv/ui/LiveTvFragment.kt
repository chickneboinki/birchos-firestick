package app.birchos.tv.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.ItemBridgeAdapter
import androidx.leanback.widget.VerticalGridView
import app.birchos.tv.R
import app.birchos.tv.data.Channel
import app.birchos.tv.data.Session
import app.birchos.tv.player.PlaybackActivity

/** sports: true starts the grid filtered to the "Sports" category; the picker still lets the viewer switch to any category. */
class LiveTvFragment(private val sports: Boolean = false) : Fragment(R.layout.fragment_live_tv) {
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var query = ""
    private var category = if (sports) "Sports" else "All"
    private var offset = 0
    private val itemsAdapter = ArrayObjectAdapter(ChannelCardPresenter(::tune))

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_live_tv, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val grid = view.findViewById<VerticalGridView>(R.id.live_grid)
        grid.setNumColumns(3)
        val bridge = ItemBridgeAdapter(itemsAdapter)
        grid.adapter = bridge

        val search = view.findViewById<EditText>(R.id.live_search)
        search.setText(query)
        search.setOnEditorActionListener { _, _, _ -> query = search.text.toString().take(160); offset = 0; load(view); true }

        val categoryLabel = view.findViewById<TextView>(R.id.live_category)
        categoryLabel.text = "Category: $category"
        categoryLabel.setOnClickListener { pickCategory(view, categoryLabel) }

        load(view)
    }

    private fun pickCategory(view: View, label: TextView) {
        val context = requireContext()
        Session.worker.execute {
            val categories = runCatching { Session.tvApi.catalog("", "All", 0).categories }.getOrDefault(listOf("All"))
            main.post {
                if (!isAdded) return@post
                AlertDialog.Builder(context).setTitle("Category").setItems(categories.toTypedArray()) { _, index ->
                    category = categories[index]; offset = 0; label.text = "Category: $category"; load(view)
                }.show()
            }
        }
    }

    private fun load(view: View) {
        if (!Session.isConnected) return
        val status = view.findViewById<TextView>(R.id.live_status)
        status.text = resources.getString(R.string.loading)
        val request = ++generation
        Session.worker.execute {
            runCatching { Session.tvApi.catalog(query, category, offset) }
                .onSuccess { catalog ->
                    main.post {
                        if (request != generation || !isAdded) return@post
                        itemsAdapter.clear()
                        catalog.channels.forEach { itemsAdapter.add(it) }
                        status.text = if (catalog.channels.isEmpty()) "No matching channels" else "${catalog.channels.size} channels · feeds are not verified live"
                    }
                }
                .onFailure { error ->
                    main.post { if (request == generation && isAdded) status.text = error.message ?: "Channels unavailable" }
                }
        }
    }

    private fun tune(channel: Channel) {
        val context = requireContext()
        context.startActivity(Intent(context, PlaybackActivity::class.java).apply {
            putExtra(PlaybackActivity.EXTRA_LIVE_CHANNEL_ID, channel.id)
            putExtra(PlaybackActivity.EXTRA_TITLE, channel.name)
        })
    }

    override fun onResume() {
        super.onResume()
        view?.let { if (itemsAdapter.size() == 0) load(it) }
    }
}
