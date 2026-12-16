package app.birchos.tv.player

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import app.birchos.tv.data.TvApi
import java.util.concurrent.Executors

/**
 * On-screen display overlay for Live TV playback.
 * Shows channel info, current program, and controls on D-pad interaction.
 */
class LiveOverlay(
    private val activity: Activity,
    private val root: ViewGroup
) {
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newSingleThreadExecutor()
    private var hideTask: Runnable? = null
    private var channelName: String = ""
    private var programTitle: String = ""
    private var isShowing = false

    private val overlay: FrameLayout by lazy {
        FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
        }
    }

    private val topBar: LinearLayout by lazy {
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 32, 48, 24)
            background = GradientDrawable().apply {
                colors = intArrayOf(
                    Color.argb(200, 0, 0, 0),
                    Color.argb(0, 0, 0, 0)
                )
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.TOP }
        }
    }

    private val channelLabel: TextView by lazy {
        TextView(activity).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }
    }

    private val programLabel: TextView by lazy {
        TextView(activity).apply {
            setTextColor(Color.argb(220, 255, 255, 255))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        }
    }

    private val bottomBar: LinearLayout by lazy {
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(32, 16, 32, 48)
            background = GradientDrawable().apply {
                colors = intArrayOf(
                    Color.argb(0, 0, 0, 0),
                    Color.argb(180, 0, 0, 0)
                )
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.BOTTOM }
        }
    }

    private val hintLabel: TextView by lazy {
        TextView(activity).apply {
            setTextColor(Color.argb(180, 255, 255, 255))
            textSize = 14f
            text = "OK · Channel info   |   ← → · Prev / Next   |   BACK · Exit"
            gravity = Gravity.CENTER
        }
    }

    init {
        topBar.addView(channelLabel)
        topBar.addView(programLabel)
        bottomBar.addView(hintLabel)
        overlay.addView(topBar)
        overlay.addView(bottomBar)
        root.addView(overlay)
        overlay.visibility = View.GONE
    }

    fun setChannel(name: String, program: String = "") {
        channelName = name
        programTitle = program
        channelLabel.text = name
        programLabel.text = program.ifBlank { "Live" }
    }

    fun show(timeoutMs: Long = 4000L) {
        if (isShowing) {
            scheduleHide(timeoutMs)
            return
        }
        isShowing = true
        overlay.visibility = View.VISIBLE
        topBar.alpha = 0f
        bottomBar.alpha = 0f
        topBar.animate().alpha(1f).setDuration(200).start()
        bottomBar.animate().alpha(1f).setDuration(200).start()
        scheduleHide(timeoutMs)
    }

    fun hide() {
        if (!isShowing) return
        isShowing = false
        main.removeCallbacks(hideTask)
        topBar.animate().alpha(0f).setDuration(200).withEndAction {
            overlay.visibility = View.GONE
        }.start()
        bottomBar.animate().alpha(0f).setDuration(200).start()
    }

    private fun scheduleHide(timeoutMs: Long) {
        main.removeCallbacks(hideTask)
        hideTask = Runnable { hide() }
        main.postDelayed(hideTask!!, timeoutMs)
    }

    fun onKey(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                show()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                show()
                return false // let parent handle channel change
            }
            KeyEvent.KEYCODE_BACK -> {
                if (isShowing) {
                    hide()
                    return true
                }
            }
        }
        return false
    }

    fun release() {
        main.removeCallbacks(hideTask)
        pool.shutdownNow()
    }
}
