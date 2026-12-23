package domain.recap

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

const val RECAP_2026_YEAR = 2026
val RECAP_2026_START_DATE: LocalDate = LocalDate.of(2026, 12, 23)
val RECAP_2026_END_DATE: LocalDate = LocalDate.of(2026, 12, 31)

enum class RecapAvailabilityWindow {
    BEFORE_WINDOW,
    ACTIVE_WINDOW,
    AFTER_WINDOW
}

object Recap2026Availability {
    fun localDateFor(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()

    fun windowFor(localDate: LocalDate): RecapAvailabilityWindow = when {
        localDate.isBefore(RECAP_2026_START_DATE) -> RecapAvailabilityWindow.BEFORE_WINDOW
        localDate.isAfter(RECAP_2026_END_DATE) -> RecapAvailabilityWindow.AFTER_WINDOW
        else -> RecapAvailabilityWindow.ACTIVE_WINDOW
    }

    fun windowFor(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): RecapAvailabilityWindow = windowFor(localDateFor(epochMs, zoneId))

    fun isInPopupWindow(localDate: LocalDate): Boolean =
        windowFor(localDate) == RecapAvailabilityWindow.ACTIVE_WINDOW

    fun shouldShowAutoPopup(
        localDate: LocalDate,
        hasEligibleRecap: Boolean,
        isDismissed: Boolean,
        isCompleted: Boolean,
        isIntroActive: Boolean
    ): Boolean = isInPopupWindow(localDate) &&
        hasEligibleRecap &&
        !isDismissed &&
        !isCompleted &&
        !isIntroActive

    /**
     * Permanent entry stays accessible throughout the active window and preserves
     * already-generated recaps after Dec 31, 2026 (until listening history is cleared).
     */
    fun shouldShowLibraryEntry(
        localDate: LocalDate,
        hasGeneratedRecap: Boolean
    ): Boolean = isInPopupWindow(localDate) ||
        (windowFor(localDate) == RecapAvailabilityWindow.AFTER_WINDOW && hasGeneratedRecap)
}

enum class Recap2026Slide(val title: String) {
    OPENING("Your 2026 Sound"),
    LISTENING_TIME("Time Together"),
    TOP_SONGS("Top Songs"),
    TOP_ARTIST("Top Artist"),
    TOP_ALBUM("Top Album"),
    GENRES_AND_MOODS("Genres & Moods"),
    BIGGEST_REPLAY("Biggest Replay"),
    MONTHLY_JOURNEY("Monthly Journey"),
    PERSONALITY("Listening Identity"),
    SUMMARY("Your 2026 Summary")
}

enum class Recap2026CardType(val displayName: String, val fileSlug: String) {
    TOTAL_TIME("Total Time", "total_time"),
    TOP_SONGS("Top 5 Songs", "top_5_songs"),
    TOP_ARTIST("Top Artist", "top_artist"),
    TOP_ALBUM("Top Album", "top_album"),
    PERSONALITY("Personality", "personality"),
    SUMMARY("Full Summary", "summary")
}

enum class RecapListeningPeriod(
    val label: String,
    val subtitle: String,
    val startHour: Int,
    val endHourExclusive: Int
) {
    MORNING("Morning", "5:00 AM – 11:59 AM", 5, 12),
    AFTERNOON("Afternoon", "12:00 PM – 4:59 PM", 12, 17),
    EVENING("Evening", "5:00 PM – 9:59 PM", 17, 22),
    LATE_NIGHT("Late Night", "10:00 PM – 4:59 AM", 22, 5);

    companion object {
        fun fromHourOfDay(hour: Int): RecapListeningPeriod = when (hour) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> LATE_NIGHT
        }
    }
}

enum class RecapPatternStyle {
    ORBITAL_WAVES,
    PRISM_RIBBONS,
    VINYL_RINGS,
    SONIC_GRID,
    AURORA_VEIL,
    STARFIELD_PULSE
}

data class RecapPersonality(
    val id: String,
    val title: String,
    val tagline: String,
    val description: String,
    val badgeLabel: String
)

