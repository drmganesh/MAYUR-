package ui.backdrop

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.backdrop.ArtisticBackdropStyle
import domain.backdrop.BackdropCombinationMode
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropCropMode
import domain.backdrop.BackdropPreset
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropScreenId
import domain.backdrop.DynamicBackdropRuntimeState
import domain.backdrop.MusicReactiveModulation
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors
import java.util.Locale

/**
 * MAYUR Advanced Album Art Backdrop Adjustment Studio.
 *
 * Accessible from:
 * - Settings -> Dynamic Backdrop -> Customize Backdrop
 * - Dynamic Backdrop hub & supported screen quick-customize actions
 *
 * Keeps the actual playing album art as the real background image and provides
 * live gesture-interactive preview, Before/After comparison, representative UI surface
 * readability preview, per-screen profile targeting, and all 8 adjustment categories.
 */
@Composable
fun BackdropAdjustmentStudioScreen(
    viewModel: SonoraViewModel,
    initialScreenId: BackdropScreenId? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val runtimeState by viewModel.dynamicBackdropRuntimeState.collectAsStateWithLifecycle()
    BackdropAdjustmentStudioContent(
        runtimeState = runtimeState,
        initialScreenId = initialScreenId,
        onApplyGlobal = { cfg -> viewModel.updateGlobalBackdropConfig { cfg } },
        onApplyScreen = { screen, cfg -> viewModel.setScreenBackdropOverride(screen, cfg) },
        onResetScreenToGlobal = { screen -> viewModel.resetScreenBackdropToGlobal(screen) },
        onSaveCustomPreset = { name, cfg -> viewModel.saveCustomBackdropPreset(name, cfg) },
        onDuplicatePreset = { preset -> viewModel.duplicateBackdropPreset(preset) },
        onRenamePreset = { id, name -> viewModel.renameCustomBackdropPreset(id, name) },
        onDeletePreset = { id -> viewModel.deleteCustomBackdropPreset(id) },
        onApplyPresetGlobally = { preset -> viewModel.applyBackdropPresetToGlobal(preset) },
        onStudioMusicSyncPreviewChanged = { active -> viewModel.setBackdropStudioMusicSyncPreview(active) },
        onClose = onClose,
        modifier = modifier
    )
}

/**
 * Pure state-driven Studio content composable (also directly testable in Compose/Robolectric tests).
 */
