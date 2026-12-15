package ui.backdrop

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import domain.backdrop.ArtisticBackdropStyle
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropDeviceCapability
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropScreenId
import domain.backdrop.BackdropStyle
import domain.backdrop.DynamicBackdropRuntimeState
import domain.backdrop.ExtractedBackdropPalette
import domain.backdrop.MusicReactiveModulation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ui.motion.LocalEffectiveMotionState
import ui.theme.LocalEditorialColors
import ui.theme.LocalReduceAnimations
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Continuous shared animation clock for MAYUR's Dynamic Album Art Backdrop system.
 *
 * - Preserves unbroken animation phase across screen navigation, speed edits, and style crossfades.
 * - Adapts frame pacing cleanly to the active [domain.backdrop.BackdropRenderProfile] (30 / 48 / 60 FPS).
 * - Deduplicates ticks automatically if multiple backdrop surfaces are mounted briefly during transitions.
 * - Reading [phase] exclusively inside a Canvas draw lambda causes **ZERO** Compose recompositions.
 */
@Stable
class BackdropSharedClock(initialPhase: Float = 0.18f) {
    private val phaseState = mutableFloatStateOf(initialPhase.coerceIn(0f, 1f))
    private var lastEmittedNanos: Long = 0L

    val phase: Float
        get() = phaseState.floatValue

    fun advanceFrame(
        frameNanos: Long,
        speedMultiplier: Float,
        minIntervalNanos: Long
    ) {
        if (lastEmittedNanos == 0L) {
            lastEmittedNanos = frameNanos
            return
        }
        val deltaNanos = frameNanos - lastEmittedNanos
        if (deltaNanos < minIntervalNanos) return

        // Cap delta so resuming from pause/background never jumps the visual pattern
        val dtSec = (deltaNanos / 1_000_000_000.0).toFloat().coerceIn(0f, 0.08f)
        val cyclesPerSec = 0.072f * speedMultiplier.coerceIn(0.20f, 1.50f)
        val next = (phaseState.floatValue + dtSec * cyclesPerSec) % 1f
        phaseState.floatValue = if (next < 0f) next + 1f else next
        lastEmittedNanos = frameNanos
    }
}

/**
 * Shared CompositionLocal delivering the single-source-of-truth Dynamic Album Art Backdrop
 * runtime state (settings + active playing track palette + downsampled blurred artwork)
 * to every screen in MAYUR without prop drilling or redundant decoding.
 */
val LocalDynamicBackdropState = compositionLocalOf { DynamicBackdropRuntimeState() }

/**
 * Dedicated CompositionLocal delivering the live [MusicReactiveModulation] StateFlow.
 * Collected ONLY inside screens whose active backdrop has `enabled && musicSyncEnabled`
 * and written to a draw-phase state holder so audio updates cause ZERO recompositions.
 */
val LocalBackdropMusicReactiveState = compositionLocalOf<StateFlow<MusicReactiveModulation>> {
    MutableStateFlow(MusicReactiveModulation.IDLE)
}

/**
 * Shared animation clock CompositionLocal provided at the app root so navigating between
 * screens keeps procedural backdrop animation continuously flowing without resets.
 */
val LocalBackdropSharedClock = compositionLocalOf { BackdropSharedClock() }

/**
 * Shared CompositionLocal allowing any supported MAYUR screen to open the
 * Backdrop Adjustment Studio directly pre-targeted to that screen (or null for Global).
 */
val LocalBackdropStudioLauncher = compositionLocalOf<(BackdropScreenId?) -> Unit> { {} }

/**
 * Provides [state] to the entire Compose hierarchy once at the application root.
 */
@Composable
fun ProvideDynamicBackdropState(
    state: DynamicBackdropRuntimeState,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalDynamicBackdropState provides state, content = content)
}

/**
 * Tracks whether the host Lifecycle is currently resumed so ambient backdrop animations
 * automatically pause whenever MAYUR is backgrounded or not visible.
 */
@Composable
fun rememberIsAppForegrounded(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return isResumed
}

/**
 * Convenience container that renders the fallback theme brush, layers the screen's resolved
 * [DynamicBackdropLayer] cleanly behind content, and hosts the screen's foreground UI on top.
 */
@Composable
fun DynamicBackdropContainer(
    screenId: BackdropScreenId,
    modifier: Modifier = Modifier,
    fallbackBrush: Brush? = null,
    isDarkThemeOverride: Boolean? = null,
    screenVisible: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val editorialColors = LocalEditorialColors.current
    val baseBrush = fallbackBrush ?: editorialColors.backgroundBrush

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBrush)
    ) {
        DynamicBackdropLayer(
            screenId = screenId,
            isDarkThemeOverride = isDarkThemeOverride,
            screenVisible = screenVisible,
            modifier = Modifier.fillMaxSize()
        )
        content()
    }
}

/**
 * Renders the active Dynamic Album Art Backdrop behind a screen's content.
 *
 * - Resolves effective config via Per-Screen Override -> Parent Screen -> Global Default inheritance.
 * - Returns immediately without drawing or animating when disabled (preserving original backgrounds).
 * - Uses draw-phase state reads for both animation clock and music-reactive modulation so 60 FPS
 *   animation and 30 Hz FFT updates trigger ZERO Compose recompositions.
 * - Smoothly crossfades between all 16 artistic styles and interpolates palettes across track changes.
 * - Automatically adapts frame rate and procedural complexity on Android 8.0+ low-capability devices.
 */
