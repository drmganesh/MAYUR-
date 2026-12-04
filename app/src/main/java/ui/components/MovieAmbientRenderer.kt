package ui.components

import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import domain.movies.MovieAmbientProfile
import domain.movies.MovieAtmosphereStyle
import domain.movies.MovieLightingStyle
import domain.movies.MovieParticleMovement
import domain.movies.MovieParticleType
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import ui.motion.LocalEffectiveMotionState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Fixed-capacity flat-array particle engine for MAYUR's Ambient Movies renderer.
 * Zero per-frame heap allocations during [step], strictly capped at <= 36 particles,
 * and completely resettable when a release-day event expires or is disabled.
 */
internal class MovieParticlePool(
    capacity: Int = 36
) {
    val safeCapacity: Int = capacity.coerceIn(1, 36)

    val x = FloatArray(safeCapacity)
    val y = FloatArray(safeCapacity)
    val vx = FloatArray(safeCapacity)
    val vy = FloatArray(safeCapacity)
    val size = FloatArray(safeCapacity)
    val phase = FloatArray(safeCapacity)
    val alpha = FloatArray(safeCapacity)
    val orbitRadius = FloatArray(safeCapacity)
    val colorSlot = IntArray(safeCapacity)

    var elapsedSec: Float = 0f
        private set

    private var activeProfileId: String? = null
    private var initialized: Boolean = false

    fun clearState() {
        activeProfileId = null
        initialized = false
        elapsedSec = 0f
        x.fill(0f)
        y.fill(0f)
        vx.fill(0f)
        vy.fill(0f)
        size.fill(0f)
        phase.fill(0f)
        alpha.fill(0f)
        orbitRadius.fill(0f)
        colorSlot.fill(0)
    }

    fun configureIfNeeded(profile: MovieAmbientProfile) {
        if (initialized && activeProfileId == profile.effectProfileId) return
        activeProfileId = profile.effectProfileId
        initialized = true
        elapsedSec = 0f
        val rng = Random(profile.tmdbMovieId * 31 + profile.effectProfileId.hashCode())
        for (i in 0 until safeCapacity) {
            seedParticle(i, profile, rng, initialSpread = true)
        }
    }

    private fun seedParticle(
        i: Int,
        profile: MovieAmbientProfile,
        rng: Random,
        initialSpread: Boolean
    ) {
        colorSlot[i] = i % 3
        phase[i] = rng.nextFloat() * (2f * PI.toFloat())
        orbitRadius[i] = 0.08f + rng.nextFloat() * 0.38f

        when (profile.particleMovement) {
            MovieParticleMovement.ORBITAL_VORTEX -> {
                val angle = phase[i]
                val r = orbitRadius[i]
                x[i] = 0.5f + cos(angle) * r
                y[i] = 0.42f + sin(angle) * r * 0.72f
                vx[i] = (0.18f + rng.nextFloat() * 0.28f) * if (i % 2 == 0) 1f else -1f
                vy[i] = 0.01f
                size[i] = 2.6f + rng.nextFloat() * 4.2f
                alpha[i] = 0.36f + rng.nextFloat() * 0.36f
            }

            MovieParticleMovement.SLOW_CELESTIAL_RISE -> {
                x[i] = rng.nextFloat()
                y[i] = if (initialSpread) rng.nextFloat() else 1.04f
                vx[i] = (rng.nextFloat() - 0.5f) * 0.012f
                vy[i] = -(0.014f + rng.nextFloat() * 0.024f)
                size[i] = 2.4f + rng.nextFloat() * 3.8f
                alpha[i] = 0.34f + rng.nextFloat() * 0.42f
            }

            MovieParticleMovement.HIGH_VELOCITY_DIAGONAL -> {
                x[i] = if (initialSpread) rng.nextFloat() else -0.08f
                y[i] = if (initialSpread) rng.nextFloat() else rng.nextFloat() * 0.75f
                vx[i] = 0.14f + rng.nextFloat() * 0.18f
                vy[i] = 0.055f + rng.nextFloat() * 0.085f
                size[i] = 10f + rng.nextFloat() * 18f
                alpha[i] = 0.28f + rng.nextFloat() * 0.36f
            }

            MovieParticleMovement.ENCHANTED_SINUSOIDAL_DRIFT -> {
                x[i] = rng.nextFloat()
                y[i] = rng.nextFloat()
                vx[i] = (rng.nextFloat() - 0.5f) * 0.016f
                vy[i] = -(0.008f + rng.nextFloat() * 0.014f)
                size[i] = 3.2f + rng.nextFloat() * 4.6f
                alpha[i] = 0.30f + rng.nextFloat() * 0.38f
            }

            MovieParticleMovement.RADIAL_WARP_PULSE -> {
                val angle = phase[i]
                val r = if (initialSpread) rng.nextFloat() * 0.58f else 0.04f
                orbitRadius[i] = r
                x[i] = 0.5f + cos(angle) * r
                y[i] = 0.38f + sin(angle) * r
                vx[i] = 0.055f + rng.nextFloat() * 0.075f
                vy[i] = 0f
                size[i] = 3.0f + rng.nextFloat() * 4.4f
                alpha[i] = 0.32f + rng.nextFloat() * 0.40f
            }

            MovieParticleMovement.TURBULENT_UPDRAFT -> {
                x[i] = rng.nextFloat()
                y[i] = if (initialSpread) rng.nextFloat() else 1.05f
                vx[i] = (rng.nextFloat() - 0.5f) * 0.042f
                vy[i] = -(0.045f + rng.nextFloat() * 0.075f)
                size[i] = 2.2f + rng.nextFloat() * 3.8f
                alpha[i] = 0.38f + rng.nextFloat() * 0.40f
            }

            MovieParticleMovement.VERTICAL_SHIMMER_FALL -> {
                x[i] = rng.nextFloat()
                y[i] = if (initialSpread) rng.nextFloat() else -0.06f
                vx[i] = (rng.nextFloat() - 0.5f) * 0.008f
                vy[i] = 0.065f + rng.nextFloat() * 0.095f
                size[i] = 8f + rng.nextFloat() * 14f
                alpha[i] = 0.24f + rng.nextFloat() * 0.34f
            }

            MovieParticleMovement.ROYAL_SWIRL_ASCENT -> {
                x[i] = rng.nextFloat()
                y[i] = if (initialSpread) rng.nextFloat() else 1.04f
                vx[i] = 0.020f + rng.nextFloat() * 0.025f
                vy[i] = -(0.018f + rng.nextFloat() * 0.028f)
                size[i] = 2.6f + rng.nextFloat() * 3.6f
                alpha[i] = 0.34f + rng.nextFloat() * 0.38f
            }
        }
    }

    fun step(deltaSec: Float, profile: MovieAmbientProfile, speedMultiplier: Float) {
        configureIfNeeded(profile)
        val dt = deltaSec.coerceIn(0f, 0.055f) * speedMultiplier.coerceIn(0f, 1.4f)
        if (dt <= 0f) return
        elapsedSec += dt

        for (i in 0 until safeCapacity) {
            when (profile.particleMovement) {
                MovieParticleMovement.ORBITAL_VORTEX -> {
                    phase[i] += vx[i] * dt
                    val r = orbitRadius[i]
                    x[i] = 0.5f + cos(phase[i]) * r
                    y[i] = 0.42f + sin(phase[i]) * r * 0.72f
                }

                MovieParticleMovement.SLOW_CELESTIAL_RISE -> {
                    x[i] += (vx[i] + sin(elapsedSec * 0.8f + phase[i]) * 0.008f) * dt
                    y[i] += vy[i] * dt
                    if (y[i] < -0.06f) {
                        y[i] = 1.05f
                        x[i] = (x[i] + 0.37f) % 1f
                    }
                }

                MovieParticleMovement.HIGH_VELOCITY_DIAGONAL -> {
                    x[i] += vx[i] * dt
                    y[i] += vy[i] * dt
                    if (x[i] > 1.12f || y[i] > 1.12f) {
                        x[i] = -0.08f
                        y[i] = ((y[i] + 0.29f) % 0.88f).coerceAtLeast(0.02f)
                    }
                }

                MovieParticleMovement.ENCHANTED_SINUSOIDAL_DRIFT -> {
                    x[i] += (vx[i] + cos(elapsedSec * 0.65f + phase[i]) * 0.014f) * dt
                    y[i] += (vy[i] + sin(elapsedSec * 0.9f + phase[i]) * 0.009f) * dt
                    if (y[i] < -0.05f) y[i] = 1.04f
                    if (x[i] < -0.05f) x[i] = 1.04f
                    if (x[i] > 1.05f) x[i] = -0.04f
                }

                MovieParticleMovement.RADIAL_WARP_PULSE -> {
                    orbitRadius[i] += vx[i] * dt
                    if (orbitRadius[i] > 0.62f) {
                        orbitRadius[i] = 0.04f
                        phase[i] += 0.45f
                    }
                    x[i] = 0.5f + cos(phase[i]) * orbitRadius[i]
                    y[i] = 0.38f + sin(phase[i]) * orbitRadius[i]
                }

                MovieParticleMovement.TURBULENT_UPDRAFT -> {
                    x[i] += (vx[i] + sin(elapsedSec * 2.1f + phase[i]) * 0.024f) * dt
                    y[i] += vy[i] * dt
                    if (y[i] < -0.06f) {
                        y[i] = 1.06f
                        x[i] = (x[i] + 0.43f) % 1f
                    }
                }

                MovieParticleMovement.VERTICAL_SHIMMER_FALL -> {
                    x[i] += vx[i] * dt
                    y[i] += vy[i] * dt
                    if (y[i] > 1.08f) {
                        y[i] = -0.06f
                        x[i] = (x[i] + 0.31f) % 1f
                    }
                }

                MovieParticleMovement.ROYAL_SWIRL_ASCENT -> {
                    x[i] += sin(elapsedSec * 1.15f + phase[i]) * vx[i] * dt
                    y[i] += vy[i] * dt
                    if (y[i] < -0.05f) {
                        y[i] = 1.04f
                        x[i] = (x[i] + 0.27f) % 1f
                    }
                }
            }
        }
    }
}

