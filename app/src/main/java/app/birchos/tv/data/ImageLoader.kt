package app.birchos.tv.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import android.widget.Toast
import java.util.concurrent.Executors

/** Minimal image loader: async decode off a small thread pool, LRU memory cache, tag-based stale-request guard. */
object ImageLoader {
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private val reported = java.util.concurrent.atomic.AtomicBoolean(false)

    fun load(view: ImageView, url: String?) {
        val appContext = view.context.applicationContext
        view.tag = url
        if (url.isNullOrBlank()) {
            view.setImageDrawable(null)
            return
        }
        cache.get(url)?.let { view.setImageBitmap(it); return }
        view.setImageDrawable(null)
        pool.execute {
            val result = runCatching {
                val bytes = Http.getBitmap(url)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            val bitmap = result.getOrNull()
            if (bitmap == null) {
                if (reported.compareAndSet(false, true)) {
                    val msg = result.exceptionOrNull()?.message ?: "could not decode image"
                    main.post { Toast.makeText(appContext, "Poster error: $msg", Toast.LENGTH_LONG).show() }
                }
                return@execute
            }
            cache.put(url, bitmap)
            main.post { if (view.tag == url) view.setImageBitmap(bitmap) }
        }
    }
}
