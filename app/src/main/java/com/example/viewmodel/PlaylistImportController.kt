package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import data.playlistimport.ExistingImportedPlaylistMatch
import data.playlistimport.PlaylistImportRepository
import data.playlistimport.PlaylistImportWorker
import domain.playlistimport.DuplicatePlaylistResolution
import domain.playlistimport.ImportedPlaylistPreview
import domain.playlistimport.ImportedTrackReviewItem
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.PlaylistImportJobStatus
import domain.playlistimport.PlaylistImportJobSummary
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.PlaylistImportResult
import domain.playlistimport.PlaylistImportUrlParser
import domain.playlistimport.TrackMatchCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaylistImportUiState(
    val urlInput: String = "",
    val detectedProvider: PlaylistImportProvider? = null,
    val isPreviewLoading: Boolean = false,
    val previewLoadedCount: Int = 0,
    val previewReportedTotal: Int = 0,
    val preview: ImportedPlaylistPreview? = null,
    val selectedPreviewOrderIndices: Set<Int> = emptySet(),
    val customPlaylistTitle: String = "",
    val duplicateMatch: ExistingImportedPlaylistMatch? = null,
    val duplicateResolution: DuplicatePlaylistResolution = DuplicatePlaylistResolution.MERGE_MISSING_TRACKS,
    val activeJobId: String? = null,
    val error: PlaylistImportError? = null,
    val statusBanner: String? = null,
    val isSpotifyOAuthConnected: Boolean = false,
    val hasSpotifyClientId: Boolean = false,
    val manualSearchQuery: String = "",
    val isManualSearching: Boolean = false,
    val manualSearchResults: List<TrackMatchCandidate> = emptyList(),
    val manualSearchError: String? = null,
    val pendingOpenImportScreen: Boolean = false
)