/**
 * Single shared full-screen ambient rendering layer for MAYUR's Ambient Movies feature.
 *
 * Guarantees:
 * - Mounted ONLY on the Home screen (and in isolated temporary Settings previews).
 * - Completely non-interactive (zero pointer/touch interception; never blocks clicks or scrolling).
 * - Renders bespoke atmospheric backdrops, lighting styles, and particle physics per [MovieAmbientProfile].
 * - Optional read-only subtle sound-reactive modulation using existing visualizer energy without modifying playback.
 * - Automatically pauses frame ticks when hidden, backgrounded, or when reduced-motion / battery saver is active.
 * - Immediately clears all particle and animation state when [isActive] becomes false or [profile] becomes null.
 */
@Composable
fun MovieAmbientOverlay(
    profile: MovieAmbientProfile?,
    isActive: Boolean,
    screenVisible: Boolean,
    isScrollingProvider: () -> Boolean = { false },
    reduceAnimations: Boolean = false,
    soundReactiveEnabled: Boolean = true,
    isMusicPlaying: Boolean = false,
    visualizerFrequenciesFlow: StateFlow<FloatArray>? = null,
    isPreviewMode: Boolean = false,
    modifier: Modifier = Modifier,
    testTagName: String = "home_movie_ambient_overlay"
) {
    val pool = remember { MovieParticlePool(capacity = 36) }

    // Immediately scrub all temporary animation state whenever deactivated or expired
    LaunchedEffect(isActive, profile?.effectProfileId) {
        if (!isActive || profile == null) {
            pool.clearState()
        } else {
            pool.configureIfNeeded(profile)
        }
    }

    if (!isActive || profile == null) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val motionState = LocalEffectiveMotionState.current

    var isLifecycleResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isSystemPowerSave = remember(context, isLifecycleResumed) {
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        }.getOrDefault(false)
    }

    val isLowPowerOrReduced = reduceAnimations ||
        isSystemPowerSave ||
        motionState.isPowerSaveMode ||
        motionState.systemAnimatorScale <= 0.01f

    val shouldAnimate = screenVisible &&
        isLifecycleResumed &&
        motionState.systemAnimatorScale > 0.01f

    val latestIsScrollingProvider by rememberUpdatedState(isScrollingProvider)

    // Subtle read-only sound-reactive energy envelope (never touches ExoPlayer/Media3)
    var audioPulse by remember(profile.effectProfileId) { mutableFloatStateOf(0f) }
    LaunchedEffect(
        profile.effectProfileId,
        profile.soundReactive,
        soundReactiveEnabled,
        isMusicPlaying,
        shouldAnimate,
        isLowPowerOrReduced,
        visualizerFrequenciesFlow
    ) {
        if (!profile.soundReactive ||
            !soundReactiveEnabled ||
            !isMusicPlaying ||
            !shouldAnimate ||
            isLowPowerOrReduced ||
            visualizerFrequenciesFlow == null
        ) {
            audioPulse = 0f
            return@LaunchedEffect
        }
        snapshotFlow { latestIsScrollingProvider() }
            .distinctUntilChanged()
            .collectLatest { isScrolling ->
                if (isScrolling) return@collectLatest
                visualizerFrequenciesFlow.collect { bands ->
                    if (bands.isEmpty()) {
                        audioPulse *= 0.85f
                    } else {
                        var sum = 0f
                        val count = min(bands.size, 8)
                        for (i in 0 until count) {
                            sum += bands[i].coerceIn(0f, 1f)
                        }
                        val avg = (sum / count).coerceIn(0f, 1f)
                        // Smooth low-pass filter so lighting pulses gently without flicker
                        audioPulse = audioPulse * 0.78f + avg * 0.22f
                    }
                }
            }
    }

    var frameTick by remember(profile.effectProfileId) { mutableLongStateOf(0L) }
    val targetFrameIntervalNs = if (isLowPowerOrReduced) 50_000_000L else 16_000_000L // ~20fps low-power / ~60fps standard

    LaunchedEffect(profile.effectProfileId, shouldAnimate, isLowPowerOrReduced) {
        if (!shouldAnimate) return@LaunchedEffect
        pool.configureIfNeeded(profile)
        val speedFactor = if (isLowPowerOrReduced) 0.42f else 1.0f
        snapshotFlow { latestIsScrollingProvider() }
            .distinctUntilChanged()
            .collectLatest { isScrolling ->
                if (isScrolling) return@collectLatest
                var lastFrameNs = 0L
                var lastEmitNs = 0L
                while (true) {
                    withFrameNanos { nowNs ->
                        if (lastFrameNs == 0L) {
                            lastFrameNs = nowNs
                            lastEmitNs = nowNs
                        } else if (nowNs - lastEmitNs >= targetFrameIntervalNs) {
                            val deltaSec = (nowNs - lastFrameNs) / 1_000_000_000f
                            lastFrameNs = nowNs
                            lastEmitNs = nowNs
                            pool.step(deltaSec, profile, speedFactor)
                            frameTick++
                        }
                    }
                }
            }
    }

    val palette = profile.ambientPalette
    val primaryColor = remember(palette.primaryArgb) { Color(palette.primaryArgb) }
    val secondaryColor = remember(palette.secondaryArgb) { Color(palette.secondaryArgb) }
    val accentColor = remember(palette.accentArgb) { Color(palette.accentArgb) }
    val glowColor = remember(palette.glowArgb) { Color(palette.glowArgb) }
    val scrimTint = remember(palette.scrimTintArgb) { Color(palette.scrimTintArgb) }

    val intensity = remember(profile.clampedIntensity, isLowPowerOrReduced, isPreviewMode) {
        val base = profile.clampedIntensity * if (isPreviewMode) 1.15f else 0.92f
        if (isLowPowerOrReduced) (base * 0.62f).coerceIn(0.22f, 0.55f) else base.coerceIn(0.28f, 1.0f)
    }

    val activeParticleCount = remember(intensity, isLowPowerOrReduced, isPreviewMode) {
        val maxParticles = when {
            isLowPowerOrReduced -> 12
            isPreviewMode -> 28
            else -> 32
        }
        (maxParticles * intensity).toInt().coerceIn(8, pool.safeCapacity)
    }

    // Reusable Path objects allocated once per composition (zero per-frame Path allocations in DrawScope)
    val reusableLightingPath = remember { Path() }
    val reusableParticlePath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(testTagName)
    ) {
        // Subscribe draw phase to frameTick so Compose skips layout/composition overhead
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick
        val t = pool.elapsedSec
        val reactiveBoost = 1f + (audioPulse * 0.28f)

        // 1. Movie-specific atmospheric backdrop gradient
        drawMovieAtmosphereBackdrop(
            style = profile.backgroundAtmosphere,
            primary = primaryColor,
            secondary = secondaryColor,
            glow = glowColor,
            scrim = scrimTint,
            intensity = intensity,
            reactiveBoost = reactiveBoost,
            elapsedSec = t
        )

        // 2. Movie-specific lighting treatment (rays, space distortion, eclipse corona, neon wash, sweeps)
        drawMovieLightingStyle(
            style = profile.lightingStyle,
            primary = primaryColor,
            secondary = secondaryColor,
            accent = accentColor,
            glow = glowColor,
            intensity = intensity,
            reactiveBoost = reactiveBoost,
            elapsedSec = t,
            reducedMotion = isLowPowerOrReduced,
            reusablePath = reusableLightingPath
        )

        // 3. Movie-specific particles driven by flat-array kinematics
        drawMovieParticles(
            pool = pool,
            count = activeParticleCount,
            particleType = profile.particleType,
            primary = primaryColor,
            secondary = secondaryColor,
            accent = accentColor,
            intensity = intensity,
            reactiveBoost = reactiveBoost,
            elapsedSec = t,
            reusablePath = reusableParticlePath
        )
    }
}

