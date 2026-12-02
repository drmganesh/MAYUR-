package ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import data.movies.AmbientMoviesRepository
import data.preferences.AmbientMoviesSettings
import domain.movies.ActiveMovieAmbientResolution
import domain.movies.AmbientMoviesSyncState
import domain.movies.INDIA_MOVIE_TIME_ZONE
import domain.movies.MovieAmbientEventResolver
import domain.movies.MovieAmbientProfile
import domain.movies.MovieAmbientProfileCatalog
import domain.movies.MovieEventLifecycle
import domain.movies.ResolvedIndiaMovieEvent
import domain.movies.TmdbConnectionStatus
import domain.movies.TmdbReleaseType
import kotlinx.coroutines.flow.StateFlow
import ui.components.MovieAmbientOverlay
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val IST_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a 'IST'", Locale.ENGLISH)

private val IST_DATE_DISPLAY_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)

@Composable
fun AmbientMoviesSettingsScreen(
    viewModel: SonoraViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalEditorialColors.current
    val settings by viewModel.ambientMoviesSettings.collectAsStateWithLifecycle()
    val resolution by viewModel.activeMovieAmbientResolution.collectAsStateWithLifecycle()
    val syncState by viewModel.ambientMoviesSyncState.collectAsStateWithLifecycle()
    val credentialSnapshot by viewModel.ambientMoviesCredentialSnapshot.collectAsStateWithLifecycle()
    val statusNotice by viewModel.ambientMoviesStatusNotice.collectAsStateWithLifecycle()
    val isNetworkOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val reduceAnimations by viewModel.reduceAnimations.collectAsStateWithLifecycle()
    val playbackInfo by viewModel.playbackStatusSummary.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.recalculateAmbientMoviesForCurrentIstDate()
    }

    AmbientMoviesSettingsContent(
        settings = settings,
        resolution = resolution,
        syncState = syncState,
        credentialSnapshot = credentialSnapshot,
        statusNotice = statusNotice,
        isNetworkOnline = isNetworkOnline,
        reduceAnimations = reduceAnimations,
        isMusicPlaying = playbackInfo.isPlaying,
        visualizerFrequenciesFlow = viewModel.visualizerFrequencies,
        colors = colors,
        onToggleEnabled = { viewModel.setAmbientMoviesEnabled(it) },
        onToggleSoundReactive = { viewModel.setAmbientMoviesSoundReactive(it) },
        onSaveApiKey = { viewModel.saveTmdbApiCredential(it) },
        onTestApiKey = { viewModel.testTmdbApiCredential(it) },
        onClearApiKey = { viewModel.clearTmdbApiCredential() },
        onSyncNow = { viewModel.syncAmbientMoviesNow() },
        onClearCache = { viewModel.clearCachedAmbientMovies() },
        onSelectActiveMovie = { viewModel.selectActiveAmbientMovieForToday(it) },
        onSaveManualDateOverride = { movieId, isoDate, note ->
            viewModel.saveManualMovieDateOverride(movieId, isoDate, note)
        },
        onRemoveManualDateOverride = { movieId ->
            viewModel.removeManualMovieDateOverride(movieId)
        },
        onBack = onBack,
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmbientMoviesSettingsContent(
    settings: AmbientMoviesSettings,
    resolution: ActiveMovieAmbientResolution,
    syncState: AmbientMoviesSyncState,
    credentialSnapshot: AmbientMoviesRepository.CredentialUiSnapshot,
    statusNotice: String?,
    isNetworkOnline: Boolean,
    reduceAnimations: Boolean,
    isMusicPlaying: Boolean,
    visualizerFrequenciesFlow: StateFlow<FloatArray>? = null,
    colors: EditorialColors,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleSoundReactive: (Boolean) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: (String?) -> Unit,
    onClearApiKey: () -> Unit,
    onSyncNow: () -> Unit,
    onClearCache: () -> Unit,
    onSelectActiveMovie: (Int?) -> Unit,
    onSaveManualDateOverride: (Int, String, String) -> Unit,
    onRemoveManualDateOverride: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var apiKeyInput by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showClearKeyConfirm by remember { mutableStateOf(false) }
    var previewProfile by remember { mutableStateOf<MovieAmbientProfile?>(null) }
    var editingDateMovie by remember { mutableStateOf<ResolvedIndiaMovieEvent?>(null) }
    var showCatalogueExpanded by remember { mutableStateOf(false) }

    val isSyncing = syncState is AmbientMoviesSyncState.Syncing
    val isTesting = settings.connectionStatus == TmdbConnectionStatus.TESTING
    val lastUpdatedLabel = remember(settings.lastSuccessfulSyncEpochMs) {
        if (settings.lastSuccessfulSyncEpochMs <= 0L) {
            "Never synced"
        } else {
            Instant.ofEpochMilli(settings.lastSuccessfulSyncEpochMs)
                .atZone(INDIA_MOVIE_TIME_ZONE)
                .format(IST_TIMESTAMP_FORMATTER)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("ambient_movies_settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                        .testTag("ambient_movies_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Settings",
                            tint = colors.textPrimary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ambient Movies",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "India theatrical release effects • Region IN (IST)",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("ambient_movies_lazy_column"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 72.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Master Enable & Sound-Reactive Controls
                item(key = "master_toggle_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.accentPill,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Movie,
                                            contentDescription = null,
                                            tint = colors.onAccentPill,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Enable Ambient Movies",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = if (credentialSnapshot.hasCredential || resolution.allResolvedMovies.isNotEmpty()) {
                                            "Activates movie-specific Home ambient effects only on Indian theatrical release day (Asia/Kolkata)"
                                        } else {
                                            "Add your TMDB API key below to activate India theatrical release effects"
                                        },
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = colors.textSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = settings.enabled,
                                    onCheckedChange = onToggleEnabled,
                                    enabled = credentialSnapshot.hasCredential || resolution.allResolvedMovies.isNotEmpty() || settings.enabled,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.onAccentStrong,
                                        checkedTrackColor = colors.accentStrong
                                    ),
                                    modifier = Modifier.testTag("ambient_movies_enable_toggle")
                                )
                            }

                            HorizontalDivider(color = colors.cardBorder)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = colors.accentStrong,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Subtle Sound-Reactive Lighting",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Gently pulses movie lighting with active music playback without affecting audio",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.5.sp,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = settings.soundReactiveEnabled,
                                    onCheckedChange = onToggleSoundReactive,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.onAccentStrong,
                                        checkedTrackColor = colors.accentStrong
                                    ),
                                    modifier = Modifier.testTag("ambient_movies_sound_reactive_toggle")
                                )
                            }
                        }
                    }
                }

                // 2. TMDB API Key & Security Card
                item(key = "tmdb_api_key_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Key,
                                        contentDescription = null,
                                        tint = colors.accentStrong,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "TMDB API Key",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = colors.textPrimary
                                    )
                                }
                                ConnectionStatusBadge(
                                    status = settings.connectionStatus,
                                    colors = colors
                                )
                            }

                            if (credentialSnapshot.hasCredential) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surfaceTinted,
                                    border = BorderStroke(0.75.dp, colors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Stored Credential (${credentialSnapshot.kind.displayLabel})",
                                                fontFamily = PlusJakartaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.5.sp,
                                                color = colors.textSecondary
                                            )
                                            Text(
                                                text = credentialSnapshot.maskedPreview,
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = colors.textPrimary,
                                                modifier = Modifier.testTag("ambient_movies_masked_credential")
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.Security,
                                            contentDescription = "Encrypted with Android Keystore",
                                            tint = colors.accentStrong,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = { apiKeyInput = it },
                                label = {
                                    Text(
                                        text = if (credentialSnapshot.hasCredential) {
                                            "Enter new TMDB v3 API Key or v4 Token to replace"
                                        } else {
                                            "TMDB v3 API Key or v4 Read Access Token"
                                        },
                                        fontSize = 12.sp
                                    )
                                },
                                singleLine = true,
                                visualTransformation = if (showApiKey) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showApiKey = !showApiKey },
                                        modifier = Modifier.testTag("ambient_movies_toggle_key_visibility")
                                    ) {
                                        Icon(
                                            imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                            tint = colors.textSecondary
                                        )
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accentStrong,
                                    unfocusedBorderColor = colors.cardBorder,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    cursorColor = colors.accentStrong
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ambient_movies_api_key_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val trimmed = apiKeyInput.trim()
                                        if (trimmed.isNotEmpty()) {
                                            onSaveApiKey(trimmed)
                                            apiKeyInput = ""
                                            showApiKey = false
                                        }
                                    },
                                    enabled = apiKeyInput.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentStrong,
                                        contentColor = colors.onAccentStrong
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ambient_movies_save_key_button")
                                ) {
                                    Text(
                                        text = "Save Key",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        onTestApiKey(apiKeyInput.trim().takeIf { it.isNotEmpty() })
                                    },
                                    enabled = !isTesting && (apiKeyInput.isNotBlank() || credentialSnapshot.hasCredential),
                                    border = BorderStroke(1.dp, colors.accentStrong),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ambient_movies_test_key_button")
                                ) {
                                    if (isTesting) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = colors.accentStrong,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = "Test Key",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = colors.accentStrong
                                    )
                                }

                                OutlinedButton(
                                    onClick = { showClearKeyConfirm = true },
                                    enabled = credentialSnapshot.hasCredential,
                                    border = BorderStroke(1.dp, colors.cardBorder),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("ambient_movies_clear_key_button")
                                ) {
                                    Text(
                                        text = "Clear",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            if (!statusNotice.isNullOrBlank()) {
                                Text(
                                    text = statusNotice,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = colors.accentStrong,
                                    modifier = Modifier.testTag("ambient_movies_status_notice")
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Last successful sync: $lastUpdatedLabel",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.5.sp,
                                    color = colors.textSecondary,
                                    modifier = Modifier.testTag("ambient_movies_last_sync_text")
                                )
                                if (!settings.lastSyncError.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = Color(0xFFEF5350),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Last sync error: ${settings.lastSyncError}",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.5.sp,
                                            color = Color(0xFFEF5350),
                                            modifier = Modifier.testTag("ambient_movies_last_error_text")
                                        )
                                    }
                                }
                            }

                            // Honest client-side security disclosure (Requirement 4)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceTinted.copy(alpha = 0.7f),
                                border = BorderStroke(0.75.dp, colors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Your TMDB credential is encrypted locally via Android Keystore and never logged or sent to crash reports. Note: any API key stored and used directly inside a client app cannot be completely protected against reverse engineering or extraction on a compromised device.",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 15.5.sp,
                                    color = colors.textMuted,
                                    modifier = Modifier
                                        .padding(11.dp)
                                        .testTag("ambient_movies_security_disclosure")
                                )
                            }
                        }
                    }
                }

                // 3. Active Movie Event, Next Release & Sync Controls
                item(key = "movie_event_status_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "India Release Schedule (IST)",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = resolution.referenceDateIst.format(IST_DATE_DISPLAY_FORMATTER),
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp,
                                    color = colors.accentStrong
                                )
                            }

                            if (!isNetworkOnline) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surfaceTinted,
                                    border = BorderStroke(0.75.dp, colors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudOff,
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Offline mode — using ${resolution.allResolvedMovies.size} cached India movie records.",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.5.sp,
                                            color = colors.textSecondary,
                                            modifier = Modifier.testTag("ambient_movies_offline_banner")
                                        )
                                    }
                                }
                            }

                            // Active Movie Event Summary
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surfaceTinted,
                                border = BorderStroke(
                                    width = if (resolution.isEffectActive) 1.dp else 0.75.dp,
                                    color = if (resolution.isEffectActive) colors.accentStrong else colors.cardBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ambient_movies_active_event_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "ACTIVE MOVIE EVENT",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp,
                                        letterSpacing = 1.sp,
                                        color = colors.accentStrong
                                    )
                                    val active = resolution.activeEvent
                                    if (active != null && resolution.isEffectActive) {
                                        Text(
                                            text = active.movie.title,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "${active.profile?.profileDisplayName} • Active until midnight IST",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                        if (resolution.activeMappedReleasesToday.size > 1) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Multiple India releases today — choose active Home effect:",
                                                fontFamily = PlusJakartaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.5.sp,
                                                color = colors.textSecondary
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                resolution.activeMappedReleasesToday.forEach { candidate ->
                                                    val selected = candidate.movie.tmdbMovieId == active.movie.tmdbMovieId
                                                    Surface(
                                                        onClick = { onSelectActiveMovie(candidate.movie.tmdbMovieId) },
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = if (selected) colors.accentStrong else colors.surface,
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (selected) colors.accentStrong else colors.cardBorder
                                                        ),
                                                        modifier = Modifier.testTag(
                                                            "ambient_movies_select_today_${candidate.movie.tmdbMovieId}"
                                                        )
                                                    ) {
                                                        Text(
                                                            text = candidate.movie.title,
                                                            fontFamily = PlusJakartaFontFamily,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            fontSize = 12.sp,
                                                            color = if (selected) colors.onAccentStrong else colors.textPrimary,
                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = if (!settings.enabled) {
                                                "Ambient Movies is off"
                                            } else {
                                                "No mapped India theatrical release today"
                                            },
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "Home UI remains untouched until a mapped movie's exact India theatrical release date.",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.5.sp,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }

                            // Next Scheduled Movie Release
                            val nextScheduled = resolution.nextScheduledMappedRelease
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ambient_movies_next_release_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = null,
                                    tint = colors.accentStrong,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Next Scheduled Mapped Release",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        color = colors.textSecondary
                                    )
                                    Text(
                                        text = if (nextScheduled != null && nextScheduled.effectiveReleaseDate != null) {
                                            val dateLabel = nextScheduled.effectiveReleaseDate.format(IST_DATE_DISPLAY_FORMATTER)
                                            val days = nextScheduled.daysUntilRelease ?: 0L
                                            "${nextScheduled.movie.title} • $dateLabel (in $days d)"
                                        } else {
                                            "No upcoming mapped release synced yet"
                                        },
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = colors.textPrimary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onSyncNow,
                                    enabled = !isSyncing && credentialSnapshot.hasCredential,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentStrong,
                                        contentColor = colors.onAccentStrong
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ambient_movies_sync_now_button")
                                ) {
                                    if (isSyncing) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = colors.onAccentStrong,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isSyncing) "Syncing…" else "Sync Movies Now",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                }

                                OutlinedButton(
                                    onClick = { showClearCacheConfirm = true },
                                    enabled = resolution.allResolvedMovies.isNotEmpty() || settings.lastSuccessfulSyncEpochMs > 0L,
                                    border = BorderStroke(1.dp, colors.cardBorder),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("ambient_movies_clear_cache_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Clear Cache",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Upcoming & Synced India Theatrical Releases
                item(key = "upcoming_releases_header") {
                    Text(
                        text = "UPCOMING & SYNCED INDIA THEATRICAL RELEASES (${resolution.allResolvedMovies.size})",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        letterSpacing = 1.sp,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                if (resolution.allResolvedMovies.isEmpty()) {
                    item(key = "empty_releases_placeholder") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colors.surface,
                            border = BorderStroke(0.75.dp, colors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "No India theatrical releases cached yet",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Save your TMDB API key and tap Sync Movies Now to fetch verified region IN theatrical releases.",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = resolution.allResolvedMovies,
                        key = { "synced_movie_${it.movie.tmdbMovieId}" }
                    ) { event ->
                        SyncedIndiaMovieRow(
                            event = event,
                            colors = colors,
                            onEditDate = { editingDateMovie = event },
                            onPreview = { event.profile?.let { previewProfile = it } }
                        )
                    }
                }

                // 5. Configured Movie-Specific Effect Catalogue (Temporary Settings Preview)
                item(key = "catalogue_toggle_card") {
                    val builtInProfiles = remember { MovieAmbientProfileCatalog.builtInProfiles }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showCatalogueExpanded = !showCatalogueExpanded }
                                    .testTag("ambient_movies_catalogue_toggle"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = colors.accentStrong,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Movie-Specific Effect Catalogue (${builtInProfiles.size})",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.5.sp,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Preview bespoke movie ambient designs temporarily without activating on Home",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.5.sp,
                                        color = colors.textSecondary
                                    )
                                }
                                Text(
                                    text = if (showCatalogueExpanded) "Hide" else "Browse",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = colors.accentStrong
                                )
                            }

                            if (showCatalogueExpanded) {
                                HorizontalDivider(color = colors.cardBorder)
                                builtInProfiles.forEach { profile ->
                                    MovieProfileCatalogueRow(
                                        profile = profile,
                                        colors = colors,
                                        onPreview = { previewProfile = profile }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Temporary Preview Dialog / Overlay (Strictly isolated to Settings; never alters Home or schedule)
        val activePreview = previewProfile
        if (activePreview != null) {
            MovieAmbientPreviewDialog(
                profile = activePreview,
                reduceAnimations = reduceAnimations,
                soundReactiveEnabled = settings.soundReactiveEnabled,
                isMusicPlaying = isMusicPlaying,
                visualizerFrequenciesFlow = visualizerFrequenciesFlow,
                colors = colors,
                onDismiss = { previewProfile = null }
            )
        }

        // Manual India Release-Date Correction Dialog
        val dateTarget = editingDateMovie
        if (dateTarget != null) {
            ManualReleaseDateDialog(
                event = dateTarget,
                colors = colors,
                onSave = { isoDate, note ->
                    onSaveManualDateOverride(dateTarget.movie.tmdbMovieId, isoDate, note)
                    editingDateMovie = null
                },
                onResetToTmdb = {
                    onRemoveManualDateOverride(dateTarget.movie.tmdbMovieId)
                    editingDateMovie = null
                },
                onDismiss = { editingDateMovie = null }
            )
        }

        if (showClearKeyConfirm) {
            AlertDialog(
                onDismissRequest = { showClearKeyConfirm = false },
                containerColor = colors.surface,
                title = {
                    Text(
                        text = "Clear TMDB API Key?",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "This removes your encrypted TMDB credential from Android Keystore and disables Ambient Movies on the Home screen.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showClearKeyConfirm = false
                            onClearApiKey()
                        },
                        modifier = Modifier.testTag("ambient_movies_confirm_clear_key")
                    ) {
                        Text("Clear Key", color = Color(0xFFEF5350), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearKeyConfirm = false }) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                }
            )
        }

        if (showClearCacheConfirm) {
            AlertDialog(
                onDismissRequest = { showClearCacheConfirm = false },
                containerColor = colors.surface,
                title = {
                    Text(
                        text = "Clear Cached Movie Data?",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "Clears locally cached India movie release records. Your TMDB API key and manual release-date overrides are kept.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showClearCacheConfirm = false
                            onClearCache()
                        },
                        modifier = Modifier.testTag("ambient_movies_confirm_clear_cache")
                    ) {
                        Text("Clear Cache", color = colors.accentStrong, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearCacheConfirm = false }) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun ConnectionStatusBadge(
    status: TmdbConnectionStatus,
    colors: EditorialColors
) {
    val badgeColor = when (status) {
        TmdbConnectionStatus.CONNECTED -> Color(0xFF22C55E)
        TmdbConnectionStatus.INVALID_KEY -> Color(0xFFEF5350)
        TmdbConnectionStatus.NETWORK_ERROR -> Color(0xFFF59E0B)
        TmdbConnectionStatus.TESTING -> colors.accentStrong
        TmdbConnectionStatus.SAVED_UNVERIFIED -> Color(0xFF38BDF8)
        TmdbConnectionStatus.NOT_CONFIGURED -> colors.textMuted
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = badgeColor.copy(alpha = 0.16f),
        border = BorderStroke(0.75.dp, badgeColor.copy(alpha = 0.45f)),
        modifier = Modifier.testTag("ambient_movies_connection_status")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (status == TmdbConnectionStatus.CONNECTED) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = status.displayLabel,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                color = badgeColor
            )
        }
    }
}

@Composable
private fun SyncedIndiaMovieRow(
    event: ResolvedIndiaMovieEvent,
    colors: EditorialColors,
    onEditDate: () -> Unit,
    onPreview: () -> Unit
) {
    val lifecycleColor = when (event.lifecycle) {
        MovieEventLifecycle.RELEASE_DAY_ACTIVE -> Color(0xFF22C55E)
        MovieEventLifecycle.UPCOMING -> colors.accentStrong
        MovieEventLifecycle.EXPIRED -> colors.textMuted
        null -> Color(0xFFF59E0B)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(0.75.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ambient_movies_row_${event.movie.tmdbMovieId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = event.movie.title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val dateText = event.effectiveReleaseDate?.format(IST_DATE_DISPLAY_FORMATTER)
                        ?: "No verified India theatrical date"
                    val typeLabel = if (event.isManualDateOverride) {
                        "Manual IST Override"
                    } else if (event.movie.isVerifiedIndiaTheatrical) {
                        "IN ${TmdbReleaseType.labelFor(event.movie.releaseType)}"
                    } else {
                        "Unverified"
                    }
                    Text(
                        text = "$dateText • $typeLabel • TMDB #${event.movie.tmdbMovieId}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = lifecycleColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = event.lifecycle?.displayLabel ?: "Unverified",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        color = lifecycleColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (event.profile != null) {
                        "Effect: ${event.profile.profileDisplayName}"
                    } else {
                        "No specific effect profile (skipped on Home)"
                    },
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = if (event.profile != null) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 11.5.sp,
                    color = if (event.profile != null) colors.accentStrong else colors.textMuted,
                    modifier = Modifier.weight(1f)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        onClick = onEditDate,
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceTinted,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier.testTag("ambient_movies_edit_date_${event.movie.tmdbMovieId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EditCalendar,
                                contentDescription = "Correct India release date",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Date",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }
                    }

                    if (event.profile != null) {
                        Surface(
                            onClick = onPreview,
                            shape = RoundedCornerShape(10.dp),
                            color = colors.accentPill,
                            modifier = Modifier.testTag("ambient_movies_preview_${event.movie.tmdbMovieId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Preview movie ambient effect",
                                    tint = colors.onAccentPill,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Preview",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = colors.onAccentPill
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieProfileCatalogueRow(
    profile: MovieAmbientProfile,
    colors: EditorialColors,
    onPreview: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(profile.ambientPalette.primaryArgb).copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(profile.ambientPalette.primaryArgb))
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile.movieTitle,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${profile.profileDisplayName} • TMDB #${profile.tmdbMovieId}",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OutlinedButton(
            onClick = onPreview,
            border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.6f)),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("ambient_movies_catalogue_preview_${profile.tmdbMovieId}")
        ) {
            Text(
                text = "Preview",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = colors.accentStrong
            )
        }
    }
}

@Composable
private fun MovieAmbientPreviewDialog(
    profile: MovieAmbientProfile,
    reduceAnimations: Boolean,
    soundReactiveEnabled: Boolean,
    isMusicPlaying: Boolean,
    visualizerFrequenciesFlow: StateFlow<FloatArray>?,
    colors: EditorialColors,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Column {
                Text(
                    text = "Temporary Preview",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = colors.accentStrong
                )
                Text(
                    text = profile.movieTitle,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp,
                    color = colors.textPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(profile.ambientPalette.scrimTintArgb),
                    border = BorderStroke(1.dp, Color(profile.ambientPalette.primaryArgb).copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        MovieAmbientOverlay(
                            profile = profile,
                            isActive = true,
                            screenVisible = true,
                            reduceAnimations = reduceAnimations,
                            soundReactiveEnabled = soundReactiveEnabled,
                            isMusicPlaying = isMusicPlaying,
                            visualizerFrequenciesFlow = visualizerFrequenciesFlow,
                            isPreviewMode = true,
                            testTagName = "ambient_movies_settings_preview_canvas"
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp)
                        ) {
                            Text(
                                text = profile.profileDisplayName,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White
                            )
                            Text(
                                text = profile.tagline,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
                Text(
                    text = "Preview mode is temporary and stays inside Settings. It does not activate this effect on the Home screen or modify its Indian theatrical release schedule.",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.testTag("ambient_movies_preview_disclaimer")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("ambient_movies_preview_close_button")
            ) {
                Text("Close Preview", color = colors.accentStrong, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun ManualReleaseDateDialog(
    event: ResolvedIndiaMovieEvent,
    colors: EditorialColors,
    onSave: (String, String) -> Unit,
    onResetToTmdb: () -> Unit,
    onDismiss: () -> Unit
) {
    var dateInput by remember(event.movie.tmdbMovieId) {
        mutableStateOf(event.effectiveReleaseDate?.toString() ?: "")
    }
    var noteInput by remember(event.movie.tmdbMovieId) {
        mutableStateOf(event.manualOverrideNote.orEmpty())
    }
    val parsedValid = remember(dateInput) {
        MovieAmbientEventResolver.parseIsoLocalDate(dateInput) != null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = "India Release Date Override",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Correct ${event.movie.title}'s Indian theatrical release date (Asia/Kolkata) if TMDB data is delayed or inaccurate.",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
                OutlinedTextField(
                    value = dateInput,
                    onValueChange = { dateInput = it },
                    label = { Text("India Theatrical Date (YYYY-MM-DD)", fontSize = 12.sp) },
                    singleLine = true,
                    isError = dateInput.isNotBlank() && !parsedValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ambient_movies_override_date_input")
                )
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("Optional Note (e.g., Official India postponement)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (parsedValid) onSave(dateInput.trim(), noteInput.trim()) },
                enabled = parsedValid,
                modifier = Modifier.testTag("ambient_movies_override_save_button")
            ) {
                Text("Save Date", color = colors.accentStrong, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                if (event.isManualDateOverride) {
                    TextButton(
                        onClick = onResetToTmdb,
                        modifier = Modifier.testTag("ambient_movies_override_reset_button")
                    ) {
                        Text("Use TMDB Date", color = colors.textSecondary)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        }
    )
}
