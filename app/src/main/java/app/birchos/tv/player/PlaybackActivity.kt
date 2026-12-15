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
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.birchos.tv.EndpointPolicy
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.NativeVodStream
import app.birchos.tv.data.ProgressEntry
import app.birchos.tv.data.Session
import app.birchos.tv.data.VodApi
import app.birchos.tv.data.VodSubtitle
import app.birchos.tv.data.WatchProgress
import java.util.Locale
import java.util.concurrent.TimeUnit

@UnstableApi
class PlaybackActivity : Activity() {
    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private lateinit var root: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var titleLabel: TextView
    private lateinit var controls: LinearLayout
    private lateinit var btnPlay: TextView
    private lateinit var btnRew: TextView
    private lateinit var btnFwd: TextView
    private lateinit var btnServers: TextView
    private lateinit var btnQuality: TextView
    private lateinit var btnLang: TextView
    private lateinit var btnCaptions: TextView
    private lateinit var timePos: TextView
    private lateinit var timeDur: TextView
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
    private var currentSubs: List<VodSubtitle> = emptyList()
    private var captionsOn = false
    private var released = false
    private var controlsVisible = false
    private var isPaused = false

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
            titleLabel.text = titleText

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

    private fun focusBg(focused: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (focused) 0x33FFFFFF else Color.TRANSPARENT)
            setStroke(if (focused) dp(2) else 0, Color.WHITE)
        }

    private fun iconBtn(label: String): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(44)
            ).apply { marginStart = dp(4); marginEnd = dp(4) }
            background = focusBg(false)
            setOnFocusChangeListener { v, has ->
                v.background = focusBg(has)
                if (has) showControls()
            }
        }

    private fun buildUi() {
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = false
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
            isFocusable = false
            isFocusableInTouchMode = false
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

        titleLabel = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply {
                topMargin = dp(36)
                marginStart = dp(40)
                marginEnd = dp(40)
            }
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            maxLines = 2
        }
        root.addView(titleLabel)

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
            setPadding(dp(28), dp(28), dp(28), dp(24))
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xF0000000.toInt(), 0x00000000)
            )
            visibility = View.GONE
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }

        val icons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        btnServers = iconBtn("Servers").apply {
            setOnClickListener { pickServer(); showControls() }
        }
        btnQuality = iconBtn("Quality").apply {
            setOnClickListener { pickQuality(); showControls() }
        }
        btnLang = iconBtn("Language").apply {
            setOnClickListener { pickLanguage(); showControls() }
        }
        btnCaptions = iconBtn("CC").apply {
            setOnClickListener { pickCaptions(); showControls() }
        }
        btnRew = iconBtn("−10").apply {
            setOnClickListener { seekBy(-10_000); showControls() }
        }
        btnPlay = iconBtn("❚❚").apply {
            textSize = 16f
            setOnClickListener { togglePlayPause() }
        }
        btnFwd = iconBtn("+10").apply {
            setOnClickListener { seekBy(10_000); showControls() }
        }

        icons.addView(btnServers)
        icons.addView(btnQuality)
        icons.addView(btnLang)
        icons.addView(btnCaptions)
        icons.addView(btnRew)
        icons.addView(btnPlay)
        icons.addView(btnFwd)
        controls.addView(icons)

        val progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        timePos = TextView(this).apply {
            text = "0:00"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
        }
        progressRow.addView(timePos)

        seekBar = SeekBar(this).apply {
            max = 1000
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = dp(12)
            lp.marginEnd = dp(12)
            layoutParams = lp
            progressDrawable?.setTint(Color.WHITE)
            thumb?.setTint(Color.WHITE)
            isFocusable = true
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
        progressRow.addView(seekBar)

        timeDur = TextView(this).apply {
            text = "0:00"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
        }
        progressRow.addView(timeDur)
        controls.addView(progressRow)
        root.addView(controls)
    }

    private fun seekBy(deltaMs: Long) {
        val exo = player ?: return
        val d = exo.duration
        val t = exo.currentPosition + deltaMs
        exo.seekTo(
            when {
                t < 0 -> 0
                d > 0 -> t.coerceAtMost(d)
                else -> t
            }
        )
    }

    private fun togglePlayPause() {
        val exo = player ?: return
        exo.playWhenReady = !exo.playWhenReady
        isPaused = !exo.playWhenReady
        btnPlay.text = if (exo.playWhenReady) "❚❚" else "▶"
        updateTitleVisibility()
        showControls()
    }

    private fun updateTitleVisibility() {
        titleLabel.visibility = if (isPaused && controlsVisible) View.VISIBLE else View.GONE
    }

    private fun pickServer() {
        val items = mutableListOf<String>()
        nativeStreams.forEachIndexed { i, s -> items += s.label.ifBlank { "Source ${i + 1}" } }
        embedList.forEach { (name, _) -> items += "Embed · $name" }
        if (items.isEmpty()) {
            Toast.makeText(this, "No servers", Toast.LENGTH_SHORT).show()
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

    private fun pickQuality() {
        val qualities = nativeStreams.map { it.quality.ifBlank { it.label } }.filter { it.isNotBlank() }.distinct()
        if (qualities.isEmpty()) {
            Toast.makeText(this, "Quality follows selected server", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Quality")
            .setItems(qualities.toTypedArray()) { _, which ->
                val q = qualities[which]
                val idx = nativeStreams.indexOfFirst { it.quality == q || it.label.contains(q) }
                if (idx >= 0) {
                    nativeIndex = idx
                    startNextNative(titleText)
                }
            }
            .show()
    }

    private fun pickLanguage() {
        val exo = player
        val groups = exo?.currentTracks?.groups ?: emptyList()
        val audio = mutableListOf<Pair<String, () -> Unit>>()
        audio += "Default" to {
            trackSelector?.setParameters(
                trackSelector!!.buildUponParameters().clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_AUDIO)
            )
        }
        groups.forEach { group ->
            if (group.type != androidx.media3.common.C.TRACK_TYPE_AUDIO) return@forEach
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val name = format.label ?: format.language ?: "Track ${i + 1}"
                audio += name to {
                    trackSelector?.setParameters(
                        trackSelector!!.buildUponParameters()
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                    )
                }
            }
        }
        if (audio.size <= 1) {
            Toast.makeText(this, "Only one audio track", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Language")
            .setItems(audio.map { it.first }.toTypedArray()) { _, which -> audio[which].second() }
            .show()
    }

    private fun pickCaptions() {
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        options += "Off"
        actions += {
            captionsOn = false
            playerView.subtitleView?.visibility = View.GONE
            trackSelector?.setParameters(
                trackSelector!!.buildUponParameters()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
            )
            btnCaptions.text = "CC"
        }

        // External VTT from provider
        currentSubs.forEach { sub ->
            options += sub.label.ifBlank { sub.lang.ifBlank { "Subtitle" } }
            actions += {
                captionsOn = true
                btnCaptions.text = "CC·"
                // Reload current stream with subtitle URI attached
                val exo = player ?: return@plus
                val pos = exo.currentPosition
                val current = exo.currentMediaItem ?: return@plus
                val withSub = current.buildUpon()
                    .setSubtitleConfigurations(
                        listOf(
                            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(sub.url))
                                .setMimeType(MimeTypes.TEXT_VTT)
                                .setLanguage(sub.lang.ifBlank { "en" })
                                .setLabel(sub.label)
                                .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                                .build()
                        )
                    ).build()
                exo.setMediaItem(withSub)
                exo.prepare()
                exo.seekTo(pos)
                exo.playWhenReady = true
                trackSelector?.setParameters(
                    trackSelector!!.buildUponParameters()
                        .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                )
                playerView.subtitleView?.visibility = View.VISIBLE
            }
        }

        // In-manifest text tracks
        val groups = player?.currentTracks?.groups ?: emptyList()
        groups.forEach { group ->
            if (group.type != androidx.media3.common.C.TRACK_TYPE_TEXT) return@forEach
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val name = format.label ?: format.language ?: "CC ${i + 1}"
                options += name
                actions += {
                    captionsOn = true
                    btnCaptions.text = "CC·"
                    trackSelector?.setParameters(
                        trackSelector!!.buildUponParameters()
                            .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                    )
                    playerView.subtitleView?.visibility = View.VISIBLE
                }
            }
        }

        if (options.size == 1) {
            Toast.makeText(this, "No captions on this stream", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Captions")
            .setItems(options.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }

    private fun showControls() {
        controls.visibility = View.VISIBLE
        controlsVisible = true
        updateTitleVisibility()
        scheduleHide()
        if (currentFocus == null || currentFocus === root || currentFocus === playerView) {
            btnPlay.requestFocus()
        }
    }

    private fun hideControlsBar() {
        if (isPaused) return
        controls.visibility = View.GONE
        controlsVisible = false
        titleLabel.visibility = View.GONE
    }

    private fun toggleControls() {
        if (controlsVisible && !isPaused) hideControlsBar()
        else showControls()
    }

    private fun cancelHide() {
        hideControls?.let { main.removeCallbacks(it) }
        hideControls = null
    }

    private fun scheduleHide() {
        cancelHide()
        if (isPaused) return
        val r = Runnable { hideControlsBar() }
        hideControls = r
        main.postDelayed(r, 4000)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun fmt(ms: Long): String {
        if (ms <= 0) return "0:00"
        val h = TimeUnit.MILLISECONDS.toHours(ms)
        val m = TimeUnit.MILLISECONDS.toMinutes(ms) % 60
        val s = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    private fun startUiTicker() {
        uiTicker?.let { main.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                val exo = player
                if (exo != null) {
                    val pos = exo.currentPosition.coerceAtLeast(0)
                    val dur = exo.duration.coerceAtLeast(0)
                    timePos.text = fmt(pos)
                    timeDur.text = fmt(dur)
                    if (dur > 0 && !seekBar.isPressed) {
                        seekBar.progress = ((pos * 1000.0) / dur).toInt().coerceIn(0, 1000)
                    }
                    val paused = !exo.playWhenReady || !exo.isPlaying
                    if (paused != isPaused) {
                        isPaused = paused
                        btnPlay.text = if (paused) "▶" else "❚❚"
                        updateTitleVisibility()
                    }
                }
                main.postDelayed(this, 400)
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
        // ANIME uses same TV stream path (type=tv) — scan all providers first
        val streams = runCatching { VodApi.resolve(id, type == ContentType.MOVIE) }.getOrElse {
            Log.e(TAG, "VodApi.resolve failed", it)
            emptyList()
        }
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            nativeStreams = streams
            nativeIndex = 0
            embedIndex = 0
            when {
                streams.isNotEmpty() -> startNextNative(title)
                embedList.isNotEmpty() -> openFallback(title)
                else -> status.text = "No streams for this title yet.\nPress Back."
            }
        }
    }

    private fun startNextNative(title: String) {
        val stream = nativeStreams.getOrNull(nativeIndex++)
        if (stream == null) openFallback(title)
        else {
            currentSubs = stream.subtitles
            startHls(stream.url, emptyMap(), title, stream.mimeType)
        }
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
            status.text = "$title\nNo working sources.\nMenu = servers · Back = exit"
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
                }
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    failedLoad = true
                    main.post { openFallback(title) }
                }
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = "Loading $providerName…"
        status.visibility = View.VISIBLE
        web.loadUrl(url)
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
            val selector = DefaultTrackSelector(this)
            trackSelector = selector
            val exo = ExoPlayer.Builder(this)
                .setMediaSourceFactory(DefaultMediaSourceFactory(http))
                .setTrackSelector(selector)
                .build()
            player = exo
            playerView.player = exo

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
                            isPaused = false
                            btnPlay.text = "❚❚"
                            updateTitleVisibility()
                            // Keep chrome hidden while playing — user presses Down to open
                        }
                        Player.STATE_ENDED -> {
                            status.visibility = View.VISIBLE
                            status.text = "Stream ended"
                            isPaused = true
                            btnPlay.text = "▶"
                            showControls()
                            persistProgress(exo.duration.coerceAtLeast(0), exo.duration.coerceAtLeast(0))
                        }
                        else -> {
                            status.visibility = View.VISIBLE
                            status.text = "Connecting…"
                        }
                    }
                }
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPaused = !playing
                    btnPlay.text = if (playing) "❚❚" else "▶"
                    updateTitleVisibility()
                    if (!playing) showControls()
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
                // Left / Right always seek — do NOT open chrome
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (player != null && !embedFallback) {
                        seekBy(-10_000)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (player != null && !embedFallback) {
                        seekBy(10_000)
                        return true
                    }
                }
                // Down opens chrome
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    showControls()
                    btnPlay.requestFocus()
                    return true
                }
                // Up hides chrome while playing
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (controlsVisible && !isPaused) {
                        hideControlsBar()
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    player?.play()
                    isPaused = false
                    btnPlay.text = "❚❚"
                    updateTitleVisibility()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    player?.pause()
                    isPaused = true
                    btnPlay.text = "▶"
                    showControls()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                    if (!controlsVisible) {
                        togglePlayPause()
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_BACK -> {
                    finish()
                    return true
                }
                KeyEvent.KEYCODE_MENU -> {
                    showControls()
                    pickServer()
                    return true
                }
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
        if (!isPaused) player?.play()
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
        trackSelector = null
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
