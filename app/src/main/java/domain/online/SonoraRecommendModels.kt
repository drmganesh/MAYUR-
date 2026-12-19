package domain.online

/**
 * Distinct recommendation categories generated locally by MAYUR's hybrid engine.
 */
enum class RecommendationCategory(val id: String, val defaultTitle: String, val defaultSubtitle: String) {
    MADE_FOR_YOU("made_for_you", "Made for You", "Balanced from your taste and fresh picks"),
    YOUR_MUSIC_DNA("your_music_dna", "Your Music DNA", "The artists, sounds, and languages you gravitate toward"),
    MORE_LIKE_FAVOURITES("more_like_favourites", "More Like Your Favourites", "Songs closely matching tracks you love"),
    FAVOURITE_ARTISTS("favourite_artists", "Your Favourite Artists", "Music from artists you follow and return to"),
    REDISCOVER("rediscover", "Rediscover", "Tracks you enjoyed before, ready for another listen"),
    NEXT_DISCOVERY("next_discovery", "Your Next Discovery", "New artists and songs aligned with your taste"),
    BEYOND_YOUR_TASTE("beyond_your_taste", "Beyond Your Taste", "Thoughtful picks outside your usual rotation"),
    CURRENT_MOOD("current_mood", "Your Current Mood", "Adapted to your current listening session"),
    HIDDEN_GEMS("hidden_gems", "Hidden Gems", "Less familiar songs that fit your sound"),
    NEW_RELEASES("new_releases", "New Releases", "Verified recent releases from your interests")
}

/**
 * Reversible, local-only recommendation feedback types.
 */
enum class RecommendationFeedbackType(val id: String, val label: String) {
    MORE_LIKE_THIS("more_like_this", "More Like This"),
    LESS_LIKE_THIS("less_like_this", "Less Like This"),
    NOT_INTERESTED("not_interested", "Not Interested"),
    DONT_RECOMMEND_SONG("dont_recommend_song", "Don't Recommend This Song"),
    DONT_RECOMMEND_ARTIST("dont_recommend_artist", "Don't Recommend This Artist");

    companion object {
        fun fromId(raw: String?): RecommendationFeedbackType? =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) }
    }
}

/**
 * A single reversible feedback record stored strictly on-device so users can
 * review and undo any preference adjustment at any time.
 */
data class RecommendationFeedbackEntry(
    val id: String,
    val type: RecommendationFeedbackType,
    val trackId: Long = 0L,
    val contentUrl: String = "",
    val title: String = "",
    val artist: String = "",
    val genre: String = "",
    val mood: String = "",
    val language: String = "",
    val createdAtMs: Long = 0L
) {
    val isNegative: Boolean
        get() = type != RecommendationFeedbackType.MORE_LIKE_THIS
}

/**
 * Optional verified audio features supplied by a provider or local analyzer.
 * Every field stays null when unavailable — features are NEVER fabricated.
 */
data class AudioFeatureMetadata(
    val tempoBpm: Double? = null,
    val energy: Double? = null,
    val acousticness: Double? = null,
    val instrumentalness: Double? = null,
    val danceability: Double? = null,
    val moodTag: String? = null,
    val rhythmTag: String? = null
) {
    val hasAnyFeature: Boolean
        get() = tempoBpm != null || energy != null || acousticness != null ||
            instrumentalness != null || danceability != null ||
            !moodTag.isNullOrBlank() || !rhythmTag.isNullOrBlank()
}

/**
 * On-device privacy controls for personalized recommendations.
 */
data class PersonalizationPrivacySettings(
    val enabled: Boolean = true,
    val paused: Boolean = false
)

/**
 * Stable long-term musical preferences built from likes, follows, playlists,
 * and meaningful completed/repeated listening over time.
 */
