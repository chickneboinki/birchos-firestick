package app.birchos.tv.ui

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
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
    private var offset = 0
    private var loadingMore = false
    private var hasMore = true
    private var selected: Channel? = null
    private val category = if (sports) "Sports" else "All"
    private val itemsAdapter = ArrayObjectAdapter(ChannelCardPresenter(::onChannelFocused, ::tune))

    private val badgeColors = intArrayOf(
        R.color.badge_gold, R.color.badge_red, R.color.badge_blue, R.color.badge_purple,
        R.color.badge_green, R.color.badge_brown, R.color.badge_teal, R.color.badge_orange
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_live_tv, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val grid = view.findViewById<VerticalGridView>(R.id.live_grid)
        grid.setNumColumns(1)
        grid.adapter = ItemBridgeAdapter(itemsAdapter)
        // Escape to tab bar when already at the top of the channel list
        grid.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (grid.selectedPosition <= 0) {
                    (activity as? BirchActivity)?.focusTabBar()
                    true
                } else false
            } else false
        }
        grid.setOnChildViewHolderSelectedListener(object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(
                parent: RecyclerView,
                child: RecyclerView.ViewHolder?,
                position: Int,
                subposition: Int
            ) {
                if (position in 0 until itemsAdapter.size()) {
                    val channel = itemsAdapter.get(position) as? Channel
                    if (channel != null) onChannelFocused(channel)
                }
                if (hasMore && !loadingMore && position >= itemsAdapter.size() - 4) loadMore(view)
            }
        })

        view.findViewById<TextView>(R.id.preview_watch).setOnClickListener {
            selected?.let(::tune)
        }
        view.findViewById<TextView>(R.id.preview_watch).setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                selected?.let(::tune)
                true
            } else false
        }

        load(view, reset = true)
    }

    private fun onChannelFocused(channel: Channel) {
        if (selected?.id == channel.id) return
        selected = channel
        val view = view ?: return
        bindPreview(view, channel)
        fetchSchedule(view, channel)
    }

    private fun bindPreview(view: View, channel: Channel) {
        val letter = channel.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val letterView = view.findViewById<TextView>(R.id.preview_letter)
        letterView.text = letter
        val colorRes = badgeColors[Math.floorMod(channel.name.hashCode(), badgeColors.size)]
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * resources.displayMetrics.density
            setColor(ContextCompat.getColor(requireContext(), colorRes))
        }
        letterView.background = bg

        view.findViewById<TextView>(R.id.preview_brand).text = channel.name.uppercase()
        view.findViewById<TextView>(R.id.preview_headline).text = channel.name
        view.findViewById<TextView>(R.id.preview_blurb).text =
            channel.availability.ifBlank { channel.category }.ifBlank { "Live channel" }
        view.findViewById<TextView>(R.id.preview_now_title).text = channel.name
        view.findViewById<TextView>(R.id.preview_now_meta).text = "Live · ${channel.category.ifBlank { "Now" }}"
        view.findViewById<TextView>(R.id.preview_now_desc).text =
            channel.availability.ifBlank { "Live broadcast in progress." }

        val coming = view.findViewById<LinearLayout>(R.id.preview_coming_up)
        coming.removeAllViews()
        addComingChip(coming, "—", "Loading schedule")
    }

    private fun fetchSchedule(view: View, channel: Channel) {
        val requestId = channel.id
        Session.worker.execute {
            val text = runCatching { Session.tvApi.schedule(channel.id) }.getOrDefault("")
            main.post {
                if (!isAdded || selected?.id != requestId) return@post
                val coming = view.findViewById<LinearLayout>(R.id.preview_coming_up)
                coming.removeAllViews()
                val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && it != "Schedule unavailable" }
                if (lines.isEmpty()) {
                    addComingChip(coming, "—", "Schedule unavailable")
                    return@post
                }
                val nowLine = lines.first()
                val nowParts = nowLine.split(":", limit = 2)
                if (nowParts.size == 2) {
                    view.findViewById<TextView>(R.id.preview_now_title).text = nowParts[1].trim()
                    view.findViewById<TextView>(R.id.preview_now_meta).text =
                        if (nowParts[0].trim().equals("Now", true)) "Live · Now"
                        else "Live · ${nowParts[0].trim()}"
                    view.findViewById<TextView>(R.id.preview_headline).text = nowParts[1].trim()
                }
                val upcoming = lines.drop(1).ifEmpty { lines }
                upcoming.take(3).forEach { line ->
                    val parts = line.split(":", limit = 2)
                    if (parts.size == 2) addComingChip(coming, parts[0].trim(), parts[1].trim())
                    else addComingChip(coming, "", line)
                }
            }
        }
    }

    private fun addComingChip(parent: LinearLayout, time: String, title: String) {
        val chip = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.coming_up_chip)
            val padH = (12 * resources.displayMetrics.density).toInt()
            val padV = (10 * resources.displayMetrics.density).toInt()
            setPadding(padH, padV, padH, padV)
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (parent.childCount > 0) lp.marginStart = (8 * resources.displayMetrics.density).toInt()
            layoutParams = lp
        }
        if (time.isNotBlank()) {
            chip.addView(TextView(requireContext()).apply {
                text = time
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                textSize = 11f
            })
        }
        chip.addView(TextView(requireContext()).apply {
            text = title
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 12f
            maxLines = 2
            gravity = Gravity.START
        })
        parent.addView(chip)
    }

    private fun load(view: View, reset: Boolean) {
        if (!Session.isConnected) return
        val status = view.findViewById<TextView>(R.id.live_status)
        if (reset) {
            status.text = resources.getString(R.string.loading)
            status.visibility = View.VISIBLE
            itemsAdapter.clear()
            offset = 0
            hasMore = true
        }
        loadingMore = true
        val request = ++generation
        val pageOffset = offset
        Session.worker.execute {
            runCatching { Session.tvApi.catalog("", category, pageOffset) }
                .onSuccess { page ->
                    main.post {
                        if (request != generation || !isAdded) return@post
                        page.channels.forEach { itemsAdapter.add(it) }
                        offset += page.channels.size
                        hasMore = page.channels.isNotEmpty()
                        status.visibility = View.GONE
                        if (selected == null && itemsAdapter.size() > 0) {
                            val first = itemsAdapter.get(0) as Channel
                            onChannelFocused(first)
                            view.findViewById<VerticalGridView>(R.id.live_grid).requestFocus()
                        }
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
        startActivity(Intent(requireContext(), PlaybackActivity::class.java).apply {
            putExtra(PlaybackActivity.EXTRA_LIVE_CHANNEL_ID, channel.id)
            putExtra(PlaybackActivity.EXTRA_TITLE, channel.name)
        })
    }
}
