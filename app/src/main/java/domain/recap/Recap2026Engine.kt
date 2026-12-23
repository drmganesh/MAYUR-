package domain.recap

import data.analytics.ListeningEventEntity
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Pure, deterministic analytics engine for MAYUR 2026 Music Recap.
 *
 * Strict guarantees:
 * - Uses ONLY genuine [ListeningEventEntity] playback intervals.
 * - Never fabricates missing plays, duration, genres, moods, or rankings.
 * - Deduplicates repeated rows/restarts and excludes accidental starts / short previews (< 10s total session).
 * - Merges equivalent song and artist records across local & online metadata formats consistently.
 * - Respects the device's local timezone for all 2026 date boundaries, monthly buckets, and listening periods.
 */
object Recap2026Engine {

    const val MIN_VALID_SESSION_MS = 10_000L
    const val MIN_ELIGIBLE_TOTAL_MS = 30_000L
    private const val SESSION_MERGE_GAP_MS = 15 * 60_000L // 15 min continuous listening window

    private val UNKNOWN_ARTISTS = setOf("unknown", "unknown artist", "<unknown>", "n/a", "none")
    private val UNKNOWN_ALBUMS = setOf("unknown", "unknown album", "<unknown>", "n/a", "none")
    private val UNKNOWN_GENRES = setOf("unknown", "unknown genre", "<unknown>", "n/a", "none", "other")

    private val FEAT_REGEX = Regex("\\s*(?:\\(|\\[)?\\s*(?:feat\\.?|ft\\.?|featuring)\\s+[^)\\]]*(?:\\)|\\])?", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\p{L}]+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    private data class AggregatedSession(
        val sessionToken: String,
        val songKey: String,
        val songId: Long,
        val title: String,
        val artist: String,
        val artistKey: String,
        val album: String,
        val albumKey: String?,
        val genre: String,
        val artworkUrl: String?,
        val isOnline: Boolean,
        val providerKey: String,
        val totalListenedMs: Long,
        val startedAtMs: Long,
        val endedAtMs: Long
    )

    fun computeHistorySignature(
        events: List<ListeningEventEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val relevant = dedupeAndFilter2026Rows(events, zoneId)
            .sortedWith(compareBy<ListeningEventEntity> { it.endedAtMs }.thenBy { it.sessionToken }.thenBy { it.songId })
        var hash = -0x340d631b7bdddcdbL // FNV-1a 64-bit offset basis
        fun mix(value: String) {
            for (ch in value) {
                hash = hash xor ch.code.toLong()
                hash *= 0x100000001b3L
            }
        }
        mix("MAYUR2026|${zoneId.id}|${relevant.size}")
        relevant.forEach { e ->
            mix("|${e.sessionToken}|${e.songId}|${e.listenedMs}|${e.startedAtMs}|${e.endedAtMs}|${e.artist.lowercase(Locale.ROOT)}|${e.genre.lowercase(Locale.ROOT)}")
        }
        // Include count of pre-2026 artists so "new artists discovered" signature shifts if baseline changes
        val pre2026Artists = events
            .filter { it.listenedMs >= 1_000L && yearOf(it.endedAtMs, zoneId) < RECAP_2026_YEAR }
            .mapNotNull { normalizeArtistKey(it.artist) }
            .toSet()
        mix("|PRE:${pre2026Artists.size}")
        return java.lang.Long.toUnsignedString(hash, 16).padStart(16, '0')
    }

