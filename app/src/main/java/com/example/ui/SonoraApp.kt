package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.ui.theme.SonoraTheme
import com.example.viewmodel.DownloadFlowUiState
import com.example.viewmodel.SonoraViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.components.CircularFloatingMiniPlayer
import ui.components.FloatingMiniPlayer
import ui.components.MiniPlayerRestorePill
import ui.downloads.ChooseDownloadLocationDialog
import ui.downloads.DownloadManagerScreen
import ui.downloads.DownloadQualitySelectorSheet
import com.example.ui.theme.MayurShapeTokens
import ui.home.FloatingBottomNavigation
import ui.home.HomeScreen
import ui.home.MayurNavigationRail
import ui.home.SearchScreen
import ui.lyrics.FullScreenLyricsScreen
import ui.motion.FloatingPipLayoutMath
import ui.motion.GestureTransitionOverlayHost
import ui.motion.LocalAdaptiveGestureController
import ui.motion.LocalAdaptiveGestureState
import ui.motion.LocalEffectiveMotionState
import ui.motion.LocalSonoraMotionConfig
import ui.motion.MonitorGestureFramePacing
import ui.motion.SonoraGestureTransitions
import ui.motion.SonoraMotionSpecs
import ui.motion.SonoraTransitions
import ui.motion.applyGestureTransitionTransform
import ui.motion.horizontalSwipeNavigation
import ui.motion.rememberAdaptiveGesturePerformanceController
import ui.motion.rememberEffectiveMotionState
import ui.motion.rememberNavigationDebounce
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import domain.home.HomeMusicMode
import domain.video.ChannelDetailUtils
import domain.video.OnlineVideoChannel
import domain.video.OnlineVideoItem
import domain.video.VideoChannelUiState
import ui.online.OnlineMusicScreen
import ui.queue.QueueScreen
import ui.settings.LibraryFolderManagementScreen
import ui.theme.rememberEditorialColors
import ui.video.ChannelDetailScreen
import ui.video.ChannelPlaylistDetailSheet
import ui.video.FloatingVideoMiniPlayer
import ui.video.VideoAccountActionDialog
import ui.video.VideoDownloadQualitySheet
import ui.video.VideoOptionsBottomSheet
import ui.video.VideoPlayerScreen
import ui.video.VideoPlaylistPickerDialog
import ui.video.openOfficialExternalUrl
import ui.video.shareVideoLink

