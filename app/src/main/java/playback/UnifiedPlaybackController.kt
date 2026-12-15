package playback

import com.example.audio.SonoraAudioEngine
import com.example.model.OnlinePlaybackStage
import com.example.model.Song
import data.hq.HQAudioFallbackManager
import data.hq.JioSaavnStreamResolver
import data.online.OnlineMusicRepository
import domain.hq.HqResolutionDecision
import domain.online.AudioQualityPreference
import domain.online.OnlineErrorKind
import domain.online.OnlineResult
import domain.online.PlaybackSource
import domain.online.ResolvedOnlineStreamResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates unified playback between SONORA's local [SonoraAudioEngine] (PCM DSP / MediaPlayer)
 * and online streaming playback ([OnlinePlaybackHandler] via Media3 ExoPlayer + NewPipe Extractor).
 * Guarantees a single active playback backend, thread-safe generation/track guards against async races,
 * background next-track preloading + ExoPlayer staging, and bounded fallback recovery on stream errors.
 */
class UnifiedPlaybackController(
    private val audioEngine: SonoraAudioEngine,
    private val onlineRepository: OnlineMusicRepository,
    private val hqFallbackManager: HQAudioFallbackManager? = null
) {

    data class PreloadedNextTrack(
        val songId: Long,
        val contentUrl: String,
        val resolved: ResolvedOnlineStreamResult
    )

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var resolveJob: Job? = null
    private var preloadJob: Job? = null
    private var networkRecoveryJob: Job? = null

    @Volatile
    var isWaitingForNetworkRecovery: Boolean = false
        private set

    @Volatile
    private var resolvingContentUrl: String? = null

    @Volatile
    private var resolvingManualStreamId: String? = null

    @Volatile
    private var activeTargetSongId: Long? = null

    @Volatile
    private var activeTargetContentUrl: String? = null

    @Volatile
    private var preloadedNextTrack: PreloadedNextTrack? = null

    @Volatile
    private var stagedNextResolved: ResolvedOnlineStreamResult? = null

    private val _currentResolvedStream = MutableStateFlow<ResolvedOnlineStreamResult?>(null)
    val currentResolvedStream: StateFlow<ResolvedOnlineStreamResult?> = _currentResolvedStream.asStateFlow()

    private val activePlaybackGeneration = AtomicLong(0L)
    private val preloadGeneration = AtomicLong(0L)

    fun isCurrentlyResolving(song: Song, manualStreamId: String? = null): Boolean {
        if (!song.isOnline) return false
        val job = resolveJob ?: return false
        if (!job.isActive) return false
        val targetUrl = song.contentUrl.ifBlank { song.uri.toString() }
        return targetUrl.isNotBlank() &&
            targetUrl == resolvingContentUrl &&
            manualStreamId == resolvingManualStreamId
    }

    fun getPreloadedStream(contentUrl: String): ResolvedOnlineStreamResult? {
        val candidate = preloadedNextTrack ?: return null
        if (candidate.contentUrl != contentUrl) return null
        if (candidate.resolved.isExpired()) return null
        return candidate.resolved
    }

    /**
     * Resolves [song] in the background without touching current playback, caches the extracted formats,
     * and optionally stages the resolved track into the single ExoPlayer instance for near-instant Next / auto-advance.
     */
    fun preloadNextTrack(
        song: Song?,
        qualityPreference: AudioQualityPreference,
        stageIntoPlayer: Boolean = true,
        preloadAudioWindow: Boolean = true,
        onPreloadReady: ((ResolvedOnlineStreamResult) -> Unit)? = null
    ) {
        val myPreloadGen = preloadGeneration.incrementAndGet()
        preloadJob?.cancel()
        preloadJob = null

        if (song == null || !song.isOnline) {
            preloadedNextTrack = null
            stagedNextResolved = null
            audioEngine.clearStagedNextOnlineStream()
            return
        }

        val targetContentUrl = song.contentUrl.ifBlank { song.uri.toString() }
        if (targetContentUrl.isBlank() || targetContentUrl == activeTargetContentUrl) {
            preloadedNextTrack = null
            stagedNextResolved = null
            audioEngine.clearStagedNextOnlineStream()
            return
        }

        val existing = preloadedNextTrack
        if (existing != null && existing.contentUrl == targetContentUrl && !existing.resolved.isExpired()) {
            if (stageIntoPlayer) {
                stagedNextResolved = existing.resolved
                audioEngine.stageNextOnlineStream(existing.resolved)
            }
            if (preloadAudioWindow) {
                audioEngine.preloadNextOnlineTrackWindow(existing.resolved)
            }
            onPreloadReady?.invoke(existing.resolved)
            return
        }

        preloadJob = scope.launch {
            try {
                val hqResolved: ResolvedOnlineStreamResult? = if (hqFallbackManager?.isHqActiveForPlayback() == true) {
                    val decision = hqFallbackManager.resolveOptionalHqStream(
                        song = song,
                        qualityPreference = qualityPreference,
                        excludedStreamIds = emptySet(),
                        forceRefresh = false
                    )
                    (decision as? HqResolutionDecision.UseJioSaavnHq)?.resolvedStream
                } else {
                    null
                }
                val result = if (hqResolved != null) {
                    OnlineResult.Success(hqResolved)
                } else {
                    onlineRepository.preloadNextTrackStream(
                        song = song,
                        qualityPreference = qualityPreference
                    )
                }
                if (myPreloadGen != preloadGeneration.get()) return@launch
                if (targetContentUrl == activeTargetContentUrl) return@launch

                if (result is OnlineResult.Success) {
                    val resolved = result.value
                    preloadedNextTrack = PreloadedNextTrack(
                        songId = song.id,
                        contentUrl = targetContentUrl,
                        resolved = resolved
                    )
                    if (stageIntoPlayer) {
                        stagedNextResolved = resolved
                        audioEngine.stageNextOnlineStream(resolved)
                    }
                    if (preloadAudioWindow) {
                        audioEngine.preloadNextOnlineTrackWindow(resolved)
                    }
                    onPreloadReady?.invoke(resolved)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Preloading is best-effort; foreground playback falls back cleanly if unavailable
            }
        }
    }

    fun clearPreloadedNextTrack() {
        preloadGeneration.incrementAndGet()
        preloadJob?.cancel()
        preloadJob = null
        preloadedNextTrack = null
        stagedNextResolved = null
        audioEngine.clearStagedNextOnlineStream()
    }

    fun clearPreloadedHqTrackOnly() {
        val nextIsHq = JioSaavnStreamResolver.isJioSaavnResolvedStream(preloadedNextTrack?.resolved) ||
            JioSaavnStreamResolver.isJioSaavnResolvedStream(stagedNextResolved)
        if (nextIsHq) {
            clearPreloadedNextTrack()
        }
    }

    fun playSong(
        song: Song,
        qualityPreference: AudioQualityPreference,
        manualStreamId: String? = null,
        resumePositionMs: Long = 0L,
        onResolvingStarted: () -> Unit,
        onStageChanged: (OnlinePlaybackStage, String) -> Unit = { _, _ -> },
        onPrepared: (updatedSong: Song, resolved: ResolvedOnlineStreamResult?, durationMs: Long) -> Unit,
        onCompletion: () -> Unit,
        onError: (String, OnlineErrorKind?) -> Unit,
        onAutoTransitionToNext: ((resolvedNext: ResolvedOnlineStreamResult) -> Unit)? = null
    ) {
        val generation = activePlaybackGeneration.incrementAndGet()
        resolveJob?.cancel()
        resolveJob = null
        networkRecoveryJob?.cancel()
        networkRecoveryJob = null
        isWaitingForNetworkRecovery = false
        preloadGeneration.incrementAndGet()
        preloadJob?.cancel()
        preloadJob = null

        val targetContentUrl = if (song.isOnline) song.contentUrl.ifBlank { song.uri.toString() } else null
        activeTargetSongId = song.id
        activeTargetContentUrl = targetContentUrl
        resolvingContentUrl = null
        resolvingManualStreamId = null

        val source: PlaybackSource = if (song.isOnline) {
            PlaybackSource.OnlineStream(
                song = song,
                serviceId = song.serviceId,
                providerKey = song.providerKey,
                contentUrl = targetContentUrl.orEmpty()
            )
        } else {
            PlaybackSource.LocalFile(
                songId = song.id,
                uri = song.uri,
                fallbackPath = song.dataPath.takeIf { it.isNotBlank() }
            )
        }

        when (source) {
            is PlaybackSource.LocalFile -> {
                preloadedNextTrack = null
                stagedNextResolved = null
                _currentResolvedStream.value = null
                onStageChanged(OnlinePlaybackStage.IDLE, "")
                audioEngine.prepareAndPlay(
                    uri = source.uri,
                    fallbackPath = source.fallbackPath,
                    onPrepared = {
                        if (generation != activePlaybackGeneration.get() || activeTargetSongId != song.id) {
                            return@prepareAndPlay
                        }
                        onPrepared(song, null, audioEngine.duration)
                    },
                    onCompletion = {
                        if (generation != activePlaybackGeneration.get()) return@prepareAndPlay
                        onCompletion()
                    },
                    onError = { msg ->
                        if (generation != activePlaybackGeneration.get() || activeTargetSongId != song.id) {
                            return@prepareAndPlay
                        }
                        onError(msg, null)
                    }
                )
            }

            is PlaybackSource.OnlineStream -> {
                val preloaded = if (manualStreamId == null) getPreloadedStream(source.contentUrl) else null
                if (preloaded != null) {
                    preloadedNextTrack = null
                    stagedNextResolved = null
                    onResolvingStarted()
                    onStageChanged(
                        OnlinePlaybackStage.PREPARING_PLAYER,
                        OnlinePlaybackStage.PREPARING_PLAYER.defaultMessage
                    )
                    startResolvedOnlineStream(
                        generation = generation,
                        song = source.song,
                        resolved = preloaded,
                        qualityPreference = qualityPreference,
                        manualStreamId = manualStreamId,
                        resumePositionMs = resumePositionMs,
                        retriesRemaining = 2,
                        failedStreamIds = mutableSetOf(),
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext
                    )
                } else {
                    preloadedNextTrack = null
                    stagedNextResolved = null
                    onResolvingStarted()
                    onStageChanged(
                        OnlinePlaybackStage.RESOLVING_STREAM,
                        OnlinePlaybackStage.RESOLVING_STREAM.defaultMessage
                    )
                    resolveAndStartOnlineStream(
                        generation = generation,
                        song = source.song,
                        qualityPreference = qualityPreference,
                        manualStreamId = manualStreamId,
                        resumePositionMs = resumePositionMs,
                        retriesRemaining = 2,
                        forceRefresh = false,
                        failedStreamIds = mutableSetOf(),
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext
                    )
                }
            }
        }
    }

    private fun resolveAndStartOnlineStream(
        generation: Long,
        song: Song,
        qualityPreference: AudioQualityPreference,
        manualStreamId: String?,
        resumePositionMs: Long,
        retriesRemaining: Int,
        forceRefresh: Boolean,
        failedStreamIds: MutableSet<String>,
        onStageChanged: (OnlinePlaybackStage, String) -> Unit,
        onPrepared: (updatedSong: Song, resolved: ResolvedOnlineStreamResult?, durationMs: Long) -> Unit,
        onCompletion: () -> Unit,
        onError: (String, OnlineErrorKind?) -> Unit,
        onAutoTransitionToNext: ((resolvedNext: ResolvedOnlineStreamResult) -> Unit)?,
        bypassHqProvider: Boolean = false
    ) {
        val targetUrl = song.contentUrl.ifBlank { song.uri.toString() }
        resolvingContentUrl = targetUrl
        resolvingManualStreamId = manualStreamId
        resolveJob = scope.launch {
            try {
                val hqResolved: ResolvedOnlineStreamResult? = if (
                    !bypassHqProvider &&
                    manualStreamId == null &&
                    hqFallbackManager?.isHqActiveForPlayback() == true
                ) {
                    val decision = hqFallbackManager.resolveOptionalHqStream(
                        song = song,
                        qualityPreference = qualityPreference,
                        excludedStreamIds = failedStreamIds,
                        forceRefresh = forceRefresh
                    )
                    (decision as? HqResolutionDecision.UseJioSaavnHq)?.resolvedStream
                } else {
                    null
                }

                if (hqResolved != null) {
                    if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != targetUrl) {
                        return@launch
                    }
                    startResolvedOnlineStream(
                        generation = generation,
                        song = song,
                        resolved = hqResolved,
                        qualityPreference = qualityPreference,
                        manualStreamId = manualStreamId,
                        resumePositionMs = resumePositionMs,
                        retriesRemaining = retriesRemaining,
                        failedStreamIds = failedStreamIds,
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext
                    )
                    return@launch
                }

                when (
                    val result = onlineRepository.resolvePlayableStream(
                        song = song,
                        qualityPreference = qualityPreference,
                        manualStreamId = manualStreamId,
                        forceRefresh = forceRefresh,
                        excludedStreamIds = failedStreamIds
                    )
                ) {
                    is OnlineResult.Success -> {
                        if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != targetUrl) {
                            return@launch
                        }
                        val resolved = result.value
                        startResolvedOnlineStream(
                            generation = generation,
                            song = song,
                            resolved = resolved,
                            qualityPreference = qualityPreference,
                            manualStreamId = manualStreamId,
                            resumePositionMs = resumePositionMs,
                            retriesRemaining = retriesRemaining,
                            failedStreamIds = failedStreamIds,
                            onStageChanged = onStageChanged,
                            onPrepared = onPrepared,
                            onCompletion = onCompletion,
                            onError = onError,
                            onAutoTransitionToNext = onAutoTransitionToNext
                        )
                    }

                    is OnlineResult.Error -> {
                        if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != targetUrl) {
                            return@launch
                        }
                        onStageChanged(OnlinePlaybackStage.FAILED, OnlinePlaybackStage.FAILED.defaultMessage)
                        onError(result.message, result.kind)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (generation == activePlaybackGeneration.get() && activeTargetContentUrl == targetUrl) {
                    onStageChanged(OnlinePlaybackStage.FAILED, OnlinePlaybackStage.FAILED.defaultMessage)
                    onError(t.message ?: "Failed resolving online track.", OnlineErrorKind.EXTRACTION_FAILED)
                }
            } finally {
                if (generation == activePlaybackGeneration.get()) {
                    resolvingContentUrl = null
                    resolvingManualStreamId = null
                }
            }
        }
    }

    private fun startResolvedOnlineStream(
        generation: Long,
        song: Song,
        resolved: ResolvedOnlineStreamResult,
        qualityPreference: AudioQualityPreference,
        manualStreamId: String?,
        resumePositionMs: Long,
        retriesRemaining: Int,
        failedStreamIds: MutableSet<String>,
        onStageChanged: (OnlinePlaybackStage, String) -> Unit,
        onPrepared: (updatedSong: Song, resolved: ResolvedOnlineStreamResult?, durationMs: Long) -> Unit,
        onCompletion: () -> Unit,
        onError: (String, OnlineErrorKind?) -> Unit,
        onAutoTransitionToNext: ((resolvedNext: ResolvedOnlineStreamResult) -> Unit)?
    ) {
        if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != resolved.contentUrl) return

        _currentResolvedStream.value = resolved
        val extractedSampleRate = resolved.selectedStream.sampleRateHz.coerceAtLeast(0)
        val truthfulQualityLabel = if (JioSaavnStreamResolver.isJioSaavnResolvedStream(resolved)) {
            "${domain.hq.JioSaavnLegalNotice.PROVIDER_DISPLAY_NAME} • ${resolved.selectedStream.qualityLabel}"
        } else {
            resolved.selectedStream.qualityLabel
        }
        val enrichedSong = song.copy(
            title = resolved.title.ifBlank { song.title },
            artist = resolved.artist.ifBlank { song.artist },
            durationMs = if (resolved.durationMs > 0L) resolved.durationMs else song.durationMs,
            artworkUrl = resolved.artworkUrl ?: song.artworkUrl,
            uploaderUrl = resolved.artistUrl ?: song.uploaderUrl,
            mimeType = resolved.selectedStream.mimeType,
            bitrateKbps = resolved.selectedStream.averageBitrateKbps,
            sampleRateHz = extractedSampleRate,
            streamCodec = resolved.selectedStream.codec,
            streamQualityLabel = truthfulQualityLabel,
            isBitrateKnown = resolved.selectedStream.averageBitrateKbps > 0,
            isSampleRateKnown = extractedSampleRate > 0
        )

        audioEngine.prepareAndPlayOnlineStream(
            resolved = resolved,
            startPositionMs = resumePositionMs,
            onPrepared = { dur ->
                if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != resolved.contentUrl) {
                    return@prepareAndPlayOnlineStream
                }
                isWaitingForNetworkRecovery = false
                val realSampleRate = audioEngine.onlineDecodedSampleRateHz.takeIf { it > 0 }
                    ?: enrichedSong.sampleRateHz
                val realBitrate = enrichedSong.bitrateKbps.takeIf { it > 0 }
                    ?: audioEngine.onlineDecodedBitrateKbps
                val finalSong = enrichedSong.copy(
                    sampleRateHz = realSampleRate,
                    isSampleRateKnown = realSampleRate > 0,
                    bitrateKbps = realBitrate,
                    isBitrateKnown = realBitrate > 0
                )
                onStageChanged(OnlinePlaybackStage.PLAYING, OnlinePlaybackStage.PLAYING.defaultMessage)
                onPrepared(finalSong, resolved, dur.coerceAtLeast(finalSong.durationMs))
            },
            onCompletion = {
                if (generation != activePlaybackGeneration.get()) return@prepareAndPlayOnlineStream
                onCompletion()
            },
            onError = { errMsg, mayBeExpiredStream ->
                if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != resolved.contentUrl) {
                    return@prepareAndPlayOnlineStream
                }
                val errorKind = audioEngine.lastOnlineErrorKind
                val isTransientNetworkError = errorKind == OnlinePlaybackErrorKind.TRANSIENT_NETWORK ||
                    !onlineRepository.connectivityMonitor.isCurrentlyOnline()
                val isExpired = mayBeExpiredStream || errorKind == OnlinePlaybackErrorKind.EXPIRED_OR_FORBIDDEN
                val isUnsupportedFormat = errorKind == OnlinePlaybackErrorKind.UNSUPPORTED_FORMAT
                val lastPos = audioEngine.currentPosition.coerceAtLeast(resumePositionMs)

                if (JioSaavnStreamResolver.isJioSaavnResolvedStream(resolved)) {
                    failedStreamIds.add(resolved.selectedStream.id)
                    if (isExpired && retriesRemaining > 0) {
                        resolveJob = scope.launch {
                            val refreshed = hqFallbackManager?.refreshExpiredHqStream(
                                song = enrichedSong,
                                failedResolved = resolved,
                                qualityPreference = qualityPreference,
                                excludedStreamIds = failedStreamIds
                            )
                            if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != resolved.contentUrl) {
                                return@launch
                            }
                            if (refreshed != null) {
                                startResolvedOnlineStream(
                                    generation = generation,
                                    song = enrichedSong,
                                    resolved = refreshed,
                                    qualityPreference = qualityPreference,
                                    manualStreamId = null,
                                    resumePositionMs = lastPos,
                                    retriesRemaining = retriesRemaining - 1,
                                    failedStreamIds = failedStreamIds,
                                    onStageChanged = onStageChanged,
                                    onPrepared = onPrepared,
                                    onCompletion = onCompletion,
                                    onError = onError,
                                    onAutoTransitionToNext = onAutoTransitionToNext
                                )
                            } else {
                                onStageChanged(
                                    OnlinePlaybackStage.RESOLVING_STREAM,
                                    OnlinePlaybackStage.RESOLVING_STREAM.defaultMessage
                                )
                                resolveAndStartOnlineStream(
                                    generation = generation,
                                    song = enrichedSong,
                                    qualityPreference = qualityPreference,
                                    manualStreamId = null,
                                    resumePositionMs = lastPos,
                                    retriesRemaining = retriesRemaining.coerceAtLeast(1),
                                    forceRefresh = false,
                                    failedStreamIds = failedStreamIds,
                                    onStageChanged = onStageChanged,
                                    onPrepared = onPrepared,
                                    onCompletion = onCompletion,
                                    onError = onError,
                                    onAutoTransitionToNext = onAutoTransitionToNext,
                                    bypassHqProvider = true
                                )
                            }
                        }
                        return@prepareAndPlayOnlineStream
                    }

                    onStageChanged(
                        OnlinePlaybackStage.RESOLVING_STREAM,
                        OnlinePlaybackStage.RESOLVING_STREAM.defaultMessage
                    )
                    resolveAndStartOnlineStream(
                        generation = generation,
                        song = enrichedSong,
                        qualityPreference = qualityPreference,
                        manualStreamId = null,
                        resumePositionMs = lastPos,
                        retriesRemaining = retriesRemaining.coerceAtLeast(1),
                        forceRefresh = false,
                        failedStreamIds = failedStreamIds,
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext,
                        bypassHqProvider = true
                    )
                    return@prepareAndPlayOnlineStream
                }

                if (isTransientNetworkError && !isExpired && retriesRemaining > 0) {
                    scheduleNetworkRecovery(
                        generation = generation,
                        song = enrichedSong,
                        resolved = resolved,
                        qualityPreference = qualityPreference,
                        manualStreamId = manualStreamId,
                        resumePositionMs = lastPos,
                        retriesRemaining = retriesRemaining - 1,
                        failedStreamIds = failedStreamIds,
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext
                    )
                    return@prepareAndPlayOnlineStream
                }

                failedStreamIds.add(resolved.selectedStream.id)
                val hasAlternateFormat = resolved.availableStreams.any { it.id !in failedStreamIds }
                val shouldTryAlternateCachedFormat = !isExpired &&
                    (hasAlternateFormat && (isUnsupportedFormat || manualStreamId == null)) &&
                    retriesRemaining > 0
                val shouldReExtract = (isExpired || (isUnsupportedFormat && !hasAlternateFormat)) &&
                    retriesRemaining > 0

                if (shouldTryAlternateCachedFormat || shouldReExtract) {
                    if (shouldReExtract) {
                        onlineRepository.invalidateStreamCache(resolved.contentUrl)
                        onStageChanged(
                            OnlinePlaybackStage.RESOLVING_STREAM,
                            OnlinePlaybackStage.RESOLVING_STREAM.defaultMessage
                        )
                    } else {
                        onStageChanged(
                            OnlinePlaybackStage.PREPARING_PLAYER,
                            OnlinePlaybackStage.PREPARING_PLAYER.defaultMessage
                        )
                    }
                    val nextExcludedStreamIds = if (shouldReExtract) mutableSetOf() else failedStreamIds
                    resolveAndStartOnlineStream(
                        generation = generation,
                        song = enrichedSong,
                        qualityPreference = qualityPreference,
                        manualStreamId = if (shouldTryAlternateCachedFormat) null else manualStreamId,
                        resumePositionMs = lastPos,
                        retriesRemaining = retriesRemaining - 1,
                        forceRefresh = shouldReExtract,
                        failedStreamIds = nextExcludedStreamIds,
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext
                    )
                } else {
                    onStageChanged(OnlinePlaybackStage.FAILED, OnlinePlaybackStage.FAILED.defaultMessage)
                    val mappedKind = when {
                        isExpired -> OnlineErrorKind.STREAM_EXPIRED
                        isTransientNetworkError -> {
                            if (!onlineRepository.connectivityMonitor.isCurrentlyOnline()) {
                                OnlineErrorKind.OFFLINE
                            } else {
                                OnlineErrorKind.TIMEOUT
                            }
                        }
                        else -> OnlineErrorKind.EXTRACTION_FAILED
                    }
                    onError(errMsg, mappedKind)
                }
            },
            onAutoTransitionToNext = { mediaId ->
                if (generation != activePlaybackGeneration.get()) return@prepareAndPlayOnlineStream
                val promoted = stagedNextResolved?.takeIf { it.contentUrl == mediaId }
                    ?: preloadedNextTrack?.takeIf { it.contentUrl == mediaId }?.resolved
                    ?: return@prepareAndPlayOnlineStream

                activeTargetContentUrl = promoted.contentUrl
                activeTargetSongId = preloadedNextTrack?.takeIf { it.contentUrl == mediaId }?.songId
                preloadedNextTrack = null
                stagedNextResolved = null
                _currentResolvedStream.value = promoted
                onStageChanged(OnlinePlaybackStage.PLAYING, OnlinePlaybackStage.PLAYING.defaultMessage)
                onAutoTransitionToNext?.invoke(promoted)
            }
        )
    }

    /**
     * Bounded, generation-guarded network recovery for active online playback:
     * - If offline, waits cleanly for [NetworkConnectivityMonitor.isOnline] to become true before resuming
     *   at [resumePositionMs], refreshing the URL automatically if it expired while disconnected.
     * - If online (transient socket/5xx hiccup), applies a brief cooldown before re-preparing at [resumePositionMs].
     * - Immediately cancels on any user track switch or explicit stop (zero background loops).
     */
    private fun scheduleNetworkRecovery(
        generation: Long,
        song: Song,
        resolved: ResolvedOnlineStreamResult,
        qualityPreference: AudioQualityPreference,
        manualStreamId: String?,
        resumePositionMs: Long,
        retriesRemaining: Int,
        failedStreamIds: MutableSet<String>,
        onStageChanged: (OnlinePlaybackStage, String) -> Unit,
        onPrepared: (updatedSong: Song, resolved: ResolvedOnlineStreamResult?, durationMs: Long) -> Unit,
        onCompletion: () -> Unit,
        onError: (String, OnlineErrorKind?) -> Unit,
        onAutoTransitionToNext: ((resolvedNext: ResolvedOnlineStreamResult) -> Unit)?
    ) {
        networkRecoveryJob?.cancel()
        isWaitingForNetworkRecovery = true
        val offlineNow = !onlineRepository.connectivityMonitor.isCurrentlyOnline()
        onStageChanged(
            OnlinePlaybackStage.BUFFERING_AUDIO,
            if (offlineNow) "Waiting for network connection..." else "Reconnecting audio stream..."
        )
        networkRecoveryJob = scope.launch {
            try {
                if (offlineNow) {
                    onlineRepository.connectivityMonitor.isOnline.first { it }
                    delay(250L) // Brief settle window after network interface comes up
                } else {
                    delay(650L)
                }
                if (generation != activePlaybackGeneration.get() || activeTargetContentUrl != resolved.contentUrl) {
                    return@launch
                }
                isWaitingForNetworkRecovery = false
                if (resolved.isExpired()) {
                    onlineRepository.invalidateStreamCache(resolved.contentUrl)
                    onStageChanged(
                        OnlinePlaybackStage.RESOLVING_STREAM,
                        OnlinePlaybackStage.RESOLVING_STREAM.defaultMessage
                    )
                    resolveAndStartOnlineStream(
                        generation = generation,
                        song = song,
                        qualityPreference = qualityPreference,
                        manualStreamId = manualStreamId,
                        resumePositionMs = resumePositionMs,
                        retriesRemaining = retriesRemaining,
                        forceRefresh = true,
                        failedStreamIds = failedStreamIds,
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext
                    )
                } else {
                    onStageChanged(
                        OnlinePlaybackStage.BUFFERING_AUDIO,
                        OnlinePlaybackStage.BUFFERING_AUDIO.defaultMessage
                    )
                    startResolvedOnlineStream(
                        generation = generation,
                        song = song,
                        resolved = resolved,
                        qualityPreference = qualityPreference,
                        manualStreamId = manualStreamId,
                        resumePositionMs = resumePositionMs,
                        retriesRemaining = retriesRemaining,
                        failedStreamIds = failedStreamIds,
                        onStageChanged = onStageChanged,
                        onPrepared = onPrepared,
                        onCompletion = onCompletion,
                        onError = onError,
                        onAutoTransitionToNext = onAutoTransitionToNext
                    )
                }
            } catch (ce: CancellationException) {
                isWaitingForNetworkRecovery = false
                throw ce
            } catch (t: Throwable) {
                isWaitingForNetworkRecovery = false
                if (generation == activePlaybackGeneration.get() && activeTargetContentUrl == resolved.contentUrl) {
                    onStageChanged(OnlinePlaybackStage.FAILED, OnlinePlaybackStage.FAILED.defaultMessage)
                    val netKind = if (!onlineRepository.connectivityMonitor.isCurrentlyOnline()) {
                        OnlineErrorKind.OFFLINE
                    } else {
                        OnlineErrorKind.TIMEOUT
                    }
                    onError(t.message ?: "Network connection interrupted while streaming.", netKind)
                }
            }
        }
    }

    fun cancelPendingResolution() {
        activePlaybackGeneration.incrementAndGet()
        preloadGeneration.incrementAndGet()
        resolvingContentUrl = null
        resolvingManualStreamId = null
        activeTargetSongId = null
        activeTargetContentUrl = null
        preloadedNextTrack = null
        stagedNextResolved = null
        isWaitingForNetworkRecovery = false
        resolveJob?.cancel()
        resolveJob = null
        networkRecoveryJob?.cancel()
        networkRecoveryJob = null
        preloadJob?.cancel()
        preloadJob = null
        audioEngine.clearStagedNextOnlineStream()
    }
}