data class LongTermTasteProfile(
    val artistScores: Map<String, Double> = emptyMap(),
    val genreScores: Map<String, Double> = emptyMap(),
    val languageScores: Map<String, Double> = emptyMap(),
    val moodScores: Map<String, Double> = emptyMap(),
    val albums: Set<String> = emptySet(),
    val displayArtistNames: Map<String, String> = emptyMap(),
    val meaningfulTrackCount: Int = 0
) {
    val isEmpty: Boolean
        get() = artistScores.isEmpty() && genreScores.isEmpty() &&
            languageScores.isEmpty() && moodScores.isEmpty()
}

/**
 * Time-decayed recent taste profile reflecting newly explored artists, genres,
 * languages, and search selections without overwriting long-term taste.
 */
data class RecentTasteProfile(
    val artistScores: Map<String, Double> = emptyMap(),
    val genreScores: Map<String, Double> = emptyMap(),
    val languageScores: Map<String, Double> = emptyMap(),
    val moodScores: Map<String, Double> = emptyMap(),
    val searchKeywords: Set<String> = emptySet(),
    val displayArtistNames: Map<String, String> = emptyMap()
) {
    val isEmpty: Boolean
        get() = artistScores.isEmpty() && genreScores.isEmpty() &&
            languageScores.isEmpty() && moodScores.isEmpty() && searchKeywords.isEmpty()
}

/**
 * Ephemeral profile capturing only the current listening session's mood/style.
 * Never permanently modifies [LongTermTasteProfile].
 */
data class SessionTasteProfile(
    val sessionStartedAtMs: Long = 0L,
    val trackCount: Int = 0,
    val moodScores: Map<String, Double> = emptyMap(),
    val genreScores: Map<String, Double> = emptyMap(),
    val languageScores: Map<String, Double> = emptyMap(),
    val artistScores: Map<String, Double> = emptyMap(),
    val avgDurationMs: Long = 0L,
    val dominantMoodLabel: String? = null,
    val dominantStyleLabel: String? = null
) {
    val hasActiveSession: Boolean
        get() = trackCount > 0 && (moodScores.isNotEmpty() || genreScores.isNotEmpty() ||
            languageScores.isNotEmpty() || artistScores.isNotEmpty())
}

/**
 * Privacy-safe high-level summary of the user's musical taste ("Your Music DNA").
 * Avoids exposing sensitive granular counts or timestamps.
 */
data class MusicDnaSummary(
    val topArtists: List<String> = emptyList(),
    val topGenres: List<String> = emptyList(),
    val topLanguages: List<String> = emptyList(),
    val topMoods: List<String> = emptyList(),
    val styleDescriptors: List<String> = emptyList(),
    val diversityPercent: Int = 0
)

/**
 * Configurable ranking weights for the local-only MAYUR recommendation engine.
 * Never hardcoded to a single signal: every factor contributes transparently
 * and can be tuned or tested independently.
 */
data class SonoraRecommendWeights(
    val followedArtistWeight: Double = 5.5,
    val likedSongsSimilarityWeight: Double = 2.8,
    val playlistSimilarityWeight: Double = 2.2,
    val listeningHistoryWeight: Double = 2.0,
    val recentListeningWeight: Double = 1.6,
    val genreAndLanguageWeight: Double = 1.4,
    val freshnessAndAvailabilityWeight: Double = 1.2,
    val positiveInteractionBoost: Double = 1.5,
    val skipPenalty: Double = -1.6,
    val dislikeArtistPenalty: Double = -4.0,
    val alreadyLikedPenalty: Double = -2.6,
    val previouslyShownPenalty: Double = -1.8,
    val maxTracksPerArtist: Int = 2,
    val familiarFavoriteRatio: Double = 0.20,
    val targetCount: Int = 16,
    val minMeaningfulListenMs: Long = 20_000L,
    val completedSessionMs: Long = 90_000L,
    val completedSessionRatio: Double = 0.70,
    val recentHalfLifeDays: Double = 14.0,
    val onboardingArtistWeight: Double = 3.6,
    val onboardingGenreWeight: Double = 1.9,
    val onboardingLikedTrackBoost: Double = 2.4,
    val onboardingPassedArtistPenalty: Double = -1.6,
    // Advanced hybrid weights
    val longTermSimilarityWeight: Double = 2.2,
    val recentSimilarityWeight: Double = 2.0,
    val sessionMoodWeight: Double = 2.4,
    val trackSimilarityWeight: Double = 1.8,
    val completionWeight: Double = 1.3,
    val replayWeight: Double = 1.6,
    val playlistRemovalPenalty: Double = -1.1,
    val searchSignalWeight: Double = 1.2,
    val discoveryValueWeight: Double = 1.15,
    val moreLikeThisBoost: Double = 2.6,
    val lessLikeThisPenalty: Double = -3.2,
    val notInterestedPenalty: Double = -6.0,
    val dontRecommendArtistPenalty: Double = -10.0,
    val ordinarySingleSkipPenalty: Double = -0.1,
    val repeatedSkipThreshold: Int = 2,
    val popularityCapBonus: Double = 0.45
)

