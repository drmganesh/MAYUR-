package data.online

import com.example.model.Artist
import com.example.model.Playlist
import com.example.model.Song
import data.analytics.ListeningEventEntity
import data.preferences.CachedSonoraRecommendations
import data.preferences.SonoraRecommendationCachePreferences
import domain.library.FollowedOnlineArtist
import domain.library.OnlinePlaylist
import domain.onboarding.MusicTasteProfile
import domain.online.DiscoverMusicLanguage
import domain.online.DiscoverSectionState
import domain.online.DiscoverSectionType
import domain.online.OnlineItemKind
import domain.online.OnlineMusicProvider
import domain.online.OnlineResult
import domain.online.OnlineSearchFilter
import domain.online.OnlineTrack
import domain.online.PersonalizationPrivacySettings
import domain.online.RecommendedSongItem
import domain.online.RegionMusicEligibilityFilter
import domain.online.SessionTasteProfile
import domain.online.SonoraPersonalizedRecommendationEngine
import domain.online.SonoraRecommendUiState
import domain.online.SonoraRecommendWeights
import domain.online.SonoraUserTasteProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

/**
 * Snapshot of purely local MAYUR user data used to build personalized recommendations.
 * Never uploaded or transmitted outside the device.
 */
data class LocalPersonalizationSnapshot(
    val likedLocalSongs: List<Song>,
    val likedOnlineSongs: List<Song>,
    val followedOnlineArtists: List<FollowedOnlineArtist>,
    val favouriteLocalArtists: List<Artist>,
    val localPlaylists: List<Playlist>,
    val localPlaylistSongs: Map<Long, List<Song>>,
    val onlinePlaylists: List<OnlinePlaylist>,
    val listeningEvents: List<ListeningEventEntity>,
    val recentlyPlayedOnline: List<Song>,
    val recentlyPlayedLocal: List<Song>,
    val countryCode: String,
    val languageCode: String,
    val discoverLanguage: DiscoverMusicLanguage,
    val strictIndiaOnly: Boolean = RegionMusicEligibilityFilter.isIndiaRegion(countryCode),
    val musicTasteProfile: MusicTasteProfile = MusicTasteProfile(),
    val localDownloadedUrls: Set<String> = emptySet(),
    val offlineOnlyLocalMode: Boolean = false
)

/**
 * Coordinates real provider candidate discovery (sending ONLY ordinary catalogue keywords),
 * local-only layered taste profiling, ephemeral session mood tracking, privacy controls,
 * categorized hybrid ranking, caching, offline resilience, and unavailable-track filtering.
 */
