package app.birchos.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.leanback.widget.Presenter
import app.birchos.tv.R

enum class Tab(val label: Int) {
    HOME(R.string.tab_home), MOVIES(R.string.tab_movies), TV(R.string.tab_tv),
    ANIME(R.string.tab_anime), LIVE(R.string.tab_live), SPORTS(R.string.tab_sports),
    SETTINGS(R.string.tab_settings)
}

class TabItem(val tab: Tab) {
    var selected: Boolean = false
}

/** Prime Video–style top pills: selected = white fill + dark text. */
class TabPresenter : Presenter() {
    class TabViewHolder(view: View) : Presenter.ViewHolder(view) {
        val label: TextView = view.findViewById(R.id.tab_label)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_tab_item, parent, false)
        val holder = TabViewHolder(view)
        holder.label.setOnFocusChangeListener { _, focused -> applyStyle(holder, focused) }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as TabViewHolder
        val tabItem = item as TabItem
        holder.label.tag = tabItem
        holder.label.text = holder.view.context.getString(tabItem.tab.label)
        applyStyle(holder, holder.label.isFocused)
    }

    private fun applyStyle(holder: TabViewHolder, focused: Boolean) {
        val tabItem = holder.label.tag as? TabItem ?: return
        val context = holder.view.context
        when {
            focused || tabItem.selected -> {
                // White pill, dark label — matches Prime selected tab
                holder.label.background = ContextCompat.getDrawable(context, R.drawable.tab_selected_bg)
                holder.label.setTextColor(0xFF0F171E.toInt())
                holder.label.animate().scaleX(if (focused) 1.04f else 1f).scaleY(if (focused) 1.04f else 1f)
                    .setDuration(100).start()
            }
            else -> {
                holder.label.background = ContextCompat.getDrawable(context, R.drawable.tab_unselected_bg)
                holder.label.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                holder.label.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
            }
        }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
