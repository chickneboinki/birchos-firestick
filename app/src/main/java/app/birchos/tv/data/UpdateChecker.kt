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
 * Downloads over HTTPS and installs via FileProvider (same package, signature permitting).
 */
object UpdateChecker {
    private const val TAG = "BirchUpdate"
    private const val PREFS = "birch_update"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_SKIPPED = "skipped_code"
    private val main = Handler(Looper.getMainLooper())

    /** Launch path: respects auto-check pref and 6-hour throttle unless forcePrompt. */
    fun checkOnLaunch(activity: Activity, forcePrompt: Boolean = false) {
        if (!Session.isConnected) return
        if (!forcePrompt && !AppPreferences.load(activity).autoCheckUpdates) return
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        val now = System.currentTimeMillis()
        if (!forcePrompt && now - last < 6 * 60 * 60 * 1000L) return
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
        runCheck(activity, forcePrompt = forcePrompt, silentIfCurrent = true)
    }

    /** Settings "Check for updates" — always runs, always reports result. */
    fun checkNow(activity: Activity) {
        if (!Session.isConnected) {
            Toast.makeText(activity, "Connect to BirchOS first", Toast.LENGTH_SHORT).show()
            return
        }
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        Toast.makeText(activity, "Checking for updates…", Toast.LENGTH_SHORT).show()
        runCheck(activity, forcePrompt = true, silentIfCurrent = false)
    }

    private fun runCheck(activity: Activity, forcePrompt: Boolean, silentIfCurrent: Boolean) {
        Session.worker.execute {
            runCatching { fetchUpdate(Session.origin) }
                .onSuccess { update ->
                    main.post {
                        if (activity.isFinishing) return@post
                        if (update == null) {
                            if (!silentIfCurrent) Toast.makeText(activity, "Update info unavailable", Toast.LENGTH_LONG).show()
                            return@post
                        }
                        if (update.versionCode <= BuildConfig.VERSION_CODE) {
                            if (!silentIfCurrent) {
                                Toast.makeText(
                                    activity,
                                    "You're up to date — ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            return@post
                        }
                        val skipped = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_SKIPPED, 0)
                        if (!forcePrompt && !update.force && skipped == update.versionCode) return@post
                        prompt(activity, update)
                    }
                }
                .onFailure { e ->
                    Log.w(TAG, "update check failed: ${e.message}")
                    main.post {
                        if (!silentIfCurrent && !activity.isFinishing) {
                            Toast.makeText(activity, "Update check failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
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
            append("\n\nInstalls over the current app when the signing certificate matches.")
        }
        val builder = AlertDialog.Builder(activity)
            .setTitle("Update available")
            .setMessage(message)
            .setCancelable(!update.force)
            .setPositiveButton("Download & install") { _, _ -> startDownload(activity, update) }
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!activity.packageManager.canRequestPackageInstalls()) {
                AlertDialog.Builder(activity)
                    .setTitle("Allow installs")
                    .setMessage("Firestick needs permission to install updates from BirchOS. Open settings, enable it, then check again.")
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
                        if (total > 0) onProgress(((readTotal * 100) / total).toInt().coerceIn(0, 100))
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
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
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
