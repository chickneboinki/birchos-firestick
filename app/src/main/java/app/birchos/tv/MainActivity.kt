package app.birchos.tv

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import java.util.concurrent.Executors

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private var generation = 0
    private lateinit var api: TvApi
    private var player: ExoPlayer? = null
    private var playing = -1
    private var showInfo: (() -> Unit)? = null
    private var channels: List<Channel> = emptyList()
    private var epg: Map<String, NowNext> = emptyMap()
    private var categories: List<String> = listOf("All")
    private var category = "All"
    private var query = ""
    private val accent = 0xffe50914.toInt()
    private val bg = 0xff07090f.toInt()
    private val card = 0xff151a24.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = TvApi(EndpointPolicy.origin(BuildConfig.BASE_URL))
        guide()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, stroke: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = dp(10).toFloat(); if (stroke != 0) setStroke(dp(3), stroke) }
    private fun text(t: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun focusStyle(v: View, base: Int) {
        v.background = rounded(base)
        v.setOnFocusChangeListener { view, has -> view.background = rounded(if (has) 0xff222a38.toInt() else base, if (has) accent else 0); view.scaleX = if (has) 1.02f else 1f; view.scaleY = view.scaleX }
    }
    private fun chip(label: String, selected: Boolean, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 15f; setTextColor(Color.WHITE); setPadding(dp(16), dp(8), dp(16), dp(8)); isFocusable = true; isClickable = true
        focusStyle(this, if (selected) accent else card); setOnClickListener { action() }
    }

    private fun guide(focusIndex: Int = 0) {
        generation++
        releasePlayer()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(dp(32), dp(20), dp(32), dp(12)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(text("BirchOS", 26f, accent, true))
        top.addView(text("  Live TV", 26f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        val search = EditText(this).apply { hint = "Search channels"; setText(query); setTextColor(Color.WHITE); setHintTextColor(0xff8892a6.toInt()); setSingleLine(true); textSize = 15f; setPadding(dp(14), dp(8), dp(14), dp(8)); background = rounded(card)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { v, _, _ -> query = v.text.toString().take(160); guide(); true } }
        top.addView(search, LinearLayout.LayoutParams(dp(320), -2))
        root.addView(top)
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        categories.forEach { c -> chips.addView(chip(c, c == category) { category = c; guide() }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) }) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(14), 0, dp(10)) })
        val status = text("Loading channels…", 14f, 0xff8892a6.toInt())
        root.addView(status)
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(rows) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        val request = generation
        worker.execute {
            try {
                val catalog = api.catalog(query, category, 0)
                val schedule = try { api.guide(catalog.channels.map { it.id }) } catch (_: Exception) { emptyMap() }
                runOnUiThread {
                    if (request != generation || isDestroyed) return@runOnUiThread
                    channels = catalog.channels; epg = schedule
                    if (categories != catalog.categories && catalog.categories.isNotEmpty()) { categories = catalog.categories; guide(focusIndex); return@runOnUiThread }
                    status.text = if (channels.isEmpty()) "No matching channels" else "${channels.size} channels · press OK to watch"
                    channels.forEachIndexed { index, ch -> rows.addView(row(ch, index), LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }) }
                    if (rows.childCount > 0) rows.getChildAt(focusIndex.coerceIn(0, rows.childCount - 1)).requestFocus() else search.requestFocus()
                }
            } catch (error: Exception) {
                runOnUiThread { if (request == generation && !isDestroyed) { status.text = "Couldn't load channels. Check your internet."; rows.addView(chip("Retry", true) { guide() }); rows.getChildAt(0).requestFocus() } }
            }
        }
    }

    private fun row(ch: Channel, index: Int): View {
        val info = epg[ch.id]
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12)); isFocusable = true; isClickable = true }
        focusStyle(row, card)
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(ch.name, 18f, Color.WHITE, true))
        left.addView(text(ch.category, 13f, 0xff8892a6.toInt()))
        row.addView(left, LinearLayout.LayoutParams(dp(260), -2))
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val nowTitle = info?.now ?: ""
        val nextTitle = info?.next ?: ""
        mid.addView(text(if (nowTitle.isBlank()) "Live" else "Now · $nowTitle", 17f))
        if (nowTitle.isNotBlank()) mid.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = info?.progress ?: 0; progressTintList = android.content.res.ColorStateList.valueOf(accent) }, LinearLayout.LayoutParams(-1, dp(6)).apply { setMargins(0, dp(6), 0, dp(4)) })
        if (nextTitle.isNotBlank()) mid.addView(text(nextTitle, 13f, 0xff8892a6.toInt()))
        row.addView(mid, LinearLayout.LayoutParams(0, -2, 1f))
        row.setOnClickListener { watch(index) }
        return row
    }

    private fun watch(index: Int) {
        if (channels.isEmpty()) return
        generation++
        releasePlayer()
        playing = ((index % channels.size) + channels.size) % channels.size
        val ch = channels[playing]
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val view = PlayerView(this).apply { keepScreenOn = true; useController = false; setShutterBackgroundColor(Color.BLACK) }
        frame.addView(view, FrameLayout.LayoutParams(-1, -1))
        val bar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(32), dp(20), dp(32), dp(24))
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xee000000.toInt(), 0x00000000)) }
        val nowTitle = epg[ch.id]?.now ?: ""
        val hint = text("◀ ▶ change channel  ·  Back for guide", 13f, 0xffaab2c0.toInt())
        bar.addView(text("${playing + 1}  ${ch.name}", 24f, Color.WHITE, true))
        bar.addView(text(if (nowTitle.isBlank()) ch.category else "Now · $nowTitle", 17f))
        bar.addView(hint)
        frame.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(frame)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val showBar: () -> Unit = { bar.visibility = View.VISIBLE; ui.removeCallbacksAndMessages(null); ui.postDelayed({ bar.visibility = View.GONE }, 5000) }
        showInfo = showBar
        showBar()
        val request = generation
        worker.execute {
            try {
                val stream = api.stream(ch.id)
                runOnUiThread {
                    if (request != generation || isDestroyed) return@runOnUiThread
                    val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(stream.headers).setAllowCrossProtocolRedirects(false)
                    val exo = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
                    player = exo; view.player = exo
                    exo.addListener(object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) { hint.text = "This channel isn't playing right now — press ▶ for the next one"; ui.removeCallbacksAndMessages(null); bar.visibility = View.VISIBLE }
                        override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_BUFFERING) hint.text = "Loading…" else if (state == Player.STATE_READY) hint.text = "◀ ▶ change channel  ·  Back for guide" }
                    })
                    exo.setMediaItem(MediaItem.Builder().setUri(stream.url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
                    exo.prepare(); exo.playWhenReady = true
                }
            } catch (_: Exception) {
                runOnUiThread { if (request == generation && !isDestroyed) { hint.text = "This channel isn't available — press ▶ for the next one"; ui.removeCallbacksAndMessages(null); bar.visibility = View.VISIBLE } }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (playing >= 0) {
            val handled = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_BACK -> true
                else -> false
            }
            if (handled && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> watch(playing + 1)
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> watch(playing - 1)
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> player?.let { it.playWhenReady = !it.playWhenReady }
                    KeyEvent.KEYCODE_BACK -> guide(playing)
                    else -> showInfo?.invoke()
                }
            }
            if (handled) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun releasePlayer() {
        playing = -1
        showInfo = null
        ui.removeCallbacksAndMessages(null)
        player?.release(); player = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    override fun onStop() { val was = playing; generation++; releasePlayer(); super.onStop(); if (was >= 0 && !isFinishing) guide(was) }
    override fun onDestroy() { generation++; worker.shutdownNow(); releasePlayer(); super.onDestroy() }
}