data class RecapSongStat(
    val key: String,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val artworkUrl: String?,
    val isOnline: Boolean,
    val providerKey: String,
    val playCount: Int,
    val listenedMs: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key)
        put("songId", songId)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("genre", genre)
        put("artworkUrl", artworkUrl ?: "")
        put("isOnline", isOnline)
        put("providerKey", providerKey)
        put("playCount", playCount)
        put("listenedMs", listenedMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): RecapSongStat = RecapSongStat(
            key = obj.optString("key"),
            songId = obj.optLong("songId"),
            title = obj.optString("title"),
            artist = obj.optString("artist"),
            album = obj.optString("album"),
            genre = obj.optString("genre"),
            artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotBlank() },
            isOnline = obj.optBoolean("isOnline"),
            providerKey = obj.optString("providerKey"),
            playCount = obj.optInt("playCount"),
            listenedMs = obj.optLong("listenedMs")
        )
    }
}

data class RecapArtistStat(
    val key: String,
    val name: String,
    val artworkUrl: String?,
    val representativeSongId: Long,
    val isOnline: Boolean,
    val uniqueTrackCount: Int,
    val playCount: Int,
    val listenedMs: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key)
        put("name", name)
        put("artworkUrl", artworkUrl ?: "")
        put("representativeSongId", representativeSongId)
        put("isOnline", isOnline)
        put("uniqueTrackCount", uniqueTrackCount)
        put("playCount", playCount)
        put("listenedMs", listenedMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): RecapArtistStat = RecapArtistStat(
            key = obj.optString("key"),
            name = obj.optString("name"),
            artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotBlank() },
            representativeSongId = obj.optLong("representativeSongId"),
            isOnline = obj.optBoolean("isOnline"),
            uniqueTrackCount = obj.optInt("uniqueTrackCount"),
            playCount = obj.optInt("playCount"),
            listenedMs = obj.optLong("listenedMs")
        )
    }
}

data class RecapAlbumStat(
    val key: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val representativeSongId: Long,
    val isOnline: Boolean,
    val playCount: Int,
    val listenedMs: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key)
        put("title", title)
        put("artist", artist)
        put("artworkUrl", artworkUrl ?: "")
        put("representativeSongId", representativeSongId)
        put("isOnline", isOnline)
        put("playCount", playCount)
        put("listenedMs", listenedMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): RecapAlbumStat = RecapAlbumStat(
            key = obj.optString("key"),
            title = obj.optString("title"),
            artist = obj.optString("artist"),
            artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotBlank() },
            representativeSongId = obj.optLong("representativeSongId"),
            isOnline = obj.optBoolean("isOnline"),
            playCount = obj.optInt("playCount"),
            listenedMs = obj.optLong("listenedMs")
        )
    }
}

data class RecapCategoryStat(
    val label: String,
    val playCount: Int,
    val listenedMs: Long,
    val shareFraction: Float
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("label", label)
        put("playCount", playCount)
        put("listenedMs", listenedMs)
        put("shareFraction", shareFraction.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): RecapCategoryStat = RecapCategoryStat(
            label = obj.optString("label"),
            playCount = obj.optInt("playCount"),
            listenedMs = obj.optLong("listenedMs"),
            shareFraction = obj.optDouble("shareFraction", 0.0).toFloat()
        )
    }
}

data class RecapMonthStat(
    val monthNumber: Int, // 1..12
    val shortLabel: String,
    val listenedMs: Long,
    val playCount: Int,
    val topSongTitle: String? = null,
    val topArtistName: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("monthNumber", monthNumber)
        put("shortLabel", shortLabel)
        put("listenedMs", listenedMs)
        put("playCount", playCount)
        put("topSongTitle", topSongTitle ?: "")
        put("topArtistName", topArtistName ?: "")
    }

    companion object {
        fun fromJson(obj: JSONObject): RecapMonthStat = RecapMonthStat(
            monthNumber = obj.optInt("monthNumber", 1),
            shortLabel = obj.optString("shortLabel"),
            listenedMs = obj.optLong("listenedMs"),
            playCount = obj.optInt("playCount"),
            topSongTitle = obj.optString("topSongTitle").takeIf { it.isNotBlank() },
            topArtistName = obj.optString("topArtistName").takeIf { it.isNotBlank() }
        )
    }
}