    fun generate(
        allEvents: List<ListeningEventEntity>,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        artworkDominantArgb: Long? = null,
        artworkVibrantArgb: Long? = null
    ): Recap2026Snapshot {
        val signature = computeHistorySignature(allEvents, zoneId)
        val rows2026 = dedupeAndFilter2026Rows(allEvents, zoneId)

        // Merge checkpoints belonging to the same play sessionToken so restarts/checkpoints never double-count
        val validSessions = rows2026
            .groupBy { it.sessionToken.trim().ifBlank { "fallback_${it.songId}_${it.startedAtMs}" } }
            .values
            .mapNotNull { group -> buildValidSession(group) }
            .sortedBy { it.startedAtMs }

        val totalListeningMs = validSessions.sumOf { it.totalListenedMs }
        val isEligible = validSessions.isNotEmpty() && totalListeningMs >= MIN_ELIGIBLE_TOTAL_MS

        if (!isEligible) {
            val emptyPersonality = RecapPersonality(
                id = "getting_started",
                title = "Listener in the Making",
                tagline = "Keep listening to unlock your 2026 story",
                description = "Your recap needs a bit more real listening activity from 2026 before we can highlight your personal sound.",
                badgeLabel = "Need more data"
            )
            val emptyMonths = (1..12).map { m ->
                RecapMonthStat(
                    monthNumber = m,
                    shortLabel = Month.of(m).getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    listenedMs = 0L,
                    playCount = 0
                )
            }
            return Recap2026Snapshot(
                year = RECAP_2026_YEAR,
                signature = signature,
                generatedAtMs = nowMs,
                isEligible = false,
                isHistoryIncomplete = true,
                historyCoverageNote = "Not enough eligible 2026 listening history recorded on this device yet.",
                totalListeningMs = totalListeningMs,
                totalTracksPlayed = validSessions.size,
                uniqueTracksPlayed = validSessions.map { it.songKey }.toSet().size,
                uniqueArtistsCount = validSessions.mapNotNull { it.artistKey.takeIf(String::isNotBlank) }.toSet().size,
                newArtistsDiscoveredCount = 0,
                hasPre2026Baseline = false,
                offlineListeningMs = validSessions.filter { !it.isOnline }.sumOf { it.totalListenedMs },
                onlineListeningMs = validSessions.filter { it.isOnline }.sumOf { it.totalListenedMs },
                topSongs = emptyList(),
                topArtists = emptyList(),
                topAlbums = emptyList(),
                topGenres = emptyList(),
                favouriteMood = null,
                mostActiveDay = null,
                favouritePeriod = null,
                longestSessionMs = 0L,
                mostReplayedSong = null,
                monthlyStats = emptyMonths,
                trendHeadline = "Your listening journey is just starting.",
                personality = emptyPersonality,
                visualIdentity = Recap2026DesignGenerator.generate(
                    signatureHex = signature,
                    personalityId = emptyPersonality.id,
                    topGenreLabel = null
                )
            )
        }

        val offlineListeningMs = validSessions.filter { !it.isOnline }.sumOf { it.totalListenedMs }
        val onlineListeningMs = validSessions.filter { it.isOnline }.sumOf { it.totalListenedMs }

        // Song rankings (merged across local/online metadata variants)
        val songStats = validSessions
            .groupBy { it.songKey }
            .map { (key, sessions) ->
                val latest = sessions.maxBy { it.endedAtMs }
                val bestArt = sessions.sortedByDescending { it.endedAtMs }.firstNotNullOfOrNull { it.artworkUrl }
                val bestGenre = sessions.firstOrNull { normalizeGenre(it.genre) != null }?.let { normalizeGenre(it.genre) }.orEmpty()
                val bestAlbum = sessions.firstOrNull { normalizeAlbumKey(it.album) != null }?.album.orEmpty()
                RecapSongStat(
                    key = key,
                    songId = latest.songId,
                    title = latest.title.ifBlank { "Untitled Track" },
                    artist = latest.artist.ifBlank { "Unknown Artist" },
                    album = bestAlbum,
                    genre = bestGenre,
                    artworkUrl = bestArt,
                    isOnline = latest.isOnline,
                    providerKey = latest.providerKey,
                    playCount = sessions.size,
                    listenedMs = sessions.sumOf { it.totalListenedMs }
                )
            }
            .sortedWith(compareByDescending<RecapSongStat> { it.listenedMs }.thenByDescending { it.playCount }.thenBy { it.title.lowercase(Locale.ROOT) })

        val topSongs = songStats.take(5)
        val mostReplayedSong = songStats
            .filter { it.playCount >= 2 }
            .sortedWith(compareByDescending<RecapSongStat> { it.playCount }.thenByDescending { it.listenedMs }.thenBy { it.title.lowercase(Locale.ROOT) })
            .firstOrNull()

        // Artist rankings
        val topArtists = validSessions
            .filter { it.artistKey.isNotBlank() }
            .groupBy { it.artistKey }
            .map { (key, sessions) ->
                val latest = sessions.maxBy { it.endedAtMs }
                val bestArt = sessions.sortedByDescending { it.endedAtMs }.firstNotNullOfOrNull { it.artworkUrl }
                val canonicalName = sessions
                    .groupBy { it.artist.trim() }
                    .maxByOrNull { it.value.size }?.key ?: latest.artist.trim()
                RecapArtistStat(
                    key = key,
                    name = canonicalName,
                    artworkUrl = bestArt,
                    representativeSongId = latest.songId,
                    isOnline = latest.isOnline,
                    uniqueTrackCount = sessions.map { it.songKey }.toSet().size,
                    playCount = sessions.size,
                    listenedMs = sessions.sumOf { it.totalListenedMs }
                )
            }
            .sortedWith(compareByDescending<RecapArtistStat> { it.listenedMs }.thenByDescending { it.playCount }.thenBy { it.name.lowercase(Locale.ROOT) })
            .take(5)

        val uniqueArtistsCount = validSessions.mapNotNull { it.artistKey.takeIf(String::isNotBlank) }.toSet().size

        // New artists discovered during 2026
        val pre2026ArtistKeys = allEvents
            .filter { it.listenedMs >= MIN_VALID_SESSION_MS && yearOf(it.endedAtMs, zoneId) < RECAP_2026_YEAR }
            .mapNotNull { normalizeArtistKey(it.artist) }
            .toSet()
        val hasPre2026Baseline = pre2026ArtistKeys.isNotEmpty()
        val newArtistsCount = validSessions
            .mapNotNull { it.artistKey.takeIf(String::isNotBlank) }
            .toSet()
            .count { it !in pre2026ArtistKeys }

        // Album rankings
        val topAlbums = validSessions
            .filter { it.albumKey != null }
            .groupBy { it.albumKey!! }
            .map { (key, sessions) ->
                val latest = sessions.maxBy { it.endedAtMs }
                val bestArt = sessions.sortedByDescending { it.endedAtMs }.firstNotNullOfOrNull { it.artworkUrl }
                RecapAlbumStat(
                    key = key,
                    title = latest.album.trim(),
                    artist = latest.artist.ifBlank { "Unknown Artist" },
                    artworkUrl = bestArt,
                    representativeSongId = latest.songId,
                    isOnline = latest.isOnline,
                    playCount = sessions.size,
                    listenedMs = sessions.sumOf { it.totalListenedMs }
                )
            }
            .sortedWith(compareByDescending<RecapAlbumStat> { it.listenedMs }.thenByDescending { it.playCount }.thenBy { it.title.lowercase(Locale.ROOT) })
            .take(5)

        // Genre rankings (only genuine non-unknown genre tags)
        val genreSessions = validSessions.mapNotNull { s ->
            normalizeGenre(s.genre)?.let { g -> g to s }
        }
        val genreTotalMs = genreSessions.sumOf { it.second.totalListenedMs }.coerceAtLeast(1L)
        val topGenres = genreSessions
            .groupBy { it.first.lowercase(Locale.ROOT) }
            .map { (_, pairs) ->
                val label = pairs.first().first
                val ms = pairs.sumOf { it.second.totalListenedMs }
                RecapCategoryStat(
                    label = label,
                    playCount = pairs.size,
                    listenedMs = ms,
                    shareFraction = (ms.toFloat() / genreTotalMs.toFloat()).coerceIn(0f, 1f)
                )
            }
            .sortedWith(compareByDescending<RecapCategoryStat> { it.listenedMs }.thenByDescending { it.playCount })
            .take(5)

        // Favourite mood (only computed when reliable genre metadata maps to a clear mood!)
        val favouriteMood = deriveReliableMood(genreSessions)

        // Most active listening day
        val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault())
        val mostActiveDay = validSessions
            .groupBy { Instant.ofEpochMilli(it.endedAtMs).atZone(zoneId).toLocalDate() }
            .map { (date, sessions) ->
                RecapActiveDayStat(
                    isoDate = date.toString(),
                    displayLabel = date.format(dayFmt),
                    listenedMs = sessions.sumOf { it.totalListenedMs },
                    playCount = sessions.size
                )
            }
            .sortedWith(compareByDescending<RecapActiveDayStat> { it.listenedMs }.thenByDescending { it.playCount }.thenBy { it.isoDate })
            .firstOrNull()