/**
 * Local-only user interaction feedback captured from MAYUR playback & UI actions:
 * Likes, Dislikes, Not Interested, Don't Recommend Song/Artist, Less/More Like This,
 * Early Skips, Play Next, Repeated Listening, Playlist Removals, Search Selections,
 * and Recently Shown set.
 */
data class UserMusicInteractionSignal(
    val dislikedTrackIds: Set<Long> = emptySet(),
    val dislikedTrackUrls: Set<String> = emptySet(),
    val dislikedArtistCounts: Map<String, Int> = emptyMap(),
    val skippedTrackCounts: Map<Long, Int> = emptyMap(),
    val skippedArtistCounts: Map<String, Int> = emptyMap(),
    val playNextTrackIds: Set<Long> = emptySet(),
    val playNextArtistCounts: Map<String, Int> = emptyMap(),
    val repeatedTrackCounts: Map<Long, Int> = emptyMap(),
    val repeatedArtistCounts: Map<String, Int> = emptyMap(),
    val recentlyShownTrackUrls: List<String> = emptyList(),
    val lastUpdatedAtMs: Long = 0L,
    // Extended local-only signals
    val notInterestedTrackIds: Set<Long> = emptySet(),
    val notInterestedTrackUrls: Set<String> = emptySet(),
    val blockedArtistKeys: Set<String> = emptySet(),
    val blockedArtistNames: Map<String, String> = emptyMap(),
    val playlistRemovedTrackUrls: Set<String> = emptySet(),
    val playlistRemovedArtistCounts: Map<String, Int> = emptyMap(),
    val searchSelectedTrackUrls: Set<String> = emptySet(),
    val searchSelectedArtistCounts: Map<String, Int> = emptyMap(),
    val searchQueryKeywords: List<String> = emptyList(),
    val lessLikeThisTraitCounts: Map<String, Int> = emptyMap(),
    val moreLikeThisTrackUrls: Set<String> = emptySet(),
    val moreLikeThisTraitCounts: Map<String, Int> = emptyMap(),
    val feedbackEntries: List<RecommendationFeedbackEntry> = emptyList(),
    val recentClearedAtMs: Long = 0L,
    val longTermResetAtMs: Long = 0L
) {
    val hasAnyPositiveSignals: Boolean
        get() = playNextArtistCounts.isNotEmpty() ||
            repeatedArtistCounts.isNotEmpty() ||
            searchSelectedArtistCounts.isNotEmpty() ||
            moreLikeThisTrackUrls.isNotEmpty() ||
            moreLikeThisTraitCounts.isNotEmpty()

    val negativeFeedbackEntries: List<RecommendationFeedbackEntry>
        get() = feedbackEntries.filter { it.isNegative }
}

/**
 * A real search query seed derived from user taste or cold-start discovery.
 * Contains ONLY ordinary catalogue keywords (never history, profiles, or feedback data).
 */
data class SonoraSeedQuery(
    val query: String,
    val reasonHint: String,
    val priority: Double,
    val artistSeed: String? = null,
    val languageTag: String? = null
)

