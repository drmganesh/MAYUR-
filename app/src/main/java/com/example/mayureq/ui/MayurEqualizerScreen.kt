package com.example.mayureq.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mayureq.MayurEqController
import com.example.mayureq.model.AudioPerformanceSnapshot
import com.example.mayureq.model.MayurEqPreset
import com.example.mayureq.model.MayurEqPresets
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import ui.theme.LocalEditorialColors

enum class MayurEqTab(val label: String) {
    GRAPHIC("Graphic EQ"),
    PARAMETRIC("Parametric"),
    DYNAMICS("Dynamics"),
    PREAMP("Preamp"),
    BALANCE("Balance")
}

/**
 * Completely fresh MAYUR Equalizer interface organized around the 5 real DSP stages:
 * Graphic EQ, Parametric EQ, Dynamics (Compressor, Limiter, Bass & Treble), Preamp, and Balance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MayurEqualizerScreen(
    controller: MayurEqController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    activeSongTitle: String? = null,
    activeSongArtist: String? = null,
    outputDeviceName: String? = null
) {
    val colors = LocalEditorialColors.current
    val config by controller.engine.config.collectAsStateWithLifecycle()
    val session by controller.engine.session.collectAsStateWithLifecycle()
    val customPresets by controller.engine.customPresets.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(MayurEqTab.GRAPHIC) }
    var telemetry by remember { mutableStateOf(AudioPerformanceSnapshot()) }
    var showPresetsSheet by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    // Poll lock-free telemetry at ~12 Hz strictly while this screen is visible
    LaunchedEffect(controller) {
        while (isActive) {
            telemetry = controller.engine.performanceSnapshot()
            delay(85L)
        }
    }

    val resolvedOutputDevice = outputDeviceName?.takeIf { it.isNotBlank() } ?: session.outputRouteName
    val songSummary = remember(activeSongTitle, activeSongArtist) {
        val title = activeSongTitle?.trim().orEmpty()
        val artist = activeSongArtist?.trim().orEmpty()
        when {
            title.isNotEmpty() && artist.isNotEmpty() -> "$title • $artist"
            title.isNotEmpty() -> title
            else -> null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .testTag("mayur_equalizer_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("mayur_eq_back_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Equalizer",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        ui.celebration.NewYear2027SeasonalChip(label = "2027")
                    }
                    if (songSummary != null) {
                        Text(
                            text = songSummary,
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = colors.accentStrong,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("mayur_eq_header_song")
                        )
                    }
                    Text(
                        text = "$resolvedOutputDevice • ${session.activeBackend}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("mayur_eq_header_device")
                    )
                }
                IconButton(
                    onClick = { controller.resetToNeutral() },
                    modifier = Modifier.testTag("mayur_eq_reset_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reset to flat", tint = colors.textSecondary)
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { enabled ->
                        controller.updateConfig { it.copy(enabled = enabled) }
                    },
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag("mayur_eq_master_switch")
                )
            }

            // Preset Strip + Active Preset Chip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { showPresetsSheet = true },
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mayur_eq_presets_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Bookmarks,
                            contentDescription = null,
                            tint = colors.accentStrong,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Preset: ${config.activePresetName}",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    onClick = { showSavePresetDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = colors.accentPill,
                    modifier = Modifier.testTag("mayur_eq_save_preset_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Save,
                            contentDescription = "Save preset",
                            tint = colors.onAccentPill,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Save",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = colors.onAccentPill
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Main scrollable body with persistent live response graph & 5-section tabs
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("mayur_eq_lazy_column"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "response_graph") {
                    FrequencyResponseGraph(
                        config = config,
                        sampleRateHz = session.sampleRateHz,
                        telemetry = telemetry,
                        colors = colors
                    )
                }

                item(key = "eq_tabs") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MayurEqTab.entries.forEach { tab ->
                            FilterChip(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                label = {
                                    Text(
                                        text = tab.label,
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                },
                                modifier = Modifier.testTag("mayur_eq_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                item(key = "active_tab_body") {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "mayur_eq_tab_content"
                    ) { tab ->
                        when (tab) {
                            MayurEqTab.GRAPHIC -> GraphicEqTabContent(
                                config = config,
                                sampleRateHz = session.sampleRateHz,
                                colors = colors,
                                onUpdate = { transform -> controller.updateConfig(transform = transform) }
                            )
                            MayurEqTab.PARAMETRIC -> ParametricEqTabContent(
                                config = config,
                                colors = colors,
                                onUpdate = { transform -> controller.updateConfig(transform = transform) }
                            )
                            MayurEqTab.DYNAMICS -> DynamicsTabContent(
                                config = config,
                                telemetry = telemetry,
                                colors = colors,
                                onUpdate = { transform -> controller.updateConfig(transform = transform) }
                            )
                            MayurEqTab.PREAMP -> PreampTabContent(
                                config = config,
                                telemetry = telemetry,
                                colors = colors,
                                onUpdate = { transform -> controller.updateConfig(transform = transform) }
                            )
                            MayurEqTab.BALANCE -> BalanceTabContent(
                                config = config,
                                colors = colors,
                                onUpdate = { transform -> controller.updateConfig(transform = transform) }
                            )
                        }
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showPresetsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPresetsSheet = false },
            sheetState = sheetState
        ) {
            MayurPresetManagerSheet(
                controller = controller,
                builtIns = remember { MayurEqPresets.builtInPresets() },
                customs = customPresets,
                activePresetName = config.activePresetName,
                colors = colors,
                onApply = { preset ->
                    controller.applyPreset(preset)
                    showPresetsSheet = false
                },
                onRequestSaveNew = {
                    showSavePresetDialog = true
                },
                onDismiss = { showPresetsSheet = false }
            )
        }
    }

    if (showSavePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Save Equalizer Preset", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it.take(32) },
                    label = { Text("Preset name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.saveCustomPreset(presetName)
                        showSavePresetDialog = false
                    },
                    enabled = presetName.trim().isNotEmpty()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancel") }
            }
        )
    }
}