        // Favourite listening period (by active local start hour)
        val periodDurations = validSessions
            .groupBy {
                val hour = Instant.ofEpochMilli(it.startedAtMs).atZone(zoneId).hour
                RecapListeningPeriod.fromHourOfDay(hour)
            }
            .mapValues { (_, list) -> list.sumOf { it.totalListenedMs } }
        val favouritePeriod = periodDurations.maxByOrNull { it.value }?.key

        // Longest continuous listening session (gap <= 15 minutes)
        val longestSessionMs = computeLongestContinuousSessionMs(validSessions)

        // Monthly listening journey (Jan–Dec 2026)
        val byMonth = validSessions.groupBy {
            Instant.ofEpochMilli(it.endedAtMs).atZone(zoneId).monthValue
        }
        val monthlyStats = (1..12).map { monthNum ->
            val monthSessions = byMonth[monthNum].orEmpty()
            val monthTopSong = monthSessions
                .groupBy { it.songKey }
                .maxByOrNull { (_, s) -> s.sumOf { it.totalListenedMs } }
                ?.value?.firstOrNull()?.title
            val monthTopArtist = monthSessions
                .filter { it.artistKey.isNotBlank() }
                .groupBy { it.artistKey }
                .maxByOrNull { (_, s) -> s.sumOf { it.totalListenedMs } }
                ?.value?.firstOrNull()?.artist
            RecapMonthStat(
                monthNumber = monthNum,
                shortLabel = Month.of(monthNum).getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                listenedMs = monthSessions.sumOf { it.totalListenedMs },
                playCount = monthSessions.size,
                topSongTitle = monthTopSong,
                topArtistName = monthTopArtist
            )
        }

