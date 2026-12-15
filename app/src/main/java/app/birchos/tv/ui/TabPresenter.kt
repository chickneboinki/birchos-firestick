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

class TabPresenter : Presenter() {
    class TabViewHolder(view: View) : Presenter.ViewHolder(view) {
        val label: TextView = view.findViewById(R.id.tab_label)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_tab_item, parent, false)
        val holder = TabViewHolder(view)
        holder.label.setOnFocusChangeListener { v, focused ->
            applyStyle(holder, focused)
        }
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
        val liveGold = tabItem.tab == Tab.LIVE || tabItem.tab == Tab.SPORTS
        when {
            focused -> {
                holder.label.background = ContextCompat.getDrawable(context, R.drawable.tab_focus_bg)
                holder.label.setTextColor(ContextCompat.getColor(context, R.color.accent))
                holder.label.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start()
            }
            tabItem.selected -> {
                holder.label.background = ContextCompat.getDrawable(
                    context,
                    if (liveGold) R.drawable.tab_live_selected_bg else R.drawable.tab_selected_bg
                )
                holder.label.setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (liveGold) R.color.btn_primary_text else R.color.text_primary
                    )
                )
                holder.label.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
            else -> {
                holder.label.background = null
                holder.label.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                holder.label.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
        }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
