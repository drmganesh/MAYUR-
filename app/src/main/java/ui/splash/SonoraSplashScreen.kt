package ui.splash

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SonoraSplashPhase {
    DARK_INTRO,
    LOGO_REVEAL,
    AUDIO_WAVE,
    BRAND_REVEAL,
    TRANSITION_HOME,
    COMPLETED
}

private val AmoledBlack = Color(0xFF000000)
private val DeepMidnightTint = Color(0xFF080E14)
private val BrandIvory = Color(0xFFFFF6DE)
private val BrandWarmGold = Color(0xFFE5CA94)

fun isSystemReduceMotionActive(context: Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        )
        scale == 0f
    }.getOrDefault(false)
}

fun isBatterySaverActive(context: Context): Boolean {
    return runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    }.getOrDefault(false)
}

fun isLowRamDevice(context: Context): Boolean {
    return runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }.getOrDefault(false)
}

@Stable
private class SonoraSplashAnimationState(reducedMotion: Boolean) {
    val overlayAlpha = Animatable(1f)
    val overlayScale = Animatable(1f)
    val ambientGlowAlpha = Animatable(if (reducedMotion) 0.45f else 0f)
    val logoScale = Animatable(if (reducedMotion) 1f else 0.88f)
    val logoAlpha = Animatable(if (reducedMotion) 1f else 0f)
    val ringExpansion = Animatable(0f)
    val lightSweep = Animatable(-0.35f)
    val waveAlpha = Animatable(0f)
    val waveAmplitude = Animatable(0.15f)
    val waveTravel = Animatable(0f)
    val brandAlpha = Animatable(if (reducedMotion) 1f else 0f)
    val brandSlideProgress = Animatable(if (reducedMotion) 0f else 1f)
    val creditAlpha = Animatable(if (reducedMotion) 1f else 0f)
    val creditSlideProgress = Animatable(if (reducedMotion) 0f else 1f)
}

/**
 * Fluid, GPU-accelerated 5-phase cinematic MAYUR launch sequence (~1.48s total; ~0.40s under
 * Reduce Motion or Battery Saver) that sits non-blockingly over the live Home screen.
 *
 * Performance characteristics:
 * - Zero main-thread image decoding on Frame 1: observes [SplashLogoPreloader.logoFlow] decoded
 *   on Dispatchers.IO without acquiring a blocking lock on the UI thread.
 * - Zero per-frame Compose recompositions: every [Animatable] value is read exclusively inside
 *   [Modifier.graphicsLayer] or [Modifier.drawWithCache] draw lambdas.
 * - Zero mid-animation composition stalls: [onPrepareHomeContent] is deferred until the quiet
 *   brand hold window after active logo/wave/brand animations settle, so Home composition never
 *   drops frames during active intro motion.
 * - Respects System Reduce Motion, App Reduce Animations, Battery Saver, and Low-RAM devices.
 */
