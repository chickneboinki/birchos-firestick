package app.birchos.tv.player

import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MenuRow(
    val label: String,
    val detail: String = "",
    val selected: Boolean = false,
    val onClick: () -> Unit
)

class MenuTab(val title: String, val rows: () -> List<MenuRow>)

/**
 * Netflix-style slide-over menu drawn inside the player (no system dialogs).
 * Transparent dark gradient panel on the right with tabs (Subtitles / Audio / Servers ...).
 */
class PlayerMenu(context: Context) : FrameLayout(context) {
    private val panelWidth = dp(430)
    private val tabRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(28), dp(36), dp(20), dp(12))
    }
    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(4), dp(20), dp(40))
    }
    private val scroll = ScrollView(context).apply {
        isFillViewport = false
        isVerticalScrollBarEnabled = false
        addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0x00000000, 0xE6000000.toInt(), 0xF5000000.toInt())
        )
        addView(tabRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private var tabs: List<MenuTab> = emptyList()
    private var tabIndex = 0
    private val easing: TimeInterpolator = DecelerateInterpolator(1.6f)

    private var closing = false
    val isShowing: Boolean get() = visibility == View.VISIBLE && !closing

    init {
        visibility = View.GONE
        isClickable = false
        addView(panel, LayoutParams(panelWidth, LayoutParams.MATCH_PARENT, Gravity.END))
    }

    fun show(tabs: List<MenuTab>, startTab: Int = 0) {
        this.tabs = tabs
        tabIndex = startTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        closing = false
        panel.animate().cancel()
        buildTabs()
        buildRows(focusSelected = true)
        visibility = View.VISIBLE
        panel.translationX = panelWidth.toFloat()
        panel.alpha = 0f
        panel.animate().translationX(0f).alpha(1f).setDuration(220).setInterpolator(easing).start()
    }

    fun hide() {
        if (!isShowing) return
        closing = true
        panel.animate().translationX(panelWidth.toFloat()).alpha(0f).setDuration(160).setInterpolator(easing)
            .withEndAction { if (closing) { visibility = View.GONE; closing = false } }.start()
    }

    /** Re-render current tab rows (after a selection changes state). */
    fun refresh(resetFocus: Boolean = false) {
        val focusedIndex = if (resetFocus) 0 else (0 until list.childCount).firstOrNull { list.getChildAt(it).hasFocus() } ?: 0
        buildRows(focusSelected = false, restoreIndex = focusedIndex)
    }

    private fun buildTabs() {
        tabRow.removeAllViews()
        tabs.forEachIndexed { i, tab ->
            val tv = TextView(context).apply {
                id = View.generateViewId()
                text = tab.title
                textSize = 17f
                typeface = if (i == tabIndex) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (i == tabIndex) Color.WHITE else 0x99FFFFFF.toInt())
                setPadding(dp(14), dp(8), dp(14), dp(8))
                isFocusable = true
                isFocusableInTouchMode = true
                background = underline(i == tabIndex, false)
                nextFocusUpId = id
                setOnFocusChangeListener { v, has ->
                    v.background = underline(i == tabIndex, has)
                    if (has && i != tabIndex) {
                        tabIndex = i
                        buildTabs()
                        buildRows(focusSelected = false)
                        tabRow.getChildAt(i)?.requestFocus()
                    }
                }
                setOnClickListener { list.getChildAt(0)?.requestFocus() }
            }
            tabRow.addView(tv)
        }
    }

    private fun buildRows(focusSelected: Boolean, restoreIndex: Int = -1) {
        list.removeAllViews()
        val rows = tabs.getOrNull(tabIndex)?.rows?.invoke().orEmpty()
        if (rows.isEmpty()) {
            list.addView(TextView(context).apply {
                text = "Nothing available for this video"
                textSize = 16f
                setTextColor(0x99FFFFFF.toInt())
                setPadding(dp(14), dp(14), dp(14), dp(14))
            })
            return
        }
        var selectedView: View? = null
        rows.forEach { row ->
            val v = rowView(row)
            list.addView(v)
            if (row.selected && selectedView == null) selectedView = v
        }
        val target: View? = when {
            restoreIndex >= 0 -> list.getChildAt(restoreIndex.coerceAtMost(list.childCount - 1))
            focusSelected -> selectedView ?: list.getChildAt(0)
            else -> null
        }
        target?.post { target.requestFocus() }
    }

    private fun rowView(row: MenuRow): View {
        val tv = TextView(context)
        tv.id = View.generateViewId()
        tv.text = (if (row.selected) "✓   " else "      ") + row.label +
            (if (row.detail.isNotBlank()) "     ${row.detail}" else "")
        tv.textSize = 19f
        tv.typeface = if (row.selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        tv.setTextColor(if (row.selected) Color.WHITE else 0xCCFFFFFF.toInt())
        tv.setPadding(dp(16), dp(13), dp(16), dp(13))
        tv.isFocusable = true
        tv.isFocusableInTouchMode = true
        tv.background = rowBg(false)
        tv.nextFocusLeftId = tv.id
        tv.nextFocusRightId = tv.id
        tv.nextFocusDownId = View.NO_ID
        tv.setOnFocusChangeListener { v, has ->
            v.background = rowBg(has)
            v.animate().scaleX(if (has) 1.03f else 1f).scaleY(if (has) 1.03f else 1f).setDuration(120).start()
            v.setTextColor(if (has) Color.WHITE else if (row.selected) Color.WHITE else 0xCCFFFFFF.toInt())
        }
        tv.setOnClickListener { row.onClick() }
        tv.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) }
        return tv
    }

    private fun rowBg(focused: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(8).toFloat()
        setColor(if (focused) 0x40FFFFFF else Color.TRANSPARENT)
        if (focused) setStroke(dp(2), Color.WHITE)
    }

    private fun underline(selected: Boolean, focused: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(6).toFloat()
        setColor(if (focused) 0x33FFFFFF else Color.TRANSPARENT)
        if (selected) setStroke(0, Color.TRANSPARENT)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
