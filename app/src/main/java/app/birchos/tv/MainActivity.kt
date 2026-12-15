package app.birchos.tv

import android.app.Activity
import android.os.Bundle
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
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerView
import java.util.concurrent.Executors

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var generation = 0
    private var api: TvApi? = null
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var playerView: PlayerView? = null
    private var playingId: String? = null
    private var query = ""
    private var category = "All"
    private var offset = 0
    private val previous = mutableListOf<Int>()
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var rows: LinearLayout
    private lateinit var categoryButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setup()
    }
    private fun layout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 20, 36, 20)
            setBackgroundColor(0xff101a28.toInt())
        }
        setContentView(root)
    }
    private fun label(text: String, size: Float = 20f): TextView = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(0xffeeeeee.toInt()); setPadding(8, 8, 8, 8)
    }
    private fun button(text: String, action: () -> Unit): Button = Button(this).apply {
        this.text = text; isFocusable = true; setOnClickListener { action() }
    }
    private fun input(hintText: String, value: String = ""): EditText = EditText(this).apply {
        hint = hintText; setText(value); setTextColor(0xffffffff.toInt()); setHintTextColor(0xffbbbbbb.toInt()); setSingleLine(true)
    }
    private fun setup() {
        generation++
        releasePlayer()
        layout()
        root.addView(label("BirchOS TV", 30f))
        root.addView(label("Connect to your published BirchOS website. Live TV needs no account."))
        val saved = getSharedPreferences("service", MODE_PRIVATE).getString("origin", BuildConfig.BASE_URL) ?: ""
        val address = input("Published HTTPS website address", saved)
        address.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        root.addView(address)
        status = label("Use your published site, not the Lovable editor URL.")
        root.addView(button("Connect") {
            try {
                val origin = EndpointPolicy.origin(address.text.toString())
                api = TvApi(origin)
                getSharedPreferences("service", MODE_PRIVATE).edit().putString("origin", origin).apply()
                offset = 0; previous.clear(); category = "All"; query = ""; guide()
            } catch (error: Exception) { status.text = error.message ?: "Invalid website address" }
        })
        root.addView(status)
        address.requestFocus()
    }
    private fun guide() {
        generation++
        releasePlayer()
        layout()
        root.addView(label("BirchOS · US English Live TV", 28f))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val search = input("Search channels", query)
        controls.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(button("Search") { query = search.text.toString().take(160); offset = 0; previous.clear(); guide() })
        categoryButton = button("Category: $category") { }
        controls.addView(categoryButton)
        controls.addView(button("Website") { setup() })
        root.addView(controls)
        status = label("Loading channels…")
        root.addView(status)
        val scroll = ScrollView(this)
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(rows)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val request = generation
        val service = api ?: return setup()
        worker.execute {
            try {
                val catalog = service.catalog(query, category, offset)
                runOnUiThread {
                    if (request != generation || isDestroyed) return@runOnUiThread
                    status.text = if (catalog.channels.isEmpty()) "No matching channels" else "Feeds are not verified live; availability varies."
                    categoryButton.setOnClickListener {
                        android.app.AlertDialog.Builder(this).setTitle("Category").setItems(catalog.categories.toTypedArray()) { _, index ->
                            category = catalog.categories[index]; offset = 0; previous.clear(); guide()
                        }.show()
                    }
                    catalog.channels.forEach { channel ->
                        rows.addView(button("${channel.name} · ${channel.category} · ${channel.availability}") { tune(channel) })
                    }
                    if (previous.isNotEmpty()) rows.addView(button("Previous page") { offset = previous.removeAt(previous.lastIndex); guide() })
                    catalog.next?.let { next -> rows.addView(button("Next page") { previous.add(offset); offset = next; guide() }) }
                    if (rows.childCount > 0) rows.getChildAt(0).requestFocus() else search.requestFocus()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (request == generation && !isDestroyed) {
                        status.text = error.message ?: "Channels unavailable"
                        rows.addView(button("Retry") { guide() }); rows.getChildAt(0).requestFocus()
                    }
                }
            }
        }
    }
    private fun tune(channel: Channel) {
        generation++
        releasePlayer()
        playingId = channel.id
        layout()
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(label(channel.name, 24f), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("Back to channels") { guide() })
        root.addView(header)
        status = label("Loading stream…")
        root.addView(status)
        val view = PlayerView(this).apply { keepScreenOn = true; useController = true; controllerAutoShow = true; isFocusable = true }
        playerView = view
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        val schedule = label("Loading real schedule…", 16f)
        root.addView(schedule)
        val request = generation
        val service = api ?: return setup()
        worker.execute {
            try {
                val stream = service.stream(channel.id)
                runOnUiThread {
                    if (request != generation || isDestroyed) return@runOnUiThread
                    val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(stream.headers).setAllowCrossProtocolRedirects(false)
                    val exo = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
                    player = exo
                    session = MediaSession.Builder(this, exo).build()
                    view.player = exo
                    exo.addListener(object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            status.text = "This feed cannot play (${error.errorCodeName}). Try another channel."
                        }
                        override fun onPlaybackStateChanged(state: Int) {
                            status.text = when (state) {
                                Player.STATE_BUFFERING -> "Buffering…"
                                Player.STATE_READY -> "${channel.name} · ${channel.availability}"
                                Player.STATE_ENDED -> "Stream ended. Choose another channel."
                                else -> "Connecting…"
                            }
                        }
                    })
                    exo.setMediaItem(MediaItem.Builder().setUri(stream.url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
                    exo.prepare(); exo.playWhenReady = true
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    view.requestFocus(); view.showController()
                }
                val text = try { service.schedule(channel.id) } catch (_: Exception) { "Schedule unavailable" }
                runOnUiThread { if (request == generation && !isDestroyed) schedule.text = text }
            } catch (error: Exception) {
                runOnUiThread { if (request == generation && !isDestroyed) status.text = error.message ?: "Stream unavailable" }
            }
        }
    }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val exo = player
        if (exo != null && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { exo.playWhenReady = !exo.playWhenReady; return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { exo.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { exo.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_STOP -> { guide(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }
    @Deprecated("Legacy Back supports older Fire OS devices")
    override fun onBackPressed() {
        if (playingId != null) guide() else super.onBackPressed()
    }
    private fun releasePlayer() {
        playingId = null
        session?.release(); session = null
        playerView?.player = null; playerView = null
        player?.release(); player = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    override fun onStop() {
        val wasPlaying = playingId != null
        generation++
        releasePlayer()
        super.onStop()
        if (wasPlaying && !isFinishing) guide()
    }
    override fun onDestroy() {
        generation++
        worker.shutdownNow()
        releasePlayer()
        super.onDestroy()
    }
}