private fun DrawScope.drawMovieAtmosphereBackdrop(
    style: MovieAtmosphereStyle,
    primary: Color,
    secondary: Color,
    glow: Color,
    scrim: Color,
    intensity: Float,
    reactiveBoost: Float,
    elapsedSec: Float
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val drift = sin(elapsedSec * 0.35f) * 0.04f
    val alphaScale = (intensity * 0.36f * reactiveBoost).coerceIn(0.08f, 0.42f)

    // Subtle tonal depth wash keeping text and music cards highly legible
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                scrim.copy(alpha = (alphaScale * 0.55f).coerceAtMost(0.24f)),
                Color.Transparent,
                scrim.copy(alpha = (alphaScale * 0.45f).coerceAtMost(0.20f))
            )
        )
    )

    when (style) {
        MovieAtmosphereStyle.COSMIC_NEBULA,
        MovieAtmosphereStyle.QUANTUM_STARLIGHT_RIFT -> {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = alphaScale * 0.72f),
                        secondary.copy(alpha = alphaScale * 0.38f),
                        Color.Transparent
                    ),
                    center = Offset(w * (0.28f + drift), h * 0.22f),
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = Offset(w * (0.28f + drift), h * 0.22f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondary.copy(alpha = alphaScale * 0.62f),
                        glow.copy(alpha = alphaScale * 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(w * (0.78f - drift), h * 0.68f),
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = Offset(w * (0.78f - drift), h * 0.68f)
            )
        }

        MovieAtmosphereStyle.CELESTIAL_TEMPLE_AURA,
        MovieAtmosphereStyle.GOLDEN_EPIC_RADIANCE -> {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = alphaScale * 0.78f),
                        secondary.copy(alpha = alphaScale * 0.34f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.08f),
                    radius = w * 0.95f
                ),
                radius = w * 0.95f,
                center = Offset(w * 0.5f, h * 0.08f)
            )
        }

        MovieAtmosphereStyle.KINETIC_EMBER_STORM,
        MovieAtmosphereStyle.CRIMSON_WARFARE_HAZE -> {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        secondary.copy(alpha = alphaScale * 0.26f),
                        primary.copy(alpha = alphaScale * 0.62f)
                    ),
                    startY = h * 0.32f,
                    endY = h
                )
            )
        }

        MovieAtmosphereStyle.ENCHANTED_MYTHIC_MIST -> {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = alphaScale * 0.62f),
                        secondary.copy(alpha = alphaScale * 0.34f),
                        Color.Transparent
                    ),
                    center = Offset(w * (0.65f + drift), h * 0.30f),
                    radius = w * 0.88f
                ),
                radius = w * 0.88f,
                center = Offset(w * (0.65f + drift), h * 0.30f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondary.copy(alpha = alphaScale * 0.52f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.20f, h * 0.76f),
                    radius = w * 0.75f
                ),
                radius = w * 0.75f,
                center = Offset(w * 0.20f, h * 0.76f)
            )
        }

        MovieAtmosphereStyle.SOLAR_CHRONO_HORIZON -> {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glow.copy(alpha = alphaScale * 0.75f),
                        secondary.copy(alpha = alphaScale * 0.32f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.36f),
                    radius = w * 0.75f
                ),
                radius = w * 0.75f,
                center = Offset(w * 0.5f, h * 0.36f)
            )
        }

        MovieAtmosphereStyle.MONSOON_NOIR_NEON -> {
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        primary.copy(alpha = alphaScale * 0.45f),
                        Color.Transparent,
                        secondary.copy(alpha = alphaScale * 0.45f)
                    )
                )
            )
        }

        MovieAtmosphereStyle.VELVET_ROYAL_DURBAR -> {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        secondary.copy(alpha = alphaScale * 0.46f),
                        Color.Transparent,
                        primary.copy(alpha = alphaScale * 0.52f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )
        }
    }
}

