package data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.online.OnlineItemKind
import domain.online.OnlineTrack
import domain.online.PersonalizationPrivacySettings
import domain.online.RecommendationFeedbackEntry
import domain.online.RecommendationFeedbackType
import domain.online.RecommendedSongItem
import domain.online.SonoraPersonalizedRecommendationEngine
import domain.online.UserMusicInteractionSignal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.UUID

private const val TAG = "SonoraRecCachePrefs"
private const val MAX_STORED_ENTRIES = 120
private const val MAX_RECENT_SHOWN = 64
private const val MAX_FEEDBACK_ENTRIES = 180
private const val MAX_SEARCH_KEYWORDS = 32

private val Context.sonoraRecommendDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sonora_personalized_recommendations",
    corruptionHandler = ReplaceFileCorruptionHandler { ex ->
        Log.e(TAG, "Corrupted recommendation DataStore recovered with defaults", ex)
        emptyPreferences()
    }
)

data class CachedSonoraRecommendations(
    val countryCode: String,
    val providerKey: String,
    val discoverLanguageId: String,
    val profileSummary: String,
    val isColdStartDiscovery: Boolean,
    val cachedAtMs: Long,
    val items: List<RecommendedSongItem>
)

/**
 * 100% local-only DataStore persistence for:
 * 1. Privacy settings (enabled / paused).
 * 2. Reversible recommendation feedback (More/Less Like This, Not Interested,
 *    Don't Recommend This Song/Artist) and local interaction signals.
 * 3. Offline-resilient cached recommendation metadata (canonical content URLs & display metadata
 *    only — NEVER temporary streaming URLs, NEVER uploaded to any remote server).
 */
class SonoraRecommendationCachePreferences(private val context: Context) {

    companion object {
        private val KEY_INTERACTIONS_JSON = stringPreferencesKey("sonora_rec_interactions_json")
        private val KEY_CACHED_RECS_JSON = stringPreferencesKey("sonora_rec_cached_items_json")
        private val KEY_PRIVACY_JSON = stringPreferencesKey("sonora_rec_privacy_json")
    }

