package ui.audiostudio

import android.media.audiofx.PresetReverb
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AroundSpatialConfig
import com.example.model.Cinematic8DConfig
import com.example.model.HallSpatialConfig
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.OrbitSpatialConfig
import com.example.model.Spatial360Config
import com.example.model.SpatialAudioConfig
import com.example.model.SpatialEngineMode
import com.example.model.SpatialTelemetry
import com.example.model.WideSpatialConfig
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.color.StudioDynamicColorPalette
import ui.motion.rememberMotionAwareHaptic
import ui.theme.LocalStudioDynamicColors
import ui.theme.ProvideStudioDynamicColors
import kotlin.math.roundToInt

private data class ReverbPresetItem(
    val preset: Short,
    val label: String
)

private val ReverbPresets = listOf(
    ReverbPresetItem(PresetReverb.PRESET_NONE, "Dry / None"),
    ReverbPresetItem(PresetReverb.PRESET_SMALLROOM, "Small Room"),
    ReverbPresetItem(PresetReverb.PRESET_MEDIUMROOM, "Studio Room"),
    ReverbPresetItem(PresetReverb.PRESET_LARGEROOM, "Concert Room"),
    ReverbPresetItem(PresetReverb.PRESET_MEDIUMHALL, "Medium Hall"),
    ReverbPresetItem(PresetReverb.PRESET_LARGEHALL, "Arena Hall"),
    ReverbPresetItem(PresetReverb.PRESET_PLATE, "Plate")
)

/**
 * MAYUR Audio Studio:
 * Pure AMOLED headphone-first spatial console hosting four distinct binaural listening modes
 * (Orbit, Around, Wide, Hall) wired directly into the single Media3 + SonoraDspProcessor pipeline,
 * styled dynamically with album-art accent colors via [ProvideStudioDynamicColors].
 */
@Composable
fun AudioEffectsStudioScreen(
    viewModel: SonoraViewModel,
    onOpenEqualizer: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val performHaptic = rememberMotionAwareHaptic()
    val globalBypass by viewModel.globalEffectsBypass.collectAsStateWithLifecycle()
    val headphoneSpatialConfig by viewModel.headphoneSpatialConfig.collectAsStateWithLifecycle()
    val isHeadphoneConnected by viewModel.isHeadphoneConnected.collectAsStateWithLifecycle()
    val spatialConfig by viewModel.spatialConfig.collectAsStateWithLifecycle()
    val bassBoost by viewModel.bassBoost.collectAsStateWithLifecycle()
    val reverbPreset by viewModel.reverbPreset.collectAsStateWithLifecycle()
    val connectedDevice by viewModel.connectedAudioDeviceName.collectAsStateWithLifecycle()
    val isTws by viewModel.isTwsConnected.collectAsStateWithLifecycle()
    val dspDiagnostic by viewModel.dspDiagnosticMessage.collectAsStateWithLifecycle()
    val studioColorState by viewModel.studioDynamicColorState.collectAsStateWithLifecycle()

    ProvideStudioDynamicColors(palette = studioColorState.palette) {
        HeadphoneSpatialStudioScaffold(
            globalBypass = globalBypass,
            studioConfig = headphoneSpatialConfig,
            spatialTelemetry = SpatialTelemetry(),
            spatialTelemetryFlow = viewModel.spatialTelemetry,
            legacySpatialConfig = spatialConfig,
            bassBoost = bassBoost,
            reverbPreset = reverbPreset,
            connectedDevice = connectedDevice,
            isHeadphoneConnected = isHeadphoneConnected,
            isTws = isTws,
            dspDiagnostic = dspDiagnostic,
            onToggleGlobalBypass = {
                performHaptic(HapticFeedbackType.LongPress)
                viewModel.setGlobalEffectsBypass(it)
            },
            onSetModeEnabled = { mode, enabled ->
                performHaptic(HapticFeedbackType.TextHandleMove)
                viewModel.setSpatialModeEnabled(mode, enabled)
            },
            onUpdateOrbit = { viewModel.updateOrbitConfig(it) },
            onToggleOrbitPause = {
                performHaptic(HapticFeedbackType.TextHandleMove)
                viewModel.toggleOrbitPause()
            },
            onResetOrbit = {
                performHaptic(HapticFeedbackType.LongPress)
                viewModel.resetOrbitConfig()
            },
            onUpdateAround = { viewModel.updateAroundConfig(it) },
            onResetAround = {
                performHaptic(HapticFeedbackType.LongPress)
                viewModel.resetAroundConfig()
            },
            onUpdateWide = { viewModel.updateWideConfig(it) },
            onResetWide = {
                performHaptic(HapticFeedbackType.LongPress)
                viewModel.resetWideConfig()
            },
            onUpdateHall = { viewModel.updateHallConfig(it) },
            onResetHall = {
                performHaptic(HapticFeedbackType.LongPress)
                viewModel.resetHallConfig()
            },
            onSetAllowSpeakerPreview = {
                performHaptic(HapticFeedbackType.TextHandleMove)
                viewModel.setAllowSpeakerSpatialPreview(it)
            },
            onUpdateLegacyBalance = { viewModel.updateSpatialConfig(it) },
            onResetDualEarbudBalance = {
                performHaptic(HapticFeedbackType.LongPress)
                viewModel.forceBalanceDualEarbuds()
            },
            onSetBassBoost = { viewModel.setBassBoost(it) },
            onSetReverbPreset = {
                performHaptic(HapticFeedbackType.TextHandleMove)
                viewModel.setReverb(it)
            },
            onOpenEqualizer = onOpenEqualizer,
            onBack = onBack,
            modifier = modifier
        )
    }
}

