package ui.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.recap.Recap2026CardType
import domain.recap.Recap2026ExportState
import domain.recap.Recap2026Snapshot
import domain.recap.RecapCardAspectRatio
import domain.recap.RecapVideoAspectRatio
import domain.recap.RecapVideoExportConfig
import domain.recap.RecapVideoFps
import domain.recap.RecapVideoResolution
import domain.recap.formatRecapDuration
import kotlinx.coroutines.delay

/**
 * Local share & export sheet supporting:
 * - All 6 shareable card templates (A–F) in 9:16, 1:1, and 16:9 PNG formats.
 * - Animated MP4 recap highlight video export (9:16 / 16:9; 480p / 720p / 1080p; 30 / 60 FPS)
 *   with an inline animated preview and clear silent-highlight licensing notice.
 * - Native Android Sharesheet sharing with zero cloud uploads.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Recap2026ShareSheet(
    snapshot: Recap2026Snapshot,
    exportState: Recap2026ExportState,
    initialCardType: Recap2026CardType = Recap2026CardType.SUMMARY,
    initialVideoMode: Boolean = false,
    reduceAnimations: Boolean = false,
    onExportCard: (Recap2026CardType, RecapCardAspectRatio) -> Unit,
    onExportVideo: (RecapVideoExportConfig) -> Unit,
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
    var selectedCardRatio by remember { mutableStateOf(RecapCardAspectRatio.VERTICAL_9_16) }
    var videoRatio by remember { mutableStateOf(RecapVideoAspectRatio.VERTICAL_9_16) }
    var videoResolution by remember { mutableStateOf(RecapVideoResolution.P720) }
    var videoFps by remember { mutableStateOf(RecapVideoFps.FPS_30) }
    var previewVideoMode by remember(initialVideoMode) { mutableStateOf(initialVideoMode) }
    var isPreviewPlaying by remember { mutableStateOf(!reduceAnimations) }
    var videoSceneIndex by remember { mutableIntStateOf(0) }

    val isBusy = exportState is Recap2026ExportState.Exporting
    val videoConfig = remember(videoRatio, videoResolution, videoFps) {
        RecapVideoExportConfig(
            aspectRatio = videoRatio,
            resolution = videoResolution,
            fps = videoFps
        )
    }

    LaunchedEffect(previewVideoMode, isPreviewPlaying, reduceAnimations) {
        if (previewVideoMode && isPreviewPlaying && !reduceAnimations) {
            while (true) {
                delay(2_200L)
                videoSceneIndex = (videoSceneIndex + 1) % 6
            }
        }
    }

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

            // Preview Mode Toggle (Card Preview vs Video Preview)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShareOptionChip(
                    label = "Card Preview",
                    selected = !previewVideoMode,
                    accent = accent,
                    primary = primary,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    onClick = { previewVideoMode = false },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recap_preview_mode_card")
                )
                ShareOptionChip(
                    label = "Video Preview",
                    selected = previewVideoMode,
                    accent = accent,
                    primary = primary,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    onClick = {
                        previewVideoMode = true
                        if (!reduceAnimations) isPreviewPlaying = true
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recap_preview_mode_video")
                )
            }

            // Live Card or Animated Video Preview
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (!previewVideoMode) {
                    RecapCardLivePreview(
                        snapshot = snapshot,
                        cardType = selectedCard,
                        aspectRatio = selectedCardRatio,
                        accent = accent,
                        primary = primary,
                        secondary = secondary,
                        deep = deep,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary
                    )
                } else {
                    RecapVideoLivePreview(
                        snapshot = snapshot,
                        sceneIndex = videoSceneIndex,
                        aspectRatio = videoRatio,
                        isPlaying = isPreviewPlaying && !reduceAnimations,
                        onTogglePlay = { isPreviewPlaying = !isPreviewPlaying },
                        accent = accent,
                        primary = primary,
                        secondary = secondary,
                        deep = deep,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary
                    )
                }
            }

            // Template Selector Row (Templates A–F)
            Text(
                text = "CARD TEMPLATE (A–F)",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                letterSpacing = 1.sp,
                color = textSecondary
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Recap2026CardType.entries.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { cardType ->
                            val selected = cardType == selectedCard
                            Surface(
                                onClick = {
                                    selectedCard = cardType
                                    previewVideoMode = false
                                    if (!isBusy) onResetExportState()
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) accent.copy(alpha = 0.2f) else primary.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, if (selected) accent else textSecondary.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("recap_card_chip_${cardType.fileSlug}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) accent else Color.White.copy(alpha = 0.14f),
                                        modifier = Modifier.size(18.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = cardType.templateCode,
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 9.5.sp,
                                                color = if (selected) Color(0xFF0E1016) else textPrimary
                                            )
                                        }
                                    }
                                    Text(
                                        text = cardType.displayName,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 10.5.sp,
                                        color = if (selected) accent else textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Card Aspect Ratio Selector (9:16, 1:1, 16:9)
            Text(
                text = "CARD FORMAT",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                letterSpacing = 1.sp,
                color = textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecapCardAspectRatio.entries.forEach { ratio ->
                    ShareOptionChip(
                        label = ratio.label,
                        selected = ratio == selectedCardRatio,
                        accent = accent,
                        primary = primary,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = {
                            selectedCardRatio = ratio
                            previewVideoMode = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recap_card_ratio_${ratio.fileSlug}")
                    )
                }
            }

            // Video Export Configuration
            Text(
                text = "RECAP VIDEO SETTINGS",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                letterSpacing = 1.sp,
                color = textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecapVideoAspectRatio.entries.forEach { ratio ->
                    ShareOptionChip(
                        label = ratio.label,
                        selected = ratio == videoRatio,
                        accent = accent,
                        primary = primary,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = {
                            videoRatio = ratio
                            previewVideoMode = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recap_video_ratio_${ratio.fileSlug}")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecapVideoResolution.entries.forEach { res ->
                    ShareOptionChip(
                        label = res.label,
                        selected = res == videoResolution,
                        accent = accent,
                        primary = primary,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { videoResolution = res },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recap_video_res_${res.label}")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecapVideoFps.entries.forEach { fps ->
                    ShareOptionChip(
                        label = fps.label,
                        selected = fps == videoFps,
                        accent = accent,
                        primary = primary,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { videoFps = fps },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recap_video_fps_${fps.fps}")
                    )
                }
            }
            Text(
                text = "Silent visual highlight (${videoConfig.widthPx}×${videoConfig.heightPx} • ${videoFps.label}) — respects track licensing. 60 FPS falls back to 30 FPS if unsupported by device codec.",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = textSecondary.copy(alpha = 0.85f)
            )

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
                        onClick = { onExportCard(selectedCard, selectedCardRatio) },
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
                            text = "Save & Share ${selectedCard.displayName} (${selectedCardRatio.shortLabel})",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { onExportVideo(videoConfig) },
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
                            text = "Export Video (${videoRatio.shortLabel} • ${videoResolution.label} • ${videoFps.label})",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Try Again", color = textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareOptionChip(
    label: String,
    selected: Boolean,
    accent: Color,
    primary: Color,
    textPrimary: Color,
    textSecondary: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.2f) else primary.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, if (selected) accent else textSecondary.copy(alpha = 0.2f)),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
                color = if (selected) accent else textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecapCardLivePreview(
    snapshot: Recap2026Snapshot,
    cardType: Recap2026CardType,
    aspectRatio: RecapCardAspectRatio,
    accent: Color,
    primary: Color,
    secondary: Color,
    deep: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    val maxWidth = when (aspectRatio) {
        RecapCardAspectRatio.VERTICAL_9_16 -> 138.dp
        RecapCardAspectRatio.SQUARE_1_1 -> 176.dp
        RecapCardAspectRatio.LANDSCAPE_16_9 -> 252.dp
    }
    val artworkUrl = when (cardType) {
        Recap2026CardType.TOP_ARTIST -> snapshot.mostListenedArtist?.artworkUrl
        Recap2026CardType.TOP_SONG -> snapshot.mostPlayedSong?.artworkUrl
        else -> snapshot.mostPlayedSong?.artworkUrl ?: snapshot.favouriteAlbum?.artworkUrl
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = primary,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .aspectRatio(aspectRatio.aspectFloat)
            .testTag("recap_card_live_preview")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(primary, deep, secondary.copy(alpha = 0.85f))))
        ) {
            if (!artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    alpha = 0.22f
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(deep.copy(alpha = 0.35f), deep.copy(alpha = 0.88f))))
                    .padding(14.dp)
            ) {
                val headline = when (cardType) {
                    Recap2026CardType.IDENTITY -> snapshot.personality.title
                    Recap2026CardType.TOP_SONGS -> snapshot.mostPlayedSong?.title ?: "Top 5 Songs"
                    Recap2026CardType.TOP_SONG -> snapshot.mostPlayedSong?.title ?: "Your #1 Song"
                    Recap2026CardType.TOP_ARTIST -> snapshot.mostListenedArtist?.name ?: "Top Artist"
                    Recap2026CardType.IN_NUMBERS -> formatRecapDuration(snapshot.totalListeningMs)
                    Recap2026CardType.SUMMARY -> formatRecapDuration(snapshot.totalListeningMs)
                }
                val detail = when (cardType) {
                    Recap2026CardType.IDENTITY -> snapshot.personality.tagline
                    Recap2026CardType.TOP_SONGS -> snapshot.topSongs.take(3).mapIndexed { i, s -> "${i + 1}. ${s.title}" }.joinToString("\n")
                    Recap2026CardType.TOP_SONG -> snapshot.mostPlayedSong?.let { "${it.artist} • ${it.playCount} plays" } ?: ""
                    Recap2026CardType.TOP_ARTIST -> snapshot.mostListenedArtist?.let { "${it.playCount} plays • ${formatRecapDuration(it.listenedMs)}" } ?: ""
                    Recap2026CardType.IN_NUMBERS -> "${snapshot.totalTracksPlayed} plays • ${snapshot.uniqueArtistsCount} artists"
                    Recap2026CardType.SUMMARY -> snapshot.personality.title
                }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MAYUR • 2026",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            letterSpacing = 0.9.sp,
                            color = accent
                        )
                        Text(
                            text = "TEMPLATE ${cardType.templateCode}",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.sp,
                            color = textSecondary
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = cardType.displayName.uppercase(),
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp,
                            letterSpacing = 0.8.sp,
                            color = accent.copy(alpha = 0.9f)
                        )
                        Text(
                            text = headline,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (aspectRatio == RecapCardAspectRatio.LANDSCAPE_16_9) 16.sp else 17.sp,
                            lineHeight = 20.sp,
                            color = textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (detail.isNotBlank()) {
                            Text(
                                text = detail,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 9.5.sp,
                                lineHeight = 13.sp,
                                color = textSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (cardType == Recap2026CardType.IDENTITY) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                listOf(primary, secondary, accent, textPrimary).forEach { swatch ->
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecapVideoLivePreview(
    snapshot: Recap2026Snapshot,
    sceneIndex: Int,
    aspectRatio: RecapVideoAspectRatio,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    accent: Color,
    primary: Color,
    secondary: Color,
    deep: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    val scenes = remember(snapshot) {
        listOf(
            "YOUR 2026" to "Every song tells a story.",
            "YEAR IN MUSIC" to formatRecapDuration(snapshot.totalListeningMs),
            "MUSICAL IDENTITY" to snapshot.personality.title,
            "#1 SONG" to (snapshot.mostPlayedSong?.title ?: "Your Top Track"),
            "TOP ARTIST" to (snapshot.mostListenedArtist?.name ?: "Your Top Artist"),
            "MAYUR • 2026" to "${snapshot.totalTracksPlayed} plays locally tracked"
        )
    }
    val maxWidth = if (aspectRatio == RecapVideoAspectRatio.VERTICAL_9_16) 168.dp else 286.dp

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = deep,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.6f)),
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .aspectRatio(aspectRatio.aspectFloat)
            .testTag("recap_video_live_preview")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(primary, deep, secondary)))
                .padding(14.dp)
        ) {
            AnimatedContent(
                targetState = sceneIndex.coerceIn(0, scenes.lastIndex),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.align(Alignment.Center),
                label = "recap_video_preview_scene"
            ) { idx ->
                val (eyebrow, title) = scenes[idx]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = eyebrow,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        letterSpacing = 1.2.sp,
                        color = accent
                    )
                    Text(
                        text = title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        color = textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(48.dp)
                    .testTag("recap_video_preview_toggle")
            ) {
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.9f),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                            tint = Color(0xFF0E1016),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = "SCENE ${sceneIndex + 1}/6 • SILENT",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 8.sp,
                color = textSecondary,
                modifier = Modifier.align(Alignment.TopStart)
            )
        }
    }
}
