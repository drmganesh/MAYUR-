package com.example.ui.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.equalizer.EqualizerCalibration
import com.example.ui.theme.PlusJakartaFontFamily
import ui.motion.rememberMotionAwareHaptic
import ui.theme.LocalEditorialColors
import java.util.Locale
import kotlin.math.abs

/**
 * Bipolar Preamp & Automatic Anti-Clipping Headroom Card — MAYUR EDITORIAL UI.
 */
@Composable
fun PreampControlCard(
    preampDb: Float,
    autoHeadroomDb: Float,
    isEnabled: Boolean,
    onPreampChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val performHaptic = rememberMotionAwareHaptic()
    val colors = LocalEditorialColors.current
    val accentColor = if (isEnabled) colors.accentStrong else colors.textMuted
    val clampedPreamp = preampDb.coerceIn(EqualizerCalibration.MIN_PREAMP_DB, EqualizerCalibration.MAX_PREAMP_DB)
    val autoAtten = autoHeadroomDb.coerceAtMost(0f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(0.75.dp, colors.cardBorder, RoundedCornerShape(22.dp))
            .padding(16.dp)
            .testTag("eq_preamp_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PREAMP & HEADROOM",
                    fontFamily = PlusJakartaFontFamily,
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                val headroomSubtitle = if (isEnabled && abs(autoAtten) >= 0.05f) {
                    "Auto Headroom ${String.format(Locale.US, "%.1f", autoAtten)} dB • Clip Protection Active"
                } else {
                    "Unity Preamp • Automatic Anti-Clipping Ready"
                }
                Text(
                    text = headroomSubtitle,
                    fontFamily = PlusJakartaFontFamily,
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (abs(clampedPreamp) >= 0.05f && isEnabled) colors.accentPill else colors.surfaceTinted,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = isEnabled && abs(clampedPreamp) >= 0.05f) {
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onPreampChanged(0f)
                    }
                    .testTag("eq_preamp_value_badge")
            ) {
                val formatted = when {
                    clampedPreamp > 0.05f -> "+${String.format(Locale.US, "%.1f", clampedPreamp)} dB"
                    clampedPreamp < -0.05f -> "${String.format(Locale.US, "%.1f", clampedPreamp)} dB"
                    else -> "0.0 dB"
                }
                Text(
                    text = formatted,
                    color = if (abs(clampedPreamp) >= 0.05f && isEnabled) colors.onAccentPill else colors.textMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Slider(
            value = clampedPreamp,
            onValueChange = { newValue ->
                val snapped = if (abs(newValue) < 0.3f) 0f else (Math.round(newValue * 2f) / 2f)
                if (snapped != clampedPreamp) {
                    performHaptic(HapticFeedbackType.TextHandleMove)
                    onPreampChanged(snapped)
                }
            },
            valueRange = EqualizerCalibration.MIN_PREAMP_DB..EqualizerCalibration.MAX_PREAMP_DB,
            steps = 47,
            enabled = isEnabled,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.cardBorder,
                disabledThumbColor = colors.textMuted,
                disabledActiveTrackColor = colors.textMuted.copy(alpha = 0.3f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("eq_preamp_slider")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("-12 dB", color = colors.textMuted, fontSize = 10.sp)
            Text("0 dB (Neutral)", color = colors.textMuted, fontSize = 10.sp)
            Text("+12 dB", color = colors.textMuted, fontSize = 10.sp)
        }
    }
}

/**
 * Volume Boost Preamp Slider — SONORA AESTHETIC UI.
 */
@Composable
fun VolumeBoostSlider(
    boostDb: Float,
    isEnabled: Boolean,
    onBoostChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val performHaptic = rememberMotionAwareHaptic()
    val colors = LocalEditorialColors.current
    val accentColor = if (isEnabled) colors.accentStrong else colors.textMuted

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(0.75.dp, colors.cardBorder, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "VOLUME BOOST",
                    fontFamily = PlusJakartaFontFamily,
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = if (boostDb > 0f) "Output Makeup • Soft Limiting Active" else "Unity Gain • 0 dB Reference",
                    fontFamily = PlusJakartaFontFamily,
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (boostDb > 0f && isEnabled) colors.accentPill else colors.surfaceTinted
            ) {
                val formatted = if (boostDb <= 0.05f) "0.0 dB" else "+${String.format(Locale.US, "%.1f", boostDb)} dB"
                Text(
                    text = formatted,
                    color = if (boostDb > 0f && isEnabled) colors.onAccentPill else colors.textMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Slider(
            value = boostDb,
            onValueChange = { newValue ->
                val rounded = (Math.round(newValue * 2f) / 2f)
                if (rounded != boostDb) {
                    performHaptic(HapticFeedbackType.TextHandleMove)
                    onBoostChanged(rounded)
                }
            },
            valueRange = 0f..10f,
            steps = 19,
            enabled = isEnabled,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.cardBorder,
                disabledThumbColor = colors.textMuted,
                disabledActiveTrackColor = colors.textMuted.copy(alpha = 0.3f)
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("0 dB (Neutral)", color = colors.textMuted, fontSize = 10.sp)
            Text("+5 dB", color = colors.textMuted, fontSize = 10.sp)
            Text("+10 dB (Max)", color = colors.textMuted, fontSize = 10.sp)
        }
    }
}
