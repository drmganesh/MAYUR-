package ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.online.PersonalizationPrivacySettings
import domain.online.RecommendationFeedbackEntry
import domain.online.RecommendationFeedbackType
import ui.theme.EditorialColors

private enum class DestructiveResetAction(
    val title: String,
    val message: String,
    val confirmLabel: String
) {
    CLEAR_RECENT(
        title = "Clear Recent Taste Profile?",
        message = "This removes recent listening cues, recent search selections, and current session mood. Your music files, playlists, liked songs, and long-term profile will NOT be deleted.",
        confirmLabel = "Clear Recent"
    ),
    RESET_LONG_TERM(
        title = "Reset Long-Term Taste Profile?",
        message = "This resets your learned long-term recommendation weights so MAYUR starts fresh. Your music files, playlists, liked songs, and followed artists will NOT be deleted.",
        confirmLabel = "Reset Long-Term"
    ),
    CLEAR_HISTORY(
        title = "Clear Recommendation History?",
        message = "This clears previously shown recommendations, cached picks, and search-derived preference cues. Your library and playlists stay safe.",
        confirmLabel = "Clear History"
    ),
    RESET_ALL(
        title = "Reset All Recommendation Data?",
        message = "This clears all recommendation profiles, feedback records, and caches from this device. Your music files, playlists, liked songs, and followed artists will NOT be deleted.",
        confirmLabel = "Reset All"
    )
}

/**
 * Privacy-first "Personalization Controls" card embedded inside Settings -> Online Music.
 * All controls operate strictly on local on-device DataStore storage with confirmation
 * dialogs before destructive resets and full undo for saved negative feedback.
 */