/**
 * Self-contained controller coordinating MAYUR's Playlist Import UX, Room-backed import jobs,
 * WorkManager background matching, manual review overrides, Spotify OAuth PKCE, and share-link intake.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistImportController(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val repository: PlaylistImportRepository
) {

    private val _uiState = MutableStateFlow(
        PlaylistImportUiState(
            isSpotifyOAuthConnected = repository.isSpotifyOAuthConnected(),
            hasSpotifyClientId = repository.hasSpotifyClientIdConfigured()
        )
    )
    val uiState: StateFlow<PlaylistImportUiState> = _uiState.asStateFlow()

    val recentJobs: StateFlow<List<PlaylistImportJobSummary>> = repository.allImportJobsFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val activeJobIdFlow = MutableStateFlow<String?>(null)

    val activeJobSummary: StateFlow<PlaylistImportJobSummary?> = activeJobIdFlow
        .flatMapLatest { id -> if (id.isNullOrBlank()) flowOf(null) else repository.observeJob(id) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val activeJobTracks: StateFlow<List<ImportedTrackReviewItem>> = activeJobIdFlow
        .flatMapLatest { id -> if (id.isNullOrBlank()) flowOf(emptyList()) else repository.observeJobTracks(id) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var previewJob: Job? = null
    private var foregroundExecutionJob: Job? = null
    private var manualSearchJob: Job? = null

    fun refreshSpotifyAuthStatus() {
        _uiState.update {
            it.copy(
                isSpotifyOAuthConnected = repository.isSpotifyOAuthConnected(),
                hasSpotifyClientId = repository.hasSpotifyClientIdConfigured()
            )
        }
    }

    fun updateUrlInput(raw: String) {
        val detected = PlaylistImportUrlParser.detectProviderOrNull(raw)
        _uiState.update {
            it.copy(
                urlInput = raw,
                detectedProvider = detected,
                error = null,
                statusBanner = null
            )
        }
    }

    fun consumePendingOpenImportScreen() {
        _uiState.update { it.copy(pendingOpenImportScreen = false) }
    }

    /**
     * Handles incoming Android `ACTION_SEND` text share links and opens the Playlist Import flow.
     */
    fun handleSharedPlaylistText(sharedText: String?): Boolean {
        val extracted = PlaylistImportUrlParser.extractCandidateUrlFromSharedText(sharedText) ?: return false
        updateUrlInput(extracted)
        _uiState.update { it.copy(pendingOpenImportScreen = true) }
        fetchPreviewForCurrentUrl()
        return true
    }

    fun clearPreviewAndReset() {
        previewJob?.cancel()
        activeJobIdFlow.value = null
        _uiState.update {
            it.copy(
                isPreviewLoading = false,
                previewLoadedCount = 0,
                previewReportedTotal = 0,
                preview = null,
                selectedPreviewOrderIndices = emptySet(),
                customPlaylistTitle = "",
                duplicateMatch = null,
                activeJobId = null,
                error = null,
                statusBanner = null
            )
        }
    }

    fun cancelPreviewLoading() {
        previewJob?.cancel()
        _uiState.update {
            it.copy(
                isPreviewLoading = false,
                statusBanner = "Preview loading cancelled."
            )
        }
    }

    fun fetchPreviewForCurrentUrl() {
        val raw = _uiState.value.urlInput.trim()
        val parsedResult = PlaylistImportUrlParser.parse(raw)
        if (parsedResult is PlaylistImportResult.Failure) {
            _uiState.update { it.copy(error = parsedResult.error, isPreviewLoading = false) }
            return
        }
        val parsed = (parsedResult as PlaylistImportResult.Success).data

        previewJob?.cancel()
        activeJobIdFlow.value = null
        _uiState.update {
            it.copy(
                detectedProvider = parsed.provider,
                isPreviewLoading = true,
                previewLoadedCount = 0,
                previewReportedTotal = 0,
                preview = null,
                duplicateMatch = null,
                activeJobId = null,
                error = null,
                statusBanner = null
            )
        }

        previewJob = scope.launch {
            try {
                val result = repository.previewParsedUrl(parsed) { loaded, total ->
                    _uiState.update {
                        it.copy(previewLoadedCount = loaded, previewReportedTotal = total)
                    }
                }
                when (result) {
                    is PlaylistImportResult.Success -> {
                        val preview = result.data
                        val duplicate = repository.findDuplicatePlaylist(
                            provider = preview.provider,
                            providerPlaylistId = preview.playlistId,
                            sourceUrl = preview.sourceUrl
                        )
                        val defaultSelection = preview.tracks
                            .filter { it.isAvailable }
                            .map { it.orderIndex }
                            .toSet()
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                preview = preview,
                                selectedPreviewOrderIndices = defaultSelection,
                                customPlaylistTitle = preview.title,
                                duplicateMatch = duplicate,
                                duplicateResolution = if (duplicate != null) {
                                    DuplicatePlaylistResolution.MERGE_MISSING_TRACKS
                                } else {
                                    DuplicatePlaylistResolution.CREATE_COPY
                                },
                                error = null,
                                statusBanner = preview.warningMessage
                            )
                        }
                    }
                    is PlaylistImportResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                error = result.error
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isPreviewLoading = false) }
            }
        }
    }

    fun importFromExportedFile(uri: Uri) {
        previewJob?.cancel()
        activeJobIdFlow.value = null
        val displayName = resolveDisplayName(uri) ?: "Imported Playlist"
        _uiState.update {
            it.copy(
                isPreviewLoading = true,
                preview = null,
                activeJobId = null,
                error = null,
                statusBanner = "Reading exported playlist file..."
            )
        }
        previewJob = scope.launch {
            when (val res = repository.previewFromExportedFile(appContext, uri, displayName)) {
                is PlaylistImportResult.Success -> {
                    val preview = res.data
                    val duplicate = repository.findDuplicatePlaylist(
                        provider = preview.provider,
                        providerPlaylistId = preview.playlistId,
                        sourceUrl = preview.sourceUrl
                    )
                    val defaultSelection = preview.tracks.filter { it.isAvailable }.map { it.orderIndex }.toSet()
                    _uiState.update {
                        it.copy(
                            isPreviewLoading = false,
                            detectedProvider = PlaylistImportProvider.EXPORTED_FILE,
                            preview = preview,
                            selectedPreviewOrderIndices = defaultSelection,
                            customPlaylistTitle = preview.title,
                            duplicateMatch = duplicate,
                            error = null,
                            statusBanner = "Loaded ${preview.tracks.size} track(s) from \"$displayName\"."
                        )
                    }
                }
                is PlaylistImportResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isPreviewLoading = false,
                            error = res.error,
                            statusBanner = null
                        )
                    }
                }
            }
        }
    }

    fun updateCustomPlaylistTitle(title: String) {
        _uiState.update { it.copy(customPlaylistTitle = title) }
    }

    fun setDuplicateResolution(resolution: DuplicatePlaylistResolution) {
        _uiState.update { it.copy(duplicateResolution = resolution) }
    }

    fun togglePreviewTrackSelection(orderIndex: Int) {
        _uiState.update { state ->
            val current = state.selectedPreviewOrderIndices.toMutableSet()
            if (!current.add(orderIndex)) {
                current.remove(orderIndex)
            }
            state.copy(selectedPreviewOrderIndices = current)
        }
    }

    fun selectAllPreviewTracks(selectAll: Boolean) {
        _uiState.update { state ->
            val preview = state.preview ?: return@update state
            val next = if (selectAll) {
                preview.tracks.filter { it.isAvailable }.map { it.orderIndex }.toSet()
            } else {
                emptySet()
            }
            state.copy(selectedPreviewOrderIndices = next)
        }
    }

    /**
     * Starts importing the previewed playlist.
     * - Direct YouTube/YouTube Music playlists with playable items finalize rapidly without redundant re-search.
     * - Spotify/exported playlists (and large playlists) run via WorkManager so progress survives app closure.
     */
    fun startImportFromPreview() {
        val state = _uiState.value
        val preview = state.preview ?: return
        val selected = state.selectedPreviewOrderIndices
        if (selected.isEmpty()) {
            _uiState.update {
                it.copy(error = PlaylistImportError.EmptyPlaylist("Select at least one track to import."))
            }
            return
        }

        val duplicateRes = if (state.duplicateMatch != null) {
            state.duplicateResolution
        } else {
            DuplicatePlaylistResolution.CREATE_COPY
        }

        scope.launch {
            val jobId = repository.createImportJobFromPreview(
                preview = preview,
                selectedOrderIndices = selected,
                customTitle = state.customPlaylistTitle
            )
            activeJobIdFlow.value = jobId
            _uiState.update {
                it.copy(
                    activeJobId = jobId,
                    preview = null,
                    error = null,
                    statusBanner = "Starting playlist import..."
                )
            }

            val needsTrackSearch = preview.provider == PlaylistImportProvider.SPOTIFY ||
                preview.provider == PlaylistImportProvider.EXPORTED_FILE

            if (needsTrackSearch) {
                // Delegate to WorkManager so large matching jobs persist cleanly even if the app closes
                PlaylistImportWorker.enqueue(
                    context = appContext,
                    jobId = jobId,
                    retryOnlyFailed = false,
                    duplicateResolution = duplicateRes,
                    autoFinalizeIfNoUncertain = true
                )
            } else {
                // Direct YouTube / YouTube Music tracks are already resolved to canonical NewPipe content URLs
                foregroundExecutionJob?.cancel()
                foregroundExecutionJob = scope.launch {
                    repository.finalizeJobToNativePlaylist(
                        jobId = jobId,
                        duplicateResolution = duplicateRes,
                        includeUncertainMatches = true
                    )
                }
            }
        }
    }

    fun openExistingJob(jobId: String) {
        activeJobIdFlow.value = jobId
        _uiState.update {
            it.copy(
                activeJobId = jobId,
                preview = null,
                error = null,
                statusBanner = null
            )
        }
    }

    fun cancelActiveImport() {
        val jobId = activeJobIdFlow.value ?: return
        foregroundExecutionJob?.cancel()
        PlaylistImportWorker.cancel(appContext, jobId)
        scope.launch {
            repository.cancelImportJob(jobId)
            _uiState.update { it.copy(statusBanner = "Import cancelled.") }
        }
    }

    fun retryFailedOrPendingTracks(jobId: String = activeJobIdFlow.value.orEmpty()) {
        if (jobId.isBlank()) return
        val resolution = _uiState.value.duplicateResolution
        activeJobIdFlow.value = jobId
        _uiState.update {
            it.copy(
                activeJobId = jobId,
                error = null,
                statusBanner = "Retrying unavailable or failed tracks..."
            )
        }
        PlaylistImportWorker.enqueue(
            context = appContext,
            jobId = jobId,
            retryOnlyFailed = true,
            duplicateResolution = resolution,
            autoFinalizeIfNoUncertain = true
        )
    }

    fun applyManualTrackCandidate(rowId: Long, candidate: TrackMatchCandidate) {
        scope.launch {
            repository.applyManualTrackOverride(rowId, candidate)
            _uiState.update { it.copy(statusBanner = "Updated match to \"${candidate.title}\".") }
        }
    }

    fun markTrackUnavailable(rowId: Long) {
        scope.launch {
            repository.markTrackUnavailable(rowId)
            _uiState.update { it.copy(statusBanner = "Track marked unavailable and will be skipped.") }
        }
    }

    fun searchManualReplacement(
        query: String,
        originalTitle: String,
        originalArtist: String,
        originalDurationMs: Long
    ) {
        manualSearchJob?.cancel()
        _uiState.update {
            it.copy(
                manualSearchQuery = query,
                isManualSearching = true,
                manualSearchError = null
            )
        }
        manualSearchJob = scope.launch {
            when (val res = repository.searchManualReplacementCandidates(query, originalTitle, originalArtist, originalDurationMs)) {
                is PlaylistImportResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isManualSearching = false,
                            manualSearchResults = res.data,
                            manualSearchError = if (res.data.isEmpty()) "No matching online tracks found." else null
                        )
                    }
                }
                is PlaylistImportResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isManualSearching = false,
                            manualSearchError = res.error.userMessage
                        )
                    }
                }
            }
        }
    }

    fun clearManualSearch() {
        manualSearchJob?.cancel()
        _uiState.update {
            it.copy(
                manualSearchQuery = "",
                isManualSearching = false,
                manualSearchResults = emptyList(),
                manualSearchError = null
            )
        }
    }

    fun finalizeReviewedJob(
        jobId: String = activeJobIdFlow.value.orEmpty(),
        includeUncertainMatches: Boolean = true
    ) {
        if (jobId.isBlank()) return
        val resolution = _uiState.value.duplicateResolution
        scope.launch {
            when (val res = repository.finalizeJobToNativePlaylist(jobId, resolution, includeUncertainMatches)) {
                is PlaylistImportResult.Success -> {
                    val statusMsg = if (res.data.status == PlaylistImportJobStatus.COMPLETED) {
                        "Playlist \"${res.data.title}\" imported into MAYUR!"
                    } else {
                        res.data.errorMessage ?: "Playlist imported with some unavailable tracks."
                    }
                    _uiState.update { it.copy(statusBanner = statusMsg, error = null) }
                }
                is PlaylistImportResult.Failure -> {
                    _uiState.update { it.copy(error = res.error) }
                }
            }
        }
    }

    fun deleteImportHistoryJob(jobId: String) {
        scope.launch {
            if (activeJobIdFlow.value == jobId) {
                activeJobIdFlow.value = null
                _uiState.update { it.copy(activeJobId = null) }
            }
            repository.deleteImportJob(jobId)
        }
    }

    fun createSpotifyAuthUri(): Uri? {
        return repository.createSpotifyAuthorizationUri()
    }

    fun disconnectSpotifyOAuth() {
        repository.disconnectSpotifyOAuth()
        refreshSpotifyAuthStatus()
        _uiState.update { it.copy(statusBanner = "Disconnected Spotify account.") }
    }

    /**
     * Handles the OAuth 2.0 PKCE redirect URI `mayur://spotify-callback?code=...&state=...`.
     */
    fun handleSpotifyOAuthCallback(uri: Uri?): Boolean {
        if (uri == null || !uri.scheme.equals("mayur", ignoreCase = true) ||
            !uri.host.equals("spotify-callback", ignoreCase = true)
        ) {
            return false
        }
        val errorParam = uri.getQueryParameter("error")
        if (!errorParam.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    pendingOpenImportScreen = true,
                    error = PlaylistImportError.SpotifyAuthRequired("Spotify sign-in was cancelled ($errorParam).")
                )
            }
            return true
        }
        val code = uri.getQueryParameter("code")?.trim().orEmpty()
        val state = uri.getQueryParameter("state")?.trim()
        if (code.isBlank()) return false

        _uiState.update { it.copy(pendingOpenImportScreen = true, statusBanner = "Completing Spotify connection...") }
        scope.launch {
            when (val res = repository.completeSpotifyOAuth(code, state)) {
                is PlaylistImportResult.Success -> {
                    refreshSpotifyAuthStatus()
                    _uiState.update {
                        it.copy(
                            error = null,
                            statusBanner = "Spotify connected! Loading your playlist..."
                        )
                    }
                    if (_uiState.value.urlInput.isNotBlank()) {
                        fetchPreviewForCurrentUrl()
                    }
                }
                is PlaylistImportResult.Failure -> {
                    refreshSpotifyAuthStatus()
                    _uiState.update { it.copy(error = res.error, statusBanner = null) }
                }
            }
        }
        return true
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
