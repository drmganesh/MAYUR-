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
import domain.recap.RecapPatternStyle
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
import kotlin.math.sin

interface RecapExportEngine {
    suspend fun exportCardImage(
        snapshot: Recap2026Snapshot,
        cardType: Recap2026CardType,
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState

    suspend fun exportRecapVideo(
        snapshot: Recap2026Snapshot,
        highQuality1080p: Boolean,
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState

    fun buildShareIntent(contentUri: Uri, mimeType: String, shareCaption: String): Intent
}

/**
 * Fully local, zero-server exporter for MAYUR 2026 Music Recap.
 * - Exports crisp 9:16 PNG cards (`1080×1920`) to `Pictures/MAYUR` via MediaStore.
 * - Exports animated 9:16 MP4 highlight video (15s, 30 FPS) to `Movies/MAYUR` via EGL14 + MediaCodec + MediaMuxer.
 * - Uses native Android `Intent.ACTION_SEND` Sharesheet with temporary URI read permission.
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
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState = withContext(Dispatchers.Default) {
        try {
            onState(Recap2026ExportState.Exporting(0.15f, "Loading artwork...", isVideo = false))
            if (isCancelled.get()) return@withContext cancel(onState)

            val heroArt = loadArtworkForCard(snapshot, cardType)
            if (isCancelled.get()) return@withContext cancel(onState)

            onState(Recap2026ExportState.Exporting(0.55f, "Rendering 9:16 recap card...", isVideo = false))
            val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawRecapCard(canvas, CARD_WIDTH, CARD_HEIGHT, snapshot, cardType, heroArt, phase = 0f)

            if (isCancelled.get()) {
                bitmap.recycle()
                return@withContext cancel(onState)
            }

            onState(Recap2026ExportState.Exporting(0.85f, "Saving to Pictures/MAYUR...", isVideo = false))
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val displayName = "MAYUR_2026_${cardType.fileSlug}_$stamp.png"
            val tempFile = File(File(context.cacheDir, "recap_exports").apply { mkdirs() }, displayName)
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()

            val sizeBytes = tempFile.length()
            val savedUri = saveImageToMediaStore(tempFile, displayName, "image/png")
            tempFile.delete()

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
        }
    }

    override suspend fun exportRecapVideo(
        snapshot: Recap2026Snapshot,
        highQuality1080p: Boolean,
        isCancelled: AtomicBoolean,
        onState: (Recap2026ExportState) -> Unit
    ): Recap2026ExportState = withContext(Dispatchers.Default) {
        val width = if (highQuality1080p) 1080 else 720
        val height = if (highQuality1080p) 1920 else 1280
        val fps = 30
        val durationSec = 15
        val totalFrames = fps * durationSec
        val scenes = listOf(
            Recap2026CardType.TOTAL_TIME,
            Recap2026CardType.TOP_SONGS,
            Recap2026CardType.TOP_ARTIST,
            Recap2026CardType.PERSONALITY,
            Recap2026CardType.SUMMARY
        )
        val framesPerScene = totalFrames / scenes.size

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglHelper: EglSurfaceRenderer? = null
        var frameBitmap: Bitmap? = null
        var tempFile: File? = null
        var muxerStarted = false

        try {
            onState(Recap2026ExportState.Exporting(0.05f, "Preparing artwork & video encoder...", isVideo = true))
            val artMap = scenes.associateWith { loadArtworkForCard(snapshot, it) }
            if (isCancelled.get()) return@withContext cancel(onState)

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val displayName = "MAYUR_2026_Recap_$stamp.mp4"
            tempFile = File(File(context.cacheDir, "recap_exports").apply { mkdirs() }, displayName)

            val bitrate = if (highQuality1080p) 8_500_000 else 5_000_000
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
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
                val sceneProgress = (frame % framesPerScene).toFloat() / framesPerScene.toFloat()
                val phase = (frame.toFloat() / fps.toFloat())

                drawRecapCard(
                    canvas = canvas,
                    width = width,
                    height = height,
                    snapshot = snapshot,
                    cardType = sceneType,
                    artwork = artMap[sceneType],
                    phase = phase,
                    revealFraction = (sceneProgress * 4.5f).coerceIn(0f, 1f)
                )
                gl.drawBitmapFrame(bmp, frame * frameDurationNs)
                drainEncoder(endOfStream = false)

                if (frame % 15 == 0 || frame == totalFrames - 1) {
                    val progress = 0.08f + 0.80f * (frame.toFloat() / totalFrames.toFloat())
                    onState(
                        Recap2026ExportState.Exporting(
                            progress = progress,
                            statusLabel = "Rendering 2026 recap video (${frame + 1}/$totalFrames)...",
                            isVideo = true
                        )
                    )
                }
            }

            drainEncoder(endOfStream = true)
            if (isCancelled.get()) return@withContext cancel(onState)

            onState(Recap2026ExportState.Exporting(0.94f, "Saving video to Movies/MAYUR...", isVideo = true))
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
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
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
     * Public renderer usable for both static 9:16 PNG card export and 9:16 animated video frames.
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
        val s = width / 1080f

        // 1. Rich multi-stop gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(deepColor, primaryColor, secondaryColor, deepColor),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // 2. Soft blurred/scaled album art glow backdrop
        if (artwork != null && !artwork.isRecycled) {
            val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 42 }
            val dst = RectF(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(artwork, null, dst, artPaint)
            val scrim = Paint().apply { color = Color.argb(180, Color.red(deepColor), Color.green(deepColor), Color.blue(deepColor)) }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrim)
        }

        // 3. Deterministic visual motif
        drawPatternMotif(canvas, width, height, v.patternStyle, accentColor, secondaryColor, phase, s)

        // 4. Radial accent halo
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.5f, height * 0.32f, width * 0.62f,
                intArrayOf(withAlpha(accentColor, 62), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), haloPaint)

        // 5. Header MAYUR Branding
        val pad = 88f * s
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accentColor, 36) }
        val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * s
            color = withAlpha(accentColor, 130)
        }
        val pillRect = RectF(pad, 96f * s, pad + 328f * s, 162f * s)
        canvas.drawRoundRect(pillRect, 33f * s, 33f * s, pillPaint)
        canvas.drawRoundRect(pillRect, 33f * s, 33f * s, pillStroke)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 30f * s
            color = accentColor
            letterSpacing = 0.08f
        }
        canvas.drawText("MAYUR • 2026", pad + 34f * s, 140f * s, brandPaint)

        val cardTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            textSize = 26f * s
            color = textSecondary
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(cardType.displayName.uppercase(Locale.US), width - pad, 138f * s, cardTagPaint)

        // 6. Content Body (alpha respects revealFraction during animated video transitions)
        val alphaInt = (255f * revealFraction.coerceIn(0.15f, 1f)).toInt()
        val yShift = (1f - revealFraction.coerceIn(0f, 1f)) * 42f * s
        canvas.save()
        canvas.translate(0f, yShift)

        when (cardType) {
            Recap2026CardType.TOTAL_TIME -> drawTotalTimeCard(canvas, width, snapshot, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.TOP_SONGS -> drawTopSongsCard(canvas, width, snapshot, artwork, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.TOP_ARTIST -> drawTopArtistCard(canvas, width, snapshot, artwork, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.TOP_ALBUM -> drawTopAlbumCard(canvas, width, snapshot, artwork, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.PERSONALITY -> drawPersonalityCard(canvas, width, snapshot, accentColor, textPrimary, textSecondary, s, alphaInt)
            Recap2026CardType.SUMMARY -> drawSummaryCard(canvas, width, snapshot, artwork, accentColor, textPrimary, textSecondary, s, alphaInt)
        }
        canvas.restore()

        // 7. Footer branding
        val footerLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(textSecondary, 75)
            strokeWidth = 2f * s
        }
        canvas.drawLine(pad, height - 156f * s, width - pad, height - 156f * s, footerLine)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.NORMAL)
            textSize = 27f * s
            color = textSecondary
        }
        canvas.drawText("My 2026 Music Recap • Created locally on MAYUR", pad, height - 102f * s, footerPaint)
    }

    private fun drawTotalTimeCard(
        canvas: Canvas, width: Int, snapshot: Recap2026Snapshot,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val pad = 88f * s
        drawSectionLabel(canvas, "TOTAL LISTENING TIME", pad, 340f * s, accent, s, alpha)
        val bigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 210f * s
            color = withAlpha(primary, alpha)
        }
        canvas.drawText("${snapshot.totalMinutes}", pad, 560f * s, bigPaint)
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 68f * s
            color = withAlpha(accent, alpha)
        }
        canvas.drawText("minutes in 2026", pad, 650f * s, unitPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.NORMAL)
            textSize = 40f * s
            color = withAlpha(secondary, alpha)
        }
        canvas.drawText("≈ ${formatRecapHoursCompact(snapshot.totalListeningMs)} hours of real playback", pad, 730f * s, subPaint)

        var y = 920f * s
        drawMetricPill(canvas, pad, y, width - pad * 2, "Valid Tracks Played", "${snapshot.totalTracksPlayed} plays", accent, primary, secondary, s, alpha)
        y += 170f * s
        drawMetricPill(canvas, pad, y, width - pad * 2, "Unique Songs", "${snapshot.uniqueTracksPlayed} songs", accent, primary, secondary, s, alpha)
        y += 170f * s
        snapshot.mostActiveDay?.let { day ->
            drawMetricPill(canvas, pad, y, width - pad * 2, "Most Active Day", "${day.displayLabel} (${formatRecapDuration(day.listenedMs)})", accent, primary, secondary, s, alpha)
            y += 170f * s
        }
        snapshot.favouritePeriod?.let { p ->
            drawMetricPill(canvas, pad, y, width - pad * 2, "Favourite Window", p.label, accent, primary, secondary, s, alpha)
        }
    }

    private fun drawTopSongsCard(
        canvas: Canvas, width: Int, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val pad = 88f * s
        drawSectionLabel(canvas, "YOUR TOP 5 SONGS OF 2026", pad, 300f * s, accent, s, alpha)
        drawRoundedArtwork(canvas, artwork, RectF(pad, 340f * s, pad + 260f * s, 600f * s), 34f * s, accent)
        snapshot.mostPlayedSong?.let { top ->
            val tPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 48f * s
                color = withAlpha(primary, alpha)
            }
            drawWrappedText(canvas, top.title, tPaint, pad + 296f * s, 390f * s, (width - pad * 2 - 296f * s).toInt(), 2)
            val aPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = 34f * s
                color = withAlpha(secondary, alpha)
            }
            canvas.drawText(top.artist, pad + 296f * s, 540f * s, aPaint)
        }

        var y = 690f * s
        snapshot.topSongs.take(5).forEachIndexed { idx, song ->
            val cardRect = RectF(pad, y, width - pad, y + 150f * s)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(66, 255, 255, 255) }
            canvas.drawRoundRect(cardRect, 28f * s, 28f * s, bg)

            val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 48f * s
                color = withAlpha(accent, alpha)
            }
            canvas.drawText("${idx + 1}", pad + 32f * s, y + 92f * s, rankPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = 36f * s
                color = withAlpha(primary, alpha)
            }
            canvas.drawText(truncate(song.title, 26), pad + 102f * s, y + 68f * s, titlePaint)

            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = 27f * s
                color = withAlpha(secondary, alpha)
            }
            canvas.drawText("${truncate(song.artist, 26)} • ${song.playCount} plays", pad + 102f * s, y + 114f * s, subPaint)
            y += 176f * s
        }
    }

    private fun drawTopArtistCard(
        canvas: Canvas, width: Int, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val pad = 88f * s
        drawSectionLabel(canvas, "MOST-LISTENED ARTIST", pad, 310f * s, accent, s, alpha)
        val artSize = 460f * s
        val artLeft = (width - artSize) / 2f
        drawRoundedArtwork(canvas, artwork, RectF(artLeft, 360f * s, artLeft + artSize, 360f * s + artSize), artSize / 2f, accent)

        val artist = snapshot.mostListenedArtist
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 86f * s
            color = withAlpha(primary, alpha)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(truncate(artist?.name ?: "Your Artists", 18), width * 0.5f, 955f * s, namePaint)

        if (artist != null) {
            val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = 38f * s
                color = withAlpha(accent, alpha)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("${formatRecapDuration(artist.listenedMs)} • ${artist.playCount} plays", width * 0.5f, 1025f * s, detailPaint)
        }

        var y = 1130f * s
        snapshot.topArtists.drop(1).take(4).forEachIndexed { idx, item ->
            drawMetricPill(
                canvas, pad, y, width - pad * 2,
                "#${idx + 2} ${item.name}",
                "${formatRecapDuration(item.listenedMs)}",
                accent, primary, secondary, s, alpha
            )
            y += 130f * s
        }
    }

    private fun drawTopAlbumCard(
        canvas: Canvas, width: Int, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val pad = 88f * s
        drawSectionLabel(canvas, "FAVOURITE ALBUM OF 2026", pad, 310f * s, accent, s, alpha)
        val artSize = 520f * s
        val artLeft = (width - artSize) / 2f
        drawRoundedArtwork(canvas, artwork, RectF(artLeft, 370f * s, artLeft + artSize, 370f * s + artSize), 44f * s, accent)

        val album = snapshot.favouriteAlbum
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 72f * s
            color = withAlpha(primary, alpha)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(truncate(album?.title ?: "Your 2026 Albums", 22), width * 0.5f, 1020f * s, titlePaint)
        if (album != null) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.NORMAL)
                textSize = 40f * s
                color = withAlpha(secondary, alpha)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(truncate(album.artist, 28), width * 0.5f, 1090f * s, subPaint)
            drawMetricPill(canvas, pad, 1220f * s, width - pad * 2, "Listening Time", formatRecapDuration(album.listenedMs), accent, primary, secondary, s, alpha)
            drawMetricPill(canvas, pad, 1380f * s, width - pad * 2, "Total Plays", "${album.playCount} plays", accent, primary, secondary, s, alpha)
        }
    }

    private fun drawPersonalityCard(
        canvas: Canvas, width: Int, snapshot: Recap2026Snapshot,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val pad = 88f * s
        val p = snapshot.personality
        drawSectionLabel(canvas, "LISTENING IDENTITY", pad, 390f * s, accent, s, alpha)
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            textSize = 34f * s
            color = withAlpha(accent, alpha)
        }
        canvas.drawText(p.badgeLabel.uppercase(Locale.US), pad, 500f * s, badgePaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 108f * s
            color = withAlpha(primary, alpha)
        }
        drawWrappedText(canvas, p.title, titlePaint, pad, 550f * s, (width - pad * 2).toInt(), 2)

        val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 46f * s
            color = withAlpha(accent, alpha)
        }
        drawWrappedText(canvas, p.tagline, tagPaint, pad, 860f * s, (width - pad * 2).toInt(), 2)

        val descPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.NORMAL)
            textSize = 38f * s
            color = withAlpha(secondary, alpha)
        }
        drawWrappedText(canvas, p.description, descPaint, pad, 1020f * s, (width - pad * 2).toInt(), 4)

        snapshot.favouriteMood?.let { mood ->
            drawMetricPill(canvas, pad, 1340f * s, width - pad * 2, "Top Mood", mood.label, accent, primary, secondary, s, alpha)
        }
        snapshot.favouritePeriod?.let { period ->
            drawMetricPill(canvas, pad, 1495f * s, width - pad * 2, "Peak Window", period.label, accent, primary, secondary, s, alpha)
        }
    }

    private fun drawSummaryCard(
        canvas: Canvas, width: Int, snapshot: Recap2026Snapshot, artwork: Bitmap?,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val pad = 88f * s
        drawSectionLabel(canvas, "2026 IN SOUND", pad, 290f * s, accent, s, alpha)
        drawRoundedArtwork(canvas, artwork, RectF(pad, 330f * s, pad + 320f * s, 650f * s), 36f * s, accent)

        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 90f * s
            color = withAlpha(primary, alpha)
        }
        canvas.drawText("${snapshot.totalMinutes}m", pad + 356f * s, 455f * s, timePaint)
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.NORMAL)
            textSize = 34f * s
            color = withAlpha(secondary, alpha)
        }
        canvas.drawText("${snapshot.totalTracksPlayed} plays", pad + 356f * s, 515f * s, subPaint)
        canvas.drawText(snapshot.personality.title, pad + 356f * s, 575f * s, Paint(subPaint).apply { color = withAlpha(accent, alpha) })

        var y = 730f * s
        snapshot.mostListenedArtist?.let {
            drawMetricPill(canvas, pad, y, width - pad * 2, "Top Artist", it.name, accent, primary, secondary, s, alpha)
            y += 145f * s
        }
        snapshot.mostPlayedSong?.let {
            drawMetricPill(canvas, pad, y, width - pad * 2, "Top Song", it.title, accent, primary, secondary, s, alpha)
            y += 145f * s
        }
        snapshot.topGenres.firstOrNull()?.let {
            drawMetricPill(canvas, pad, y, width - pad * 2, "Top Genre", it.label, accent, primary, secondary, s, alpha)
            y += 145f * s
        }
        snapshot.peakMonth?.let {
            drawMetricPill(canvas, pad, y, width - pad * 2, "Peak Month", "${it.shortLabel} 2026", accent, primary, secondary, s, alpha)
            y += 145f * s
        }

        // Top 3 preview footer
        if (snapshot.topSongs.isNotEmpty()) {
            val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                textSize = 26f * s
                color = withAlpha(accent, alpha)
            }
            canvas.drawText("TOP TRACKS", pad, y + 40f * s, headPaint)
            y += 90f * s
            snapshot.topSongs.take(3).forEachIndexed { idx, song ->
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(displayFont, Typeface.BOLD)
                    textSize = 33f * s
                    color = withAlpha(primary, alpha)
                }
                canvas.drawText("${idx + 1}. ${truncate(song.title, 30)}", pad, y, line)
                y += 58f * s
            }
        }
    }

    private fun drawSectionLabel(canvas: Canvas, text: String, x: Float, y: Float, color: Int, s: Float, alpha: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            textSize = 29f * s
            this.color = withAlpha(color, alpha)
            letterSpacing = 0.14f
        }
        canvas.drawText(text, x, y, p)
    }

    private fun drawMetricPill(
        canvas: Canvas, x: Float, y: Float, width: Float, label: String, value: String,
        accent: Int, primary: Int, secondary: Int, s: Float, alpha: Int
    ) {
        val rect = RectF(x, y, x + width, y + 112f * s)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * s
            color = withAlpha(accent, 64)
        }
        canvas.drawRoundRect(rect, 26f * s, 26f * s, fill)
        canvas.drawRoundRect(rect, 26f * s, 26f * s, stroke)

        val lPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.NORMAL)
            textSize = 26f * s
            color = withAlpha(secondary, alpha)
        }
        val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 36f * s
            color = withAlpha(primary, alpha)
        }
        canvas.drawText(truncate(label, 28), x + 32f * s, y + 42f * s, lPaint)
        canvas.drawText(truncate(value, 32), x + 32f * s, y + 86f * s, vPaint)
    }

    private fun drawRoundedArtwork(canvas: Canvas, bitmap: Bitmap?, dst: RectF, radius: Float, accent: Int) {
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 52) }
        canvas.drawRoundRect(RectF(dst.left - 8f, dst.top - 8f, dst.right + 8f, dst.bottom + 8f), radius + 6f, radius + 6f, shadow)
        canvas.save()
        val path = Path().apply { addRoundRect(dst, radius, radius, Path.Direction.CW) }
        canvas.clipPath(path)
        if (bitmap != null && !bitmap.isRecycled) {
            canvas.drawBitmap(bitmap, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            val ph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(dst.left, dst.top, dst.right, dst.bottom, withAlpha(accent, 110), Color.rgb(18, 22, 34), Shader.TileMode.CLAMP)
            }
            canvas.drawRect(dst, ph)
            val note = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayFont, Typeface.BOLD)
                textSize = dst.width() * 0.34f
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("♪", dst.centerX(), dst.centerY() + dst.height() * 0.12f, note)
        }
        canvas.restore()
    }

    private fun drawPatternMotif(
        canvas: Canvas, width: Int, height: Int, style: RecapPatternStyle,
        accent: Int, secondary: Int, phase: Float, s: Float
    ) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 3f * s
            color = withAlpha(accent, 44)
        }
        val cx = width * 0.5f
        val cy = height * 0.36f
        when (style) {
            RecapPatternStyle.VINYL_RINGS, RecapPatternStyle.ORBITAL_WAVES -> {
                for (i in 1..6) {
                    val r = (150f + i * 95f + sin(phase * 1.4f + i) * 10f) * s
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
                    val baseY = (260f + i * 380f) * s
                    path.moveTo(0f, baseY)
                    var x = 0f
                    while (x <= width) {
                        val y = baseY + sin(x * 0.0045 + phase + i).toFloat() * 90f * s
                        path.lineTo(x, y)
                        x += 48f * s
                    }
                    path.lineTo(width.toFloat(), baseY + 180f * s)
                    path.lineTo(0f, baseY + 180f * s)
                    path.close()
                    canvas.drawPath(path, p)
                }
            }
            RecapPatternStyle.SONIC_GRID, RecapPatternStyle.STARFIELD_PULSE -> {
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 78) }
                for (i in 0 until 20) {
                    val angle = i * (2.0 * PI / 20.0) + phase * 0.25
                    val radius = (180f + (i % 4) * 130f) * s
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

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun truncate(text: String, maxLen: Int): String =
        if (text.length <= maxLen) text else text.take(maxLen - 1).trimEnd() + "…"

    private suspend fun loadArtworkForCard(snapshot: Recap2026Snapshot, cardType: Recap2026CardType): Bitmap? =
        withContext(Dispatchers.IO) {
            val artUrl = when (cardType) {
                Recap2026CardType.TOP_ARTIST -> snapshot.mostListenedArtist?.artworkUrl ?: snapshot.mostPlayedSong?.artworkUrl
                Recap2026CardType.TOP_ALBUM -> snapshot.favouriteAlbum?.artworkUrl ?: snapshot.mostPlayedSong?.artworkUrl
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
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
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
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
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

    /**
     * Minimal EGL14 + GLES20 textured quad renderer for pushing Canvas bitmaps directly
     * into a MediaCodec input Surface with exact nanosecond presentation timestamps.
     */
    private class EglSurfaceRenderer(surface: android.view.Surface, private val width: Int, private val height: Int) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var programId = 0
        private var textureId = 0
        private val vertexBuffer: FloatBuffer

        init {
            val coords = floatArrayOf(
                -1f, -1f, 0f, 1f,
                 1f, -1f, 1f, 1f,
                -1f,  1f, 0f, 0f,
                 1f,  1f, 1f, 0f
            )
            vertexBuffer = ByteBuffer.allocateDirect(coords.size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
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