@Composable
fun SonoraSplashScreen(
    appReduceAnimations: Boolean,
    onAnimationFinished: () -> Unit,
    onPrepareHomeContent: () -> Unit = {},
    onTransitionToHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val lowRam = remember(context) { isLowRamDevice(context) }
    val reducedMotion = remember(context, appReduceAnimations) {
        appReduceAnimations || isSystemReduceMotionActive(context) || isBatterySaverActive(context)
    }
    // Never block Frame 1 on IO decodeLock: start from warm cache if ready and observe async preload.
    val preloadedLogo by SplashLogoPreloader.logoFlow.collectAsState()
    val logoBitmap = preloadedLogo ?: remember(context) { SplashLogoPreloader.peekCached() }
    LaunchedEffect(context) {
        if (SplashLogoPreloader.peekCached() == null) {
            SplashLogoPreloader.preloadAsync(context)
        }
    }

    val backgroundBrush = remember {
        Brush.radialGradient(colors = listOf(DeepMidnightTint, AmoledBlack))
    }

    val latestOnFinished by rememberUpdatedState(onAnimationFinished)
    val latestOnPrepareHome by rememberUpdatedState(onPrepareHomeContent)
    val latestOnTransitionHome by rememberUpdatedState(onTransitionToHome)

    var completed by remember { mutableStateOf(false) }
    val animState = remember(reducedMotion) { SonoraSplashAnimationState(reducedMotion) }

    val brandSlideOffsetPx = remember(density) { with(density) { 14.dp.toPx() } }
    val creditSlideOffsetPx = remember(density) { with(density) { 10.dp.toPx() } }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            latestOnPrepareHome()
            delay(220L)
            latestOnTransitionHome()
            animState.overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
            )
            completed = true
            latestOnFinished()
            return@LaunchedEffect
        }

        // Phase 1: Immediate Dark Intro + warm golden aura + baseline wave (0 -> 90ms)
        val glowJob = launch {
            animState.ambientGlowAlpha.animateTo(
                targetValue = 0.65f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
        val baselineWaveJob = launch {
            animState.waveAlpha.animateTo(
                targetValue = 0.45f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
            )
        }
        delay(90L)

        // Phase 2: Official MAYUR Logo Reveal + resonance ring + light sweep (90 -> 350ms)
        launch {
            animState.logoAlpha.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        launch {
            animState.logoScale.animateTo(1f, tween(durationMillis = 460, easing = FastOutSlowInEasing))
        }
        launch {
            delay(90L)
            animState.ringExpansion.animateTo(1f, tween(durationMillis = 720, easing = FastOutSlowInEasing))
        }
        if (!lowRam) {
            launch {
                delay(120L)
                animState.lightSweep.animateTo(1.35f, tween(durationMillis = 540, easing = FastOutSlowInEasing))
            }
        }
        delay(260L)

        // Phase 3: Smooth Left-to-Right Audio Wave Animation (350 -> 610ms)
        launch {
            animState.waveAlpha.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
        launch {
            animState.waveAmplitude.animateTo(1f, tween(durationMillis = 340, easing = FastOutSlowInEasing))
        }
        launch {
            animState.waveTravel.animateTo(1f, tween(durationMillis = 760, easing = LinearEasing))
        }
        delay(260L)

        // Phase 4: Brand Reveal ("MAYUR" + "Where Sound Becomes Art." + Credit) via pure GPU transforms (610 -> 1220ms)
        val brandAlphaJob = launch {
            animState.brandAlpha.animateTo(1f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
        }
        val brandSlideJob = launch {
            animState.brandSlideProgress.animateTo(0f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        delay(140L)
        val creditAlphaJob = launch {
            animState.creditAlpha.animateTo(1f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
        }
        val creditSlideJob = launch {
            animState.creditSlideProgress.animateTo(0f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        }
        brandAlphaJob.join()
        brandSlideJob.join()
        creditAlphaJob.join()
        creditSlideJob.join()

        // Quiet brand hold window: mount Home underneath AFTER active intro motion has settled
        // so Home tree composition cannot cause dropped frames during the logo/wave reveal.
        latestOnPrepareHome()
        delay(180L)

        // Phase 5: Crisp GPU-only fade directly into prepared Home screen (1220 -> 1480ms)
        glowJob.cancel()
        baselineWaveJob.cancel()
        latestOnTransitionHome()
        val fadeJob = launch {
            animState.overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }
        val scaleJob = if (!lowRam) {
            launch {
                animState.overlayScale.animateTo(
                    targetValue = 1.028f,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                )
            }
        } else {
            null
        }
        fadeJob.join()
        scaleJob?.join()

        completed = true
        latestOnFinished()
    }

    if (completed) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = animState.overlayAlpha.value
                if (!lowRam) {
                    val scale = animState.overlayScale.value
                    scaleX = scale
                    scaleY = scale
                }
            }
            .background(backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("sonora_splash_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.weight(1f))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                SonoraLogoAnimation(
                    logoScaleProvider = { animState.logoScale.value },
                    logoAlphaProvider = { animState.logoAlpha.value },
                    ambientGlowAlphaProvider = { animState.ambientGlowAlpha.value },
                    ringExpansionProvider = { animState.ringExpansion.value },
                    lightSweepProvider = { animState.lightSweep.value },
                    logoBitmap = logoBitmap,
                    reducedMotion = reducedMotion,
                    lowRamDevice = lowRam
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (!reducedMotion) {
                    SonoraWaveAnimation(
                        visibilityAlphaProvider = { animState.waveAlpha.value },
                        amplitudeProgressProvider = { animState.waveAmplitude.value },
                        travelProgressProvider = { animState.waveTravel.value },
                        barCount = if (lowRam) 15 else 23
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                } else {
                    Spacer(modifier = Modifier.height(14.dp))
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        alpha = animState.brandAlpha.value
                        val slide = animState.brandSlideProgress.value
                        translationY = slide * brandSlideOffsetPx
                        // Smooth subtle horizontal tightening without per-frame text relayout
                        scaleX = 1f + (0.045f * slide)
                    }
                ) {
                    Text(
                        text = stringResource(id = R.string.app_name),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 30.sp,
                        letterSpacing = 4.4.sp,
                        color = BrandIvory,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("sonora_splash_brand_title")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(id = R.string.splash_brand_tagline),
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        letterSpacing = 0.6.sp,
                        color = BrandWarmGold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("sonora_splash_brand_subtitle")
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Subtle, minimal developer attribution anchored responsively near bottom safe area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = animState.creditAlpha.value
                            translationY = animState.creditSlideProgress.value * creditSlideOffsetPx
                        }
                        .testTag("splash_developer_credit")
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(1.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(BrandWarmGold.copy(alpha = 0.36f))
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(id = R.string.developer_credit_label),
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = BrandWarmGold.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("splash_developer_label")
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(id = R.string.developer_credit_name),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        letterSpacing = 0.8.sp,
                        color = BrandIvory.copy(alpha = 0.94f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("splash_developer_name")
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(id = R.string.developer_credit_qualification),
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.5.sp,
                        letterSpacing = 0.4.sp,
                        color = BrandWarmGold.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("splash_developer_qualification")
                    )
                }
            }
        }
    }
}
