package ui.lyrics

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.PlaybackInfo
import com.example.model.Song
import com.example.ui.components.ArtworkAlbumView
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.lyrics.LyricWord
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsFontFamilyOption
import domain.lyrics.LyricsLoadState
import domain.lyrics.LyricsPlaybackInterpolator
import domain.lyrics.LyricsPreset
import domain.lyrics.LyricsSearchCandidate
import domain.lyrics.LyricsSourceOption
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsSyncEngine
import domain.lyrics.LyricsTimingState
import domain.lyrics.SyncedLyricLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ui.motion.LocalEffectiveMotionState
import ui.motion.rememberMotionAwareHaptic
import ui.theme.DynamicColorPalette
import ui.theme.EditorialColors
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.LocalReduceAnimations
import kotlin.math.abs

/**
 * Full-Screen Synchronized Lyrics Experience wired to [SonoraViewModel].
 */
@Composable
fun FullScreenLyricsScreen(
    viewModel: SonoraViewModel,
    onBack: () -> Unit,
    onRequestImportLrc: () -> Unit,
    modifier: Modifier = Modifier
) {
    val song by viewModel.currentSong.collectAsStateWithLifecycle()
    val playbackInfo by viewModel.playbackInfo.collectAsStateWithLifecycle()
    val lyricsPositionMs by viewModel.lyricsPositionMs.collectAsStateWithLifecycle()
    val loadState by viewModel.lyricsLoadState.collectAsStateWithLifecycle()
    val appearance by viewModel.lyricsAppearance.collectAsStateWithLifecycle()
    val timingState by viewModel.lyricsTimingState.collectAsStateWithLifecycle()
    val availableSources by viewModel.lyricsAvailableSources.collectAsStateWithLifecycle()
    val searchResults by viewModel.lyricsSearchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearchingLyrics.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.lyricsFeedbackMessage.collectAsStateWithLifecycle()

    val colors = LocalEditorialColors.current
    val palette = LocalDynamicColorPalette.current

    // Activate high-precision Media3 position polling while full-screen lyrics is visible
    DisposableEffect(Unit) {
        viewModel.setFullScreenLyricsVisible(true)
        onDispose {
            viewModel.setFullScreenLyricsVisible(false)
        }
    }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(3200L)
            viewModel.clearLyricsFeedback()
        }
    }

    val effectivePositionMs = if (playbackInfo.isPlaying) {
        lyricsPositionMs
    } else {
        playbackInfo.currentPositionMs
    }

    FullScreenLyricsContent(
        song = song,
        playbackInfo = playbackInfo,
        currentPositionMs = effectivePositionMs,
        loadState = loadState,
        appearance = appearance,
        timingState = timingState,
        availableSources = availableSources,
        searchResults = searchResults,
        isSearching = isSearching,
        feedbackMessage = feedbackMessage,
        colors = colors,
        palette = palette,
        onBack = onBack,
        onTogglePlayPause = { viewModel.togglePlayPause() },
        onPlayNext = { viewModel.playNext() },
        onPlayPrevious = { viewModel.playPrevious() },
        onSeekTo = { viewModel.seekTo(it) },
        onSeekToLyricLine = { viewModel.seekToLyricLine(it) },
        onSeekToLyricWord = { viewModel.seekToLyricWord(it) },
        onAdjustTimingDelta = { viewModel.adjustLyricsTimingOffset(it) },
        onSetTimingOffset = { viewModel.setLyricsTimingOffset(it) },
        onResetTimingOffset = { viewModel.resetLyricsTimingOffset() },
        onSaveGlobalTimingOffset = { viewModel.setGlobalLyricsTimingOffset(it) },
        onUseGlobalTimingOffset = { viewModel.applyGlobalOffsetToCurrentTrack() },
        onApplyPreset = { viewModel.applyLyricsPreset(it) },
        onUpdateAppearance = { viewModel.updateLyricsAppearance(it) },
        onSelectSource = { viewModel.selectLyricsSource(it) },
        onRefreshLyrics = { viewModel.refreshCurrentLyrics() },
        onRequestImportLrc = onRequestImportLrc,
        onSearchOnline = { q -> viewModel.searchOnlineLyrics(q) },
        onApplySearchCandidate = { viewModel.applyLyricsSearchCandidate(it) },
        onSaveEditedLyrics = { viewModel.saveEditedLyrics(it) },
        onSaveLyricsLocally = { viewModel.saveCurrentLyricsLocally() },
        onDismissFeedback = { viewModel.clearLyricsFeedback() },
        modifier = modifier
    )
}

