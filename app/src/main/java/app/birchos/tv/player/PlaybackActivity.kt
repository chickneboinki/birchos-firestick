package app.birchos.tv.player

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.birchos.tv.EndpointPolicy
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.NativeVodStream
import app.birchos.tv.data.ProgressEntry
import app.birchos.tv.data.Session
import app.birchos.tv.data.VodApi
import app.birchos.tv.data.WatchProgress
import java.util.Locale
import java.util.concurrent.TimeUnit

@UnstableApi
class PlaybackActivity : Activity() {
    private var player: ExoPlayer? = null
    private lateinit var root: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var topTitle: TextView
    private lateinit var sourceChips: LinearLayout
    private lateinit var controls: LinearLayout
    private lateinit var playPause: TextView
    private lateinit var timeText: TextView
    private lateinit var seekBar: SeekBar
    private var vodWebView: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var vodId: String? = null
    private var vodType: ContentType? = null
    private var titleText: String = ""
    private var poster: String? = null
    private var progressTicker: Runnable? = null
    private var uiTicker: Runnable? = null
    private var hideControls: Runnable? = null
    private var startupTimeout: Runnable? = null
    private var embedFallback = false
    private var nativeStreams: List<NativeVodStream> = emptyList()
    private var nativeIndex = 0
    private var embedList: List<Pair<String, String>> = emptyList()
    private var embedIndex = 0
    private var released = false
    private var playbackSpeed = 1.0f
    private var controlsVisible = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            buildUi()
            setContentView(root)

            val liveChannelId = intent.getStringExtra(EXTRA_LIVE_CHANNEL_ID)
            vodId = intent.getStringExtra(EXTRA_VOD_ID)
            val vodTypeName = intent.getStringExtra(EXTRA_VOD_TYPE)
            titleText = intent.getStringExtra(EXTRA_TITLE) ?: ""
            poster = intent.getStringExtra(EXTRA_POSTER)
            topTitle.text = titleText.ifBlank { "Now Playing" }

            if (liveChannelId.isNullOrBlank() && vodId.isNullOrBlank()) {
                status.text = "Nothing to play"
                return
            }

