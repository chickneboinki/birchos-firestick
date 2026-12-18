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
    private val seasonNumber: Int = 1,
    private val fallbackStill: String? = null,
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
        // Always show Sx Ey style label like Prime
        h.number.text = "S${seasonNumber} E${ep.number}"
        val title = ep.title.trim().ifBlank { "Episode ${ep.number}" }
        h.title.text = title
        h.title.visibility = View.VISIBLE
        val overview = ep.overview.trim()
        if (overview.isNotEmpty()) {
            h.overview.text = overview
            h.overview.visibility = View.VISIBLE
        } else {
            h.overview.text = "Season $seasonNumber · Episode ${ep.number}"
            h.overview.visibility = View.VISIBLE
        }
        ImageLoader.load(h.still, ep.still ?: fallbackStill)
        val prog = progressById[ep.id]
        if (prog != null && prog.progress in 0.03f..0.95f) {
            h.track.visibility = View.VISIBLE
            h.fill.post {
                val w = (h.track.width * prog.progress).toInt().coerceAtLeast(6)
                val lp = h.fill.layoutParams
                lp.width = w
                h.fill.layoutParams = lp
            }
        } else {
            h.track.visibility = View.GONE
        }
        h.root.setOnClickListener { onClick(ep) }
        h.root.setOnFocusChangeListener { v, focused ->
            v.animate().scaleX(if (focused) 1.05f else 1f).scaleY(if (focused) 1.05f else 1f)
                .setDuration(130).start()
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
