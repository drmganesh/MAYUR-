package com.example.ui.equalizer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CustomEqPresetEntity
import com.example.equalizer.AdaptiveEqualizerSettings
import com.example.equalizer.EqFilterType
import com.example.equalizer.EqualizerMode
import com.example.equalizer.MacroProfile
import com.example.equalizer.autoeq.AutoEqCatalog
import com.example.equalizer.autoeq.AutoEqLegalNotice
import com.example.equalizer.autoeq.AutoEqProfile
import com.example.equalizer.autoeq.AutoEqState
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.color.StudioDynamicColorPalette
import ui.theme.LocalStudioDynamicColors
import ui.theme.ProvideStudioDynamicColors
import java.util.Locale
import kotlin.math.abs

/**
 * MAYUR Redesigned AMOLED Studio Equalizer Screen.
 * Three-tab floating console:
 *  - EQ: 10-band ISO octave faders + Preamp, Dynamic|Manual toggle, Equ/Limit/Graph pills,
 *        AutoEq Headphone Selector pill (bottom sheet over 8,850 profiles), Bass & Treble knobs.
 *  - Effects: Stereo Compressor (6 knobs), Balance & EQ Output Volume Stage, Filter & Damping,
 *        Reverb & Stereo Expansion, Effect Fade & Peak Limiter.
 *  - Presets: Live Frequency Response Graph, 16 10-band presets, Room custom presets, Dynamic Pad,
 *        Macro Q curve, Playback Tempo.
 */
@Composable
fun AdaptiveEqualizerScreen(
    viewModel: SonoraViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val settings by viewModel.equalizerSettings.collectAsStateWithLifecycle()
    val responseCurve by viewModel.equalizerResponseCurve.collectAsStateWithLifecycle()
    val autoEqResponseCurve by viewModel.equalizerAutoEqResponseCurve.collectAsStateWithLifecycle()
    val autoEqState by viewModel.autoEqState.collectAsStateWithLifecycle()
    val autoEqCatalog = remember(viewModel) { viewModel.getAutoEqCatalog() }
    val autoHeadroomDb by viewModel.equalizerAutoHeadroomDb.collectAsStateWithLifecycle()
    val dynamicOffsets by viewModel.equalizerDynamicOffsets.collectAsStateWithLifecycle()
    val compressorGrDb by viewModel.equalizerCompressorGrDb.collectAsStateWithLifecycle()
    val limiterGrDb by viewModel.equalizerLimiterGrDb.collectAsStateWithLifecycle()
    val customPresets by viewModel.customEqPresets.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val connectedDevice by viewModel.connectedAudioDeviceName.collectAsStateWithLifecycle()
    val globalBypass by viewModel.globalEffectsBypass.collectAsStateWithLifecycle()
    val studioColorState by viewModel.studioDynamicColorState.collectAsStateWithLifecycle()

    ProvideStudioDynamicColors(palette = studioColorState.palette) {
        EqualizerConsoleScaffold(
            settings = settings,
        responseCurve = responseCurve,
        autoEqResponseCurve = autoEqResponseCurve,
        autoEqState = autoEqState,
        autoEqCatalog = autoEqCatalog,
        autoHeadroomDb = autoHeadroomDb,
        dynamicOffsets = dynamicOffsets,
        compressorGrDb = compressorGrDb,
        limiterGrDb = limiterGrDb,
        customPresets = customPresets,
        playbackSpeed = playbackSpeed,
        connectedDevice = connectedDevice,
        globalBypass = globalBypass,
        onBack = onBack,
        onMasterEnabledChange = { viewModel.setEqualizerMasterEnabled(it) },
        onModeChange = { viewModel.setEqualizerMode(it) },
        onBandChange = { idx, gain -> viewModel.setEqualizerBandGain(idx, gain) },
        onPreampChange = { viewModel.setEqualizerPreampDb(it) },
        onBassChange = { viewModel.setEqualizerBassDb(it) },
        onTrebleChange = { viewModel.setEqualizerTrebleDb(it) },
        onDynamicPadChange = { tilt, contour -> viewModel.setEqualizerDynamicPad(tilt, contour) },
        onMacroProfileChange = { viewModel.setEqualizerMacroProfile(it) },
        onSelectPreset = { viewModel.selectEqualizerSoundProfile(it) },
        onSelectCustom = { viewModel.restoreCustomEqualizer() },
        onSaveCustomPreset = { viewModel.saveCustomEqPreset(it) },
        onApplyCustomPreset = { viewModel.applyCustomEqPreset(it) },
        onDeleteCustomPreset = { viewModel.deleteCustomEqPreset(it) },
        onResetFlat = { viewModel.resetEqualizerToFlat() },
        onResetAllEffects = { viewModel.resetAllEqualizerEffects() },
        onPlaybackSpeedChange = { viewModel.setPlaybackSpeed(it) },
        onAutoEqEnabledChange = { viewModel.setAutoEqEnabled(it) },
        onSelectAutoEqProfile = { viewModel.selectAutoEqProfile(it) },
        onSelectAutoEqTarget = { viewModel.setAutoEqTargetCurve(it) },
        onResetAutoEq = { viewModel.resetAutoEq() },
        onSearchAutoEqProfiles = { q, m -> viewModel.searchAutoEqProfiles(q, m) },
        onCompressorEnabledChange = { viewModel.setEqCompressorEnabled(it) },
        onCompressorAttackChange = { viewModel.setEqCompressorAttackMs(it) },
        onCompressorReleaseChange = { viewModel.setEqCompressorReleaseMs(it) },
        onCompressorRatioChange = { viewModel.setEqCompressorRatio(it) },
        onCompressorSidechainFreqChange = { viewModel.setEqCompressorSidechainFreqHz(it) },
        onCompressorThresholdChange = { viewModel.setEqCompressorThresholdDb(it) },
        onCompressorGainChange = { viewModel.setEqCompressorMakeupGainDb(it) },
        onResetCompressor = { viewModel.resetEqCompressor() },
        onBalanceChange = { viewModel.setEqBalance(it) },
        onOutputVolumeChange = { viewModel.setEqOutputVolumePercent(it) },
        onResetBalanceAndVolume = { viewModel.resetEqBalanceAndVolume() },
        onFilterEnabledChange = { viewModel.setEqFilterEnabled(it) },
        onFilterTypeChange = { viewModel.setEqFilterType(it) },
        onFilterCutoffChange = { viewModel.setEqFilterCutoffHz(it) },
        onFilterQChange = { viewModel.setEqFilterResonanceQ(it) },
        onFilterDampingChange = { viewModel.setEqFilterDamping(it) },
        onResetFilter = { viewModel.resetEqFilter() },
        onReverbEnabledChange = { viewModel.setEqReverbEnabled(it) },
        onReverbRoomSizeChange = { viewModel.setEqReverbRoomSize(it) },
        onReverbPreDelayMsChange = { viewModel.setEqReverbPreDelayMs(it) },
        onReverbPreDelayMixChange = { viewModel.setEqReverbPreDelayMix(it) },
        onReverbMixChange = { viewModel.setEqReverbMix(it) },
        onReverbDampingChange = { viewModel.setEqReverbDamping(it) },
        onStereoExpansionChange = { viewModel.setEqStereoExpansionPercent(it) },
        onResetReverbSpatial = { viewModel.resetEqReverbSpatial() },
        onEffectFadeMsChange = { viewModel.setEqEffectFadeMs(it) },
        onLimiterEnabledChange = { viewModel.setEqLimiterEnabled(it) },
        onLimiterThresholdChange = { viewModel.setEqLimiterThresholdDb(it) },
        onLimiterAttackChange = { viewModel.setEqLimiterAttackMs(it) },
        onLimiterReleaseChange = { viewModel.setEqLimiterReleaseMs(it) },
            onResetLimiter = { viewModel.resetEqLimiter() },
            modifier = modifier
        )
    }
}

