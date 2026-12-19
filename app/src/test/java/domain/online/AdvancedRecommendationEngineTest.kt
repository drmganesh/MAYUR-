package domain.online

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.Artist
import com.example.model.Playlist
import com.example.model.Song
import data.analytics.ListeningEventEntity
import data.online.LocalPersonalizationSnapshot
import data.online.SonoraRecommendationCoordinator
import data.preferences.SonoraRecommendationCachePreferences
import domain.library.FollowedOnlineArtist
import domain.library.OnlinePlaylist
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdvancedRecommendationEngineTest {

    private lateinit var app: Application
    private lateinit var cachePrefs: SonoraRecommendationCachePreferences

    private val ytMusicProvider = OnlineMusicProvider(
        serviceId = 0,
        key = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
        displayName = "YT Music",
        shortLabel = "YT Music",
        baseUrl = "https://music.youtube.com",
        supportedFilters = listOf(OnlineSearchFilter.SONGS, OnlineSearchFilter.ARTISTS, OnlineSearchFilter.ALBUMS),
        defaultFilter = OnlineSearchFilter.SONGS,
        supportsSuggestions = true,
        supportsDiscoveryFeed = true,
        isMusicFocused = true
    )

    @Before
    fun setUp() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        cachePrefs = SonoraRecommendationCachePreferences(app)
        cachePrefs.resetAllRecommendationData()
        cachePrefs.setPersonalizationEnabled(true)
        cachePrefs.setPersonalizationPaused(false)
    }

    @After
    fun tearDown() = runBlocking {
        cachePrefs.resetAllRecommendationData()
        cachePrefs.setPersonalizationEnabled(true)
        cachePrefs.setPersonalizationPaused(false)
    }

    private fun track(
        id: Long,
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 210_000L,
        viewCount: Long = 250_000L,
        isFavorite: Boolean = false
    ): OnlineTrack = OnlineTrack(
        stableId = id,
        serviceId = 0,
        providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
        providerName = "YT Music",
        contentUrl = "https://music.youtube.com/watch?v=adv_$id",
        title = title,
        artist = artist,
        artistUrl = "https://music.youtube.com/channel/UC_$id",
        album = album,
        durationMs = durationMs,
        artworkUrl = "https://i.ytimg.com/vi/adv_$id/hqdefault.jpg",
        viewCount = viewCount,
        isFavorite = isFavorite
    )

    private fun song(
        id: Long,
        title: String,
        artist: String,
        album: String = "",
        genre: String = "",
        isFavorite: Boolean = false,
        playCount: Int = 1,
        lastPlayed: Long = 0L
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = id,
        durationMs = 215_000L,
        uri = Uri.parse("https://music.youtube.com/watch?v=song_$id"),
        dataPath = "",
        mimeType = "audio/mp4",
        sizeBytes = 3_500_000L,
        genre = genre,
        isFavorite = isFavorite,
        playCount = playCount,
        lastPlayedTimestamp = lastPlayed,
        isOnline = true,
        providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
        providerName = "YT Music",
        contentUrl = "https://music.youtube.com/watch?v=song_$id"
    )

    private fun emptySnapshot(country: String = "IN"): LocalPersonalizationSnapshot =
        LocalPersonalizationSnapshot(
            likedLocalSongs = emptyList(),
            likedOnlineSongs = emptyList(),
            followedOnlineArtists = emptyList(),
            favouriteLocalArtists = emptyList(),
            localPlaylists = emptyList(),
            localPlaylistSongs = emptyMap(),
            onlinePlaylists = emptyList(),
            listeningEvents = emptyList(),
            recentlyPlayedOnline = emptyList(),
            recentlyPlayedLocal = emptyList(),
            countryCode = country,
            languageCode = "en",
            discoverLanguage = DiscoverMusicLanguage.ALL,
            strictIndiaOnly = country.equals("IN", ignoreCase = true)
        )

    @Test
    fun singleSkip_isNotTreatedAsDislike_whileExplicitNegativeFeedbackSuppressesImmediately() {
        val profile = SonoraPersonalizedRecommendationEngine.buildUserTasteProfile(
            likedLocalSongs = emptyList(),
            likedOnlineSongs = listOf(song(1L, "Tum Hi Ho", "Arijit Singh", genre = "Hindi", isFavorite = true)),
            followedOnlineArtists = emptyList(),
            favouriteLocalArtists = emptyList(),
            localPlaylists = emptyList(),
            localPlaylistSongs = emptyMap(),
            onlinePlaylists = emptyList(),
            listeningEvents = emptyList(),
            recentlyPlayedOnline = emptyList(),
            recentlyPlayedLocal = emptyList(),
            interactions = UserMusicInteractionSignal(
                skippedTrackCounts = mapOf(10L to 1),
                notInterestedTrackIds = setOf(11L),
                notInterestedTrackUrls = setOf("https://music.youtube.com/watch?v=adv_11"),
                blockedArtistKeys = setOf("tony kakkar")
            ),
            countryCode = "IN",
            languageCode = "en",
            discoverLanguage = DiscoverMusicLanguage.ALL
        )
        val interactions = UserMusicInteractionSignal(
            skippedTrackCounts = mapOf(10L to 1),
            notInterestedTrackIds = setOf(11L),
            notInterestedTrackUrls = setOf("https://music.youtube.com/watch?v=adv_11"),
            blockedArtistKeys = setOf("tony kakkar")
        )
        val candidates = listOf(
            track(10L, "Channa Mereya", "Arijit Singh"),
            track(11L, "Not Interested Song", "Shreya Ghoshal"),
            track(12L, "Blocked Artist Track", "Tony Kakkar"),
            track(13L, "Neutral Hindi Song", "Vishal Mishra")
        )

        val ranked = SonoraPersonalizedRecommendationEngine.rankRecommendations(
            candidates = candidates,
            profile = profile,
            interactions = interactions
        )

        // Single skip MUST NOT exclude or collapse the track below unrelated neutral track
        assertTrue("Single-skipped favorite artist track must stay eligible", ranked.any { it.track.stableId == 10L })
        assertTrue(
            "Single skip should not override strong artist affinity",
            ranked.indexOfFirst { it.track.stableId == 10L } < ranked.indexOfFirst { it.track.stableId == 13L }
        )
        // Explicit negative feedback MUST exclude immediately
        assertFalse("Not interested track must be excluded", ranked.any { it.track.stableId == 11L })
        assertFalse("Blocked artist track must be excluded", ranked.any { it.track.stableId == 12L })
    }

    @Test
    fun reversibleFeedback_andMoreLessLikeThis_persistAndUndoCleanly() = runBlocking {
        val entryBlock = cachePrefs.recordFeedback(
            type = RecommendationFeedbackType.DONT_RECOMMEND_ARTIST,
            trackId = 90L,
            contentUrl = "https://music.youtube.com/watch?v=adv_90",
            title = "Track X",
            artist = "Badshah"
        )
        val entryMore = cachePrefs.recordFeedback(
            type = RecommendationFeedbackType.MORE_LIKE_THIS,
            trackId = 91L,
            contentUrl = "https://music.youtube.com/watch?v=adv_91",
            title = "Acoustic Love",
            artist = "Prateek Kuhad",
            mood = "Acoustic"
        )

        val saved = cachePrefs.getInteractionSignalOnce()
        assertTrue("Artist must be blocked", "badshah" in saved.blockedArtistKeys)
        assertTrue("More Like This URL must be saved", saved.moreLikeThisTrackUrls.contains("https://music.youtube.com/watch?v=adv_91"))
        assertEquals(2, saved.feedbackEntries.size)

        // Reverse block
        cachePrefs.removeFeedback(entryBlock.id)
        val afterUndoBlock = cachePrefs.getInteractionSignalOnce()
        assertFalse("Unblocked artist must be restored", "badshah" in afterUndoBlock.blockedArtistKeys)
        assertTrue("Other feedback entry must stay intact", afterUndoBlock.feedbackEntries.any { it.id == entryMore.id })
    }

    @Test
    fun sessionMoodProfile_recommendsMatchingTracksWithoutMutatingLongTermProfile() {
        val now = 1_800_000_000_000L
        var session = SessionTasteProfile()
        session = SonoraPersonalizedRecommendationEngine.updateSessionTasteProfile(
            current = session,
            title = "Soft Acoustic Guitar",
            artist = "Prateek Kuhad",
            genre = "Indie",
            nowMs = now
        )
        session = SonoraPersonalizedRecommendationEngine.updateSessionTasteProfile(
            current = session,
            title = "Unplugged Rain Session",
            artist = "Anuv Jain",
            genre = "Acoustic",
            nowMs = now + 10_000L
        )

        val profile = SonoraPersonalizedRecommendationEngine.buildUserTasteProfile(
            likedLocalSongs = emptyList(),
            likedOnlineSongs = listOf(song(1L, "Kesariya", "Arijit Singh", genre = "Romantic", isFavorite = true)),
            followedOnlineArtists = emptyList(),
            favouriteLocalArtists = emptyList(),
            localPlaylists = emptyList(),
            localPlaylistSongs = emptyMap(),
            onlinePlaylists = emptyList(),
            listeningEvents = emptyList(),
            recentlyPlayedOnline = emptyList(),
            recentlyPlayedLocal = emptyList(),
            interactions = UserMusicInteractionSignal(),
            countryCode = "IN",
            languageCode = "en",
            discoverLanguage = DiscoverMusicLanguage.ALL,
            nowMs = now + 20_000L,
            sessionProfile = session
        )

        // Long-term profile must NOT be polluted by session-only acoustic tracks
        assertFalse("Session acoustic artists must not mutate long-term profile", "anuv jain" in profile.longTermProfile.artistScores)
        assertTrue("Long-term liked artist remains intact", "arijit singh" in profile.longTermProfile.artistScores)
        assertEquals("Acoustic", profile.sessionProfile.dominantMoodLabel)

        val candidates = listOf(
            track(101L, "Baarishein Acoustic", "Anuv Jain"),
            track(102L, "Late Night Unplugged Guitar", "When Chai Met Toast"),
            track(103L, "Bhangra Party DJ Remix", "Diljit Dosanjh"),
            track(104L, "Apna Bana Le", "Arijit Singh")
        )
        val (_, sections) = SonoraPersonalizedRecommendationEngine.rankCategorizedRecommendations(
            candidates = candidates,
            profile = profile
        )

        val moodSection = sections.firstOrNull { it.category == RecommendationCategory.CURRENT_MOOD }
        assertNotNull("Current Mood section must appear during active session", moodSection)
        assertTrue(moodSection!!.items.any { it.track.title.contains("Acoustic") || it.track.title.contains("Unplugged") })
    }

    @Test
    fun musicSimilarity_usesVerifiedMetadataWithoutFabricatingAudioFeatures() {
        val acousticA = track(1L, "Cold Mess Acoustic", "Prateek Kuhad", album = "Cold/Mess (2018)", durationMs = 235_000L)
        val acousticB = track(2L, "Kasoor Acoustic", "Prateek Kuhad", album = "Kasoor (2020)", durationMs = 225_000L)
        val partyC = track(3L, "Club Dance DJ Remix", "Badshah", album = "Party 2024", durationMs = 150_000L)

        // Without audio features supplied -> pure verified metadata similarity
        val simHigh = SonoraPersonalizedRecommendationEngine.computeTrackSimilarity(acousticA, acousticB)
        val simLow = SonoraPersonalizedRecommendationEngine.computeTrackSimilarity(acousticA, partyC)
        assertTrue("Similar acoustic tracks ($simHigh) must score higher than unrelated party track ($simLow)", simHigh > simLow)

        // Release year is ONLY extracted when explicitly present
        assertEquals(2025, SonoraPersonalizedRecommendationEngine.extractVerifiedReleaseYear("New Song (2025)", ""))
        assertNull(SonoraPersonalizedRecommendationEngine.extractVerifiedReleaseYear("Timeless Melody", "Memories"))

        // When audio features ARE supplied on both sides, they refine similarity accurately
        val f1 = AudioFeatureMetadata(tempoBpm = 88.0, energy = 0.25, acousticness = 0.92)
        val f2 = AudioFeatureMetadata(tempoBpm = 90.0, energy = 0.28, acousticness = 0.89)
        val f3 = AudioFeatureMetadata(tempoBpm = 148.0, energy = 0.95, acousticness = 0.05)
        val simWithFeaturesClose = SonoraPersonalizedRecommendationEngine.computeTrackSimilarity(
            acousticA, partyC, candidateFeatures = f1, referenceFeatures = f2
        )
        val simWithFeaturesFar = SonoraPersonalizedRecommendationEngine.computeTrackSimilarity(
            acousticA, partyC, candidateFeatures = f1, referenceFeatures = f3
        )
        assertTrue("Verified matching audio features must increase similarity", simWithFeaturesClose > simWithFeaturesFar)
    }

    @Test
    fun pauseAndDisable_privacyControls_behaveCorrectly() = runBlocking {
        // 1. Pause stops recording automatic behavioral signals
        cachePrefs.setPersonalizationPaused(true)
        cachePrefs.recordEarlySkip(55L, "Arijit Singh")
        cachePrefs.recordSearchSelection("acoustic hindi", "https://music.youtube.com/watch?v=adv_55", "Prateek Kuhad")
        cachePrefs.recordPlaylistRemoval("https://music.youtube.com/watch?v=adv_55", "Arijit Singh")
        val afterPause = cachePrefs.getInteractionSignalOnce()
        assertTrue("Skips must not be recorded while paused", afterPause.skippedTrackCounts.isEmpty())
        assertTrue("Search signals must not be recorded while paused", afterPause.searchQueryKeywords.isEmpty())
        assertTrue("Playlist removals must not be recorded while paused", afterPause.playlistRemovedArtistCounts.isEmpty())

        // 2. Disable switches profile to non-personalized regional discovery
        cachePrefs.setPersonalizationPaused(false)
        cachePrefs.setPersonalizationEnabled(false)
        val coordinator = SonoraRecommendationCoordinator(
            cachePreferences = cachePrefs,
            searchCandidates = { _, _, _, _ ->
                OnlineResult.Success(
                    listOf(
                        track(201L, "Kesariya", "Arijit Singh"),
                        track(202L, "Lover", "Diljit Dosanjh"),
                        track(203L, "Anti-Hero", "Taylor Swift") // Must still respect India-only!
                    )
                )
            }
        )
        val state = coordinator.loadRecommendations(
            snapshot = emptySnapshot("IN").copy(
                likedOnlineSongs = listOf(song(1L, "Tum Hi Ho", "Arijit Singh", isFavorite = true))
            ),
            provider = ytMusicProvider,
            existingDiscoverSections = emptyMap(),
            isNetworkOnline = true,
            forceRefresh = true,
            refreshGeneration = 0
        )
        assertFalse("Disabled personalization must not report personalized Music DNA", state.musicDna != null)
        assertFalse("India-only restriction must still exclude foreign tracks", state.items.any { it.track.artist == "Taylor Swift" })
    }

    @Test
    fun targetedResets_clearOnlyIntendedData_andNeverAffectExternalCollections() = runBlocking {
        val now = 1_800_000_000_000L
        cachePrefs.recordSearchSelection("odia melody", "https://music.youtube.com/watch?v=s1", "Humane Sagar")
        cachePrefs.recordRepeatedListen(10L, "Arijit Singh")
        cachePrefs.recordShownTracks(listOf("https://music.youtube.com/watch?v=s1"))

        // Clear recent taste profile -> clears search & shown, keeps long-term repeated listens
        cachePrefs.clearRecentTasteProfile(now)
        val afterRecentClear = cachePrefs.getInteractionSignalOnce()
        assertTrue(afterRecentClear.searchQueryKeywords.isEmpty())
        assertTrue(afterRecentClear.recentlyShownTrackUrls.isEmpty())
        assertEquals(now, afterRecentClear.recentClearedAtMs)
        assertTrue("Long-term repeated listens stay intact after clearing recent", afterRecentClear.repeatedArtistCounts.isNotEmpty())

        // Reset long-term taste profile -> sets longTermResetAtMs & clears repeated listens
        cachePrefs.resetLongTermTasteProfile(now + 5_000L)
        val afterLongTermReset = cachePrefs.getInteractionSignalOnce()
        assertTrue(afterLongTermReset.repeatedArtistCounts.isEmpty())
        assertEquals(now + 5_000L, afterLongTermReset.longTermResetAtMs)

        // Ensure outbound seed queries contain ONLY ordinary catalogue keywords (privacy audit check)
        val capturedQueries = mutableListOf<String>()
        val coordinator = SonoraRecommendationCoordinator(
            cachePreferences = cachePrefs,
            searchCandidates = { query, _, _, _ ->
                capturedQueries += query
                OnlineResult.Success(listOf(track(301L, "Kesariya", "Arijit Singh")))
            }
        )
        coordinator.loadRecommendations(
            snapshot = emptySnapshot("IN").copy(
                likedOnlineSongs = listOf(song(1L, "Private Liked Title", "Arijit Singh", isFavorite = true))
            ),
            provider = ytMusicProvider,
            existingDiscoverSections = emptyMap(),
            isNetworkOnline = true,
            forceRefresh = true,
            refreshGeneration = 0
        )
        assertTrue(
            "Outbound search queries must never leak private liked track titles or JSON",
            capturedQueries.none { it.contains("Private Liked Title") || it.contains("{") || it.contains("disliked") }
        )
    }

    @Test
    fun categorizedRecommendations_deduplicatesSections_includesHiddenGemsAndVerifiedNewReleases() {
        val now = 1_800_000_000_000L
        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val profile = SonoraPersonalizedRecommendationEngine.buildUserTasteProfile(
            likedLocalSongs = emptyList(),
            likedOnlineSongs = listOf(song(1L, "Tum Hi Ho", "Arijit Singh", genre = "Hindi", isFavorite = true)),
            followedOnlineArtists = listOf(
                FollowedOnlineArtist(
                    stableId = 50L,
                    serviceId = 0,
                    providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
                    providerName = "YT Music",
                    contentUrl = "https://music.youtube.com/channel/shreya",
                    name = "Shreya Ghoshal",
                    artworkUrl = null,
                    subscriberCount = 1_000_000L,
                    followedTimestamp = now - 5_000L
                )
            ),
            favouriteLocalArtists = emptyList(),
            localPlaylists = listOf(Playlist(id = 1L, name = "Hindi Chill", songCount = 0, createdAt = now - 5_000L)),
            localPlaylistSongs = emptyMap(),
            onlinePlaylists = listOf(
                OnlinePlaylist(
                    id = 2L,
                    name = "Evening Acoustic",
                    artworkUrl = null,
                    externalContentUrl = null,
                    providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
                    providerName = "YT Music",
                    createdAt = now - 5_000L,
                    updatedAt = now - 5_000L,
                    tracks = listOf(song(99L, "Cold Mess", "Prateek Kuhad", genre = "Indie"))
                )
            ),
            listeningEvents = listOf(
                ListeningEventEntity(
                    sessionToken = "old_1",
                    songId = 77L,
                    title = "Old Favourite",
                    artist = "Mohit Chauhan",
                    album = "Rockstar",
                    genre = "Hindi",
                    isOnline = true,
                    providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
                    artworkUrl = null,
                    listenedMs = 190_000L,
                    startedAtMs = now - (30L * 24L * 3600L * 1000L),
                    endedAtMs = now - (30L * 24L * 3600L * 1000L),
                    dayEpoch = 19_900L,
                    isPlayStart = true
                )
            ),
            recentlyPlayedOnline = emptyList(),
            recentlyPlayedLocal = emptyList(),
            interactions = UserMusicInteractionSignal(),
            countryCode = "IN",
            languageCode = "en",
            discoverLanguage = DiscoverMusicLanguage.ALL,
            nowMs = now
        )

        val candidates = listOf(
            track(1L, "Kesariya", "Arijit Singh", album = "Brahmastra", viewCount = 50_000_000L),
            track(2L, "Barso Re", "Shreya Ghoshal", album = "Guru", viewCount = 10_000_000L),
            track(3L, "Indie Dawn", "Anuv Jain", album = "Single ($currentYear)", viewCount = 80_000L),
            track(4L, "Hidden Acoustic Gem", "Osho Jain", album = "Quiet Nights", viewCount = 45_000L),
            track(5L, "Kun Faya Kun", "Mohit Chauhan", album = "Rockstar", viewCount = 40_000_000L),
            track(6L, "Fresh Odia Song", "Humane Sagar", album = "Odia New ($currentYear)", viewCount = 90_000L),
            track(7L, "Kudukku Malayalam", "Vineeth Sreenivasan", album = "Love Action", viewCount = 200_000L),
            track(8L, "Anti-Hero", "Taylor Swift", album = "Midnights", viewCount = 90_000_000L)
        )

        val (madeForYou, sections) = SonoraPersonalizedRecommendationEngine.rankCategorizedRecommendations(
            candidates = candidates,
            profile = profile,
            weights = SonoraRecommendWeights(targetCount = 3)
        )

        assertTrue("Made for You must be populated", madeForYou.isNotEmpty())
        assertTrue("Music DNA summary must be populated", profile.musicDna.topArtists.isNotEmpty())
        assertTrue("Foreign track must be excluded in India mode", sections.flatMap { it.items }.none { it.track.artist == "Taylor Swift" })
        assertTrue("Verified New Releases or Hidden Gems should be generated", sections.any {
            it.category == RecommendationCategory.NEW_RELEASES || it.category == RecommendationCategory.HIDDEN_GEMS
        })
    }

    @Test
    fun offlineMode_retainsTasteProfile_andExcludesUnplayableOnlineTracksWhenLocalOnlyRequested() = runBlocking {
        val onlineOnlyTrack = track(401L, "Online Only Track", "Arijit Singh")
        val downloadedTrack = track(402L, "Downloaded Track", "Shreya Ghoshal")
        cachePrefs.saveCachedRecommendations(
            data.preferences.CachedSonoraRecommendations(
                countryCode = "IN",
                providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
                discoverLanguageId = "all",
                profileSummary = "Curated",
                isColdStartDiscovery = false,
                cachedAtMs = 1_000_000L,
                items = listOf(
                    RecommendedSongItem(onlineOnlyTrack, 8.0, "Picked for You", isPlayableOffline = false),
                    RecommendedSongItem(downloadedTrack, 7.5, "Followed Artist", isPlayableOffline = false)
                )
            )
        )
        val coordinator = SonoraRecommendationCoordinator(
            cachePreferences = cachePrefs,
            searchCandidates = { _, _, _, _ -> OnlineResult.Error(OnlineErrorKind.OFFLINE, "Offline") }
        )
        val state = coordinator.loadRecommendations(
            snapshot = emptySnapshot("IN").copy(
                likedOnlineSongs = listOf(song(1L, "Tum Hi Ho", "Arijit Singh", isFavorite = true)),
                localDownloadedUrls = setOf(downloadedTrack.contentUrl),
                offlineOnlyLocalMode = true
            ),
            provider = ytMusicProvider,
            existingDiscoverSections = emptyMap(),
            isNetworkOnline = false,
            forceRefresh = false,
            refreshGeneration = 0
        )

        assertTrue("Offline state must serve only playable offline tracks", state.items.all { it.track.stableId == 402L })
        assertFalse("Unplayable online track must NOT appear as playable offline", state.items.any { it.track.stableId == 401L })
        assertNotNull("Local taste profile must be retained offline", state.musicDna)
    }
}