@Composable
fun PersonalizationControlsSection(
    privacySettings: PersonalizationPrivacySettings,
    feedbackEntries: List<RecommendationFeedbackEntry>,
    colors: EditorialColors,
    onSetEnabled: (Boolean) -> Unit,
    onSetPaused: (Boolean) -> Unit,
    onClearRecent: () -> Unit,
    onResetLongTerm: () -> Unit,
    onClearHistory: () -> Unit,
    onResetAll: () -> Unit,
    onRemoveFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingReset by remember { mutableStateOf<DestructiveResetAction?>(null) }
    var showFeedbackManager by remember { mutableStateOf(false) }
    val negativeCount = remember(feedbackEntries) { feedbackEntries.count { it.isNegative } }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        modifier = modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(24.dp), ambientColor = colors.shadowColor, spotColor = colors.shadowColor)
            .border(0.75.dp, colors.cardBorder, RoundedCornerShape(24.dp))
            .testTag("personalization_controls_section")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = colors.accentStrong,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.settings_personalization_section),
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.1.sp,
                    color = colors.accentStrong
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // On-device privacy reassurance banner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceTinted,
                border = BorderStroke(0.75.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = colors.accentStrong,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_personalization_privacy_note),
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = colors.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Enable Personalized Recommendations
            PrivacySwitchRow(
                title = stringResource(R.string.settings_personalization_enable_title),
                subtitle = stringResource(R.string.settings_personalization_enable_subtitle),
                checked = privacySettings.enabled,
                onCheckedChange = onSetEnabled,
                colors = colors,
                tag = "personalization_enable_switch"
            )

            HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 4.dp))

            // Pause Personalization
            PrivacySwitchRow(
                title = stringResource(R.string.settings_personalization_pause_title),
                subtitle = stringResource(R.string.settings_personalization_pause_subtitle),
                checked = privacySettings.paused,
                enabled = privacySettings.enabled,
                onCheckedChange = onSetPaused,
                colors = colors,
                tag = "personalization_pause_switch"
            )

            HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))

            // Manage Disliked Songs & Artists
            PrivacyActionRow(
                icon = Icons.Rounded.ThumbDownOffAlt,
                title = stringResource(R.string.settings_personalization_manage_feedback_title),
                subtitle = if (negativeCount == 0) {
                    "No hidden songs or blocked artists"
                } else {
                    "$negativeCount saved preference${if (negativeCount == 1) "" else "s"} • Tap to restore"
                },
                colors = colors,
                onClick = { showFeedbackManager = true },
                modifier = Modifier.testTag("personalization_manage_feedback_row")
            )

            HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 4.dp))

            // Clear Recent Taste Profile
            PrivacyActionRow(
                icon = Icons.Rounded.PauseCircleOutline,
                title = stringResource(R.string.settings_personalization_clear_recent_title),
                subtitle = "Removes recent cues & session mood only",
                colors = colors,
                onClick = { pendingReset = DestructiveResetAction.CLEAR_RECENT },
                modifier = Modifier.testTag("personalization_clear_recent_row")
            )

            // Reset Long-Term Taste Profile
            PrivacyActionRow(
                icon = Icons.Rounded.Restore,
                title = stringResource(R.string.settings_personalization_reset_long_term_title),
                subtitle = "Resets learned weights; keeps likes & playlists",
                colors = colors,
                onClick = { pendingReset = DestructiveResetAction.RESET_LONG_TERM },
                modifier = Modifier.testTag("personalization_reset_long_term_row")
            )

            // Clear Recommendation History
            PrivacyActionRow(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.settings_personalization_clear_history_title),
                subtitle = "Clears shown history, cached picks & search cues",
                colors = colors,
                onClick = { pendingReset = DestructiveResetAction.CLEAR_HISTORY },
                modifier = Modifier.testTag("personalization_clear_history_row")
            )

            // Reset All Recommendation Data
            PrivacyActionRow(
                icon = Icons.Rounded.RestartAlt,
                title = stringResource(R.string.settings_personalization_reset_all_title),
                subtitle = "Clears all local recommendation data safely",
                colors = colors,
                isDestructive = true,
                onClick = { pendingReset = DestructiveResetAction.RESET_ALL },
                modifier = Modifier.testTag("personalization_reset_all_row")
            )
        }
    }

    // Confirmation dialog before any destructive reset
    pendingReset?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingReset = null },
            containerColor = colors.surface,
            title = {
                Text(
                    text = action.title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = action.message,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (action) {
                            DestructiveResetAction.CLEAR_RECENT -> onClearRecent()
                            DestructiveResetAction.RESET_LONG_TERM -> onResetLongTerm()
                            DestructiveResetAction.CLEAR_HISTORY -> onClearHistory()
                            DestructiveResetAction.RESET_ALL -> onResetAll()
                        }
                        pendingReset = null
                    },
                    modifier = Modifier.testTag("personalization_reset_confirm_button")
                ) {
                    Text(
                        text = action.confirmLabel,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.accentStrong
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingReset = null },
                    modifier = Modifier.testTag("personalization_reset_cancel_button")
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = PlusJakartaFontFamily,
                        color = colors.textSecondary
                    )
                }
            }
        )
    }

    // Manage & Reverse Disliked Songs and Blocked Artists
    if (showFeedbackManager) {
        val reversibleItems = feedbackEntries.sortedByDescending { it.createdAtMs }
        AlertDialog(
            onDismissRequest = { showFeedbackManager = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Saved Feedback & Hidden Items",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = colors.textPrimary
                )
            },
            text = {
                if (reversibleItems.isEmpty()) {
                    Text(
                        text = "You haven't hidden any songs or artists yet. Any feedback you give can be undone here anytime.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .testTag("personalization_feedback_list")
                    ) {
                        items(reversibleItems, key = { it.id }) { entry ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceTinted,
                                border = BorderStroke(0.75.dp, colors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = when (entry.type) {
                                            RecommendationFeedbackType.DONT_RECOMMEND_ARTIST -> Icons.Rounded.Block
                                            RecommendationFeedbackType.MORE_LIKE_THIS -> Icons.Rounded.Restore
                                            else -> Icons.Rounded.ThumbDownOffAlt
                                        },
                                        contentDescription = null,
                                        tint = colors.accentStrong,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val primaryLabel = when (entry.type) {
                                            RecommendationFeedbackType.DONT_RECOMMEND_ARTIST ->
                                                entry.artist.ifBlank { "Blocked Artist" }
                                            else -> entry.title.ifBlank { entry.artist.ifBlank { "Track" } }
                                        }
                                        Text(
                                            text = primaryLabel,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(entry.type.label)
                                                if (entry.type != RecommendationFeedbackType.DONT_RECOMMEND_ARTIST &&
                                                    entry.artist.isNotBlank()
                                                ) {
                                                    append(" • ${entry.artist}")
                                                }
                                            },
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.sp,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveFeedback(entry.id) },
                                        modifier = Modifier.testTag("personalization_undo_${entry.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Undo,
                                            contentDescription = "Undo ${entry.type.label}",
                                            tint = colors.accentStrong,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showFeedbackManager = false },
                    modifier = Modifier.testTag("personalization_feedback_done_button")
                ) {
                    Text(
                        text = "Done",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.accentStrong
                    )
                }
            }
        )
    }
}

@Composable
private fun PrivacySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: EditorialColors,
    tag: String,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = if (enabled) colors.textPrimary else colors.textMuted
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 12.sp,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccentStrong,
                checkedTrackColor = colors.accentStrong,
                uncheckedThumbColor = colors.textMuted,
                uncheckedTrackColor = colors.surfaceTinted
            )
        )
    }
}

@Composable
private fun PrivacyActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    colors: EditorialColors,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (isDestructive) colors.accentStrong.copy(alpha = 0.14f) else colors.accentPill),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isDestructive) Icons.Rounded.DeleteOutline else icon,
                contentDescription = null,
                tint = if (isDestructive) colors.accentStrong else colors.onAccentPill,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = if (isDestructive) colors.accentStrong else colors.textPrimary
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = title,
            tint = colors.textMuted
        )
    }
}