data class RecapActiveDayStat(
    val isoDate: String,
    val displayLabel: String,
    val listenedMs: Long,
    val playCount: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("isoDate", isoDate)
        put("displayLabel", displayLabel)
        put("listenedMs", listenedMs)
        put("playCount", playCount)
    }

    companion object {
        fun fromJson(obj: JSONObject): RecapActiveDayStat = RecapActiveDayStat(
            isoDate = obj.optString("isoDate"),
            displayLabel = obj.optString("displayLabel"),
            listenedMs = obj.optLong("listenedMs"),
            playCount = obj.optInt("playCount")
        )
    }
}

data class RecapVisualIdentity(
    val seedHex: String,
    val primaryColorArgb: Long,
    val secondaryColorArgb: Long,
    val accentColorArgb: Long,
    val surfaceDeepArgb: Long,
    val textPrimaryArgb: Long,
    val textSecondaryArgb: Long,
    val patternStyle: RecapPatternStyle,
    val particleCount: Int,
    val artworkDriven: Boolean
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("seedHex", seedHex)
        put("primaryColorArgb", primaryColorArgb)
        put("secondaryColorArgb", secondaryColorArgb)
        put("accentColorArgb", accentColorArgb)
        put("surfaceDeepArgb", surfaceDeepArgb)
        put("textPrimaryArgb", textPrimaryArgb)
        put("textSecondaryArgb", textSecondaryArgb)
        put("patternStyle", patternStyle.name)
        put("particleCount", particleCount)
        put("artworkDriven", artworkDriven)
    }

    companion object {
        fun fromJson(obj: JSONObject): RecapVisualIdentity = RecapVisualIdentity(
            seedHex = obj.optString("seedHex", "00000000"),
            primaryColorArgb = obj.optLong("primaryColorArgb", 0xFF0E1B36L),
            secondaryColorArgb = obj.optLong("secondaryColorArgb", 0xFF1F3B6FL),
            accentColorArgb = obj.optLong("accentColorArgb", 0xFFFFC857L),
            surfaceDeepArgb = obj.optLong("surfaceDeepArgb", 0xFF070A12L),
            textPrimaryArgb = obj.optLong("textPrimaryArgb", 0xFFF8FAFFL),
            textSecondaryArgb = obj.optLong("textSecondaryArgb", 0xFFC5CEE0L),
            patternStyle = runCatching {
                RecapPatternStyle.valueOf(obj.optString("patternStyle"))
            }.getOrDefault(RecapPatternStyle.ORBITAL_WAVES),
            particleCount = obj.optInt("particleCount", 18).coerceIn(8, 36),
            artworkDriven = obj.optBoolean("artworkDriven", false)
        )
    }
}

