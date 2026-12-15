package app.birchos.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.Channel

class ChannelCardPresenter(private val onTune: (Channel) -> Unit) : Presenter() {
    class ChannelViewHolder(view: View) : Presenter.ViewHolder(view) {
        val root: FrameLayout = view.findViewById(R.id.channel_root)
        val name: TextView = view.findViewById(R.id.channel_name)
        val category: TextView = view.findViewById(R.id.channel_category)
        val availability: TextView = view.findViewById(R.id.channel_availability)
        val focusBorder: View = view.findViewById(R.id.channel_focus_border)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_channel_card, parent, false)
        val holder = ChannelViewHolder(view)
        holder.root.setOnFocusChangeListener { v, focused ->
            holder.focusBorder.visibility = if (focused) View.VISIBLE else View.INVISIBLE
            v.animate().scaleX(if (focused) 1.04f else 1f).scaleY(if (focused) 1.04f else 1f).setDuration(120).start()
        }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as ChannelViewHolder
        val channel = item as Channel
        holder.name.text = channel.name
        holder.category.text = channel.category
        holder.availability.text = channel.availability
        holder.root.setOnClickListener { onTune(channel) }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {}
}
