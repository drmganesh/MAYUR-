package ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import domain.movies.MoviePosterBackdropState
import ui.theme.EditorialColors

/**
 * Cinematic, faded original movie poster backdrop spanning the highlighted top Home header area
 * (status bar, GreetingHeader, optional FestivalIndicator, and the Your Mix + Mayur Pet hero).
 *
 * Design & performance guarantees:
 * - Isolated Composable boundary: asynchronous poster loading NEVER recomposes the Home screen.
 * - Uses Coil memory + disk caching with a deterministic cache key so the same movie poster is
 *   never downloaded repeatedly.
 * - Preserves the original theatrical poster's aspect ratio via [ContentScale.Crop] with an
 *   upper-center focal crop (`BiasAlignment(0f, -0.52f)`), never stretching or distorting artwork.
 * - Renders ONLY when [backdropState] is active AND the original poster loads successfully. If
 *   inactive or if loading fails, renders completely transparent so MAYUR's normal Home background
 *   remains untouched (never substituting a random or generated image).
 * - Uses GPU-accelerated multi-stop gradient feathering (zero heavy real-time blur) so the poster
 *   blends seamlessly into the Home background without looking like a poster card.
 * - Completely non-interactive (zero pointer/touch consumption) and scrolls in the draw phase via
 *   [graphicsLayer] for smooth 60/120fps scrolling.
 */
@Composable
fun MoviePosterHeaderBackdrop(
    backdropState: MoviePosterBackdropState,
    colors: EditorialColors,
    headerHeightDp: Dp,
    reduceAnimations: Boolean = false,
    scrollOffsetPxProvider: () -> Int = { 0 },
    imageLoaderOverride: ImageLoader? = null,
    modifier: Modifier = Modifier
) {
    if (!backdropState.hasValidPoster) return

    val context = LocalContext.current
    val resolvedLoader = imageLoaderOverride ?: context.imageLoader
    val posterUrl = backdropState.posterUrl ?: return
    val cacheKey = backdropState.cacheKey

    val imageRequest = remember(context, posterUrl, cacheKey) {
        ImageRequest.Builder(context)
            .data(posterUrl)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .apply {
                if (!cacheKey.isNullOrBlank()) {
                    memoryCacheKey(cacheKey)
                    diskCacheKey(cacheKey)
                }
            }
            // Bounded decode resolution for sharp header artwork without heavy memory allocations
            .size(960, 1440)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }

    val painter = rememberAsyncImagePainter(
        model = imageRequest,
        imageLoader = resolvedLoader,
        contentScale = ContentScale.Crop
    )

    val isLoaded = painter.state is AsyncImagePainter.State.Success

    val fadeInAlpha by animateFloatAsState(
        targetValue = if (isLoaded) 1f else 0f,
        animationSpec = if (reduceAnimations) snap() else tween(durationMillis = 420),
        label = "movie_poster_backdrop_fade"
    )

    // Keep container height anchored to the highlighted top Home header plus a soft dissolve tail
    val safeHeight = headerHeightDp.coerceAtLeast(180.dp)
    val posterOpacity = if (colors.isDark) 0.28f else 0.19f
    val movieTint = remember(backdropState.palette?.scrimTintArgb, colors.background) {
        val scrimArgb = backdropState.palette?.scrimTintArgb
        if (scrimArgb != null) Color(scrimArgb) else colors.background
    }
    val blendBase = if (colors.gradientEnabled) colors.gradientMiddle else colors.background
    val topBase = if (colors.gradientEnabled) colors.gradientTop else colors.background

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(safeHeight)
            .clipToBounds()
            .graphicsLayer {
                // Draw-phase scroll response: smooth parallax & fade with zero Home recomposition
                val scrollPx = scrollOffsetPxProvider().coerceAtLeast(0).toFloat()
                val fadeDistance = (size.height * 0.85f).coerceAtLeast(1f)
                val scrollAlpha = (1f - (scrollPx / fadeDistance)).coerceIn(0f, 1f)
                alpha = fadeInAlpha * scrollAlpha
                translationY = -(scrollPx * 0.26f)
            }
            .then(
                if (isLoaded) {
                    Modifier.testTag("home_movie_poster_header_backdrop")
                } else {
                    Modifier.testTag("home_movie_poster_header_backdrop_loading")
                }
            )
    ) {
        // 1. Original theatrical movie poster — aspect-ratio preserved, upper-center framed, low opacity
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(horizontalBias = 0f, verticalBias = -0.52f),
            alpha = posterOpacity,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Faded cinematic atmospheric scrim & edge feathering (pure GPU gradients, no heavy blur)
        if (isLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val darkMode = colors.isDark
                        // Translucent movie-tinted darkness/theme veil for crisp UI legibility
                        val atmosphericVeilBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to topBase.copy(alpha = if (darkMode) 0.44f else 0.50f),
                                0.22f to movieTint.copy(alpha = if (darkMode) 0.24f else 0.16f),
                                0.56f to movieTint.copy(alpha = if (darkMode) 0.28f else 0.20f),
                                0.78f to blendBase.copy(alpha = 0.76f),
                                0.92f to blendBase.copy(alpha = 0.95f),
                                1.00f to blendBase
                            ),
                            startY = 0f,
                            endY = size.height
                        )
                        // Subtle left readability cushion behind Greeting + "Your Mix" title
                        val leftReadabilityBrush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to topBase.copy(alpha = if (darkMode) 0.36f else 0.40f),
                                0.46f to topBase.copy(alpha = if (darkMode) 0.14f else 0.16f),
                                1.00f to Color.Transparent
                            ),
                            startX = 0f,
                            endX = size.width
                        )
                        onDrawBehind {
                            drawRect(brush = atmosphericVeilBrush)
                            drawRect(brush = leftReadabilityBrush)
                        }
                    }
            )
        }
    }
}
