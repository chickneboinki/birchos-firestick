package app.birchos.tv.player

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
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

/**
 * Firestick-safe player — layout built in code (no XML inflate).
 * MediaSession removed. Player released only in onDestroy.
 */
@UnstableApi
class PlaybackActivity : Activity() {
    private var player: ExoPlayer? = null
    private lateinit var root: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var sourceChips: LinearLayout
    private var vodWebView: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var vodId: String? = null
    private var vodType: ContentType? = null
    private var titleText: String = ""
    private var poster: String? = null
    private var progressTicker: Runnable? = null
    private var startupTimeout: Runnable? = null
    private var embedFallback = false
    private var nativeStreams: List<NativeVodStream> = emptyList()
    private var nativeIndex = 0
    private var released = false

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

            Log.i(TAG, "onCreate live=$liveChannelId vod=$vodId type=$vodTypeName")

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
            val msg = TextView(this).apply {
                text = "Player error:\n${t.message}\n\nPress Back."
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.BLACK)
                setPadding(dp(24), dp(24), dp(24), dp(24))
                textSize = 16f
            }
            setContentView(msg)
            Toast.makeText(this, "Player failed: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildUi() {
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        playerView = PlayerView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            useController = true
            controllerShowTimeoutMs = 5000
            setControllerAutoShow(true)
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setBackgroundColor(Color.BLACK)
        }
        root.addView(playerView)

        // WebView created lazily in startEmbed — avoids inflate issues on some Fire OS builds

        status = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC000000.toInt())
            setPadding(dp(16), dp(12), dp(16), dp(12))
            textSize = 16f
            text = "Loading…"
            visibility = View.VISIBLE
        }
        root.addView(status)

        sourceChips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(28)
                marginEnd = dp(28)
                marginStart = dp(28)
            }
        }
        root.addView(sourceChips)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun playLive(channelId: String, title: String) {
        runCatching { Session.tvApi.stream(channelId) }
            .onSuccess { stream -> runOnUiThread { startHls(stream.url, stream.headers, title) } }
            .onFailure { error -> runOnUiThread { status.text = error.message ?: "Stream unavailable" } }
    }

    private fun playVod(id: String, type: ContentType, title: String) {
        runOnUiThread { status.text = "Loading…" }
        val streams = runCatching { VodApi.resolve(id, type == ContentType.MOVIE) }.getOrElse {
            Log.e(TAG, "VodApi.resolve failed", it)
            emptyList()
        }
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            nativeStreams = streams
            nativeIndex = 0
            bindSourceChips()
            if (streams.isEmpty()) openFallback(title)
            else startNextNative(title)
        }
    }

    private fun bindSourceChips() {
        sourceChips.removeAllViews()
        nativeStreams.take(4).forEachIndexed { index, stream ->
            val pill = TextView(this).apply {
                text = stream.label.ifBlank { "Source ${index + 1}" }
                setTextColor(Color.WHITE)
                textSize = 12f
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setBackgroundColor(0xAA1A1A1A.toInt())
                typeface = Typeface.DEFAULT_BOLD
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                if (index > 0) lp.marginStart = dp(8)
                layoutParams = lp
                isFocusable = true
                isClickable = true
                setOnClickListener {
                    nativeIndex = index
                    startNextNative(titleText)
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

    private fun openFallback(title: String) {
        cancelStartupTimeout()
        releasePlayerOnly()
        embedFallback = true
        val id = vodId ?: run {
            status.text = "No sources. Press Back."
            return
        }
        runCatching { EndpointPolicy.embed(id, vodType == ContentType.MOVIE) }
            .onSuccess { startEmbed(it, title) }
            .onFailure { status.text = "Title unavailable. Press Back." }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startEmbed(url: String, title: String) {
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
            root.addView(web, 1) // under status/chips
            vodWebView = web
        }
        web.visibility = View.VISIBLE
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString =
                "Mozilla/5.0 (Linux; Android 11; Fire TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.120 Safari/537.36"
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
                    status.text = "Fallback ready. OK = play · Menu = source"
                    view.evaluateJavascript(
                        "document.querySelectorAll('video').forEach(function(v){v.play().catch(function(){});});",
                        null
                    )
                }
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    failedLoad = true
                    status.visibility = View.VISIBLE
                    status.text = "$title could not load. Press Back."
                }
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = "Loading fallback…"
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
                            playerView.showController()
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
            main.postDelayed(timeout, 20_000)
            exo.prepare()
            exo.playWhenReady = true
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            playerView.requestFocus()
            playerView.showController()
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
                id = id,
                type = type,
                title = titleText,
                poster = poster,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val web = vodWebView
        if (web != null && web.visibility == View.VISIBLE && event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_MENU) {
                AlertDialog.Builder(this).setTitle("Choose fallback source")
                    .setItems(arrayOf("AutoEmbed", "VidLink")) { _, which ->
                        val url = EndpointPolicy.embed(vodId ?: return@setItems, vodType == ContentType.MOVIE)
                        startEmbed(
                            if (which == 0) url
                            else url.replace("https://player.autoembed.cc/embed/", "https://vidlink.pro/"),
                            titleText
                        )
                    }.show()
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER) status.visibility = View.GONE
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_BACK -> {
                    finish()
                    return true
                }
            }
        }
        val exo = player
        if (exo != null && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    exo.playWhenReady = !exo.playWhenReady
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { exo.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { exo.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_STOP -> { finish(); return true }
                KeyEvent.KEYCODE_MENU -> {
                    if (nativeStreams.isNotEmpty() && vodId != null) {
                        if (nativeIndex >= nativeStreams.size) nativeIndex = 0
                        startNextNative(titleText)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        vodWebView?.evaluateJavascript(
            "document.querySelectorAll('video').forEach(function(v){v.pause();});",
            null
        )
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