/**
 * Primary stateless 4-Mode Headphone Spatial Studio Scaffold (directly testable in Robolectric UI tests).
 */
@Composable
fun HeadphoneSpatialStudioScaffold(
    globalBypass: Boolean,
    studioConfig: HeadphoneSpatialStudioConfig,
    spatialTelemetry: SpatialTelemetry,
    legacySpatialConfig: SpatialAudioConfig,
    bassBoost: Int,
    reverbPreset: Short,
    connectedDevice: String,
    isHeadphoneConnected: Boolean,
    isTws: Boolean,
    dspDiagnostic: String?,
    onToggleGlobalBypass: (Boolean) -> Unit,
    onSetModeEnabled: (SpatialEngineMode, Boolean) -> Unit,
    onUpdateOrbit: (OrbitSpatialConfig) -> Unit,
    onToggleOrbitPause: () -> Unit,
    onResetOrbit: () -> Unit,
    onUpdateAround: (AroundSpatialConfig) -> Unit,
    onResetAround: () -> Unit,
    onUpdateWide: (WideSpatialConfig) -> Unit,
    onResetWide: () -> Unit,
    onUpdateHall: (HallSpatialConfig) -> Unit,
    onResetHall: () -> Unit,
    onSetAllowSpeakerPreview: (Boolean) -> Unit,
    onUpdateLegacyBalance: (SpatialAudioConfig) -> Unit,
    onResetDualEarbudBalance: () -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onSetReverbPreset: (Short) -> Unit,
    onOpenEqualizer: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    dynamicColors: StudioDynamicColorPalette? = null,
    spatialTelemetryFlow: StateFlow<SpatialTelemetry>? = null
) {
    val content: @Composable () -> Unit = {
        HeadphoneSpatialStudioContent(
            globalBypass = globalBypass,
            studioConfig = studioConfig,
            spatialTelemetry = spatialTelemetry,
            spatialTelemetryFlow = spatialTelemetryFlow,
            legacySpatialConfig = legacySpatialConfig,
            bassBoost = bassBoost,
            reverbPreset = reverbPreset,
            connectedDevice = connectedDevice,
            isHeadphoneConnected = isHeadphoneConnected,
            isTws = isTws,
            dspDiagnostic = dspDiagnostic,
            onToggleGlobalBypass = onToggleGlobalBypass,
            onSetModeEnabled = onSetModeEnabled,
            onUpdateOrbit = onUpdateOrbit,
            onToggleOrbitPause = onToggleOrbitPause,
            onResetOrbit = onResetOrbit,
            onUpdateAround = onUpdateAround,
            onResetAround = onResetAround,
            onUpdateWide = onUpdateWide,
            onResetWide = onResetWide,
            onUpdateHall = onUpdateHall,
            onResetHall = onResetHall,
            onSetAllowSpeakerPreview = onSetAllowSpeakerPreview,
            onUpdateLegacyBalance = onUpdateLegacyBalance,
            onResetDualEarbudBalance = onResetDualEarbudBalance,
            onSetBassBoost = onSetBassBoost,
            onSetReverbPreset = onSetReverbPreset,
            onOpenEqualizer = onOpenEqualizer,
            onBack = onBack,
            modifier = modifier
        )
    }

    if (dynamicColors != null) {
        ProvideStudioDynamicColors(palette = dynamicColors, content = content)
    } else {
        content()
    }
}

