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
import androidx.leanback.widget.OnChildViewHolderSelectedListener
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.RecyclerView
import app.birchos.tv.R
import app.birchos.tv.data.Channel
import app.birchos.tv.data.Session
import app.birchos.tv.player.PlaybackActivity

class LiveTvFragment(private val sports: Boolean = false) : Fragment(R.layout.fragment_live_tv) {
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var query = ""
    private var category = if (sports) "Sports" else "All"
    private var offset = 0
    private var loadingMore = false
    private var hasMore = true
    private val itemsAdapter = ArrayObjectAdapter(ChannelCardPresenter(::tune))

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_live_tv, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val grid = view.findViewById<VerticalGridView>(R.id.live_grid)
        // Guide-style: single column channel list (like cable EPG)
        grid.setNumColumns(1)
        grid.adapter = ItemBridgeAdapter(itemsAdapter)

        // Infinite load when near bottom
        grid.setOnChildViewHolderSelectedListener(object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(
                parent: RecyclerView,
                child: RecyclerView.ViewHolder?,
                position: Int,
                subposition: Int
            ) {
                if (hasMore && !loadingMore && position >= itemsAdapter.size() - 4) {
                    loadMore(view)
                }
            }
        })

        val search = view.findViewById<EditText>(R.id.live_search)
        search.setText(query)
        search.setOnEditorActionListener { _, _, _ ->
            query = search.text.toString().take(160)
            offset = 0
            hasMore = true
            load(view, reset = true)
            true
        }

        val categoryLabel = view.findViewById<TextView>(R.id.live_category)
        categoryLabel.text = "Category: $category"
        categoryLabel.setOnClickListener { pickCategory(view, categoryLabel) }

        load(view, reset = true)
    }

    private fun pickCategory(view: View, label: TextView) {
        val context = requireContext()
        Session.worker.execute {
            val categories = runCatching { Session.tvApi.catalog("", "All", 0).categories }
                .getOrDefault(listOf("All"))
            main.post {
                if (!isAdded) return@post
                AlertDialog.Builder(context)
                    .setTitle("Category")
                    .setItems(categories.toTypedArray()) { _, index ->
                        category = categories[index]
                        offset = 0
                        hasMore = true
                        label.text = "Category: $category"
                        load(view, reset = true)
                    }.show()
            }
        }
    }

    private fun load(view: View, reset: Boolean) {
        if (!Session.isConnected) return
        val status = view.findViewById<TextView>(R.id.live_status)
        if (reset) {
            status.text = resources.getString(R.string.loading)
            status.visibility = View.VISIBLE
            itemsAdapter.clear()
            offset = 0
        }
        loadingMore = true
        val request = ++generation
        val pageOffset = offset
        Session.worker.execute {
            runCatching { Session.tvApi.catalog(query, category, pageOffset) }
                .onSuccess { page ->
                    main.post {
                        if (request != generation || !isAdded) return@post
                        page.channels.forEach { itemsAdapter.add(it) }
                        offset += page.channels.size
                        hasMore = page.channels.isNotEmpty()
                        status.text = if (itemsAdapter.size() == 0) "No channels" else "${itemsAdapter.size()} channels"
                        // Auto-hide status after a moment so it does not stick over the guide
                        status.postDelayed({
                            if (isAdded && status.text.toString().contains("channels")) {
                                status.visibility = View.GONE
                            }
                        }, 1800)
                        loadingMore = false
                    }
                }
                .onFailure { error ->
                    main.post {
                        if (!isAdded) return@post
                        status.visibility = View.VISIBLE
                        status.text = error.message ?: "Channels unavailable"
                        loadingMore = false
                    }
                }
        }
    }

    private fun loadMore(view: View) {
        if (loadingMore || !hasMore) return
        load(view, reset = false)
    }

    private fun tune(channel: Channel) {
        // Clear any lingering status overlay before leaving
        view?.findViewById<TextView>(R.id.live_status)?.visibility = View.GONE
        startActivity(Intent(requireContext(), PlaybackActivity::class.java).apply {
            putExtra(PlaybackActivity.EXTRA_LIVE_CHANNEL_ID, channel.id)
            putExtra(PlaybackActivity.EXTRA_TITLE, channel.name)
        })
    }
}
