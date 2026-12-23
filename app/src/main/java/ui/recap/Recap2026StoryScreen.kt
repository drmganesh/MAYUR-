package ui.recap

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import domain.recap.Recap2026Snapshot
import domain.recap.Recap2026UiState
import domain.recap.RecapSongStat
import domain.recap.formatRecapDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full-screen interactive MAYUR 2026 Music Recap Story experience.
 *
 * - Never auto-plays music on open; playback starts strictly when the user taps a track.
 * - Supports horizontal swipe, prev/next buttons, segmented progress indicators, and local 9:16 card/video export.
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
    exportEngineOverride: RecapExportEngine? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = remember(context, exportEngineOverride) {
        exportEngineOverride ?: Recap2026Exporter(context)
    }

    var showShareSheet by remember { mutableStateOf(false) }
    var shareCardType by remember { mutableStateOf(Recap2026CardType.SUMMARY) }
    var exportState by remember { mutableStateOf<Recap2026ExportState>(Recap2026ExportState.Idle) }
    var activeExportJob by remember { mutableStateOf<Job?>(null) }
    val cancelFlag = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose {
            cancelFlag.set(true)
            activeExportJob?.cancel()
        }
    }

    BackHandler(enabled = !showShareSheet) { onBack() }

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
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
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
                var currentIndex by remember(snapshot.signature) { mutableIntStateOf(0) }
                val safeIndex = currentIndex.coerceIn(0, slides.lastIndex.coerceAtLeast(0))
                val activeSlide = slides[safeIndex]
                val accent = Color(snapshot.visualIdentity.accentColorArgb)
                val textPrimary = Color(snapshot.visualIdentity.textPrimaryArgb)
                val textSecondary = Color(snapshot.visualIdentity.textSecondaryArgb)

                LaunchedEffect(safeIndex, slides.size) {
                    if (safeIndex == slides.lastIndex) {
                        onMarkCompleted()
                    }
                }

                // Dynamic atmospheric background matching active slide
                val slideArtwork = remember(activeSlide, snapshot) {
                    when (activeSlide) {
                        domain.recap.Recap2026Slide.TOP_ARTIST -> snapshot.mostListenedArtist?.artworkUrl
                        domain.recap.Recap2026Slide.TOP_ALBUM -> snapshot.favouriteAlbum?.artworkUrl
                        domain.recap.Recap2026Slide.BIGGEST_REPLAY -> snapshot.mostReplayedSong?.artworkUrl
                        else -> snapshot.mostPlayedSong?.artworkUrl ?: snapshot.favouriteAlbum?.artworkUrl
                    }
                }

                Recap2026BackgroundCanvas(
                    identity = snapshot.visualIdentity,
                    artworkUrl = slideArtwork,
                    slideIndex = safeIndex,
                    reduceAnimations = reduceAnimations
                )

                var swipeAccumulator by remember { mutableStateOf(0f) }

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
                                    if (swipeAccumulator < -80f && currentIndex < slides.lastIndex) {
                                        currentIndex += 1
                                    } else if (swipeAccumulator > 80f && currentIndex > 0) {
                                        currentIndex -= 1
                                    }
                                    swipeAccumulator = 0f
                                }
                            )
                        }
                ) {
                    // Top Progress Segments
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        slides.forEachIndexed { idx, _ ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        when {
                                            idx < safeIndex -> accent
                                            idx == safeIndex -> textPrimary
                                            else -> Color.White.copy(alpha = 0.22f)
                                        }
                                    )
                            )
                        }
                    }

                    // Header Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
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
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = activeSlide.title,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = textPrimary
                            )
                            Text(
                                text = "${safeIndex + 1} / ${slides.size}",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.sp,
                                color = textSecondary
                            )
                        }
                        IconButton(
                            onClick = {
                                shareCardType = Recap2026CardType.SUMMARY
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

                    // Slide Body
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = safeIndex,
                            transitionSpec = {
                                if (targetState > initialState) {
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
                                    exportState = Recap2026ExportState.Idle
                                    showShareSheet = true
                                }
                            )
                        }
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

                    // Optional Mini Playback Bar (shown when user has an active song; never auto-plays)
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
                                    Text(activeSongTitle, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(activeSongArtist.orEmpty(), fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            onClick = { if (currentIndex > 0) currentIndex -= 1 },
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
                            text = if (safeIndex == slides.lastIndex) "2026 Complete" else "Swipe or tap next",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            color = textSecondary
                        )

                        Surface(
                            onClick = {
                                if (currentIndex < slides.lastIndex) {
                                    currentIndex += 1
                                } else {
                                    onMarkCompleted()
                                    onBack()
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
                                    imageVector = if (safeIndex == slides.lastIndex) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = if (safeIndex == slides.lastIndex) "Finish recap" else "Next slide",
                                    tint = Color(0xFF0E1016)
                                )
                            }
                        }
                    }
                }

                if (showShareSheet) {
                    Recap2026ShareSheet(
                        snapshot = snapshot,
                        exportState = exportState,
                        initialCardType = shareCardType,
                        onExportCard = { cardType ->
                            cancelFlag.set(false)
                            activeExportJob?.cancel()
                            activeExportJob = scope.launch {
                                exporter.exportCardImage(
                                    snapshot = snapshot,
                                    cardType = cardType,
                                    isCancelled = cancelFlag,
                                    onState = { exportState = it }
                                )
                            }
                        },
                        onExportVideo = { is1080p ->
                            cancelFlag.set(false)
                            activeExportJob?.cancel()
                            activeExportJob = scope.launch {
                                exporter.exportRecapVideo(
                                    snapshot = snapshot,
                                    highQuality1080p = is1080p,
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
        Text(title, fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = Color.White, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(8.dp))
        Text(message, fontFamily = PlusJakartaFontFamily, fontSize = 13.5.sp, color = Color(0xFFC5CEE0), textAlign = TextAlign.Center, lineHeight = 20.sp)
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
