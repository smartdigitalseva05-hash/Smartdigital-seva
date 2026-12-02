package com.smartdigitalseva.smartvideoeditor

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileInputStream

@UnstableApi
class MainActivity : Activity() {
    private var player: ExoPlayer? = null
    private var selectedVideo: Uri? = null
    private var durationMs: Long = 0L
    private var transformer: Transformer? = null
    private var outputFile: File? = null
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startInput: EditText
    private lateinit var endInput: EditText
    private val handler = Handler(Looper.getMainLooper())

    private val progressTask = object : Runnable {
        override fun run() {
            val active = transformer ?: return
            val holder = ProgressHolder()
            if (active.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                progress.progress = holder.progress
                status.text = "Exporting video… ${holder.progress}%"
                handler.postDelayed(this, 500)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        player = ExoPlayer.Builder(this).build()
        playerView.player = player
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(18))
            setBackgroundColor(0xFF101827.toInt())
        }
        val title = TextView(this).apply {
            text = "SMART VIDEO EDITOR"
            textSize = 22f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 0, 0, dp(8))
        }
        val subtitle = TextView(this).apply {
            text = "Import • Preview • Trim • Export MP4"
            textSize = 13f
            setTextColor(0xFFB7C5D8.toInt())
            setPadding(0, 0, 0, dp(12))
        }
        playerView = PlayerView(this).apply {
            useController = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)
            )
        }
        val pick = Button(this).apply {
            text = "Choose video"
            setOnClickListener { openVideoPicker() }
        }
        val rangeTitle = TextView(this).apply {
            text = "TRIM RANGE (seconds)"
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, dp(14), 0, dp(6))
        }
        val rangeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startInput = EditText(this).apply {
            hint = "Start (0)"
            inputType = 8194
            setSingleLine(true)
            setText("0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        endInput = EditText(this).apply {
            hint = "End (seconds)"
            inputType = 8194
            setSingleLine(true)
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        rangeRow.addView(startInput, LinearLayout.LayoutParams(0, dp(56), 1f))
        rangeRow.addView(endInput, LinearLayout.LayoutParams(0, dp(56), 1f).apply {
            leftMargin = dp(8)
        })
        val export = Button(this).apply {
            text = "Export trimmed MP4"
            setOnClickListener { exportTrimmedVideo() }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        status = TextView(this).apply {
            text = "Choose a video to begin."
            textSize = 13f
            setTextColor(0xFFB7C5D8.toInt())
            setPadding(0, dp(10), 0, dp(8))
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(playerView)
        root.addView(pick)
        root.addView(rangeTitle)
        root.addView(rangeRow)
        root.addView(export)
        root.addView(progress)
        root.addView(status)
        setContentView(root)
    }

    private fun openVideoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_VIDEO)
    }

    @Deprecated("Deprecated by Android; kept for compatibility with the min SDK")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VIDEO && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Some document providers grant a temporary read-only URI.
            }
            selectedVideo = uri
            val mediaItem = MediaItem.fromUri(uri)
            player?.setMediaItem(mediaItem)
            player?.prepare()
            player?.playWhenReady = false
            player?.addListener(object : androidx.media3.common.Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == androidx.media3.common.Player.STATE_READY) {
                        durationMs = (player?.duration ?: 0L).coerceAtLeast(0L)
                        if (endInput.text.isNullOrBlank() && durationMs > 0) {
                            endInput.setText((durationMs / 1000L).toString())
                        }
                        status.text = "Video loaded • ${durationMs / 1000L}s"
                    }
                }
            })
            status.text = "Video selected. Preparing preview…"
        }
    }

    private fun exportTrimmedVideo() {
        val uri = selectedVideo
        if (uri == null) {
            toast("Please choose a video first.")
            return
        }
        val startSeconds = startInput.text.toString().toLongOrNull()
        val endSeconds = endInput.text.toString().toLongOrNull()
        if (startSeconds == null || endSeconds == null || startSeconds < 0 || endSeconds <= startSeconds) {
            toast("Enter a valid start and end time.")
            return
        }
        if (durationMs > 0 && endSeconds * 1000L > durationMs + 1000L) {
            toast("End time is longer than the selected video.")
            return
        }

        val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        if (!folder.exists() && !folder.mkdirs()) {
            toast("Cannot create export folder.")
            return
        }
        val destination = File(folder, "SmartVideo_${System.currentTimeMillis()}.mp4")
        outputFile = destination
        progress.progress = 0
        status.text = "Starting MP4 export…"

        val clipped = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startSeconds * 1000L)
                    .setEndPositionMs(endSeconds * 1000L)
                    .build()
            )
            .build()

        transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(progressTask)
                    progress.progress = 100
                    val file = outputFile
                    if (file != null && file.exists() && file.length() > 0L) {
                        val savedUri = publishToMovies(file)
                        status.text = if (savedUri != null) {
                            "Export complete. Saved to Movies/SmartVideoEditor."
                        } else {
                            "Export complete. File saved in app Movies folder."
                        }
                        toast("MP4 export completed.")
                    } else {
                        status.text = "Export finished but output file was not found."
                    }
                    transformer = null
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    handler.removeCallbacks(progressTask)
                    transformer = null
                    status.text = "Export failed: ${exportException.errorCodeName}"
                    toast("Export failed. Try a shorter or lower-resolution clip.")
                }
            })
            .build()

        try {
            transformer?.start(clipped, destination.absolutePath)
            handler.post(progressTask)
        } catch (e: Exception) {
            transformer = null
            status.text = "Could not start export: ${e.message ?: "unknown error"}"
            toast("Could not start export.")
        }
    }

    private fun publishToMovies(source: File): Uri? {
        if (android.os.Build.VERSION.SDK_INT < 29) return null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, source.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/SmartVideoEditor")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            contentResolver.openOutputStream(uri)?.use { output ->
                FileInputStream(source).use { input -> input.copyTo(output) }
            } ?: return null
            val ready = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            contentResolver.update(uri, ready, null, null)
            uri
        } catch (_: Exception) {
            null
        }
    }

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacks(progressTask)
        transformer?.cancel()
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_VIDEO = 42
    }
}
