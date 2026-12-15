package ui.playlistimport

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.PlaylistImportController
import domain.online.OnlineItemKind
import domain.playlistimport.ImportedTrackReviewItem
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.TrackMatchStatus
import ui.online.OnlineTrackThumbnail
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors

@Composable
fun PlaylistImportScreen(
    controller: PlaylistImportController,
    onBack: () -> Unit,
    onOpenImportedPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalEditorialColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val uiState by controller.uiState.collectAsStateWithLifecycle()
    val recentJobs by controller.recentJobs.collectAsStateWithLifecycle()
    val activeJob by controller.activeJobSummary.collectAsStateWithLifecycle()
    val activeTracks by controller.activeJobTracks.collectAsStateWithLifecycle()

    var trackPendingReview by remember { mutableStateOf<ImportedTrackReviewItem?>(null) }

    val exportedFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            controller.importFromExportedFile(uri)
        }
    }

    LaunchedEffect(Unit) {
        controller.refreshSpotifyAuthStatus()
    }

    BackHandler {
        if (uiState.preview != null || uiState.activeJobId != null) {
            controller.clearPreviewAndReset()
        } else {
            onBack()
        }
    }

    fun launchSpotifyOAuth() {
        val authUri = controller.createSpotifyAuthUri() ?: return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .testTag("playlist_import_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        ui.backdrop.DynamicBackdropLayer(
            screenId = domain.backdrop.BackdropScreenId.PLAYLIST_IMPORT,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onBack() }
                        .testTag("playlist_import_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.playlist_import_back_desc),
                            tint = colors.textPrimary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.playlist_import_title),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = stringResource(R.string.playlist_import_subtitle),
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
                if (uiState.isSpotifyOAuthConnected) {
                    IconButton(
                        onClick = { controller.disconnectSpotifyOAuth() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("spotify_oauth_disconnect_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Logout,
                            contentDescription = stringResource(R.string.playlist_import_disconnect_spotify),
                            tint = colors.textSecondary
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. URL Paste & Exported File Card
                item(key = "url_input_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.playlist_import_paste_header),
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    color = colors.textPrimary
                                )
                                uiState.detectedProvider?.let { provider ->
                                    ProviderPillBadge(
                                        provider = provider,
                                        colors = colors,
                                        modifier = Modifier.testTag("playlist_import_provider_badge")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = uiState.urlInput,
                                onValueChange = { controller.updateUrlInput(it) },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.playlist_import_url_hint),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 13.sp,
                                        color = colors.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Link, contentDescription = null, tint = colors.accentStrong)
                                },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (uiState.urlInput.isNotEmpty()) {
                                            IconButton(onClick = { controller.updateUrlInput("") }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Clear URL", tint = colors.textSecondary)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                val clip = clipboard.getText()?.text?.toString().orEmpty()
                                                if (clip.isNotBlank()) controller.updateUrlInput(clip)
                                            },
                                            modifier = Modifier.testTag("playlist_import_paste_button")
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste link", tint = colors.accentStrong)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accentStrong,
                                    unfocusedBorderColor = colors.cardBorder,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("playlist_import_url_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { controller.fetchPreviewForCurrentUrl() },
                                    enabled = uiState.urlInput.isNotBlank() && !uiState.isPreviewLoading,
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentStrong,
                                        contentColor = colors.onAccentStrong
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("playlist_import_preview_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.playlist_import_preview_cta),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        exportedFileLauncher.launch(
                                            arrayOf(
                                                "text/csv",
                                                "text/comma-separated-values",
                                                "application/json",
                                                "audio/x-mpegurl",
                                                "application/vnd.apple.mpegurl",
                                                "text/plain",
                                                "*/*"
                                            )
                                        )
                                    },
                                    enabled = !uiState.isPreviewLoading,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("playlist_import_file_button")
                                ) {
                                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("File", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                                }
                            }

                            Text(
                                text = stringResource(R.string.playlist_import_supported_hint),
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                // 2. Preview Loading Indicator
                if (uiState.isPreviewLoading) {
                    item(key = "preview_loading") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colors.surface,
                            border = BorderStroke(0.75.dp, colors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accentStrong,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Fetching playlist tracks...",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = colors.textPrimary
                                    )
                                    val countText = if (uiState.previewLoadedCount > 0) {
                                        "Loaded ${uiState.previewLoadedCount}" +
                                            if (uiState.previewReportedTotal > 0) " of ${uiState.previewReportedTotal} tracks" else " tracks"
                                    } else {
                                        "Reading playlist metadata and track pages"
                                    }
                                    Text(
                                        text = countText,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                }
                                TextButton(onClick = { controller.cancelPreviewLoading() }) {
                                    Text("Cancel", color = colors.accentStrong)
                                }
                            }
                        }
                    }
                }

                // 3. Status Banner
                uiState.statusBanner?.takeIf { it.isNotBlank() && uiState.error == null }?.let { banner ->
                    item(key = "status_banner") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.accentPill.copy(alpha = 0.45f),
                            border = BorderStroke(0.75.dp, colors.accentStrong.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = banner,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.5.sp,
                                color = colors.textPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // 4. Error / Spotify Limitation Card
                uiState.error?.let { err ->
                    item(key = "error_card") {
                        ImportErrorAndRecoveryCard(
                            error = err,
                            hasSpotifyClientId = uiState.hasSpotifyClientId,
                            colors = colors,
                            onRetry = { controller.fetchPreviewForCurrentUrl() },
                            onConnectSpotify = { launchSpotifyOAuth() },
                            onImportExportedFile = {
                                exportedFileLauncher.launch(arrayOf("text/csv", "application/json", "text/plain", "*/*"))
                            }
                        )
                    }
                }

                // 5. Playlist Preview & Track Selection
                uiState.preview?.let { preview ->
                    item(key = "preview_header_card") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = colors.surface,
                            border = BorderStroke(0.75.dp, colors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("playlist_import_preview_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OnlineTrackThumbnail(
                                        artworkUrl = preview.artworkUrl,
                                        title = preview.title,
                                        kind = OnlineItemKind.PLAYLIST,
                                        colors = colors,
                                        size = 64.dp,
                                        cornerRadius = 16.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        ProviderPillBadge(provider = preview.provider, colors = colors)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = preview.title,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 18.sp,
                                            color = colors.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sub = buildString {
                                            if (preview.creatorName.isNotBlank()) append("${preview.creatorName} • ")
                                            append("${preview.tracks.size} tracks")
                                            if (preview.unavailableCount > 0) {
                                                append(" • ${preview.unavailableCount} unavailable")
                                            }
                                        }
                                        Text(
                                            text = sub,
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = uiState.customPlaylistTitle,
                                    onValueChange = { controller.updateCustomPlaylistTitle(it) },
                                    label = { Text("MAYUR Playlist Name") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.accentStrong,
                                        unfocusedBorderColor = colors.cardBorder,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                uiState.duplicateMatch?.let { dup ->
                                    DuplicatePlaylistWarningCard(
                                        match = dup,
                                        selectedResolution = uiState.duplicateResolution,
                                        colors = colors,
                                        onSelectResolution = { controller.setDuplicateResolution(it) },
                                        onOpenExistingNow = { onOpenImportedPlaylist(dup.mayurPlaylistId) }
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${uiState.selectedPreviewOrderIndices.size} of ${preview.tracks.size} selected",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        color = colors.textSecondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = { controller.selectAllPreviewTracks(true) },
                                            modifier = Modifier.testTag("preview_select_all_button")
                                        ) {
                                            Icon(Icons.Rounded.CheckBox, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("All", color = colors.accentStrong)
                                        }
                                        TextButton(
                                            onClick = { controller.selectAllPreviewTracks(false) },
                                            modifier = Modifier.testTag("preview_deselect_all_button")
                                        ) {
                                            Icon(Icons.Rounded.Deselect, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("None", color = colors.textSecondary)
                                        }
                                    }
                                }

                                Button(
                                    onClick = { controller.startImportFromPreview() },
                                    enabled = uiState.selectedPreviewOrderIndices.isNotEmpty(),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentStrong,
                                        contentColor = colors.onAccentStrong
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("playlist_import_start_button")
                                ) {
                                    Icon(Icons.Rounded.DownloadDone, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Import ${uiState.selectedPreviewOrderIndices.size} Track(s) to MAYUR",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    items(preview.tracks, key = { "prev_${it.orderIndex}_${it.sourceTrackId}" }) { track ->
                        PreviewTrackSelectionRow(
                            track = track,
                            isSelected = track.orderIndex in uiState.selectedPreviewOrderIndices,
                            colors = colors,
                            onToggle = { controller.togglePreviewTrackSelection(track.orderIndex) }
                        )
                    }
                }

                // 6. Active Import Job Progress & Track Review List
                activeJob?.let { job ->
                    item(key = "active_job_card") {
                        ActiveImportJobProgressCard(
                            job = job,
                            colors = colors,
                            onCancel = { controller.cancelActiveImport() },
                            onRetryFailed = { controller.retryFailedOrPendingTracks(job.jobId) },
                            onFinalize = { controller.finalizeReviewedJob(job.jobId, includeUncertainMatches = true) },
                            onOpenPlaylist = onOpenImportedPlaylist
                        )
                    }

                    if (activeTracks.isNotEmpty()) {
                        val uncertainOrFailed = activeTracks.filter {
                            it.matchStatus == TrackMatchStatus.MATCHED_UNCERTAIN ||
                                it.matchStatus == TrackMatchStatus.UNAVAILABLE ||
                                it.matchStatus == TrackMatchStatus.FAILED
                        }
                        val displayTracks = if (uncertainOrFailed.isNotEmpty()) {
                            uncertainOrFailed + activeTracks.filter { it !in uncertainOrFailed }
                        } else {
                            activeTracks
                        }

                        item(key = "active_tracks_header") {
                            Text(
                                text = if (uncertainOrFailed.isNotEmpty()) {
                                    "TRACK MATCH STATUS (${uncertainOrFailed.size} NEED ATTENTION)"
                                } else {
                                    "IMPORTED TRACKS (${activeTracks.size})"
                                },
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 1.sp,
                                color = colors.textMuted
                            )
                        }

                        items(displayTracks, key = { "job_track_${it.rowId}" }) { trackItem ->
                            ImportedTrackStatusRow(
                                item = trackItem,
                                colors = colors,
                                onReviewClick = {
                                    controller.clearManualSearch()
                                    trackPendingReview = trackItem
                                }
                            )
                        }
                    }
                }

                // 7. Recent / Resumable Import History
                if (uiState.preview == null && recentJobs.isNotEmpty()) {
                    item(key = "recent_jobs_header") {
                        Text(
                            text = "RECENT IMPORTS",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 1.1.sp,
                            color = colors.textMuted,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(recentJobs, key = { "hist_${it.jobId}" }) { job ->
                        Surface(
                            onClick = { controller.openExistingJob(job.jobId) },
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surface,
                            border = BorderStroke(
                                0.75.dp,
                                if (job.jobId == uiState.activeJobId) colors.accentStrong else colors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recent_import_job_${job.jobId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OnlineTrackThumbnail(
                                    artworkUrl = job.artworkUrl,
                                    title = job.title,
                                    kind = OnlineItemKind.PLAYLIST,
                                    colors = colors,
                                    size = 48.dp,
                                    cornerRadius = 12.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = job.title,
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${job.provider.displayName} • ${jobStatusSubtitle(job)}",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.5.sp,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { controller.deleteImportHistoryJob(job.jobId) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove import record",
                                        tint = colors.textMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Track Review Bottom Sheet
    trackPendingReview?.let { target ->
        val freshTarget = activeTracks.firstOrNull { it.rowId == target.rowId } ?: target
        TrackMatchReviewSheet(
            item = freshTarget,
            manualSearchResults = uiState.manualSearchResults,
            isSearching = uiState.isManualSearching,
            searchError = uiState.manualSearchError,
            colors = colors,
            onSearch = { q ->
                controller.searchManualReplacement(
                    query = q,
                    originalTitle = freshTarget.originalTitle,
                    originalArtist = freshTarget.originalArtist,
                    originalDurationMs = freshTarget.originalDurationMs
                )
            },
            onSelectCandidate = { candidate ->
                controller.applyManualTrackCandidate(freshTarget.rowId, candidate)
            },
            onMarkUnavailable = {
                controller.markTrackUnavailable(freshTarget.rowId)
            },
            onDismiss = {
                controller.clearManualSearch()
                trackPendingReview = null
            }
        )
    }
}

@Composable
private fun ImportErrorAndRecoveryCard(
    error: PlaylistImportError,
    hasSpotifyClientId: Boolean,
    colors: EditorialColors,
    onRetry: () -> Unit,
    onConnectSpotify: () -> Unit,
    onImportExportedFile: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFFE05252).copy(alpha = 0.10f),
        border = BorderStroke(1.dp, Color(0xFFE05252).copy(alpha = 0.40f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist_import_error_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFE05252),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = error.userMessage,
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val showSpotifyConnect = hasSpotifyClientId && (
                    error is PlaylistImportError.SpotifyAuthRequired ||
                        error is PlaylistImportError.SpotifyTokenExpired ||
                        error is PlaylistImportError.SpotifyCredentialsUnavailable
                    )
                if (showSpotifyConnect) {
                    Button(
                        onClick = onConnectSpotify,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1DB954),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("playlist_import_connect_spotify_button")
                    ) {
                        Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Connect Spotify", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                    }
                }

                if (error is PlaylistImportError.SpotifyCredentialsUnavailable ||
                    error is PlaylistImportError.SpotifyAuthRequired ||
                    error is PlaylistImportError.PlaylistPrivateOrUnavailable
                ) {
                    OutlinedButton(
                        onClick = onImportExportedFile,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("playlist_import_fallback_file_button")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import CSV/JSON", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                    }
                }

                if (error.isRetryable) {
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentStrong,
                            contentColor = colors.onAccentStrong
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("playlist_import_error_retry_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
