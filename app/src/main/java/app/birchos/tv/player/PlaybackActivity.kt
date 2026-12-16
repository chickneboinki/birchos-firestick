package app.birchos.tv.player

import android.annotation.SuppressLint
import android.app.Activity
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
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import app.birchos.tv.EndpointPolicy
import app.birchos.tv.data.ImageLoader
import app.birchos.tv.data.AudioLanguages
import app.birchos.tv.data.AnimeStreamApi
import app.birchos.tv.data.AnimePlaybackPolicy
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
    private lateinit var btnCaptions: TextView
    private lateinit var btnSkipIntro: TextView
    private lateinit var btnNextEp: TextView
    private lateinit var timePos: TextView
    private lateinit var timeDur: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var menu: PlayerMenu
    private var captionStyleOpen = false
    private var vodWebView: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var vodId: String? = null
    private var vodType: ContentType? = null
    private var titleText: String = ""
    private var poster: String? = null
    private var nextEpisodeId: String? = null
    private var nextEpisodeTitle: String? = null
    private var queueIds: List<String> = emptyList()
    private var queueTitles: List<String> = emptyList()
    private var queuePosters: List<String> = emptyList()
    private val upNext = UpNextPolicy()
    private lateinit var nextCard: LinearLayout
    private lateinit var nextImage: ImageView
    private lateinit var nextLabel: TextView
    private lateinit var nextCountdown: TextView
    private lateinit var nextPlay: TextView
    private lateinit var nextCancel: TextView
    private lateinit var introPill: TextView
    private var shownImageId: String? = null
    private var prepareToken = 0
    private var requestedKey: String? = null
    private var readyKey: String? = null
    private var readyAt = 0L
    private var readyStreams: List<NativeVodStream> = emptyList()
    private var queueIndex = 0
    private var switching = false
    private var progressTicker: Runnable? = null
    private var uiTicker: Runnable? = null
    private var hideControls: Runnable? = null
    private var startupTimeout: Runnable? = null
    private var embedFallback = false
    private var nativeStreams: List<NativeVodStream> = emptyList()
    private var nativeIndex = 0
    @Volatile private var sourceGeneration = 0
    private var selectedAudioLanguage: String? = null
    private var switchingResumePosition: Long? = null
    private var discoveryComplete = true
    private var awaitingNativeSource = false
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
            queueIds = intent.getStringArrayListExtra(EXTRA_QUEUE_IDS) ?: emptyList()
            queueTitles = intent.getStringArrayListExtra(EXTRA_QUEUE_TITLES) ?: emptyList()
            if (queueIds.size < 2 && !nextEpisodeId.isNullOrBlank() && vodId != null) {
                queueIds = listOf(vodId!!, nextEpisodeId!!)
                queueTitles = listOf(titleText, nextEpisodeTitle ?: titleText)
            }
            queuePosters = intent.getStringArrayListExtra(EXTRA_QUEUE_POSTERS) ?: emptyList()
            queueIndex = queueIds.indexOf(vodId).coerceAtLeast(0)
            if (queueIds.size > 1) {
                nextEpisodeId = queueIds.getOrNull(queueIndex + 1)
                nextEpisodeTitle = queueTitles.getOrNull(queueIndex + 1)
            }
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
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(if (focused) 0x44FFFFFF else Color.TRANSPARENT)
            setStroke(if (focused) dp(2) else 0, Color.WHITE)
        }

    private fun iconBtn(label: String): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(dp(18), dp(8), dp(18), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(48)
            ).apply { marginEnd = dp(10) }
            background = focusBg(false)
            setOnFocusChangeListener { v, has ->
                v.background = focusBg(has)
                v.animate().scaleX(if (has) 1.1f else 1f).scaleY(if (has) 1.1f else 1f).setDuration(140).start()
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

        // Netflix-style OSD: title, left-aligned icon row, thin red progress bar with times
        titleLabel = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
            setPadding(dp(48), dp(90), dp(48), dp(30))
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xE6000000.toInt(), 0x99000000.toInt(), 0x00000000)
            )
            visibility = View.GONE
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        controls.addView(titleLabel)

        val icons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        btnPlay = iconBtn("❚❚").apply {
            textSize = 20f
            setOnClickListener { togglePlayPause() }
        }
        val btnRew = iconBtn("↺ 10").apply { setOnClickListener { seekBy(-10_000); showControls() } }
        val btnFwd = iconBtn("10 ↻").apply { setOnClickListener { seekBy(10_000); showControls() } }
        btnNextEp = iconBtn("Next Episode ▶|").apply {
            setOnClickListener { playNextEpisode() }
            visibility = View.GONE
        }
        btnSkipIntro = iconBtn("Skip Intro").apply {
            setOnClickListener { skipIntroNow(); showControls() }
            visibility = View.GONE
        }
        btnCaptions = iconBtn("Audio & Subtitles").apply { setOnClickListener { openMenu(0) } }
        btnServers = iconBtn("Servers").apply { setOnClickListener { openMenu(2) } }

        icons.addView(btnPlay)
        icons.addView(btnRew)
        icons.addView(btnFwd)
        icons.addView(btnNextEp)
        icons.addView(btnSkipIntro)
        icons.addView(btnCaptions)
        icons.addView(btnServers)
        controls.addView(icons)

        val red = android.content.res.ColorStateList.valueOf(0xFFE50914.toInt())
        seekBar = SeekBar(this).apply {
            max = 1000
            keyProgressIncrement = 3
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
            setPadding(dp(2), 0, dp(2), 0)
            progressTintList = red
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x55FFFFFF)
            thumbTintList = red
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
        controls.addView(seekBar)

        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        timePos = TextView(this).apply {
            text = "0:00"
            setTextColor(Color.WHITE)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        timeDur = TextView(this).apply {
            text = "0:00"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 14f
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        timeRow.addView(timePos)
        timeRow.addView(timeDur)
        controls.addView(timeRow)
        root.addView(controls)

        menu = PlayerMenu(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        buildEpisodeCards()
        root.addView(menu)
        applyCaptionStyle()
    }

    private fun cardButton(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 15f; setTextColor(Color.WHITE)
        isFocusable = true; isFocusableInTouchMode = true; isClickable = true
        id = View.generateViewId(); gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = focusBg(false)
        setOnFocusChangeListener { v, focused -> v.background = focusBg(focused) }
        setOnClickListener { action() }
    }

    private fun buildEpisodeCards() {
        nextCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xED111820.toInt()) }
            layoutParams = FrameLayout.LayoutParams(dp(350), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.BOTTOM).apply {
                rightMargin = dp(40); bottomMargin = dp(170)
            }
            visibility = View.GONE
        }
        val preview = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nextImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Next episode preview"
            layoutParams = LinearLayout.LayoutParams(dp(110), dp(64)).apply { marginEnd = dp(12) }
        }
        preview.addView(nextImage)
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        nextLabel = TextView(this).apply { textSize = 17f; maxLines = 2; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD }
        nextCountdown = TextView(this).apply { textSize = 14f; setTextColor(0xFFB6C0CC.toInt()) }
        words.addView(nextLabel); words.addView(nextCountdown); preview.addView(words); nextCard.addView(preview)
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nextPlay = cardButton("Play Now") { if (nextEpisodeId.isNullOrBlank()) finish() else playNextEpisode() }
        nextCancel = cardButton("Cancel") { dismissNextCard() }
        buttons.addView(nextPlay); buttons.addView(nextCancel); nextCard.addView(buttons)
        root.addView(nextCard)
        introPill = cardButton("Skip Intro ›") { skipIntroNow() }.apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(48), Gravity.START or Gravity.BOTTOM).apply {
                leftMargin = dp(48); bottomMargin = dp(170)
            }
            visibility = View.GONE
        }
        root.addView(introPill)
    }

    private fun dismissNextCard() {
        upNext.dismiss(); nextCard.visibility = View.GONE
        if (controlsVisible) btnPlay.requestFocus() else root.requestFocus()
    }

    private fun streamKey(id: String, type: ContentType): String = "$id|${type.name}|${AppPreferences.load(this).animeAudio}"

    private fun prepareNext() {
        val id = nextEpisodeId ?: return
        val type = vodType ?: return
        val key = streamKey(id, type)
        if (requestedKey == key) return
        requestedKey = key
        val token = ++prepareToken
        val audio = AppPreferences.load(this).animeAudio
        Session.worker.execute {
            val streams = runCatching {
                if (type.isAnime) AnimeStreamApi.resolve(id, audio).filter { it.quality == audio }
                else VodApi.resolve(id, type.isMovie)
            }.getOrDefault(emptyList())
            main.post {
                if (!isFinishing && !isDestroyed && token == prepareToken && nextEpisodeId == id && streamKey(id, type) == key) {
                    readyStreams = streams; readyKey = key; readyAt = android.os.SystemClock.elapsedRealtime()
                }
            }
        }
    }

    private fun updateEpisodeCards(pos: Long, dur: Long) {
        val episode = vodType?.isMovie == false && vodId?.contains(":") == true
        val prefs = AppPreferences.load(this)
        val intro = UpNextPolicy.introVisible(episode, introSkipped, pos, dur, prefs.introSkipSeconds * 1000L)
        btnSkipIntro.visibility = if (intro) View.VISIBLE else View.GONE
        introPill.visibility = if (intro && !controlsVisible && !menu.isShowing) View.VISIBLE else View.GONE
        if (!upNext.visible(episode, pos, dur)) {
            val focused = currentFocus == nextPlay || currentFocus == nextCancel
            nextCard.visibility = View.GONE
            if (focused && controlsVisible) btnPlay.requestFocus()
            return
        }
        prepareNext()
        val hasNext = !nextEpisodeId.isNullOrBlank()
        nextLabel.text = if (hasNext) "Up Next · ${nextEpisodeTitle ?: "Next episode"}" else "Season complete"
        val seconds = upNext.seconds(pos, dur)
        nextCountdown.text = if (!hasNext) "No more queued episodes" else if (prefs.autoNextEpisode) "Playing next in ${seconds}s" else "${seconds}s remaining · Auto-play off"
        nextPlay.text = if (hasNext) "Play Now" else "Back to Episodes"
        val imageId = nextEpisodeId ?: "finale"
        if (shownImageId != imageId) {
            shownImageId = imageId
            ImageLoader.load(nextImage, queuePosters.getOrNull(queueIndex + 1)?.ifBlank { poster } ?: poster)
        }
        if (menu.isShowing) nextCard.visibility = View.GONE
        else if (nextCard.visibility != View.VISIBLE) {
            nextCard.visibility = View.VISIBLE
            if (!controlsVisible) nextPlay.requestFocus()
        }
        if (upNext.advance(hasNext, prefs.autoNextEpisode, pos, dur)) playNextEpisode()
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
        if (exo.duration > target * 3 && exo.currentPosition < target) exo.seekTo(target)
        introSkipped = true
        btnSkipIntro.visibility = View.GONE
        introPill.visibility = View.GONE
        if (controlsVisible) btnPlay.requestFocus() else root.requestFocus()
    }

    /** Switch to the next episode inside this player (never leaves the player / returns to the info page). */
    private fun playNextEpisode() {
        if (nextEpisodeId.isNullOrBlank() || vodType == null || switching) return
        switching = true
        main.post { switchToNextEpisode() }
    }

    private fun switchToNextEpisode() {
        val id = nextEpisodeId
        val type = vodType
        if (id.isNullOrBlank() || type == null || isFinishing) { switching = false; return }
        val title = nextEpisodeTitle ?: titleText
        val prepared = if (UpNextPolicy.usable(readyKey, streamKey(id, type), android.os.SystemClock.elapsedRealtime() - readyAt)) readyStreams else emptyList()
        prepareToken++; requestedKey = null; readyKey = null; readyStreams = emptyList()
        upNext.reset(); nextCard.visibility = View.GONE; introPill.visibility = View.GONE; shownImageId = null
        releasePlayerOnly() // saves progress of the episode that just finished
        vodWebView?.stopLoading()
        vodWebView?.visibility = View.GONE
        playerView.visibility = View.VISIBLE
        sourceGeneration++
        selectedAudioLanguage = null
        switchingResumePosition = null
        awaitingNativeSource = false
        queueIndex++
        vodId = id
        titleText = title
        titleLabel.text = title
        nextEpisodeId = queueIds.getOrNull(queueIndex + 1)
        nextEpisodeTitle = queueTitles.getOrNull(queueIndex + 1)
        btnNextEp.visibility = if (nextEpisodeId.isNullOrBlank()) View.GONE else View.VISIBLE
        btnSkipIntro.visibility = View.GONE
        nativeStreams = emptyList()
        nativeIndex = 0
        embedIndex = 0
        embedFallback = false
        currentSubs = emptyList()
        introSkipped = false
        outroHandled = false
        status.visibility = View.VISIBLE
        status.text = "Next episode…"
        Session.worker.execute {
            playVod(id, type, title, prepared)
            runOnUiThread { switching = false }
        }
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
        titleLabel.visibility = View.VISIBLE
    }

    // ---------- Custom Netflix-style menu (no system dialogs) ----------

    private data class TrackItem(val label: String, val group: Tracks.Group, val index: Int, val selected: Boolean)

    private fun openMenu(startTab: Int) {
        captionStyleOpen = false
        cancelHide()
        controls.animate().cancel()
        controls.visibility = View.GONE
        controlsVisible = false
        menu.show(
            listOf(
                MenuTab("Subtitles") { subtitleRows() },
                MenuTab("Audio") { audioRows() },
                MenuTab("Servers") { serverRows() },
                MenuTab("Quality") { qualityRows() }
            ),
            startTab
        )
    }

    private fun closeMenu() {
        captionStyleOpen = false
        menu.hide()
        showControls()
        btnPlay.requestFocus()
    }

    private fun tracksOf(type: Int): List<TrackItem> {
        val exo = player ?: return emptyList()
        val out = mutableListOf<TrackItem>()
        exo.currentTracks.groups.forEach { g ->
            if (g.type != type) return@forEach
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                out += TrackItem(trackLabel(g.getTrackFormat(i), type, out.size + 1), g, i, g.isTrackSelected(i))
            }
        }
        return out
    }

    private fun trackLabel(f: Format, type: Int, n: Int): String {
        val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }?.let {
            Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH).ifBlank { it }
        }
        return when (type) {
            C.TRACK_TYPE_AUDIO -> {
                val base = f.label?.takeIf { it.isNotBlank() } ?: lang ?: "Audio $n"
                val ch = when (f.channelCount) { 6 -> " · 5.1"; 8 -> " · 7.1"; 2 -> " · Stereo"; 1 -> " · Mono"; else -> "" }
                base + ch
            }
            C.TRACK_TYPE_VIDEO -> if (f.height > 0) "${f.height}p" else "Track $n"
            else -> f.label?.takeIf { it.isNotBlank() } ?: lang ?: "Subtitle $n"
        }
    }

    private fun selectTrack(type: Int, t: TrackItem) {
        val exo = player ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index))
            .build()
    }

    private fun setSubtitle(t: TrackItem?) {
        val exo = player ?: return
        if (t == null) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        } else selectTrack(C.TRACK_TYPE_TEXT, t)
        val prefs = AppPreferences.load(this)
        AppPreferences.save(this, prefs.copy(subtitlesEnabled = t != null))
    }

    private fun subtitleRows(): List<MenuRow> {
        if (captionStyleOpen) return captionStyleRows()
        val exo = player
        val textOff = exo == null || exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val rows = mutableListOf<MenuRow>()
        rows += MenuRow("Off", selected = textOff) { setSubtitle(null); menu.refresh() }
        tracksOf(C.TRACK_TYPE_TEXT).forEach { t ->
            rows += MenuRow(t.label, selected = !textOff && t.selected) { setSubtitle(t); menu.refresh() }
        }
        rows += MenuRow("Caption style   ›") { captionStyleOpen = true; menu.refresh(resetFocus = true) }
        return rows
    }

    private fun audioRows(): List<MenuRow> {
        val rows = mutableListOf<MenuRow>()
        val tracks = tracksOf(C.TRACK_TYPE_AUDIO)
        val known = tracks.groupBy { AudioLanguages.normalize(it.group.getTrackFormat(it.index).language.orEmpty()) }
        val choices = AudioLanguages.choices(nativeStreams.map { stream ->
            (stream.audioLanguages + AudioLanguages.advertised(stream.audioLang, stream.label) +
                when (stream.quality) { "dub" -> listOf("en"); "sub" -> listOf("ja"); else -> emptyList() }).distinct()
        })
        (known.keys.filter { it.isNotBlank() } + choices.keys).distinct().forEach { tag ->
            val embedded = known[tag].orEmpty()
            rows += MenuRow(AudioLanguages.display(tag), selected = !embedFallback && embedded.any { it.selected }) {
                selectedAudioLanguage = tag
                val track = embedded.firstOrNull { it.selected } ?: embedded.firstOrNull()
                if (track != null && !embedFallback) {
                    selectTrack(C.TRACK_TYPE_AUDIO, track)
                    menu.refresh()
                } else {
                    val index = AudioLanguages.preferredSource(choices[tag].orEmpty(), nativeIndex - 1)
                    if (index != null) {
                        val stream = nativeStreams[index]
                        if (stream.quality in listOf("sub", "dub")) AppPreferences.save(this, AppPreferences.load(this).copy(animeAudio = stream.quality))
                        val position = player?.currentPosition
                        menu.hide()
                        playNativeAt(index, position)
                    }
                }
            }
        }
        known[""].orEmpty().forEach { t -> rows += MenuRow(t.label, selected = t.selected) {
            selectedAudioLanguage = null
            selectTrack(C.TRACK_TYPE_AUDIO, t)
            menu.refresh()
        } }
        if (!discoveryComplete) rows += MenuRow("Finding more languages…") { }
        return rows
    }

    private fun serverRows(): List<MenuRow> {
        val rows = mutableListOf<MenuRow>()
        val current = nativeIndex - 1
        nativeStreams.forEachIndexed { i, s ->
            rows += MenuRow(s.label.ifBlank { "Source ${i + 1}" }, selected = !embedFallback && i == current) {
                val position = player?.currentPosition
                menu.hide()
                playNativeAt(i, position)
            }
        }
        embedList.forEachIndexed { i, (name, _) ->
            rows += MenuRow("Embed · $name", selected = embedFallback && i == embedIndex - 1) {
                menu.hide()
                openFallback(titleText, forceIndex = i)
            }
        }
        return rows
    }

    private fun qualityRows(): List<MenuRow> {
        val rows = mutableListOf<MenuRow>()
        val exo = player
        val video = tracksOf(C.TRACK_TYPE_VIDEO).distinctBy { it.label }.sortedByDescending { it.label.removeSuffix("p").toIntOrNull() ?: 0 }
        if (exo != null && video.size > 1) {
            val auto = exo.trackSelectionParameters.overrides.keys.none { it.type == C.TRACK_TYPE_VIDEO }
            rows += MenuRow("Auto", selected = auto) {
                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
                menu.refresh()
            }
            video.forEach { t ->
                rows += MenuRow(t.label, selected = !auto && t.selected) { selectTrack(C.TRACK_TYPE_VIDEO, t); menu.refresh() }
            }
        } else {
            nativeStreams.map { it.quality.ifBlank { it.label } }.filter { it.isNotBlank() && it != "sub" && it != "dub" }
                .distinct().forEach { q ->
                    rows += MenuRow(q) {
                        val idx = nativeStreams.indexOfFirst { it.quality == q || it.label.contains(q) }
                        if (idx >= 0) { val position = player?.currentPosition; menu.hide(); playNativeAt(idx, position) }
                    }
                }
        }
        return rows
    }

    // Caption style: Text color (White/Yellow/Cyan), Font size (Small/Normal/Large), Background (None/Semi/Solid)
    private val colorOpts = listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan")
    private val sizeOpts = listOf("small" to "Small", "medium" to "Normal", "large" to "Large")
    private val bgOpts = listOf("none" to "None", "semi" to "Semi-transparent Black", "solid" to "Solid Black")

    private fun bgKey(p: app.birchos.tv.data.SubtitlePrefs) = when {
        !p.background -> "none"
        p.backgroundOpacity >= 0.95f -> "solid"
        else -> "semi"
    }

    private fun <T> next(opts: List<Pair<String, T>>, cur: String): String {
        val i = opts.indexOfFirst { it.first == cur }
        return opts[(i + 1) % opts.size].first
    }

    private fun captionStyleRows(): List<MenuRow> {
        val p = AppPreferences.load(this).subtitle
        fun save(sp: app.birchos.tv.data.SubtitlePrefs) {
            AppPreferences.save(this, AppPreferences.load(this).copy(subtitle = sp))
            applyCaptionStyle()
            menu.refresh()
        }
        return listOf(
            MenuRow("‹   Back") { captionStyleOpen = false; menu.refresh(resetFocus = true) },
            MenuRow("Text color", AppPreferences.label(colorOpts, p.color)) { save(p.copy(color = next(colorOpts, p.color))) },
            MenuRow("Font size", AppPreferences.label(sizeOpts, p.size)) { save(p.copy(size = next(sizeOpts, p.size))) },
            MenuRow("Background", AppPreferences.label(bgOpts, bgKey(p))) {
                save(when (next(bgOpts, bgKey(p))) {
                    "none" -> p.copy(background = false)
                    "solid" -> p.copy(background = true, backgroundOpacity = 1f)
                    else -> p.copy(background = true, backgroundOpacity = 0.65f)
                })
            }
        )
    }

    private fun applyCaptionStyle() {
        val p = AppPreferences.load(this).subtitle
        val fg = when (p.color) { "yellow" -> 0xFFFFEB3B.toInt(); "cyan" -> 0xFF00E5FF.toInt(); else -> Color.WHITE }
        val bg = if (!p.background) Color.TRANSPARENT else ((p.backgroundOpacity.coerceIn(0f, 1f) * 255).toInt() shl 24)
        val sv = playerView.subtitleView ?: return
        sv.setStyle(CaptionStyleCompat(fg, bg, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null))
        sv.setFractionalTextSize(when (p.size) { "small" -> 0.042f; "large", "xlarge" -> 0.072f; else -> 0.0533f })
    }

    private fun subtitleMime(url: String): String {
        val u = url.substringBefore('?').lowercase(Locale.US)
        return when {
            u.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            u.endsWith(".ass") || u.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.TEXT_VTT
        }
    }

    private fun mediaItemFor(url: String, mime: String): MediaItem {
        val b = MediaItem.Builder().setUri(url).setMimeType(mime)
        if (currentSubs.isNotEmpty()) {
            b.setSubtitleConfigurations(currentSubs.mapIndexed { i, s ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(s.url))
                    .setId("ext$i")
                    .setMimeType(subtitleMime(s.url))
                    .setLanguage(s.lang.ifBlank { null })
                    .setLabel(s.label.ifBlank { "Subtitle ${i + 1}" })
                    .build()
            })
        }
        return b.build()
    }

    private fun showControls() {
        if (menu.isShowing) return
        controlsVisible = true
        controls.animate().cancel()
        if (controls.visibility != View.VISIBLE) {
            controls.alpha = 0f
            controls.visibility = View.VISIBLE
        }
        controls.animate().alpha(1f).setDuration(180).start()
        updateTitleVisibility()
        scheduleHide()
        if (currentFocus == null || currentFocus === root || currentFocus === playerView) {
            btnPlay.requestFocus()
        }
    }

    private fun hideControlsBar() {
        if (isPaused || menu.isShowing) return
        controlsVisible = false
        controls.animate().cancel()
        controls.animate().alpha(0f).setDuration(350).withEndAction {
            if (!controlsVisible) controls.visibility = View.GONE
        }.start()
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
                    updateEpisodeCards(pos, dur)
                    if (switching) return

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

    private fun playVod(id: String, type: ContentType, title: String, prepared: List<NativeVodStream> = emptyList()) {
        val generation = ++sourceGeneration
        var published = false
        fun publish(streams: List<NativeVodStream>, complete: Boolean) {
            runOnUiThread {
                if (isFinishing || isDestroyed || generation != sourceGeneration || vodId != id) return@runOnUiThread
                discoveryComplete = complete
                nativeStreams = streams
                if (!published && streams.isNotEmpty()) {
                    published = true
                    nativeIndex = 0
                    embedIndex = 0
                    startNextNative(title)
                } else if (complete && !published) {
                    published = true
                    if (!type.isAnime && embedList.isNotEmpty()) openFallback(title)
                    else status.text = "No streams for the selected audio. Menu = sources · Back = exit"
                }
                if (awaitingNativeSource && (nativeIndex < nativeStreams.size || complete)) startNextNative(title)
                if (menu.isShowing) menu.refresh()
            }
        }
        runOnUiThread { discoveryComplete = false; status.text = "Finding sources…" }
        val prefs = AppPreferences.load(this)
        embedList = runCatching { EndpointPolicy.embeds(id, type.isMovie) }.getOrDefault(emptyList())
        if (prepared.isNotEmpty()) { publish(prepared, true); return }
        // Anime uses direct MegaPlay HLS; missing preferred audio is never silently substituted.
        val megaplay = if (type.isAnime) {
            runCatching { AnimeStreamApi.resolve(id, prefs.animeAudio) }.getOrElse {
                Log.w(TAG, "AnimeStreamApi failed", it)
                emptyList()
            }
        } else emptyList()
        if (type.isAnime && megaplay.none { it.quality == prefs.animeAudio }) {
            publish(megaplay, true)
            runOnUiThread {
                status.visibility = View.VISIBLE
                status.text = "MegaPlay has no working ${if (prefs.animeAudio == "dub") "English Dub" else "Japanese Sub"} for this episode. Menu = choose audio/source · Back = exit"
            }
            return
        }
        val streams = if (megaplay.isNotEmpty()) megaplay else runCatching { VodApi.resolve(id, type.isMovie) { found, complete -> publish(found, complete) } }.getOrElse {
            Log.e(TAG, "VodApi.resolve failed", it)
            emptyList()
        }
        // Keep stable indices after the first published batch; MegaPlay already orders preferred audio first.
        publish(streams, true)
    }

    private fun playNativeAt(index: Int, position: Long? = null) {
        val selected = nativeStreams.getOrNull(index) ?: return
        if (vodType?.isAnime == true && selected.quality in listOf("sub", "dub")) {
            AppPreferences.save(this, AppPreferences.load(this).copy(animeAudio = selected.quality))
            selectedAudioLanguage = selected.audioLang
        }
        switchingResumePosition = position?.coerceAtLeast(0)
        nativeIndex = index
        startNextNative(titleText)
    }

    private fun startNextNative(title: String) {
        while (nativeIndex < nativeStreams.size && !AnimePlaybackPolicy.mayAutoPlay(
                vodType, nativeStreams[nativeIndex].quality, AppPreferences.load(this).animeAudio)) nativeIndex++
        val stream = nativeStreams.getOrNull(nativeIndex)
        if (stream == null) {
            if (!discoveryComplete) {
                awaitingNativeSource = true
                cancelStartupTimeout()
                releasePlayerOnly()
                status.visibility = View.VISIBLE
                status.text = "Finding more sources…"
            } else {
                awaitingNativeSource = false
                if (vodType?.isAnime == true) {
                    releasePlayerOnly()
                    status.visibility = View.VISIBLE
                    status.text = "The selected MegaPlay audio is unavailable. Menu = choose audio/source · Back = exit"
                } else openFallback(title)
            }
        } else {
            awaitingNativeSource = false
            nativeIndex++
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
        Toast.makeText(this, "Backup player: auto skip and next episode don't work here", Toast.LENGTH_LONG).show()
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
            val loadControl = DefaultLoadControl.Builder().apply {
                if (vodId != null) setBufferDurationsMs(25_000, 50_000, 1_000, 3_000)
            }.build()
            val exo = ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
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
                override fun onTracksChanged(tracks: Tracks) {
                    if (menu.isShowing) menu.refresh()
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
                            if (prefs.skipIntro && !introSkipped && vodType?.isMovie == false && vodId?.contains(":") == true && exo.currentPosition < prefs.introSkipSeconds * 1000L) {
                                // Auto-skip the intro once per episode (skip length is set in Settings)
                                val target = prefs.introSkipSeconds * 1000L
                                if (exo.duration > target * 3) {
                                    exo.seekTo(target)
                                    Toast.makeText(this@PlaybackActivity, "Skipped intro", Toast.LENGTH_SHORT).show()
                                    introSkipped = true
                                    btnSkipIntro.visibility = View.GONE
                                    introPill.visibility = View.GONE
                                }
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
                            if (upNext.advance(!nextEpisodeId.isNullOrBlank(), prefs.autoNextEpisode, exo.duration, exo.duration)) playNextEpisode()
                            else updateEpisodeCards(exo.duration, exo.duration)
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

            val tp = AppPreferences.load(this)
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !tp.subtitlesEnabled)
                .setPreferredTextLanguage(tp.subtitleLanguage)
                .apply {
                    if (selectedAudioLanguage != null) setPreferredAudioLanguage(selectedAudioLanguage)
                    else if (vodType?.isAnime == true) setPreferredAudioLanguage(if (tp.animeAudio == "dub") "en" else "ja")
                }
                .build()
            applyCaptionStyle()
            exo.setMediaItem(mediaItemFor(url, mimeType))
            val resumePosition = switchingResumePosition
            switchingResumePosition = null
            val saved = WatchProgress.load(this).firstOrNull { it.id == vodId && it.type == vodType }
            if (resumePosition != null) {
                exo.seekTo(resumePosition)
                introSkipped = resumePosition >= tp.introSkipSeconds * 1000L
            } else if (saved != null && saved.positionMs > 5_000 && saved.durationMs > 0 &&
                saved.positionMs < saved.durationMs - maxOf(10_000L, tp.outroSkipSeconds * 1000L)
            ) {
                exo.seekTo(saved.positionMs)
                introSkipped = saved.positionMs >= tp.introSkipSeconds * 1000L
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
        if (menu.isShowing) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_MENU) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (captionStyleOpen) { captionStyleOpen = false; menu.refresh(resetFocus = true) }
                    else closeMenu()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (nextCard.visibility == View.VISIBLE) {
            val key = event.keyCode
            if (key == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_DOWN) dismissNextCard()
                return true
            }
            if (currentFocus == nextPlay || currentFocus == nextCancel) {
                if (key in listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)) {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        if (currentFocus == nextPlay) nextCancel.requestFocus() else nextPlay.requestFocus()
                    }
                    return true
                }
                if (key in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A)) {
                    if (event.action == KeyEvent.ACTION_UP) currentFocus?.performClick()
                    return true
                }
            }
        }
        if (introPill.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && !controlsVisible) {
                if (event.action == KeyEvent.ACTION_DOWN) introPill.requestFocus()
                return true
            }
            if (currentFocus == introPill && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A)) {
                if (event.action == KeyEvent.ACTION_UP) introPill.performClick()
                return true
            }
        }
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
                    openMenu(2)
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
        prepareToken++
        main.removeCallbacksAndMessages(null)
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
        const val EXTRA_QUEUE_IDS = "queue_ids"
        const val EXTRA_QUEUE_TITLES = "queue_titles"
        const val EXTRA_QUEUE_POSTERS = "queue_posters"
        const val EXTRA_NEXT_EPISODE_TITLE = "next_episode_title"
    }
}