/**
 * Backward-compatible wrapper preserving the prior 2-mode scaffold signature used by
 * existing dynamic-color UI tests (`StudioDynamicColorSystemTest`).
 */
@Composable
fun SpatialAudioConsoleScaffold(
    globalBypass: Boolean,
    cinematic8dConfig: Cinematic8DConfig,
    spatial360Config: Spatial360Config,
    spatialTelemetry: SpatialTelemetry,
    legacySpatialConfig: SpatialAudioConfig,
    bassBoost: Int,
    reverbPreset: Short,
    connectedDevice: String,
    isTws: Boolean,
    dspDiagnostic: String?,
    onToggleGlobalBypass: (Boolean) -> Unit,
    onUpdateCinematic8d: (Cinematic8DConfig) -> Unit,
    onToggleCinematic8dPause: () -> Unit,
    onResetCinematic8d: () -> Unit,
    onUpdateSpatial360: (Spatial360Config) -> Unit,
    onResetSpatial360: () -> Unit,
    onUpdateLegacyBalance: (SpatialAudioConfig) -> Unit,
    onResetDualEarbudBalance: () -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onSetReverbPreset: (Short) -> Unit,
    onOpenEqualizer: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    dynamicColors: StudioDynamicColorPalette? = null
) {
    val activeMode = when {
        cinematic8dConfig.enabled -> SpatialEngineMode.ORBIT
        spatial360Config.enabled -> SpatialEngineMode.AROUND
        else -> SpatialEngineMode.OFF
    }
    val mappedConfig = HeadphoneSpatialStudioConfig(
        activeMode = activeMode,
        orbit = cinematic8dConfig.toOrbitConfig(),
        around = spatial360Config.toAroundConfig(),
        allowSpeakerPreview = true
    )

    HeadphoneSpatialStudioScaffold(
        globalBypass = globalBypass,
        studioConfig = mappedConfig,
        spatialTelemetry = spatialTelemetry,
        legacySpatialConfig = legacySpatialConfig,
        bassBoost = bassBoost,
        reverbPreset = reverbPreset,
        connectedDevice = connectedDevice,
        isHeadphoneConnected = isTws || connectedDevice.contains("Headphone", ignoreCase = true),
        isTws = isTws,
        dspDiagnostic = dspDiagnostic,
        onToggleGlobalBypass = onToggleGlobalBypass,
        onSetModeEnabled = { mode, enabled ->
            when (mode) {
                SpatialEngineMode.ORBIT -> onUpdateCinematic8d(cinematic8dConfig.copy(enabled = enabled))
                SpatialEngineMode.AROUND -> onUpdateSpatial360(spatial360Config.copy(enabled = enabled))
                else -> {}
            }
        },
        onUpdateOrbit = { orb -> onUpdateCinematic8d(Cinematic8DConfig.fromOrbit(activeMode == SpatialEngineMode.ORBIT, orb)) },
        onToggleOrbitPause = onToggleCinematic8dPause,
        onResetOrbit = onResetCinematic8d,
        onUpdateAround = { ar -> onUpdateSpatial360(Spatial360Config.fromAround(activeMode == SpatialEngineMode.AROUND, ar)) },
        onResetAround = onResetSpatial360,
        onUpdateWide = {},
        onResetWide = {},
        onUpdateHall = {},
        onResetHall = {},
        onSetAllowSpeakerPreview = {},
        onUpdateLegacyBalance = onUpdateLegacyBalance,
        onResetDualEarbudBalance = onResetDualEarbudBalance,
        onSetBassBoost = onSetBassBoost,
        onSetReverbPreset = onSetReverbPreset,
        onOpenEqualizer = onOpenEqualizer,
        onBack = onBack,
        modifier = modifier,
        dynamicColors = dynamicColors
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeadphoneSpatialStudioContent(
    globalBypass: Boolean,
    studioConfig: HeadphoneSpatialStudioConfig,
    spatialTelemetry: SpatialTelemetry,
    legacySpatialConfig: SpatialAudioConfig,
    bassBoost: Int,
    reverbPreset: Short,
    connectedDevice: String,
    isHeadphoneConnected: Boolean,
    isTws: Boolean,
    dspDiagnostic: String?,
    onToggleGlobalBypass: (Boolean) -> Unit,
    onSetModeEnabled: (SpatialEngineMode, Boolean) -> Unit,
    onUpdateOrbit: (OrbitSpatialConfig) -> Unit,
    onToggleOrbitPause: () -> Unit,
    onResetOrbit: () -> Unit,
    onUpdateAround: (AroundSpatialConfig) -> Unit,
    onResetAround: () -> Unit,
    onUpdateWide: (WideSpatialConfig) -> Unit,
    onResetWide: () -> Unit,
    onUpdateHall: (HallSpatialConfig) -> Unit,
    onResetHall: () -> Unit,
    onSetAllowSpeakerPreview: (Boolean) -> Unit,
    onUpdateLegacyBalance: (SpatialAudioConfig) -> Unit,
    onResetDualEarbudBalance: () -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onSetReverbPreset: (Short) -> Unit,
    onOpenEqualizer: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    spatialTelemetryFlow: StateFlow<SpatialTelemetry>? = null
) {
    val dynColors = LocalStudioDynamicColors.current
    val safetyBypassFlow = remember(spatialTelemetryFlow) {
        spatialTelemetryFlow?.map { it.spatialSafetyBypassed }?.distinctUntilChanged()
    }
    val liveSafetyBypassed by (safetyBypassFlow?.collectAsStateWithLifecycle(initialValue = spatialTelemetry.spatialSafetyBypassed)
        ?: remember(spatialTelemetry.spatialSafetyBypassed) { mutableStateOf(spatialTelemetry.spatialSafetyBypassed) })
    var selectedTab by rememberSaveable {
        mutableStateOf(SpatialConsoleTab.fromEngineMode(studioConfig.activeMode))
    }

    // Keep selected tab synchronized if an external caller activates a mode
    LaunchedEffect(studioConfig.activeMode) {
        if (studioConfig.activeMode != SpatialEngineMode.OFF) {
            selectedTab = SpatialConsoleTab.fromEngineMode(studioConfig.activeMode)
        }
    }

    val activeAccent = when (studioConfig.activeMode) {
        SpatialEngineMode.ORBIT -> dynColors.primaryAccent
        SpatialEngineMode.AROUND -> dynColors.secondaryAccent
        SpatialEngineMode.WIDE -> dynColors.highlightColor
        SpatialEngineMode.HALL -> dynColors.supportingAccent
        SpatialEngineMode.OFF -> selectedTab.accentColor(dynColors)
    }

    val statusText = when {
        globalBypass -> "Master DSP Bypassed"
        studioConfig.activeMode == SpatialEngineMode.OFF -> "Direct Stereo • Select a Spatial Mode"
        !isHeadphoneConnected && !studioConfig.allowSpeakerPreview ->
            "${studioConfig.activeMode.displayName} Standby (Connect Headphones)"
        else -> "${studioConfig.activeMode.displayName} Active"
    }

    val hallOwnsReverb = !globalBypass &&
        studioConfig.activeMode == SpatialEngineMode.HALL &&
        (isHeadphoneConnected || studioConfig.allowSpeakerPreview)

    val activeSpatialBackdropScreenId = remember(selectedTab) {
        when (selectedTab) {
            SpatialConsoleTab.ORBIT -> domain.backdrop.BackdropScreenId.STUDIO_ORBIT
            SpatialConsoleTab.AROUND -> domain.backdrop.BackdropScreenId.STUDIO_AROUND
            SpatialConsoleTab.WIDE -> domain.backdrop.BackdropScreenId.STUDIO_WIDE
            SpatialConsoleTab.HALL -> domain.backdrop.BackdropScreenId.STUDIO_HALL
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SpatialConsolePalette.Background)
    ) {
        ui.backdrop.DynamicBackdropLayer(
            screenId = activeSpatialBackdropScreenId,
            isDarkThemeOverride = true,
            modifier = Modifier.fillMaxSize()
        )
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                dynColors.darkSurfaceTint.copy(alpha = 0.56f),
                                Color.Transparent
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("audio_studio_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = SpatialConsolePalette.TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column {
                            Text(
                                text = "Audio Studio",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = SpatialConsolePalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                globalBypass -> SpatialConsolePalette.TextMuted
                                                studioConfig.activeMode != SpatialEngineMode.OFF &&
                                                    (isHeadphoneConnected || studioConfig.allowSpeakerPreview) -> activeAccent
                                                else -> SpatialConsolePalette.TextSecondary
                                            }
                                        )
                                )
                                Text(
                                    text = statusText,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = SpatialConsolePalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Device pill + Equalizer shortcut
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = SpatialConsolePalette.SurfacePill,
                            border = BorderStroke(
                                1.dp,
                                if (isHeadphoneConnected) dynColors.primaryAccent.copy(alpha = 0.45f)
                                else SpatialConsolePalette.BorderSubtle
                            ),
                            modifier = Modifier.testTag("studio_device_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        isTws -> Icons.Rounded.BluetoothAudio
                                        isHeadphoneConnected -> Icons.Rounded.Headphones
                                        else -> Icons.Rounded.Speaker
                                    },
                                    contentDescription = connectedDevice,
                                    tint = if (isHeadphoneConnected) dynColors.primaryAccent else SpatialConsolePalette.TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = connectedDevice,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = SpatialConsolePalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 100.dp)
                                )
                            }
                        }

                        val openBackdropStudio = ui.backdrop.LocalBackdropStudioLauncher.current
                        Surface(
                            onClick = { openBackdropStudio(activeSpatialBackdropScreenId) },
                            shape = CircleShape,
                            color = SpatialConsolePalette.SurfacePill,
                            contentColor = dynColors.primaryAccent,
                            border = BorderStroke(1.dp, SpatialConsolePalette.BorderSubtle),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("studio_open_backdrop_studio_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = androidx.compose.material.icons.Icons.Rounded.Palette,
                                    contentDescription = "Customize Backdrop",
                                    tint = dynColors.primaryAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = onOpenEqualizer,
                            shape = CircleShape,
                            color = SpatialConsolePalette.SurfacePill,
                            contentColor = dynColors.primaryAccent,
                            border = BorderStroke(1.dp, SpatialConsolePalette.BorderSubtle),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("studio_open_equalizer_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Equalizer,
                                    contentDescription = "Open Equalizer",
                                    tint = dynColors.primaryAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Pinned 4-Mode Selector Bar: Orbit | Around | Wide | Hall
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SpatialConsolePalette.SurfaceCard,
                    border = BorderStroke(1.dp, SpatialConsolePalette.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpatialConsoleTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            val isRunning = !globalBypass && studioConfig.activeMode == tab.engineMode
                            val tabAccent = tab.accentColor(dynColors)

                            Surface(
                                onClick = { selectedTab = tab },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) tabAccent.copy(alpha = 0.16f) else Color.Transparent,
                                border = if (isSelected) BorderStroke(1.dp, tabAccent.copy(alpha = 0.65f)) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag(tab.testTag)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = tab.icon(),
                                                contentDescription = tab.label,
                                                tint = if (isSelected || isRunning) tabAccent else SpatialConsolePalette.TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            if (isRunning) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(tabAccent)
                                                )
                                            }
                                        }
                                        Text(
                                            text = tab.label,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 11.sp,
                                            color = if (isSelected) SpatialConsolePalette.TextPrimary else SpatialConsolePalette.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .testTag("audio_studio_scroll_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Master DSP Bypass Bar
                item(key = "master_bypass") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SpatialConsolePalette.SurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (globalBypass) dynColors.supportingAccent.copy(alpha = 0.45f)
                            else SpatialConsolePalette.BorderSubtle
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = "Master DSP Bypass",
                                    tint = if (globalBypass) dynColors.supportingAccent else dynColors.primaryAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = if (globalBypass) "All Audio Effects Bypassed" else "Spatial & EQ Engine Active",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = SpatialConsolePalette.TextPrimary
                                    )
                                    Text(
                                        text = "Compare dry stereo vs active headphone spatial processing",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.sp,
                                        color = SpatialConsolePalette.TextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = !globalBypass,
                                onCheckedChange = { onToggleGlobalBypass(!it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = dynColors.onPrimaryAccent,
                                    checkedTrackColor = dynColors.primaryAccent
                                ),
                                modifier = Modifier.testTag("studio_master_bypass_switch")
                            )
                        }
                    }
                }

                // 2. Non-blocking Headphone Routing & Speaker-Safe Advisory Banner
                if (!isHeadphoneConnected) {
                    item(key = "headphone_advisory") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SpatialConsolePalette.SurfaceElevated,
                            border = BorderStroke(1.dp, dynColors.highlightColor.copy(alpha = 0.40f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_speaker_advisory_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Headphones,
                                        contentDescription = "Headphones Recommended",
                                        tint = dynColors.highlightColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Designed for Headphones",
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = SpatialConsolePalette.TextPrimary
                                        )
                                        Text(
                                            text = if (studioConfig.allowSpeakerPreview) {
                                                "Speaker preview enabled—plug in headphones for accurate binaural cues."
                                            } else {
                                                "Spatial DSP pauses safely on phone speakers. Toggle to preview on speaker."
                                            },
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            color = SpatialConsolePalette.TextSecondary
                                        )
                                    }
                                }
                                Switch(
                                    checked = studioConfig.allowSpeakerPreview,
                                    onCheckedChange = onSetAllowSpeakerPreview,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = dynColors.onPrimaryAccent,
                                        checkedTrackColor = dynColors.highlightColor
                                    ),
                                    modifier = Modifier.testTag("studio_speaker_preview_switch")
                                )
                            }
                        }
                    }
                }

                // 3. Diagnostic banner if spatial fail-safe was ever tripped
                if (!dspDiagnostic.isNullOrBlank() || liveSafetyBypassed) {
                    item(key = "dsp_diagnostic") {
                        val diagnosticTelemetry = spatialTelemetryFlow?.collectAsStateWithLifecycle()?.value ?: spatialTelemetry
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF2B1B1B),
                            border = BorderStroke(1.dp, Color(0xFFFF8A65).copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = "DSP Diagnostic",
                                    tint = Color(0xFFFF8A65),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = dspDiagnostic ?: diagnosticTelemetry.diagnosticMessage ?: "DSP safety recovery active",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 12.sp,
                                    color = SpatialConsolePalette.TextPrimary
                                )
                            }
                        }
                    }
                }

                // 4. Mode-Specific Real-Time Acoustic Visualizer (scoped telemetry collection)
                item(key = "spatial_visualizer") {
                    val liveTelemetry = spatialTelemetryFlow?.collectAsStateWithLifecycle()?.value ?: spatialTelemetry
                    SpatialModeVisualizerCard(
                        selectedTab = selectedTab,
                        config = studioConfig,
                        telemetry = liveTelemetry,
                        globalBypass = globalBypass
                    )
                }

                // 5. Dedicated Control Console for the Selected Mode (Orbit | Around | Wide | Hall)
                item(key = "mode_controls") {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "spatial_mode_panel"
                    ) { tab ->
                        when (tab) {
                            SpatialConsoleTab.ORBIT -> OrbitControlsPanel(
                                isModeActive = studioConfig.activeMode == SpatialEngineMode.ORBIT,
                                config = studioConfig.orbit,
                                globalBypass = globalBypass,
                                onToggleMode = { onSetModeEnabled(SpatialEngineMode.ORBIT, it) },
                                onUpdate = onUpdateOrbit,
                                onTogglePause = onToggleOrbitPause,
                                onReset = onResetOrbit
                            )
                            SpatialConsoleTab.AROUND -> AroundControlsPanel(
                                isModeActive = studioConfig.activeMode == SpatialEngineMode.AROUND,
                                config = studioConfig.around,
                                globalBypass = globalBypass,
                                onToggleMode = { onSetModeEnabled(SpatialEngineMode.AROUND, it) },
                                onUpdate = onUpdateAround,
                                onReset = onResetAround
                            )
                            SpatialConsoleTab.WIDE -> {
                                val wideTelemetry = spatialTelemetryFlow?.collectAsStateWithLifecycle()?.value ?: spatialTelemetry
                                WideControlsPanel(
                                    isModeActive = studioConfig.activeMode == SpatialEngineMode.WIDE,
                                    config = studioConfig.wide,
                                    telemetry = wideTelemetry,
                                    globalBypass = globalBypass,
                                    onToggleMode = { onSetModeEnabled(SpatialEngineMode.WIDE, it) },
                                    onUpdate = onUpdateWide,
                                    onReset = onResetWide
                                )
                            }
                            SpatialConsoleTab.HALL -> {
                                val hallTelemetry = spatialTelemetryFlow?.collectAsStateWithLifecycle()?.value ?: spatialTelemetry
                                HallControlsPanel(
                                    isModeActive = studioConfig.activeMode == SpatialEngineMode.HALL,
                                    config = studioConfig.hall,
                                    hallOwnsReverb = hallTelemetry.hallOwnsReverb || hallOwnsReverb,
                                    globalBypass = globalBypass,
                                    onToggleMode = { onSetModeEnabled(SpatialEngineMode.HALL, it) },
                                    onUpdate = onUpdateHall,
                                    onReset = onResetHall
                                )
                            }
                        }
                    }
                }

                // 6. Supporting Acoustics & Output Utilities (Channel Balance, Bass Boost, Room Presets)
                item(key = "supporting_acoustics") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = SpatialConsolePalette.SurfaceCard,
                        border = BorderStroke(1.dp, SpatialConsolePalette.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "OUTPUT BALANCE & ROOM PRESETS",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 0.9.sp,
                                color = SpatialConsolePalette.TextSecondary
                            )

                            // Channel Balance (Dual-Earbud Symmetry)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Left / Right Balance",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = SpatialConsolePalette.TextPrimary
                                    )
                                    val balPct = (legacySpatialConfig.channelBalance * 100f).roundToInt()
                                    Text(
                                        text = when {
                                            balPct < 0 -> "L ${-balPct}%"
                                            balPct > 0 -> "R $balPct%"
                                            else -> "Centered"
                                        },
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = dynColors.primaryAccent
                                    )
                                }
                                Slider(
                                    value = legacySpatialConfig.channelBalance,
                                    onValueChange = { onUpdateLegacyBalance(legacySpatialConfig.copy(channelBalance = it)) },
                                    valueRange = -1f..1f,
                                    enabled = !globalBypass,
                                    colors = SliderDefaults.colors(
                                        thumbColor = dynColors.primaryAccent,
                                        activeTrackColor = dynColors.primaryAccent,
                                        inactiveTrackColor = SpatialConsolePalette.BorderSubtle
                                    )
                                )
                                if (kotlin.math.abs(legacySpatialConfig.channelBalance) > 0.02f) {
                                    SpatialActionPill(
                                        icon = Icons.Rounded.Refresh,
                                        label = "Center Dual Earbuds",
                                        accent = dynColors.primaryAccent,
                                        enabled = !globalBypass,
                                        active = false,
                                        onClick = onResetDualEarbudBalance
                                    )
                                }
                            }

                            // Bass Boost (preserved supporting studio slider)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Sub-Bass Weight",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = SpatialConsolePalette.TextPrimary
                                    )
                                    Text(
                                        text = "${(bassBoost / 10f).roundToInt()}%",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = dynColors.secondaryAccent
                                    )
                                }
                                Slider(
                                    value = bassBoost.toFloat(),
                                    onValueChange = { onSetBassBoost(it.roundToInt()) },
                                    valueRange = 0f..1000f,
                                    enabled = !globalBypass,
                                    colors = SliderDefaults.colors(
                                        thumbColor = dynColors.secondaryAccent,
                                        activeTrackColor = dynColors.secondaryAccent,
                                        inactiveTrackColor = SpatialConsolePalette.BorderSubtle
                                    )
                                )
                            }

                            // Classic Acoustic Room Presets (automatically deferred when Hall owns reverb)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Room Reverb Presets",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = SpatialConsolePalette.TextPrimary
                                    )
                                    if (hallOwnsReverb) {
                                        Text(
                                            text = "Deferred to Hall",
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.sp,
                                            color = dynColors.supportingAccent,
                                            modifier = Modifier.testTag("studio_room_reverb_deferred_label")
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReverbPresets.forEach { item ->
                                        val selected = reverbPreset == item.preset
                                        val enabled = !globalBypass && !hallOwnsReverb
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected && enabled) dynColors.supportingAccent.copy(alpha = 0.18f)
                                            else SpatialConsolePalette.SurfaceElevated,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected && enabled) dynColors.supportingAccent
                                                else SpatialConsolePalette.BorderSubtle
                                            ),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 40.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(enabled = enabled) { onSetReverbPreset(item.preset) }
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = item.label,
                                                    fontFamily = OutfitFontFamily,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 12.sp,
                                                    color = when {
                                                        !enabled -> SpatialConsolePalette.TextMuted
                                                        selected -> dynColors.supportingAccent
                                                        else -> SpatialConsolePalette.TextSecondary
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 7. Honest Acoustic Engineering Disclosure Footer
                item(key = "acoustic_disclosure") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SpatialConsolePalette.SurfaceCard,
                        border = BorderStroke(1.dp, SpatialConsolePalette.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = SpatialConsolePalette.TextMuted,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = "Binaural spatial modes use an analytical spherical-head HRTF approximation (Woodworth ITD + Brown-Duda head-shadow filtering + pinna cues) over standard stereo audio, not personalized measured HRIRs. Perception varies by headphone model and ear acoustics.",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = SpatialConsolePalette.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
    }
}