/**
 * Stateless AMOLED Equalizer Console UI scaffold (directly testable in Robolectric Compose tests).
 */
@Composable
fun EqualizerConsoleScaffold(
    settings: AdaptiveEqualizerSettings,
    responseCurve: FloatArray,
    autoEqResponseCurve: FloatArray,
    autoEqState: AutoEqState,
    autoEqCatalog: AutoEqCatalog,
    autoHeadroomDb: Float,
    dynamicOffsets: FloatArray,
    compressorGrDb: Float,
    limiterGrDb: Float,
    customPresets: List<CustomEqPresetEntity>,
    playbackSpeed: Float,
    connectedDevice: String,
    globalBypass: Boolean,
    onBack: () -> Unit,
    onMasterEnabledChange: (Boolean) -> Unit,
    onModeChange: (EqualizerMode) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onPreampChange: (Float) -> Unit,
    onBassChange: (Float) -> Unit,
    onTrebleChange: (Float) -> Unit,
    onDynamicPadChange: (Float, Float) -> Unit,
    onMacroProfileChange: (MacroProfile) -> Unit,
    onSelectPreset: (String) -> Unit,
    onSelectCustom: () -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onApplyCustomPreset: (CustomEqPresetEntity) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onResetFlat: () -> Unit,
    onResetAllEffects: () -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onAutoEqEnabledChange: (Boolean) -> Unit,
    onSelectAutoEqProfile: (String) -> Unit,
    onSelectAutoEqTarget: (String) -> Unit,
    onResetAutoEq: () -> Unit,
    onSearchAutoEqProfiles: (String, String?) -> List<AutoEqProfile>,
    onCompressorEnabledChange: (Boolean) -> Unit,
    onCompressorAttackChange: (Float) -> Unit,
    onCompressorReleaseChange: (Float) -> Unit,
    onCompressorRatioChange: (Float) -> Unit,
    onCompressorSidechainFreqChange: (Float) -> Unit,
    onCompressorThresholdChange: (Float) -> Unit,
    onCompressorGainChange: (Float) -> Unit,
    onResetCompressor: () -> Unit,
    onBalanceChange: (Float) -> Unit,
    onOutputVolumeChange: (Float) -> Unit,
    onResetBalanceAndVolume: () -> Unit,
    onFilterEnabledChange: (Boolean) -> Unit,
    onFilterTypeChange: (EqFilterType) -> Unit,
    onFilterCutoffChange: (Float) -> Unit,
    onFilterQChange: (Float) -> Unit,
    onFilterDampingChange: (Float) -> Unit,
    onResetFilter: () -> Unit,
    onReverbEnabledChange: (Boolean) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit,
    onReverbPreDelayMsChange: (Float) -> Unit,
    onReverbPreDelayMixChange: (Float) -> Unit,
    onReverbMixChange: (Float) -> Unit,
    onReverbDampingChange: (Float) -> Unit,
    onStereoExpansionChange: (Float) -> Unit,
    onResetReverbSpatial: () -> Unit,
    onEffectFadeMsChange: (Float) -> Unit,
    onLimiterEnabledChange: (Boolean) -> Unit,
    onLimiterThresholdChange: (Float) -> Unit,
    onLimiterAttackChange: (Float) -> Unit,
    onLimiterReleaseChange: (Float) -> Unit,
    onResetLimiter: () -> Unit,
    modifier: Modifier = Modifier,
    dynamicColors: StudioDynamicColorPalette? = null
) {
    if (dynamicColors != null) {
        ProvideStudioDynamicColors(palette = dynamicColors) {
            EqualizerConsoleScaffoldContent(
                settings = settings,
                responseCurve = responseCurve,
                autoEqResponseCurve = autoEqResponseCurve,
                autoEqState = autoEqState,
                autoEqCatalog = autoEqCatalog,
                autoHeadroomDb = autoHeadroomDb,
                dynamicOffsets = dynamicOffsets,
                compressorGrDb = compressorGrDb,
                limiterGrDb = limiterGrDb,
                customPresets = customPresets,
                playbackSpeed = playbackSpeed,
                connectedDevice = connectedDevice,
                globalBypass = globalBypass,
                onBack = onBack,
                onMasterEnabledChange = onMasterEnabledChange,
                onModeChange = onModeChange,
                onBandChange = onBandChange,
                onPreampChange = onPreampChange,
                onBassChange = onBassChange,
                onTrebleChange = onTrebleChange,
                onDynamicPadChange = onDynamicPadChange,
                onMacroProfileChange = onMacroProfileChange,
                onSelectPreset = onSelectPreset,
                onSelectCustom = onSelectCustom,
                onSaveCustomPreset = onSaveCustomPreset,
                onApplyCustomPreset = onApplyCustomPreset,
                onDeleteCustomPreset = onDeleteCustomPreset,
                onResetFlat = onResetFlat,
                onResetAllEffects = onResetAllEffects,
                onPlaybackSpeedChange = onPlaybackSpeedChange,
                onAutoEqEnabledChange = onAutoEqEnabledChange,
                onSelectAutoEqProfile = onSelectAutoEqProfile,
                onSelectAutoEqTarget = onSelectAutoEqTarget,
                onResetAutoEq = onResetAutoEq,
                onSearchAutoEqProfiles = onSearchAutoEqProfiles,
                onCompressorEnabledChange = onCompressorEnabledChange,
                onCompressorAttackChange = onCompressorAttackChange,
                onCompressorReleaseChange = onCompressorReleaseChange,
                onCompressorRatioChange = onCompressorRatioChange,
                onCompressorSidechainFreqChange = onCompressorSidechainFreqChange,
                onCompressorThresholdChange = onCompressorThresholdChange,
                onCompressorGainChange = onCompressorGainChange,
                onResetCompressor = onResetCompressor,
                onBalanceChange = onBalanceChange,
                onOutputVolumeChange = onOutputVolumeChange,
                onResetBalanceAndVolume = onResetBalanceAndVolume,
                onFilterEnabledChange = onFilterEnabledChange,
                onFilterTypeChange = onFilterTypeChange,
                onFilterCutoffChange = onFilterCutoffChange,
                onFilterQChange = onFilterQChange,
                onFilterDampingChange = onFilterDampingChange,
                onResetFilter = onResetFilter,
                onReverbEnabledChange = onReverbEnabledChange,
                onReverbRoomSizeChange = onReverbRoomSizeChange,
                onReverbPreDelayMsChange = onReverbPreDelayMsChange,
                onReverbPreDelayMixChange = onReverbPreDelayMixChange,
                onReverbMixChange = onReverbMixChange,
                onReverbDampingChange = onReverbDampingChange,
                onStereoExpansionChange = onStereoExpansionChange,
                onResetReverbSpatial = onResetReverbSpatial,
                onEffectFadeMsChange = onEffectFadeMsChange,
                onLimiterEnabledChange = onLimiterEnabledChange,
                onLimiterThresholdChange = onLimiterThresholdChange,
                onLimiterAttackChange = onLimiterAttackChange,
                onLimiterReleaseChange = onLimiterReleaseChange,
                onResetLimiter = onResetLimiter,
                modifier = modifier
            )
        }
    } else {
        EqualizerConsoleScaffoldContent(
            settings = settings,
            responseCurve = responseCurve,
            autoEqResponseCurve = autoEqResponseCurve,
            autoEqState = autoEqState,
            autoEqCatalog = autoEqCatalog,
            autoHeadroomDb = autoHeadroomDb,
            dynamicOffsets = dynamicOffsets,
            compressorGrDb = compressorGrDb,
            limiterGrDb = limiterGrDb,
            customPresets = customPresets,
            playbackSpeed = playbackSpeed,
            connectedDevice = connectedDevice,
            globalBypass = globalBypass,
            onBack = onBack,
            onMasterEnabledChange = onMasterEnabledChange,
            onModeChange = onModeChange,
            onBandChange = onBandChange,
            onPreampChange = onPreampChange,
            onBassChange = onBassChange,
            onTrebleChange = onTrebleChange,
            onDynamicPadChange = onDynamicPadChange,
            onMacroProfileChange = onMacroProfileChange,
            onSelectPreset = onSelectPreset,
            onSelectCustom = onSelectCustom,
            onSaveCustomPreset = onSaveCustomPreset,
            onApplyCustomPreset = onApplyCustomPreset,
            onDeleteCustomPreset = onDeleteCustomPreset,
            onResetFlat = onResetFlat,
            onResetAllEffects = onResetAllEffects,
            onPlaybackSpeedChange = onPlaybackSpeedChange,
            onAutoEqEnabledChange = onAutoEqEnabledChange,
            onSelectAutoEqProfile = onSelectAutoEqProfile,
            onSelectAutoEqTarget = onSelectAutoEqTarget,
            onResetAutoEq = onResetAutoEq,
            onSearchAutoEqProfiles = onSearchAutoEqProfiles,
            onCompressorEnabledChange = onCompressorEnabledChange,
            onCompressorAttackChange = onCompressorAttackChange,
            onCompressorReleaseChange = onCompressorReleaseChange,
            onCompressorRatioChange = onCompressorRatioChange,
            onCompressorSidechainFreqChange = onCompressorSidechainFreqChange,
            onCompressorThresholdChange = onCompressorThresholdChange,
            onCompressorGainChange = onCompressorGainChange,
            onResetCompressor = onResetCompressor,
            onBalanceChange = onBalanceChange,
            onOutputVolumeChange = onOutputVolumeChange,
            onResetBalanceAndVolume = onResetBalanceAndVolume,
            onFilterEnabledChange = onFilterEnabledChange,
            onFilterTypeChange = onFilterTypeChange,
            onFilterCutoffChange = onFilterCutoffChange,
            onFilterQChange = onFilterQChange,
            onFilterDampingChange = onFilterDampingChange,
            onResetFilter = onResetFilter,
            onReverbEnabledChange = onReverbEnabledChange,
            onReverbRoomSizeChange = onReverbRoomSizeChange,
            onReverbPreDelayMsChange = onReverbPreDelayMsChange,
            onReverbPreDelayMixChange = onReverbPreDelayMixChange,
            onReverbMixChange = onReverbMixChange,
            onReverbDampingChange = onReverbDampingChange,
            onStereoExpansionChange = onStereoExpansionChange,
            onResetReverbSpatial = onResetReverbSpatial,
            onEffectFadeMsChange = onEffectFadeMsChange,
            onLimiterEnabledChange = onLimiterEnabledChange,
            onLimiterThresholdChange = onLimiterThresholdChange,
            onLimiterAttackChange = onLimiterAttackChange,
            onLimiterReleaseChange = onLimiterReleaseChange,
            onResetLimiter = onResetLimiter,
            modifier = modifier
        )
    }
}