@Composable
fun DynamicBackdropLayer(
    screenId: BackdropScreenId,
    modifier: Modifier = Modifier,
    overrideConfig: BackdropConfiguration? = null,
    overridePalette: ExtractedBackdropPalette? = null,
    overrideDisplayArtwork: ImageBitmap? = null,
    overrideBlurredArtwork: ImageBitmap? = null,
    overrideModulation: MusicReactiveModulation? = null,
    isDarkThemeOverride: Boolean? = null,
    screenVisible: Boolean = true,
    intensityMultiplier: Float = 1f
) {
    val runtimeState = LocalDynamicBackdropState.current
    val effectiveConfig = remember(runtimeState.settings, screenId, overrideConfig) {
        (overrideConfig ?: runtimeState.settings.resolveForScreen(screenId)).sanitized()
    }

    if (!effectiveConfig.enabled) return

    val context = LocalContext.current
    val editorialColors = LocalEditorialColors.current
    val isDarkTheme = isDarkThemeOverride ?: editorialColors.isDark
    val reduceAnimations = LocalReduceAnimations.current
    val motionState = LocalEffectiveMotionState.current
    val isForegrounded = rememberIsAppForegrounded()
    val sharedClock = LocalBackdropSharedClock.current
    val musicFlow = LocalBackdropMusicReactiveState.current

    val effectiveReduceMotion = reduceAnimations ||
        effectiveConfig.reduceMotionOverride ||
        !motionState.animationsEnabled ||
        motionState.isPowerSaveMode

    val isLowCapabilityDevice = remember(context) {
        BackdropDeviceCapability.isLowCapabilityDevice(context)
    }
    val renderProfile = remember(
        effectiveConfig.performancePreset,
        isLowCapabilityDevice,
        motionState.isPowerSaveMode,
        effectiveConfig.patternComplexity
    ) {
        BackdropDeviceCapability.resolveRenderProfile(
            preset = effectiveConfig.performancePreset,
            isLowCapabilityDevice = isLowCapabilityDevice,
            isPowerSaveMode = motionState.isPowerSaveMode,
            customComplexity = effectiveConfig.patternComplexity
        )
    }

    val targetPalette = remember(runtimeState, effectiveConfig, overridePalette) {
        overridePalette ?: runtimeState.resolvePaletteFor(effectiveConfig)
    }
    val displayArtwork = overrideDisplayArtwork ?: runtimeState.displayArtwork
    val blurredArtwork = overrideBlurredArtwork ?: runtimeState.blurredArtwork
    val hasArtworkImage = displayArtwork != null || blurredArtwork != null

    val shouldCollectMusicSync = overrideModulation == null &&
        effectiveConfig.musicSyncEnabled &&
        !effectiveReduceMotion &&
        screenVisible &&
        isForegrounded

    // Draw-phase music modulation holder: updated asynchronously without recomposing this Composable
    val modulationHolder = remember { mutableStateOf(MusicReactiveModulation.IDLE) }
    var autoSelectedStyle by remember { mutableStateOf<ArtisticBackdropStyle?>(null) }

    LaunchedEffect(
        musicFlow,
        overrideModulation,
        shouldCollectMusicSync,
        effectiveConfig,
        effectiveReduceMotion
    ) {
        if (overrideModulation != null) {
            val resolved = overrideModulation.resolveForConfig(effectiveConfig, effectiveReduceMotion)
            modulationHolder.value = resolved
            autoSelectedStyle = if (effectiveConfig.autoMusicStyleSelection && resolved.isPlaying) {
                resolved.characterProfile.suggestedStyle
            } else {
                null
            }
        } else if (!shouldCollectMusicSync) {
            modulationHolder.value = MusicReactiveModulation.IDLE
            autoSelectedStyle = null
        } else {
            musicFlow.collect { raw ->
                val resolved = raw.resolveForConfig(effectiveConfig, effectiveReduceMotion)
                modulationHolder.value = resolved
                if (effectiveConfig.autoMusicStyleSelection && resolved.isPlaying) {
                    val suggested = resolved.characterProfile.suggestedStyle
                    if (autoSelectedStyle != suggested) {
                        autoSelectedStyle = suggested
                    }
                } else if (autoSelectedStyle != null) {
                    autoSelectedStyle = null
                }
            }
        }
    }

    val resolvedArtisticStyle: ArtisticBackdropStyle = remember(
        effectiveConfig.combinationMode,
        effectiveConfig.artisticStyle,
        effectiveConfig.autoMusicStyleSelection,
        autoSelectedStyle
    ) {
        effectiveConfig.combinationMode.forcedArtisticStyle
            ?: if (effectiveConfig.autoMusicStyleSelection && autoSelectedStyle != null) {
                autoSelectedStyle!!
            } else {
                effectiveConfig.artisticStyle
            }
    }

    // Smooth draw-phase crossfade when switching between any of the 16 artistic styles
    var activeStyleForCrossfade by remember { mutableStateOf(resolvedArtisticStyle) }
    var previousStyleForCrossfade by remember { mutableStateOf<ArtisticBackdropStyle?>(null) }
    val styleCrossfadeAnim = remember { Animatable(1f) }

    LaunchedEffect(resolvedArtisticStyle, effectiveReduceMotion, effectiveConfig.transitionDurationMs) {
        if (resolvedArtisticStyle != activeStyleForCrossfade) {
            val outgoing = activeStyleForCrossfade
            activeStyleForCrossfade = resolvedArtisticStyle
            if (effectiveReduceMotion || effectiveConfig.transitionDurationMs <= 0) {
                previousStyleForCrossfade = null
                styleCrossfadeAnim.snapTo(1f)
            } else {
                previousStyleForCrossfade = outgoing
                styleCrossfadeAnim.snapTo(0f)
                styleCrossfadeAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = effectiveConfig.transitionDurationMs.coerceIn(220, 1100),
                        easing = FastOutSlowInEasing
                    )
                )
                previousStyleForCrossfade = null
            }
        }
    }

    val showArtisticLayer = effectiveConfig.showsArtisticLayer
    val showAlbumArtLayer = effectiveConfig.showsAlbumArtLayer && hasArtworkImage

    val colorTransitionMs = when {
        effectiveReduceMotion -> 0
        !effectiveConfig.slowColorTransitionsEnabled -> 0
        else -> (effectiveConfig.transitionDurationMs / effectiveConfig.slowColorTransitionSpeed.coerceIn(0.25f, 1.5f))
            .toInt()
            .coerceIn(0, 2600)
    }
    val colorSpec = remember(colorTransitionMs) {
        tween<Color>(durationMillis = colorTransitionMs, easing = FastOutSlowInEasing)
    }

    val dominant by animateColorAsState(targetPalette.dominant, colorSpec, label = "bd_dominant")
    val secondary by animateColorAsState(targetPalette.secondary, colorSpec, label = "bd_secondary")
    val complementary by animateColorAsState(targetPalette.complementary, colorSpec, label = "bd_complementary")
    val deepBase by animateColorAsState(targetPalette.deepBase, colorSpec, label = "bd_deep_base")
    val highlight by animateColorAsState(targetPalette.highlight, colorSpec, label = "bd_highlight")

    val animatedPalette = remember(dominant, secondary, complementary, deepBase, highlight, targetPalette.artworkKey) {
        targetPalette.copy(
            dominant = dominant,
            secondary = secondary,
            complementary = complementary,
            deepBase = deepBase,
            highlight = highlight
        )
    }

    val shouldAnimateAmbient = screenVisible &&
        isForegrounded &&
        !effectiveReduceMotion &&
        (effectiveConfig.musicSyncEnabled || (effectiveConfig.animationEnabled && (
            showArtisticLayer ||
                (if (showAlbumArtLayer) {
                    effectiveConfig.hasAnyAmbientMotionEnabled
                } else {
                    effectiveConfig.style != BackdropStyle.MINIMAL_SOLID
                })
            )))

    // Frame-paced draw-phase animation driver; pauses completely when hidden/backgrounded/reduced
    LaunchedEffect(
        shouldAnimateAmbient,
        effectiveConfig.animationSpeed,
        renderProfile.frameIntervalNanos,
        sharedClock
    ) {
        if (!shouldAnimateAmbient) return@LaunchedEffect
        while (true) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                sharedClock.advanceFrame(
                    frameNanos = frameNanos,
                    speedMultiplier = effectiveConfig.animationSpeed,
                    minIntervalNanos = renderProfile.frameIntervalNanos
                )
            }
        }
    }

    val scaledIntensity = (effectiveConfig.gradientIntensity * intensityMultiplier).coerceIn(0.08f, 1f)
    val scaledGlow = (effectiveConfig.ambientGlowIntensity * intensityMultiplier).coerceIn(0f, 1f)
    val layerOpacity = effectiveConfig.backgroundOpacity.coerceIn(0.10f, 1f)

    Box(
        modifier = modifier
            .alpha(layerOpacity)
            .testTag("dynamic_backdrop_${screenId.id}")
    ) {
        if (showAlbumArtLayer && showArtisticLayer) {
            // Combined Mode: Actual playing album art + Artistic procedural style layered cleanly
            AlbumArtBackdropPhaseHost(
                screenId = screenId,
                displayArtwork = displayArtwork,
                blurredArtwork = blurredArtwork,
                artworkKey = runtimeState.activeArtworkKey,
                config = effectiveConfig,
                dominant = dominant,
                secondary = secondary,
                complementary = complementary,
                highlight = highlight,
                deepBase = deepBase,
                isDarkTheme = isDarkTheme,
                sharedClock = sharedClock,
                shouldAnimateAmbient = shouldAnimateAmbient,
                animateCrossfade = !effectiveReduceMotion,
                modifier = Modifier.fillMaxSize()
            )
            ArtisticBackdropLayer(
                artisticStyle = resolvedArtisticStyle,
                palette = animatedPalette,
                config = effectiveConfig,
                phaseProvider = { if (shouldAnimateAmbient) sharedClock.phase else 0.18f },
                modulationProvider = { modulationHolder.value },
                isDarkTheme = isDarkTheme,
                overAlbumArt = true,
                renderProfile = renderProfile,
                previousStyle = previousStyleForCrossfade,
                styleTransitionProvider = { styleCrossfadeAnim.value },
                modifier = Modifier.fillMaxSize(),
                testTagName = "dynamic_backdrop_artistic_${screenId.id}_${resolvedArtisticStyle.id}"
            )
        } else if (showArtisticLayer) {
            // Artistic Colors Only (or combined mode fallback when album art is unavailable)
            ArtisticBackdropLayer(
                artisticStyle = resolvedArtisticStyle,
                palette = animatedPalette,
                config = effectiveConfig,
                phaseProvider = { if (shouldAnimateAmbient) sharedClock.phase else 0.18f },
                modulationProvider = { modulationHolder.value },
                isDarkTheme = isDarkTheme,
                overAlbumArt = false,
                renderProfile = renderProfile,
                previousStyle = previousStyleForCrossfade,
                styleTransitionProvider = { styleCrossfadeAnim.value },
                modifier = Modifier.fillMaxSize(),
                testTagName = "dynamic_backdrop_artistic_${screenId.id}_${resolvedArtisticStyle.id}"
            )
        } else if (showAlbumArtLayer) {
            AlbumArtBackdropPhaseHost(
                screenId = screenId,
                displayArtwork = displayArtwork,
                blurredArtwork = blurredArtwork,
                artworkKey = runtimeState.activeArtworkKey,
                config = effectiveConfig,
                dominant = dominant,
                secondary = secondary,
                complementary = complementary,
                highlight = highlight,
                deepBase = deepBase,
                isDarkTheme = isDarkTheme,
                sharedClock = sharedClock,
                shouldAnimateAmbient = shouldAnimateAmbient,
                animateCrossfade = !effectiveReduceMotion,
                modifier = Modifier.fillMaxSize()
            )
        } else if (effectiveConfig.style == BackdropStyle.BLURRED_ALBUM_ART) {
            // Legacy Blurred Cover color style (with graceful fallback to palette mesh)
            BlurredAlbumArtBackdropLayer(
                blurredArtwork = blurredArtwork,
                artworkKey = runtimeState.activeArtworkKey,
                dominant = dominant,
                secondary = secondary,
                complementary = complementary,
                deepBase = deepBase,
                blurIntensity = effectiveConfig.blurIntensity,
                gradientIntensity = scaledIntensity,
                ambientGlowIntensity = scaledGlow,
                isDarkTheme = isDarkTheme,
                phaseProvider = { if (shouldAnimateAmbient) sharedClock.phase else 0.18f },
                animateCrossfade = !reduceAnimations && motionState.animationsEnabled
            )
        } else {
            val wavePath = remember { Path() }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val animPhase = if (shouldAnimateAmbient) sharedClock.phase else 0.18f
                when (effectiveConfig.style) {
                    BackdropStyle.SOFT_GRADIENT -> drawSoftGradient(
                        dominant = dominant,
                        secondary = secondary,
                        complementary = complementary,
                        deepBase = deepBase,
                        direction = effectiveConfig.gradientDirection,
                        intensity = scaledIntensity,
                        glowIntensity = scaledGlow,
                        isDark = isDarkTheme,
                        phase = animPhase
                    )

                    BackdropStyle.MULTI_COLOR_GRADIENT -> drawMultiColorGradient(
                        dominant = dominant,
                        secondary = secondary,
                        complementary = complementary,
                        highlight = highlight,
                        deepBase = deepBase,
                        intensity = scaledIntensity,
                        glowIntensity = scaledGlow,
                        isDark = isDarkTheme,
                        phase = animPhase
                    )

                    BackdropStyle.RADIAL_GRADIENT -> drawRadialGradient(
                        dominant = dominant,
                        secondary = secondary,
                        complementary = complementary,
                        deepBase = deepBase,
                        direction = effectiveConfig.gradientDirection,
                        intensity = scaledIntensity,
                        glowIntensity = scaledGlow,
                        isDark = isDarkTheme,
                        phase = animPhase
                    )

                    BackdropStyle.LINEAR_GRADIENT -> drawLinearGradient(
                        dominant = dominant,
                        secondary = secondary,
                        complementary = complementary,
                        deepBase = deepBase,
                        direction = effectiveConfig.gradientDirection,
                        intensity = scaledIntensity,
                        isDark = isDarkTheme,
                        phase = animPhase
                    )

                    BackdropStyle.ABSTRACT_COLOR_WAVES -> drawAbstractColorWaves(
                        dominant = dominant,
                        secondary = secondary,
                        complementary = complementary,
                        highlight = highlight,
                        deepBase = deepBase,
                        intensity = scaledIntensity,
                        glowIntensity = scaledGlow,
                        isDark = isDarkTheme,
                        phase = animPhase,
                        wavePath = wavePath
                    )

                    BackdropStyle.AMBIENT_COLOR_GLOW -> drawAmbientColorGlow(
                        dominant = dominant,
                        secondary = secondary,
                        complementary = complementary,
                        highlight = highlight,
                        deepBase = deepBase,
                        intensity = scaledIntensity,
                        glowIntensity = scaledGlow,
                        isDark = isDarkTheme,
                        phase = animPhase
                    )

                    BackdropStyle.DARK_CINEMATIC_GRADIENT -> drawDarkCinematicGradient(
                        dominant = dominant,
                        secondary = secondary,
                        complementary = complementary,
                        deepBase = deepBase,
                        direction = effectiveConfig.gradientDirection,
                        intensity = scaledIntensity,
                        glowIntensity = scaledGlow,
                        isDark = isDarkTheme,
                        phase = animPhase
                    )

                    BackdropStyle.MINIMAL_SOLID -> drawMinimalSolid(
                        dominant = dominant,
                        secondary = secondary,
                        deepBase = deepBase,
                        intensity = scaledIntensity,
                        isDark = isDarkTheme
                    )

                    BackdropStyle.BLURRED_ALBUM_ART -> Unit
                }

                // Contrast protection scrim ensuring crisp text, icon, and card legibility
                drawContrastProtectionScrim(
                    isDark = isDarkTheme,
                    style = effectiveConfig.style,
                    intensity = scaledIntensity
                )
            }
        }
    }
}

