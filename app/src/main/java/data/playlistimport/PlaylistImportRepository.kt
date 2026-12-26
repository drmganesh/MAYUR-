package data.playlistimport

import android.content.Context
import android.net.Uri
import com.example.data.OnlinePlaylistEntity
import com.example.data.OnlinePlaylistTrackCrossRef
import com.example.data.OnlineTrackEntity
import com.example.data.SonoraDao
import data.online.NewPipeInitializer
import data.online.OnlineMusicRepository
import data.online.OnlineTrackMapper
import domain.online.OnlineMusicProvider
import domain.online.OnlineResult
import domain.online.OnlineSearchFilter
import domain.online.OnlineTrack
import domain.playlistimport.DuplicatePlaylistResolution
import domain.playlistimport.ImportedPlaylistPreview
import domain.playlistimport.ImportedTrackReviewItem
import domain.playlistimport.ParsedPlaylistUrl
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.PlaylistImportJobStatus
import domain.playlistimport.PlaylistImportJobSummary
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.PlaylistImportResult
import domain.playlistimport.PlaylistImportUrlParser
import domain.playlistimport.PlaylistTrackMatcher
import domain.playlistimport.TrackMatchCandidate
import domain.playlistimport.TrackMatchStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Search abstraction used by [PlaylistImportRepository] so track matching can search MAYUR's
 * live [OnlineMusicRepository] in production and deterministic fakes in Robolectric tests.
 */
fun interface PlaylistTrackSearchGateway {
    suspend fun searchTracks(query: String): OnlineResult<List<OnlineTrack>>
}

class OnlineRepositoryTrackSearchGateway(
    private val onlineMusicRepository: OnlineMusicRepository
) : PlaylistTrackSearchGateway {

    override suspend fun searchTracks(query: String): OnlineResult<List<OnlineTrack>> {
        val providers = onlineMusicRepository.getAvailableProviders()
        val ytMusic = providers.firstOrNull { it.key == OnlineMusicProvider.KEY_YOUTUBE_MUSIC }
            ?: providers.firstOrNull { it.key == OnlineMusicProvider.KEY_YOUTUBE }
            ?: providers.firstOrNull()
            ?: return OnlineResult.Error(
                kind = domain.online.OnlineErrorKind.UNSUPPORTED,
                message = "No online music providers are currently available.",
                isRetryable = false
            )

        val primaryResult = onlineMusicRepository.search(
            query = query,
            provider = ytMusic,
            filter = OnlineSearchFilter.SONGS
        )
        if (primaryResult is OnlineResult.Success && primaryResult.value.items.isNotEmpty()) {
            return OnlineResult.Success(primaryResult.value.items)
        }

        // Fallback to general YouTube search when YT Music songs filter returns no hits
        val ytFallback = providers.firstOrNull { it.key == OnlineMusicProvider.KEY_YOUTUBE && it.key != ytMusic.key }
        if (ytFallback != null) {
            val secondary = onlineMusicRepository.search(
                query = query,
                provider = ytFallback,
                filter = OnlineSearchFilter.SONGS
            )
            if (secondary is OnlineResult.Success) {
                return OnlineResult.Success(secondary.value.items)
            }
        }

        return when (primaryResult) {
            is OnlineResult.Success -> OnlineResult.Success(primaryResult.value.items)
            is OnlineResult.Error -> primaryResult
        }
    }
}

data class ExistingImportedPlaylistMatch(
    val mayurPlaylistId: Long,
    val playlistName: String,
    val existingTrackCount: Int
)

/**
 * Coordinates playlist previewing, duplicate detection, incremental Room persistence,
 * track matching, manual review overrides, retry of failed items, and finalization into
 * native MAYUR playlists ([OnlinePlaylistEntity] + [OnlinePlaylistTrackCrossRef]).
 */
