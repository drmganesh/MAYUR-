package ui.backdrop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.backdrop.BackdropColorUtils
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropPreset
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropScreenId
import ui.theme.EditorialColors

private enum class ColorSlot(val label: String) {
    PRIMARY("Primary"),
    SECONDARY("Secondary"),
    TERTIARY("Accent")
}

/**
 * Clean, intuitive Custom Color & Gradient Editor bottom sheet.
 * Supports visual HSV color selection, direct HEX input (#RRGGBB), multi-color gradient slots,
 * gradient direction, intensity tuning, live preview, and saving custom presets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackdropColorEditorSheet(
    initialConfig: BackdropConfiguration,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    onApply: (BackdropConfiguration) -> Unit,
    onSaveAsPreset: (String, BackdropConfiguration) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var workingConfig by remember(initialConfig) {
        mutableStateOf(
            initialConfig.copy(
                useAlbumArtColors = false,
                presetId = BackdropPresetIds.CUSTOM
            )
        )
    }
    var activeSlot by remember { mutableStateOf(ColorSlot.PRIMARY) }

    fun currentSlotArgb(): Int = when (activeSlot) {
        ColorSlot.PRIMARY -> workingConfig.primaryColorArgb
        ColorSlot.SECONDARY -> workingConfig.secondaryColorArgb
        ColorSlot.TERTIARY -> workingConfig.tertiaryColorArgb
    }

    fun updateSlotArgb(argb: Int) {
        workingConfig = when (activeSlot) {
            ColorSlot.PRIMARY -> workingConfig.copy(primaryColorArgb = argb, useAlbumArtColors = false, presetId = BackdropPresetIds.CUSTOM)
            ColorSlot.SECONDARY -> workingConfig.copy(secondaryColorArgb = argb, useAlbumArtColors = false, presetId = BackdropPresetIds.CUSTOM)
            ColorSlot.TERTIARY -> workingConfig.copy(tertiaryColorArgb = argb, useAlbumArtColors = false, presetId = BackdropPresetIds.CUSTOM)
        }
    }

    val initialHsv = remember(activeSlot, currentSlotArgb()) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(currentSlotArgb(), hsv)
        hsv
    }
    var hue by remember(activeSlot) { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember(activeSlot) { mutableFloatStateOf(initialHsv[1]) }
    var value by remember(activeSlot) { mutableFloatStateOf(initialHsv[2]) }
    var hexText by remember(activeSlot) { mutableStateOf(BackdropColorUtils.formatHexRgb(currentSlotArgb())) }
    var hexError by remember(activeSlot) { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    fun syncFromHsv(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f)
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0.05f, 1f)
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
        updateSlotArgb(argb)
        hexText = BackdropColorUtils.formatHexRgb(argb)
        hexError = false
    }

    fun applyExactArgb(argb: Int) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, hsv)
        hue = hsv[0]
        sat = hsv[1]
        value = hsv[2]
        updateSlotArgb(argb)
        hexText = BackdropColorUtils.formatHexRgb(argb)
        hexError = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("backdrop_color_editor_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom Color Editor",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Pick gradient colors, enter HEX codes, and preview live",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close color editor",
                        tint = colors.textSecondary
                    )
                }
            }

            // Live Preview Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, colors.cardBorder, RoundedCornerShape(20.dp))
                    .testTag("backdrop_color_editor_preview")
            ) {
                DynamicBackdropLayer(
                    screenId = BackdropScreenId.HOME,
                    overrideConfig = workingConfig.copy(enabled = true),
                    modifier = Modifier.fillMaxSize()
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                ) {
                    Text(
                        text = "Live Custom Backdrop",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                    Text(
                        text = "${workingConfig.style.displayName} • ${workingConfig.gradientDirection.displayName}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.80f)
                    )
                }
            }

            // Multi-Color Slot Picker (Primary / Secondary / Accent)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ColorSlot.entries.forEach { slot ->
                    val slotArgb = when (slot) {
                        ColorSlot.PRIMARY -> workingConfig.primaryColorArgb
                        ColorSlot.SECONDARY -> workingConfig.secondaryColorArgb
                        ColorSlot.TERTIARY -> workingConfig.tertiaryColorArgb
                    }
                    val selected = activeSlot == slot
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) colors.accentPill.copy(alpha = 0.55f) else colors.surfaceTinted,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 0.75.dp,
                            color = if (selected) colors.accentStrong else colors.cardBorder
                        ),
                        onClick = { activeSlot = slot },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("color_slot_${slot.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(slotArgb))
                                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = slot.label,
                                fontFamily = OutfitFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Visual Hue Spectrum Bar + Sliders
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                border = BorderStroke(0.75.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Hue rainbow indicator bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(8.dp))
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Red,
                                        Color.Yellow,
                                        Color.Green,
                                        Color.Cyan,
                                        Color.Blue,
                                        Color.Magenta,
                                        Color.Red
                                    )
                                )
                            )
                        }
                    }

                    LabeledCompactSlider(
                        label = "Hue",
                        valueText = "${hue.toInt()}°",
                        value = hue,
                        valueRange = 0f..360f,
                        onValueChange = { syncFromHsv(it, sat, value) },
                        colors = colors
                    )
                    LabeledCompactSlider(
                        label = "Saturation",
                        valueText = "${(sat * 100).toInt()}%",
                        value = sat,
                        valueRange = 0f..1f,
                        onValueChange = { syncFromHsv(hue, it, value) },
                        colors = colors
                    )
                    LabeledCompactSlider(
                        label = "Brightness",
                        valueText = "${(value * 100).toInt()}%",
                        value = value,
                        valueRange = 0.08f..1f,
                        onValueChange = { syncFromHsv(hue, sat, it) },
                        colors = colors
                    )
                }
            }

            // HEX Input Field
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(currentSlotArgb()))
                        .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                )
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { raw ->
                        val cleaned = raw.uppercase().take(9)
                        hexText = cleaned
                        val parsed = BackdropColorUtils.parseHexColor(cleaned)
                        if (parsed != null) {
                            hexError = false
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(parsed, hsv)
                            hue = hsv[0]
                            sat = hsv[1]
                            value = hsv[2]
                            updateSlotArgb(parsed)
                        } else {
                            hexError = cleaned.isNotBlank()
                        }
                    },
                    label = { Text("HEX Color (#RRGGBB)", fontFamily = PlusJakartaFontFamily) },
                    singleLine = true,
                    isError = hexError,
                    supportingText = if (hexError) {
                        { Text("Enter 6-digit hex, e.g. #7B4A58") }
                    } else null,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentStrong,
                        unfocusedBorderColor = colors.cardBorder,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("backdrop_hex_input")
                )
            }

            // Quick Swatches
            Text(
                text = "Quick Swatches",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = colors.textPrimary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BackdropColorUtils.quickSwatches.forEach { (name, argb) ->
                    val isSelected = (currentSlotArgb() and 0x00FFFFFF) == (argb and 0x00FFFFFF)
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) Color.White else colors.cardBorder,
                                shape = CircleShape
                            )
                            .clickable { applyExactArgb(argb) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = name,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Direction & Intensity inside editor
            Text(
                text = "Gradient Direction",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = colors.textPrimary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackdropGradientDirection.entries.forEach { dir ->
                    val selected = workingConfig.gradientDirection == dir
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.accentStrong else colors.surfaceTinted,
                        border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                        onClick = { workingConfig = workingConfig.copy(gradientDirection = dir) },
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = dir.shortLabel,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = if (selected) colors.onAccentStrong else colors.textPrimary
                            )
                        }
                    }
                }
            }

            LabeledCompactSlider(
                label = "Color Intensity",
                valueText = "${(workingConfig.gradientIntensity * 100).toInt()}%",
                value = workingConfig.gradientIntensity,
                valueRange = 0.10f..1.0f,
                onValueChange = { workingConfig = workingConfig.copy(gradientIntensity = it) },
                colors = colors
            )

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showSavePresetDialog = true },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.accentStrong),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("backdrop_editor_save_preset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = null,
                        tint = colors.accentStrong,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Save Preset",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.accentStrong,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = { onApply(workingConfig.sanitized()) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentStrong,
                        contentColor = colors.onAccentStrong
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("backdrop_editor_apply_button")
                ) {
                    Text(
                        text = "Apply Colors",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showSavePresetDialog) {
        SaveBackdropPresetDialog(
            title = "Save Custom Preset",
            initialName = "",
            confirmLabel = "Save",
            colors = colors,
            onDismiss = { showSavePresetDialog = false },
            onConfirm = { name ->
                onSaveAsPreset(name, workingConfig.sanitized())
                showSavePresetDialog = false
            }
        )
    }
}

@Composable
internal fun LabeledCompactSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            Text(
                text = valueText,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = colors.accentStrong
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colors.accentStrong,
                activeTrackColor = colors.accentStrong,
                inactiveTrackColor = colors.cardBorder
            )
        )
    }
}

@Composable
fun SaveBackdropPresetDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var nameInput by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it.take(36) },
                label = { Text("Preset name", fontFamily = PlusJakartaFontFamily) },
                placeholder = { Text("e.g. Velvet Studio", fontFamily = PlusJakartaFontFamily) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accentStrong,
                    unfocusedBorderColor = colors.cardBorder,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backdrop_preset_name_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (nameInput.trim().isNotEmpty()) {
                        onConfirm(nameInput.trim())
                    }
                },
                enabled = nameInput.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentStrong,
                    contentColor = colors.onAccentStrong
                ),
                modifier = Modifier.testTag("backdrop_preset_confirm_button")
            ) {
                Text(confirmLabel, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

@Composable
fun ApplyPresetToScreensDialog(
    preset: BackdropPreset,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    onApplyGlobal: () -> Unit,
    onApplyToScreens: (Set<BackdropScreenId>) -> Unit
) {
    var selectedScreens by remember(preset.id) { mutableStateOf(emptySet<BackdropScreenId>()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Column {
                Text(
                    text = "Apply \"${preset.name}\"",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Choose specific screens or set as Global default",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onApplyGlobal()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.accentStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = "Apply as Global Default",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.accentStrong
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 290.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(BackdropScreenId.entries, key = { it.id }) { screen ->
                        val checked = screen in selectedScreens
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedScreens = if (checked) selectedScreens - screen else selectedScreens + screen
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedScreens = if (it) selectedScreens + screen else selectedScreens - screen
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = colors.accentStrong,
                                    checkmarkColor = colors.onAccentStrong
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = screen.displayName,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = screen.category.label,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApplyToScreens(selectedScreens)
                    onDismiss()
                },
                enabled = selectedScreens.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentStrong,
                    contentColor = colors.onAccentStrong
                )
            ) {
                Text(
                    text = "Apply (${selectedScreens.size})",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}