/**
 * Isolates album-art ambient motion phase reads from [DynamicBackdropLayer] so combined
 * Album Art + Artistic modes never trigger parent recompositions when album-art ambient
 * drift is off, and keep recomposition strictly scoped when it is enabled.
 */
@Composable
private fun AlbumArtBackdropPhaseHost(
    screenId: BackdropScreenId,
    displayArtwork: ImageBitmap?,
    blurredArtwork: ImageBitmap?,
    artworkKey: String,
    config: BackdropConfiguration,
    dominant: Color,
    secondary: Color,
    complementary: Color,
    highlight: Color,
    deepBase: Color,
    isDarkTheme: Boolean,
    sharedClock: BackdropSharedClock,
    shouldAnimateAmbient: Boolean,
    animateCrossfade: Boolean,
    modifier: Modifier = Modifier
) {
    val phase = if (shouldAnimateAmbient && config.hasAnyAmbientMotionEnabled) {
        sharedClock.phase
    } else {
        0.18f
    }
    ActualAlbumArtBackdropLayer(
        screenId = screenId,
        displayArtwork = displayArtwork,
        blurredArtwork = blurredArtwork,
        artworkKey = artworkKey,
        config = config,
        dominant = dominant,
        secondary = secondary,
        complementary = complementary,
        highlight = highlight,
        deepBase = deepBase,
        isDarkTheme = isDarkTheme,
        phase = phase,
        shouldAnimateAmbient = shouldAnimateAmbient,
        animateCrossfade = animateCrossfade,
        modifier = modifier
    )
}