        val activeMonthsCount = monthlyStats.count { it.listenedMs > 0L }
        val trendHeadline = buildTrendHeadline(monthlyStats)

        val isHistoryIncomplete = activeMonthsCount < 3 || topGenres.isEmpty() || !hasPre2026Baseline
        val historyCoverageNote = when {
            activeMonthsCount < 3 && topGenres.isEmpty() ->
                "Based on available 2026 listening history ($activeMonthsCount active ${if (activeMonthsCount == 1) "month" else "months"}). Some tracks lack genre tags."
            activeMonthsCount < 3 ->
                "Based on available 2026 listening history ($activeMonthsCount active ${if (activeMonthsCount == 1) "month" else "months"} recorded on this device)."
            topGenres.isEmpty() ->
                "Calculated from your full recorded 2026 plays. Genre insights are hidden because your tracks lack genre metadata."
            else ->
                "Calculated privately from your 2026 listening history stored on this device."
        }

        val personality = derivePersonality(
            totalListeningMs = totalListeningMs,
            totalPlays = validSessions.size,
            uniqueSongs = songStats.size,
            uniqueArtists = uniqueArtistsCount,
            topArtistShare = topArtists.firstOrNull()?.let { it.listenedMs.toFloat() / totalListeningMs.coerceAtLeast(1L) } ?: 0f,
            topReplayCount = mostReplayedSong?.playCount ?: 0,
            genreCount = topGenres.size,
            favouritePeriod = favouritePeriod,
            periodDurations = periodDurations,
            longestSessionMs = longestSessionMs
        )

        val visualIdentity = Recap2026DesignGenerator.generate(
            signatureHex = signature,
            personalityId = personality.id,
            topGenreLabel = topGenres.firstOrNull()?.label,
            artworkDominantArgb = artworkDominantArgb,
            artworkVibrantArgb = artworkVibrantArgb
        )

