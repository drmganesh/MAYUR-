package ui.celebration

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.model.Song
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.celebration.NewYear2027Policy
import kotlinx.coroutines.delay
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.sin

/**
 * Home screen New Year 2027 Hero Banner with generated champagne-gold artwork,
 * glowing 2027 typography, live foreground-only local-time countdown (which cleanly
 * transitions into the Happy New Year 2027 greeting at midnight), and optional
 * quick-play trigger for the user's New Year 2027 soundtrack when songs are available.
 */
@Composable
fun NewYear2027HomeBanner(
    state: NewYear2027RuntimeState,
    screenVisible: Boolean,
    availableTracksCount: Int,
    onOpenGreetingCard: () -> Unit,
    onPlayNewYearMix: (() -> Unit)? = null,
    onPhaseBoundaryCrossed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (!state.isSeasonalVisualActive) return

    val lifecycleOwner = LocalLifecycleOwner.current
    var isStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastPhase by remember { mutableStateOf(state.phase) }

    // Foreground-only 1-second ticker strictly while the Home banner is visible & countdown is active.
    // Never runs in the background.
    val shouldTick = screenVisible && isStarted && (state.shouldShowCountdown || state.phase.showCountdown)
    LaunchedEffect(shouldTick, state.phase) {
        nowEpochMs = System.currentTimeMillis()
        while (shouldTick) {
            val zone = ZoneId.systemDefault()
            val livePhase = NewYear2027Policy.phaseFor(nowEpochMs, zone)
            if (livePhase != lastPhase) {
                lastPhase = livePhase
                onPhaseBoundaryCrossed()
            }
            if (!livePhase.showCountdown) break
            delay(1_000L)
            nowEpochMs = System.currentTimeMillis()
        }
    }

    val zone = remember { ZoneId.systemDefault() }
    val livePhase = state.phase
    val countdown = remember(nowEpochMs, livePhase) {
        NewYear2027Policy.countdownToNewYear(nowEpochMs, zone)
    }

    val sparklePhase = if (state.isDecorativeMotionEnabled && isStarted && screenVisible) {
        val infinite = rememberInfiniteTransition(label = "ny2027_banner_sparkle")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6_500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ny2027_banner_phase"
        )
        p
    } else {
        0.3f
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_newyear_2027_banner)
    } else {
        null
    }

    val badgeText = when (livePhase) {
        NewYear2027Policy.Phase.PREPARATION -> "NEW YEAR 2027 EDITION"
        NewYear2027Policy.Phase.EVE_CELEBRATION -> "NEW YEAR'S EVE • 2027"
        NewYear2027Policy.Phase.NEW_YEAR_DAY_24H -> "01 • 01 • 2027"
        NewYear2027Policy.Phase.INACTIVE -> "NEW YEAR 2027"
    }

    val headline = when (livePhase) {
        NewYear2027Policy.Phase.PREPARATION -> "Welcome to 2027"
        NewYear2027Policy.Phase.EVE_CELEBRATION -> "Midnight Awaits"
        NewYear2027Policy.Phase.NEW_YEAR_DAY_24H -> "Happy New Year 2027"
        NewYear2027Policy.Phase.INACTIVE -> "Happy New Year 2027"
    }

    val subtitle = when (livePhase) {
        NewYear2027Policy.Phase.PREPARATION -> "A warm champagne season of music & new beginnings."
        NewYear2027Policy.Phase.EVE_CELEBRATION -> "Queue your favorite tracks as the clock turns to 2027."
        NewYear2027Policy.Phase.NEW_YEAR_DAY_24H -> NewYear2027Policy.MESSAGE
        NewYear2027Policy.Phase.INACTIVE -> ""
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = NewYear2027Palette.MidnightNavy,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    NewYear2027Palette.ChampagneGold.copy(alpha = 0.65f),
                    NewYear2027Palette.SilverAccent.copy(alpha = 0.28f),
                    NewYear2027Palette.WarmGold.copy(alpha = 0.55f)
                )
            )
        ),
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(enabled = livePhase.isGreetingCardWindow) { onOpenGreetingCard() }
            .testTag("ny2027_home_banner")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 168.dp)
        ) {
            // Generated luxury midnight-gold artwork
            AsyncImage(
                model = R.drawable.img_newyear_2027_banner,
                contentDescription = "New Year 2027 champagne gold celebration artwork",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )

            // Editorial scrim keeping left-aligned copy razor-sharp
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to NewYear2027Palette.MidnightObsidian.copy(alpha = 0.90f),
                            0.55f to NewYear2027Palette.MidnightNavy.copy(alpha = 0.72f),
                            1.0f to NewYear2027Palette.MidnightObsidian.copy(alpha = 0.28f)
                        )
                    )
            )

            // Subtle animated golden bokeh glints
            Canvas(modifier = Modifier.matchParentSize()) {
                val twoPi = 2f * PI.toFloat()
                val glints = listOf(
                    Triple(0.76f, 0.22f, 2.2f),
                    Triple(0.88f, 0.42f, 1.8f),
                    Triple(0.68f, 0.68f, 1.6f),
                    Triple(0.92f, 0.74f, 2.4f),
                    Triple(0.81f, 0.14f, 1.4f)
                )
                glints.forEachIndexed { idx, (xf, yf, rdp) ->
                    val tw = 0.35f + 0.65f * ((sin(sparklePhase * twoPi + idx * 1.4f) + 1f) * 0.5f)
                    drawCircle(
                        color = NewYear2027Palette.BrightGold.copy(alpha = tw * 0.75f),
                        radius = rdp.dp.toPx(),
                        center = Offset(size.width * xf, size.height * yf)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Top seasonal indicator + glowing 2027 badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = NewYear2027Palette.DeepGoldContainer.copy(alpha = 0.85f),
                        border = BorderStroke(0.75.dp, NewYear2027Palette.ChampagneGold.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (livePhase.isGreetingCardWindow) {
                                    Icons.Rounded.Celebration
                                } else {
                                    Icons.Rounded.AutoAwesome
                                },
                                contentDescription = null,
                                tint = NewYear2027Palette.BrightGold,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = badgeText,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                letterSpacing = 1.0.sp,
                                color = NewYear2027Palette.SoftChampagne,
                                maxLines = 1
                            )
                        }
                    }

                    Text(
                        text = "2027",
                        style = TextStyle(
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 26.sp,
                            letterSpacing = 1.4.sp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    NewYear2027Palette.WarmIvory,
                                    NewYear2027Palette.ChampagneGold,
                                    NewYear2027Palette.WarmGold
                                )
                            )
                        )
                    )
                }

                // Headline & warm message
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = headline,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = NewYear2027Palette.WarmIvory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = NewYear2027Palette.SilverAccent.copy(alpha = 0.92f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Countdown (pre-New-Year only) transitions smoothly into Greeting Card CTA on 1 Jan 2027
                AnimatedContent(
                    targetState = livePhase.isGreetingCardWindow,
                    transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(240)) },
                    label = "ny2027_banner_action_swap"
                ) { isNewYearDay ->
                    if (!isNewYearDay && state.shouldShowCountdown && !countdown.isComplete) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ny2027_countdown_row"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CountdownUnitTile(value = countdown.days.toString().padStart(2, '0'), unit = "DAYS")
                            CountdownUnitTile(value = countdown.hours.toString().padStart(2, '0'), unit = "HRS")
                            CountdownUnitTile(value = countdown.minutes.toString().padStart(2, '0'), unit = "MIN")
                            CountdownUnitTile(value = countdown.seconds.toString().padStart(2, '0'), unit = "SEC")
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (livePhase.isGreetingCardWindow) {
                                Button(
                                    onClick = onOpenGreetingCard,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NewYear2027Palette.ChampagneGold,
                                        contentColor = NewYear2027Palette.OnGoldInk
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("ny2027_open_greeting_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Celebration,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Open Greeting Card",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                            if (availableTracksCount > 0 && onPlayNewYearMix != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = NewYear2027Palette.MidnightElevated.copy(alpha = 0.90f),
                                    border = BorderStroke(0.75.dp, NewYear2027Palette.ChampagneGold.copy(alpha = 0.50f)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onPlayNewYearMix() }
                                        .testTag("ny2027_play_mix_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play New Year 2027 Soundtrack",
                                            tint = NewYear2027Palette.BrightGold,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "2027 Mix ($availableTracksCount)",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = NewYear2027Palette.SoftChampagne
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownUnitTile(
    value: String,
    unit: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NewYear2027Palette.MidnightObsidian.copy(alpha = 0.72f),
        border = BorderStroke(0.75.dp, NewYear2027Palette.ChampagneGold.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
                color = NewYear2027Palette.BrightGold
            )
            Text(
                text = unit,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 8.5.sp,
                letterSpacing = 0.9.sp,
                color = NewYear2027Palette.SilverAccent.copy(alpha = 0.85f)
            )
        }
    }
}

/**
 * Helper choosing a real New Year 2027 soundtrack from the user's actual library
 * (never fabricates fake songs): prioritizes recently played, favorites, then all songs.
 */
fun selectNewYear2027Soundtrack(
    recentlyPlayed: List<Song>,
    favorites: List<Song>,
    allSongs: List<Song>,
    maxCount: Int = 25
): List<Song> {
    val combined = LinkedHashMap<Long, Song>()
    (recentlyPlayed + favorites + allSongs).forEach { song ->
        if (combined.size < maxCount && !combined.containsKey(song.id)) {
            combined[song.id] = song
        }
    }
    return combined.values.toList()
}
