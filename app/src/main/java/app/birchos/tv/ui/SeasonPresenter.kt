package app.birchos.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.Season

class SeasonPresenter(private val onSelect: (Season) -> Unit) : Presenter() {
    class SeasonViewHolder(view: View) : Presenter.ViewHolder(view)

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_tab_item, parent, false)
        return SeasonViewHolder(view)
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val season = item as Season
        val label = viewHolder.view.findViewById<TextView>(R.id.tab_label)
        label.text = "Season ${season.number}"
        label.setBackgroundResource(R.drawable.tab_unselected_bg)
        label.setTextColor(0xFFD5D9DE.toInt())
        label.isFocusable = true
        label.setOnFocusChangeListener { v, has ->
            if (has) {
                v.setBackgroundResource(R.drawable.tab_selected_bg)
                (v as TextView).setTextColor(0xFF0F171E.toInt())
            } else {
                v.setBackgroundResource(R.drawable.tab_unselected_bg)
                (v as TextView).setTextColor(0xFFD5D9DE.toInt())
            }
            val s = if (has) 1.04f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }
        label.isClickable = true
        label.setOnClickListener { onSelect(season) }
        label.setOnKeyListener { _, keyCode, event ->
            if (event.action == android.view.KeyEvent.ACTION_UP &&
                (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                 keyCode == android.view.KeyEvent.KEYCODE_ENTER)
            ) {
                onSelect(season)
                true
            } else false
        }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
