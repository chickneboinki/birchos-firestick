package app.birchos.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.leanback.widget.Presenter
import app.birchos.tv.R
import app.birchos.tv.data.CatalogItem
import app.birchos.tv.data.ContentType
import app.birchos.tv.data.ImageLoader
import kotlin.math.round

/** Poster card chrome matched to website Shell Card: rating badge top-left, title + type meta. */
class CardPresenter : Presenter() {
    class CardViewHolder(view: View) : Presenter.ViewHolder(view) {
        val root: FrameLayout = view.findViewById(R.id.poster_root)
        val image: ImageView = view.findViewById(R.id.poster_image)
        val title: TextView = view.findViewById(R.id.poster_title)
        val meta: TextView = view.findViewById(R.id.poster_meta)
        val rating: TextView = view.findViewById(R.id.poster_rating)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_poster_card, parent, false)
        val holder = CardViewHolder(view)
        holder.root.setOnFocusChangeListener { v, focused ->
            val s = if (focused) 1.08f else 1f
            v.animate().scaleX(s).scaleY(s).translationZ(if (focused) 12f else 0f)
                .setDuration(180).setInterpolator(android.view.animation.DecelerateInterpolator(1.4f)).start()
        }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as CardViewHolder
        val catalogItem = item as CatalogItem
        holder.title.text = catalogItem.title
        holder.meta.text = when (catalogItem.type) {
            ContentType.MOVIE -> "Film"
            ContentType.SERIES -> "Series"
            ContentType.ANIME, ContentType.ANIME_MOVIE -> "Anime"
        }
        if (catalogItem.rating > 0) {
            holder.rating.visibility = View.VISIBLE
            holder.rating.text = "★ ${round(catalogItem.rating * 10) / 10}"
        } else {
            holder.rating.visibility = View.GONE
        }
        ImageLoader.load(holder.image, catalogItem.poster ?: catalogItem.backdrop)
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {
        (viewHolder as CardViewHolder).image.setImageDrawable(null)
    }
}