@Composable
fun SonoraApp(
    viewModel: SonoraViewModel,
    isIntroOverlayActive: Boolean = false,
    showNewYear2027Popup: Boolean = false,
    onDismissNewYear2027Popup: () -> Unit = {},
    onVideoViewportBoundsChanged: ((android.graphics.Rect?) -> Unit)? = null
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicPalette by viewModel.dynamicPalette.collectAsStateWithLifecycle()
    val dynamicBackdropRuntimeState by viewModel.dynamicBackdropRuntimeState.collectAsStateWithLifecycle()
    val homeThemeMode by viewModel.homeThemeMode.collectAsStateWithLifecycle()
    val customAccentArgb by viewModel.homeCustomAccentArgb.collectAsStateWithLifecycle()
    val reduceAnimations by viewModel.reduceAnimations.collectAsStateWithLifecycle()
    val motionConfig by viewModel.motionConfig.collectAsStateWithLifecycle()
    val gestureTransitionConfig by viewModel.gestureTransitionConfig.collectAsStateWithLifecycle()
    val motionState = rememberEffectiveMotionState(motionConfig)
    val effectiveReduceAnimations = reduceAnimations || !motionState.animationsEnabled
    val currentSong by viewModel.currentSong.collectAsStateWithLifecycle()
    val trackDirection by viewModel.trackTransitionDirection.collectAsStateWithLifecycle()
    val profileOnboardingState by viewModel.profileOnboardingState.collectAsStateWithLifecycle()
    val musicTasteOnboardingState by viewModel.musicTasteOnboardingState.collectAsStateWithLifecycle()
    val musicTasteProfile by viewModel.musicTasteProfile.collectAsStateWithLifecycle()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val tabStateHolder = rememberSaveableStateHolder()
    val navDebounce = rememberNavigationDebounce()

    LaunchedEffect(systemDark) {
        viewModel.updateSystemDarkTheme(systemDark)
    }

    val showMoviesTab by viewModel.isMoviesTabEnabled.collectAsStateWithLifecycle()
    var currentTab by remember { mutableIntStateOf(0) } // 0 = Home, 1 = Search, 2 = Library, 3 = Online, 4 = Movies (conditional)
    var isMoviesAtRoot by remember { mutableStateOf(true) }
    LaunchedEffect(showMoviesTab) {
        if (!showMoviesTab && currentTab == 4) {
            currentTab = 0
            isMoviesAtRoot = true
        }
    }
    var launchOnlineSearch by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }
    var isNowPlayingExpanded by remember { mutableStateOf(false) }
    var showPlaylistsScreen by remember { mutableStateOf(false) }
    var showPlaylistImportScreen by remember { mutableStateOf(false) }
    var showQueueScreen by remember { mutableStateOf(false) }
    var showFolderManagementScreen by remember { mutableStateOf(false) }
    var showDynamicThemeScreen by remember { mutableStateOf(false) }
    var showMusicPlayerHubScreen by remember { mutableStateOf(false) }
    var showDownloadManagerScreen by remember { mutableStateOf(false) }
    var showLyricsScreen by remember { mutableStateOf(false) }
    var showMayurEqualizerScreen by remember { mutableStateOf(false) }
    var showMusicAnalyticsScreen by remember { mutableStateOf(false) }
    var showRecap2026Screen by remember { mutableStateOf(false) }
    var showMusicTasteScreen by remember { mutableStateOf(false) }
    val recap2026State by viewModel.recap2026State.collectAsStateWithLifecycle()
    val recap2026PlaylistSaved by viewModel.recap2026PlaylistSaved.collectAsStateWithLifecycle()
    val recap2026StatusMessage by viewModel.recap2026StatusMessage.collectAsStateWithLifecycle()
    val recap2026ShowEntry = when (val r = recap2026State) {
        is domain.recap.Recap2026UiState.Ready -> r.showLibraryEntry
        is domain.recap.Recap2026UiState.NotEligible -> r.showLibraryEntry
        else -> false
    }
    var showAchievementsScreen by remember { mutableStateOf(false) }
    var showPetWardrobeScreen by remember { mutableStateOf(false) }
    var showAuthScreen by remember { mutableStateOf(false) }
    var authInitialMode by remember { mutableStateOf(domain.auth.AuthScreenMode.SIGN_IN) }
    var musicTasteEditMode by remember { mutableStateOf<domain.onboarding.MusicTasteEditLaunchMode?>(null) }
    var openLibraryDownloadsTrigger by remember { mutableIntStateOf(0) }
    var showBackdropStudioScreen by remember { mutableStateOf(false) }
    var backdropStudioTargetScreen by remember { mutableStateOf<domain.backdrop.BackdropScreenId?>(null) }

    // Two-stage mini-player visual state (Stage 1: circular, Stage 2: dismissed while playback stays active)
    var isMiniPlayerCircular by rememberSaveable { mutableStateOf(false) }
    var isMiniPlayerDismissed by rememberSaveable { mutableStateOf(false) }
    var hadSongBefore by remember { mutableStateOf(currentSong != null) }
    LaunchedEffect(currentSong != null) {
        val hasSongNow = currentSong != null
        if (!hadSongBefore && hasSongNow) {
            isMiniPlayerCircular = false
            isMiniPlayerDismissed = false
        } else if (!hasSongNow) {
            isMiniPlayerCircular = false
            isMiniPlayerDismissed = false
        }
        hadSongBefore = hasSongNow
    }

    // Hoisted Queue LazyListState so returning to the player and reopening Queue preserves scroll position
    val queueListState = rememberLazyListState()

    // Session-persistent in-app floating video PiP size and safe-area anchor
    var floatingPipWidthFraction by rememberSaveable {
        mutableFloatStateOf(FloatingPipLayoutMath.DEFAULT_WIDTH_FRACTION)
    }
    var floatingPipNormalizedX by rememberSaveable { mutableFloatStateOf(1f) }
    var floatingPipNormalizedY by rememberSaveable { mutableFloatStateOf(1f) }

    val downloadFlowState by viewModel.downloadFlowState.collectAsState()
    val downloadFeedbackMessage by viewModel.downloadFeedbackMessage.collectAsState()
    val libraryFeedbackMessage by viewModel.libraryFeedbackMessage.collectAsState()
    val sessionRestoreNotice by viewModel.sessionRestoreNotice.collectAsState()
    val homeMusicMode by viewModel.homeMusicMode.collectAsState()
    val librarySectionMode by viewModel.librarySectionMode.collectAsState()
    val pendingVideoDownload by viewModel.pendingVideoDownload.collectAsState()
    val downloadLocationConfig by viewModel.downloadLocationConfig.collectAsState()
    val appUpdateDialogState by viewModel.appUpdateDialogState.collectAsState()
    val postUpdateReminder by viewModel.postUpdateReminder.collectAsState()
    val pendingAchievementNotifications by viewModel.pendingAchievementNotifications.collectAsStateWithLifecycle()
    val authSessionState by viewModel.authSessionState.collectAsStateWithLifecycle()
    val featureSignInPrompt by viewModel.featureSignInPrompt.collectAsStateWithLifecycle()
    val pendingReturnFeature by viewModel.pendingReturnFeature.collectAsStateWithLifecycle()
    val appScope = rememberCoroutineScope()

    LaunchedEffect(authSessionState.isSignedIn) {
        if (authSessionState.isSignedIn && showAuthScreen && pendingReturnFeature != null) {
            showAuthScreen = false
        }
    }

    val videoChromeState by viewModel.videoController.playerChromeState.collectAsStateWithLifecycle()
    val videoChannelState by viewModel.videoController.channelState.collectAsStateWithLifecycle()
    val videoChannelPlaylistState by viewModel.videoController.channelPlaylistState.collectAsStateWithLifecycle()
    val videoAuthState by viewModel.videoController.authState.collectAsStateWithLifecycle()
    val videoAccountActionPrompt by viewModel.videoController.pendingAccountActionPrompt.collectAsStateWithLifecycle()
    val videoFeedbackMessage by viewModel.videoController.feedbackMessage.collectAsStateWithLifecycle()
    var videoOptionsTarget by remember { mutableStateOf<OnlineVideoItem?>(null) }
    var videoPlaylistPickerTarget by remember { mutableStateOf<OnlineVideoItem?>(null) }

    LaunchedEffect(downloadFeedbackMessage) {
        if (downloadFeedbackMessage != null) {
            delay(4200L)
            viewModel.clearDownloadFeedback()
        }
    }

    LaunchedEffect(libraryFeedbackMessage) {
        if (libraryFeedbackMessage != null) {
            delay(3600L)
            viewModel.clearLibraryFeedback()
        }
    }

    LaunchedEffect(videoFeedbackMessage) {
        if (videoFeedbackMessage != null) {
            delay(3600L)
            viewModel.videoController.clearFeedback()
        }
    }

    val playlistImportState by viewModel.playlistImportController.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(playlistImportState.pendingOpenImportScreen) {
        if (playlistImportState.pendingOpenImportScreen) {
            showPlaylistImportScreen = true
            viewModel.playlistImportController.consumePendingOpenImportScreen()
        }
    }

    val context = LocalContext.current

    val downloadFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        viewModel.onDownloadFolderSelected(uri)
    }

    val lrcImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLrcFile(uri)
        }
    }

    // Strictly request ONLY the offline audio media permission required for local music scanning.
    val audioMediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.loadLocalSongs()
        }
    }

    val apkInstallerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onPackageInstallerReturnedWithoutUpgrade(
            wasCancelled = result.resultCode == Activity.RESULT_CANCELED
        )
    }

    val unknownSourcesSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        appScope.launch {
            when (val prep = viewModel.onReturnedFromUnknownAppSourcesSettings()) {
                is data.update.InstallPreparationResult.LaunchInstaller -> {
                    runCatching { apkInstallerLauncher.launch(prep.installIntent) }
                        .onFailure { viewModel.onPackageInstallerReturnedWithoutUpgrade(wasCancelled = false) }
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(profileOnboardingState, musicTasteOnboardingState, isIntroOverlayActive) {
        if (isIntroOverlayActive ||
            profileOnboardingState != data.preferences.ProfileOnboardingState.COMPLETED ||
            musicTasteOnboardingState != domain.onboarding.MusicTasteOnboardingState.COMPLETED
        ) {
            return@LaunchedEffect
        }
        viewModel.triggerAppUpdateLaunchFlow()
        val missingMediaPermissions = domain.permissions.RequiredMediaPermissionPolicy
            .missingRuntimePermissions(context)
        if (missingMediaPermissions.isNotEmpty()) {
            audioMediaPermissionLauncher.launch(missingMediaPermissions.first())
        }
    }

    val baseEditorialColors = rememberEditorialColors(
        mode = homeThemeMode,
        customAccentArgb = customAccentArgb,
        dynamicPalette = dynamicPalette,
        reduceAnimations = effectiveReduceAnimations,
        animatedColorsEnabled = motionState.animatedAlbumColorsEnabled,
        colorDurationMs = motionState.durationMillis(SonoraMotionSpecs.COLOR_TRANSITION_MS, essential = true)
    )
    val ny2027Phase by viewModel.newYear2027Phase.collectAsStateWithLifecycle()
    val ny2027Settings by viewModel.newYear2027Settings.collectAsStateWithLifecycle()
    val ny2027RuntimeState = remember(ny2027Phase, ny2027Settings, effectiveReduceAnimations) {
        ui.celebration.NewYear2027RuntimeState(
            phase = ny2027Phase,
            settings = ny2027Settings,
            globalReduceAnimations = effectiveReduceAnimations
        )
    }
    val editorialColors = remember(baseEditorialColors, ny2027RuntimeState) {
        ui.celebration.applyNewYear2027SeasonalOverlay(baseEditorialColors, ny2027RuntimeState)
    }

    val sharedBackdropClock = remember { ui.backdrop.BackdropSharedClock() }
    val (adaptiveGestureController, adaptiveGestureState) = rememberAdaptiveGesturePerformanceController(motionState)

    ui.layout.ProvideResponsiveWindowMetrics { responsiveMetrics ->
    CompositionLocalProvider(
        LocalSonoraMotionConfig provides motionConfig,
        LocalEffectiveMotionState provides motionState,
        ui.motion.LocalGestureTransitionConfig provides gestureTransitionConfig,
        LocalAdaptiveGestureController provides adaptiveGestureController,
        LocalAdaptiveGestureState provides adaptiveGestureState,
        ui.backdrop.LocalDynamicBackdropState provides dynamicBackdropRuntimeState,
        ui.backdrop.LocalBackdropMusicReactiveState provides viewModel.backdropMusicReactiveState,
        ui.backdrop.LocalBackdropSharedClock provides sharedBackdropClock,
        ui.celebration.LocalNewYear2027State provides ny2027RuntimeState,
        ui.backdrop.LocalBackdropStudioLauncher provides { targetScreen ->
            backdropStudioTargetScreen = targetScreen
            showBackdropStudioScreen = true
        }
    ) {
        SonoraTheme(
            themeMode = themeMode,
            dynamicPalette = dynamicPalette,
            editorialColors = editorialColors,
            reduceAnimations = effectiveReduceAnimations
        ) {
            // Dedicated Android System PiP mode: render ONLY the active Media3 video surface
            // edge-to-edge, completely excluding Home, Bottom Navigation, Music Mini-Player,
            // recommendations, banners, sheets, and dialogs from the PiP window.
            if (videoChromeState.shouldRenderSystemPipOnly) {
                val pipVideoPlayerState by viewModel.videoController.playerState.collectAsStateWithLifecycle()
                ui.video.SystemPipVideoScreen(
                    playerState = pipVideoPlayerState,
                    colors = editorialColors,
                    onAttachSurfaceView = { viewModel.videoController.attachVideoSurfaceView(it) },
                    onDetachSurfaceView = { viewModel.videoController.detachVideoSurfaceView(it) },
                    onAttachTextureView = { viewModel.videoController.attachVideoSurface(it) },
                    onDetachTextureView = { viewModel.videoController.detachVideoSurface(it) }
                )
                return@SonoraTheme
            }

            when (profileOnboardingState) {
                data.preferences.ProfileOnboardingState.LOADING -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color.Black)
                            .testTag("onboarding_loading_gate")
                    )
                    return@SonoraTheme
                }
                data.preferences.ProfileOnboardingState.REQUIRED -> {
                    ui.onboarding.FirstLaunchProfileOnboardingScreen(
                        colors = editorialColors,
                        reduceAnimations = effectiveReduceAnimations,
                        onCompleteProfile = { name, photoUri ->
                            viewModel.completeFirstLaunchProfile(name, photoUri)
                        }
                    )
                    return@SonoraTheme
                }
                data.preferences.ProfileOnboardingState.COMPLETED -> Unit
            }

            when (musicTasteOnboardingState) {
                domain.onboarding.MusicTasteOnboardingState.LOADING -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color.Black)
                            .testTag("music_taste_loading_gate")
                    )
                    return@SonoraTheme
                }
                domain.onboarding.MusicTasteOnboardingState.REQUIRED -> {
                    val musicTasteArtistState by viewModel.musicTasteArtistState.collectAsStateWithLifecycle()
                    val musicTasteDiscoveryState by viewModel.musicTasteDiscoveryState.collectAsStateWithLifecycle()
                    val musicTastePreviewState by viewModel.musicTastePreviewState.collectAsStateWithLifecycle()
                    ui.onboarding.MusicTasteOnboardingScreen(
                        colors = editorialColors,
                        reduceAnimations = effectiveReduceAnimations,
                        launchMode = domain.onboarding.MusicTasteEditLaunchMode.FULL_ONBOARDING,
                        profile = musicTasteProfile,
                        artistState = musicTasteArtistState,
                        discoveryState = musicTasteDiscoveryState,
                        previewState = musicTastePreviewState,
                        onLoadInitialArtists = { viewModel.loadInitialTasteArtists(it) },
                        onSearchArtists = { viewModel.searchTasteArtists(it) },
                        onToggleArtist = { viewModel.toggleTasteArtist(it) },
                        onClearArtists = { viewModel.clearTasteArtists() },
                        onToggleGenre = { viewModel.toggleTasteGenre(it) },
                        onClearGenres = { viewModel.clearTasteGenres() },
                        onLoadDiscoverySession = { viewModel.loadTasteDiscoverySession(it) },
                        onDecideTrack = { track, decision -> viewModel.decideTasteDiscoveryTrack(track, decision) },
                        onTogglePreview = { viewModel.toggleTasteDiscoveryPreview(it) },
                        onStopPreview = { viewModel.stopTasteDiscoveryPreview() },
                        onPreviousTrack = { viewModel.stepBackTasteDiscoveryTrack() },
                        onNextTrack = { viewModel.stepNextTasteDiscoveryTrack() },
                        onClearDiscoverySelections = { viewModel.clearTasteDiscoverySessionSelections() },
                        onSkipOnboarding = { viewModel.skipMusicTasteOnboarding() },
                        onCompleteOnboarding = { viewModel.completeMusicTasteOnboarding() },
                        onDismissEditMode = { viewModel.completeMusicTasteOnboarding() }
                    )
                    return@SonoraTheme
                }
                domain.onboarding.MusicTasteOnboardingState.COMPLETED -> Unit
            }

            val pushEnter = SonoraGestureTransitions.enterTransition(
                category = domain.motion.GestureTransitionCategory.BACK_NAVIGATION,
                config = gestureTransitionConfig,
                motion = motionState
            )
            val pushExit = SonoraGestureTransitions.exitTransition(
                category = domain.motion.GestureTransitionCategory.BACK_NAVIGATION,
                config = gestureTransitionConfig,
                motion = motionState
            )
            val modalEnter = SonoraGestureTransitions.enterTransition(
                category = domain.motion.GestureTransitionCategory.FULL_SCREEN_PLAYER,
                config = gestureTransitionConfig,
                motion = motionState,
                vertical = true
            )
            val modalExit = SonoraGestureTransitions.exitTransition(
                category = domain.motion.GestureTransitionCategory.FULL_SCREEN_PLAYER,
                config = gestureTransitionConfig,
                motion = motionState,
                vertical = true
            )

            val isVideoPlayerExpanded = videoChromeState.hasActiveVideo && videoChromeState.isPlayerExpanded
            val isChannelDetailOpen = videoChannelState !is VideoChannelUiState.Idle

            // Ordered back-stack dismissal matching exact visual Z-order (topmost overlay first)
            BackHandler(enabled = isVideoPlayerExpanded) {
                if (videoChromeState.isFullScreenLandscape) {
                    viewModel.videoController.setFullScreenLandscape(false)
                } else {
                    viewModel.videoController.minimizeVideoPlayer()
                }
            }
            BackHandler(enabled = isChannelDetailOpen && !isVideoPlayerExpanded) {
                viewModel.videoController.dismissChannelProfile()
            }
            val isRewardsOverlayOpen = showAchievementsScreen || showPetWardrobeScreen
            val isMusicTasteOverlayOpen = showMusicTasteScreen || musicTasteEditMode != null
            BackHandler(enabled = showPetWardrobeScreen && !isChannelDetailOpen && !isVideoPlayerExpanded) {
                showPetWardrobeScreen = false
            }
            BackHandler(enabled = showAchievementsScreen && !showPetWardrobeScreen && !isChannelDetailOpen && !isVideoPlayerExpanded) {
                showAchievementsScreen = false
            }
            BackHandler(enabled = showMusicTasteScreen && musicTasteEditMode == null && !isRewardsOverlayOpen && !isChannelDetailOpen && !isVideoPlayerExpanded) {
                showMusicTasteScreen = false
            }
            BackHandler(enabled = showRecap2026Screen) {
                showRecap2026Screen = false
            }
            BackHandler(enabled = showMusicAnalyticsScreen && !showRecap2026Screen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isChannelDetailOpen && !isVideoPlayerExpanded) {
                showMusicAnalyticsScreen = false
            }
            BackHandler(enabled = showMayurEqualizerScreen && !isChannelDetailOpen && !isVideoPlayerExpanded) {
                showMayurEqualizerScreen = false
            }
            BackHandler(enabled = showLyricsScreen && !showMayurEqualizerScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isChannelDetailOpen && !isVideoPlayerExpanded) {
                showLyricsScreen = false
            }
            BackHandler(enabled = showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showDownloadManagerScreen = false
            }
            BackHandler(enabled = showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showMusicPlayerHubScreen = false
            }
            BackHandler(enabled = showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showDynamicThemeScreen = false
            }
            BackHandler(enabled = showQueueScreen && !showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showQueueScreen = false
            }
            BackHandler(enabled = showFolderManagementScreen && !showQueueScreen && !showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showFolderManagementScreen = false
            }
            BackHandler(enabled = isNowPlayingExpanded && !showFolderManagementScreen && !showQueueScreen && !showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                isNowPlayingExpanded = false
            }
            BackHandler(enabled = showPlaylistImportScreen && !isNowPlayingExpanded && !showFolderManagementScreen && !showQueueScreen && !showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showPlaylistImportScreen = false
            }
            BackHandler(enabled = showPlaylistsScreen && !showPlaylistImportScreen && !isNowPlayingExpanded && !showFolderManagementScreen && !showQueueScreen && !showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showPlaylistsScreen = false
            }
            BackHandler(enabled = showSettingsScreen && !showPlaylistsScreen && !showPlaylistImportScreen && !isNowPlayingExpanded && !showFolderManagementScreen && !showQueueScreen && !showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                showSettingsScreen = false
            }
            BackHandler(enabled = currentTab != 0 && !(currentTab == 4 && !isMoviesAtRoot) && !showSettingsScreen && !showPlaylistsScreen && !showPlaylistImportScreen && !isNowPlayingExpanded && !showFolderManagementScreen && !showQueueScreen && !showDynamicThemeScreen && !showMusicPlayerHubScreen && !showDownloadManagerScreen && !showLyricsScreen && !showMusicAnalyticsScreen && !isMusicTasteOverlayOpen && !isRewardsOverlayOpen && !isVideoPlayerExpanded) {
                currentTab = 0
            }

            val showBottomChrome = !isVideoPlayerExpanded &&
                !isNowPlayingExpanded &&
                !showMayurEqualizerScreen &&
                !showLyricsScreen &&
                !showRecap2026Screen &&
                !showMusicAnalyticsScreen &&
                !showMusicTasteScreen &&
                !showAchievementsScreen &&
                !showPetWardrobeScreen &&
                musicTasteEditMode == null &&
                !showPlaylistsScreen &&
                !showPlaylistImportScreen &&
                !showQueueScreen &&
                !showFolderManagementScreen &&
                !showDynamicThemeScreen &&
                !showMusicPlayerHubScreen &&
                !showDownloadManagerScreen &&
                !showSettingsScreen &&
                !showAuthScreen

            // Shared bottom mini-player visibility (single source of truth)
            val showVideoMiniPlayer = videoChromeState.isVideoMiniPlayerVisible
            val isInOnlineVideoExperience = domain.player.MusicMiniPlayerVisibilityPolicy.isInOnlineVideoExperience(
                currentTab = currentTab,
                homeMusicMode = homeMusicMode,
                librarySectionMode = librarySectionMode,
                isVideoPlayerExpanded = isVideoPlayerExpanded,
                isVideoMiniPlayerVisible = showVideoMiniPlayer,
                isChannelDetailOpen = isChannelDetailOpen
            )
            val miniPlayerVisualState = domain.player.MusicMiniPlayerVisibilityPolicy.resolveVisualState(
                hasCurrentSong = currentSong != null,
                isInOnlineVideoExperience = isInOnlineVideoExperience,
                isCircularCollapsed = isMiniPlayerCircular,
                isDismissedByUser = isMiniPlayerDismissed
            )
            val showMusicMiniPlayer = miniPlayerVisualState == domain.player.MiniPlayerVisualState.EXPANDED_BAR

            val appLifecycleOwner = LocalLifecycleOwner.current
            var tabContainerSize by remember { mutableStateOf(IntSize(1, 1)) }
            var tabDragProgress by remember { mutableFloatStateOf(0f) }
            var tabDragOriginX by remember { mutableFloatStateOf(0.5f) }
            var tabDragOriginY by remember { mutableFloatStateOf(0.5f) }
            val tabSettleAnim = remember { androidx.compose.animation.core.Animatable(0f) }
            var tabSettleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            val tabTransitionStyle = remember(gestureTransitionConfig, motionState, adaptiveGestureState.maxAllowedTier) {
                gestureTransitionConfig.effectiveStyleFor(
                    category = domain.motion.GestureTransitionCategory.BOTTOM_NAVIGATION,
                    motion = motionState,
                    supportsApi31Blur = motionState.allowRealTimeBlur && adaptiveGestureState.blurBudgetScale > 0.1f,
                    maxAllowedTier = adaptiveGestureState.maxAllowedTier
                )
            }
            MonitorGestureFramePacing(
                isActive = kotlin.math.abs(tabDragProgress) > 0.002f || tabSettleAnim.isRunning,
                controller = adaptiveGestureController
            )
            val appCoroutineScope = rememberCoroutineScope()

            DisposableEffect(appLifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) {
                        tabSettleJob?.cancel()
                        tabSettleJob = null
                        tabDragProgress = 0f
                    }
                }
                appLifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    appLifecycleOwner.lifecycle.removeObserver(observer)
                    tabSettleJob?.cancel()
                    tabSettleJob = null
                }
            }

            val useNavigationRail = responsiveMetrics.widthClass == domain.layout.WindowWidthClass.EXPANDED

            Box(modifier = Modifier.fillMaxSize()) {
                // 1. Primary Destinations (Home <-> Search <-> Library <-> Online)
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        SonoraGestureTransitions.contentTransform(
                            category = domain.motion.GestureTransitionCategory.BOTTOM_NAVIGATION,
                            forward = targetState >= initialState,
                            config = gestureTransitionConfig,
                            motion = motionState
                        )
                    },
                    label = "main_tab_transition",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = if (showBottomChrome && useNavigationRail) 80.dp else 0.dp)
                        .onSizeChanged { tabContainerSize = it }
                        .applyGestureTransitionTransform(
                            axis = domain.motion.GestureTransitionAxis.HORIZONTAL,
                            supportsBlur = motionState.allowRealTimeBlur && adaptiveGestureState.blurBudgetScale > 0.1f,
                            simplifyPerspective = adaptiveGestureState.shouldSimplifyPerspective,
                            blurBudgetScale = adaptiveGestureState.blurBudgetScale
                        ) {
                            val progress = tabDragProgress
                            if (kotlin.math.abs(progress) <= 0.002f) {
                                domain.motion.GestureLayerTransform.IDENTITY
                            } else {
                                val widthPx = tabContainerSize.width.toFloat().coerceAtLeast(1f)
                                val heightPx = tabContainerSize.height.toFloat().coerceAtLeast(1f)
                                val maxDrag = widthPx * 0.28f
                                val raw = domain.motion.GestureTransitionMath.computeTransform(
                                    style = tabTransitionStyle,
                                    progress = progress,
                                    isIncoming = false,
                                    widthPx = widthPx,
                                    heightPx = heightPx,
                                    axis = domain.motion.GestureTransitionAxis.HORIZONTAL,
                                    config = gestureTransitionConfig,
                                    originX = tabDragOriginX,
                                    originY = tabDragOriginY
                                )
                                raw.copy(
                                    translationX = raw.translationX.coerceIn(-maxDrag, maxDrag),
                                    alpha = raw.alpha.coerceIn(0.45f, 1f)
                                )
                            }
                        }
                        .horizontalSwipeNavigation(
                            enabled = showBottomChrome && currentTab != 0,
                            motion = motionState,
                            onSwipeLeft = {
                                val maxTab = if (showMoviesTab) 4 else 3
                                if (currentTab < maxTab) navDebounce.tryNavigate { currentTab += 1 }
                            },
                            onSwipeRight = {
                                if (currentTab > 0) navDebounce.tryNavigate { currentTab -= 1 }
                            },
                            onDragOrigin = { ox, oy ->
                                tabDragOriginX = ox
                                tabDragOriginY = oy
                            },
                            onDragProgress = { progress ->
                                tabSettleJob?.cancel()
                                tabSettleJob = null
                                val maxTab = if (showMoviesTab) 4 else 3
                                val canMove = (progress > 0f && currentTab < maxTab) || (progress < 0f && currentTab > 0)
                                tabDragProgress = if (canMove) {
                                    (progress * 0.65f).coerceIn(-0.65f, 0.65f)
                                } else {
                                    domain.motion.GestureTransitionMath.applyElasticResistance(
                                        signedDistancePx = progress * 0.22f,
                                        maxSpanPx = 0.20f,
                                        elasticity = gestureTransitionConfig.elasticity
                                    ).coerceIn(-0.18f, 0.18f)
                                }
                            },
                            onDragEnd = { _, _, _ ->
                                val startVal = tabDragProgress
                                if (kotlin.math.abs(startVal) > 0.002f) {
                                    tabSettleJob?.cancel()
                                    if (!motionState.animationsEnabled) {
                                        tabDragProgress = 0f
                                    } else {
                                        tabSettleJob = appCoroutineScope.launch {
                                            tabSettleAnim.snapTo(startVal)
                                            tabSettleAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = SonoraGestureTransitions.settleSpring(
                                                    style = tabTransitionStyle,
                                                    config = gestureTransitionConfig
                                                )
                                            ) {
                                                tabDragProgress = value
                                            }
                                            tabDragProgress = 0f
                                        }
                                    }
                                }
                            }
                        )
                ) { tab ->
                    tabStateHolder.SaveableStateProvider(key = "primary_tab_$tab") {
                        when (tab) {
                            0 -> HomeScreen(
                                viewModel = viewModel,
                                colors = editorialColors,
                                screenVisible = !isIntroOverlayActive && showBottomChrome && currentTab == 0,
                                onOpenSettings = { navDebounce.tryNavigate { showSettingsScreen = true } },
                                onNavigateToSearch = { navDebounce.tryNavigate { currentTab = 1 } },
                                onOpenMusicAnalytics = { navDebounce.tryNavigate { showMusicAnalyticsScreen = true } },
                                onOpenRecap2026 = { navDebounce.tryNavigate { showRecap2026Screen = true } },
                                showRecap2026Entry = recap2026ShowEntry,
                                onOpenMusicTaste = { navDebounce.tryNavigate { showMusicTasteScreen = true } },
                                onOpenAchievements = { navDebounce.tryNavigate { showAchievementsScreen = true } },
                                onOpenPetWardrobe = { navDebounce.tryNavigate { showPetWardrobeScreen = true } },
                                onOpenAuth = { mode ->
                                    navDebounce.tryNavigate {
                                        authInitialMode = mode
                                        showAuthScreen = true
                                    }
                                },
                                onNavigateToLibrary = { navDebounce.tryNavigate { currentTab = 2 } },
                                onOpenOnlineMusic = { navDebounce.tryNavigate { currentTab = 3 } },
                                onOpenNowPlaying = { navDebounce.tryNavigate { isNowPlayingExpanded = true } },
                                onOpenPlaylists = { navDebounce.tryNavigate { showPlaylistsScreen = true } },
                                onOpenQueue = { navDebounce.tryNavigate { showQueueScreen = true } },
                                onOpenMayurEq = { navDebounce.tryNavigate { showMayurEqualizerScreen = true } },
                                onOpenDynamicColors = { navDebounce.tryNavigate { showDynamicThemeScreen = true } },
                                onOpenPlayerStyles = { navDebounce.tryNavigate { showMusicPlayerHubScreen = true } }
                            )
                            1 -> SearchScreen(
                                viewModel = viewModel,
                                colors = editorialColors,
                                onOpenSettings = { navDebounce.tryNavigate { showSettingsScreen = true } },
                                onSearchOnline = { queryText ->
                                    viewModel.updateOnlineSearchQuery(queryText)
                                    if (queryText.isNotBlank()) {
                                        viewModel.executeOnlineSearch(queryText)
                                    }
                                    launchOnlineSearch = true
                                    currentTab = 3
                                }
                            )
                            2 -> LibraryScreen(
                                viewModel = viewModel,
                                onOpenFolderManagement = { navDebounce.tryNavigate { showFolderManagementScreen = true } },
                                onOpenPlaylists = { navDebounce.tryNavigate { showPlaylistsScreen = true } },
                                onOpenDownloadManager = { navDebounce.tryNavigate { showDownloadManagerScreen = true } },
                                onOpenOnlineMusic = { navDebounce.tryNavigate { currentTab = 3 } },
                                onOpenOnlineVideo = {
                                    viewModel.setHomeMusicMode(HomeMusicMode.ONLINE_VIDEO)
                                    currentTab = 0
                                },
                                onOpenPlaylistImport = { navDebounce.tryNavigate { showPlaylistImportScreen = true } },
                                openDownloadsTrigger = openLibraryDownloadsTrigger
                            )
                            3 -> OnlineMusicScreen(
                                viewModel = viewModel,
                                colors = editorialColors,
                                initialSearchOpen = launchOnlineSearch,
                                onInitialSearchConsumed = { launchOnlineSearch = false },
                                onOpenSettings = { navDebounce.tryNavigate { showSettingsScreen = true } },
                                onOpenNowPlaying = { navDebounce.tryNavigate { isNowPlayingExpanded = true } }
                            )
                            4 -> if (showMoviesTab) {
                                ui.movies.MoviesNavigationHost(
                                    controller = viewModel.moviesUiController,
                                    onAtRootChanged = { isMoviesAtRoot = it }
                                )
                            }
                        }
                    }
                }

                val activeNavColors = ui.theme.LocalEditorialColors.current
                // 1b. Adaptive Material 3 NavigationRail for Expanded windows (tablets / large landscape)
                if (showBottomChrome && useNavigationRail) {
                    MayurNavigationRail(
                        selectedIndex = currentTab,
                        colors = activeNavColors,
                        showMoviesTab = showMoviesTab,
                        onSelectTab = { targetTab ->
                            if (targetTab != currentTab) {
                                navDebounce.tryNavigate { currentTab = targetTab }
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                }

                // 2. Persistent Floating Audio Mini-Player + Floating Pill Bottom Navigation
                // (In-app floating video PiP and circular floating mini-player are mounted in dedicated
                // safe-area overlay layers so playback and gestures work cleanly across tabs.)
                if (showBottomChrome) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(
                                start = responsiveMetrics.cutoutStartDp.dp + if (useNavigationRail) 80.dp else 0.dp,
                                end = responsiveMetrics.cutoutEndDp.dp,
                                bottom = if (useNavigationRail) 12.dp else 0.dp
                            )
                            .navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(if (responsiveMetrics.isUltraShortScreen) 2.dp else 4.dp)
                    ) {
                        if (!showVideoMiniPlayer) {
                            AnimatedVisibility(
                                visible = showMusicMiniPlayer && currentSong != null,
                                enter = SonoraTransitions.miniPlayerEnter(motionState),
                                exit = SonoraTransitions.miniPlayerExit(motionState)
                            ) {
                                // Collect only low-frequency status summary at the FloatingMiniPlayer host so
                                // progress ticks and 20-30Hz visualizer updates never recompose the mini-player shell
                                // or bottom chrome while scrolling Home.
                                val miniPlaybackSummary by viewModel.playbackStatusSummary.collectAsStateWithLifecycle()
                                val miniShellPlaybackInfo = remember(miniPlaybackSummary, currentSong?.durationMs) {
                                    com.example.model.PlaybackInfo(
                                        isPlaying = miniPlaybackSummary.isPlaying,
                                        isBuffering = miniPlaybackSummary.isBuffering,
                                        durationMs = currentSong?.durationMs ?: 0L,
                                        playbackStage = miniPlaybackSummary.playbackStage,
                                        statusMessage = miniPlaybackSummary.statusMessage,
                                        playbackError = miniPlaybackSummary.playbackError,
                                        playbackErrorKind = miniPlaybackSummary.playbackErrorKind
                                    )
                                }
                                val miniPlayerStyle by viewModel.miniPlayerStyle.collectAsStateWithLifecycle()
                                val miniQueue by viewModel.queue.collectAsStateWithLifecycle()
                                val miniQueueIndex by viewModel.queueIndex.collectAsStateWithLifecycle()
                                val weatherAmbientSettings by viewModel.weatherAmbientSettings.collectAsStateWithLifecycle()
                                val weatherFetchState by viewModel.weatherFetchState.collectAsStateWithLifecycle()
                                val miniWeatherPlan = remember(
                                    weatherAmbientSettings,
                                    weatherFetchState.latestSnapshot,
                                    miniPlayerStyle,
                                    isInOnlineVideoExperience
                                ) {
                                    if (isInOnlineVideoExperience || !weatherAmbientSettings.enableMiniPlayerEffects) {
                                        domain.weather.WeatherAtmospherePlan.INACTIVE
                                    } else {
                                        domain.weather.WeatherAtmosphereEngine.resolvePlan(
                                            settings = weatherAmbientSettings,
                                            snapshot = weatherFetchState.latestSnapshot,
                                            surfaceRole = domain.weather.WeatherSurfaceRole.MiniPlayer(miniPlayerStyle)
                                        )
                                    }
                                }
                                FloatingMiniPlayer(
                                    song = currentSong,
                                    playbackInfo = miniShellPlaybackInfo,
                                    colors = editorialColors,
                                    onTogglePlayPause = { viewModel.togglePlayPause() },
                                    onPlayNext = { viewModel.playNext() },
                                    onPlayPrevious = { viewModel.playPrevious() },
                                    onSeekTo = { viewModel.seekTo(it) },
                                    onClick = { navDebounce.tryNavigate { isNowPlayingExpanded = true } },
                                    onOpenLyrics = { navDebounce.tryNavigate { showLyricsScreen = true } },
                                    onSwipeUpExpand = { navDebounce.tryNavigate { isNowPlayingExpanded = true } },
                                    onSwipeDownCollapse = {
                                        isMiniPlayerCircular = true
                                        isMiniPlayerDismissed = false
                                    },
                                    miniPlayerStyle = miniPlayerStyle,
                                    trackDirection = trackDirection,
                                    playbackInfoFlow = viewModel.playbackInfo,
                                    frequenciesFlow = viewModel.visualizerFrequencies,
                                    queue = miniQueue,
                                    queueIndex = miniQueueIndex,
                                    weatherPlan = miniWeatherPlan,
                                    weatherSettings = weatherAmbientSettings
                                )
                            }

                            // Compact persistent restore chip when mini-player UI is dismissed (Stage 2)
                            AnimatedVisibility(
                                visible = miniPlayerVisualState == domain.player.MiniPlayerVisualState.DISMISSED && currentSong != null,
                                enter = SonoraTransitions.miniPlayerEnter(motionState),
                                exit = SonoraTransitions.miniPlayerExit(motionState),
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .padding(end = 16.dp)
                            ) {
                                val restorePlaybackSummary by viewModel.playbackStatusSummary.collectAsStateWithLifecycle()
                                MiniPlayerRestorePill(
                                    song = currentSong,
                                    isPlaying = restorePlaybackSummary.isPlaying,
                                    colors = editorialColors,
                                    onRestoreMiniPlayer = {
                                        isMiniPlayerDismissed = false
                                        isMiniPlayerCircular = false
                                    },
                                    onOpenFullPlayer = {
                                        navDebounce.tryNavigate { isNowPlayingExpanded = true }
                                    }
                                )
                            }
                        }

                        if (!useNavigationRail) {
                            FloatingBottomNavigation(
                                selectedIndex = currentTab,
                                colors = ui.theme.LocalEditorialColors.current,
                                showMoviesTab = showMoviesTab,
                                onSelectTab = { targetTab ->
                                    if (targetTab != currentTab) {
                                        navDebounce.tryNavigate { currentTab = targetTab }
                                    }
                                }
                            )
                        }
                    }
                }

                // 2b. Stage 1 Circular Floating Mini-Player overlay (smooth drag inside safe bounds + Stage 2 swipe-down dismiss)
                if (
                    showBottomChrome &&
                    !showVideoMiniPlayer &&
                    miniPlayerVisualState == domain.player.MiniPlayerVisualState.CIRCULAR_FLOATING &&
                    currentSong != null
                ) {
                    val circularPlaybackSummary by viewModel.playbackStatusSummary.collectAsStateWithLifecycle()
                    val circularShellPlaybackInfo = remember(circularPlaybackSummary, currentSong?.durationMs) {
                        com.example.model.PlaybackInfo(
                            isPlaying = circularPlaybackSummary.isPlaying,
                            isBuffering = circularPlaybackSummary.isBuffering,
                            durationMs = currentSong?.durationMs ?: 0L,
                            playbackStage = circularPlaybackSummary.playbackStage,
                            statusMessage = circularPlaybackSummary.statusMessage,
                            playbackError = circularPlaybackSummary.playbackError,
                            playbackErrorKind = circularPlaybackSummary.playbackErrorKind
                        )
                    }
                    CircularFloatingMiniPlayer(
                        song = currentSong,
                        playbackInfo = circularShellPlaybackInfo,
                        colors = editorialColors,
                        onTapExpand = {
                            navDebounce.tryNavigate { isNowPlayingExpanded = true }
                        },
                        onRestoreBar = {
                            isMiniPlayerCircular = false
                            isMiniPlayerDismissed = false
                        },
                        onDismiss = {
                            isMiniPlayerCircular = false
                            isMiniPlayerDismissed = true
                        },
                        onTogglePlayPause = { viewModel.togglePlayPause() },
                        bottomInsetClearance = 92.dp,
                        playbackInfoFlow = viewModel.playbackInfo,
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    )
                }

                // 3. Settings Overlay (Full 15-style GPU GestureTransitionOverlayHost)
                GestureTransitionOverlayHost(
                    visible = showSettingsScreen,
                    category = domain.motion.GestureTransitionCategory.SETTINGS,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showSettingsScreen = false }
                ) {
                    SettingsScreen(
                        viewModel = viewModel,
                        onOpenNowPlaying = { isNowPlayingExpanded = true },
                        onOpenFolderManagement = { showFolderManagementScreen = true },
                        onOpenDownloadManager = { showDownloadManagerScreen = true },
                        onOpenOnlineMusic = {
                            showSettingsScreen = false
                            currentTab = 3
                        },
                        onOpenOnlineLibrary = {
                            viewModel.setLibrarySectionMode(domain.library.LibrarySectionMode.ONLINE)
                            showSettingsScreen = false
                            currentTab = 2
                        },
                        onOpenPetWardrobe = { navDebounce.tryNavigate { showPetWardrobeScreen = true } },
                        onOpenAuth = { mode ->
                            navDebounce.tryNavigate {
                                authInitialMode = mode
                                showAuthScreen = true
                            }
                        },
                        onOpenMayurEq = { navDebounce.tryNavigate { showMayurEqualizerScreen = true } },
                        onBack = { showSettingsScreen = false }
                    )
                }

                // 4. Playlists Management Overlay
                GestureTransitionOverlayHost(
                    visible = showPlaylistsScreen,
                    category = domain.motion.GestureTransitionCategory.LIBRARY,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showPlaylistsScreen = false }
                ) {
                    PlaylistsScreen(
                        viewModel = viewModel,
                        onBack = { showPlaylistsScreen = false },
                        onOpenPlaylistImport = { navDebounce.tryNavigate { showPlaylistImportScreen = true } }
                    )
                }

                // 4b. Playlist Import Overlay (Spotify, YouTube Music, YouTube, Exported Files)
                GestureTransitionOverlayHost(
                    visible = showPlaylistImportScreen,
                    category = domain.motion.GestureTransitionCategory.BACK_NAVIGATION,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showPlaylistImportScreen = false }
                ) {
                    ui.playlistimport.PlaylistImportScreen(
                        controller = viewModel.playlistImportController,
                        onBack = { showPlaylistImportScreen = false },
                        onOpenImportedPlaylist = { playlistId ->
                            showPlaylistImportScreen = false
                            showPlaylistsScreen = false
                            viewModel.setLibrarySectionMode(domain.library.LibrarySectionMode.ONLINE)
                            viewModel.requestOpenOnlinePlaylist(playlistId)
                            currentTab = 2
                        }
                    )
                }

                // 5. Full Screen Now Playing Player Coordinator
                GestureTransitionOverlayHost(
                    visible = isNowPlayingExpanded,
                    category = domain.motion.GestureTransitionCategory.FULL_SCREEN_PLAYER,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    axis = domain.motion.GestureTransitionAxis.VERTICAL
                ) {
                    NowPlayingScreen(
                        viewModel = viewModel,
                        onClose = { isNowPlayingExpanded = false },
                        onOpenQueueScreen = { showQueueScreen = true },
                        onOpenLyricsScreen = { showLyricsScreen = true },
                        onOpenEqualizerScreen = { navDebounce.tryNavigate { showMayurEqualizerScreen = true } }
                    )
                }

                // 8. Library Blacklist & Whitelist Folder Management Overlay
                GestureTransitionOverlayHost(
                    visible = showFolderManagementScreen,
                    category = domain.motion.GestureTransitionCategory.LIBRARY,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showFolderManagementScreen = false }
                ) {
                    LibraryFolderManagementScreen(
                        viewModel = viewModel,
                        onBack = { showFolderManagementScreen = false }
                    )
                }

                // 9. Playing Queue & Recently Played Screen Overlay
                GestureTransitionOverlayHost(
                    visible = showQueueScreen,
                    category = domain.motion.GestureTransitionCategory.QUEUE,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    axis = domain.motion.GestureTransitionAxis.VERTICAL
                ) {
                    QueueScreen(
                        viewModel = viewModel,
                        onBack = { showQueueScreen = false },
                        onOpenNowPlaying = {
                            showQueueScreen = false
                            isNowPlayingExpanded = true
                        },
                        listState = queueListState
                    )
                }

                // 10. Dynamic Colours Personalization Overlay
                GestureTransitionOverlayHost(
                    visible = showDynamicThemeScreen,
                    category = domain.motion.GestureTransitionCategory.SETTINGS,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showDynamicThemeScreen = false }
                ) {
                    ui.settings.DynamicThemeSettingsScreen(
                        viewModel = viewModel,
                        onBack = { showDynamicThemeScreen = false },
                        onOpenPlayer = {
                            showDynamicThemeScreen = false
                            isNowPlayingExpanded = true
                        }
                    )
                }

                // 11. Music Player Customization Hub Overlay
                GestureTransitionOverlayHost(
                    visible = showMusicPlayerHubScreen,
                    category = domain.motion.GestureTransitionCategory.SETTINGS,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showMusicPlayerHubScreen = false }
                ) {
                    ui.player.PlayerAppearanceHubScreen(
                        viewModel = viewModel,
                        onBack = { showMusicPlayerHubScreen = false },
                        onOpenPlayer = {
                            showMusicPlayerHubScreen = false
                            isNowPlayingExpanded = true
                        }
                    )
                }

                // 12. Download Manager Overlay
                GestureTransitionOverlayHost(
                    visible = showDownloadManagerScreen,
                    category = domain.motion.GestureTransitionCategory.LIBRARY,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showDownloadManagerScreen = false }
                ) {
                    DownloadManagerScreen(
                        viewModel = viewModel,
                        onBack = { showDownloadManagerScreen = false },
                        onOpenLibraryDownloads = {
                            showDownloadManagerScreen = false
                            showSettingsScreen = false
                            isNowPlayingExpanded = false
                            openLibraryDownloadsTrigger++
                            currentTab = 2
                        }
                    )
                }

                // 12b. Full-Screen Synchronized Lyrics Experience Overlay
                GestureTransitionOverlayHost(
                    visible = showLyricsScreen,
                    category = domain.motion.GestureTransitionCategory.LYRICS,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    axis = domain.motion.GestureTransitionAxis.VERTICAL
                ) {
                    FullScreenLyricsScreen(
                        viewModel = viewModel,
                        onBack = { showLyricsScreen = false },
                        onRequestImportLrc = {
                            lrcImportLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                        }
                    )
                }

                // 12c. Fresh Independent MAYUR Equalizer Overlay
                GestureTransitionOverlayHost(
                    visible = showMayurEqualizerScreen,
                    category = domain.motion.GestureTransitionCategory.SETTINGS,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showMayurEqualizerScreen = false }
                ) {
                    val connectedAudioDevice by viewModel.connectedAudioDeviceName.collectAsStateWithLifecycle()
                    com.example.mayureq.ui.MayurEqualizerScreen(
                        controller = viewModel.mayurEqController,
                        onBack = { showMayurEqualizerScreen = false },
                        activeSongTitle = currentSong?.title,
                        activeSongArtist = currentSong?.artist,
                        outputDeviceName = connectedAudioDevice
                    )
                }

                // 12b-analytics. Profile Music Analytics Dashboard Overlay
                GestureTransitionOverlayHost(
                    visible = showMusicAnalyticsScreen,
                    category = domain.motion.GestureTransitionCategory.BACK_NAVIGATION,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showMusicAnalyticsScreen = false }
                ) {
                    ui.profile.MusicAnalyticsScreen(
                        viewModel = viewModel,
                        onBack = { showMusicAnalyticsScreen = false },
                        onOpenRecap2026 = { navDebounce.tryNavigate { showRecap2026Screen = true } }
                    )
                }

                // 12b-recap. MAYUR 2026 Music Recap Full-Screen Story Overlay
                GestureTransitionOverlayHost(
                    visible = showRecap2026Screen,
                    category = domain.motion.GestureTransitionCategory.FULL_SCREEN_PLAYER,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    axis = domain.motion.GestureTransitionAxis.VERTICAL
                ) {
                    val recapPlaybackInfo by viewModel.playbackStatusSummary.collectAsStateWithLifecycle()
                    ui.recap.Recap2026StoryScreen(
                        uiState = recap2026State,
                        reduceAnimations = effectiveReduceAnimations,
                        isAudioPlaying = recapPlaybackInfo.isPlaying,
                        activeSongTitle = currentSong?.title,
                        activeSongArtist = currentSong?.artist,
                        playlistSaved = recap2026PlaylistSaved,
                        statusMessage = recap2026StatusMessage,
                        onPlaySong = { stat -> viewModel.playRecap2026Song(stat) },
                        onTogglePlayPause = { viewModel.togglePlayPause() },
                        onSavePlaylist = { viewModel.saveRecap2026Playlist() },
                        onClearStatusMessage = { viewModel.clearRecap2026StatusMessage() },
                        onMarkCompleted = { viewModel.markRecap2026Completed() },
                        onBack = { showRecap2026Screen = false }
                    )
                }

                // 12b-taste. Permanent Profile -> Music Taste Preferences Overlay
                GestureTransitionOverlayHost(
                    visible = showMusicTasteScreen,
                    category = domain.motion.GestureTransitionCategory.BACK_NAVIGATION,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showMusicTasteScreen = false }
                ) {
                    ui.profile.MusicTasteScreen(
                        profile = musicTasteProfile,
                        colors = editorialColors,
                        onBack = { showMusicTasteScreen = false },
                        onEditArtists = { musicTasteEditMode = domain.onboarding.MusicTasteEditLaunchMode.EDIT_ARTISTS },
                        onEditGenres = { musicTasteEditMode = domain.onboarding.MusicTasteEditLaunchMode.EDIT_GENRES },
                        onRestartSongDiscovery = {
                            musicTasteEditMode = domain.onboarding.MusicTasteEditLaunchMode.RESTART_DISCOVERY
                        },
                        onRemoveArtist = { viewModel.toggleTasteArtist(it) },
                        onRemoveGenre = { viewModel.toggleTasteGenre(it) },
                        onRemoveLikedTrack = { viewModel.removeLikedTasteDiscoveryTrack(it) },
                        onRemovePassedTrack = { viewModel.removePassedTasteDiscoveryTrack(it) },
                        onResetMusicTaste = { viewModel.resetMusicTastePreferences() }
                    )
                }

                // 12b-achievements. Profile Achievements & Badges Dashboard Overlay
                GestureTransitionOverlayHost(
                    visible = showAchievementsScreen,
                    category = domain.motion.GestureTransitionCategory.BACK_NAVIGATION,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showAchievementsScreen = false }
                ) {
                    val dashboardState by viewModel.achievementsDashboard.collectAsStateWithLifecycle()
                    ui.achievements.AchievementsScreen(
                        state = dashboardState,
                        reduceAnimations = effectiveReduceAnimations,
                        onToggleFeaturedBadge = { badgeId -> viewModel.toggleFeaturedProfileBadge(badgeId) },
                        onEquipCosmetic = { cosmeticId -> viewModel.equipPetCosmetic(cosmeticId) },
                        onOpenPetWardrobe = { showPetWardrobeScreen = true },
                        onBack = { showAchievementsScreen = false }
                    )
                }

                // 12b-wardrobe. Dedicated 3D Virtual Pet Mayur Wardrobe Overlay
                GestureTransitionOverlayHost(
                    visible = showPetWardrobeScreen,
                    category = domain.motion.GestureTransitionCategory.BACK_NAVIGATION,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { showPetWardrobeScreen = false }
                ) {
                    val dashboardState by viewModel.achievementsDashboard.collectAsStateWithLifecycle()
                    val petSettings by viewModel.virtualPetSettings.collectAsStateWithLifecycle()
                    val playbackSummary by viewModel.playbackStatusSummary.collectAsStateWithLifecycle()
                    val wardrobeWeatherSettings by viewModel.weatherAmbientSettings.collectAsStateWithLifecycle()
                    val wardrobeWeatherFetch by viewModel.weatherFetchState.collectAsStateWithLifecycle()
                    val wardrobeFestival by viewModel.activeFestivalResolution.collectAsStateWithLifecycle()
                    val wardrobeWeatherPlan = remember(wardrobeWeatherSettings, wardrobeWeatherFetch.latestSnapshot) {
                        domain.weather.WeatherAtmosphereEngine.resolvePlan(
                            settings = wardrobeWeatherSettings,
                            snapshot = wardrobeWeatherFetch.latestSnapshot,
                            surfaceRole = domain.weather.WeatherSurfaceRole.SettingsPreview
                        )
                    }
                    ui.achievements.PetWardrobeScreen(
                        dashboardState = dashboardState,
                        petSettings = petSettings,
                        currentSong = currentSong,
                        isPlaying = playbackSummary.isPlaying,
                        visualizerFrequenciesFlow = viewModel.visualizerFrequencies,
                        waveformSamplesFlow = viewModel.waveformSamples,
                        weatherPlan = wardrobeWeatherPlan,
                        weatherSnapshot = wardrobeWeatherFetch.latestSnapshot,
                        activeFestival = wardrobeFestival,
                        reduceAnimations = effectiveReduceAnimations,
                        onEquipCosmetic = { cosmeticId -> viewModel.equipPetCosmetic(cosmeticId) },
                        onUnequipSlot = { slot -> viewModel.unequipPetCosmeticSlot(slot) },
                        onResetToDefault = { viewModel.resetPetWardrobeToDefault() },
                        onPetInteracted = { viewModel.recordPetInteraction() },
                        onBack = { showPetWardrobeScreen = false }
                    )
                }

                // 12b-taste-editor. Single-step Music Taste Editor / Restart Discovery Overlay
                GestureTransitionOverlayHost(
                    visible = musicTasteEditMode != null,
                    category = domain.motion.GestureTransitionCategory.FULL_SCREEN_PLAYER,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    axis = domain.motion.GestureTransitionAxis.VERTICAL
                ) {
                    val activeEditMode = musicTasteEditMode
                    if (activeEditMode != null) {
                        val musicTasteArtistState by viewModel.musicTasteArtistState.collectAsStateWithLifecycle()
                        val musicTasteDiscoveryState by viewModel.musicTasteDiscoveryState.collectAsStateWithLifecycle()
                        val musicTastePreviewState by viewModel.musicTastePreviewState.collectAsStateWithLifecycle()
                        ui.onboarding.MusicTasteOnboardingScreen(
                            colors = editorialColors,
                            reduceAnimations = effectiveReduceAnimations,
                            launchMode = activeEditMode,
                            profile = musicTasteProfile,
                            artistState = musicTasteArtistState,
                            discoveryState = musicTasteDiscoveryState,
                            previewState = musicTastePreviewState,
                            onLoadInitialArtists = { viewModel.loadInitialTasteArtists(it) },
                            onSearchArtists = { viewModel.searchTasteArtists(it) },
                            onToggleArtist = { viewModel.toggleTasteArtist(it) },
                            onClearArtists = { viewModel.clearTasteArtists() },
                            onToggleGenre = { viewModel.toggleTasteGenre(it) },
                            onClearGenres = { viewModel.clearTasteGenres() },
                            onLoadDiscoverySession = { viewModel.loadTasteDiscoverySession(it) },
                            onDecideTrack = { track, decision -> viewModel.decideTasteDiscoveryTrack(track, decision) },
                            onTogglePreview = { viewModel.toggleTasteDiscoveryPreview(it) },
                            onStopPreview = { viewModel.stopTasteDiscoveryPreview() },
                            onPreviousTrack = { viewModel.stepBackTasteDiscoveryTrack() },
                            onNextTrack = { viewModel.stepNextTasteDiscoveryTrack() },
                            onClearDiscoverySelections = { viewModel.clearTasteDiscoverySessionSelections() },
                            onSkipOnboarding = { musicTasteEditMode = null },
                            onCompleteOnboarding = { musicTasteEditMode = null },
                            onDismissEditMode = { musicTasteEditMode = null }
                        )
                    }
                }

                // 12b-ch. Dedicated Full-Screen YouTube-Style Channel Detail Page Overlay
                GestureTransitionOverlayHost(
                    visible = isChannelDetailOpen,
                    category = domain.motion.GestureTransitionCategory.ONLINE_VIDEO,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    onSwipeBackDismiss = { viewModel.videoController.dismissChannelProfile() }
                ) {
                    val channelVideoHistory by viewModel.videoController.videoHistory.collectAsStateWithLifecycle()
                    val channelWatchProgress = remember(channelVideoHistory) {
                        channelVideoHistory.mapNotNull { item ->
                            ChannelDetailUtils.computeWatchProgress(item.lastPositionMs, item.durationSeconds)?.let {
                                item.videoId to it
                            }
                        }.toMap()
                    }
                    val showChannelVideoMiniPlayer = videoChromeState.isVideoMiniPlayerVisible
                    Box(modifier = Modifier.fillMaxSize()) {
                        ChannelDetailScreen(
                            state = videoChannelState,
                            authState = videoAuthState,
                            supportsNotificationApi = videoChromeState.supportsNotificationApi,
                            activeVideoId = videoChromeState.activeVideoId,
                            watchProgressByVideoId = channelWatchProgress,
                            hasBottomMiniPlayer = showChannelVideoMiniPlayer,
                            colors = editorialColors,
                            onBack = { viewModel.videoController.dismissChannelProfile() },
                            onRetryChannel = { url, name ->
                                viewModel.videoController.openChannelProfile(url, name, forceRefresh = true)
                            },
                            onRefreshChannel = { viewModel.videoController.refreshChannelProfile() },
                            onSelectTab = { viewModel.videoController.selectChannelTab(it) },
                            onRetryTab = { viewModel.videoController.retryChannelTab(it) },
                            onLoadMoreTab = { viewModel.videoController.loadMoreChannelTab(it) },
                            onPlayVideo = { item, pool ->
                                viewModel.videoController.playVideo(item, pool, expandPlayer = true)
                            },
                            onPlayAll = { videos ->
                                viewModel.videoController.playAllChannelVideos(videos)
                            },
                            onPlayBackground = { videos, channelName ->
                                viewModel.videoController.playChannelVideosInBackground(videos, channelName)
                            },
                            onPlayPopup = { videos ->
                                viewModel.videoController.playChannelVideosInPopup(videos)
                            },
                            onOpenPlaylist = { playlist ->
                                viewModel.videoController.openChannelPlaylistDetail(playlist)
                            },
                            onToggleFollowLocal = { channel ->
                                viewModel.videoController.toggleFollowChannelLocally(channel)
                            },
                            onToggleSubscribeProvider = { channel ->
                                viewModel.videoController.onToggleSubscribeChannel(channel)
                            },
                            onSelectNotificationPref = { channel, pref ->
                                viewModel.videoController.onSelectNotificationPreference(channel, pref)
                            },
                            onVideoMoreClick = { videoOptionsTarget = it }
                        )
                    }
                }

                // 12b-pip. Persistent In-App Floating PiP Video Player Overlay
                // Single TextureView-backed overlay layered above primary tabs & Channel Detail
                // and below full-screen VideoPlayerScreen so playback persists seamlessly
                // across navigation without recreating ExoPlayer or video surfaces.
                val showFloatingVideoPip = showVideoMiniPlayer && (showBottomChrome || isChannelDetailOpen)
                if (showFloatingVideoPip) {
                    val pipOverlayPlayerState by viewModel.videoController.playerState.collectAsStateWithLifecycle()
                    FloatingVideoMiniPlayer(
                        playerState = pipOverlayPlayerState,
                        colors = editorialColors,
                        onExpand = { viewModel.videoController.expandVideoPlayer() },
                        onTogglePlayPause = { viewModel.videoController.toggleVideoPlayPause() },
                        onPlayNext = { viewModel.videoController.playNextInQueue() },
                        onClose = {
                            floatingPipWidthFraction = FloatingPipLayoutMath.DEFAULT_WIDTH_FRACTION
                            floatingPipNormalizedX = 1f
                            floatingPipNormalizedY = 1f
                            viewModel.videoController.closeVideoPlayer()
                        },
                        playbackProgressFlow = viewModel.videoController.playbackProgress,
                        onAttachTextureView = { viewModel.videoController.attachVideoSurface(it) },
                        onDetachTextureView = { viewModel.videoController.detachVideoSurface(it) },
                        bottomInsetClearance = if (showBottomChrome && !isChannelDetailOpen) 86.dp else 12.dp,
                        initialWidthFraction = floatingPipWidthFraction,
                        initialNormalizedX = floatingPipNormalizedX,
                        initialNormalizedY = floatingPipNormalizedY,
                        onPipLayoutChanged = { wf, nx, ny ->
                            floatingPipWidthFraction = wf
                            floatingPipNormalizedX = nx
                            floatingPipNormalizedY = ny
                        },
                        onVideoViewportBoundsChanged = onVideoViewportBoundsChanged,
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    )
                }

                // 12c. Full-Screen & Portrait Online Video Player + Video Details Overlay
                GestureTransitionOverlayHost(
                    visible = isVideoPlayerExpanded,
                    category = domain.motion.GestureTransitionCategory.ONLINE_VIDEO,
                    config = gestureTransitionConfig,
                    motionState = motionState,
                    axis = domain.motion.GestureTransitionAxis.VERTICAL
                ) {
                    val expandedVideoPlayerState by viewModel.videoController.playerState.collectAsStateWithLifecycle()
                    val watchLaterVideos by viewModel.videoController.watchLaterVideos.collectAsStateWithLifecycle()
                    val savedVideos by viewModel.videoController.savedVideos.collectAsStateWithLifecycle()
                    val videoPlaylists by viewModel.videoController.videoPlaylists.collectAsStateWithLifecycle()
                    val videoRecommendationFeedback by viewModel.videoController.recommendationFeedback.collectAsStateWithLifecycle()
                    val watchLaterVideoIds = remember(watchLaterVideos) { watchLaterVideos.map { it.videoId }.toSet() }
                    val savedVideoIds = remember(savedVideos) { savedVideos.map { it.videoId }.toSet() }
                    VideoPlayerScreen(
                        playerState = expandedVideoPlayerState,
                        watchLaterIds = watchLaterVideoIds,
                        savedVideoIds = savedVideoIds,
                        videoPlaylists = videoPlaylists,
                        colors = editorialColors,
                        onAttachSurface = { viewModel.videoController.attachVideoSurface(it) },
                        onDetachSurface = { viewModel.videoController.detachVideoSurface(it) },
                        onTogglePlayPause = { viewModel.videoController.toggleVideoPlayPause() },
                        onSeekTo = { viewModel.videoController.seekVideoTo(it) },
                        onSeekBy = { viewModel.videoController.seekVideoBy(it) },
                        onPlayNext = { viewModel.videoController.playNextInQueue() },
                        onPlayPrevious = { viewModel.videoController.playPreviousInQueue() },
                        onSelectStream = { viewModel.videoController.selectVideoStream(it) },
                        onSelectAudio = { viewModel.videoController.selectVideoAudioTrack(it) },
                        onSelectSubtitle = { viewModel.videoController.selectVideoSubtitle(it) },
                        onSelectSpeed = { viewModel.videoController.setVideoPlaybackSpeed(it) },
                        onSelectAspectRatio = { viewModel.videoController.setVideoAspectRatioMode(it) },
                        onToggleFullScreen = { viewModel.videoController.setFullScreenLandscape(it) },
                        onMinimize = { viewModel.videoController.minimizeVideoPlayer() },
                        onRetry = { viewModel.videoController.retryActiveVideo() },
                        onToggleLike = { viewModel.videoController.onToggleLikeVideo() },
                        onToggleDislike = { viewModel.videoController.onToggleDislikeVideo() },
                        onToggleSubscribe = { viewModel.videoController.onToggleSubscribeChannel(it) },
                        onSelectNotificationPref = { channel, pref ->
                            viewModel.videoController.onSelectNotificationPreference(channel, pref)
                        },
                        onToggleWatchLater = { viewModel.videoController.toggleWatchLater(it) },
                        onToggleSaveVideo = { viewModel.videoController.toggleSaveVideo(it) },
                        onAddVideoToPlaylist = { pid, pname, item ->
                            viewModel.videoController.addVideoToPlaylist(pid, pname, item)
                        },
                        onCreateVideoPlaylist = { pname, item ->
                            viewModel.videoController.createVideoPlaylist(pname, item)
                        },
                        onPlayRelatedVideo = { item, pool ->
                            viewModel.videoController.playVideo(item, pool, expandPlayer = true)
                        },
                        onRemoveFromQueue = { viewModel.videoController.removeVideoFromQueue(it) },
                        onOpenChannel = { url, name ->
                            viewModel.videoController.openChannelProfile(url, name)
                        },
                        onVideoMoreClick = { videoOptionsTarget = it },
                        onSelectAutoQuality = { viewModel.videoController.selectAutoVideoQuality() },
                        onRequestDownloadVideo = { video, details ->
                            viewModel.requestDownloadVideo(video, details)
                        },
                        recommendationFeedback = videoRecommendationFeedback,
                        playbackProgressFlow = viewModel.videoController.playbackProgress,
                        onAttachSurfaceView = { viewModel.videoController.attachVideoSurfaceView(it) },
                        onDetachSurfaceView = { viewModel.videoController.detachVideoSurfaceView(it) },
                        onVideoViewportBoundsChanged = onVideoViewportBoundsChanged
                    )
                }

                // 13. Floating Download Feedback Material 3 Snackbar
                AnimatedVisibility(
                    visible = downloadFeedbackMessage != null,
                    enter = SonoraTransitions.toastEnter(motionState),
                    exit = SonoraTransitions.toastExit(motionState),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 18.dp + if (showBottomChrome && useNavigationRail) 80.dp else 0.dp,
                            end = 18.dp,
                            bottom = domain.player.MusicMiniPlayerVisibilityPolicy.floatingBannerBottomPadding(
                                showBottomChrome = showBottomChrome && !useNavigationRail,
                                isMusicMiniPlayerVisible = showMusicMiniPlayer,
                                isVideoMiniPlayerVisible = showVideoMiniPlayer
                            )
                        )
                ) {
                    val messageText = downloadFeedbackMessage ?: ""
                    Snackbar(
                        shape = MayurShapeTokens.Snackbar,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        actionContentColor = MaterialTheme.colorScheme.primary,
                        dismissActionContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        action = if (!showDownloadManagerScreen) {
                            {
                                TextButton(
                                    onClick = {
                                        viewModel.clearDownloadFeedback()
                                        showDownloadManagerScreen = true
                                    }
                                ) {
                                    Text(
                                        text = "Queue",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        } else null,
                        dismissAction = {
                            IconButton(
                                onClick = { viewModel.clearDownloadFeedback() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .testTag("download_feedback_banner")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Downloading,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = messageText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 14. Floating Library Feedback Material 3 Snackbar (Save/Follow/Playlist/Delete confirmation)
                AnimatedVisibility(
                    visible = libraryFeedbackMessage != null && downloadFeedbackMessage == null,
                    enter = SonoraTransitions.toastEnter(motionState),
                    exit = SonoraTransitions.toastExit(motionState),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 18.dp + if (showBottomChrome && useNavigationRail) 80.dp else 0.dp,
                            end = 18.dp,
                            bottom = domain.player.MusicMiniPlayerVisibilityPolicy.floatingBannerBottomPadding(
                                showBottomChrome = showBottomChrome && !useNavigationRail,
                                isMusicMiniPlayerVisible = showMusicMiniPlayer,
                                isVideoMiniPlayerVisible = showVideoMiniPlayer
                            )
                        )
                ) {
                    val libMessage = libraryFeedbackMessage ?: ""
                    Snackbar(
                        shape = MayurShapeTokens.Snackbar,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        dismissActionContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        dismissAction = {
                            IconButton(
                                onClick = { viewModel.clearLibraryFeedback() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .testTag("library_feedback_banner")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdded,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = libMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 15. Floating Online Video Feedback Material 3 Snackbar
                AnimatedVisibility(
                    visible = videoFeedbackMessage != null && downloadFeedbackMessage == null && libraryFeedbackMessage == null,
                    enter = SonoraTransitions.toastEnter(motionState),
                    exit = SonoraTransitions.toastExit(motionState),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 18.dp + if (showBottomChrome && useNavigationRail) 80.dp else 0.dp,
                            end = 18.dp,
                            bottom = domain.player.MusicMiniPlayerVisibilityPolicy.floatingBannerBottomPadding(
                                showBottomChrome = showBottomChrome && !useNavigationRail,
                                isMusicMiniPlayerVisible = showMusicMiniPlayer,
                                isVideoMiniPlayerVisible = showVideoMiniPlayer
                            )
                        )
                ) {
                    val vidMsg = videoFeedbackMessage ?: ""
                    Snackbar(
                        shape = MayurShapeTokens.Snackbar,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        dismissActionContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        dismissAction = {
                            IconButton(
                                onClick = { viewModel.videoController.clearFeedback() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .testTag("video_feedback_banner")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = vidMsg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 16. Graceful Session Restore Notice Material 3 Snackbar
                AnimatedVisibility(
                    visible = sessionRestoreNotice != null && videoFeedbackMessage == null && downloadFeedbackMessage == null && libraryFeedbackMessage == null,
                    enter = SonoraTransitions.toastEnter(motionState),
                    exit = SonoraTransitions.toastExit(motionState),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 18.dp + if (showBottomChrome && useNavigationRail) 80.dp else 0.dp,
                            end = 18.dp,
                            bottom = domain.player.MusicMiniPlayerVisibilityPolicy.floatingBannerBottomPadding(
                                showBottomChrome = showBottomChrome && !useNavigationRail,
                                isMusicMiniPlayerVisible = showMusicMiniPlayer,
                                isVideoMiniPlayerVisible = showVideoMiniPlayer
                            )
                        )
                ) {
                    val noticeMsg = sessionRestoreNotice ?: ""
                    Snackbar(
                        shape = MayurShapeTokens.Snackbar,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        dismissActionContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        dismissAction = {
                            IconButton(
                                onClick = { viewModel.dismissSessionRestoreNotice() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .testTag("session_restore_notice_banner")
                    ) {
                        Text(
                            text = noticeMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 17. Advanced Album Art Backdrop Adjustment Studio Overlay (accessible from Settings & any supported screen)
                AnimatedVisibility(
                    visible = showBackdropStudioScreen,
                    enter = modalEnter,
                    exit = modalExit
                ) {
                    ui.backdrop.BackdropAdjustmentStudioScreen(
                        viewModel = viewModel,
                        initialScreenId = backdropStudioTargetScreen,
                        onClose = { showBackdropStudioScreen = false }
                    )
                }
            }

            // Channel Playlist Detail Sheet (opened when tapping a playlist on ChannelDetailScreen)
            if (videoChannelPlaylistState !is domain.video.ChannelPlaylistDetailState.Idle) {
                val sheetHistory by viewModel.videoController.videoHistory.collectAsStateWithLifecycle()
                val sheetWatchProgress = remember(sheetHistory) {
                    sheetHistory.mapNotNull { item ->
                        ChannelDetailUtils.computeWatchProgress(item.lastPositionMs, item.durationSeconds)?.let {
                            item.videoId to it
                        }
                    }.toMap()
                }
                ChannelPlaylistDetailSheet(
                    state = videoChannelPlaylistState,
                    activeVideoId = videoChromeState.activeVideoId,
                    watchProgressByVideoId = sheetWatchProgress,
                    colors = editorialColors,
                    onPlayVideo = { item, pool ->
                        viewModel.videoController.playVideo(item, pool, expandPlayer = true)
                    },
                    onPlayAll = { videos ->
                        viewModel.videoController.playAllChannelVideos(videos)
                    },
                    onPlayBackground = { videos, name ->
                        viewModel.videoController.playChannelVideosInBackground(videos, name)
                    },
                    onLoadMore = { viewModel.videoController.loadMoreChannelPlaylist() },
                    onRetry = { pl -> viewModel.videoController.openChannelPlaylistDetail(pl) },
                    onVideoMoreClick = { videoOptionsTarget = it },
                    onDismiss = { viewModel.videoController.dismissChannelPlaylistDetail() }
                )
            }

            // Official YouTube Account Action Authorization / Policy Dialog
            videoAccountActionPrompt?.let { prompt ->
                val activeChannel = viewModel.videoController.playerState.value.activeVideo?.let { v ->
                    OnlineVideoChannel(
                        channelId = data.video.OnlineVideoDataSource.extractChannelIdFromUrl(v.channelUrl)
                            .ifBlank { v.channelName },
                        name = v.channelName,
                        channelUrl = v.channelUrl ?: "https://www.youtube.com",
                        avatarUrl = v.channelAvatarUrl
                    )
                }
                VideoAccountActionDialog(
                    result = prompt,
                    activeChannel = activeChannel,
                    colors = editorialColors,
                    onBookmarkChannelLocally = { viewModel.videoController.bookmarkChannelLocally(it) },
                    onDismiss = { viewModel.videoController.dismissAccountActionPrompt() }
                )
            }

            // Video Overflow & Playlist Picker Modals triggered from VideoPlayerScreen / VideoChannelSheet
            videoOptionsTarget?.let { target ->
                val sheetWatchLater by viewModel.videoController.watchLaterVideos.collectAsStateWithLifecycle()
                val sheetSaved by viewModel.videoController.savedVideos.collectAsStateWithLifecycle()
                val sheetWatchLaterIds = remember(sheetWatchLater) { sheetWatchLater.map { it.videoId }.toSet() }
                val sheetSavedIds = remember(sheetSaved) { sheetSaved.map { it.videoId }.toSet() }
                VideoOptionsBottomSheet(
                    video = target,
                    isWatchLater = target.videoId in sheetWatchLaterIds,
                    isSaved = target.videoId in sheetSavedIds,
                    colors = editorialColors,
                    onPlayNow = { viewModel.videoController.playVideo(target, expandPlayer = true) },
                    onPlayNext = { viewModel.videoController.enqueueVideoNext(target) },
                    onToggleWatchLater = { viewModel.videoController.toggleWatchLater(target) },
                    onToggleSave = { viewModel.videoController.toggleSaveVideo(target) },
                    onAddToPlaylist = { videoPlaylistPickerTarget = target },
                    onOpenChannel = target.channelUrl?.takeIf { it.isNotBlank() }?.let { url ->
                        { viewModel.videoController.openChannelProfile(url, target.channelName) }
                    },
                    onShare = { shareVideoLink(context, target) },
                    onOpenOfficialApp = { openOfficialExternalUrl(context, target.contentUrl) },
                    onNotInterested = { viewModel.videoController.markVideoNotInterested(target) },
                    onDontRecommendChannel = { viewModel.videoController.dontRecommendChannel(target) },
                    onHideVideo = { viewModel.videoController.hideVideoFromFeed(target) },
                    onDismiss = { videoOptionsTarget = null }
                )
            }

            pendingVideoDownload?.let { (videoItem, details) ->
                VideoDownloadQualitySheet(
                    video = videoItem,
                    details = details,
                    folderLabel = downloadLocationConfig.folderLabel,
                    colors = editorialColors,
                    onSelectOption = { option -> viewModel.confirmVideoDownload(videoItem, option) },
                    onDismiss = { viewModel.dismissVideoDownloadSheet() }
                )
            }

            videoPlaylistPickerTarget?.let { target ->
                val pickerVideoPlaylists by viewModel.videoController.videoPlaylists.collectAsStateWithLifecycle()
                VideoPlaylistPickerDialog(
                    video = target,
                    playlists = pickerVideoPlaylists,
                    colors = editorialColors,
                    onSelectPlaylist = { playlist ->
                        viewModel.videoController.addVideoToPlaylist(playlist.id, playlist.name, target)
                    },
                    onCreatePlaylistWithVideo = { name ->
                        viewModel.videoController.createVideoPlaylist(name, target)
                    },
                    onDismiss = { videoPlaylistPickerTarget = null }
                )
            }

            // Download SAF Folder Prompt & Quality Selector Modals
            when (val flow = downloadFlowState) {
                DownloadFlowUiState.Idle -> Unit
                is DownloadFlowUiState.AskFolderLocation -> {
                    ChooseDownloadLocationDialog(
                        reasonMessage = flow.reasonMessage,
                        colors = editorialColors,
                        onChooseFolder = {
                            downloadFolderLauncher.launch(flow.suggestedInitialUri)
                        },
                        onDismiss = { viewModel.dismissDownloadFlow() }
                    )
                }
                is DownloadFlowUiState.QualitySelector -> {
                    DownloadQualitySelectorSheet(
                        data = flow.data,
                        colors = editorialColors,
                        onSelectPreset = { viewModel.selectDownloadQualityPreset(it) },
                        onSelectManualCandidate = { viewModel.selectDownloadFormatCandidate(it) },
                        onConfirmDownload = { viewModel.confirmStartDownload() },
                        onDismiss = { viewModel.dismissDownloadFlow() }
                    )
                }
            }

            // Official GitHub Release Update Dialogs (Available, Downloading, Verifying, Ready, Permission, Error)
            ui.update.SonoraAppUpdateDialogHost(
                dialogState = appUpdateDialogState,
                colors = editorialColors,
                onDownloadUpdate = { release -> viewModel.startAppUpdateDownload(release) },
                onLater = { viewModel.deferAppUpdateLater() },
                onCancelDownload = { viewModel.cancelAppUpdateDownload() },
                onInstallNow = { release, verifiedApk ->
                    appScope.launch {
                        when (val prep = viewModel.prepareInstallVerifiedUpdate(release, verifiedApk)) {
                            is data.update.InstallPreparationResult.LaunchInstaller -> {
                                runCatching { apkInstallerLauncher.launch(prep.installIntent) }
                                    .onFailure { viewModel.onPackageInstallerReturnedWithoutUpgrade(wasCancelled = false) }
                            }
                            else -> Unit
                        }
                    }
                },
                onOpenUnknownSourcesSettings = {
                    val settingsIntent = viewModel.buildManageUnknownAppSourcesIntent()
                    if (settingsIntent != null) {
                        runCatching { unknownSourcesSettingsLauncher.launch(settingsIntent) }
                    }
                },
                onDismiss = { viewModel.dismissAppUpdateDialog() },
                onOpenUrl = { url ->
                    if (domain.update.GitHubReleaseUrlValidator.isValidOfficialRepositoryWebUrl(url)) {
                        runCatching {
                            val intent = android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(url)
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    }
                }
            )

            // One-time Post-Update Security Reminder (shown once after verified successful update)
            postUpdateReminder?.let { reminder ->
                ui.update.PostUpdateSecurityReminderDialog(
                    state = reminder,
                    colors = editorialColors,
                    onOpenSettings = {
                        val settingsIntent = viewModel.buildManageUnknownAppSourcesIntent()
                        if (settingsIntent != null) {
                            runCatching { unknownSourcesSettingsLauncher.launch(settingsIntent) }
                        }
                    },
                    onDismiss = { viewModel.dismissPostUpdateReminder() }
                )
            }

            // Lightweight non-intrusive Achievement & Reward Unlock Celebration Banner
            ui.achievements.AchievementUnlockOverlay(
                notification = pendingAchievementNotifications.firstOrNull(),
                onEquipCosmetic = { cosmeticId -> viewModel.equipPetCosmetic(cosmeticId) },
                onDismiss = { eventId -> viewModel.dismissAchievementNotification(eventId) }
            )

            // MAYUR 2026 Music Recap Auto-Popup (23–31 Dec 2026 only, eligible history, never repeats after dismiss/complete)
            val readyRecapForPopup = recap2026State as? domain.recap.Recap2026UiState.Ready
            if (readyRecapForPopup != null &&
                readyRecapForPopup.showPopup &&
                !isIntroOverlayActive &&
                !showNewYear2027Popup &&
                !showRecap2026Screen &&
                !showAuthScreen
            ) {
                ui.recap.Recap2026PopupDialog(
                    snapshot = readyRecapForPopup.snapshot,
                    reduceAnimations = effectiveReduceAnimations,
                    onDiscover = {
                        viewModel.dismissRecap2026Popup()
                        showRecap2026Screen = true
                    },
                    onDismiss = {
                        viewModel.dismissRecap2026Popup()
                    }
                )
            }

            // Lightweight app-wide New Year 2027 ambient particle layer (softens during playback/lyrics/video)
            if (ny2027RuntimeState.isAmbientEffectsActive && !isIntroOverlayActive && !showNewYear2027Popup) {
                val calmMode = isNowPlayingExpanded || showLyricsScreen || videoChromeState.hasActiveVideo
                ui.celebration.NewYear2027AmbientOverlay(
                    state = ny2027RuntimeState,
                    isCalmMode = calmMode
                )
            }

            // MAYUR Happy New Year 2027 Full-Screen Celebration Popup (01 Jan 2027 local time, first 24h)
            if (showNewYear2027Popup && !isIntroOverlayActive) {
                ui.celebration.NewYear2027GreetingDialog(
                    reduceAnimations = effectiveReduceAnimations || !ny2027Settings.decorativeAnimationsEnabled,
                    isAppMusicPlaying = viewModel.playbackStatusSummary.value.isPlaying,
                    onDismiss = onDismissNewYear2027Popup
                )
            }

            // Full-screen MAYUR Authentication & Account Management Overlay (never interrupts playback)
            AnimatedVisibility(
                visible = showAuthScreen,
                enter = pushEnter,
                exit = pushExit
            ) {
                ui.auth.MayurAuthScreen(
                    authState = authSessionState,
                    initialMode = authInitialMode,
                    onClose = {
                        viewModel.clearAuthFeedback()
                        showAuthScreen = false
                    },
                    onSignInWithEmail = { email, password ->
                        viewModel.signInWithEmail(email, password)
                    },
                    onCreateAccountWithEmail = { email, password, confirmPassword, displayName ->
                        viewModel.createAccountWithEmail(email, password, confirmPassword, displayName)
                    },
                    onSignInWithGoogle = {
                        (context as? Activity)?.let { activity ->
                            viewModel.signInWithGoogle(activity)
                        }
                    },
                    onSendPasswordReset = { email ->
                        viewModel.sendPasswordResetEmail(email)
                    },
                    onResendEmailVerification = {
                        viewModel.resendEmailVerification()
                    },
                    onContinueAsGuest = {
                        viewModel.continueAsGuest()
                    },
                    onSignOut = {
                        viewModel.signOutToGuestMode()
                    },
                    onDeleteEmailAccount = { currentPassword ->
                        viewModel.deleteEmailAccount(currentPassword)
                    },
                    onDeleteGoogleAccount = {
                        (context as? Activity)?.let { activity ->
                            viewModel.deleteGoogleAccount(activity)
                        }
                    },
                    onClearFeedback = {
                        viewModel.clearAuthFeedback()
                    }
                )
            }

            // Feature-Specific Sign-In Prompt (never interrupts active playback)
            featureSignInPrompt?.let { prompt ->
                ui.auth.FeatureSignInPromptDialog(
                    prompt = prompt,
                    isAuthBusy = authSessionState.isBusy,
                    onContinueWithGoogle = {
                        (context as? Activity)?.let { activity ->
                            viewModel.signInWithGoogle(activity)
                        }
                    },
                    onSignInWithEmail = {
                        viewModel.dismissFeatureSignInPrompt(clearPendingReturn = false)
                        authInitialMode = domain.auth.AuthScreenMode.SIGN_IN
                        showAuthScreen = true
                    },
                    onCreateAccount = {
                        viewModel.dismissFeatureSignInPrompt(clearPendingReturn = false)
                        authInitialMode = domain.auth.AuthScreenMode.CREATE_ACCOUNT
                        showAuthScreen = true
                    },
                    onDismiss = {
                        viewModel.dismissFeatureSignInPrompt(clearPendingReturn = true)
                    }
                )
            }
        }
    }
    }
}