@Composable
fun BackdropAdjustmentStudioContent(
    runtimeState: DynamicBackdropRuntimeState,
    initialScreenId: BackdropScreenId?,
    onApplyGlobal: (BackdropConfiguration) -> Unit,
    onApplyScreen: (BackdropScreenId, BackdropConfiguration) -> Unit,
    onResetScreenToGlobal: (BackdropScreenId) -> Unit,
    onSaveCustomPreset: (String, BackdropConfiguration) -> Unit,
    onDuplicatePreset: (BackdropPreset) -> Unit,
    onRenamePreset: (String, String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onApplyPresetGlobally: (BackdropPreset) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onStudioMusicSyncPreviewChanged: (Boolean) -> Unit = {}
) {
    val colors = LocalEditorialColors.current
    val settings = runtimeState.settings
    val liveModulation by LocalBackdropMusicReactiveState.current.collectAsStateWithLifecycle()

    var targetScreen by remember(initialScreenId) { mutableStateOf(initialScreenId) }
    var useGlobalForScreen by remember(initialScreenId) {
        mutableStateOf(initialScreenId != null && !settings.isScreenCustomized(initialScreenId))
    }

    fun savedConfigFor(screen: BackdropScreenId?): BackdropConfiguration =
        if (screen == null) settings.globalConfig else settings.resolveSavedConfigForScreen(screen)

    var originalConfig by remember(initialScreenId) {
        mutableStateOf(savedConfigFor(initialScreenId).copy(enabled = true))
    }
    var draftConfig by remember(initialScreenId) {
        mutableStateOf(savedConfigFor(initialScreenId).copy(enabled = true))
    }

    var activeCategory by remember { mutableStateOf(BackdropStudioCategory.ARTISTIC) }
    var showBeforePreview by remember { mutableStateOf(false) }
    var showSampleUiOverlay by remember { mutableStateOf(true) }
    var compareStylesEnabled by remember { mutableStateOf(false) }
    var compareStyleIndex by remember { mutableStateOf(1) }

    var showTargetPickerDialog by remember { mutableStateOf(false) }
    var showCopyFromScreenDialog by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetToRename by remember { mutableStateOf<BackdropPreset?>(null) }
    var pickingOverlayPrimaryColor by remember { mutableStateOf(false) }
    var pickingOverlaySecondaryColor by remember { mutableStateOf(false) }

    DisposableEffect(draftConfig.musicSyncEnabled) {
        onStudioMusicSyncPreviewChanged(draftConfig.musicSyncEnabled)
        onDispose {
            onStudioMusicSyncPreviewChanged(false)
        }
    }

    BackHandler(onBack = onClose)

    fun switchTarget(newScreen: BackdropScreenId?) {
        targetScreen = newScreen
        useGlobalForScreen = newScreen != null && !settings.isScreenCustomized(newScreen)
        val loaded = savedConfigFor(newScreen).copy(enabled = true)
        originalConfig = loaded
        draftConfig = loaded
        showBeforePreview = false
    }

    val effectivePreviewConfig = when {
        showBeforePreview -> originalConfig
        targetScreen != null && useGlobalForScreen -> settings.globalConfig.copy(enabled = true)
        else -> draftConfig
    }
    val compareArtisticStyle = ArtisticBackdropStyle.entries[
        compareStyleIndex.mod(ArtisticBackdropStyle.entries.size)
    ]

    val activeScreenId = targetScreen ?: BackdropScreenId.MUSIC_PLAYER
    val targetDisplayName = targetScreen?.displayName ?: "Global Backdrop"

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .testTag("backdrop_adjustment_studio_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Studio Header
            StudioTopBar(
                targetLabel = targetDisplayName,
                isPerScreen = targetScreen != null,
                showBefore = showBeforePreview,
                onCancel = onClose,
                onPickTarget = { showTargetPickerDialog = true },
                onCopyFromScreen = { showCopyFromScreenDialog = true },
                onToggleBefore = { showBeforePreview = !showBeforePreview },
                onApply = {
                    val screen = targetScreen
                    if (screen == null) {
                        onApplyGlobal(draftConfig.sanitized())
                    } else if (useGlobalForScreen) {
                        onResetScreenToGlobal(screen)
                    } else {
                        onApplyScreen(screen, draftConfig.sanitized())
                    }
                    onClose()
                },
                colors = colors
            )

            // Responsive Body: Side-by-side on tablets/landscape, Vertical split on phones
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWide = maxWidth >= 720.dp
                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        StudioLivePreviewStage(
                            screenId = activeScreenId,
                            config = effectivePreviewConfig,
                            runtimeState = runtimeState,
                            liveModulation = liveModulation,
                            isBeforeMode = showBeforePreview,
                            compareStylesEnabled = compareStylesEnabled && !showBeforePreview,
                            compareStyle = compareArtisticStyle,
                            onToggleCompareStyles = { compareStylesEnabled = !compareStylesEnabled },
                            onCycleCompareStyle = { compareStyleIndex += 1 },
                            showSampleUi = showSampleUiOverlay,
                            showCropGrid = draftConfig.showCropGrid ||
                                (activeCategory == BackdropStudioCategory.CROP && !showBeforePreview),
                            gesturesEnabled = !showBeforePreview && !(targetScreen != null && useGlobalForScreen),
                            onToggleSampleUi = { showSampleUiOverlay = !showSampleUiOverlay },
                            onToggleGrid = { draftConfig = draftConfig.copy(showCropGrid = !draftConfig.showCropGrid) },
                            onGestureTransform = { zoomDelta, panXFraction, panYFraction ->
                                draftConfig = draftConfig.copy(
                                    imageScale = (draftConfig.imageScale * zoomDelta).coerceIn(0.50f, 3.50f),
                                    offsetXFraction = (draftConfig.offsetXFraction + panXFraction).coerceIn(-0.50f, 0.50f),
                                    offsetYFraction = (draftConfig.offsetYFraction + panYFraction).coerceIn(-0.50f, 0.50f),
                                    presetId = BackdropPresetIds.CUSTOM
                                )
                            },
                            onDoubleTapReset = {
                                draftConfig = draftConfig.copy(
                                    imageScale = 1.0f,
                                    offsetXFraction = 0.0f,
                                    offsetYFraction = 0.0f,
                                    horizontalPosition = 0.5f,
                                    verticalPosition = 0.5f
                                )
                            },
                            colors = colors,
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                        )
                        StudioControlsColumn(
                            targetScreen = targetScreen,
                            useGlobalForScreen = useGlobalForScreen,
                            onUseGlobalChange = { useGlobal ->
                                useGlobalForScreen = useGlobal
                                if (!useGlobal && targetScreen != null) {
                                    draftConfig = settings.resolveSavedConfigForScreen(targetScreen!!)
                                        .copy(enabled = true)
                                }
                            },
                            onResetThisScreen = {
                                targetScreen?.let { screen ->
                                    onResetScreenToGlobal(screen)
                                    useGlobalForScreen = true
                                    draftConfig = settings.globalConfig.copy(enabled = true)
                                }
                            },
                            onOpenCopyDialog = { showCopyFromScreenDialog = true },
                            activeCategory = activeCategory,
                            onSelectCategory = { activeCategory = it },
                            draftConfig = draftConfig,
                            palette = runtimeState.resolvePaletteFor(draftConfig),
                            liveModulation = liveModulation,
                            onDraftChange = {
                                if (targetScreen != null && useGlobalForScreen) useGlobalForScreen = false
                                draftConfig = it
                            },
                            customPresets = settings.customPresets,
                            onApplyPresetToDraft = { preset ->
                                if (targetScreen != null) useGlobalForScreen = false
                                draftConfig = preset.config.copy(enabled = true)
                            },
                            onApplyPresetGlobally = onApplyPresetGlobally,
                            onSaveAsCustomPreset = { showSavePresetDialog = true },
                            onDuplicatePreset = onDuplicatePreset,
                            onRenamePreset = { presetToRename = it },
                            onDeletePreset = { onDeletePreset(it.id) },
                            onPickPrimaryOverlayColor = { pickingOverlayPrimaryColor = true },
                            onPickSecondaryOverlayColor = { pickingOverlaySecondaryColor = true },
                            colors = colors,
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    val previewHeight = (maxHeight * 0.36f).coerceIn(176.dp, 268.dp)
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        StudioLivePreviewStage(
                            screenId = activeScreenId,
                            config = effectivePreviewConfig,
                            runtimeState = runtimeState,
                            liveModulation = liveModulation,
                            isBeforeMode = showBeforePreview,
                            compareStylesEnabled = compareStylesEnabled && !showBeforePreview,
                            compareStyle = compareArtisticStyle,
                            onToggleCompareStyles = { compareStylesEnabled = !compareStylesEnabled },
                            onCycleCompareStyle = { compareStyleIndex += 1 },
                            showSampleUi = showSampleUiOverlay,
                            showCropGrid = draftConfig.showCropGrid ||
                                (activeCategory == BackdropStudioCategory.CROP && !showBeforePreview),
                            gesturesEnabled = !showBeforePreview && !(targetScreen != null && useGlobalForScreen),
                            onToggleSampleUi = { showSampleUiOverlay = !showSampleUiOverlay },
                            onToggleGrid = { draftConfig = draftConfig.copy(showCropGrid = !draftConfig.showCropGrid) },
                            onGestureTransform = { zoomDelta, panXFraction, panYFraction ->
                                draftConfig = draftConfig.copy(
                                    imageScale = (draftConfig.imageScale * zoomDelta).coerceIn(0.50f, 3.50f),
                                    offsetXFraction = (draftConfig.offsetXFraction + panXFraction).coerceIn(-0.50f, 0.50f),
                                    offsetYFraction = (draftConfig.offsetYFraction + panYFraction).coerceIn(-0.50f, 0.50f),
                                    presetId = BackdropPresetIds.CUSTOM
                                )
                            },
                            onDoubleTapReset = {
                                draftConfig = draftConfig.copy(
                                    imageScale = 1.0f,
                                    offsetXFraction = 0.0f,
                                    offsetYFraction = 0.0f,
                                    horizontalPosition = 0.5f,
                                    verticalPosition = 0.5f
                                )
                            },
                            colors = colors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(previewHeight)
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                        StudioControlsColumn(
                            targetScreen = targetScreen,
                            useGlobalForScreen = useGlobalForScreen,
                            onUseGlobalChange = { useGlobal ->
                                useGlobalForScreen = useGlobal
                                if (!useGlobal && targetScreen != null) {
                                    draftConfig = settings.resolveSavedConfigForScreen(targetScreen!!)
                                        .copy(enabled = true)
                                }
                            },
                            onResetThisScreen = {
                                targetScreen?.let { screen ->
                                    onResetScreenToGlobal(screen)
                                    useGlobalForScreen = true
                                    draftConfig = settings.globalConfig.copy(enabled = true)
                                }
                            },
                            onOpenCopyDialog = { showCopyFromScreenDialog = true },
                            activeCategory = activeCategory,
                            onSelectCategory = { activeCategory = it },
                            draftConfig = draftConfig,
                            palette = runtimeState.resolvePaletteFor(draftConfig),
                            liveModulation = liveModulation,
                            onDraftChange = {
                                if (targetScreen != null && useGlobalForScreen) useGlobalForScreen = false
                                draftConfig = it
                            },
                            customPresets = settings.customPresets,
                            onApplyPresetToDraft = { preset ->
                                if (targetScreen != null) useGlobalForScreen = false
                                draftConfig = preset.config.copy(enabled = true)
                            },
                            onApplyPresetGlobally = onApplyPresetGlobally,
                            onSaveAsCustomPreset = { showSavePresetDialog = true },
                            onDuplicatePreset = onDuplicatePreset,
                            onRenamePreset = { presetToRename = it },
                            onDeletePreset = { onDeletePreset(it.id) },
                            onPickPrimaryOverlayColor = { pickingOverlayPrimaryColor = true },
                            onPickSecondaryOverlayColor = { pickingOverlaySecondaryColor = true },
                            colors = colors,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }
            }

            // Bottom Action Bar (Save Preset / Cancel / Apply)
            Surface(
                color = colors.surface.copy(alpha = 0.95f),
                border = BorderStroke(0.75.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showSavePresetDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.cardBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("studio_bottom_save_preset_button")
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Preset", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = colors.textPrimary)
                    }
                    OutlinedButton(
                        onClick = onClose,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.cardBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(0.85f)
                            .heightIn(min = 48.dp)
                            .testTag("studio_cancel_button")
                    ) {
                        Text("Cancel", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colors.textPrimary)
                    }
                    Button(
                        onClick = {
                            val screen = targetScreen
                            if (screen == null) {
                                onApplyGlobal(draftConfig.sanitized())
                            } else if (useGlobalForScreen) {
                                onResetScreenToGlobal(screen)
                            } else {
                                onApplyScreen(screen, draftConfig.sanitized())
                            }
                            onClose()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentStrong,
                            contentColor = colors.onAccentStrong
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 48.dp)
                            .testTag("studio_apply_button")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (targetScreen == null) "Apply Global" else "Apply",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    if (showTargetPickerDialog) {
        StudioTargetPickerDialog(
            currentTarget = targetScreen,
            settings = settings,
            colors = colors,
            onDismiss = { showTargetPickerDialog = false },
            onSelect = { chosen ->
                switchTarget(chosen)
                showTargetPickerDialog = false
            }
        )
    }

    val currentTargetScreen = targetScreen
    if (showCopyFromScreenDialog && currentTargetScreen != null) {
        CopyScreenSettingsDialog(
            targetScreen = currentTargetScreen,
            settings = settings,
            colors = colors,
            onDismiss = { showCopyFromScreenDialog = false },
            onCopyFrom = { source ->
                useGlobalForScreen = false
                draftConfig = settings.resolveSavedConfigForScreen(source).copy(enabled = true)
            }
        )
    }

    if (showSavePresetDialog) {
        SaveBackdropPresetDialog(
            title = "Save Custom Studio Preset",
            initialName = "",
            confirmLabel = "Save",
            colors = colors,
            onDismiss = { showSavePresetDialog = false },
            onConfirm = { name ->
                onSaveCustomPreset(name, draftConfig.sanitized())
                showSavePresetDialog = false
            }
        )
    }

    presetToRename?.let { target ->
        SaveBackdropPresetDialog(
            title = "Rename Preset",
            initialName = target.name,
            confirmLabel = "Rename",
            colors = colors,
            onDismiss = { presetToRename = null },
            onConfirm = { newName ->
                onRenamePreset(target.id, newName)
                presetToRename = null
            }
        )
    }

    if (pickingOverlayPrimaryColor) {
        OverlayColorPickerDialog(
            title = "Overlay Primary Color",
            initialArgb = draftConfig.overlayColorArgb,
            colors = colors,
            onDismiss = { pickingOverlayPrimaryColor = false },
            onConfirm = { argb ->
                draftConfig = draftConfig.copy(overlayColorArgb = argb, presetId = BackdropPresetIds.CUSTOM)
                pickingOverlayPrimaryColor = false
            }
        )
    }

    if (pickingOverlaySecondaryColor) {
        OverlayColorPickerDialog(
            title = "Overlay Secondary Color",
            initialArgb = draftConfig.overlaySecondaryColorArgb,
            colors = colors,
            onDismiss = { pickingOverlaySecondaryColor = false },
            onConfirm = { argb ->
                draftConfig = draftConfig.copy(overlaySecondaryColorArgb = argb, presetId = BackdropPresetIds.CUSTOM)
                pickingOverlaySecondaryColor = false
            }
        )
    }
}

@Composable
private fun StudioTopBar(
    targetLabel: String,
    isPerScreen: Boolean,
    showBefore: Boolean,
    onCancel: () -> Unit,
    onPickTarget: () -> Unit,
    onCopyFromScreen: () -> Unit,
    onToggleBefore: () -> Unit,
    onApply: () -> Unit,
    colors: EditorialColors
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(
            onClick = onCancel,
            modifier = Modifier
                .size(48.dp)
                .testTag("studio_close_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close Backdrop Studio",
                tint = colors.textPrimary
            )
        }

        Surface(
            onClick = onPickTarget,
            shape = RoundedCornerShape(14.dp),
            color = colors.surface.copy(alpha = 0.86f),
            border = BorderStroke(0.75.dp, colors.cardBorder),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("studio_target_picker_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backdrop Studio",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accentStrong,
                        maxLines = 1
                    )
                    Text(
                        text = targetLabel,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "Switch target screen",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (isPerScreen) {
            IconButton(
                onClick = onCopyFromScreen,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("studio_copy_screen_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy settings from another screen",
                    tint = colors.textPrimary
                )
            }
        }

        Surface(
            onClick = onToggleBefore,
            shape = RoundedCornerShape(12.dp),
            color = if (showBefore) colors.accentStrong else colors.surface.copy(alpha = 0.86f),
            border = BorderStroke(0.75.dp, if (showBefore) colors.accentStrong else colors.cardBorder),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("studio_before_after_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Compare,
                    contentDescription = "Toggle Before and After preview",
                    tint = if (showBefore) colors.onAccentStrong else colors.textPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (showBefore) "Before" else "After",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (showBefore) colors.onAccentStrong else colors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun StudioLivePreviewStage(
    screenId: BackdropScreenId,
    config: BackdropConfiguration,
    runtimeState: DynamicBackdropRuntimeState,
    liveModulation: MusicReactiveModulation,
    isBeforeMode: Boolean,
    compareStylesEnabled: Boolean,
    compareStyle: ArtisticBackdropStyle,
    onToggleCompareStyles: () -> Unit,
    onCycleCompareStyle: () -> Unit,
    showSampleUi: Boolean,
    showCropGrid: Boolean,
    gesturesEnabled: Boolean,
    onToggleSampleUi: () -> Unit,
    onToggleGrid: () -> Unit,
    onGestureTransform: (zoomDelta: Float, panXFraction: Float, panYFraction: Float) -> Unit,
    onDoubleTapReset: () -> Unit,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    val latestOnTransform by rememberUpdatedState(onGestureTransform)
    val latestOnDoubleTap by rememberUpdatedState(onDoubleTapReset)
    val latestGesturesEnabled by rememberUpdatedState(gesturesEnabled)
    val palette = runtimeState.resolvePaletteFor(config)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(colors.backgroundBrush)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(24.dp))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (!latestGesturesEnabled) return@detectTransformGestures
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    if (zoom != 1f || pan != Offset.Zero) {
                        latestOnTransform(zoom, pan.x / w, pan.y / h)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (latestGesturesEnabled) {
                            latestOnDoubleTap()
                        }
                    }
                )
            }
            .testTag("studio_live_preview_stage")
    ) {
        if (compareStylesEnabled) {
            // Split live comparison: current draft style on left vs alternate artistic style on right
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    DynamicBackdropLayer(
                        screenId = screenId,
                        overrideConfig = config.copy(enabled = true),
                        overrideModulation = liveModulation,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.65f))
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(onClick = onCycleCompareStyle)
                        .testTag("studio_compare_right_pane")
                ) {
                    DynamicBackdropLayer(
                        screenId = screenId,
                        overrideConfig = config.copy(
                            enabled = true,
                            combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                            artisticStyle = compareStyle
                        ),
                        overrideModulation = liveModulation,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xB80E1016),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "Tap: ${compareStyle.shortLabel}",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        } else {
            // Exact shared rendering pipeline as live MAYUR screens
            DynamicBackdropLayer(
                screenId = screenId,
                overrideConfig = config.copy(enabled = true),
                overrideModulation = liveModulation,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Optional Rule-of-Thirds + Custom Crop Boundary Grid
        if (showCropGrid) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("studio_crop_grid_overlay")
            ) {
                val w = size.width
                val h = size.height
                val gridColor = Color.White.copy(alpha = 0.34f)
                drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.2f)
                drawLine(gridColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1.2f)
                drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.2f)
                drawLine(gridColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1.2f)
                if (config.cropMode == BackdropCropMode.CUSTOM_CROP) {
                    val frameW = w * config.cropWidthFraction.coerceIn(0.25f, 1f)
                    val frameH = h * config.cropHeightFraction.coerceIn(0.25f, 1f)
                    val left = (w - frameW) * config.horizontalPosition.coerceIn(0f, 1f)
                    val top = (h - frameH) * config.verticalPosition.coerceIn(0f, 1f)
                    drawRect(
                        color = Color.White.copy(alpha = 0.82f),
                        topLeft = Offset(left, top),
                        size = Size(frameW, frameH),
                        style = Stroke(width = 2.5f)
                    )
                }
            }
        }

        // Top Preview Status, Extracted Palette Swatches & Utility Pills
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isBeforeMode) Color(0xCC11131A) else colors.surface.copy(alpha = 0.80f)
                ) {
                    Text(
                        text = if (isBeforeMode) {
                            "BEFORE • Saved"
                        } else {
                            buildString {
                                append(config.activeStyleDisplayName)
                                if (config.musicSyncEnabled) append(" • Sync")
                            }
                        },
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (isBeforeMode) Color.White else colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        onClick = onToggleCompareStyles,
                        shape = CircleShape,
                        color = if (compareStylesEnabled) colors.accentStrong else colors.surface.copy(alpha = 0.76f),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("studio_compare_styles_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ViewColumn,
                                contentDescription = "Compare artistic styles side by side",
                                tint = if (compareStylesEnabled) colors.onAccentStrong else colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onToggleGrid,
                        shape = CircleShape,
                        color = if (showCropGrid) colors.accentStrong else colors.surface.copy(alpha = 0.76f),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("studio_preview_grid_toggle")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GridOn,
                                contentDescription = "Toggle crop grid",
                                tint = if (showCropGrid) colors.onAccentStrong else colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onToggleSampleUi,
                        shape = CircleShape,
                        color = if (showSampleUi) colors.accentStrong else colors.surface.copy(alpha = 0.76f),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("studio_preview_sample_ui_toggle")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (showSampleUi) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "Toggle representative UI preview",
                                tint = if (showSampleUi) colors.onAccentStrong else colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Extracted Album-Art Palette Swatches
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.surface.copy(alpha = 0.74f),
                modifier = Modifier.testTag("studio_palette_swatch_strip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Palette",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                    listOf(
                        palette.dominant,
                        palette.secondary,
                        palette.complementary,
                        palette.highlight,
                        palette.deepBase
                    ).forEach { swatchColor ->
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(0.75.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                        )
                    }
                }
            }
        }

        // Representative UI Surface Overlay so users judge real readability
        if (showSampleUi) {
            val title = runtimeState.activeTrackTitle?.takeIf { it.isNotBlank() } ?: "Currently Playing Track"
            val artist = runtimeState.activeTrackArtist?.takeIf { it.isNotBlank() }
                ?: if (runtimeState.hasActualArtwork) "Actual Playing Album Art" else "Play a song to preview live cover"
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface.copy(alpha = 0.72f),
                border = BorderStroke(0.75.dp, colors.cardBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .testTag("studio_representative_ui_surface")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentStrong.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = colors.accentStrong,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$artist • Readability Check",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioControlsColumn(
    targetScreen: BackdropScreenId?,
    useGlobalForScreen: Boolean,
    onUseGlobalChange: (Boolean) -> Unit,
    onResetThisScreen: () -> Unit,
    onOpenCopyDialog: () -> Unit,
    activeCategory: BackdropStudioCategory,
    onSelectCategory: (BackdropStudioCategory) -> Unit,
    draftConfig: BackdropConfiguration,
    palette: domain.backdrop.ExtractedBackdropPalette,
    liveModulation: MusicReactiveModulation,
    onDraftChange: (BackdropConfiguration) -> Unit,
    customPresets: List<BackdropPreset>,
    onApplyPresetToDraft: (BackdropPreset) -> Unit,
    onApplyPresetGlobally: (BackdropPreset) -> Unit,
    onSaveAsCustomPreset: () -> Unit,
    onDuplicatePreset: (BackdropPreset) -> Unit,
    onRenamePreset: (BackdropPreset) -> Unit,
    onDeletePreset: (BackdropPreset) -> Unit,
    onPickPrimaryOverlayColor: () -> Unit,
    onPickSecondaryOverlayColor: () -> Unit,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // Horizontal Category Selector Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BackdropStudioCategory.entries.forEach { category ->
                val selected = category == activeCategory
                Surface(
                    onClick = { onSelectCategory(category) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) colors.accentStrong else colors.surface.copy(alpha = 0.86f),
                    border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("studio_category_${category.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = null,
                            tint = if (selected) colors.onAccentStrong else colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = category.label,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = if (selected) colors.onAccentStrong else colors.textPrimary
                        )
                    }
                }
            }
        }

        // Scrollable Adjustment Content (resets to top cleanly on category switch)
        val controlsListState = rememberLazyListState()
        LaunchedEffect(activeCategory) {
            controlsListState.scrollToItem(0)
        }
        LazyColumn(
            state = controlsListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("studio_controls_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (targetScreen != null) {
                item(key = "per_screen_profile_card") {
                    StudioSectionCard(colors = colors) {
                        StudioToggleRow(
                            title = "Use Global Settings",
                            subtitle = "Inherit global backdrop settings for ${targetScreen.displayName}",
                            checked = useGlobalForScreen,
                            onCheckedChange = onUseGlobalChange,
                            colors = colors,
                            testTag = "studio_use_global_switch"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenCopyDialog,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, colors.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("studio_copy_from_screen_inline_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = colors.accentStrong, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Screen", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colors.textPrimary)
                            }
                            OutlinedButton(
                                onClick = onResetThisScreen,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, colors.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("studio_reset_this_screen_button")
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reset Screen", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colors.textPrimary)
                            }
                        }
                    }
                }
            }

            if (targetScreen == null || !useGlobalForScreen) {
                item(key = "active_category_${activeCategory.id}") {
                    when (activeCategory) {
                        BackdropStudioCategory.ARTISTIC -> ArtisticCategoryControls(
                            config = draftConfig,
                            palette = palette,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                        BackdropStudioCategory.MUSIC_SYNC -> MusicSyncCategoryControls(
                            config = draftConfig,
                            liveModulation = liveModulation,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                        BackdropStudioCategory.CROP -> CropCategoryControls(
                            config = draftConfig,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                        BackdropStudioCategory.BLUR -> BlurCategoryControls(
                            config = draftConfig,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                        BackdropStudioCategory.FADE -> FadeCategoryControls(
                            config = draftConfig,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                        BackdropStudioCategory.COLOR -> ColorCategoryControls(
                            config = draftConfig,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                        BackdropStudioCategory.OVERLAY -> OverlayCategoryControls(
                            config = draftConfig,
                            onConfigChange = onDraftChange,
                            onPickPrimaryOverlayColor = onPickPrimaryOverlayColor,
                            onPickSecondaryOverlayColor = onPickSecondaryOverlayColor,
                            colors = colors
                        )
                        BackdropStudioCategory.AMBIENT -> AmbientCategoryControls(
                            config = draftConfig,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                        BackdropStudioCategory.PRESETS -> PresetsCategoryControls(
                            currentConfig = draftConfig,
                            customPresets = customPresets,
                            onApplyPresetToDraft = onApplyPresetToDraft,
                            onApplyPresetGlobally = onApplyPresetGlobally,
                            onSaveAsCustomPreset = onSaveAsCustomPreset,
                            onDuplicatePreset = onDuplicatePreset,
                            onRenamePreset = onRenamePreset,
                            onDeletePreset = onDeletePreset,
                            onRestoreDefault = { onDraftChange(BackdropConfiguration.defaultGlobal().copy(enabled = true)) },
                            colors = colors
                        )
                        BackdropStudioCategory.ADVANCED -> AdvancedCategoryControls(
                            config = draftConfig,
                            onConfigChange = onDraftChange,
                            colors = colors
                        )
                    }
                }
            } else {
                item(key = "customize_this_screen_cta") {
                    StudioSectionCard(colors = colors) {
                        StudioSectionTitle(
                            title = "${targetScreen.displayName} Follows Global Backdrop",
                            subtitle = "Turn on independent customization to tailor crop, blur, fade, colors, overlays, and ambient effects exclusively for this screen.",
                            colors = colors
                        )
                        Button(
                            onClick = { onUseGlobalChange(false) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentStrong,
                                contentColor = colors.onAccentStrong
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("studio_customize_this_screen_button")
                        ) {
                            Text(
                                text = "Customize ${targetScreen.displayName}",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTargetPickerDialog(
    currentTarget: BackdropScreenId?,
    settings: domain.backdrop.DynamicBackdropSettingsState,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    onSelect: (BackdropScreenId?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Column {
                Text(
                    text = "Select Backdrop Target",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Customize Global defaults or an individual screen independently",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "target_global") {
                    val selected = currentTarget == null
                    Surface(
                        onClick = { onSelect(null) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.accentPill.copy(alpha = 0.5f) else colors.surfaceTinted,
                        border = BorderStroke(if (selected) 1.4.dp else 0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_target_global")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Global Backdrop", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                                Text("Default for all non-customized screens", fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                            }
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.accentStrong)
                            }
                        }
                    }
                }
                items(BackdropScreenId.entries, key = { it.id }) { screen ->
                    val selected = currentTarget == screen
                    val isCustom = settings.isScreenCustomized(screen)
                    Surface(
                        onClick = { onSelect(screen) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.accentPill.copy(alpha = 0.5f) else colors.surfaceTinted,
                        border = BorderStroke(if (selected) 1.4.dp else 0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_target_${screen.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(screen.displayName, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = colors.textPrimary)
                                Text(
                                    text = if (isCustom) "${screen.category.label} • Custom" else "${screen.category.label} • Global",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = if (isCustom) colors.accentStrong else colors.textSecondary
                                )
                            }
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.accentStrong)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.textSecondary)
            }
        }
    )
}
