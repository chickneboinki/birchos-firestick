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
import app.birchos.tv.data.ImageLoader
import kotlin.math.round

/** Renders a [CatalogItem] as a poster card with a focus border + scale-up animation, matching the Leanback focus affordance used everywhere else. */
class CardPresenter : Presenter() {
    class CardViewHolder(view: View) : Presenter.ViewHolder(view) {
        val root: FrameLayout = view.findViewById(R.id.poster_root)
        val image: ImageView = view.findViewById(R.id.poster_image)
        val title: TextView = view.findViewById(R.id.poster_title)
        val rating: TextView = view.findViewById(R.id.poster_rating)
    }

    override fun onCreateViewHolder(parent: ViewGroup): Presenter.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.view_poster_card, parent, false)
        val holder = CardViewHolder(view)
        holder.root.setOnFocusChangeListener { v, focused ->
            v.animate().scaleX(if (focused) 1.08f else 1f).scaleY(if (focused) 1.08f else 1f).setDuration(140).start()
        }
        return holder
    }

    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any?) {
        val holder = viewHolder as CardViewHolder
        val catalogItem = item as CatalogItem
        holder.title.text = catalogItem.title
        holder.rating.text = "★ ${round(catalogItem.rating * 10) / 10}"
        holder.rating.visibility = if (catalogItem.rating > 0) View.VISIBLE else View.GONE
        ImageLoader.load(holder.image, catalogItem.poster ?: catalogItem.backdrop)
    }

    override fun onUnbindViewHolder(viewHolder: Presenter.ViewHolder) {
        (viewHolder as CardViewHolder).image.setImageDrawable(null)
    }
}
