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
    ANIME(R.string.tab_anime), LIVE(R.string.tab_live), SPORTS(R.string.tab_sports)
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
        return TabViewHolder(view)
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as TabViewHolder
        val tabItem = item as TabItem
        val context = holder.view.context
        holder.label.text = context.getString(tabItem.tab.label)
        holder.label.background = if (tabItem.selected) ContextCompat.getDrawable(context, R.drawable.tab_selected_bg) else null
        holder.label.setTextColor(ContextCompat.getColor(context, if (tabItem.selected) R.color.text_primary else R.color.text_secondary))
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
