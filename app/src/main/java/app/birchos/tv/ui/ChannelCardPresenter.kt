package app.birchos.tv.ui

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.Channel

class ChannelCardPresenter(
    private val onSelect: (Channel) -> Unit,
    private val onTune: (Channel) -> Unit
) : Presenter() {

    private val badgeColors = intArrayOf(
        R.color.badge_gold,
        R.color.badge_red,
        R.color.badge_blue,
        R.color.badge_purple,
        R.color.badge_green,
        R.color.badge_brown,
        R.color.badge_teal,
        R.color.badge_orange
    )

    class ChannelViewHolder(view: View) : Presenter.ViewHolder(view) {
        val root: FrameLayout = view.findViewById(R.id.channel_root)
        val letter: TextView = view.findViewById(R.id.channel_letter)
        val name: TextView = view.findViewById(R.id.channel_name)
        val subtitle: TextView = view.findViewById(R.id.channel_subtitle)
        val onAirDot: View = view.findViewById(R.id.channel_on_air_dot)
        val onAir: TextView = view.findViewById(R.id.channel_on_air)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_channel_card, parent, false)
        val holder = ChannelViewHolder(view)
        holder.root.setOnFocusChangeListener { v, focused ->
            v.background = ContextCompat.getDrawable(
                v.context,
                if (focused) R.drawable.channel_card_selected else R.drawable.channel_card_bg
            )
            if (focused) {
                val channel = v.tag as? Channel
                if (channel != null) onSelect(channel)
            }
        }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as ChannelViewHolder
        val channel = item as Channel
        val context = holder.view.context
        holder.root.tag = channel

        val letter = channel.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        holder.letter.text = letter
        val colorRes = badgeColors[Math.floorMod(channel.name.hashCode(), badgeColors.size)]
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * context.resources.displayMetrics.density
            setColor(ContextCompat.getColor(context, colorRes))
        }
        holder.letter.background = bg

        holder.name.text = channel.name
        holder.subtitle.text = channel.category.ifBlank { channel.availability }.ifBlank { "Live" }

        val newsLike = channel.category.contains("news", true) || channel.name.contains("news", true)
        holder.onAirDot.background = ContextCompat.getDrawable(
            context,
            if (newsLike) R.drawable.on_air_dot_red else R.drawable.on_air_dot_gold
        )
        holder.onAir.setTextColor(
            ContextCompat.getColor(context, if (newsLike) R.color.on_air_red else R.color.on_air_gold)
        )

        holder.root.setOnClickListener { onTune(channel) }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {
        (viewHolder as ChannelViewHolder).root.tag = null
    }
}
