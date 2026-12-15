package app.birchos.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.CatalogItem
import app.birchos.tv.data.ImageLoader
import kotlin.math.round

class HeroPresenter(private val onWatchNow: (CatalogItem) -> Unit) : Presenter() {
    class HeroViewHolder(view: View) : Presenter.ViewHolder(view) {
        val backdrop: ImageView = view.findViewById(R.id.hero_backdrop)
        val focusBorder: View = view.findViewById(R.id.hero_focus_border)
        val title: TextView = view.findViewById(R.id.hero_title)
        val rating: TextView = view.findViewById(R.id.hero_rating)
        val meta: TextView = view.findViewById(R.id.hero_meta)
        val overview: TextView = view.findViewById(R.id.hero_overview)
        val watchNow: TextView = view.findViewById(R.id.hero_watch_now)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_hero_card, parent, false)
        val holder = HeroViewHolder(view)
        view.setOnFocusChangeListener { v, focused ->
            holder.focusBorder.visibility = if (focused) View.VISIBLE else View.INVISIBLE
            v.animate().scaleX(if (focused) 1.02f else 1f).scaleY(if (focused) 1.02f else 1f).setDuration(140).start()
        }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as HeroViewHolder
        val catalogItem = item as CatalogItem
        holder.title.text = catalogItem.title
        holder.rating.text = "★ ${round(catalogItem.rating * 10) / 10}"
        holder.rating.visibility = if (catalogItem.rating > 0) View.VISIBLE else View.GONE
        holder.meta.text = catalogItem.type.wire().replaceFirstChar { it.uppercase() }
        holder.overview.text = catalogItem.overview
        ImageLoader.load(holder.backdrop, catalogItem.backdrop ?: catalogItem.poster)
        holder.view.setOnClickListener { onWatchNow(catalogItem) }
        holder.watchNow.isFocusable = true
        holder.watchNow.isClickable = true
        holder.watchNow.setOnClickListener { onWatchNow(catalogItem) }
        holder.watchNow.setOnKeyListener { _, keyCode, event ->
            if (event.action == android.view.KeyEvent.ACTION_UP &&
                (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                 keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                 keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A)
            ) {
                onWatchNow(catalogItem)
                true
            } else false
        }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {
        (viewHolder as HeroViewHolder).backdrop.setImageDrawable(null)
    }
}
