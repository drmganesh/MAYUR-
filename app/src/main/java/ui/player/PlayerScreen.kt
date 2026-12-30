package ui.player

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import data.artwork.ArtworkDisplayRole
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.PlayerBackgroundStyle
import com.example.model.PlayerStyle
import com.example.ui.components.ArtworkAlbumView
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.util.LyricsExtractor
import com.example.viewmodel.SonoraViewModel
import kotlinx.coroutines.launch
import ui.components.GestureOverlay
import ui.online.OnlineQualitySelectorSheet
import ui.player.styles.GlassPlayer
import ui.player.styles.MaterialYouPlayer
import ui.player.styles.MinimalPlayer
import ui.player.styles.NeonPlayer
import ui.player.styles.OrbitPlayer
import ui.player.styles.PolaroidPlayer
import ui.player.styles.PosterPlayer
import ui.player.styles.SpectrumPlayer
import ui.player.styles.VinylPlayer
import ui.player.styles.WaveformPlayer
import ui.motion.LocalEffectiveMotionState
import ui.motion.LocalTrackTransitionDirection
import ui.motion.SonoraTransitions
import ui.motion.rememberMotionAwareHaptic
import ui.library.OnlinePlaylistPickerDialog
import ui.theme.HomeThemeMode
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.LocalReduceAnimations