@Composable
private fun EqualizerConsoleScaffoldContent(
    settings: AdaptiveEqualizerSettings,
    responseCurve: FloatArray,
    autoEqResponseCurve: FloatArray,
    autoEqState: AutoEqState,
    autoEqCatalog: AutoEqCatalog,
    autoHeadroomDb: Float,
    dynamicOffsets: FloatArray,
    compressorGrDb: Float,
    limiterGrDb: Float,
    customPresets: List<CustomEqPresetEntity>,
    playbackSpeed: Float,
    connectedDevice: String,
    globalBypass: Boolean,
    onBack: () -> Unit,
    onMasterEnabledChange: (Boolean) -> Unit,
    onModeChange: (EqualizerMode) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onPreampChange: (Float) -> Unit,
    onBassChange: (Float) -> Unit,
    onTrebleChange: (Float) -> Unit,
    onDynamicPadChange: (Float, Float) -> Unit,
    onMacroProfileChange: (MacroProfile) -> Unit,
    onSelectPreset: (String) -> Unit,
    onSelectCustom: () -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onApplyCustomPreset: (CustomEqPresetEntity) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onResetFlat: () -> Unit,
    onResetAllEffects: () -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onAutoEqEnabledChange: (Boolean) -> Unit,
    onSelectAutoEqProfile: (String) -> Unit,
    onSelectAutoEqTarget: (String) -> Unit,
    onResetAutoEq: () -> Unit,
    onSearchAutoEqProfiles: (String, String?) -> List<AutoEqProfile>,
    onCompressorEnabledChange: (Boolean) -> Unit,
    onCompressorAttackChange: (Float) -> Unit,
    onCompressorReleaseChange: (Float) -> Unit,
    onCompressorRatioChange: (Float) -> Unit,
    onCompressorSidechainFreqChange: (Float) -> Unit,
    onCompressorThresholdChange: (Float) -> Unit,
    onCompressorGainChange: (Float) -> Unit,
    onResetCompressor: () -> Unit,
    onBalanceChange: (Float) -> Unit,
    onOutputVolumeChange: (Float) -> Unit,
    onResetBalanceAndVolume: () -> Unit,
    onFilterEnabledChange: (Boolean) -> Unit,
    onFilterTypeChange: (EqFilterType) -> Unit,
    onFilterCutoffChange: (Float) -> Unit,
    onFilterQChange: (Float) -> Unit,
    onFilterDampingChange: (Float) -> Unit,
    onResetFilter: () -> Unit,
    onReverbEnabledChange: (Boolean) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit,
    onReverbPreDelayMsChange: (Float) -> Unit,
    onReverbPreDelayMixChange: (Float) -> Unit,
    onReverbMixChange: (Float) -> Unit,
    onReverbDampingChange: (Float) -> Unit,
    onStereoExpansionChange: (Float) -> Unit,
    onResetReverbSpatial: () -> Unit,
    onEffectFadeMsChange: (Float) -> Unit,
    onLimiterEnabledChange: (Boolean) -> Unit,
    onLimiterThresholdChange: (Float) -> Unit,
    onLimiterAttackChange: (Float) -> Unit,
    onLimiterReleaseChange: (Float) -> Unit,
    onResetLimiter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    var activeTab by rememberSaveable { mutableStateOf(EqualizerConsoleTab.EQUALIZER) }
    var showGraphInEqTab by rememberSaveable { mutableStateOf(false) }
    var showAutoEqSheet by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }
    var showLicenseDialog by remember { mutableStateOf(false) }

    val masterActive = settings.isEnabled && !globalBypass
    val hasCustomCurve = remember(settings.customBands, settings.customPreampDb) {
        settings.customBands.any { abs(it) > 0.05f } || abs(settings.customPreampDb) > 0.05f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        dynColors.darkSurfaceTint.copy(alpha = 0.65f),
                        EqConsolePalette.Background,
                        dynColors.primaryAccent.copy(alpha = 0.08f)
                    )
                )
            )
            .testTag("eq_console_root")
    ) {
        ui.backdrop.DynamicBackdropLayer(
            screenId = domain.backdrop.BackdropScreenId.EQUALIZER,
            isDarkThemeOverride = true,
            modifier = Modifier.fillMaxSize()
        )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter)
        ) {
            // Compact AMOLED Console Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("eq_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = EqConsolePalette.TextPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Equalizer",
                        fontFamily = OutfitFontFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = EqConsolePalette.TextPrimary
                    )
                    Text(
                        text = if (globalBypass) {
                            "Global Audio Studio Bypass Active"
                        } else {
                            "$connectedDevice • 10-Band Studio DSP"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = if (globalBypass) dynColors.limiterAccent else EqConsolePalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onResetFlat,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("eq_reset_flat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reset EQ to Flat",
                        tint = EqConsolePalette.TextSecondary
                    )
                }

                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("eq_top_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More Equalizer Options",
                            tint = EqConsolePalette.TextPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        modifier = Modifier.background(EqConsolePalette.SurfaceElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Save Custom Preset", color = EqConsolePalette.TextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                showSavePresetDialog = true
                            }
                        )
                        val openBackdropStudio = ui.backdrop.LocalBackdropStudioLauncher.current
                        DropdownMenuItem(
                            text = { Text("Customize Backdrop", color = EqConsolePalette.TextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                openBackdropStudio(domain.backdrop.BackdropScreenId.EQUALIZER)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Reset 10-Band EQ Flat", color = EqConsolePalette.TextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                onResetFlat()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Reset All Effects", color = EqConsolePalette.TextPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                onResetAllEffects()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("AutoEq MIT License & Sources", color = EqConsolePalette.TextSecondary) },
                            onClick = {
                                showOverflowMenu = false
                                showLicenseDialog = true
                            }
                        )
                    }
                }
            }

            // Tabbed Console Body
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                label = "eq_console_tab_content",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp)
                        .padding(top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (tab) {
                        EqualizerConsoleTab.EQUALIZER -> {
                            // Collapsible Frequency Response Graph
                            AnimatedVisibility(visible = showGraphInEqTab) {
                                FrequencyResponseGraph(
                                    curveDb = responseCurve,
                                    isEnabled = masterActive,
                                    autoEqCurveDb = autoEqResponseCurve,
                                    autoEqActive = masterActive && autoEqState.isActive
                                )
                            }

                            // 10-Band Vertical Faders + Dedicated Left Preamp Fader
                            ManualEqualizerPanel(
                                bands = settings.getEffectiveGains(),
                                preampDb = settings.preampDb,
                                autoHeadroomDb = autoHeadroomDb,
                                isEnabled = masterActive,
                                dynamicModeActive = settings.mode == EqualizerMode.DYNAMIC,
                                dynamicOffsets = dynamicOffsets,
                                onBandChange = onBandChange,
                                onPreampChange = onPreampChange
                            )

                            // Wide Dynamic | Manual Mode Segmented Bar
                            DynamicManualModeBar(
                                mode = settings.mode,
                                isEnabled = masterActive,
                                onModeChange = onModeChange
                            )

                            // Action Row: Equ, Limit, Graph, Center AutoEq Headphone Pill, More button
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ConsolePillButton(
                                    text = "Equ",
                                    active = settings.isEnabled,
                                    activeColor = dynColors.primaryAccent,
                                    onClick = { onMasterEnabledChange(!settings.isEnabled) },
                                    testTagName = "eq_master_toggle"
                                )

                                ConsolePillButton(
                                    text = "Limit",
                                    active = settings.limiterEnabled,
                                    activeColor = dynColors.limiterAccent,
                                    onClick = { onLimiterEnabledChange(!settings.limiterEnabled) },
                                    testTagName = "eq_limiter_pill"
                                )

                                ConsolePillButton(
                                    text = "",
                                    icon = Icons.AutoMirrored.Rounded.ShowChart,
                                    active = showGraphInEqTab,
                                    activeColor = dynColors.secondaryAccent,
                                    onClick = { showGraphInEqTab = !showGraphInEqTab },
                                    testTagName = "eq_graph_toggle"
                                )

                                AutoEqProfileSelectorPill(
                                    autoEqState = autoEqState,
                                    masterEqEnabled = masterActive,
                                    onClick = { showAutoEqSheet = true },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Large Bass & Treble Glowing Rotary Knobs (matching reference Screen 1)
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (masterActive) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (masterActive) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp, horizontal = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProRotaryKnob(
                                            label = "Bass",
                                            value = settings.bassDb,
                                            minValue = -12f,
                                            maxValue = 12f,
                                            defaultValue = 0f,
                                            valueText = "${formatSignedDb(settings.bassDb)} dB",
                                            unitSubtitle = "105 Hz Shelf",
                                            bipolar = true,
                                            isEnabled = masterActive,
                                            knobSize = 114.dp,
                                            accentColor = dynColors.primaryAccent,
                                            onValueChange = onBassChange,
                                            testTagName = "eq_bass_knob"
                                        )

                                        ProRotaryKnob(
                                            label = "Treble",
                                            value = settings.trebleDb,
                                            minValue = -12f,
                                            maxValue = 12f,
                                            defaultValue = 0f,
                                            valueText = "${formatSignedDb(settings.trebleDb)} dB",
                                            unitSubtitle = "8 kHz Shelf",
                                            bipolar = true,
                                            isEnabled = masterActive,
                                            knobSize = 114.dp,
                                            accentColor = dynColors.secondaryAccent,
                                            onValueChange = onTrebleChange,
                                            testTagName = "eq_treble_knob"
                                        )
                                    }
                                }
                            }
                        }

                        EqualizerConsoleTab.EFFECTS -> {
                            AudioEffectsConsolePanel(
                                settings = settings,
                                masterEnabled = masterActive,
                                compressorGrDb = compressorGrDb,
                                limiterGrDb = limiterGrDb,
                                onCompressorEnabledChange = onCompressorEnabledChange,
                                onCompressorAttackChange = onCompressorAttackChange,
                                onCompressorReleaseChange = onCompressorReleaseChange,
                                onCompressorRatioChange = onCompressorRatioChange,
                                onCompressorSidechainFreqChange = onCompressorSidechainFreqChange,
                                onCompressorThresholdChange = onCompressorThresholdChange,
                                onCompressorGainChange = onCompressorGainChange,
                                onResetCompressor = onResetCompressor,
                                onBalanceChange = onBalanceChange,
                                onOutputVolumeChange = onOutputVolumeChange,
                                onResetBalanceAndVolume = onResetBalanceAndVolume,
                                onFilterEnabledChange = onFilterEnabledChange,
                                onFilterTypeChange = onFilterTypeChange,
                                onFilterCutoffChange = onFilterCutoffChange,
                                onFilterQChange = onFilterQChange,
                                onFilterDampingChange = onFilterDampingChange,
                                onResetFilter = onResetFilter,
                                onReverbEnabledChange = onReverbEnabledChange,
                                onReverbRoomSizeChange = onReverbRoomSizeChange,
                                onReverbPreDelayMsChange = onReverbPreDelayMsChange,
                                onReverbPreDelayMixChange = onReverbPreDelayMixChange,
                                onReverbMixChange = onReverbMixChange,
                                onReverbDampingChange = onReverbDampingChange,
                                onStereoExpansionChange = onStereoExpansionChange,
                                onResetReverbSpatial = onResetReverbSpatial,
                                onEffectFadeMsChange = onEffectFadeMsChange,
                                onLimiterEnabledChange = onLimiterEnabledChange,
                                onLimiterThresholdChange = onLimiterThresholdChange,
                                onLimiterAttackChange = onLimiterAttackChange,
                                onLimiterReleaseChange = onLimiterReleaseChange,
                                onResetLimiter = onResetLimiter
                            )
                        }

                        EqualizerConsoleTab.PRESETS -> {
                            // Live Frequency Response Graph
                            FrequencyResponseGraph(
                                curveDb = responseCurve,
                                isEnabled = masterActive,
                                autoEqCurveDb = autoEqResponseCurve,
                                autoEqActive = masterActive && autoEqState.isActive
                            )

                            // 16 Built-in 10-Band Audio Presets
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (masterActive) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (masterActive) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AudioPresetSelector(
                                    selectedProfileId = settings.selectedProfileId,
                                    isEnabled = masterActive,
                                    hasCustomCurve = hasCustomCurve,
                                    onSelectPreset = onSelectPreset,
                                    onSelectCustom = onSelectCustom,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }

                            // Saved Room Custom Presets
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (masterActive) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (masterActive) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "CUSTOM SAVED PRESETS",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.9.sp,
                                            color = EqConsolePalette.TextMuted
                                        )
                                        ConsolePillButton(
                                            text = "Save",
                                            icon = Icons.Rounded.Add,
                                            active = true,
                                            enabled = masterActive,
                                            activeColor = dynColors.primaryAccent,
                                            onClick = { showSavePresetDialog = true },
                                            testTagName = "eq_save_custom_preset_button"
                                        )
                                    }

                                    if (customPresets.isEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Save your favorite 10-band curves for instant recall.",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.sp,
                                            color = EqConsolePalette.TextSecondary
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(customPresets, key = { it.name }) { preset ->
                                                val selected = settings.selectedProfileId == "user_${preset.name}"
                                                Surface(
                                                    shape = RoundedCornerShape(16.dp),
                                                    color = if (selected) dynColors.primaryAccent.copy(alpha = 0.16f) else EqConsolePalette.SurfaceElevated,
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (selected) dynColors.primaryAccent else EqConsolePalette.BorderSubtle
                                                    ),
                                                    modifier = Modifier
                                                        .defaultMinSize(minHeight = 42.dp)
                                                        .clickable(enabled = masterActive) { onApplyCustomPreset(preset) }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = preset.name,
                                                            fontFamily = PlusJakartaFontFamily,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = if (selected) dynColors.primaryAccent else EqConsolePalette.TextPrimary
                                                        )
                                                        IconButton(
                                                            onClick = { onDeleteCustomPreset(preset.name) },
                                                            modifier = Modifier.size(34.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = "Delete ${preset.name}",
                                                                tint = EqConsolePalette.TextMuted,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Macro Q Shape + Playback Speed
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (masterActive) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (masterActive) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "FILTER Q PROFILE & TEMPO",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.9.sp,
                                        color = EqConsolePalette.TextMuted
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        MacroProfile.entries.forEach { mp ->
                                            ConsolePillButton(
                                                text = "${mp.label} (Q ${String.format(Locale.US, "%.2f", mp.qFactor)})",
                                                active = settings.macroProfile == mp,
                                                enabled = masterActive,
                                                activeColor = dynColors.primaryAccent,
                                                onClick = { onMacroProfileChange(mp) },
                                                modifier = Modifier.weight(1f),
                                                testTagName = "eq_macro_q_${mp.name.lowercase(Locale.ROOT)}"
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Playback Speed",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 12.sp,
                                            color = EqConsolePalette.TextSecondary
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.2fx", playbackSpeed),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = dynColors.primaryAccent
                                        )
                                    }
                                    Slider(
                                        value = playbackSpeed.coerceIn(0.5f, 2.0f),
                                        onValueChange = onPlaybackSpeedChange,
                                        valueRange = 0.5f..2.0f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = dynColors.primaryAccent,
                                            activeTrackColor = dynColors.primaryAccent,
                                            inactiveTrackColor = EqConsolePalette.GrooveTrack
                                        ),
                                        modifier = Modifier.testTag("eq_playback_speed_slider")
                                    )
                                }
                            }

                            // Interactive Dynamic Tonal Pad
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (masterActive) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (masterActive) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "TONAL CONTOUR PAD",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.9.sp,
                                        color = EqConsolePalette.TextMuted
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    DynamicEqualizerPad(
                                        tilt = settings.tilt,
                                        contour = settings.contour,
                                        isEnabled = masterActive,
                                        onPositionChanged = onDynamicPadChange,
                                        onReset = { onDynamicPadChange(0f, 0f) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Rounded AMOLED Bottom Console Navigation Bar (docked below scroll viewport so nothing is obstructed)
            ConsoleBottomNavBar(
                selectedTab = activeTab,
                onSelectTab = { activeTab = it },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .padding(top = 6.dp, bottom = 10.dp)
            )
        }
    }

    // Searchable 8,850-Profile AutoEq Bottom Sheet
    if (showAutoEqSheet) {
        AutoEqProfilePickerBottomSheet(
            autoEqState = autoEqState,
            catalog = autoEqCatalog,
            onToggleEnabled = onAutoEqEnabledChange,
            onSelectProfile = onSelectAutoEqProfile,
            onSelectTargetCurve = onSelectAutoEqTarget,
            onResetAutoEq = onResetAutoEq,
            onSearchProfiles = onSearchAutoEqProfiles,
            onDismiss = { showAutoEqSheet = false }
        )
    }

    // Save Custom Preset Dialog
    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = EqConsolePalette.SurfaceElevated,
            titleContentColor = EqConsolePalette.TextPrimary,
            textContentColor = EqConsolePalette.TextSecondary,
            title = { Text("Save 10-Band Preset", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    placeholder = { Text("Preset name (e.g. Late Night)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = dynColors.primaryAccent,
                        unfocusedBorderColor = EqConsolePalette.BorderSubtle,
                        focusedTextColor = EqConsolePalette.TextPrimary,
                        unfocusedTextColor = EqConsolePalette.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (presetNameInput.isNotBlank()) {
                            onSaveCustomPreset(presetNameInput.trim())
                            presetNameInput = ""
                            showSavePresetDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = dynColors.primaryAccent,
                        contentColor = dynColors.onPrimaryAccent
                    )
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancel", color = EqConsolePalette.TextSecondary)
                }
            }
        )
    }

    // AutoEq MIT License Attribution Dialog
    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            containerColor = EqConsolePalette.SurfaceElevated,
            titleContentColor = EqConsolePalette.TextPrimary,
            textContentColor = EqConsolePalette.TextSecondary,
            title = { Text("AutoEq Attribution & License", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = AutoEqLegalNotice.ATTRIBUTION_SUMMARY,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Dataset: ${autoEqCatalog.profiles.size} verified profiles • ${autoEqCatalog.manufacturers.size} brands • Commit ${autoEqCatalog.commitSha.take(8)} (${autoEqCatalog.commitDate})",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = dynColors.supportingAccent
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenseDialog = false }) {
                    Text("Close", color = dynColors.primaryAccent)
                }
            }
        )
    }
    }
}

