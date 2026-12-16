package app.birchos.tv.ui

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View

/** Gold selection glow (soft outer halo + crisp inner border) for focused items on the detail page. */
object Glow {
    private const val GOLD = 0xFFE8C15A.toInt()
    private const val HALO = 0x66E8C15A

    fun drawable(context: Context, base: Drawable?, radiusDp: Int = 12): Drawable {
        val d = context.resources.displayMetrics.density
        val halo = GradientDrawable().apply {
            cornerRadius = (radiusDp + 4) * d
            setStroke((8 * d).toInt(), HALO)
            setColor(0)
        }
        val border = GradientDrawable().apply {
            cornerRadius = radiusDp * d
            setStroke((3 * d).toInt(), GOLD)
            setColor(0)
        }
        val layers = mutableListOf<Drawable>()
        base?.let { layers += it.constantState?.newDrawable()?.mutate() ?: it }
        layers += halo
        layers += border
        return LayerDrawable(layers.toTypedArray())
    }

    fun attach(v: View, radiusDp: Int = 12) {
        val normal = v.background
        v.setOnFocusChangeListener { view, has ->
            view.background = if (has) drawable(view.context, normal, radiusDp) else normal
            val s = if (has) 1.07f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(160)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.4f)).start()
        }
    }
}
