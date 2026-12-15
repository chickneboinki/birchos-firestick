package app.birchos.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.Episode

class EpisodePresenter(private val onSelect: (Episode) -> Unit) : Presenter() {
    class EpisodeViewHolder(view: View) : Presenter.ViewHolder(view) {
        val number: TextView = view.findViewById(R.id.episode_number)
        val title: TextView = view.findViewById(R.id.episode_title)
        val overview: TextView = view.findViewById(R.id.episode_overview)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_episode_item, parent, false)
        return EpisodeViewHolder(view)
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as EpisodeViewHolder
        val episode = item as Episode
        holder.number.text = "${episode.number}"
        holder.title.text = episode.title
        holder.overview.text = episode.overview
        holder.view.setOnClickListener { onSelect(episode) }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
