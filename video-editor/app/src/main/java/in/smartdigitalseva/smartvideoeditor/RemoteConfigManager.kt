package com.smartdigitalseva.smartvideoeditor

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches presentation-only configuration. It never downloads or executes code.
 * The small, validated response is cached for offline startup.
 */
internal object RemoteConfigManager {
    private const val CONFIG_URL = "https://raw.githubusercontent.com/smartdigitalseva05-hash/Smartdigital-seva/video-editor-prototype/video-editor/remote-config.json"
    private const val PREFS = "remote_editor_config"
    private const val MAX_RESPONSE_BYTES = 32 * 1024
    private val mainHandler = Handler(Looper.getMainLooper())

    data class Config(val version: Int, val studioSubtitle: String, val accentColor: String, val announcement: String)

    fun sync(context: Context, callback: (Config, Boolean) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(CONFIG_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                if (connection.responseCode !in 200..299) error("Remote config unavailable")
                val bytes = connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_RESPONSE_BYTES) { "Remote config too large" }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                val json = JSONObject(String(bytes, Charsets.UTF_8))
                require(json.optInt("schema_version", -1) == 1) { "Unsupported config schema" }
                val version = json.optInt("config_version", -1)
                require(version >= 1) { "Invalid config version" }
                val subtitle = json.optString("studio_subtitle", "STUDIO EDITION • Multi-track editing • MP4").take(100)
                val accent = json.optString("accent_color", "#8FA7C7")
                require(Regex("^#[0-9A-Fa-f]{6}$").matches(accent)) { "Invalid accent color" }
                val announcement = json.optString("announcement", "").take(180)
                val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val previousVersion = prefs.getInt("config_version", 0)
                val changed = version > previousVersion
                if (version >= previousVersion) {
                    prefs.edit()
                        .putInt("config_version", version)
                        .putString("studio_subtitle", subtitle)
                        .putString("accent_color", accent)
                        .putString("announcement", announcement)
                        .apply()
                }
                mainHandler.post { callback(Config(version, subtitle, accent, announcement), changed) }
            } catch (_: Exception) {
                val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val cached = Config(
                    prefs.getInt("config_version", 0),
                    prefs.getString("studio_subtitle", "STUDIO EDITION • Multi-track editing • MP4") ?: "STUDIO EDITION • Multi-track editing • MP4",
                    prefs.getString("accent_color", "#8FA7C7") ?: "#8FA7C7",
                    ""
                )
                mainHandler.post { callback(cached, false) }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }
}