data class Recap2026Snapshot(
    val year: Int = RECAP_2026_YEAR,
    val signature: String,
    val generatedAtMs: Long,
    val isEligible: Boolean,
    val isHistoryIncomplete: Boolean,
    val historyCoverageNote: String,
    val totalListeningMs: Long,
    val totalTracksPlayed: Int,
    val uniqueTracksPlayed: Int,
    val uniqueArtistsCount: Int,
    val newArtistsDiscoveredCount: Int,
    val hasPre2026Baseline: Boolean,
    val offlineListeningMs: Long,
    val onlineListeningMs: Long,
    val topSongs: List<RecapSongStat>,
    val topArtists: List<RecapArtistStat>,
    val topAlbums: List<RecapAlbumStat>,
    val topGenres: List<RecapCategoryStat>,
    val favouriteMood: RecapCategoryStat?,
    val mostActiveDay: RecapActiveDayStat?,
    val favouritePeriod: RecapListeningPeriod?,
    val longestSessionMs: Long,
    val mostReplayedSong: RecapSongStat?,
    val monthlyStats: List<RecapMonthStat>,
    val trendHeadline: String,
    val personality: RecapPersonality,
    val visualIdentity: RecapVisualIdentity
) {
    val totalMinutes: Long get() = totalListeningMs / 60_000L
    val totalHours: Double get() = totalListeningMs / 3_600_000.0
    val mostPlayedSong: RecapSongStat? get() = topSongs.firstOrNull()
    val mostListenedArtist: RecapArtistStat? get() = topArtists.firstOrNull()
    val favouriteAlbum: RecapAlbumStat? get() = topAlbums.firstOrNull()
    val peakMonth: RecapMonthStat? get() = monthlyStats.filter { it.listenedMs > 0L }.maxByOrNull { it.listenedMs }

    val availableSlides: List<Recap2026Slide>
        get() = buildList {
            add(Recap2026Slide.OPENING)
            add(Recap2026Slide.LISTENING_TIME)
            if (topSongs.isNotEmpty()) add(Recap2026Slide.TOP_SONGS)
            if (topArtists.isNotEmpty()) add(Recap2026Slide.TOP_ARTIST)
            if (topAlbums.isNotEmpty()) add(Recap2026Slide.TOP_ALBUM)
            if (topGenres.isNotEmpty() || favouriteMood != null) add(Recap2026Slide.GENRES_AND_MOODS)
            if (mostReplayedSong != null || longestSessionMs > 0L) add(Recap2026Slide.BIGGEST_REPLAY)
            if (monthlyStats.any { it.listenedMs > 0L }) add(Recap2026Slide.MONTHLY_JOURNEY)
            add(Recap2026Slide.PERSONALITY)
            add(Recap2026Slide.SUMMARY)
        }

    fun formattedTotalDuration(): String = formatRecapDuration(totalListeningMs)

    fun toJsonString(): String = JSONObject().apply {
        put("year", year)
        put("signature", signature)
        put("generatedAtMs", generatedAtMs)
        put("isEligible", isEligible)
        put("isHistoryIncomplete", isHistoryIncomplete)
        put("historyCoverageNote", historyCoverageNote)
        put("totalListeningMs", totalListeningMs)
        put("totalTracksPlayed", totalTracksPlayed)
        put("uniqueTracksPlayed", uniqueTracksPlayed)
        put("uniqueArtistsCount", uniqueArtistsCount)
        put("newArtistsDiscoveredCount", newArtistsDiscoveredCount)
        put("hasPre2026Baseline", hasPre2026Baseline)
        put("offlineListeningMs", offlineListeningMs)
        put("onlineListeningMs", onlineListeningMs)
        put("topSongs", JSONArray().apply { topSongs.forEach { put(it.toJson()) } })
        put("topArtists", JSONArray().apply { topArtists.forEach { put(it.toJson()) } })
        put("topAlbums", JSONArray().apply { topAlbums.forEach { put(it.toJson()) } })
        put("topGenres", JSONArray().apply { topGenres.forEach { put(it.toJson()) } })
        favouriteMood?.let { put("favouriteMood", it.toJson()) }
        mostActiveDay?.let { put("mostActiveDay", it.toJson()) }
        favouritePeriod?.let { put("favouritePeriod", it.name) }
        put("longestSessionMs", longestSessionMs)
        mostReplayedSong?.let { put("mostReplayedSong", it.toJson()) }
        put("monthlyStats", JSONArray().apply { monthlyStats.forEach { put(it.toJson()) } })
        put("trendHeadline", trendHeadline)
        put("personality", JSONObject().apply {
            put("id", personality.id)
            put("title", personality.title)
            put("tagline", personality.tagline)
            put("description", personality.description)
            put("badgeLabel", personality.badgeLabel)
        })
        put("visualIdentity", visualIdentity.toJson())
    }.toString()

    companion object {
        fun fromJsonString(raw: String): Recap2026Snapshot? = runCatching {
            val obj = JSONObject(raw)
            val songs = obj.optJSONArray("topSongs").toObjectList { RecapSongStat.fromJson(it) }
            val artists = obj.optJSONArray("topArtists").toObjectList { RecapArtistStat.fromJson(it) }
            val albums = obj.optJSONArray("topAlbums").toObjectList { RecapAlbumStat.fromJson(it) }
            val genres = obj.optJSONArray("topGenres").toObjectList { RecapCategoryStat.fromJson(it) }
            val months = obj.optJSONArray("monthlyStats").toObjectList { RecapMonthStat.fromJson(it) }
            val pObj = obj.optJSONObject("personality") ?: return null
            val vObj = obj.optJSONObject("visualIdentity") ?: return null
            Recap2026Snapshot(
                year = obj.optInt("year", RECAP_2026_YEAR),
                signature = obj.optString("signature"),
                generatedAtMs = obj.optLong("generatedAtMs"),
                isEligible = obj.optBoolean("isEligible", false),
                isHistoryIncomplete = obj.optBoolean("isHistoryIncomplete", true),
                historyCoverageNote = obj.optString("historyCoverageNote"),
                totalListeningMs = obj.optLong("totalListeningMs"),
                totalTracksPlayed = obj.optInt("totalTracksPlayed"),
                uniqueTracksPlayed = obj.optInt("uniqueTracksPlayed"),
                uniqueArtistsCount = obj.optInt("uniqueArtistsCount"),
                newArtistsDiscoveredCount = obj.optInt("newArtistsDiscoveredCount"),
                hasPre2026Baseline = obj.optBoolean("hasPre2026Baseline"),
                offlineListeningMs = obj.optLong("offlineListeningMs"),
                onlineListeningMs = obj.optLong("onlineListeningMs"),
                topSongs = songs,
                topArtists = artists,
                topAlbums = albums,
                topGenres = genres,
                favouriteMood = obj.optJSONObject("favouriteMood")?.let { RecapCategoryStat.fromJson(it) },
                mostActiveDay = obj.optJSONObject("mostActiveDay")?.let { RecapActiveDayStat.fromJson(it) },
                favouritePeriod = obj.optString("favouritePeriod").takeIf { it.isNotBlank() }?.let {
                    runCatching { RecapListeningPeriod.valueOf(it) }.getOrNull()
                },
                longestSessionMs = obj.optLong("longestSessionMs"),
                mostReplayedSong = obj.optJSONObject("mostReplayedSong")?.let { RecapSongStat.fromJson(it) },
                monthlyStats = months,
                trendHeadline = obj.optString("trendHeadline"),
                personality = RecapPersonality(
                    id = pObj.optString("id"),
                    title = pObj.optString("title"),
                    tagline = pObj.optString("tagline"),
                    description = pObj.optString("description"),
                    badgeLabel = pObj.optString("badgeLabel")
                ),
                visualIdentity = RecapVisualIdentity.fromJson(vObj)
            )
        }.getOrNull()

        private inline fun <T> JSONArray?.toObjectList(mapper: (JSONObject) -> T): List<T> {
            if (this == null) return emptyList()
            return buildList(length()) {
                for (i in 0 until length()) {
                    optJSONObject(i)?.let { add(mapper(it)) }
                }
            }
        }
    }
}