@Composable
private fun BlurredAlbumArtBackdropLayer(
    blurredArtwork: ImageBitmap?,
    artworkKey: String,
    dominant: Color,
    secondary: Color,
    complementary: Color,
    deepBase: Color,
    blurIntensity: Float,
    gradientIntensity: Float,
    ambientGlowIntensity: Float,
    isDarkTheme: Boolean,
    phaseProvider: () -> Float,
    animateCrossfade: Boolean
) {
    val extraBlurDp = remember(blurIntensity) {
        (6f + blurIntensity.coerceIn(0f, 1f) * 30f).dp
    }
    val baseFill = if (isDarkTheme) deepBase else adaptToLight(deepBase, 0.90f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(baseFill)
    ) {
        // Fallback atmospheric palette always beneath so missing/loading artwork never flashes
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawMultiColorGradient(
                dominant = dominant,
                secondary = secondary,
                complementary = complementary,
                highlight = dominant,
                deepBase = deepBase,
                intensity = gradientIntensity * 0.85f,
                glowIntensity = ambientGlowIntensity,
                isDark = isDarkTheme,
                phase = phaseProvider()
            )
        }

        if (blurredArtwork != null) {
            Crossfade(
                targetState = Pair(artworkKey, blurredArtwork),
                animationSpec = tween(durationMillis = if (animateCrossfade) 600 else 0),
                label = "blurred_art_backdrop_crossfade"
            ) { (_, bmp) ->
                val allowExtraBlur = LocalEffectiveMotionState.current.allowRealTimeBlur &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                val blurModifier = if (allowExtraBlur) {
                    Modifier.blur(extraBlurDp)
                } else {
                    // API 26-30 or Low-RAM/Battery-Saver/Thermal devices already receive a silky pre-blurred downsampled bitmap from AlbumArtPaletteExtractor
                    Modifier
                }
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = (0.38f + gradientIntensity * 0.48f).coerceIn(0.28f, 0.88f),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurModifier)
                )
            }
        }

        // Tonal harmony wash + contrast protection scrim
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topTint = if (isDarkTheme) dominant.copy(alpha = 0.22f * gradientIntensity)
            else adaptToLight(dominant, 0.72f).copy(alpha = 0.32f)
            val bottomScrim = if (isDarkTheme) Color(0xFF07080C).copy(alpha = 0.62f + (1f - gradientIntensity) * 0.20f)
            else Color(0xFFF6F7FB).copy(alpha = 0.66f + (1f - gradientIntensity) * 0.18f)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        topTint,
                        if (isDarkTheme) Color(0xFF090A0F).copy(alpha = 0.44f) else Color(0xFFF6F7FB).copy(alpha = 0.50f),
                        bottomScrim
                    )
                )
            )
        }
    }
}

