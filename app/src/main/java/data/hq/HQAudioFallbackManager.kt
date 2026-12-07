package data.hq

import com.example.model.Song
import domain.hq.HqResolutionDecision
import domain.hq.JioSaavnTrack
import domain.online.AudioQualityPreference
import domain.online.ResolvedOnlineStreamResult
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates automatic, silent HQ Audio resolution with guaranteed fallback to MAYUR's
 * primary online music provider.
 */
class HQAudioFallbackManager(
    private val availabilityChecker: HQAudioAvailabilityChecker,
    private val searchRepository: JioSaavnSearchRepository,
    private val metadataRepository: JioSaavnMetadataRepository,
    private val streamResolver: JioSaavnStreamResolver,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val lookupTimeoutMs: Long = DEFAULT_LOOKUP_TIMEOUT_MS,
    private val onResolutionTelemetry: ((HqResolutionDecision) -> Unit)? = null
) {

    private data class CachedMatchMapping(
        val jioSaavnSongId: String,
        val confidenceScore: Double,
        val matchedAtMs: Long,
        val wasNoMatch: Boolean
    )

    private val matchMappingCache = object : LinkedHashMap<String, CachedMatchMapping>(MAX_MATCH_CACHE + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedMatchMapping>?): Boolean {
            return size > MAX_MATCH_CACHE
        }
    }

    fun clearCaches() {
        synchronized(matchMappingCache) { matchMappingCache.clear() }
        searchRepository.clearCache()
        metadataRepository.clearCache()
    }

    fun isHqActiveForPlayback(): Boolean {
        return availabilityChecker.checkCurrentEligibility().allowed
    }

    suspend fun resolveOptionalHqStream(
        song: Song,
        qualityPreference: AudioQualityPreference,
        excludedStreamIds: Set<String> = emptySet(),
        forceRefresh: Boolean = false
    ): HqResolutionDecision {
        if (!song.isOnline) {
            return HqResolutionDecision.BypassToPrimary("Local file does not use online HQ resolution.")
        }

        val eligibility = availabilityChecker.checkCurrentEligibility()
        if (!eligibility.allowed) {
            val decision = when (eligibility.status) {
                domain.hq.HqProviderConnectionStatus.LOCKED_GUEST,
                domain.hq.HqProviderConnectionStatus.DISABLED ->
                    HqResolutionDecision.BypassToPrimary(eligibility.reason)
                else ->
                    HqResolutionDecision.FallbackToPrimary(eligibility.reason)
            }
            onResolutionTelemetry?.invoke(decision)
            return decision
        }

        val decision = withTimeoutOrNull(lookupTimeoutMs) {
            resolveInternal(
                song = song,
                qualityPreference = qualityPreference,
                excludedStreamIds = excludedStreamIds,
                forceRefresh = forceRefresh
            )
        } ?: HqResolutionDecision.FallbackToPrimary(
            reason = "JioSaavn HQ lookup timed out; falling back to default provider."
        )

        onResolutionTelemetry?.invoke(decision)
        return decision
    }

    suspend fun refreshExpiredHqStream(
        song: Song,
        failedResolved: ResolvedOnlineStreamResult,
        qualityPreference: AudioQualityPreference,
        excludedStreamIds: Set<String>
    ): ResolvedOnlineStreamResult? {
        if (!availabilityChecker.checkCurrentEligibility().allowed) return null
        val songId = JioSaavnStreamResolver.extractJioSaavnSongId(failedResolved) ?: return null
        return withTimeoutOrNull(lookupTimeoutMs) {
            streamResolver.refreshExpiredStream(
                originalSong = song,
                jioSaavnSongId = songId,
                qualityPreference = qualityPreference,
                excludedStreamIds = excludedStreamIds
            )?.resolved
        }
    }

    private suspend fun resolveInternal(
        song: Song,
        qualityPreference: AudioQualityPreference,
        excludedStreamIds: Set<String>,
        forceRefresh: Boolean
    ): HqResolutionDecision {
        val matchKey = buildMatchCacheKey(song)
        val now = clockMs()

        if (!forceRefresh) {
            val cachedMatch = synchronized(matchMappingCache) { matchMappingCache[matchKey] }
            if (cachedMatch != null) {
                val ttl = if (cachedMatch.wasNoMatch) NEGATIVE_MATCH_TTL_MS else POSITIVE_MATCH_TTL_MS
                if ((now - cachedMatch.matchedAtMs) < ttl) {
                    if (cachedMatch.wasNoMatch) {
                        return HqResolutionDecision.FallbackToPrimary(
                            "No confident JioSaavn HQ match for this track (cached)."
                        )
                    }
                    when (val fresh = metadataRepository.fetchTrackById(cachedMatch.jioSaavnSongId, forceFreshStream = false)) {
                        is JioSaavnMetadataRepository.MetadataResponse.Success -> {
                            return buildDecisionFromMatchedTrack(
                                song = song,
                                track = fresh.track,
                                confidence = cachedMatch.confidenceScore,
                                qualityPreference = qualityPreference,
                                excludedStreamIds = excludedStreamIds
                            )
                        }
                        is JioSaavnMetadataRepository.MetadataResponse.Failure -> {
                            return HqResolutionDecision.FallbackToPrimary(
                                reason = fresh.message,
                                httpStatusCode = fresh.httpStatusCode
                            )
                        }
                    }
                }
            }
        }

        val query = JioSaavnSongMatcher.buildSearchQuery(song)
        if (query.isBlank()) {
            return HqResolutionDecision.FallbackToPrimary("Insufficient track metadata for HQ search.")
        }

        return when (val searchResult = searchRepository.searchSongs(query = query, bypassCache = forceRefresh)) {
            is JioSaavnSearchRepository.SearchResponse.Failure -> {
                HqResolutionDecision.FallbackToPrimary(
                    reason = searchResult.message,
                    httpStatusCode = searchResult.httpStatusCode
                )
            }

            is JioSaavnSearchRepository.SearchResponse.Success -> {
                val match = JioSaavnSongMatcher.findBestMatch(song, searchResult.tracks)
                val matchedTrack = match.matchedTrack
                if (!match.isConfidentMatch || matchedTrack == null) {
                    synchronized(matchMappingCache) {
                        matchMappingCache[matchKey] = CachedMatchMapping(
                            jioSaavnSongId = "",
                            confidenceScore = match.confidenceScore,
                            matchedAtMs = clockMs(),
                            wasNoMatch = true
                        )
                    }
                    return HqResolutionDecision.FallbackToPrimary(
                        reason = match.rejectionReason ?: "No high-confidence JioSaavn match found."
                    )
                }

                val trackWithStreams: JioSaavnTrack = if (matchedTrack.downloadUrls.isNotEmpty()) {
                    matchedTrack
                } else {
                    when (val lookup = metadataRepository.fetchTrackById(matchedTrack.id, forceFreshStream = true)) {
                        is JioSaavnMetadataRepository.MetadataResponse.Success -> lookup.track
                        is JioSaavnMetadataRepository.MetadataResponse.Failure -> {
                            return HqResolutionDecision.FallbackToPrimary(
                                reason = lookup.message,
                                httpStatusCode = lookup.httpStatusCode
                            )
                        }
                    }
                }

                synchronized(matchMappingCache) {
                    matchMappingCache[matchKey] = CachedMatchMapping(
                        jioSaavnSongId = trackWithStreams.id,
                        confidenceScore = match.confidenceScore,
                        matchedAtMs = clockMs(),
                        wasNoMatch = false
                    )
                }

                buildDecisionFromMatchedTrack(
                    song = song,
                    track = trackWithStreams,
                    confidence = match.confidenceScore,
                    qualityPreference = qualityPreference,
                    excludedStreamIds = excludedStreamIds
                )
            }
        }
    }

    private fun buildDecisionFromMatchedTrack(
        song: Song,
        track: JioSaavnTrack,
        confidence: Double,
        qualityPreference: AudioQualityPreference,
        excludedStreamIds: Set<String>
    ): HqResolutionDecision {
        val built = streamResolver.buildResolvedStream(
            originalSong = song,
            matchedTrack = track,
            qualityPreference = qualityPreference,
            excludedStreamIds = excludedStreamIds
        ) ?: return HqResolutionDecision.FallbackToPrimary(
            reason = "Matched JioSaavn track did not provide a valid HQ audio stream."
        )

        return HqResolutionDecision.UseJioSaavnHq(
            resolvedStream = built.resolved,
            matchedTrack = track,
            matchConfidence = confidence,
            verifiedBitrateKbps = built.selectedFormat.bitrateKbps,
            isVerified320Kbps = built.isVerified320Kbps
        )
    }

    private fun buildMatchCacheKey(song: Song): String {
        val urlKey = song.contentUrl.ifBlank { song.uri.toString() }
        val durBucket = (song.durationMs / 1000L)
        return "$urlKey|${song.title.trim().lowercase()}|${song.artist.trim().lowercase()}|$durBucket"
    }

    companion object {
        private const val DEFAULT_LOOKUP_TIMEOUT_MS = 4_500L
        private const val MAX_MATCH_CACHE = 96
        private const val POSITIVE_MATCH_TTL_MS = 30L * 60_000L
        private const val NEGATIVE_MATCH_TTL_MS = 10L * 60_000L
    }
}
