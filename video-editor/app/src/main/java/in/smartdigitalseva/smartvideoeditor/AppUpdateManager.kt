package com.smartdigitalseva.smartvideoeditor

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Checks the public GitHub Release manifest and installs only a newer, hash-verified APK.
 * Android always shows its own package-install confirmation; this app cannot bypass it.
 */
object AppUpdateManager {
    private const val MANIFEST_URL =
        "https://github.com/smartdigitalseva05-hash/Smartdigital-seva/releases/latest/download/update.json"
    private const val MAX_APK_BYTES = 200L * 1024L * 1024L
    @Volatile private var awaitingUnknownSourcesPermission = false

    fun check(activity: Activity) {
        Thread {
            val update = runCatching {
                val connection = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                try {
                    if (connection.responseCode !in 200..299) return@runCatching null
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val versionCode = json.optLong("version_code", 0L)
                    val versionName = json.optString("version_name", "")
                    val apkUrl = json.optString("apk_url", "")
                    val sha256 = json.optString("sha256", "").lowercase()
                    val changelog = json.optString("changelog", "Performance and editor improvements")
                    if (versionCode <= currentVersionCode(activity) ||
                        versionName.isBlank() ||
                        !apkUrl.startsWith("https://") ||
                        !sha256.matches(Regex("[a-f0-9]{64}"))) null
                    else UpdateInfo(versionCode, versionName, apkUrl, sha256, changelog)
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()

            if (update != null && !activity.isFinishing && !activity.isDestroyed) {
                activity.runOnUiThread { showUpdateDialog(activity, update) }
            }
        }.start()
    }

    fun resumeInstallIfAllowed(activity: Activity) {
        if (!awaitingUnknownSourcesPermission) return
        val apk = File(activity.cacheDir, "update-ready.apk")
        if (!apk.isFile) {
            awaitingUnknownSourcesPermission = false
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            activity.packageManager.canRequestPackageInstalls()) {
            awaitingUnknownSourcesPermission = false
            install(activity, apk)
        }
    }

    private data class UpdateInfo(
        val versionCode: Long,
        val versionName: String,
        val apkUrl: String,
        val sha256: String,
        val changelog: String
    )

    private fun currentVersionCode(activity: Activity): Long =
        if (Build.VERSION.SDK_INT >= 28) activity.packageManager
            .getPackageInfo(activity.packageName, 0).longVersionCode
        else @Suppress("DEPRECATION") activity.packageManager
            .getPackageInfo(activity.packageName, 0).versionCode.toLong()

    private fun showUpdateDialog(activity: Activity, info: UpdateInfo) {
        if (activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity)
            .setTitle("Update available • v${info.versionName}")
            .setMessage("${info.changelog}\n\nDownload the verified update now?")
            .setNegativeButton("Later", null)
            .setPositiveButton("Update") { _, _ -> download(activity, info) }
            .show()
    }

    private fun download(activity: Activity, info: UpdateInfo) {
        Toast.makeText(activity, "Downloading update…", Toast.LENGTH_SHORT).show()
        Thread {
            val result = runCatching {
                val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "SmartVideoEditorPro-Updater")
                }
                try {
                    if (connection.responseCode !in 200..299) error("Download server returned ${connection.responseCode}")
                    val length = connection.contentLengthLong
                    if (length > MAX_APK_BYTES) error("APK is larger than the allowed download size")
                    val target = File(activity.cacheDir, "update-ready.apk")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    connection.inputStream.use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_APK_BYTES) error("APK is larger than the allowed download size")
                                digest.update(buffer, 0, count)
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHash.equals(info.sha256, ignoreCase = true)) {
                        target.delete()
                        error("Update verification failed. The downloaded file was rejected.")
                    }
                    val archive = activity.packageManager.getPackageArchiveInfo(target.absolutePath, 0)
                        ?: run { target.delete(); error("Downloaded file is not a valid Android APK") }
                    val archiveVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
                    if (archive.packageName != activity.packageName ||
                        archiveVersion < info.versionCode) {
                        target.delete()
                        error("This update does not match this app")
                    }
                    target
                } finally {
                    connection.disconnect()
                }
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                result.onSuccess {
                    Toast.makeText(activity, "Update verified. Preparing installer…", Toast.LENGTH_LONG).show()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        !activity.packageManager.canRequestPackageInstalls()) {
                        awaitingUnknownSourcesPermission = true
                        val permissionIntent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}")
                        )
                        activity.startActivity(permissionIntent)
                    } else {
                        install(activity, it)
                    }
                }.onFailure {
                    Toast.makeText(activity, "Update failed: ${it.message ?: "Please try again"}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun install(activity: Activity, apk: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                activity,
                "${activity.packageName}.fileprovider",
                apk
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        }.onFailure {
            Toast.makeText(activity, "Could not open Android installer: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }
}
