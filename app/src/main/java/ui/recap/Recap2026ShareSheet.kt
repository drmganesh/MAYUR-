package ui.recap

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import domain.recap.Recap2026CardType
import domain.recap.Recap2026ExportState
import domain.recap.Recap2026Snapshot
import domain.recap.formatRecapDuration

/**
 * Local share & export sheet supporting all 6 shareable 9:16 PNG recap cards
 * and animated 9:16 MP4 recap video export (720p or 1080p) via Android Sharesheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Recap2026ShareSheet(
    snapshot: Recap2026Snapshot,
    exportState: Recap2026ExportState,
    initialCardType: Recap2026CardType = Recap2026CardType.SUMMARY,
    onExportCard: (Recap2026CardType) -> Unit,
    onExportVideo: (highQuality1080p: Boolean) -> Unit,
    onCancelExport: () -> Unit,
    onShareResult: (contentUriString: String, mimeType: String) -> Unit,
    onResetExportState: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val identity = snapshot.visualIdentity
    val accent = Color(identity.accentColorArgb)
    val deep = Color(identity.surfaceDeepArgb)
    val primary = Color(identity.primaryColorArgb)
    val secondary = Color(identity.secondaryColorArgb)
    val textPrimary = Color(identity.textPrimaryArgb)
    val textSecondary = Color(identity.textSecondaryArgb)

    var selectedCard by remember(initialCardType) { mutableStateOf(initialCardType) }
    var highQuality1080p by remember { mutableStateOf(true) }
    val isBusy = exportState is Recap2026ExportState.Exporting

    ModalBottomSheet(
        onDismissRequest = { if (!isBusy) onDismiss() },
        sheetState = sheetState,
        containerColor = deep,
        contentColor = textPrimary,
        modifier = Modifier.testTag("recap_share_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Share Your 2026 Recap",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = textPrimary
                    )
                    Text(
                        text = "Rendered privately on-device • Zero uploads",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = textSecondary
                    )
                }
                if (!isBusy) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("recap_share_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close share sheet", tint = textSecondary)
                    }
                }
            }

            // Card Selector Row (all 6 shareable cards)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Recap2026CardType.entries) { cardType ->
                    val selected = cardType == selectedCard
                    Surface(
                        onClick = {
                            selectedCard = cardType
                            if (!isBusy) onResetExportState()
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) accent.copy(alpha = 0.2f) else primary.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, if (selected) accent else textSecondary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("recap_card_chip_${cardType.fileSlug}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cardType.displayName,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                color = if (selected) accent else textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Compact 9:16 Card Preview
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = primary,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .width(196.dp)
                        .aspectRatio(9f / 16f)
                ) {
                    Box(
                        modifier = Modifier
                            .background(Brush.verticalGradient(listOf(primary, deep, secondary.copy(alpha = 0.85f))))
                            .padding(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "MAYUR • 2026",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 1.sp,
                                color = accent
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = selectedCard.displayName.uppercase(),
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                                color = textSecondary
                            )
                            val headline = when (selectedCard) {
                                Recap2026CardType.TOTAL_TIME -> "${snapshot.totalMinutes} min"
                                Recap2026CardType.TOP_SONGS -> snapshot.mostPlayedSong?.title ?: "Top 5 Songs"
                                Recap2026CardType.TOP_ARTIST -> snapshot.mostListenedArtist?.name ?: "Top Artist"
                                Recap2026CardType.TOP_ALBUM -> snapshot.favouriteAlbum?.title ?: "Top Album"
                                Recap2026CardType.PERSONALITY -> snapshot.personality.title
                                Recap2026CardType.SUMMARY -> formatRecapDuration(snapshot.totalListeningMs)
                            }
                            Text(
                                text = headline,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                lineHeight = 22.sp,
                                color = textPrimary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when (selectedCard) {
                                    Recap2026CardType.TOTAL_TIME -> "${snapshot.totalTracksPlayed} plays in 2026"
                                    Recap2026CardType.TOP_SONGS -> "${snapshot.topSongs.size} ranked favorites"
                                    Recap2026CardType.TOP_ARTIST -> snapshot.mostListenedArtist?.let { formatRecapDuration(it.listenedMs) } ?: ""
                                    Recap2026CardType.TOP_ALBUM -> snapshot.favouriteAlbum?.artist ?: ""
                                    Recap2026CardType.PERSONALITY -> snapshot.personality.tagline
                                    Recap2026CardType.SUMMARY -> snapshot.personality.title
                                },
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 10.sp,
                                color = textSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Video Quality Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { highQuality1080p = false },
                    shape = RoundedCornerShape(12.dp),
                    color = if (!highQuality1080p) accent.copy(alpha = 0.2f) else primary.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, if (!highQuality1080p) accent else textSecondary.copy(alpha = 0.2f)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Video 720p", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (!highQuality1080p) accent else textPrimary)
                    }
                }
                Surface(
                    onClick = { highQuality1080p = true },
                    shape = RoundedCornerShape(12.dp),
                    color = if (highQuality1080p) accent.copy(alpha = 0.2f) else primary.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, if (highQuality1080p) accent else textSecondary.copy(alpha = 0.2f)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Video 1080p HD", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (highQuality1080p) accent else textPrimary)
                    }
                }
            }

            // Export Progress / Result / Actions
            when (exportState) {
                Recap2026ExportState.Idle, Recap2026ExportState.Cancelled -> {
                    if (exportState is Recap2026ExportState.Cancelled) {
                        Text(
                            text = "Export cancelled.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            color = textSecondary
                        )
                    }
                    Button(
                        onClick = { onExportCard(selectedCard) },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E1016)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("recap_export_card_button")
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Save & Share ${selectedCard.displayName} Card (9:16)",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { onExportVideo(highQuality1080p) },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("recap_export_video_button")
                    ) {
                        Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Export Animated 15s Recap Video (MP4)",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                is Recap2026ExportState.Exporting -> {
                    LinearProgressIndicator(
                        progress = { exportState.progress.coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .testTag("recap_export_progress_bar")
                    )
                    Text(
                        text = exportState.statusLabel,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = textSecondary
                    )
                    OutlinedButton(
                        onClick = onCancelExport,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("recap_export_cancel_button")
                    ) {
                        Text("Cancel Export", color = textPrimary)
                    }
                }

                is Recap2026ExportState.Success -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0x224ADE80),
                        border = BorderStroke(1.dp, Color(0x664ADE80)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recap_export_success_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF4ADE80), modifier = Modifier.size(20.dp))
                                Text(
                                    text = if (exportState.isVideo) "Saved to Movies/MAYUR" else "Saved to Pictures/MAYUR",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = textPrimary
                                )
                            }
                            Text(
                                text = exportState.displayName,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Button(
                        onClick = { onShareResult(exportState.contentUriString, exportState.mimeType) },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E1016)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("recap_native_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Share via Apps", fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
                    }
                    OutlinedButton(
                        onClick = onResetExportState,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("recap_export_another_button")
                    ) {
                        Text("Export Another Card or Video", color = textPrimary)
                    }
                }

                is Recap2026ExportState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x26EF4444),
                        border = BorderStroke(1.dp, Color(0x88EF4444)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(20.dp))
                            Text(exportState.message, fontFamily = PlusJakartaFontFamily, fontSize = 12.sp, color = textPrimary)
                        }
                    }
                    OutlinedButton(
                        onClick = onResetExportState,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Try Again", color = textPrimary)
                    }
                }
            }
        }
    }
}