private fun DrawScope.drawSoftGradient(
    dominant: Color,
    secondary: Color,
    complementary: Color,
    deepBase: Color,
    direction: BackdropGradientDirection,
    intensity: Float,
    glowIntensity: Float,
    isDark: Boolean,
    phase: Float
) {
    val angle = (phase * 2.0 * PI).toFloat()
    val base = themeBaseColor(deepBase, isDark)
    val c1 = themeAccentColor(dominant, isDark, alpha = (0.28f + intensity * 0.56f).coerceIn(0.18f, 0.88f))
    val c2 = themeAccentColor(secondary, isDark, alpha = (0.20f + intensity * 0.44f).coerceIn(0.14f, 0.72f))
    val c3 = themeAccentColor(complementary, isDark, alpha = (0.14f + intensity * 0.34f).coerceIn(0.10f, 0.60f))

    drawRect(color = base)
    val (start, end) = resolveLinearEndpoints(direction, size.width, size.height)
    drawRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to c1,
                0.48f to c2,
                0.82f to c3.copy(alpha = c3.alpha * 0.6f),
                1.0f to base
            ),
            start = start,
            end = end
        )
    )
    if (glowIntensity > 0.02f) {
        val cx = size.width * (0.5f + 0.14f * cos(angle))
        val cy = size.height * (0.24f + 0.08f * sin(angle))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    c1.copy(alpha = (0.26f * glowIntensity).coerceIn(0f, 0.45f)),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = max(size.width, size.height) * 0.68f
            )
        )
    }
}