/**
 * Stateless, testable Full-Screen Synchronized Lyrics Composable.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullScreenLyricsContent(
    song: Song?,
    playbackInfo: PlaybackInfo,
    currentPositionMs: Long,
    loadState: LyricsLoadState,
    appearance: LyricsAppearanceConfig,
    timingState: LyricsTimingState,
    availableSources: List<LyricsSourceOption>,
    searchResults: List<LyricsSearchCandidate>,
    isSearching: Boolean,
    feedbackMessage: String?,
    colors: EditorialColors,
    palette: DynamicColorPalette,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekToLyricLine: (SyncedLyricLine) -> Unit,
    onAdjustTimingDelta: (Long) -> Unit,
    onSetTimingOffset: (Long) -> Unit,
    onResetTimingOffset: () -> Unit,
    onSaveGlobalTimingOffset: (Long) -> Unit,
    onUseGlobalTimingOffset: () -> Unit,
    onApplyPreset: (LyricsPreset) -> Unit,
    onUpdateAppearance: ((LyricsAppearanceConfig) -> LyricsAppearanceConfig) -> Unit,
    onSelectSource: (LyricsSourceType) -> Unit,
    onRefreshLyrics: () -> Unit,
    onRequestImportLrc: () -> Unit,
    onSearchOnline: (String) -> Unit,
    onApplySearchCandidate: (LyricsSearchCandidate) -> Unit,
    onSaveEditedLyrics: (String) -> Unit,
    onSaveLyricsLocally: () -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier,
    onSeekToLyricWord: (LyricWord) -> Unit = { word -> onSeekTo(word.startTimeMs) }
) {
    val motionState = LocalEffectiveMotionState.current
    val reduceAnimations = LocalReduceAnimations.current || !motionState.animationsEnabled || appearance.reduceMotion
    val performHaptic = rememberMotionAwareHaptic()
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showTimingSheet by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var showStoryStudio by remember { mutableStateOf(false) }
    var localCopyToast by remember { mutableStateOf<String?>(null) }
    var showDoubleTapIndicator by remember { mutableStateOf(false) }

    // Selection mode for copying one or multiple lyric lines on long press
    val selectedLineIndices = remember(song?.id) { mutableStateListOf<Int>() }
    val isSelectionMode by remember { derivedStateOf { selectedLineIndices.isNotEmpty() } }

    BackHandler(enabled = isSelectionMode) {
        selectedLineIndices.clear()
    }
    BackHandler(enabled = !isSelectionMode && !showStoryStudio) {
        onBack()
    }

    LaunchedEffect(localCopyToast) {
        if (localCopyToast != null) {
            delay(2400L)
            localCopyToast = null
        }
    }

    LaunchedEffect(showDoubleTapIndicator) {
        if (showDoubleTapIndicator) {
            delay(650L)
            showDoubleTapIndicator = false
        }
    }

    // Dynamic album-art highlight accent with guaranteed legibility
    val dynamicAccent = remember(palette, colors, appearance.amoledDarkBackground) {
        if (colors.isDark || appearance.amoledDarkBackground) {
            lerp(palette.accent, Color.White, 0.24f)
        } else {
            colors.accentStrong
        }
    }
    val activeHighlightColor = if (appearance.useDynamicHighlightColor) {
        dynamicAccent
    } else {
        Color(appearance.customHighlightColorArgb)
    }

    val visual = appearance.visualConfig
    val isDarkStage = colors.isDark || appearance.amoledDarkBackground ||
        visual.backgroundMode == domain.lyrics.LyricsBackgroundMode.SOLID_COLOR ||
        visual.backgroundMode == domain.lyrics.LyricsBackgroundMode.GRADIENT
    val primaryTextColor = if (isDarkStage) Color(0xFFF7F8FC) else Color(0xFF14151B)
    val secondaryTextColor = if (isDarkStage) Color(0xFFD0D4E0) else Color(0xFF3E4250)
    val mutedLineColor = if (isDarkStage) Color(0xFFB7BDCE) else Color(0xFF53586B)
    val stageBaseColor = when {
        appearance.amoledDarkBackground -> Color(0xFF000000)
        visual.backgroundMode == domain.lyrics.LyricsBackgroundMode.SOLID_COLOR ||
            visual.backgroundMode == domain.lyrics.LyricsBackgroundMode.GRADIENT -> Color(visual.backgroundColorArgb)
        colors.isDark -> Color(0xFF090B10)
        else -> Color(0xFFF4F5FA)
    }

    val rawLoadedDocument = (loadState as? LyricsLoadState.Loaded)?.document
    // Guard against briefly displaying stale lyrics from a previous track during rapid switches
    val loadedDocument = rawLoadedDocument?.takeIf { doc ->
        song == null || doc.trackKey.contains(":${song.id}") || doc.title.equals(song.title, ignoreCase = true)
    }
    val lines = loadedDocument?.lines.orEmpty()
    val embeddedOffsetMs = loadedDocument?.embeddedOffsetMs ?: 0L
    val durationMs = playbackInfo.durationMs.coerceAtLeast(song?.durationMs ?: 0L)

    // Bounded frame-synced position interpolator inspired by am-lyrics (MPL-2.0).
    // Authoritative Media3 playback position drives every sample; stops instantly on pause/buffering/stall.
    val interpolator = remember { LyricsPlaybackInterpolator() }
    var displayPositionMs by remember(song?.id) { mutableLongStateOf(currentPositionMs) }
    val trackIdKey = song?.id?.toString()

    LaunchedEffect(trackIdKey, currentPositionMs, playbackInfo.isPlaying, playbackInfo.isBuffering) {
        if (!playbackInfo.isPlaying || playbackInfo.isBuffering) {
            interpolator.reset()
        }
        displayPositionMs = currentPositionMs.coerceAtLeast(0L)
    }

    val shouldInterpolate = playbackInfo.isPlaying &&
        !playbackInfo.isBuffering &&
        !reduceAnimations &&
        (
            (appearance.wordHighlightEnabled && loadedDocument?.hasAuthenticWordTiming == true) ||
            (
                visual.animationEnabled &&
                visual.animationStyle != domain.lyrics.LyricsAnimationStyle.CLASSIC &&
                loadedDocument?.isSynchronized == true &&
                loadedDocument.lines.any { it.isTimed }
            )
        )

    LaunchedEffect(
        shouldInterpolate,
        trackIdKey,
        currentPositionMs,
        playbackInfo.playbackSpeed,
        durationMs,
        lifecycleOwner
    ) {
        if (!shouldInterpolate) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val sampleFrameNanos = withFrameNanos { it }
            interpolator.onSample(
                trackKey = trackIdKey,
                reportedPositionMs = currentPositionMs,
                isPlaying = true,
                isBuffering = false,
                playbackSpeed = playbackInfo.playbackSpeed,
                frameTimeNanos = sampleFrameNanos
            )
            // Bounded interpolation stops automatically when the lead window ends without a new Media3 tick
            while (isActive) {
                val frameNanos = withFrameNanos { it }
                val interpolated = interpolator.interpolatePositionMs(frameNanos, durationMs)
                if (interpolated != displayPositionMs) {
                    displayPositionMs = interpolated
                }
                if (!interpolator.canExtrapolateMore(frameNanos)) {
                    break
                }
            }
        }
    }

    val effectivePlaybackPosMs = if (shouldInterpolate) displayPositionMs else currentPositionMs

    // Compute primary active line + overlapping background vocal lines strictly from playback position + offset
    val activeLinesState by remember(lines, effectivePlaybackPosMs, timingState.effectiveOffsetMs, embeddedOffsetMs) {
        derivedStateOf {
            LyricsSyncEngine.findActiveLineIndices(
                lines = lines,
                playbackPositionMs = effectivePlaybackPosMs,
                userOffsetMs = timingState.effectiveOffsetMs,
                embeddedOffsetMs = embeddedOffsetMs
            )
        }
    }
    val activeLineIndex = activeLinesState.primaryLineIndex

    val listState = rememberLazyListState()
    var autoScrollPaused by remember(song?.id) { mutableStateOf(false) }
    var lastAutoScrolledIndex by remember(song?.id) { mutableIntStateOf(-1) }
    var lastTrackedPositionMs by remember(song?.id) { mutableLongStateOf(currentPositionMs) }

    // Detect genuine manual user drag vs programmatic auto-scroll
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                autoScrollPaused = true
            }
        }
    }

    // Automatically resume auto-scroll after a calm idle period if autoScrollEnabled is on
    LaunchedEffect(autoScrollPaused, appearance.autoScrollEnabled, listState.isScrollInProgress) {
        if (autoScrollPaused && appearance.autoScrollEnabled && !listState.isScrollInProgress) {
            delay(12_000L)
            autoScrollPaused = false
            lastAutoScrolledIndex = -1
        }
    }

    // Detect external seek jumps so active line immediately re-centers if auto-scroll is active
    LaunchedEffect(currentPositionMs) {
        val jump = abs(currentPositionMs - lastTrackedPositionMs)
        lastTrackedPositionMs = currentPositionMs
        if (jump > 2_000L && !autoScrollPaused && appearance.autoScrollEnabled && activeLineIndex in lines.indices) {
            lastAutoScrolledIndex = -1
        }
    }

    val customLyricFontFamily = rememberCustomLyricsFontFamily(appearance.visualConfig.customFontId)
    val lyricFontFamily = remember(appearance.fontFamily, customLyricFontFamily) {
        customLyricFontFamily ?: when (appearance.fontFamily) {
            LyricsFontFamilyOption.OUTFIT -> OutfitFontFamily
            LyricsFontFamilyOption.PLUS_JAKARTA -> PlusJakartaFontFamily
            LyricsFontFamilyOption.SERIF -> FontFamily.Serif
            LyricsFontFamilyOption.SANS_SERIF -> FontFamily.SansSerif
            LyricsFontFamilyOption.MONOSPACE -> FontFamily.Monospace
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(stageBaseColor)
            .testTag("full_screen_lyrics_screen")
    ) {
        ui.backdrop.DynamicBackdropLayer(
            screenId = domain.backdrop.BackdropScreenId.LYRICS,
            isDarkThemeOverride = isDarkStage,
            modifier = Modifier.fillMaxSize()
        )
        // 1. Immersive Blurred Album-Art Background (API 31+ RenderEffect blur gated for Low-RAM, Battery Saver, and Thermal status)
        val allowFullScreenBlur = motionState.allowRealTimeBlur &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            appearance.backgroundBlurDp > 0.5f
        if (!appearance.amoledDarkBackground) {
            when (visual.backgroundMode) {
                domain.lyrics.LyricsBackgroundMode.ALBUM_ART -> {
                    if (song != null) {
                        val blurModifier = if (allowFullScreenBlur) {
                            Modifier.blur(appearance.backgroundBlurDp.dp)
                        } else {
                            Modifier
                        }
                        ArtworkAlbumView(
                            song = song,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(blurModifier)
                                .graphicsLayer {
                                    // Subtle scale hides edge artifacts when blurred
                                    scaleX = 1.14f
                                    scaleY = 1.14f
                                }
                                .alpha(
                                    ((if (allowFullScreenBlur) 0.72f else 0.34f) * (1f - visual.backgroundTransparency * 0.65f))
                                        .coerceIn(0.08f, 1f)
                                ),
                            cornerRadius = 0.dp,
                            isPlaying = false
                        )
                    }

                    // Dynamic album-art ambient glow mesh scaled by backgroundVisualIntensity
                    val ambientBoost = (0.55f + visual.backgroundVisualIntensity * 0.75f).coerceIn(0.2f, 1.3f)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        palette.glowColor.copy(alpha = ((if (isDarkStage) 0.34f else 0.20f) * ambientBoost).coerceAtMost(0.55f)),
                                        palette.gradientMiddle.copy(alpha = ((if (isDarkStage) 0.28f else 0.12f) * ambientBoost).coerceAtMost(0.45f)),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
                domain.lyrics.LyricsBackgroundMode.SOLID_COLOR -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(visual.backgroundColorArgb).copy(alpha = (1f - visual.backgroundTransparency).coerceIn(0.15f, 1f)))
                    )
                }
                domain.lyrics.LyricsBackgroundMode.GRADIENT -> {
                    val alphaMult = (1f - visual.backgroundTransparency).coerceIn(0.15f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(visual.backgroundColorArgb).copy(alpha = alphaMult),
                                        Color(visual.backgroundSecondaryColorArgb).copy(alpha = alphaMult)
                                    )
                                )
                            )
                    )
                }
            }

            // Readability scrim controlled by user Background Opacity preference
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                stageBaseColor.copy(alpha = (appearance.backgroundOverlayOpacity + 0.16f - visual.backgroundTransparency * 0.35f).coerceIn(0.12f, 0.94f)),
                                stageBaseColor.copy(alpha = (appearance.backgroundOverlayOpacity - visual.backgroundTransparency * 0.35f).coerceIn(0.10f, 0.90f)),
                                stageBaseColor.copy(alpha = (appearance.backgroundOverlayOpacity + 0.22f - visual.backgroundTransparency * 0.35f).coerceIn(0.18f, 0.96f))
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // 2. HEADER (Supports fluid horizontal swipe left/right for Next/Previous track)
            val headerSwipeThresholdPx = remember(density) { with(density) { 52.dp.toPx() } }
            val headerVelocityThresholdPx = remember(density) { with(density) { 480.dp.toPx() } }
            val headerMaxDragPx = remember(density) { with(density) { 44.dp.toPx() } }
            var headerVisualOffsetX by remember { mutableFloatStateOf(0f) }
            var headerSettleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            val latestPlayNext by androidx.compose.runtime.rememberUpdatedState(onPlayNext)
            val latestPlayPrev by androidx.compose.runtime.rememberUpdatedState(onPlayPrevious)
            val latestMotion by androidx.compose.runtime.rememberUpdatedState(motionState)
            val latestHeaderSwipeThresholdPx by androidx.compose.runtime.rememberUpdatedState(headerSwipeThresholdPx)
            val latestHeaderVelocityThresholdPx by androidx.compose.runtime.rememberUpdatedState(headerVelocityThresholdPx)
            val latestHeaderMaxDragPx by androidx.compose.runtime.rememberUpdatedState(headerMaxDragPx)

            val lyricsGestureConfig = ui.motion.LocalGestureTransitionConfig.current
            val lyricsAdaptiveController = ui.motion.LocalAdaptiveGestureController.current
            val lyricsAdaptiveState = ui.motion.LocalAdaptiveGestureState.current
            val lyricsTransitionStyle = remember(lyricsGestureConfig, motionState, lyricsAdaptiveState.maxAllowedTier) {
                lyricsGestureConfig.effectiveStyleFor(
                    category = domain.motion.GestureTransitionCategory.LYRICS,
                    motion = motionState,
                    supportsApi31Blur = motionState.allowRealTimeBlur && lyricsAdaptiveState.blurBudgetScale > 0.1f,
                    maxAllowedTier = lyricsAdaptiveState.maxAllowedTier
                )
            }
            ui.motion.MonitorGestureFramePacing(
                isActive = abs(headerVisualOffsetX) > 0.5f || headerSettleJob?.isActive == true,
                controller = lyricsAdaptiveController
            )
            val latestLyricsGestureConfig by androidx.compose.runtime.rememberUpdatedState(lyricsGestureConfig)
            val latestLyricsTransitionStyle by androidx.compose.runtime.rememberUpdatedState(lyricsTransitionStyle)
            val lyricsLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            androidx.compose.runtime.DisposableEffect(lyricsLifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                        headerSettleJob?.cancel()
                        headerSettleJob = null
                        headerVisualOffsetX = 0f
                    }
                }
                lyricsLifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lyricsLifecycleOwner.lifecycle.removeObserver(observer)
                    headerSettleJob?.cancel()
                    headerSettleJob = null
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .graphicsLayer {
                        val t = domain.motion.GestureTransitionMath.computeMiniPlayerTransform(
                            style = lyricsTransitionStyle,
                            liveDragX = headerVisualOffsetX,
                            liveDragY = 0f,
                            maxHorizontalPx = headerMaxDragPx,
                            maxVerticalPx = headerMaxDragPx,
                            config = lyricsGestureConfig
                        )
                        translationX = t.translationX
                        translationY = t.translationY
                        scaleX = t.scaleX.coerceIn(0.88f, 1.06f)
                        scaleY = t.scaleY.coerceIn(0.88f, 1.06f)
                        alpha = t.alpha.coerceIn(0.55f, 1f)
                        val rotScale = if (lyricsAdaptiveState.shouldSimplifyPerspective) 0f else 1f
                        rotationY = t.rotationY * rotScale
                        val safeCam = if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
                            t.cameraDistanceMultiplier.coerceAtLeast(12f)
                        } else {
                            t.cameraDistanceMultiplier
                        }
                        cameraDistance = (safeCam * this@graphicsLayer.density).coerceAtLeast(8f)
                    }
                    .pointerInput(Unit) {
                        var dragX = 0f
                        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                        fun settleHeader(velX: Float = 0f) {
                            val startX = headerVisualOffsetX
                            if (startX == 0f) return
                            headerSettleJob?.cancel()
                            if (!latestMotion.animationsEnabled) {
                                headerVisualOffsetX = 0f
                                return
                            }
                            val settleSpec = if (latestLyricsGestureConfig.enabled) {
                                ui.motion.SonoraGestureTransitions.settleSpring(
                                    latestLyricsTransitionStyle,
                                    latestLyricsGestureConfig
                                )
                            } else {
                                ui.motion.SonoraMotionSpecs.miniPlayerSettleSpring(latestMotion)
                            }
                            headerSettleJob = scope.launch {
                                androidx.compose.animation.core.animate(
                                    initialValue = startX,
                                    targetValue = 0f,
                                    initialVelocity = velX.coerceIn(-1200f, 1200f),
                                    animationSpec = settleSpec
                                ) { value, _ ->
                                    headerVisualOffsetX = value
                                }
                                headerVisualOffsetX = 0f
                            }
                        }
                        detectHorizontalDragGestures(
                            onDragStart = {
                                headerSettleJob?.cancel()
                                headerSettleJob = null
                                dragX = 0f
                                tracker.resetTracking()
                            },
                            onDragCancel = {
                                dragX = 0f
                                settleHeader()
                            },
                            onDragEnd = {
                                val velX = tracker.calculateVelocity().x
                                val threshold = latestHeaderSwipeThresholdPx
                                val triggered = abs(dragX) >= threshold ||
                                    (abs(velX) >= latestHeaderVelocityThresholdPx && abs(dragX) >= threshold * 0.35f)
                                if (triggered) {
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    val isNext = if (abs(dragX) > threshold * 0.45f) dragX < 0f else velX < 0f
                                    if (isNext) latestPlayNext() else latestPlayPrev()
                                }
                                dragX = 0f
                                settleHeader(velX * 0.22f)
                            },
                            onHorizontalDrag = { change, delta ->
                                change.consume()
                                dragX += delta
                                tracker.addPosition(
                                    change.uptimeMillis,
                                    androidx.compose.ui.geometry.Offset(dragX, 0f)
                                )
                                headerVisualOffsetX = ui.motion.MiniPlayerGestureMath.dampedOffset(dragX, latestHeaderMaxDragPx)
                            }
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (isSelectionMode) selectedLineIndices.clear() else onBack()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("lyrics_back_button")
                ) {
                    Icon(
                        imageVector = if (isSelectionMode) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = if (isSelectionMode) "Cancel selection" else "Back",
                        tint = primaryTextColor
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (isSelectionMode) {
                            "${selectedLineIndices.size} line${if (selectedLineIndices.size == 1) "" else "s"} selected"
                        } else {
                            song?.title ?: "No Track Playing"
                        },
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = primaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("lyrics_header_title")
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = song?.artist ?: "Select a song to view lyrics",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.5.sp,
                        color = secondaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("lyrics_header_artist")
                    )
                    if (loadedDocument != null) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Surface(
                            onClick = { showSourceSheet = true },
                            shape = RoundedCornerShape(50),
                            color = activeHighlightColor.copy(alpha = 0.16f),
                            border = BorderStroke(0.75.dp, activeHighlightColor.copy(alpha = 0.4f)),
                            modifier = Modifier.testTag("lyrics_source_badge")
                        ) {
                            Text(
                                text = buildString {
                                    append(loadedDocument.syncType.displayLabel)
                                    if (loadedDocument.formatLabel.isNotBlank() &&
                                        !loadedDocument.formatLabel.equals(loadedDocument.syncType.displayLabel, ignoreCase = true)
                                    ) {
                                        append(" • ${loadedDocument.formatLabel}")
                                    }
                                    append(" • ${loadedDocument.sourceLabel}")
                                },
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp,
                                color = if (isDarkStage) activeHighlightColor else primaryTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (isSelectionMode) {
                    IconButton(
                        onClick = {
                            val copied = selectedLineIndices
                                .sorted()
                                .mapNotNull { idx -> lines.getOrNull(idx)?.text }
                                .joinToString("\n")
                            if (copied.isNotBlank()) {
                                clipboardManager.setText(AnnotatedString(copied))
                                localCopyToast = "Copied ${selectedLineIndices.size} lyric line(s)"
                            }
                            selectedLineIndices.clear()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("lyrics_copy_selected_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy selected lyrics",
                            tint = activeHighlightColor
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showStoryStudio = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_story_studio_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MovieCreation,
                                contentDescription = "Lyrics Story Studio",
                                tint = primaryTextColor
                            )
                        }
                        IconButton(
                            onClick = { showAppearanceSheet = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Lyrics Appearance Settings",
                                tint = primaryTextColor
                            )
                        }
                    }
                }
            }

            // 3. MAIN LYRICS VIEWPORT
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                performHaptic(HapticFeedbackType.TextHandleMove)
                                onTogglePlayPause()
                                showDoubleTapIndicator = true
                            }
                        )
                    }
            ) {
                val viewportHeightPx = with(density) { maxHeight.toPx() }
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val verticalCenterPadding = (maxHeight * 0.30f).coerceIn(32.dp, 180.dp)

                // Smooth automatic scroll keeping active lyric positioned by user's activeLinePositionFraction
                LaunchedEffect(activeLineIndex, autoScrollPaused, appearance.autoScrollEnabled, lines.size, appearance.scrollSpeed, visual.activeLinePositionFraction) {
                    if (appearance.autoScrollEnabled && !autoScrollPaused && activeLineIndex in lines.indices && activeLineIndex != lastAutoScrolledIndex) {
                        lastAutoScrolledIndex = activeLineIndex
                        val centerOffsetPx = -(viewportHeightPx * visual.activeLinePositionFraction.coerceIn(0.05f, 0.55f)).toInt()
                        if (reduceAnimations) {
                            listState.scrollToItem(index = activeLineIndex, scrollOffset = centerOffsetPx)
                        } else {
                            listState.animateScrollToItem(index = activeLineIndex, scrollOffset = centerOffsetPx)
                        }
                    }
                }

                when (loadState) {
                    LyricsLoadState.Idle -> {
                        LyricsEmptyStateCard(
                            title = "No Track Playing",
                            message = "Start playing any offline or online song to enjoy real-time synchronized lyrics.",
                            accentColor = activeHighlightColor,
                            primaryTextColor = primaryTextColor,
                            secondaryTextColor = secondaryTextColor,
                            isDarkStage = isDarkStage,
                            onSearch = null,
                            onImportLrc = null,
                            onEdit = null
                        )
                    }

                    is LyricsLoadState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp)
                                .testTag("lyrics_loading_state"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                color = activeHighlightColor,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = loadState.message,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 14.sp,
                                color = secondaryTextColor,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    is LyricsLoadState.NotFound, is LyricsLoadState.Error -> {
                        val reason = when (loadState) {
                            is LyricsLoadState.NotFound -> loadState.reason
                            is LyricsLoadState.Error -> loadState.message
                            else -> ""
                        }
                        LyricsEmptyStateCard(
                            title = "Lyrics Not Found",
                            message = reason,
                            accentColor = activeHighlightColor,
                            primaryTextColor = primaryTextColor,
                            secondaryTextColor = secondaryTextColor,
                            isDarkStage = isDarkStage,
                            onSearch = {
                                val defaultQuery = listOfNotNull(
                                    song?.title?.takeIf { it.isNotBlank() },
                                    song?.artist?.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) }
                                ).joinToString(" ")
                                if (defaultQuery.isNotBlank()) onSearchOnline(defaultQuery)
                                showSearchSheet = true
                            },
                            onImportLrc = onRequestImportLrc,
                            onEdit = { showEditorSheet = true }
                        )
                    }

                    is LyricsLoadState.Loaded -> {
                        val doc = loadState.document
                        if (doc.isInstrumental && doc.lines.isEmpty()) {
                            LyricsEmptyStateCard(
                                title = "Instrumental Track",
                                message = "This track is marked as instrumental. You can still import an .lrc file or add custom notes.",
                                accentColor = activeHighlightColor,
                                primaryTextColor = primaryTextColor,
                                secondaryTextColor = secondaryTextColor,
                                isDarkStage = isDarkStage,
                                onSearch = { showSearchSheet = true },
                                onImportLrc = onRequestImportLrc,
                                onEdit = { showEditorSheet = true }
                            )
                        } else if (visual.focusWordSingleLineEnabled && doc.isSynchronized && doc.lines.any { it.isTimed }) {
                            val combinedValidation = remember(doc.trackKey, doc.syncType, doc.lines) {
                                domain.lyrics.FocusWordSingleLineResolver.validateDocument(doc)
                            }
                            if (combinedValidation is domain.lyrics.CombinedLyricsValidationResult.Unsynchronized) {
                                LyricsEmptyStateCard(
                                    title = "Timestamps Unavailable",
                                    message = combinedValidation.reason,
                                    accentColor = activeHighlightColor,
                                    primaryTextColor = primaryTextColor,
                                    secondaryTextColor = secondaryTextColor,
                                    isDarkStage = isDarkStage,
                                    onSearch = { showSearchSheet = true },
                                    onImportLrc = onRequestImportLrc,
                                    onEdit = { showEditorSheet = true }
                                )
                            } else {
                                val combinedState by remember(
                                    doc,
                                    combinedValidation,
                                    activeLineIndex,
                                    effectivePlaybackPosMs,
                                    timingState.effectiveOffsetMs
                                ) {
                                    derivedStateOf {
                                        domain.lyrics.FocusWordSingleLineResolver.resolveStageState(
                                            document = doc,
                                            validation = combinedValidation,
                                            activeLineIndex = activeLineIndex,
                                            playbackPositionMs = effectivePlaybackPosMs,
                                            userOffsetMs = timingState.effectiveOffsetMs,
                                            embeddedOffsetMs = doc.embeddedOffsetMs
                                        )
                                    }
                                }
                                val singleLineState by remember(doc.trackKey, doc.lines, activeLineIndex) {
                                    derivedStateOf {
                                        resolveSingleLineLyricState(
                                            trackKey = doc.trackKey,
                                            lines = doc.lines,
                                            activeLineIndex = activeLineIndex
                                        )
                                    }
                                }
                                FocusWordSingleLineStage(
                                    stageState = combinedState,
                                    singleLineState = singleLineState,
                                    currentPositionMs = effectivePlaybackPosMs,
                                    userOffsetMs = timingState.effectiveOffsetMs,
                                    embeddedOffsetMs = doc.embeddedOffsetMs,
                                    appearance = appearance,
                                    fontFamily = lyricFontFamily,
                                    highlightColor = activeHighlightColor,
                                    primaryTextColor = primaryTextColor,
                                    secondaryTextColor = secondaryTextColor,
                                    mutedTextColor = mutedLineColor,
                                    isPlaying = playbackInfo.isPlaying && !playbackInfo.isBuffering,
                                    reduceAnimations = reduceAnimations,
                                    onTapLine = { line ->
                                        if (line.isTimed) {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            onSeekToLyricLine(line)
                                        }
                                    },
                                    onTapWord = { line, word ->
                                        if (line.hasWordTiming && word.startTimeMs >= 0L) {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            onSeekToLyricWord(word)
                                        } else if (line.isTimed) {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            onSeekToLyricLine(line)
                                        }
                                    },
                                    onDoubleTap = {
                                        performHaptic(HapticFeedbackType.TextHandleMove)
                                        onTogglePlayPause()
                                        showDoubleTapIndicator = true
                                    },
                                    onLongPressLine = { _, line ->
                                        performHaptic(HapticFeedbackType.LongPress)
                                        clipboardManager.setText(AnnotatedString(line.text))
                                        localCopyToast = "Line copied"
                                    },
                                    onExitCombinedMode = {
                                        performHaptic(HapticFeedbackType.TextHandleMove)
                                        onUpdateAppearance { current ->
                                            current.copy(
                                                visualConfig = current.visualConfig.copy(
                                                    focusWordSingleLineEnabled = false
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                        } else if (visual.focusedWordAnimationEnabled && doc.hasAuthenticWordTiming) {
                            val focusedWord by remember(
                                doc.trackKey,
                                doc.lines,
                                effectivePlaybackPosMs,
                                timingState.effectiveOffsetMs,
                                doc.embeddedOffsetMs
                            ) {
                                derivedStateOf {
                                    LyricsSyncEngine.findFocusedWordState(
                                        trackKey = doc.trackKey,
                                        lines = doc.lines,
                                        playbackPositionMs = effectivePlaybackPosMs,
                                        userOffsetMs = timingState.effectiveOffsetMs,
                                        embeddedOffsetMs = doc.embeddedOffsetMs
                                    )
                                }
                            }
                            FocusedWordStage(
                                focusedWord = focusedWord,
                                appearance = appearance,
                                fontFamily = lyricFontFamily,
                                highlightColor = activeHighlightColor,
                                primaryTextColor = primaryTextColor,
                                secondaryTextColor = secondaryTextColor,
                                isPlaying = playbackInfo.isPlaying && !playbackInfo.isBuffering,
                                reduceAnimations = reduceAnimations,
                                onExitFocusedMode = {
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    onUpdateAppearance { current ->
                                        current.copy(
                                            visualConfig = current.visualConfig.copy(
                                                focusedWordAnimationEnabled = false
                                            )
                                        )
                                    }
                                }
                            )
                        } else if (visual.singleLineAnimatedLyricsEnabled && doc.isSynchronized && doc.lines.any { it.isTimed }) {
                            val singleLineState by remember(doc.trackKey, doc.lines, activeLineIndex) {
                                derivedStateOf {
                                    resolveSingleLineLyricState(
                                        trackKey = doc.trackKey,
                                        lines = doc.lines,
                                        activeLineIndex = activeLineIndex
                                    )
                                }
                            }
                            SingleLineAnimatedLyricsStage(
                                singleLineState = singleLineState,
                                currentPositionMs = effectivePlaybackPosMs,
                                userOffsetMs = timingState.effectiveOffsetMs,
                                embeddedOffsetMs = doc.embeddedOffsetMs,
                                appearance = appearance,
                                fontFamily = lyricFontFamily,
                                highlightColor = activeHighlightColor,
                                primaryTextColor = primaryTextColor,
                                secondaryTextColor = secondaryTextColor,
                                mutedTextColor = mutedLineColor,
                                isPlaying = playbackInfo.isPlaying && !playbackInfo.isBuffering,
                                reduceAnimations = reduceAnimations,
                                onTapLine = { line ->
                                    if (line.isTimed) {
                                        performHaptic(HapticFeedbackType.TextHandleMove)
                                        onSeekToLyricLine(line)
                                    }
                                },
                                onTapWord = { line, word ->
                                    if (line.hasWordTiming && word.startTimeMs >= 0L) {
                                        performHaptic(HapticFeedbackType.TextHandleMove)
                                        onSeekToLyricWord(word)
                                    } else if (line.isTimed) {
                                        performHaptic(HapticFeedbackType.TextHandleMove)
                                        onSeekToLyricLine(line)
                                    }
                                },
                                onDoubleTap = {
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    onTogglePlayPause()
                                    showDoubleTapIndicator = true
                                },
                                onLongPressLine = { _, line ->
                                    performHaptic(HapticFeedbackType.LongPress)
                                    clipboardManager.setText(AnnotatedString(line.text))
                                    localCopyToast = "Line copied"
                                },
                                onExitSingleLineMode = {
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    onUpdateAppearance { current ->
                                        current.copy(
                                            visualConfig = current.visualConfig.copy(
                                                singleLineAnimatedLyricsEnabled = false
                                            )
                                        )
                                    }
                                }
                            )
                        } else {
                            val translitDetection = remember(
                                doc.trackKey,
                                doc.rawText,
                                visual.transliterationEnabled,
                                visual.transliterationLanguage
                            ) {
                                if (visual.transliterationEnabled && visual.transliterationLanguage == domain.lyrics.LyricsTransliterationLanguage.AUTO) {
                                    domain.lyrics.IndicTransliterator.detectLanguage(doc.rawText)
                                } else null
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth(visual.contentWidthFraction.coerceIn(0.65f, 1f))
                                    .widthIn(max = 680.dp)
                                    .align(Alignment.Center)
                                    .graphicsLayer {
                                        translationX = viewportWidthPx * visual.horizontalOffsetFraction
                                        translationY = viewportHeightPx * visual.verticalPositionFraction
                                    }
                                    .testTag("lyrics_lazy_column"),
                                contentPadding = PaddingValues(
                                    start = 24.dp,
                                    end = 24.dp,
                                    top = if (doc.isSynchronized) verticalCenterPadding else 20.dp,
                                    bottom = if (doc.isSynchronized) verticalCenterPadding else 40.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(
                                    visual.lineGapDp.coerceIn(4f, 40f).dp
                                )
                            ) {
                                if (translitDetection?.isUncertain == true) {
                                    item(key = "transliteration_language_prompt") {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = activeHighlightColor.copy(alpha = 0.14f),
                                                border = BorderStroke(0.75.dp, activeHighlightColor.copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 8.dp)
                                                    .testTag("lyrics_transliteration_language_prompt")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = "Mixed script detected — choose source language for best transliteration:",
                                                        fontFamily = PlusJakartaFontFamily,
                                                        fontSize = 12.sp,
                                                        color = primaryTextColor
                                                    )
                                                    androidx.compose.foundation.lazy.LazyRow(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        items(
                                                            count = domain.lyrics.LyricsTransliterationLanguage.entries.size - 1
                                                        ) { offset ->
                                                            val lang = domain.lyrics.LyricsTransliterationLanguage.entries[offset + 1]
                                                            Surface(
                                                                onClick = {
                                                                    onUpdateAppearance { current ->
                                                                        current.copy(
                                                                            visualConfig = current.visualConfig.copy(
                                                                                transliterationLanguage = lang
                                                                            )
                                                                        )
                                                                    }
                                                                },
                                                                shape = RoundedCornerShape(12.dp),
                                                                color = primaryTextColor.copy(alpha = 0.12f),
                                                                modifier = Modifier.heightIn(min = 48.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Text(
                                                                        text = lang.displayName,
                                                                        fontFamily = OutfitFontFamily,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        fontSize = 11.5.sp,
                                                                        color = primaryTextColor
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                }
                                if (visual.singleLineAnimatedLyricsEnabled && (!doc.isSynchronized || doc.lines.none { it.isTimed })) {
                                    item(key = "single_line_unavailable_banner") {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = activeHighlightColor.copy(alpha = 0.14f),
                                            border = BorderStroke(0.75.dp, activeHighlightColor.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 8.dp)
                                                .testTag("single_line_unavailable_banner")
                                        ) {
                                            Text(
                                                text = "Timestamps unavailable for this track — showing full lyrics.",
                                                fontFamily = PlusJakartaFontFamily,
                                                fontSize = 12.sp,
                                                color = primaryTextColor,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                                if (visual.focusWordSingleLineEnabled && (!doc.isSynchronized || doc.lines.none { it.isTimed })) {
                                    item(key = "focus_word_single_line_unavailable_banner") {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = activeHighlightColor.copy(alpha = 0.14f),
                                            border = BorderStroke(0.75.dp, activeHighlightColor.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 8.dp)
                                                .testTag("focus_word_single_line_unavailable_banner")
                                        ) {
                                            Text(
                                                text = "Timestamps unavailable for this track — showing full lyrics.",
                                                fontFamily = PlusJakartaFontFamily,
                                                fontSize = 12.sp,
                                                color = primaryTextColor,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                                if (visual.focusedWordAnimationEnabled && !doc.hasAuthenticWordTiming) {
                                    item(key = "focused_word_unavailable_banner") {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = activeHighlightColor.copy(alpha = 0.14f),
                                            border = BorderStroke(0.75.dp, activeHighlightColor.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 8.dp)
                                                .testTag("focused_word_unavailable_banner")
                                        ) {
                                            Text(
                                                text = "Word-level timestamps unavailable for this track — showing standard lyrics.",
                                                fontFamily = PlusJakartaFontFamily,
                                                fontSize = 12.sp,
                                                color = primaryTextColor,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                                if (!doc.isSynchronized) {
                                    item(key = "unsynced_banner") {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = activeHighlightColor.copy(alpha = 0.14f),
                                            border = BorderStroke(0.75.dp, activeHighlightColor.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 8.dp)
                                                .testTag("lyrics_unsynced_banner")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Plain text lyrics (no timestamps)",
                                                    fontFamily = PlusJakartaFontFamily,
                                                    fontSize = 12.sp,
                                                    color = primaryTextColor,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = "Find Synced",
                                                    fontFamily = OutfitFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = activeHighlightColor,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .combinedClickable(
                                                            onClick = {
                                                                val q = "${song?.title.orEmpty()} ${song?.artist.orEmpty()}".trim()
                                                                if (q.isNotBlank()) onSearchOnline(q)
                                                                showSearchSheet = true
                                                            }
                                                        )
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                itemsIndexed(
                                    items = doc.lines,
                                    key = { index, item -> "${doc.trackKey}_${index}_${item.startTimeMs}" },
                                    contentType = { _, _ -> "lyric_line" }
                                ) { index, line ->
                                    val isCurrent = doc.isSynchronized && activeLinesState.isLineActive(index)
                                    val isPast = doc.isSynchronized && activeLineIndex >= 0 && index < activeLineIndex && !isCurrent
                                    val isSelected = selectedLineIndices.contains(index)
                                    val showSongPartLabel = !line.songPart.isNullOrBlank() &&
                                        (index == 0 || doc.lines[index - 1].songPart != line.songPart)

                                    SyncedLyricLineRow(
                                        line = line,
                                        isCurrent = isCurrent,
                                        isPast = isPast,
                                        isSynchronizedDoc = doc.isSynchronized,
                                        isSelected = isSelected,
                                        showSongPartLabel = showSongPartLabel,
                                        // Only stream high-frequency playback ticks to active line(s)
                                        // so all other visible lyric rows skip recomposition during playback.
                                        currentPositionMs = if (isCurrent) effectivePlaybackPosMs else 0L,
                                        userOffsetMs = timingState.effectiveOffsetMs,
                                        embeddedOffsetMs = doc.embeddedOffsetMs,
                                        appearance = appearance,
                                        fontFamily = lyricFontFamily,
                                        highlightColor = activeHighlightColor,
                                        primaryTextColor = primaryTextColor,
                                        mutedTextColor = mutedLineColor,
                                        reduceAnimations = reduceAnimations,
                                        onTap = {
                                            if (isSelectionMode) {
                                                if (isSelected) selectedLineIndices.remove(index)
                                                else selectedLineIndices.add(index)
                                            } else if (line.isTimed) {
                                                performHaptic(HapticFeedbackType.TextHandleMove)
                                                autoScrollPaused = false
                                                lastAutoScrolledIndex = -1
                                                onSeekToLyricLine(line)
                                            }
                                        },
                                        onTapWord = { word ->
                                            if (isSelectionMode) {
                                                if (isSelected) selectedLineIndices.remove(index)
                                                else selectedLineIndices.add(index)
                                            } else if (line.hasWordTiming && word.startTimeMs >= 0L) {
                                                performHaptic(HapticFeedbackType.TextHandleMove)
                                                autoScrollPaused = false
                                                lastAutoScrolledIndex = -1
                                                onSeekToLyricWord(word)
                                            } else if (line.isTimed) {
                                                performHaptic(HapticFeedbackType.TextHandleMove)
                                                autoScrollPaused = false
                                                lastAutoScrolledIndex = -1
                                                onSeekToLyricLine(line)
                                            }
                                        },
                                        onDoubleTap = {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            onTogglePlayPause()
                                            showDoubleTapIndicator = true
                                        },
                                        onLongPress = {
                                            performHaptic(HapticFeedbackType.LongPress)
                                            if (!isSelected) {
                                                selectedLineIndices.add(index)
                                                clipboardManager.setText(AnnotatedString(line.text))
                                                localCopyToast = "Line copied — tap more lines to select"
                                            } else {
                                                selectedLineIndices.remove(index)
                                            }
                                        }
                                    )
                                }

                                item(key = "lyrics_attribution_footer", contentType = "lyrics_footer") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 20.dp, bottom = 12.dp, start = 10.dp, end = 10.dp)
                                            .testTag("lyrics_attribution_footer"),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = buildString {
                                                append(doc.syncType.displayLabel)
                                                if (doc.formatLabel.isNotBlank()) append(" (${doc.formatLabel})")
                                                if (!doc.hasAuthenticWordTiming && doc.isSynchronized) {
                                                    append(" • Word timings unavailable for this track")
                                                }
                                            },
                                            fontFamily = PlusJakartaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.sp,
                                            color = secondaryTextColor.copy(alpha = 0.72f)
                                        )
                                        doc.attributionNote?.takeIf { it.isNotBlank() }?.let { note ->
                                            Text(
                                                text = note,
                                                fontFamily = PlusJakartaFontFamily,
                                                fontSize = 10.5.sp,
                                                color = secondaryTextColor.copy(alpha = 0.56f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating "Resume Auto Scroll" button when user manually scrolls synchronized full lyrics
                val inCombinedFocusSingleLineMode = visual.focusWordSingleLineEnabled &&
                    loadedDocument?.isSynchronized == true &&
                    loadedDocument.lines.any { it.isTimed }
                val inFocusedWordMode = visual.focusedWordAnimationEnabled && loadedDocument?.hasAuthenticWordTiming == true
                val inSingleLineMode = visual.singleLineAnimatedLyricsEnabled &&
                    loadedDocument?.isSynchronized == true &&
                    loadedDocument.lines.any { it.isTimed }
                androidx.compose.animation.AnimatedVisibility(
                    visible = !inCombinedFocusSingleLineMode && !inFocusedWordMode && !inSingleLineMode && (autoScrollPaused || !appearance.autoScrollEnabled) && loadedDocument?.isSynchronized == true,
                    enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
                    exit = fadeOut(tween(160)) + slideOutVertically { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                ) {
                    Surface(
                        onClick = {
                            performHaptic(HapticFeedbackType.TextHandleMove)
                            autoScrollPaused = false
                            lastAutoScrolledIndex = -1
                            if (activeLineIndex in lines.indices) {
                                scope.launch {
                                    val centerOffsetPx = -(viewportHeightPx * 0.24f).toInt()
                                    if (reduceAnimations) {
                                        listState.scrollToItem(activeLineIndex, centerOffsetPx)
                                    } else {
                                        listState.animateScrollToItem(activeLineIndex, centerOffsetPx)
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = activeHighlightColor,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("lyrics_resume_auto_scroll")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = Color(0xFF101014),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Resume Auto Scroll",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF101014)
                            )
                        }
                    }
                }

                // Brief visual HUD pulse on double-tap play/pause
                androidx.compose.animation.AnimatedVisibility(
                    visible = showDoubleTapIndicator,
                    enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.8f),
                    exit = fadeOut(tween(240)) + scaleOut(targetScale = 1.1f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xAA000000),
                        border = BorderStroke(1.dp, activeHighlightColor.copy(alpha = 0.5f)),
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playbackInfo.isPlaying) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = null,
                                tint = activeHighlightColor,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }

                // Feedback / Copy Toast Banner
                val activeToast = localCopyToast ?: feedbackMessage
                androidx.compose.animation.AnimatedVisibility(
                    visible = activeToast != null,
                    enter = fadeIn(tween(180)) + slideInVertically { -it / 2 },
                    exit = fadeOut(tween(180)) + slideOutVertically { -it / 2 },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp, start = 20.dp, end = 20.dp)
                ) {
                    Surface(
                        onClick = {
                            localCopyToast = null
                            onDismissFeedback()
                        },
                        shape = RoundedCornerShape(50),
                        color = colors.surfaceElevated.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, activeHighlightColor.copy(alpha = 0.45f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier.testTag("lyrics_feedback_toast")
                    ) {
                        Text(
                            text = activeToast.orEmpty(),
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // 4. FOOTER PLAYBACK & TIMING DOCK (Also supports horizontal swipe for Next/Prev)
            var footerDragX by remember { mutableFloatStateOf(0f) }
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = if (appearance.amoledDarkBackground) {
                    Color(0xFF0A0A0D)
                } else if (isDarkStage) {
                    Color(0x9911141E)
                } else {
                    Color(0xCCFFFFFF)
                },
                border = BorderStroke(0.75.dp, primaryTextColor.copy(alpha = 0.12f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { footerDragX = 0f },
                            onDragCancel = { footerDragX = 0f },
                            onDragEnd = {
                                if (abs(footerDragX) > 120f) {
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    if (footerDragX < 0f) onPlayNext() else onPlayPrevious()
                                }
                                footerDragX = 0f
                            },
                            onHorizontalDrag = { _, delta -> footerDragX += delta }
                        )
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    // Interactive Seek Slider + Playback Time
                    val sliderMax = durationMs.coerceAtLeast(1L).toFloat()
                    var isDraggingSlider by remember { mutableStateOf(false) }
                    var sliderDraftPos by remember { mutableFloatStateOf(0f) }
                    val displayedPosMs = if (isDraggingSlider) sliderDraftPos.toLong() else currentPositionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))

                    Slider(
                        value = displayedPosMs.toFloat().coerceIn(0f, sliderMax),
                        onValueChange = {
                            isDraggingSlider = true
                            sliderDraftPos = it
                        },
                        onValueChangeFinished = {
                            isDraggingSlider = false
                            autoScrollPaused = false
                            lastAutoScrolledIndex = -1
                            onSeekTo(sliderDraftPos.toLong())
                        },
                        valueRange = 0f..sliderMax,
                        colors = SliderDefaults.colors(
                            thumbColor = activeHighlightColor,
                            activeTrackColor = activeHighlightColor,
                            inactiveTrackColor = primaryTextColor.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .testTag("lyrics_progress_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatLyricsClock(displayedPosMs),
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryTextColor,
                            modifier = Modifier.testTag("lyrics_current_time")
                        )
                        Text(
                            text = formatLyricsClock(durationMs),
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = secondaryTextColor
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Transport Controls + Timing & Source Shortcuts
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Sources Shortcut
                        IconButton(
                            onClick = { showSourceSheet = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_sources_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = "Lyrics Sources & Editor",
                                tint = secondaryTextColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Previous Track
                        IconButton(
                            onClick = {
                                performHaptic(HapticFeedbackType.TextHandleMove)
                                autoScrollPaused = false
                                lastAutoScrolledIndex = -1
                                onPlayPrevious()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_previous_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous track",
                                tint = primaryTextColor,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        // Primary Play/Pause Button
                        Surface(
                            onClick = {
                                performHaptic(HapticFeedbackType.TextHandleMove)
                                onTogglePlayPause()
                            },
                            shape = CircleShape,
                            color = activeHighlightColor,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .size(58.dp)
                                .testTag("lyrics_play_pause_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AnimatedContent(
                                    targetState = playbackInfo.isPlaying,
                                    transitionSpec = {
                                        if (reduceAnimations) fadeIn(snap()) togetherWith fadeOut(snap())
                                        else (scaleIn(tween(150), initialScale = 0.75f) + fadeIn(tween(150))) togetherWith
                                            (scaleOut(tween(120), targetScale = 0.75f) + fadeOut(tween(120)))
                                    },
                                    label = "lyricsPlayPauseIcon"
                                ) { playing ->
                                    Icon(
                                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playing) "Pause" else "Play",
                                        tint = Color(0xFF101014),
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }

                        // Next Track
                        IconButton(
                            onClick = {
                                performHaptic(HapticFeedbackType.TextHandleMove)
                                autoScrollPaused = false
                                lastAutoScrolledIndex = -1
                                onPlayNext()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next track",
                                tint = primaryTextColor,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        // Timing Adjustment Shortcut with live offset badge
                        Surface(
                            onClick = {
                                performHaptic(HapticFeedbackType.TextHandleMove)
                                showTimingSheet = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (timingState.effectiveOffsetMs != 0L) {
                                activeHighlightColor.copy(alpha = 0.2f)
                            } else {
                                Color.Transparent
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (timingState.effectiveOffsetMs != 0L) {
                                    activeHighlightColor.copy(alpha = 0.55f)
                                } else {
                                    primaryTextColor.copy(alpha = 0.2f)
                                }
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("lyrics_timing_shortcut_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AvTimer,
                                    contentDescription = "Lyrics timing adjustment",
                                    tint = if (timingState.effectiveOffsetMs != 0L) activeHighlightColor else secondaryTextColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (timingState.effectiveOffsetMs == 0L) "Sync" else timingState.formattedOffset(),
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = if (timingState.effectiveOffsetMs != 0L) activeHighlightColor else secondaryTextColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Modal Bottom Sheets
    if (showTimingSheet) {
        LyricsTimingSheet(
            timingState = timingState,
            accentColor = activeHighlightColor,
            colors = colors,
            onAdjustDelta = onAdjustTimingDelta,
            onSetOffset = onSetTimingOffset,
            onReset = onResetTimingOffset,
            onSaveAsGlobalDefault = onSaveGlobalTimingOffset,
            onUseGlobalDefault = onUseGlobalTimingOffset,
            onDismiss = { showTimingSheet = false }
        )
    }

    if (showAppearanceSheet) {
        LyricsAppearanceSheet(
            config = appearance,
            dynamicAccentColor = dynamicAccent,
            colors = colors,
            onApplyPreset = onApplyPreset,
            onUpdateConfig = onUpdateAppearance,
            onDismiss = { showAppearanceSheet = false }
        )
    }

    if (showSourceSheet) {
        LyricsSourceManagerSheet(
            document = loadedDocument,
            availableSources = availableSources,
            accentColor = activeHighlightColor,
            colors = colors,
            onSelectSource = onSelectSource,
            onOpenSearch = {
                val defaultQuery = listOfNotNull(
                    song?.title?.takeIf { it.isNotBlank() },
                    song?.artist?.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) }
                ).joinToString(" ")
                if (defaultQuery.isNotBlank()) onSearchOnline(defaultQuery)
                showSearchSheet = true
            },
            onRefresh = onRefreshLyrics,
            onImportLrc = onRequestImportLrc,
            onOpenEditor = { showEditorSheet = true },
            onSaveLocally = onSaveLyricsLocally,
            onDismiss = { showSourceSheet = false },
            onOpenStoryStudio = { showStoryStudio = true }
        )
    }

    if (showSearchSheet) {
        val defaultQuery = remember(song?.id) {
            listOfNotNull(
                song?.title?.takeIf { it.isNotBlank() },
                song?.artist?.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) }
            ).joinToString(" ")
        }
        LyricsOnlineSearchSheet(
            initialQuery = defaultQuery,
            results = searchResults,
            isSearching = isSearching,
            accentColor = activeHighlightColor,
            colors = colors,
            onSearch = onSearchOnline,
            onSelectCandidate = onApplySearchCandidate,
            onDismiss = { showSearchSheet = false }
        )
    }

    if (showEditorSheet) {
        LyricsEditorSheet(
            initialRawText = loadedDocument?.rawText.orEmpty(),
            currentPositionMs = currentPositionMs,
            accentColor = activeHighlightColor,
            colors = colors,
            onSave = onSaveEditedLyrics,
            onDismiss = { showEditorSheet = false }
        )
    }

    if (showStoryStudio) {
        ui.story.LyricsStoryStudioScreen(
            song = song,
            document = loadedDocument,
            appearance = appearance,
            timingState = timingState,
            currentPositionMs = currentPositionMs,
            accentColor = activeHighlightColor,
            colors = colors,
            onBack = { showStoryStudio = false }
        )
    }
}

@Composable
private fun LyricsEmptyStateCard(
    title: String,
    message: String,
    accentColor: Color,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    isDarkStage: Boolean,
    onSearch: (() -> Unit)?,
    onImportLrc: (() -> Unit)?,
    onEdit: (() -> Unit)?
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .testTag("lyrics_empty_state"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = if (isDarkStage) Color(0x88161925) else Color(0xCCFFFFFF),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.16f),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = primaryTextColor,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = message,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = secondaryTextColor,
                    textAlign = TextAlign.Center
                )

                if (onSearch != null || onImportLrc != null || onEdit != null) {
                    Spacer(modifier = Modifier.height(20.dp))
                    if (onSearch != null) {
                        Button(
                            onClick = onSearch,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("lyrics_empty_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = Color(0xFF101014),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Search Online Lyrics",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF101014)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onImportLrc != null) {
                            OutlinedButton(
                                onClick = onImportLrc,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("lyrics_empty_import_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileOpen,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Import File",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = primaryTextColor
                                )
                            }
                        }
                        if (onEdit != null) {
                            OutlinedButton(
                                onClick = onEdit,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, primaryTextColor.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("lyrics_empty_edit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = primaryTextColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Add Lyrics",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = primaryTextColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatLyricsClock(ms: Long): String {
    val safeSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = safeSeconds / 60L
    val seconds = safeSeconds % 60L
    return String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
}
