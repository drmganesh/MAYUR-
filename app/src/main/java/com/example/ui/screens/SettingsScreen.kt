package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Source
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DoubleTapAction
import com.example.model.LockScreenStyle
import com.example.model.SingleTapAction
import com.example.model.SwipeAction
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.download.DownloadedTrack
import domain.download.formatByteCount
import ui.downloads.DownloadManagerScreen
import ui.home.animations.HomeAnimationSettingsScreen
import ui.player.PlayerAppearanceHubScreen
import ui.player.PlayerAppearanceSection
import data.cache.formatCacheLimitLabel
import data.cache.formatCacheSize
import ui.settings.BackgroundPlaybackSettingsScreen
import ui.settings.CacheManagementScreen
import ui.settings.DynamicThemeSettingsScreen
import ui.settings.LibraryFolderManagementScreen
import ui.settings.MusicExperienceSettingsScreen
import ui.settings.OnlineMusicSettingsScreen
import ui.settings.OnlineVideoPlayerGesturesScreen
import ui.settings.ProfileSettingsScreen
import ui.settings.SeekbarStyleScreen
import ui.settings.SettingsAboutContent
import ui.settings.VideoExperienceSettingsScreen
import ui.settings.rememberInstalledAppVersion
import ui.components.UserProfileAvatar
import ui.motion.LocalEffectiveMotionState
import ui.motion.SonoraTransitions
import ui.theme.EditorialAccentSwatches
import ui.theme.EditorialColors
import ui.theme.HomeThemeMode
import ui.theme.LocalEditorialColors
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SonoraViewModel,
    onOpenNowPlaying: () -> Unit = {},
    onOpenFolderManagement: (() -> Unit)? = null,
    onOpenDownloadManager: (() -> Unit)? = null,
    onOpenOnlineMusic: () -> Unit = {},
    onOpenOnlineLibrary: () -> Unit = {},
    onOpenPetWardrobe: () -> Unit = {},
    onOpenAuth: (domain.auth.AuthScreenMode) -> Unit = {},
    onOpenMayurEq: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalEditorialColors.current
    val context = LocalContext.current
    val userProfile by viewModel.userProfile.collectAsState()
    val authSessionState by viewModel.authSessionState.collectAsState()
    val analyticsConsentState by viewModel.analyticsConsentState.collectAsState()
    val stopInternetWhenClosed by viewModel.stopInternetWhenClosed.collectAsState()

    val homeThemeMode by viewModel.homeThemeMode.collectAsState()
    val customAccentArgb by viewModel.homeCustomAccentArgb.collectAsState()
    val reduceAnimations by viewModel.reduceAnimations.collectAsState()
    val playerStyle by viewModel.playerStyle.collectAsState()
    val seekbarStyle by viewModel.seekbarStyle.collectAsState()
    val dynamicColorsEnabled by viewModel.dynamicColorsEnabled.collectAsState()
    val dynamicThemeMode by viewModel.dynamicThemeMode.collectAsState()
    val dynamicAppearanceMode by viewModel.dynamicAppearanceMode.collectAsState()
    val dynamicColorIntensity by viewModel.dynamicColorIntensity.collectAsState()
    val dynamicGradientEnabled by viewModel.dynamicGradientEnabled.collectAsState()
    val homeAnimationLevel by viewModel.homeAnimationLevel.collectAsState()
    val dailyMixAnimationStyle by viewModel.dailyMixAnimationStyle.collectAsState()
    val weatherAmbientSettings by viewModel.weatherAmbientSettings.collectAsState()
    val weatherFetchState by viewModel.weatherFetchState.collectAsState()
    val festivalAtmosphereSettings by viewModel.festivalAtmosphereSettings.collectAsState()
    val pendingReturnFeature by viewModel.pendingReturnFeature.collectAsState()
    val ambientMoviesSettings by viewModel.ambientMoviesSettings.collectAsState()
    val activeMovieAmbientResolution by viewModel.activeMovieAmbientResolution.collectAsState()

    val gaplessEnabled by viewModel.gaplessEnabled.collectAsState()
    val crossfadeSeconds by viewModel.crossfadeSeconds.collectAsState()
    val playbackSpeed by viewModel.playbackSpeed.collectAsState()
    val automixEnabled by viewModel.automixEnabled.collectAsState()
    val matchNextSongEnabled by viewModel.matchNextSongEnabled.collectAsState()
    val audioFocusEnabled by viewModel.audioFocusEnabled.collectAsState()
    val resumeOnLaunch by viewModel.resumeOnLaunch.collectAsState()
    val headsetAutoPlayPause by viewModel.headsetAutoPlayPause.collectAsState()

    val gestureConfig by viewModel.playerGestureConfig.collectAsState()
    val miniPlayerStyle by viewModel.miniPlayerStyle.collectAsState()
    val lockScreenStyle by viewModel.lockScreenStyle.collectAsState()

    val isTwsConnected by viewModel.isTwsConnected.collectAsState()
    val connectedAudioDeviceName by viewModel.connectedAudioDeviceName.collectAsState()

    val allSongs by viewModel.allSongs.collectAsState()
    val folderFilterSettings by viewModel.folderFilterSettings.collectAsState()
    val showLockScreenControls by viewModel.showLockScreenControls.collectAsState()
    val showNotificationFormatBadge by viewModel.showNotificationFormatBadge.collectAsState()
    val onlineContentCountry by viewModel.onlineContentCountry.collectAsState()
    val onlineContentLanguage by viewModel.onlineContentLanguage.collectAsState()
    val selectedOnlineProvider by viewModel.selectedOnlineProvider.collectAsState()
    val hqAudioSettings by viewModel.hqAudioSettings.collectAsState()
    val hqProviderStatus by viewModel.hqProviderStatus.collectAsState()
    val pendingReturnToHqSettings by viewModel.pendingReturnToHqSettings.collectAsState()
    val videoGestureSettings by viewModel.videoController.gestureSettings.collectAsState()
    val videoExperienceSettings by viewModel.videoExperienceSettings.collectAsState()
    val musicExperienceSettings by viewModel.musicExperienceSettings.collectAsState()

    val downloadStorageSummary by viewModel.downloadStorageSummary.collectAsState()
    val downloadedTracks by viewModel.downloadedTracks.collectAsState()
    val downloadTasks by viewModel.downloadTasks.collectAsState()
    val activeDownloadTasksCount by viewModel.activeDownloadTasksCount.collectAsState()
    val cacheSettings by viewModel.cacheSettings.collectAsState()
    val cacheStorageSnapshot by viewModel.cacheStorageSnapshot.collectAsState()

    val motionConfig by viewModel.motionConfig.collectAsState()
    val gestureTransitionConfig by viewModel.gestureTransitionConfig.collectAsState()
    val virtualPetSettings by viewModel.virtualPetSettings.collectAsState()

    var showMotionGesturesSettings by remember { mutableStateOf(false) }
    var showGestureTransitionsSettings by remember { mutableStateOf(false) }
    var showVirtualPetSettings by remember { mutableStateOf(false) }
    var showProfileSettings by remember { mutableStateOf(false) }
    var showOnlineVideoPlayerGestures by remember { mutableStateOf(false) }
    var showVideoExperienceSettings by remember { mutableStateOf(false) }
    var showMusicExperienceSettings by remember { mutableStateOf(false) }
    var showLyricsSettings by remember { mutableStateOf(false) }
    val lyricsAppearance by viewModel.lyricsAppearance.collectAsState()
    var showOnlineMusicSettings by remember { mutableStateOf(false) }
    var showHqAudioSettings by remember { mutableStateOf(false) }
    var showHomeAnimationSettings by remember { mutableStateOf(false) }
    var showAmbientEffectsSettings by remember { mutableStateOf(false) }
    var showFestivalAtmosphereSettings by remember { mutableStateOf(false) }
    var showAmbientMoviesSettings by remember { mutableStateOf(false) }
    var showPlayerAppearanceHub by remember { mutableStateOf(false) }
    var playerAppearanceHubInitialSection by remember { mutableStateOf(PlayerAppearanceSection.NOW_PLAYING) }
    var showSeekbarStyleScreen by remember { mutableStateOf(false) }

    LaunchedEffect(authSessionState.isSignedIn, pendingReturnFeature) {
        val target = pendingReturnFeature ?: return@LaunchedEffect
        if (!authSessionState.isSignedIn) return@LaunchedEffect
        when (target) {
            domain.auth.RestrictedFeature.VIRTUAL_PET -> {
                showVirtualPetSettings = true
                viewModel.consumePendingReturnFeature()
            }
            domain.auth.RestrictedFeature.AMBIENT_WEATHER -> {
                showAmbientEffectsSettings = true
                viewModel.consumePendingReturnFeature()
            }
            domain.auth.RestrictedFeature.FESTIVAL_ATMOSPHERE -> {
                showFestivalAtmosphereSettings = true
                viewModel.consumePendingReturnFeature()
            }
            domain.auth.RestrictedFeature.SEEKBAR_CUSTOMIZATION -> {
                showSeekbarStyleScreen = true
                viewModel.consumePendingReturnFeature()
            }
            domain.auth.RestrictedFeature.ONLINE_AUDIO_DOWNLOAD -> {
                viewModel.consumePendingReturnFeature()
            }
        }
    }
    LaunchedEffect(authSessionState.isSignedIn, pendingReturnToHqSettings) {
        if (authSessionState.isSignedIn && pendingReturnToHqSettings) {
            showHqAudioSettings = true
            viewModel.consumePendingReturnToHqSettings()
        }
    }
    var showDynamicThemeSettings by remember { mutableStateOf(false) }
    var showDynamicBackdropSettings by remember { mutableStateOf(false) }
    val dynamicBackdropSettings by viewModel.dynamicBackdropSettings.collectAsState()
    var showInternalFolderManagement by remember { mutableStateOf(false) }
    var showInternalDownloadManager by remember { mutableStateOf(false) }
    var showCacheManagement by remember { mutableStateOf(false) }
    var showBackgroundPlaybackSettings by remember { mutableStateOf(false) }
    var showManageDownloadedFilesSheet by remember { mutableStateOf(false) }
    var showClearDownloadHistoryDialog by remember { mutableStateOf(false) }
    var downloadedTrackPendingDelete by remember { mutableStateOf<DownloadedTrack?>(null) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showClearListeningHistoryDialog by remember { mutableStateOf(false) }
    var listeningHistoryClearedNotice by remember { mutableStateOf(false) }
    var rescanRequested by remember { mutableStateOf(false) }

    val expandedSections by viewModel.expandedSettingsSections.collectAsState()
    val listState = rememberLazyListState()
    val installedAppVersion = rememberInstalledAppVersion()
    val appUpdateSummary by viewModel.appUpdateSummaryState.collectAsState()
    val motionState = LocalEffectiveMotionState.current
    val pushEnter = SonoraTransitions.pushEnter(motionState)
    val pushExit = SonoraTransitions.pushExit(motionState)

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.backgroundBrush)
                .testTag("settings_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            ui.backdrop.DynamicBackdropLayer(
                screenId = domain.backdrop.BackdropScreenId.SETTINGS,
                modifier = Modifier.fillMaxSize()
            )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .statusBarsPadding()
        ) {
            // Editorial Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    Surface(
                        onClick = { onBack() },
                        shape = CircleShape,
                        color = colors.surface,
                        contentColor = colors.textPrimary,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_back_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.textPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                }
                val ny2027SettingsState = ui.celebration.LocalNewYear2027State.current
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Settings",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 28.sp,
                            color = colors.textPrimary
                        )
                        if (ny2027SettingsState.isSeasonalVisualActive) {
                            ui.celebration.NewYear2027SeasonalChip(label = "2027")
                        }
                    }
                    Text(
                        text = "${domain.branding.AppBranding.APP_NAME} Aesthetic UI • Audio & Library",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }
            ui.celebration.NewYear2027TopAccentLine(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
            val ny2027SettingsCardState = ui.celebration.LocalNewYear2027State.current

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("settings_lazy_column"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Temporary New Year 2027 Celebration Settings (account-free, auto-expires 2 Jan 2027 local)
                if (ny2027SettingsCardState.phase.isSeasonalThemeActive) {
                    item(key = "settings_section_ny2027") {
                        ui.celebration.NewYear2027SettingsSection(
                            state = ny2027SettingsCardState,
                            colors = colors,
                            onUpdateSettings = { transform ->
                                viewModel.updateNewYear2027Settings(transform)
                            },
                            onOpenGreetingCard = {
                                viewModel.requestOpenNewYear2027GreetingCard()
                            }
                        )
                    }
                }

                // 0. PROFILE (Local User Profile)
                item(key = "settings_section_profile") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        shadowElevation = 3.dp,
                        onClick = { showProfileSettings = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_profile_row")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserProfileAvatar(
                                userProfile = userProfile,
                                colors = colors,
                                size = 54.dp,
                                borderWidth = 1.5.dp,
                                shadowElevation = 4.dp,
                                reduceAnimations = reduceAnimations
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(id = com.example.R.string.settings_profile_title),
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.1.sp,
                                    color = colors.accentStrong
                                )
                                Text(
                                    text = userProfile.displayName,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(id = com.example.R.string.settings_profile_subtitle),
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Profile settings",
                                tint = colors.textMuted
                            )
                        }
                    }
                }

                // 0b. ACCOUNT & PRIVACY (Free Firebase Auth, Guest Mode & Optional Analytics Consent)
                item(key = "settings_section_account_privacy") {
                    val accountStatusSubtitle = if (authSessionState.isSignedIn) {
                        "${authSessionState.provider.displayLabel} • ${authSessionState.email ?: "Signed in"}"
                    } else {
                        "Guest Mode • Unlimited online music & video"
                    }
                    ExpandableSettingsSection(
                        sectionKey = "account_privacy",
                        icon = Icons.Rounded.VerifiedUser,
                        title = "ACCOUNT & PRIVACY",
                        subtitle = if (authSessionState.isSignedIn) "Signed in" else "Guest Mode",
                        expanded = "account_privacy" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("account_privacy") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsLinkRow(
                            icon = Icons.Rounded.VerifiedUser,
                            title = if (authSessionState.isSignedIn) "Account & Sign-In" else "Sign In or Create Account",
                            subtitle = accountStatusSubtitle,
                            colors = colors,
                            modifier = Modifier.testTag("settings_account_access_row"),
                            onClick = {
                                onOpenAuth(
                                    if (authSessionState.isSignedIn) {
                                        domain.auth.AuthScreenMode.ACCOUNT_MANAGEMENT
                                    } else {
                                        domain.auth.AuthScreenMode.SIGN_IN
                                    }
                                )
                            }
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        SettingsSwitchRow(
                            title = "Optional App Analytics",
                            subtitle = "Share anonymous app usage counts (never personal info, emails, history, or ad tracking). You can turn this off anytime.",
                            checked = analyticsConsentState == data.preferences.AnalyticsConsentState.GRANTED,
                            onCheckedChange = { enabled ->
                                viewModel.setAnalyticsConsent(
                                    if (enabled) data.preferences.AnalyticsConsentState.GRANTED
                                    else data.preferences.AnalyticsConsentState.DENIED
                                )
                            },
                            colors = colors,
                            switchModifier = Modifier.testTag("settings_analytics_consent_switch")
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        SettingsSwitchRow(
                            title = if (authSessionState.isSignedIn) {
                                androidx.compose.ui.res.stringResource(com.example.R.string.settings_stop_internet_when_closed_title)
                            } else {
                                "${androidx.compose.ui.res.stringResource(com.example.R.string.settings_stop_internet_when_closed_title)} (Sign in to disable)"
                            },
                            subtitle = if (authSessionState.isSignedIn) {
                                androidx.compose.ui.res.stringResource(com.example.R.string.settings_stop_internet_when_closed_desc)
                            } else {
                                androidx.compose.ui.res.stringResource(com.example.R.string.settings_stop_internet_when_closed_guest_desc)
                            },
                            checked = stopInternetWhenClosed,
                            onCheckedChange = { enabled ->
                                viewModel.setStopInternetWhenClosed(enabled)
                            },
                            colors = colors,
                            switchModifier = Modifier.testTag("settings_stop_internet_when_closed_switch")
                        )
                    }
                }

                // 1. APPEARANCE
                item(key = "settings_section_appearance") {
                    ExpandableSettingsSection(
                        sectionKey = "appearance",
                        icon = Icons.Rounded.Palette,
                        title = "APPEARANCE",
                        subtitle = homeThemeMode.displayName,
                        expanded = "appearance" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("appearance") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        Text(
                            text = "App Theme Palette (9 Themes)",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HomeThemeMode.entries.forEach { mode ->
                                val selected = homeThemeMode == mode
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (selected) colors.accentPill.copy(alpha = 0.6f) else colors.surfaceTinted,
                                    modifier = Modifier
                                        .width(126.dp)
                                        .border(
                                            width = if (selected) 1.5.dp else 0.75.dp,
                                            color = if (selected) colors.accentStrong else colors.cardBorder,
                                            shape = RoundedCornerShape(18.dp)
                                        )
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { viewModel.setHomeThemeMode(mode) }
                                        .testTag("settings_theme_${mode.id}")
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Box(modifier = Modifier.width(44.dp).height(26.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .background(Color(mode.previewColorArgb), CircleShape)
                                                    .border(1.dp, colors.cardBorder, CircleShape)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .offset(x = 14.dp)
                                                    .background(Color(mode.previewAccentArgb), CircleShape)
                                                    .border(1.dp, colors.cardBorder, CircleShape)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = mode.displayName,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Custom Accent Hue",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (customAccentArgb == null) colors.accentStrong else colors.surfaceTinted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { viewModel.setHomeCustomAccentArgb(null) }
                            ) {
                                Text(
                                    text = "Default",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = if (customAccentArgb == null) colors.onAccentStrong else colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }

                            EditorialAccentSwatches.presets.forEach { (name, argb) ->
                                val picked = customAccentArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (picked) 2.5.dp else 1.dp,
                                            color = if (picked) colors.textPrimary else colors.cardBorder,
                                            shape = CircleShape
                                        )
                                        .clickable { viewModel.setHomeCustomAccentArgb(argb) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (picked) {
                                        Icon(Icons.Rounded.Check, contentDescription = name, tint = Color.Black, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = colors.cardBorder)
                        Spacer(modifier = Modifier.height(12.dp))

                        // Settings -> Appearance -> Motion Effects (Full / Reduced / Minimal Motion)
                        Text(
                            text = "Motion Effects",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colors.textPrimary,
                            modifier = Modifier.testTag("settings_motion_effects_header")
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val motionHint = when {
                            motionState.systemAnimatorScale <= 0.01f ->
                                "System Remove Animations is active — ${domain.branding.AppBranding.APP_NAME} keeps transitions instant."
                            motionState.isPowerSaveMode ->
                                "Battery Saver is active — parallax & heavy ambient motion automatically paused."
                            else -> motionConfig.motionEffectsLevel.subtitle
                        }
                        Text(
                            text = motionHint,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_motion_effects_group"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            domain.motion.MotionEffectsLevel.entries.forEach { level ->
                                val isSelected = motionConfig.motionEffectsLevel == level
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) colors.accentStrong else colors.surfaceTinted,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 0.75.dp,
                                            color = if (isSelected) colors.accentStrong else colors.cardBorder,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { viewModel.setMotionEffectsLevel(level) }
                                        .testTag("settings_motion_effects_${level.name.lowercase()}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    ) {
                                        Text(
                                            text = level.label,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = if (isSelected) colors.onAccentStrong else colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        SettingsSwitchRow(
                            title = "Reduce Animations",
                            subtitle = "Minimize motion transitions & glowing pulses",
                            checked = reduceAnimations,
                            onCheckedChange = { viewModel.setReduceAnimations(it) },
                            colors = colors
                        )

                        SettingsSwitchRow(
                            title = "Dynamic Album Art",
                            subtitle = "Adapt app colors automatically to playing cover",
                            checked = dynamicColorsEnabled,
                            onCheckedChange = { viewModel.setDynamicColorsEnabled(it) },
                            colors = colors
                        )

                        SettingsSwitchRow(
                            title = "Dynamic Gradient",
                            subtitle = "Smooth tonal album-art gradients behind screens",
                            checked = dynamicGradientEnabled,
                            onCheckedChange = { viewModel.setDynamicGradientEnabled(it) },
                            colors = colors
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        SettingsLinkRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Motion & Gestures",
                            subtitle = "${motionConfig.motionEffectsLevel.label} • ${motionConfig.transitionStyle.label} • ${motionConfig.gestureSensitivity.label} sensitivity",
                            colors = colors,
                            modifier = Modifier.testTag("settings_motion_gestures_row"),
                            onClick = { showMotionGesturesSettings = true }
                        )

                        SettingsLinkRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Gesture Transitions",
                            subtitle = if (gestureTransitionConfig.enabled) {
                                if (gestureTransitionConfig.usePerCategoryStyles) {
                                    "15 styles • Custom per category"
                                } else {
                                    "${gestureTransitionConfig.globalStyle.label} • Speed ${String.format("%.1fx", gestureTransitionConfig.animationSpeed)}"
                                }
                            } else {
                                "Simplified fades • Tap to customize 15 styles"
                            },
                            colors = colors,
                            modifier = Modifier.testTag("settings_gesture_transitions_row"),
                            onClick = { showGestureTransitionsSettings = true }
                        )

                        SettingsLinkRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Home Animations",
                            subtitle = "${homeAnimationLevel.displayName} • Daily Mix: ${dailyMixAnimationStyle.displayName}",
                            colors = colors,
                            onClick = { showHomeAnimationSettings = true }
                        )

                        val weatherRequiresSignIn = !authSessionState.isSignedIn
                        val ambientSubtitle = if (weatherRequiresSignIn) {
                            "Off • Sign in to activate (All-India locations)"
                        } else {
                            when (weatherAmbientSettings.mode) {
                                domain.weather.WeatherEffectMode.OFF ->
                                    "Off • Weather-synced All-India atmosphere"
                                domain.weather.WeatherEffectMode.MANUAL ->
                                    "Manual • ${weatherAmbientSettings.manualPreset.label} (Simulated)"
                                domain.weather.WeatherEffectMode.AUTOMATIC -> {
                                    val snap = weatherFetchState.latestSnapshot?.takeIf {
                                        it.locationId.equals(weatherAmbientSettings.selectedLocation.id, ignoreCase = true)
                                    }
                                    val place = weatherAmbientSettings.selectedLocation.shortDisplayName
                                    if (snap != null) {
                                        "Auto • $place • ${snap.temperatureC.toInt()}°C ${snap.conditionLabel}"
                                    } else {
                                        "Auto • $place • Open-Meteo weather"
                                    }
                                }
                            }
                        }
                        val ambientIcon = if (weatherRequiresSignIn) {
                            Icons.Rounded.CloudQueue
                        } else {
                            when (weatherAmbientSettings.mode) {
                                domain.weather.WeatherEffectMode.OFF -> Icons.Rounded.CloudQueue
                                domain.weather.WeatherEffectMode.MANUAL ->
                                    ui.components.atmosphereIconForPrimary(
                                        domain.weather.WeatherAtmosphereEngine.resolvePlan(
                                            settings = weatherAmbientSettings,
                                            snapshot = null,
                                            surfaceRole = domain.weather.WeatherSurfaceRole.SettingsPreview
                                        ).primary
                                    )
                                domain.weather.WeatherEffectMode.AUTOMATIC -> {
                                    val snap = weatherFetchState.latestSnapshot?.takeIf {
                                        it.locationId.equals(weatherAmbientSettings.selectedLocation.id, ignoreCase = true)
                                    }
                                    if (snap != null) {
                                        ui.components.weatherIconForCode(snap.weatherCode, snap.isDay)
                                    } else {
                                        Icons.Rounded.WbSunny
                                    }
                                }
                            }
                        }
                        SettingsLinkRow(
                            icon = ambientIcon,
                            title = "Ambient Weather Mode",
                            subtitle = ambientSubtitle,
                            colors = colors,
                            requiresSignIn = weatherRequiresSignIn,
                            modifier = Modifier.testTag("settings_ambient_effects_row"),
                            onClick = {
                                showAmbientEffectsSettings = true
                            }
                        )

                        val festivalRequiresSignIn = !authSessionState.isSignedIn
                        val festivalSubtitle = when {
                            festivalRequiresSignIn -> "Off • Sign in required"
                            !festivalAtmosphereSettings.enabled -> "Off • Pan-India Hindu festival effects"
                            else -> "On • ${festivalAtmosphereSettings.regionMode.label}"
                        }
                        SettingsLinkRow(
                            icon = Icons.Rounded.Celebration,
                            title = "Festival Atmosphere",
                            subtitle = festivalSubtitle,
                            colors = colors,
                            requiresSignIn = festivalRequiresSignIn,
                            modifier = Modifier.testTag("settings_festival_atmosphere_row"),
                            onClick = {
                                if (viewModel.requestFeatureAccess(domain.auth.RestrictedFeature.FESTIVAL_ATMOSPHERE)) {
                                    showFestivalAtmosphereSettings = true
                                }
                            }
                        )

                        val activeMovieEvent = activeMovieAmbientResolution.activeEvent
                        val nextMovieRelease = activeMovieAmbientResolution.nextScheduledMappedRelease
                        val ambientMoviesSubtitle = when {
                            activeMovieAmbientResolution.isEffectActive && activeMovieEvent != null ->
                                "Active Today • ${activeMovieEvent.movie.title} (IST)"
                            ambientMoviesSettings.enabled && nextMovieRelease != null ->
                                "On • Next: ${nextMovieRelease.movie.title} (${nextMovieRelease.effectiveReleaseDate})"
                            ambientMoviesSettings.enabled ->
                                "On • Region IN theatrical releases (Asia/Kolkata)"
                            ambientMoviesSettings.connectionStatus == domain.movies.TmdbConnectionStatus.NOT_CONFIGURED ->
                                "Off • Configure TMDB API key for India theatrical effects"
                            else ->
                                "Off • ${ambientMoviesSettings.connectionStatus.displayLabel}"
                        }
                        SettingsLinkRow(
                            icon = Icons.Rounded.Movie,
                            title = "Ambient Movies",
                            subtitle = ambientMoviesSubtitle,
                            colors = colors,
                            modifier = Modifier.testTag("settings_ambient_movies_row"),
                            onClick = { showAmbientMoviesSettings = true }
                        )

                        SettingsLinkRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Dynamic Colours & Modes",
                            subtitle = if (dynamicColorsEnabled) "${dynamicAppearanceMode.displayName} • ${dynamicColorIntensity.displayName}" else "Off • ${dynamicThemeMode.displayName}",
                            colors = colors,
                            onClick = { showDynamicThemeSettings = true }
                        )

                        SettingsLinkRow(
                            icon = Icons.Rounded.Palette,
                            title = "Music Player",
                            subtitle = "${playerStyle.displayName} • ${miniPlayerStyle.displayName} • Styles, artwork, visualizer & controls",
                            colors = colors,
                            modifier = Modifier.testTag("settings_music_player_row"),
                            onClick = {
                                playerAppearanceHubInitialSection = PlayerAppearanceSection.NOW_PLAYING
                                showPlayerAppearanceHub = true
                            }
                        )

                        val seekbarRequiresSignIn = !authSessionState.isSignedIn
                        SettingsLinkRow(
                            icon = Icons.Rounded.LinearScale,
                            title = "Seekbar Style",
                            subtitle = if (seekbarRequiresSignIn) {
                                "${seekbarStyle.displayName} (Default) • Sign in for custom styles"
                            } else {
                                "${seekbarStyle.displayName} • 10 styles"
                            },
                            colors = colors,
                            requiresSignIn = seekbarRequiresSignIn,
                            modifier = Modifier.testTag("settings_seekbar_style_row"),
                            onClick = { showSeekbarStyleScreen = true }
                        )

                        HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 10.dp))

                        SettingsSwitchRow(
                            title = "Player Gestures",
                            subtitle = "Master switch for artwork & screen edge player gestures",
                            checked = gestureConfig.gesturesEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.updatePlayerGestureConfig { it.copy(gesturesEnabled = enabled) }
                            },
                            colors = colors
                        )
                        if (gestureConfig.gesturesEnabled) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Single-Tap Artwork Action",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            GestureOptionChipRow(
                                options = SingleTapAction.entries.map { it to it.label },
                                selected = gestureConfig.singleTapAction,
                                onSelect = { action ->
                                    viewModel.updatePlayerGestureConfig { it.copy(singleTapAction = action) }
                                },
                                colors = colors
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                            SettingsSwitchRow(
                                title = "Double-Tap Artwork Gesture",
                                subtitle = "Double-tap artwork to seek or trigger quick action",
                                checked = gestureConfig.doubleTapEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(doubleTapEnabled = enabled) }
                                },
                                colors = colors
                            )
                            if (gestureConfig.doubleTapEnabled) {
                                GestureOptionChipRow(
                                    options = DoubleTapAction.entries.map { it to it.label },
                                    selected = gestureConfig.doubleTapAction,
                                    onSelect = { action ->
                                        viewModel.updatePlayerGestureConfig { it.copy(doubleTapAction = action) }
                                    },
                                    colors = colors
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            SettingsSwitchRow(
                                title = "Horizontal Swipe on Artwork",
                                subtitle = "Swipe artwork left or right for track skip, seek or style",
                                checked = gestureConfig.swipeArtworkEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(swipeArtworkEnabled = enabled) }
                                },
                                colors = colors
                            )
                            if (gestureConfig.swipeArtworkEnabled) {
                                Text(
                                    text = "Swipe Left Action",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                                )
                                GestureOptionChipRow(
                                    options = SwipeAction.entries.map { it to it.label },
                                    selected = gestureConfig.swipeLeftAction,
                                    onSelect = { action ->
                                        viewModel.updatePlayerGestureConfig { it.copy(swipeLeftAction = action) }
                                    },
                                    colors = colors
                                )
                                Text(
                                    text = "Swipe Right Action",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                )
                                GestureOptionChipRow(
                                    options = SwipeAction.entries.map { it to it.label },
                                    selected = gestureConfig.swipeRightAction,
                                    onSelect = { action ->
                                        viewModel.updatePlayerGestureConfig { it.copy(swipeRightAction = action) }
                                    },
                                    colors = colors
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            SettingsSwitchRow(
                                title = "Long-Press Artwork for Style Wheel",
                                subtitle = "Open quick 19-style switcher wheel anywhere",
                                checked = gestureConfig.longPressStyleWheelEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(longPressStyleWheelEnabled = enabled) }
                                },
                                colors = colors
                            )
                            SettingsSwitchRow(
                                title = "Pinch-to-Zoom Artwork",
                                subtitle = "Two-finger zoom up to 2.2x on album artwork",
                                checked = gestureConfig.pinchZoomArtworkEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(pinchZoomArtworkEnabled = enabled) }
                                },
                                colors = colors
                            )
                            SettingsSwitchRow(
                                title = "Swipe Down to Minimize",
                                subtitle = "Pull down player artwork to return to library",
                                checked = gestureConfig.swipeDownToMinimizeEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(swipeDownToMinimizeEnabled = enabled) }
                                },
                                colors = colors
                            )
                            SettingsSwitchRow(
                                title = "Swipe Up to Open Queue",
                                subtitle = "Swipe up from artwork or dock to view Up Next",
                                checked = gestureConfig.swipeUpToOpenQueueEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(swipeUpToOpenQueueEnabled = enabled) }
                                },
                                colors = colors
                            )
                            SettingsSwitchRow(
                                title = "Right-Edge Volume Slide",
                                subtitle = "Slide vertically near right edge to adjust media volume",
                                checked = gestureConfig.rightEdgeVolumeEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(rightEdgeVolumeEnabled = enabled) }
                                },
                                colors = colors
                            )
                            SettingsSwitchRow(
                                title = "Left-Edge Brightness Slide",
                                subtitle = "Slide vertically near left edge to adjust screen brightness",
                                checked = gestureConfig.leftEdgeBrightnessEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(leftEdgeBrightnessEnabled = enabled) }
                                },
                                colors = colors
                            )
                            SettingsSwitchRow(
                                title = "Haptic Gesture Feedback",
                                subtitle = "Subtle tactile confirmation when gestures trigger",
                                checked = gestureConfig.hapticFeedbackEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updatePlayerGestureConfig { it.copy(hapticFeedbackEnabled = enabled) }
                                },
                                colors = colors
                            )

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Swipe Sensitivity", fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.textPrimary)
                                Text("${String.format(Locale.US, "%.2fx", gestureConfig.swipeSensitivity)}", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colors.accentStrong)
                            }
                            Slider(
                                value = gestureConfig.swipeSensitivity,
                                onValueChange = { v ->
                                    val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.5f, 1.8f)
                                    viewModel.updatePlayerGestureConfig { it.copy(swipeSensitivity = snapped) }
                                },
                                valueRange = 0.5f..1.8f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.accentStrong,
                                    activeTrackColor = colors.accentStrong
                                )
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Swipe Distance Threshold", fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.textPrimary)
                                Text("${gestureConfig.swipeThresholdDp} dp", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colors.accentStrong)
                            }
                            Slider(
                                value = gestureConfig.swipeThresholdDp.toFloat(),
                                onValueChange = { v ->
                                    viewModel.updatePlayerGestureConfig { it.copy(swipeThresholdDp = v.roundToInt().coerceIn(32, 110)) }
                                },
                                valueRange = 32f..110f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.accentStrong,
                                    activeTrackColor = colors.accentStrong
                                )
                            )

                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = { viewModel.resetPlayerGestureConfigToDefault() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_reset_gestures_button")
                            ) {
                                Text(
                                    text = "Reset Gestures to Default",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = colors.accentStrong
                                )
                            }
                        }
                    }
                }

                // VIRTUAL PET
                item(key = "settings_virtual_pet_section") {
                    val petRequiresSignIn = !authSessionState.isSignedIn
                    val petSubtitle = if (petRequiresSignIn) {
                        "Disabled • Sign in required"
                    } else {
                        virtualPetSettings.summarySubtitle()
                    }
                    ExpandableSettingsSection(
                        sectionKey = "virtual_pet",
                        icon = Icons.Rounded.AutoAwesome,
                        title = "VIRTUAL PET",
                        subtitle = petSubtitle,
                        expanded = "virtual_pet" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("virtual_pet") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsLinkRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Mayur",
                            subtitle = petSubtitle,
                            colors = colors,
                            requiresSignIn = petRequiresSignIn,
                            modifier = Modifier.testTag("settings_virtual_pet_mayur_row"),
                            onClick = {
                                if (viewModel.requestFeatureAccess(domain.auth.RestrictedFeature.VIRTUAL_PET)) {
                                    showVirtualPetSettings = true
                                }
                            }
                        )
                    }
                }

                // 1b. DYNAMIC BACKDROP (Actual Playing Album Art + Per-Screen Customization)
                item(key = "settings_section_dynamic_backdrop") {
                    val bdGlobal = dynamicBackdropSettings.globalConfig
                    val customScreenCount = dynamicBackdropSettings.customizedScreenCount()
                    val backdropSubtitle = when {
                        !bdGlobal.enabled -> "Off • Original MAYUR backgrounds"
                        else -> buildString {
                            append(bdGlobal.activeStyleDisplayName)
                            if (bdGlobal.musicSyncEnabled) append(" • Music Sync")
                            if (customScreenCount > 0) append(" • $customScreenCount custom")
                        }
                    }
                    ExpandableSettingsSection(
                        sectionKey = "dynamic_backdrop",
                        icon = Icons.Rounded.AutoAwesome,
                        title = "DYNAMIC BACKDROP",
                        subtitle = backdropSubtitle,
                        expanded = "dynamic_backdrop" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("dynamic_backdrop") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsSwitchRow(
                            title = "Dynamic Backdrop",
                            subtitle = if (bdGlobal.enabled) {
                                "Active • Artistic album-art styles & playing cover backgrounds across MAYUR"
                            } else {
                                "Off by default • Uses MAYUR's original backgrounds with zero backdrop processing"
                            },
                            checked = bdGlobal.enabled,
                            onCheckedChange = { enabled ->
                                viewModel.updateGlobalBackdropConfig { it.copy(enabled = enabled) }
                            },
                            colors = colors,
                            switchModifier = Modifier.testTag("settings_dynamic_backdrop_enabled_switch")
                        )

                        if (bdGlobal.enabled) {
                            SettingsSwitchRow(
                                title = "Music-Synchronized Movement",
                                subtitle = "OFF by default • Smoothly animate backdrops with live music energy (no microphone needed)",
                                checked = bdGlobal.musicSyncEnabled,
                                onCheckedChange = { syncEnabled ->
                                    viewModel.updateGlobalBackdropConfig {
                                        it.copy(
                                            musicSyncEnabled = syncEnabled,
                                            animationEnabled = if (syncEnabled) true else it.animationEnabled
                                        )
                                    }
                                },
                                colors = colors,
                                switchModifier = Modifier.testTag("settings_dynamic_backdrop_music_sync_switch")
                            )

                            SettingsSwitchRow(
                                title = "Actual Playing Album Art",
                                subtitle = "Use the currently playing song's cover image alone or blended with artistic styles",
                                checked = bdGlobal.useActualAlbumArtImage,
                                onCheckedChange = { actualArt ->
                                    viewModel.updateGlobalBackdropConfig {
                                        val nextMode = when {
                                            actualArt && !it.combinationMode.showsAlbumArt -> domain.backdrop.BackdropCombinationMode.ALBUM_ART_FLUID
                                            !actualArt && it.combinationMode.showsAlbumArt -> domain.backdrop.BackdropCombinationMode.ARTISTIC_COLORS_ONLY
                                            else -> it.combinationMode
                                        }
                                        it.copy(
                                            useActualAlbumArtImage = actualArt,
                                            combinationMode = nextMode
                                        )
                                    }
                                },
                                colors = colors,
                                switchModifier = Modifier.testTag("settings_dynamic_backdrop_actual_art_switch")
                            )

                            SettingsSwitchRow(
                                title = "Automatic Album-Art Colors",
                                subtitle = "Extract palette colors from the playing song for artistic styles and tints",
                                checked = bdGlobal.useAlbumArtColors,
                                onCheckedChange = { auto ->
                                    viewModel.updateGlobalBackdropConfig {
                                        it.copy(
                                            useAlbumArtColors = auto,
                                            presetId = if (auto) domain.backdrop.BackdropPresetIds.DYNAMIC_ALBUM_ART
                                            else domain.backdrop.BackdropPresetIds.CUSTOM
                                        )
                                    }
                                },
                                colors = colors,
                                switchModifier = Modifier.testTag("settings_dynamic_backdrop_auto_switch")
                            )

                            SettingsSwitchRow(
                                title = "Automatic Music-Style Selection",
                                subtitle = "Adapt artistic style to music character • Turn OFF to keep your chosen style fixed",
                                checked = bdGlobal.autoMusicStyleSelection,
                                onCheckedChange = { autoStyle ->
                                    viewModel.updateGlobalBackdropConfig {
                                        it.copy(autoMusicStyleSelection = autoStyle)
                                    }
                                },
                                colors = colors,
                                switchModifier = Modifier.testTag("settings_dynamic_backdrop_auto_music_style_switch")
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            val openBackdropStudio = ui.backdrop.LocalBackdropStudioLauncher.current
                            SettingsLinkRow(
                                icon = Icons.Rounded.Tune,
                                title = "Customize Backdrop",
                                subtitle = "Live Preview Studio: 16 artistic styles, music sync, performance presets, crop & blur",
                                colors = colors,
                                modifier = Modifier.testTag("settings_dynamic_backdrop_customize_row"),
                                onClick = { openBackdropStudio(null) }
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            SettingsLinkRow(
                                icon = Icons.Rounded.Palette,
                                title = "Screens, Profiles & Presets Hub",
                                subtitle = "Per-screen overrides, 16 artistic presets, album-art presets & custom profiles",
                                colors = colors,
                                modifier = Modifier.testTag("settings_dynamic_backdrop_studio_row"),
                                onClick = { showDynamicBackdropSettings = true }
                            )
                        } else {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Enable Dynamic Backdrop above to access 16 artistic album-art styles, actual album-art backgrounds, and music-synchronized movement. All saved customization is preserved while disabled.",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // 2. PLAYBACK
                item(key = "settings_section_playback") {
                    ExpandableSettingsSection(
                        sectionKey = "playback",
                        icon = Icons.Rounded.PlayCircleOutline,
                        title = "PLAYBACK",
                        subtitle = "${String.format(Locale.US, "%.2fx", playbackSpeed)} • ${if (crossfadeSeconds == 0) "No crossfade" else "${crossfadeSeconds}s crossfade"}",
                        expanded = "playback" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("playback") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Playback Speed", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.textPrimary)
                            Text(
                                text = "${String.format(Locale.US, "%.2fx", playbackSpeed)}",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colors.accentStrong
                            )
                        }
                        Slider(
                            value = playbackSpeed,
                            onValueChange = {
                                val snapped = ((it * 20f).roundToInt() / 20f).coerceIn(0.5f, 2.0f)
                                viewModel.setPlaybackSpeed(snapped)
                            },
                            valueRange = 0.5f..2.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accentStrong,
                                activeTrackColor = colors.accentStrong
                            )
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Crossfade Duration", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.textPrimary)
                            Text(
                                text = if (crossfadeSeconds == 0) "OFF" else "${crossfadeSeconds}s",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colors.accentStrong
                            )
                        }
                        Slider(
                            value = crossfadeSeconds.toFloat(),
                            onValueChange = { viewModel.setCrossfadeSeconds(it.toInt()) },
                            valueRange = 0f..10f,
                            steps = 9,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accentStrong,
                                activeTrackColor = colors.accentStrong
                            )
                        )

                        SettingsSwitchRow(
                            title = "Gapless Playback",
                            subtitle = "Minimize transitions between consecutive tracks",
                            checked = gaplessEnabled,
                            onCheckedChange = { viewModel.setGaplessEnabled(it) },
                            colors = colors
                        )
                        SettingsSwitchRow(
                            title = "Automix Transition",
                            subtitle = "Auto-crossfade smoothly before track ends",
                            checked = automixEnabled,
                            onCheckedChange = { viewModel.toggleAutomix(it) },
                            colors = colors
                        )
                        SettingsSwitchRow(
                            title = "Harmonic Track Matching",
                            subtitle = "Prefer matching artist & genre flow in Automix",
                            checked = matchNextSongEnabled,
                            onCheckedChange = { viewModel.toggleMatchNextSong(it) },
                            colors = colors,
                            switchModifier = Modifier.testTag("settings_harmonic_matching_switch")
                        )
                        SettingsSwitchRow(
                            title = "Audio Focus Management",
                            subtitle = "Pause for calls & duck for navigation prompts",
                            checked = audioFocusEnabled,
                            onCheckedChange = { viewModel.setAudioFocusEnabled(it) },
                            colors = colors
                        )
                        SettingsSwitchRow(
                            title = "Resume Playback on Launch",
                            subtitle = "Remember last active track & position",
                            checked = resumeOnLaunch,
                            onCheckedChange = { viewModel.setResumeOnLaunch(it) },
                            colors = colors
                        )
                        SettingsSwitchRow(
                            title = "Headset Auto Play / Pause",
                            subtitle = "Auto-pause when wired/Bluetooth audio disconnects",
                            checked = headsetAutoPlayPause,
                            onCheckedChange = { viewModel.setHeadsetAutoPlayPause(it) },
                            colors = colors
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        if (onOpenMayurEq != null) {
                            val eqCfg by viewModel.mayurEqController.engine.config.collectAsState()
                            val eqSummary = if (eqCfg.enabled) {
                                "${eqCfg.mode.label} • ${if (eqCfg.mode == com.example.mayureq.model.MayurEqMode.GRAPHIC) "${eqCfg.graphic.bandCount}-band" else "${eqCfg.parametricBands.count { it.enabled }} active"} • ${eqCfg.activePresetName}"
                            } else {
                                "Bypassed • Flat (Graphic, Parametric, Dynamics)"
                            }
                            SettingsLinkRow(
                                icon = Icons.Rounded.GraphicEq,
                                title = "Equalizer",
                                subtitle = eqSummary,
                                colors = colors,
                                modifier = Modifier.testTag("settings_open_mayur_eq"),
                                onClick = onOpenMayurEq
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        SettingsLinkRow(
                            icon = Icons.Rounded.PlayCircleOutline,
                            title = "Background Playback & Session",
                            subtitle = "Background playback, phone call resume, restore & Recents",
                            colors = colors,
                            modifier = Modifier.testTag("settings_open_background_session"),
                            onClick = { showBackgroundPlaybackSettings = true }
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.surfaceTinted,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "ReplayGain tag normalization is not natively supported by Android MediaPlayer.",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }


                // 4. LIBRARY
                item(key = "settings_section_library") {
                    val folderSummary = remember(folderFilterSettings) {
                        if (folderFilterSettings.whitelistEnabled) {
                            "Whitelist Active (${folderFilterSettings.whitelistedFolders.size}) • ${folderFilterSettings.blacklistedFolders.size} hidden"
                        } else if (folderFilterSettings.blacklistedFolders.isNotEmpty()) {
                            "${folderFilterSettings.blacklistedFolders.size} blacklisted • Whitelist Off"
                        } else {
                            "Blacklist & multi-folder Whitelist controls"
                        }
                    }
                    ExpandableSettingsSection(
                        sectionKey = "library",
                        icon = Icons.Rounded.FolderSpecial,
                        title = "LIBRARY",
                        subtitle = "${allSongs.size} active tracks",
                        expanded = "library" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("library") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsLinkRow(
                            icon = Icons.Rounded.FolderSpecial,
                            title = "Folder Blacklist & Whitelist",
                            subtitle = folderSummary,
                            colors = colors,
                            onClick = {
                                onOpenFolderManagement?.invoke() ?: run { showInternalFolderManagement = true }
                            }
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    viewModel.loadLocalSongs()
                                    rescanRequested = true
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(colors.accentPill, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colors.onAccentPill, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Rescan Device Music", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.textPrimary)
                                Text(
                                    text = if (rescanRequested) "Library refreshed (${allSongs.size} tracks)" else "${allSongs.size} tracks indexed offline",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 12.sp,
                                    color = if (rescanRequested) colors.accentStrong else colors.textSecondary
                                )
                            }
                        }
                    }
                }

                // 5. ONLINE MUSIC (Region, Streaming Services, Discovery & Online Library)
                item(key = "settings_section_online_music") {
                    val countryName = domain.online.OnlineRegionCatalog.supportedCountries
                        .firstOrNull { it.code.equals(onlineContentCountry, ignoreCase = true) }
                        ?.name ?: onlineContentCountry
                    val languageName = domain.online.OnlineRegionCatalog.supportedLanguages
                        .firstOrNull { it.code.equals(onlineContentLanguage, ignoreCase = true) }
                        ?.name ?: onlineContentLanguage
                    val providerName = selectedOnlineProvider?.displayName ?: "YT Music"
                    ExpandableSettingsSection(
                        sectionKey = "online_music",
                        icon = Icons.Rounded.CloudQueue,
                        title = "ONLINE MUSIC",
                        subtitle = "$providerName • ${onlineContentCountry.uppercase()} • ${onlineContentLanguage.uppercase()}",
                        expanded = "online_music" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("online_music") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsLinkRow(
                            icon = Icons.Rounded.CloudQueue,
                            title = stringResource(id = com.example.R.string.settings_online_music_title),
                            subtitle = "$providerName • $countryName ($onlineContentCountry) • $languageName ($onlineContentLanguage)",
                            colors = colors,
                            modifier = Modifier.testTag("settings_online_music_row"),
                            onClick = { showOnlineMusicSettings = true }
                        )
                        SettingsLinkRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Music Experience",
                            subtitle = "Artwork: ${musicExperienceSettings.albumArtworkQualityMode.label} • ${if (musicExperienceSettings.unlimitedQueueEnabled) "Unlimited Queue" else "Standard Queue"} • ${if (musicExperienceSettings.autoSongRadioEnabled) "Auto Radio" else "Manual Radio"}",
                            colors = colors,
                            modifier = Modifier.testTag("settings_music_experience_row"),
                            onClick = { showMusicExperienceSettings = true }
                        )
                        SettingsLinkRow(
                            icon = Icons.Rounded.Lyrics,
                            title = "Lyrics",
                            subtitle = buildString {
                                when {
                                    lyricsAppearance.visualConfig.focusWordSingleLineEnabled ->
                                        append("Display Style: Focus Word + Single-Line Animation")
                                    lyricsAppearance.visualConfig.singleLineAnimatedLyricsEnabled ->
                                        append("Display Style: Single-Line Animated Lyrics")
                                    lyricsAppearance.visualConfig.focusedWordAnimationEnabled ->
                                        append("Display Style: Focused Word Animation")
                                    else ->
                                        append("Display Style: Full Synchronized Lyrics")
                                }
                                if (lyricsAppearance.visualConfig.transliterationEnabled) {
                                    append(" • ${lyricsAppearance.visualConfig.transliterationDisplayMode.displayName}")
                                }
                                append(" • ${lyricsAppearance.visualConfig.animationStyle.displayName}")
                            },
                            colors = colors,
                            modifier = Modifier.testTag("settings_lyrics_row"),
                            onClick = { showLyricsSettings = true }
                        )
                        val hqSubtitle = when {
                            !authSessionState.isSignedIn -> "Locked • Sign in to enable optional up to 320 kbps audio"
                            hqAudioSettings.enabled -> "On • ${hqProviderStatus.status.label} • Automatic default fallback"
                            else -> "Off • Prefer verified HQ streams when available"
                        }
                        SettingsLinkRow(
                            icon = if (authSessionState.isSignedIn) Icons.Rounded.HighQuality else Icons.Rounded.Lock,
                            title = stringResource(id = com.example.R.string.hq_audio_title),
                            subtitle = hqSubtitle,
                            colors = colors,
                            modifier = Modifier.testTag("settings_hq_audio_row"),
                            onClick = { showHqAudioSettings = true }
                        )
                    }
                }

                // 5b. ONLINE VIDEO
                item(key = "settings_section_online_video") {
                    ExpandableSettingsSection(
                        sectionKey = "online_video",
                        icon = Icons.Rounded.Movie,
                        title = "ONLINE VIDEO",
                        subtitle = "${if (videoExperienceSettings.autoPipEnabled) "Auto PiP" else "PiP Off"} • ${if (videoExperienceSettings.autoVideoQualityEnabled) "Auto Quality" else "Manual Quality"} • ${videoGestureSettings.defaultAspectRatio.shortLabel}",
                        expanded = "online_video" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("online_video") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsLinkRow(
                            icon = Icons.Rounded.Tune,
                            title = "Video Experience",
                            subtitle = "Automatic PiP, swipe mini-player, pinch-to-zoom, adaptive quality & download folder",
                            colors = colors,
                            modifier = Modifier.testTag("settings_video_experience_row"),
                            onClick = { showVideoExperienceSettings = true }
                        )
                        SettingsLinkRow(
                            icon = Icons.Rounded.PlayCircleOutline,
                            title = "Player Gestures",
                            subtitle = "Swipe fullscreen, smart aspect ratio (${videoGestureSettings.defaultAspectRatio.shortLabel}), ${videoGestureSettings.doubleTapSeekSeconds}s double-tap & auto-orientation",
                            colors = colors,
                            modifier = Modifier.testTag("settings_online_video_gestures_row"),
                            onClick = { showOnlineVideoPlayerGestures = true }
                        )
                    }
                }

                // 5c. STORAGE & CACHE
                item(key = "settings_section_storage_cache") {
                    val musicUsed = formatCacheSize(cacheStorageSnapshot.musicCacheBytes)
                    val videoUsed = formatCacheSize(cacheStorageSnapshot.totalVideoAndShortsBytes)
                    val musicLimit = formatCacheLimitLabel(cacheSettings.clampedMusicLimitBytes)
                    ExpandableSettingsSection(
                        sectionKey = "storage_cache",
                        icon = Icons.Rounded.SdStorage,
                        title = "STORAGE & CACHE",
                        subtitle = "Music $musicUsed / $musicLimit • Video $videoUsed",
                        expanded = "storage_cache" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("storage_cache") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsLinkRow(
                            icon = Icons.Rounded.SdStorage,
                            title = "Cache Management",
                            subtitle = "Streaming cache switches, $musicLimit music limit, preloading & cleanup",
                            colors = colors,
                            modifier = Modifier.testTag("settings_cache_management_row"),
                            onClick = { showCacheManagement = true }
                        )
                    }
                }

                // 6. DOWNLOADS
                item(key = "settings_section_downloads") {
                    val usedSpaceText = formatByteCount(downloadStorageSummary.totalBytes).ifEmpty { "0 MB" }
                    ExpandableSettingsSection(
                        sectionKey = "downloads",
                        icon = Icons.Rounded.Downloading,
                        title = "DOWNLOADS",
                        subtitle = "${downloadStorageSummary.trackCount} tracks • $usedSpaceText",
                        expanded = "downloads" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("downloads") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsLinkRow(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Download Location",
                            subtitle = if (downloadStorageSummary.folderLabel.isNotBlank()) {
                                "${downloadStorageSummary.folderLabel} • Tap to change"
                            } else {
                                "Not chosen yet • Tap to select folder"
                            },
                            colors = colors,
                            modifier = Modifier.testTag("settings_change_download_folder"),
                            onClick = { viewModel.requestChangeDownloadFolder() }
                        )
                        SettingsLinkRow(
                            icon = Icons.Rounded.Downloading,
                            title = "Open Download Manager",
                            subtitle = if (activeDownloadTasksCount > 0) {
                                "$activeDownloadTasksCount active • ${downloadTasks.size} total tasks"
                            } else {
                                "${downloadTasks.size} transfer history records"
                            },
                            colors = colors,
                            modifier = Modifier.testTag("settings_open_download_manager"),
                            onClick = {
                                onOpenDownloadManager?.invoke() ?: run { showInternalDownloadManager = true }
                            }
                        )
                        SettingsLinkRow(
                            icon = Icons.Rounded.DownloadDone,
                            title = "Manage Downloaded Files",
                            subtitle = "${downloadedTracks.size} offline files • $usedSpaceText used",
                            colors = colors,
                            modifier = Modifier.testTag("settings_manage_downloaded_files"),
                            onClick = { showManageDownloadedFilesSheet = true }
                        )
                        SettingsLinkRow(
                            icon = Icons.Rounded.CleaningServices,
                            title = "Clear Download History",
                            subtitle = "Clears task history only (keeps audio files safe)",
                            colors = colors,
                            modifier = Modifier.testTag("settings_clear_download_history"),
                            onClick = { showClearDownloadHistoryDialog = true }
                        )
                    }
                }

                // 7. NOTIFICATIONS
                item(key = "settings_section_notifications") {
                    ExpandableSettingsSection(
                        sectionKey = "notifications",
                        icon = Icons.Rounded.Notifications,
                        title = "NOTIFICATIONS",
                        subtitle = if (showLockScreenControls) "Lock-screen enabled" else "Private lock-screen",
                        expanded = "notifications" in expandedSections,
                        onToggle = { viewModel.toggleSettingsSection("notifications") },
                        colors = colors,
                        reduceAnimations = reduceAnimations
                    ) {
                        SettingsSwitchRow(
                            title = "Lock-Screen Media Controls",
                            subtitle = "Show artwork & playback buttons on lock screen",
                            checked = showLockScreenControls,
                            onCheckedChange = {
                                viewModel.setShowLockScreenControls(it)
                                viewModel.syncNotification()
                            },
                            colors = colors
                        )
                        SettingsSwitchRow(
                            title = "Audio Format Badge",
                            subtitle = "Show codec & bitrate info in media notification",
                            checked = showNotificationFormatBadge,
                            onCheckedChange = {
                                viewModel.setShowNotificationFormatBadge(it)
                                viewModel.syncNotification()
                            },
                            colors = colors
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Lock-Screen Media Style",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        GestureOptionChipRow(
                            options = LockScreenStyle.entries.map { it to it.displayName },
                            selected = lockScreenStyle,
                            onSelect = { style ->
                                viewModel.setLockScreenStyle(style)
                                viewModel.syncNotification()
                            },
                            colors = colors
                        )
                    }
                }

                // 8. ABOUT (Permanently Expanded — Never Collapsible)
                item(key = "settings_section_about") {
                    AlwaysExpandedSettingsSection(
                        sectionKey = "about",
                        icon = Icons.Rounded.Info,
                        title = "ABOUT",
                        subtitle = "${installedAppVersion.compactLabel} • Dr. M. GANESWAR",
                        colors = colors
                    ) {
                        SettingsAboutContent(
                            appVersion = installedAppVersion,
                            colors = colors,
                            reduceAnimations = reduceAnimations,
                            linksContent = {
                                ui.update.AboutAppUpdatesCard(
                                    summary = appUpdateSummary,
                                    colors = colors,
                                    onCheckForUpdates = { viewModel.checkForAppUpdatesManual() },
                                    onViewAvailableUpdate = { viewModel.openCachedAvailableUpdate() },
                                    onDownloadUpdate = { release -> viewModel.startAppUpdateDownload(release) },
                                    onInstallVerifiedUpdate = { release, verifiedApk ->
                                        viewModel.appUpdateManager.openReadyToInstallDialog(release, verifiedApk)
                                    },
                                    onOpenGitHubUrl = { url ->
                                        if (domain.update.GitHubReleaseUrlValidator.isValidOfficialRepositoryWebUrl(url)) {
                                            runCatching {
                                                val intent = android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(url)
                                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                context.startActivity(intent)
                                            }
                                        }
                                    },
                                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                                )
                                SettingsLinkRow(
                                    icon = Icons.Rounded.DeleteOutline,
                                    title = "Clear Listening & Search History",
                                    subtitle = if (listeningHistoryClearedNotice) {
                                        "Local listening, watch & search history cleared"
                                    } else {
                                        "Erase local play counts, analytics, video watch & search logs"
                                    },
                                    colors = colors,
                                    modifier = Modifier.testTag("settings_clear_listening_history_row"),
                                    onClick = { showClearListeningHistoryDialog = true }
                                )
                                SettingsLinkRow(
                                    icon = Icons.Rounded.Policy,
                                    title = "Privacy Policy",
                                    subtitle = "Zero telemetry • Local-first storage & network disclosures",
                                    colors = colors,
                                    onClick = { showPrivacyDialog = true }
                                )
                                SettingsLinkRow(
                                    icon = Icons.Rounded.Source,
                                    title = "Open-Source Libraries",
                                    subtitle = "NewPipe Extractor (GPL-3.0), Media3 & Compose",
                                    colors = colors,
                                    onClick = { showLicensesDialog = true }
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showClearListeningHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearListeningHistoryDialog = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Clear Listening & Search History?",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "This permanently clears your local listening analytics, track play counts, video watch history, and recent search queries on this device. Your downloaded files, playlists, and favorites remain untouched.",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearListeningHistoryDialog = false
                        viewModel.clearListeningHistory()
                        listeningHistoryClearedNotice = true
                    },
                    modifier = Modifier.testTag("settings_clear_history_confirm_button")
                ) {
                    Text("Clear History", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearListeningHistoryDialog = false }) {
                    Text("Cancel", color = colors.textSecondary, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = colors.surface,
            title = {
                Text("Privacy Policy & Network Disclosures", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = "${domain.branding.AppBranding.APP_NAME} stores your offline library, local playlists, favorites, profile photo, listening analytics, MAYUR pet progress, and equalizer settings privately on your device only. Advertising IDs and ad personalization are disabled.\n\n" +
                            "Privacy & Background Protection:\n" +
                            "• Stop Internet Activity When App Is Closed: Enabled by default for all users. When you remove MAYUR from Recent Apps, MAYUR cancels its background network jobs and in-flight API requests and pauses active downloads safely (minimizing MAYUR still allows background music playback). Signed-in users can customize this in Settings → Account & Privacy.\n\n" +
                            "Optional network services occur only when you use online features or choose to enable them:\n" +
                            "• Account Sign-In (Optional): Free Email/Password or Google Sign-In via Firebase Authentication. Offline music and Guest Mode work without an account, and local data is never uploaded.\n" +
                            "• Optional App Analytics: Off by default until enabled in Settings → Account & Privacy. Records only non-identifying feature counts with zero personal details or ad tracking.\n" +
                            "• Online Music, Video & Shorts: Direct HTTPS queries via NewPipe Extractor to YouTube / SoundCloud.\n" +
                            "• Optional HQ Audio (JioSaavn): Secondary provider, off by default and requires sign-in. NewPipe remains primary. When enabled, sends track title and artist queries over HTTPS to open-source JioSaavn API endpoints when NewPipe cannot satisfy requested quality or fails, with automatic fallback back to NewPipe.\n" +
                            "• Optional Spotify Playlist Import: Contacts official Spotify Web API endpoints over HTTPS only when you import a Spotify playlist; OAuth tokens are encrypted with Android Keystore and excluded from cloud backup.\n" +
                            "• Synced Lyrics: Track title & artist lookup via LRCLIB (lrclib.net).\n" +
                            "• Weather Atmosphere: Optional manual town name lookup via Open-Meteo (no GPS).\n" +
                            "• Festival Calendar Sync: Public Indian festival JSON via jsDelivr CDN.\n" +
                            "• Ambient Movies: Optional India (region IN) theatrical release lookup via official TMDB API using your own API key encrypted with Android Keystore (no GPS/location).\n" +
                            "• App Updates: Checks official public GitHub Releases at github.com/drmganesh/MAYUR- over HTTPS (no personal or device IDs sent).\n" +
                            "• Optional YouTube Account Actions: Only if you explicitly connect OAuth; tokens are encrypted via Android Keystore.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.textSecondary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text("Close", color = colors.accentStrong, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            containerColor = colors.surface,
            title = {
                Text("Open-Source Licenses", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            },
            text = {
                Text(
                    text = "• NewPipe Extractor v0.27.2-sonora.1 — TeamNewPipe (GNU GPL-3.0)\n" +
                        "  https://github.com/TeamNewPipe/NewPipeExtractor\n" +
                        "• JioSaavn API Wrapper (anirudhanishal/jiosaavn; upstream shnwazdev-jiosaavn-api & sumitkolhe/jiosaavn-api) — MIT License (wrapper only)\n" +
                        "  https://github.com/anirudhanishal/jiosaavn\n" +
                        "• Jetpack Media3 ExoPlayer & OkHttp DataSource (Apache 2.0)\n" +
                        "• AndroidX Core, Activity Compose & Lifecycle (Apache 2.0)\n" +
                        "• Jetpack Compose & Material Design 3 (Apache 2.0)\n" +
                        "• AndroidX Room Database & Preferences DataStore (Apache 2.0)\n" +
                        "• Coil Image Loading & OkHttp (Apache 2.0)\n" +
                        "• Kotlin Coroutines & Serialization (Apache 2.0)",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) {
                    Text("Close", color = colors.accentStrong, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

        AnimatedVisibility(
            visible = showProfileSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ProfileSettingsScreen(
                userProfile = userProfile,
                reduceAnimations = reduceAnimations,
                onUpdateProfileName = { newName -> viewModel.updateUserProfileNameOnly(newName) },
                onPickProfilePhoto = { uri -> viewModel.updateUserProfilePhoto(uri) },
                onRemoveProfilePhoto = { viewModel.removeUserProfilePhoto() },
                onBack = { showProfileSettings = false },
                colors = colors,
                onResetPersonalProfile = { viewModel.resetPersonalProfileData() }
            )
        }

        AnimatedVisibility(
            visible = showMotionGesturesSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.MotionGesturesSettingsScreen(
                viewModel = viewModel,
                onBack = { showMotionGesturesSettings = false },
                onOpenGestureTransitions = {
                    showMotionGesturesSettings = false
                    showGestureTransitionsSettings = true
                }
            )
        }

        AnimatedVisibility(
            visible = showGestureTransitionsSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.GestureTransitionsSettingsScreen(
                viewModel = viewModel,
                onBack = { showGestureTransitionsSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showOnlineVideoPlayerGestures,
            enter = pushEnter,
            exit = pushExit
        ) {
            OnlineVideoPlayerGesturesScreen(
                settings = videoGestureSettings,
                onSwipeFullscreenChanged = { viewModel.videoController.setSwipeFullscreenEnabled(it) },
                onAutoAspectRatioChanged = { viewModel.videoController.setAutoAspectRatioEnabled(it) },
                onDefaultAspectRatioChanged = { viewModel.videoController.setDefaultAspectRatio(it) },
                onSwipeSensitivityChanged = { viewModel.videoController.setSwipeSensitivity(it) },
                onDoubleTapSeekSecondsChanged = { viewModel.videoController.setDoubleTapSeekSeconds(it) },
                onAutoOrientationChanged = { viewModel.videoController.setAutoOrientationEnabled(it) },
                onResetToDefaults = { viewModel.videoController.resetVideoGestureSettings() },
                onBack = { showOnlineVideoPlayerGestures = false }
            )
        }

        AnimatedVisibility(
            visible = showVideoExperienceSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            VideoExperienceSettingsScreen(
                viewModel = viewModel,
                onBack = { showVideoExperienceSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showOnlineMusicSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            OnlineMusicSettingsScreen(
                viewModel = viewModel,
                onOpenMusicExperience = {
                    showOnlineMusicSettings = false
                    showMusicExperienceSettings = true
                },
                onOpenOnlineLibrary = {
                    viewModel.setLibrarySectionMode(domain.library.LibrarySectionMode.ONLINE)
                    showOnlineMusicSettings = false
                    onOpenOnlineLibrary()
                },
                onOpenOnlineMusicExplore = {
                    showOnlineMusicSettings = false
                    onOpenOnlineMusic()
                },
                onBack = { showOnlineMusicSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showHqAudioSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.HqAudioSettingsScreen(
                viewModel = viewModel,
                onBack = { showHqAudioSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showMusicExperienceSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            MusicExperienceSettingsScreen(
                viewModel = viewModel,
                onBack = { showMusicExperienceSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showLyricsSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.LyricsSettingsScreen(
                viewModel = viewModel,
                onBack = { showLyricsSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showHomeAnimationSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            HomeAnimationSettingsScreen(
                viewModel = viewModel,
                onBack = { showHomeAnimationSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showAmbientEffectsSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.AmbientEffectsSettingsScreen(
                viewModel = viewModel,
                onBack = { showAmbientEffectsSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showFestivalAtmosphereSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.FestivalSettingsScreen(
                viewModel = viewModel,
                onBack = { showFestivalAtmosphereSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showAmbientMoviesSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.AmbientMoviesSettingsScreen(
                viewModel = viewModel,
                onBack = { showAmbientMoviesSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showVirtualPetSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.settings.MayurVirtualPetSettingsScreen(
                viewModel = viewModel,
                onBack = { showVirtualPetSettings = false },
                onOpenPetWardrobe = onOpenPetWardrobe
            )
        }

        AnimatedVisibility(
            visible = showInternalFolderManagement,
            enter = pushEnter,
            exit = pushExit
        ) {
            BackHandler { showInternalFolderManagement = false }
            LibraryFolderManagementScreen(
                viewModel = viewModel,
                onBack = { showInternalFolderManagement = false }
            )
        }

        AnimatedVisibility(
            visible = showDynamicThemeSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            DynamicThemeSettingsScreen(
                viewModel = viewModel,
                onBack = { showDynamicThemeSettings = false },
                onOpenPlayer = {
                    showDynamicThemeSettings = false
                    onOpenNowPlaying()
                }
            )
        }

        AnimatedVisibility(
            visible = showPlayerAppearanceHub,
            enter = pushEnter,
            exit = pushExit
        ) {
            PlayerAppearanceHubScreen(
                viewModel = viewModel,
                initialSection = playerAppearanceHubInitialSection,
                onBack = { showPlayerAppearanceHub = false },
                onOpenPlayer = {
                    showPlayerAppearanceHub = false
                    onOpenNowPlaying()
                }
            )
        }

        if (showClearDownloadHistoryDialog) {
            AlertDialog(
                onDismissRequest = { showClearDownloadHistoryDialog = false },
                containerColor = colors.surface,
                title = {
                    Text(
                        text = "Clear Download History?",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "This clears finished and failed download history entries from Download Manager. Your downloaded audio files will NOT be deleted.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.clearDownloadHistory()
                            showClearDownloadHistoryDialog = false
                        },
                        modifier = Modifier.testTag("settings_confirm_clear_history")
                    ) {
                        Text("Clear History", color = colors.accentStrong, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearDownloadHistoryDialog = false }) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                }
            )
        }

        if (showManageDownloadedFilesSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showManageDownloadedFilesSheet = false },
                sheetState = sheetState,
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
                        .testTag("manage_downloaded_files_sheet")
                ) {
                    Text(
                        text = "Manage Downloaded Files",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${downloadedTracks.size} tracks • ${formatByteCount(downloadStorageSummary.totalBytes).ifEmpty { "0 MB" }} in ${downloadStorageSummary.folderLabel}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (downloadedTracks.isEmpty()) {
                        Text(
                            text = "No downloaded audio files stored.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 13.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(vertical = 20.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(downloadedTracks, key = { it.id }) { track ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surfaceTinted)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sizeStr = formatByteCount(track.fileSizeBytes)
                                        Text(
                                            text = listOfNotNull(
                                                track.artist,
                                                track.formatLabel,
                                                sizeStr.takeIf { it.isNotEmpty() }
                                            ).joinToString(" • "),
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.5.sp,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { downloadedTrackPendingDelete = track },
                                        modifier = Modifier.testTag("settings_delete_downloaded_file_${track.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete ${track.title}",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        downloadedTrackPendingDelete?.let { track ->
            AlertDialog(
                onDismissRequest = { downloadedTrackPendingDelete = null },
                containerColor = colors.surface,
                title = {
                    Text(
                        text = "Delete Downloaded File?",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "Permanently delete \"${track.title}\" from your downloads folder?",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteDownloadedTracks(listOf(track.id))
                            downloadedTrackPendingDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { downloadedTrackPendingDelete = null }) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                }
            )
        }

        AnimatedVisibility(
            visible = showInternalDownloadManager,
            enter = pushEnter,
            exit = pushExit
        ) {
            BackHandler { showInternalDownloadManager = false }
            DownloadManagerScreen(
                viewModel = viewModel,
                onBack = { showInternalDownloadManager = false }
            )
        }

        AnimatedVisibility(
            visible = showCacheManagement,
            enter = pushEnter,
            exit = pushExit
        ) {
            CacheManagementScreen(
                viewModel = viewModel,
                onBack = { showCacheManagement = false }
            )
        }

        AnimatedVisibility(
            visible = showBackgroundPlaybackSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            BackgroundPlaybackSettingsScreen(
                viewModel = viewModel,
                onBack = { showBackgroundPlaybackSettings = false }
            )
        }

        AnimatedVisibility(
            visible = showSeekbarStyleScreen,
            enter = pushEnter,
            exit = pushExit
        ) {
            SeekbarStyleScreen(
                viewModel = viewModel,
                onBack = { showSeekbarStyleScreen = false },
                onOpenPlayer = {
                    showSeekbarStyleScreen = false
                    onOpenNowPlaying()
                }
            )
        }

        AnimatedVisibility(
            visible = showDynamicBackdropSettings,
            enter = pushEnter,
            exit = pushExit
        ) {
            ui.backdrop.DynamicBackdropSettingsScreen(
                viewModel = viewModel,
                onBack = { showDynamicBackdropSettings = false }
            )
        }
    }
}

@Composable
private fun ExpandableSettingsSection(
    sectionKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    colors: EditorialColors,
    reduceAnimations: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardShape = RoundedCornerShape(20.dp)
    val animDuration = if (reduceAnimations) 0 else 210
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
        label = "settings_section_arrow_$sectionKey"
    )
    val borderColor = if (expanded) colors.accentStrong.copy(alpha = 0.36f) else colors.cardBorder

    val headerClipShape = if (expanded) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    } else {
        cardShape
    }

    Surface(
        shape = cardShape,
        color = colors.surface,
        border = BorderStroke(0.75.dp, borderColor),
        shadowElevation = if (expanded) 4.dp else 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_section_card_$sectionKey")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .clip(headerClipShape)
                    .clickable(onClick = onToggle)
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .testTag("settings_section_header_$sectionKey")
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(
                            color = if (expanded) colors.accentPill else colors.surfaceTinted,
                            shape = RoundedCornerShape(11.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (expanded) colors.onAccentPill else colors.accentStrong,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 0.5.sp,
                        color = if (expanded) colors.accentStrong else colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = subtitle,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier.size(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                        tint = if (expanded) colors.accentStrong else colors.textSecondary,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = arrowRotation }
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Top
                ) + fadeIn(animationSpec = tween(durationMillis = animDuration)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(animationSpec = tween(durationMillis = if (reduceAnimations) 0 else 150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_section_content_$sectionKey")
                ) {
                    HorizontalDivider(
                        color = colors.cardBorder.copy(alpha = 0.65f),
                        thickness = 0.75.dp,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                        content = content
                    )
                }
            }
        }
    }
}

@Composable
private fun AlwaysExpandedSettingsSection(
    sectionKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    colors: EditorialColors,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardShape = RoundedCornerShape(20.dp)
    Surface(
        shape = cardShape,
        color = colors.surface,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 4.dp,
                shape = cardShape,
                ambientColor = colors.shadowColor,
                spotColor = colors.shadowColor
            )
            .border(0.75.dp, colors.cardBorder, cardShape)
            .testTag("settings_section_${sectionKey}_static")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .testTag("settings_section_header_$sectionKey")
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(
                            color = colors.accentPill,
                            shape = RoundedCornerShape(11.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.onAccentPill,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 0.5.sp,
                        color = colors.accentStrong,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = subtitle,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(
                color = colors.cardBorder.copy(alpha = 0.65f),
                thickness = 0.75.dp,
                modifier = Modifier.padding(horizontal = 14.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_section_content_$sectionKey")
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: EditorialColors,
    switchModifier: Modifier = Modifier
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 12.sp,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccentStrong,
                checkedTrackColor = colors.accentStrong
            ),
            modifier = switchModifier
        )
    }
}

@Composable
private fun SettingsLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    colors: EditorialColors,
    requiresSignIn: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(colors.accentPill, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.onAccentPill, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 12.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (requiresSignIn) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colors.accentPill.copy(alpha = 0.65f),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Sign in required",
                        tint = colors.onAccentPill,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Sign in",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = colors.onAccentPill
                    )
                }
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = "Open $title", tint = colors.textMuted)
    }
}

@Composable
private fun <T> GestureOptionChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    colors: EditorialColors
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (item, label) ->
            val isSelected = item == selected
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) colors.accentStrong else colors.surfaceTinted,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        width = if (isSelected) 1.5.dp else 0.75.dp,
                        color = if (isSelected) colors.accentStrong else colors.cardBorder,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onSelect(item) }
            ) {
                Text(
                    text = label,
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp,
                    color = if (isSelected) colors.onAccentStrong else colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}