private fun DrawScope.drawMultiColorGradient(
    dominant: Color,
    secondary: Color,
    complementary: Color,
    highlight: Color,
    deepBase: Color,
    intensity: Float,
    glowIntensity: Float,
    isDark: Boolean,
    phase: Float
) {
    val rad = (phase * 2.0 * PI).toFloat()
    val w = size.width
    val h = size.height
    val maxDim = max(w, h)
    val base = themeBaseColor(deepBase, isDark)
    drawRect(color = base)

    val a1 = (0.34f + intensity * 0.46f).coerceIn(0.18f, 0.82f)
    val a2 = (0.28f + intensity * 0.40f).coerceIn(0.14f, 0.74f)
    val a3 = (0.24f + intensity * 0.38f).coerceIn(0.12f, 0.68f)

    // Mesh node 1: Top-left dominant wash
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(themeAccentColor(dominant, isDark, a1), Color.Transparent),
            center = Offset(w * (0.18f + 0.10f * sin(rad)), h * (0.16f + 0.06f * cos(rad))),
            radius = maxDim * 0.76f
        )
    )
    // Mesh node 2: Top-right complementary wash
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(themeAccentColor(complementary, isDark, a2), Color.Transparent),
            center = Offset(w * (0.84f + 0.08f * cos(rad)), h * (0.26f + 0.08f * sin(rad))),
            radius = maxDim * 0.70f
        )
    )
    // Mesh node 3: Lower-center secondary anchor
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(themeAccentColor(secondary, isDark, a3), Color.Transparent),
            center = Offset(w * (0.44f - 0.12f * sin(rad)), h * (0.76f + 0.06f * cos(rad))),
            radius = maxDim * 0.74f
        )
    )
    // Optional highlight bloom
    if (glowIntensity > 0.04f) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    themeAccentColor(highlight, isDark, (0.28f * glowIntensity).coerceIn(0f, 0.44f)),
                    Color.Transparent
                ),
                center = Offset(w * (0.68f + 0.08f * sin(rad * 1.5f)), h * (0.52f - 0.08f * cos(rad))),
                radius = maxDim * 0.52f
            )
        )
    }
}

private fun DrawScope.drawRadialGradient(
    dominant: Color,
    secondary: Color,
    complementary: Color,
    deepBase: Color,
    direction: BackdropGradientDirection,
    intensity: Float,
    glowIntensity: Float,
    isDark: Boolean,
    phase: Float
) {
    val rad = (phase * 2.0 * PI).toFloat()
    val w = size.width
    val h = size.height
    val base = themeBaseColor(deepBase, isDark)
    drawRect(color = base)

    val focal = resolveFocalPoint(direction, w, h)
    val animatedFocal = Offset(
        x = (focal.x + w * 0.06f * cos(rad)).coerceIn(0f, w),
        y = (focal.y + h * 0.05f * sin(rad)).coerceIn(0f, h)
    )
    val radius = max(w, h) * (0.68f + intensity * 0.34f)
    drawRect(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to themeAccentColor(dominant, isDark, (0.40f + intensity * 0.48f).coerceIn(0.22f, 0.90f)),
                0.42f to themeAccentColor(complementary, isDark, (0.24f + intensity * 0.36f).coerceIn(0.14f, 0.66f)),
                0.78f to themeAccentColor(secondary, isDark, (0.14f + intensity * 0.22f).coerceIn(0.08f, 0.42f)),
                1.0f to base
            ),
            center = animatedFocal,
            radius = radius
        )
    )
    if (glowIntensity > 0.04f) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    themeAccentColor(dominant, isDark, 0.26f * glowIntensity),
                    Color.Transparent
                ),
                center = animatedFocal,
                radius = radius * 0.55f
            )
        )
    }
}

private fun DrawScope.drawLinearGradient(
    dominant: Color,
    secondary: Color,
    complementary: Color,
    deepBase: Color,
    direction: BackdropGradientDirection,
    intensity: Float,
    isDark: Boolean,
    phase: Float
) {
    val base = themeBaseColor(deepBase, isDark)
    drawRect(color = base)

    val shift = sin(phase * 2.0 * PI).toFloat() * 0.06f
    val (start, end) = resolveLinearEndpoints(direction, size.width, size.height)
    val c1 = themeAccentColor(dominant, isDark, (0.36f + intensity * 0.52f).coerceIn(0.20f, 0.92f))
    val c2 = themeAccentColor(complementary, isDark, (0.26f + intensity * 0.42f).coerceIn(0.14f, 0.76f))
    val c3 = themeAccentColor(secondary, isDark, (0.22f + intensity * 0.34f).coerceIn(0.12f, 0.66f))

    drawRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to c1,
                (0.45f + shift).coerceIn(0.25f, 0.65f) to c2,
                0.85f to c3,
                1.0f to base
            ),
            start = start,
            end = end
        )
    )
}

