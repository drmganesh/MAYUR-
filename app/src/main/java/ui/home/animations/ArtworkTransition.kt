package ui.home.animations

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Song
import com.example.ui.theme.OutfitFontFamily
import com.example.util.AlbumArtHelper
import ui.motion.SonoraMotionSpecs

/**
 * Renders cached/async local album artwork with:
 * - Smooth crossfade + subtle scale transition when [song] changes
 * - Draw-phase-only Slow Zoom and decorative rotation (zero per-frame recompositions)
 * - Remembered ImageBitmap & synchronous LruCache seeding (zero frame allocations or flicker)
 */
@Composable
fun ArtworkTransition(
    song: Song?,
    contentDescription: String,
    motionEnabled: Boolean,
    level: HomeAnimationLevel,
    fallbackTint: Color,
    iconTint: Color,
    modifier: Modifier = Modifier,
    fallbackLabel: String? = null,
    fallbackIconSize: Dp = 40.dp,
    enableSlowZoom: Boolean = true,
    zoomRange: Float = 0.045f,
    zoomDurationMs: Int = 7800,
    decorativeRotationActive: Boolean = false,
    artworkRole: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD,
    enableSongCrossfade: Boolean = true
) {
    val sharedClock = LocalHomeAmbientClock.current
    val slowZoomActive = motionEnabled && enableSlowZoom && level.amplitudeScale > 0f
    val zoomDelta = if (slowZoomActive) (zoomRange * level.amplitudeScale).coerceIn(0f, 0.075f) else 0f
    val rotationActive = motionEnabled && decorativeRotationActive

    // Use the single shared Home VSync clock when available (0 per-card InfiniteTransitions);
    // fall back to local rememberInfiniteTransition only in standalone previews/tests.
    val zoomState: State<Float>? = if (slowZoomActive && sharedClock == null) {
        val transition = rememberInfiniteTransition(label = "slow_zoom_${song?.id ?: 0L}")
        transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.0f + zoomDelta,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = zoomDurationMs, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "slow_zoom_scale"
        )
    } else {
        null
    }

    val rotationState: State<Float>? = if (rotationActive && sharedClock == null) {
        val rotTransition = rememberInfiniteTransition(label = "decor_rot")
        rotTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "decor_rot_deg"
        )
    } else {
        null
    }

    if (!enableSongCrossfade) {
        ArtworkTransitionContent(
            targetSong = song,
            contentDescription = contentDescription,
            fallbackTint = fallbackTint,
            iconTint = iconTint,
            fallbackLabel = fallbackLabel,
            fallbackIconSize = fallbackIconSize,
            artworkRole = artworkRole,
            sharedClock = sharedClock,
            zoomDelta = zoomDelta,
            zoomDurationMs = zoomDurationMs,
            rotationActive = rotationActive,
            zoomState = zoomState,
            rotationState = rotationState,
            modifier = modifier
        )
        return
    }

    AnimatedContent(
        targetState = song,
        transitionSpec = {
            if (!motionEnabled) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                (fadeIn(tween(SonoraMotionSpecs.CARD_CONTENT_MS, easing = SonoraMotionSpecs.EmphasizedDecelerate)) +
                    scaleIn(initialScale = 0.96f, animationSpec = tween(SonoraMotionSpecs.CARD_CONTENT_MS, easing = SonoraMotionSpecs.EmphasizedDecelerate))) togetherWith
                    (fadeOut(tween(SonoraMotionSpecs.SMALL_UI_MS, easing = SonoraMotionSpecs.EmphasizedAccelerate)) +
                        scaleOut(targetScale = 1.02f, animationSpec = tween(SonoraMotionSpecs.SMALL_UI_MS, easing = SonoraMotionSpecs.EmphasizedAccelerate)))
            }
        },
        contentKey = { target -> "${target?.id ?: -1L}_${target?.albumId ?: -1L}_${target?.artworkUrl.orEmpty()}" },
        label = "album_art_crossfade",
        modifier = modifier
    ) { targetSong ->
        ArtworkTransitionContent(
            targetSong = targetSong,
            contentDescription = contentDescription,
            fallbackTint = fallbackTint,
            iconTint = iconTint,
            fallbackLabel = fallbackLabel,
            fallbackIconSize = fallbackIconSize,
            artworkRole = artworkRole,
            sharedClock = sharedClock,
            zoomDelta = zoomDelta,
            zoomDurationMs = zoomDurationMs,
            rotationActive = rotationActive,
            zoomState = zoomState,
            rotationState = rotationState,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun ArtworkTransitionContent(
    targetSong: Song?,
    contentDescription: String,
    fallbackTint: Color,
    iconTint: Color,
    fallbackLabel: String?,
    fallbackIconSize: Dp,
    artworkRole: data.artwork.ArtworkDisplayRole,
    sharedClock: HomeAmbientMotionClock?,
    zoomDelta: Float,
    zoomDurationMs: Int,
    rotationActive: Boolean,
    zoomState: State<Float>?,
    rotationState: State<Float>?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cached = remember(targetSong?.id, targetSong?.albumId, targetSong?.artworkUrl, artworkRole) {
        AlbumArtHelper.getCachedBitmap(targetSong, artworkRole)
    }
    val bitmap by produceState<Bitmap?>(
        initialValue = cached,
        key1 = targetSong?.id,
        key2 = "${targetSong?.albumId ?: -1L}_${targetSong?.artworkUrl.orEmpty()}_${artworkRole.name}"
    ) {
        val current = AlbumArtHelper.getCachedBitmap(targetSong, artworkRole)
        if (current != null) {
            value = current
        } else {
            value = AlbumArtHelper.loadAlbumArt(context, targetSong, artworkRole)
        }
    }
    val imageBitmap = remember(bitmap, targetSong?.id, targetSong?.albumId, targetSong?.artworkUrl, artworkRole) {
        if (bitmap == null) null else AlbumArtHelper.getCachedImageBitmap(targetSong, artworkRole, bitmap)
    }
    val fallbackBrush = remember(fallbackTint) {
        Brush.linearGradient(
            colors = listOf(fallbackTint, fallbackTint.copy(alpha = 0.62f))
        )
    }
    val songPhaseMs = ((targetSong?.id ?: 0L).toInt() and 0x7FFF) % 2400

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(fallbackBrush)
            .graphicsLayer {
                val z = when {
                    sharedClock != null && zoomDelta > 0f -> sharedClock.computeSlowZoomScale(
                        zoomDelta = zoomDelta,
                        durationMillis = zoomDurationMs,
                        phaseOffsetMillis = songPhaseMs
                    )
                    zoomState != null -> zoomState.value
                    else -> 1f
                }
                scaleX = z
                scaleY = z
                rotationZ = when {
                    sharedClock != null && rotationActive -> sharedClock.computeRotationDegrees()
                    rotationState != null -> rotationState.value
                    else -> 0f
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val initial = (fallbackLabel ?: targetSong?.title ?: targetSong?.artist)
                ?.trim()
                ?.firstOrNull()
                ?.uppercaseChar()
                ?.toString()
            if (!fallbackLabel.isNullOrBlank() && initial != null) {
                Text(
                    text = initial,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = iconTint
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = contentDescription,
                    tint = iconTint.copy(alpha = 0.72f),
                    modifier = Modifier.size(fallbackIconSize)
                )
            }
        }
    }
}