sealed interface Recap2026UiState {
    data object Loading : Recap2026UiState
    data class Ready(
        val snapshot: Recap2026Snapshot,
        val window: RecapAvailabilityWindow,
        val showPopup: Boolean,
        val showLibraryEntry: Boolean
    ) : Recap2026UiState
    data class NotEligible(
        val reason: String,
        val window: RecapAvailabilityWindow,
        val recordedDurationMs: Long,
        val showLibraryEntry: Boolean
    ) : Recap2026UiState
    data class Error(val message: String) : Recap2026UiState
}

sealed interface Recap2026ExportState {
    data object Idle : Recap2026ExportState
    data class Exporting(
        val progress: Float,
        val statusLabel: String,
        val isVideo: Boolean
    ) : Recap2026ExportState
    data class Success(
        val contentUriString: String,
        val displayName: String,
        val mimeType: String,
        val isVideo: Boolean,
        val fileSizeBytes: Long
    ) : Recap2026ExportState
    data object Cancelled : Recap2026ExportState
    data class Error(val message: String) : Recap2026ExportState
}

fun formatRecapDuration(durationMs: Long): String {
    val safeMs = durationMs.coerceAtLeast(0L)
    val totalMinutes = safeMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L && minutes > 0L -> "${hours}h ${minutes}m"
        hours > 0L -> "${hours}h"
        totalMinutes > 0L -> "${totalMinutes} min"
        else -> "${(safeMs / 1000L)} sec"
    }
}

fun formatRecapHoursCompact(durationMs: Long): String {
    val hours = durationMs.coerceAtLeast(0L) / 3_600_000.0
    return if (hours >= 10.0) {
        String.format(Locale.US, "%.0f", hours)
    } else {
        String.format(Locale.US, "%.1f", hours)
    }
}
