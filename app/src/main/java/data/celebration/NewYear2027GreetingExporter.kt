package data.celebration

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import domain.celebration.NewYear2027Policy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

sealed interface NewYear2027ShareState {
    data object Idle : NewYear2027ShareState
    data object Exporting : NewYear2027ShareState
    data class Ready(val uri: Uri, val displayName: String) : NewYear2027ShareState
    data class Error(val message: String) : NewYear2027ShareState
}

interface NewYear2027ExporterContract {
    suspend fun exportHighResGreetingCard(): NewYear2027ShareState
    fun buildShareIntent(contentUri: Uri, caption: String = NewYear2027Policy.SHARE_CAPTION): Intent
}

/**
 * High-resolution (1080×1920) offline greeting-card PNG generator and native Android Sharesheet
 * integration for MAYUR Happy New Year 2027.
 */
open class NewYear2027GreetingExporter(
    private val context: Context
) : NewYear2027ExporterContract {

    companion object {
        const val CARD_WIDTH = 1080
        const val CARD_HEIGHT = 1920
    }

    private val displayFont: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.outfit) }.getOrNull()
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private val bodyFont: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }.getOrNull()
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    override suspend fun exportHighResGreetingCard(): NewYear2027ShareState = withContext(Dispatchers.Default) {
        var bitmap: Bitmap? = null
        var tempFile: File? = null
        try {
            bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawGreetingCard(canvas, CARD_WIDTH, CARD_HEIGHT)

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val displayName = "MAYUR_Happy_New_Year_2027_$stamp.png"
            tempFile = File(File(context.cacheDir, "celebration_exports").apply { mkdirs() }, displayName)
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            bitmap = null

            val savedUri = saveImageToMediaStore(tempFile, displayName)
                ?: return@withContext NewYear2027ShareState.Error("Could not save greeting card image.")

            NewYear2027ShareState.Ready(uri = savedUri, displayName = displayName)
        } catch (t: Throwable) {
            NewYear2027ShareState.Error(t.message ?: "Unable to export greeting card right now.")
        } finally {
            runCatching { bitmap?.recycle() }
            runCatching { tempFile?.delete() }
        }
    }

    override fun buildShareIntent(contentUri: Uri, caption: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share New Year 2027 Greeting").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Pure Canvas renderer (also exercised directly by Robolectric native graphics tests).
     */
    fun drawGreetingCard(canvas: Canvas, width: Int, height: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        val scale = minDim / 1080f

        val midnightTop = Color.parseColor("#080D24")
        val deepPurple = Color.parseColor("#1D103D")
        val midnightBottom = Color.parseColor("#070A1A")
        val goldBright = Color.parseColor("#F7D47A")
        val champagne = Color.parseColor("#FDEBC4")
        val warmWhite = Color.parseColor("#FFF8EE")
        val softLavender = Color.parseColor("#CBB8EE")

        // 1. Rich midnight-blue to deep-purple vertical backdrop
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w * 0.4f, h,
                intArrayOf(midnightTop, deepPurple, Color.parseColor("#12143A"), midnightBottom),
                floatArrayOf(0f, 0.36f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 2. Ambient radial gold/purple blooms
        drawBloom(canvas, w * 0.50f, h * 0.34f, minDim * 0.62f, Color.argb(66, 247, 212, 122))
        drawBloom(canvas, w * 0.18f, h * 0.18f, minDim * 0.44f, Color.argb(72, 124, 77, 255))
        drawBloom(canvas, w * 0.84f, h * 0.24f, minDim * 0.40f, Color.argb(58, 253, 235, 196))
        drawBloom(canvas, w * 0.50f, h * 0.82f, minDim * 0.50f, Color.argb(54, 111, 70, 210))

        // 3. Celebratory fireworks bursts
        drawFireworkBurst(canvas, w * 0.20f, h * 0.17f, minDim * 0.14f, goldBright, champagne, scale)
        drawFireworkBurst(canvas, w * 0.82f, h * 0.15f, minDim * 0.12f, champagne, softLavender, scale)
        drawFireworkBurst(canvas, w * 0.84f, h * 0.36f, minDim * 0.09f, goldBright, warmWhite, scale)
        drawFireworkBurst(canvas, w * 0.14f, h * 0.38f, minDim * 0.085f, softLavender, goldBright, scale)

        // 4. Sparkling starfield & subtle confetti
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 54) {
            val sx = ((i * 173 + 47) % 97) / 97f * w
            val sy = ((i * 229 + 19) % 99) / 99f * h
            val r = (1.6f + (i % 4) * 1.1f) * scale
            starPaint.color = when (i % 3) {
                0 -> Color.argb(190, 255, 248, 238)
                1 -> Color.argb(170, 247, 212, 122)
                else -> Color.argb(135, 203, 184, 238)
            }
            canvas.drawCircle(sx, sy, r, starPaint)
        }

        val confettiPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 26) {
            val cx = ((i * 197 + 31) % 91) / 91f * w
            val cy = ((i * 149 + 73) % 95) / 95f * h
            val cw = (10f + (i % 3) * 4f) * scale
            val ch = (4.5f + (i % 2) * 2.5f) * scale
            canvas.save()
            canvas.rotate((i * 37f) % 180f, cx, cy)
            confettiPaint.color = when (i % 3) {
                0 -> Color.argb(165, 247, 212, 122)
                1 -> Color.argb(145, 253, 235, 196)
                else -> Color.argb(120, 179, 152, 245)
            }
            canvas.drawRoundRect(
                RectF(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f),
                ch / 2f, ch / 2f, confettiPaint
            )
            canvas.restore()
        }

        // 5. Delicate inner champagne card frame
        val frameMarginX = w * 0.068f
        val frameMarginY = h * 0.056f
        val frameRect = RectF(frameMarginX, frameMarginY, w - frameMarginX, h - frameMarginY)
        val frameFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(58, 8, 12, 32)
        }
        canvas.drawRoundRect(frameRect, 48f * scale, 48f * scale, frameFill)

        val frameStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f * scale
            shader = LinearGradient(
                frameRect.left, frameRect.top, frameRect.right, frameRect.bottom,
                intArrayOf(
                    Color.argb(150, 247, 212, 122),
                    Color.argb(75, 203, 184, 238),
                    Color.argb(155, 253, 235, 196)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(frameRect, 48f * scale, 48f * scale, frameStroke)

        // 6. MAYUR harmonic crest emblem
        val emblemCenterY = h * 0.19f
        drawMayurCrest(canvas, w / 2f, emblemCenterY, 56f * scale, goldBright, champagne)

        // 7. Brand label & date badge
        val eyebrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            textSize = 28f * scale
            letterSpacing = 0.24f
            textAlign = Paint.Align.CENTER
            color = champagne
        }
        canvas.drawText("MAYUR", w / 2f, h * 0.265f, eyebrowPaint)

        val badgeText = NewYear2027Policy.DATE_BADGE
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            textSize = 24f * scale
            letterSpacing = 0.18f
            textAlign = Paint.Align.CENTER
            color = goldBright
        }
        val badgeW = 310f * scale
        val badgeH = 54f * scale
        val badgeTop = h * 0.292f
        val badgeRect = RectF(w / 2f - badgeW / 2f, badgeTop, w / 2f + badgeW / 2f, badgeTop + badgeH)
        canvas.drawRoundRect(
            badgeRect,
            badgeH / 2f, badgeH / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 247, 212, 122) }
        )
        canvas.drawRoundRect(
            badgeRect,
            badgeH / 2f, badgeH / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f * scale
                color = Color.argb(145, 247, 212, 122)
            }
        )
        canvas.drawText(badgeText, w / 2f, badgeTop + badgeH * 0.65f, badgePaint)

        // 8. Heading: HAPPY NEW YEAR
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 62f * scale
            letterSpacing = 0.12f
            textAlign = Paint.Align.CENTER
            color = warmWhite
            setShadowLayer(22f * scale, 0f, 0f, Color.argb(150, 247, 212, 122))
        }
        canvas.drawText(NewYear2027Policy.HEADING, w / 2f, h * 0.405f, headingPaint)

        // 9. Illuminated 2027 numerals
        val yearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 232f * scale
            letterSpacing = 0.05f
            textAlign = Paint.Align.CENTER
            shader = LinearGradient(
                0f, h * 0.42f, 0f, h * 0.56f,
                intArrayOf(warmWhite, goldBright, Color.parseColor("#E3A84B"), champagne),
                floatArrayOf(0f, 0.42f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            setShadowLayer(36f * scale, 0f, 0f, Color.argb(175, 247, 212, 122))
        }
        canvas.drawText(NewYear2027Policy.YEAR_LABEL, w / 2f, h * 0.542f, yearPaint)

        // 10. Ornamental divider line
        val divY = h * 0.592f
        val divHalf = w * 0.24f
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 2.4f * scale
            shader = LinearGradient(
                w / 2f - divHalf, divY, w / 2f + divHalf, divY,
                intArrayOf(Color.TRANSPARENT, goldBright, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawLine(w / 2f - divHalf, divY, w / 2f + divHalf, divY, divPaint)
        canvas.drawCircle(w / 2f, divY, 5.5f * scale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = champagne })

        // 11. Greeting message (multi-line StaticLayout)
        val msgWidth = (w * 0.74f).toInt().coerceAtLeast(100)
        val msgPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bodyFont
            textSize = 36f * scale
            color = warmWhite
        }
        val msgLayout = StaticLayout.Builder.obtain(
            NewYear2027Policy.MESSAGE, 0, NewYear2027Policy.MESSAGE.length, msgPaint, msgWidth
        )
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(14f * scale, 1f)
            .build()
        canvas.save()
        canvas.translate((w - msgWidth) / 2f, h * 0.635f)
        msgLayout.draw(canvas)
        canvas.restore()

        // 12. Signature: With love, Team MAYUR
        val sigLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bodyFont
            textSize = 30f * scale
            textAlign = Paint.Align.CENTER
            color = softLavender
        }
        canvas.drawText("With love,", w / 2f, h * 0.845f, sigLabelPaint)

        val sigTeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            textSize = 42f * scale
            letterSpacing = 0.06f
            textAlign = Paint.Align.CENTER
            color = goldBright
        }
        canvas.drawText("Team MAYUR", w / 2f, h * 0.882f, sigTeamPaint)

        // Subtle footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bodyFont
            textSize = 20f * scale
            letterSpacing = 0.14f
            textAlign = Paint.Align.CENTER
            color = Color.argb(145, 253, 235, 196)
        }
        canvas.drawText("MAYUR MUSIC • CELEBRATING 2027", w / 2f, h * 0.922f, footerPaint)
    }

    private fun drawBloom(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, radius, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, cy, radius, paint)
    }

    private fun drawFireworkBurst(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        primary: Int,
        secondary: Int,
        scale: Float
    ) {
        val rays = 18
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }
        val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until rays) {
            val angle = (2.0 * PI * i) / rays
            val lenFactor = if (i % 2 == 0) 1f else 0.72f
            val innerR = radius * 0.22f
            val outerR = radius * lenFactor
            val x1 = cx + (cos(angle) * innerR).toFloat()
            val y1 = cy + (sin(angle) * innerR).toFloat()
            val x2 = cx + (cos(angle) * outerR).toFloat()
            val y2 = cy + (sin(angle) * outerR).toFloat()
            val color = if (i % 2 == 0) primary else secondary
            rayPaint.strokeWidth = (if (i % 2 == 0) 3.6f else 2.2f) * scale
            rayPaint.shader = LinearGradient(
                x1, y1, x2, y2,
                Color.argb(35, Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(230, Color.red(color), Color.green(color), Color.blue(color)),
                Shader.TileMode.CLAMP
            )
            canvas.drawLine(x1, y1, x2, y2, rayPaint)
            tipPaint.color = Color.argb(240, 255, 248, 238)
            canvas.drawCircle(x2, y2, (if (i % 2 == 0) 4.2f else 2.8f) * scale, tipPaint)
        }
        drawBloom(canvas, cx, cy, radius * 0.42f, Color.argb(120, 255, 245, 210))
    }

    private fun drawMayurCrest(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        gold: Int,
        champagne: Int
    ) {
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = radius * 0.055f
            color = Color.argb(175, Color.red(gold), Color.green(gold), Color.blue(gold))
        }
        canvas.drawCircle(cx, cy, radius, ringPaint)

        val bars = floatArrayOf(0.32f, 0.56f, 0.80f, 0.56f, 0.32f)
        val barW = radius * 0.14f
        val gap = radius * 0.10f
        val totalW = bars.size * barW + (bars.size - 1) * gap
        val startX = cx - totalW / 2f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        bars.forEachIndexed { idx, frac ->
            val bh = radius * frac
            val left = startX + idx * (barW + gap)
            barPaint.color = if (idx == 2) gold else champagne
            canvas.drawRoundRect(
                RectF(left, cy - bh / 2f, left + barW, cy + bh / 2f),
                barW / 2f, barW / 2f, barPaint
            )
        }
    }

    private fun saveImageToMediaStore(file: File, displayName: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MAYUR")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input -> input.copyTo(out) }
            } ?: error("Output stream unavailable")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}
