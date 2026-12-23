package ui.recap

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import data.recap.Recap2026Exporter
import data.recap.RecapExportEngine
import domain.recap.Recap2026CardType
import domain.recap.Recap2026ExportState
import domain.recap.Recap2026Slide
import domain.recap.Recap2026UiState
import domain.recap.RecapSongStat
import domain.recap.formatRecapDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

private const val STORY_AUTO_ADVANCE_MS = 6_800L
private const val STORY_PROGRESS_TICK_MS = 60L

/**
 * Full-screen interactive MAYUR 2026 Music Recap Story experience.
 *
 * - Opens with a short, immediately skippable cinematic introduction (`Recap2026OpeningScene`).
 * - Navigates across up to 10 editorial story chapters via horizontal swipe, left/right tap zones,
 *   clickable progress segments, or previous/next controls.
 * - Pause/Resume stops both the story progress timer and continuous ambient background motion.
 * - Transitions from Finale into the dedicated `Recap2026FinalSharingScreen`.
 * - Never auto-plays music on open; playback starts strictly when the user taps a track.
 * - Keeps `exportEngineOverride` and `startAtStory` optional for full backwards compatibility.
 */
@Composable
fun Recap2026StoryScreen(
    uiState: Recap2026UiState,
    reduceAnimations: Boolean,
    isAudioPlaying: Boolean,
    activeSongTitle: String?,
    activeSongArtist: String?,
    playlistSaved: Boolean,
    statusMessage: String?,
    onPlaySong: (RecapSongStat) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSavePlaylist: () -> Unit,
    onClearStatusMessage: () -> Unit,
    onMarkCompleted: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    exportEngineOverride: RecapExportEngine? = null,
    startAtStory: Boolean = false
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val exporter = remember(context, exportEngineOverride) {
        exportEngineOverride ?: Recap2026Exporter(context)
    }

    var showShareSheet by remember { mutableStateOf(false) }
    var shareCardType by remember { mutableStateOf(Recap2026CardType.SUMMARY) }
    var shareVideoMode by remember { mutableStateOf(false) }
    var showFinalSharing by remember { mutableStateOf(false) }
    var exportState by remember { mutableStateOf<Recap2026ExportState>(Recap2026ExportState.Idle) }
    var activeExportJob by remember { mutableStateOf<Job?>(null) }
    val cancelFlag = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose {
            cancelFlag.set(true)
            activeExportJob?.cancel()
        }
    }

    BackHandler(enabled = !showShareSheet && !showFinalSharing) { onBack() }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(3_200L)
            onClearStatusMessage()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070A12))
            .testTag("recap_2026_story_screen")
    ) {
        when (uiState) {
            Recap2026UiState.Loading -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = Color(0xFFFFC857))
                    Text("Building your 2026 story locally…", fontFamily = PlusJakartaFontFamily, color = Color.White)
                }
            }

            is Recap2026UiState.NotEligible -> {
                RecapEmptyState(
                    title = "Not Enough 2026 Data Yet",
                    message = "${uiState.reason}\nRecorded so far: ${formatRecapDuration(uiState.recordedDurationMs)}.",
                    onBack = onBack
                )
            }

            is Recap2026UiState.Error -> {
                RecapEmptyState(
                    title = "Couldn't Load 2026 Recap",
                    message = uiState.message,
                    onBack = onBack
                )
            }

            is Recap2026UiState.Ready -> {
                val snapshot = uiState.snapshot
                val slides = remember(snapshot) { snapshot.availableSlides }
                var showOpening by remember(snapshot.signature) { mutableStateOf(!startAtStory) }
                var currentIndex by remember(snapshot.signature) { mutableIntStateOf(0) }
                var isPaused by remember(snapshot.signature) { mutableStateOf(false) }
                var segmentProgress by remember(currentIndex, snapshot.signature) { mutableFloatStateOf(0f) }

                val safeIndex = currentIndex.coerceIn(0, slides.lastIndex.coerceAtLeast(0))
                val activeSlide = slides[safeIndex]
                val accent = Color(snapshot.visualIdentity.accentColorArgb)
                val textPrimary = Color(snapshot.visualIdentity.textPrimaryArgb)
                val textSecondary = Color(snapshot.visualIdentity.textSecondaryArgb)

                val navigateToSlide: (Int) -> Unit = { target ->
                    val clamped = target.coerceIn(0, slides.lastIndex.coerceAtLeast(0))
                    if (clamped != currentIndex) {
                        currentIndex = clamped
                        segmentProgress = 0f
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }

                // Mark recap completed once the user reaches the Finale slide
                LaunchedEffect(safeIndex, slides.size, showOpening) {
                    if (!showOpening && safeIndex == slides.lastIndex) {
                        onMarkCompleted()
                    }
                }

                // Auto-advance timer (halted when opening, paused, reduced motion, on finale, or overlay open)
                LaunchedEffect(
                    safeIndex,
                    isPaused,
                    showOpening,
                    showShareSheet,
                    showFinalSharing,
                    reduceAnimations
                ) {
                    if (
                        showOpening ||
                        isPaused ||
                        showShareSheet ||
                        showFinalSharing ||
                        reduceAnimations ||
                        safeIndex >= slides.lastIndex
                    ) {
                        return@LaunchedEffect
                    }
                    val startFraction = segmentProgress.coerceIn(0f, 0.99f)
                    val remainingMs = ((1f - startFraction) * STORY_AUTO_ADVANCE_MS).toLong().coerceAtLeast(100L)
                    var elapsed = 0L
                    while (elapsed < remainingMs) {
                        delay(STORY_PROGRESS_TICK_MS)
                        elapsed += STORY_PROGRESS_TICK_MS
                        segmentProgress = (startFraction + (elapsed.toFloat() / STORY_AUTO_ADVANCE_MS)).coerceIn(0f, 1f)
                    }
                    navigateToSlide(safeIndex + 1)
                }

                // Dynamic atmospheric background matching active slide
                val slideArtwork = remember(activeSlide, snapshot, showOpening) {
                    if (showOpening) {
                        snapshot.mostPlayedSong?.artworkUrl ?: snapshot.mostListenedArtist?.artworkUrl
                    } else {
                        when (activeSlide) {
                            Recap2026Slide.NUMBER_ONE_SONG -> snapshot.mostPlayedSong?.artworkUrl
                            Recap2026Slide.FAVOURITE_ARTIST -> snapshot.mostListenedArtist?.artworkUrl
                            Recap2026Slide.TOP_SONGS -> snapshot.topSongs.firstOrNull()?.artworkUrl
                            Recap2026Slide.MUSICAL_MOMENTS -> snapshot.mostReplayedSong?.artworkUrl
                                ?: snapshot.favouriteAlbum?.artworkUrl
                            else -> snapshot.mostPlayedSong?.artworkUrl
                                ?: snapshot.mostListenedArtist?.artworkUrl
                                ?: snapshot.favouriteAlbum?.artworkUrl
                        }
                    }
                }

                Recap2026BackgroundCanvas(
                    identity = snapshot.visualIdentity,
                    artworkUrl = slideArtwork,
                    slideIndex = if (showOpening) 0 else safeIndex,
                    reduceAnimations = reduceAnimations,
                    isPaused = isPaused || showShareSheet || showFinalSharing
                )

                if (showOpening) {
                    Recap2026OpeningScene(
                        snapshot = snapshot,
                        reduceAnimations = reduceAnimations,
                        onBeginStory = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showOpening = false
                        },
                        onSkip = { showOpening = false }
                    )
                } else if (showFinalSharing) {
                    Recap2026FinalSharingScreen(
                        snapshot = snapshot,
                        slides = slides,
                        playlistSaved = playlistSaved,
                        reduceAnimations = reduceAnimations,
                        onShareCard = { cardType ->
                            shareCardType = cardType
                            shareVideoMode = false
                            exportState = Recap2026ExportState.Idle
                            showShareSheet = true
                        },
                        onOpenVideoExport = {
                            shareCardType = Recap2026CardType.SUMMARY
                            shareVideoMode = true
                            exportState = Recap2026ExportState.Idle
                            showShareSheet = true
                        },
                        onPlaySong = onPlaySong,
                        onSavePlaylist = onSavePlaylist,
                        onRevisitFromStart = {
                            showFinalSharing = false
                            isPaused = false
                            segmentProgress = 0f
                            currentIndex = 0
                            showOpening = true
                        },
                        onJumpToSlide = { idx ->
                            showFinalSharing = false
                            navigateToSlide(idx)
                        },
                        onBack = { showFinalSharing = false }
                    )
                } else {
                    var swipeAccumulator by remember { mutableFloatStateOf(0f) }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .pointerInput(slides.size) {
                                detectHorizontalDragGestures(
                                    onDragStart = { swipeAccumulator = 0f },
                                    onHorizontalDrag = { _, delta -> swipeAccumulator += delta },
                                    onDragEnd = {
                                        if (swipeAccumulator < -80f && safeIndex < slides.lastIndex) {
                                            navigateToSlide(safeIndex + 1)
                                        } else if (swipeAccumulator > 80f && safeIndex > 0) {
                                            navigateToSlide(safeIndex - 1)
                                        }
                                        swipeAccumulator = 0f
                                    }
                                )
                            }
                    ) {
                        // Interactive Segmented Progress Indicator (jump-to-story)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            slides.forEachIndexed { idx, slide ->
                                val barFill = when {
                                    idx < safeIndex -> 1f
                                    idx == safeIndex && (reduceAnimations || safeIndex == slides.lastIndex) -> 1f
                                    idx == safeIndex -> segmentProgress.coerceIn(0.06f, 1f)
                                    else -> 0f
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 24.dp)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { navigateToSlide(idx) }
                                        )
                                        .semantics {
                                            contentDescription = "Jump to chapter ${slide.chapterNumber}: ${slide.title}"
                                        }
                                        .testTag("recap_progress_segment_$idx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.5.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color.White.copy(alpha = 0.22f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(barFill)
                                                .background(if (idx < safeIndex) accent else textPrimary)
                                        )
                                    }
                                }
                            }
                        }

                        // Header Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("recap_close_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close 2026 Recap", tint = textPrimary)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = activeSlide.title,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Story ${activeSlide.chapterNumber} • ${safeIndex + 1} / ${slides.size}",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = textSecondary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { isPaused = !isPaused },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("recap_pause_resume_button")
                                ) {
                                    Icon(
                                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                        contentDescription = if (isPaused) "Resume story" else "Pause story",
                                        tint = textPrimary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        shareCardType = Recap2026CardType.SUMMARY
                                        shareVideoMode = false
                                        exportState = Recap2026ExportState.Idle
                                        showShareSheet = true
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("recap_header_share_button")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share recap", tint = accent)
                                }
                            }
                        }

                        // Slide Body with subtle left/right edge tap zones
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            AnimatedContent(
                                targetState = safeIndex,
                                transitionSpec = {
                                    if (reduceAnimations) {
                                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                    } else if (targetState > initialState) {
                                        (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                                            (slideOutHorizontally { -it / 4 } + fadeOut())
                                    } else {
                                        (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                                            (slideOutHorizontally { it / 4 } + fadeOut())
                                    }
                                },
                                label = "recap_slide_transition"
                            ) { index ->
                                Recap2026SlideContent(
                                    slide = slides[index],
                                    snapshot = snapshot,
                                    reduceAnimations = reduceAnimations,
                                    playlistSaved = playlistSaved,
                                    onPlaySong = onPlaySong,
                                    onSavePlaylist = onSavePlaylist,
                                    onShareCard = { cardType ->
                                        shareCardType = cardType
                                        shareVideoMode = false
                                        exportState = Recap2026ExportState.Idle
                                        showShareSheet = true
                                    },
                                    onOpenFinalSharing = {
                                        onMarkCompleted()
                                        showFinalSharing = true
                                    }
                                )
                            }

                            // Narrow edge tap zones keep inner buttons and scroll areas fully interactive
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .fillMaxWidth(0.10f)
                                    .clickable(
                                        enabled = safeIndex > 0,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { navigateToSlide(safeIndex - 1) }
                                    )
                                    .testTag("recap_tap_zone_left")
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .fillMaxWidth(0.10f)
                                    .clickable(
                                        enabled = safeIndex < slides.lastIndex,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { navigateToSlide(safeIndex + 1) }
                                    )
                                    .testTag("recap_tap_zone_right")
                            )
                        }

                        // Transient status pill (e.g., Playlist saved / Track unavailable)
                        statusMessage?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xE6131926),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(horizontal = 20.dp, vertical = 4.dp)
                                    .testTag("recap_status_banner")
                            ) {
                                Text(
                                    text = msg,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }

                        // Optional Mini Playback Bar (shown only when user has an active song; never auto-plays)
                        if (!activeSongTitle.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xCC0D121E),
                                border = BorderStroke(0.8.dp, accent.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            activeSongTitle,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            activeSongArtist.orEmpty(),
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.sp,
                                            color = textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = onTogglePlayPause,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isAudioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isAudioPlaying) "Pause" else "Play",
                                            tint = accent
                                        )
                                    }
                                }
                            }
                        }

                        // Bottom Story Navigation Controls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { if (safeIndex > 0) navigateToSlide(safeIndex - 1) },
                                enabled = safeIndex > 0,
                                shape = CircleShape,
                                color = if (safeIndex > 0) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("recap_prev_slide_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Previous slide",
                                        tint = if (safeIndex > 0) textPrimary else textSecondary.copy(alpha = 0.35f)
                                    )
                                }
                            }

                            Text(
                                text = when {
                                    isPaused -> "Paused"
                                    safeIndex == slides.lastIndex -> "Tap next to share"
                                    else -> "Tap or swipe"
                                },
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.sp,
                                color = textSecondary
                            )

                            Surface(
                                onClick = {
                                    if (safeIndex < slides.lastIndex) {
                                        navigateToSlide(safeIndex + 1)
                                    } else {
                                        onMarkCompleted()
                                        showFinalSharing = true
                                    }
                                },
                                shape = CircleShape,
                                color = accent,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("recap_next_slide_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (safeIndex == slides.lastIndex) Icons.Rounded.Share else Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = if (safeIndex == slides.lastIndex) "Open sharing screen" else "Next slide",
                                        tint = Color(0xFF0E1016)
                                    )
                                }
                            }
                        }
                    }
                }

                if (showShareSheet) {
                    Recap2026ShareSheet(
                        snapshot = snapshot,
                        exportState = exportState,
                        initialCardType = shareCardType,
                        initialVideoMode = shareVideoMode,
                        reduceAnimations = reduceAnimations,
                        onExportCard = { cardType, aspectRatio ->
                            cancelFlag.set(false)
                            activeExportJob?.cancel()
                            activeExportJob = scope.launch {
                                exporter.exportCardImage(
                                    snapshot = snapshot,
                                    cardType = cardType,
                                    aspectRatio = aspectRatio,
                                    isCancelled = cancelFlag,
                                    onState = { exportState = it }
                                )
                            }
                        },
                        onExportVideo = { config ->
                            cancelFlag.set(false)
                            activeExportJob?.cancel()
                            activeExportJob = scope.launch {
                                exporter.exportRecapVideo(
                                    snapshot = snapshot,
                                    config = config,
                                    isCancelled = cancelFlag,
                                    onState = { exportState = it }
                                )
                            }
                        },
                        onCancelExport = {
                            cancelFlag.set(true)
                            activeExportJob?.cancel()
                            exportState = Recap2026ExportState.Cancelled
                        },
                        onShareResult = { uriString, mimeType ->
                            val caption = "My MAYUR 2026 Music Recap: ${formatRecapDuration(snapshot.totalListeningMs)}, ${snapshot.totalTracksPlayed} plays, ${snapshot.personality.title}."
                            val intent = exporter.buildShareIntent(Uri.parse(uriString), mimeType, caption)
                            runCatching { context.startActivity(intent) }
                        },
                        onResetExportState = { exportState = Recap2026ExportState.Idle },
                        onDismiss = { showShareSheet = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecapEmptyState(
    title: String,
    message: String,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFFFFC857), modifier = Modifier.size(48.dp))
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            title,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            message,
            fontFamily = PlusJakartaFontFamily,
            fontSize = 13.5.sp,
            color = Color(0xFFC5CEE0),
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(22.dp))
        Surface(
            onClick = onBack,
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFFFFC857),
            modifier = Modifier.height(48.dp)
        ) {
            Box(modifier = Modifier.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                Text("Go Back", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = Color(0xFF0E1016))
            }
        }
    }
}
