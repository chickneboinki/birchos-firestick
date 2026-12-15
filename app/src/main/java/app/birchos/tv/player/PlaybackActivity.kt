package app.birchos.tv.player

import android.annotation.SuppressLint
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.WebSettings
import app.birchos.tv.EndpointPolicy
import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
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
import app.birchos.tv.R
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.Session

@UnstableApi
class PlaybackActivity : Activity() {
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private var vodWebView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playback)
        playerView = findViewById(R.id.player_view)
        status = findViewById(R.id.playback_status)
        status.text = resources.getString(R.string.loading)

        val liveChannelId = intent.getStringExtra(EXTRA_LIVE_CHANNEL_ID)
        val vodId = intent.getStringExtra(EXTRA_VOD_ID)
        val vodType = intent.getStringExtra(EXTRA_VOD_TYPE)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: ""

        Session.worker.execute {
            when {
                liveChannelId != null -> playLive(liveChannelId, title)
                vodId != null && vodType != null -> runCatching { ContentType.valueOf(vodType) }.onSuccess { playVod(vodId, it, title) }.onFailure { runOnUiThread { status.text = "Unsupported title type" } }
                else -> runOnUiThread { status.text = "Nothing to play" }
            }
        }
    }

    private fun playLive(channelId: String, title: String) {
        runCatching { Session.tvApi.stream(channelId) }
            .onSuccess { stream -> runOnUiThread { start(stream.url, stream.headers, title) } }
            .onFailure { error -> runOnUiThread { status.text = error.message ?: "Stream unavailable" } }
        runCatching { Session.tvApi.schedule(channelId) }.onSuccess { text -> runOnUiThread { if (player?.isPlaying == true) status.text = "$title\n$text" } }
    }

    private fun playVod(id: String, type: ContentType, title: String) {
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
        web.visibility = View.VISIBLE
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }
        web.webChromeClient = WebChromeClient()
        var failedLoad = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                return uri.scheme != "https" || uri.host != "framextv.cc" || !uri.path.orEmpty().startsWith("/embed/")
            }
            override fun onPageFinished(view: WebView, loadedUrl: String) { if (!failedLoad) status.visibility = View.GONE }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) { failedLoad = true; status.visibility = View.VISIBLE; status.text = "$title could not load. Press Back to choose another title." }
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web.loadUrl(url)
        web.requestFocus()
    }

    private fun start(url: String, headers: Map<String, String>, title: String) {
        if (isFinishing || isDestroyed) return
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers).setAllowCrossProtocolRedirects(false)
        val exo = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
        player = exo
        session = MediaSession.Builder(this, exo).build()
        playerView.player = exo
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                status.text = "This feed cannot play (${error.errorCodeName})"
            }
            override fun onPlaybackStateChanged(state: Int) {
                status.text = when (state) {
                    Player.STATE_BUFFERING -> "Buffering…"
                    Player.STATE_READY -> title
                    Player.STATE_ENDED -> "Stream ended"
                    else -> "Connecting…"
                }
            }
        })
        exo.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        exo.prepare()
        exo.playWhenReady = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        playerView.requestFocus()
        playerView.showController()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val web = vodWebView
        if (web != null && event.action == KeyEvent.ACTION_DOWN) {
            val action = when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> "v.play()"
                KeyEvent.KEYCODE_MEDIA_PAUSE -> "v.pause()"
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "v.paused?v.play():v.pause()"
                KeyEvent.KEYCODE_MEDIA_STOP -> { finish(); return true }
                else -> null
            }
            if (action != null) {
                web.evaluateJavascript("(function(){document.querySelectorAll('video').forEach(function(v){$action;});})();", null)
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
        vodWebView?.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause();});", null)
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
    }
}
