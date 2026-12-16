package app.birchos.tv.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.birchos.tv.R
import app.birchos.tv.data.Channel
import app.birchos.tv.data.Program
import app.birchos.tv.data.Session
import app.birchos.tv.player.PlaybackActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Live TV as a TV-guide grid: detail header on top, category column on the left,
 * channel cells + time-aligned program blocks (2 hour window) on the right.
 */
class LiveTvFragment(private val sports: Boolean = false) : Fragment(R.layout.fragment_live_tv) {
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4)
    private val channels = mutableListOf<Channel>()
    private val epg = ConcurrentHashMap<String, List<Program>>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private var category = if (sports) "Sports" else "All"
    private var generation = 0
    private var offset = 0
    private var loadingMore = false
    private var hasMore = true
    private var categoriesBuilt = false
    private var windowStart = 0L
    private lateinit var adapter: GuideAdapter
    private val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
    private var clockTick: Runnable? = null

    private val palette = intArrayOf(0xFF5B4A9E.toInt(), 0xFFB23A48.toInt(), 0xFF2F6DB5.toInt(), 0xFF2E8B6A.toInt(), 0xFF9C5A1E.toInt(), 0xFF7A3E9D.toInt())

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Int) = dp(v.toFloat())

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val now = System.currentTimeMillis()
        windowStart = now - now % (30 * 60_000L)

        // Time header (aligned with the program lane)
        val times = view.findViewById<LinearLayout>(R.id.guide_times)
        times.addView(View(requireContext()), LinearLayout.LayoutParams(dp(CHAN_W + 6), 1))
        for (i in 0 until WINDOW_MIN / 30) {
            times.addView(TextView(requireContext()).apply {
                text = timeFmt.format(Date(windowStart + i * 30 * 60_000L))
                setTextColor(if (i == 0) Color.WHITE else 0xFFB8B4CC.toInt())
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(dp(30 * DP_PER_MIN), LinearLayout.LayoutParams.WRAP_CONTENT)
            })
        }

        adapter = GuideAdapter()
        val list = view.findViewById<RecyclerView>(R.id.guide_list)
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter
        list.itemAnimator = null
        list.setItemViewCacheSize(8)

        view.findViewById<View>(R.id.guide_cats).visibility = if (sports) View.GONE else View.VISIBLE
        updateClock(view)
        load(view, reset = true)
    }

    override fun onDestroyView() {
        clockTick?.let { main.removeCallbacks(it) }
        super.onDestroyView()
    }

    private fun updateClock(view: View) {
        val clock = view.findViewById<TextView>(R.id.guide_clock)
        val tick = object : Runnable {
            override fun run() {
                if (!isAdded) return
                clock.text = timeFmt.format(Date())
                main.postDelayed(this, 30_000)
            }
        }
        clockTick = tick
        tick.run()
    }

    // ---------- header ----------

    private fun showProgram(ch: Channel, p: Program?) {
        val v = view ?: return
        val color = palette[Math.floorMod(ch.name.hashCode(), palette.size)]
        v.findViewById<TextView>(R.id.guide_badge).apply {
            text = ch.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            background = GradientDrawable().apply { cornerRadius = dp(10f).toFloat(); setColor(color) }
        }
        v.findViewById<TextView>(R.id.guide_title).text = p?.title ?: ch.name
        val now = System.currentTimeMillis()
        @Suppress("NAME_SHADOWING")
        val p = p ?: epg[ch.id]?.firstOrNull { it.start <= now && it.end > now }
        val live = p == null || (p.start <= now && p.end > now)
        v.findViewById<TextView>(R.id.guide_sub).text =
            if (p != null) "${ch.name}  ·  ${timeFmt.format(Date(p.start))} – ${timeFmt.format(Date(p.end))}" else ch.name
        val chips = v.findViewById<LinearLayout>(R.id.guide_chips)
        chips.removeAllViews()
        if (live) chips.addView(chip("LIVE", 0xFFE03A3A.toInt(), Color.WHITE))
        if (live && p != null) chips.addView(chip("${(p.end - now) / 60_000} min left", 0xFF353A42.toInt(), Color.WHITE))
        if (ch.category.isNotBlank()) chips.addView(chip(ch.category, 0xFF3A3470.toInt(), Color.WHITE))
        v.findViewById<TextView>(R.id.guide_desc).text = ch.availability.ifBlank { "Live broadcast" }
    }

    private fun chip(text: String, bg: Int, fg: Int) = TextView(requireContext()).apply {
        this.text = text
        setTextColor(fg)
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(10), dp(3), dp(10), dp(3))
        background = GradientDrawable().apply { cornerRadius = dp(4f).toFloat(); setColor(bg) }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8) }
    }

    // ---------- categories ----------

    private fun buildCategories(view: View, categories: List<String>) {
        if (sports || categoriesBuilt || categories.isEmpty()) return
        categoriesBuilt = true
        val box = view.findViewById<LinearLayout>(R.id.guide_cats)
        box.removeAllViews()
        val names = listOf("All") + categories.filter { it != "All" }.take(10)
        fun restyle() {
            for (i in 0 until box.childCount) {
                val tv = box.getChildAt(i) as TextView
                val sel = names[i] == category
                paintPill(tv, sel, tv.isFocused)
            }
        }
        names.forEach { name ->
            box.addView(TextView(requireContext()).apply {
                text = if (name == "All") "All Channels" else name
                textSize = 14f
                isFocusable = true
                setPadding(dp(18), dp(7), dp(18), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(10) }
                setOnFocusChangeListener { v, has -> paintPill(v as TextView, name == category, has) }
                setOnClickListener { category = name; restyle(); load(view, reset = true) }
            })
        }
        restyle()
    }

    private fun paintPill(tv: TextView, selected: Boolean, focused: Boolean) {
        val filled = selected || focused
        tv.setTextColor(if (filled) 0xFF14171C.toInt() else Color.WHITE)
        tv.background = GradientDrawable().apply {
            cornerRadius = dp(40f).toFloat()
            setColor(if (focused) 0xFFE8C15A.toInt() else if (selected) 0xFFF2F2F2.toInt() else Color.TRANSPARENT)
            setStroke(dp(1), 0xFFB9BEC6.toInt())
        }
    }

    // ---------- data ----------

    private fun load(view: View, reset: Boolean) {
        if (!Session.isConnected) return
        val status = view.findViewById<TextView>(R.id.live_status)
        if (reset) {
            status.text = resources.getString(R.string.loading)
            status.visibility = View.VISIBLE
            val old = channels.size
            channels.clear()
            adapter.notifyItemRangeRemoved(0, old)
            offset = 0
            hasMore = true
        }
        loadingMore = true
        val request = ++generation
        val pageOffset = offset
        val cat = category
        Session.worker.execute {
            runCatching { Session.tvApi.catalog("", cat, pageOffset) }
                .onSuccess { page ->
                    main.post {
                        if (request != generation || !isAdded) return@post
                        val start = channels.size
                        channels.addAll(page.channels)
                        adapter.notifyItemRangeInserted(start, page.channels.size)
                        offset += page.channels.size
                        hasMore = page.channels.isNotEmpty()
                        status.visibility = if (channels.isEmpty()) View.VISIBLE else View.GONE
                        if (channels.isEmpty()) status.text = "No channels in this category"
                        buildCategories(view, page.categories)
                        if (start == 0 && channels.isNotEmpty()) showProgram(channels[0], null)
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

    private fun fetchEpg(channel: Channel) {
        if (epg.containsKey(channel.id) || !pending.add(channel.id)) return
        pool.execute {
            val programs = runCatching { Session.tvApi.programs(channel.id) }.getOrDefault(emptyList())
            epg[channel.id] = programs
            pending.remove(channel.id)
            main.post {
                if (!isAdded) return@post
                val idx = channels.indexOfFirst { it.id == channel.id }
                if (idx >= 0) adapter.notifyItemChanged(idx)
            }
        }
    }

    private fun tune(channel: Channel) {
        startActivity(Intent(requireContext(), PlaybackActivity::class.java).apply {
            putExtra(PlaybackActivity.EXTRA_LIVE_CHANNEL_ID, channel.id)
            putExtra(PlaybackActivity.EXTRA_TITLE, channel.name)
        })
    }

    // ---------- guide rows ----------

    private inner class GuideAdapter : RecyclerView.Adapter<GuideAdapter.VH>() {
        inner class VH(val row: LinearLayout, val chan: TextView, val lane: FrameLayout) : RecyclerView.ViewHolder(row)

        override fun getItemCount() = channels.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, dp(ROW_H + 6))
            }
            val chan = TextView(ctx).apply {
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 2
                setPadding(dp(8), 0, dp(8), 0)
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(dp(CHAN_W), dp(ROW_H)).apply { marginEnd = dp(6); topMargin = dp(3) }
            }
            val lane = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(WINDOW_MIN * DP_PER_MIN), dp(ROW_H)).apply { topMargin = dp(3) }
                clipChildren = false
            }
            row.addView(chan)
            row.addView(lane)
            return VH(row, chan, lane)
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val ch = channels[position]
            val color = palette[Math.floorMod(ch.name.hashCode(), palette.size)]
            h.chan.text = ch.name
            h.chan.background = cellBg(color, false)
            h.chan.setOnFocusChangeListener { v, has ->
                v.background = cellBg(color, has)
                pop(v, has)
                if (has) showProgram(ch, null)
            }
            h.chan.setOnClickListener { tune(ch) }

            h.lane.removeAllViews()
            val programs = epg[ch.id]
            if (programs == null) {
                fetchEpg(ch)
                h.lane.addView(programCell(ch, null, "Loading guide…", 0L, WINDOW_MIN * 60_000L))
            } else {
                val end = windowStart + WINDOW_MIN * 60_000L
                val visible = programs.filter { it.end > windowStart && it.start < end }
                if (visible.isEmpty()) {
                    h.lane.addView(programCell(ch, null, "${ch.name} · Live", 0L, WINDOW_MIN * 60_000L))
                } else {
                    visible.forEach { p ->
                        val s = maxOf(p.start, windowStart)
                        val e = minOf(p.end, end)
                        h.lane.addView(programCell(ch, p, p.title, s - windowStart, e - s))
                    }
                }
            }
            if (hasMore && !loadingMore && position >= channels.size - 6) view?.let { load(it, reset = false) }
        }

        private fun programCell(ch: Channel, p: Program?, title: String, offsetMs: Long, lengthMs: Long): View {
            val now = System.currentTimeMillis()
            val airing = p == null || (p.start <= now && p.end > now)
            val leftPx = dp(offsetMs / 60_000f * DP_PER_MIN)
            val widthPx = (dp(lengthMs / 60_000f * DP_PER_MIN) - dp(4)).coerceAtLeast(dp(36))
            val base = if (airing) 0xFF4B515A.toInt() else 0xFF353A42.toInt()
            return TextView(requireContext()).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 15f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(12), 0, dp(8), 0)
                isFocusable = true
                background = cellBg(base, false)
                layoutParams = FrameLayout.LayoutParams(widthPx, dp(ROW_H)).apply { leftMargin = leftPx }
                setOnFocusChangeListener { v, has ->
                    v.background = cellBg(if (has) 0xFFF2F2F2.toInt() else base, has)
                    (v as TextView).setTextColor(if (has) 0xFF14171C.toInt() else Color.WHITE)
                    pop(v, has)
                    if (has) showProgram(ch, p)
                }
                setOnClickListener { tune(ch) }
            }
        }

        private fun cellBg(color: Int, focused: Boolean) = GradientDrawable().apply {
            cornerRadius = dp(6f).toFloat()
            setColor(color)
            if (focused) setStroke(dp(2), Color.WHITE)
        }

        private fun pop(v: View, has: Boolean) {
            val s = if (has) 1.04f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(140).setInterpolator(DecelerateInterpolator()).start()
            if (has) v.bringToFront()
        }
    }

    companion object {
        private const val ROW_H = 60
        private const val CHAN_W = 118
        private const val DP_PER_MIN = 6       // 30 minutes = 180dp
        private const val WINDOW_MIN = 120     // 2 hour visible window
    }
}