private fun DrawScope.drawMovieLightingStyle(
    style: MovieLightingStyle,
    primary: Color,
    secondary: Color,
    accent: Color,
    glow: Color,
    intensity: Float,
    reactiveBoost: Float,
    elapsedSec: Float,
    reducedMotion: Boolean,
    reusablePath: Path
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val lightAlpha = (intensity * 0.26f * reactiveBoost).coerceIn(0.06f, 0.32f)
    val motion = if (reducedMotion) 0f else elapsedSec

    when (style) {
        MovieLightingStyle.BLUE_VIOLET_RIM -> {
            // Subtle sci-fi space-distortion concentric warp arcs
            val cx = w * 0.5f
            val cy = h * 0.36f
            val baseR = min(w, h) * 0.28f
            for (ring in 0..2) {
                val expand = ((motion * 0.16f + ring * 0.33f) % 1f)
                val radius = baseR * (0.65f + expand * 1.15f)
                val ringAlpha = (1f - expand) * lightAlpha * 0.75f
                drawCircle(
                    color = if (ring % 2 == 0) primary.copy(alpha = ringAlpha) else secondary.copy(alpha = ringAlpha),
                    radius = radius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }
        }

        MovieLightingStyle.SACRED_GOD_RAYS -> {
            // Soft sacred celestial light beams radiating from upper center
            val origin = Offset(w * 0.5f, -h * 0.08f)
            val rayCount = 5
            for (i in 0 until rayCount) {
                val baseAngle = -32f + i * 16f + sin(motion * 0.32f + i) * 3.5f
                val rayAlpha = lightAlpha * (0.48f + 0.22f * sin(motion * 0.6f + i * 1.3f))
                rotate(degrees = baseAngle, pivot = origin) {
                    val rayWidth = w * 0.14f
                    reusablePath.reset()
                    reusablePath.moveTo(origin.x - rayWidth * 0.12f, origin.y)
                    reusablePath.lineTo(origin.x + rayWidth * 0.12f, origin.y)
                    reusablePath.lineTo(origin.x + rayWidth * 0.92f, h * 0.82f)
                    reusablePath.lineTo(origin.x - rayWidth * 0.92f, h * 0.82f)
                    reusablePath.close()
                    drawPath(
                        path = reusablePath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accent.copy(alpha = rayAlpha.coerceIn(0.02f, 0.24f)),
                                primary.copy(alpha = (rayAlpha * 0.45f).coerceIn(0.01f, 0.14f)),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = h * 0.82f
                        )
                    )
                }
            }
        }

        MovieLightingStyle.DRAMATIC_STROBE_SWEEP -> {
            // Controlled diagonal sweeping spotlight beam (never harsh/flashing)
            val sweepPos = (sin(motion * 0.55f) * 0.5f + 0.5f)
            val startX = w * (sweepPos * 1.15f - 0.15f)
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        primary.copy(alpha = lightAlpha * 0.72f),
                        accent.copy(alpha = lightAlpha * 0.42f),
                        Color.Transparent
                    ),
                    start = Offset(startX, 0f),
                    end = Offset(startX + w * 0.38f, h)
                ),
                start = Offset(startX, 0f),
                end = Offset(startX + w * 0.38f, h),
                strokeWidth = w * 0.16f
            )
        }

        MovieLightingStyle.BIOLUMINESCENT_BLOOM -> {
            val pulse = 0.85f + 0.15f * sin(motion * 0.9f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = lightAlpha * 0.65f * pulse),
                        primary.copy(alpha = lightAlpha * 0.30f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.72f, h * 0.24f),
                    radius = w * 0.52f * pulse
                ),
                radius = w * 0.52f * pulse,
                center = Offset(w * 0.72f, h * 0.24f)
            )
        }

        MovieLightingStyle.SOLAR_ECLIPSE_CORONA -> {
            val center = Offset(w * 0.5f, h * 0.32f)
            val radius = min(w, h) * 0.24f
            val pulse = 1f + 0.05f * sin(motion * 1.1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        primary.copy(alpha = lightAlpha * 0.82f),
                        secondary.copy(alpha = lightAlpha * 0.45f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.65f * pulse
                ),
                radius = radius * 1.65f * pulse,
                center = center
            )
            drawCircle(
                color = accent.copy(alpha = lightAlpha * 0.75f),
                radius = radius * pulse,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )
        }

        MovieLightingStyle.CRIMSON_HORIZON_GLOW -> {
            val breathe = 0.82f + 0.18f * sin(motion * 0.85f)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        glow.copy(alpha = lightAlpha * 0.70f * breathe),
                        primary.copy(alpha = lightAlpha * 0.95f * breathe)
                    ),
                    startY = h * 0.62f,
                    endY = h
                )
            )
        }

        MovieLightingStyle.DUAL_NEON_WASH -> {
            val shift = sin(motion * 0.5f) * 0.08f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = lightAlpha * 0.78f), Color.Transparent),
                    center = Offset(0f, h * (0.28f + shift)),
                    radius = w * 0.62f
                ),
                radius = w * 0.62f,
                center = Offset(0f, h * (0.28f + shift))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = lightAlpha * 0.78f), Color.Transparent),
                    center = Offset(w, h * (0.64f - shift)),
                    radius = w * 0.62f
                ),
                radius = w * 0.62f,
                center = Offset(w, h * (0.64f - shift))
            )
        }

        MovieLightingStyle.WARM_TORCHLIGHT_FLICKER -> {
            val flicker = 0.88f + 0.12f * sin(motion * 2.4f) * cos(motion * 1.3f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = lightAlpha * 0.65f * flicker),
                        primary.copy(alpha = lightAlpha * 0.35f * flicker),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.18f, h * 0.86f),
                    radius = w * 0.62f
                ),
                radius = w * 0.62f,
                center = Offset(w * 0.18f, h * 0.86f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = lightAlpha * 0.55f * flicker),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.86f, h * 0.82f),
                    radius = w * 0.54f
                ),
                radius = w * 0.54f,
                center = Offset(w * 0.86f, h * 0.82f)
            )
        }
    }
}