/**
 * Aggregated local user taste profile constructed solely from on-device MAYUR data:
 * Long-term profile, Recent time-decayed profile, ephemeral Session profile,
 * Music DNA summary, and interaction feedback.
 */
data class SonoraUserTasteProfile(
    val hasPersonalizationSignals: Boolean,
    val countryCode: String,
    val languageCode: String,
    val discoverLanguage: DiscoverMusicLanguage,
    val strictIndiaOnly: Boolean,
    val followedArtistScores: Map<String, Double> = emptyMap(),
    val likedArtistScores: Map<String, Double> = emptyMap(),
    val playlistArtistScores: Map<String, Double> = emptyMap(),
    val historyArtistScores: Map<String, Double> = emptyMap(),
    val recentArtistScores: Map<String, Double> = emptyMap(),
    val preferredGenres: Map<String, Double> = emptyMap(),
    val preferredLanguages: Map<String, Double> = emptyMap(),
    val preferredAlbums: Set<String> = emptySet(),
    val preferredMoods: Map<String, Double> = emptyMap(),
    val playlistNamesByArtist: Map<String, String> = emptyMap(),
    val likedTrackKeys: Set<String> = emptySet(),
    val familiarFavoriteKeys: Set<String> = emptySet(),
    val topDisplayArtists: List<String> = emptyList(),
    val seedQueries: List<SonoraSeedQuery> = emptyList(),
    val summarySubtitle: String = "",
    val onboardingArtistScores: Map<String, Double> = emptyMap(),
    val onboardingLikedTrackUrls: Set<String> = emptySet(),
    val onboardingPassedTrackUrls: Set<String> = emptySet(),
    val onboardingPassedArtistCounts: Map<String, Int> = emptyMap(),
    // Layered profiles & privacy state
    val longTermProfile: LongTermTasteProfile = LongTermTasteProfile(),
    val recentProfile: RecentTasteProfile = RecentTasteProfile(),
    val sessionProfile: SessionTasteProfile = SessionTasteProfile(),
    val musicDna: MusicDnaSummary = MusicDnaSummary(),
    val personalizationEnabled: Boolean = true,
    val personalizationPaused: Boolean = false,
    val rediscoverArtistKeys: Set<String> = emptySet(),
    val rediscoverTrackKeys: Set<String> = emptySet(),
    val referenceFavoriteTracks: List<OnlineTrack> = emptyList()
)

/**
 * A verified, deduplicated, ranked track ready to display in MAYUR Recommendations.
 */
data class RecommendedSongItem(
    val track: OnlineTrack,
    val score: Double,
    val reasonLabel: String,
    val isFamiliarFavorite: Boolean = false,
    val detectedLanguage: String? = null,
    val category: RecommendationCategory = RecommendationCategory.MADE_FOR_YOU,
    val isPlayableOffline: Boolean = false
)

/**
 * A single categorized shelf of deduplicated recommendations.
 */
data class CategorizedRecommendationSection(
    val category: RecommendationCategory,
    val title: String,
    val subtitle: String,
    val items: List<RecommendedSongItem>
)

/**
 * UI state for the Online Music Home "MAYUR Recommendations" section and expanded categories.
 */
data class SonoraRecommendUiState(
    val items: List<RecommendedSongItem> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isColdStartDiscovery: Boolean = false,
    val isServingCachedOffline: Boolean = false,
    val errorMessage: String? = null,
    val profileSummary: String = "",
    val lastUpdatedAtMs: Long = 0L,
    val refreshGeneration: Int = 0,
    // Upgraded categorized & privacy-aware fields
    val sections: List<CategorizedRecommendationSection> = emptyList(),
    val musicDna: MusicDnaSummary? = null,
    val privacySettings: PersonalizationPrivacySettings = PersonalizationPrivacySettings(),
    val sessionMoodLabel: String? = null,
    val feedbackEntries: List<RecommendationFeedbackEntry> = emptyList()
)
