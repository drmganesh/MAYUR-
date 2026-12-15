package ui.backdrop

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.backdrop.BackdropArtworkStyle
import domain.backdrop.BackdropColorUtils
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropImageScaleMode
import domain.backdrop.BackdropPreset
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropScreenCategory
import domain.backdrop.BackdropScreenId
import domain.backdrop.BackdropStyle
import domain.backdrop.BuiltInBackdropPresets
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors

private enum class BackdropSettingsTab(val label: String) {
    GLOBAL("Global"),
    PER_SCREEN("Per-Screen"),
    PRESETS("Presets")
}

/**
 * Dedicated Settings -> Dynamic Backdrop customization hub.
 *
 * Provides:
 * - Live interactive preview synced to the currently playing track's album art
 * - Global default configuration (never overwrites customized individual screens)
 * - Independent Per-Screen customization with Preview-before-Apply & "Use Global Settings"
 * - Built-in & custom preset management (save, rename, delete, apply to one or multiple screens)
 * - Custom Color & HEX Editor integration
 */
@Composable
fun DynamicBackdropSettingsScreen(
    viewModel: SonoraViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalEditorialColors.current
    val runtimeState by viewModel.dynamicBackdropRuntimeState.collectAsStateWithLifecycle()
    val settings = runtimeState.settings

    var activeTab by remember { mutableStateOf(BackdropSettingsTab.GLOBAL) }
    var editingScreenId by remember { mutableStateOf<BackdropScreenId?>(null) }
    var editingScreenUseGlobal by remember { mutableStateOf(true) }
    var editingScreenDraft by remember { mutableStateOf(BackdropConfiguration.defaultGlobal()) }

    var showColorEditorForGlobal by remember { mutableStateOf(false) }
    var showColorEditorForScreen by remember { mutableStateOf(false) }
    val openBackdropStudio = LocalBackdropStudioLauncher.current
    var showSavePresetDialog by remember { mutableStateOf<BackdropConfiguration?>(null) }
    var presetPendingRename by remember { mutableStateOf<BackdropPreset?>(null) }
    var presetPendingApply by remember { mutableStateOf<BackdropPreset?>(null) }
    var showCopyFromScreenDialog by remember { mutableStateOf(false) }
    var showResetAllDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = editingScreenId != null) {
        editingScreenId = null
    }
    BackHandler(enabled = editingScreenId == null) {
        onBack()
    }

    val previewConfig = remember(editingScreenId, editingScreenUseGlobal, editingScreenDraft, settings.globalConfig) {
        val screen = editingScreenId
        when {
            screen == null -> settings.globalConfig
            editingScreenUseGlobal -> settings.globalConfig
            else -> editingScreenDraft
        }
    }
    val previewTitle = editingScreenId?.let { "${it.displayName} Preview" } ?: "Global Backdrop Preview"
    val activeTrackLabel = remember(runtimeState.activeTrackTitle, runtimeState.activeTrackArtist, runtimeState.hasActualArtwork) {
        val title = runtimeState.activeTrackTitle
        val artist = runtimeState.activeTrackArtist
        if (!title.isNullOrBlank()) {
            val base = if (!artist.isNullOrBlank()) "$title • $artist" else title
            if (runtimeState.hasActualArtwork) "$base • Live Cover" else base
        } else {
            "Play music to preview actual album art live"
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .testTag("dynamic_backdrop_settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        DynamicBackdropLayer(
            screenId = editingScreenId ?: BackdropScreenId.SETTINGS,
            overrideConfig = previewConfig,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = {
                        if (editingScreenId != null) editingScreenId = null else onBack()
                    },
                    shape = CircleShape,
                    color = colors.surface.copy(alpha = 0.86f),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("dynamic_backdrop_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = editingScreenId?.displayName ?: "Dynamic Backdrop",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (editingScreenId != null) {
                            if (editingScreenUseGlobal) "Inheriting Global Defaults" else "Independent Screen Customization"
                        } else {
                            "${settings.customizedScreenCount()} screen(s) customized • Album-Art Reactive"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (editingScreenId == null) {
                    IconButton(
                        onClick = { showResetAllDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dynamic_backdrop_reset_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset all backdrop customization",
                            tint = colors.textPrimary
                        )
                    }
                }
            }

            // Live Interactive Preview Card
            BackdropLivePreviewCard(
                title = previewTitle,
                trackSubtitle = activeTrackLabel,
                config = previewConfig,
                screenId = editingScreenId ?: BackdropScreenId.HOME,
                colors = colors,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // Main Tabs (hidden when drilled into a specific screen editor)
            if (editingScreenId == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BackdropSettingsTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) colors.accentStrong else colors.surface.copy(alpha = 0.85f),
                            border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                            onClick = { activeTab = tab },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("backdrop_tab_${tab.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = tab.label,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (selected) colors.onAccentStrong else colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Body Content
            val targetScreen = editingScreenId
            if (targetScreen != null) {
                // Per-Screen Independent Editor (Preview before Apply)
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "screen_inheritance_toggle") {
                        BackdropSectionCard(colors = colors) {
                            BackdropSwitchItem(
                                title = "Use Global Settings",
                                subtitle = if (targetScreen.parentScreenId != null) {
                                    "Inherit Audio Studio / Global backdrop defaults"
                                } else {
                                    "Follow global Dynamic Backdrop settings automatically"
                                },
                                checked = editingScreenUseGlobal,
                                onCheckedChange = { useGlobal ->
                                    editingScreenUseGlobal = useGlobal
                                    if (!useGlobal) {
                                        editingScreenDraft = settings.resolveSavedConfigForScreen(targetScreen)
                                    }
                                },
                                colors = colors,
                                switchTag = "per_screen_use_global_switch"
                            )
                            if (editingScreenUseGlobal) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        editingScreenUseGlobal = false
                                        editingScreenDraft = settings.resolveSavedConfigForScreen(targetScreen)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentStrong,
                                        contentColor = colors.onAccentStrong
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("per_screen_customize_button")
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Customize This Screen",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { openBackdropStudio(targetScreen) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentStrong,
                                        contentColor = colors.onAccentStrong
                                    ),
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .heightIn(min = 48.dp)
                                        .testTag("per_screen_open_studio_button")
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Customize Backdrop", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { showCopyFromScreenDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, colors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("per_screen_copy_from_screen_button")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Copy Screen", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 1)
                                }
                            }
                        }
                    }

                    if (!editingScreenUseGlobal) {
                        item(key = "screen_config_controls") {
                            BackdropConfigurationControls(
                                config = editingScreenDraft,
                                colors = colors,
                                onConfigChange = { editingScreenDraft = it },
                                onOpenColorEditor = { showColorEditorForScreen = true },
                                onSaveAsPreset = { showSavePresetDialog = editingScreenDraft },
                                testTagPrefix = "screen_editor"
                            )
                        }
                    }
                }

                // Preview & Apply Action Bar for Per-Screen Editor
                Surface(
                    color = colors.surface.copy(alpha = 0.94f),
                    border = BorderStroke(0.75.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.resetScreenBackdropToGlobal(targetScreen)
                                editingScreenId = null
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("per_screen_reset_button")
                        ) {
                            Text(
                                text = "Reset This Screen",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = {
                                if (editingScreenUseGlobal) {
                                    viewModel.resetScreenBackdropToGlobal(targetScreen)
                                } else {
                                    viewModel.setScreenBackdropOverride(targetScreen, editingScreenDraft)
                                }
                                editingScreenId = null
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentStrong,
                                contentColor = colors.onAccentStrong
                            ),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                                .testTag("per_screen_apply_button")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Apply to ${targetScreen.displayName}",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                when (activeTab) {
                    BackdropSettingsTab.GLOBAL -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("backdrop_global_list"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "open_adjustment_studio_cta") {
                                Button(
                                    onClick = { openBackdropStudio(null) },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentStrong,
                                        contentColor = colors.onAccentStrong
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag("dynamic_backdrop_customize_backdrop_button")
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Customize Backdrop Studio",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }
                            }
                            item(key = "global_controls") {
                                BackdropConfigurationControls(
                                    config = settings.globalConfig,
                                    colors = colors,
                                    onConfigChange = { updated ->
                                        viewModel.updateGlobalBackdropConfig { updated }
                                    },
                                    onOpenColorEditor = { showColorEditorForGlobal = true },
                                    onSaveAsPreset = { showSavePresetDialog = settings.globalConfig },
                                    testTagPrefix = "global_backdrop"
                                )
                            }
                            item(key = "global_reset_card") {
                                BackdropSectionCard(colors = colors) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Reset All Backdrop Customization",
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = "Restore default global backdrop and clear all per-screen overrides",
                                                fontFamily = PlusJakartaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        TextButton(
                                            onClick = { showResetAllDialog = true },
                                            modifier = Modifier.testTag("backdrop_reset_all_inline_button")
                                        ) {
                                            Text(
                                                text = "Reset All",
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    BackdropSettingsTab.PER_SCREEN -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("backdrop_per_screen_list"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BackdropScreenCategory.entries.forEach { category ->
                                val screensInCat = BackdropScreenId.entries.filter { it.category == category }
                                item(key = "cat_header_${category.name}") {
                                    Text(
                                        text = category.label.uppercase(),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        letterSpacing = 1.sp,
                                        color = colors.accentStrong,
                                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                    )
                                }
                                items(screensInCat, key = { it.id }) { screenId ->
                                    val isCustomized = settings.isScreenCustomized(screenId)
                                    val resolved = settings.resolveForScreen(screenId)
                                    val statusLabel = when {
                                        !resolved.enabled -> "Off"
                                        isCustomized -> "Custom • ${resolved.activeStyleDisplayName}"
                                        screenId.parentScreenId != null &&
                                            settings.screenOverrides[screenId.parentScreenId]?.useGlobalSettings == false ->
                                            "Audio Studio • ${resolved.activeStyleDisplayName}"
                                        else -> "Global • ${resolved.activeStyleDisplayName}"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = colors.surface.copy(alpha = 0.88f),
                                        border = BorderStroke(
                                            width = if (isCustomized) 1.25.dp else 0.75.dp,
                                            color = if (isCustomized) colors.accentStrong.copy(alpha = 0.7f) else colors.cardBorder
                                        ),
                                        onClick = {
                                            editingScreenId = screenId
                                            editingScreenUseGlobal = !isCustomized
                                            editingScreenDraft = settings.resolveSavedConfigForScreen(screenId)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("per_screen_row_${screenId.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Mini live swatch preview for this screen
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .border(1.dp, colors.cardBorder, RoundedCornerShape(12.dp))
                                            ) {
                                                if (resolved.enabled) {
                                                    DynamicBackdropLayer(
                                                        screenId = screenId,
                                                        overrideConfig = resolved.copy(animationEnabled = false),
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(colors.surfaceTinted),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text("OFF", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = colors.textMuted)
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = screenId.displayName,
                                                    fontFamily = OutfitFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = colors.textPrimary
                                                )
                                                Text(
                                                    text = statusLabel,
                                                    fontFamily = PlusJakartaFontFamily,
                                                    fontSize = 12.sp,
                                                    color = if (isCustomized) colors.accentStrong else colors.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (isCustomized) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = colors.accentPill.copy(alpha = 0.6f)
                                                ) {
                                                    Text(
                                                        text = "Custom",
                                                        fontFamily = PlusJakartaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 10.sp,
                                                        color = colors.onAccentPill,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = "Customize ${screenId.displayName}",
                                                tint = colors.textMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    BackdropSettingsTab.PRESETS -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("backdrop_presets_list"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "create_preset_cta") {
                                OutlinedButton(
                                    onClick = { showSavePresetDialog = settings.globalConfig },
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, colors.accentStrong),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("presets_save_current_button")
                                ) {
                                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = colors.accentStrong)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Save Current Global Backdrop as Preset",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accentStrong
                                    )
                                }
                            }

                            if (settings.customPresets.isNotEmpty()) {
                                item(key = "user_presets_header") {
                                    Text(
                                        text = "YOUR CUSTOM PRESETS (${settings.customPresets.size})",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        letterSpacing = 1.sp,
                                        color = colors.accentStrong,
                                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                    )
                                }
                                items(settings.customPresets, key = { it.id }) { preset ->
                                    BackdropPresetRowCard(
                                        preset = preset,
                                        isActiveGlobal = settings.globalConfig.presetId == preset.id,
                                        colors = colors,
                                        onApplyGlobal = { viewModel.applyBackdropPresetToGlobal(preset) },
                                        onApplyToScreens = { presetPendingApply = preset },
                                        onDuplicate = { viewModel.duplicateBackdropPreset(preset) },
                                        onRename = { presetPendingRename = preset },
                                        onDelete = { viewModel.deleteCustomBackdropPreset(preset.id) }
                                    )
                                }
                            }

                            item(key = "builtin_artistic_presets_header") {
                                Text(
                                    text = "ARTISTIC PRESETS (${BuiltInBackdropPresets.artisticPresets.size})",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.sp,
                                    color = colors.accentStrong,
                                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                )
                            }
                            items(BuiltInBackdropPresets.artisticPresets, key = { it.id }) { preset ->
                                BackdropPresetRowCard(
                                    preset = preset,
                                    isActiveGlobal = settings.globalConfig.presetId == preset.id,
                                    colors = colors,
                                    onApplyGlobal = { viewModel.applyBackdropPresetToGlobal(preset) },
                                    onApplyToScreens = { presetPendingApply = preset },
                                    onDuplicate = { viewModel.duplicateBackdropPreset(preset) },
                                    onRename = null,
                                    onDelete = null
                                )
                            }

                            item(key = "builtin_album_art_presets_header") {
                                Text(
                                    text = "ALBUM-ART PRESETS (${BuiltInBackdropPresets.albumArtPresets.size})",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.sp,
                                    color = colors.accentStrong,
                                    modifier = Modifier.padding(top = 10.dp, start = 4.dp)
                                )
                            }
                            items(BuiltInBackdropPresets.albumArtPresets, key = { it.id }) { preset ->
                                BackdropPresetRowCard(
                                    preset = preset,
                                    isActiveGlobal = settings.globalConfig.presetId == preset.id,
                                    colors = colors,
                                    onApplyGlobal = { viewModel.applyBackdropPresetToGlobal(preset) },
                                    onApplyToScreens = { presetPendingApply = preset },
                                    onDuplicate = { viewModel.duplicateBackdropPreset(preset) },
                                    onRename = null,
                                    onDelete = null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Color Editor Sheet (Global)
    if (showColorEditorForGlobal) {
        BackdropColorEditorSheet(
            initialConfig = settings.globalConfig,
            colors = colors,
            onDismiss = { showColorEditorForGlobal = false },
            onApply = { updated ->
                viewModel.updateGlobalBackdropConfig { updated }
                showColorEditorForGlobal = false
            },
            onSaveAsPreset = { name, cfg ->
                viewModel.saveCustomBackdropPreset(name, cfg)
            }
        )
    }

    // Color Editor Sheet (Per-Screen)
    if (showColorEditorForScreen) {
        BackdropColorEditorSheet(
            initialConfig = editingScreenDraft,
            colors = colors,
            onDismiss = { showColorEditorForScreen = false },
            onApply = { updated ->
                editingScreenDraft = updated
                showColorEditorForScreen = false
            },
            onSaveAsPreset = { name, cfg ->
                viewModel.saveCustomBackdropPreset(name, cfg)
            }
        )
    }

    // Save Custom Preset Dialog
    showSavePresetDialog?.let { configToSave ->
        SaveBackdropPresetDialog(
            title = "Save Backdrop Preset",
            initialName = "",
            confirmLabel = "Save",
            colors = colors,
            onDismiss = { showSavePresetDialog = null },
            onConfirm = { name ->
                viewModel.saveCustomBackdropPreset(name, configToSave)
                showSavePresetDialog = null
            }
        )
    }

    // Rename Custom Preset Dialog
    presetPendingRename?.let { targetPreset ->
        SaveBackdropPresetDialog(
            title = "Rename Preset",
            initialName = targetPreset.name,
            confirmLabel = "Rename",
            colors = colors,
            onDismiss = { presetPendingRename = null },
            onConfirm = { newName ->
                viewModel.renameCustomBackdropPreset(targetPreset.id, newName)
                presetPendingRename = null
            }
        )
    }

    // Apply Preset to Selected Screens Dialog
    presetPendingApply?.let { targetPreset ->
        ApplyPresetToScreensDialog(
            preset = targetPreset,
            colors = colors,
            onDismiss = { presetPendingApply = null },
            onApplyGlobal = { viewModel.applyBackdropPresetToGlobal(targetPreset) },
            onApplyToScreens = { screens ->
                viewModel.applyBackdropPresetToScreens(targetPreset, screens)
            }
        )
    }

    // Copy From Another Screen Dialog (Per-Screen Editor)
    val copyTargetScreen = editingScreenId
    if (showCopyFromScreenDialog && copyTargetScreen != null) {
        CopyScreenSettingsDialog(
            targetScreen = copyTargetScreen,
            settings = settings,
            colors = colors,
            onDismiss = { showCopyFromScreenDialog = false },
            onCopyFrom = { source ->
                editingScreenUseGlobal = false
                editingScreenDraft = settings.resolveForScreen(source)
            }
        )
    }

    // Reset All Confirmation Dialog
    if (showResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    text = "Reset All Backdrop Settings?",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "This restores the default Dynamic Album Art global backdrop and clears all individual screen overrides. Your saved playlists and other app settings stay untouched.",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetAllBackdropCustomization(clearCustomPresets = false)
                        editingScreenId = null
                        showResetAllDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("backdrop_reset_all_confirm_button")
                ) {
                    Text("Reset All", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun BackdropLivePreviewCard(
    title: String,
    trackSubtitle: String,
    config: BackdropConfiguration,
    screenId: BackdropScreenId,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.backgroundBrush)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(22.dp))
            .testTag("backdrop_live_preview_card")
    ) {
        if (config.enabled) {
            DynamicBackdropLayer(
                screenId = screenId,
                overrideConfig = config,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface.copy(alpha = 0.72f)
                ) {
                    Text(
                        text = title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface.copy(alpha = 0.72f)
                ) {
                    Text(
                        text = when {
                            !config.enabled -> "Disabled"
                            else -> buildString {
                                append(config.activeStyleDisplayName)
                                if (config.musicSyncEnabled) append(" • Sync")
                            }
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = colors.accentStrong,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surface.copy(alpha = 0.76f),
                border = BorderStroke(0.75.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = colors.accentStrong,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = trackSubtitle,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BackdropConfigurationControls(
    config: BackdropConfiguration,
    colors: EditorialColors,
    onConfigChange: (BackdropConfiguration) -> Unit,
    onOpenColorEditor: () -> Unit,
    onSaveAsPreset: () -> Unit,
    testTagPrefix: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Core Toggles
        BackdropSectionCard(colors = colors) {
            BackdropSwitchItem(
                title = "Enable Dynamic Backdrop",
                subtitle = "Render dynamic backdrop behind screen UI",
                checked = config.enabled,
                onCheckedChange = { onConfigChange(config.copy(enabled = it)) },
                colors = colors,
                switchTag = "${testTagPrefix}_enabled_switch"
            )
            HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
            BackdropSwitchItem(
                title = "Actual Playing Album Art",
                subtitle = "Display the currently playing song's cover image as the background",
                checked = config.useActualAlbumArtImage,
                onCheckedChange = { enabled ->
                    onConfigChange(config.copy(useActualAlbumArtImage = enabled))
                },
                colors = colors,
                switchTag = "${testTagPrefix}_actual_album_art_switch"
            )
            HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
            BackdropSwitchItem(
                title = "Music-Synchronized Movement",
                subtitle = "OFF by default • Smoothly react to bass, vocals, treble, and musical energy",
                checked = config.musicSyncEnabled,
                onCheckedChange = { syncEnabled ->
                    onConfigChange(
                        config.copy(
                            musicSyncEnabled = syncEnabled,
                            animationEnabled = if (syncEnabled) true else config.animationEnabled
                        )
                    )
                },
                colors = colors,
                switchTag = "${testTagPrefix}_music_sync_switch"
            )
            HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
            BackdropSwitchItem(
                title = "Automatic Album-Art Colors",
                subtitle = "Extract complementary tint & artistic palette from playing cover",
                checked = config.useAlbumArtColors,
                onCheckedChange = { auto ->
                    onConfigChange(
                        config.copy(
                            useAlbumArtColors = auto,
                            presetId = if (auto) BackdropPresetIds.DYNAMIC_ALBUM_ART else BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                switchTag = "${testTagPrefix}_auto_album_art_switch"
            )
        }

        // 2. Actual Album Art Display Styles (7 visual treatments) & Scaling/Crop Behavior
        if (config.useActualAlbumArtImage) {
            BackdropSectionCard(colors = colors) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Artwork Display Style",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = config.artworkStyle.displayName,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.accentStrong
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BackdropArtworkStyle.entries.forEach { artStyle ->
                        val selected = config.artworkStyle == artStyle
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) colors.accentPill.copy(alpha = 0.5f) else colors.surfaceTinted,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 0.75.dp,
                                color = if (selected) colors.accentStrong else colors.cardBorder
                            ),
                            onClick = {
                                onConfigChange(
                                    config.copy(
                                        useActualAlbumArtImage = true,
                                        artworkStyle = artStyle
                                    )
                                )
                            },
                            modifier = Modifier
                                .width(126.dp)
                                .testTag("${testTagPrefix}_artwork_style_${artStyle.id}")
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(0.75.dp, colors.cardBorder, RoundedCornerShape(10.dp))
                                ) {
                                    DynamicBackdropLayer(
                                        screenId = BackdropScreenId.HOME,
                                        overrideConfig = config.copy(
                                            enabled = true,
                                            useActualAlbumArtImage = true,
                                            artworkStyle = artStyle,
                                            animationEnabled = false
                                        ),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = artStyle.displayName,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = artStyle.description,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 10.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Image Scaling & Crop",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BackdropImageScaleMode.entries.forEach { scaleMode ->
                        val selected = config.imageScaleMode == scaleMode
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) colors.accentStrong else colors.surfaceTinted,
                            border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                            onClick = { onConfigChange(config.copy(imageScaleMode = scaleMode)) },
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("${testTagPrefix}_scale_${scaleMode.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = scaleMode.displayName,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp,
                                    color = if (selected) colors.onAccentStrong else colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 2b. Artwork Appearance Sliders (Blur, Opacity, Overlays, Brightness, Saturation, Motion)
            BackdropSectionCard(colors = colors) {
                Text(
                    text = "Artwork Appearance & Overlays",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                LabeledCompactSlider(
                    label = if (config.artworkStyle.usesBlurSlider) "Blur Intensity" else "Blur Intensity (inactive in Full Cover)",
                    valueText = "${(config.blurIntensity * 100).toInt()}%",
                    value = config.blurIntensity,
                    valueRange = 0.0f..1.0f,
                    onValueChange = { onConfigChange(config.copy(blurIntensity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Image Opacity",
                    valueText = "${(config.imageOpacity * 100).toInt()}%",
                    value = config.imageOpacity,
                    valueRange = 0.10f..1.0f,
                    onValueChange = { onConfigChange(config.copy(imageOpacity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Dark Overlay Intensity",
                    valueText = "${(config.darkOverlayIntensity * 100).toInt()}%",
                    value = config.darkOverlayIntensity,
                    valueRange = 0.0f..0.92f,
                    onValueChange = { onConfigChange(config.copy(darkOverlayIntensity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Color Overlay Intensity",
                    valueText = "${(config.colorOverlayIntensity * 100).toInt()}%",
                    value = config.colorOverlayIntensity,
                    valueRange = 0.0f..0.85f,
                    onValueChange = { onConfigChange(config.copy(colorOverlayIntensity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Background Brightness",
                    valueText = "${(config.backgroundBrightness * 100).toInt()}%",
                    value = config.backgroundBrightness,
                    valueRange = 0.35f..1.45f,
                    onValueChange = { onConfigChange(config.copy(backgroundBrightness = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Background Saturation",
                    valueText = "${(config.backgroundSaturation * 100).toInt()}%",
                    value = config.backgroundSaturation,
                    valueRange = 0.0f..1.80f,
                    onValueChange = { onConfigChange(config.copy(backgroundSaturation = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Overall Backdrop Opacity",
                    valueText = "${(config.backgroundOpacity * 100).toInt()}%",
                    value = config.backgroundOpacity,
                    valueRange = 0.15f..1.0f,
                    onValueChange = { onConfigChange(config.copy(backgroundOpacity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Ambient Light Glow",
                    valueText = "${(config.ambientGlowIntensity * 100).toInt()}%",
                    value = config.ambientGlowIntensity,
                    valueRange = 0.0f..1.0f,
                    onValueChange = { onConfigChange(config.copy(ambientGlowIntensity = it)) },
                    colors = colors
                )
                HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                BackdropSwitchItem(
                    title = "Ambient Animation",
                    subtitle = "Subtle light & cover drift in Ambient Cover (pauses in background)",
                    checked = config.animationEnabled,
                    onCheckedChange = { onConfigChange(config.copy(animationEnabled = it)) },
                    colors = colors,
                    switchTag = "${testTagPrefix}_animation_switch"
                )
                if (config.animationEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LabeledCompactSlider(
                        label = "Animation Speed",
                        valueText = String.format("%.1fx", config.animationSpeed),
                        value = config.animationSpeed,
                        valueRange = 0.20f..1.50f,
                        onValueChange = { onConfigChange(config.copy(animationSpeed = it)) },
                        colors = colors
                    )
                }
            }
        }

        // 3. Fallback / Color-Only Backdrop Style Selector (All 9 color styles)
        BackdropSectionCard(colors = colors) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (config.useActualAlbumArtImage) "Fallback Color Style" else "Backdrop Style",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = colors.textPrimary
                )
                Text(
                    text = config.style.displayName,
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = colors.accentStrong
                )
            }
            if (config.useActualAlbumArtImage) {
                Text(
                    text = "Used automatically if a track has no album artwork",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = colors.textSecondary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BackdropStyle.entries.forEach { style ->
                    val selected = config.style == style
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) colors.accentPill.copy(alpha = 0.5f) else colors.surfaceTinted,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 0.75.dp,
                            color = if (selected) colors.accentStrong else colors.cardBorder
                        ),
                        onClick = { onConfigChange(config.copy(style = style)) },
                        modifier = Modifier
                            .width(120.dp)
                            .testTag("${testTagPrefix}_style_${style.id}")
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(0.75.dp, colors.cardBorder, RoundedCornerShape(10.dp))
                            ) {
                                DynamicBackdropLayer(
                                    screenId = BackdropScreenId.HOME,
                                    overrideConfig = config.copy(
                                        enabled = true,
                                        useActualAlbumArtImage = false,
                                        style = style,
                                        animationEnabled = false
                                    ),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = style.displayName,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = style.description,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 10.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 4. Complementary Color Customization & Gradient Direction
        BackdropSectionCard(colors = colors) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Colors & Direction",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (config.useAlbumArtColors) {
                            "Manual colors activate when you edit them"
                        } else {
                            "${BackdropColorUtils.formatHexRgb(config.primaryColorArgb)} • ${BackdropColorUtils.formatHexRgb(config.secondaryColorArgb)}"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(config.primaryColorArgb, config.secondaryColorArgb, config.tertiaryColorArgb).forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(1.dp, colors.cardBorder, CircleShape)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenColorEditor,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.accentStrong),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .testTag("${testTagPrefix}_open_color_editor_button")
                ) {
                    Icon(Icons.Rounded.ColorLens, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Color Picker & HEX",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = colors.accentStrong
                    )
                }
                OutlinedButton(
                    onClick = onSaveAsPreset,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .heightIn(min = 46.dp)
                        .testTag("${testTagPrefix}_save_preset_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save preset", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Gradient Direction",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackdropGradientDirection.entries.forEach { dir ->
                    val selected = config.gradientDirection == dir
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.accentStrong else colors.surfaceTinted,
                        border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                        onClick = { onConfigChange(config.copy(gradientDirection = dir)) },
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = dir.shortLabel,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = if (selected) colors.onAccentStrong else colors.textPrimary
                            )
                        }
                    }
                }
            }
        }

        // 5. Color-Only Intensity & Animation Sliders (when Actual Album Art Image is toggled OFF)
        if (!config.useActualAlbumArtImage) {
            BackdropSectionCard(colors = colors) {
                Text(
                    text = "Intensity & Atmosphere",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                LabeledCompactSlider(
                    label = "Gradient Intensity",
                    valueText = "${(config.gradientIntensity * 100).toInt()}%",
                    value = config.gradientIntensity,
                    valueRange = 0.10f..1.0f,
                    onValueChange = { onConfigChange(config.copy(gradientIntensity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = if (config.style.usesBlurSlider) "Album Art Blur Intensity" else "Blur Intensity (Blurred Cover)",
                    valueText = "${(config.blurIntensity * 100).toInt()}%",
                    value = config.blurIntensity,
                    valueRange = 0.0f..1.0f,
                    onValueChange = { onConfigChange(config.copy(blurIntensity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Background Opacity",
                    valueText = "${(config.backgroundOpacity * 100).toInt()}%",
                    value = config.backgroundOpacity,
                    valueRange = 0.15f..1.0f,
                    onValueChange = { onConfigChange(config.copy(backgroundOpacity = it)) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Ambient Glow Intensity",
                    valueText = "${(config.ambientGlowIntensity * 100).toInt()}%",
                    value = config.ambientGlowIntensity,
                    valueRange = 0.0f..1.0f,
                    onValueChange = { onConfigChange(config.copy(ambientGlowIntensity = it)) },
                    colors = colors
                )
                HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                BackdropSwitchItem(
                    title = "Ambient Motion Animation",
                    subtitle = "Subtle drifting movement (pauses in background & reduced motion)",
                    checked = config.animationEnabled,
                    onCheckedChange = { onConfigChange(config.copy(animationEnabled = it)) },
                    colors = colors,
                    switchTag = "${testTagPrefix}_animation_switch"
                )
                if (config.animationEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LabeledCompactSlider(
                        label = "Animation Speed",
                        valueText = String.format("%.1fx", config.animationSpeed),
                        value = config.animationSpeed,
                        valueRange = 0.20f..1.50f,
                        onValueChange = { onConfigChange(config.copy(animationSpeed = it)) },
                        colors = colors
                    )
                }
            }
        }
    }
}

@Composable
private fun BackdropPresetRowCard(
    preset: BackdropPreset,
    isActiveGlobal: Boolean,
    colors: EditorialColors,
    onApplyGlobal: () -> Unit,
    onApplyToScreens: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface.copy(alpha = 0.88f),
        border = BorderStroke(
            width = if (isActiveGlobal) 1.5.dp else 0.75.dp,
            color = if (isActiveGlobal) colors.accentStrong else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backdrop_preset_${preset.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(0.75.dp, colors.cardBorder, RoundedCornerShape(12.dp))
                ) {
                    DynamicBackdropLayer(
                        screenId = BackdropScreenId.HOME,
                        overrideConfig = preset.config.copy(enabled = true, animationEnabled = false),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preset.name,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${preset.config.activeStyleDisplayName} • ${
                            when {
                                preset.config.useActualAlbumArtImage -> "Actual Album Art"
                                preset.config.useAlbumArtColors -> "Album-Art Colors"
                                else -> "Custom Palette"
                            }
                        }",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDuplicate, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate preset", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                if (onRename != null) {
                    IconButton(onClick = onRename, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename preset", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete preset", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onApplyGlobal,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isActiveGlobal) colors.accentPill else colors.accentStrong,
                        contentColor = if (isActiveGlobal) colors.onAccentPill else colors.onAccentStrong
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                ) {
                    Text(
                        text = if (isActiveGlobal) "Active Global" else "Apply Global",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                OutlinedButton(
                    onClick = onApplyToScreens,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.cardBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                ) {
                    Text(
                        text = "Apply to Screens…",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun BackdropSectionCard(
    colors: EditorialColors,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface.copy(alpha = 0.88f),
        border = BorderStroke(0.75.dp, colors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
private fun BackdropSwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: EditorialColors,
    switchTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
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
                fontSize = 11.5.sp,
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
            modifier = Modifier.testTag(switchTag)
        )
    }
}