private fun DrawScope.drawMovieParticles(
    pool: MovieParticlePool,
    count: Int,
    particleType: MovieParticleType,
    primary: Color,
    secondary: Color,
    accent: Color,
    intensity: Float,
    reactiveBoost: Float,
    elapsedSec: Float,
    reusablePath: Path
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val density = this.density

    for (i in 0 until count) {
        val px = pool.x[i] * w
        val py = pool.y[i] * h
        if (px < -40f || px > w + 40f || py < -40f || py > h + 40f) continue

        val baseColor = when (pool.colorSlot[i]) {
            0 -> primary
            1 -> secondary
            else -> accent
        }
        val twinkle = 0.72f + 0.28f * sin(elapsedSec * 2.2f + pool.phase[i])
        val alpha = (pool.alpha[i] * intensity * twinkle * reactiveBoost).coerceIn(0.05f, 0.72f)
        val r = pool.size[i] * density * 0.55f

        when (particleType) {
            MovieParticleType.QUANTUM_ORBS -> {
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.32f),
                    radius = r * 2.2f,
                    center = Offset(px, py)
                )
                drawCircle(
                    color = baseColor.copy(alpha = alpha),
                    radius = r * 0.78f,
                    center = Offset(px, py)
                )
            }

            MovieParticleType.SACRED_EMBERS,
            MovieParticleType.ASH_SPARKS -> {
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.36f),
                    radius = r * 1.9f,
                    center = Offset(px, py)
                )
                drawCircle(
                    color = accent.copy(alpha = (alpha * 1.1f).coerceAtMost(0.85f)),
                    radius = r * 0.65f,
                    center = Offset(px, py)
                )
            }

            MovieParticleType.KINETIC_STREAKS -> {
                val len = r * 3.8f
                drawLine(
                    color = baseColor.copy(alpha = alpha * 0.82f),
                    start = Offset(px - len, py - len * 0.36f),
                    end = Offset(px, py),
                    strokeWidth = (1.5f * density).coerceAtLeast(1.2f),
                    cap = StrokeCap.Round
                )
            }

            MovieParticleType.ARCANE_RUNES -> {
                // Hollow glowing diamond sigil (reuses pre-allocated Path — zero per-frame allocations)
                val d = r * 1.35f
                reusablePath.reset()
                reusablePath.moveTo(px, py - d)
                reusablePath.lineTo(px + d * 0.82f, py)
                reusablePath.lineTo(px, py + d)
                reusablePath.lineTo(px - d * 0.82f, py)
                reusablePath.close()
                drawPath(
                    path = reusablePath,
                    color = baseColor.copy(alpha = alpha * 0.82f),
                    style = Stroke(width = 1.25f * density)
                )
                drawCircle(
                    color = accent.copy(alpha = alpha * 0.65f),
                    radius = r * 0.32f,
                    center = Offset(px, py)
                )
            }

            MovieParticleType.SOLAR_SHARDS -> {
                val s = r * 1.6f
                reusablePath.reset()
                reusablePath.moveTo(px, py - s)
                reusablePath.lineTo(px + s * 0.55f, py + s * 0.45f)
                reusablePath.lineTo(px - s * 0.55f, py + s * 0.45f)
                reusablePath.close()
                drawPath(path = reusablePath, color = baseColor.copy(alpha = alpha * 0.78f))
            }

            MovieParticleType.NEON_RAIN_PRISMS -> {
                val barH = r * 2.8f
                val barW = (1.7f * density).coerceAtLeast(1.4f)
                drawRoundRect(
                    color = baseColor.copy(alpha = alpha * 0.72f),
                    topLeft = Offset(px, py - barH * 0.5f),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW, barW)
                )
            }

            MovieParticleType.DIVINE_LOTUS_MOTES -> {
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.28f),
                    radius = r * 2.4f,
                    center = Offset(px, py)
                )
                drawLine(
                    color = accent.copy(alpha = alpha * 0.78f),
                    start = Offset(px - r * 1.1f, py),
                    end = Offset(px + r * 1.1f, py),
                    strokeWidth = 1.1f * density,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accent.copy(alpha = alpha * 0.78f),
                    start = Offset(px, py - r * 1.1f),
                    end = Offset(px, py + r * 1.1f),
                    strokeWidth = 1.1f * density,
                    cap = StrokeCap.Round
                )
            }

            MovieParticleType.CHRONO_RINGS -> {
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.78f),
                    radius = r * 1.35f,
                    center = Offset(px, py),
                    style = Stroke(width = 1.2f * density)
                )
            }

            MovieParticleType.ROYAL_GOLD_DUST -> {
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.85f),
                    radius = r * 0.85f,
                    center = Offset(px, py)
                )
                drawCircle(
                    color = accent.copy(alpha = alpha * 0.35f),
                    radius = r * 1.85f,
                    center = Offset(px, py)
                )
            }
        }
    }
}
