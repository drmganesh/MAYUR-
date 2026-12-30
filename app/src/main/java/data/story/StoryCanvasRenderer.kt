package data.story

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.palette.graphics.Palette
import com.example.R
import domain.lyrics.LyricWord
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsFontBase
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsGradientDirection
import domain.lyrics.LyricsGradientMode
import domain.lyrics.LyricsRevealEffects
import domain.lyrics.LyricsSyncEngine
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.ParticleKind
import domain.lyrics.SyncedLyricLine
import domain.lyrics.WordAnimationTransform
import domain.lyrics.applyWordCapitalization
import data.lyrics.LyricsCustomFontManager
import domain.story.StoryBackgroundMode
import domain.story.StoryProject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * High-performance, deterministic native Android Canvas renderer for Lyrics Story Studio.
 *
 * Strictly reuses MAYUR's existing:
 * - [LyricsSyncEngine] for authentic word-by-word & focused-word synchronization
 * - [LyricsAnimationMath] for all 27 animation styles & particle overlays
 * - [LyricsFontPairId] (with bundled `R.font.outfit` & `R.font.plus_jakarta_sans` + system Unicode fallback)
 *
 * Zero per-frame bitmap allocations; background image is pre-composited once during [prepare].
 */
class StoryCanvasRenderer(
    private val context: Context,
    private val project: StoryProject,
    private val clippedLines: List<SyncedLyricLine>
) {
    private val width = project.outputWidth
    private val height = project.outputHeight
    private val visualConfig: LyricsVisualConfig = project.toLyricsVisualConfig()

    private val outfitTypeface: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.outfit) }.getOrNull() ?: Typeface.SANS_SERIF
    }
    private val plusJakartaTypeface: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }.getOrNull() ?: Typeface.SANS_SERIF
    }
    private val customImportedTypeface: Typeface? by lazy {
        project.typography.customFontId?.let { LyricsCustomFontManager.getInstance(context).getAndroidTypeface(it) }
    }

    private var cachedBgBitmap: Bitmap? = null
    private var albumGlowColor: Int = project.typography.activeWordColorArgb.toInt()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val emojiPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val metaTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val metaArtistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val wordPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val camera = Camera()
    private val matrix = Matrix()
    private val tempRect = RectF()

    private val scaleUnit = min(width, height).toFloat() / 1080f

    private fun resolveTypeface(base: LyricsFontBase, weightValue: Int, italic: Boolean): Typeface {
        val raw = customImportedTypeface ?: when (base) {
            LyricsFontBase.OUTFIT -> outfitTypeface
            LyricsFontBase.PLUS_JAKARTA -> plusJakartaTypeface
        }
        val styleFlags = when {
            weightValue >= 600 && italic -> Typeface.BOLD_ITALIC
            weightValue >= 600 -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            Typeface.create(raw, weightValue.coerceIn(300, 900), italic)
        } else {
            Typeface.create(raw, styleFlags)
        }
    }

    /**
     * Pre-renders the static background layer once onto an exact [width]x[height] bitmap
     * so every video frame draws in a single blit.
     */
    fun prepare(rawArtworkBitmap: Bitmap?) {
        release()
        if (project.background.mode == StoryBackgroundMode.TRANSPARENT) {
            cachedBgBitmap = null
            return
        }

        val sourceBitmap = when (project.background.mode) {
            StoryBackgroundMode.CUSTOM_IMAGE -> {
                loadBoundedBitmapFromUri(project.background.customImageUriString, width, height) ?: rawArtworkBitmap
            }
            StoryBackgroundMode.ALBUM_ART -> rawArtworkBitmap
            StoryBackgroundMode.TRANSPARENT -> null
        }

        if (sourceBitmap != null && !sourceBitmap.isRecycled) {
            runCatching {
                val p = Palette.from(sourceBitmap).maximumColorCount(12).generate()
                albumGlowColor = p.getVibrantColor(
                    p.getLightVibrantColor(
                        p.getDominantColor(project.typography.activeWordColorArgb.toInt())
                    )
                )
            }
        }

        val bg = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bg)
        c.drawColor(Color.rgb(10, 12, 20))

        val cfg = project.background.clamped()

        if (sourceBitmap != null && !sourceBitmap.isRecycled) {
            val processed = if (cfg.blurIntensity > 0.04f) {
                fastStackBlurCopy(sourceBitmap, cfg.blurIntensity)
            } else {
                sourceBitmap
            }

            // Compute cover crop + zoom + pan
            val srcW = processed.width.toFloat().coerceAtLeast(1f)
            val srcH = processed.height.toFloat().coerceAtLeast(1f)
            val coverScale = max(width / srcW, height / srcH) * cfg.zoom
            val drawW = srcW * coverScale
            val drawH = srcH * coverScale
            val left = (width - drawW) / 2f + cfg.panX * width * 0.45f
            val top = (height - drawH) / 2f + cfg.panY * height * 0.45f

            val cm = ColorMatrix().apply {
                setSaturation(cfg.saturation)
                val b = cfg.brightness * 255f
                if (abs(b) > 0.5f) {
                    val bMatrix = ColorMatrix(
                        floatArrayOf(
                            1f, 0f, 0f, 0f, b,
                            0f, 1f, 0f, 0f, b,
                            0f, 0f, 1f, 0f, b,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    postConcat(bMatrix)
                }
            }
            bgPaint.colorFilter = ColorMatrixColorFilter(cm)
            bgPaint.alpha = (cfg.imageOpacity * 255f).roundToInt().coerceIn(0, 255)
            tempRect.set(left, top, left + drawW, top + drawH)
            c.drawBitmap(processed, null, tempRect, bgPaint)
            bgPaint.colorFilter = null
            bgPaint.alpha = 255

            if (processed !== sourceBitmap) {
                processed.recycle()
            }
        } else {
            // Elegant dark ambient backdrop when artwork is absent
            overlayPaint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(Color.rgb(16, 20, 34), Color.rgb(10, 12, 20), Color.rgb(24, 18, 38)),
                null,
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
            overlayPaint.shader = null
        }

        // Subtle album-art color glow
        if (cfg.albumArtGlowIntensity > 0.01f) {
            val glowAlpha = (cfg.albumArtGlowIntensity * 115f).roundToInt().coerceIn(0, 140)
            val glowColor = Color.argb(
                glowAlpha,
                Color.red(albumGlowColor),
                Color.green(albumGlowColor),
                Color.blue(albumGlowColor)
            )
            overlayPaint.shader = RadialGradient(
                width * 0.5f,
                height * 0.42f,
                max(width, height) * 0.58f,
                intArrayOf(glowColor, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
            overlayPaint.shader = null
        }

        // Dark readability scrim
        if (cfg.darkOverlayOpacity > 0.01f) {
            overlayPaint.color = Color.argb((cfg.darkOverlayOpacity * 255f).roundToInt().coerceIn(0, 235), 8, 10, 16)
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
        }

        // Vertical gradient overlay
        if (cfg.gradientOverlayOpacity > 0.01f) {
            val baseC = cfg.gradientOverlayColorArgb.toInt()
            val edgeAlpha = (cfg.gradientOverlayOpacity * 230f).roundToInt().coerceIn(0, 240)
            val midAlpha = (edgeAlpha * 0.25f).roundToInt()
            val edge = Color.argb(edgeAlpha, Color.red(baseC), Color.green(baseC), Color.blue(baseC))
            val mid = Color.argb(midAlpha, Color.red(baseC), Color.green(baseC), Color.blue(baseC))
            overlayPaint.shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(edge, mid, edge),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
            overlayPaint.shader = null
        }

        cachedBgBitmap = bg
    }

    /**
     * Renders a single deterministic frame at [clipTimeMs] (relative to the trimmed clip start `0L`).
     */
    fun renderFrame(canvas: Canvas, clipTimeMs: Long) {
        if (project.background.mode == StoryBackgroundMode.TRANSPARENT) {
            canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        } else {
            val bg = cachedBgBitmap
            if (bg != null && !bg.isRecycled) {
                canvas.drawBitmap(bg, 0f, 0f, null)
            } else {
                canvas.drawColor(Color.rgb(10, 12, 20))
            }
        }

        val typo = project.typography.clamped()
        val marginPx = width * typo.marginFraction
        val usableWidth = (width - marginPx * 2f) * typo.lyricWidthFraction
        val centerX = width * 0.5f + typo.posXFraction * width * 0.5f
        val centerY = height * 0.5f + typo.posYFraction * height * 0.42f

        if (project.focusedWordMode && clippedLines.any { it.hasWordTiming }) {
            renderFocusedWord(canvas, clipTimeMs, centerX, centerY, usableWidth)
        } else {
            renderLineContext(canvas, clipTimeMs, centerX, centerY, usableWidth)
        }

        if (typo.showTrackMetadata) {
            drawTrackMetadata(canvas, marginPx)
        }
    }

    private fun renderFocusedWord(
        canvas: Canvas,
        clipTimeMs: Long,
        centerX: Float,
        centerY: Float,
        usableWidth: Float
    ) {
        val focused = LyricsSyncEngine.findFocusedWordState(
            trackKey = "story:${project.songId}",
            lines = clippedLines,
            playbackPositionMs = clipTimeMs
        ) ?: return

        val transform = LyricsAnimationMath.computeWordTransform(
            style = project.animationStyle,
            wordIndex = focused.wordIndexInLine,
            wordCount = focused.wordCountInLine.coerceAtLeast(1),
            activeWordIndex = focused.wordIndexInLine,
            wordProgress = focused.progress,
            config = visualConfig,
            reduceMotion = false
        )
        val particles = LyricsAnimationMath.computeEffectParticles(
            style = project.animationStyle,
            activeWordIndex = focused.wordIndexInLine,
            wordCount = focused.wordCountInLine.coerceAtLeast(1),
            wordProgress = focused.progress,
            config = visualConfig,
            lineText = focused.lineText,
            reduceMotion = false
        )

        val pair = project.typography.fontPair
        val fontSizePx = (108f * scaleUnit * project.typography.fontSizeScale).coerceIn(38f, 180f)
        wordPaint.textSize = fontSizePx
        wordPaint.typeface = resolveTypeface(pair.activeBase, project.typography.fontWeight.weightValue, pair.italicActiveDefault)
        wordPaint.letterSpacing = (project.typography.letterSpacingSp + pair.activeLetterSpacingSp) * 0.03f

        val capitalizedFocusedText = applyWordCapitalization(focused.text, project.typography.wordCapitalization)
        val focusedText = if (LyricsRevealEffects.isTypingStyle(project.animationStyle)) {
            LyricsRevealEffects.computeRevealedText(
                text = capitalizedFocusedText,
                style = project.animationStyle,
                progress = focused.progress,
                speed = project.animationSpeed,
                reduceMotion = false
            )
        } else capitalizedFocusedText
        val textWidth = wordPaint.measureText(focusedText).coerceAtLeast(1f)
        val fitScale = if (textWidth > usableWidth) usableWidth / textWidth else 1f
        val drawSize = fontSizePx * fitScale
        wordPaint.textSize = drawSize

        val boxH = drawSize * 2.2f
        val boxLeft = centerX - usableWidth * 0.5f
        val boxTop = centerY - boxH * 0.5f
        if (particles.isNotEmpty()) {
            drawParticles(canvas, particles, boxLeft, boxTop, usableWidth, boxH)
        }

        val w = wordPaint.measureText(focusedText)
        val drawX = when (project.typography.textAlignment) {
            LyricsTextAlignMode.START -> boxLeft
            LyricsTextAlignMode.CENTER -> centerX - w * 0.5f
            LyricsTextAlignMode.END -> boxLeft + usableWidth - w
        }
        val fm = wordPaint.fontMetrics
        val baselineY = centerY - (fm.ascent + fm.descent) * 0.5f

        drawStyledWord(
            canvas = canvas,
            text = focusedText,
            x = drawX,
            y = baselineY,
            width = w,
            isActive = true,
            isDone = false,
            wordProgress = focused.progress,
            transform = transform
        )
    }

    private fun renderLineContext(
        canvas: Canvas,
        clipTimeMs: Long,
        centerX: Float,
        centerY: Float,
        usableWidth: Float
    ) {
        if (clippedLines.isEmpty()) return
        val activeState = LyricsSyncEngine.findActiveLineIndices(clippedLines, clipTimeMs)
        val activeIdx = activeState.primaryLineIndex
        val pair = project.typography.fontPair
        val typo = project.typography.clamped()
        val baseSizePx = (60f * scaleUnit * typo.fontSizeScale).coerceIn(24f, 110f)
        val lineGapPx = baseSizePx * typo.lineSpacingMultiplier

        // Draw previous, active, and next lines smoothly anchored around centerY
        val indicesToDraw = if (activeIdx >= 0) {
            listOf(activeIdx - 1, activeIdx, activeIdx + 1).filter { it in clippedLines.indices }
        } else {
            listOf(0).filter { it in clippedLines.indices }
        }

        for (idx in indicesToDraw) {
            val line = clippedLines[idx]
            val delta = if (activeIdx >= 0) idx - activeIdx else 1
            val isCurrent = idx == activeIdx
            val isPast = activeIdx >= 0 && idx < activeIdx
            val yOffset = delta * (lineGapPx * 1.65f)
            val lineCenterY = centerY + yOffset

            val lineSizePx = if (isCurrent) baseSizePx * 1.12f else baseSizePx * 0.80f
            val wordHighlight = if (isCurrent && line.hasWordTiming) {
                LyricsSyncEngine.findWordHighlightState(line, clipTimeMs)
            } else null

            val tokens = if (line.hasWordTiming) {
                var capNext = true
                line.words.map { w ->
                    val transformed = applyWordCapitalization(w.text, typo.wordCapitalization, capitalizeFirstLetter = capNext)
                    capNext = w.trailingWhitespace.isNotEmpty()
                    w.copy(text = transformed)
                }
            } else {
                applyWordCapitalization(line.text, typo.wordCapitalization)
                    .split(Regex("\\s+")).filter { it.isNotBlank() }.map { t ->
                        LyricWord(startTimeMs = line.startTimeMs, endTimeMs = line.endTimeMs, text = t, lineIndex = idx, trailingWhitespace = " ")
                    }
            }

            wordPaint.textSize = lineSizePx
            wordPaint.typeface = if (isCurrent) {
                resolveTypeface(pair.activeBase, typo.fontWeight.weightValue, pair.italicActiveDefault)
            } else {
                resolveTypeface(pair.supportingBase, pair.inactiveWeightValue, pair.italicSupportingDefault)
            }
            wordPaint.letterSpacing = typo.letterSpacingSp * 0.03f

            val wrappedRows = wrapTokens(tokens, usableWidth)
            val totalHeight = wrappedRows.size * lineSizePx * typo.lineSpacingMultiplier
            val startTop = lineCenterY - totalHeight * 0.5f

            if (isCurrent && wordHighlight != null && wordHighlight.activeWordIndex >= 0) {
                val particles = LyricsAnimationMath.computeEffectParticles(
                    style = project.animationStyle,
                    activeWordIndex = wordHighlight.activeWordIndex,
                    wordCount = tokens.size.coerceAtLeast(1),
                    wordProgress = wordHighlight.activeWordProgress,
                    config = visualConfig,
                    lineText = line.text,
                    reduceMotion = false
                )
                if (particles.isNotEmpty()) {
                    drawParticles(
                        canvas = canvas,
                        particles = particles,
                        left = centerX - usableWidth * 0.5f,
                        top = startTop - lineSizePx * 0.35f,
                        boxWidth = usableWidth,
                        boxHeight = totalHeight + lineSizePx * 0.7f
                    )
                }
            }

            val lineAlphaMult = if (isCurrent) 1.0f else if (isPast) 0.42f else 0.46f
            val fm = wordPaint.fontMetrics
            var globalTokenIdx = 0
            for ((rowIdx, row) in wrappedRows.withIndex()) {
                val rowWidth = row.sumOf { measureTokenWidth(it).toDouble() }.toFloat()
                var cursorX = when (typo.textAlignment) {
                    LyricsTextAlignMode.START -> centerX - usableWidth * 0.5f
                    LyricsTextAlignMode.CENTER -> centerX - rowWidth * 0.5f
                    LyricsTextAlignMode.END -> centerX + usableWidth * 0.5f - rowWidth
                }
                val baselineY = startTop + rowIdx * lineSizePx * typo.lineSpacingMultiplier - fm.ascent

                for (token in row) {
                    val isWordActive = isCurrent && wordHighlight != null && globalTokenIdx == wordHighlight.activeWordIndex
                    val isWordDone = isPast || (isCurrent && wordHighlight != null && globalTokenIdx < wordHighlight.activeWordIndex)
                    val wProgress = if (isWordActive) wordHighlight!!.activeWordProgress else if (isWordDone) 1f else 0f
                    val drawText = token.text.trimEnd()
                    val tokenAdvance = measureTokenWidth(token)
                    val wordWidth = wordPaint.measureText(drawText)

                    val transform = if (isCurrent && wordHighlight != null) {
                        LyricsAnimationMath.computeWordTransform(
                            style = project.animationStyle,
                            wordIndex = globalTokenIdx,
                            wordCount = tokens.size.coerceAtLeast(1),
                            activeWordIndex = wordHighlight.activeWordIndex,
                            wordProgress = wordHighlight.activeWordProgress,
                            config = visualConfig,
                            reduceMotion = false
                        )
                    } else WordAnimationTransform.IDENTITY

                    val projectedDrawText = if (isWordActive && LyricsRevealEffects.isTypingStyle(project.animationStyle)) {
                        LyricsRevealEffects.computeRevealedText(
                            text = drawText,
                            style = project.animationStyle,
                            progress = wProgress,
                            speed = project.animationSpeed,
                            reduceMotion = false
                        )
                    } else drawText

                    if (projectedDrawText.isNotEmpty()) {
                        drawStyledWord(
                            canvas = canvas,
                            text = projectedDrawText,
                            x = cursorX,
                            y = baselineY,
                            width = wordWidth,
                            isActive = isWordActive || (isCurrent && !line.hasWordTiming),
                            isDone = isWordDone,
                            wordProgress = wProgress,
                            transform = transform.copy(alphaMultiplier = transform.alphaMultiplier * lineAlphaMult)
                        )
                    }
                    cursorX += tokenAdvance
                    globalTokenIdx++
                }
            }
        }
    }

    private fun drawStyledWord(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Float,
        isActive: Boolean,
        isDone: Boolean,
        wordProgress: Float,
        transform: WordAnimationTransform
    ) {
        val typo = project.typography
        val baseAlpha = (typo.textOpacity * transform.alphaMultiplier * 255f).roundToInt().coerceIn(0, 255)
        val pivotX = x + width * 0.5f
        val pivotY = y - wordPaint.textSize * 0.35f

        canvas.save()
        canvas.translate(pivotX + transform.translationX * scaleUnit * 2.2f, pivotY + transform.translationY * scaleUnit * 2.2f)
        if (abs(transform.rotationX) > 0.2f || abs(transform.rotationY) > 0.2f) {
            camera.save()
            camera.setLocation(0f, 0f, -transform.cameraDistanceFactor)
            camera.rotateX(transform.rotationX)
            camera.rotateY(transform.rotationY)
            camera.getMatrix(matrix)
            camera.restore()
            canvas.concat(matrix)
        }
        if (abs(transform.rotationZ) > 0.2f) canvas.rotate(transform.rotationZ)
        canvas.scale(transform.scaleX, transform.scaleY)
        canvas.translate(-pivotX, -pivotY)

        if (isActive && typo.glowEnabled && typo.glowIntensity > 0.05f) {
            val gColor = typo.glowColorArgb.toInt()
            wordPaint.setShadowLayer(
                (22f * typo.glowIntensity * scaleUnit).coerceIn(2f, 38f),
                0f,
                0f,
                Color.argb((typo.glowIntensity * 190f).roundToInt(), Color.red(gColor), Color.green(gColor), Color.blue(gColor))
            )
        } else if (typo.shadowEnabled) {
            wordPaint.setShadowLayer(
                (typo.shadowBlurPx * scaleUnit).coerceIn(1f, 30f),
                0f,
                3f * scaleUnit,
                typo.shadowColorArgb.toInt()
            )
        } else {
            wordPaint.clearShadowLayer()
        }

        if (isActive && typo.gradientMode != LyricsGradientMode.SOLID) {
            val startC = typo.gradientStartArgb.toInt()
            val midC = typo.gradientMiddleArgb.toInt()
            val endC = typo.gradientEndArgb.toInt()
            val gradColors = if (typo.gradientMode == LyricsGradientMode.MULTI_COLOR) {
                intArrayOf(startC, midC, endC)
            } else {
                intArrayOf(startC, endC)
            }
            wordPaint.shader = when (typo.gradientMode) {
                LyricsGradientMode.RADIAL -> RadialGradient(
                    x + width * 0.5f, y - wordPaint.textSize * 0.35f, max(width, wordPaint.textSize),
                    gradColors, null, Shader.TileMode.CLAMP
                )
                else -> {
                    val (x1, y1, x2, y2) = when (typo.gradientDirection) {
                        LyricsGradientDirection.HORIZONTAL -> floatArrayOf(x, y, x + width, y)
                        LyricsGradientDirection.VERTICAL -> floatArrayOf(x, y - wordPaint.textSize, x, y)
                        LyricsGradientDirection.DIAGONAL_DOWN -> floatArrayOf(x, y - wordPaint.textSize, x + width, y)
                        LyricsGradientDirection.DIAGONAL_UP -> floatArrayOf(x, y, x + width, y - wordPaint.textSize)
                    }
                    LinearGradient(x1, y1, x2, y2, gradColors, null, Shader.TileMode.CLAMP)
                }
            }
        } else if (isActive && wordProgress > 0.02f && wordProgress < 0.99f) {
            val actC = typo.activeWordColorArgb.toInt()
            val upC = typo.upcomingWordColorArgb.toInt()
            wordPaint.shader = LinearGradient(
                x, y, x + width.coerceAtLeast(1f), y,
                intArrayOf(actC, actC, upC, upC),
                floatArrayOf(0f, wordProgress, (wordProgress + 0.08f).coerceAtMost(1f), 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            wordPaint.shader = null
            wordPaint.color = when {
                isActive -> typo.activeWordColorArgb.toInt()
                isDone -> typo.completedWordColorArgb.toInt()
                else -> typo.upcomingWordColorArgb.toInt()
            }
        }

        wordPaint.alpha = baseAlpha
        canvas.drawText(text, x, y, wordPaint)
        wordPaint.shader = null
        wordPaint.clearShadowLayer()
        canvas.restore()
    }

    private fun drawParticles(
        canvas: Canvas,
        particles: List<domain.lyrics.LyricsParticleMarker>,
        left: Float,
        top: Float,
        boxWidth: Float,
        boxHeight: Float
    ) {
        val accent = project.typography.activeWordColorArgb.toInt()
        val secondary = project.typography.gradientEndArgb.toInt()
        for ((idx, p) in particles.withIndex()) {
            val px = left + p.nx * boxWidth
            val py = top + p.ny * boxHeight
            val color = if (idx % 2 == 0) accent else secondary
            val alpha = (p.alpha * 255f).roundToInt().coerceIn(0, 255)
            when (p.kind) {
                ParticleKind.DOT -> {
                    particlePaint.style = Paint.Style.FILL
                    particlePaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
                    canvas.drawCircle(px, py, (p.radiusFraction * min(boxWidth, boxHeight) * 0.5f).coerceIn(2f, 20f), particlePaint)
                }
                ParticleKind.RING_LINE -> {
                    particlePaint.style = Paint.Style.STROKE
                    particlePaint.strokeWidth = (2.5f * scaleUnit).coerceAtLeast(1.5f)
                    particlePaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
                    canvas.drawLine(px, py, left + p.targetNx * boxWidth, top + p.targetNy * boxHeight, particlePaint)
                }
                ParticleKind.SHARD -> {
                    particlePaint.style = Paint.Style.FILL
                    particlePaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
                    val r = (p.radiusFraction * min(boxWidth, boxHeight) * 0.5f).coerceIn(3f, 22f)
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(45f)
                    canvas.drawRect(-r, -r * 0.35f, r, r * 0.35f, particlePaint)
                    canvas.restore()
                }
                ParticleKind.EMOJI -> {
                    if (p.emoji.isNotBlank()) {
                        emojiPaint.textSize = (36f * scaleUnit).coerceIn(16f, 64f)
                        emojiPaint.alpha = alpha
                        canvas.drawText(p.emoji, px, py, emojiPaint)
                    }
                }
            }
        }
    }

    private fun drawTrackMetadata(canvas: Canvas, marginPx: Float) {
        val bottomY = height - (marginPx * 0.95f)
        metaTitlePaint.typeface = resolveTypeface(LyricsFontBase.OUTFIT, 700, false)
        metaTitlePaint.textSize = (28f * scaleUnit).coerceIn(14f, 40f)
        metaTitlePaint.color = Color.argb(225, 255, 255, 255)
        metaTitlePaint.setShadowLayer(6f * scaleUnit, 0f, 2f * scaleUnit, Color.argb(150, 0, 0, 0))

        metaArtistPaint.typeface = resolveTypeface(LyricsFontBase.PLUS_JAKARTA, 500, false)
        metaArtistPaint.textSize = (20f * scaleUnit).coerceIn(11f, 30f)
        metaArtistPaint.color = Color.argb(175, 255, 255, 255)

        val labelX = marginPx
        canvas.drawText(project.songTitle.take(42), labelX, bottomY - metaArtistPaint.textSize * 1.4f, metaTitlePaint)
        canvas.drawText("${project.songArtist.take(36)} • MAYUR", labelX, bottomY, metaArtistPaint)
    }

    private fun measureTokenWidth(token: LyricWord): Float {
        val raw = if (token.trailingWhitespace.isNotEmpty()) token.text + token.trailingWhitespace else token.text
        val extraSpace = if (raw.lastOrNull()?.isWhitespace() == false) " " else ""
        return wordPaint.measureText(raw + extraSpace)
    }

    private fun wrapTokens(tokens: List<LyricWord>, maxWidth: Float): List<List<LyricWord>> {
        val rows = mutableListOf<List<LyricWord>>()
        var current = mutableListOf<LyricWord>()
        var currentWidth = 0f
        for (token in tokens) {
            val w = measureTokenWidth(token)
            if (current.isNotEmpty() && currentWidth + w > maxWidth) {
                rows.add(current)
                current = mutableListOf()
                currentWidth = 0f
            }
            current.add(token)
            currentWidth += w
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }

    private fun loadBoundedBitmapFromUri(uriStr: String?, reqW: Int, reqH: Int): Bitmap? {
        if (uriStr.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(uriStr)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    /**
     * Fast, low-memory blur compatible with API 26+ using downscale + box-average passes + bilinear upscale.
     */
    private fun fastStackBlurCopy(source: Bitmap, intensity: Float): Bitmap {
        val scale = (0.28f - intensity * 0.21f).coerceIn(0.06f, 0.28f)
        val sw = (source.width * scale).roundToInt().coerceIn(24, 320)
        val sh = (source.height * scale).roundToInt().coerceIn(24, 320)
        val small = Bitmap.createScaledBitmap(source, sw, sh, true)
        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        val radius = (2 + (intensity * 10f).roundToInt()).coerceIn(2, 12)
        val temp = IntArray(pixels.size)

        // Two separable box blur passes approximate a smooth Gaussian without native allocations
        repeat(2) {
            for (y in 0 until sh) {
                val rowOff = y * sw
                for (x in 0 until sw) {
                    var r = 0; var g = 0; var b = 0; var count = 0
                    val x0 = max(0, x - radius)
                    val x1 = min(sw - 1, x + radius)
                    for (ix in x0..x1) {
                        val c = pixels[rowOff + ix]
                        r += (c ushr 16) and 0xFF
                        g += (c ushr 8) and 0xFF
                        b += c and 0xFF
                        count++
                    }
                    temp[rowOff + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
                }
            }
            for (x in 0 until sw) {
                for (y in 0 until sh) {
                    var r = 0; var g = 0; var b = 0; var count = 0
                    val y0 = max(0, y - radius)
                    val y1 = min(sh - 1, y + radius)
                    for (iy in y0..y1) {
                        val c = temp[iy * sw + x]
                        r += (c ushr 16) and 0xFF
                        g += (c ushr 8) and 0xFF
                        b += c and 0xFF
                        count++
                    }
                    pixels[y * sw + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
                }
            }
        }
        small.setPixels(pixels, 0, sw, 0, 0, sw, sh)
        return small
    }

    fun release() {
        cachedBgBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        cachedBgBitmap = null
    }
}
