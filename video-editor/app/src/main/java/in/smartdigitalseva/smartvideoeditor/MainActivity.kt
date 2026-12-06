package com.smartdigitalseva.smartvideoeditor

import android.app.Activity
import android.app.AlertDialog
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.content.pm.PackageManager
import android.media.MediaExtractor
import android.media.MediaCodec
import android.media.AudioFormat
import android.media.MediaFormat
import android.content.ContentValues
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Matrix
import android.os.Bundle
import android.text.SpannableString
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.BackgroundColorSpan
import android.text.style.AbsoluteSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.ReplacementSpan
import android.text.TextWatcher
import android.text.Editable
import android.os.Environment
import android.os.StatFs
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.view.ViewGroup
import android.view.View
import android.view.DragEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.PlaybackException
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.DefaultGainProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextureOverlay
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.TextOverlay
import androidx.media3.transformer.Effects
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import kotlin.math.roundToLong
import kotlin.math.roundToInt
import kotlin.math.pow
import org.json.JSONObject

@UnstableApi
class MainActivity : Activity() {
    private var pendingProjectBackupJson: String? = null
    private data class TimelineSnapshot(
        val clips: List<Uri>,
        val keys: List<String>,
        val starts: Map<String, Long>,
        val ends: Map<String, Long>,
        val captions: List<CaptionSegment>,
        val audioGains: Map<String, Float>,
        val mutedKeys: Set<String>,
        val fadeIns: Map<String, Long>,
        val fadeOuts: Map<String, Long>,
        val groupNames: Map<String, String>
    )
    private data class CaptionSegment(val clipKey: String, val text: String, val startUs: Long, val endUs: Long)
    private class CaptionShadowSpan(private val radius: Float, private val color: Int) : CharacterStyle() {
        override fun updateDrawState(textPaint: TextPaint) {
            textPaint.setShadowLayer(radius, 1f, 2f, color)
        }
    }
    private class CaptionOutlineSpan(private val strokeWidth: Float) : ReplacementSpan() {
        private fun wrappedLines(text: String, paint: Paint): List<String> {
            val maxWidth = 1600f
            val result = mutableListOf<String>()
            text.split('\n').forEach { paragraph ->
                var line = ""
                paragraph.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { word ->
                    val candidate = if (line.isEmpty()) word else "$line $word"
                    if (line.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                        result.add(line)
                        line = word
                    } else {
                        line = candidate
                    }
                }
                result.add(line)
            }
            return result.ifEmpty { listOf("") }
        }

        override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val lines = wrappedLines(text.subSequence(start, end).toString(), paint)
            val width = lines.maxOfOrNull { paint.measureText(it) } ?: 0f
            if (fm != null && lines.size > 1) {
                val extra = (lines.size - 1) * (paint.fontMetricsInt.descent - paint.fontMetricsInt.ascent + paint.fontMetricsInt.leading)
                fm.descent += extra
                fm.bottom += extra
            }
            return kotlin.math.ceil(width.toDouble()).toInt()
        }

