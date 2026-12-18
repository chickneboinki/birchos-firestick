package app.birchos.tv.ui

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.CatalogItem
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.ImageLoader
import kotlin.math.round

class HeroPresenter(
    private val onOpen: (CatalogItem) -> Unit,
    private val onPlay: (CatalogItem) -> Unit
) : Presenter() {
    class HeroViewHolder(view: View) : Presenter.ViewHolder(view) {
        val backdrop: ImageView = view.findViewById(R.id.hero_image)
        val badge: TextView = view.findViewById(R.id.hero_badge)
        val title: TextView = view.findViewById(R.id.hero_title)
        val rating: TextView = view.findViewById(R.id.hero_rating)
        val meta: TextView = view.findViewById(R.id.hero_meta)
        val overview: TextView = view.findViewById(R.id.hero_overview)
        val watchNow: TextView = view.findViewById(R.id.hero_watch_now)
        val more: TextView = view.findViewById(R.id.hero_more)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_hero_card, parent, false)
        val holder = HeroViewHolder(view)
        view.setOnFocusChangeListener { v, focused ->
            v.animate().scaleX(if (focused) 1.015f else 1f).scaleY(if (focused) 1.015f else 1f)
                .setDuration(140).start()
        }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as HeroViewHolder
        val catalogItem = item as CatalogItem
        holder.title.text = catalogItem.title
        holder.badge.text = when (catalogItem.type) {
            ContentType.MOVIE -> "FEATURED FILM"
            ContentType.SERIES -> "FEATURED SERIES"
            ContentType.ANIME, ContentType.ANIME_MOVIE -> "FEATURED ANIME"
        }
        if (catalogItem.rating > 0) {
            holder.rating.visibility = View.VISIBLE
            holder.rating.text = "★ ${round(catalogItem.rating * 10) / 10}"
        } else {
            holder.rating.visibility = View.GONE
        }
        holder.meta.text = when (catalogItem.type) {
            ContentType.MOVIE -> "Film"
            ContentType.SERIES -> "TV Series"
            ContentType.ANIME, ContentType.ANIME_MOVIE -> "Anime"
        }
        holder.overview.text = catalogItem.overview
        ImageLoader.load(holder.backdrop, catalogItem.backdrop ?: catalogItem.poster)

        holder.view.setOnClickListener { onOpen(catalogItem) }
        holder.watchNow.isFocusable = true
        holder.watchNow.isClickable = true
        holder.watchNow.setOnClickListener { onPlay(catalogItem) }
        holder.watchNow.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_BUTTON_A)
            ) {
                onPlay(catalogItem)
                true
            } else false
        }
        holder.more.isFocusable = true
        holder.more.isClickable = true
        holder.more.setOnClickListener { onOpen(catalogItem) }
        holder.more.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_BUTTON_A)
            ) {
                onOpen(catalogItem)
                true
            } else false
        }
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {
        (viewHolder as HeroViewHolder).backdrop.setImageDrawable(null)
    }
}
