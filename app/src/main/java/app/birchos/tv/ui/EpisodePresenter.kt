package app.birchos.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.Episode
import app.birchos.tv.data.ImageLoader
import app.birchos.tv.data.ProgressEntry

class EpisodePresenter(
    private val progressById: Map<String, ProgressEntry> = emptyMap(),
    private val onClick: (Episode) -> Unit
) : Presenter() {

    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.view_episode_item, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val ep = item as? Episode ?: return
        val h = viewHolder as VH
        h.number.text = "E${ep.number}"
        h.title.text = ep.title.ifBlank { "Episode ${ep.number}" }
        h.overview.text = ep.overview.ifBlank { "" }
        h.overview.visibility = if (ep.overview.isBlank()) View.GONE else View.VISIBLE
        ImageLoader.load(h.still, ep.still)
        val prog = progressById[ep.id]
        if (prog != null && prog.progress in 0.03f..0.95f) {
            h.track.visibility = View.VISIBLE
            h.fill.post {
                val w = (h.track.width * prog.progress).toInt().coerceAtLeast(4)
                val lp = h.fill.layoutParams
                lp.width = w
                h.fill.layoutParams = lp
            }
        } else {
            h.track.visibility = View.GONE
        }
        h.root.setOnClickListener { onClick(ep) }
        h.root.setOnFocusChangeListener { v, focused ->
            v.animate().scaleX(if (focused) 1.04f else 1f).scaleY(if (focused) 1.04f else 1f)
                .setDuration(140).start()
        }
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) {}

    private class VH(v: View) : ViewHolder(v) {
        val root: View = v.findViewById(R.id.episode_root)
        val still: ImageView = v.findViewById(R.id.episode_still)
        val number: TextView = v.findViewById(R.id.episode_number)
        val title: TextView = v.findViewById(R.id.episode_title)
        val overview: TextView = v.findViewById(R.id.episode_overview)
        val track: FrameLayout = v.findViewById(R.id.episode_progress_track)
        val fill: View = v.findViewById(R.id.episode_progress_fill)
    }
}
