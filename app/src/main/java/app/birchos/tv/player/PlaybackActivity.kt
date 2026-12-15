package app.birchos.tv.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerView
import app.birchos.tv.EndpointPolicy
import app.birchos.tv.R
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.ProgressEntry
import app.birchos.tv.data.Session
import app.birchos.tv.data.WatchProgress
import android.app.Activity

@UnstableApi
class PlaybackActivity : Activity() {
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private var vodWebView: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var vodId: String? = null
    private var vodType: ContentType? = null
    private var titleText: String = ""
    private var poster: String? = null
    private var progressTicker: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playback)
        window.decorView.setBackgroundColor(Color.BLACK)
        playerView = findViewById(R.id.player_view)
        status = findViewById(R.id.playback_status)
        status.setBackgroundColor(0xCC000000.toInt())
        status.setTextColor(Color.WHITE)
        status.text = resources.getString(R.string.loading)
        status.visibility = View.VISIBLE

        val liveChannelId = intent.getStringExtra(EXTRA_LIVE_CHANNEL_ID)
        vodId = intent.getStringExtra(EXTRA_VOD_ID)
        val vodTypeName = intent.getStringExtra(EXTRA_VOD_TYPE)
        titleText = intent.getStringExtra(EXTRA_TITLE) ?: ""
        poster = intent.getStringExtra(EXTRA_POSTER)

        Session.worker.execute {
            when {
                liveChannelId != null -> playLive(liveChannelId, titleText)
                vodId != null && vodTypeName != null -> {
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
    }

    private fun playLive(channelId: String, title: String) {
        runCatching { Session.tvApi.stream(channelId) }
            .onSuccess { stream -> runOnUiThread { startHls(stream.url, stream.headers, title) } }
            .onFailure { error -> runOnUiThread { status.text = error.message ?: "Stream unavailable" } }
        runCatching { Session.tvApi.schedule(channelId) }.onSuccess { text ->
            runOnUiThread { if (player?.isPlaying == true) status.text = "$title\n$text" }
        }
    }

    private fun playVod(id: String, type: ContentType, title: String) {
        // Prefer embed path used by the service; keep status visible until page paints
        runCatching { EndpointPolicy.embed(id, type == ContentType.MOVIE) }
            .onSuccess { url -> runOnUiThread { startEmbed(url, title) } }
            .onFailure { error -> runOnUiThread { status.text = error.message ?: "Title unavailable" } }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startEmbed(url: String, title: String) {
        if (isFinishing || isDestroyed) return
        playerView.visibility = View.GONE
        val web = findViewById<WebView>(R.id.vod_webview)
        vodWebView = web
        web.setBackgroundColor(Color.BLACK)
        web.visibility = View.VISIBLE
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = "Mozilla/5.0 (Linux; Android 11; Fire TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.120 Safari/537.36"
        }
        web.webChromeClient = WebChromeClient()
        var failedLoad = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                val host = uri.host ?: return true
                // Stay on embed host family; block random navigations
                val ok = host == "framextv.cc" || host.endsWith(".framextv.cc") ||
                    host.contains("vidsrc") || host.contains("embed")
                return !ok || uri.scheme != "https"
            }
            override fun onPageFinished(view: WebView, loadedUrl: String) {
                if (!failedLoad) {
                    status.visibility = View.GONE
                    // Mark continue-watching entry (position unknown in embed; use 1s placeholder)
                    persistProgress(1_000L, 0L)
                }
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    failedLoad = true
                    status.visibility = View.VISIBLE
                    status.text = "$title could not load.\nPress Back and try another title."
                }
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = "Loading player…"
        status.visibility = View.VISIBLE
        web.loadUrl(url)
        web.requestFocus()
    }

    private fun startHls(url: String, headers: Map<String, String>, title: String) {
        if (isFinishing || isDestroyed) return
        findViewById<WebView>(R.id.vod_webview).visibility = View.GONE
        playerView.visibility = View.VISIBLE
        val http = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        val exo = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
        player = exo
        session = MediaSession.Builder(this, exo).build()
        playerView.player = exo
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                status.visibility = View.VISIBLE
                status.text = "This feed cannot play (${error.errorCodeName})"
            }
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> {
                        status.visibility = View.VISIBLE
                        status.text = "Buffering…"
                    }
                    Player.STATE_READY -> {
                        status.visibility = View.GONE
                        startProgressTicker()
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
        exo.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        // Resume if we have saved progress for this id
        val saved = WatchProgress.load(this).firstOrNull { it.id == vodId && it.type == vodType }
        if (saved != null && saved.positionMs > 5_000 && saved.durationMs > 0 &&
            saved.positionMs < saved.durationMs - 10_000
        ) {
            exo.seekTo(saved.positionMs)
        }
        exo.prepare()
        exo.playWhenReady = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        playerView.requestFocus()
        playerView.showController()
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
        if (web != null && event.action == KeyEvent.ACTION_DOWN) {
            val action = when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> "v.play()"
                KeyEvent.KEYCODE_MEDIA_PAUSE -> "v.pause()"
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "v.paused?v.play():v.pause()"
                KeyEvent.KEYCODE_MEDIA_STOP -> { finish(); return true }
                KeyEvent.KEYCODE_BACK -> { finish(); return true }
                else -> null
            }
            if (action != null) {
                web.evaluateJavascript(
                    "(function(){document.querySelectorAll('video').forEach(function(v){$action;});})();",
                    null
                )
                return true
            }
        }
        val exo = player
        if (exo != null && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { exo.playWhenReady = !exo.playWhenReady; return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { exo.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { exo.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_STOP -> { finish(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun release() {
        progressTicker?.let { main.removeCallbacks(it) }
        progressTicker = null
        player?.let { persistProgress(it.currentPosition.coerceAtLeast(0), it.duration.coerceAtLeast(0)) }
        session?.release(); session = null
        playerView.player = null
        player?.release(); player = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStart() {
        super.onStart()
        vodWebView?.onResume()
    }

    override fun onStop() {
        vodWebView?.evaluateJavascript(
            "document.querySelectorAll('video').forEach(function(v){v.pause();});",
            null
        )
        vodWebView?.onPause()
        release()
        super.onStop()
    }

    override fun onDestroy() {
        vodWebView?.apply { stopLoading(); loadUrl("about:blank"); destroy() }
        vodWebView = null
        release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_LIVE_CHANNEL_ID = "live_channel_id"
        const val EXTRA_VOD_ID = "vod_id"
        const val EXTRA_VOD_TYPE = "vod_type"
        const val EXTRA_TITLE = "title"
        const val EXTRA_POSTER = "poster"
    }
}
