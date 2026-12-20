package ui.story

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.story.StoryBackgroundMode
import domain.story.StoryEncoderCapabilities
import domain.story.StoryExportState
import domain.story.StoryProject
import domain.story.formatStoryClock
import domain.story.formatStoryFileSize
import ui.theme.EditorialColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsStoryExportSheet(
    project: StoryProject,
    capabilities: StoryEncoderCapabilities,
    exportState: StoryExportState,
    accentColor: Color,
    colors: EditorialColors,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onShareVideo: (uriString: String, mimeType: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val actualFps = capabilities.resolveOutputFps(project.resolution, project.prefer60Fps)
    val estimatedSize = project.estimatedFileSizeBytes(actualFps)
    val alphaBlocked = project.background.mode == StoryBackgroundMode.TRANSPARENT && !capabilities.supportsVp9AlphaMuxing
    val isBusy = exportState is StoryExportState.Preparing ||
        exportState is StoryExportState.Rendering ||
        exportState is StoryExportState.Finalizing

    ModalBottomSheet(
        onDismissRequest = { if (!isBusy) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.surface,
        modifier = Modifier.testTag("story_export_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MovieCreation,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Export Lyrics Story",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp,
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }
                if (!isBusy) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("story_export_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Summary card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SummaryRow("Format", "${project.aspectRatio.displayName} (${project.aspectRatio.label})", colors)
                    SummaryRow("Resolution", "${project.resolution.displayName} (${project.resolution.dimensionsLabel(project.aspectRatio)})", colors)
                    SummaryRow(
                        "Frame Rate",
                        if (project.prefer60Fps && actualFps < 60) "$actualFps FPS (60 FPS fallback)" else "$actualFps FPS",
                        colors
                    )
                    SummaryRow(
                        "Segment",
                        "${formatStoryClock(project.trimRange.startMs)} – ${formatStoryClock(project.trimRange.endMs)} (${project.trimRange.durationMs / 1000L}s)",
                        colors
                    )
                    SummaryRow("Background", project.background.mode.displayName, colors)
                    SummaryRow("Animation", project.animationStyle.displayName, colors)
                    SummaryRow("Font Pair", project.typography.fontPair.displayName, colors)
                    SummaryRow(
                        "Audio",
                        if (project.effectiveIncludeAudio) "Included (trimmed)" else if (!project.audioAvailability.canExportAudio) "Unavailable (silent)" else "Muted",
                        colors
                    )
                    HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 4.dp))
                    SummaryRow("Est. Size", formatStoryFileSize(estimatedSize), colors)
                }
            }

            if (alphaBlocked) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x28FF7043),
                    border = BorderStroke(1.dp, Color(0x99FF7043)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("story_export_alpha_blocked_banner")
                ) {
                    Text(
                        text = capabilities.vp9AlphaLimitationReason,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            when (exportState) {
                StoryExportState.Idle, StoryExportState.Cancelled -> {
                    if (exportState is StoryExportState.Cancelled) {
                        Text(
                            text = "Export cancelled. Any incomplete file was removed.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    Button(
                        onClick = onStartExport,
                        enabled = !alphaBlocked,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("story_start_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MovieCreation,
                            contentDescription = null,
                            tint = Color(0xFF101014),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Export Video (${actualFps} FPS)",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = Color(0xFF101014)
                        )
                    }
                }

                StoryExportState.Preparing -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("story_export_progress_bar"),
                        color = accentColor
                    )
                    Text(
                        text = "Preparing renderer and media tracks...",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.5.sp,
                        color = colors.textSecondary
                    )
                    CancelButton(onCancelExport)
                }

                is StoryExportState.Rendering -> {
                    LinearProgressIndicator(
                        progress = { exportState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("story_export_progress_bar"),
                        color = accentColor
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = exportState.stageLabel,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                        Text(
                            text = "${(exportState.progress * 100).toInt()}% • ${exportState.frameIndex}/${exportState.totalFrames}",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = accentColor
                        )
                    }
                    CancelButton(onCancelExport)
                }

                StoryExportState.Finalizing -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("story_export_progress_bar"),
                        color = accentColor
                    )
                    Text(
                        text = "Validating & saving to Movies/MAYUR...",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.5.sp,
                        color = colors.textSecondary
                    )
                }

                is StoryExportState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x22EF5350),
                        border = BorderStroke(1.dp, Color(0x88EF5350)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("story_export_error_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFEF5350)
                            )
                            Text(
                                text = exportState.message,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.sp,
                                color = colors.textPrimary
                            )
                        }
                    }
                    Button(
                        onClick = onStartExport,
                        enabled = !alphaBlocked,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("story_retry_export_button")
                    ) {
                        Text("Retry Export", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = Color(0xFF101014))
                    }
                }

                is StoryExportState.Success -> {
                    val r = exportState.report
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0x224CAF50),
                        border = BorderStroke(1.dp, Color(0x884CAF50)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("story_export_success_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF4CAF50))
                                Text(
                                    text = "Saved to Movies/MAYUR",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colors.textPrimary
                                )
                            }
                            Text(
                                text = exportState.displayName,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = colors.textSecondary
                            )
                            Text(
                                text = "${r.width}×${r.height} • ${r.actualFps} FPS • ${formatStoryClock(r.durationMs)} • ${formatStoryFileSize(r.fileSizeBytes)} • ${if (r.hasAudio) "Audio" else "Silent"}",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = colors.textPrimary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("story_export_done_button")
                        ) {
                            Text("Done", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { onShareVideo(exportState.outputUriString, exportState.mimeType) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("story_share_video_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = Color(0xFF101014), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share Video", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = Color(0xFF101014))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CancelButton(onCancel: () -> Unit) {
    OutlinedButton(
        onClick = onCancel,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("story_cancel_export_button")
    ) {
        Text("Cancel Export", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SummaryRow(label: String, value: String, colors: EditorialColors) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontFamily = PlusJakartaFontFamily, fontSize = 12.sp, color = colors.textSecondary)
        Text(value, fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = colors.textPrimary)
    }
}