@Composable
private fun DynamicManualModeBar(
    mode: EqualizerMode,
    isEnabled: Boolean,
    onModeChange: (EqualizerMode) -> Unit
) {
    val dynColors = LocalStudioDynamicColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isEnabled) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (isEnabled) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("eq_mode_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                EqualizerMode.DYNAMIC to "Dynamic",
                EqualizerMode.MANUAL to "Manual"
            ).forEach { (itemMode, label) ->
                val selected = mode == itemMode
                val activeTint = if (itemMode == EqualizerMode.DYNAMIC) {
                    dynColors.secondaryAccent
                } else {
                    dynColors.primaryAccent
                }
                val tabShape = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(tabShape)
                        .background(
                            if (selected && isEnabled) activeTint.copy(alpha = 0.16f) else Color.Transparent,
                            tabShape
                        )
                        .then(
                            if (selected && isEnabled) {
                                Modifier.border(BorderStroke(1.dp, activeTint.copy(alpha = 0.75f)), tabShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            enabled = isEnabled,
                            role = androidx.compose.ui.semantics.Role.Tab
                        ) {
                            onModeChange(itemMode)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(if (itemMode == EqualizerMode.DYNAMIC) "eq_mode_dynamic" else "eq_mode_manual"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            !isEnabled -> EqConsolePalette.TextMuted
                            selected -> activeTint
                            else -> EqConsolePalette.TextSecondary
                        }
                    )
                }
            }
        }
    }
}