class SonoraRecommendationCoordinator(
    private val cachePreferences: SonoraRecommendationCachePreferences,
    private val searchCandidates: suspend (
        query: String,
        provider: OnlineMusicProvider,
        countryCode: String,
        discoverLanguage: DiscoverMusicLanguage
    ) -> OnlineResult<List<OnlineTrack>>,
    private val fetchFollowedArtistTracks: suspend (OnlineTrack) -> OnlineResult<List<OnlineTrack>> = {
        OnlineResult.Success(emptyList())
    },
    private val weights: SonoraRecommendWeights = SonoraRecommendWeights()
) {
    companion object {
        private const val CACHE_TTL_MS = 20L * 60L * 1000L
        private const val MAX_PARALLEL_SEED_QUERIES = 3

        fun fromRepository(
            cachePreferences: SonoraRecommendationCachePreferences,
            onlineRepository: OnlineMusicRepository,
            weights: SonoraRecommendWeights = SonoraRecommendWeights()
        ): SonoraRecommendationCoordinator {
            return SonoraRecommendationCoordinator(
                cachePreferences = cachePreferences,
                searchCandidates = { query, provider, countryCode, discoverLanguage ->
                    onlineRepository.searchRegionRecommendations(
                        query = query,
                        provider = provider,
                        filter = OnlineSearchFilter.SONGS,
                        countryCode = countryCode,
                        discoverLanguage = discoverLanguage
                    )
                },
                fetchFollowedArtistTracks = { artistItem ->
                    when (val res = onlineRepository.fetchCollectionDetails(artistItem)) {
                        is OnlineResult.Success -> OnlineResult.Success(
                            res.value.tracks.filter { it.kind == OnlineItemKind.TRACK }.take(8)
                        )
                        is OnlineResult.Error -> res
                    }
                },
                weights = weights
            )
        }
    }

    private val unavailableTrackUrls: MutableSet<String> = ConcurrentHashMap.newKeySet()
    // Ephemeral in-memory listening session mood profile (never persisted to long-term taste)
    private val activeSessionProfile = AtomicReference(SessionTasteProfile())

    fun recordSessionTrackPlay(
        title: String,
        artist: String,
        album: String = "",
        genre: String = "",
        durationMs: Long = 0L,
        privacySettings: PersonalizationPrivacySettings = PersonalizationPrivacySettings(),
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!privacySettings.enabled || privacySettings.paused) return
        activeSessionProfile.updateAndGet { current ->
            SonoraPersonalizedRecommendationEngine.updateSessionTasteProfile(
                current = current,
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                durationMs = durationMs,
                nowMs = nowMs
            )
        }
    }

    fun getActiveSessionProfile(): SessionTasteProfile = activeSessionProfile.get()

    fun clearSessionProfile() {
        activeSessionProfile.set(SessionTasteProfile())
    }

    fun markTrackUnavailable(contentUrl: String) {
        val norm = SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(contentUrl)
        if (norm.isNotBlank()) {
            unavailableTrackUrls.add(norm)
        }
    }

    fun getUnavailableUrlsSnapshot(): Set<String> = unavailableTrackUrls.toSet()

    /**
     * Loads or refreshes personalized (or non-personalized when disabled) categorized
     * recommendations strictly using on-device profiling.
     */
    suspend fun loadRecommendations(
        snapshot: LocalPersonalizationSnapshot,
        provider: OnlineMusicProvider,
        existingDiscoverSections: Map<DiscoverSectionType, DiscoverSectionState>,
        isNetworkOnline: Boolean,
        forceRefresh: Boolean,
        refreshGeneration: Int,
        nowMs: Long = System.currentTimeMillis()
    ): SonoraRecommendUiState = withContext(Dispatchers.IO) {
        val privacySettings = cachePreferences.getPrivacySettingsOnce()
        val interactions = cachePreferences.getInteractionSignalOnce()
        val sessionProfile = if (privacySettings.enabled) activeSessionProfile.get() else SessionTasteProfile()

        val profile = SonoraPersonalizedRecommendationEngine.buildUserTasteProfile(
            likedLocalSongs = snapshot.likedLocalSongs,
            likedOnlineSongs = snapshot.likedOnlineSongs,
            followedOnlineArtists = snapshot.followedOnlineArtists,
            favouriteLocalArtists = snapshot.favouriteLocalArtists,
            localPlaylists = snapshot.localPlaylists,
            localPlaylistSongs = snapshot.localPlaylistSongs,
            onlinePlaylists = snapshot.onlinePlaylists,
            listeningEvents = snapshot.listeningEvents,
            recentlyPlayedOnline = snapshot.recentlyPlayedOnline,
            recentlyPlayedLocal = snapshot.recentlyPlayedLocal,
            interactions = interactions,
            countryCode = snapshot.countryCode,
            languageCode = snapshot.languageCode,
            discoverLanguage = snapshot.discoverLanguage,
            strictIndiaOnly = snapshot.strictIndiaOnly,
            weights = weights,
            nowMs = nowMs,
            musicTasteProfile = snapshot.musicTasteProfile,
            sessionProfile = sessionProfile,
            privacySettings = privacySettings
        )

        val cached = cachePreferences.getCachedRecommendationsOnce()
        val cacheMatchesContext = cached != null &&
            cached.countryCode.equals(profile.countryCode, ignoreCase = true) &&
            cached.discoverLanguageId.equals(profile.discoverLanguage.id, ignoreCase = true) &&
            (cached.providerKey.isBlank() || cached.providerKey.equals(provider.key, ignoreCase = true))

        // Offline mode: retain local taste profile, NEVER display unavailable online tracks as playable
        if (!isNetworkOnline) {
            val cachedRegionEligible = filterCachedForCurrentRules(
                cached = cached,
                profile = profile,
                interactions = interactions,
                offlineDownloadedUrls = snapshot.localDownloadedUrls,
                requireOfflinePlayable = snapshot.offlineOnlyLocalMode
            )
            return@withContext if (cachedRegionEligible.isNotEmpty()) {
                val (items, sections) = SonoraPersonalizedRecommendationEngine.rankCategorizedRecommendations(
                    candidates = cachedRegionEligible.map { it.track },
                    profile = profile,
                    interactions = interactions,
                    unavailableTrackUrls = unavailableTrackUrls,
                    weights = weights,
                    refreshGeneration = refreshGeneration
                )
                SonoraRecommendUiState(
                    items = items.ifEmpty { cachedRegionEligible },
                    isLoading = false,
                    isRefreshing = false,
                    isColdStartDiscovery = !profile.hasPersonalizationSignals,
                    isServingCachedOffline = true,
                    errorMessage = null,
                    profileSummary = profile.summarySubtitle,
                    lastUpdatedAtMs = cached?.cachedAtMs ?: 0L,
                    refreshGeneration = refreshGeneration,
                    sections = sections,
                    musicDna = profile.musicDna.takeIf { profile.hasPersonalizationSignals && privacySettings.enabled },
                    privacySettings = privacySettings,
                    sessionMoodLabel = sessionProfile.dominantMoodLabel,
                    feedbackEntries = interactions.feedbackEntries
                )
            } else {
                SonoraRecommendUiState(
                    items = emptyList(),
                    isLoading = false,
                    isRefreshing = false,
                    isColdStartDiscovery = !profile.hasPersonalizationSignals,
                    isServingCachedOffline = false,
                    errorMessage = "You're offline. Your taste stays saved on-device — reconnect to load fresh online picks.",
                    profileSummary = profile.summarySubtitle,
                    lastUpdatedAtMs = 0L,
                    refreshGeneration = refreshGeneration,
                    sections = emptyList(),
                    musicDna = profile.musicDna.takeIf { profile.hasPersonalizationSignals && privacySettings.enabled },
                    privacySettings = privacySettings,
                    sessionMoodLabel = sessionProfile.dominantMoodLabel,
                    feedbackEntries = interactions.feedbackEntries
                )
            }
        }

        // Reuse valid warm cache when not forcing a refresh and no newer interaction invalidated it
        if (!forceRefresh && cacheMatchesContext && cached != null) {
            val isFresh = (nowMs - cached.cachedAtMs) in 0L..CACHE_TTL_MS
            val interactedAfterCache = interactions.lastUpdatedAtMs > cached.cachedAtMs ||
                snapshot.musicTasteProfile.lastUpdatedAtMs > cached.cachedAtMs
            if (isFresh && !interactedAfterCache) {
                val validCached = filterCachedForCurrentRules(
                    cached = cached,
                    profile = profile,
                    interactions = interactions,
                    offlineDownloadedUrls = snapshot.localDownloadedUrls,
                    requireOfflinePlayable = false
                )
                if (validCached.isNotEmpty()) {
                    val (_, sections) = SonoraPersonalizedRecommendationEngine.rankCategorizedRecommendations(
                        candidates = validCached.map { it.track },
                        profile = profile,
                        interactions = interactions,
                        unavailableTrackUrls = unavailableTrackUrls,
                        weights = weights,
                        refreshGeneration = refreshGeneration
                    )
                    return@withContext SonoraRecommendUiState(
                        items = validCached,
                        isLoading = false,
                        isRefreshing = false,
                        isColdStartDiscovery = !profile.hasPersonalizationSignals,
                        isServingCachedOffline = false,
                        errorMessage = null,
                        profileSummary = profile.summarySubtitle,
                        lastUpdatedAtMs = cached.cachedAtMs,
                        refreshGeneration = refreshGeneration,
                        sections = sections,
                        musicDna = profile.musicDna.takeIf { profile.hasPersonalizationSignals && privacySettings.enabled },
                        privacySettings = privacySettings,
                        sessionMoodLabel = sessionProfile.dominantMoodLabel,
                        feedbackEntries = interactions.feedbackEntries
                    )
                }
            }
        }

        // Gather candidates from already-loaded discover sections (zero extra network overhead)
        val candidatePool = mutableListOf<OnlineTrack>()
        existingDiscoverSections.values
            .filterIsInstance<DiscoverSectionState.Success>()
            .flatMap { it.items }
            .filter { it.kind == OnlineItemKind.TRACK }
            .forEach { candidatePool.add(it) }

        val allSeeds = profile.seedQueries
        val rotatedSeeds = if (allSeeds.isNotEmpty() && refreshGeneration > 0) {
            val offset = refreshGeneration % allSeeds.size
            (allSeeds.drop(offset) + allSeeds.take(offset)).take(MAX_PARALLEL_SEED_QUERIES)
        } else {
            allSeeds.take(MAX_PARALLEL_SEED_QUERIES)
        }

        var lastNetworkError: String? = null
        coroutineScope {
            // ONLY ordinary catalogue search strings leave the device — never profiles or history.
            val searchJobs = rotatedSeeds.map { seed ->
                async {
                    searchCandidates(
                        seed.query,
                        provider,
                        profile.countryCode,
                        profile.discoverLanguage
                    )
                }
            }

            val followedJob = if (privacySettings.enabled && interactions.longTermResetAtMs <= 0L) {
                snapshot.followedOnlineArtists
                    .firstOrNull { artist ->
                        artist.contentUrl.isNotBlank() &&
                            SonoraPersonalizedRecommendationEngine.normalizeKey(artist.name) !in interactions.blockedArtistKeys &&
                            (!profile.strictIndiaOnly ||
                                RegionMusicEligibilityFilter.isVerifiedIndianMusic(artist.name, artist.name))
                    }
                    ?.let { followed ->
                        async {
                            fetchFollowedArtistTracks(
                                OnlineTrack(
                                    stableId = followed.stableId,
                                    serviceId = followed.serviceId,
                                    providerKey = followed.providerKey.ifBlank { provider.key },
                                    providerName = followed.providerName.ifBlank { provider.displayName },
                                    contentUrl = followed.contentUrl,
                                    title = followed.name,
                                    artist = followed.name,
                                    artistUrl = followed.contentUrl,
                                    artworkUrl = followed.artworkUrl,
                                    kind = OnlineItemKind.ARTIST
                                )
                            )
                        }
                    }
            } else {
                null
            }

            searchJobs.awaitAll().forEach { result ->
                when (result) {
                    is OnlineResult.Success -> candidatePool.addAll(result.value)
                    is OnlineResult.Error -> lastNetworkError = result.message
                }
            }
            followedJob?.await()?.let { result ->
                if (result is OnlineResult.Success) {
                    candidatePool.addAll(result.value)
                }
            }
        }

        val (ranked, sections) = SonoraPersonalizedRecommendationEngine.rankCategorizedRecommendations(
            candidates = candidatePool,
            profile = profile,
            interactions = interactions,
            unavailableTrackUrls = unavailableTrackUrls,
            weights = weights,
            refreshGeneration = refreshGeneration
        )

        if (ranked.isNotEmpty()) {
            val allCacheableItems = (ranked + sections.flatMap { it.items })
                .distinctBy { SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(it.track.contentUrl) }
                .take(36)
            cachePreferences.saveCachedRecommendations(
                CachedSonoraRecommendations(
                    countryCode = profile.countryCode,
                    providerKey = provider.key,
                    discoverLanguageId = profile.discoverLanguage.id,
                    profileSummary = profile.summarySubtitle,
                    isColdStartDiscovery = !profile.hasPersonalizationSignals,
                    cachedAtMs = nowMs,
                    items = allCacheableItems
                )
            )
            cachePreferences.recordShownTracks(ranked.map { it.track.contentUrl })
            return@withContext SonoraRecommendUiState(
                items = ranked,
                isLoading = false,
                isRefreshing = false,
                isColdStartDiscovery = !profile.hasPersonalizationSignals,
                isServingCachedOffline = false,
                errorMessage = null,
                profileSummary = profile.summarySubtitle,
                lastUpdatedAtMs = nowMs,
                refreshGeneration = refreshGeneration,
                sections = sections,
                musicDna = profile.musicDna.takeIf { profile.hasPersonalizationSignals && privacySettings.enabled },
                privacySettings = privacySettings,
                sessionMoodLabel = sessionProfile.dominantMoodLabel,
                feedbackEntries = interactions.feedbackEntries
            )
        }

        val fallbackCached = filterCachedForCurrentRules(
            cached = cached,
            profile = profile,
            interactions = interactions,
            offlineDownloadedUrls = snapshot.localDownloadedUrls,
            requireOfflinePlayable = false
        )
        if (fallbackCached.isNotEmpty()) {
            return@withContext SonoraRecommendUiState(
                items = fallbackCached,
                isLoading = false,
                isRefreshing = false,
                isColdStartDiscovery = !profile.hasPersonalizationSignals,
                isServingCachedOffline = true,
                errorMessage = null,
                profileSummary = profile.summarySubtitle,
                lastUpdatedAtMs = cached?.cachedAtMs ?: 0L,
                refreshGeneration = refreshGeneration,
                sections = emptyList(),
                musicDna = profile.musicDna.takeIf { profile.hasPersonalizationSignals && privacySettings.enabled },
                privacySettings = privacySettings,
                sessionMoodLabel = sessionProfile.dominantMoodLabel,
                feedbackEntries = interactions.feedbackEntries
            )
        }

        SonoraRecommendUiState(
            items = emptyList(),
            isLoading = false,
            isRefreshing = false,
            isColdStartDiscovery = !profile.hasPersonalizationSignals,
            isServingCachedOffline = false,
            errorMessage = lastNetworkError ?: RegionMusicEligibilityFilter.emptyRegionRecommendationsMessage(
                sectionTitle = "${domain.branding.AppBranding.RECOMMEND_NAME} songs",
                countryCode = profile.countryCode,
                providerName = provider.displayName
            ),
            profileSummary = profile.summarySubtitle,
            lastUpdatedAtMs = 0L,
            refreshGeneration = refreshGeneration,
            sections = emptyList(),
            musicDna = profile.musicDna.takeIf { profile.hasPersonalizationSignals && privacySettings.enabled },
            privacySettings = privacySettings,
            sessionMoodLabel = sessionProfile.dominantMoodLabel,
            feedbackEntries = interactions.feedbackEntries
        )
    }

    private fun filterCachedForCurrentRules(
        cached: CachedSonoraRecommendations?,
        profile: SonoraUserTasteProfile,
        interactions: domain.online.UserMusicInteractionSignal,
        offlineDownloadedUrls: Set<String>,
        requireOfflinePlayable: Boolean
    ): List<RecommendedSongItem> {
        if (cached == null) return emptyList()
        if (!cached.countryCode.equals(profile.countryCode, ignoreCase = true)) return emptyList()
        val dislikedUrls = (
            interactions.dislikedTrackUrls + interactions.notInterestedTrackUrls
            ).map { SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(it) }.toSet()
        val excludedIds = interactions.dislikedTrackIds + interactions.notInterestedTrackIds
        val normalizedOffline = offlineDownloadedUrls
            .map { SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(it) }
            .toSet()

        return cached.items.filter { item ->
            val track = item.track
            val normUrl = SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(track.contentUrl)
            val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(track.artist)
            if (!SonoraPersonalizedRecommendationEngine.isCandidateMetadataPlayable(track)) return@filter false
            if (normUrl in unavailableTrackUrls) return@filter false
            if (track.stableId in excludedIds || normUrl in dislikedUrls) return@filter false
            if (normArtist.isNotBlank() && normArtist in interactions.blockedArtistKeys) return@filter false
            if (profile.strictIndiaOnly && !RegionMusicEligibilityFilter.isVerifiedIndianTrack(track)) return@filter false
            if (requireOfflinePlayable && !item.isPlayableOffline && normUrl !in normalizedOffline) return@filter false
            true
        }
    }
}
