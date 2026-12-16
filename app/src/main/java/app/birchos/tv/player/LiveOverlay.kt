package app.birchos.tv.player

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import app.birchos.tv.data.Channel
import app.birchos.tv.data.Program
import app.birchos.tv.data.Session
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** On-screen info and channel strip for live TV. */
class LiveOverlay(
    private val activity: Activity,
    root: FrameLayout,
    private val onTune: (Channel) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newSingleThreadExecutor()
    private val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
    private var channels: List<Channel> = emptyList()
    private var currentId = ""
    private val hideTask = Runnable { hide() }

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private fun label(size: Float, color: Int = Color.WHITE) = TextView(activity).apply {
        textSize = size
        setTextColor(color)
        maxLines = 1
    }

    private fun box(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private val panel = FrameLayout(activity)
    private val channelName = label(16f)
    private val clock = label(16f)
    private val timing = label(13f)
    private val title = label(24f)
    private val detail = label(13f, 0xFFD0D3D8.toInt()).apply { visibility = View.GONE }
    private val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        progressTintList = android.content.res.ColorStateList.valueOf(0xFFE03A3A.toInt())
    }
    private val strip = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
    private val channelsButton = pill("Channels") {
        strip.findViewWithTag<View>(currentId)?.requestFocus()
    }

    val isShowing: Boolean get() = panel.visibility == View.VISIBLE

    init {
        val top = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(36), dp(24), dp(36), 0)
        }
        top.addView(channelName, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(clock)

        val bottom = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(36), dp(48), dp(36), dp(20))
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xF0000000.toInt(), 0xB0000000.toInt(), 0)
            )
        }
        bottom.addView(timing)
        bottom.addView(title)
        bottom.addView(detail)
        bottom.addView(progress, LinearLayout.LayoutParams(-1, dp(12)))
        val buttons = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(channelsButton)
        buttons.addView(pill("Info") {
            detail.visibility = if (detail.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        })
        bottom.addView(buttons, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
        val scroller = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }
        bottom.addView(scroller, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        panel.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        panel.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        panel.visibility = View.GONE
        root.addView(panel, FrameLayout.LayoutParams(-1, -1))

        pool.execute {
            val list = runCatching { Session.tvApi.catalog("", "All", 0).channels }.getOrDefault(emptyList())
            main.post {
                channels = list
                buildStrip()
            }
        }
    }

    private fun pill(text: String, onClick: () -> Unit): TextView = label(14f).apply {
        this.text = text
        isFocusable = true
        isClickable = true
        setPadding(dp(20), dp(7), dp(20), dp(7))
        background = box(0x66888888, 40)
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(10) }
        setOnFocusChangeListener { _, has ->
            background = box(if (has) 0xFFF2F2F2.toInt() else 0x66888888, 40)
            setTextColor(if (has) 0xFF14171C.toInt() else Color.WHITE)
        }
        setOnClickListener { onClick() }
    }

    private fun buildStrip() {
        strip.removeAllViews()
        channels.forEach { channel ->
            val card = label(14f).apply {
                text = channel.name
                tag = channel.id
                gravity = Gravity.CENTER
                maxLines = 2
                isFocusable = true
                isClickable = true
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = box(0xFF353A42.toInt(), 8)
                setOnFocusChangeListener { v, has ->
                    v.background = box(if (has) 0xFF5A616B.toInt() else 0xFF353A42.toInt(), 8).apply {
                        if (has) setStroke(dp(3), Color.WHITE)
                    }
                }
                setOnClickListener { onTune(channel) }
            }
            strip.addView(card, LinearLayout.LayoutParams(dp(150), dp(64)).apply { marginEnd = dp(8) })
        }
    }

    fun show(id: String, name: String) {
        currentId = id
        channelName.text = name
        title.text = name
        timing.text = "● LIVE"
        detail.text = channels.firstOrNull { it.id == id }?.availability.orEmpty()
        progress.progress = 0
        reveal()
        pool.execute {
            val programs: List<Program> = runCatching { Session.tvApi.programs(id) }.getOrDefault(emptyList())
            main.post {
                if (currentId != id) return@post
                val now = System.currentTimeMillis()
                val p = programs.firstOrNull { it.start <= now && it.end > now } ?: return@post
                title.text = p.title
                timing.text = "● LIVE   ${timeFmt.format(Date(p.start))} – ${timeFmt.format(Date(p.end))}  •  ${(p.end - now) / 60_000} min left"
                progress.progress = ((now - p.start) * 1000 / (p.end - p.start)).toInt()
            }
        }
    }

    private fun reveal() {
        clock.text = timeFmt.format(Date())
        if (!isShowing) {
            panel.visibility = View.VISIBLE
            channelsButton.requestFocus()
        }
        main.removeCallbacks(hideTask)
        main.postDelayed(hideTask, 8_000)
    }

    private fun hide() {
        panel.visibility = View.GONE
    }

    private fun step(by: Int) {
        if (channels.isEmpty()) return
        val index = channels.indexOfFirst { it.id == currentId }
        onTune(channels[Math.floorMod(index + by, channels.size)])
    }

    /** Returns true when the key was fully handled here. */
    fun handleKey(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_CHANNEL_DOWN) {
            if (down) step(if (code == KeyEvent.KEYCODE_CHANNEL_UP) 1 else -1)
            return true
        }
        if (code == KeyEvent.KEYCODE_BACK && isShowing) {
            if (down) hide()
            return true
        }
        val navigation = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT ||
            code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
        if (navigation && down) {
            val wasHidden = !isShowing
            reveal()
            return wasHidden
        }
        return false
    }

    fun release() {
        main.removeCallbacks(hideTask)
        pool.shutdownNow()
    }
}