class PlaylistImportRepository(
    private val sonoraDao: SonoraDao,
    private val importDao: PlaylistImportDao,
    private val spotifyImporter: SpotifyPlaylistImporter,
    private val youtubeImporter: YouTubePlaylistImporter,
    private val trackSearchGateway: PlaylistTrackSearchGateway
) {

    val allImportJobsFlow: Flow<List<PlaylistImportJobSummary>> =
        importDao.getAllJobsFlow().map { list -> list.map { it.toSummary() } }

    fun observeJob(jobId: String): Flow<PlaylistImportJobSummary?> =
        importDao.getJobFlow(jobId).map { it?.toSummary() }

    fun observeJobTracks(jobId: String): Flow<List<ImportedTrackReviewItem>> =
        importDao.getTracksForJobFlow(jobId).map { rows -> rows.map { it.toReviewItem() } }

    fun isSpotifyOAuthConnected(): Boolean = spotifyImporter.isUserOAuthConnected()

    fun hasSpotifyClientIdConfigured(): Boolean = spotifyImporter.hasClientIdConfigured()

    fun createSpotifyAuthorizationUri(): Uri? = spotifyImporter.createAuthorizationUri()

    suspend fun completeSpotifyOAuth(code: String, state: String?): PlaylistImportResult<Unit> =
        spotifyImporter.completeAuthorizationCodeExchange(code, state)

    fun disconnectSpotifyOAuth() = spotifyImporter.disconnectUserOAuth()

    /**
     * Parses a playlist URL and loads its preview metadata & track list without importing yet.
     */
    suspend fun previewFromUrl(
        rawUrl: String,
        onPageLoaded: ((loadedCount: Int, totalCount: Int) -> Unit)? = null
    ): PlaylistImportResult<ImportedPlaylistPreview> {
        val parsed = when (val p = PlaylistImportUrlParser.parse(rawUrl)) {
            is PlaylistImportResult.Success -> p.data
            is PlaylistImportResult.Failure -> return p
        }
        return previewParsedUrl(parsed, onPageLoaded)
    }

    suspend fun previewParsedUrl(
        parsedUrl: ParsedPlaylistUrl,
        onPageLoaded: ((loadedCount: Int, totalCount: Int) -> Unit)? = null
    ): PlaylistImportResult<ImportedPlaylistPreview> {
        return when (parsedUrl.provider) {
            PlaylistImportProvider.SPOTIFY -> spotifyImporter.fetchPlaylistPreview(parsedUrl, onPageLoaded)
            PlaylistImportProvider.YOUTUBE_MUSIC,
            PlaylistImportProvider.YOUTUBE -> youtubeImporter.fetchPlaylistPreview(parsedUrl, onPageLoaded)
            PlaylistImportProvider.EXPORTED_FILE -> PlaylistImportResult.Failure(
                PlaylistImportError.UnsupportedProvider()
            )
        }
    }

    /**
     * Parses an exported playlist file (CSV, JSON, M3U/M3U8) selected via zero-permission SAF picker.
     */
    suspend fun previewFromExportedFile(
        context: Context,
        uri: Uri,
        displayFileName: String
    ): PlaylistImportResult<ImportedPlaylistPreview> = withContext(Dispatchers.IO) {
        val rawBytes = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                util.SecureUrlValidator.readBoundedBytes(stream, util.SecureUrlValidator.DEFAULT_MAX_TEXT_BYTES)
            }
        } catch (_: java.io.IOException) {
            return@withContext PlaylistImportResult.Failure(
                PlaylistImportError.FileParseError("The selected file exceeds the 2 MB safety limit.")
            )
        } catch (_: Throwable) {
            null
        }
        val rawText = rawBytes?.toString(Charsets.UTF_8)
        if (rawText.isNullOrBlank()) {
            return@withContext PlaylistImportResult.Failure(
                PlaylistImportError.FileParseError("Could not read the selected file.")
            )
        }
        ExportedPlaylistFileParser.parse(rawText, displayFileName)
    }

    /**
     * Checks whether this provider playlist was already imported into MAYUR so duplicates can be prevented.
     */
    suspend fun findDuplicatePlaylist(
        provider: PlaylistImportProvider,
        providerPlaylistId: String,
        sourceUrl: String
    ): ExistingImportedPlaylistMatch? = withContext(Dispatchers.IO) {
        val priorJob = importDao.findCompletedJobForProviderPlaylist(provider.key, providerPlaylistId)
        val existingPlaylist = priorJob?.mayurPlaylistId?.let { sonoraDao.getOnlinePlaylistById(it) }
            ?: sonoraDao.getOnlinePlaylistByExternalUrl(sourceUrl)
            ?: return@withContext null

        val trackCount = sonoraDao.getOnlinePlaylistTrackIdsOnce(existingPlaylist.id).size
        ExistingImportedPlaylistMatch(
            mayurPlaylistId = existingPlaylist.id,
            playlistName = existingPlaylist.name,
            existingTrackCount = trackCount
        )
    }

    /**
     * Persists a previewed playlist as a Room import job with all tracks and initial selection flags.
     */
    suspend fun createImportJobFromPreview(
        preview: ImportedPlaylistPreview,
        selectedOrderIndices: Set<Int>? = null,
        customTitle: String? = null
    ): String = withContext(Dispatchers.IO) {
        val jobId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val finalTitle = customTitle?.trim()?.takeIf { it.isNotBlank() } ?: preview.title

        val trackEntities = preview.tracks.map { track ->
            val isSelected = selectedOrderIndices?.contains(track.orderIndex) ?: track.isAvailable
            val directUrl = track.directPlayableUrl?.takeIf { track.isAvailable && it.isNotBlank() }
            val hasDirectPlayable = directUrl != null
            val directProviderKey = track.directProviderKey.orEmpty().ifBlank { preview.provider.key }
            val directProviderName = track.directProviderName.orEmpty().ifBlank { preview.provider.shortLabel }
            val directStableId = directUrl?.let { url ->
                OnlineTrackMapper.computeStableId(directProviderKey, url)
            }

            val initialStatus = when {
                !track.isAvailable -> TrackMatchStatus.UNAVAILABLE
                hasDirectPlayable -> TrackMatchStatus.MATCHED_EXACT
                else -> TrackMatchStatus.PENDING
            }

            ImportedPlaylistTrackEntity(
                jobId = jobId,
                trackOrder = track.orderIndex,
                sourceTrackId = track.sourceTrackId,
                originalTitle = track.title,
                originalArtist = track.artist,
                originalAlbum = track.album,
                originalDurationMs = track.durationMs,
                originalArtworkUrl = track.artworkUrl,
                isSelected = isSelected && track.isAvailable,
                matchStatus = initialStatus.name,
                matchConfidence = if (hasDirectPlayable) 1.0f else 0f,
                matchedTrackStableId = directStableId,
                matchedServiceId = track.directServiceId,
                matchedProviderKey = if (hasDirectPlayable) directProviderKey else null,
                matchedProviderName = if (hasDirectPlayable) directProviderName else null,
                matchedContentUrl = if (hasDirectPlayable) track.directPlayableUrl else null,
                matchedTitle = if (hasDirectPlayable) track.title else null,
                matchedArtist = if (hasDirectPlayable) track.artist else null,
                matchedAlbum = if (hasDirectPlayable) track.album else null,
                matchedDurationMs = if (hasDirectPlayable) track.durationMs else 0L,
                matchedArtworkUrl = if (hasDirectPlayable) track.artworkUrl else null,
                alternateCandidatesJson = "[]",
                errorReason = if (!track.isAvailable) track.unavailableReason else null,
                updatedAt = now
            )
        }

        val selectedCount = trackEntities.count { it.isSelected }
        val preMatched = trackEntities.count { it.isSelected && it.matchStatus == TrackMatchStatus.MATCHED_EXACT.name }
        val preUnavailable = trackEntities.count { !it.isSelected && it.matchStatus == TrackMatchStatus.UNAVAILABLE.name }

        val job = ImportedPlaylistJobEntity(
            jobId = jobId,
            provider = preview.provider.key,
            sourceUrl = preview.sourceUrl,
            providerPlaylistId = preview.playlistId,
            mayurPlaylistId = null,
            title = finalTitle,
            creatorName = preview.creatorName,
            artworkUrl = preview.artworkUrl,
            totalTracks = trackEntities.size,
            selectedTracks = selectedCount,
            processedTracks = preMatched,
            matchedTracks = preMatched,
            uncertainTracks = 0,
            unavailableTracks = preUnavailable,
            failedTracks = 0,
            status = PlaylistImportJobStatus.READY_FOR_REVIEW.name,
            errorMessage = preview.warningMessage,
            createdAt = now,
            updatedAt = now,
            importedAt = null
        )

        importDao.savePreviewJobAndTracks(job, trackEntities)
        jobId
    }

    suspend fun toggleTrackSelection(rowId: Long, selected: Boolean) = withContext(Dispatchers.IO) {
        val row = importDao.getTrackByRowId(rowId) ?: return@withContext
        importDao.updateTrackSelection(rowId, selected)
        recomputeJobCounters(row.jobId)
    }

    suspend fun setAllTracksSelected(jobId: String, selected: Boolean) = withContext(Dispatchers.IO) {
        importDao.setAllTracksSelected(jobId, selected)
        recomputeJobCounters(jobId)
    }

    /**
     * Processes pending (or retryable failed/unavailable) selected tracks for [jobId], persisting
     * every single track's match outcome to Room immediately so progress survives interruption.
     */
    suspend fun executeMatchingAndImport(
        jobId: String,
        retryOnlyFailedOrUnavailable: Boolean = false,
        duplicateResolution: DuplicatePlaylistResolution = DuplicatePlaylistResolution.MERGE_MISSING_TRACKS,
        autoFinalizeIfNoUncertain: Boolean = true,
        onProgress: ((PlaylistImportJobSummary) -> Unit)? = null
    ): PlaylistImportResult<PlaylistImportJobSummary> = withContext(Dispatchers.IO) {
        val job = importDao.getJobById(jobId)
            ?: return@withContext PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("Import job not found.")
            )

        val allTracks = importDao.getTracksForJobOnce(jobId)
        val selectedTracks = allTracks.filter { it.isSelected }
        if (selectedTracks.isEmpty()) {
            importDao.updateJobStatus(jobId, PlaylistImportJobStatus.FAILED.name, "No tracks selected for import.")
            return@withContext PlaylistImportResult.Failure(PlaylistImportError.EmptyPlaylist("Select at least one track to import."))
        }

        importDao.updateJobStatus(jobId, PlaylistImportJobStatus.IMPORTING.name, null)

        val tracksToProcess = selectedTracks.filter { row ->
            val st = TrackMatchStatus.fromName(row.matchStatus)
            if (retryOnlyFailedOrUnavailable) {
                st == TrackMatchStatus.FAILED || st == TrackMatchStatus.UNAVAILABLE || st == TrackMatchStatus.PENDING
            } else {
                st == TrackMatchStatus.PENDING || st == TrackMatchStatus.FAILED
            }
        }

        try {
            for (row in tracksToProcess) {
                currentCoroutineContext().ensureActive()
                // Check if user cancelled the job externally while running
                val latestJob = importDao.getJobById(jobId)
                if (latestJob == null || latestJob.status == PlaylistImportJobStatus.CANCELLED.name) {
                    return@withContext PlaylistImportResult.Failure(PlaylistImportError.Cancelled)
                }

                val query = PlaylistTrackMatcher.buildSearchQuery(row.originalTitle, row.originalArtist)
                when (val searchRes = trackSearchGateway.searchTracks(query)) {
                    is OnlineResult.Success -> {
                        val evaluation = PlaylistTrackMatcher.evaluateCandidates(
                            originalTitle = row.originalTitle,
                            originalArtist = row.originalArtist,
                            originalDurationMs = row.originalDurationMs,
                            searchResults = searchRes.value
                        )
                        val primary = evaluation.primaryMatch
                        importDao.updateTrackMatchResult(
                            rowId = row.id,
                            matchStatus = evaluation.status.name,
                            matchConfidence = evaluation.confidence,
                            matchedTrackStableId = primary?.stableId,
                            matchedServiceId = primary?.serviceId ?: 0,
                            matchedProviderKey = primary?.providerKey,
                            matchedProviderName = primary?.providerName,
                            matchedContentUrl = primary?.contentUrl,
                            matchedTitle = primary?.title,
                            matchedArtist = primary?.artist,
                            matchedAlbum = primary?.album,
                            matchedDurationMs = primary?.durationMs ?: 0L,
                            matchedArtworkUrl = primary?.artworkUrl,
                            alternateCandidatesJson = PlaylistImportJsonCodec.encodeCandidates(evaluation.alternates),
                            errorReason = evaluation.errorReason
                        )
                    }
                    is OnlineResult.Error -> {
                        importDao.updateTrackMatchResult(
                            rowId = row.id,
                            matchStatus = TrackMatchStatus.FAILED.name,
                            matchConfidence = 0f,
                            matchedTrackStableId = null,
                            matchedServiceId = 0,
                            matchedProviderKey = null,
                            matchedProviderName = null,
                            matchedContentUrl = null,
                            matchedTitle = null,
                            matchedArtist = null,
                            matchedAlbum = null,
                            matchedDurationMs = 0L,
                            matchedArtworkUrl = null,
                            alternateCandidatesJson = "[]",
                            errorReason = searchRes.message
                        )
                    }
                }

                val updatedSummary = recomputeJobCounters(jobId, overrideStatus = PlaylistImportJobStatus.IMPORTING)
                if (updatedSummary != null) {
                    onProgress?.invoke(updatedSummary)
                }
            }

            val summaryAfterMatch = recomputeJobCounters(jobId)
                ?: return@withContext PlaylistImportResult.Failure(PlaylistImportError.NetworkError())

            // If there are uncertain matches and caller wants review first, pause in READY_FOR_REVIEW
            if (!autoFinalizeIfNoUncertain || summaryAfterMatch.uncertainTracks > 0) {
                val reviewSummary = recomputeJobCounters(
                    jobId = jobId,
                    overrideStatus = PlaylistImportJobStatus.READY_FOR_REVIEW,
                    overrideError = if (summaryAfterMatch.uncertainTracks > 0) {
                        "${summaryAfterMatch.uncertainTracks} track(s) need match review before finalizing."
                    } else null
                ) ?: return@withContext PlaylistImportResult.Failure(PlaylistImportError.Cancelled)
                onProgress?.invoke(reviewSummary)
                return@withContext PlaylistImportResult.Success(reviewSummary)
            }

            return@withContext finalizeJobToNativePlaylist(
                jobId = jobId,
                duplicateResolution = duplicateResolution,
                includeUncertainMatches = false
            ).also { res ->
                if (res is PlaylistImportResult.Success) {
                    onProgress?.invoke(res.data)
                }
            }
        } catch (ce: CancellationException) {
            importDao.updateJobStatus(jobId, PlaylistImportJobStatus.CANCELLED.name, "Import cancelled.")
            throw ce
        } catch (t: Throwable) {
            val failedSummary = recomputeJobCounters(
                jobId = jobId,
                overrideStatus = PlaylistImportJobStatus.FAILED,
                overrideError = t.message ?: "Import interrupted unexpectedly."
            )
            PlaylistImportResult.Failure(
                PlaylistImportError.NetworkError(failedSummary?.errorMessage ?: "Import failed.")
            )
        }
    }

    /**
     * Allows the user to manually pick an alternate candidate or custom search hit for a track.
     */
    suspend fun applyManualTrackOverride(
        rowId: Long,
        candidate: TrackMatchCandidate
    ) = withContext(Dispatchers.IO) {
        val row = importDao.getTrackByRowId(rowId) ?: return@withContext
        val existingAlternates = PlaylistImportJsonCodec.decodeCandidates(row.alternateCandidatesJson)
        val updatedAlternates = (listOf(candidate) + existingAlternates)
            .distinctBy { it.contentUrl }
            .take(6)

        importDao.updateTrackMatchResult(
            rowId = rowId,
            matchStatus = TrackMatchStatus.MANUAL_OVERRIDE.name,
            matchConfidence = 1.0f,
            matchedTrackStableId = candidate.stableId,
            matchedServiceId = candidate.serviceId,
            matchedProviderKey = candidate.providerKey,
            matchedProviderName = candidate.providerName,
            matchedContentUrl = candidate.contentUrl,
            matchedTitle = candidate.title,
            matchedArtist = candidate.artist,
            matchedAlbum = candidate.album,
            matchedDurationMs = candidate.durationMs,
            matchedArtworkUrl = candidate.artworkUrl,
            alternateCandidatesJson = PlaylistImportJsonCodec.encodeCandidates(updatedAlternates),
            errorReason = null
        )
        recomputeJobCounters(row.jobId)
    }

    /**
     * Marks a reviewed track as unavailable (skipping it instead of importing a wrong song).
     */
    suspend fun markTrackUnavailable(rowId: Long, reason: String = "Marked unavailable during review.") =
        withContext(Dispatchers.IO) {
            val row = importDao.getTrackByRowId(rowId) ?: return@withContext
            importDao.updateTrackMatchResult(
                rowId = rowId,
                matchStatus = TrackMatchStatus.UNAVAILABLE.name,
                matchConfidence = 0f,
                matchedTrackStableId = null,
                matchedServiceId = 0,
                matchedProviderKey = null,
                matchedProviderName = null,
                matchedContentUrl = null,
                matchedTitle = null,
                matchedArtist = null,
                matchedAlbum = null,
                matchedDurationMs = 0L,
                matchedArtworkUrl = null,
                alternateCandidatesJson = row.alternateCandidatesJson,
                errorReason = reason
            )
            recomputeJobCounters(row.jobId)
        }

    /**
     * Searches MAYUR's online sources manually when the user wants to find a replacement match.
     */
    suspend fun searchManualReplacementCandidates(
        query: String,
        originalTitle: String,
        originalArtist: String,
        originalDurationMs: Long
    ): PlaylistImportResult<List<TrackMatchCandidate>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext PlaylistImportResult.Success(emptyList())
        when (val res = trackSearchGateway.searchTracks(clean)) {
            is OnlineResult.Success -> {
                val evaluated = PlaylistTrackMatcher.evaluateCandidates(
                    originalTitle = originalTitle,
                    originalArtist = originalArtist,
                    originalDurationMs = originalDurationMs,
                    searchResults = res.value,
                    maxAlternates = 12
                )
                val candidates = res.value
                    .filter { it.contentUrl.isNotBlank() && !it.isLive }
                    .map { track ->
                        TrackMatchCandidate(
                            stableId = track.stableId,
                            serviceId = track.serviceId,
                            providerKey = track.providerKey,
                            providerName = track.providerName,
                            contentUrl = track.contentUrl,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            durationMs = track.durationMs,
                            artworkUrl = track.artworkUrl,
                            confidence = evaluated.alternates.firstOrNull { it.contentUrl == track.contentUrl }?.confidence ?: 0.5f
                        )
                    }
                    .take(12)
                PlaylistImportResult.Success(candidates)
            }
            is OnlineResult.Error -> PlaylistImportResult.Failure(
                PlaylistImportError.NetworkError(res.message)
            )
        }
    }

    suspend fun cancelImportJob(jobId: String) = withContext(Dispatchers.IO) {
        importDao.updateJobStatus(jobId, PlaylistImportJobStatus.CANCELLED.name, "Import cancelled.")
    }

    suspend fun deleteImportJob(jobId: String) = withContext(Dispatchers.IO) {
        importDao.deleteJobWithTracks(jobId)
    }

    /**
     * Writes matched tracks into a native MAYUR playlist ([OnlinePlaylistEntity] + [OnlineTrackEntity]
     * + [OnlinePlaylistTrackCrossRef]), preserving original track order and original metadata while
     * preventing duplicate playlists and duplicate tracks.
     */
    suspend fun finalizeJobToNativePlaylist(
        jobId: String,
        duplicateResolution: DuplicatePlaylistResolution = DuplicatePlaylistResolution.MERGE_MISSING_TRACKS,
        includeUncertainMatches: Boolean = true
    ): PlaylistImportResult<PlaylistImportJobSummary> = withContext(Dispatchers.IO) {
        val job = importDao.getJobById(jobId)
            ?: return@withContext PlaylistImportResult.Failure(PlaylistImportError.InvalidUrl("Import job not found."))

        val allTracks = importDao.getTracksForJobOnce(jobId)
        val playableRows = allTracks.filter { row ->
            if (!row.isSelected) return@filter false
            val status = TrackMatchStatus.fromName(row.matchStatus)
            val statusAllowed = status == TrackMatchStatus.MATCHED_EXACT ||
                status == TrackMatchStatus.MANUAL_OVERRIDE ||
                (includeUncertainMatches && status == TrackMatchStatus.MATCHED_UNCERTAIN)
            statusAllowed && !row.matchedContentUrl.isNullOrBlank()
        }

        if (playableRows.isEmpty()) {
            val summary = recomputeJobCounters(
                jobId = jobId,
                overrideStatus = PlaylistImportJobStatus.COMPLETED_WITH_WARNINGS,
                overrideError = "No playable matches were found for the selected tracks."
            ) ?: return@withContext PlaylistImportResult.Failure(PlaylistImportError.Cancelled)
            return@withContext PlaylistImportResult.Success(summary)
        }

        val now = System.currentTimeMillis()
        val provider = PlaylistImportProvider.fromKey(job.provider)

        // Resolve target native MAYUR playlist (handling duplicate prevention cleanly)
        val existingByJob = job.mayurPlaylistId?.let { sonoraDao.getOnlinePlaylistById(it) }
        val existingDuplicate = existingByJob ?: run {
            val prior = importDao.findCompletedJobForProviderPlaylist(job.provider, job.providerPlaylistId)
            prior?.mayurPlaylistId?.let { sonoraDao.getOnlinePlaylistById(it) }
                ?: sonoraDao.getOnlinePlaylistByExternalUrl(job.sourceUrl)
        }

        val targetPlaylistId: Long = when {
            existingDuplicate != null && duplicateResolution == DuplicatePlaylistResolution.OPEN_EXISTING -> {
                existingDuplicate.id
            }
            existingDuplicate != null && duplicateResolution == DuplicatePlaylistResolution.MERGE_MISSING_TRACKS -> {
                existingDuplicate.id
            }
            else -> {
                val baseName = job.title.ifBlank { "${provider.displayName} Playlist" }
                val finalName = if (existingDuplicate != null && duplicateResolution == DuplicatePlaylistResolution.CREATE_COPY) {
                    "$baseName (Imported)"
                } else {
                    baseName
                }
                val externalUrl = if (duplicateResolution == DuplicatePlaylistResolution.CREATE_COPY) {
                    null
                } else {
                    job.sourceUrl
                }
                val artwork = job.artworkUrl
                    ?: playableRows.firstOrNull { !it.originalArtworkUrl.isNullOrBlank() }?.originalArtworkUrl
                    ?: playableRows.firstOrNull { !it.matchedArtworkUrl.isNullOrBlank() }?.matchedArtworkUrl
                sonoraDao.insertOnlinePlaylist(
                    OnlinePlaylistEntity(
                        name = finalName,
                        artworkUrl = artwork,
                        externalContentUrl = externalUrl,
                        providerKey = provider.key,
                        providerName = provider.displayName,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }
        }

        // Prevent duplicate tracks when appending/merging into an existing playlist
        val existingTrackIds = sonoraDao.getOnlinePlaylistTrackIdsOnce(targetPlaylistId).toMutableSet()
        var nextOrder = if (existingTrackIds.isEmpty()) 0 else sonoraDao.getMaxOnlinePlaylistOrderIndex(targetPlaylistId) + 1
        val newCrossRefs = mutableListOf<OnlinePlaylistTrackCrossRef>()

        if (duplicateResolution != DuplicatePlaylistResolution.OPEN_EXISTING || existingTrackIds.isEmpty()) {
            for (row in playableRows) {
                val contentUrl = row.matchedContentUrl?.trim().orEmpty()
                if (contentUrl.isBlank()) continue
                val matchedProviderKey = row.matchedProviderKey?.takeIf { it.isNotBlank() }
                    ?: OnlineMusicProvider.KEY_YOUTUBE_MUSIC
                val matchedProviderName = row.matchedProviderName?.takeIf { it.isNotBlank() }
                    ?: "YT Music"
                val stableId = row.matchedTrackStableId
                    ?: OnlineTrackMapper.computeStableId(matchedProviderKey, contentUrl)

                // Preserve original title & artist metadata from the imported playlist
                val existingEntity = sonoraDao.getOnlineTrackById(stableId)
                if (existingEntity == null) {
                    sonoraDao.upsertOnlineTrack(
                        OnlineTrackEntity(
                            stableId = stableId,
                            serviceId = row.matchedServiceId,
                            providerKey = matchedProviderKey,
                            providerName = matchedProviderName,
                            contentUrl = contentUrl,
                            title = row.originalTitle.ifBlank { row.matchedTitle.orEmpty() },
                            artist = row.originalArtist.ifBlank { row.matchedArtist.orEmpty() },
                            album = row.originalAlbum.ifBlank { row.matchedAlbum.orEmpty().ifBlank { matchedProviderName } },
                            durationMs = if (row.originalDurationMs > 0L) row.originalDurationMs else row.matchedDurationMs,
                            artworkUrl = row.originalArtworkUrl ?: row.matchedArtworkUrl,
                            isSaved = false,
                            isFavorite = false
                        )
                    )
                }

                if (existingTrackIds.add(stableId)) {
                    newCrossRefs.add(
                        OnlinePlaylistTrackCrossRef(
                            playlistId = targetPlaylistId,
                            trackStableId = stableId,
                            orderIndex = nextOrder++,
                            addedAt = now
                        )
                    )
                }
            }
            if (newCrossRefs.isNotEmpty()) {
                newCrossRefs.chunked(200).forEach { batch ->
                    sonoraDao.insertOnlinePlaylistTracks(batch)
                }
            }
        }

        val unavailableOrFailed = allTracks.count {
            val st = TrackMatchStatus.fromName(it.matchStatus)
            st == TrackMatchStatus.UNAVAILABLE || st == TrackMatchStatus.FAILED
        }
        val finalStatus = if (unavailableOrFailed > 0) {
            PlaylistImportJobStatus.COMPLETED_WITH_WARNINGS
        } else {
            PlaylistImportJobStatus.COMPLETED
        }
        val warningText = if (unavailableOrFailed > 0) {
            "Imported ${playableRows.size} track(s). $unavailableOrFailed track(s) could not be matched and were kept unavailable."
        } else {
            null
        }

        val finalSummary = recomputeJobCounters(
            jobId = jobId,
            overrideStatus = finalStatus,
            overrideError = warningText,
            overrideMayurPlaylistId = targetPlaylistId,
            overrideImportedAt = now
        ) ?: return@withContext PlaylistImportResult.Failure(PlaylistImportError.Cancelled)
        PlaylistImportResult.Success(finalSummary)
    }

    private suspend fun recomputeJobCounters(
        jobId: String,
        overrideStatus: PlaylistImportJobStatus? = null,
        overrideError: String? = null,
        overrideMayurPlaylistId: Long? = null,
        overrideImportedAt: Long? = null
    ): PlaylistImportJobSummary? {
        val job = importDao.getJobById(jobId) ?: return null
        val rows = importDao.getTracksForJobOnce(jobId)

        val selected = rows.count { it.isSelected }
        val matched = rows.count {
            it.isSelected && (it.matchStatus == TrackMatchStatus.MATCHED_EXACT.name ||
                it.matchStatus == TrackMatchStatus.MANUAL_OVERRIDE.name)
        }
        val uncertain = rows.count { it.isSelected && it.matchStatus == TrackMatchStatus.MATCHED_UNCERTAIN.name }
        val unavailable = rows.count { it.matchStatus == TrackMatchStatus.UNAVAILABLE.name }
        val failed = rows.count { it.isSelected && it.matchStatus == TrackMatchStatus.FAILED.name }
        val processed = rows.count { it.isSelected && it.matchStatus != TrackMatchStatus.PENDING.name }

        val nextStatus = overrideStatus?.name ?: job.status
        val nextError = overrideError ?: job.errorMessage
        val nextPlaylistId = overrideMayurPlaylistId ?: job.mayurPlaylistId
        val nextImportedAt = overrideImportedAt ?: job.importedAt

        importDao.updateJobProgress(
            jobId = jobId,
            selectedTracks = selected,
            processedTracks = processed,
            matchedTracks = matched,
            uncertainTracks = uncertain,
            unavailableTracks = unavailable,
            failedTracks = failed,
            status = nextStatus,
            errorMessage = nextError,
            mayurPlaylistId = nextPlaylistId,
            updatedAt = System.currentTimeMillis(),
            importedAt = nextImportedAt
        )
        return importDao.getJobById(jobId)?.toSummary()
    }

    companion object {
        /**
         * Factory building the production repository wired to Room, NewPipeExtractor,
         * and official Spotify Web API config from BuildConfig.
         */
        fun createDefault(
            context: Context,
            database: com.example.data.SonoraDatabase,
            onlineMusicRepository: OnlineMusicRepository
        ): PlaylistImportRepository {
            NewPipeInitializer.ensureInitialized(context.applicationContext)
            val tokenVault = SpotifyTokenVault(context.applicationContext)
            val spotifyImporter = SpotifyPlaylistImporter(
                tokenVault = tokenVault,
                clientIdProvider = { com.example.BuildConfig.SPOTIFY_CLIENT_ID },
                clientSecretProvider = { com.example.BuildConfig.SPOTIFY_CLIENT_SECRET }
            )
            val youtubeImporter = YouTubePlaylistImporter()
            val searchGateway = OnlineRepositoryTrackSearchGateway(onlineMusicRepository)
            return PlaylistImportRepository(
                sonoraDao = database.dao(),
                importDao = database.playlistImportDao(),
                spotifyImporter = spotifyImporter,
                youtubeImporter = youtubeImporter,
                trackSearchGateway = searchGateway
            )
        }
    }
}
