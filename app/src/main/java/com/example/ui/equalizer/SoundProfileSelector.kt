package com.example.ui.equalizer

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.equalizer.EqualizerPresets
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.LocalStudioDynamicColors

/**
 * 10-Band Audio Presets Selector styled for MAYUR's AMOLED dark studio console.
 */
@Composable
fun AudioPresetSelector(
    selectedProfileId: String,
    isEnabled: Boolean,
    hasCustomCurve: Boolean,
    onSelectPreset: (String) -> Unit,
    onSelectCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "AUDIO PRESETS (10-BAND)",
                fontFamily = PlusJakartaFontFamily,
                color = EqConsolePalette.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Text(
                text = EqualizerPresets.resolveDisplayName(selectedProfileId),
                fontFamily = OutfitFontFamily,
                color = if (isEnabled) LocalStudioDynamicColors.current.primaryAccent else EqConsolePalette.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("eq_active_preset_label")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("eq_audio_presets_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasCustomCurve || selectedProfileId == EqualizerPresets.CUSTOM_PRESET_ID) {
                item(key = EqualizerPresets.CUSTOM_PRESET_ID) {
                    val isSelected = selectedProfileId == EqualizerPresets.CUSTOM_PRESET_ID
                    PresetChip(
                        label = "Custom",
                        isSelected = isSelected,
                        isEnabled = isEnabled,
                        testTag = "eq_preset_custom",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onSelectCustom()
                        }
                    )
                }
            }

            items(
                items = EqualizerPresets.AUDIO_PRESETS,
                key = { it.id }
            ) { preset ->
                val isSelected = preset.id == selectedProfileId ||
                    (preset.id == EqualizerPresets.FLAT_PRESET_ID && selectedProfileId == "balanced")
                PresetChip(
                    label = preset.name,
                    isSelected = isSelected,
                    isEnabled = isEnabled,
                    testTag = "eq_preset_${preset.id}",
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onSelectPreset(preset.id)
                    }
                )
            }
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    isSelected: Boolean,
    isEnabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val dynColors = LocalStudioDynamicColors.current
    val activeBg = if (isSelected && isEnabled) {
        dynColors.primaryAccent.copy(alpha = 0.16f)
    } else {
        EqConsolePalette.SurfaceElevated
    }
    val activeBorder = if (isSelected && isEnabled) dynColors.primaryAccent else EqConsolePalette.BorderSubtle
    val textColor = when {
        isSelected && isEnabled -> dynColors.primaryAccent
        isEnabled -> EqConsolePalette.TextPrimary
        else -> EqConsolePalette.TextMuted
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = activeBg,
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, activeBorder, RoundedCornerShape(16.dp))
            .clickable(enabled = isEnabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

/**
 * Sound Profile Selector (Dynamic Pad tonal presets) styled for the AMOLED console.
 */
@Composable
fun SoundProfileSelector(
    selectedProfileId: String,
    isEnabled: Boolean,
    onSelectProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val scrollState = rememberScrollState()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SOUND PROFILES",
                fontFamily = PlusJakartaFontFamily,
                color = EqConsolePalette.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Text(
                text = EqualizerPresets.resolveDisplayName(selectedProfileId),
                fontFamily = OutfitFontFamily,
                color = if (isEnabled) LocalStudioDynamicColors.current.primaryAccent else EqConsolePalette.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EqualizerPresets.PROFILES.forEach { profile ->
                val isSelected = profile.id == selectedProfileId
                PresetChip(
                    label = profile.name,
                    isSelected = isSelected,
                    isEnabled = isEnabled,
                    testTag = "eq_sound_profile_${profile.id}",
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onSelectProfile(profile.id)
                    }
                )
            }
        }
    }
}