            Session.worker.execute {
                when {
                    !liveChannelId.isNullOrBlank() -> playLive(liveChannelId, titleText)
                    !vodId.isNullOrBlank() && !vodTypeName.isNullOrBlank() -> {
                        val type = runCatching { ContentType.valueOf(vodTypeName) }.getOrNull()
                        if (type == null) runOnUiThread { status.text = "Unsupported title type" }
                        else {
                            vodType = type
                            playVod(vodId!!, type, titleText)
                        }
                    }
                    else -> runOnUiThread { status.text = "Nothing to play" }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "onCreate failed", t)
            setContentView(TextView(this).apply {
                text = "Player error:\n${t.message}\n\nPress Back."
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.BLACK)
                setPadding(dp(24), dp(24), dp(24), dp(24))
                textSize = 16f
            })
        }
    }

    private fun gold(): Int = 0xFFE8C15A.toInt()

    private fun chip(label: String, filled: Boolean = false): TextView =
        TextView(this).apply {
            text = label
            setTextColor(if (filled) 0xFF0B0F14.toInt() else Color.WHITE)
            textSize = 12f
            typeface = Typeface.SANS_SERIF
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(if (filled) gold() else 0x66000000)
                setStroke(dp(1), if (filled) gold() else 0x44FFFFFF)
            }
            isFocusable = true
            isClickable = true
        }

    private fun buildUi() {
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isClickable = true
            setOnClickListener { toggleControls() }
        }

        playerView = PlayerView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setBackgroundColor(Color.BLACK)
        }
        root.addView(playerView)

        status = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC000000.toInt())
            setPadding(dp(20), dp(14), dp(20), dp(14))
            textSize = 15f
            text = "Loading…"
        }
        root.addView(status)

        topTitle = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply { topMargin = dp(20); marginEnd = dp(20) }
            setTextColor(0xEEFFFFFF.toInt())
            textSize = 12f
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(0x99000000)
            }
            maxWidth = dp(320)
            maxLines = 1
        }
        root.addView(topTitle)

        sourceChips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                topMargin = dp(20)
                marginStart = dp(20)
                marginEnd = dp(180)
            }
        }
        root.addView(sourceChips)

        // Bottom bar — thin gradient, not a chunky panel
        controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
            setPadding(dp(24), dp(28), dp(24), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xEE000000.toInt(), 0x00000000)
            )
        }

        seekBar = SeekBar(this).apply {
            max = 1000
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            progressDrawable?.setTint(gold())
            thumb?.setTint(gold())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val exo = player ?: return
                    val dur = exo.duration
                    if (dur > 0) exo.seekTo((progress / 1000.0 * dur).toLong())
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { cancelHide() }
                override fun onStopTrackingTouch(sb: SeekBar?) { scheduleHide() }
            })
        }
        controls.addView(seekBar)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        playPause = chip("❚❚", filled = true).apply {
            textSize = 14f
            setOnClickListener {
                val exo = player ?: return@setOnClickListener
                exo.playWhenReady = !exo.playWhenReady
                text = if (exo.playWhenReady) "❚❚" else "▶"
                showControls()
            }
        }
        row.addView(playPause)

        fun spacer(w: Int) = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(w), 1)
        }

        row.addView(spacer(8))
        row.addView(chip("−10").apply {
            setOnClickListener {
                player?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }
                showControls()
            }
        })
        row.addView(spacer(6))
        row.addView(chip("+10").apply {
            setOnClickListener {
                player?.let {
                    val d = it.duration
                    val t = it.currentPosition + 10_000
                    it.seekTo(if (d > 0) t.coerceAtMost(d) else t)
                }
                showControls()
            }
        })

        timeText = TextView(this).apply {
            text = "00:00 / 00:00"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.marginStart = dp(12)
            layoutParams = lp
        }
        row.addView(timeText)

        val flex = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        row.addView(flex)

        row.addView(chip("Servers").apply { setOnClickListener { pickServer(); showControls() } })
        row.addView(spacer(6))
        row.addView(chip("Speed").apply { setOnClickListener { cycleSpeed(); showControls() } })
        row.addView(spacer(6))
        row.addView(chip("Retry").apply {
            setOnClickListener {
                nativeIndex = 0
                embedIndex = 0
                if (nativeStreams.isNotEmpty()) startNextNative(titleText)
                else openFallback(titleText)
                showControls()
            }
        })

        controls.addView(row)
        root.addView(controls)
        playPause.requestFocus()
    }

    private fun pickServer() {
        val items = mutableListOf<String>()
        nativeStreams.forEachIndexed { i, s ->
            items += s.label.ifBlank { "Source ${i + 1}" }
        }
        embedList.forEach { (name, _) -> items += "Embed · $name" }
        if (items.isEmpty()) {
            Toast.makeText(this, "No servers for this title", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Servers")
            .setItems(items.toTypedArray()) { _, which ->
                if (which < nativeStreams.size) {
                    nativeIndex = which
                    startNextNative(titleText)
                } else {
                    embedIndex = which - nativeStreams.size
                    openFallback(titleText, forceIndex = embedIndex)
                }
            }
            .show()
    }

    private fun cycleSpeed() {
        val options = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val idx = options.indexOfFirst { it == playbackSpeed }.let { if (it < 0) 1 else (it + 1) % options.size }
        playbackSpeed = options[idx]
        player?.setPlaybackSpeed(playbackSpeed)
        Toast.makeText(this, "${playbackSpeed}x", Toast.LENGTH_SHORT).show()
    }

    private fun showControls() {
        controls.visibility = View.VISIBLE
        sourceChips.visibility = View.VISIBLE
        topTitle.visibility = View.VISIBLE
        controlsVisible = true
        scheduleHide()
    }

    private fun hideControlsBar() {
        controls.visibility = View.GONE
        sourceChips.visibility = View.GONE
        topTitle.visibility = View.GONE
        controlsVisible = false
    }

    private fun toggleControls() {
        if (controlsVisible) hideControlsBar() else showControls()
    }

    private fun cancelHide() {
        hideControls?.let { main.removeCallbacks(it) }
        hideControls = null
    }

    private fun scheduleHide() {
        cancelHide()
        val r = Runnable { hideControlsBar() }
        hideControls = r
        main.postDelayed(r, 4500)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun fmt(ms: Long): String {
        if (ms <= 0) return "00:00"
        val h = TimeUnit.MILLISECONDS.toHours(ms)
        val m = TimeUnit.MILLISECONDS.toMinutes(ms) % 60
        val s = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun startUiTicker() {
        uiTicker?.let { main.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                val exo = player
                if (exo != null) {
                    val pos = exo.currentPosition.coerceAtLeast(0)
                    val dur = exo.duration.coerceAtLeast(0)
                    timeText.text = "${fmt(pos)} / ${fmt(dur)}"
                    if (dur > 0 && !seekBar.isPressed) {
                        seekBar.progress = ((pos * 1000.0) / dur).toInt().coerceIn(0, 1000)
                    }
                    playPause.text = if (exo.playWhenReady && exo.isPlaying) "❚❚" else "▶"
                }
                main.postDelayed(this, 500)
            }
        }
        uiTicker = tick
        main.post(tick)
    }

    private fun playLive(channelId: String, title: String) {
        runCatching { Session.tvApi.stream(channelId) }
            .onSuccess { stream -> runOnUiThread { startHls(stream.url, stream.headers, title) } }
            .onFailure { error -> runOnUiThread { status.text = error.message ?: "Stream unavailable" } }
    }

    private fun playVod(id: String, type: ContentType, title: String) {
        runOnUiThread { status.text = "Finding sources…" }
        embedList = runCatching { EndpointPolicy.embeds(id, type == ContentType.MOVIE) }.getOrDefault(emptyList())
        val streams = runCatching { VodApi.resolve(id, type == ContentType.MOVIE) }.getOrElse {
            Log.e(TAG, "VodApi.resolve failed", it)
            emptyList()
        }
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            nativeStreams = streams
            nativeIndex = 0
            embedIndex = 0
            bindSourceChips()
            when {
                streams.isNotEmpty() -> startNextNative(title)
                embedList.isNotEmpty() -> openFallback(title)
                else -> status.text = "No streams for this title yet.\nTry another title or press Back."
            }
        }
    }

    private fun bindSourceChips() {
        sourceChips.removeAllViews()
        nativeStreams.take(4).forEachIndexed { index, stream ->
            val short = stream.label.substringBefore(" · ").ifBlank { "S${index + 1}" }
            val pill = chip(short, filled = index == 0).apply {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                if (index > 0) lp.marginStart = dp(6)
                layoutParams = lp
                setOnClickListener {
                    nativeIndex = index
                    startNextNative(titleText)
                    showControls()
                }
            }
            sourceChips.addView(pill)
        }
    }

    private fun startNextNative(title: String) {
        val stream = nativeStreams.getOrNull(nativeIndex++)
        if (stream == null) openFallback(title)
        else startHls(stream.url, emptyMap(), title, stream.mimeType)
    }

    private fun cancelStartupTimeout() {
        startupTimeout?.let { main.removeCallbacks(it) }
        startupTimeout = null
    }

    private fun openFallback(title: String, forceIndex: Int? = null) {
        cancelStartupTimeout()
        releasePlayerOnly()
        embedFallback = true
        if (forceIndex != null) embedIndex = forceIndex
        val next = embedList.getOrNull(embedIndex++)
        if (next == null) {
            status.visibility = View.VISIBLE
            status.text = "$title\nNo working sources.\nMenu = try servers · Back = exit"
            return
        }
        val (name, url) = next
        status.text = "Trying $name…"
        status.visibility = View.VISIBLE
        startEmbed(url, title, name)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startEmbed(url: String, title: String, providerName: String) {
        if (isFinishing) return
        playerView.visibility = View.GONE

        var web = vodWebView
        if (web == null) {
            web = WebView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(Color.BLACK)
            }
            root.addView(web, 1)
            vodWebView = web
        }
        web.visibility = View.VISIBLE
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        }
        web.webChromeClient = WebChromeClient()
        var failedLoad = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                return !EndpointPolicy.allowedEmbedNavigation(request.url.toString())
            }
            override fun onPageFinished(view: WebView, loadedUrl: String) {
                if (!failedLoad) {
                    status.visibility = View.GONE
                    view.evaluateJavascript(
                        "document.querySelectorAll('video').forEach(function(v){v.play().catch(function(){});});",
                        null
                    )
                    showControls()
                }
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    failedLoad = true
                    // Auto-advance to next embed provider
                    main.post { openFallback(title) }
                }
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = "Loading $providerName…"
        status.visibility = View.VISIBLE
        web.loadUrl(url)
        web.requestFocus()
    }

    private fun startHls(
        url: String,
        headers: Map<String, String>,
        title: String,
        mimeType: String = MimeTypes.APPLICATION_M3U8
    ) {
        cancelStartupTimeout()
        releasePlayerOnly()
        embedFallback = false
        vodWebView?.stopLoading()
        vodWebView?.visibility = View.GONE
        if (isFinishing) return
        playerView.visibility = View.VISIBLE
        released = false

        try {
            val http = DefaultHttpDataSource.Factory()
                .setDefaultRequestProperties(headers)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12_000)
                .setReadTimeoutMs(15_000)
            val exo = ExoPlayer.Builder(this)
                .setMediaSourceFactory(DefaultMediaSourceFactory(http))
                .build()
            player = exo
            playerView.player = exo
            exo.setPlaybackSpeed(playbackSpeed)

            exo.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "playback error ${error.errorCodeName}", error)
                    status.visibility = View.VISIBLE
                    if (vodId != null && !embedFallback) startNextNative(title)
                    else status.text = "Cannot play (${error.errorCodeName})"
                }
                override fun onPlaybackStateChanged(state: Int) {
                    when (state) {
                        Player.STATE_BUFFERING -> {
                            status.visibility = View.VISIBLE
                            status.text = "Buffering…"
                        }
                        Player.STATE_READY -> {
                            cancelStartupTimeout()
                            status.visibility = View.GONE
                            startProgressTicker()
                            startUiTicker()
                            showControls()
                            playPause.requestFocus()
                        }
                        Player.STATE_ENDED -> {
                            status.visibility = View.VISIBLE
                            status.text = "Stream ended"
                            persistProgress(exo.duration.coerceAtLeast(0), exo.duration.coerceAtLeast(0))
                        }
                        else -> {
                            status.visibility = View.VISIBLE
                            status.text = "Connecting…"
                        }
                    }
                }
            })

            exo.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(mimeType).build())
            val saved = WatchProgress.load(this).firstOrNull { it.id == vodId && it.type == vodType }
            if (saved != null && saved.positionMs > 5_000 && saved.durationMs > 0 &&
                saved.positionMs < saved.durationMs - 10_000
            ) {
                exo.seekTo(saved.positionMs)
            }
            val timeout = Runnable {
                if (vodId != null && player === exo && exo.playbackState != Player.STATE_READY) {
                    startNextNative(title)
                }
            }
            startupTimeout = timeout
            main.postDelayed(timeout, 18_000)
            exo.prepare()
            exo.playWhenReady = true
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (t: Throwable) {
            Log.e(TAG, "startHls failed", t)
            status.visibility = View.VISIBLE
            status.text = "Player error: ${t.message}"
            if (vodId != null) openFallback(title)
        }
    }

    private fun startProgressTicker() {
        progressTicker?.let { main.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                val exo = player ?: return
                if (exo.isPlaying) {
                    persistProgress(exo.currentPosition.coerceAtLeast(0), exo.duration.coerceAtLeast(0))
                }
                main.postDelayed(this, 8_000)
            }
        }
        progressTicker = tick
        main.postDelayed(tick, 8_000)
    }

    private fun persistProgress(positionMs: Long, durationMs: Long) {
        val id = vodId ?: return
        val type = vodType ?: return
        WatchProgress.save(
            this,
            ProgressEntry(
                id = id, type = type, title = titleText, poster = poster,
                positionMs = positionMs, durationMs = durationMs,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                    if (!controlsVisible) { showControls(); return true }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    player?.let {
                        it.playWhenReady = !it.playWhenReady
                        playPause.text = if (it.playWhenReady) "❚❚" else "▶"
                    }
                    showControls()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { player?.play(); showControls(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { player?.pause(); showControls(); return true }
                KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_BACK -> { finish(); return true }
                KeyEvent.KEYCODE_MENU -> { pickServer(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        vodWebView?.onPause()
        player?.pause()
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        vodWebView?.onResume()
        player?.play()
    }

    private fun releasePlayerOnly() {
        cancelStartupTimeout()
        progressTicker?.let { main.removeCallbacks(it) }
        progressTicker = null
        uiTicker?.let { main.removeCallbacks(it) }
        uiTicker = null
        player?.let {
            persistProgress(it.currentPosition.coerceAtLeast(0), it.duration.coerceAtLeast(0))
            playerView.player = null
            it.release()
        }
        player = null
    }

    private fun releaseAll() {
        if (released) return
        released = true
        cancelHide()
        releasePlayerOnly()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        vodWebView?.apply { stopLoading(); loadUrl("about:blank"); destroy() }
        vodWebView = null
        releaseAll()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BirchPlayback"
        const val EXTRA_LIVE_CHANNEL_ID = "live_channel_id"
        const val EXTRA_VOD_ID = "vod_id"
        const val EXTRA_VOD_TYPE = "vod_type"
        const val EXTRA_TITLE = "title"
        const val EXTRA_POSTER = "poster"
    }
}
