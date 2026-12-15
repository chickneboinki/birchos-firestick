package app.birchos.tv.data

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import app.birchos.tv.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdate(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String,
    val force: Boolean
)

/**
 * Checks {origin}/api/public/app/version for a newer APK.
 * Expected JSON:
 * {
 *   "versionCode": 3,
 *   "versionName": "0.3.0",
 *   "apkUrl": "https://.../BirchOS-TV.apk",
 *   "changelog": "optional",
 *   "force": false
 * }
 *
 * Also accepts GitHub Releases asset URLs. Download + FileProvider install.
 */
object UpdateChecker {
    private const val TAG = "BirchUpdate"
    private const val PREFS = "birch_update"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_SKIPPED = "skipped_code"
    private val main = Handler(Looper.getMainLooper())

    /** Call from main activity after Session is connected. Non-blocking. */
    fun checkOnLaunch(activity: Activity, forcePrompt: Boolean = false) {
        if (!Session.isConnected) return
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        val now = System.currentTimeMillis()
        // At most once every 6 hours unless forced
        if (!forcePrompt && now - last < 6 * 60 * 60 * 1000L) return
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()

        Session.worker.execute {
            runCatching { fetchUpdate(Session.origin) }
                .onSuccess { update ->
                    if (update == null) return@onSuccess
                    if (update.versionCode <= BuildConfig.VERSION_CODE) return@onSuccess
                    val skipped = prefs.getInt(KEY_SKIPPED, 0)
                    if (!forcePrompt && !update.force && skipped == update.versionCode) return@onSuccess
                    main.post {
                        if (!activity.isFinishing) prompt(activity, update)
                    }
                }
                .onFailure { e -> Log.w(TAG, "update check failed: ${e.message}") }
        }
    }

    fun fetchUpdate(origin: String): AppUpdate? {
        val json = Http.getJson(origin, "/api/public/app/version")
        val code = json.optInt("versionCode", 0)
        val name = json.optString("versionName", "")
        val apk = json.optString("apkUrl", "").trim()
        if (code <= 0 || apk.isEmpty()) return null
        require(apk.startsWith("https://")) { "apkUrl must be https" }
        return AppUpdate(
            versionCode = code,
            versionName = name.ifBlank { code.toString() },
            apkUrl = apk,
            changelog = json.optString("changelog", ""),
            force = json.optBoolean("force", false)
        )
    }

    private fun prompt(activity: Activity, update: AppUpdate) {
        val message = buildString {
            append("Version ${update.versionName} (build ${update.versionCode}) is available.\n")
            append("You are on ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}).")
            if (update.changelog.isNotBlank()) {
                append("\n\n")
                append(update.changelog.take(400))
            }
        }
        val builder = AlertDialog.Builder(activity)
            .setTitle("Update available")
            .setMessage(message)
            .setCancelable(!update.force)
            .setPositiveButton("Update") { _, _ -> startDownload(activity, update) }
        if (!update.force) {
            builder.setNegativeButton("Later") { d, _ -> d.dismiss() }
            builder.setNeutralButton("Skip this version") { _, _ ->
                activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putInt(KEY_SKIPPED, update.versionCode).apply()
            }
        }
        builder.show()
    }

    private fun startDownload(activity: Activity, update: AppUpdate) {
        // Android 8+ needs install-unknown-apps permission for this package
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!activity.packageManager.canRequestPackageInstalls()) {
                AlertDialog.Builder(activity)
                    .setTitle("Allow installs")
                    .setMessage("Firestick needs permission to install updates from BirchOS. Open settings, enable it, then tap Update again.")
                    .setPositiveButton("Open settings") { _, _ ->
                        try {
                            activity.startActivity(
                                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).setData(
                                    Uri.parse("package:${activity.packageName}")
                                )
                            )
                        } catch (_: Exception) {
                            activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
                return
            }
        }

        @Suppress("DEPRECATION")
        val progress = ProgressDialog(activity).apply {
            setTitle("Downloading update")
            setMessage(update.versionName)
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            setCancelable(false)
            show()
        }

        Session.worker.execute {
            runCatching { downloadApk(activity, update.apkUrl) { pct -> main.post { progress.progress = pct } } }
                .onSuccess { file ->
                    main.post {
                        progress.dismiss()
                        installApk(activity, file)
                    }
                }
                .onFailure { e ->
                    main.post {
                        progress.dismiss()
                        Toast.makeText(activity, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                        Log.e(TAG, "download failed", e)
                    }
                }
        }
    }

    private fun downloadApk(context: Context, url: String, onProgress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "birchos-update.apk")
        if (outFile.exists()) outFile.delete()

        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/vnd.android.package-archive,*/*")
        connection.setRequestProperty("User-Agent", "BirchOS-TV/${BuildConfig.VERSION_NAME}")
        try {
            val code = connection.responseCode
            check(code in 200..299) { "APK unavailable ($code)" }
            val total = connection.contentLengthLong.coerceAtLeast(0)
            connection.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var readTotal = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        readTotal += n
                        if (total > 0) {
                            onProgress(((readTotal * 100) / total).toInt().coerceIn(0, 100))
                        }
                        // Cap ~250 MB
                        check(readTotal <= 250L * 1024 * 1024) { "APK too large" }
                    }
                    output.flush()
                }
            }
            check(outFile.length() > 10_000) { "APK empty or truncated" }
            return outFile
        } finally {
            connection.disconnect()
        }
    }

    private fun installApk(activity: Activity, file: File) {
        val uri = FileProvider.getUriForFile(
            activity,
            "${activity.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            activity.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(activity, "Install failed: ${e.message}", Toast.LENGTH_LONG).show()
            Log.e(TAG, "install intent failed", e)
        }
    }
}
