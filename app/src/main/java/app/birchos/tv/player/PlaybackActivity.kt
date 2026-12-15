package app.birchos.tv.player

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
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
import app.birchos.tv.data.AppPreferences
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
    private lateinit var root: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var titleLabel: TextView
    private lateinit var controls: LinearLayout
    private lateinit var btnPlay: TextView
    private lateinit var btnServers: TextView
    private lateinit var btnQuality: TextView
    private lateinit var btnLang: TextView
    private lateinit var btnCaptions: TextView
    private lateinit var btnSkipIntro: TextView
    private lateinit var btnNextEp: TextView
    private lateinit var timePos: TextView
    private lateinit var timeDur: TextView
    private lateinit var seekBar: SeekBar
    private var vodWebView: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var vodId: String? = null
    private var vodType: ContentType? = null
    private var titleText: String = ""
    private var poster: String? = null
    private var nextEpisodeId: String? = null
    private var nextEpisodeTitle: String? = null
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
    private var currentStreamUrl: String? = null
    private var currentMime: String = MimeTypes.APPLICATION_M3U8
    private var released = false
    private var controlsVisible = false
    private var isPaused = false
    private var introSkipped = false
    private var outroHandled = false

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
            nextEpisodeId = intent.getStringExtra(EXTRA_NEXT_EPISODE_ID)
            nextEpisodeTitle = intent.getStringExtra(EXTRA_NEXT_EPISODE_TITLE)
            titleLabel.text = titleText
            btnNextEp.visibility = if (nextEpisodeId.isNullOrBlank()) View.GONE else View.VISIBLE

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

        btnServers = iconBtn("Servers").apply { setOnClickListener { pickServer(); showControls() } }
        btnQuality = iconBtn("Quality").apply { setOnClickListener { pickQuality(); showControls() } }
        btnLang = iconBtn("Language").apply { setOnClickListener { pickLanguage(); showControls() } }
        btnCaptions = iconBtn("CC").apply { setOnClickListener { pickCaptions(); showControls() } }
        btnSkipIntro = iconBtn("Skip Intro").apply {
            setOnClickListener { skipIntroNow(); showControls() }
            visibility = View.GONE
        }
        btnNextEp = iconBtn("Next Ep").apply {
            setOnClickListener { playNextEpisode() }
            visibility = View.GONE
        }
        val btnRew = iconBtn("−10").apply { setOnClickListener { seekBy(-10_000); showControls() } }
        btnPlay = iconBtn("❚❚").apply {
            textSize = 16f
            setOnClickListener { togglePlayPause() }
        }
        val btnFwd = iconBtn("+10").apply { setOnClickListener { seekBy(10_000); showControls() } }

        icons.addView(btnServers)
        icons.addView(btnQuality)
        icons.addView(btnLang)
        icons.addView(btnCaptions)
        icons.addView(btnSkipIntro)
        icons.addView(btnNextEp)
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
        exo.seekTo(when {
            t < 0 -> 0
            d > 0 -> t.coerceAtMost(d)
            else -> t
        })
    }

    private fun skipIntroNow() {
        val prefs = AppPreferences.load(this)
        val exo = player ?: return
        val target = prefs.introSkipSeconds * 1000L
        if (exo.currentPosition < target) exo.seekTo(target)
        introSkipped = true
        btnSkipIntro.visibility = View.GONE
    }

    private fun playNextEpisode() {
        val id = nextEpisodeId ?: return
        val type = vodType ?: return
        startActivity(Intent(this, PlaybackActivity::class.java).apply {
            putExtra(EXTRA_VOD_ID, id)
            putExtra(EXTRA_VOD_TYPE, type.name)
            putExtra(EXTRA_TITLE, nextEpisodeTitle ?: titleText)
            putExtra(EXTRA_POSTER, poster)
        })
        finish()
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
        val langish = nativeStreams.map { it.label }.filter {
            it.contains("dub", true) || it.contains("sub", true) ||
                it.contains("eng", true) || it.contains("jpn", true) ||
                it.contains("multi", true)
        }.distinct()
        if (langish.isEmpty()) {
            Toast.makeText(this, "Language: default for this stream", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Language")
            .setItems(langish.toTypedArray()) { _, which ->
                val label = langish[which]
                val idx = nativeStreams.indexOfFirst { it.label == label }
                if (idx >= 0) {
                    nativeIndex = idx
                    startNextNative(titleText)
                }
            }
            .show()
    }

    private fun pickCaptions() {
        if (currentSubs.isEmpty()) {
            Toast.makeText(this, "No captions on this stream", Toast.LENGTH_SHORT).show()
            return
        }
        val options = mutableListOf("Off")
        options.addAll(currentSubs.map { it.label.ifBlank { it.lang.ifBlank { "Subtitle" } } })
        AlertDialog.Builder(this)
            .setTitle("Captions")
            .setItems(options.toTypedArray()) { _, which ->
                if (which == 0) {
                    btnCaptions.text = "CC"
                    reloadWithSubtitle(null)
                } else {
                    val sub = currentSubs[which - 1]
                    btnCaptions.text = "CC·"
                    reloadWithSubtitle(sub)
                }
            }
            .show()
    }

    private fun reloadWithSubtitle(sub: VodSubtitle?) {
        val url = currentStreamUrl ?: return
        val exo = player ?: return
        val pos = exo.currentPosition
        val builder = MediaItem.Builder().setUri(url).setMimeType(currentMime)
        if (sub != null) {
            builder.setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(MimeTypes.TEXT_VTT)
                        .setLanguage(sub.lang.ifBlank { "en" })
                        .setLabel(sub.label)
                        .build()
                )
            )
        }
        exo.setMediaItem(builder.build())
        exo.prepare()
        exo.seekTo(pos)
        exo.playWhenReady = true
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
                    val prefs = AppPreferences.load(this@PlaybackActivity)
                    // Show Skip Intro early
                    if (!introSkipped && prefs.skipIntro && pos < prefs.introSkipSeconds * 1000L) {
                        btnSkipIntro.visibility = View.VISIBLE
                    } else if (pos >= prefs.introSkipSeconds * 1000L) {
                        btnSkipIntro.visibility = View.GONE
                    }
                    // Near end → outro / auto next
                    if (!outroHandled && prefs.skipOutro && dur > 0 &&
                        pos >= dur - prefs.outroSkipSeconds * 1000L
                    ) {
                        outroHandled = true
                        if (prefs.autoNextEpisode && !nextEpisodeId.isNullOrBlank()) {
                            Toast.makeText(this@PlaybackActivity, "Next episode…", Toast.LENGTH_SHORT).show()
                            playNextEpisode()
                        } else if (!nextEpisodeId.isNullOrBlank()) {
                            showControls()
                            btnNextEp.requestFocus()
                        }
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
        val prefs = AppPreferences.load(this)
        embedList = runCatching { EndpointPolicy.embeds(id, type == ContentType.MOVIE) }.getOrDefault(emptyList())
        val streams = runCatching { VodApi.resolve(id, type == ContentType.MOVIE) }.getOrElse {
            Log.e(TAG, "VodApi.resolve failed", it)
            emptyList()
        }
        // Prefer dub/sub labels for anime based on Settings
        val ordered = if (type == ContentType.ANIME) {
            val prefer = prefs.animeAudio // "sub" or "dub"
            streams.sortedByDescending { s ->
                when {
                    s.label.contains(prefer, true) -> 2
                    prefer == "dub" && s.label.contains("eng", true) -> 1
                    prefer == "sub" && s.label.contains("jpn", true) -> 1
                    else -> 0
                }
            }
        } else streams

        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            nativeStreams = ordered
            nativeIndex = 0
            embedIndex = 0
            when {
                ordered.isNotEmpty() -> startNextNative(title)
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
        currentStreamUrl = url
        currentMime = mimeType
        introSkipped = false
        outroHandled = false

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
                            val prefs = AppPreferences.load(this@PlaybackActivity)
                            if (prefs.skipIntro && !introSkipped && exo.currentPosition < 5_000) {
                                // auto-skip only if user enabled and we're still near start
                                // keep manual Skip Intro button visible instead of forced jump
                                btnSkipIntro.visibility = View.VISIBLE
                            }
                        }
                        Player.STATE_ENDED -> {
                            status.visibility = View.VISIBLE
                            status.text = "Stream ended"
                            isPaused = true
                            btnPlay.text = "▶"
                            showControls()
                            persistProgress(exo.duration.coerceAtLeast(0), exo.duration.coerceAtLeast(0))
                            val prefs = AppPreferences.load(this@PlaybackActivity)
                            if (prefs.autoNextEpisode && !nextEpisodeId.isNullOrBlank()) playNextEpisode()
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
                introSkipped = true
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
                // Seek only when chrome is HIDDEN — when chrome is up, let focus move left/right
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!controlsVisible && player != null && !embedFallback) {
                        seekBy(-10_000)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!controlsVisible && player != null && !embedFallback) {
                        seekBy(10_000)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!controlsVisible) {
                        showControls()
                        btnPlay.requestFocus()
                        return true
                    }
                }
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
        const val EXTRA_NEXT_EPISODE_ID = "next_episode_id"
        const val EXTRA_NEXT_EPISODE_TITLE = "next_episode_title"
    }
}
