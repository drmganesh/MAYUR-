package data.recap

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.R
import domain.recap.Recap2026CardType
import domain.recap.Recap2026ExportState
import domain.recap.Recap2026Snapshot
import domain.recap.RecapCardAspectRatio
import domain.recap.RecapPatternStyle
import domain.recap.RecapVideoExportConfig
import domain.recap.RecapVideoFps
import domain.recap.formatRecapDuration
import domain.recap.formatRecapHoursCompact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

interface RecapExportEngine {
    suspend fun exportCardImage(
        snapshot: Recap2026Snapshot,
        cardType: Recap2026CardType,
        aspectRatio: RecapCardAspectRatio = RecapCardAspectRatio.VERTICAL_9_16,
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState

    suspend fun exportRecapVideo(
        snapshot: Recap2026Snapshot,
        config: RecapVideoExportConfig = RecapVideoExportConfig(),
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState

    fun buildShareIntent(contentUri: Uri, mimeType: String, shareCaption: String): Intent
}

/**
 * Fully local, zero-server exporter for MAYUR 2026 Music Recap.
 *
 * - Exports all 6 professionally designed templates (A–F) in 9:16, 1:1, and 16:9 PNG formats to `Pictures/MAYUR`.
 * - Encodes real animated MP4 highlight videos (9:16 or 16:9; 480p / 720p / 1080p; 30 FPS or 60 FPS with
 *   automatic codec capability fallback to 30 FPS) via EGL14/GLES20 + MediaCodec + MediaMuxer to `Movies/MAYUR`.
 * - Intentionally omits copyrighted track audio unless authorized; surfaces clear silent-highlight messaging.
 * - Uses native Android `Intent.ACTION_SEND` Sharesheet with secure MediaStore URIs and read-permission grants.
 */
open class Recap2026Exporter(
    private val context: Context
) : RecapExportEngine {

    private val displayFont: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.outfit) }.getOrNull()
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val bodyFont: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }.getOrNull()
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    override suspend fun exportCardImage(
        snapshot: Recap2026Snapshot,
        cardType: Recap2026CardType,
        aspectRatio: RecapCardAspectRatio,
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState = withContext(Dispatchers.Default) {
        var bitmap: Bitmap? = null
        var tempFile: File? = null
        try {
            onState(Recap2026ExportState.Exporting(0.15f, "Loading artwork…", isVideo = false))
            if (isCancelled.get()) return@withContext cancel(onState)

            val heroArt = loadArtworkForCard(snapshot, cardType)
            if (isCancelled.get()) return@withContext cancel(onState)

            val width = aspectRatio.widthPx
            val height = aspectRatio.heightPx
            onState(Recap2026ExportState.Exporting(0.55f, "Rendering ${aspectRatio.shortLabel} recap card…", isVideo = false))
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawRecapCard(
                canvas = canvas,
                width = width,
                height = height,
                snapshot = snapshot,
                cardType = cardType,
                artwork = heroArt,
                phase = 0.35f,
                revealFraction = 1f
            )

            if (isCancelled.get()) return@withContext cancel(onState)

            onState(Recap2026ExportState.Exporting(0.84f, "Saving to Pictures/MAYUR…", isVideo = false))
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val displayName = "MAYUR_2026_${cardType.fileSlug}_${aspectRatio.fileSlug}_$stamp.png"
            tempFile = File(File(context.cacheDir, "recap_exports").apply { mkdirs() }, displayName)
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            bitmap = null

            val sizeBytes = tempFile.length()
            val savedUri = saveImageToMediaStore(tempFile, displayName, "image/png")
            if (savedUri == null) {
                val err = Recap2026ExportState.Error("Could not save recap image to device gallery.")
                onState(err)
                return@withContext err
            }

            val done = Recap2026ExportState.Success(
                contentUriString = savedUri.toString(),
                displayName = displayName,
                mimeType = "image/png",
                isVideo = false,
                fileSizeBytes = sizeBytes
            )
            onState(done)
            done
        } catch (t: Throwable) {
            val err = Recap2026ExportState.Error(t.message ?: "Failed to export recap card.")
            onState(err)
            err
        } finally {
            runCatching { bitmap?.recycle() }
            runCatching { tempFile?.delete() }
        }
    }

    override suspend fun exportRecapVideo(
        snapshot: Recap2026Snapshot,
        config: RecapVideoExportConfig,
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState = withContext(Dispatchers.Default) {
        val width = evenDimension(config.widthPx)
        val height = evenDimension(config.heightPx)
        val resolvedFps = resolveSupportedFps(width, height, config.fps)
        val fps = resolvedFps.fps
        val durationSec = config.durationSec.coerceIn(12, 30)
        val totalFrames = fps * durationSec
        val scenes = listOf(
            Recap2026CardType.IN_NUMBERS,
            Recap2026CardType.IDENTITY,
            Recap2026CardType.TOP_SONGS,
            Recap2026CardType.TOP_SONG,
            Recap2026CardType.TOP_ARTIST,
            Recap2026CardType.SUMMARY
        )
        val framesPerScene = (totalFrames / scenes.size).coerceAtLeast(1)

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglHelper: EglSurfaceRenderer? = null
        var frameBitmap: Bitmap? = null
        var tempFile: File? = null
        var muxerStarted = false

        try {
            val fpsNote = if (resolvedFps != config.fps) " (30 FPS fallback)" else ""
            onState(
                Recap2026ExportState.Exporting(
                    progress = 0.05f,
                    statusLabel = "Preparing ${config.resolution.label} ${config.aspectRatio.shortLabel} encoder$fpsNote…",
                    isVideo = true
                )
            )
            val artMap = scenes.associateWith { loadArtworkForCard(snapshot, it) }
            if (isCancelled.get()) return@withContext cancel(onState)

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val displayName = "MAYUR_2026_Recap_${config.aspectRatio.fileSlug}_${config.resolution.label}_${fps}fps_$stamp.mp4"
            tempFile = File(File(context.cacheDir, "recap_exports").apply { mkdirs() }, displayName)

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = encoder.createInputSurface()
            val gl = EglSurfaceRenderer(inputSurface, width, height)
            eglHelper = gl
            encoder.start()

            val activeMuxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer
            var videoTrackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) encoder.signalEndOfInputStream()
                while (true) {
                    val outputIndex = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("Encoder output format changed twice")
                            videoTrackIndex = activeMuxer.addTrack(encoder.outputFormat)
                            activeMuxer.start()
                            muxerStarted = true
                        }
                        outputIndex >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(outputIndex)
                            if (outBuf != null && bufferInfo.size > 0 &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                muxerStarted
                            ) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                activeMuxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                            }
                            encoder.releaseOutputBuffer(outputIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            frameBitmap = bmp
            val canvas = Canvas(bmp)
            val frameDurationNs = 1_000_000_000L / fps

            for (frame in 0 until totalFrames) {
                if (isCancelled.get()) return@withContext cancel(onState)
                val sceneIdx = (frame / framesPerScene).coerceIn(0, scenes.lastIndex)
                val sceneType = scenes[sceneIdx]
                val sceneFrame = frame % framesPerScene
                val sceneProgress = sceneFrame.toFloat() / framesPerScene.toFloat()
                val phase = frame.toFloat() / fps.toFloat()

                // Smooth scene entrance & exit fade/zoom feel
                val entrance = (sceneProgress * 5.0f).coerceIn(0f, 1f)
                val exitFade = ((1f - sceneProgress) * 6.5f).coerceIn(0f, 1f)
                val reveal = min(entrance, exitFade).coerceIn(0.18f, 1f)

                drawRecapCard(
                    canvas = canvas,
                    width = width,
                    height = height,
                    snapshot = snapshot,
                    cardType = sceneType,
                    artwork = artMap[sceneType],
                    phase = phase,
                    revealFraction = reveal
                )
                gl.drawBitmapFrame(bmp, frame * frameDurationNs)
                drainEncoder(endOfStream = false)

                if (frame % maxOf(1, fps / 2) == 0 || frame == totalFrames - 1) {
                    val progress = 0.08f + 0.80f * (frame.toFloat() / totalFrames.toFloat())
                    onState(
                        Recap2026ExportState.Exporting(
                            progress = progress,
                            statusLabel = "Encoding ${config.resolution.label} • ${fps}fps (${frame + 1}/$totalFrames)…",
                            isVideo = true
                        )
                    )
                }
            }

            drainEncoder(endOfStream = true)
            if (isCancelled.get()) return@withContext cancel(onState)

            onState(Recap2026ExportState.Exporting(0.94f, "Saving video to Movies/MAYUR…", isVideo = true))
            val savedSize = tempFile.length()
            val savedUri = saveVideoToMediaStore(tempFile, displayName)
            if (savedUri == null || savedSize <= 0L) {
                val err = Recap2026ExportState.Error("Could not save recap video to Movies/MAYUR.")
                onState(err)
                return@withContext err
            }

            val success = Recap2026ExportState.Success(
                contentUriString = savedUri.toString(),
                displayName = displayName,
                mimeType = "video/mp4",
                isVideo = true,
                fileSizeBytes = savedSize
            )
            onState(success)
            success
        } catch (t: Throwable) {
            val err = Recap2026ExportState.Error(t.message ?: "Video export failed on this device.")
            onState(err)
            err
        } finally {
            runCatching { frameBitmap?.recycle() }
            runCatching { eglHelper?.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { tempFile?.delete() }
        }
    }

    override fun buildShareIntent(contentUri: Uri, mimeType: String, shareCaption: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TEXT, shareCaption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share My 2026 Music Recap")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /**
     * Checks device H.264 encoder capabilities and gracefully falls back to 30 FPS when 60 FPS isn't supported.
     */
    fun resolveSupportedFps(width: Int, height: Int, requested: RecapVideoFps): RecapVideoFps {
        if (requested == RecapVideoFps.FPS_30) return RecapVideoFps.FPS_30
        val supported60 = runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            list.codecInfos.any { info ->
                if (!info.isEncoder) return@any false
                if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) {
                    return@any false
                }
                val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                    ?: return@any false
                caps.areSizeAndRateSupported(width, height, 60.0)
            }
        }.getOrDefault(false)
        return if (supported60) RecapVideoFps.FPS_60 else RecapVideoFps.FPS_30
    }

    /**
     * Public responsive Canvas renderer supporting all 6 templates (A–F) across
     * vertical (9:16), square (1:1), and landscape (16:9) layouts.
     */
    fun drawRecapCard(
        canvas: Canvas,
        width: Int,
        height: Int,
        snapshot: Recap2026Snapshot,
        cardType: Recap2026CardType,
        artwork: Bitmap?,
        phase: Float = 0f,
        revealFraction: Float = 1f
    ) {
        val v = snapshot.visualIdentity
        val deepColor = v.surfaceDeepArgb.toInt()
        val primaryColor = v.primaryColorArgb.toInt()
        val secondaryColor = v.secondaryColorArgb.toInt()
        val accentColor = v.accentColorArgb.toInt()
        val textPrimary = v.textPrimaryArgb.toInt()
        val textSecondary = v.textSecondaryArgb.toInt()

        val isLandscape = width > height * 1.15f
        val isSquare = !isLandscape && kotlin.math.abs(width - height) < width * 0.15f
        val s = (min(width, height) / 1080f).coerceAtLeast(0.2f)

        // 1. Dynamic animated gradient mesh background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(deepColor, primaryColor, secondaryColor, deepColor),
                floatArrayOf(0f, 0.32f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Secondary drifting mesh glow
        val meshX = width * (0.25f + 0.12f * sin(phase * 0.7f))
        val meshY = height * (0.22f + 0.08f * cos(phase * 0.5f))
        canvas.drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    meshX, meshY, maxOf(width, height) * 0.62f,
                    intArrayOf(withAlpha(accentColor, 58), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    width - meshX * 0.6f, height * 0.78f, maxOf(width, height) * 0.55f,
                    intArrayOf(withAlpha(secondaryColor, 95), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // 2. Layered album artwork glow texture behind scrim (only genuine user artwork)
        if (artwork != null && !artwork.isRecycled) {
            val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 48 }
            canvas.drawBitmap(artwork, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), artPaint)
            val scrim = Paint().apply {
                color = Color.argb(176, Color.red(deepColor), Color.green(deepColor), Color.blue(deepColor))
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrim)
        }

        // 3. Deterministic visual motif
        drawPatternMotif(canvas, width, height, v.patternStyle, accentColor, secondaryColor, phase, s)

        // 4. Safe outer padding & tasteful MAYUR header
        val pad = if (isLandscape) 80f * s else 78f * s
        val headerY = if (isLandscape) 72f * s else 84f * s

        val pillRect = RectF(pad, headerY, pad + 310f * s, headerY + 58f * s)
        canvas.drawRoundRect(pillRect, 29f * s, 29f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accentColor, 34) })
        canvas.drawRoundRect(
            pillRect, 29f * s, 29f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f * s
                color = withAlpha(accentColor, 140)
            }
        )
        canvas.drawText(
            "MAYUR • 2026",
            pad + 30f * s, headerY + 39f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 27f * s
                color = accentColor
                letterSpacing = 0.08f
            }
        )
        canvas.drawText(
            cardType.displayName.uppercase(Locale.US),
            width - pad, headerY + 38f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                textSize = 23f * s
                color = textSecondary
                textAlign = Paint.Align.RIGHT
                letterSpacing = 0.1f
            }
        )

        // 5. Template body with motion reveal
        val alphaInt = (255f * revealFraction.coerceIn(0.18f, 1f)).toInt()
        val yShift = (1f - revealFraction.coerceIn(0f, 1f)) * 34f * s
        val contentTop = headerY + 98f * s
        val contentBottom = height - (if (isLandscape) 104f * s else 128f * s)
        val contentRect = RectF(pad, contentTop, width - pad, contentBottom)

        canvas.save()
        canvas.translate(0f, yShift)
        when (cardType) {
            Recap2026CardType.IDENTITY -> drawIdentityTemplate(canvas, contentRect, snapshot, isLandscape, isSquare, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.TOP_SONGS -> drawTopSongsTemplate(canvas, contentRect, snapshot, artwork, isLandscape, isSquare, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.TOP_SONG -> drawTopSongTemplate(canvas, contentRect, snapshot, artwork, isLandscape, isSquare, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.TOP_ARTIST -> drawTopArtistTemplate(canvas, contentRect, snapshot, artwork, isLandscape, isSquare, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.IN_NUMBERS -> drawInNumbersTemplate(canvas, contentRect, snapshot, isLandscape, isSquare, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.SUMMARY -> drawSummaryTemplate(canvas, contentRect, snapshot, artwork, isLandscape, isSquare, accentColor, textPrimary, textSecondary, s, alphaInt)
        }
        canvas.restore()

        // 6. Tasteful minimal footer
        val footerY = height - (if (isLandscape) 48f * s else 64f * s)
        canvas.drawLine(
            pad, footerY - 38f * s, width - pad, footerY - 38f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(textSecondary, 60)
                strokeWidth = 1.6f * s
            }
        )
        canvas.drawText(
            "MAYUR 2026 Music Recap • Created locally on your device",
            pad, footerY,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = 23f * s
                color = textSecondary
            }
        )
    }

    private fun drawIdentityTemplate(
        canvas: Canvas, rect: RectF, snapshot: Recap2026Snapshot,
        isLandscape: Boolean, isSquare: Boolean,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val p = snapshot.personality
        val v = snapshot.visualIdentity
        val left = rect.left
        val w = rect.width()

        if (isLandscape) {
            val leftW = w * 0.56f
            drawSectionLabel(canvas, "TEMPLATE A • MY 2026 MUSIC IDENTITY", left, rect.top + 48f * s, accent, s, alpha)
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 86f * s
                color = withAlpha(primary, alpha)
            }
            drawWrappedText(canvas, p.title, titlePaint, left, rect.top + 86f * s, leftW.toInt(), 2)
            val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 36f * s
                color = withAlpha(accent, alpha)
            }
            drawWrappedText(canvas, p.tagline, tagPaint, left, rect.top + 310f * s, leftW.toInt(), 2)
            drawPaletteSwatches(canvas, left, rect.bottom - 90f * s, v, s)

            val rightX = left + leftW + 48f * s
            val rightW = w - leftW - 48f * s
            var y = rect.top + 110f * s
            drawMetricPill(canvas, rightX, y, rightW, "Total Listening Time", formatRecapDuration(snapshot.totalListeningMs), accent, primary, secondary, s, alpha)
            y += 140f * s
            snapshot.mostListenedArtist?.let {
                drawMetricPill(canvas, rightX, y, rightW, "Favourite Artist", it.name, accent, primary, secondary, s, alpha)
                y += 140f * s
            }
            drawMetricPill(canvas, rightX, y, rightW, "Listening Pattern", p.badgeLabel, accent, primary, secondary, s, alpha)
        } else {
            val topY = if (isSquare) rect.top + 46f * s else rect.top + 140f * s
            drawSectionLabel(canvas, "MY 2026 MUSIC IDENTITY", left, topY, accent, s, alpha)
            val titleSize = if (isSquare) 82f * s else 108f * s
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = titleSize
                color = withAlpha(primary, alpha)
            }
            drawWrappedText(canvas, p.title, titlePaint, left, topY + 38f * s, w.toInt(), 2)
            val tagY = topY + (if (isSquare) 246f * s else 326f * s)
            val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = (if (isSquare) 34f else 44f) * s
                color = withAlpha(accent, alpha)
            }
            drawWrappedText(canvas, p.tagline, tagPaint, left, tagY, w.toInt(), 2)
            val swatchY = tagY + (if (isSquare) 115f * s else 170f * s)
            drawPaletteSwatches(canvas, left, swatchY, v, s)

            val pillStep = if (isSquare) 116f * s else 148f * s
            var y = swatchY + (if (isSquare) 92f * s else 150f * s)
            drawMetricPill(canvas, left, y, w, "Total Listening Time", formatRecapDuration(snapshot.totalListeningMs), accent, primary, secondary, s, alpha)
            y += pillStep
            snapshot.mostListenedArtist?.let {
                drawMetricPill(canvas, left, y, w, "Favourite Artist", it.name, accent, primary, secondary, s, alpha)
                y += pillStep
            }
            snapshot.favouritePeriod?.let {
                drawMetricPill(canvas, left, y, w, "Peak Window", it.label, accent, primary, secondary, s, alpha)
            }
        }
    }

    private fun drawTopSongsTemplate(
        canvas: Canvas, rect: RectF, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        isLandscape: Boolean, isSquare: Boolean,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val left = rect.left
        val w = rect.width()
        val songs = snapshot.topSongs.take(5)

        if (isLandscape) {
            val artSize = min(rect.height() - 120f * s, w * 0.34f)
            drawSectionLabel(canvas, "MY TOP 5 SONGS • 2026", left, rect.top + 42f * s, accent, s, alpha)
            drawRoundedArtwork(canvas, artwork, RectF(left, rect.top + 78f * s, left + artSize, rect.top + 78f * s + artSize), 32f * s, accent)
            snapshot.mostPlayedSong?.let { top ->
                canvas.drawText(truncate(top.title, 24), left, rect.top + 128f * s + artSize, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(displayFont, Typeface.BOLD)
                    textSize = 36f * s
                    color = withAlpha(primary, alpha)
                })
                canvas.drawText(truncate(top.artist, 28), left, rect.top + 168f * s + artSize, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                    textSize = 26f * s
                    color = withAlpha(secondary, alpha)
                })
            }
            val listX = left + artSize + 56f * s
            val listW = w - artSize - 56f * s
            val rowH = ((rect.height() - 60f * s) / 5f).coerceAtMost(132f * s)
            var y = rect.top + 52f * s
            songs.forEachIndexed { idx, song ->
                drawSongRankRow(canvas, listX, y, listW, rowH - 16f * s, idx + 1, song.title, "${song.artist} • ${song.playCount} plays", accent, primary, secondary, s, alpha)
                y += rowH
            }
        } else {
            drawSectionLabel(canvas, "MY TOP 5 SONGS OF 2026", left, rect.top + 42f * s, accent, s, alpha)
            val heroSize = if (isSquare) 140f * s else 230f * s
            val heroTop = rect.top + 72f * s
            drawRoundedArtwork(canvas, artwork, RectF(left, heroTop, left + heroSize, heroTop + heroSize), 26f * s, accent)
            snapshot.mostPlayedSong?.let { top ->
                val textX = left + heroSize + 30f * s
                val maxW = (w - heroSize - 30f * s).toInt()
                drawWrappedText(canvas, top.title, TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(displayFont, Typeface.BOLD)
                    textSize = (if (isSquare) 38f else 48f) * s
                    color = withAlpha(primary, alpha)
                }, textX, heroTop + 18f * s, maxW, 2)
                canvas.drawText(truncate(top.artist, 26), textX, heroTop + heroSize - 18f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                    textSize = (if (isSquare) 24f else 31f) * s
                    color = withAlpha(secondary, alpha)
                })
            }
            var y = heroTop + heroSize + (if (isSquare) 28f * s else 72f * s)
            val rowH = if (isSquare) 92f * s else 160f * s
            songs.forEachIndexed { idx, song ->
                drawSongRankRow(canvas, left, y, w, rowH - 16f * s, idx + 1, song.title, "${song.artist} • ${song.playCount} plays", accent, primary, secondary, s, alpha)
                y += rowH
            }
        }
    }

    private fun drawTopSongTemplate(
        canvas: Canvas, rect: RectF, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        isLandscape: Boolean, isSquare: Boolean,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val song = snapshot.mostPlayedSong
        val left = rect.left
        val w = rect.width()

        if (isLandscape) {
            val artSize = min(rect.height() - 56f * s, w * 0.42f)
            drawRoundedArtwork(canvas, artwork, RectF(left, rect.centerY() - artSize / 2f, left + artSize, rect.centerY() + artSize / 2f), 36f * s, accent)
            val infoX = left + artSize + 64f * s
            val infoW = w - artSize - 64f * s
            drawSectionLabel(canvas, "MY #1 SONG OF 2026", infoX, rect.top + 86f * s, accent, s, alpha)
            drawWrappedText(canvas, song?.title ?: "Your Top Track", TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 72f * s
                color = withAlpha(primary, alpha)
            }, infoX, rect.top + 124f * s, infoW.toInt(), 2)
            canvas.drawText(truncate(song?.artist ?: "", 28), infoX, rect.top + 340f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = 36f * s
                color = withAlpha(secondary, alpha)
            })
            if (song != null) {
                drawMetricPill(canvas, infoX, rect.top + 410f * s, infoW, "Verified Plays", "${song.playCount} plays", accent, primary, secondary, s, alpha)
                drawMetricPill(canvas, infoX, rect.top + 548f * s, infoW, "Listening Duration", formatRecapDuration(song.listenedMs), accent, primary, secondary, s, alpha)
            }
        } else {
            val artSize = if (isSquare) 340f * s else 520f * s
            val artTop = if (isSquare) rect.top + 70f * s else rect.top + 140f * s
            val artLeft = rect.centerX() - artSize / 2f
            drawSectionLabel(canvas, "MY #1 SONG OF 2026", left, rect.top + 42f * s, accent, s, alpha)
            drawRoundedArtwork(canvas, artwork, RectF(artLeft, artTop, artLeft + artSize, artTop + artSize), 42f * s, accent)
            val titleY = artTop + artSize + (if (isSquare) 56f * s else 96f * s)
            canvas.drawText(truncate(song?.title ?: "Your Top Track", 22), rect.centerX(), titleY, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = (if (isSquare) 54f else 72f) * s
                color = withAlpha(primary, alpha)
                textAlign = Paint.Align.CENTER
            })
            canvas.drawText(truncate(song?.artist ?: "", 28), rect.centerX(), titleY + 56f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = (if (isSquare) 30f else 38f) * s
                color = withAlpha(accent, alpha)
                textAlign = Paint.Align.CENTER
            })
            if (song != null) {
                val pillY = titleY + (if (isSquare) 96f * s else 148f * s)
                drawMetricPill(canvas, left, pillY, w, "Verified Plays", "${song.playCount} plays • ${formatRecapDuration(song.listenedMs)}", accent, primary, secondary, s, alpha)
            }
        }
    }

    private fun drawTopArtistTemplate(
        canvas: Canvas, rect: RectF, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        isLandscape: Boolean, isSquare: Boolean,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val artist = snapshot.mostListenedArtist
        val left = rect.left
        val w = rect.width()

        if (isLandscape) {
            val artSize = min(rect.height() - 60f * s, w * 0.36f)
            drawRoundedArtwork(canvas, artwork, RectF(left, rect.centerY() - artSize / 2f, left + artSize, rect.centerY() + artSize / 2f), artSize / 2f, accent)
            val infoX = left + artSize + 64f * s
            val infoW = w - artSize - 64f * s
            drawSectionLabel(canvas, "MY FAVOURITE ARTIST", infoX, rect.top + 68f * s, accent, s, alpha)
            canvas.drawText(truncate(artist?.name ?: "Your Artists", 20), infoX, rect.top + 178f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 78f * s
                color = withAlpha(primary, alpha)
            })
            if (artist != null) {
                canvas.drawText("${formatRecapDuration(artist.listenedMs)} • ${artist.playCount} plays", infoX, rect.top + 242f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(bodyFont, Typeface.BOLD)
                    textSize = 32f * s
                    color = withAlpha(accent, alpha)
                })
            }
            var y = rect.top + 318f * s
            snapshot.topArtists.drop(1).take(3).forEachIndexed { idx, other ->
                drawMetricPill(canvas, infoX, y, infoW, "#${idx + 2} ${other.name}", formatRecapDuration(other.listenedMs), accent, primary, secondary, s, alpha)
                y += 126f * s
            }
        } else {
            val artSize = if (isSquare) 300f * s else 440f * s
            val artTop = rect.top + (if (isSquare) 74f * s else 120f * s)
            drawSectionLabel(canvas, "MY FAVOURITE ARTIST", left, rect.top + 42f * s, accent, s, alpha)
            drawRoundedArtwork(canvas, artwork, RectF(rect.centerX() - artSize / 2f, artTop, rect.centerX() + artSize / 2f, artTop + artSize), artSize / 2f, accent)
            val nameY = artTop + artSize + (if (isSquare) 68f * s else 108f * s)
            canvas.drawText(truncate(artist?.name ?: "Your Artists", 18), rect.centerX(), nameY, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = (if (isSquare) 62f else 82f) * s
                color = withAlpha(primary, alpha)
                textAlign = Paint.Align.CENTER
            })
            if (artist != null) {
                canvas.drawText("${formatRecapDuration(artist.listenedMs)} • ${artist.playCount} plays • ${artist.uniqueTrackCount} songs", rect.centerX(), nameY + 52f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                    textSize = (if (isSquare) 24f else 33f) * s
                    color = withAlpha(accent, alpha)
                    textAlign = Paint.Align.CENTER
                })
            }
            var y = nameY + (if (isSquare) 88f * s else 138f * s)
            val step = if (isSquare) 108f * s else 132f * s
            snapshot.topArtists.drop(1).take(if (isSquare) 2 else 4).forEachIndexed { idx, other ->
                drawMetricPill(canvas, left, y, w, "#${idx + 2} ${other.name}", formatRecapDuration(other.listenedMs), accent, primary, secondary, s, alpha)
                y += step
            }
        }
    }

    private fun drawInNumbersTemplate(
        canvas: Canvas, rect: RectF, snapshot: Recap2026Snapshot,
        isLandscape: Boolean, isSquare: Boolean,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val left = rect.left
        val w = rect.width()
        drawSectionLabel(canvas, "MY 2026 IN NUMBERS", left, rect.top + 42f * s, accent, s, alpha)

        val bigSize = when {
            isLandscape -> 148f * s
            isSquare -> 144f * s
            else -> 196f * s
        }
        val bigY = rect.top + (if (isSquare) 186f * s else 238f * s)
        canvas.drawText("${snapshot.totalMinutes}", left, bigY, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = bigSize
            color = withAlpha(primary, alpha)
        })
        canvas.drawText("minutes of music • ≈ ${formatRecapHoursCompact(snapshot.totalListeningMs)} hrs", left, bigY + 62f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = (if (isSquare) 32f else 42f) * s
            color = withAlpha(accent, alpha)
        })

        val metrics = buildList {
            add("Tracks Played" to "${snapshot.totalTracksPlayed} plays")
            add("Unique Songs" to "${snapshot.uniqueTracksPlayed} tracks")
            snapshot.topGenres.firstOrNull()?.let { add("Top Genre" to it.label) }
            snapshot.peakMonth?.let { add("Peak Month" to "${it.shortLabel} 2026") }
            snapshot.mostActiveDay?.let { add("Most Active Day" to it.displayLabel) }
            if (snapshot.longestSessionMs > 0L) add("Longest Session" to formatRecapDuration(snapshot.longestSessionMs))
        }

        val startY = bigY + (if (isSquare) 118f * s else 156f * s)
        if (isLandscape) {
            val colW = (w - 32f * s) / 2f
            metrics.take(6).forEachIndexed { i, (label, value) ->
                val cx = if (i % 2 == 0) left else left + colW + 32f * s
                val cy = startY + (i / 2) * 126f * s
                drawMetricPill(canvas, cx, cy, colW, label, value, accent, primary, secondary, s, alpha)
            }
        } else {
            val step = if (isSquare) 108f * s else 142f * s
            metrics.take(if (isSquare) 4 else 6).forEachIndexed { i, (label, value) ->
                drawMetricPill(canvas, left, startY + i * step, w, label, value, accent, primary, secondary, s, alpha)
            }
        }
    }

    private fun drawSummaryTemplate(
        canvas: Canvas, rect: RectF, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        isLandscape: Boolean, isSquare: Boolean,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val left = rect.left
        val w = rect.width()
        drawSectionLabel(canvas, "COMPLETE 2026 RECAP", left, rect.top + 42f * s, accent, s, alpha)

        if (isLandscape) {
            val artSize = min(rect.height() - 150f * s, 380f * s)
            drawRoundedArtwork(canvas, artwork, RectF(left, rect.top + 80f * s, left + artSize, rect.top + 80f * s + artSize), 34f * s, accent)
            canvas.drawText(snapshot.personality.title, left, rect.top + 136f * s + artSize, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 40f * s
                color = withAlpha(accent, alpha)
            })
            val rx = left + artSize + 56f * s
            val rw = w - artSize - 56f * s
            var y = rect.top + 78f * s
            drawMetricPill(canvas, rx, y, rw, "Listening Time", "${formatRecapDuration(snapshot.totalListeningMs)} • ${snapshot.totalTracksPlayed} plays", accent, primary, secondary, s, alpha)
            y += 128f * s
            snapshot.mostPlayedSong?.let {
                drawMetricPill(canvas, rx, y, rw, "Top Song", it.title, accent, primary, secondary, s, alpha)
                y += 128f * s
            }
            snapshot.mostListenedArtist?.let {
                drawMetricPill(canvas, rx, y, rw, "Top Artist", it.name, accent, primary, secondary, s, alpha)
                y += 128f * s
            }
            snapshot.topGenres.firstOrNull()?.let {
                drawMetricPill(canvas, rx, y, rw, "Top Genre", it.label, accent, primary, secondary, s, alpha)
            }
        } else {
            val artSize = if (isSquare) 210f * s else 300f * s
            val topY = rect.top + 76f * s
            drawRoundedArtwork(canvas, artwork, RectF(left, topY, left + artSize, topY + artSize), 34f * s, accent)
            val tx = left + artSize + 34f * s
            canvas.drawText("${snapshot.totalMinutes}m", tx, topY + artSize * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = (if (isSquare) 66f else 84f) * s
                color = withAlpha(primary, alpha)
            })
            canvas.drawText("${snapshot.totalTracksPlayed} plays", tx, topY + artSize * 0.62f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = (if (isSquare) 26f else 32f) * s
                color = withAlpha(secondary, alpha)
            })
            canvas.drawText(truncate(snapshot.personality.title, 20), tx, topY + artSize * 0.82f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = (if (isSquare) 26f else 32f) * s
                color = withAlpha(accent, alpha)
            })

            var y = topY + artSize + (if (isSquare) 44f * s else 86f * s)
            val step = if (isSquare) 108f * s else 140f * s
            snapshot.mostListenedArtist?.let {
                drawMetricPill(canvas, left, y, w, "Top Artist", it.name, accent, primary, secondary, s, alpha)
                y += step
            }
            snapshot.mostPlayedSong?.let {
                drawMetricPill(canvas, left, y, w, "Top Song", it.title, accent, primary, secondary, s, alpha)
                y += step
            }
            snapshot.topGenres.firstOrNull()?.let {
                drawMetricPill(canvas, left, y, w, "Top Genre", it.label, accent, primary, secondary, s, alpha)
                y += step
            }
            snapshot.peakMonth?.let {
                drawMetricPill(canvas, left, y, w, "Peak Month", "${it.shortLabel} 2026", accent, primary, secondary, s, alpha)
            }
        }
    }

    private fun drawPaletteSwatches(canvas: Canvas, x: Float, y: Float, v: domain.recap.RecapVisualIdentity, s: Float) {
        val colors = listOf(
            v.surfaceDeepArgb.toInt(),
            v.primaryColorArgb.toInt(),
            v.secondaryColorArgb.toInt(),
            v.accentColorArgb.toInt()
        )
        val r = 24f * s
        colors.forEachIndexed { idx, color ->
            val cx = x + r + idx * (r * 2f + 16f * s)
            canvas.drawCircle(cx, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            canvas.drawCircle(cx, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f * s
                this.color = Color.argb(120, 255, 255, 255)
            })
        }
    }

    private fun drawSongRankRow(
        canvas: Canvas, x: Float, y: Float, w: Float, h: Float,
        rank: Int, title: String, subtitle: String,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val rect = RectF(x, y, x + w, y + h)
        canvas.drawRoundRect(rect, 22f * s, 22f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (rank == 1) withAlpha(accent, 42) else Color.argb(46, 255, 255, 255)
        })
        canvas.drawText(
            "$rank",
            x + 30f * s, y + h * 0.64f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = (h * 0.42f).coerceAtMost(46f * s)
                color = if (rank == 1) withAlpha(accent, alpha) else withAlpha(secondary, alpha)
            }
        )
        canvas.drawText(
            truncate(title, 26),
            x + 90f * s, y + h * 0.44f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = (h * 0.28f).coerceAtMost(35f * s)
                color = withAlpha(primary, alpha)
            }
        )
        canvas.drawText(
            truncate(subtitle, 32),
            x + 90f * s, y + h * 0.76f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = (h * 0.21f).coerceAtMost(26f * s)
                color = withAlpha(secondary, alpha)
            }
        )
    }

    private fun drawSectionLabel(canvas: Canvas, text: String, x: Float, y: Float, color: Int, s: Float, alpha: Int) {
        canvas.drawText(
            text, x, y,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                textSize = 24f * s
                this.color = withAlpha(color, alpha)
                letterSpacing = 0.14f
            }
        )
    }

    private fun drawMetricPill(
        canvas: Canvas, x: Float, y: Float, width: Float, label: String, value: String,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val h = 104f * s
        val rect = RectF(x, y, x + width, y + h)
        canvas.drawRoundRect(rect, 24f * s, 24f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) })
        canvas.drawRoundRect(
            rect, 24f * s, 24f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.8f * s
                color = withAlpha(accent, 66)
            }
        )
        canvas.drawText(
            truncate(label, 28), x + 28f * s, y + 38f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = 23f * s
                color = withAlpha(secondary, alpha)
            }
        )
        canvas.drawText(
            truncate(value, 30), x + 28f * s, y + 80f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 33f * s
                color = withAlpha(primary, alpha)
            }
        )
    }

    private fun drawRoundedArtwork(canvas: Canvas, bitmap: Bitmap?, dst: RectF, radius: Float, accent: Int) {
        canvas.drawRoundRect(
            RectF(dst.left - 7f, dst.top - 7f, dst.right + 7f, dst.bottom + 7f),
            radius + 5f, radius + 5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 52) }
        )
        canvas.save()
        val path = Path().apply { addRoundRect(dst, radius, radius, Path.Direction.CW) }
        canvas.clipPath(path)
        if (bitmap != null && !bitmap.isRecycled) {
            canvas.drawBitmap(bitmap, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawRect(
                dst,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(dst.left, dst.top, dst.right, dst.bottom, withAlpha(accent, 118), Color.rgb(18, 22, 34), Shader.TileMode.CLAMP)
                }
            )
            // Tasteful abstract MAYUR wave emblem (no fabricated photo)
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = dst.width() * 0.018f
                color = Color.argb(120, 255, 255, 255)
            }
            canvas.drawCircle(dst.centerX(), dst.centerY(), dst.width() * 0.28f, ringPaint)
            canvas.drawCircle(dst.centerX(), dst.centerY(), dst.width() * 0.14f, ringPaint)
            canvas.drawCircle(dst.centerX(), dst.centerY(), dst.width() * 0.05f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        canvas.restore()
    }

    private fun drawPatternMotif(
        canvas: Canvas, width: Int, height: Int, style: RecapPatternStyle,
        accent: Int, secondary: Int, phase: Float, s: Float
    ) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 2.6f * s
            color = withAlpha(accent, 42)
        }
        val cx = width * 0.5f
        val cy = height * 0.36f
        when (style) {
            RecapPatternStyle.VINYL_RINGS, RecapPatternStyle.ORBITAL_WAVES -> {
                for (i in 1..6) {
                    val r = (140f + i * 92f + sin(phase * 1.4f + i) * 10f) * s
                    canvas.drawCircle(cx, cy, r, stroke)
                }
            }
            RecapPatternStyle.PRISM_RIBBONS, RecapPatternStyle.AURORA_VEIL -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL
                    color = withAlpha(secondary, 34)
                }
                for (i in 0..3) {
                    val path = Path()
                    val baseY = (height * (0.18f + i * 0.21f))
                    path.moveTo(0f, baseY)
                    var x = 0f
                    while (x <= width) {
                        val y = baseY + sin(x * 0.0045 + phase + i).toFloat() * 68f * s
                        path.lineTo(x, y)
                        x += 48f * s
                    }
                    path.lineTo(width.toFloat(), baseY + 140f * s)
                    path.lineTo(0f, baseY + 140f * s)
                    path.close()
                    canvas.drawPath(path, p)
                }
            }
            RecapPatternStyle.SONIC_GRID, RecapPatternStyle.STARFIELD_PULSE -> {
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 78) }
                for (i in 0 until 20) {
                    val angle = i * (2.0 * PI / 20.0) + phase * 0.25
                    val radius = (160f + (i % 4) * 120f) * s
                    val px = cx + (cos(angle) * radius).toFloat()
                    val py = cy + (sin(angle) * radius).toFloat()
                    canvas.drawCircle(px, py, (4f + (i % 3) * 2.5f) * s, dot)
                }
            }
        }
    }

    private fun drawWrappedText(canvas: Canvas, text: String, paint: TextPaint, x: Float, y: Float, maxWidth: Int, maxLines: Int) {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidth.coerceAtLeast(100))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun evenDimension(value: Int): Int = if (value % 2 == 0) value else value + 1
    private fun withAlpha(color: Int, alpha: Int): Int = Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    private fun truncate(text: String, maxLen: Int): String = if (text.length <= maxLen) text else text.take(maxLen - 1).trimEnd() + "…"

    private suspend fun loadArtworkForCard(snapshot: Recap2026Snapshot, cardType: Recap2026CardType): Bitmap? =
        withContext(Dispatchers.IO) {
            val artUrl = when (cardType) {
                Recap2026CardType.TOP_ARTIST -> snapshot.mostListenedArtist?.artworkUrl ?: snapshot.mostPlayedSong?.artworkUrl
                Recap2026CardType.TOP_SONG -> snapshot.mostPlayedSong?.artworkUrl ?: snapshot.favouriteAlbum?.artworkUrl
                else -> snapshot.mostPlayedSong?.artworkUrl ?: snapshot.favouriteAlbum?.artworkUrl
            }
            if (artUrl.isNullOrBlank()) return@withContext null
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artUrl)
                    .size(640)
                    .allowHardware(false)
                    .build()
                val res = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val bmp = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
            }.getOrNull()
        }

    private fun saveImageToMediaStore(sourceFile: File, displayName: String, mimeType: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MAYUR")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Cannot open gallery output stream")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }
            uri
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    private fun saveVideoToMediaStore(sourceFile: File, displayName: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/MAYUR")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Cannot open video output stream")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            }
            uri
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    private fun cancel(onState: (Recap2026ExportState) -> Unit): Recap2026ExportState {
        onState(Recap2026ExportState.Cancelled)
        return Recap2026ExportState.Cancelled
    }

    private class EglSurfaceRenderer(surface: android.view.Surface, private val width: Int, private val height: Int) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var programId = 0
        private var textureId = 0
        private val vertexBuffer: FloatBuffer

        init {
            val coords = floatArrayOf(-1f, -1f, 0f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, 0f, 0f, 1f, 1f, 1f, 0f)
            vertexBuffer = ByteBuffer.allocateDirect(coords.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(coords); position(0)
            }
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1)
            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

            val vs = compileShader(GLES20.GL_VERTEX_SHADER, "attribute vec2 aPos;attribute vec2 aTex;varying vec2 vTex;void main(){gl_Position=vec4(aPos,0.0,1.0);vTex=aTex;}")
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, "precision mediump float;varying vec2 vTex;uniform sampler2D uTex;void main(){gl_FragColor=texture2D(uTex,vTex);}")
            programId = GLES20.glCreateProgram().also {
                GLES20.glAttachShader(it, vs)
                GLES20.glAttachShader(it, fs)
                GLES20.glLinkProgram(it)
            }
            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            textureId = textures[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }

        fun drawBitmapFrame(bitmap: Bitmap, ptsNs: Long) {
            GLES20.glViewport(0, 0, width, height)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(programId)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)

            val posLoc = GLES20.glGetAttribLocation(programId, "aPos")
            val texLoc = GLES20.glGetAttribLocation(programId, "aTex")
            vertexBuffer.position(0)
            GLES20.glEnableVertexAttribArray(posLoc)
            GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)
            vertexBuffer.position(2)
            GLES20.glEnableVertexAttribArray(texLoc)
            GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        private fun compileShader(type: Int, src: String): Int =
            GLES20.glCreateShader(type).also {
                GLES20.glShaderSource(it, src)
                GLES20.glCompileShader(it)
            }

        fun release() {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    companion object {
        const val CARD_WIDTH = 1080
        const val CARD_HEIGHT = 1920
    }
}