        return Recap2026Snapshot(
            year = RECAP_2026_YEAR,
            signature = signature,
            generatedAtMs = nowMs,
            isEligible = true,
            isHistoryIncomplete = isHistoryIncomplete,
            historyCoverageNote = historyCoverageNote,
            totalListeningMs = totalListeningMs,
            totalTracksPlayed = validSessions.size,
            uniqueTracksPlayed = songStats.size,
            uniqueArtistsCount = uniqueArtistsCount,
            newArtistsDiscoveredCount = newArtistsCount,
            hasPre2026Baseline = hasPre2026Baseline,
            offlineListeningMs = offlineListeningMs,
            onlineListeningMs = onlineListeningMs,
            topSongs = topSongs,
            topArtists = topArtists,
            topAlbums = topAlbums,
            topGenres = topGenres,
            favouriteMood = favouriteMood,
            mostActiveDay = mostActiveDay,
            favouritePeriod = favouritePeriod,
            longestSessionMs = longestSessionMs,
            mostReplayedSong = mostReplayedSong,
            monthlyStats = monthlyStats,
            trendHeadline = trendHeadline,
            personality = personality,
            visualIdentity = visualIdentity
        )
    }

    private fun dedupeAndFilter2026Rows(
        events: List<ListeningEventEntity>,
        zoneId: ZoneId
    ): List<ListeningEventEntity> {
        val seenKeys = HashSet<String>(events.size)
        return events.filter { event ->
            if (event.listenedMs <= 0L || event.endedAtMs <= 0L) return@filter false
            if (yearOf(event.endedAtMs, zoneId) != RECAP_2026_YEAR) return@filter false
            // Deduplicate identical rows persisted across restarts/checkpoints
            val dedupeKey = "${event.sessionToken}|${event.songId}|${event.startedAtMs}|${event.endedAtMs}|${event.listenedMs}"
            seenKeys.add(dedupeKey)
        }
    }

    private fun buildValidSession(group: List<ListeningEventEntity>): AggregatedSession? {
        val totalMs = group.sumOf { it.listenedMs }
        if (totalMs < MIN_VALID_SESSION_MS) return null
        val latest = group.maxBy { it.endedAtMs }
        val earliestStart = group.minOf { it.startedAtMs.takeIf { s -> s > 0L } ?: it.endedAtMs }
        val bestTitle = latest.title.trim().ifBlank { group.firstNotNullOfOrNull { it.title.trim().takeIf(String::isNotBlank) }.orEmpty() }
        val bestArtist = latest.artist.trim().ifBlank { group.firstNotNullOfOrNull { it.artist.trim().takeIf(String::isNotBlank) }.orEmpty() }
        val artistKey = normalizeArtistKey(bestArtist).orEmpty()
        val albumKey = normalizeAlbumKey(latest.album)?.let { "${it}|$artistKey" }
        val songKey = normalizeSongKey(bestTitle, artistKey, latest.songId)
        val bestArt = group.sortedByDescending { it.endedAtMs }.firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) }
        val bestGenre = group.firstNotNullOfOrNull { normalizeGenre(it.genre) }.orEmpty()

        return AggregatedSession(
            sessionToken = latest.sessionToken.trim(),
            songKey = songKey,
            songId = latest.songId,
            title = bestTitle,
            artist = bestArtist,
            artistKey = artistKey,
            album = latest.album.trim(),
            albumKey = albumKey,
            genre = bestGenre,
            artworkUrl = bestArt,
            isOnline = latest.isOnline,
            providerKey = latest.providerKey,
            totalListenedMs = totalMs,
            startedAtMs = earliestStart,
            endedAtMs = latest.endedAtMs
        )
    }

    private fun computeLongestContinuousSessionMs(sessions: List<AggregatedSession>): Long {
        if (sessions.isEmpty()) return 0L
        var longest = 0L
        var currentRunMs = sessions.first().totalListenedMs
        var currentRunEndMs = sessions.first().endedAtMs
        for (i in 1 until sessions.size) {
            val s = sessions[i]
            val gap = s.startedAtMs - currentRunEndMs
            if (gap <= SESSION_MERGE_GAP_MS) {
                currentRunMs += s.totalListenedMs
                if (s.endedAtMs > currentRunEndMs) currentRunEndMs = s.endedAtMs
            } else {
                if (currentRunMs > longest) longest = currentRunMs
                currentRunMs = s.totalListenedMs
                currentRunEndMs = s.endedAtMs
            }
        }
        return maxOf(longest, currentRunMs)
    }

    private fun buildTrendHeadline(months: List<RecapMonthStat>): String {
        val active = months.filter { it.listenedMs > 0L }
        if (active.isEmpty()) return "Every song starts a new chapter."
        val peak = active.maxByOrNull { it.listenedMs }!!
        if (active.size == 1) {
            return "${peak.shortLabel} holds your recorded 2026 soundtrack."
        }
        val h1 = months.take(6).sumOf { it.listenedMs }
        val h2 = months.drop(6).sumOf { it.listenedMs }
        return when {
            h1 == 0L -> "Your listening peaked in ${peak.shortLabel} during the second half of 2026."
            h2 > h1 * 1.25 -> "Your soundtrack surged in the second half of 2026, peaking in ${peak.shortLabel}."
            h1 > h2 * 1.25 -> "The first half of 2026 led your year, peaking in ${peak.shortLabel}."
            else -> "${peak.shortLabel} was your biggest month in a balanced year of music."
        }
    }

    private fun deriveReliableMood(genreSessions: List<Pair<String, AggregatedSession>>): RecapCategoryStat? {
        if (genreSessions.size < 2) return null
        val mapped = genreSessions.mapNotNull { (genre, session) ->
            mapGenreToMood(genre)?.let { mood -> mood to session }
        }
        if (mapped.isEmpty()) return null
        val totalMs = mapped.sumOf { it.second.totalListenedMs }.coerceAtLeast(1L)
        return mapped
            .groupBy { it.first }
            .map { (mood, pairs) ->
                val ms = pairs.sumOf { it.second.totalListenedMs }
                RecapCategoryStat(
                    label = mood,
                    playCount = pairs.size,
                    listenedMs = ms,
                    shareFraction = (ms.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                )
            }
            .maxByOrNull { it.listenedMs }
    }

    private fun mapGenreToMood(genre: String): String? {
        val g = genre.lowercase(Locale.ROOT)
        return when {
            "ambient" in g || "chill" in g || "lofi" in g || "lo-fi" in g || "acoustic" in g || "sleep" in g -> "Calm & Reflective"
            "dance" in g || "edm" in g || "electronic" in g || "house" in g || "techno" in g || "party" in g -> "High Energy"
            "rock" in g || "metal" in g || "punk" in g || "grunge" in g || "alt" in g -> "Bold & Intense"
            "soul" in g || "r&b" in g || "rnb" in g || "romantic" in g || "ballad" in g -> "Warm & Soulful"
            "classical" in g || "instrumental" in g || "soundtrack" in g || "score" in g || "jazz" in g -> "Focused & Cinematic"
            "pop" in g || "indie" in g || "funk" in g || "disco" in g || "reggae" in g -> "Feel-Good & Bright"
            "hip-hop" in g || "hip hop" in g || "rap" in g || "trap" in g -> "Driven & Confident"
            "devotional" in g || "sufi" in g || "bhajan" in g || "gospel" in g -> "Grounded & Peaceful"
            "bollywood" in g || "filmi" in g || "punjabi" in g -> "Vibrant & Expressive"
            else -> null
        }
    }

    private fun derivePersonality(
        totalListeningMs: Long,
        totalPlays: Int,
        uniqueSongs: Int,
        uniqueArtists: Int,
        topArtistShare: Float,
        topReplayCount: Int,
        genreCount: Int,
        favouritePeriod: RecapListeningPeriod?,
        periodDurations: Map<RecapListeningPeriod, Long>,
        longestSessionMs: Long
    ): RecapPersonality {
        val lateNightShare = (periodDurations[RecapListeningPeriod.LATE_NIGHT] ?: 0L).toFloat() / totalListeningMs.coerceAtLeast(1L)
        val morningShare = (periodDurations[RecapListeningPeriod.MORNING] ?: 0L).toFloat() / totalListeningMs.coerceAtLeast(1L)
        val replayRatio = if (uniqueSongs > 0) totalPlays.toFloat() / uniqueSongs.toFloat() else 1f

        return when {
            topReplayCount >= 5 && replayRatio >= 1.8f -> RecapPersonality(
                id = "replay_architect",
                title = "The Repeat Master",
                tagline = "When a song hits, you live inside it.",
                description = "Your replays tell the story — returning to standout songs $topReplayCount+ times turned tracks into rituals.",
                badgeLabel = "High Replay Pattern"
            )
            lateNightShare >= 0.45f || (favouritePeriod == RecapListeningPeriod.LATE_NIGHT && lateNightShare >= 0.35f) -> RecapPersonality(
                id = "night_owl",
                title = "The Night Listener",
                tagline = "Your soundtrack came alive after dark.",
                description = "${(lateNightShare * 100f).toInt()}% of your recorded 2026 listening happened during late-night hours.",
                badgeLabel = "After-Hours Identity"
            )
            genreCount >= 4 && uniqueArtists >= 5 -> RecapPersonality(
                id = "genre_explorer",
                title = "The Explorer",
                tagline = "No single lane could hold your taste.",
                description = "Across $genreCount tagged genres and $uniqueArtists artists, curiosity drove your year in music.",
                badgeLabel = "Wide Sonic Range"
            )
            morningShare >= 0.45f -> RecapPersonality(
                id = "dawn_dreamer",
                title = "The Rhythm Seeker",
                tagline = "Music set the pace from first light.",
                description = "${(morningShare * 100f).toInt()}% of your 2026 listening powered your mornings and daily momentum.",
                badgeLabel = "Morning Momentum"
            )
            longestSessionMs >= 45 * 60_000L -> RecapPersonality(
                id = "deep_listener",
                title = "The Timeless Listener",
                tagline = "Built for long, uninterrupted sessions.",
                description = "Your longest continuous session stretched to ${formatRecapDuration(longestSessionMs)} without letting go.",
                badgeLabel = "Deep Session Flow"
            )
            topArtistShare >= 0.42f && uniqueArtists >= 2 -> RecapPersonality(
                id = "album_devotee",
                title = "The Mood Collector",
                tagline = "Deeply drawn to signature voices.",
                description = "${(topArtistShare * 100f).toInt()}% of your year revolved around the artists whose sound defined your mood.",
                badgeLabel = "Signature Taste"
            )
            else -> RecapPersonality(
                id = "balanced_curator",
                title = "The Dedicated Listener",
                tagline = "A balanced soundtrack shaped by real moments.",
                description = "Across $uniqueSongs unique songs and $uniqueArtists artists, your 2026 listening stayed genuine and varied.",
                badgeLabel = "2026 Listener Profile"
            )
        }
    }

    internal fun normalizeArtistKey(rawArtist: String): String? {
        val trimmed = rawArtist.trim()
        if (trimmed.isEmpty() || trimmed.lowercase(Locale.ROOT) in UNKNOWN_ARTISTS) return null
        val withoutFeat = trimmed
            .replace(FEAT_REGEX, "")
            .split(",", "&", ";", "/")
            .firstOrNull()
            .orEmpty()
            .trim()
        val normalized = withoutFeat.lowercase(Locale.ROOT).replace(NON_ALNUM_REGEX, " ").replace(WHITESPACE_REGEX, " ").trim()
        return normalized.takeIf { it.isNotEmpty() && it !in UNKNOWN_ARTISTS }
    }

    internal fun normalizeAlbumKey(rawAlbum: String): String? {
        val trimmed = rawAlbum.trim()
        if (trimmed.isEmpty() || trimmed.lowercase(Locale.ROOT) in UNKNOWN_ALBUMS) return null
        val normalized = trimmed.lowercase(Locale.ROOT).replace(NON_ALNUM_REGEX, " ").replace(WHITESPACE_REGEX, " ").trim()
        return normalized.takeIf { it.isNotEmpty() && it !in UNKNOWN_ALBUMS }
    }

    internal fun normalizeGenre(rawGenre: String): String? {
        val trimmed = rawGenre.trim()
        if (trimmed.isEmpty() || trimmed.lowercase(Locale.ROOT) in UNKNOWN_GENRES) return null
        return trimmed
    }

    internal fun normalizeSongKey(title: String, artistKey: String, fallbackSongId: Long): String {
        val cleanTitle = title
            .replace(FEAT_REGEX, "")
            .lowercase(Locale.ROOT)
            .replace(NON_ALNUM_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return if (cleanTitle.isNotEmpty() && artistKey.isNotEmpty()) {
            "$cleanTitle::$artistKey"
        } else {
            "id_$fallbackSongId"
        }
    }

    private fun yearOf(epochMs: Long, zoneId: ZoneId): Int =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).year
}