        override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val lines = wrappedLines(text.subSequence(start, end).toString(), paint)
            val fill = TextPaint(paint)
            val outline = TextPaint(paint).apply {
                style = Paint.Style.STROKE
                strokeWidth = this@CaptionOutlineSpan.strokeWidth
                strokeJoin = Paint.Join.ROUND
                color = Color.argb(Color.alpha(paint.color), 0, 0, 0)
            }
            val lineHeight = paint.fontMetricsInt.descent - paint.fontMetricsInt.ascent + paint.fontMetricsInt.leading
            lines.forEachIndexed { index, line ->
                val baseline = y + index * lineHeight
                canvas.drawText(line, x, baseline.toFloat(), outline)
                canvas.drawText(line, x, baseline.toFloat(), fill)
            }
        }
    }
    private class TimedCaptionOverlay(private val segments: List<CaptionSegment>, private val settings: StaticOverlaySettings, private val textColor: Int, private val textSizeSp: Int, private val backgroundPreset: Int, private val shadowPreset: Int, private val fontPreset: Int, private val outlinePreset: Int) : TextOverlay() {
        override fun getText(presentationTimeUs: Long): SpannableString {
            val segment = segments.firstOrNull { presentationTimeUs >= it.startUs && presentationTimeUs < it.endUs }
            val caption = segment?.text.orEmpty()
            return SpannableString(caption).apply {
                if (isNotEmpty() && segment != null) {
                    val fadeUs = 300_000L
                    val fadeIn = ((presentationTimeUs - segment.startUs).toFloat() / fadeUs).coerceIn(0f, 1f)
                    val fadeOut = ((segment.endUs - presentationTimeUs).toFloat() / fadeUs).coerceIn(0f, 1f)
                    val alpha = (255f * minOf(fadeIn, fadeOut)).toInt().coerceIn(0, 255)
                    setSpan(ForegroundColorSpan((alpha shl 24) or (textColor and 0x00FFFFFF)), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (shadowPreset in 1..2) {
                        val shadowColor = (alpha shl 24) or 0x000000
                        val shadowRadius = if (shadowPreset == 1) 3f else 6f
                        setSpan(CaptionShadowSpan(shadowRadius, shadowColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    val backgroundBaseAlpha = if (backgroundPreset == 1) 0x99 else 0xFF
                    if (backgroundPreset in 1..2) setSpan(BackgroundColorSpan(((backgroundBaseAlpha * alpha / 255) shl 24) or 0x000000), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (fontPreset == 1) setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (fontPreset == 2) setSpan(TypefaceSpan("serif"), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(AbsoluteSizeSpan(textSizeSp, true), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (outlinePreset > 0) setSpan(CaptionOutlineSpan(if (outlinePreset == 1) 2.5f else 5f), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        override fun getOverlaySettings(presentationTimeUs: Long): StaticOverlaySettings = settings
    }
    private val videoClips = mutableListOf<Uri>()
    private val clipKeys = mutableListOf<String>()
    private val undoStack = ArrayDeque<TimelineSnapshot>()
    private val redoStack = ArrayDeque<TimelineSnapshot>()
    private var selectedClipIndex = 0
    private var multiSelectEnabled = false
    private val multiSelectedClipKeys = mutableSetOf<String>()
    private val clipGroupNames = mutableMapOf<String, String>()
    private val trimStarts = mutableMapOf<String, Long>()
    private val trimEnds = mutableMapOf<String, Long>()
    private var backgroundMusic: Uri? = null
    private var voiceRecorder: MediaRecorder? = null
    private var voiceRecordingFile: File? = null
    private var isVoiceRecording = false
    @Volatile private var sceneScanCancelled = false
    @Volatile private var sceneScanRunning = false
    @Volatile private var silenceScanCancelled = false
    @Volatile private var silenceScanRunning = false
    private lateinit var voiceoverButton: Button
    private lateinit var audioTracksManageButton: Button
    private val extraAudioTracks = mutableListOf<Uri>()
    private val timedCaptions = mutableListOf<CaptionSegment>()
    private val extraAudioGains = mutableMapOf<String, Float>()
    private val imageOverlayUris = mutableListOf<Uri>()
    private data class StickerSettings(var position: Int = 3, var size: Int = 1, var opacity: Float = 0.9f, var visible: Boolean = true)
    private val stickerSettings = mutableMapOf<String, StickerSettings>()
    private lateinit var imagePositionButton: Button
    private lateinit var imageSizeButton: Button
    private var imageOverlayPosition = 3
    private var imageOverlaySize = 1
    private var muteOriginalAudio = false
    private var clipAudioFadeInMs = 0L
    private val clipAudioFadeIns = mutableMapOf<String, Long>()
    private val clipAudioFadeOuts = mutableMapOf<String, Long>()
    private var player: ExoPlayer? = null
    private var transformer: Transformer? = null
    private var outputFile: File? = null
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startInput: EditText
    private lateinit var endInput: EditText
    private lateinit var framePrecisionTitle: TextView
    private lateinit var frameSnapButton: Button
    private var frameSnapEnabled = true
    private val frameRateCache = mutableMapOf<String, Double>()
    private lateinit var clipAudioGainInput: EditText
    private val clipAudioGains = mutableMapOf<String, Float>()
    private val mutedClipKeys = mutableSetOf<String>()
    private lateinit var perClipMuteButton: Button
    private lateinit var selectedClipFadeButton: Button
    private lateinit var selectedClipFadeOutButton: Button
    private lateinit var overlayInput: EditText
    private lateinit var overlayOpacityInput: EditText
    private lateinit var contrastInput: EditText
    private lateinit var brightnessInput: EditText
    private lateinit var saturationInput: EditText
    private lateinit var hueInput: EditText
    private lateinit var lightnessInput: EditText
    private lateinit var speedInput: EditText
    private lateinit var muteOriginalButton: Button
    private lateinit var outputNameInput: EditText
    private lateinit var originalVolumeInput: EditText
    private lateinit var musicVolumeInput: EditText
    private lateinit var resolutionButton: Button
    private lateinit var frameRateButton: Button
    private var exportFrameRate = 0
    private lateinit var aspectRatioButton: Button
    private lateinit var rotationButton: Button
    private lateinit var cropButton: Button
    private lateinit var kenBurnsButton: Button
    private var kenBurnsMode = 0
    private var subtitlePositionPreset = 0
    private var subtitleColorPreset = 0
    private var subtitleSizePreset = 1
    private var subtitleBackgroundPreset = 0
    private var subtitleShadowPreset = 0
    private var subtitleOutlinePreset = 0
    private var subtitleFontPreset = 0
    private lateinit var watermarkPositionButton: Button
    private lateinit var watermarkColorButton: Button
    private lateinit var watermarkSizeButton: Button
    private var watermarkSizePreset = 1
    private var watermarkColorPreset = 0
    private lateinit var filterButton: Button
    private lateinit var blurButton: Button
    private var blurPreset = 0
    private var filterPreset = 0
    private var watermarkPosition = 0
    private var cropLevel = 0
    private var exportHeight = 0
    private var exportAspect = 0
    private var rotationDegrees = 0f
    private lateinit var cancelExportButton: Button
    private lateinit var shareExportButton: Button
    private var lastPublishedExport: Uri? = null
    private var exportCancelledByUser = false
    private var restoringProject = false
    private lateinit var clipList: LinearLayout
    private lateinit var selectedClipInfoLabel: TextView
    private lateinit var timelineLanesContainer: LinearLayout
    private var timelineZoom = 1.0f
    private lateinit var root: LinearLayout
    private lateinit var remoteUpdateLabel: TextView
    private lateinit var remoteSubtitleLabel: TextView
    private var remoteConfigSyncInFlight = false
    private val remoteConfigRefreshTask = object : Runnable {
        override fun run() {
            if (!isFinishing && !isDestroyed) refreshRemoteConfig()
            handler.postDelayed(this, 60_000L)
        }
    }
    private val handler = Handler(Looper.getMainLooper())

    private val progressTask = object : Runnable {
        override fun run() {
            val active = transformer ?: return
            val holder = ProgressHolder()
            if (active.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                progress.progress = holder.progress
                status.text = "Rendering project… ${holder.progress}%"
                handler.postDelayed(this, 500)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        player = ExoPlayer.Builder(this).build()
        player?.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val detail = error.errorCodeName
                status.text = "Preview failed ($detail). Re-select the video or try another MP4 file."
                Toast.makeText(
                    this@MainActivity,
                    "Video preview failed: $detail",
                    Toast.LENGTH_LONG
                ).show()
            }
        })
        playerView.player = player
        restoreProject()
        AppUpdateManager.check(this)
    }

    // Live presentation settings are refreshed on resume and every 60 seconds while foregrounded.
    private fun refreshRemoteConfig() {
        if (remoteConfigSyncInFlight || isFinishing || isDestroyed) return
        remoteConfigSyncInFlight = true
        remoteUpdateLabel.text = "Checking live settings…"
        RemoteConfigManager.sync(this) { config, changed ->
            remoteConfigSyncInFlight = false
            remoteSubtitleLabel.text = config.studioSubtitle
            remoteSubtitleLabel.setTextColor(runCatching { Color.parseColor(config.accentColor) }.getOrDefault(0xFF8FA7C7.toInt()))
            remoteUpdateLabel.text = when {
                config.version <= 0 -> "Live settings offline • using defaults"
                changed -> "Live settings updated • v${config.version}"
                else -> "Live settings connected • v${config.version}"
            }
            if (changed && config.announcement.isNotBlank()) {
                Toast.makeText(this, config.announcement, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRemoteConfig()
        AppUpdateManager.resumeInstallIfAllowed(this)
        handler.removeCallbacks(remoteConfigRefreshTask)
        handler.postDelayed(remoteConfigRefreshTask, 60_000L)
    }

    override fun onPause() {
        handler.removeCallbacks(remoteConfigRefreshTask)
        super.onPause()
    }

    private fun buildInterface() {
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(28))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF080D18.toInt(), 0xFF101B2B.toInt(), 0xFF0B1220.toInt())
            )
        }
        val title = label("SMART VIDEO EDITOR PRO", 23f, 0xFFF8FAFF.toInt()).apply {
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            letterSpacing = 0.055f
            setPadding(dp(2), dp(8), 0, dp(2))
        }
        val livePreferences = getSharedPreferences("remote_editor_config", MODE_PRIVATE)
        remoteSubtitleLabel = label(
            livePreferences.getString("studio_subtitle", "STUDIO EDITION  •  Multi-track editing  •  MP4") ?: "STUDIO EDITION  •  Multi-track editing  •  MP4",
            12f,
            runCatching { Color.parseColor(livePreferences.getString("accent_color", "#8FA7C7")) }.getOrDefault(0xFF8FA7C7.toInt())
        ).apply {
            letterSpacing = 0.045f
            setPadding(dp(2), 0, 0, dp(8))
        }
        remoteUpdateLabel = label("Live settings: waiting", 11f, 0xFF69F0AE.toInt()).apply {
            setPadding(dp(2), 0, 0, dp(12))
        }
        playerView = PlayerView(this).apply {
            useController = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)
            )
        }
        val importVideos = actionButton("＋ Add video clips") { openVideoPicker() }
        clipList = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        clipList.addView(label("Add clips →", 13f, 0xFFD6E0EF.toInt()))
        selectedClipInfoLabel = label("NO CLIP SELECTED  •  Add a video to begin", 11f, 0xFF8FE8FF.toInt()).apply {
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xFF14243A.toInt())
                setStroke(dp(1), 0xFF31516F.toInt())
            }
        }
        val timelineScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = true
            addView(clipList)
        }
        timelineLanesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(0xFF172337.toInt())
        }
        val zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val zoomLevelLabel = label("ZOOM  1.0×", 12f, 0xFF6FE7FF.toInt()).apply {
            gravity = android.view.Gravity.CENTER
            setPadding(dp(3), 0, dp(3), 0)
            setBackgroundColor(0xFF14243A.toInt())
        }
        val updateZoomLabel = {
            zoomLevelLabel.text = "ZOOM  ${"%.1f".format(java.util.Locale.US, timelineZoom)}×"
        }
        val zoomOut = actionButton("− Zoom") {
            timelineZoom = (timelineZoom - 0.5f).coerceAtLeast(0.5f)
            updateZoomLabel()
            refreshClipList()
        }
        val zoomIn = actionButton("＋ Zoom") {
            timelineZoom = (timelineZoom + 0.5f).coerceAtMost(4f)
            updateZoomLabel()
            refreshClipList()
        }
        val zoomReset = actionButton("Reset zoom") {
            timelineZoom = 1f
            updateZoomLabel()
            refreshClipList()
        }
        zoomRow.addView(zoomOut, LinearLayout.LayoutParams(0, dp(72), 1f))
        zoomRow.addView(zoomLevelLabel, LinearLayout.LayoutParams(0, dp(52), 0.9f).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        })
        zoomRow.addView(zoomIn, LinearLayout.LayoutParams(0, dp(72), 1f))
        zoomRow.addView(zoomReset, LinearLayout.LayoutParams(0, dp(72), 1f))
        val selectionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        selectionRow.addView(actionButton("◀ Previous clip") { selectClip(-1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        selectionRow.addView(actionButton("Next clip ▶") { selectClip(1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val historyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        historyRow.addView(actionButton("Undo") { undoEdit() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        historyRow.addView(actionButton("Redo") { redoEdit() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val projectRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        projectRow.addView(actionButton("Save named project") { saveNamedProject() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        projectRow.addView(actionButton("Open saved project") { openNamedProject() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        projectRow.addView(actionButton("Duplicate project") { duplicateNamedProject() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        projectRow.addView(actionButton("Rename project") { renameNamedProject() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val projectBackupRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        projectBackupRow.addView(actionButton("Export project backup") { exportProjectBackup() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        projectBackupRow.addView(actionButton("Import project backup") { importProjectBackup() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val reorder = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        reorder.addView(actionButton("Move selected ↑") { moveClip(selectedClipIndex, -1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        reorder.addView(actionButton("Move selected ↓") { moveClip(selectedClipIndex, 1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        reorder.addView(actionButton("Reverse all clips") { reverseTimelineOrder() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val split = actionButton("Split at preview position") { splitSelectedClip() }
        val detectScenesButton = actionButton("✂ Detect scene cuts") { detectSceneCutsInSelectedClip() }
        val remove = actionButton("Ripple delete selected clip") {
            rippleDeleteSelectedClip()
        }
        val clipToolsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        // Frequently used YouTube editing actions are kept beside the preview/timeline.
        val quickEditToolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xFF14243A.toInt())
                setStroke(dp(1), 0xFF31516F.toInt())
            }
        }
        fun addQuickTool(caption: String, action: () -> Unit) {
            val button = actionButton(caption, action).apply {
                minHeight = dp(54)
                minimumHeight = dp(54)
                textSize = 9f
                setPadding(dp(2), dp(3), dp(2), dp(3))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(0xFF203954.toInt())
                    setStroke(dp(1), 0xFF416587.toInt())
                }
            }
            quickEditToolbar.addView(button, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                marginEnd = dp(3)
            })
        }
        addQuickTool("Split") { splitSelectedClip() }
        addQuickTool("Trim") { showSmartTrimPresets() }
        addQuickTool("Delete") { rippleDeleteSelectedClip() }
        addQuickTool("Speed") {
            speedInput.requestFocus()
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(speedInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        addQuickTool("Color") { filterButton.performClick() }
        addQuickTool("Music") { openMusicPicker() }
        addQuickTool("Voice") { toggleVoiceoverRecording() }
        clipToolsRow.addView(actionButton("Clip information") { showSelectedClipInformation() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        clipToolsRow.addView(actionButton("Smart trim presets") { showSmartTrimPresets() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        clipToolsRow.addView(actionButton("Detect silence") { detectSilenceInSelectedClip() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        clipToolsRow.addView(actionButton("Duplicate selected") {
            val uri = videoClips.getOrNull(selectedClipIndex)
            if (uri == null) {
                toast("Select a clip first.")
            } else {
                saveSelectedTrim()
                pushHistory()
                val sourceKey = clipKeys[selectedClipIndex]
                val duplicateKey = UUID.randomUUID().toString()
                trimStarts[sourceKey]?.let { trimStarts[duplicateKey] = it }
                trimEnds[sourceKey]?.let { trimEnds[duplicateKey] = it }
                videoClips.add(selectedClipIndex + 1, uri)
                clipKeys.add(selectedClipIndex + 1, duplicateKey)
                selectedClipIndex += 1
                saveProject()
                refreshClipList()
                previewSelectedClip()
                status.text = "Clip duplicated. Its trim settings are retained."
            }
        }, LinearLayout.LayoutParams(0, dp(72), 1f))
        clipToolsRow.addView(actionButton("Clear timeline") {
            if (videoClips.isNotEmpty()) {
                pushHistory()
                videoClips.clear()
                clipKeys.clear()
                selectedClipIndex = 0
                loadSelectedTrim()
                saveProject()
                refreshClipList()
                player?.stop()
                status.text = "Timeline cleared. Use Undo to restore the previous clip list."
            }
        }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val musicRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        musicRow.addView(actionButton("♫ Add background music") { openMusicPicker() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        musicRow.addView(actionButton("Remove music") {
            backgroundMusic = null
            saveProject()
            status.text = "Background music removed."
        }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val audioTracksRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        voiceoverButton = actionButton("● Record voice-over") { toggleVoiceoverRecording() }
        audioTracksRow.addView(actionButton("＋ Add audio / SFX track") { openExtraAudioPicker() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        audioTracksManageButton = actionButton("Manage audio tracks (${extraAudioTracks.size})") { manageExtraAudioTracks() }
        audioTracksRow.addView(audioTracksManageButton, LinearLayout.LayoutParams(0, dp(72), 1f))
        audioTracksRow.addView(actionButton("Audio mix presets") { showAudioMixPresets() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val trimTitle = label("TRIM SELECTED CLIP (seconds)", 14f, 0xFFFFFFFF.toInt())
        val trimRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startInput = EditText(this).apply {
            hint = "Start (0)"
            inputType = 8194
            setSingleLine(true)
            setText("0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        endInput = EditText(this).apply {
            hint = "End (optional)"
            inputType = 8194
            setSingleLine(true)
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        trimRow.addView(startInput, LinearLayout.LayoutParams(0, dp(54), 1f))
        trimRow.addView(endInput, LinearLayout.LayoutParams(0, dp(54), 1f).apply { leftMargin = dp(8) })
        framePrecisionTitle = label("FRAME PRECISION • Detecting source FPS…", 12f, 0xFFB7C5D8.toInt())
        val frameRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        frameRow.addView(actionButton("Start −1 frame") { nudgeTrimFrame(true, -1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        frameRow.addView(actionButton("Start +1 frame") { nudgeTrimFrame(true, 1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        frameRow.addView(actionButton("End −1 frame") { nudgeTrimFrame(false, -1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        frameRow.addView(actionButton("End +1 frame") { nudgeTrimFrame(false, 1) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        frameSnapButton = actionButton("Frame snap: ON") {
            frameSnapEnabled = !frameSnapEnabled
            frameSnapButton.text = if (frameSnapEnabled) "Frame snap: ON" else "Frame snap: OFF"
            saveSelectedTrim()
            saveProject()
            status.text = if (frameSnapEnabled) "Frame snapping enabled: trim points align to source frame boundaries." else "Frame snapping disabled: trim points use millisecond precision."
        }
        val clipAudioTitle = label("SELECTED CLIP AUDIO LEVEL (0.0 TO 1.0)", 14f, 0xFFFFFFFF.toInt())
        clipAudioGainInput = EditText(this).apply {
            hint = "1.0 = full clip audio"
            inputType = 8194
            setSingleLine(true)
            setText("1.0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        clipAudioGainInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus && !restoringProject) {
                saveSelectedTrim()
                saveProject()
                status.text = "Selected clip audio level saved."
            }
        }
        perClipMuteButton = actionButton("Selected clip audio: ON") { toggleSelectedClipMute() }
        val clipFadeButton = actionButton("Clip audio fade-in: Off") { cycleClipAudioFadeIn() }
        selectedClipFadeButton = actionButton("Selected clip fade-in: Off") { cycleSelectedClipAudioFadeIn() }
        selectedClipFadeOutButton = actionButton("Selected clip fade-out: Off") { cycleSelectedClipAudioFadeOut() }
        val copyClipAudioButton = actionButton("Apply selected audio to all clips") { copySelectedClipAudioToAll() }
        val resetSelectedClipAudioButton = actionButton("Reset selected clip audio") { resetSelectedClipAudio() }
        val resetTrim = actionButton("Reset selected trim") {
            val key = clipKeys.getOrNull(selectedClipIndex)
            if (key == null) {
                toast("Select a clip first.")
            } else {
                trimStarts.remove(key)
                trimEnds.remove(key)
                startInput.setText("0")
                endInput.setText("")
                saveProject()
                status.text = "Selected clip trim reset to full length."
            }
        }

        val imageOverlayRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        imageOverlayRow.addView(actionButton("＋ Add image / sticker") { openImagePicker() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        imageOverlayRow.addView(actionButton("Edit sticker settings") { editStickerSettings() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        imageOverlayRow.addView(actionButton("Remove one sticker") {
            removeSingleImageOverlay()
        }, LinearLayout.LayoutParams(0, dp(72), 1f))
        imageOverlayRow.addView(actionButton("Remove all images") {
            imageOverlayUris.clear()
            stickerSettings.clear()
            saveProject()
            status.text = "All image / sticker overlays removed."
        }, LinearLayout.LayoutParams(0, dp(72), 1f))
        val stickerVisibilityRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stickerVisibilityRow.addView(actionButton("Show all stickers") { setAllStickerVisibility(true) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        stickerVisibilityRow.addView(actionButton("Hide all stickers") { setAllStickerVisibility(false) }, LinearLayout.LayoutParams(0, dp(72), 1f))
        stickerVisibilityRow.addView(actionButton("Remove hidden") { removeHiddenStickerLayers() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        imagePositionButton = actionButton("Sticker position: Bottom-right") {
            imageOverlayPosition = (imageOverlayPosition + 1) % 4
            imagePositionButton.text = when (imageOverlayPosition) {
                0 -> "Sticker position: Top-left"
                1 -> "Sticker position: Top-right"
                2 -> "Sticker position: Bottom-left"
                else -> "Sticker position: Bottom-right"
            }
            saveProject()
        }
        imageSizeButton = actionButton("Sticker size: Medium") {
            imageOverlaySize = (imageOverlaySize + 1) % 3
            imageSizeButton.text = when (imageOverlaySize) {
                0 -> "Sticker size: Small"
                2 -> "Sticker size: Large"
                else -> "Sticker size: Medium"
            }
            saveProject()
        }
        val subtitleStyleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var subtitlePositionButton: Button
        lateinit var subtitleColorButton: Button
        lateinit var subtitleSizeButton: Button
        subtitlePositionButton = actionButton("Subtitle position: Bottom") {
            subtitlePositionPreset = (subtitlePositionPreset + 1) % 4
            subtitlePositionButton.text = when (subtitlePositionPreset) {
                1 -> "Subtitle position: Top"
                2 -> "Subtitle position: Bottom-left"
                3 -> "Subtitle position: Bottom-right"
                else -> "Subtitle position: Bottom"
            }
            saveProject()
        }
        subtitleColorButton = actionButton("Subtitle colour: White") {
            subtitleColorPreset = (subtitleColorPreset + 1) % 5
            subtitleColorButton.text = when (subtitleColorPreset) {
                1 -> "Subtitle colour: Yellow"
                2 -> "Subtitle colour: Cyan"
                3 -> "Subtitle colour: Green"
                4 -> "Subtitle colour: Red"
                else -> "Subtitle colour: White"
            }
            saveProject()
        }
        subtitleSizeButton = actionButton("Subtitle size: Medium") {
            subtitleSizePreset = (subtitleSizePreset + 1) % 3
            subtitleSizeButton.text = when (subtitleSizePreset) {
                0 -> "Subtitle size: Small"
                2 -> "Subtitle size: Large"
                else -> "Subtitle size: Medium"
            }
            saveProject()
        }
        subtitleStyleRow.addView(subtitlePositionButton, LinearLayout.LayoutParams(0, dp(72), 1f))
        subtitleStyleRow.addView(subtitleColorButton, LinearLayout.LayoutParams(0, dp(72), 1f))
        subtitleStyleRow.addView(subtitleSizeButton, LinearLayout.LayoutParams(0, dp(72), 1f))
        val subtitleBackgroundRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var subtitleBackgroundButton: Button
        subtitleBackgroundButton = actionButton("Subtitle background: Off") {
            subtitleBackgroundPreset = (subtitleBackgroundPreset + 1) % 3
            subtitleBackgroundButton.text = when (subtitleBackgroundPreset) {
                1 -> "Subtitle background: Translucent"
                2 -> "Subtitle background: Solid black"
                else -> "Subtitle background: Off"
            }
            saveProject()
        }
        subtitleBackgroundRow.addView(subtitleBackgroundButton, LinearLayout.LayoutParams(-1, dp(72)))
        val subtitleShadowRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var subtitleShadowButton: Button
        subtitleShadowButton = actionButton("Subtitle shadow: Off") {
            subtitleShadowPreset = (subtitleShadowPreset + 1) % 3
            subtitleShadowButton.text = when (subtitleShadowPreset) {
                1 -> "Subtitle shadow: Soft"
                2 -> "Subtitle shadow: Strong"
                else -> "Subtitle shadow: Off"
            }
            saveProject()
        }
        subtitleShadowRow.addView(subtitleShadowButton, LinearLayout.LayoutParams(-1, dp(72)))
        val subtitleFontRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var subtitleFontButton: Button
        subtitleFontButton = actionButton("Subtitle font: Normal") {
            subtitleFontPreset = (subtitleFontPreset + 1) % 3
            subtitleFontButton.text = when (subtitleFontPreset) {
                1 -> "Subtitle font: Bold"
                2 -> "Subtitle font: Serif"
                else -> "Subtitle font: Normal"
            }
            saveProject()
        }
        subtitleFontRow.addView(subtitleFontButton, LinearLayout.LayoutParams(-1, dp(72)))
        val subtitleOutlineRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var subtitleOutlineButton: Button
        subtitleOutlineButton = actionButton("Subtitle outline: Off") {
            subtitleOutlinePreset = (subtitleOutlinePreset + 1) % 3
            subtitleOutlineButton.text = when (subtitleOutlinePreset) {
                1 -> "Subtitle outline: Thin"
                2 -> "Subtitle outline: Thick"
                else -> "Subtitle outline: Off"
            }
            saveProject()
        }
        subtitleOutlineRow.addView(subtitleOutlineButton, LinearLayout.LayoutParams(-1, dp(72)))
        val overlayTitle = label("TEXT / WATERMARK OVERLAY", 14f, 0xFFFFFFFF.toInt())
        val captionsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        captionsRow.addView(actionButton("＋ Add timed subtitle") { addTimedCaption() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("✨ Free AI voice captions") { startFreeAiCaption() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Import SRT") { openSrtImportPicker() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Import SRT ZIP") { openSrtZipImportPicker() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Export SRT") { openSrtExportPicker() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Export all SRTs (ZIP)") { openAllSrtZipPicker() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Manage subtitles") { manageTimedCaptions() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Sync subtitles") { shiftSelectedClipSubtitles() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Check overlaps") { checkSubtitleOverlaps() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        captionsRow.addView(actionButton("Clear all subtitles") { clearAllTimedCaptions() }, LinearLayout.LayoutParams(0, dp(72), 1f))
        overlayInput = EditText(this).apply {
            hint = "Optional text to place on every clip"
            setSingleLine(true)
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        watermarkPositionButton = actionButton("Text position: Top-left") {
            watermarkPosition = (watermarkPosition + 1) % 4
            watermarkPositionButton.text = when (watermarkPosition) {
                1 -> "Text position: Top-right"
                2 -> "Text position: Bottom-left"
                3 -> "Text position: Bottom-right"
                else -> "Text position: Top-left"
            }
            saveProject()
        }
        watermarkColorButton = actionButton("Text color: White") {
            watermarkColorPreset = (watermarkColorPreset + 1) % 4
            watermarkColorButton.text = when (watermarkColorPreset) {
                1 -> "Text color: Yellow"
                2 -> "Text color: Red"
                3 -> "Text color: Cyan"
                else -> "Text color: White"
            }
            saveProject()
        }
        watermarkSizeButton = actionButton("Text size: Medium") {
            watermarkSizePreset = (watermarkSizePreset + 1) % 3
            watermarkSizeButton.text = when (watermarkSizePreset) {
                0 -> "Text size: Small"
                2 -> "Text size: Large"
                else -> "Text size: Medium"
            }
            saveProject()
        }
        filterButton = actionButton("Color filter: Original") {
            filterPreset = (filterPreset + 1) % 3
            filterButton.text = when (filterPreset) {
                1 -> "Color filter: Grayscale"
                2 -> "Color filter: Inverted"
                else -> "Color filter: Original"
            }
            saveProject()
        }
        blurButton = actionButton("Blur: Off") {
            blurPreset = (blurPreset + 1) % 3
            blurButton.text = when (blurPreset) {
                1 -> "Blur: Light"
                2 -> "Blur: Strong"
                else -> "Blur: Off"
            }
            saveProject()
        }
        val resetVisualButton = actionButton("Reset visual adjustments") {
            resetVisualAdjustments()
        }
        val overlayOpacityTitle = label("TEXT / STICKER OPACITY (0.0 TO 1.0)", 14f, 0xFFFFFFFF.toInt())
        overlayOpacityInput = EditText(this).apply {
            hint = "0.9 = 90% opacity"
            inputType = 8194
            setSingleLine(true)
            setText("0.9")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val contrastTitle = label("CONTRAST FILTER (-1.0 to 1.0)", 14f, 0xFFFFFFFF.toInt())
        contrastInput = EditText(this).apply {
            hint = "0 = original"
            inputType = 8194
            setSingleLine(true)
            setText("0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val brightnessTitle = label("BRIGHTNESS FILTER (-1.0 to 1.0)", 14f, 0xFFFFFFFF.toInt())
        brightnessInput = EditText(this).apply {
            hint = "0 = original"
            inputType = 8194
            setSingleLine(true)
            setText("0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val saturationTitle = label("SATURATION (-100 TO 100)", 14f, 0xFFFFFFFF.toInt())
        saturationInput = EditText(this).apply {
            hint = "0 = original"
            inputType = 8194
            setSingleLine(true)
            setText("0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val hueTitle = label("HUE ROTATION (-180 TO 180 DEGREES)", 14f, 0xFFFFFFFF.toInt())
        hueInput = EditText(this).apply {
            hint = "0 = original"
            inputType = 8194
            setSingleLine(true)
            setText("0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val lightnessTitle = label("LIGHTNESS (-100 TO 100)", 14f, 0xFFFFFFFF.toInt())
        lightnessInput = EditText(this).apply {
            hint = "0 = original"
            inputType = 8194
            setSingleLine(true)
            setText("0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val outputNameTitle = label("EXPORT FILE NAME", 14f, 0xFFFFFFFF.toInt())
        outputNameInput = EditText(this).apply {
            hint = "SmartVideoProject"
            setSingleLine(true)
            setText("SmartVideoProject")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val originalVolumeTitle = label("ORIGINAL VIDEO AUDIO VOLUME (0.0 TO 1.0)", 14f, 0xFFFFFFFF.toInt())
        originalVolumeInput = EditText(this).apply {
            hint = "1.0 = full volume"
            inputType = 8194
            setSingleLine(true)
            setText("1.0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val musicVolumeTitle = label("BACKGROUND MUSIC VOLUME (0.0 TO 1.0)", 14f, 0xFFFFFFFF.toInt())
        musicVolumeInput = EditText(this).apply {
            hint = "0.8 = 80% volume"
            inputType = 8194
            setSingleLine(true)
            setText("0.8")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val originalVolumeSlider = createVolumeSlider(originalVolumeInput, originalVolumeTitle)
        val musicVolumeSlider = createVolumeSlider(musicVolumeInput, musicVolumeTitle)
        frameRateButton = actionButton("Export frame rate: Source") {
            exportFrameRate = when (exportFrameRate) { 0 -> 30; 30 -> 60; else -> 0 }
            frameRateButton.text = if (exportFrameRate == 0) "Export frame rate: Source" else "Export frame rate: " + exportFrameRate + " FPS (source-limited)"
            saveProject()
        }
        resolutionButton = actionButton("Export resolution: Original") {
            exportHeight = when (exportHeight) {
                0 -> 480
                480 -> 720
                720 -> 1080
                1080 -> 1440
                1440 -> 2160
                else -> 0
            }
            resolutionButton.text = if (exportHeight == 0) "Export resolution: Original" else "Export resolution: " + exportHeight + "p"
            saveProject()        }
        val exportPresetButton = actionButton("Quick export presets") { chooseExportPreset() }
        val resetExportSettingsButton = actionButton("Reset export settings") { resetExportSettings() }
        val thumbnailButton = actionButton("Create thumbnail from selected clip") { createThumbnailFromSelectedClip() }
        aspectRatioButton = actionButton("Aspect ratio: Original") {
            exportAspect = (exportAspect + 1) % 4
            aspectRatioButton.text = when (exportAspect) {
                1 -> "Aspect ratio: 16:9 (landscape)"
                2 -> "Aspect ratio: 9:16 (portrait)"
                3 -> "Aspect ratio: 1:1 (square)"
                else -> "Aspect ratio: Original"
            }
            saveProject()
        }
        rotationButton = actionButton("Rotate: 0°") {
            rotationDegrees = (rotationDegrees + 90f) % 360f
            rotationButton.text = "Rotate: " + rotationDegrees.toInt() + "°"
            saveProject()
        }
        cropButton = actionButton("Crop / Zoom: Full frame") {
            cropLevel = (cropLevel + 1) % 3
            cropButton.text = when (cropLevel) {
                1 -> "Crop / Zoom: 10%"
                2 -> "Crop / Zoom: 25%"
                else -> "Crop / Zoom: Full frame"
            }
            saveProject()
        }
        kenBurnsButton = actionButton("Ken Burns: Off") {
            kenBurnsMode = (kenBurnsMode + 1) % 4
            kenBurnsButton.text = when (kenBurnsMode) {
                1 -> "Ken Burns: Zoom in"
                2 -> "Ken Burns: Zoom out"
                3 -> "Ken Burns: Pan"
                else -> "Ken Burns: Off"
            }
            saveProject()
        }
        val speedTitle = label("CLIP SPEED (0.25x TO 4x)", 14f, 0xFFFFFFFF.toInt())
        speedInput = EditText(this).apply {
            hint = "1.0 = normal speed"
            inputType = 8194
            setSingleLine(true)
            setText("1.0")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA9BD.toInt())
        }
        val autosaveWatcher = object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
                if (!restoringProject) saveProject()
            }
            override fun afterTextChanged(editable: Editable?) {}
        }
        listOf(startInput, endInput, overlayInput, overlayOpacityInput, contrastInput, brightnessInput, saturationInput, hueInput, lightnessInput, speedInput, outputNameInput, originalVolumeInput, musicVolumeInput)
            .forEach { it.addTextChangedListener(autosaveWatcher) }

        // Capture the pre-edit trim state so Undo can restore start/end adjustments too.
        listOf(startInput, endInput).forEach { field ->
            field.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus && !restoringProject && videoClips.isNotEmpty()) {
                    saveSelectedTrim()
                    pushHistory()
                }
                if (!hasFocus && !restoringProject) {
                    saveSelectedTrim()
                    saveProject()
                    refreshClipList()
                }
            }
        }

        muteOriginalButton = actionButton("Original audio: ON") {
            muteOriginalAudio = !muteOriginalAudio
            muteOriginalButton.text = if (muteOriginalAudio) "Original audio: OFF" else "Original audio: ON"
            saveProject()
            status.text = if (muteOriginalAudio) "Original clip audio will be muted; background music remains." else "Original clip audio will be included."
        }
        val resetAudioMixButton = actionButton("Reset all audio levels") { resetAudioMix() }
        val export = actionButton("Export complete project as MP4") { exportProject() }
        val autoComplete = actionButton("⚡ AUTO COMPLETE • Save + Export") {
            if (videoClips.isEmpty()) {
                toast("Add video clips first. Then Auto Complete will save the project and start MP4 export.")
            } else {
                saveSelectedTrim()
                saveProject()
                status.text = "Auto Complete: project saved. Validating media and starting MP4 export…"
                exportProject()
            }
        }
        val automationCenterButton = actionButton("⚙ AUTOMATION CENTER • Smart tasks") { openAutomationCenter() }
        val devotionalAnimationButton = actionButton("🪔 HINDU DEVOTIONAL ANIMATION STUDIO") { openDevotionalStudioMenu() }
        cancelExportButton = actionButton("Cancel export") { cancelExport() }.apply { isEnabled = false }
        shareExportButton = actionButton("Share last exported video") { shareLastExport() }.apply { isEnabled = false }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        status = label("Ready. Add video clips to start editing.", 13f, 0xFFB7C5D8.toInt())

        stylePrimaryButton(importVideos)
        stylePrimaryButton(export)
        stylePrimaryButton(autoComplete)
        val timelineHeader = sectionHeader("01  •  TIMELINE STUDIO")
        val projectHeader = sectionHeader("02  •  PROJECT WORKSPACE")
        val audioHeader = sectionHeader("03  •  AUDIO MIXER")
        val visualHeader = sectionHeader("04  •  VISUAL DESIGN")
        val captionsHeader = sectionHeader("05  •  CAPTIONS & MOTION")
        val exportHeader = sectionHeader("06  •  EXPORT STUDIO")
        val quickNavigation = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        val navigationItems = listOf(
            "Timeline" to timelineHeader,
            "Projects" to projectHeader,
            "Audio" to audioHeader,
            "Effects" to visualHeader,
            "Captions" to captionsHeader,
            "Export" to exportHeader
        )
        val radialWheel = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val labels = listOf("MEDIA", "LAYER", "AUDIO", "VOICE")
            private val angles = listOf(-90.0, 0.0, 90.0, 180.0)
            private val nodes = mutableListOf<Pair<Float, Float>>()
            private fun d(value: Float) = value * resources.displayMetrics.density
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                val orbit = d(48f)
                val nodeRadius = d(22f)
                nodes.clear()
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = d(2f)
                paint.color = 0xFF46617F.toInt()
                canvas.drawCircle(cx, cy, orbit, paint)
                angles.forEachIndexed { index, angle ->
                    val radians = Math.toRadians(angle)
                    val x = cx + kotlin.math.cos(radians).toFloat() * orbit
                    val y = cy + kotlin.math.sin(radians).toFloat() * orbit
                    nodes += x to y
                    paint.style = Paint.Style.FILL
                    paint.color = 0xFF263B57.toInt()
                    canvas.drawCircle(x, y, nodeRadius, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = d(1.5f)
                    paint.color = 0xFF35D7F5.toInt()
                    canvas.drawCircle(x, y, nodeRadius, paint)
                    paint.style = Paint.Style.FILL
                    paint.color = Color.WHITE
                    paint.textAlign = Paint.Align.CENTER
                    paint.textSize = d(7.5f)
                    paint.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                    canvas.drawText(labels[index], x, y + d(2.5f), paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = 0xFFE53955.toInt()
                canvas.drawCircle(cx, cy, d(27f), paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = d(2f)
                paint.color = 0xFFFFA0AD.toInt()
                canvas.drawCircle(cx, cy, d(27f), paint)
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = d(9f)
                paint.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                canvas.drawText("PLAY", cx, cy + d(3f), paint)
            }
            override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
                if (event.actionMasked == android.view.MotionEvent.ACTION_UP) {
                    val cx = width / 2f
                    val cy = height / 2f
                    val dxCenter = event.x - cx
                    val dyCenter = event.y - cy
                    if (dxCenter * dxCenter + dyCenter * dyCenter <= d(29f) * d(29f)) {
                        val activePlayer = player
                        if (activePlayer != null) {
                            if (activePlayer.isPlaying) activePlayer.pause() else activePlayer.play()
                        } else toast("Add a video clip first.")
                        performClick()
                        return true
                    }
                    val index = nodes.indices.minByOrNull { i ->
                        val dx = event.x - nodes[i].first
                        val dy = event.y - nodes[i].second
                        dx * dx + dy * dy
                    } ?: return true
                    val dx = event.x - nodes[index].first
                    val dy = event.y - nodes[index].second
                    if (dx * dx + dy * dy <= d(28f) * d(28f)) {
                        when (index) {
                            0 -> openVideoPicker()
                            1 -> openImagePicker()
                            2 -> openMusicPicker()
                            3 -> toggleVoiceoverRecording()
                        }
                        performClick()
                    }
                }
                return true
            }
            override fun performClick(): Boolean {
                super.performClick()
                return true
            }
        }.apply {
            contentDescription = "KineMaster-style radial editor wheel: Media, Layer, Audio, Voice and Play"
        }
        val editorStage = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(0xFF101D30.toInt())
                setStroke(dp(1), 0xFF294766.toInt())
            }
            addView(playerView, LinearLayout.LayoutParams(0, dp(205), 1f))
            addView(radialWheel, LinearLayout.LayoutParams(dp(158), dp(174)))
        }
        var navigationRow: LinearLayout? = null
        val navigationButtons = mutableListOf<Button>()
        val styleNavigationButton: (Button, Boolean) -> Unit = { button, selected ->
            button.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(15).toFloat()
                setColor(if (selected) 0xFF123B62.toInt() else 0xFF1A2D45.toInt())
                setStroke(dp(if (selected) 2 else 1), if (selected) 0xFF28D7FF.toInt() else 0xFF52749A.toInt())
            }
            button.elevation = dp(if (selected) 5 else 2).toFloat()
        }
        navigationItems.forEachIndexed { index, (caption, target) ->
            if (index % 3 == 0) {
                navigationRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER
                }
                quickNavigation.addView(navigationRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(78)
                ).apply {
                    if (index > 0) topMargin = dp(6)
                })
            }
            val navButton = actionButton(caption) {
                scroll.post { scroll.smoothScrollTo(0, (target.top - dp(10)).coerceAtLeast(0)) }
            }.apply {
                textSize = 9.5f
                minHeight = dp(72)
                minimumHeight = dp(72)
                minWidth = 0
                setPadding(dp(3), dp(4), dp(3), dp(4))
                isAllCaps = false
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(15).toFloat()
                    setColor(0xFF1A2D45.toInt())
                    setStroke(dp(1), 0xFF52749A.toInt())
                }
            }
            navigationButtons += navButton
            navButton.setOnClickListener {
                navigationButtons.forEach { styleNavigationButton(it, false) }
                styleNavigationButton(navButton, true)
                scroll.post { scroll.smoothScrollTo(0, (target.top - dp(10)).coerceAtLeast(0)) }
            }
            navigationRow?.addView(navButton, LinearLayout.LayoutParams(
                0, dp(72), 1f
            ).apply {
                marginEnd = if (index % 3 == 2) 0 else dp(7)
            })
        }
        navigationButtons.firstOrNull()?.let { styleNavigationButton(it, true) }
        playerView.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(0xFF050A12.toInt())
            setStroke(dp(1), 0xFF456080.toInt())
        }
        playerView.clipToOutline = true
        status.setPadding(dp(12), dp(10), dp(12), dp(10))
        status.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(0xFF14243A.toInt())
            setStroke(dp(1), 0xFF2E4969.toInt())
        }
        listOf(title, remoteSubtitleLabel, remoteUpdateLabel, quickNavigation, editorStage, importVideos, quickEditToolbar, timelineHeader,
            zoomRow, timelineScroll, selectedClipInfoLabel, timelineLanesContainer, selectionRow, historyRow, reorder, split, detectScenesButton, remove,
            clipToolsRow, projectHeader, projectRow, projectBackupRow,
            audioHeader, musicRow, audioTracksRow, voiceoverButton, trimTitle, trimRow, framePrecisionTitle, frameRow, frameSnapButton, clipAudioTitle, clipAudioGainInput, perClipMuteButton, selectedClipFadeButton, selectedClipFadeOutButton, copyClipAudioButton, resetSelectedClipAudioButton, clipFadeButton, resetTrim,
            visualHeader, imageOverlayRow, stickerVisibilityRow, imagePositionButton, imageSizeButton, overlayTitle, overlayInput, watermarkPositionButton, watermarkColorButton, watermarkSizeButton, filterButton, blurButton, resetVisualButton, overlayOpacityTitle, overlayOpacityInput, contrastTitle, contrastInput,
            brightnessTitle, brightnessInput, saturationTitle, saturationInput, hueTitle, hueInput, lightnessTitle, lightnessInput,
            captionsHeader, captionsRow, subtitleStyleRow, subtitleBackgroundRow, subtitleShadowRow, subtitleFontRow, subtitleOutlineRow, speedTitle, speedInput,
            exportHeader, outputNameTitle, outputNameInput, originalVolumeTitle, originalVolumeInput, originalVolumeSlider, musicVolumeTitle, musicVolumeInput, musicVolumeSlider,
            resolutionButton, frameRateButton, exportPresetButton, resetExportSettingsButton, thumbnailButton, aspectRatioButton, rotationButton, cropButton, kenBurnsButton,
            muteOriginalButton, resetAudioMixButton, export, autoComplete, automationCenterButton, devotionalAnimationButton, cancelExportButton, shareExportButton, progress, status).forEach { root.addView(it) }
        muteOriginalButton.text = if (muteOriginalAudio) "Original audio: OFF" else "Original audio: ON"
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            val params = child.layoutParams as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.bottomMargin = dp(7)
            child.layoutParams = params
        }
        playerView.setBackgroundColor(0xFF050A12.toInt())
        playerView.elevation = dp(7).toFloat()
        timelineLanesContainer.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(0xFF15243A.toInt())
            setStroke(dp(1), 0xFF2D4564.toInt())
        }
        listOf(startInput, endInput, clipAudioGainInput, overlayInput, overlayOpacityInput, contrastInput, brightnessInput, saturationInput, hueInput, lightnessInput, outputNameInput, originalVolumeInput, musicVolumeInput, speedInput).forEach { field ->
            field.setPadding(dp(12), dp(8), dp(12), dp(8))
            field.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(11).toFloat()
                setColor(0xFF142238.toInt())
                setStroke(dp(1), 0xFF314763.toInt())
            }
        }
        scroll.setBackgroundColor(0xFF080D18.toInt())
        // Compact editing workspace: preview/timeline stay visible; tools are grouped into switchable panels.
        val leftWorkspace = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(5), dp(8))
        }
        val rightTools = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(8), dp(8), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF0D1929.toInt())
                setStroke(dp(1), 0xFF294766.toInt())
                cornerRadius = dp(14).toFloat()
            }
        }
        val leftWorkspaceViews = setOf<View>(
            title, remoteSubtitleLabel, remoteUpdateLabel, editorStage, importVideos, quickEditToolbar,
            timelineHeader, zoomRow, timelineScroll, selectedClipInfoLabel, timelineLanesContainer,
            selectionRow, historyRow, reorder, split, detectScenesButton, remove, clipToolsRow
        )
        val existingViews = (0 until root.childCount).map { root.getChildAt(it) }
        root.removeAllViews()
        root.orientation = LinearLayout.HORIZONTAL

        existingViews.filter { it in leftWorkspaceViews }.forEach { child ->
            leftWorkspace.addView(child, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }

        // Navigation stays in one compact area. Each category opens only its own tools,
        // preventing the long, continuously stacked control list from overwhelming the editor.
        quickNavigation.orientation = LinearLayout.VERTICAL
        quickNavigation.setPadding(dp(2), dp(2), dp(2), dp(5))
        rightTools.addView(quickNavigation, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val sectionHeaders = listOf(projectHeader, audioHeader, visualHeader, captionsHeader, exportHeader)
        val sectionPanels = linkedMapOf<TextView, LinearLayout>()
        var activePanel: LinearLayout? = null
        existingViews.filter { it !in leftWorkspaceViews && it !== quickNavigation }.forEach { child ->
            if (sectionHeaders.any { it === child }) {
                activePanel = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(5), dp(5), dp(5), dp(5))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(0xFF14243A.toInt())
                        setStroke(dp(1), 0xFF2D496A.toInt())
                    }
                }
                val header = child as TextView
                sectionPanels[header] = activePanel!!
                rightTools.addView(activePanel, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(7) })
            }
            val panel = activePanel
            if (panel != null) {
                panel.addView(child, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) })
            }
        }

        // Category buttons act as tabs; only one tools panel is expanded at a time.
        navigationItems.forEachIndexed { index, (_, target) ->
            val panelHeader = when (index) {
                0 -> timelineHeader
                1 -> projectHeader
                2 -> audioHeader
                3 -> visualHeader
                4 -> captionsHeader
                else -> exportHeader
            }
            val navButton = navigationButtons.getOrNull(index) ?: return@forEachIndexed
            navButton.setOnClickListener {
                if (index == 0) {
                    sectionPanels.values.forEach { it.visibility = View.GONE }
                    styleNavigationButton(navButton, true)
                    scroll.post { scroll.smoothScrollTo(0, (timelineHeader.top - dp(10)).coerceAtLeast(0)) }
                } else {
                    sectionPanels.forEach { (header, panel) ->
                        panel.visibility = if (header === panelHeader) View.VISIBLE else View.GONE
                    }
                    navigationButtons.forEach { styleNavigationButton(it, false) }
                    styleNavigationButton(navButton, true)
                }
            }
        }
        sectionPanels.forEach { (header, panel) ->
            panel.visibility = if (header === projectHeader) View.VISIBLE else View.GONE
        }
        navigationButtons.forEachIndexed { index, button -> styleNavigationButton(button, index == 1) }

        leftWorkspace.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.12f)
        rightTools.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.88f)
        root.addView(leftWorkspace)
        root.addView(rightTools)
        scroll.addView(root)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        setContentView(scroll)
    }


    private fun createVolumeSlider(input: EditText, title: TextView): android.widget.SeekBar {
        val baseTitle = title.text.toString().substringBefore(" (")
        val slider = android.widget.SeekBar(this).apply {
            max = 100
            progress = ((input.text.toString().toFloatOrNull() ?: 1f).coerceIn(0f, 1f) * 100f).roundToInt()
            contentDescription = "$baseTitle volume"
        }
        fun refreshTitle(value: Int) {
            title.text = "$baseTitle • $value%"
        }
        refreshTitle(slider.progress)
        slider.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                refreshTitle(progress)
                if (fromUser) input.setText(String.format(Locale.US, "%.2f", progress / 100f))
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                saveProject()
            }
        })
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val value = s?.toString()?.toFloatOrNull()?.coerceIn(0f, 1f) ?: return
                val progress = (value * 100f).roundToInt()
                if (slider.progress != progress) slider.progress = progress
                refreshTitle(progress)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        return slider
    }

    private fun openDevotionalStudioMenu() {
        val actions = arrayOf(
            "Choose deity + motion template",
            "YouTube / Shorts video format",
            "Devotional title & greeting pack",
            "Deity portrait framing presets",
            "Deity portrait opacity presets"
        )
        AlertDialog.Builder(this).setTitle("Hindu Devotional Animation Studio")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> openDevotionalAnimationStudio()
                    1 -> chooseDevotionalVideoFormat()
                    2 -> chooseDevotionalTitlePack()
                    3 -> chooseDeityPortraitFraming()
                    4 -> chooseDeityPortraitOpacity()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun chooseDevotionalVideoFormat() {
        val formats = arrayOf(
            "YouTube landscape • 16:9",
            "YouTube Shorts / Reels • 9:16",
            "Square devotional post • 1:1",
            "Keep original video ratio"
        )
        AlertDialog.Builder(this).setTitle("Choose devotional video format")
            .setItems(formats) { _, which ->
                exportAspect = when (which) { 0 -> 1; 1 -> 2; 2 -> 3; else -> 0 }
                aspectRatioButton.text = when (exportAspect) {
                    1 -> "Aspect ratio: 16:9 (landscape)"
                    2 -> "Aspect ratio: 9:16 (portrait)"
                    3 -> "Aspect ratio: 1:1 (square)"
                    else -> "Aspect ratio: Original"
                }
                saveProject()
                status.text = "Devotional format selected: " + formats[which] + ". Preview and export when ready."
                toast("Devotional video format applied.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseDeityPortraitFraming() {
        val presets = arrayOf(
            "Darshan corner • top-left • small",
            "Temple poster • top-right • medium",
            "Bhakti portrait • bottom-left • large",
            "Classic devotional • bottom-right • medium",
            "Subtle watermark • bottom-right • small",
            "Grand portrait • top-left • large"
        )
        AlertDialog.Builder(this).setTitle("Deity portrait framing")
            .setMessage("First add one or more deity images using + Add image / sticker. This preset applies to all current image layers.")
            .setItems(presets) { _, which ->
                val position = when (which) { 1 -> 1; 2 -> 2; else -> 0 }
                val size = when (which) { 0, 4 -> 0; 2, 5 -> 2; else -> 1 }
                imageOverlayPosition = position
                imageOverlaySize = size
                imageOverlayUris.forEach { uri ->
                    val old = stickerSettings[uri.toString()] ?: StickerSettings(position, size, 0.9f)
                    stickerSettings[uri.toString()] = StickerSettings(position, size, old.opacity)
                }
                imagePositionButton.text = when (position) {
                    0 -> "Sticker position: Top-left"
                    1 -> "Sticker position: Top-right"
                    2 -> "Sticker position: Bottom-left"
                    else -> "Sticker position: Bottom-right"
                }
                imageSizeButton.text = when (size) {
                    0 -> "Sticker size: Small"
                    2 -> "Sticker size: Large"
                    else -> "Sticker size: Medium"
                }
                saveProject()
                status.text = if (imageOverlayUris.isEmpty()) {
                    "Framing preset saved for the next image layer. Add deity image to apply."
                } else {
                    "Portrait framing applied to " + imageOverlayUris.size + " image layer(s)."
                }
                toast("Deity portrait framing preset applied.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseDeityPortraitOpacity() {
        val presets = arrayOf(
            "Full devotional portrait • 100%",
            "Soft blended portrait • 85%",
            "Subtle divine watermark • 65%",
            "Light background blend • 45%"
        )
        AlertDialog.Builder(this).setTitle("Deity portrait opacity")
            .setMessage("Applies to all current deity image/sticker layers. Existing position and size settings are preserved.")
            .setItems(presets) { _, which ->
                val opacity = when (which) { 1 -> 0.85f; 2 -> 0.65f; 3 -> 0.45f; else -> 1.0f }
                imageOverlayUris.forEach { uri ->
                    val old = stickerSettings[uri.toString()] ?: StickerSettings(imageOverlayPosition, imageOverlaySize, 0.9f)
                    stickerSettings[uri.toString()] = StickerSettings(old.position, old.size, opacity)
                }
                saveProject()
                status.text = if (imageOverlayUris.isEmpty()) {
                    "Portrait opacity preset saved for future image layers."
                } else {
                    "Portrait opacity set to " + (opacity * 100).toInt() + "% on " + imageOverlayUris.size + " image layer(s)."
                }
                toast("Deity portrait opacity applied.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseDevotionalTitlePack() {
        val titles = arrayOf(
            "॥ जय श्री हरि ॥",
            "॥ जय जगन्नाथ ॥",
            "॥ हर हर महादेव ॥",
            "॥ जय श्री कृष्ण ॥",
            "॥ जय माता दी ॥",
            "॥ गणपति बप्पा मोरया ॥",
            "॥ जय श्री राम ॥",
            "॥ जय हनुमान ॥",
            "॥ ॐ नमः शिवाय ॥",
            "॥ राधे राधे ॥",
            "॥ जय माँ दुर्गा ॥",
            "॥ जय महिमा प्रभु ॥"
        )
        AlertDialog.Builder(this).setTitle("Choose devotional title")
            .setItems(titles) { _, which ->
                overlayInput.setText(titles[which])
                overlayOpacityInput.setText("0.95")
                watermarkColorPreset = 1
                watermarkSizePreset = 2
                watermarkPosition = 0
                watermarkPositionButton.text = "Text position: Top-left"
                watermarkColorButton.text = "Text color: Yellow"
                watermarkSizeButton.text = "Text size: Large"
                saveProject()
                status.text = "Devotional title added. You can edit the text before export."
                toast("Devotional title applied.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openDevotionalAnimationStudio() {
        val deities = arrayOf(
            "Shri Shiva", "Maa Parvati", "Shri Vishnu", "Maa Lakshmi", "Shri Krishna",
            "Maa Radha", "Shri Rama", "Maa Sita", "Shri Ganesha", "Maa Durga",
            "Maa Kali", "Maa Saraswati", "Shri Hanuman", "Kartikeya / Murugan",
            "Shri Jagannath", "Shri Balabhadra", "Maa Subhadra", "Surya Dev",
            "Brahma Dev", "Maa Annapurna", "Maa Gayatri", "Maa Ganga",
            "Shani Dev", "Other / enter any deity"
        )
        AlertDialog.Builder(this)
            .setTitle("Hindu Devotional Animation Studio")
            .setMessage("Choose any Hindu deity. Add that deity photo with + Add image / sticker, then select a devotional motion template. The selected video background gets Ken Burns motion; the deity photo remains a still overlay in this version.")
            .setItems(deities) { _, which ->
                if (which == deities.lastIndex) {
                    val customName = EditText(this).apply {
                        hint = "Enter any deity name"
                        setSingleLine(true)
                        setTextColor(0xFF101827.toInt())
                    }
                    AlertDialog.Builder(this).setTitle("Custom deity name")
                        .setView(customName)
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Continue") { _, _ ->
                            val name = customName.text.toString().trim()
                            if (name.isBlank() || name.length > 60) {
                                toast("Enter a deity name (1–60 characters).")
                            } else showDevotionalMotionPresets(name)
                        }.show()
                } else {
                    showDevotionalMotionPresets(deities[which])
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showDevotionalMotionPresets(deityName: String) {
        val styles = arrayOf(
            "Golden Darshan • slow divine zoom",
            "Temple Cinematic • smooth pan",
            "Divine Glow • gentle zoom-out",
            "Bhakti Status • bright devotional zoom"
        )
        AlertDialog.Builder(this).setTitle("Animation style • $deityName")
            .setItems(styles) { _, which ->
                AlertDialog.Builder(this)
                    .setTitle("Apply devotional template?")
                    .setMessage("This updates the current text and visual settings for $deityName. Existing clips, images, audio and project files are kept.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Apply") { _, _ -> applyDevotionalMotionPreset(deityName, which) }
                    .show()
            }
            .setNegativeButton("Back", null)
            .show()
    }

    private fun applyDevotionalMotionPreset(deityName: String, style: Int) {
        if (videoClips.isEmpty()) {
            toast("Import a video clip first. Add a deity portrait with + Add image / sticker.")
            return
        }
        overlayInput.setText("॥ जय $deityName ॥")
        overlayOpacityInput.setText("0.95")
        watermarkPosition = if (style == 3) 2 else 0
        watermarkColorPreset = 1
        watermarkSizePreset = 2
        watermarkPositionButton.text = if (watermarkPosition == 2) "Text position: Bottom-left" else "Text position: Top-left"
        watermarkColorButton.text = "Text color: Yellow"
        watermarkSizeButton.text = "Text size: Large"
        when (style) {
            0 -> {
                kenBurnsMode = 1
                brightnessInput.setText("0.08")
                contrastInput.setText("0.10")
                saturationInput.setText("22")
                lightnessInput.setText("2")
            }
            1 -> {
                kenBurnsMode = 3
                brightnessInput.setText("0.02")
                contrastInput.setText("0.18")
                saturationInput.setText("16")
                lightnessInput.setText("0")
            }
            2 -> {
                kenBurnsMode = 2
                brightnessInput.setText("0.12")
                contrastInput.setText("0.06")
                saturationInput.setText("28")
                lightnessInput.setText("3")
            }
            else -> {
                kenBurnsMode = 1
                brightnessInput.setText("0.06")
                contrastInput.setText("0.12")
                saturationInput.setText("20")
                lightnessInput.setText("1")
            }
        }
        kenBurnsButton.text = when (kenBurnsMode) {
            1 -> "Ken Burns: Zoom in"
            2 -> "Ken Burns: Zoom out"
            3 -> "Ken Burns: Pan"
            else -> "Ken Burns: Off"
        }
        saveProject()
        status.text = "Devotional template applied for $deityName. Add the deity portrait and bhajan/music, preview, then export MP4."
        toast("Devotional animation template applied.")
    }

    private fun openAutomationCenter() {
        val actions = arrayOf("Auto-organize subtitles by clip and time", "Run full project health check", "Auto-recommend export settings", "Save project and prepare MP4 export")
        AlertDialog.Builder(this).setTitle("Automation Center").setItems(actions) { _, which ->
            when (which) {
                0 -> autoOrganizeSubtitles()
                1 -> runProjectHealthCheck()
                2 -> autoRecommendExportSettings()
                3 -> {
                    if (videoClips.isEmpty()) toast("Add video clips before preparing an export.")
                    else { saveSelectedTrim(); saveProject(); status.text = "Automation: project saved. Running export preflight…"; exportProject() }
                }
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun autoRecommendExportSettings() {
        if (videoClips.isEmpty()) { toast("Add video clips before requesting export recommendations."); return }
        val sourceHeights = mutableListOf<Int>()
        val sourceRates = mutableListOf<Double>()
        videoClips.forEachIndexed { index, uri ->
            val key = clipKeys.getOrNull(index) ?: index.toString()
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(this, uri)
                    val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                    val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (height != null && height > 0) sourceHeights.add(if (rotation == 90 || rotation == 270) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: height else height)
                } finally { retriever.release() }
            }
            sourceRates.add(sourceFrameRate(uri, key))
        }
        val maxHeight = sourceHeights.maxOrNull() ?: 1080
        val recommendedHeight = when { maxHeight <= 480 -> 480; maxHeight <= 720 -> 720; maxHeight <= 1080 -> 1080; maxHeight <= 1440 -> 1440; else -> 2160 }
        val recommendedRate = if (sourceRates.isNotEmpty() && sourceRates.all { it >= 50.0 }) 60 else 30
        exportHeight = recommendedHeight
        exportFrameRate = recommendedRate
        resolutionButton.text = "Export resolution: " + exportHeight + "p"
        frameRateButton.text = "Export frame rate: " + exportFrameRate + " FPS (source-limited)"
        saveProject()
        val rateSummary = if (sourceRates.isEmpty()) "Frame-rate metadata unavailable; 30 FPS cap selected." else "Detected source FPS: " + sourceRates.joinToString(", ") { String.format(Locale.US, "%.1f", it) } + "."
        status.text = "Automatic export recommendation applied: " + recommendedHeight + "p / " + recommendedRate + " FPS."
        AlertDialog.Builder(this).setTitle("Recommended export settings")
            .setMessage("Resolution: ${recommendedHeight}p (highest detected source height: ${maxHeight}p).\nFrame-rate cap: ${recommendedRate} FPS.\n${rateSummary}\n\nThese are recommendations. 60 FPS remains source-limited and does not upsample lower-frame-rate clips.")
            .setPositiveButton("OK", null).show()
    }
    private fun autoOrganizeSubtitles() {
        if (timedCaptions.isEmpty()) { toast("No subtitles to organize yet."); return }
        val before = timedCaptions.toList()
        val clipOrder = clipKeys.withIndex().associate { it.value to it.index }
        timedCaptions.sortWith(compareBy<CaptionSegment>({ clipOrder[it.clipKey] ?: Int.MAX_VALUE }, { it.startUs }, { it.endUs }))
        val changed = before != timedCaptions
        saveProject()
        status.text = if (changed) "Automation complete: subtitles sorted by clip order and time. Text and timings were not changed." else "Subtitles are already organized."
        toast(if (changed) "Subtitles organized safely." else "Subtitles already organized.")
    }

    private fun runProjectHealthCheck() {
        saveSelectedTrim()
        val unreadableClips = videoClips.count { !canReadMediaUri(it) }
        val unreadableMusic = backgroundMusic?.let { !canReadMediaUri(it) } ?: false
        val unreadableTracks = extraAudioTracks.count { !canReadMediaUri(it) }
        val unreadableImages = imageOverlayUris.count { !canReadMediaUri(it) }
        val invalidTrims = videoClips.indices.count { index ->
            val key = clipKeys.getOrNull(index) ?: return@count true
            val start = trimStarts[key] ?: 0L
            val end = trimEnds[key]
            start < 0L || (end != null && end <= start)
        }
        val invalidCaptions = timedCaptions.count { it.text.isBlank() || it.startUs < 0L || it.endUs <= it.startUs }
        val orphanCaptions = timedCaptions.count { it.clipKey !in clipKeys }
        val invalidAudioGains = extraAudioGains.values.count { !it.isFinite() || it !in 0f..1f }
        val issues = unreadableClips + (if (unreadableMusic) 1 else 0) + unreadableTracks + unreadableImages + invalidTrims + invalidCaptions + orphanCaptions + invalidAudioGains
        val report = listOf(
            "Videos: ${videoClips.size} (unreadable: $unreadableClips)",
            "Background music unavailable: ${if (unreadableMusic) "Yes" else "No"}",
            "Audio/SFX tracks unavailable: $unreadableTracks",
            "Sticker images unavailable: $unreadableImages",
            "Invalid clip trims: $invalidTrims",
            "Invalid subtitles: $invalidCaptions",
            "Subtitles linked to missing clips: $orphanCaptions",
            "Invalid audio levels: $invalidAudioGains",
            "",
            if (issues == 0) "Project check passed. Ready for export preflight." else "$issues issue(s) need attention before export."
        ).joinToString("\n")
        status.text = if (issues == 0) "Automation health check passed." else "Automation health check found $issues issue(s)."
        if (issues == 0) saveProject()
        AlertDialog.Builder(this).setTitle(if (issues == 0) "Project check passed" else "Project needs attention").setMessage(report).setPositiveButton("OK", null).show()
    }
    private fun resetExportSettings() {
        exportHeight = 0
        exportFrameRate = 0
        exportAspect = 0
        resolutionButton.text = "Export resolution: Original"
        frameRateButton.text = "Export frame rate: Source"
        aspectRatioButton.text = "Aspect ratio: Original"
        saveProject()
        status.text = "Export settings reset to Original resolution, Source FPS and Original aspect ratio. Other edits were kept."
        toast("Export settings reset to defaults.")
    }

    private fun chooseExportPreset() {
        val presets = arrayOf(
            "Draft • 480p • Source frame rate",
            "Standard • 720p • 30 FPS",
            "High quality • 1080p • 30 FPS",
            "Ultra HD • 2160p • 60 FPS (source-limited)"
        )
        AlertDialog.Builder(this)
            .setTitle("Quick export preset")
            .setItems(presets) { _, which ->
                val settings = when (which) {
                    0 -> Pair(480, 0)
                    1 -> Pair(720, 30)
                    2 -> Pair(1080, 30)
                    else -> Pair(2160, 60)
                }
                exportHeight = settings.first
                exportFrameRate = settings.second
                resolutionButton.text = "Export resolution: " + exportHeight + "p"
                frameRateButton.text = if (exportFrameRate == 0) {
                    "Export frame rate: Source"
                } else {
                    "Export frame rate: " + exportFrameRate + " FPS (source-limited)"
                }
                saveProject()
                status.text = presets[which] + " preset applied. Aspect ratio and other edits were kept."
                toast("Export preset applied.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun resetVisualAdjustments() {
        restoringProject = true
        contrastInput.setText("0")
        brightnessInput.setText("0")
        saturationInput.setText("0")
        hueInput.setText("0")
        lightnessInput.setText("0")
        filterPreset = 0
        blurPreset = 0
        filterButton.text = "Color filter: Original"
        blurButton.text = "Blur: Off"
        rotationDegrees = 0f
        rotationButton.text = "Rotate: 0°"
        cropLevel = 0
        cropButton.text = "Crop / Zoom: Full frame"
        exportAspect = 0
        aspectRatioButton.text = "Aspect ratio: Original"
        kenBurnsMode = 0
        kenBurnsButton.text = "Ken Burns: Off"
        restoringProject = false
        saveProject()
        status.text = "Visual adjustments reset. Text, stickers, audio, trims and project media were kept."
    }

    private fun showAudioMixPresets() {
        val presets = arrayOf(
            "Balanced • Original 100%, music 35%, extra tracks 70%",
            "Voice priority • Original 100%, music 18%, extra tracks 45%",
            "Music focus • Original 35%, music 85%, extra tracks 80%",
            "Music only • Original muted, music 90%, extra tracks 75%"
        )
        AlertDialog.Builder(this)
            .setTitle("Choose audio mix preset")
            .setItems(presets) { _, which ->
                when (which) {
                    0 -> {
                        muteOriginalAudio = false
                        originalVolumeInput.setText("1.0")
                        musicVolumeInput.setText("0.35")
                        clipAudioGains.keys.toList().forEach { clipAudioGains[it] = 1f }
                        extraAudioGains.keys.toList().forEach { extraAudioGains[it] = 0.7f }
                    }
                    1 -> {
                        muteOriginalAudio = false
                        originalVolumeInput.setText("1.0")
                        musicVolumeInput.setText("0.18")
                        clipAudioGains.keys.toList().forEach { clipAudioGains[it] = 1f }
                        extraAudioGains.keys.toList().forEach { extraAudioGains[it] = 0.45f }
                    }
                    2 -> {
                        muteOriginalAudio = false
                        originalVolumeInput.setText("0.35")
                        musicVolumeInput.setText("0.85")
                        clipAudioGains.keys.toList().forEach { clipAudioGains[it] = 1f }
                        extraAudioGains.keys.toList().forEach { extraAudioGains[it] = 0.8f }
                    }
                    3 -> {
                        muteOriginalAudio = true
                        originalVolumeInput.setText("0.0")
                        musicVolumeInput.setText("0.9")
                        clipAudioGains.keys.toList().forEach { clipAudioGains[it] = 1f }
                        extraAudioGains.keys.toList().forEach { extraAudioGains[it] = 0.75f }
                    }
                }
                muteOriginalButton.text = if (muteOriginalAudio) "Original audio: OFF" else "Original audio: ON"
                saveProject()
                status.text = "Audio mix preset applied. Fine-tune individual clip and track levels anytime."
                toast("Audio mix preset saved.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun resetAudioMix() {
        restoringProject = true
        originalVolumeInput.setText("1.0")
        musicVolumeInput.setText("0.8")
        clipAudioGainInput.setText("1.0")
        clipAudioGains.clear()
        extraAudioGains.clear()
        extraAudioTracks.forEach { extraAudioGains[it.toString()] = 1f }
        mutedClipKeys.clear()
        muteOriginalAudio = false
        muteOriginalButton.text = "Original audio: ON"
        perClipMuteButton.text = "Selected clip audio: ON"
        restoringProject = false
        saveProject()
        status.text = "Audio mix reset: original clips 100%, background music 80%, extra tracks 100%. Your clips and audio files were kept."
        toast("All audio levels reset to defaults.")
    }

    private fun exportProjectBackup() {
        saveSelectedTrim()
        saveProject()
        val snapshot = JSONObject()
        getSharedPreferences("video_editor_project", MODE_PRIVATE).all.forEach { (key, value) ->
            when (value) {
                is String -> snapshot.put(key, value)
                is Int -> snapshot.put(key, value)
                is Long -> snapshot.put(key, value)
                is Float -> snapshot.put(key, value.toDouble())
                is Boolean -> snapshot.put(key, value)
            }
        }
        val backup = JSONObject()
            .put("format", "smart-video-editor-project")
            .put("version", 1)
            .put("created_at", System.currentTimeMillis())
            .put("project", snapshot)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "SmartVideoEditor_Project_Backup.json")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        pendingProjectBackupJson = backup.toString()
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_PROJECT_BACKUP_EXPORT)
    }

    private fun importProjectBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/json", "application/octet-stream"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_PROJECT_BACKUP_IMPORT)
    }

    private fun importProjectBackupFrom(uri: Uri) {
        val input = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open selected backup.")
        val bytes = input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_PROJECT_BACKUP_BYTES) {
                    throw IllegalArgumentException("Backup is too large (maximum 2 MB).")
                }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        if (root.optString("format") != "smart-video-editor-project" || root.optInt("version", -1) != 1) {
            throw IllegalArgumentException("This is not a supported Smart Video Editor project backup.")
        }
        val snapshot = root.optJSONObject("project")
            ?: throw IllegalArgumentException("Backup project data is missing.")
        if (snapshot.length() > 256) throw IllegalArgumentException("Backup contains too many settings.")
        val editor = getSharedPreferences("video_editor_project", MODE_PRIVATE).edit().clear()
        val keys = snapshot.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!key.matches(Regex("[A-Za-z0-9_]{1,80}"))) {
                throw IllegalArgumentException("Backup contains an invalid setting name.")
            }
            when (val value = snapshot.get(key)) {
                is String -> {
                    if (value.length > MAX_PROJECT_BACKUP_BYTES) throw IllegalArgumentException("A setting is too large.")
                    editor.putString(key, value)
                }
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Double -> {
                    val floatValue = value.toFloat()
                    if (!value.isFinite() || !floatValue.isFinite()) {
                        throw IllegalArgumentException("Backup contains an invalid number.")
                    }
                    editor.putFloat(key, floatValue)
                }
                is Boolean -> editor.putBoolean(key, value)
                else -> throw IllegalArgumentException("Backup contains an unsupported setting value.")
            }
        }
        if (!editor.commit()) throw IllegalStateException("Could not save restored project data.")
        recreate()
        toast("Project backup restored. Re-select any media files whose access is unavailable.")
    }

    private fun saveNamedProject() {
        val nameInput = EditText(this).apply {
            hint = "Project name"
            setSingleLine(true)
            setTextColor(0xFF101827.toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("Save project copy")
            .setMessage("Save the current complete edit as a named project.")
            .setView(nameInput)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val name = nameInput.text.toString().trim().take(48)
                if (name.isBlank()) {
                    toast("Enter a project name.")
                    return@setPositiveButton
                }
                val library = getSharedPreferences("video_editor_named_projects", MODE_PRIVATE)
                val projects = library.getStringSet("names", emptySet())?.toMutableSet() ?: mutableSetOf()
                if (name in projects) {
                    AlertDialog.Builder(this)
                        .setTitle("Replace saved project?")
                        .setMessage("A project named '$name' already exists. Replace its saved contents?")
                        .setNegativeButton("Keep existing", null)
                        .setPositiveButton("Replace") { _, _ -> persistNamedProject(name, projects) }
                        .show()
                } else {
                    persistNamedProject(name, projects)
                }
            }
            .show()
    }

    private fun persistNamedProject(name: String, projects: MutableSet<String>) {
        saveSelectedTrim()
        saveProject()
        val prefs = getSharedPreferences("video_editor_project", MODE_PRIVATE)
        val snapshot = JSONObject()
        prefs.all.forEach { (key, value) ->
            when (value) {
                is String -> snapshot.put(key, value)
                is Int -> snapshot.put(key, value)
                is Long -> snapshot.put(key, value)
                is Float -> snapshot.put(key, value.toDouble())
                is Boolean -> snapshot.put(key, value)
            }
        }
        projects.add(name)
        getSharedPreferences("video_editor_named_projects", MODE_PRIVATE).edit()
            .putStringSet("names", projects)
            .putString("project_$name", snapshot.toString())
            .apply()
        toast("Project '$name' saved.")
    }

    private fun renameNamedProject() {
        val library = getSharedPreferences("video_editor_named_projects", MODE_PRIVATE)
        val names = library.getStringSet("names", emptySet())?.toList()?.sorted().orEmpty()
        if (names.isEmpty()) { toast("No saved projects to rename."); return }
        AlertDialog.Builder(this).setTitle("Choose project to rename").setItems(names.toTypedArray()) { _, which ->
            val oldName = names[which]
            val input = EditText(this).apply { hint = "New project name"; setSingleLine(true); setText(oldName); setTextColor(0xFF101827.toInt()) }
            AlertDialog.Builder(this).setTitle("Rename saved project").setMessage("The saved edit and its contents will be preserved.")
                .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Rename") { _, _ ->
                    val newName = input.text.toString().trim().take(48)
                    if (newName.isBlank()) { toast("Enter a valid project name."); return@setPositiveButton }
                    if (newName == oldName) { toast("Project name is unchanged."); return@setPositiveButton }
                    val current = library.getStringSet("names", emptySet())?.toMutableSet() ?: mutableSetOf()
                    if (newName in current) { toast("A project with that name already exists."); return@setPositiveButton }
                    val raw = library.getString("project_$oldName", null)
                    if (raw.isNullOrBlank()) { toast("Saved project data is unavailable; original name was kept."); return@setPositiveButton }
                    try { JSONObject(raw) } catch (_: Exception) { toast("Saved project data is invalid; original name was kept."); return@setPositiveButton }
                    current.remove(oldName)
                    current.add(newName)
                    library.edit().putStringSet("names", current).putString("project_$newName", raw).remove("project_$oldName").apply()
                    toast("Project renamed to $newName. Saved contents preserved.")
                }.show()
        }.setNegativeButton("Close", null).show()
    }

    private fun duplicateNamedProject() {
        val library = getSharedPreferences("video_editor_named_projects", MODE_PRIVATE)
        val names = library.getStringSet("names", emptySet())?.toList()?.sorted().orEmpty()
        if (names.isEmpty()) {
            toast("Save a named project first, then you can duplicate it.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Choose project to duplicate")
            .setItems(names.toTypedArray()) { _, which ->
                val sourceName = names[which]
                val raw = library.getString("project_$sourceName", null)
                if (raw.isNullOrBlank()) {
                    toast("Saved project data is unavailable.")
                    return@setItems
                }
                val nameInput = EditText(this).apply {
                    hint = "New project name"
                    setSingleLine(true)
                    setTextColor(0xFF101827.toInt())
                }
                AlertDialog.Builder(this)
                    .setTitle("Duplicate saved project")
                    .setMessage("Create an independent saved copy. The original project will remain unchanged.")
                    .setView(nameInput)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Create copy") { _, _ ->
                        val newName = nameInput.text.toString().trim().take(48)
                        if (newName.isBlank()) {
                            toast("Enter a name for the copy.")
                            return@setPositiveButton
                        }
                        val currentNames = library.getStringSet("names", emptySet())?.toMutableSet() ?: mutableSetOf()
                        if (newName in currentNames) {
                            toast("A project with that name already exists. Choose another name.")
                            return@setPositiveButton
                        }
                        try {
                            JSONObject(raw)
                            currentNames.add(newName)
                            library.edit()
                                .putStringSet("names", currentNames)
                                .putString("project_$newName", raw)
                                .apply()
                            toast("Independent copy created: $newName")
                        } catch (_: Exception) {
                            toast("Could not duplicate this saved project.")
                        }
                    }
                    .show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openNamedProject() {
        val library = getSharedPreferences("video_editor_named_projects", MODE_PRIVATE)
        val names = library.getStringSet("names", emptySet())?.toList()?.sorted().orEmpty()
        if (names.isEmpty()) {
            toast("No named projects saved yet.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Open saved project")
            .setItems(names.toTypedArray()) { _, which ->
                val name = names[which]
                val raw = library.getString("project_$name", null)
                if (raw.isNullOrBlank()) {
                    toast("Saved project data is unavailable.")
                    return@setItems
                }
                try {
                    val snapshot = JSONObject(raw)
                    val editor = getSharedPreferences("video_editor_project", MODE_PRIVATE).edit().clear()
                    val keys = snapshot.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        when (val value = snapshot.get(key)) {
                            is String -> editor.putString(key, value)
                            is Int -> editor.putInt(key, value)
                            is Long -> editor.putLong(key, value)
                            is Double -> editor.putFloat(key, value.toFloat())
                            is Boolean -> editor.putBoolean(key, value)
                        }
                    }
                    editor.apply()
                    recreate()
                } catch (_: Exception) {
                    toast("Could not open this saved project.")
                }
            }
            .setNegativeButton("Close", null)
            .setNeutralButton("Delete saved project") { _, _ -> deleteNamedProject(names) }
            .show()
    }

    private fun deleteNamedProject(names: List<String>) {
        if (names.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Delete a saved project")
            .setItems(names.toTypedArray()) { _, which ->
                val name = names[which]
                AlertDialog.Builder(this)
                    .setTitle("Delete '$name'?")
                    .setMessage("This permanently removes this saved project from this device.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ ->
                        val library = getSharedPreferences("video_editor_named_projects", MODE_PRIVATE)
                        val updated = library.getStringSet("names", emptySet())?.toMutableSet() ?: mutableSetOf()
                        updated.remove(name)
                        library.edit().putStringSet("names", updated).remove("project_$name").apply()
                        toast("Saved project '$name' deleted.")
                    }
                    .show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun sectionHeader(caption: String) = TextView(this).apply {
        text = caption
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(0xFF7DD3FC.toInt())
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        setPadding(dp(12), dp(11), dp(12), dp(11))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(0xFF111F32.toInt())
            setStroke(dp(1), 0xFF263F5C.toInt())
        }
    }

    private fun stylePrimaryButton(button: Button) {
        button.setTextColor(0xFF061321.toInt())
        button.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        button.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF67E8F9.toInt(), 0xFF60A5FA.toInt())
        ).apply {
            cornerRadius = dp(14).toFloat()
        }
        button.elevation = dp(4).toFloat()
    }

    private fun label(textValue: String, size: Float, color: Int) = TextView(this).apply {
        text = textValue
        textSize = size
        setTextColor(color)
        setPadding(0, dp(9), 0, dp(9))
        if (size >= 14f) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }

    private fun actionIcon(caption: String): String {
        val key = caption.lowercase()
        return when {
            "trim" in key || "timeline" in key -> "✂️"
            "split" in key -> "🔪"
            "scene cut" in key -> "🎬"
            "crop" in key || "aspect ratio" in key -> "▣"
            "rotate" in key -> "🔄"
            "zoom" in key -> if ("−" in caption || "minus" in key) "🔍−" else "🔍＋"
            "speed" in key -> "⏩"
            "reverse" in key -> "⏪"
            "frame" in key || "precision" in key -> "🎞️"
            "snap" in key -> "🧲"
            "ripple" in key || "delete" in key || "remove" in key || "clear" in key -> "🗑️"
            "volume" in key || "audio" in key || "music" in key || "sound" in key -> "🎵"
            "voice" in key || "record" in key -> "🎙️"
            "fade" in key -> "🌗"
            "mute" in key || "silence" in key -> "🔇"
            "caption" in key || "subtitle" in key || "srt" in key -> "💬"
            "sync" in key -> "🔄"
            "overlap" in key -> "▤"
            "text" in key || "title" in key -> "T"
            "filter" in key || "effect" in key || "visual" in key || "color" in key || "brightness" in key || "blur" in key -> "🎨"
            "sticker" in key || "image" in key || "overlay" in key -> "✨"
            "transition" in key -> "◫"
            "thumbnail" in key -> "🖼️"
            "ken burns" in key || "animation" in key || "devotional" in key -> "🌟"
            "export" in key || "render" in key -> "📤"
            "share" in key -> "📲"
            "cancel" in key -> "✖️"
            "import" in key || "add" in key || "open" in key -> "＋"
            "save" in key || "backup" in key -> "💾"
            "undo" in key -> "↶"
            "redo" in key -> "↷"
            "duplicate" in key || "copy" in key -> "▣"
            "project" in key -> "📁"
            "previous" in key || "next" in key || "move" in key -> "↔"
            "preview" in key || "play" in key -> "▶"
            "information" in key || "info" in key -> "ⓘ"
            "preset" in key || "automation" in key || "smart tasks" in key -> "⚡"
            "reset" in key -> "↺"
            "position" in key || "size" in key || "font" in key -> "📐"
            "apply" in key || "manage" in key || "settings" in key -> "⚙️"
            "on" in key || "off" in key || "show" in key || "hide" in key -> "◉"
            "resolution" in key || "frame rate" in key -> "📺"
            "detect" in key || "check" in key -> "🔎"
            "rename" in key -> "✏️"
            "zoom" in key -> "🔍"
            else -> "⚙️"
        }
    }

    private fun actionButton(caption: String, action: () -> Unit) = Button(this).apply {
        val icon = actionIcon(caption)
        val tileLabel = "$icon\n$caption"
        text = android.text.SpannableString(tileLabel).apply {
            setSpan(android.text.style.RelativeSizeSpan(1.55f), 0, icon.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, icon.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        gravity = android.view.Gravity.CENTER
        textAlignment = android.view.View.TEXT_ALIGNMENT_CENTER
        textSize = 10.5f
        isAllCaps = false
        letterSpacing = 0.005f
        setTextColor(0xFFEAF2FF.toInt())
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        minHeight = dp(68)
        minimumHeight = dp(68)
        setPadding(dp(6), dp(7), dp(6), dp(7))
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(13).toFloat()
            setColor(0xFF1B2A40.toInt())
            setStroke(dp(1), 0xFF314763.toInt())
        }
        elevation = dp(2).toFloat()
        setOnClickListener { action() }
    }

    private fun openVideoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_VIDEOS)
    }

    private fun setAllStickerVisibility(visible: Boolean) {
        if (imageOverlayUris.isEmpty()) {
            toast("Add a sticker image first.")
            return
        }
        imageOverlayUris.forEach { uri ->
            val settings = stickerSettings.getOrPut(uri.toString()) {
                StickerSettings(imageOverlayPosition, imageOverlaySize, overlayOpacityInput.text.toString().toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.9f)
            }
            settings.visible = visible
        }
        saveProject()
        status.text = if (visible) "All sticker layers are visible." else "All sticker layers are hidden."
    }

    private fun removeHiddenStickerLayers() {
        if (imageOverlayUris.isEmpty()) {
            toast("There are no sticker layers to clean up.")
            return
        }
        val hiddenCount = imageOverlayUris.count { uri ->
            !(stickerSettings[uri.toString()]?.visible ?: true)
        }
        if (hiddenCount == 0) {
            toast("There are no hidden sticker layers.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Remove $hiddenCount hidden layer(s)?")
            .setMessage("Only hidden sticker layers will be removed. Visible layers will stay unchanged.")
            .setPositiveButton("Remove hidden") { _, _ ->
                val removedUris = imageOverlayUris.filter { uri ->
                    !(stickerSettings[uri.toString()]?.visible ?: true)
                }.toSet()
                imageOverlayUris.removeAll { it in removedUris }
                removedUris.forEach { uri ->
                    if (uri !in imageOverlayUris) stickerSettings.remove(uri.toString())
                }
                saveProject()
                status.text = "$hiddenCount hidden sticker layer(s) removed. Visible layers kept."
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removeSingleImageOverlay() {
        if (imageOverlayUris.isEmpty()) {
            toast("There are no sticker images to remove.")
            return
        }
        val labels = imageOverlayUris.indices.map { index -> "Sticker ${index + 1}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose a sticker to remove")
            .setItems(labels) { dialog, which ->
                if (which in imageOverlayUris.indices) {
                    val removed = imageOverlayUris.removeAt(which)
                    // Duplicate layers share URI-keyed settings; keep them until the last copy is removed.
                    if (removed !in imageOverlayUris) {
                        stickerSettings.remove(removed.toString())
                    }
                    saveProject()
                    status.text = "Sticker ${which + 1} removed. Other stickers are kept."
                }
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun editStickerSettings() {
        if (imageOverlayUris.isEmpty()) { toast("Add a sticker image first."); return }
        val labels = imageOverlayUris.mapIndexed { index, uri ->
            val v = stickerSettings.getOrPut(uri.toString()) { StickerSettings(imageOverlayPosition, imageOverlaySize, overlayOpacityInput.text.toString().toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.9f) }
            "Layer ${index + 1}/${imageOverlayUris.size} • ${if (v.visible) "VISIBLE" else "HIDDEN"} • ${listOf("Top-left", "Top-right", "Bottom-left", "Bottom-right")[v.position]} • ${listOf("Small", "Medium", "Large")[v.size]} • ${(v.opacity * 100).roundToInt()}%"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Choose sticker to edit").setItems(labels) { dialog, which ->
            if (which in imageOverlayUris.indices) showStickerSettings(imageOverlayUris[which], which)
            dialog.dismiss()
        }.setNegativeButton("Cancel", null).show()
    }

    private fun showStickerSettings(uri: Uri, requestedLayerIndex: Int = imageOverlayUris.indexOf(uri)) {
        val v = stickerSettings.getOrPut(uri.toString()) { StickerSettings(imageOverlayPosition, imageOverlaySize, overlayOpacityInput.text.toString().toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.9f) }
        val layerIndex = requestedLayerIndex.takeIf { it in imageOverlayUris.indices && imageOverlayUris[it] == uri } ?: imageOverlayUris.indexOf(uri)
        val choices = arrayOf("Visibility: ${if (v.visible) "Shown" else "Hidden"}", "Size: ${listOf("Small", "Medium", "Large")[v.size]}", "Position: ${listOf("Top-left", "Top-right", "Bottom-left", "Bottom-right")[v.position]}", "Opacity: ${(v.opacity * 100).roundToInt()}%", "Reset sticker settings", "Duplicate sticker", "Move layer earlier", "Move layer later")
        AlertDialog.Builder(this).setTitle("Layer ${if (layerIndex >= 0) layerIndex + 1 else "?"} of ${imageOverlayUris.size} • ${if (v.visible) "VISIBLE" else "HIDDEN"}").setItems(choices) { dialog, which ->
            dialog.dismiss()
            when (which) {
                0 -> { v.visible = !v.visible; saveProject(); status.text = if (v.visible) "Sticker shown." else "Sticker hidden."; showStickerSettings(uri, layerIndex) }
                1 -> AlertDialog.Builder(this).setTitle("Sticker size").setSingleChoiceItems(arrayOf("Small", "Medium", "Large"), v.size) { d, n -> v.size = n; saveProject(); d.dismiss(); showStickerSettings(uri, layerIndex) }.setNegativeButton("Cancel", null).show()
                2 -> AlertDialog.Builder(this).setTitle("Sticker position").setSingleChoiceItems(arrayOf("Top-left", "Top-right", "Bottom-left", "Bottom-right"), v.position) { d, n -> v.position = n; saveProject(); d.dismiss(); showStickerSettings(uri) }.setNegativeButton("Cancel", null).show()
                3 -> {
                    val input = EditText(this).apply { hint = "0 to 100"; inputType = 2; setText((v.opacity * 100).roundToInt().toString()) }
                    AlertDialog.Builder(this).setTitle("Sticker opacity (%)").setView(input).setPositiveButton("Save") { _, _ ->
                        val n = input.text.toString().toIntOrNull()
                        if (n == null || n !in 0..100) toast("Enter a value from 0 to 100.") else { v.opacity = n / 100f; saveProject(); showStickerSettings(uri) }
                    }.setNegativeButton("Cancel", null).show()
                }
                4 -> {
                    v.position = imageOverlayPosition
                    v.size = imageOverlaySize
                    v.opacity = 0.9f
                    v.visible = true
                    saveProject()
                    toast("Sticker settings reset.")
                    showStickerSettings(uri, layerIndex)
                }
                5 -> {
                    if (imageOverlayUris.size >= 8) {
                        toast("Maximum 8 image stickers allowed.")
                    } else {
                        imageOverlayUris.add(uri)
                        saveProject()
                        toast("Sticker duplicated. Copies share the same appearance settings.")
                    }
                }
                6 -> {
                    if (layerIndex > 0) {
                        java.util.Collections.swap(imageOverlayUris, layerIndex, layerIndex - 1)
                        saveProject()
                        toast("Sticker layer moved earlier.")
                    } else toast("This sticker is already the first layer.")
                }
                7 -> {
                    if (layerIndex >= 0 && layerIndex < imageOverlayUris.lastIndex) {
                        java.util.Collections.swap(imageOverlayUris, layerIndex, layerIndex + 1)
                        saveProject()
                        toast("Sticker layer moved later.")
                    } else toast("This sticker is already the last layer.")
                }
            }
        }.setPositiveButton("Done", null).show()
    }

    private fun openImagePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_IMAGE)
    }

    private fun openMusicPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_MUSIC)
    }

    private fun toggleVoiceoverRecording() {
        if (isVoiceRecording) {
            stopVoiceoverRecording()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), REQUEST_MICROPHONE)
            status.text = "Microphone permission is required to record a voice-over."
            return
        }
        startVoiceoverRecording()
    }

    private fun startVoiceoverRecording() {
        val file = File(filesDir, "voiceover_" + System.currentTimeMillis() + ".m4a")
        val recorder = try {
            @Suppress("DEPRECATION")
            MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128000)
                setAudioSamplingRate(44100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
        } catch (error: Exception) {
            runCatching { file.delete() }
            status.text = "Voice-over could not start: " + (error.message ?: "microphone unavailable")
            toast("Voice-over recording failed to start.")
            return
        }
        voiceRecorder = recorder
        voiceRecordingFile = file
        isVoiceRecording = true
        voiceoverButton.text = "■ Stop voice-over recording"
        status.text = "Recording voice-over… Speak clearly, then tap Stop."
    }

    private fun stopVoiceoverRecording() {
        val recorder = voiceRecorder
        voiceRecorder = null
        isVoiceRecording = false
        voiceoverButton.text = "● Record voice-over"
        val file = voiceRecordingFile
        voiceRecordingFile = null
        val valid = try {
            recorder?.stop()
            true
        } catch (_: RuntimeException) {
            false
        } finally {
            runCatching { recorder?.reset() }
            runCatching { recorder?.release() }
        }
        if (!valid || file == null || !file.exists() || file.length() < 1024L) {
            file?.let { runCatching { it.delete() } }
            status.text = "Voice-over was too short or recording failed. Try again."
            toast("No usable voice-over was saved.")
            return
        }
        val uri = Uri.fromFile(file)
        if (uri !in extraAudioTracks) {
            extraAudioTracks.add(uri)
            extraAudioGains[uri.toString()] = 1f
            refreshAudioTrackCount()
        }
        saveProject()
        status.text = "Voice-over saved and added as an audio track. It starts at the beginning of the export."
        toast("Voice-over added to the audio timeline.")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MICROPHONE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceoverRecording()
            } else {
                toast("Microphone permission denied. Voice-over recording is unavailable.")
            }
        }
        if (requestCode == REQUEST_AI_MICROPHONE) {
            val languageTag = pendingAiLanguageTag
            pendingAiLanguageTag = null
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED && languageTag != null) {
                val fallback = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your subtitle")
                }
                launchAiSpeechRecognition(languageTag, fallback)
            } else {
                toast("Microphone permission denied. AI captions cannot listen without it.")
            }
        }
    }

    private fun startFreeAiCaption() {
        if (clipKeys.getOrNull(selectedClipIndex) == null) {
            toast("Select a video clip before creating AI captions.")
            return
        }
        val languages = arrayOf("Hindi", "English (India)", "Odia")
        val languageTags = arrayOf("hi-IN", "en-IN", "or-IN")
        AlertDialog.Builder(this)
            .setTitle("Free AI voice captions")
            .setMessage("Speak the subtitle aloud. The phone's speech-recognition service converts your speech to text. Offline support and language availability depend on your device.")
            .setItems(languages) { _, which ->
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTags[which])
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTags[which])
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your subtitle")
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                pendingAiLanguageTag = languageTags[which]
                if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), REQUEST_AI_MICROPHONE)
                    status.text = "Microphone permission is needed for free speech-to-text."
                } else {
                    launchAiSpeechRecognition(languageTags[which], intent)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun launchAiSpeechRecognition(languageTag: String, fallbackIntent: Intent? = null) {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val onDeviceAvailable = runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(this) }.getOrDefault(false)
            if (onDeviceAvailable) {
                try {
                    aiSpeechRecognizer?.destroy()
                    aiSpeechRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this).apply {
                        setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) { status.text = "On-device AI listening… Speak now." }
                            override fun onBeginningOfSpeech() { status.text = "Listening to your speech…" }
                            override fun onRmsChanged(rmsdB: Float) {}
                            override fun onBufferReceived(buffer: ByteArray?) {}
                            override fun onEndOfSpeech() { status.text = "Processing speech on this device…" }
                            override fun onError(error: Int) {
                                aiSpeechRecognizer?.destroy()
                                aiSpeechRecognizer = null
                                launchStandardAiSpeechFallback(fallbackIntent, "On-device recognition error ($error).")
                            }
                            override fun onResults(results: Bundle?) {
                                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                                saveAiCaptionText(spoken)
                                aiSpeechRecognizer?.destroy()
                                aiSpeechRecognizer = null
                            }
                            override fun onPartialResults(partialResults: Bundle?) {}
                            override fun onEvent(eventType: Int, params: Bundle?) {}
                        })
                        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        }
                        startListening(request)
                    }
                    status.text = "Starting on-device AI speech recognition…"
                    return
                } catch (error: Exception) {
                    aiSpeechRecognizer?.destroy()
                    aiSpeechRecognizer = null
                    launchStandardAiSpeechFallback(fallbackIntent, "On-device speech recognition unavailable: " + (error.message ?: "unknown error")) 
                    return
                }
            }
        }
        if (fallbackIntent != null) {
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(fallbackIntent, REQUEST_AI_CAPTION)
                status.text = "Device offline model unavailable. Using the phone's speech service; offline mode requested."
            } catch (_: android.content.ActivityNotFoundException) {
                toast("No speech-recognition service is available on this device.")
            } catch (error: Exception) {
                toast("Could not start speech recognition: " + (error.message ?: "unknown error"))
            }
        } else {
            toast("On-device speech recognition is not available on this Android version.")
        }
    }

    private fun launchStandardAiSpeechFallback(fallbackIntent: Intent?, reason: String) {
        if (fallbackIntent == null) {
            status.text = reason + " No fallback speech service was supplied."
            toast("On-device speech recognition failed. Please try again.")
            return
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(fallbackIntent, REQUEST_AI_CAPTION)
            status.text = reason + " Switching to the phone's speech service; offline mode is requested."
        } catch (_: android.content.ActivityNotFoundException) {
            status.text = reason + " No speech-recognition service is installed."
            toast("No speech-recognition service is available on this device.")
        } catch (error: Exception) {
            status.text = reason
            toast("Could not start speech recognition: " + (error.message ?: "unknown error"))
        }
    }

    private fun saveAiCaptionText(spokenTextValue: String) {
        val key = clipKeys.getOrNull(selectedClipIndex) ?: return
        val spokenText = spokenTextValue.trim()
        if (spokenText.isBlank()) {
            toast("No speech was recognized. Please try again.")
            return
        }
        val startMs = (player?.currentPosition ?: 0L).coerceAtLeast(0L)
        // Estimate a readable display time from word count rather than raw character count.
        // Keep captions from running into the next existing caption on this clip.
        val wordCount = spokenText.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
        var durationMs = ((wordCount / 2.8) * 1000.0 + 350.0).toLong().coerceIn(1200L, 8000L)
        val nextCaptionStartMs = timedCaptions
            .asSequence()
            .filter { it.clipKey == key && it.startUs > startMs * 1000L }
            .minOfOrNull { it.startUs / 1000L }
        if (nextCaptionStartMs != null) {
            val availableMs = nextCaptionStartMs - startMs
            if (availableMs > 0L) durationMs = minOf(durationMs, availableMs.coerceAtLeast(700L))
        }
        val endMs = startMs + durationMs
        timedCaptions.add(CaptionSegment(key, spokenText, startMs * 1000L, endMs * 1000L))
        timedCaptions.sortBy { it.startUs }
        saveProject()
        status.text = "AI caption added • " + String.format(Locale.US, "%.2f", startMs / 1000.0) + "s–" + String.format(Locale.US, "%.2f", endMs / 1000.0) + "s. Review timing before export."
        toast("AI caption added with estimated reading time.")
    }

    private fun saveRecognizedCaption(data: Intent) {
        val spokenText = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        saveAiCaptionText(spokenText)
    }

    private fun addTimedCaption() {
        val selectedKey = clipKeys.getOrNull(selectedClipIndex)
        if (selectedKey == null) { toast("Select a video clip before adding a subtitle."); return }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        val captionText = EditText(this).apply { hint = "Subtitle text"; setTextColor(0xFF101827.toInt()) }
        val startSeconds = EditText(this).apply { hint = "Start time (seconds)"; setText("0"); inputType = 8194; setTextColor(0xFF101827.toInt()) }
        val endSeconds = EditText(this).apply { hint = "End time (seconds)"; setText("5"); inputType = 8194; setTextColor(0xFF101827.toInt()) }
        panel.addView(captionText); panel.addView(startSeconds); panel.addView(endSeconds)
        AlertDialog.Builder(this).setTitle("Add subtitle • Clip ${selectedClipIndex + 1}").setMessage("Start and end times are relative to this selected clip.").setView(panel).setNegativeButton("Cancel", null)
            .setPositiveButton("Add") { _, _ ->
                val textValue = captionText.text.toString().trim()
                val start = startSeconds.text.toString().toDoubleOrNull()
                val end = endSeconds.text.toString().toDoubleOrNull()
                if (textValue.isBlank() || start == null || end == null || start < 0.0 || end <= start || end > 86400.0) {
                    toast("Enter subtitle text and a valid start/end time."); return@setPositiveButton
                }
                timedCaptions.add(CaptionSegment(selectedKey, textValue, (start * 1_000_000).toLong(), (end * 1_000_000).toLong()))
                timedCaptions.sortBy { it.startUs }
                saveProject()
                toast("Timed subtitle added for export.")
            }.show()
    }

    private fun openSrtImportPicker() {
        if (clipKeys.getOrNull(selectedClipIndex) == null) {
            toast("Select a video clip before importing subtitles.")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/x-subrip"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/x-subrip", "text/plain", "application/octet-stream"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_SRT_IMPORT)
    }

    private fun openSrtZipImportPicker() {
        if (videoClips.isEmpty()) { toast("Add video clips first."); return }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_SRT_ZIP_IMPORT)
    }

    private fun openSrtExportPicker() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) { toast("Select a video clip first."); return }
        val selected = timedCaptions.filter { it.clipKey == key }.sortedBy { it.startUs }
        if (selected.isEmpty()) { toast("No subtitles exist for the selected clip."); return }
        val srt = selected.mapIndexed { index, item ->
            "${index + 1}\n${formatSrtTime(item.startUs)} --> ${formatSrtTime(item.endUs)}\n${item.text}"
        }.joinToString("\n\n") + "\n"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/x-subrip"
            putExtra(Intent.EXTRA_TITLE, "SmartVideoEditor_Clip${selectedClipIndex + 1}.srt")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        pendingSrtExport = srt
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_SRT_EXPORT)
    }

    private var pendingSrtExport: String? = null
    private var pendingSrtZipEntries: LinkedHashMap<String, String>? = null

    private fun openAllSrtZipPicker() {
        val entries = linkedMapOf<String, String>()
        videoClips.indices.forEach { clipIndex ->
            val key = clipKeys.getOrNull(clipIndex) ?: return@forEach
            val captions = timedCaptions.filter { it.clipKey == key }.sortedBy { it.startUs }
            if (captions.isNotEmpty()) {
                val content = captions.mapIndexed { index, item ->
                    "${index + 1}\n${formatSrtTime(item.startUs)} --> ${formatSrtTime(item.endUs)}\n${item.text}"
                }.joinToString("\n\n") + "\n"
                entries["Clip_${String.format(Locale.US, "%02d", clipIndex + 1)}.srt"] = content
            }
        }
        if (entries.isEmpty()) {
            toast("No subtitles found in any video clip.")
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "SmartVideoEditor_All_Clip_Subtitles.zip")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        pendingSrtZipEntries = LinkedHashMap(entries)
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_SRT_ZIP_EXPORT)
    }


    private var aiSpeechRecognizer: SpeechRecognizer? = null
    private var pendingAiLanguageTag: String? = null

    private fun formatSrtTime(timeUs: Long): String {
        val totalMs = (timeUs / 1000L).coerceAtLeast(0L)
        val hours = totalMs / 3_600_000L
        val minutes = (totalMs / 60_000L) % 60L
        val seconds = (totalMs / 1000L) % 60L
        val millis = totalMs % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    private fun parseSrtTime(value: String): Long? {
        val match = Regex("""^(\d{2}):(\d{2}):(\d{2})[,\.](\d{1,3})$""").matchEntire(value.trim()) ?: return null
        val h = match.groupValues[1].toLongOrNull() ?: return null
        val m = match.groupValues[2].toLongOrNull() ?: return null
        val s = match.groupValues[3].toLongOrNull() ?: return null
        val ms = match.groupValues[4].padEnd(3, '0').take(3).toLongOrNull() ?: return null
        if (m > 59 || s > 59) return null
        return (((h * 60 + m) * 60 + s) * 1000 + ms) * 1000L
    }

    private fun parseSrtContent(source: String, key: String): List<CaptionSegment> {
        val blocks = source.replace("\r", "").trim().split(Regex("\\n\\s*\\n"))
        val parsed = mutableListOf<CaptionSegment>()
        blocks.forEach { block ->
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            val timingIndex = lines.indexOfFirst { it.contains("-->") }
            if (timingIndex < 0 || timingIndex + 1 >= lines.size) return@forEach
            val times = lines[timingIndex].split("-->")
            if (times.size != 2) return@forEach
            val start = parseSrtTime(times[0].trim().substringBefore(" "))
            val end = parseSrtTime(times[1].trim().substringBefore(" "))
            val textValue = lines.drop(timingIndex + 1).joinToString("\n").trim()
            if (start != null && end != null && end > start && textValue.isNotBlank()) parsed.add(CaptionSegment(key, textValue, start, end))
        }
        return parsed.sortedBy { it.startUs }
    }

    private fun importSrt(uri: Uri) {
        val key = clipKeys.getOrNull(selectedClipIndex) ?: return
        val source = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: throw IllegalStateException("Cannot read selected subtitle file")
        val parsed = parseSrtContent(source, key)
        if (parsed.isEmpty()) throw IllegalArgumentException("No valid SRT subtitle entries were found")
        timedCaptions.removeAll { it.clipKey == key }
        timedCaptions.addAll(parsed)
        saveProject()
        status.text = parsed.size.toString() + " SRT subtitle(s) imported for clip " + (selectedClipIndex + 1) + "."
        toast("SRT subtitles imported.")
    }
    private fun importSrtZip(uri: Uri) {
        val imported = linkedMapOf<String, List<CaptionSegment>>()
        val assignedKeys = mutableSetOf<String>()
        val maxSrtBytes = 2 * 1024 * 1024
        val maxTotalSrtBytes = 20 * 1024 * 1024
        val maxExpandedZipBytes = 25 * 1024 * 1024
        val maxEntries = 150
        var totalSrtBytes = 0
        var totalExpandedBytes = 0
        var entryCount = 0
        var fallbackIndex = 0
        val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot read subtitle ZIP")
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > maxEntries) throw IllegalArgumentException("ZIP contains too many entries (maximum 150).")
                val isSrt = !entry.isDirectory && entry.name.lowercase(Locale.US).endsWith(".srt")
                val output = if (isSrt) ByteArrayOutputStream() else null
                val buffer = ByteArray(8192)
                var entryBytes = 0
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    entryBytes += read
                    totalExpandedBytes += read
                    if (totalExpandedBytes > maxExpandedZipBytes) {
                        throw IllegalArgumentException("ZIP expands beyond 25 MB. Remove unnecessary files and try again.")
                    }
                    if (isSrt) {
                        totalSrtBytes += read
                        if (entryBytes > maxSrtBytes || totalSrtBytes > maxTotalSrtBytes) {
                            throw IllegalArgumentException("Subtitle ZIP is too large. Each SRT must be under 2 MB and total SRT data under 20 MB.")
                        }
                        output?.write(buffer, 0, read)
                    }
                }
                if (isSrt) {
                    val content = output!!.toByteArray().toString(Charsets.UTF_8)
                    val number = Regex("(?i)clip[_ -]?(\\d+)").find(entry.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    val index = if (number != null) number - 1 else fallbackIndex++
                    val key = clipKeys.getOrNull(index)
                    if (key != null) {
                        if (!assignedKeys.add(key)) {
                            throw IllegalArgumentException("ZIP maps more than one SRT file to Clip " + (index + 1) + ". Keep one SRT per clip.")
                        }
                        val parsed = parseSrtContent(content, key)
                        if (parsed.isNotEmpty()) imported[key] = parsed
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (imported.isEmpty()) throw IllegalArgumentException("No valid SRT files matched this timeline. Expected names such as Clip_01.srt.")
        // Apply only after the complete ZIP has passed validation; existing captions remain intact on failure.
        imported.forEach { (key, captions) ->
            timedCaptions.removeAll { it.clipKey == key }
            timedCaptions.addAll(captions)
        }
        saveProject()
        val count = imported.values.sumOf { it.size }
        status.text = "Imported " + count + " subtitles across " + imported.size + " clips."
        toast("Subtitle ZIP imported for " + imported.size + " clips.")
    }
    private fun shiftSelectedClipSubtitles() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) { toast("Select a video clip first."); return }
        val count = timedCaptions.count { it.clipKey == key }
        if (count == 0) { toast("No subtitles exist for the selected clip."); return }
        val choices = arrayOf("Earlier by 1.0 second", "Earlier by 0.5 second", "Later by 0.5 second", "Later by 1.0 second")
        val shiftsUs = longArrayOf(-1_000_000L, -500_000L, 500_000L, 1_000_000L)
        AlertDialog.Builder(this).setTitle("Sync Clip ${selectedClipIndex + 1} subtitles")
            .setItems(choices) { _, which ->
                if (which !in shiftsUs.indices) return@setItems
                val shift = shiftsUs[which]
                val updated = timedCaptions.map { item ->
                    if (item.clipKey != key) item else {
                        val newStart = (item.startUs + shift).coerceAtLeast(0L)
                        val duration = (item.endUs - item.startUs).coerceAtLeast(1L)
                        item.copy(startUs = newStart, endUs = newStart + duration)
                    }
                }
                timedCaptions.clear()
                timedCaptions.addAll(updated.sortedBy { it.startUs })
                saveProject()
                status.text = "$count subtitle(s) shifted by ${if (shift < 0) "−" else "+"}${kotlin.math.abs(shift) / 1_000_000.0}s on Clip ${selectedClipIndex + 1}."
                toast("Subtitle timing synchronized.")
            }.show()
    }
    private fun checkSubtitleOverlaps() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) { toast("Select a video clip first."); return }
        val ordered = timedCaptions.filter { it.clipKey == key }.sortedBy { it.startUs }
        if (ordered.size < 2) { toast("Add at least two subtitles to check timing."); return }
        val overlaps = ordered.zipWithNext().filter { (first, second) -> second.startUs < first.endUs }
        if (overlaps.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Subtitle timing check")
                .setMessage("No overlapping subtitles found on Clip ${selectedClipIndex + 1}.")
                .setPositiveButton("OK", null).show()
            return
        }
        val details = overlaps.take(8).joinToString("\n") { (first, second) ->
            "• ${first.startUs / 1_000_000.0}s–${first.endUs / 1_000_000.0}s overlaps next at ${second.startUs / 1_000_000.0}s"
        }
        val safeCount = overlaps.count { (first, second) -> second.startUs - first.startUs >= 300_000L }
        val message = "${overlaps.size} overlap(s) found on Clip ${selectedClipIndex + 1}.\n\n$details" +
            (if (overlaps.size > 8) "\n…and ${overlaps.size - 8} more." else "") +
            "\n\nAuto-fix will shorten the earlier subtitle to the next subtitle start. Cases that would leave under 0.3 seconds are skipped."
        val dialog = AlertDialog.Builder(this).setTitle("Subtitle overlap check")
            .setMessage(message).setNegativeButton("Close", null)
        if (safeCount > 0) dialog.setPositiveButton("Fix $safeCount safely") { _, _ ->
            val fixes = mutableMapOf<CaptionSegment, CaptionSegment>()
            ordered.zipWithNext().forEach { (first, second) ->
                if (second.startUs < first.endUs && second.startUs - first.startUs >= 300_000L) {
                    fixes[first] = first.copy(endUs = second.startUs)
                }
            }
            if (fixes.isNotEmpty()) {
                val updated = timedCaptions.map { fixes[it] ?: it }
                timedCaptions.clear()
                timedCaptions.addAll(updated)
                saveProject()
                status.text = "${fixes.size} subtitle overlap(s) corrected. Review timing before export."
                toast("${fixes.size} overlap(s) corrected; unsafe cases were left unchanged.")
            }
        }
        dialog.show()
    }

    private fun manageTimedCaptions() {
        if (timedCaptions.isEmpty()) { toast("No timed subtitles yet."); return }
        val entries = timedCaptions.mapIndexed { index, item ->
            "Clip " + ((clipKeys.indexOf(item.clipKey) + 1).coerceAtLeast(1)) + " • " + (item.startUs / 1_000_000.0) + "s–" + (item.endUs / 1_000_000.0) + "s • " + item.text
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Timed subtitles • select to edit")
            .setItems(entries) { _, which ->
                if (which !in timedCaptions.indices) return@setItems
                val item = timedCaptions[which]
                val actions = arrayOf("Edit text and timing", "Copy to another clip", "Remove subtitle")
                AlertDialog.Builder(this).setTitle("Subtitle ${which + 1}")
                    .setItems(actions) { _, action ->
                        if (action == 0) {
                            val panel = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(20), dp(8), dp(20), dp(4))
                            }
                            val captionText = EditText(this).apply {
                                hint = "Subtitle text"
                                setText(item.text)
                                setTextColor(0xFF101827.toInt())
                            }
                            val startSeconds = EditText(this).apply {
                                hint = "Start time (seconds)"
                                setText((item.startUs / 1_000_000.0).toString())
                                inputType = 8194
                                setTextColor(0xFF101827.toInt())
                            }
                            val endSeconds = EditText(this).apply {
                                hint = "End time (seconds)"
                                setText((item.endUs / 1_000_000.0).toString())
                                inputType = 8194
                                setTextColor(0xFF101827.toInt())
                            }
                            panel.addView(captionText)
                            panel.addView(startSeconds)
                            panel.addView(endSeconds)
                            AlertDialog.Builder(this).setTitle("Edit subtitle")
                                .setMessage("Timing is relative to the original selected clip.")
                                .setView(panel)
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Save") { _, _ ->
                                    val textValue = captionText.text.toString().trim()
                                    val start = startSeconds.text.toString().toDoubleOrNull()
                                    val end = endSeconds.text.toString().toDoubleOrNull()
                                    if (textValue.isBlank() || start == null || end == null ||
                                        !start.isFinite() || !end.isFinite() || start < 0.0 ||
                                        end <= start || end > 86400.0) {
                                        toast("Enter subtitle text and valid start/end times.")
                                        return@setPositiveButton
                                    }
                                    timedCaptions[which] = CaptionSegment(
                                        item.clipKey, textValue,
                                        (start * 1_000_000).toLong(),
                                        (end * 1_000_000).toLong()
                                    )
                                    timedCaptions.sortBy { it.startUs }
                                    saveProject()
                                    status.text = "Subtitle text and timing updated."
                                    toast("Subtitle updated.")
                                }.show()
                        } else if (action == 1) {
                            val targets = clipKeys.indices.filter { clipKeys[it] != item.clipKey }
                            if (targets.isEmpty()) {
                                toast("Add another video clip before copying this subtitle.")
                                return@setItems
                            }
                            val labels = targets.map { "Clip " + (it + 1) }.toTypedArray()
                            AlertDialog.Builder(this).setTitle("Copy subtitle to which clip?")
                                .setItems(labels) { _, targetChoice ->
                                    val targetIndex = targets.getOrNull(targetChoice) ?: return@setItems
                                    timedCaptions.add(CaptionSegment(clipKeys[targetIndex], item.text, item.startUs, item.endUs))
                                    saveProject()
                                    status.text = "Subtitle copied to clip " + (targetIndex + 1) + "."
                                    toast("Subtitle copied.")
                                }.setNegativeButton("Cancel", null).show()
                        } else if (action == 2) {
                            AlertDialog.Builder(this).setTitle("Remove subtitle?")
                                .setMessage("This subtitle will be removed from the project.")
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Remove") { _, _ ->
                                    if (which in timedCaptions.indices) {
                                        timedCaptions.removeAt(which)
                                        saveProject()
                                        toast("Subtitle removed.")
                                    }
                                }.show()
                        }
                    }.setNegativeButton("Close", null).show()
            }.setNegativeButton("Close", null).show()
    }

    private fun clearAllTimedCaptions() {
        if (timedCaptions.isEmpty()) {
            toast("No subtitles to clear.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Clear all subtitles?")
            .setMessage("This removes all timed subtitles from every clip in this project. This cannot be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear all") { _, _ ->
                val removed = timedCaptions.size
                timedCaptions.clear()
                saveProject()
                status.text = "Removed $removed timed subtitle(s) from this project."
                toast("All subtitles cleared.")
            }
            .show()
    }

    private fun openExtraAudioPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_AUDIO_TRACKS)
    }

    private fun refreshAudioTrackCount() {
        if (::audioTracksManageButton.isInitialized) {
            audioTracksManageButton.text = "Manage audio tracks (${extraAudioTracks.size})"
        }
    }

    private fun manageExtraAudioTracks() {
        if (extraAudioTracks.isEmpty()) { toast("No extra audio tracks added yet."); return }
        val labels = extraAudioTracks.mapIndexed { index, uri ->
            val gain = extraAudioGains[uri.toString()] ?: 1f
            "Track ${index + 1} • ${uri.lastPathSegment ?: "Audio"} • ${(gain * 100).toInt()}%"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Audio / SFX track settings")
            .setItems(labels) { dialog, which ->
                if (which in extraAudioTracks.indices) {
                    val uri = extraAudioTracks[which]
                    val options = arrayOf("Set track volume", "Remove this track")
                    AlertDialog.Builder(this).setTitle("Track ${which + 1}")
                        .setItems(options) { _, action ->
                            if (action == 0) {
                                val input = EditText(this).apply {
                                    hint = "Volume 0.0 to 1.0"
                                    inputType = 8194
                                    setSingleLine(true)
                                    setText((extraAudioGains[uri.toString()] ?: 1f).toString())
                                }
                                AlertDialog.Builder(this).setTitle("Track volume")
                                    .setMessage("0.0 = mute, 1.0 = full volume")
                                    .setView(input)
                                    .setNegativeButton("Cancel", null)
                                    .setPositiveButton("Save") { _, _ ->
                                        val gain = input.text.toString().toFloatOrNull()
                                        if (gain == null || gain !in 0f..1f) {
                                            toast("Enter a volume from 0.0 to 1.0.")
                                        } else {
                                            extraAudioGains[uri.toString()] = gain
                                            saveProject()
                                            status.text = "Track ${which + 1} volume saved: ${(gain * 100).toInt()}%."
                                        }
                                    }.show()
                            } else {
                                extraAudioTracks.remove(uri)
                                extraAudioGains.remove(uri.toString())
                                refreshAudioTrackCount()
                                saveProject()
                                status.text = "Audio track removed. ${extraAudioTracks.size} extra track(s) remain."
                            }
                        }.setNegativeButton("Cancel", null).show()
                }
                dialog.dismiss()
            }.setNegativeButton("Close", null).show()
    }

    @Deprecated("Deprecated by Android; kept for compatibility with the minimum SDK")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_PROJECT_BACKUP_EXPORT -> {
                val uri = data.data ?: return
                val backup = pendingProjectBackupJson
                pendingProjectBackupJson = null
                if (backup != null) {
                    try {
                        contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(backup) }
                            ?: throw IllegalStateException("Cannot create backup file.")
                        toast("Project backup exported successfully.")
                    } catch (error: Exception) {
                        toast("Backup export failed: " + (error.message ?: "storage error"))
                    }
                }
            }
            REQUEST_PROJECT_BACKUP_IMPORT -> {
                val uri = data.data ?: return
                try {
                    importProjectBackupFrom(uri)
                } catch (error: Exception) {
                    toast("Backup import failed: " + (error.message ?: "invalid backup"))
                }
            }
            REQUEST_AI_CAPTION -> {
                saveRecognizedCaption(data)
            }
            REQUEST_VIDEOS -> {
                // Keep picker/import failures visible instead of letting a provider exception
                // terminate the editor Activity.
                try {
                    val selectedUris = linkedSetOf<Uri>()
                    data.clipData?.let { clips ->
                        for (index in 0 until clips.itemCount) {
                            clips.getItemAt(index).uri?.let { selectedUris.add(it) }
                        }
                    }
                    data.data?.let { selectedUris.add(it) }

                    var skippedUnreadable = 0
                    var persistPermissionWarning = false
                    val readableUris = selectedUris.filter { uri ->
                        val hasPersistableReadGrant =
                            (data.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0 &&
                            (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
                        if (hasPersistableReadGrant) {
                            try {
                                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            } catch (_: Exception) {
                                persistPermissionWarning = true
                            }
                        } else {
                            persistPermissionWarning = true
                        }
                        val readable = canReadMediaUri(uri)
                        if (!readable) skippedUnreadable++
                        readable
                    }

                    while (clipKeys.size > videoClips.size) clipKeys.removeAt(clipKeys.lastIndex)
                    while (clipKeys.size < videoClips.size) clipKeys.add(UUID.randomUUID().toString())

                    val newUris = readableUris.filterNot { it in videoClips }
                    var previousTrimWasInvalid = false
                    if (newUris.isNotEmpty()) {
                        // A malformed unsaved trim field must not prevent adding another video.
                        // saveSelectedTrim leaves the last valid stored trim untouched on failure.
                        previousTrimWasInvalid = !saveSelectedTrim()
                        pushHistory()
                        newUris.forEach { uri ->
                            videoClips.add(uri)
                            clipKeys.add(UUID.randomUUID().toString())
                        }
                        selectedClipIndex = videoClips.lastIndex
                        loadSelectedTrim()
                        saveProject()
                        refreshClipList()
                        // Import must not initialize a hardware decoder automatically. The user can
                        // open preview by tapping the imported clip after the timeline is stable.
                        player?.stop()
                        player?.clearMediaItems()
                    } else {
                        refreshClipList()
                    }

                    val warning = buildList {
                        if (skippedUnreadable > 0) add("$skippedUnreadable unreadable")
                        if (persistPermissionWarning && newUris.isNotEmpty()) add("reopen may be needed if access expires")
                    }.joinToString("; ")
                    status.text = when {
                        selectedUris.isEmpty() -> "No video URI was returned by the file picker. Try selecting the video again."
                        newUris.isEmpty() && skippedUnreadable > 0 ->
                            "Video access failed: $skippedUnreadable selected file(s) could not be opened. Choose a local video from device storage."
                        newUris.isEmpty() ->
                            "Selected video is already in the timeline. Total clips: ${videoClips.size}."
                        else ->
                            "${newUris.size} video clip(s) added to timeline. Total clips: ${videoClips.size}." +
                                if (warning.isNotEmpty()) " Warning: $warning." else ""
                    }
                    if (previousTrimWasInvalid && newUris.isNotEmpty()) {
                        status.text = "Video added. Previous unsaved trim text was discarded; last saved trim was kept."
                    }
                } catch (error: Exception) {
                    val detail = error.message?.take(140) ?: error.javaClass.simpleName
                    status.text = "Video import failed safely: $detail. Existing timeline was kept where possible."
                    Toast.makeText(this, status.text, Toast.LENGTH_LONG).show()
                }
            }
            REQUEST_IMAGE -> {
                val selectedImages = mutableListOf<Uri>()
                data.clipData?.let { clips ->
                    for (index in 0 until clips.itemCount) selectedImages.add(clips.getItemAt(index).uri)
                } ?: data.data?.let { selectedImages.add(it) }
                var skippedImages = 0
                selectedImages.forEach { uri ->
                    if (uri in imageOverlayUris) return@forEach
                    if (imageOverlayUris.size >= 8) {
                        skippedImages++
                        return@forEach
                    }
                    try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    catch (_: SecurityException) { }
                    imageOverlayUris.add(uri)
                    stickerSettings[uri.toString()] = StickerSettings(imageOverlayPosition, imageOverlaySize, overlayOpacityInput.text.toString().toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.9f)
                }
                saveProject()
                status.text = if (skippedImages > 0) {
                    "${imageOverlayUris.size} image layer(s) saved. ${skippedImages} skipped; maximum is 8 to protect memory."
                } else {
                    "${imageOverlayUris.size} image / sticker layer(s) selected. All are included in export."
                }
            }
            REQUEST_MUSIC -> {
                backgroundMusic = data.data
                backgroundMusic?.let {
                    try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    catch (_: SecurityException) { }
                }
                saveProject()
                status.text = "Background music selected. It will loop to match the video duration."
            }
            REQUEST_SRT_IMPORT -> {
                val uri = data.data ?: return
                try {
                    importSrt(uri)
                } catch (error: Exception) {
                    toast("SRT import failed: ${error.message ?: "invalid file"}")
                }
            }
            REQUEST_SRT_ZIP_IMPORT -> {
                val uri = data.data ?: return
                try { importSrtZip(uri) }
                catch (error: Exception) { toast("SRT ZIP import failed: " + (error.message ?: "invalid ZIP")) }
            }
            REQUEST_SRT_EXPORT -> {
                val uri = data.data ?: return
                val content = pendingSrtExport
                pendingSrtExport = null
                if (content != null) {
                    try {
                        contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                            ?: throw IllegalStateException("Cannot create subtitle output")
                        toast("SRT file exported successfully.")
                    } catch (error: Exception) {
                        toast("SRT export failed: ${error.message ?: "storage error"}")
                    }
                }
            }
            REQUEST_SRT_ZIP_EXPORT -> {
                val uri = data.data ?: return
                val entries = pendingSrtZipEntries
                pendingSrtZipEntries = null
                if (entries != null) {
                    try {
                        val output = contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Cannot create ZIP output")
                        ZipOutputStream(output).use { zip ->
                            entries.forEach { (fileName, content) ->
                                zip.putNextEntry(ZipEntry(fileName))
                                zip.write(content.toByteArray(Charsets.UTF_8))
                                zip.closeEntry()
                            }
                        }
                        toast("${entries.size} separate SRT file(s) exported in ZIP.")
                        status.text = "Exported ${entries.size} clip subtitle file(s). Each SRT keeps its clip-local timestamps."
                    } catch (error: Exception) {
                        toast("SRT ZIP export failed: ${error.message ?: "storage error"}")
                    }
                }
            }
            REQUEST_AUDIO_TRACKS -> {
                val selected = mutableListOf<Uri>()
                data.clipData?.let { clips -> for (index in 0 until clips.itemCount) selected.add(clips.getItemAt(index).uri) }
                    ?: data.data?.let { selected.add(it) }
                selected.forEach { uri ->
                    try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    catch (_: SecurityException) { }
                    if (uri !in extraAudioTracks) extraAudioTracks.add(uri)
                refreshAudioTrackCount()
                }
                saveProject()
                status.text = "${extraAudioTracks.size} extra audio / SFX track(s) saved. All tracks are mixed into MP4 export."
            }
        }
    }

    private fun refreshClipList() {
        clipList.removeAllViews()
        clipList.addView(label("${videoClips.size} clips", 13f, 0xFFD6E0EF.toInt()))
        val multiSelectButton = actionButton(if (multiSelectEnabled) "✓ Multi-select ON" else "Select multiple") {
            multiSelectEnabled = !multiSelectEnabled
            if (!multiSelectEnabled) multiSelectedClipKeys.clear()
            refreshClipList()
        }
        multiSelectButton.minWidth = 0
        multiSelectButton.minimumWidth = 0
        clipList.addView(multiSelectButton, LinearLayout.LayoutParams(dp(132), dp(48)).apply { rightMargin = dp(6) })
        if (multiSelectEnabled) {
            val selectedCount = multiSelectedClipKeys.size
            fun addBatchAction(title: String, width: Int, enabled: Boolean = selectedCount > 0, action: () -> Unit) {
                val actionView = actionButton(title, action)
                actionView.minWidth = 0
                actionView.minimumWidth = 0
                actionView.isEnabled = enabled
                clipList.addView(actionView, LinearLayout.LayoutParams(dp(width), dp(48)).apply { rightMargin = dp(6) })
            }
            addBatchAction("Select group", 120) { selectGroupsForCurrentSelection() }
            addBatchAction("Group", 90) { groupSelectedClips() }
            addBatchAction("Rename group", 130) { renameSelectedClipGroup() }
            addBatchAction("Ungroup", 105) { ungroupSelectedClips() }
            addBatchAction("Duplicate ($selectedCount)", 150) { duplicateMultiSelectedClips() }
            addBatchAction("← Move", 105) { moveMultiSelectedClips(-1) }
            addBatchAction("Move →", 105) { moveMultiSelectedClips(1) }
            addBatchAction("Delete ($selectedCount)", 140) { deleteMultiSelectedClips() }
        }
        if (::selectedClipInfoLabel.isInitialized) {
            val selectedUri = videoClips.getOrNull(selectedClipIndex)
            selectedClipInfoLabel.text = if (selectedUri == null) {
                "NO CLIP SELECTED  •  Add a video to begin"
            } else {
                val displayName = (selectedUri.lastPathSegment ?: "Video clip").substringAfterLast('/')
                "SELECTED  ${selectedClipIndex + 1}/${videoClips.size}  •  $displayName"
            }
        }
        if (videoClips.isEmpty()) {
            clipList.addView(label("Add video clips to start", 13f, 0xFFD6E0EF.toInt()))
            return
        }
        videoClips.forEachIndexed { index, uri ->
            val selected = index == selectedClipIndex
            val button = actionButton(
                "${if (selected) "▶ " else ""}${index + 1}. ${clipGroupNames[clipKeys.getOrNull(index)]?.let { "[$it] " } ?: ""}${uri.lastPathSegment ?: "Video clip"}"
            ) {
                if (multiSelectEnabled) {
                    val key = clipKeys.getOrNull(index)
                    if (key != null) {
                        if (!multiSelectedClipKeys.add(key)) multiSelectedClipKeys.remove(key)
                        refreshClipList()
                        status.text = "${multiSelectedClipKeys.size} clip(s) selected for batch action."
                    }
                } else {
                    saveSelectedTrim()
                    selectedClipIndex = index
                    loadSelectedTrim()
                    saveProject()
                    refreshClipList()
                    previewSelectedClip()
                    status.text = "Selected clip ${index + 1}. Trim values apply to this clip only."
                }
            }
            button.isAllCaps = false
            val batchSelected = clipKeys.getOrNull(index)?.let { it in multiSelectedClipKeys } == true
            button.setBackgroundColor(when {
                batchSelected -> 0xFF286B58.toInt()
                selected -> 0xFF245B80.toInt()
                else -> 0xFF263449.toInt()
            })
            if (batchSelected) button.text = "✓ " + button.text
            button.minWidth = 0
            button.minimumWidth = 0
            button.layoutParams = LinearLayout.LayoutParams(dp((140f * timelineZoom).roundToInt()), dp(68)).apply {
                rightMargin = dp(6)
            }
            button.tag = index
            button.contentDescription = "Clip ${index + 1}. Long press and drag to reorder."
            button.setOnLongClickListener {
                val dragData = ClipData.newPlainText("video-clip-index", index.toString())
                button.startDragAndDrop(dragData, View.DragShadowBuilder(button), null, 0)
                status.text = "Drag clip ${index + 1} and drop it at the new timeline position."
                true
            }
            clipList.addView(button)
        }
        clipList.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> true
                DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION, DragEvent.ACTION_DRAG_EXITED -> true
                DragEvent.ACTION_DROP -> {
                    val from = event.clipData.getItemAt(0).text?.toString()?.toIntOrNull()
                    if (from != null && from in videoClips.indices) {
                        val clipViews = (0 until clipList.childCount)
                            .map { clipList.getChildAt(it) }
                            .filter { it.tag is Int }
                        val lastClipView = clipViews.lastOrNull()
                        val target = if (lastClipView != null && event.x >= lastClipView.right) {
                            videoClips.size
                        } else {
                            clipViews.firstNotNullOfOrNull { child ->
                                val clipIndex = child.tag as? Int
                                if (clipIndex != null && event.x < child.left + child.width / 2f) clipIndex else null
                            } ?: videoClips.lastIndex
                        }
                        val draggedKey = clipKeys.getOrNull(from)
                        if (multiSelectEnabled && draggedKey != null) {
                            val groupName = clipGroupNames[draggedKey]
                            if (groupName != null) {
                                clipKeys.filter { clipGroupNames[it] == groupName }.forEach { multiSelectedClipKeys.add(it) }
                            }
                            if (draggedKey in multiSelectedClipKeys) moveClipBlockTo(target)
                        } else if (target != from) {
                            moveClip(from, target - from)
                        }
                    }
                    true
                }
                DragEvent.ACTION_DRAG_ENDED -> true
                else -> false
            }
        }
    }


    private fun moveClipBlockTo(targetIndex: Int) {
        val movingIndexes = videoClips.indices.filter { clipKeys.getOrNull(it) in multiSelectedClipKeys }
        if (movingIndexes.isEmpty() || targetIndex !in 0..videoClips.size) return
        if (targetIndex in movingIndexes) {
            toast("Drop the selected group before or after another clip.")
            return
        }
        saveSelectedTrim()
        val selectedKey = clipKeys.getOrNull(selectedClipIndex)
        val movingItems = movingIndexes.map { videoClips[it] to clipKeys[it] }
        val insertionIndex = (targetIndex - movingIndexes.count { it < targetIndex }).coerceIn(0, videoClips.size - movingIndexes.size)
        pushHistory()
        for (index in movingIndexes.asReversed()) {
            videoClips.removeAt(index)
            clipKeys.removeAt(index)
        }
        videoClips.addAll(insertionIndex, movingItems.map { it.first })
        clipKeys.addAll(insertionIndex, movingItems.map { it.second })
        selectedClipIndex = selectedKey?.let { clipKeys.indexOf(it) }?.takeIf { it >= 0 } ?: insertionIndex
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "${movingItems.size} selected clip(s) moved together. Their order is preserved."
    }

    private fun selectGroupsForCurrentSelection() {
        val selectedKeys = multiSelectedClipKeys.toList()
        if (selectedKeys.isEmpty()) { toast("Select a clip in a group first."); return }
        val names = selectedKeys.mapNotNull { clipGroupNames[it] }.toSet()
        if (names.isEmpty()) { toast("The selected clips are not in a group."); return }
        val expandedKeys = clipKeys.filter { clipGroupNames[it] in names }.toSet()
        multiSelectedClipKeys.clear()
        multiSelectedClipKeys.addAll(expandedKeys)
        refreshClipList()
        status.text = "${expandedKeys.size} clips across ${names.size} group(s) selected."
    }
    private fun groupSelectedClips() {
        val keys = multiSelectedClipKeys.filter { it in clipKeys }.toSet()
        if (keys.isEmpty()) { toast("Select clips before grouping."); return }
        val groupName = "Group " + ((clipGroupNames.values.mapNotNull { it.substringAfterLast(' ').toIntOrNull() }.maxOrNull() ?: 0) + 1)
        pushHistory()
        keys.forEach { clipGroupNames[it] = groupName }
        saveProject()
        refreshClipList()
        status.text = "$groupName created with ${keys.size} clips. Undo can restore the previous grouping."
    }

    private fun renameSelectedClipGroup() {
        val keys = multiSelectedClipKeys.filter { it in clipKeys }.toSet()
        if (keys.isEmpty()) { toast("Select clips in a group first."); return }
        val existingNames = keys.mapNotNull { clipGroupNames[it] }.distinct()
        if (existingNames.size != 1) { toast("Select clips from one group to rename it."); return }
        val currentName = existingNames.first()
        val input = EditText(this).apply { setSingleLine(true); setText(currentName); setSelection(text.length); hint = "Group name" }
        AlertDialog.Builder(this).setTitle("Rename clip group").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim().take(40)
                if (newName.isBlank()) { toast("Group name cannot be empty."); return@setPositiveButton }
                pushHistory()
                clipGroupNames.entries.filter { it.value == currentName }.forEach { it.setValue(newName) }
                saveProject()
                refreshClipList()
                status.text = "Group renamed to $newName."
            }.setNegativeButton("Cancel", null).show()
    }

    private fun ungroupSelectedClips() {
        val keys = multiSelectedClipKeys.filter { it in clipKeys && clipGroupNames.containsKey(it) }.toSet()
        if (keys.isEmpty()) { toast("Select grouped clips to ungroup."); return }
        pushHistory()
        keys.forEach { clipGroupNames.remove(it) }
        saveProject()
        refreshClipList()
        status.text = "${keys.size} selected clip(s) removed from their groups."
    }
    private fun duplicateMultiSelectedClips() {
        val indexes = videoClips.indices.filter { clipKeys.getOrNull(it) in multiSelectedClipKeys }
        if (indexes.isEmpty()) { toast("Select at least one clip first."); return }
        saveSelectedTrim()
        pushHistory()
        var insertAt = (indexes.last() + 1).coerceAtMost(videoClips.size)
        indexes.forEach { sourceIndex ->
            val sourceUri = videoClips[sourceIndex]
            val sourceKey = clipKeys[sourceIndex]
            val newKey = UUID.randomUUID().toString()
            trimStarts[sourceKey]?.let { trimStarts[newKey] = it }
            trimEnds[sourceKey]?.let { trimEnds[newKey] = it }
            clipAudioGains[sourceKey]?.let { clipAudioGains[newKey] = it }
            clipAudioFadeIns[sourceKey]?.let { clipAudioFadeIns[newKey] = it }
            clipAudioFadeOuts[sourceKey]?.let { clipAudioFadeOuts[newKey] = it }
            clipGroupNames[sourceKey]?.let { clipGroupNames[newKey] = it }
            if (sourceKey in mutedClipKeys) mutedClipKeys.add(newKey)
            videoClips.add(insertAt, sourceUri)
            clipKeys.add(insertAt, newKey)
            insertAt++
        }
        multiSelectedClipKeys.clear()
        multiSelectEnabled = false
        selectedClipIndex = (insertAt - 1).coerceIn(0, videoClips.lastIndex)
        loadSelectedTrim()
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "${indexes.size} selected clip(s) duplicated with their trim and audio settings."
    }

    private fun moveMultiSelectedClips(direction: Int) {
        if (direction != -1 && direction != 1) return
        val selectedIndexes = videoClips.indices.filter { clipKeys.getOrNull(it) in multiSelectedClipKeys }
        if (selectedIndexes.isEmpty()) { toast("Select at least one clip first."); return }
        val selectedKey = clipKeys.getOrNull(selectedClipIndex)
        val selectedIndexSet = selectedIndexes.toSet()
        val movable = if (direction < 0) selectedIndexes else selectedIndexes.asReversed()
        val swaps = movable.filter { index ->
            val neighbor = index + direction
            neighbor in videoClips.indices && neighbor !in selectedIndexSet
        }
        if (swaps.isEmpty()) {
            toast(if (direction < 0) "Selected clips are already at the beginning." else "Selected clips are already at the end.")
            return
        }
        saveSelectedTrim()
        pushHistory()
        swaps.forEach { index ->
            val target = index + direction
            val uri = videoClips[index]
            videoClips[index] = videoClips[target]
            videoClips[target] = uri
            val key = clipKeys[index]
            clipKeys[index] = clipKeys[target]
            clipKeys[target] = key
        }
        selectedClipIndex = selectedKey?.let { clipKeys.indexOf(it) }?.takeIf { it >= 0 } ?: selectedClipIndex
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "${selectedIndexes.size} selected clip(s) moved ${if (direction < 0) "left" else "right"}."
    }

    private fun deleteMultiSelectedClips() {
        val indexes = videoClips.indices.filter { clipKeys.getOrNull(it) in multiSelectedClipKeys }
        if (indexes.isEmpty()) {
            toast("Select at least one clip first.")
            return
        }
        saveSelectedTrim()
        pushHistory()
        val removedKeys = indexes.mapNotNull { clipKeys.getOrNull(it) }.toSet()
        for (index in indexes.asReversed()) {
            videoClips.removeAt(index)
            clipKeys.removeAt(index)
        }
        removedKeys.forEach { key ->
            trimStarts.remove(key)
            trimEnds.remove(key)
            clipAudioGains.remove(key)
            mutedClipKeys.remove(key)
            clipAudioFadeIns.remove(key)
            clipAudioFadeOuts.remove(key)
            clipGroupNames.remove(key)
        }
        multiSelectedClipKeys.clear()
        multiSelectEnabled = false
        selectedClipIndex = if (videoClips.isEmpty()) 0 else selectedClipIndex.coerceAtMost(videoClips.lastIndex)
        loadSelectedTrim()
        saveProject()
        refreshClipList()
        if (videoClips.isEmpty()) player?.stop() else previewSelectedClip()
        status.text = "${indexes.size} selected clip(s) deleted. Undo can restore the previous timeline."
    }

    private fun rippleDeleteSelectedClip() {
        if (selectedClipIndex !in videoClips.indices) {
            toast("Select a clip to ripple-delete.")
            return
        }
        saveSelectedTrim()
        val removedIndex = selectedClipIndex
        pushHistory()
        videoClips.removeAt(removedIndex)
        clipKeys.removeAt(removedIndex)
        // Video clips are exported as one sequential sequence; removing this item
        // closes the gap automatically while preserving the remaining clip order.
        selectedClipIndex = if (videoClips.isEmpty()) 0 else removedIndex.coerceAtMost(videoClips.lastIndex)
        loadSelectedTrim()
        saveProject()
        refreshClipList()
        if (videoClips.isEmpty()) player?.stop() else previewSelectedClip()
        status.text = "Ripple delete complete. Following clips shifted left; Undo can restore the removed clip."
    }

    private fun selectClip(delta: Int) {
        if (videoClips.isEmpty()) return
        saveSelectedTrim()
        selectedClipIndex = (selectedClipIndex + delta).coerceIn(0, videoClips.lastIndex)
        loadSelectedTrim()
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "Selected clip ${selectedClipIndex + 1}. Trim values apply to this clip only."
    }

    private fun sourceFrameRate(uri: Uri, key: String): Double {
        frameRateCache[key]?.let { return it }
        val metadataRate = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toDoubleOrNull()?.takeIf { it in 1.0..240.0 }
            } finally { retriever.release() }
        }.getOrNull()
        val extractorRate = if (metadataRate == null) runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(this, uri, null)
                (0 until extractor.trackCount).asSequence()
                    .map { extractor.getTrackFormat(it) }
                    .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                    ?.let { format ->
                        if (format.containsKey(MediaFormat.KEY_FRAME_RATE))
                            format.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble()
                        else null
                    }?.takeIf { it in 1.0..240.0 }
            } finally { extractor.release() }
        }.getOrNull() else null
        val rate = metadataRate ?: extractorRate ?: 30.0
        frameRateCache[key] = rate
        return rate
    }

    private fun updateFramePrecisionLabel() {
        val uri = videoClips.getOrNull(selectedClipIndex)
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (uri == null || key == null) {
            framePrecisionTitle.text = "FRAME PRECISION • Add/select a video"
            return
        }
        val fps = sourceFrameRate(uri, key)
        val frameMs = 1000.0 / fps
        val rateText = String.format(Locale.US, "%.3f", fps).trimEnd('0').trimEnd('.')
        val frameText = String.format(Locale.US, "%.2f", frameMs)
        framePrecisionTitle.text = "FRAME PRECISION • " + rateText + " FPS • " + frameText + " ms/frame" +
            if (fps == 30.0) " (30 FPS fallback if metadata unavailable)" else " (source FPS)"
    }

    private fun nudgeTrimFrame(isStart: Boolean, direction: Int) {
        val key = clipKeys.getOrNull(selectedClipIndex)
        val uri = videoClips.getOrNull(selectedClipIndex)
        if (key == null || uri == null) { toast("Select a clip first."); return }
        val fps = sourceFrameRate(uri, key)
        val frameMs = 1000.0 / fps
        if (isStart) {
            val current = (startInput.text.toString().toDoubleOrNull() ?: 0.0) * 1000.0
            val next = (current + direction * frameMs).coerceAtLeast(0.0)
            startInput.setText(formatSeconds(next.roundToLong()))
            status.text = "Start trim moved by one source frame (" + String.format(Locale.US, "%.3f", fps) + " FPS)."
        } else {
            val current = endInput.text.toString().toDoubleOrNull()
            if (current == null) { toast("Set an End time first, then use frame controls."); return }
            val next = current * 1000.0 + direction * frameMs
            val start = (startInput.text.toString().toDoubleOrNull() ?: 0.0) * 1000.0
            if (next <= start) { toast("End must remain after Start."); return }
            endInput.setText(formatSeconds(next.roundToLong()))
            status.text = "End trim moved by one source frame (" + String.format(Locale.US, "%.3f", fps) + " FPS)."
        }
        saveSelectedTrim()
        saveProject()
    }

    private fun saveSelectedTrim(): Boolean {
        val key = clipKeys.getOrNull(selectedClipIndex) ?: return true
        val startText = startInput.text.toString().trim()
        val startSeconds = if (startText.isEmpty()) 0.0 else startText.toDoubleOrNull() ?: return false
        val endText = endInput.text.toString().trim()
        val endSeconds = if (endText.isEmpty()) null else endText.toDoubleOrNull() ?: return false
        if (!startSeconds.isFinite() || startSeconds < 0.0 ||
            (endSeconds != null && (!endSeconds.isFinite() || endSeconds <= startSeconds))) {
            return false
        }
        val startMs = (startSeconds * 1000.0).roundToLong()
        val endMs = endSeconds?.let { (it * 1000.0).roundToLong() }
        val uri = videoClips.getOrNull(selectedClipIndex)
        val fps = if (frameSnapEnabled && uri != null) sourceFrameRate(uri, key) else null
        val frameMs = fps?.let { 1000.0 / it }
        val snappedStart = if (frameMs != null) (startMs / frameMs).roundToLong().times(frameMs).roundToLong() else startMs
        val snappedEnd = if (endMs != null && frameMs != null) (endMs / frameMs).roundToLong().times(frameMs).roundToLong() else endMs
        if (!TrimRangeValidation.isValid(snappedStart, snappedEnd)) return false
        trimStarts[key] = snappedStart
        if (snappedEnd != null) trimEnds[key] = snappedEnd else trimEnds.remove(key)
        if (frameSnapEnabled && frameMs != null) {
            startInput.setText(formatSeconds(snappedStart))
            endInput.setText(snappedEnd?.let { formatSeconds(it) } ?: "")
        }
        clipAudioGainInput.text.toString().toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..1f }?.let { clipAudioGains[key] = it }
        return true
    }

    private fun toggleSelectedClipMute() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) { toast("Select a clip first."); return }
        if (!mutedClipKeys.add(key)) mutedClipKeys.remove(key)
        perClipMuteButton.text = if (key in mutedClipKeys) "Selected clip audio: MUTED" else "Selected clip audio: ON"
        if (::selectedClipFadeButton.isInitialized) selectedClipFadeButton.text = "Selected clip fade-in: " + (clipAudioFadeIns[key]?.let { "$it ms" } ?: "Off")
        if (::selectedClipFadeOutButton.isInitialized) selectedClipFadeOutButton.text = "Selected clip fade-out: " + (clipAudioFadeOuts[key]?.let { "$it ms" } ?: "Off")
        saveProject()
        status.text = if (key in mutedClipKeys) "Audio muted for this clip only." else "Audio restored for this clip."
    }

    private fun resetSelectedClipAudio() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) {
            toast("Select a clip first.")
            return
        }
        clipAudioGains[key] = 1f
        mutedClipKeys.remove(key)
        clipAudioGainInput.setText("1.0")
        perClipMuteButton.text = "Selected clip audio: ON"
        saveProject()
        status.text = "Selected clip audio reset to 100% and unmuted. Other clips and global audio settings are unchanged."
        toast("Selected clip audio reset.")
    }

    private fun cycleClipAudioFadeIn() {
        clipAudioFadeInMs = when (clipAudioFadeInMs) { 0L -> 250L; 250L -> 500L; 500L -> 1000L; else -> 0L }
        saveProject()
        status.text = if (clipAudioFadeInMs == 0L) "Original clip audio fade-in disabled." else "Original clip audio fades in over ${clipAudioFadeInMs} ms on every clip."
        toast("Clip audio fade-in: " + if (clipAudioFadeInMs == 0L) "Off" else "${clipAudioFadeInMs} ms")
    }

    private fun cycleSelectedClipAudioFadeIn() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) { toast("Select a clip first."); return }
        val next = when (clipAudioFadeIns[key] ?: 0L) { 0L -> 250L; 250L -> 500L; 500L -> 1000L; else -> 0L }
        if (next == 0L) clipAudioFadeIns.remove(key) else clipAudioFadeIns[key] = next
        saveProject()
        loadSelectedTrim()
        status.text = "Selected clip audio fade-in: " + if (next == 0L) "Off" else "$next ms"
        toast(status.text.toString())
    }

    private fun cycleSelectedClipAudioFadeOut() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) { toast("Select a clip first."); return }
        val next = when (clipAudioFadeOuts[key] ?: 0L) { 0L -> 250L; 250L -> 500L; 500L -> 1000L; else -> 0L }
        if (next == 0L) clipAudioFadeOuts.remove(key) else clipAudioFadeOuts[key] = next
        saveProject()
        loadSelectedTrim()
        status.text = "Selected clip audio fade-out: " + if (next == 0L) "Off" else "$next ms"
        toast(status.text.toString())
    }

    private fun copySelectedClipAudioToAll() {
        val selectedKey = clipKeys.getOrNull(selectedClipIndex)
        if (selectedKey == null || videoClips.isEmpty()) {
            toast("Add and select a video clip first.")
            return
        }
        val gain = clipAudioGainInput.text.toString().toFloatOrNull()
        if (gain == null || !gain.isFinite() || gain !in 0f..1f) {
            toast("Selected clip audio level must be between 0.0 and 1.0.")
            return
        }
        saveSelectedTrim()
        val selectedMuted = selectedKey in mutedClipKeys
        clipKeys.forEach { key ->
            clipAudioGains[key] = gain
            if (selectedMuted) mutedClipKeys.add(key) else mutedClipKeys.remove(key)
        }
        saveProject()
        status.text = "Applied ${(gain * 100).toInt()}% clip audio and " + (if (selectedMuted) "muted" else "unmuted") + " state to all " + clipKeys.size + " clips."
        toast("Selected clip audio settings copied to all clips.")
    }

    private fun loadSelectedTrim() {
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (key == null) {
            startInput.setText("0")
            endInput.setText("")
            return
        }
        startInput.setText(formatSeconds(trimStarts[key] ?: 0L))
        endInput.setText(trimEnds[key]?.let { formatSeconds(it) } ?: "")
        clipAudioGainInput.setText((clipAudioGains[key] ?: 1f).toString())
        perClipMuteButton.text = if (key in mutedClipKeys) "Selected clip audio: MUTED" else "Selected clip audio: ON"
        selectedClipFadeButton.text = "Selected clip fade-in: " + (clipAudioFadeIns[key]?.let { "$it ms" } ?: "Off")
        selectedClipFadeOutButton.text = "Selected clip fade-out: " + (clipAudioFadeOuts[key]?.let { "$it ms" } ?: "Off")
        updateFramePrecisionLabel()
    }
    private fun formatSeconds(milliseconds: Long): String =
        String.format(Locale.US, "%.3f", milliseconds / 1000.0).trimEnd('0').trimEnd('.').ifBlank { "0" }

    private fun previewSelectedClip() {
        val uri = videoClips.getOrNull(selectedClipIndex) ?: return
        val key = clipKeys.getOrNull(selectedClipIndex) ?: return
        val startMs = trimStarts[key] ?: 0L
        val endMs = trimEnds[key]
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startMs)
        if (endMs != null) clipping.setEndPositionMs(endMs)
        val mediaItem = MediaItem.Builder().setUri(uri).setClippingConfiguration(clipping.build()).build()
        player?.setMediaItem(mediaItem)
        val previewSpeed = speedInput.text.toString().toFloatOrNull()?.takeIf { it in 0.25f..4f } ?: 1f
        player?.setPlaybackParameters(PlaybackParameters(previewSpeed))
        player?.prepare()
        player?.playWhenReady = false
    }

    private fun saveProject() {
        saveSelectedTrim()
        getSharedPreferences("video_editor_project", MODE_PRIVATE).edit()
            .putString("clips", videoClips.joinToString("\n") { it.toString() })
            .putString("clip_keys", clipKeys.joinToString("\n"))
            .putString("clip_group_names", JSONObject(clipGroupNames as Map<*, *>).toString())
            .putString("music", backgroundMusic?.toString())
            .putString("extra_audio_tracks", extraAudioTracks.joinToString("\n") { it.toString() })
            .putString("extra_audio_gains", JSONObject(extraAudioGains.mapValues { it.value.toDouble() }).toString())
            .putString("image_overlays", imageOverlayUris.joinToString("\n") { it.toString() })
            .putString("image_overlay_settings", JSONObject(stickerSettings.mapValues { (_, v) -> JSONObject().put("position", v.position).put("size", v.size).put("opacity", v.opacity.toDouble()).put("visible", v.visible) }).toString())
            .putString("image_overlay", imageOverlayUris.firstOrNull()?.toString())
            .putInt("image_overlay_position", imageOverlayPosition)
            .putInt("image_overlay_size", imageOverlaySize)
            .putBoolean("mute_original_audio", muteOriginalAudio)
            .putLong("clip_audio_fade_in_ms", clipAudioFadeInMs)
            .putString("clip_audio_fade_ins", JSONObject(clipAudioFadeIns).toString())
            .putString("clip_audio_fade_outs", JSONObject(clipAudioFadeOuts).toString())
            .putString("clip_speed", speedInput.text.toString())
            .putString("output_name", outputNameInput.text.toString())
            .putString("original_volume", originalVolumeInput.text.toString())
            .putString("music_volume", musicVolumeInput.text.toString())
            .putInt("export_height", exportHeight)
            .putInt("export_frame_rate", exportFrameRate)
            .putString("timed_captions", org.json.JSONArray().apply { timedCaptions.forEach { put(JSONObject().put("clip_key", it.clipKey).put("text", it.text).put("start_us", it.startUs).put("end_us", it.endUs)) } }.toString())
            .putInt("export_aspect", exportAspect)
            .putInt("subtitle_position", subtitlePositionPreset)
            .putInt("subtitle_color", subtitleColorPreset)
             .putInt("subtitle_size", subtitleSizePreset)
            .putInt("subtitle_background", subtitleBackgroundPreset)
            .putInt("subtitle_shadow", subtitleShadowPreset)
            .putInt("subtitle_outline", subtitleOutlinePreset)
            .putInt("subtitle_font", subtitleFontPreset)
            .putFloat("rotation_degrees", rotationDegrees)
            .putInt("crop_level", cropLevel)
            .putInt("ken_burns_mode", kenBurnsMode)
            .putInt("trim_unit_version", 2)
            .putBoolean("frame_snap_enabled", frameSnapEnabled)
            .putInt("watermark_position", watermarkPosition)
            .putInt("watermark_color", watermarkColorPreset)
            .putInt("watermark_size", watermarkSizePreset)
            .putInt("filter_preset", filterPreset)
            .putInt("blur_preset", blurPreset)
            .putString("overlay_text", overlayInput.text.toString())
            .putString("overlay_opacity", overlayOpacityInput.text.toString())
            .putString("contrast", contrastInput.text.toString())
            .putString("brightness", brightnessInput.text.toString())
            .putString("saturation", saturationInput.text.toString())
            .putString("hue", hueInput.text.toString())
            .putString("lightness", lightnessInput.text.toString())
            .putInt("selected", selectedClipIndex)
            .putString("trim_starts", JSONObject(trimStarts as Map<*, *>).toString())
            .putString("trim_ends", JSONObject(trimEnds as Map<*, *>).toString())
            .putString("clip_audio_gains", JSONObject(clipAudioGains.mapValues { it.value.toDouble() }).toString())
            .putString("muted_clip_keys", mutedClipKeys.joinToString("\n"))
            .apply()
        refreshTimelineLanes()
    }

    private fun refreshTimelineLanes() {
        if (!::timelineLanesContainer.isInitialized) return
        timelineLanesContainer.removeAllViews()
        timelineLanesContainer.addView(label("MULTI-TRACK TIMELINE", 13f, 0xFFFFFFFF.toInt()))
        addTimelineLane("VIDEO", videoClips.mapIndexed { index, uri ->
            Pair("${if (index == selectedClipIndex) "▶ " else ""}${index + 1}. ${uri.lastPathSegment ?: "Video"}") {
                saveSelectedTrim()
                selectedClipIndex = index
                loadSelectedTrim()
                saveProject()
                refreshClipList()
                previewSelectedClip()
            }
        }, "No video clips")
        val audioEntries = mutableListOf<Pair<String, () -> Unit>>()
        backgroundMusic?.let { uri ->
            audioEntries.add(Pair("♫ Music • ${uri.lastPathSegment ?: "Background"}") {
                AlertDialog.Builder(this).setTitle("Background music")
                    .setItems(arrayOf("Remove background music", "Cancel")) { _, choice ->
                        if (choice == 0) {
                            backgroundMusic = null
                            saveProject()
                            status.text = "Background music removed from timeline."
                        }
                    }.show()
            })
        }
        extraAudioTracks.forEachIndexed { index, uri ->
            audioEntries.add(Pair("SFX ${index + 1} • ${uri.lastPathSegment ?: "Audio"}") {
                manageExtraAudioTracks()
            })
        }
        addTimelineLane("AUDIO", audioEntries, "No audio tracks")
        addTimelineLane("IMAGE", imageOverlayUris.mapIndexed { index, uri ->
            Pair("Image ${index + 1} • ${uri.lastPathSegment ?: "Sticker"}") {
                editStickerSettings()
            }
        }, "No image overlays")
        val textValue = overlayInput.text.toString().trim()
        val textEntries = mutableListOf<Pair<String, () -> Unit>>()
        if (textValue.isNotEmpty()) textEntries.add(Pair("Text • $textValue") { overlayInput.requestFocus(); status.text = "Edit the selected text overlay below." })
        timedCaptions.forEachIndexed { index, caption -> textEntries.add(Pair("Subtitle " + (index + 1) + " • " + caption.text.take(18)) { manageTimedCaptions() }) }
        addTimelineLane("TEXT", textEntries, "No text overlay or subtitles")
    }

    private fun addTimelineLane(
        laneName: String,
        entries: List<Pair<String, () -> Unit>>,
        emptyMessage: String
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(label(laneName, 11f, 0xFF8FC7FF.toInt()), LinearLayout.LayoutParams(dp(58), dp(48)))
        if (entries.isEmpty()) {
            row.addView(label(emptyMessage, 12f, 0xFF8292A8.toInt()))
        } else {
            val laneScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                val items = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
                entries.forEach { (caption, action) ->
                    val item = actionButton(caption, action).apply {
                        isAllCaps = false
                        minWidth = 0
                        minimumWidth = 0
                        setBackgroundColor(0xFF263449.toInt())
                        layoutParams = LinearLayout.LayoutParams(dp(150), dp(68)).apply {
                            rightMargin = dp(5)
                        }
                    }
                    items.addView(item)
                }
                addView(items)
            }
            row.addView(laneScroll, LinearLayout.LayoutParams(0, dp(72), 1f))
        }
        timelineLanesContainer.addView(row)
    }

    private fun restoreProject() {
        restoringProject = true
        val prefs = getSharedPreferences("video_editor_project", MODE_PRIVATE)
        prefs.getString("clips", "").orEmpty().lineSequence().filter { it.isNotBlank() }.forEach { raw ->
            runCatching { videoClips.add(Uri.parse(raw)) }
        }
        val savedClipKeys = prefs.getString("clip_keys", null)?.lineSequence()?.filter { it.isNotBlank() }?.toList()
        backgroundMusic = prefs.getString("music", null)?.let { Uri.parse(it) }
        extraAudioTracks.clear()
        prefs.getString("extra_audio_tracks", "").orEmpty().lineSequence().filter { it.isNotBlank() }.forEach { raw -> runCatching { extraAudioTracks.add(Uri.parse(raw)) } }
        refreshAudioTrackCount()
        extraAudioGains.clear()
        runCatching {
            val savedGains = JSONObject(prefs.getString("extra_audio_gains", "{}") ?: "{}")
            extraAudioTracks.forEach { uri ->
                val gain = savedGains.optDouble(uri.toString(), 1.0).toFloat()
                extraAudioGains[uri.toString()] = gain.takeIf { it.isFinite() && it in 0f..1f } ?: 1f
            }
        }
        imageOverlayUris.clear()
        val savedImageUris = prefs.getString("image_overlays", null)
        if (!savedImageUris.isNullOrBlank()) {
            savedImageUris.lineSequence().filter { it.isNotBlank() }.forEach { raw -> runCatching { imageOverlayUris.add(Uri.parse(raw)) } }
        } else {
            prefs.getString("image_overlay", null)?.let { runCatching { imageOverlayUris.add(Uri.parse(it)) } }
        }
        imageOverlayPosition = prefs.getInt("image_overlay_position", 3).takeIf { it in 0..3 } ?: 3
        stickerSettings.clear()
        runCatching {
            val saved = JSONObject(prefs.getString("image_overlay_settings", "{}") ?: "{}")
            imageOverlayUris.forEach { uri ->
                val item = saved.optJSONObject(uri.toString())
                stickerSettings[uri.toString()] = StickerSettings(item?.optInt("position", imageOverlayPosition)?.takeIf { it in 0..3 } ?: imageOverlayPosition, item?.optInt("size", imageOverlaySize)?.takeIf { it in 0..2 } ?: imageOverlaySize, item?.optDouble("opacity", 0.9)?.toFloat()?.coerceIn(0f, 1f) ?: 0.9f, item?.optBoolean("visible", true) ?: true)
            }
        }
        imagePositionButton.text = when (imageOverlayPosition) {
            0 -> "Sticker position: Top-left"
            1 -> "Sticker position: Top-right"
            2 -> "Sticker position: Bottom-left"
            else -> "Sticker position: Bottom-right"
        }
        imageOverlaySize = prefs.getInt("image_overlay_size", 1).takeIf { it in 0..2 } ?: 1
        imageSizeButton.text = when (imageOverlaySize) {
            0 -> "Sticker size: Small"
            2 -> "Sticker size: Large"
            else -> "Sticker size: Medium"
        }
        lastPublishedExport = prefs.getString("last_published_export", null)?.let { Uri.parse(it) }
        shareExportButton.isEnabled = lastPublishedExport != null
        frameSnapEnabled = prefs.getBoolean("frame_snap_enabled", true)
        frameSnapButton.text = if (frameSnapEnabled) "Frame snap: ON" else "Frame snap: OFF"
        muteOriginalAudio = prefs.getBoolean("mute_original_audio", false)
        clipAudioFadeInMs = prefs.getLong("clip_audio_fade_in_ms", 0L).takeIf { it in listOf(0L, 250L, 500L, 1000L) } ?: 0L
        clipAudioFadeIns.clear()
        clipAudioFadeOuts.clear()
        runCatching {
            val savedFades = JSONObject(prefs.getString("clip_audio_fade_ins", "{}") ?: "{}")
            savedFades.keys().forEach { key -> savedFades.optLong(key, -1L).takeIf { it in listOf(250L, 500L, 1000L) }?.let { clipAudioFadeIns[key] = it } }
        }
        runCatching {
            val savedFades = JSONObject(prefs.getString("clip_audio_fade_outs", "{}") ?: "{}")
            savedFades.keys().forEach { key -> savedFades.optLong(key, -1L).takeIf { it in listOf(250L, 500L, 1000L) }?.let { clipAudioFadeOuts[key] = it } }
        }
        speedInput.setText(prefs.getString("clip_speed", "1.0"))
        outputNameInput.setText(prefs.getString("output_name", "SmartVideoProject"))
        originalVolumeInput.setText(prefs.getString("original_volume", "1.0"))
        musicVolumeInput.setText(prefs.getString("music_volume", "0.8"))
        exportFrameRate = prefs.getInt("export_frame_rate", 0).takeIf { it in listOf(0, 30, 60) } ?: 0
        frameRateButton.text = if (exportFrameRate == 0) "Export frame rate: Source" else "Export frame rate: " + exportFrameRate + " FPS (source-limited)"
        exportHeight = prefs.getInt("export_height", 0).takeIf { it in listOf(0, 480, 720, 1080, 1440, 2160) } ?: 0
        resolutionButton.text = if (exportHeight == 0) "Export resolution: Original" else "Export resolution: " + exportHeight + "p"
        exportAspect = prefs.getInt("export_aspect", 0).takeIf { it in 0..3 } ?: 0
        subtitlePositionPreset = prefs.getInt("subtitle_position", 0).takeIf { it in 0..3 } ?: 0
        subtitleColorPreset = prefs.getInt("subtitle_color", 0).takeIf { it in 0..4 } ?: 0
        subtitleSizePreset = prefs.getInt("subtitle_size", 1).takeIf { it in 0..2 } ?: 1
        subtitleBackgroundPreset = prefs.getInt("subtitle_background", 0).takeIf { it in 0..2 } ?: 0
        subtitleShadowPreset = prefs.getInt("subtitle_shadow", 0).takeIf { it in 0..2 } ?: 0
        subtitleOutlinePreset = prefs.getInt("subtitle_outline", 0).takeIf { it in 0..2 } ?: 0
        subtitleFontPreset = prefs.getInt("subtitle_font", 0).takeIf { it in 0..2 } ?: 0
        aspectRatioButton.text = when (exportAspect) {
            1 -> "Aspect ratio: 16:9 (landscape)"
            2 -> "Aspect ratio: 9:16 (portrait)"
            3 -> "Aspect ratio: 1:1 (square)"
            else -> "Aspect ratio: Original"
        }
        rotationDegrees = prefs.getFloat("rotation_degrees", 0f).takeIf { it in listOf(0f, 90f, 180f, 270f) } ?: 0f
        rotationButton.text = "Rotate: " + rotationDegrees.toInt() + "°"
        cropLevel = prefs.getInt("crop_level", 0).takeIf { it in 0..2 } ?: 0
        cropButton.text = when (cropLevel) {
            1 -> "Crop / Zoom: 10%"
            2 -> "Crop / Zoom: 25%"
            else -> "Crop / Zoom: Full frame"
        }
        kenBurnsMode = prefs.getInt("ken_burns_mode", 0).takeIf { it in 0..3 } ?: 0
        kenBurnsButton.text = when (kenBurnsMode) {
            1 -> "Ken Burns: Zoom in"
            2 -> "Ken Burns: Zoom out"
            3 -> "Ken Burns: Pan"
            else -> "Ken Burns: Off"
        }
        watermarkPosition = prefs.getInt("watermark_position", 0).takeIf { it in 0..3 } ?: 0
        watermarkPositionButton.text = when (watermarkPosition) {
            1 -> "Text position: Top-right"
            2 -> "Text position: Bottom-left"
            3 -> "Text position: Bottom-right"
            else -> "Text position: Top-left"
        }
        watermarkColorPreset = prefs.getInt("watermark_color", 0).takeIf { it in 0..3 } ?: 0
        watermarkColorButton.text = when (watermarkColorPreset) {
            1 -> "Text color: Yellow"
            2 -> "Text color: Red"
            3 -> "Text color: Cyan"
            else -> "Text color: White"
        }
        watermarkSizePreset = prefs.getInt("watermark_size", 1).takeIf { it in 0..2 } ?: 1
        watermarkSizeButton.text = when (watermarkSizePreset) {
            0 -> "Text size: Small"
            2 -> "Text size: Large"
            else -> "Text size: Medium"
        }
        filterPreset = prefs.getInt("filter_preset", 0).takeIf { it in 0..2 } ?: 0
        filterButton.text = when (filterPreset) {
            1 -> "Color filter: Grayscale"
            2 -> "Color filter: Inverted"
            else -> "Color filter: Original"
        }
        blurPreset = prefs.getInt("blur_preset", 0).takeIf { it in 0..2 } ?: 0
        blurButton.text = when (blurPreset) {
            1 -> "Blur: Light"
            2 -> "Blur: Strong"
            else -> "Blur: Off"
        }
        overlayInput.setText(prefs.getString("overlay_text", ""))
        overlayOpacityInput.setText(prefs.getString("overlay_opacity", "0.9"))
        contrastInput.setText(prefs.getString("contrast", "0"))
        brightnessInput.setText(prefs.getString("brightness", "0"))
        saturationInput.setText(prefs.getString("saturation", "0"))
        hueInput.setText(prefs.getString("hue", "0"))
        lightnessInput.setText(prefs.getString("lightness", "0"))
        muteOriginalButton.text = if (muteOriginalAudio) "Original audio: OFF" else "Original audio: ON"
        mutedClipKeys.clear()
        prefs.getString("muted_clip_keys", "").orEmpty().lineSequence().filter { it.isNotBlank() }.forEach { mutedClipKeys.add(it) }
        selectedClipIndex = prefs.getInt("selected", 0).coerceIn(0, (videoClips.size - 1).coerceAtLeast(0))
        runCatching {
            val starts = JSONObject(prefs.getString("trim_starts", "{}") ?: "{}")
            starts.keys().forEach { key -> trimStarts[key] = starts.getLong(key) }
            val ends = JSONObject(prefs.getString("trim_ends", "{}") ?: "{}")
            ends.keys().forEach { key -> trimEnds[key] = ends.getLong(key) }
            val gains = JSONObject(prefs.getString("clip_audio_gains", "{}") ?: "{}")
            gains.keys().forEach { key -> gains.optDouble(key, 1.0).toFloat().takeIf { it in 0f..1f }?.let { clipAudioGains[key] = it } }
        }
        if (prefs.getInt("trim_unit_version", 1) < 2) {
            trimStarts.keys.toList().forEach { key -> trimStarts[key] = (trimStarts[key] ?: 0L) * 1000L }
            trimEnds.keys.toList().forEach { key -> trimEnds[key] = (trimEnds[key] ?: 0L) * 1000L }
        }
        clipGroupNames.clear()
        runCatching {
            val savedGroups = JSONObject(prefs.getString("clip_group_names", "{}") ?: "{}")
            savedGroups.keys().forEach { key -> savedGroups.optString(key).trim().takeIf { it.isNotEmpty() }?.let { clipGroupNames[key] = it } }
        }
        if (TimelineKeyValidation.isValidSavedKeys(savedClipKeys, videoClips.size)) {
            clipKeys.addAll(savedClipKeys.orEmpty())
        } else {
            val seenLegacyUris = mutableSetOf<String>()
            videoClips.forEach { uri ->
                val legacyKey = uri.toString()
                val key = if (seenLegacyUris.add(legacyKey)) legacyKey else UUID.randomUUID().toString()
                if (key != legacyKey) {
                    trimStarts[legacyKey]?.let { trimStarts[key] = it }
                    trimEnds[legacyKey]?.let { trimEnds[key] = it }
                }
                clipKeys.add(key)
            }
        }
        timedCaptions.clear()
        runCatching {
            val savedCaptions = org.json.JSONArray(prefs.getString("timed_captions", "[]") ?: "[]")
            for (i in 0 until savedCaptions.length()) {
                val item = savedCaptions.optJSONObject(i) ?: continue
                val textValue = item.optString("text", "").trim()
                val start = item.optLong("start_us", -1L)
                val end = item.optLong("end_us", -1L)
                val clipKey = item.optString("clip_key", clipKeys.firstOrNull().orEmpty())
                if (clipKey in clipKeys && textValue.isNotBlank() && start >= 0L && end > start) timedCaptions.add(CaptionSegment(clipKey, textValue, start, end))
            }
        }
        refreshClipList()
        loadSelectedTrim()
        restoringProject = false
        saveProject()
        // Restoring a draft must not start a decoder automatically. Some devices/codecs
        // can terminate the Activity during decoder initialization; preview stays user-initiated.
        player?.stop()
        player?.clearMediaItems()
        if (videoClips.isNotEmpty()) status.text = "Draft restored automatically. Tap a clip to preview."
    }

    private fun captureTimelineSnapshot(): TimelineSnapshot = TimelineSnapshot(
        videoClips.toList(), clipKeys.toList(), trimStarts.toMap(), trimEnds.toMap(),
        timedCaptions.toList(), clipAudioGains.toMap(), mutedClipKeys.toSet(),
        clipAudioFadeIns.toMap(), clipAudioFadeOuts.toMap(), clipGroupNames.toMap()
    )

    private fun restoreTimelineSnapshot(snapshot: TimelineSnapshot) {
        videoClips.clear()
        videoClips.addAll(snapshot.clips)
        clipKeys.clear()
        clipKeys.addAll(snapshot.keys)
        clipGroupNames.clear()
        clipGroupNames.putAll(snapshot.groupNames)
        trimStarts.clear()
        trimStarts.putAll(snapshot.starts)
        trimEnds.clear()
        trimEnds.putAll(snapshot.ends)
        timedCaptions.clear()
        timedCaptions.addAll(snapshot.captions)
        clipAudioGains.clear()
        clipAudioGains.putAll(snapshot.audioGains)
        mutedClipKeys.clear()
        mutedClipKeys.addAll(snapshot.mutedKeys)
        clipAudioFadeIns.clear()
        clipAudioFadeIns.putAll(snapshot.fadeIns)
        clipAudioFadeOuts.clear()
        clipAudioFadeOuts.putAll(snapshot.fadeOuts)
        selectedClipIndex = selectedClipIndex.coerceIn(0, (videoClips.size - 1).coerceAtLeast(0))
        loadSelectedTrim()
        saveProject()
        refreshClipList()
        // Undo/redo restores timeline state only; it must not initialize a decoder.
        player?.stop()
        player?.clearMediaItems()
    }

    private fun pushHistory() {
        undoStack.addLast(captureTimelineSnapshot())
        while (undoStack.size > 30) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun undoEdit() {
        if (undoStack.isEmpty()) { toast("Nothing to undo."); return }
        redoStack.addLast(captureTimelineSnapshot())
        restoreTimelineSnapshot(undoStack.removeLast())
        status.text = "Last timeline change undone, including clip subtitles and audio settings."
    }

    private fun redoEdit() {
        if (redoStack.isEmpty()) { toast("Nothing to redo."); return }
        undoStack.addLast(captureTimelineSnapshot())
        restoreTimelineSnapshot(redoStack.removeLast())
        status.text = "Timeline change restored, including clip subtitles and audio settings."
    }
    private fun reverseTimelineOrder() {
        if (videoClips.size < 2) {
            toast("Add at least two clips to reverse the timeline.")
            return
        }
        saveSelectedTrim()
        val selectedKey = clipKeys.getOrNull(selectedClipIndex)
        pushHistory()
        videoClips.reverse()
        clipKeys.reverse()
        selectedClipIndex = selectedKey?.let { clipKeys.indexOf(it) }?.takeIf { it >= 0 } ?: 0
        loadSelectedTrim()
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "Timeline order reversed. Undo can restore the previous order."
    }

    private fun moveClip(index: Int, delta: Int) {
        saveSelectedTrim()
        val target = index + delta
        if (index !in videoClips.indices || target !in videoClips.indices) {
            toast("There is no clip in that position.")
            return
        }
        pushHistory()
        val item = videoClips.removeAt(index)
        val itemKey = clipKeys.removeAt(index)
        videoClips.add(target, item)
        clipKeys.add(target, itemKey)
        selectedClipIndex = target
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "Timeline order updated."
    }

    private fun previewFirstClip() {
        val uri = videoClips.firstOrNull() ?: return
        player?.setMediaItem(MediaItem.fromUri(uri))
        player?.prepare()
        player?.playWhenReady = false
    }

    private fun showSelectedClipInformation() {
        val uri = videoClips.getOrNull(selectedClipIndex)
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (uri == null || key == null) { toast("Select a clip first."); return }
        saveSelectedTrim()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)?.equals("yes", true) == true
            val fps = sourceFrameRate(uri, key)
            val start = trimStarts[key] ?: 0L
            val end = (trimEnds[key] ?: duration).coerceAtMost(duration)
            val effective = (end - start).coerceAtLeast(0L)
            val details = "Source duration: ${formatSeconds(duration)} s\n" +
                "Current trim: ${formatSeconds(start)} – ${formatSeconds(end)} s\n" +
                "Edited duration: ${formatSeconds(effective)} s\n" +
                "Resolution: ${width} × ${height}\n" +
                "Rotation metadata: ${rotation}°\n" +
                "Frame rate: ${String.format(Locale.US, "%.2f", fps)} FPS\n" +
                "Audio track: ${if (hasAudio) "Detected" else "Not detected"}"
            AlertDialog.Builder(this).setTitle("Selected clip • ${selectedClipIndex + 1}")
                .setMessage(details).setPositiveButton("OK", null).show()
        } catch (t: Throwable) {
            AlertDialog.Builder(this).setTitle("Clip information unavailable")
                .setMessage(t.message ?: "Could not read this video's metadata.")
                .setPositiveButton("OK", null).show()
        } finally { runCatching { retriever.release() } }
    }

    private fun showSmartTrimPresets() {
        if (videoClips.getOrNull(selectedClipIndex) == null) { toast("Select a clip first."); return }
        val options = arrayOf(
            "Remove first 1 second",
            "Remove last 1 second",
            "Remove first and last 1 second",
            "Keep centered 15 seconds"
        )
        AlertDialog.Builder(this).setTitle("Non-destructive smart trim")
            .setMessage("Choose a trim preset. Your source video is never modified; Undo restores the previous trim.")
            .setItems(options) { _, which -> applySmartTrimPreset(which) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun applySmartTrimPreset(preset: Int) {
        val uri = videoClips.getOrNull(selectedClipIndex)
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (uri == null || key == null) { toast("Select a clip first."); return }
        saveSelectedTrim()
        val retriever = MediaMetadataRetriever()
        val duration = try {
            retriever.setDataSource(this, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (t: Throwable) {
            toast("Could not read video duration: ${t.message ?: "unsupported file"}")
            return
        } finally { runCatching { retriever.release() } }
        if (duration < 1000L) { toast("This clip is too short for smart trim presets."); return }
        val oldStart = trimStarts[key] ?: 0L
        val oldEnd = (trimEnds[key] ?: duration).coerceAtMost(duration)
        val range = oldEnd - oldStart
        if (range < 1000L) { toast("Current selected range is too short."); return }
        val newRange = when (preset) {
            0 -> (oldStart + 1000L) to oldEnd
            1 -> oldStart to (oldEnd - 1000L)
            2 -> (oldStart + 1000L) to (oldEnd - 1000L)
            3 -> {
                val keep = minOf(15_000L, range)
                val start = oldStart + (range - keep) / 2L
                start to (start + keep)
            }
            else -> return
        }
        if (newRange.first >= newRange.second) { toast("Preset would leave no usable video."); return }
        pushHistory()
        trimStarts[key] = newRange.first
        trimEnds[key] = newRange.second
        loadSelectedTrim()
        saveProject()
        previewSelectedClip()
        status.text = "Smart trim applied: ${formatSeconds(newRange.first)}–${formatSeconds(newRange.second)} s. Undo is available."
    }

    private data class SilenceRange(val startMs: Long, val endMs: Long)

    private fun detectSilenceInSelectedClip() {
        if (silenceScanRunning) { toast("Silence scan is already running."); return }
        val index = selectedClipIndex
        val uri = videoClips.getOrNull(index)
        val key = clipKeys.getOrNull(index)
        if (uri == null || key == null) { toast("Select a video clip first."); return }
        saveSelectedTrim()
        val clipStart = trimStarts[key] ?: 0L
        val clipEnd = trimEnds[key]
        silenceScanCancelled = false
        silenceScanRunning = true
        val dialog = AlertDialog.Builder(this).setTitle("Detecting silent sections")
            .setMessage("Decoding audio and measuring sound level…")
            .setNegativeButton("Cancel scan") { _, _ -> silenceScanCancelled = true }
            .setOnCancelListener { silenceScanCancelled = true }.create()
        dialog.show()
        Thread {
            var ranges = emptyList<SilenceRange>()
            var error: String? = null
            try {
                ranges = scanAudioSilence(uri, clipStart, clipEnd) { scannedMs ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && dialog.isShowing) {
                            dialog.setMessage("Analyzed audio through ${formatSeconds(scannedMs)} s…")
                        }
                    }
                }
            } catch (t: Throwable) { error = t.message ?: "Audio could not be analyzed." }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (dialog.isShowing) dialog.dismiss()
                silenceScanRunning = false
                if (silenceScanCancelled) {
                    status.text = "Silence scan cancelled. Timeline unchanged."
                    toast("Silence scan cancelled.")
                    return@runOnUiThread
                }
                if (selectedClipIndex != index || clipKeys.getOrNull(index) != key) {
                    toast("Clip selection changed. Run the scan again.")
                    return@runOnUiThread
                }
                if (error != null) {
                    AlertDialog.Builder(this).setTitle("Silence detection failed").setMessage(error)
                        .setPositiveButton("OK", null).show()
                    return@runOnUiThread
                }
                if (ranges.isEmpty()) {
                    status.text = "No silent sections of at least 0.5 seconds detected."
                    toast("No qualifying silent sections found.")
                    return@runOnUiThread
                }
                val labels = ranges.map { "${formatSeconds(it.startMs)}–${formatSeconds(it.endMs)} s  (${formatSeconds(it.endMs - it.startMs)} s)" }.toTypedArray()
                AlertDialog.Builder(this).setTitle("Detected silence • ${ranges.size} section(s)")
                    .setMessage("Audio-only RMS scan, threshold −42 dBFS, minimum 0.5 seconds. Review the ranges before making timeline cuts.")
                    .setItems(labels) { _, which ->
                        val range = ranges[which]
                        val relative = (range.startMs - clipStart).coerceAtLeast(0L)
                        player?.pause()
                        player?.seekTo(relative)
                        status.text = "Silence candidate: ${labels[which]}. Use Split / trim to edit it."
                    }
                    .setPositiveButton("Create review cuts") { _, _ ->
                        val boundaries = ranges.flatMap { listOf(it.startMs, it.endMs) }
                        splitSelectedClipAtAbsolutePositions(index, key, uri, clipStart, clipEnd, boundaries)
                    }.setNeutralButton("Remove silent parts") { _, _ ->
                        removeDetectedSilence(index, key, uri, clipStart, clipEnd, ranges)
                    }.setNegativeButton("Close", null).show()
                status.text = "Silence scan complete: ${ranges.size} candidate section(s). Review before deleting."
            }
        }.start()
    }

    private fun removeDetectedSilence(
        originalIndex: Int,
        originalKey: String,
        uri: Uri,
        clipStartMs: Long,
        clipEndMs: Long?,
        detectedRanges: List<SilenceRange>
    ) {
        if (selectedClipIndex != originalIndex || clipKeys.getOrNull(originalIndex) != originalKey ||
            videoClips.getOrNull(originalIndex) != uri) {
            toast("Selected clip changed. Run silence detection again.")
            return
        }
        val sourceDurationMs = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }
        }.getOrDefault(0L)
        if (sourceDurationMs <= 0L) {
            toast("Cannot safely determine source duration. Original clip kept.")
            return
        }
        val effectiveEndMs = (clipEndMs ?: sourceDurationMs).coerceAtMost(sourceDurationMs)
        if (effectiveEndMs - clipStartMs < 250L) {
            toast("Selected trim is too short. Original clip kept.")
            return
        }
        val normalized = detectedRanges.mapNotNull { range ->
            val start = range.startMs.coerceIn(clipStartMs, effectiveEndMs)
            val end = range.endMs.coerceIn(clipStartMs, effectiveEndMs)
            if (end - start >= 250L) SilenceRange(start, end) else null
        }.sortedBy { it.startMs }
        if (normalized.isEmpty()) {
            toast("No valid silent ranges to remove.")
            return
        }
        val merged = mutableListOf<SilenceRange>()
        normalized.forEach { range ->
            val previous = merged.lastOrNull()
            if (previous != null && range.startMs <= previous.endMs) {
                merged[merged.lastIndex] = SilenceRange(previous.startMs, maxOf(previous.endMs, range.endMs))
            } else merged.add(range)
        }
        val keptSegments = mutableListOf<Pair<Long, Long>>()
        var cursor = clipStartMs
        merged.forEach { silence ->
            if (silence.startMs - cursor >= 250L) keptSegments.add(cursor to silence.startMs)
            cursor = maxOf(cursor, silence.endMs)
        }
        if (effectiveEndMs - cursor >= 250L) keptSegments.add(cursor to effectiveEndMs)
        if (keptSegments.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No audible section remains")
                .setMessage("The detected silence covers the selected trim. The clip was not removed. Adjust the trim or keep the original clip.")
                .setPositiveButton("OK", null).show()
            return
        }
        pushHistory()
        videoClips.removeAt(originalIndex)
        clipKeys.removeAt(originalIndex)
        trimStarts.remove(originalKey)
        trimEnds.remove(originalKey)
        val newKeys = keptSegments.indices.map { segmentIndex ->
            if (segmentIndex == 0) originalKey else UUID.randomUUID().toString()
        }
        keptSegments.forEachIndexed { segmentIndex, segment ->
            val segmentKey = newKeys[segmentIndex]
            trimStarts[segmentKey] = segment.first
            trimEnds[segmentKey] = segment.second
            videoClips.add(originalIndex + segmentIndex, uri)
            clipKeys.add(originalIndex + segmentIndex, segmentKey)
        }
        selectedClipIndex = originalIndex
        loadSelectedTrim()
        saveProject()
        refreshClipList()
        previewSelectedClip()
        val removedMs = merged.sumOf { it.endMs - it.startMs }
        status.text = "Removed " + formatSeconds(removedMs) + " seconds of detected silence. Undo restores the original clip."
        toast("Silent sections removed. One Undo restores the original clip.")
    }
    private fun scanAudioSilence(
        uri: Uri,
        trimStartMs: Long,
        trimEndMs: Long?,
        onProgress: (Long) -> Unit
    ): List<SilenceRange> {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(this, uri, null)
            var audioTrack = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) { audioTrack = i; inputFormat = format; break }
            }
            if (audioTrack < 0 || inputFormat == null) throw IllegalArgumentException("This video has no audio track.")
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: throw IllegalArgumentException("Unknown audio format.")
            val sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            if (sampleRate <= 0) throw IllegalArgumentException("Invalid audio sample rate.")
            extractor.selectTrack(audioTrack)
            extractor.seekTo(trimStartMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            val silence = mutableListOf<SilenceRange>()
            var silenceStartUs: Long? = null
            var lastSilenceEndUs = 0L
            var inputDone = false
            var outputDone = false
            var lastProgressMs = trimStartMs
            var decodedDurationMs = trimStartMs
            val maxDurationMs = minOf(trimEndMs ?: Long.MAX_VALUE, trimStartMs + 10 * 60 * 1000L)
            val threshold = 10.0.pow(-42.0 / 20.0)
            while (!outputDone && !silenceScanCancelled) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex) ?: throw IllegalStateException("Audio decoder input unavailable.")
                        inputBuffer.clear()
                        val size = extractor.readSampleData(inputBuffer, 0)
                        val pts = extractor.sampleTime
                        if (size < 0 || pts < 0 || pts / 1000L >= maxDurationMs) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, pts, 0)
                            extractor.advance()
                        }
                    }
                }
                val outputIndex = decoder.dequeueOutputBuffer(info, 10_000)
                if (outputIndex >= 0) {
                    if (info.size > 0) {
                        val output = decoder.getOutputBuffer(outputIndex)
                        if (output != null) {
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            val outputFormat = decoder.outputFormat
                            val pcmEncoding = if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING))
                                outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                            if (pcmEncoding != AudioFormat.ENCODING_PCM_16BIT) {
                                throw IllegalArgumentException("This device decoder returned unsupported PCM audio format.")
                            }
                            val samples = output.slice().order(java.nio.ByteOrder.LITTLE_ENDIAN)
                            val sampleCount = samples.remaining() / 2
                            var sumSquares = 0.0
                            for (i in 0 until sampleCount) {
                                val value = samples.short.toDouble() / 32768.0
                                sumSquares += value * value
                            }
                            val frames = sampleCount / channels
                            val durationUs = frames.toLong() * 1_000_000L / sampleRate
                            val startUs = info.presentationTimeUs.coerceAtLeast(trimStartMs * 1000L)
                            val endUs = startUs + durationUs
                            decodedDurationMs = endUs / 1000L
                            val rms = if (sampleCount > 0) kotlin.math.sqrt(sumSquares / sampleCount) else 0.0
                            val isSilent = rms <= threshold && durationUs > 0
                            if (isSilent) {
                                if (silenceStartUs == null) silenceStartUs = startUs
                                lastSilenceEndUs = endUs
                            } else {
                                val start = silenceStartUs
                                if (start != null && lastSilenceEndUs - start >= 500_000L) {
                                    silence.add(SilenceRange(start / 1000L, lastSilenceEndUs / 1000L))
                                }
                                silenceStartUs = null
                            }
                            if (decodedDurationMs - lastProgressMs >= 2000L) {
                                lastProgressMs = decodedDurationMs
                                onProgress(decodedDurationMs)
                            }
                        }
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    decoder.releaseOutputBuffer(outputIndex, false)
                } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val changed = decoder.outputFormat
                    if (changed.containsKey(MediaFormat.KEY_SAMPLE_RATE) && changed.getInteger(MediaFormat.KEY_SAMPLE_RATE) != sampleRate) {
                        throw IllegalArgumentException("Audio sample-rate conversion is not supported by this scan.")
                    }
                }
                if (decodedDurationMs >= maxDurationMs) outputDone = true
            }
            if (silenceScanCancelled) return emptyList()
            val pending = silenceStartUs
            if (pending != null && lastSilenceEndUs - pending >= 500_000L) {
                silence.add(SilenceRange(pending / 1000L, lastSilenceEndUs / 1000L))
            }
            return silence
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun splitSelectedClip() {
        val playheadMs = player?.currentPosition ?: 0L
        if (playheadMs <= 0L) {
            toast("Play the selected clip, pause at the split point, then tap Split.")
            return
        }
        splitSelectedClipAtRelativePosition(playheadMs)
    }

    private fun splitSelectedClipAtRelativePosition(playheadMs: Long) {
        val index = selectedClipIndex
        val uri = videoClips.getOrNull(index)
        val key = clipKeys.getOrNull(index)
        if (uri == null || key == null) { toast("Select a clip first."); return }
        saveSelectedTrim()
        val originalStartMs = trimStarts[key] ?: 0L
        val originalEndMs = trimEnds[key]
        val splitAtMs = originalStartMs + playheadMs
        if (splitAtMs <= originalStartMs || (originalEndMs != null && splitAtMs >= originalEndMs)) {
            toast("Split point must be inside the selected clip."); return
        }
        pushHistory()
        val secondKey = UUID.randomUUID().toString()
        trimEnds[key] = splitAtMs
        trimStarts[secondKey] = splitAtMs
        if (originalEndMs != null) trimEnds[secondKey] = originalEndMs

        // Preserve per-clip sound settings on both halves of the split.
        clipAudioGains[key]?.let { clipAudioGains[secondKey] = it }
        if (key in mutedClipKeys) mutedClipKeys.add(secondKey)
        clipAudioFadeIns[key]?.let { clipAudioFadeIns[secondKey] = it }
        clipAudioFadeOuts[key]?.let { clipAudioFadeOuts[secondKey] = it }

        // Subtitle timestamps are clip-local. Rebase the right side to the new clip.
        val splitUs = playheadMs.coerceAtLeast(0L) * 1_000L
        val splitCaptions = timedCaptions.filter { it.clipKey == key }
        val rightCaptions = mutableListOf<CaptionSegment>()
        splitCaptions.forEach { caption ->
            when {
                caption.endUs <= splitUs -> Unit
                caption.startUs >= splitUs -> {
                    timedCaptions.remove(caption)
                    rightCaptions.add(caption.copy(clipKey = secondKey, startUs = caption.startUs - splitUs, endUs = caption.endUs - splitUs))
                }
                else -> {
                    val position = timedCaptions.indexOf(caption)
                    if (position >= 0) timedCaptions[position] = caption.copy(endUs = splitUs)
                    rightCaptions.add(caption.copy(clipKey = secondKey, startUs = 0L, endUs = caption.endUs - splitUs))
                }
            }
        }
        timedCaptions.addAll(rightCaptions)
        timedCaptions.sortBy { it.startUs }

        videoClips.add(index + 1, uri)
        clipKeys.add(index + 1, secondKey)
        selectedClipIndex = index + 1
        restoringProject = true
        loadSelectedTrim()
        restoringProject = false
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "Clip split at " + formatSeconds(splitAtMs) + " seconds. Both parts can be trimmed independently."
    }

    private fun detectSceneCutsInSelectedClip() {
        if (sceneScanRunning) { toast("Scene detection is already running."); return }
        val index = selectedClipIndex
        val uri = videoClips.getOrNull(index)
        val key = clipKeys.getOrNull(index)
        if (uri == null || key == null) { toast("Select a video clip first."); return }
        saveSelectedTrim()
        val startMs = trimStarts[key] ?: 0L
        val endLimit = trimEnds[key]
        sceneScanCancelled = false
        sceneScanRunning = true
        status.text = "Scene detection running…"
        val scanDialog = AlertDialog.Builder(this)
            .setTitle("Detecting scene cuts")
            .setMessage("Preparing frame analysis…")
            .setNegativeButton("Cancel scan") { _, _ -> sceneScanCancelled = true }
            .setOnCancelListener { sceneScanCancelled = true }
            .create()
        scanDialog.show()
        Thread {
            val cuts = mutableListOf<Long>()
            var error: String? = null
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, uri)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val endMs = (endLimit ?: duration).coerceAtMost(duration)
                if (endMs - startMs < 2500L) throw IllegalStateException("Selected clip is too short for scene detection.")
                var previous: Bitmap? = null
                var lastCut = startMs
                var sampleMs = startMs + 500L
                var samples = 0
                while (sampleMs < endMs - 250L && samples < 400 && !sceneScanCancelled) {
                    if (samples % 10 == 0) {
                        val progressText = "Analyzed $samples frames • ${formatSeconds(sampleMs)} s"
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed && scanDialog.isShowing) scanDialog.setMessage(progressText)
                        }
                    }
                    val frame = retriever.getFrameAtTime(sampleMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (frame != null) {
                        val scaled = Bitmap.createScaledBitmap(frame, 32, 18, true)
                        if (scaled !== frame) frame.recycle()
                        val prior = previous
                        if (prior != null) {
                            var difference = 0L
                            for (y in 0 until 18) for (x in 0 until 32) {
                                val a = prior.getPixel(x, y)
                                val b = scaled.getPixel(x, y)
                                difference += kotlin.math.abs(Color.red(a) - Color.red(b))
                                difference += kotlin.math.abs(Color.green(a) - Color.green(b))
                                difference += kotlin.math.abs(Color.blue(a) - Color.blue(b))
                            }
                            val score = difference.toDouble() / (32.0 * 18.0 * 3.0 * 255.0)
                            if (score >= 0.30 && sampleMs - lastCut >= 1500L) {
                                cuts.add(sampleMs)
                                lastCut = sampleMs
                            }
                        }
                        previous?.recycle()
                        previous = scaled
                    }
                    sampleMs += 750L
                    samples++
                }
                previous?.recycle()
            } catch (t: Throwable) { error = t.message ?: "Could not analyze this clip." }
            finally { runCatching { retriever.release() } }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (scanDialog.isShowing) scanDialog.dismiss()
                sceneScanRunning = false
                if (sceneScanCancelled) {
                    status.text = "Scene detection cancelled. Your timeline was not changed."
                    toast("Scene scan cancelled.")
                    return@runOnUiThread
                }
                if (selectedClipIndex != index || clipKeys.getOrNull(index) != key) { toast("Selection changed. Run scene detection again."); return@runOnUiThread }
                if (error != null) { status.text = "Scene detection failed."; AlertDialog.Builder(this).setMessage(error).setPositiveButton("OK", null).show(); return@runOnUiThread }
                if (cuts.isEmpty()) { status.text = "No likely scene cuts detected."; toast("No clear scene changes found. Try another clip."); return@runOnUiThread }
                val labels = cuts.map { formatSeconds(it) + " s" }.toTypedArray()
                AlertDialog.Builder(this).setTitle("Likely scene cuts • ${cuts.size}")
                    .setItems(labels) { _, which ->
                        val absoluteMs = cuts[which]
                        val relativeMs = absoluteMs - startMs
                        player?.pause()
                        player?.seekTo(relativeMs)
                        AlertDialog.Builder(this).setTitle("Split at ${formatSeconds(absoluteMs)} s?")
                            .setMessage("This is an experimental frame-change estimate, not AI scene understanding. You can Undo the split.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Split") { _, _ -> splitSelectedClipAtRelativePosition(relativeMs) }.show()
                    }.setPositiveButton("Split all ${cuts.size}") { _, _ ->
                        splitSelectedClipAtAbsolutePositions(index, key, uri, startMs, endLimit, cuts)
                    }.setNegativeButton("Close", null).show()
                status.text = "Scene scan complete: ${cuts.size} likely cut(s) found. Review before splitting."
            }
        }.start()
    }

    private fun splitSelectedClipAtAbsolutePositions(
        originalIndex: Int,
        originalKey: String,
        uri: Uri,
        originalStartMs: Long,
        originalEndMs: Long?,
        detectedCuts: List<Long>
    ) {
        if (selectedClipIndex != originalIndex || clipKeys.getOrNull(originalIndex) != originalKey) {
            toast("Selected clip changed. Run scene detection again.")
            return
        }
        val validCuts = detectedCuts.distinct().sorted().filter { cut ->
            cut > originalStartMs + 250L && (originalEndMs == null || cut < originalEndMs - 250L)
        }
        if (validCuts.isEmpty()) {
            toast("No valid scene cut positions remain inside this clip.")
            return
        }
        pushHistory()
        trimStarts[originalKey] = originalStartMs
        trimEnds[originalKey] = validCuts.first()
        var insertAt = originalIndex + 1
        validCuts.forEachIndexed { cutIndex, cutMs ->
            val newKey = UUID.randomUUID().toString()
            trimStarts[newKey] = cutMs
            val nextCut = validCuts.getOrNull(cutIndex + 1)
            if (nextCut != null) trimEnds[newKey] = nextCut
            else if (originalEndMs != null) trimEnds[newKey] = originalEndMs
            videoClips.add(insertAt, uri)
            clipKeys.add(insertAt, newKey)
            insertAt++
        }
        selectedClipIndex = originalIndex
        restoringProject = true
        loadSelectedTrim()
        restoringProject = false
        saveProject()
        refreshClipList()
        previewSelectedClip()
        status.text = "Automation split this clip into ${validCuts.size + 1} parts at ${validCuts.size} detected scene changes. Undo once to restore the original clip."
        toast("Split into ${validCuts.size + 1} clips. One Undo restores the original.")
    }

    private fun getAudioDurationUs(uri: Uri): Long {
        val metadataDurationUs = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, uri)
                val durationMs = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
                )?.toLongOrNull() ?: 0L
                durationMs.coerceAtLeast(0L) * 1_000L
            } finally {
                retriever.release()
            }
        }.getOrDefault(0L)
        if (metadataDurationUs > 0L) return metadataDurationUs

        // Some document providers fail MediaMetadataRetriever but still expose
        // track metadata through MediaExtractor. Use the longest track duration.
        return runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(this, uri, null)
                (0 until extractor.trackCount).mapNotNull { trackIndex ->
                    val format = extractor.getTrackFormat(trackIndex)
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION).takeIf { it > 0L }
                    } else {
                        null
                    }
                }.maxOrNull() ?: 0L
            } finally {
                extractor.release()
            }
        }.getOrDefault(0L)
    }

    private fun canReadMediaUri(uri: Uri): Boolean {
        if (uri.scheme == "file") return uri.path?.let { File(it).isFile && File(it).canRead() } == true
        // Document providers expose different read APIs; probe safely before rejecting a URI.
        val descriptorReadable = runCatching {
            contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
        if (descriptorReadable) return true
        val assetReadable = runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
        if (assetReadable) return true
        return runCatching {
            contentResolver.openInputStream(uri)?.use { it.read() >= -1 } ?: false
        }.getOrDefault(false)
    }

    private fun exportProject(allowLowStorage: Boolean = false) {
        if (videoClips.isEmpty()) {
            toast("Add at least one video clip first.")
            return
        }
        val unreadableClip = videoClips.indexOfFirst { !canReadMediaUri(it) }
        if (unreadableClip >= 0) {
            toast("Cannot access clip ${unreadableClip + 1}. Re-import that video and try again.")
            return
        }
        if (backgroundMusic?.let { !canReadMediaUri(it) } == true) {
            toast("Cannot access the selected music. Re-import the audio file.")
            return
        }
        if (extraAudioTracks.any { !canReadMediaUri(it) }) {
            toast("Cannot access an audio / SFX track. Re-import the missing track.")
            return
        }
        val unreadableImage = imageOverlayUris.indexOfFirst { !canReadMediaUri(it) }
        if (unreadableImage >= 0) {
            toast("Cannot access sticker image ${unreadableImage + 1}. Re-select that image.")
            return
        }
        if (transformer != null) {
            toast("An export is already running.")
            return
        }
        if (!saveSelectedTrim()) {
            toast("Invalid trim values. Start must be non-negative and end must be greater than start.")
            return
        }
        val invalidTrim = videoClips.indices.any { index ->
            val key = clipKeys[index]
            val start = trimStarts[key] ?: 0L
            val end = trimEnds[key]
            val sourceDurationMs = getAudioDurationUs(videoClips[index]) / 1_000L
            !TrimRangeValidation.isValid(start, end, sourceDurationMs)
        }
        if (invalidTrim) {
            toast("A clip has an invalid trim range. Check its start/end values.")
            return
        }
        val speed = speedInput.text.toString().toFloatOrNull()
        if (speed == null || speed !in 0.25f..4f) {
            toast("Speed must be between 0.25x and 4x.")
            return
        }
        val invalidClipGain = clipAudioGainInput.text.toString().toFloatOrNull()?.let { it !in 0f..1f } ?: true
        if (invalidClipGain || clipAudioGains.values.any { it !in 0f..1f }) {
            toast("Each clip audio level must be between 0.0 and 1.0.")
            return
        }
        val originalVolume = originalVolumeInput.text.toString().toFloatOrNull()
        val musicVolume = musicVolumeInput.text.toString().toFloatOrNull()
        if (originalVolume == null || originalVolume !in 0f..1f || musicVolume == null || musicVolume !in 0f..1f) {
            toast("Audio volumes must be between 0.0 and 1.0.")
            return
        }
        val contrast = contrastInput.text.toString().toFloatOrNull()
        if (contrast == null || contrast !in -1f..1f) {
            toast("Contrast must be between -1 and 1.")
            return
        }
        val brightness = brightnessInput.text.toString().toFloatOrNull()
        if (brightness == null || brightness !in -1f..1f) {
            toast("Brightness must be between -1 and 1.")
            return
        }
        val saturation = saturationInput.text.toString().toFloatOrNull()
        if (saturation == null || saturation !in -100f..100f) {
            toast("Saturation must be between -100 and 100.")
            return
        }
        val hue = hueInput.text.toString().toFloatOrNull()
        if (hue == null || hue !in -180f..180f) {
            toast("Hue must be between -180 and 180 degrees.")
            return
        }
        val lightness = lightnessInput.text.toString().toFloatOrNull()
        if (lightness == null || lightness !in -100f..100f) {
            toast("Lightness must be between -100 and 100.")
            return
        }
        val overlayOpacity = overlayOpacityInput.text.toString().toFloatOrNull()
        if (overlayOpacity == null || overlayOpacity !in 0f..1f) {
            toast("Overlay opacity must be between 0.0 and 1.0.")
            return
        }

        val editedClips = videoClips.mapIndexed { index, uri ->
            var mediaItem = MediaItem.fromUri(uri)
            val key = clipKeys[index]
            val startMs = trimStarts[key] ?: 0L
            val endMs = trimEnds[key]
            if (startMs > 0 || endMs != null) {
                val builder = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                if (endMs != null) builder.setEndPositionMs(endMs)
                mediaItem = mediaItem.buildUpon()
                    .setClippingConfiguration(builder.build())
                    .build()
            }

            val videoEffects = mutableListOf<androidx.media3.common.Effect>()
            if (kenBurnsMode != 0) {
                val mode = kenBurnsMode
                videoEffects.add(MatrixTransformation { presentationTimeUs ->
                    val progress = (presentationTimeUs / 5_000_000f).coerceIn(0f, 1f)
                    val matrix = Matrix()
                    when (mode) {
                        1 -> {
                            val scale = 1.0f + 0.18f * progress
                            matrix.postScale(scale, scale)
                        }
                        2 -> {
                            val scale = 1.18f - 0.18f * progress
                            matrix.postScale(scale, scale)
                        }
                        3 -> {
                            matrix.postScale(1.16f, 1.16f)
                            matrix.postTranslate(-0.12f + 0.24f * progress, 0f)
                        }
                    }
                    matrix
                })
            }
            if (rotationDegrees != 0f) {
                videoEffects.add(ScaleAndRotateTransformation.Builder().setRotationDegrees(rotationDegrees).build())
            }
            when (cropLevel) {                1 -> videoEffects.add(Crop(-0.9f, 0.9f, -0.9f, 0.9f))
                2 -> videoEffects.add(Crop(-0.75f, 0.75f, -0.75f, 0.75f))
            }
            if (exportHeight > 0) videoEffects.add(Presentation.createForHeight(exportHeight))
            when (exportAspect) {
                1 -> videoEffects.add(Presentation.createForAspectRatio(16f / 9f, Presentation.LAYOUT_SCALE_TO_FIT))
                2 -> videoEffects.add(Presentation.createForAspectRatio(9f / 16f, Presentation.LAYOUT_SCALE_TO_FIT))
                3 -> videoEffects.add(Presentation.createForAspectRatio(1f, Presentation.LAYOUT_SCALE_TO_FIT))
            }
            val overlays = mutableListOf<TextureOverlay>()
            imageOverlayUris.forEachIndexed { imageIndex, imageUri ->
                val sticker = stickerSettings.getOrPut(imageUri.toString()) { StickerSettings(imageOverlayPosition, imageOverlaySize, overlayOpacity) }
                if (!sticker.visible) return@forEachIndexed
                val imageAnchor = when (sticker.position) {
                    0 -> Pair(-0.82f, 0.82f)
                    1 -> Pair(0.82f, 0.82f)
                    2 -> Pair(-0.82f, -0.82f)
                    else -> Pair(0.82f, -0.82f)
                }
                val imageAnchorX = if (imageAnchor.first < 0) -1f else 1f
                val imageAnchorY = if (imageAnchor.second < 0) -1f else 1f
                val imageScale = when (sticker.size) {
                    0 -> 0.18f
                    2 -> 0.38f
                    else -> 0.28f
                }
                val imageSettings = StaticOverlaySettings.Builder()
                    .setScale(imageScale, imageScale)
                    .setBackgroundFrameAnchor(imageAnchor.first, imageAnchor.second)
                    .setOverlayFrameAnchor(imageAnchorX, imageAnchorY)
                    .setAlphaScale(sticker.opacity)
                    .build()
                overlays.add(BitmapOverlay.createStaticBitmapOverlay(this, imageUri, imageSettings))
            }
            val overlayText = overlayInput.text.toString().trim()
            if (overlayText.isNotEmpty()) {
                val anchor = when (watermarkPosition) {
                    1 -> Pair(0.85f, 0.85f)
                    2 -> Pair(-0.85f, -0.85f)
                    3 -> Pair(0.85f, -0.85f)
                    else -> Pair(-0.85f, 0.85f)
                }
                val textSettings = StaticOverlaySettings.Builder()
                    .setBackgroundFrameAnchor(anchor.first, anchor.second)
                    .setOverlayFrameAnchor(if (anchor.first < 0) -1f else 1f, if (anchor.second < 0) -1f else 1f)
                    .setAlphaScale(overlayOpacity)
                    .build()
                val textColor = when (watermarkColorPreset) {
                    1 -> 0xFFFFD54F.toInt()
                    2 -> 0xFFFF5252.toInt()
                    3 -> 0xFF40C4FF.toInt()
                    else -> 0xFFFFFFFF.toInt()
                }
                val textSizeSp = when (watermarkSizePreset) {                    0 -> 14
                    2 -> 28
                    else -> 20
                }
                val styledText = SpannableString(overlayText).apply {
                    setSpan(ForegroundColorSpan(textColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(AbsoluteSizeSpan(textSizeSp, true), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                overlays.add(TextOverlay.createStaticTextOverlay(styledText, textSettings))
            }
            val clipCaptions = timedCaptions.filter { it.clipKey == clipKeys[index] }
            if (clipCaptions.isNotEmpty()) {
                val captionAnchor = when (subtitlePositionPreset) {
                    1 -> Pair(0f, 0.82f)
                    2 -> Pair(-0.82f, -0.82f)
                    3 -> Pair(0.82f, -0.82f)
                    else -> Pair(0f, -0.82f)
                }
                val captionSettings = StaticOverlaySettings.Builder()
                    .setBackgroundFrameAnchor(captionAnchor.first, captionAnchor.second)
                    .setOverlayFrameAnchor(if (captionAnchor.first < 0f) -1f else if (captionAnchor.first > 0f) 1f else 0f, if (captionAnchor.second < 0f) -1f else 1f)
                    .build()
                val captionColor = when (subtitleColorPreset) {
                    1 -> 0xFFFFD54F.toInt()
                    2 -> 0xFF40C4FF.toInt()
                    3 -> 0xFF69F0AE.toInt()
                    4 -> 0xFFFF5252.toInt()
                    else -> 0xFFFFFFFF.toInt()
                }
                val captionSize = when (subtitleSizePreset) { 0 -> 16; 2 -> 30; else -> 22 }
                overlays.add(TimedCaptionOverlay(clipCaptions, captionSettings, captionColor, captionSize, subtitleBackgroundPreset, subtitleShadowPreset, subtitleFontPreset, subtitleOutlinePreset))
            }
            if (overlays.isNotEmpty()) videoEffects.add(OverlayEffect(overlays))
            if (blurPreset == 1) videoEffects.add(GaussianBlur(3f))
            if (blurPreset == 2) videoEffects.add(GaussianBlur(8f))
            if (filterPreset == 1) videoEffects.add(RgbFilter.createGrayscaleFilter())
            if (filterPreset == 2) videoEffects.add(RgbFilter.createInvertedFilter())
            if (saturation != 0f || hue != 0f || lightness != 0f) {
                videoEffects.add(
                    HslAdjustment.Builder()
                        .adjustHue(hue)
                        .adjustSaturation(saturation)
                        .adjustLightness(lightness)
                        .build()
                )
            }
            if (brightness != 0f) videoEffects.add(Brightness(brightness))
            if (contrast != 0f) videoEffects.add(Contrast(contrast))
            val clipGain = clipAudioGains[clipKeys[index]] ?: 1f
            val effectiveClipGain = originalVolume * clipGain
            val effectiveFadeInMs = clipAudioFadeIns[clipKeys[index]] ?: clipAudioFadeInMs
            val effectiveFadeOutMs = clipAudioFadeOuts[clipKeys[index]] ?: 0L
            val clipGainBuilder = DefaultGainProvider.Builder(effectiveClipGain)
            if (effectiveFadeInMs > 0L) {
                clipGainBuilder.addFadeAt(0L, effectiveFadeInMs * 1000L, DefaultGainProvider.FADE_IN_LINEAR)
            }
            if (effectiveFadeOutMs > 0L) {
                val sourceDurationUs = getAudioDurationUs(videoClips[index])
                val clipStartUs = (trimStarts[clipKeys[index]] ?: 0L) * 1000L
                val clipEndUs = ((trimEnds[clipKeys[index]] ?: (sourceDurationUs / 1000L)) * 1000L).coerceAtMost(sourceDurationUs)
                val editedDurationUs = (clipEndUs - clipStartUs).coerceAtLeast(0L)
                if (editedDurationUs > 0L) {
                    val fadeDurationUs = minOf(effectiveFadeOutMs * 1000L, editedDurationUs)
                    clipGainBuilder.addFadeAt(editedDurationUs - fadeDurationUs, editedDurationUs, DefaultGainProvider.FADE_OUT_LINEAR)
                }
            }
            val audioEffects = if (!muteOriginalAudio && (effectiveClipGain != 1f || effectiveFadeInMs > 0L || effectiveFadeOutMs > 0L)) {
                listOf(GainProcessor(clipGainBuilder.build()))
            } else {
                emptyList()
            }
            val itemBuilder = EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(audioEffects, videoEffects))
            if (exportFrameRate > 0) itemBuilder.setFrameRate(exportFrameRate)
            if (muteOriginalAudio || clipKeys[index] in mutedClipKeys) itemBuilder.setRemoveAudio(true)
            if (speed != 1f) {
                itemBuilder.setSpeed(object : SpeedProvider {
                    override fun getSpeed(timeUs: Long): Float = speed
                    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                })
            }
            itemBuilder.build()
        }
        val videoSequence = EditedMediaItemSequence.withAudioAndVideoFrom(editedClips)
        val musicUri = backgroundMusic
        val compositionSequences = mutableListOf(videoSequence)
        if (musicUri != null) {
            val musicDurationUs = getAudioDurationUs(musicUri)
            val musicGainBuilder = DefaultGainProvider.Builder(musicVolume)
                .addFadeAt(0L, 1_000_000L, DefaultGainProvider.FADE_IN_LINEAR)
            if (musicDurationUs > 0L) {
                musicGainBuilder.addFadeAt(
                    (musicDurationUs - 1_000_000L).coerceAtLeast(0L),
                    musicDurationUs,
                    DefaultGainProvider.FADE_OUT_LINEAR
                )
            }
            val musicGain = musicGainBuilder.build()
            val musicItem = EditedMediaItem.Builder(MediaItem.fromUri(musicUri))
                .setEffects(Effects(listOf(GainProcessor(musicGain)), emptyList()))
                .build()
            compositionSequences.add(EditedMediaItemSequence.withAudioFrom(listOf(musicItem)).buildUpon().setIsLooping(true).build())
        }
        extraAudioTracks.forEach { trackUri ->
            val trackVolume = (extraAudioGains[trackUri.toString()] ?: 1f) * musicVolume
            val trackDurationUs = getAudioDurationUs(trackUri)
            val trackGainBuilder = DefaultGainProvider.Builder(trackVolume.coerceIn(0f, 1f))
                .addFadeAt(0L, 500_000L, DefaultGainProvider.FADE_IN_LINEAR)
            if (trackDurationUs > 0L) {
                trackGainBuilder.addFadeAt(
                    (trackDurationUs - 1_000_000L).coerceAtLeast(0L),
                    trackDurationUs,
                    DefaultGainProvider.FADE_OUT_LINEAR
                )
            }
            val trackGain = trackGainBuilder.build()
            val trackItem = EditedMediaItem.Builder(MediaItem.fromUri(trackUri))
                .setEffects(Effects(listOf(GainProcessor(trackGain)), emptyList()))
                .build()
            compositionSequences.add(EditedMediaItemSequence.withAudioFrom(listOf(trackItem)).buildUpon().setIsLooping(true).build())
        }
        val composition = Composition.Builder(compositionSequences).build()

        val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        if (!folder.exists() && !folder.mkdirs()) {
            toast("Cannot create export folder.")
            return
        }
        val availableBytes = runCatching { StatFs(folder.absolutePath).availableBytes }.getOrDefault(0L)
        val lowStorageThreshold = 512L * 1024L * 1024L
        if (!allowLowStorage && availableBytes < lowStorageThreshold) {
            val availableLabel = android.text.format.Formatter.formatFileSize(this, availableBytes)
            AlertDialog.Builder(this)
                .setTitle("Low storage space")
                .setMessage("Only $availableLabel is available for export. Video exports may need much more space depending on duration and quality. Free up storage for a safer export, or continue at your own risk.")
                .setNegativeButton("Cancel export", null)
                .setPositiveButton("Continue anyway") { _, _ -> exportProject(allowLowStorage = true) }
                .show()
            return
        }
        val safeBaseName = outputNameInput.text.toString().trim()
            .filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            .take(48)
            .ifBlank { "SmartVideoProject" }
        val destination = File(folder, safeBaseName + "_" + System.currentTimeMillis() + ".mp4")
        outputFile = destination
        progress.progress = 0
        status.text = "Preparing project export…"

        transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(progressTask)
                    progress.progress = 100
                    val file = outputFile
                    if (file != null && file.exists() && file.length() > 0L) {
                        val published = publishToMovies(file)
                        val privateCopyRemoved = if (published != null) {
                            // Keep the private path tracked if deletion fails so the user can recover the export.
                            val removed = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
                            if (removed) outputFile = null
                            removed
                        } else {
                            false
                        }
                        lastPublishedExport = published
                        getSharedPreferences("video_editor_project", MODE_PRIVATE).edit()
                            .putString("last_published_export", published?.toString()).apply()
                        shareExportButton.isEnabled = published != null
                        status.text = if (published != null && privateCopyRemoved) {
                            "Export complete • Saved in Movies/SmartVideoEditor."
                        } else if (published != null) {
                            "Export complete • Saved in Movies/SmartVideoEditor. A private duplicate remains in app storage."
                        } else {
                            "Export complete • Saved in app-private Movies storage. It is not yet visible in Gallery/Movies; free storage and export again if you need a public copy."
                        }
                        toast("Project MP4 export completed.")
                    } else {
                        val incompleteOutputRemoved = deleteIncompleteExport()
                        status.text = if (incompleteOutputRemoved) {
                            "Export ended with a missing or empty output file. Please try again."
                        } else {
                            "Export ended with a missing or empty output file. An incomplete file remains in app storage."
                        }
                        toast("Export output was empty or missing. Please try again.")
                    }
                    transformer = null
                    cancelExportButton.isEnabled = false
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    handler.removeCallbacks(progressTask)
                    transformer = null
                    cancelExportButton.isEnabled = false
                    val temporaryOutputRemoved = deleteIncompleteExport()
                    if (exportCancelledByUser) {
                        status.text = if (temporaryOutputRemoved) {
                            "Export cancelled. Temporary output cleaned up."
                        } else {
                            "Export cancelled. Temporary file could not be removed; it remains in app storage."
                        }
                        exportCancelledByUser = false
                    } else {
                        status.text = if (temporaryOutputRemoved) {
                            "Export failed: ${exportException.errorCodeName}"
                        } else {
                            "Export failed: ${exportException.errorCodeName}. Temporary file could not be removed and remains in app storage."
                        }
                        toast(if (temporaryOutputRemoved) {
                            "Export failed. Temporary output cleaned up; check source formats and free storage."
                        } else {
                            "Export failed. Temporary file remains in app storage; check available storage."
                        })
                    }
                }
            })
            .build()

        try {
            exportCancelledByUser = false
            transformer?.start(composition, destination.absolutePath)
            cancelExportButton.isEnabled = true
            handler.post(progressTask)
        } catch (e: Exception) {
            transformer = null
            cancelExportButton.isEnabled = false
            val temporaryOutputRemoved = deleteIncompleteExport()
            status.text = if (temporaryOutputRemoved) {
                "Could not start export: ${e.message ?: "unknown error"}"
            } else {
                "Could not start export: ${e.message ?: "unknown error"}. Temporary file remains in app storage."
            }
            toast("Could not start project export.")
        }
    }

    private fun deleteIncompleteExport(): Boolean {
        val file = outputFile ?: return true
        if (!file.exists()) {
            outputFile = null
            return true
        }
        val removed = runCatching { file.delete() }.getOrDefault(false)
        if (removed || !file.exists()) {
            outputFile = null
            return true
        }
        return false
    }

    private fun cancelExport() {
        val active = transformer
        if (active == null) {
            toast("No export is running.")
            return
        }
        handler.removeCallbacks(progressTask)
        exportCancelledByUser = true
        cancelExportButton.isEnabled = false
        status.text = "Cancelling export…"
        active.cancel()
    }

    private fun createThumbnailFromSelectedClip() {
        val uri = videoClips.getOrNull(selectedClipIndex)
        val key = clipKeys.getOrNull(selectedClipIndex)
        if (uri == null || key == null) {
            toast("Select a video clip first.")
            return
        }
        status.text = "Creating thumbnail from selected video frame…"
        val trimStartUs = (trimStarts[key] ?: 0L) * 1_000L
        val playheadUs = (player?.currentPosition ?: 0L).coerceAtLeast(0L) * 1_000L
        val captureTimeUs = if (playheadUs > 0L) playheadUs + trimStartUs else trimStartUs
        val bitmap = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, uri)
                retriever.getFrameAtTime(captureTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } finally {
                retriever.release()
            }
        }.getOrNull()
        if (bitmap == null) {
            status.text = "Thumbnail could not be created. Try another video or frame."
            toast("Could not read a frame from this video.")
            return
        }
        var savedUri: Uri? = null
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "SmartVideoThumbnail_" + System.currentTimeMillis() + ".jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SmartVideoEditor")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            savedUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Cannot create image entry")
            val output = contentResolver.openOutputStream(savedUri!!)
                ?: throw IllegalStateException("Cannot open thumbnail output")
            val compressed = output.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            if (!compressed) throw IllegalStateException("JPEG compression failed")
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                if (contentResolver.update(savedUri!!, ready, null, null) <= 0) {
                    throw IllegalStateException("Cannot publish thumbnail")
                }
            }
            status.text = "Thumbnail saved in Pictures/SmartVideoEditor."
            toast("Thumbnail saved successfully.")
        } catch (error: Exception) {
            savedUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            status.text = "Thumbnail save failed: " + (error.message ?: "unknown error")
            toast("Could not save thumbnail.")
        } finally {
            bitmap.recycle()
        }
    }

    private fun shareLastExport() {
        val uri = lastPublishedExport
        if (uri == null) {
            toast("Export a video to Movies first. Sharing is available after publishing.")
            return
        }
        val exportIsReadable = runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
        if (!exportIsReadable) {
            lastPublishedExport = null
            shareExportButton.isEnabled = false
            getSharedPreferences("video_editor_project", MODE_PRIVATE).edit()
                .remove("last_published_export").apply()
            toast("The saved export is no longer available. Export the video again before sharing.")
            return
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(shareIntent, "Share exported video"))
        } catch (_: Exception) {
            toast("No compatible sharing app was found.")
        }
    }

    private fun publishToMovies(source: File): Uri? {
        if (android.os.Build.VERSION.SDK_INT < 29) return null
        var pendingUri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, source.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/SmartVideoEditor")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            pendingUri = uri
            val output = contentResolver.openOutputStream(uri) ?: throw IllegalStateException("Cannot open MediaStore output")
            val copiedBytes = output.use { stream ->
                FileInputStream(source).use { input -> input.copyTo(stream) }
            }
            val expectedBytes = source.length()
            if (!matchesExpectedExportSize(expectedBytes, copiedBytes)) {
                throw IllegalStateException("Export copy is incomplete")
            }
            val storedBytes = contentResolver.query(
                uri,
                arrayOf(MediaStore.Video.Media.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)) else -1L
            } ?: -1L
            if (!matchesExpectedExportSize(expectedBytes, storedBytes)) {
                throw IllegalStateException("Published export size does not match source")
            }
            val ready = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            if (contentResolver.update(uri, ready, null, null) <= 0) throw IllegalStateException("Cannot publish exported video")
            pendingUri = null
            uri
        } catch (_: Exception) {
            pendingUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            null
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacks(progressTask)
        handler.removeCallbacks(remoteConfigRefreshTask)
        if (isVoiceRecording) stopVoiceoverRecording()
        aiSpeechRecognizer?.destroy()
        aiSpeechRecognizer = null
        transformer?.cancel()
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_VIDEOS = 42
        private const val REQUEST_MUSIC = 43
        private const val REQUEST_IMAGE = 44
        private const val REQUEST_AUDIO_TRACKS = 45
        private const val REQUEST_MICROPHONE = 46
        private const val REQUEST_SRT_IMPORT = 47
        private const val REQUEST_SRT_EXPORT = 48
        private const val REQUEST_AI_CAPTION = 49
        private const val REQUEST_AI_MICROPHONE = 50
        private const val REQUEST_SRT_ZIP_EXPORT = 51
        private const val REQUEST_SRT_ZIP_IMPORT = 52
        private const val REQUEST_PROJECT_BACKUP_EXPORT = 53
        private const val REQUEST_PROJECT_BACKUP_IMPORT = 54
        private const val MAX_PROJECT_BACKUP_BYTES = 2 * 1024 * 1024
    }
}