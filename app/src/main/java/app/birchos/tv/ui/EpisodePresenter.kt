package app.birchos.tv.ui

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.Episode

class EpisodePresenter(private val onPlay: (Episode) -> Unit) : Presenter() {
    class VH(view: View) : Presenter.ViewHolder(view) {
        val root: View = view.findViewById(R.id.episode_root)
        val number: TextView = view.findViewById(R.id.episode_number)
        val title: TextView = view.findViewById(R.id.episode_title)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_episode_item, parent, false)
        val holder = VH(view)
        holder.root.isFocusable = true
        holder.root.isFocusableInTouchMode = true
        holder.root.isClickable = true
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as VH
        val ep = item as Episode
        holder.number.text = "E${ep.number}"
        holder.title.text = ep.title.ifBlank { "Episode ${ep.number}" }
        holder.root.setOnClickListener { onPlay(ep) }
        holder.root.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A)
            ) {
                onPlay(ep)
                true
            } else false
        }
        holder.root.setOnFocusChangeListener { v, focused ->
            v.animate().scaleX(if (focused) 1.06f else 1f).scaleY(if (focused) 1.06f else 1f).setDuration(100).start()
            v.background = if (focused) Glow.drawable(v.context, android.graphics.drawable.ColorDrawable(0x22FFFFFF), 10)
            else android.graphics.drawable.ColorDrawable(0)
        }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
