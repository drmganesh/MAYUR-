package ui.celebration

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import data.preferences.NewYear2027Settings
import domain.celebration.NewYear2027Intensity
import domain.celebration.NewYear2027Policy
import ui.theme.EditorialColors

/**
 * Temporary account-free New Year 2027 Celebration settings panel displayed inside Settings
 * while the seasonal celebration window (27 Dec 2026 – 01 Jan 2027 local time) is active.
 */
@Composable
fun NewYear2027SettingsSection(
    state: NewYear2027RuntimeState,
    colors: EditorialColors,
    onUpdateSettings: ((NewYear2027Settings) -> NewYear2027Settings) -> Unit,
    onOpenGreetingCard: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.phase.isSeasonalThemeActive) return
    val settings = state.settings
    val scheduleText = when (state.phase) {
        NewYear2027Policy.Phase.PREPARATION -> "Preparation phase (27–30 Dec 2026) • Restores automatically on 2 Jan 2027"
        NewYear2027Policy.Phase.EVE_CELEBRATION -> "New Year's Eve (31 Dec 2026) • Greeting unlocks at local midnight"
        NewYear2027Policy.Phase.NEW_YEAR_DAY_24H -> "Active today (1 Jan 2027) • Restores automatically at midnight"
        NewYear2027Policy.Phase.INACTIVE -> ""
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (state.isSeasonalVisualActive) {
                NewYear2027Palette.ChampagneGold.copy(alpha = 0.45f)
            } else {
                colors.cardBorder
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ny2027_settings_section")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NewYear2027Palette.DeepGoldContainer,
                    border = BorderStroke(0.75.dp, NewYear2027Palette.ChampagneGold.copy(alpha = 0.50f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Celebration,
                        contentDescription = null,
                        tint = NewYear2027Palette.BrightGold,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "New Year 2027 Celebration",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = colors.textPrimary
                        )
                        NewYear2027SeasonalChip(label = "TEMP")
                    }
                    Text(
                        text = scheduleText,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = colors.textSecondary
                    )
                }
            }

            HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 4.dp))

            Ny2027SwitchItem(
                title = "New Year 2027 Seasonal Theme",
                subtitle = "Temporary midnight navy & champagne gold appearance",
                checked = settings.seasonalThemeEnabled,
                colors = colors,
                testTag = "ny2027_toggle_theme",
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(seasonalThemeEnabled = enabled) }
                }
            )

            Ny2027SwitchItem(
                title = "Festive Ambient Effects",
                subtitle = "Slow golden particles, stars & soft reflections",
                checked = settings.ambientEffectsEnabled,
                enabled = settings.seasonalThemeEnabled,
                colors = colors,
                testTag = "ny2027_toggle_ambient",
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(ambientEffectsEnabled = enabled) }
                }
            )

            Ny2027SwitchItem(
                title = "Decorative Animations",
                subtitle = "Shimmer, sparkles & gentle firework glows",
                checked = settings.decorativeAnimationsEnabled,
                enabled = settings.seasonalThemeEnabled,
                colors = colors,
                testTag = "ny2027_toggle_animations",
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(decorativeAnimationsEnabled = enabled) }
                }
            )

            if (state.phase.showCountdown) {
                Ny2027SwitchItem(
                    title = "Show New Year Countdown",
                    subtitle = "Display Days, Hours, Minutes & Seconds on Home",
                    checked = settings.showCountdown,
                    enabled = settings.seasonalThemeEnabled,
                    colors = colors,
                    testTag = "ny2027_toggle_countdown",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(showCountdown = enabled) }
                    }
                )
            }

            // Visual intensity selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Festive Visual Intensity",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = colors.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NewYear2027Intensity.entries.forEach { tier ->
                        val selected = settings.visualIntensity == tier
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) NewYear2027Palette.DeepGoldContainer else colors.surfaceElevated,
                            border = BorderStroke(
                                width = if (selected) 1.2.dp else 0.75.dp,
                                color = if (selected) NewYear2027Palette.ChampagneGold else colors.cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = settings.seasonalThemeEnabled) {
                                    onUpdateSettings { it.copy(visualIntensity = tier) }
                                }
                                .testTag("ny2027_intensity_${tier.id}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = tier.label,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    color = if (selected) NewYear2027Palette.BrightGold else colors.textSecondary
                                )
                            }
                        }
                    }
                }
                Text(
                    text = settings.visualIntensity.description,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = colors.textMuted
                )
            }

            if (state.isGreetingCardWindow) {
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onOpenGreetingCard,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, NewYear2027Palette.ChampagneGold.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NewYear2027Palette.BrightGold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("ny2027_settings_open_card_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "View Happy New Year 2027 Card",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun Ny2027SwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    colors: EditorialColors,
    testTag: String,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                color = if (enabled) colors.textPrimary else colors.textMuted
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked && enabled,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NewYear2027Palette.OnGoldInk,
                checkedTrackColor = NewYear2027Palette.ChampagneGold
            )
        )
    }
}