    private val safeData: Flow<Preferences> = context.sonoraRecommendDataStore.data.catch { exception ->
        if (exception is IOException) {
            Log.e(TAG, "IO error reading recommendation DataStore, using defaults", exception)
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val interactionSignalFlow: Flow<UserMusicInteractionSignal> = safeData.map { prefs ->
        decodeInteractions(prefs[KEY_INTERACTIONS_JSON])
    }

    val privacySettingsFlow: Flow<PersonalizationPrivacySettings> = safeData.map { prefs ->
        decodePrivacy(prefs[KEY_PRIVACY_JSON])
    }

    suspend fun getInteractionSignalOnce(): UserMusicInteractionSignal =
        decodeInteractions(safeData.first()[KEY_INTERACTIONS_JSON])

    suspend fun getPrivacySettingsOnce(): PersonalizationPrivacySettings =
        decodePrivacy(safeData.first()[KEY_PRIVACY_JSON])

    suspend fun getCachedRecommendationsOnce(): CachedSonoraRecommendations? =
        decodeCachedRecommendations(safeData.first()[KEY_CACHED_RECS_JSON])

    suspend fun setPersonalizationEnabled(enabled: Boolean) {
        updatePrivacy { it.copy(enabled = enabled) }
    }

    suspend fun setPersonalizationPaused(paused: Boolean) {
        updatePrivacy { it.copy(paused = paused) }
    }

    private suspend fun shouldRecordBehaviour(): Boolean {
        val privacy = getPrivacySettingsOnce()
        return privacy.enabled && !privacy.paused
    }

    suspend fun recordDislike(trackId: Long, contentUrl: String, artist: String, title: String = "") {
        recordFeedback(
            type = RecommendationFeedbackType.DONT_RECOMMEND_SONG,
            trackId = trackId,
            contentUrl = contentUrl,
            title = title,
            artist = artist
        )
    }

    /**
     * Records an explicit user feedback action locally and immediately.
     * Explicit feedback always executes immediately even if background behavioural learning is paused.
     */
    suspend fun recordFeedback(
        type: RecommendationFeedbackType,
        trackId: Long = 0L,
        contentUrl: String = "",
        title: String = "",
        artist: String = "",
        genre: String = "",
        mood: String = "",
        language: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): RecommendationFeedbackEntry {
        val normUrl = SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(contentUrl)
        val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(artist)
        val entry = RecommendationFeedbackEntry(
            id = "fb_${nowMs}_${UUID.randomUUID().toString().take(8)}",
            type = type,
            trackId = trackId,
            contentUrl = normUrl,
            title = title.trim(),
            artist = artist.trim(),
            genre = genre.trim(),
            mood = mood.trim(),
            language = language.trim(),
            createdAtMs = nowMs
        )
        updateInteractions { current ->
            val dedupedExisting = current.feedbackEntries.filterNot { existing ->
                existing.type == type && (
                    (normUrl.isNotBlank() && existing.contentUrl == normUrl && type != RecommendationFeedbackType.DONT_RECOMMEND_ARTIST) ||
                        (type == RecommendationFeedbackType.DONT_RECOMMEND_ARTIST &&
                            SonoraPersonalizedRecommendationEngine.normalizeKey(existing.artist) == normArtist && normArtist.isNotBlank())
                    )
            }
            val nextEntries = (dedupedExisting + entry).takeLast(MAX_FEEDBACK_ENTRIES)
            applyFeedbackToSignal(current.copy(feedbackEntries = nextEntries, lastUpdatedAtMs = nowMs), entry)
        }
        return entry
    }

    /**
     * Reverses a previously saved feedback entry and recomputes affected sets/counters accurately.
     */
    suspend fun removeFeedback(entryId: String, nowMs: Long = System.currentTimeMillis()) {
        updateInteractions { current ->
            val removed = current.feedbackEntries.firstOrNull { it.id == entryId } ?: return@updateInteractions current
            val remaining = current.feedbackEntries.filterNot { it.id == entryId }
            rebuildDerivedFeedbackFields(current, removed, remaining, nowMs)
        }
    }

    suspend fun unblockArtist(artistKey: String, nowMs: Long = System.currentTimeMillis()) {
        val norm = SonoraPersonalizedRecommendationEngine.normalizeKey(artistKey)
        if (norm.isBlank()) return
        updateInteractions { current ->
            val remainingEntries = current.feedbackEntries.filterNot {
                it.type == RecommendationFeedbackType.DONT_RECOMMEND_ARTIST &&
                    SonoraPersonalizedRecommendationEngine.normalizeKey(it.artist) == norm
            }
            val nextBlockedKeys = current.blockedArtistKeys - norm
            val nextBlockedNames = current.blockedArtistNames - norm
            current.copy(
                blockedArtistKeys = nextBlockedKeys,
                blockedArtistNames = nextBlockedNames,
                feedbackEntries = remainingEntries,
                lastUpdatedAtMs = nowMs
            )
        }
    }

    suspend fun recordEarlySkip(trackId: Long, artist: String) {
        if (!shouldRecordBehaviour()) return
        updateInteractions { current ->
            val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(artist)
            val nextTrackSkips = current.skippedTrackCounts.toMutableMap()
            nextTrackSkips[trackId] = (nextTrackSkips[trackId] ?: 0) + 1
            val nextArtistSkips = current.skippedArtistCounts.toMutableMap()
            if (normArtist.isNotBlank()) {
                nextArtistSkips[normArtist] = (nextArtistSkips[normArtist] ?: 0) + 1
            }
            current.copy(
                skippedTrackCounts = trimLongCounterMap(nextTrackSkips),
                skippedArtistCounts = trimCounterMap(nextArtistSkips),
                lastUpdatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordPlayNext(trackId: Long, artist: String) {
        if (!shouldRecordBehaviour()) return
        updateInteractions { current ->
            val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(artist)
            val nextIds = (current.playNextTrackIds + trackId).toList().takeLast(MAX_STORED_ENTRIES).toSet()
            val nextArtists = current.playNextArtistCounts.toMutableMap()
            if (normArtist.isNotBlank()) {
                nextArtists[normArtist] = (nextArtists[normArtist] ?: 0) + 1
            }
            current.copy(
                playNextTrackIds = nextIds,
                playNextArtistCounts = trimCounterMap(nextArtists),
                lastUpdatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordRepeatedListen(trackId: Long, artist: String) {
        if (!shouldRecordBehaviour()) return
        updateInteractions { current ->
            val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(artist)
            val nextTracks = current.repeatedTrackCounts.toMutableMap()
            nextTracks[trackId] = (nextTracks[trackId] ?: 0) + 1
            val nextArtists = current.repeatedArtistCounts.toMutableMap()
            if (normArtist.isNotBlank()) {
                nextArtists[normArtist] = (nextArtists[normArtist] ?: 0) + 1
            }
            current.copy(
                repeatedTrackCounts = trimLongCounterMap(nextTracks),
                repeatedArtistCounts = trimCounterMap(nextArtists),
                lastUpdatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordPlaylistRemoval(contentUrl: String, artist: String) {
        if (!shouldRecordBehaviour()) return
        updateInteractions { current ->
            val normUrl = SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(contentUrl)
            val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(artist)
            val nextUrls = if (normUrl.isNotBlank()) {
                (current.playlistRemovedTrackUrls + normUrl).toList().takeLast(MAX_STORED_ENTRIES).toSet()
            } else {
                current.playlistRemovedTrackUrls
            }
            val nextArtists = current.playlistRemovedArtistCounts.toMutableMap()
            if (normArtist.isNotBlank()) {
                nextArtists[normArtist] = (nextArtists[normArtist] ?: 0) + 1
            }
            current.copy(
                playlistRemovedTrackUrls = nextUrls,
                playlistRemovedArtistCounts = trimCounterMap(nextArtists),
                lastUpdatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordSearchSelection(query: String, contentUrl: String = "", artist: String = "") {
        if (!shouldRecordBehaviour()) return
        val extractedKeywords = SonoraPersonalizedRecommendationEngine.extractSearchPreferenceKeywords(query)
        val normUrl = SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(contentUrl)
        val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(artist)
        if (extractedKeywords.isEmpty() && normUrl.isBlank() && normArtist.isBlank()) return

        updateInteractions { current ->
            val nextUrls = if (normUrl.isNotBlank()) {
                (current.searchSelectedTrackUrls + normUrl).toList().takeLast(MAX_STORED_ENTRIES).toSet()
            } else {
                current.searchSelectedTrackUrls
            }
            val nextArtists = current.searchSelectedArtistCounts.toMutableMap()
            if (normArtist.isNotBlank()) {
                nextArtists[normArtist] = (nextArtists[normArtist] ?: 0) + 1
            }
            val nextKeywords = (current.searchQueryKeywords + extractedKeywords)
                .distinct()
                .takeLast(MAX_SEARCH_KEYWORDS)
            current.copy(
                searchSelectedTrackUrls = nextUrls,
                searchSelectedArtistCounts = trimCounterMap(nextArtists),
                searchQueryKeywords = nextKeywords,
                lastUpdatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordShownTracks(contentUrls: List<String>) {
        if (contentUrls.isEmpty()) return
        updateInteractions { current ->
            val normalizedNew = contentUrls
                .map { SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(it) }
                .filter { it.isNotBlank() }
            val merged = (current.recentlyShownTrackUrls + normalizedNew)
                .distinct()
                .takeLast(MAX_RECENT_SHOWN)
            current.copy(
                recentlyShownTrackUrls = merged
            )
        }
    }

    suspend fun saveCachedRecommendations(cache: CachedSonoraRecommendations) {
        try {
            val encoded = encodeCachedRecommendations(cache)
            context.sonoraRecommendDataStore.edit { prefs ->
                prefs[KEY_CACHED_RECS_JSON] = encoded
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving cached recommendations", e)
        }
    }

    /** Clears only recent taste signals (recent searches, play-next, shown history). Never deletes files/playlists/likes. */
    suspend fun clearRecentTasteProfile(nowMs: Long = System.currentTimeMillis()) {
        updateInteractions { current ->
            current.copy(
                playNextTrackIds = emptySet(),
                playNextArtistCounts = emptyMap(),
                searchSelectedTrackUrls = emptySet(),
                searchSelectedArtistCounts = emptyMap(),
                searchQueryKeywords = emptyList(),
                recentlyShownTrackUrls = emptyList(),
                recentClearedAtMs = nowMs,
                lastUpdatedAtMs = nowMs
            )
        }
        clearCachedRecommendationsOnly()
    }

    /** Resets only derived long-term taste profile weights without deleting likes, playlists, follows, or files. */
    suspend fun resetLongTermTasteProfile(nowMs: Long = System.currentTimeMillis()) {
        updateInteractions { current ->
            current.copy(
                repeatedTrackCounts = emptyMap(),
                repeatedArtistCounts = emptyMap(),
                playlistRemovedTrackUrls = emptySet(),
                playlistRemovedArtistCounts = emptyMap(),
                longTermResetAtMs = nowMs,
                lastUpdatedAtMs = nowMs
            )
        }
        clearCachedRecommendationsOnly()
    }

    /** Clears recommendation exposure history, cached picks, and search-derived recommendation cues. */
    suspend fun clearRecommendationHistory(nowMs: Long = System.currentTimeMillis()) {
        updateInteractions { current ->
            current.copy(
                recentlyShownTrackUrls = emptyList(),
                searchSelectedTrackUrls = emptySet(),
                searchSelectedArtistCounts = emptyMap(),
                searchQueryKeywords = emptyList(),
                lastUpdatedAtMs = nowMs
            )
        }
        clearCachedRecommendationsOnly()
    }

    /** Clears all local recommendation profiles, feedback, and cached picks (keeps privacy toggle intact). */
    suspend fun resetAllRecommendationData() {
        try {
            context.sonoraRecommendDataStore.edit { prefs ->
                prefs.remove(KEY_INTERACTIONS_JSON)
                prefs.remove(KEY_CACHED_RECS_JSON)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed resetting recommendation data", e)
        }
    }

    /** Backwards-compatible alias called during full listening history reset. */
    suspend fun clearAllForHistoryReset() = resetAllRecommendationData()

    private suspend fun clearCachedRecommendationsOnly() {
        try {
            context.sonoraRecommendDataStore.edit { prefs ->
                prefs.remove(KEY_CACHED_RECS_JSON)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed clearing cached recommendations", e)
        }
    }

    private fun applyFeedbackToSignal(
        signal: UserMusicInteractionSignal,
        entry: RecommendationFeedbackEntry
    ): UserMusicInteractionSignal {
        val normArtist = SonoraPersonalizedRecommendationEngine.normalizeKey(entry.artist)
        val normUrl = SonoraPersonalizedRecommendationEngine.normalizeTrackUrl(entry.contentUrl)
        return when (entry.type) {
            RecommendationFeedbackType.NOT_INTERESTED -> {
                signal.copy(
                    notInterestedTrackIds = if (entry.trackId != 0L) (signal.notInterestedTrackIds + entry.trackId).toList().takeLast(MAX_STORED_ENTRIES).toSet() else signal.notInterestedTrackIds,
                    notInterestedTrackUrls = if (normUrl.isNotBlank()) (signal.notInterestedTrackUrls + normUrl).toList().takeLast(MAX_STORED_ENTRIES).toSet() else signal.notInterestedTrackUrls
                )
            }
            RecommendationFeedbackType.DONT_RECOMMEND_SONG -> {
                val nextArtists = signal.dislikedArtistCounts.toMutableMap()
                if (normArtist.isNotBlank()) {
                    nextArtists[normArtist] = (nextArtists[normArtist] ?: 0) + 1
                }
                signal.copy(
                    dislikedTrackIds = if (entry.trackId != 0L) (signal.dislikedTrackIds + entry.trackId).toList().takeLast(MAX_STORED_ENTRIES).toSet() else signal.dislikedTrackIds,
                    dislikedTrackUrls = if (normUrl.isNotBlank()) (signal.dislikedTrackUrls + normUrl).toList().takeLast(MAX_STORED_ENTRIES).toSet() else signal.dislikedTrackUrls,
                    dislikedArtistCounts = trimCounterMap(nextArtists)
                )
            }
            RecommendationFeedbackType.DONT_RECOMMEND_ARTIST -> {
                val nextNames = signal.blockedArtistNames.toMutableMap()
                if (normArtist.isNotBlank()) {
                    nextNames[normArtist] = entry.artist.trim().ifBlank { normArtist }
                }
                signal.copy(
                    blockedArtistKeys = if (normArtist.isNotBlank()) (signal.blockedArtistKeys + normArtist).toList().takeLast(MAX_STORED_ENTRIES).toSet() else signal.blockedArtistKeys,
                    blockedArtistNames = nextNames
                )
            }
            RecommendationFeedbackType.LESS_LIKE_THIS -> {
                val nextTraits = signal.lessLikeThisTraitCounts.toMutableMap()
                extractTraits(entry, normArtist).forEach { key ->
                    nextTraits[key] = (nextTraits[key] ?: 0) + 1
                }
                signal.copy(
                    lessLikeThisTraitCounts = trimCounterMap(nextTraits),
                    notInterestedTrackUrls = if (normUrl.isNotBlank()) (signal.notInterestedTrackUrls + normUrl).toList().takeLast(MAX_STORED_ENTRIES).toSet() else signal.notInterestedTrackUrls
                )
            }
            RecommendationFeedbackType.MORE_LIKE_THIS -> {
                val nextTraits = signal.moreLikeThisTraitCounts.toMutableMap()
                extractTraits(entry, normArtist).forEach { key ->
                    nextTraits[key] = (nextTraits[key] ?: 0) + 1
                }
                signal.copy(
                    moreLikeThisTrackUrls = if (normUrl.isNotBlank()) (signal.moreLikeThisTrackUrls + normUrl).toList().takeLast(MAX_STORED_ENTRIES).toSet() else signal.moreLikeThisTrackUrls,
                    moreLikeThisTraitCounts = trimCounterMap(nextTraits)
                )
            }
        }
    }

    private fun rebuildDerivedFeedbackFields(
        previous: UserMusicInteractionSignal,
        removed: RecommendationFeedbackEntry,
        remaining: List<RecommendationFeedbackEntry>,
        nowMs: Long
    ): UserMusicInteractionSignal {
        var rebuilt = previous.copy(
            dislikedTrackIds = emptySet(),
            dislikedTrackUrls = emptySet(),
            dislikedArtistCounts = emptyMap(),
            notInterestedTrackIds = emptySet(),
            notInterestedTrackUrls = emptySet(),
            blockedArtistKeys = emptySet(),
            blockedArtistNames = emptyMap(),
            lessLikeThisTraitCounts = emptyMap(),
            moreLikeThisTrackUrls = emptySet(),
            moreLikeThisTraitCounts = emptyMap(),
            feedbackEntries = remaining,
            lastUpdatedAtMs = nowMs
        )
        // Reapply all remaining feedback entries cleanly
        remaining.forEach { entry ->
            rebuilt = applyFeedbackToSignal(rebuilt, entry)
        }
        // Keep any legacy disliked entries that were not linked to the removed item
        if (removed.type != RecommendationFeedbackType.DONT_RECOMMEND_SONG) {
            rebuilt = rebuilt.copy(
                dislikedTrackIds = previous.dislikedTrackIds + rebuilt.dislikedTrackIds,
                dislikedTrackUrls = previous.dislikedTrackUrls + rebuilt.dislikedTrackUrls,
                dislikedArtistCounts = rebuilt.dislikedArtistCounts.ifEmpty { previous.dislikedArtistCounts }
            )
        }
        return rebuilt
    }

    private fun extractTraits(entry: RecommendationFeedbackEntry, normArtist: String): List<String> = buildList {
        if (normArtist.isNotBlank()) add("artist:$normArtist")
        if (entry.genre.isNotBlank()) add("genre:${SonoraPersonalizedRecommendationEngine.normalizeKey(entry.genre)}")
        if (entry.mood.isNotBlank()) add("mood:${entry.mood.lowercase(Locale.ROOT)}")
        if (entry.language.isNotBlank()) add("lang:${entry.language.lowercase(Locale.ROOT)}")
    }

    private suspend fun updatePrivacy(transform: (PersonalizationPrivacySettings) -> PersonalizationPrivacySettings) {
        try {
            context.sonoraRecommendDataStore.edit { prefs ->
                val current = decodePrivacy(prefs[KEY_PRIVACY_JSON])
                prefs[KEY_PRIVACY_JSON] = encodePrivacy(transform(current))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed updating personalization privacy settings", e)
        }
    }

    private suspend fun updateInteractions(transform: (UserMusicInteractionSignal) -> UserMusicInteractionSignal) {
        try {
            context.sonoraRecommendDataStore.edit { prefs ->
                val current = decodeInteractions(prefs[KEY_INTERACTIONS_JSON])
                val updated = transform(current)
                prefs[KEY_INTERACTIONS_JSON] = encodeInteractions(updated)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed updating recommendation interaction signals", e)
        }
    }

    private fun trimCounterMap(map: Map<String, Int>): Map<String, Int> {
        if (map.size <= MAX_STORED_ENTRIES) return map
        return map.entries.sortedByDescending { it.value }.take(MAX_STORED_ENTRIES).associate { it.key to it.value }
    }

    private fun trimLongCounterMap(map: Map<Long, Int>): Map<Long, Int> {
        if (map.size <= MAX_STORED_ENTRIES) return map
        return map.entries.sortedByDescending { it.value }.take(MAX_STORED_ENTRIES).associate { it.key to it.value }
    }

    private fun encodePrivacy(settings: PersonalizationPrivacySettings): String =
        JSONObject()
            .put("enabled", settings.enabled)
            .put("paused", settings.paused)
            .toString()

    private fun decodePrivacy(raw: String?): PersonalizationPrivacySettings {
        if (raw.isNullOrBlank()) return PersonalizationPrivacySettings()
        return runCatching {
            val obj = JSONObject(raw)
            PersonalizationPrivacySettings(
                enabled = obj.optBoolean("enabled", true),
                paused = obj.optBoolean("paused", false)
            )
        }.getOrDefault(PersonalizationPrivacySettings())
    }

    private fun encodeInteractions(signal: UserMusicInteractionSignal): String {
        val root = JSONObject()
        root.put("dislikedIds", JSONArray(signal.dislikedTrackIds.toList()))
        root.put("dislikedUrls", JSONArray(signal.dislikedTrackUrls.toList()))
        root.put("dislikedArtists", JSONObject(signal.dislikedArtistCounts))
        root.put("skippedTracks", JSONObject(signal.skippedTrackCounts.mapKeys { it.key.toString() }))
        root.put("skippedArtists", JSONObject(signal.skippedArtistCounts))
        root.put("playNextIds", JSONArray(signal.playNextTrackIds.toList()))
        root.put("playNextArtists", JSONObject(signal.playNextArtistCounts))
        root.put("repeatedTracks", JSONObject(signal.repeatedTrackCounts.mapKeys { it.key.toString() }))
        root.put("repeatedArtists", JSONObject(signal.repeatedArtistCounts))
        root.put("recentShown", JSONArray(signal.recentlyShownTrackUrls))
        root.put("updatedAt", signal.lastUpdatedAtMs)
        // Extended fields
        root.put("notInterestedIds", JSONArray(signal.notInterestedTrackIds.toList()))
        root.put("notInterestedUrls", JSONArray(signal.notInterestedTrackUrls.toList()))
        root.put("blockedArtistKeys", JSONArray(signal.blockedArtistKeys.toList()))
        root.put("blockedArtistNames", JSONObject(signal.blockedArtistNames))
        root.put("playlistRemovedUrls", JSONArray(signal.playlistRemovedTrackUrls.toList()))
        root.put("playlistRemovedArtists", JSONObject(signal.playlistRemovedArtistCounts))
        root.put("searchSelectedUrls", JSONArray(signal.searchSelectedTrackUrls.toList()))
        root.put("searchSelectedArtists", JSONObject(signal.searchSelectedArtistCounts))
        root.put("searchKeywords", JSONArray(signal.searchQueryKeywords))
        root.put("lessLikeTraits", JSONObject(signal.lessLikeThisTraitCounts))
        root.put("moreLikeUrls", JSONArray(signal.moreLikeThisTrackUrls.toList()))
        root.put("moreLikeTraits", JSONObject(signal.moreLikeThisTraitCounts))
        root.put("recentClearedAtMs", signal.recentClearedAtMs)
        root.put("longTermResetAtMs", signal.longTermResetAtMs)
        val fbArr = JSONArray()
        signal.feedbackEntries.takeLast(MAX_FEEDBACK_ENTRIES).forEach { entry ->
            fbArr.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("type", entry.type.id)
                    .put("trackId", entry.trackId)
                    .put("contentUrl", entry.contentUrl)
                    .put("title", entry.title)
                    .put("artist", entry.artist)
                    .put("genre", entry.genre)
                    .put("mood", entry.mood)
                    .put("language", entry.language)
                    .put("createdAtMs", entry.createdAtMs)
            )
        }
        root.put("feedbackEntries", fbArr)
        return root.toString()
    }

    private fun decodeInteractions(raw: String?): UserMusicInteractionSignal {
        if (raw.isNullOrBlank()) return UserMusicInteractionSignal()
        return runCatching {
            val root = JSONObject(raw)
            val fbArr = root.optJSONArray("feedbackEntries")
            val entries = buildList {
                if (fbArr != null) {
                    for (i in 0 until fbArr.length()) {
                        val obj = fbArr.optJSONObject(i) ?: continue
                        val type = RecommendationFeedbackType.fromId(obj.optString("type")) ?: continue
                        add(
                            RecommendationFeedbackEntry(
                                id = obj.optString("id", "fb_$i"),
                                type = type,
                                trackId = obj.optLong("trackId", 0L),
                                contentUrl = obj.optString("contentUrl", ""),
                                title = obj.optString("title", ""),
                                artist = obj.optString("artist", ""),
                                genre = obj.optString("genre", ""),
                                mood = obj.optString("mood", ""),
                                language = obj.optString("language", ""),
                                createdAtMs = obj.optLong("createdAtMs", 0L)
                            )
                        )
                    }
                }
            }
            UserMusicInteractionSignal(
                dislikedTrackIds = root.optJSONArray("dislikedIds").toLongSet(),
                dislikedTrackUrls = root.optJSONArray("dislikedUrls").toStringSet(),
                dislikedArtistCounts = root.optJSONObject("dislikedArtists").toStringIntMap(),
                skippedTrackCounts = root.optJSONObject("skippedTracks").toLongIntMap(),
                skippedArtistCounts = root.optJSONObject("skippedArtists").toStringIntMap(),
                playNextTrackIds = root.optJSONArray("playNextIds").toLongSet(),
                playNextArtistCounts = root.optJSONObject("playNextArtists").toStringIntMap(),
                repeatedTrackCounts = root.optJSONObject("repeatedTracks").toLongIntMap(),
                repeatedArtistCounts = root.optJSONObject("repeatedArtists").toStringIntMap(),
                recentlyShownTrackUrls = root.optJSONArray("recentShown").toStringList(),
                lastUpdatedAtMs = root.optLong("updatedAt", 0L),
                notInterestedTrackIds = root.optJSONArray("notInterestedIds").toLongSet(),
                notInterestedTrackUrls = root.optJSONArray("notInterestedUrls").toStringSet(),
                blockedArtistKeys = root.optJSONArray("blockedArtistKeys").toStringSet(),
                blockedArtistNames = root.optJSONObject("blockedArtistNames").toStringMap(),
                playlistRemovedTrackUrls = root.optJSONArray("playlistRemovedUrls").toStringSet(),
                playlistRemovedArtistCounts = root.optJSONObject("playlistRemovedArtists").toStringIntMap(),
                searchSelectedTrackUrls = root.optJSONArray("searchSelectedUrls").toStringSet(),
                searchSelectedArtistCounts = root.optJSONObject("searchSelectedArtists").toStringIntMap(),
                searchQueryKeywords = root.optJSONArray("searchKeywords").toStringList(),
                lessLikeThisTraitCounts = root.optJSONObject("lessLikeTraits").toStringIntMap(),
                moreLikeThisTrackUrls = root.optJSONArray("moreLikeUrls").toStringSet(),
                moreLikeThisTraitCounts = root.optJSONObject("moreLikeTraits").toStringIntMap(),
                feedbackEntries = entries,
                recentClearedAtMs = root.optLong("recentClearedAtMs", 0L),
                longTermResetAtMs = root.optLong("longTermResetAtMs", 0L)
            )
        }.getOrDefault(UserMusicInteractionSignal())
    }

    private fun encodeCachedRecommendations(cache: CachedSonoraRecommendations): String {
        val root = JSONObject()
        root.put("countryCode", cache.countryCode)
        root.put("providerKey", cache.providerKey)
        root.put("discoverLanguageId", cache.discoverLanguageId)
        root.put("profileSummary", cache.profileSummary)
        root.put("isColdStart", cache.isColdStartDiscovery)
        root.put("cachedAtMs", cache.cachedAtMs)
        val arr = JSONArray()
        cache.items.take(36).forEach { item ->
            val t = item.track
            val obj = JSONObject()
            obj.put("stableId", t.stableId)
            obj.put("serviceId", t.serviceId)
            obj.put("providerKey", t.providerKey)
            obj.put("providerName", t.providerName)
            obj.put("contentUrl", t.contentUrl)
            obj.put("title", t.title)
            obj.put("artist", t.artist)
            obj.put("artistUrl", t.artistUrl ?: "")
            obj.put("album", t.album)
            obj.put("durationMs", t.durationMs)
            obj.put("artworkUrl", t.artworkUrl ?: "")
            obj.put("viewCount", t.viewCount)
            obj.put("score", item.score)
            obj.put("reasonLabel", item.reasonLabel)
            obj.put("isFamiliar", item.isFamiliarFavorite)
            obj.put("detectedLanguage", item.detectedLanguage ?: "")
            obj.put("isPlayableOffline", item.isPlayableOffline)
            arr.put(obj)
        }
        root.put("items", arr)
        return root.toString()
    }

    private fun decodeCachedRecommendations(raw: String?): CachedSonoraRecommendations? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("items") ?: return null
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val contentUrl = obj.optString("contentUrl", "").trim()
                    val title = obj.optString("title", "").trim()
                    if (contentUrl.isBlank() || title.isBlank()) continue
                    val track = OnlineTrack(
                        stableId = obj.optLong("stableId", 0L),
                        serviceId = obj.optInt("serviceId", 0),
                        providerKey = obj.optString("providerKey", ""),
                        providerName = obj.optString("providerName", "Online"),
                        contentUrl = contentUrl,
                        title = title,
                        artist = obj.optString("artist", ""),
                        artistUrl = obj.optString("artistUrl", "").takeIf { it.isNotBlank() },
                        album = obj.optString("album", ""),
                        durationMs = obj.optLong("durationMs", 0L),
                        artworkUrl = obj.optString("artworkUrl", "").takeIf { it.isNotBlank() },
                        viewCount = obj.optLong("viewCount", -1L),
                        kind = OnlineItemKind.TRACK
                    )
                    add(
                        RecommendedSongItem(
                            track = track,
                            score = obj.optDouble("score", 0.0),
                            reasonLabel = obj.optString("reasonLabel", "Picked for You"),
                            isFamiliarFavorite = obj.optBoolean("isFamiliar", false),
                            detectedLanguage = obj.optString("detectedLanguage", "").takeIf { it.isNotBlank() },
                            isPlayableOffline = obj.optBoolean("isPlayableOffline", false)
                        )
                    )
                }
            }
            if (items.isEmpty()) return null
            CachedSonoraRecommendations(
                countryCode = root.optString("countryCode", "IN"),
                providerKey = root.optString("providerKey", ""),
                discoverLanguageId = root.optString("discoverLanguageId", "all"),
                profileSummary = root.optString("profileSummary", ""),
                isColdStartDiscovery = root.optBoolean("isColdStart", false),
                cachedAtMs = root.optLong("cachedAtMs", 0L),
                items = items
            )
        }.getOrNull()
    }

    private fun JSONArray?.toLongSet(): Set<Long> {
        if (this == null) return emptySet()
        val out = LinkedHashSet<Long>(length())
        for (i in 0 until length()) out.add(optLong(i))
        return out
    }

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        val out = LinkedHashSet<String>(length())
        for (i in 0 until length()) {
            val v = optString(i, "")
            if (v.isNotBlank()) out.add(v)
        }
        return out
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val out = ArrayList<String>(length())
        for (i in 0 until length()) {
            val v = optString(i, "")
            if (v.isNotBlank()) out.add(v)
        }
        return out
    }

    private fun JSONObject?.toStringIntMap(): Map<String, Int> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        val keys = keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = optInt(k, 0)
        }
        return out
    }

    private fun JSONObject?.toStringMap(): Map<String, String> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = optString(k, "")
            if (v.isNotBlank()) out[k] = v
        }
        return out
    }

    private fun JSONObject?.toLongIntMap(): Map<Long, Int> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<Long, Int>()
        val keys = keys()
        while (keys.hasNext()) {
            val k = keys.next()
            k.toLongOrNull()?.let { id -> out[id] = optInt(k, 0) }
        }
        return out
    }
}