private fun DrawScope.drawAbstractColorWaves(
    dominant: Color,
    secondary: Color,
    complementary: Color,
    highlight: Color,
    deepBase: Color,
    intensity: Float,
    glowIntensity: Float,
    isDark: Boolean,
    phase: Float,
    wavePath: Path
) {
    val w = size.width
    val h = size.height
    val base = themeBaseColor(deepBase, isDark)
    drawRect(color = base)

    // Subtle atmospheric bed under the waves
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                themeAccentColor(secondary, isDark, 0.28f * intensity),
                base,
                themeAccentColor(dominant, isDark, 0.18f * intensity)
            )
        )
    )

    val t = (phase * 2.0 * PI).toFloat()
    for (idx in 0..2) {
        val waveColor = when (idx) {
            0 -> themeAccentColor(dominant, isDark, (0.26f + intensity * 0.38f).coerceIn(0.16f, 0.72f))
            1 -> themeAccentColor(complementary, isDark, (0.22f + intensity * 0.34f).coerceIn(0.14f, 0.64f))
            else -> themeAccentColor(highlight, isDark, (0.16f + intensity * 0.28f + glowIntensity * 0.12f).coerceIn(0.10f, 0.56f))
        }
        val yBase = h * (0.24f + idx * 0.24f)
        val amp = h * (0.07f + idx * 0.025f) * (0.7f + intensity * 0.5f)
        val phaseShift = t + idx * 1.9f
        wavePath.reset()
        wavePath.moveTo(0f, yBase + sin(phaseShift) * amp)
        wavePath.cubicTo(
            w * 0.30f, yBase - cos(phaseShift * 0.9f) * amp * 1.35f,
            w * 0.68f, yBase + sin(phaseShift * 1.1f + 0.8f) * amp * 1.35f,
            w, yBase - cos(phaseShift + 0.4f) * amp
        )
        wavePath.lineTo(w, h)
        wavePath.lineTo(0f, h)
        wavePath.close()
        drawPath(
            path = wavePath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    waveColor,
                    waveColor.copy(alpha = waveColor.alpha * 0.35f),
                    Color.Transparent
                ),
                startY = (yBase - amp * 1.5f).coerceAtLeast(0f),
                endY = (yBase + h * 0.42f).coerceAtMost(h)
            )
        )
    }
}

private fun DrawScope.drawAmbientColorGlow(
    dominant: Color,
    secondary: Color,
    complementary: Color,
    highlight: Color,
    deepBase: Color,
    intensity: Float,
    glowIntensity: Float,
    isDark: Boolean,
    phase: Float
) {
    val w = size.width
    val h = size.height
    val maxDim = max(w, h)
    val base = themeBaseColor(deepBase, isDark)
    drawRect(color = base)

    val rad = (phase * 2.0 * PI).toFloat()
    val glowBoost = (0.45f + glowIntensity * 0.55f) * (0.55f + intensity * 0.45f)

    data class Orb(val cx: Float, val cy: Float, val r: Float, val color: Color)
    val orbs = listOf(
        Orb(
            cx = w * (0.24f + 0.16f * cos(rad)),
            cy = h * (0.22f + 0.10f * sin(rad)),
            r = maxDim * 0.56f,
            color = themeAccentColor(dominant, isDark, (0.64f * glowBoost).coerceIn(0.18f, 0.78f))
        ),
        Orb(
            cx = w * (0.78f - 0.14f * sin(rad)),
            cy = h * (0.42f + 0.12f * cos(rad * 0.9f)),
            r = maxDim * 0.52f,
            color = themeAccentColor(complementary, isDark, (0.54f * glowBoost).coerceIn(0.14f, 0.68f))
        ),
        Orb(
            cx = w * (0.46f + 0.18f * sin(rad + 1.4f)),
            cy = h * (0.78f - 0.10f * cos(rad + 0.7f)),
            r = maxDim * 0.60f,
            color = themeAccentColor(secondary, isDark, (0.50f * glowBoost).coerceIn(0.14f, 0.62f))
        ),
        Orb(
            cx = w * (0.62f - 0.12f * cos(rad + 2.1f)),
            cy = h * (0.18f + 0.08f * sin(rad + 1.1f)),
            r = maxDim * 0.36f,
            color = themeAccentColor(highlight, isDark, (0.36f * glowBoost).coerceIn(0.08f, 0.48f))
        )
    )

    orbs.forEach { orb ->
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    orb.color,
                    orb.color.copy(alpha = orb.color.alpha * 0.35f),
                    Color.Transparent
                ),
                center = Offset(orb.cx, orb.cy),
                radius = orb.r
            ),
            radius = orb.r,
            center = Offset(orb.cx, orb.cy)
        )
    }
}

private fun DrawScope.drawDarkCinematicGradient(
    dominant: Color,
    secondary: Color,
    complementary: Color,
    deepBase: Color,
    direction: BackdropGradientDirection,
    intensity: Float,
    glowIntensity: Float,
    isDark: Boolean,
    phase: Float
) {
    val w = size.width
    val h = size.height
    val maxDim = max(w, h)
    val cinBase = if (isDark) Color(0xFF07080C) else Color(0xFF151720)
    drawRect(color = cinBase)

    val rad = (phase * 2.0 * PI).toFloat()
    val focal = resolveFocalPoint(direction, w, h)
    val rimAlpha = (0.20f + intensity * 0.42f).coerceIn(0.12f, 0.66f)
    val secondaryAlpha = (0.14f + intensity * 0.28f).coerceIn(0.08f, 0.46f)

    // Top studio rim lighting
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                dominant.copy(alpha = rimAlpha),
                deepBase.copy(alpha = rimAlpha * 0.55f),
                Color.Transparent
            ),
            center = Offset(
                (focal.x + w * 0.08f * sin(rad)).coerceIn(0f, w),
                (focal.y * 0.65f).coerceIn(0f, h * 0.45f)
            ),
            radius = maxDim * 0.72f
        )
    )
    // Bottom subtle complementary rim
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                complementary.copy(alpha = secondaryAlpha * (0.6f + glowIntensity * 0.5f)),
                secondary.copy(alpha = secondaryAlpha * 0.3f),
                Color.Transparent
            ),
            center = Offset(w * (0.76f - 0.10f * cos(rad)), h * 0.92f),
            radius = maxDim * 0.62f
        )
    )
}

