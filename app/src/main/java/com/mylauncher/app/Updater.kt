package com.mylauncher.app

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Self-update from GitHub Releases, the same pattern as the owner's other
 * apps: poll releases/latest/download/version.json, compare version_code,
 * show the English release notes for the newest version only, download
 * MYLAUNCHER.apk, verify its SHA-256, and hand it to the system installer.
 * Every release is signed with the same key, so it installs in place.
 * This is the only network use in the app.
 */
object Updater {
    private const val VERSION_URL =
        "https://github.com/848848448/my-launcher-app/releases/latest/download/version.json"

    fun currentVersionCode(c: Activity): Int {
        return try {
            val info = c.packageManager.getPackageInfo(c.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt()
            else @Suppress("DEPRECATION") info.versionCode
        } catch (e: Exception) { 1 }
    }

    fun currentVersionName(c: Activity): String {
        return try {
            c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "1.0.0"
        } catch (e: Exception) { "1.0.0" }
    }

    /** Automatic check at most once a day; manual check always runs. */
    fun check(activity: Activity, manual: Boolean) {
        val sp = P.sp(activity)
        val now = System.currentTimeMillis()
        if (!manual && now - sp.getLong("lastUpdateCheck", 0L) < 24L * 60 * 60 * 1000) return
        sp.edit().putLong("lastUpdateCheck", now).apply()
        Thread {
            val result = try { fetchVersion() } catch (e: Exception) { null }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (result == null) {
                    if (manual) Ui.toast(activity,
                        "Could not check for updates. Check your connection and try again.")
                    return@runOnUiThread
                }
                val newCode = result.optInt("version_code",
                    result.optInt("versionCode", 0))
                if (newCode <= currentVersionCode(activity)) {
                    if (manual) Ui.toast(activity,
                        "My Launcher ${currentVersionName(activity)} is up to date.")
                    return@runOnUiThread
                }
                showUpdateDialog(activity, result)
            }
        }.start()
    }

    private fun fetchVersion(): JSONObject {
        val conn = URL(VERSION_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "MyLauncher")
        conn.inputStream.use { input ->
            val text = input.readBytes().toString(Charsets.UTF_8)
            return JSONObject(text)
        }
    }

    private fun showUpdateDialog(activity: Activity, info: JSONObject) {
        val versionName = info.optString("version_name",
            info.optString("versionName", ""))
        val notes = info.optString("notes", "").trim()
        val message = buildString {
            append("Version $versionName is available.\n\n")
            if (notes.isNotEmpty()) append(notes).append("\n\n")
            append("Download and install it now? Your home screen setup stays as it is.")
        }
        AlertDialog.Builder(activity)
            .setTitle("Update available")
            .setMessage(message)
            .setPositiveButton("Update") { _, _ -> download(activity, info) }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun download(activity: Activity, info: JSONObject) {
        val apkUrl = info.optString("apk_url", info.optString("apkUrl", ""))
        val expectedSha = info.optString("sha256", "").lowercase()
        if (apkUrl.isEmpty()) {
            Ui.toast(activity, "Update file is missing. Please try again later.")
            return
        }
        @Suppress("DEPRECATION")
        val progress = ProgressDialog(activity).apply {
            setTitle("Downloading update")
            setMessage("Please wait...")
            setCancelable(false)
            show()
        }
        Thread {
            var error: String? = null
            var file: File? = null
            try {
                val dir = File(activity.cacheDir, "updates")
                dir.mkdirs()
                file = File(dir, "MYLAUNCHER.apk")
                val conn = URL(apkUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 20000
                conn.readTimeout = 60000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "MyLauncher")
                conn.inputStream.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                if (expectedSha.isNotEmpty()) {
                    val actual = sha256(file)
                    if (actual != expectedSha) {
                        file.delete()
                        error = "The downloaded file did not match its checksum, so it was not installed."
                    }
                }
            } catch (e: Exception) {
                error = "Download failed. Check your connection and try again."
            }
            activity.runOnUiThread {
                try { progress.dismiss() } catch (e: Exception) { /* ignore */ }
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (error != null || file == null) {
                    Ui.toast(activity, error ?: "Download failed.")
                } else {
                    install(activity, file)
                }
            }
        }.start()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun install(activity: Activity, file: File) {
        if (Build.VERSION.SDK_INT >= 26 &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            AlertDialog.Builder(activity)
                .setTitle("Allow installing updates")
                .setMessage(
                    "Android needs your permission for My Launcher to install " +
                        "its own updates. Tap Open Settings, turn on \"Allow from " +
                        "this source\", then check for updates again.")
                .setPositiveButton("Open Settings") { _, _ ->
                    try {
                        activity.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                                .setData(Uri.parse("package:${activity.packageName}")))
                    } catch (e: Exception) { /* ignore */ }
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        try {
            val uri = UpdateFileProvider.uriFor(activity, file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(intent)
        } catch (e: Exception) {
            Ui.toast(activity, "Could not start the installer.")
        }
    }
}