/**
 * Unified PlayerScreen Coordinator
 * Hosts all 19 customizable Player Styles on SONORA AESTHETIC UI, plus:
 * - Full Artwork Focus Mode
 * - Player Appearance Customization Screen
 * - Real AudioManager Output Device Sheet
 * - Quick Playback Speed selector & Unified Gesture HUD Overlay
 * - Unified Queue, Lyrics, and Sleep Timer
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: SonoraViewModel,
    onClose: () -> Unit,
    onOpenQueueScreen: (() -> Unit)? = null,
    onOpenLyricsScreen: (() -> Unit)? = null,
    onOpenEqualizerScreen: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalEditorialColors.current
    val motionState = LocalEffectiveMotionState.current
    val reduceAnimations = LocalReduceAnimations.current || !motionState.animationsEnabled
    val trackDirection by viewModel.trackTransitionDirection.collectAsState()
    val palette = LocalDynamicColorPalette.current
    val homeThemeMode by viewModel.homeThemeMode.collectAsState()
    val dynamicColorsEnabled by viewModel.dynamicColorsEnabled.collectAsState()

    val currentPortraitStyle by viewModel.playerStyle.collectAsStateWithLifecycle()
    val landscapePlayerStyle by viewModel.landscapePlayerStyle.collectAsStateWithLifecycle()
    val currentSeekbarStyle by viewModel.seekbarStyle.collectAsStateWithLifecycle()
    val currentSong by viewModel.currentSong.collectAsStateWithLifecycle()
    val playbackInfo by viewModel.playbackInfo.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val queueIndex by viewModel.queueIndex.collectAsStateWithLifecycle()
    val currentTrackLyrics by viewModel.currentTrackLyrics.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val connectedAudioDevice by viewModel.connectedAudioDeviceName.collectAsStateWithLifecycle()
    val eqConfig by viewModel.mayurEqController.engine.config.collectAsStateWithLifecycle()
    val isTwsConnected by viewModel.isTwsConnected.collectAsStateWithLifecycle()
    val qualityPreference by viewModel.onlineQualityPreference.collectAsStateWithLifecycle()
    val currentResolvedStream by viewModel.currentResolvedStream.collectAsStateWithLifecycle()
    val isMeteredNetwork by viewModel.isMeteredNetwork.collectAsStateWithLifecycle()
    val isNetworkOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val downloadedKeys by viewModel.downloadedSourceKeys.collectAsStateWithLifecycle()
    val isCurrentDownloaded = remember(currentSong, downloadedKeys) {
        currentSong?.let { viewModel.isSongDownloaded(it) } == true
    }
    val onlineSavedTracks by viewModel.onlineSavedTracks.collectAsStateWithLifecycle()
    val onlinePlaylists by viewModel.onlinePlaylists.collectAsStateWithLifecycle()
    val isCurrentSavedOnline = remember(currentSong, onlineSavedTracks) {
        val id = currentSong?.id
        id != null && onlineSavedTracks.any { it.id == id }
    }
    var showOnlinePlaylistPicker by remember { mutableStateOf(false) }

    val playerAppearance by viewModel.playerAppearance.collectAsStateWithLifecycle()
    val playerGestureConfig by viewModel.playerGestureConfig.collectAsStateWithLifecycle()
    val weatherAmbientSettings by viewModel.weatherAmbientSettings.collectAsStateWithLifecycle()
    val weatherFetchState by viewModel.weatherFetchState.collectAsStateWithLifecycle()
    val festivalAtmosphereSettings by viewModel.festivalAtmosphereSettings.collectAsStateWithLifecycle()
    val activeFestivalResolution by viewModel.activeFestivalResolution.collectAsStateWithLifecycle()
    val gestureController = rememberPlayerGestureController()
    var resolvedActivePlayerStyle by remember(currentPortraitStyle) { mutableStateOf(currentPortraitStyle) }

    val visualizerStyle by viewModel.visualizerStyle.collectAsStateWithLifecycle()
    var isVisualizerActive by remember { mutableStateOf(false) }

    // Only collect 20-30Hz FFT / PCM streams when the active player style, seekbar style,
    // or visualizer overlay actually renders them — eliminates 20-30Hz full-screen player
    // recompositions on all standard/artwork/editorial/minimal player styles.
    val emptyAudioArray = remember { FloatArray(0) }
    val needsLiveFrequencies = isVisualizerActive ||
        PlayerAudioStreamRequirement.requiresLiveFrequencies(resolvedActivePlayerStyle)
    val needsLiveWaveform = isVisualizerActive ||
        PlayerAudioStreamRequirement.requiresLiveWaveform(resolvedActivePlayerStyle, currentSeekbarStyle)
    val visualizerFrequencies: FloatArray = if (needsLiveFrequencies) {
        val freq by viewModel.visualizerFrequencies.collectAsStateWithLifecycle()
        freq
    } else {
        emptyAudioArray
    }
    val waveformSamples: FloatArray = if (needsLiveWaveform) {
        val wave by viewModel.waveformSamples.collectAsStateWithLifecycle()
        wave
    } else {
        emptyAudioArray
    }

    var isArtworkFocusMode by remember { mutableStateOf(false) }
    var showStyleWheel by remember { mutableStateOf(false) }
    var showCustomizationScreen by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showOutputDeviceSheet by remember { mutableStateOf(false) }
    var showQualitySelectorSheet by remember { mutableStateOf(false) }
    var showSongRadioSheet by remember { mutableStateOf(false) }
    val songRadioSession by viewModel.songRadioSession.collectAsStateWithLifecycle()
    val currentSongRecommendations by viewModel.currentSongRecommendations.collectAsStateWithLifecycle()
    val isLoadingCurrentSongRecs by viewModel.isLoadingCurrentSongRecommendations.collectAsStateWithLifecycle()

    BackHandler(enabled = showEqualizerSheet) {
        showEqualizerSheet = false
    }
    BackHandler(enabled = showCustomizationScreen && !showEqualizerSheet) {
        showCustomizationScreen = false
    }
    BackHandler(enabled = isArtworkFocusMode && !showCustomizationScreen && !showEqualizerSheet) {
        isArtworkFocusMode = false
    }
    BackHandler(enabled = showStyleWheel && !showCustomizationScreen && !showEqualizerSheet) {
        showStyleWheel = false
    }

    val openQueueAction: () -> Unit = remember(onOpenQueueScreen) {
        {
            if (onOpenQueueScreen != null) onOpenQueueScreen() else showQueueSheet = true
        }
    }
    val openLyricsAction: () -> Unit = remember(onOpenLyricsScreen) {
        {
            if (onOpenLyricsScreen != null) onOpenLyricsScreen() else showLyricsSheet = true
        }
    }
    val openEqualizerAction: () -> Unit = remember(onOpenEqualizerScreen) {
        {
            if (onOpenEqualizerScreen != null) onOpenEqualizerScreen() else showEqualizerSheet = true
        }
    }

    val renderState = remember(
        currentSong,
        playbackInfo,
        currentSeekbarStyle,
        playerAppearance,
        playerGestureConfig,
        palette,
        visualizerFrequencies,
        waveformSamples,
        isVisualizerActive,
        visualizerStyle,
        queue,
        queueIndex,
        currentTrackLyrics
    ) {
        PlayerRenderState(
            song = currentSong,
            playbackInfo = playbackInfo,
            seekbarStyle = currentSeekbarStyle,
            appearance = playerAppearance,
            gestureConfig = playerGestureConfig,
            dynamicPalette = palette,
            frequencies = visualizerFrequencies,
            waveformSamples = waveformSamples,
            isVisualizerActive = isVisualizerActive,
            visualizerStyle = visualizerStyle,
            isNowPlayingActive = true,
            queue = queue,
            queueIndex = queueIndex,
            rawLyrics = currentTrackLyrics
        )
    }

    val styleCallbacks = remember(openQueueAction, openLyricsAction, currentSong) {
        PlayerStyleCallbacks(
            onTogglePlayPause = { viewModel.togglePlayPause() },
            onPlayNext = { viewModel.playNext() },
            onPlayPrevious = { viewModel.playPrevious() },
            onSeekTo = { viewModel.seekTo(it) },
            onToggleShuffle = { viewModel.toggleShuffle() },
            onCycleRepeat = { viewModel.cycleRepeatMode() },
            onOpenQueue = openQueueAction,
            onOpenLyrics = openLyricsAction,
            onOpenSleepTimer = { showSleepTimerDialog = true },
            onClose = onClose,
            onArtworkLongPress = { showStyleWheel = true },
            onToggleFavorite = { currentSong?.let { viewModel.toggleFavorite(it) } },
            onOpenOutputDevice = { showOutputDeviceSheet = true },
            onToggleFocusMode = { isArtworkFocusMode = true },
            onOpenCustomization = { showCustomizationScreen = true },
            onCyclePlayerStyle = { viewModel.cyclePlayerStyle() },
            onToggleVisualizer = { isVisualizerActive = !isVisualizerActive },
            onCycleVisualizerStyle = { viewModel.cycleVisualizerStyle() }
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val glowAlpha = if (homeThemeMode == HomeThemeMode.DYNAMIC_ALBUM_ART || dynamicColorsEnabled) {
        if (colors.isDark) 0.24f else 0.14f
    } else 0.08f
    val rootBackground = when (playerAppearance.backgroundStyle) {
        PlayerBackgroundStyle.AMOLED_PURE -> Color(0xFF000000)
        PlayerBackgroundStyle.SOLID_SURFACE -> colors.surface
        else -> colors.background
    }
    val useThemeBrush = playerAppearance.backgroundStyle == PlayerBackgroundStyle.THEME_DEFAULT ||
        playerAppearance.backgroundStyle == PlayerBackgroundStyle.GRADIENT_GLOW

    val nowPlayingDownloadAction = remember(currentSong, isCurrentDownloaded) {
        currentSong?.let { song ->
            NowPlayingDownloadAction(
                isDownloaded = isCurrentDownloaded,
                onDownloadClick = { viewModel.requestDownloadSong(song) }
            )
        }
    }

    val nowPlayingOnlineLibraryAction = remember(currentSong, isCurrentSavedOnline) {
        currentSong?.takeIf { it.isOnline }?.let { song ->
            NowPlayingOnlineLibraryAction(
                isSaved = isCurrentSavedOnline,
                onToggleSaveClick = { viewModel.toggleSaveOnlineTrack(song) },
                onAddToOnlinePlaylistClick = { showOnlinePlaylistPicker = true }
            )
        }
    }

    val nowPlayingSongRadioAction = remember(songRadioSession.isActive) {
        NowPlayingSongRadioAction(
            isRadioActive = songRadioSession.isActive,
            onOpenSongRadio = {
                viewModel.loadRecommendationsForCurrentSong(forceRefresh = false)
                showSongRadioSheet = true
            }
        )
    }

    val seekCapability = remember(playbackInfo.isSeekable, playbackInfo.isLiveStream) {
        ui.player.seekbar.PlaybackSeekCapability(
            isSeekable = playbackInfo.isSeekable,
            isLiveStream = playbackInfo.isLiveStream
        )
    }

    CompositionLocalProvider(
        LocalTrackTransitionDirection provides trackDirection,
        LocalNowPlayingDownloadAction provides nowPlayingDownloadAction,
        LocalNowPlayingOnlineLibraryAction provides nowPlayingOnlineLibraryAction,
        LocalNowPlayingStopAction provides { viewModel.stopPlayback() },
        LocalNowPlayingSongRadioAction provides nowPlayingSongRadioAction,
        ui.player.seekbar.LocalPlaybackSeekCapability provides seekCapability
    ) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (useThemeBrush) Modifier.background(colors.backgroundBrush)
                else Modifier.background(rootBackground)
            )
            .playerScreenEdgeGestures(
                config = playerGestureConfig,
                controller = gestureController,
                onClose = onClose,
                onOpenQueue = openQueueAction
            )
    ) {
                ui.backdrop.DynamicBackdropLayer(
                    screenId = domain.backdrop.BackdropScreenId.MUSIC_PLAYER,
                    modifier = Modifier.fillMaxSize()
                )
                // Configurable Player Background Atmosphere
                when (playerAppearance.backgroundStyle) {
                    PlayerBackgroundStyle.THEME_DEFAULT,
                    PlayerBackgroundStyle.SOLID_SURFACE,
                    PlayerBackgroundStyle.AMOLED_PURE -> Unit

                    PlayerBackgroundStyle.GRADIENT_GLOW -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            palette.primary.copy(alpha = glowAlpha),
                                            colors.accentStrong.copy(alpha = glowAlpha * 0.45f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                    }

                    PlayerBackgroundStyle.BLURRED_ARTWORK -> {
                        val backdropRuntime = ui.backdrop.LocalDynamicBackdropState.current
                        val playerBackdropCfg = backdropRuntime.settings.resolveForScreen(domain.backdrop.BackdropScreenId.MUSIC_PLAYER)
                        val handledByActualBackdrop = playerBackdropCfg.enabled &&
                            playerBackdropCfg.useActualAlbumArtImage &&
                            backdropRuntime.hasActualArtwork
                        if (!handledByActualBackdrop) {
                            ArtworkAlbumView(
                                song = currentSong,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (colors.isDark) 0.22f else 0.14f),
                                cornerRadius = 0.dp,
                                isPlaying = playbackInfo.isPlaying,
                                artworkRole = ArtworkDisplayRole.NOW_PLAYING
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                rootBackground.copy(alpha = 0.72f),
                                                rootBackground.copy(alpha = 0.56f),
                                                rootBackground.copy(alpha = 0.88f)
                                            )
                                        )
                                    )
                            )
                        }
                    }
                }

                // Coordinated Weather + Festival Atmosphere Layers (behind all player styles, artwork, visualizers, lyrics, and controls)
                val playerWeatherRole = remember(resolvedActivePlayerStyle) {
                    domain.weather.WeatherSurfaceRole.FullscreenPlayer(resolvedActivePlayerStyle)
                }
                val playerContext = LocalContext.current
                val playerIsLowRam = remember(playerContext) {
                    val am = playerContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                    am?.isLowRamDevice == true
                }
                val coordinatedPlayerAmbient = remember(
                    resolvedActivePlayerStyle,
                    weatherAmbientSettings,
                    weatherFetchState.latestSnapshot,
                    festivalAtmosphereSettings,
                    activeFestivalResolution,
                    playerIsLowRam,
                    reduceAnimations
                ) {
                    domain.ambient.AmbientEffectCoordinator.coordinatePlayer(
                        playerStyle = resolvedActivePlayerStyle,
                        weatherSettings = weatherAmbientSettings,
                        weatherSnapshot = weatherFetchState.latestSnapshot,
                        festivalSettings = festivalAtmosphereSettings,
                        festivalResolution = activeFestivalResolution,
                        isLowRamDevice = playerIsLowRam,
                        globalReduceAnimations = reduceAnimations
                    )
                }
                ui.components.WeatherAtmosphereOverlay(
                    plan = coordinatedPlayerAmbient.weatherPlan,
                    settings = weatherAmbientSettings,
                    colors = colors,
                    surfaceRole = playerWeatherRole,
                    isActive = coordinatedPlayerAmbient.isWeatherActive,
                    screenVisible = true,
                    modifier = Modifier.fillMaxSize(),
                    testTagName = "player_weather_atmosphere_overlay"
                )
                ui.components.FestivalAnimationRenderer(
                    plan = coordinatedPlayerAmbient.festivalPlan,
                    colors = colors,
                    screenVisible = coordinatedPlayerAmbient.isFestivalActive,
                    modifier = Modifier.fillMaxSize(),
                    testTagName = "player_festival_atmosphere_overlay"
                )
        Column(modifier = Modifier.fillMaxSize()) {
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val isLandscapeContainer = maxWidth > maxHeight && maxWidth >= 560.dp
                val activeStyle = if (isLandscapeContainer) landscapePlayerStyle else currentPortraitStyle
                if (resolvedActivePlayerStyle != activeStyle) {
                    resolvedActivePlayerStyle = activeStyle
                }

                AnimatedContent(
                    targetState = activeStyle,
                    transitionSpec = {
                        if (reduceAnimations) {
                            fadeIn(animationSpec = snap()) togetherWith fadeOut(animationSpec = snap())
                        } else {
                            (fadeIn(animationSpec = tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = tween(260)))
                                .togetherWith(fadeOut(animationSpec = tween(180)))
                        }
                    },
                    label = "playerStyleSwitch"
                ) { targetStyle ->
                    PlayerStyleRenderer(
                        style = targetStyle,
                        state = renderState,
                        callbacks = styleCallbacks,
                        gestureController = gestureController
                    )
                }
            }

            // Online Buffering & Playback Error Status Strip
            val showLoadingStatus = currentSong?.isOnline == true &&
                playbackInfo.isBuffering &&
                playbackInfo.playbackStage != com.example.model.OnlinePlaybackStage.PLAYING &&
                playbackInfo.playbackStage != com.example.model.OnlinePlaybackStage.FAILED &&
                playbackInfo.playbackError.isNullOrBlank()
            if (showLoadingStatus) {
                val stageText = playbackInfo.statusMessage.ifBlank {
                    playbackInfo.playbackStage.defaultMessage
                }.ifBlank { "Buffering audio..." }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.accentPill.copy(alpha = 0.85f),
                        border = BorderStroke(0.75.dp, colors.accentStrong.copy(alpha = 0.4f)),
                        modifier = Modifier.testTag("player_buffering_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = colors.onAccentPill
                            )
                            Text(
                                text = stageText,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onAccentPill
                            )
                        }
                    }
                }
            }

            playbackInfo.sleepTimerCompletionMessage?.takeIf { it.isNotBlank() }?.let { sleepMsg ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.accentPill,
                    border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .testTag("sleep_timer_completion_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = sleepMsg,
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = colors.onAccentPill,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.dismissSleepTimerMessage() }) {
                            Text("OK", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.onAccentPill)
                        }
                    }
                }
            }

            playbackInfo.playbackError?.takeIf { it.isNotBlank() }?.let { errMsg ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .testTag("player_error_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = errMsg,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            color = colors.textPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (playbackInfo.playbackErrorKind == domain.online.OnlineErrorKind.RATE_LIMITED_OR_CAPTCHA) {
                                TextButton(
                                    onClick = { viewModel.switchToSoundCloudFallback() },
                                    modifier = Modifier.testTag("player_soundcloud_fallback_button")
                                ) {
                                    Text(
                                        text = "SoundCloud",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = colors.accentStrong
                                    )
                                }
                            }
                            if (queue.size > 1) {
                                TextButton(
                                    onClick = {
                                        viewModel.clearPlaybackError()
                                        viewModel.playNext(withCrossfade = false)
                                    },
                                    modifier = Modifier.testTag("player_skip_unavailable_button")
                                ) {
                                    Text(
                                        text = "Skip Next",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                            TextButton(
                                onClick = { viewModel.retryCurrentPlayback() },
                                modifier = Modifier.testTag("player_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Retry",
                                    tint = colors.accentStrong,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Retry",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = colors.accentStrong
                                )
                            }
                        }
                    }
                }
            }

            // Sleek Shared Bottom Utility & Queue Swipe Dock across all 19 Player Styles
            PlayerUtilityStrip(
                connectedDevice = connectedAudioDevice,
                playbackSpeed = playbackSpeed,
                isOnlineTrack = currentSong?.isOnline == true,
                isDownloaded = isCurrentDownloaded,
                onDownloadTrack = { currentSong?.let { viewModel.requestDownloadSong(it) } },
                onOpenOutputDevice = { showOutputDeviceSheet = true },
                onCycleSpeed = {
                    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    val next = speeds.firstOrNull { it > playbackSpeed + 0.05f } ?: speeds.first()
                    viewModel.setPlaybackSpeed(next)
                },
                onOpenStreamQuality = { showQualitySelectorSheet = true },
                onOpenLyrics = openLyricsAction,
                isEqualizerEnabled = eqConfig.enabled,
                onOpenEqualizer = openEqualizerAction,
                onToggleFocusMode = { isArtworkFocusMode = true },
                onOpenQueue = openQueueAction
            )
        }

        // Unified Gesture HUD Feedback (Seek / Skip / Volume / Brightness / Zoom)
        GestureOverlay(
            hudState = gestureController.hudState,
            modifier = Modifier.align(Alignment.Center)
        )

        // Full Artwork Focus Mode Overlay
        AnimatedVisibility(
            visible = isArtworkFocusMode,
            enter = if (reduceAnimations) fadeIn(snap()) else fadeIn(tween(motionState.durationMillis(240))) + scaleIn(tween(motionState.durationMillis(240)), initialScale = 0.96f),
            exit = if (reduceAnimations) fadeOut(snap()) else fadeOut(tween(motionState.durationMillis(180)))
        ) {
            ArtworkFocusOverlay(
                song = currentSong,
                isPlaying = playbackInfo.isPlaying,
                onTogglePlayPause = { viewModel.togglePlayPause() },
                onPlayNext = { viewModel.playNext() },
                onPlayPrevious = { viewModel.playPrevious() },
                onExitFocus = { isArtworkFocusMode = false }
            )
        }

        // Quick Style Switching Modal (Style Wheel)
        if (showStyleWheel) {
            PlayerStyleWheel(
                currentStyle = currentPortraitStyle,
                onSelectStyle = { newStyle -> viewModel.setPlayerStyle(newStyle) },
                onDismiss = { showStyleWheel = false },
                song = currentSong
            )
        }

        // Online Playlist Picker from Now Playing overflow menu
        if (showOnlinePlaylistPicker) {
            currentSong?.takeIf { it.isOnline }?.let { onlineSong ->
                OnlinePlaylistPickerDialog(
                    song = onlineSong,
                    playlists = onlinePlaylists,
                    colors = colors,
                    onDismiss = { showOnlinePlaylistPicker = false },
                    onSelectPlaylist = { target ->
                        viewModel.addTrackToOnlinePlaylist(target.id, onlineSong, target.name)
                    },
                    onCreatePlaylistWithSong = { name ->
                        viewModel.createOnlinePlaylist(name, initialTrack = onlineSong)
                    }
                )
            }
        }

        // Now Playing Appearance & Style Hub Overlay
        AnimatedVisibility(
            visible = showCustomizationScreen,
            enter = SonoraTransitions.pushEnter(motionState),
            exit = SonoraTransitions.pushExit(motionState)
        ) {
            PlayerAppearanceHubScreen(
                viewModel = viewModel,
                onBack = { showCustomizationScreen = false }
            )
        }

        // Audio Output Device Selector Bottom Sheet
        if (showOutputDeviceSheet) {
            AudioOutputDeviceSheet(
                connectedDeviceName = connectedAudioDevice,
                isTwsConnected = isTwsConnected,
                onDismiss = { showOutputDeviceSheet = false }
            )
        }

        // Fallback Queue Bottom Sheet (when no full QueueScreen override)
        if (showQueueSheet) {
            ModalBottomSheet(
                onDismissRequest = { showQueueSheet = false },
                sheetState = sheetState,
                containerColor = colors.surface,
                contentColor = colors.textPrimary,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "PLAYING QUEUE",
                                fontFamily = OutfitFontFamily,
                                color = colors.accentStrong,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "${queue.size} tracks in line",
                                fontFamily = PlusJakartaFontFamily,
                                color = colors.textSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Row {
                            TextButton(onClick = { viewModel.shuffleRemainingQueue() }) {
                                Text("Shuffle Next", fontFamily = PlusJakartaFontFamily, color = colors.accentStrong)
                            }
                            TextButton(onClick = { viewModel.clearQueue() }) {
                                Text("Clear", fontFamily = PlusJakartaFontFamily, color = colors.accentStrong)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(
                            items = queue,
                            key = { index, qSong -> "q_${qSong.id}_$index" },
                            contentType = { _, _ -> "queue_item" }
                        ) { index, qSong ->
                            val isCurrent = index == queueIndex
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { viewModel.playSong(qSong, queue, index) },
                                color = if (isCurrent) colors.accentPill else colors.surfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (isCurrent) colors.accentStrong.copy(alpha = 0.4f) else colors.cardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        fontFamily = PlusJakartaFontFamily,
                                        color = if (isCurrent) colors.onAccentPill else colors.textMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(28.dp)
                                    )
                                    ArtworkAlbumView(
                                        song = qSong,
                                        modifier = Modifier.size(40.dp),
                                        cornerRadius = 8.dp,
                                        isPlaying = isCurrent && playbackInfo.isPlaying
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = qSong.title,
                                            fontFamily = OutfitFontFamily,
                                            color = if (isCurrent) colors.onAccentPill else colors.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = qSong.artist,
                                            fontFamily = PlusJakartaFontFamily,
                                            color = if (isCurrent) colors.onAccentPill.copy(alpha = 0.78f) else colors.textSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (qSong.isOnline) {
                                        val qDownloaded = viewModel.isSongDownloaded(qSong)
                                        IconButton(
                                            onClick = { viewModel.requestDownloadSong(qSong) },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("queue_sheet_download_${qSong.id}")
                                        ) {
                                            Icon(
                                                imageVector = if (qDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                                contentDescription = if (qDownloaded) "Downloaded Offline" else "Download Track",
                                                tint = if (qDownloaded) colors.accentStrong else colors.textSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.removeFromQueue(index) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Synchronized Lyrics Fallback Overlay (when PlayerScreen is hosted standalone)
        AnimatedVisibility(
            visible = showLyricsSheet,
            enter = SonoraTransitions.modalEnter(motionState),
            exit = SonoraTransitions.modalExit(motionState)
        ) {
            ui.lyrics.FullScreenLyricsScreen(
                viewModel = viewModel,
                onBack = { showLyricsSheet = false },
                onRequestImportLrc = {}
            )
        }

        // MAYUR Equalizer Fallback Overlay (when PlayerScreen is hosted standalone)
        AnimatedVisibility(
            visible = showEqualizerSheet,
            enter = SonoraTransitions.pushEnter(motionState),
            exit = SonoraTransitions.pushExit(motionState)
        ) {
            com.example.mayureq.ui.MayurEqualizerScreen(
                controller = viewModel.mayurEqController,
                onBack = { showEqualizerSheet = false },
                activeSongTitle = currentSong?.title,
                activeSongArtist = currentSong?.artist,
                outputDeviceName = connectedAudioDevice
            )
        }

        // Advanced Sleep Timer Sheet
        if (showSleepTimerDialog) {
            val sleepSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val remainingQueueCount = (queue.size - queueIndex - 1).coerceAtLeast(0)
            ModalBottomSheet(
                onDismissRequest = { showSleepTimerDialog = false },
                sheetState = sleepSheetState,
                containerColor = colors.surface,
                contentColor = colors.textPrimary,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                ui.sleeptimer.SleepTimerSheetContent(
                    controller = viewModel.sleepTimerController,
                    currentSongTitle = currentSong?.title,
                    remainingQueueTracks = remainingQueueCount,
                    colors = colors,
                    onDismiss = { showSleepTimerDialog = false }
                )
            }
        }


        if (showQualitySelectorSheet) {
            OnlineQualitySelectorSheet(
                currentPreference = qualityPreference,
                resolvedStream = currentResolvedStream,
                isMeteredNetwork = isMeteredNetwork,
                isNetworkOnline = isNetworkOnline,
                colors = colors,
                onSelectPreference = { viewModel.selectOnlineQualityPreference(it) },
                onSelectManualStream = { viewModel.selectManualOnlineStreamOption(it) },
                onDismiss = { showQualitySelectorSheet = false }
            )
        }

        if (showSongRadioSheet) {
            ModalBottomSheet(
                onDismissRequest = { showSongRadioSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colors.surface,
                contentColor = colors.textPrimary,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                        .testTag("song_radio_sheet"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SONG RADIO & SIMILAR TRACKS",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 1.sp,
                                color = colors.accentStrong
                            )
                            Text(
                                text = currentSong?.let { "Based on ${it.title}" } ?: "Similar Recommendations",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = {
                                if (songRadioSession.isActive) {
                                    viewModel.stopSongRadio()
                                } else {
                                    currentSong?.let { viewModel.startSongRadio(it, autoPlayFirstAdded = false) }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (songRadioSession.isActive) colors.surfaceTinted else colors.accentStrong,
                                contentColor = if (songRadioSession.isActive) colors.textPrimary else colors.onAccentStrong
                            ),
                            modifier = Modifier.testTag("song_radio_toggle_button")
                        ) {
                            Icon(Icons.Default.Radio, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (songRadioSession.isActive) "Stop Radio" else "Start Radio",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (isLoadingCurrentSongRecs) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = colors.accentStrong, strokeWidth = 2.5.dp)
                        }
                    } else if (currentSongRecommendations.isEmpty()) {
                        Text(
                            text = "Tap Start Radio or Refresh to discover continuous playable songs similar to the current track.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(currentSongRecommendations, key = { idx, s -> "rec_${s.id}_$idx" }) { idx, recSong ->
                                Surface(
                                    onClick = {
                                        viewModel.playSong(recSong, currentSongRecommendations, idx)
                                        showSongRadioSheet = false
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.surfaceTinted,
                                    border = BorderStroke(0.75.dp, colors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ArtworkAlbumView(
                                            song = recSong,
                                            modifier = Modifier.size(44.dp),
                                            cornerRadius = 10.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = recSong.title,
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${recSong.artist} • ${recSong.durationFormatted}",
                                                fontFamily = PlusJakartaFontFamily,
                                                fontSize = 12.sp,
                                                color = colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        TextButton(onClick = { viewModel.addToQueue(recSong) }) {
                                            Text("Queue", color = colors.accentStrong, fontWeight = FontWeight.Bold, fontSize = 12.sp)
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
    }
}

@Composable
private fun PlayerUtilityStrip(
    connectedDevice: String,
    playbackSpeed: Float,
    isOnlineTrack: Boolean,
    isDownloaded: Boolean,
    onDownloadTrack: () -> Unit,
    onOpenOutputDevice: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenStreamQuality: () -> Unit,
    onOpenLyrics: () -> Unit,
    isEqualizerEnabled: Boolean,
    onOpenEqualizer: () -> Unit,
    onToggleFocusMode: () -> Unit,
    onOpenQueue: () -> Unit
) {
    val colors = LocalEditorialColors.current
    val motionState = LocalEffectiveMotionState.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val swipeUpThresholdPx = with(density) { 44.dp.toPx() }
    val velocityUpThresholdPx = with(density) { 480.dp.toPx() }
    val maxPullUpPx = with(density) { 26.dp.toPx() }
    val latestOnOpenQueue by rememberUpdatedState(onOpenQueue)
    val latestMotionState by rememberUpdatedState(motionState)
    val latestSwipeUpThresholdPx by rememberUpdatedState(swipeUpThresholdPx)
    val latestVelocityUpThresholdPx by rememberUpdatedState(velocityUpThresholdPx)
    val latestMaxPullUpPx by rememberUpdatedState(maxPullUpPx)
    val playerGestureConfig = ui.motion.LocalGestureTransitionConfig.current
    val playerAdaptiveController = ui.motion.LocalAdaptiveGestureController.current
    val playerAdaptiveState = ui.motion.LocalAdaptiveGestureState.current
    val playerQueueStyle = remember(playerGestureConfig, motionState, playerAdaptiveState.maxAllowedTier) {
        playerGestureConfig.effectiveStyleFor(
            category = domain.motion.GestureTransitionCategory.QUEUE,
            motion = motionState,
            supportsApi31Blur = motionState.allowRealTimeBlur && playerAdaptiveState.blurBudgetScale > 0.1f,
            maxAllowedTier = playerAdaptiveState.maxAllowedTier
        )
    }
    val latestPlayerGestureConfig by rememberUpdatedState(playerGestureConfig)
    val latestPlayerQueueStyle by rememberUpdatedState(playerQueueStyle)
    var liveDragY by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val stripLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(stripLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                settleJob?.cancel()
                settleJob = null
                liveDragY = 0f
            }
        }
        stripLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            stripLifecycleOwner.lifecycle.removeObserver(observer)
            settleJob?.cancel()
            settleJob = null
        }
    }
    ui.motion.MonitorGestureFramePacing(
        isActive = kotlin.math.abs(liveDragY) > 0.5f || settleJob?.isActive == true,
        controller = playerAdaptiveController
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .graphicsLayer {
                val t = domain.motion.GestureTransitionMath.computeMiniPlayerTransform(
                    style = playerQueueStyle,
                    liveDragX = 0f,
                    liveDragY = liveDragY,
                    maxHorizontalPx = latestMaxPullUpPx * 2f,
                    maxVerticalPx = latestMaxPullUpPx * 1.4f,
                    config = playerGestureConfig
                )
                translationY = t.translationY
                scaleX = t.scaleX.coerceIn(0.92f, 1.04f)
                scaleY = t.scaleY.coerceIn(0.92f, 1.04f)
                alpha = t.alpha.coerceIn(0.75f, 1f)
            }
            .pointerInput(Unit) {
                var dragY = 0f
                val tracker = VelocityTracker()
                fun settleStrip(velY: Float = 0f) {
                    val startY = liveDragY
                    if (startY == 0f) return
                    settleJob?.cancel()
                    if (!latestMotionState.animationsEnabled) {
                        liveDragY = 0f
                        return
                    }
                    val settleSpec = if (latestPlayerGestureConfig.enabled) {
                        ui.motion.SonoraGestureTransitions.settleSpring(latestPlayerQueueStyle, latestPlayerGestureConfig)
                    } else {
                        ui.motion.SonoraMotionSpecs.miniPlayerSettleSpring(latestMotionState)
                    }
                    settleJob = scope.launch {
                        animate(
                            initialValue = startY,
                            targetValue = 0f,
                            initialVelocity = velY.coerceIn(-1200f, 1200f),
                            animationSpec = settleSpec
                        ) { value, _ ->
                            liveDragY = value
                        }
                        liveDragY = 0f
                    }
                }
                detectVerticalDragGestures(
                    onDragStart = {
                        settleJob?.cancel()
                        settleJob = null
                        dragY = 0f
                        tracker.resetTracking()
                    },
                    onDragCancel = {
                        dragY = 0f
                        settleStrip()
                    },
                    onDragEnd = {
                        val velocityY = tracker.calculateVelocity().y
                        val shouldOpen = dragY < -latestSwipeUpThresholdPx ||
                            (velocityY < -latestVelocityUpThresholdPx && dragY < -latestSwipeUpThresholdPx * 0.35f)
                        dragY = 0f
                        if (shouldOpen) {
                            settleJob?.cancel()
                            liveDragY = 0f
                            latestOnOpenQueue()
                        } else {
                            settleStrip(velocityY * 0.2f)
                        }
                    },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        dragY += amount
                        tracker.addPosition(change.uptimeMillis, Offset(0f, dragY))
                        liveDragY = if (dragY < 0f) {
                            ui.motion.MiniPlayerGestureMath.dampedOffset(dragY, latestMaxPullUpPx)
                        } else {
                            0f
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            shape = RoundedCornerShape(22.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            tonalElevation = 2.dp
        ) {
            val fontScale = LocalDensity.current.fontScale
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val baseRequiredWidth = if (isOnlineTrack) 494.dp else 398.dp
                val needsHorizontalScroll = maxWidth < (baseRequiredWidth * fontScale.coerceAtLeast(1f))
                val deviceMaxWidth = when {
                    maxWidth < 340.dp -> 84.dp
                    maxWidth < 390.dp -> 104.dp
                    else -> 132.dp
                }
                val rowScrollModifier = if (needsHorizontalScroll) {
                    Modifier.horizontalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxWidth()
                }
                val buttonWidth = if (maxWidth < 360.dp && !needsHorizontalScroll) 44.dp else 48.dp

                Row(
                    modifier = rowScrollModifier
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = if (needsHorizontalScroll) Arrangement.spacedBy(2.dp) else Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenOutputDevice)
                            .padding(horizontal = 8.dp)
                            .testTag("player_output_device_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Headphones, contentDescription = "Audio Output Device", tint = colors.accentStrong, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = connectedDevice,
                            fontFamily = PlusJakartaFontFamily,
                            color = colors.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = deviceMaxWidth)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onCycleSpeed)
                            .padding(horizontal = 8.dp)
                            .testTag("player_speed_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Speed, contentDescription = "Playback Speed", tint = colors.accentStrong, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${String.format(java.util.Locale.US, "%.2g", playbackSpeed)}x",
                            fontFamily = PlusJakartaFontFamily,
                            color = colors.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onOpenLyrics,
                        modifier = Modifier
                            .width(buttonWidth)
                            .height(48.dp)
                            .testTag("player_utility_lyrics_button")
                    ) {
                        Icon(Icons.Default.Lyrics, contentDescription = "Full-Screen Lyrics", tint = colors.accentStrong, modifier = Modifier.size(18.dp))
                    }

                    IconButton(
                        onClick = onOpenEqualizer,
                        modifier = Modifier
                            .width(buttonWidth)
                            .height(48.dp)
                            .semantics {
                                stateDescription = if (isEqualizerEnabled) "Enabled" else "Disabled"
                            }
                            .testTag("player_equalizer_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isEqualizerEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colors.accentPill,
                                    modifier = Modifier.size(30.dp)
                                ) {}
                            }
                            Icon(
                                imageVector = Icons.Rounded.Equalizer,
                                contentDescription = if (isEqualizerEnabled) "Equalizer (Enabled)" else "Equalizer (Disabled)",
                                tint = if (isEqualizerEnabled) colors.onAccentPill else colors.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                            if (isEqualizerEnabled) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(colors.accentStrong)
                                )
                            }
                        }
                    }

                    if (isOnlineTrack) {
                        IconButton(
                            onClick = onDownloadTrack,
                            modifier = Modifier
                                .width(buttonWidth)
                                .height(48.dp)
                                .testTag("player_download_button")
                        ) {
                            Icon(
                                if (isDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                contentDescription = if (isDownloaded) "Downloaded Offline" else "Download Track",
                                tint = colors.accentStrong,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenStreamQuality,
                            modifier = Modifier
                                .width(buttonWidth)
                                .height(48.dp)
                                .testTag("player_stream_quality_button")
                        ) {
                            Icon(Icons.Default.HighQuality, contentDescription = "Stream Quality", tint = colors.accentStrong, modifier = Modifier.size(18.dp))
                        }
                    }

                    IconButton(
                        onClick = onToggleFocusMode,
                        modifier = Modifier
                            .width(buttonWidth)
                            .height(48.dp)
                            .testTag("player_focus_mode_button")
                    ) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = "Artwork Focus Mode", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                    }

                    IconButton(
                        onClick = onOpenQueue,
                        modifier = Modifier
                            .width(buttonWidth)
                            .height(48.dp)
                            .testTag("player_queue_drawer_button")
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Open Queue", tint = colors.accentStrong, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtworkFocusOverlay(
    song: com.example.model.Song?,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onExitFocus: () -> Unit
) {
    val colors = LocalEditorialColors.current
    val motionState = LocalEffectiveMotionState.current
    val trackDirection = LocalTrackTransitionDirection.current
    val performHaptic = rememberMotionAwareHaptic()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val swipeThresholdPx = with(density) { motionState.swipeThresholdDp.dp.toPx() }
    val velocityThresholdPx = with(density) { motionState.velocityThresholdDpPerSec.dp.toPx() }
    val maxDragPx = with(density) { 88.dp.toPx() }
    val latestMotionState by rememberUpdatedState(motionState)
    val latestSwipeThresholdPx by rememberUpdatedState(swipeThresholdPx)
    val latestVelocityThresholdPx by rememberUpdatedState(velocityThresholdPx)
    val latestMaxDragPx by rememberUpdatedState(maxDragPx)
    val latestOnPlayNext by rememberUpdatedState(onPlayNext)
    val latestOnPlayPrevious by rememberUpdatedState(onPlayPrevious)
    val focusGestureConfig = ui.motion.LocalGestureTransitionConfig.current
    val focusAdaptiveController = ui.motion.LocalAdaptiveGestureController.current
    val focusAdaptiveState = ui.motion.LocalAdaptiveGestureState.current
    val focusStyle = remember(focusGestureConfig, motionState, focusAdaptiveState.maxAllowedTier) {
        focusGestureConfig.effectiveStyleFor(
            category = domain.motion.GestureTransitionCategory.FULL_SCREEN_PLAYER,
            motion = motionState,
            supportsApi31Blur = motionState.allowRealTimeBlur && focusAdaptiveState.blurBudgetScale > 0.1f,
            maxAllowedTier = focusAdaptiveState.maxAllowedTier
        )
    }
    val latestFocusGestureConfig by rememberUpdatedState(focusGestureConfig)
    val latestFocusStyle by rememberUpdatedState(focusStyle)
    var liveDragX by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val focusLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(focusLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                settleJob?.cancel()
                settleJob = null
                liveDragX = 0f
            }
        }
        focusLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            focusLifecycleOwner.lifecycle.removeObserver(observer)
            settleJob?.cancel()
            settleJob = null
        }
    }
    ui.motion.MonitorGestureFramePacing(
        isActive = kotlin.math.abs(liveDragX) > 0.5f || settleJob?.isActive == true,
        controller = focusAdaptiveController
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                var dragX = 0f
                val tracker = VelocityTracker()
                fun settleFocusDrag(velX: Float = 0f) {
                    val startX = liveDragX
                    if (startX == 0f) return
                    settleJob?.cancel()
                    if (!latestMotionState.animationsEnabled) {
                        liveDragX = 0f
                        return
                    }
                    val settleSpec = if (latestFocusGestureConfig.enabled) {
                        ui.motion.SonoraGestureTransitions.settleSpring(latestFocusStyle, latestFocusGestureConfig)
                    } else {
                        ui.motion.SonoraMotionSpecs.artworkSwipeSettleSpring(latestMotionState)
                    }
                    settleJob = scope.launch {
                        animate(
                            initialValue = startX,
                            targetValue = 0f,
                            initialVelocity = velX.coerceIn(-1400f, 1400f),
                            animationSpec = settleSpec
                        ) { value, _ ->
                            liveDragX = value
                        }
                        liveDragX = 0f
                    }
                }
                detectHorizontalDragGestures(
                    onDragStart = {
                        settleJob?.cancel()
                        settleJob = null
                        dragX = 0f
                        tracker.resetTracking()
                    },
                    onDragCancel = {
                        dragX = 0f
                        settleFocusDrag()
                    },
                    onDragEnd = {
                        val velocityX = tracker.calculateVelocity().x
                        val threshold = latestSwipeThresholdPx
                        val triggered = latestMotionState.shouldTriggerSwipe(
                            dragPx = dragX,
                            velocityPxPerSec = velocityX,
                            thresholdPx = threshold,
                            velocityPxThreshold = latestVelocityThresholdPx
                        )
                        if (triggered) {
                            performHaptic(HapticFeedbackType.TextHandleMove)
                            val isLeftSwipe = if (kotlin.math.abs(dragX) > threshold * 0.45f) dragX < 0f else velocityX < 0f
                            if (isLeftSwipe) latestOnPlayNext() else latestOnPlayPrevious()
                        }
                        dragX = 0f
                        settleFocusDrag(velocityX * 0.25f)
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        dragX += amount
                        tracker.addPosition(change.uptimeMillis, Offset(dragX, 0f))
                        if (latestMotionState.animationsEnabled) {
                            liveDragX = ui.motion.MiniPlayerGestureMath.dampedOffset(dragX, latestMaxDragPx)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.accentPill
                ) {
                    Text(
                        text = "FOCUS VIEW",
                        fontFamily = OutfitFontFamily,
                        color = colors.onAccentPill,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                IconButton(
                    onClick = onExitFocus,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("exit_focus_mode_button")
                ) {
                    Icon(Icons.Default.FullscreenExit, contentDescription = "Exit Focus View", tint = colors.textPrimary, modifier = Modifier.size(26.dp))
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        translationX = liveDragX
                    }
                    .shadow(22.dp, RoundedCornerShape(36.dp), ambientColor = colors.shadowColor, spotColor = colors.shadowColor)
                    .clip(RoundedCornerShape(36.dp))
                    .clickable(onClick = {
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    }),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = song?.id,
                    transitionSpec = { SonoraTransitions.trackTransition(trackDirection, motionState) },
                    modifier = Modifier.fillMaxSize(),
                    label = "focusOverlayArtworkTransition"
                ) { _ ->
                    ArtworkAlbumView(
                        song = song,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 36.dp,
                        isPlaying = isPlaying
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(
                    targetState = song?.id,
                    transitionSpec = { SonoraTransitions.metadataTransition(trackDirection, motionState) },
                    label = "focusOverlayMetaTransition"
                ) { _ ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = song?.title ?: "No Track Selected",
                            fontFamily = OutfitFontFamily,
                            color = colors.textPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = song?.artist ?: "Unknown Artist",
                            fontFamily = PlusJakartaFontFamily,
                            color = colors.textSecondary,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    onClick = {
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    },
                    modifier = Modifier.size(64.dp),
                    shape = CircleShape,
                    color = colors.accentStrong,
                    shadowElevation = 8.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = colors.onAccentStrong,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
        }
    }
}

private data class OutputRouteItem(
    val name: String,
    val subtitle: String,
    val icon: ImageVector,
    val isActive: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioOutputDeviceSheet(
    connectedDeviceName: String,
    isTwsConnected: Boolean,
    onDismiss: () -> Unit
) {
    val colors = LocalEditorialColors.current
    val context = LocalContext.current

    val outputDevices = remember(connectedDeviceName, isTwsConnected) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val raw = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList().orEmpty()
        val mapped = raw.mapNotNull { dev ->
            when {
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                        (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) -> {
                    val label = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
                    OutputRouteItem(
                        name = label,
                        subtitle = if (isTwsConnected) "Wireless Hi-Fi • TWS Wide Ready" else "Wireless Bluetooth Route",
                        icon = Icons.Default.BluetoothAudio,
                        isActive = connectedDeviceName.contains(label, ignoreCase = true) || isTwsConnected
                    )
                }
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> {
                    val label = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Wired Headphones"
                    OutputRouteItem(
                        name = label,
                        subtitle = "3.5mm Analog Output",
                        icon = Icons.Default.Headphones,
                        isActive = connectedDeviceName.contains("Wired", ignoreCase = true)
                    )
                }
                dev.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_USB_ACCESSORY -> {
                    val label = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB DAC / Audio"
                    OutputRouteItem(
                        name = label,
                        subtitle = "USB Digital Audio Output",
                        icon = Icons.Default.Usb,
                        isActive = connectedDeviceName.contains("USB", ignoreCase = true)
                    )
                }
                dev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> {
                    OutputRouteItem(
                        name = "Phone Speaker",
                        subtitle = "Built-in Stereo Speaker",
                        icon = Icons.Default.Speaker,
                        isActive = !isTwsConnected && connectedDeviceName.contains("Speaker", ignoreCase = true)
                    )
                }
                else -> null
            }
        }.distinctBy { it.name }

        mapped.ifEmpty {
            listOf(
                OutputRouteItem(
                    name = connectedDeviceName,
                    subtitle = if (isTwsConnected) "Wireless Hi-Fi • Active" else "Active Android Audio Route",
                    icon = if (isTwsConnected) Icons.Default.BluetoothAudio else Icons.Default.Speaker,
                    isActive = true
                )
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "AUDIO OUTPUT",
                        fontFamily = OutfitFontFamily,
                        color = colors.accentStrong,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "Connected Hardware Routes",
                        fontFamily = OutfitFontFamily,
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textPrimary)
                }
            }

            outputDevices.forEach { device ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (device.isActive) colors.accentPill else colors.surfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (device.isActive) colors.accentStrong.copy(alpha = 0.45f) else colors.cardBorder
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = device.icon,
                            contentDescription = null,
                            tint = if (device.isActive) colors.onAccentPill else colors.accentStrong,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = device.name,
                                fontFamily = OutfitFontFamily,
                                color = if (device.isActive) colors.onAccentPill else colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = device.subtitle,
                                fontFamily = PlusJakartaFontFamily,
                                color = if (device.isActive) colors.onAccentPill.copy(alpha = 0.78f) else colors.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                        if (device.isActive) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Active", tint = colors.onAccentPill, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