private fun DrawScope.drawMinimalSolid(
    dominant: Color,
    secondary: Color,
    deepBase: Color,
    intensity: Float,
    isDark: Boolean
) {
    val base = if (isDark) {
        blend(Color(0xFF0B0C10), dominant, (0.14f + intensity * 0.28f).coerceIn(0.10f, 0.44f))
    } else {
        blend(Color(0xFFF6F7FB), dominant, (0.08f + intensity * 0.22f).coerceIn(0.06f, 0.32f))
    }
    drawRect(color = base)
    // Gentle vignette for refined depth without busy gradients
    val edgeColor = if (isDark) blend(Color(0xFF050608), secondary, 0.18f).copy(alpha = 0.42f)
    else blend(Color(0xFFE9ECF4), secondary, 0.12f).copy(alpha = 0.32f)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, edgeColor),
            center = Offset(size.width * 0.5f, size.height * 0.42f),
            radius = max(size.width, size.height) * 0.85f
        )
    )
}

private fun DrawScope.drawContrastProtectionScrim(
    isDark: Boolean,
    style: BackdropStyle,
    intensity: Float
) {
    if (style == BackdropStyle.DARK_CINEMATIC_GRADIENT) {
        // Dark cinematic already preserves high contrast; add only gentle edge darkening
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.14f),
                    Color.Black.copy(alpha = 0.26f),
                    Color.Black.copy(alpha = 0.42f)
                )
            )
        )
        return
    }
    if (isDark) {
        val scrimAlpha = (0.28f + (1f - intensity) * 0.14f).coerceIn(0.20f, 0.48f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF07080B).copy(alpha = scrimAlpha * 0.72f),
                    Color(0xFF07080B).copy(alpha = scrimAlpha),
                    Color(0xFF050608).copy(alpha = (scrimAlpha * 1.35f).coerceAtMost(0.68f))
                )
            )
        )
    } else {
        val scrimAlpha = (0.34f + (1f - intensity) * 0.18f).coerceIn(0.26f, 0.56f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFF8F9FC).copy(alpha = scrimAlpha * 0.68f),
                    Color(0xFFF6F7FB).copy(alpha = scrimAlpha),
                    Color(0xFFF2F4FA).copy(alpha = (scrimAlpha * 1.25f).coerceAtMost(0.72f))
                )
            )
        )
    }
}

private fun resolveLinearEndpoints(
    direction: BackdropGradientDirection,
    w: Float,
    h: Float
): Pair<Offset, Offset> = when (direction) {
    BackdropGradientDirection.TOP_TO_BOTTOM -> Offset(w * 0.5f, 0f) to Offset(w * 0.5f, h)
    BackdropGradientDirection.BOTTOM_TO_TOP -> Offset(w * 0.5f, h) to Offset(w * 0.5f, 0f)
    BackdropGradientDirection.LEFT_TO_RIGHT -> Offset(0f, h * 0.5f) to Offset(w, h * 0.5f)
    BackdropGradientDirection.RIGHT_TO_LEFT -> Offset(w, h * 0.5f) to Offset(0f, h * 0.5f)
    BackdropGradientDirection.DIAGONAL_TL_BR -> Offset(0f, 0f) to Offset(w, h)
    BackdropGradientDirection.DIAGONAL_TR_BL -> Offset(w, 0f) to Offset(0f, h)
    BackdropGradientDirection.CENTER_RADIAL -> Offset(w * 0.5f, 0f) to Offset(w * 0.5f, h)
}

private fun resolveFocalPoint(
    direction: BackdropGradientDirection,
    w: Float,
    h: Float
): Offset = when (direction) {
    BackdropGradientDirection.TOP_TO_BOTTOM -> Offset(w * 0.5f, h * 0.16f)
    BackdropGradientDirection.BOTTOM_TO_TOP -> Offset(w * 0.5f, h * 0.84f)
    BackdropGradientDirection.LEFT_TO_RIGHT -> Offset(w * 0.18f, h * 0.45f)
    BackdropGradientDirection.RIGHT_TO_LEFT -> Offset(w * 0.82f, h * 0.45f)
    BackdropGradientDirection.DIAGONAL_TL_BR -> Offset(w * 0.22f, h * 0.20f)
    BackdropGradientDirection.DIAGONAL_TR_BL -> Offset(w * 0.78f, h * 0.20f)
    BackdropGradientDirection.CENTER_RADIAL -> Offset(w * 0.5f, h * 0.42f)
}

private fun themeBaseColor(deepBase: Color, isDark: Boolean): Color {
    return if (isDark) {
        blend(Color(0xFF08090D), deepBase, 0.55f)
    } else {
        blend(Color(0xFFF5F6FA), deepBase, 0.08f)
    }
}

private fun themeAccentColor(color: Color, isDark: Boolean, alpha: Float): Color {
    val adapted = if (isDark) color else adaptToLight(color, 0.52f)
    return adapted.copy(alpha = alpha.coerceIn(0f, 1f))
}

private fun adaptToLight(color: Color, lightMix: Float): Color {
    return blend(color, Color(0xFFF7F8FC), lightMix.coerceIn(0f, 0.92f))
}

private fun blend(a: Color, b: Color, ratio: Float): Color {
    val t = ratio.coerceIn(0f, 1f)
    val inv = 1f - t
    return Color(
        red = (a.red * inv + b.red * t).coerceIn(0f, 1f),
        green = (a.green * inv + b.green * t).coerceIn(0f, 1f),
        blue = (a.blue * inv + b.blue * t).coerceIn(0f, 1f),
        alpha = 1f
    )
}
