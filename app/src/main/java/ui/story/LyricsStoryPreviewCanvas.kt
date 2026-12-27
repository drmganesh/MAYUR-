package ui.story

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.Song
import com.example.ui.components.ArtworkAlbumView
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsSyncEngine
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.applyWordCapitalization
import ui.lyrics.rememberCustomLyricsFontFamily
import domain.lyrics.SyncedLyricLine
import domain.story.StoryAspectRatio
import domain.story.StoryBackgroundMode
import domain.story.StoryProject
import ui.lyrics.LyricsWordParticleOverlay
import ui.lyrics.buildWordBrush
import ui.lyrics.buildWordShadow
import ui.lyrics.resolve
import ui.lyrics.toComposeFontWeight

/**
 * Real-time WYSIWYG Story Studio composition preview matching [data.story.StoryCanvasRenderer].
 *
 * Reuses MAYUR's existing [LyricsSyncEngine], [LyricsAnimationMath], [LyricsFontPairId.resolve],
 * [buildWordBrush], [buildWordShadow], and [LyricsWordParticleOverlay] — zero duplicate engine.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsStoryPreviewCanvas(
    project: StoryProject,
    song: Song?,
    clippedLines: List<SyncedLyricLine>,
    clipTimeMs: Long,
    albumGlowColor: Color,
    onLyricsOffsetChange: (posXFraction: Float, posYFraction: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = project.background.clamped()
    val typo = project.typography.clamped()
    val visual = remember(project) { project.toLyricsVisualConfig() }
    val resolvedPair = remember(typo.fontPair) { typo.fontPair.resolve() }
    val customFontFamily = rememberCustomLyricsFontFamily(typo.customFontId)
    val activeFamily = customFontFamily ?: resolvedPair.activeFamily
    val completedFamily = customFontFamily ?: resolvedPair.completedFamily
    val upcomingFamily = customFontFamily ?: resolvedPair.upcomingFamily
    val supportingFamily = customFontFamily ?: resolvedPair.supportingFamily
    val density = LocalDensity.current

    val activeLineState = remember(clippedLines, clipTimeMs) {
        LyricsSyncEngine.findActiveLineIndices(clippedLines, clipTimeMs)
    }
    val focusedWord = remember(project.songId, clippedLines, clipTimeMs, project.focusedWordMode) {
        if (project.focusedWordMode && clippedLines.any { it.hasWordTiming }) {
            LyricsSyncEngine.findFocusedWordState(
                trackKey = "story:${project.songId}",
                lines = clippedLines,
                playbackPositionMs = clipTimeMs
            )
        } else null
    }

    val colorMatrixFilter = remember(bg.brightness, bg.saturation) {
        val m = ColorMatrix().apply { setToSaturation(bg.saturation) }
        val b = bg.brightness * 255f
        if (kotlin.math.abs(b) > 0.5f) {
            val bVals = floatArrayOf(
                1f, 0f, 0f, 0f, b,
                0f, 1f, 0f, 0f, b,
                0f, 0f, 1f, 0f, b,
                0f, 0f, 0f, 1f, 0f
            )
            m.timesAssign(ColorMatrix(bVals))
        }
        ColorFilter.colorMatrix(m)
    }

    val frameModifier = if (project.aspectRatio == StoryAspectRatio.VERTICAL_9_16) {
        Modifier
            .fillMaxHeight()
            .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
    } else {
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f, matchHeightConstraintsFirst = false)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("story_preview_container"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0A0C14),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            shadowElevation = 10.dp,
            modifier = frameModifier
                .clip(RoundedCornerShape(20.dp))
                .testTag("story_preview_frame")
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val frameW = maxWidth
                val frameH = maxHeight
                val frameWPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
                val frameHPx = constraints.maxHeight.coerceAtLeast(1).toFloat()
                val unitScale = minOf(frameW.value, frameH.value) / 360f

                // 1. Background layer
                when (bg.mode) {
                    StoryBackgroundMode.TRANSPARENT -> {
                        CheckerboardPreviewBackground(modifier = Modifier.fillMaxSize())
                    }
                    StoryBackgroundMode.CUSTOM_IMAGE -> {
                        val customUri = bg.customImageUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                        if (customUri != null) {
                            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && bg.blurIntensity > 0.04f) {
                                Modifier.blur((bg.blurIntensity * 22f).dp)
                            } else Modifier
                            AsyncImage(
                                model = customUri,
                                contentDescription = "Custom story background",
                                contentScale = ContentScale.Crop,
                                colorFilter = colorMatrixFilter,
                                alpha = bg.imageOpacity,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(blurMod)
                                    .graphicsLayer {
                                        scaleX = bg.zoom
                                        scaleY = bg.zoom
                                        translationX = bg.panX * frameWPx * 0.45f
                                        translationY = bg.panY * frameHPx * 0.45f
                                    }
                            )
                        } else {
                            DefaultGradientBackdrop(albumGlowColor)
                        }
                    }
                    StoryBackgroundMode.ALBUM_ART -> {
                        if (song != null) {
                            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && bg.blurIntensity > 0.04f) {
                                Modifier.blur((bg.blurIntensity * 22f).dp)
                            } else Modifier
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(blurMod)
                                    .graphicsLayer {
                                        scaleX = bg.zoom
                                        scaleY = bg.zoom
                                        translationX = bg.panX * frameWPx * 0.45f
                                        translationY = bg.panY * frameHPx * 0.45f
                                        alpha = bg.imageOpacity
                                    }
                            ) {
                                ArtworkAlbumView(
                                    song = song,
                                    modifier = Modifier.fillMaxSize(),
                                    cornerRadius = 0.dp,
                                    isPlaying = false
                                )
                            }
                        } else {
                            DefaultGradientBackdrop(albumGlowColor)
                        }
                    }
                }

                // Glow, dark scrim, and gradient overlays (hidden only in transparent preview)
                if (bg.mode != StoryBackgroundMode.TRANSPARENT) {
                    if (bg.albumArtGlowIntensity > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            albumGlowColor.copy(alpha = (bg.albumArtGlowIntensity * 0.45f).coerceIn(0f, 0.55f)),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                    }
                    if (bg.darkOverlayOpacity > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF080A10).copy(alpha = bg.darkOverlayOpacity))
                        )
                    }
                    if (bg.gradientOverlayOpacity > 0.01f) {
                        val gradColor = Color(bg.gradientOverlayColorArgb)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            gradColor.copy(alpha = bg.gradientOverlayOpacity * 0.9f),
                                            gradColor.copy(alpha = bg.gradientOverlayOpacity * 0.22f),
                                            gradColor.copy(alpha = bg.gradientOverlayOpacity * 0.9f)
                                        )
                                    )
                                )
                        )
                    }
                }

                // 2. Draggable synchronized lyrics overlay
                val alignH = when (typo.textAlignment) {
                    LyricsTextAlignMode.START -> Alignment.Start
                    LyricsTextAlignMode.CENTER -> Alignment.CenterHorizontally
                    LyricsTextAlignMode.END -> Alignment.End
                }
                val textAlign = when (typo.textAlignment) {
                    LyricsTextAlignMode.START -> TextAlign.Start
                    LyricsTextAlignMode.CENTER -> TextAlign.Center
                    LyricsTextAlignMode.END -> TextAlign.End
                }
                val activeBase = Color(typo.activeWordColorArgb).copy(alpha = typo.textOpacity)
                val completedBase = Color(typo.completedWordColorArgb).copy(alpha = typo.textOpacity)
                val upcomingBase = Color(typo.upcomingWordColorArgb).copy(alpha = typo.textOpacity)
                val activeShadow = remember(visual) { buildWordShadow(visual, isActive = true, effectiveGlowIntensity = typo.glowIntensity) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth(typo.lyricWidthFraction.coerceIn(0.55f, 0.96f))
                        .align(Alignment.Center)
                        .padding(horizontal = (frameW * typo.marginFraction).coerceAtLeast(8.dp))
                        .graphicsLayer {
                            translationX = frameWPx * typo.posXFraction * 0.5f
                            translationY = frameHPx * typo.posYFraction * 0.42f
                        }
                        .pointerInput(typo.posXFraction, typo.posYFraction) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val nextX = (typo.posXFraction + (dragAmount.x / (frameWPx * 0.5f))).coerceIn(-0.30f, 0.30f)
                                val nextY = (typo.posYFraction + (dragAmount.y / (frameHPx * 0.42f))).coerceIn(-0.30f, 0.30f)
                                onLyricsOffsetChange(nextX, nextY)
                            }
                        }
                        .testTag("story_preview_lyrics_layer"),
                    contentAlignment = Alignment.Center
                ) {
                    if (project.focusedWordMode && clippedLines.any { it.hasWordTiming }) {
                        val wordText = focusedWord?.text
                        if (wordText != null) {
                            val t = LyricsAnimationMath.computeWordTransform(
                                style = project.animationStyle,
                                wordIndex = focusedWord.wordIndexInLine,
                                wordCount = focusedWord.wordCountInLine.coerceAtLeast(1),
                                activeWordIndex = focusedWord.wordIndexInLine,
                                wordProgress = focusedWord.progress,
                                config = visual,
                                reduceMotion = false
                            )
                            val particles = LyricsAnimationMath.computeEffectParticles(
                                style = project.animationStyle,
                                activeWordIndex = focusedWord.wordIndexInLine,
                                wordCount = focusedWord.wordCountInLine.coerceAtLeast(1),
                                wordProgress = focusedWord.progress,
                                config = visual,
                                lineText = focusedWord.lineText,
                                reduceMotion = false
                            )
                            val fSize = (36f * unitScale * typo.fontSizeScale).coerceIn(18f, 54f)
                            Box(contentAlignment = Alignment.Center) {
                                if (particles.isNotEmpty()) {
                                    LyricsWordParticleOverlay(
                                        particles = particles,
                                        accentColor = activeBase,
                                        secondaryColor = Color(typo.gradientEndArgb),
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                                Text(
                                    text = applyWordCapitalization(wordText, typo.wordCapitalization),
                                    textAlign = textAlign,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = activeFamily,
                                        fontSize = fSize.sp,
                                        fontWeight = typo.fontWeight.toComposeFontWeight(),
                                        fontStyle = if (resolvedPair.italicActiveDefault) FontStyle.Italic else FontStyle.Normal,
                                        letterSpacing = (typo.letterSpacingSp + resolvedPair.activeLetterSpacingSp).sp,
                                        shadow = activeShadow,
                                        brush = buildWordBrush(visual, focusedWord.progress, activeBase, upcomingBase)
                                    ),
                                    modifier = Modifier
                                        .graphicsLayer {
                                            translationX = t.translationX * unitScale
                                            translationY = t.translationY * unitScale
                                            scaleX = t.scaleX
                                            scaleY = t.scaleY
                                            rotationX = t.rotationX
                                            rotationY = t.rotationY
                                            rotationZ = t.rotationZ
                                            alpha = t.alphaMultiplier
                                            cameraDistance = t.cameraDistanceFactor * density.density
                                            transformOrigin = TransformOrigin(0.5f, 0.55f)
                                        }
                                        .testTag("story_preview_focused_word")
                                )
                            }
                        } else {
                            Text(
                                text = "•••",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = Color.White.copy(alpha = 0.4f)
                            )
                        }
                    } else if (clippedLines.isEmpty()) {
                        Text(
                            text = "No synchronized lyrics\nin selected segment",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = (13f * unitScale).coerceIn(10f, 15f).sp,
                            textAlign = TextAlign.Center,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    } else {
                        val activeIdx = activeLineState.primaryLineIndex
                        val visibleIndices = if (activeIdx >= 0) {
                            listOf(activeIdx - 1, activeIdx, activeIdx + 1).filter { it in clippedLines.indices }
                        } else listOf(0)

                        Column(
                            horizontalAlignment = alignH,
                            verticalArrangement = Arrangement.spacedBy((10f * unitScale * typo.lineSpacingMultiplier).dp)
                        ) {
                            visibleIndices.forEach { idx ->
                                val line = clippedLines[idx]
                                val isCurrent = idx == activeIdx
                                val isPast = activeIdx >= 0 && idx < activeIdx
                                val baseSize = (18f * unitScale * typo.fontSizeScale).coerceIn(11f, 30f)
                                val sizeSp = if (isCurrent) baseSize * 1.15f else baseSize * 0.78f

                                if (isCurrent && line.hasWordTiming) {
                                    val wh = LyricsSyncEngine.findWordHighlightState(line, clipTimeMs)
                                    val particles = if (wh.activeWordIndex >= 0) {
                                        LyricsAnimationMath.computeEffectParticles(
                                            style = project.animationStyle,
                                            activeWordIndex = wh.activeWordIndex,
                                            wordCount = line.words.size.coerceAtLeast(1),
                                            wordProgress = wh.activeWordProgress,
                                            config = visual,
                                            lineText = line.text,
                                            reduceMotion = false
                                        )
                                    } else emptyList()

                                    Box(contentAlignment = Alignment.Center) {
                                        if (particles.isNotEmpty()) {
                                            LyricsWordParticleOverlay(
                                                particles = particles,
                                                accentColor = activeBase,
                                                secondaryColor = Color(typo.gradientEndArgb),
                                                modifier = Modifier.matchParentSize()
                                            )
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp, alignH),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            var prevEndedWithSpace = true
                                            line.words.forEachIndexed { wIdx, word ->
                                                val isActive = wIdx == wh.activeWordIndex
                                                val isDone = wh.activeWordIndex >= 0 && wIdx < wh.activeWordIndex
                                                val progress = if (isActive) wh.activeWordProgress else if (isDone) 1f else 0f
                                                val capStart = prevEndedWithSpace
                                                prevEndedWithSpace = word.trailingWhitespace.isNotEmpty()
                                                val t = LyricsAnimationMath.computeWordTransform(
                                                    style = project.animationStyle,
                                                    wordIndex = wIdx,
                                                    wordCount = line.words.size.coerceAtLeast(1),
                                                    activeWordIndex = wh.activeWordIndex,
                                                    wordProgress = wh.activeWordProgress,
                                                    config = visual,
                                                    reduceMotion = false
                                                )
                                                Text(
                                                    text = applyWordCapitalization(
                                                        text = word.text.trimEnd(),
                                                        mode = typo.wordCapitalization,
                                                        capitalizeFirstLetter = capStart
                                                    ),
                                                    style = if (isActive) {
                                                        TextStyle(
                                                            fontFamily = activeFamily,
                                                            fontSize = sizeSp.sp,
                                                            fontWeight = typo.fontWeight.toComposeFontWeight(),
                                                            fontStyle = if (resolvedPair.italicActiveDefault) FontStyle.Italic else FontStyle.Normal,
                                                            letterSpacing = typo.letterSpacingSp.sp,
                                                            shadow = activeShadow,
                                                            brush = buildWordBrush(visual, progress, activeBase, upcomingBase)
                                                        )
                                                    } else {
                                                        TextStyle(
                                                            fontFamily = if (isDone) completedFamily else upcomingFamily,
                                                            fontSize = sizeSp.sp,
                                                            fontWeight = if (isDone) FontWeight.Bold else FontWeight.Medium,
                                                            letterSpacing = typo.letterSpacingSp.sp,
                                                            color = if (isDone) completedBase else upcomingBase
                                                        )
                                                    },
                                                    modifier = Modifier.graphicsLayer {
                                                        translationX = t.translationX * unitScale * 0.65f
                                                        translationY = t.translationY * unitScale * 0.65f
                                                        scaleX = t.scaleX
                                                        scaleY = t.scaleY
                                                        rotationX = t.rotationX
                                                        rotationY = t.rotationY
                                                        rotationZ = t.rotationZ
                                                        alpha = t.alphaMultiplier
                                                        cameraDistance = t.cameraDistanceFactor * density.density
                                                    }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = applyWordCapitalization(line.text, typo.wordCapitalization),
                                        textAlign = textAlign,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            fontFamily = if (isCurrent) activeFamily else supportingFamily,
                                            fontSize = sizeSp.sp,
                                            fontWeight = if (isCurrent) typo.fontWeight.toComposeFontWeight() else FontWeight.Medium,
                                            fontStyle = if (!isCurrent && resolvedPair.italicSupportingDefault) FontStyle.Italic else FontStyle.Normal,
                                            color = when {
                                                isCurrent -> activeBase
                                                isPast -> completedBase.copy(alpha = 0.44f)
                                                else -> upcomingBase.copy(alpha = 0.48f)
                                            }
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Track metadata watermark
                if (typo.showTrackMetadata) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(
                                start = (frameW * typo.marginFraction).coerceAtLeast(10.dp),
                                bottom = (frameH * typo.marginFraction * 0.7f).coerceAtLeast(10.dp)
                            )
                    ) {
                        Text(
                            text = project.songTitle,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = (10.5f * unitScale).coerceIn(8.5f, 13f).sp,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = frameW * 0.7f)
                        )
                        Text(
                            text = "${project.songArtist} • MAYUR",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = (8.5f * unitScale).coerceIn(7f, 10.5f).sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 4. Safe-area guide (PREVIEW ONLY — never baked into exported video)
                if (typo.showSafeAreaGuide) {
                    val guideColor = Color.White.copy(alpha = 0.35f)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("story_safe_area_guide")
                    ) {
                        val mX = size.width * typo.marginFraction
                        val mY = size.height * if (project.aspectRatio == StoryAspectRatio.VERTICAL_9_16) 0.12f else 0.08f
                        drawRoundRect(
                            color = guideColor,
                            topLeft = Offset(mX, mY),
                            size = Size(size.width - mX * 2f, size.height - mY * 2f),
                            cornerRadius = CornerRadius(12f, 12f),
                            style = Stroke(
                                width = 2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DefaultGradientBackdrop(glowColor: Color) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF14192A), Color(0xFF0A0C14), glowColor.copy(alpha = 0.35f))
                )
            )
    )
}

@Composable
private fun CheckerboardPreviewBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cell = 20.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) Color(0xFF2B2F3A) else Color(0xFF1C1F27),
                    topLeft = Offset(c * cell, r * cell),
                    size = Size(cell, cell)
                )
            }
        }
    }
}
