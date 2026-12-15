package app.birchos.tv.data

import android.content.Context
import app.birchos.tv.BuildConfig
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object Session {
    val worker: ExecutorService = Executors.newFixedThreadPool(3)

    var origin: String = ""
        private set
    lateinit var tvApi: TvApi
        private set
    lateinit var catalogApi: CatalogApi
        private set

    val isConnected: Boolean get() = origin.isNotBlank()

    fun restore(context: Context) {
        val saved = context.getSharedPreferences("service", Context.MODE_PRIVATE).getString("origin", BuildConfig.BASE_URL) ?: ""
        connect(context, saved.ifBlank { BuildConfig.BASE_URL })
    }

    fun connect(context: Context, origin: String) {
        this.origin = origin
        tvApi = TvApi(origin)
        catalogApi = CatalogApi(origin)
        context.getSharedPreferences("service", Context.MODE_PRIVATE).edit().putString("origin", origin).apply()
    }
}
