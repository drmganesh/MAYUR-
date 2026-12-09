package ui.playlistimport

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import data.playlistimport.ExistingImportedPlaylistMatch
import domain.online.OnlineItemKind
import domain.playlistimport.DuplicatePlaylistResolution
import domain.playlistimport.ImportedTrackCandidate
import domain.playlistimport.ImportedTrackReviewItem
import domain.playlistimport.PlaylistImportJobStatus
import domain.playlistimport.PlaylistImportJobSummary
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.TrackMatchCandidate
import domain.playlistimport.TrackMatchStatus
import ui.online.OnlineTrackThumbnail
import ui.theme.EditorialColors

@Composable
fun ProviderPillBadge(
    provider: PlaylistImportProvider,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (provider) {
        PlaylistImportProvider.SPOTIFY -> Color(0xFF1DB954).copy(alpha = 0.16f) to Color(0xFF1DB954)
        PlaylistImportProvider.YOUTUBE_MUSIC -> Color(0xFFFF3D5A).copy(alpha = 0.16f) to Color(0xFFFF3D5A)
        PlaylistImportProvider.YOUTUBE -> Color(0xFFFF0033).copy(alpha = 0.16f) to Color(0xFFFF0033)
        PlaylistImportProvider.EXPORTED_FILE -> colors.accentPill to colors.onAccentPill
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = provider.displayName,
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DuplicatePlaylistWarningCard(
    match: ExistingImportedPlaylistMatch,
    selectedResolution: DuplicatePlaylistResolution,
    colors: EditorialColors,
    onSelectResolution: (DuplicatePlaylistResolution) -> Unit,
    onOpenExistingNow: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.accentPill.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist_import_duplicate_banner")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = colors.accentStrong,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Already imported as \"${match.playlistName}\" (${match.existingTrackCount} tracks)",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResolutionChip(
                    label = "Add Missing",
                    selected = selectedResolution == DuplicatePlaylistResolution.MERGE_MISSING_TRACKS,
                    colors = colors,
                    onClick = { onSelectResolution(DuplicatePlaylistResolution.MERGE_MISSING_TRACKS) },
                    modifier = Modifier.weight(1f)
                )
                ResolutionChip(
                    label = "Import Copy",
                    selected = selectedResolution == DuplicatePlaylistResolution.CREATE_COPY,
                    colors = colors,
                    onClick = { onSelectResolution(DuplicatePlaylistResolution.CREATE_COPY) },
                    modifier = Modifier.weight(1f)
                )
                ResolutionChip(
                    label = "Open Existing",
                    selected = selectedResolution == DuplicatePlaylistResolution.OPEN_EXISTING,
                    colors = colors,
                    onClick = onOpenExistingNow,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ResolutionChip(
    label: String,
    selected: Boolean,
    colors: EditorialColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.accentStrong else colors.surface,
        border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
        modifier = modifier.height(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = if (selected) colors.onAccentStrong else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PreviewTrackSelectionRow(
    track: ImportedTrackCandidate,
    isSelected: Boolean,
    colors: EditorialColors,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(0.75.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = track.isAvailable, onClick = onToggle)
            .testTag("preview_track_row_${track.orderIndex}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected && track.isAvailable,
                onCheckedChange = { if (track.isAvailable) onToggle() },
                enabled = track.isAvailable,
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.accentStrong,
                    checkmarkColor = colors.onAccentStrong,
                    uncheckedColor = colors.textMuted
                )
            )
            OnlineTrackThumbnail(
                artworkUrl = track.artworkUrl,
                title = track.title,
                kind = OnlineItemKind.TRACK,
                colors = colors,
                size = 44.dp,
                cornerRadius = 10.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = if (track.isAvailable) colors.textPrimary else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    append(track.artist)
                    if (track.album.isNotBlank() && !track.album.equals(track.directProviderName, ignoreCase = true)) {
                        append(" • ").append(track.album)
                    }
                    if (track.durationMs > 0L) {
                        append(" • ").append(formatImportDuration(track.durationMs))
                    }
                }
                Text(
                    text = meta,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!track.isAvailable && !track.unavailableReason.isNullOrBlank()) {
                    Text(
                        text = track.unavailableReason,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = Color(0xFFE05252),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ActiveImportJobProgressCard(
    job: PlaylistImportJobSummary,
    colors: EditorialColors,
    onCancel: () -> Unit,
    onRetryFailed: () -> Unit,
    onFinalize: () -> Unit,
    onOpenPlaylist: (Long) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist_import_progress_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OnlineTrackThumbnail(
                    artworkUrl = job.artworkUrl,
                    title = job.title,
                    kind = OnlineItemKind.PLAYLIST,
                    colors = colors,
                    size = 56.dp,
                    cornerRadius = 14.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    ProviderPillBadge(provider = job.provider, colors = colors)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = job.title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = jobStatusSubtitle(job),
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }

            if (job.status == PlaylistImportJobStatus.IMPORTING) {
                LinearProgressIndicator(
                    progress = { job.progressFraction },
                    color = colors.accentStrong,
                    trackColor = colors.accentPill.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
            }

            // Counters Row: Processed / Matched / Uncertain / Unavailable
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ImportStatChip(
                    label = "Processed",
                    value = "${job.processedTracks}/${job.selectedTracks}",
                    tint = colors.textPrimary,
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
                ImportStatChip(
                    label = "Matched",
                    value = job.matchedTracks.toString(),
                    tint = Color(0xFF1DB954),
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
                ImportStatChip(
                    label = "Review",
                    value = job.uncertainTracks.toString(),
                    tint = Color(0xFFE5A00D),
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
                ImportStatChip(
                    label = "Unavailable",
                    value = (job.unavailableTracks + job.failedTracks).toString(),
                    tint = Color(0xFFE05252),
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!job.errorMessage.isNullOrBlank()) {
                Text(
                    text = job.errorMessage,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (job.status) {
                    PlaylistImportJobStatus.IMPORTING -> {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("playlist_import_cancel_button")
                        ) {
                            Text("Cancel Import", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                    PlaylistImportJobStatus.READY_FOR_REVIEW -> {
                        Button(
                            onClick = onFinalize,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentStrong,
                                contentColor = colors.onAccentStrong
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("playlist_import_finalize_button")
                        ) {
                            Text("Complete Import", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                        }
                        if (job.failedTracks > 0 || job.unavailableTracks > 0) {
                            OutlinedButton(
                                onClick = onRetryFailed,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("playlist_import_retry_failed_button")
                            ) {
                                Text("Retry", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    PlaylistImportJobStatus.COMPLETED,
                    PlaylistImportJobStatus.COMPLETED_WITH_WARNINGS -> {
                        job.mayurPlaylistId?.let { plId ->
                            Button(
                                onClick = { onOpenPlaylist(plId) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accentStrong,
                                    contentColor = colors.onAccentStrong
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("playlist_import_open_playlist_button")
                            ) {
                                Text("Open Playlist", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (job.failedTracks > 0 || job.unavailableTracks > 0) {
                            OutlinedButton(
                                onClick = onRetryFailed,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("playlist_import_retry_failed_button")
                            ) {
                                Text("Retry Missing", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    PlaylistImportJobStatus.CANCELLED,
                    PlaylistImportJobStatus.FAILED -> {
                        Button(
                            onClick = onRetryFailed,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentStrong,
                                contentColor = colors.onAccentStrong
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("playlist_import_retry_button")
                        ) {
                            Text("Resume / Retry Import", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                    PlaylistImportJobStatus.PREVIEWING -> Unit
                }
            }
        }
    }
}

@Composable
private fun ImportStatChip(
    label: String,
    value: String,
    tint: Color,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceTinted,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                color = tint
            )
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 10.5.sp,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ImportedTrackStatusRow(
    item: ImportedTrackReviewItem,
    colors: EditorialColors,
    onReviewClick: () -> Unit
) {
    val (icon, tint, badgeLabel) = when (item.matchStatus) {
        TrackMatchStatus.MATCHED_EXACT,
        TrackMatchStatus.MANUAL_OVERRIDE -> Triple(Icons.Rounded.CheckCircle, Color(0xFF1DB954), "Matched")
        TrackMatchStatus.MATCHED_UNCERTAIN -> Triple(
            Icons.Rounded.HelpOutline,
            Color(0xFFE5A00D),
            "Review ${(item.matchConfidence * 100).toInt()}%"
        )
        TrackMatchStatus.UNAVAILABLE -> Triple(Icons.Rounded.ErrorOutline, Color(0xFFE05252), "Unavailable")
        TrackMatchStatus.FAILED -> Triple(Icons.Rounded.WarningAmber, Color(0xFFE05252), "Failed")
        TrackMatchStatus.PENDING -> Triple(Icons.Rounded.HelpOutline, colors.textMuted, "Pending")
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(
            0.75.dp,
            if (item.matchStatus == TrackMatchStatus.MATCHED_UNCERTAIN) Color(0xFFE5A00D).copy(alpha = 0.55f)
            else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onReviewClick)
            .testTag("imported_track_status_row_${item.trackOrder}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = badgeLabel, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.originalTitle,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.originalArtist,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.matchedCandidate != null && item.matchStatus == TrackMatchStatus.MATCHED_UNCERTAIN) {
                    Text(
                        text = "Matched to: ${item.matchedCandidate.title} • ${item.matchedCandidate.artist}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = Color(0xFFE5A00D),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (!item.errorReason.isNullOrBlank() && item.matchedCandidate == null) {
                    Text(
                        text = item.errorReason,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = Color(0xFFE05252),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(onClick = onReviewClick) {
                Text(
                    text = if (item.matchStatus == TrackMatchStatus.MATCHED_EXACT) "Change" else "Review",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = colors.accentStrong
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackMatchReviewSheet(
    item: ImportedTrackReviewItem,
    manualSearchResults: List<TrackMatchCandidate>,
    isSearching: Boolean,
    searchError: String?,
    colors: EditorialColors,
    onSearch: (String) -> Unit,
    onSelectCandidate: (TrackMatchCandidate) -> Unit,
    onMarkUnavailable: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember(item.rowId) { mutableStateOf("${item.originalArtist} ${item.originalTitle}".trim()) }

    LaunchedEffect(item.rowId) {
        if (item.alternates.isEmpty() && manualSearchResults.isEmpty()) {
            onSearch(query)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("track_match_review_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Review Track Match",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Original: ${item.originalTitle} — ${item.originalArtist}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.5.sp,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close review", tint = colors.textSecondary)
                }
            }

            // Manual replacement search bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search MAYUR online sources...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentStrong,
                        unfocusedBorderColor = colors.cardBorder,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = { onSearch(query) },
                    shape = CircleShape,
                    color = colors.accentStrong,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("review_manual_search_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search replacement", tint = colors.onAccentStrong)
                    }
                }
            }

            if (isSearching) {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accentStrong, modifier = Modifier.size(28.dp))
                }
            }

            if (!searchError.isNullOrBlank()) {
                Text(text = searchError, fontFamily = PlusJakartaFontFamily, fontSize = 12.sp, color = colors.textSecondary)
            }

            val combinedCandidates = remember(item.alternates, manualSearchResults) {
                (manualSearchResults + item.alternates).distinctBy { it.contentUrl }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(combinedCandidates, key = { idx, cand -> "${cand.contentUrl}_$idx" }) { _, cand ->
                    val isCurrentMatch = item.matchedCandidate?.contentUrl == cand.contentUrl
                    Surface(
                        onClick = {
                            onSelectCandidate(cand)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isCurrentMatch) colors.accentPill.copy(alpha = 0.5f) else colors.surfaceTinted,
                        border = BorderStroke(
                            0.75.dp,
                            if (isCurrentMatch) colors.accentStrong else colors.cardBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OnlineTrackThumbnail(
                                artworkUrl = cand.artworkUrl,
                                title = cand.title,
                                kind = OnlineItemKind.TRACK,
                                colors = colors,
                                size = 44.dp,
                                cornerRadius = 10.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cand.title,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = buildString {
                                    append(cand.artist)
                                    append(" • ").append(cand.providerName)
                                    if (cand.durationMs > 0L) {
                                        append(" • ").append(formatImportDuration(cand.durationMs))
                                    }
                                    append(" • ").append("${(cand.confidence * 100).toInt()}%")
                                }
                                Text(
                                    text = sub,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.5.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isCurrentMatch) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = colors.accentStrong)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = colors.cardBorder)

            OutlinedButton(
                onClick = {
                    onMarkUnavailable()
                    onDismiss()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("review_mark_unavailable_button")
            ) {
                Text(
                    text = "Keep Unavailable (Skip This Track)",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE05252)
                )
            }
        }
    }
}

internal fun jobStatusSubtitle(job: PlaylistImportJobSummary): String {
    return when (job.status) {
        PlaylistImportJobStatus.PREVIEWING -> "Loading playlist metadata..."
        PlaylistImportJobStatus.READY_FOR_REVIEW -> if (job.uncertainTracks > 0) {
            "${job.uncertainTracks} uncertain match(es) ready for review"
        } else {
            "Ready to finalize into MAYUR"
        }
        PlaylistImportJobStatus.IMPORTING -> "Matching tracks in background (${job.processedTracks}/${job.selectedTracks})..."
        PlaylistImportJobStatus.COMPLETED -> "Completed • ${job.matchedTracks} tracks imported"
        PlaylistImportJobStatus.COMPLETED_WITH_WARNINGS -> "Imported with ${job.unavailableTracks + job.failedTracks} unavailable track(s)"
        PlaylistImportJobStatus.CANCELLED -> "Cancelled (${job.processedTracks}/${job.selectedTracks} processed)"
        PlaylistImportJobStatus.FAILED -> "Import paused or failed — tap Retry to resume"
    }
}

internal fun formatImportDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSec = durationMs / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
