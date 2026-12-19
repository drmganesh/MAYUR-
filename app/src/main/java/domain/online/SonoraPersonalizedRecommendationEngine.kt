package domain.online

import com.example.model.Artist
import com.example.model.Playlist
import com.example.model.Song
import data.analytics.ListeningEventEntity
import domain.library.FollowedOnlineArtist
import domain.library.OnlinePlaylist
import domain.onboarding.MusicTasteCatalog
import domain.onboarding.MusicTasteProfile
import util.SecureUrlValidator
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * Pure, 100% local-only hybrid music recommendation engine for MAYUR.
 *
 * Combines 7 complementary strategies strictly on-device:
 * 1. Content-based recommendations (metadata, language, genre, album, duration, mood cues)
 * 2. Behavioural personalization (likes, follows, playlists, completed plays, replays,
 *    play-next, search selections, playlist removals, explicit feedback)
 * 3. Multi-characteristic musical similarity (verified metadata + optional verified audio
 *    features — never fabricated)
 * 4. Artist & genre affinity with diversity caps and anti-repetition rotation
 * 5. Context-aware ephemeral session adaptation (never mutates long-term taste)
 * 6. Discovery & diversity scoring (Hidden Gems, Next Discovery, Beyond Your Taste)
 * 7. Layered Long-Term, Recent (time-decayed), and Session taste profiles
 *
 * Respects strict India regional eligibility (without misclassifying Indian English music
 * as foreign), privacy pause/disable controls, offline-only playability constraints,
 * and reversible user feedback without uploading any personal data.
 */
object SonoraPersonalizedRecommendationEngine {

    const val COLD_START_MESSAGE = "Your music journey starts here \uD83C\uDFB5"
    private const val REDISCOVER_MIN_AGE_MS = 14L * 24L * 3600L * 1000L

    private val PLACEHOLDER_ARTISTS = setOf(
        "", "unknown", "<unknown>", "unknown artist", "various artists",
        "yt music", "youtube", "youtube music", "soundcloud", "bandcamp", "sonora", "gita", "mayur"
    )

    private val PLACEHOLDER_ALBUMS = setOf(
        "", "unknown", "<unknown>", "unknown album", "downloads", "music", "single",
        "yt music", "youtube", "youtube music", "soundcloud", "bandcamp"
    )

    private val UNAVAILABLE_TITLE_MARKERS = listOf(
        "[deleted video]", "[private video]", "deleted video", "private video",
        "video unavailable", "track unavailable"
    )

    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{M}\\p{N}\\s]+")
    private val MULTISPACE_REGEX = Regex("\\s+")
    private val VERIFIED_YEAR_REGEX = Regex("(?:^|[\\s(\\[\\-])((?:19[5-9]\\d)|(?:20[0-2]\\d)|2030)(?:$|[\\s)\\]\\-])")

    /** Regional Indian language detection cues (script + metadata keywords). */
    private val INDIAN_LANGUAGE_MARKERS: Map<String, Set<String>> = mapOf(
        "Hindi" to setOf("hindi", "bollywood", "filmi", "indipop", "dhh", "desi hip hop", "ishq", "pyaar", "dil", "zindagi", "mohabbat"),
        "Odia" to setOf("odia", "oriya", "odisha", "tarang music", "amara muzik odia", "sarthak music", "humane sagar", "asima panda", "ira mohanty", "diptirekha", "mantu chhuria", "akshay mohanty"),
        "Bengali" to setOf("bengali", "bangla", "rabindra sangeet", "svf", "anupam roy", "rupam islam", "fossils", "nachiketa", "iman chakraborty", "somlata"),
        "Punjabi" to setOf("punjabi", "bhangra", "speed records", "white hill music", "diljit dosanjh", "karan aujla", "ap dhillon", "sidhu moose wala", "shubh", "ammy virk", "satinder sartaaj"),
        "Tamil" to setOf("tamil", "kollywood", "sun music", "think music", "anirudh", "ilaiyaraaja", "yuvan shankar raja", "harris jayaraj", "santhosh narayanan", "sid sriram"),
        "Telugu" to setOf("telugu", "tollywood", "aditya music", "devi sri prasad", "thaman", "keeravani", "mani sharma", "mickey j meyer", "anurag kulkarni"),
        "Malayalam" to setOf("malayalam", "mollywood", "muzik247", "manorama music", "sushin shyam", "gopi sundar", "shaan rahman", "vineeth sreenivasan", "yesudas", "thaikkudam bridge"),
        "Kannada" to setOf("kannada", "sandalwood", "anand audio", "lahari music", "arjun janya", "ravi basrur", "ajaneesh loknath", "sanjith hegde", "vijay prakash"),
        "Marathi" to setOf("marathi", "lavani", "everest marathi", "ajay atul", "ajay gogavale", "avadhoot gupte", "bela shende", "rahul deshpande", "sanju rathod"),
        "Assamese" to setOf("assamese", "bihu", "zubeen garg", "papon", "angaraag mahanta", "bhupen hazarika", "shankuraj konwar", "neel akash"),
        "Gujarati" to setOf("gujarati", "garba", "dandiya", "kirtidan gadhvi", "geeta rabari", "kinjal dave", "aditya gadhvi", "jigardan gadhavi", "osman mir")
    )

    private val MOOD_KEYWORDS: Map<String, Set<String>> = mapOf(
        "Romantic" to setOf("romantic", "love", "ishq", "pyaar", "heart", "ballad", "melody", "duet"),
        "Acoustic" to setOf("acoustic", "unplugged", "guitar", "piano", "stripped", "live session", "indie folk"),
        "Chill" to setOf("chill", "lofi", "lo-fi", "relax", "calm", "soft", "late night", "rain", "ambient"),
        "Workout" to setOf("workout", "gym", "pump", "beast", "energy", "power", "bass", "running", "hype"),
        "Party" to setOf("party", "dance", "club", "dj", "remix", "bhangra", "garba", "celebration"),
        "Soulful" to setOf("sad", "heartbreak", "soulful", "emotional", "breakup", "pain", "tears", "bewafa", "ghazal"),
        "Devotional" to setOf("bhajan", "aarti", "kirtan", "mantra", "chalisa", "devotional", "spiritual", "sufi", "qawwali"),
        "Focus" to setOf("focus", "study", "instrumental", "classical", "carnatic", "hindustani", "raga", "flute")
    )

    private val SEARCH_STOP_WORDS = setOf(
        "the", "and", "for", "with", "song", "songs", "music", "audio", "official", "video",
        "lyrics", "lyric", "full", "new", "best", "top", "hits", "hit", "mix", "playlist", "from"
    )

    fun normalizeKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        return MULTISPACE_REGEX.replace(
            NON_ALNUM_REGEX.replace(nfc.lowercase(Locale.ROOT), " "),
            " "
        ).trim()
    }

    fun normalizeTrackUrl(url: String?): String {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isBlank()) return ""
        return trimmed.substringBefore("#").trimEnd('/').lowercase(Locale.ROOT)
    }

    fun buildTrackIdentityKey(title: String, artist: String): String {
        return "${normalizeKey(title)}|${normalizeKey(artist)}"
    }

    fun isValidArtistName(raw: String?): Boolean {
        val clean = normalizeKey(raw)
        return clean.length >= 2 && clean !in PLACEHOLDER_ARTISTS
    }

    fun isValidAlbumName(raw: String?): Boolean {
        val clean = normalizeKey(raw)
        return clean.length >= 2 && clean !in PLACEHOLDER_ALBUMS
    }

    /**
     * Detects Indian regional language from Unicode Indic scripts or verified metadata cues.
     * Returns null for general/English tracks (never marks English as foreign).
     */
    fun detectIndianLanguage(
        title: String,
        artist: String = "",
        album: String = "",
        genre: String = ""
    ): String? {
        val raw = "$title $artist $album $genre"
        for (ch in raw) {
            when (ch.code) {
                in 0x0B00..0x0B7F -> return "Odia"
                in 0x0980..0x09FF -> return "Bengali"
                in 0x0A00..0x0A7F -> return "Punjabi"
                in 0x0A80..0x0AFF -> return "Gujarati"
                in 0x0B80..0x0BFF -> return "Tamil"
                in 0x0C00..0x0C7F -> return "Telugu"
                in 0x0C80..0x0CFF -> return "Kannada"
                in 0x0D00..0x0D7F -> return "Malayalam"
                in 0x0900..0x097F -> {
                    val norm = normalizeKey(raw)
                    return if (norm.contains("marathi") || norm.contains("lavani")) "Marathi" else "Hindi"
                }
            }
        }
        val norm = normalizeKey(raw)
        if (norm.isBlank()) return null
        for ((lang, markers) in INDIAN_LANGUAGE_MARKERS) {
            if (markers.any { marker -> containsTokenOrPhrase(norm, marker) }) {
                return lang
            }
        }
        return null
    }

    fun detectMoods(text: String): Set<String> {
        val norm = normalizeKey(text)
        if (norm.isBlank()) return emptySet()
        return MOOD_KEYWORDS.entries
            .filter { (_, keywords) -> keywords.any { kw -> containsTokenOrPhrase(norm, kw) } }
            .map { it.key }
            .toSet()
    }

    /**
     * Extracts a verified 4-digit release year ONLY if explicitly present in album/title metadata.
     * Never guesses or fabricates release dates.
     */
    fun extractVerifiedReleaseYear(title: String, album: String = ""): Int? {
        val sources = listOf(album, title)
        for (src in sources) {
            if (src.isBlank()) continue
            val match = VERIFIED_YEAR_REGEX.find(src) ?: continue
            val year = match.groupValues[1].toIntOrNull()
            if (year != null && year in 1950..2030) return year
        }
        return null
    }

    /** Extracts clean local search preference keywords from a user query (stays on-device). */
    fun extractSearchPreferenceKeywords(query: String): List<String> {
        val norm = normalizeKey(query)
        if (norm.length < 3) return emptyList()
        return norm.split(" ")
            .map { it.trim() }
            .filter { it.length >= 3 && it !in SEARCH_STOP_WORDS }
            .distinct()
            .take(5)
    }

    private fun containsTokenOrPhrase(haystack: String, needle: String): Boolean {
        if (haystack.isEmpty() || needle.isEmpty()) return false
        val idx = haystack.indexOf(needle)
        if (idx < 0) return false
        val startOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
        val end = idx + needle.length
        val endOk = end == haystack.length || !haystack[end].isLetterOrDigit()
        if (startOk && endOk) return true
        var next = idx + 1
        while (next < haystack.length) {
            val found = haystack.indexOf(needle, next)
            if (found < 0) return false
            val sOk = found == 0 || !haystack[found - 1].isLetterOrDigit()
            val e = found + needle.length
            val eOk = e == haystack.length || !haystack[e].isLetterOrDigit()
            if (sOk && eOk) return true
            next = found + 1
        }
        return false
    }

    /**
     * Checks whether an [OnlineTrack] has valid playable metadata and is not deleted/unavailable.
     */
    fun isCandidateMetadataPlayable(track: OnlineTrack): Boolean {
        if (track.kind != OnlineItemKind.TRACK) return false
        if (track.isLive) return false
        val cleanTitle = track.title.trim()
        if (cleanTitle.length < 2) return false
        val lowerTitle = cleanTitle.lowercase(Locale.ROOT)
        if (UNAVAILABLE_TITLE_MARKERS.any { lowerTitle.contains(it) }) return false
        val url = track.contentUrl.trim()
        if (url.isBlank() || !SecureUrlValidator.isSafeHttpsUrl(url)) return false
        if (track.durationMs > 0L && (track.durationMs < 25_000L || track.durationMs > 900_000L)) {
            return false
        }
        return true
    }

    /**
     * Updates the ephemeral [SessionTasteProfile] when a track plays during the active session.
     * Purely functional: never mutates long-term taste data.
     */
    fun updateSessionTasteProfile(
        current: SessionTasteProfile,
        title: String,
        artist: String,
        album: String = "",
        genre: String = "",
        durationMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ): SessionTasteProfile {
        val started = if (current.sessionStartedAtMs > 0L) current.sessionStartedAtMs else nowMs
        val nextCount = current.trackCount + 1
        val nextMoods = current.moodScores.toMutableMap()
        val nextGenres = current.genreScores.toMutableMap()
        val nextLangs = current.languageScores.toMutableMap()
        val nextArtists = current.artistScores.toMutableMap()

        detectMoods("$title $album $genre").forEach { mood ->
            nextMoods[mood] = (nextMoods[mood] ?: 0.0) + 1.0
        }
        val normGenre = normalizeKey(genre)
        if (normGenre.length >= 2 && normGenre != "unknown" && normGenre != "unknown genre") {
            nextGenres[normGenre] = (nextGenres[normGenre] ?: 0.0) + 1.0
        }
        detectIndianLanguage(title, artist, album, genre)?.let { lang ->
            nextLangs[lang] = (nextLangs[lang] ?: 0.0) + 1.0
        }
        if (isValidArtistName(artist)) {
            val normArtist = normalizeKey(artist)
            nextArtists[normArtist] = (nextArtists[normArtist] ?: 0.0) + 1.0
        }

        val nextAvgDuration = when {
            durationMs <= 0L -> current.avgDurationMs
            current.avgDurationMs <= 0L -> durationMs
            else -> ((current.avgDurationMs * current.trackCount) + durationMs) / nextCount
        }
        val dominantMood = nextMoods.maxByOrNull { it.value }?.key
        val dominantStyle = nextGenres.maxByOrNull { it.value }?.key?.replaceFirstChar { it.uppercase() }
            ?: nextLangs.maxByOrNull { it.value }?.key

        return SessionTasteProfile(
            sessionStartedAtMs = started,
            trackCount = nextCount,
            moodScores = nextMoods,
            genreScores = nextGenres,
            languageScores = nextLangs,
            artistScores = nextArtists,
            avgDurationMs = nextAvgDuration,
            dominantMoodLabel = dominantMood,
            dominantStyleLabel = dominantStyle
        )
    }

    /**
     * Multi-characteristic musical similarity between two tracks (0.0..1.0).
     * Uses verified metadata (artist, album, language, mood/style keywords, release year
     * proximity, duration proximity). Uses [AudioFeatureMetadata] ONLY when BOTH tracks
     * supply real non-null values for a given feature — never fabricates missing features.
     */
    fun computeTrackSimilarity(
        candidate: OnlineTrack,
        reference: OnlineTrack,
        candidateGenre: String = "",
        referenceGenre: String = "",
        candidateFeatures: AudioFeatureMetadata? = null,
        referenceFeatures: AudioFeatureMetadata? = null
    ): Double {
        var scoreSum = 0.0
        var weightSum = 0.0

        // 1. Artist overlap
        val candArtist = normalizeKey(candidate.artist)
        val refArtist = normalizeKey(reference.artist)
        if (isValidArtistName(candidate.artist) && isValidArtistName(reference.artist)) {
            weightSum += 0.28
            if (candArtist == refArtist) {
                scoreSum += 0.28
            } else {
                val candTokens = candArtist.split(" ").filter { it.length >= 3 }.toSet()
                val refTokens = refArtist.split(" ").filter { it.length >= 3 }.toSet()
                if (candTokens.isNotEmpty() && refTokens.isNotEmpty()) {
                    val overlap = candTokens.intersect(refTokens).size.toDouble()
                    val union = candTokens.union(refTokens).size.toDouble()
                    scoreSum += (overlap / union) * 0.20
                }
            }
        }

        // 2. Language match
        val candLang = detectIndianLanguage(candidate.title, candidate.artist, candidate.album, candidateGenre)
        val refLang = detectIndianLanguage(reference.title, reference.artist, reference.album, referenceGenre)
        if (candLang != null && refLang != null) {
            weightSum += 0.20
            if (candLang.equals(refLang, ignoreCase = true)) scoreSum += 0.20
        }

        // 3. Album match
        if (isValidAlbumName(candidate.album) && isValidAlbumName(reference.album)) {
            weightSum += 0.14
            if (normalizeKey(candidate.album) == normalizeKey(reference.album)) scoreSum += 0.14
        }

        // 4. Mood & style keyword overlap
        val candMoods = detectMoods("${candidate.title} ${candidate.album} $candidateGenre")
        val refMoods = detectMoods("${reference.title} ${reference.album} $referenceGenre")
        if (candMoods.isNotEmpty() && refMoods.isNotEmpty()) {
            weightSum += 0.18
            val inter = candMoods.intersect(refMoods).size.toDouble()
            val union = candMoods.union(refMoods).size.toDouble()
            scoreSum += (inter / union) * 0.18
        }

        // 5. Explicit genre overlap
        val candG = normalizeKey(candidateGenre)
        val refG = normalizeKey(referenceGenre)
        if (candG.length >= 2 && refG.length >= 2) {
            weightSum += 0.12
            if (candG == refG) scoreSum += 0.12
        }

        // 6. Verified release year proximity (only when both have verified years)
        val candYear = extractVerifiedReleaseYear(candidate.title, candidate.album)
        val refYear = extractVerifiedReleaseYear(reference.title, reference.album)
        if (candYear != null && refYear != null) {
            weightSum += 0.08
            val diff = abs(candYear - refYear)
            scoreSum += (1.0 - (diff / 20.0).coerceIn(0.0, 1.0)) * 0.08
        }

        // 7. Duration proximity
        if (candidate.durationMs > 0L && reference.durationMs > 0L) {
            weightSum += 0.08
            val diffMs = abs(candidate.durationMs - reference.durationMs).toDouble()
            val maxMs = maxOf(candidate.durationMs, reference.durationMs).toDouble().coerceAtLeast(1.0)
            scoreSum += (1.0 - (diffMs / maxMs).coerceIn(0.0, 1.0)) * 0.08
        }

        // 8. Optional verified audio features (ONLY when genuinely supplied by BOTH tracks)
        if (candidateFeatures != null && referenceFeatures != null) {
            fun addScalarFeature(a: Double?, b: Double?, maxDiff: Double, w: Double) {
                if (a != null && b != null) {
                    weightSum += w
                    scoreSum += (1.0 - (abs(a - b) / maxDiff).coerceIn(0.0, 1.0)) * w
                }
            }
            addScalarFeature(candidateFeatures.tempoBpm, referenceFeatures.tempoBpm, 60.0, 0.12)
            addScalarFeature(candidateFeatures.energy, referenceFeatures.energy, 1.0, 0.10)
            addScalarFeature(candidateFeatures.acousticness, referenceFeatures.acousticness, 1.0, 0.10)
            addScalarFeature(candidateFeatures.instrumentalness, referenceFeatures.instrumentalness, 1.0, 0.08)
            addScalarFeature(candidateFeatures.danceability, referenceFeatures.danceability, 1.0, 0.08)
            if (!candidateFeatures.moodTag.isNullOrBlank() && !referenceFeatures.moodTag.isNullOrBlank()) {
                weightSum += 0.08
                if (normalizeKey(candidateFeatures.moodTag) == normalizeKey(referenceFeatures.moodTag)) {
                    scoreSum += 0.08
                }
            }
            if (!candidateFeatures.rhythmTag.isNullOrBlank() && !referenceFeatures.rhythmTag.isNullOrBlank()) {
                weightSum += 0.06
                if (normalizeKey(candidateFeatures.rhythmTag) == normalizeKey(referenceFeatures.rhythmTag)) {
                    scoreSum += 0.06
                }
            }
        }

        if (weightSum <= 0.0) return 0.0
        return (scoreSum / weightSum).coerceIn(0.0, 1.0)
    }

    /**
     * Builds the user's layered local taste profile (Long-Term, Recent, Session, Music DNA).
     * Never uploads or shares any personal listening data.
     */
    fun buildUserTasteProfile(
        likedLocalSongs: List<Song>,
        likedOnlineSongs: List<Song>,
        followedOnlineArtists: List<FollowedOnlineArtist>,
        favouriteLocalArtists: List<Artist>,
        localPlaylists: List<Playlist>,
        localPlaylistSongs: Map<Long, List<Song>>,
        onlinePlaylists: List<OnlinePlaylist>,
        listeningEvents: List<ListeningEventEntity>,
        recentlyPlayedOnline: List<Song>,
        recentlyPlayedLocal: List<Song>,
        interactions: UserMusicInteractionSignal,
        countryCode: String,
        languageCode: String,
        discoverLanguage: DiscoverMusicLanguage,
        strictIndiaOnly: Boolean = RegionMusicEligibilityFilter.isIndiaRegion(countryCode),
        weights: SonoraRecommendWeights = SonoraRecommendWeights(),
        nowMs: Long = System.currentTimeMillis(),
        musicTasteProfile: MusicTasteProfile = MusicTasteProfile(),
        sessionProfile: SessionTasteProfile = SessionTasteProfile(),
        privacySettings: PersonalizationPrivacySettings = PersonalizationPrivacySettings()
    ): SonoraUserTasteProfile {
        val cleanCountry = countryCode.trim().uppercase(Locale.US)
            .ifBlank { OnlineRegionCatalog.DEFAULT_COUNTRY_CODE }
        val cleanLang = languageCode.trim().lowercase(Locale.US)
            .ifBlank { OnlineRegionCatalog.DEFAULT_LANGUAGE_CODE }
        val enforceStrictIndia = strictIndiaOnly && RegionMusicEligibilityFilter.isIndiaRegion(cleanCountry)

        // When personalization is disabled, fall back strictly to non-personalized regional discovery.
        if (!privacySettings.enabled) {
            val discoverySeeds = buildSeedQueries(
                hasPersonalizationSignals = false,
                followedArtists = emptyMap(),
                playlistArtists = emptyMap(),
                playlistNamesByArtist = emptyMap(),
                displayArtistNames = emptyMap(),
                topArtistKeys = emptyList(),
                topLanguages = if (discoverLanguage != DiscoverMusicLanguage.ALL) listOf(discoverLanguage.label) else emptyList(),
                topGenres = emptyList(),
                topMoods = emptyList(),
                countryCode = cleanCountry,
                languageCode = cleanLang,
                discoverLanguage = discoverLanguage
            )
            return SonoraUserTasteProfile(
                hasPersonalizationSignals = false,
                countryCode = cleanCountry,
                languageCode = cleanLang,
                discoverLanguage = discoverLanguage,
                strictIndiaOnly = enforceStrictIndia,
                seedQueries = discoverySeeds,
                summarySubtitle = "Personalized recommendations are off • Showing regional discovery",
                personalizationEnabled = false,
                personalizationPaused = privacySettings.paused
            )
        }

        val longTermResetAtMs = interactions.longTermResetAtMs
        val recentClearedAtMs = interactions.recentClearedAtMs

        val followedArtists = LinkedHashMap<String, Double>()
        val likedArtists = LinkedHashMap<String, Double>()
        val playlistArtists = LinkedHashMap<String, Double>()
        val historyArtists = LinkedHashMap<String, Double>()
        val longTermArtists = LinkedHashMap<String, Double>()
        val longTermGenres = LinkedHashMap<String, Double>()
        val longTermLanguages = LinkedHashMap<String, Double>()
        val longTermMoods = LinkedHashMap<String, Double>()

        val recentArtists = LinkedHashMap<String, Double>()
        val recentGenres = LinkedHashMap<String, Double>()
        val recentLanguages = LinkedHashMap<String, Double>()
        val recentMoods = LinkedHashMap<String, Double>()

        val displayArtistNames = LinkedHashMap<String, String>()
        val genres = LinkedHashMap<String, Double>()
        val languages = LinkedHashMap<String, Double>()
        val albums = LinkedHashSet<String>()
        val moods = LinkedHashMap<String, Double>()
        val playlistNamesByArtist = LinkedHashMap<String, String>()
        val likedTrackKeys = LinkedHashSet<String>()
        val familiarKeys = LinkedHashSet<String>()
        val rediscoverArtistKeys = LinkedHashSet<String>()
        val rediscoverTrackKeys = LinkedHashSet<String>()
        val referenceFavoriteTracks = mutableListOf<OnlineTrack>()

        fun canUseArtistForRegion(artistName: String, titleHint: String = "", albumHint: String = "", genreHint: String = ""): Boolean {
            if (!isValidArtistName(artistName)) return false
            if (!enforceStrictIndia) return true
            return RegionMusicEligibilityFilter.isVerifiedIndianMusic(
                title = titleHint.ifBlank { artistName },
                artist = artistName,
                album = albumHint,
                genre = genreHint
            )
        }

        fun addScore(map: MutableMap<String, Double>, key: String, delta: Double) {
            if (key.isBlank() || delta == 0.0) return
            map[key] = (map[key] ?: 0.0) + delta
        }

        fun recordDisplayArtist(rawArtist: String): String? {
            if (!isValidArtistName(rawArtist)) return null
            val norm = normalizeKey(rawArtist)
            displayArtistNames.putIfAbsent(norm, rawArtist.trim())
            return norm
        }

        fun recordLanguageAndGenre(
            title: String,
            artist: String,
            album: String,
            genre: String,
            weight: Double,
            targetRecent: Boolean = false
        ) {
            val cleanGenre = genre.trim()
            if (cleanGenre.length >= 2 &&
                !cleanGenre.equals("unknown", ignoreCase = true) &&
                !cleanGenre.equals("unknown genre", ignoreCase = true)
            ) {
                val ng = normalizeKey(cleanGenre)
                addScore(genres, ng, weight)
                if (targetRecent) addScore(recentGenres, ng, weight) else addScore(longTermGenres, ng, weight)
            }
            detectIndianLanguage(title, artist, album, genre)?.let { lang ->
                addScore(languages, lang, weight)
                if (targetRecent) addScore(recentLanguages, lang, weight) else addScore(longTermLanguages, lang, weight)
            }
            detectMoods("$title $album $genre").forEach { mood ->
                addScore(moods, mood, weight * 0.6)
                if (targetRecent) addScore(recentMoods, mood, weight * 0.6) else addScore(longTermMoods, mood, weight * 0.6)
            }
        }

        fun addReferenceTrack(song: Song) {
            if (referenceFavoriteTracks.size >= 16) return
            val safeUrl = song.contentUrl.takeIf { it.isNotBlank() && SecureUrlValidator.isSafeHttpsUrl(it) }
                ?: "https://music.youtube.com/watch?v=local_${song.id}"
            referenceFavoriteTracks += OnlineTrack(
                stableId = song.id,
                serviceId = 0,
                providerKey = song.providerKey,
                providerName = song.providerName,
                contentUrl = safeUrl,
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
                artworkUrl = song.artworkUrl
            )
        }

        // --- Signal A: Liked Songs (Online + Local) ---
        val allLiked = (likedOnlineSongs + likedLocalSongs).distinctBy {
            it.contentUrl.ifBlank { "${it.id}|${it.title}" }
        }.filter { song ->
            longTermResetAtMs <= 0L || song.lastPlayedTimestamp > longTermResetAtMs || song.lastPlayedTimestamp == 0L && longTermResetAtMs == 0L
        }
        allLiked.forEach { song ->
            val urlKey = normalizeTrackUrl(song.contentUrl)
            if (urlKey.isNotBlank()) {
                likedTrackKeys.add(urlKey)
                familiarKeys.add(urlKey)
            }
            val titleArtistKey = buildTrackIdentityKey(song.title, song.artist)
            likedTrackKeys.add(titleArtistKey)
            familiarKeys.add(titleArtistKey)
            addReferenceTrack(song)

            if (canUseArtistForRegion(song.artist, song.title, song.album, song.genre)) {
                recordDisplayArtist(song.artist)?.let { normArtist ->
                    val w = 2.5 + ln((song.playCount.coerceAtLeast(0) + 1).toDouble())
                    addScore(likedArtists, normArtist, w)
                    addScore(longTermArtists, normArtist, w)
                    if (song.lastPlayedTimestamp > 0L && (nowMs - song.lastPlayedTimestamp) >= REDISCOVER_MIN_AGE_MS) {
                        rediscoverArtistKeys.add(normArtist)
                        rediscoverTrackKeys.add(titleArtistKey)
                        if (urlKey.isNotBlank()) rediscoverTrackKeys.add(urlKey)
                    }
                }
            }
            if (isValidAlbumName(song.album)) {
                albums.add(normalizeKey(song.album))
            }
            recordLanguageAndGenre(song.title, song.artist, song.album, song.genre, weight = 2.2)
        }

        // --- Signal B: Followed Artists (Highest priority) ---
        val activeFollowedArtists = followedOnlineArtists.filter {
            longTermResetAtMs <= 0L || it.followedTimestamp > longTermResetAtMs
        }
        activeFollowedArtists.forEachIndexed { idx, artist ->
            if (canUseArtistForRegion(artist.name)) {
                recordDisplayArtist(artist.name)?.let { normArtist ->
                    val recencyBoost = 1.0 + (1.0 / (1.0 + idx * 0.15))
                    val w = 4.0 * recencyBoost
                    addScore(followedArtists, normArtist, w)
                    addScore(longTermArtists, normArtist, w)
                }
            }
            detectIndianLanguage(artist.name, artist.name)?.let { lang ->
                addScore(languages, lang, 2.5)
                addScore(longTermLanguages, lang, 2.5)
            }
        }
        if (longTermResetAtMs <= 0L) {
            favouriteLocalArtists.take(12).forEach { artist ->
                if (canUseArtistForRegion(artist.name)) {
                    recordDisplayArtist(artist.name)?.let { normArtist ->
                        addScore(followedArtists, normArtist, 1.8)
                        addScore(longTermArtists, normArtist, 1.8)
                    }
                }
            }
        }

        // --- Signal C: User Playlists (Online + Local) ---
        var playlistTrackTotal = 0
        onlinePlaylists.filter { longTermResetAtMs <= 0L || it.updatedAt > longTermResetAtMs }.forEach { playlist ->
            detectIndianLanguage(playlist.name)?.let { lang ->
                addScore(languages, lang, 1.8)
                addScore(longTermLanguages, lang, 1.8)
            }
            detectMoods(playlist.name).forEach { mood ->
                addScore(moods, mood, 1.5)
                addScore(longTermMoods, mood, 1.5)
            }
            playlist.tracks.forEach { song ->
                playlistTrackTotal++
                if (canUseArtistForRegion(song.artist, song.title, song.album, song.genre)) {
                    recordDisplayArtist(song.artist)?.let { normArtist ->
                        addScore(playlistArtists, normArtist, 1.8)
                        addScore(longTermArtists, normArtist, 1.8)
                        playlistNamesByArtist.putIfAbsent(normArtist, playlist.name)
                    }
                }
                if (isValidAlbumName(song.album)) albums.add(normalizeKey(song.album))
                recordLanguageAndGenre(song.title, song.artist, song.album, song.genre, weight = 1.5)
            }
        }
        localPlaylists.filter { longTermResetAtMs <= 0L || it.createdAt > longTermResetAtMs }.forEach { playlist ->
            detectIndianLanguage(playlist.name)?.let { lang ->
                addScore(languages, lang, 1.8)
                addScore(longTermLanguages, lang, 1.8)
            }
            detectMoods(playlist.name).forEach { mood ->
                addScore(moods, mood, 1.5)
                addScore(longTermMoods, mood, 1.5)
            }
            localPlaylistSongs[playlist.id].orEmpty().forEach { song ->
                playlistTrackTotal++
                if (canUseArtistForRegion(song.artist, song.title, song.album, song.genre)) {
                    recordDisplayArtist(song.artist)?.let { normArtist ->
                        addScore(playlistArtists, normArtist, 1.6)
                        addScore(longTermArtists, normArtist, 1.6)
                        playlistNamesByArtist.putIfAbsent(normArtist, playlist.name)
                    }
                }
                if (isValidAlbumName(song.album)) albums.add(normalizeKey(song.album))
                recordLanguageAndGenre(song.title, song.artist, song.album, song.genre, weight = 1.4)
            }
        }

        // --- Signal D: Listening History (Long-Term stable + time-decayed Recent + Rediscover) ---
        var meaningfulHistoryCount = 0
        val halfLifeMs = (weights.recentHalfLifeDays * 24.0 * 3600.0 * 1000.0).coerceAtLeast(1.0)
        val filteredEvents = listeningEvents.filter { ev ->
            (longTermResetAtMs <= 0L || ev.endedAtMs > longTermResetAtMs)
        }
        val listeningBySongId = filteredEvents.groupBy { it.songId }

        listeningBySongId.forEach { (_, events) ->
            val sessionDurations = events.groupBy { it.sessionToken }
                .mapValues { (_, segs) -> segs.sumOf { it.listenedMs.coerceAtLeast(0L) } }
            val meaningfulSessions = sessionDurations.values.filter { it >= weights.minMeaningfulListenMs }
            if (meaningfulSessions.isEmpty()) return@forEach

            meaningfulHistoryCount += meaningfulSessions.size
            val completedCount = meaningfulSessions.count { it >= weights.completedSessionMs }
            val replayBonus = if (meaningfulSessions.size >= 2) (meaningfulSessions.size - 1) * weights.replayWeight else 0.0
            val latestEvent = events.maxByOrNull { it.endedAtMs } ?: events.last()
            val ageMs = (nowMs - latestEvent.endedAtMs).coerceAtLeast(0L).toDouble()
            val decay = exp(-ln(2.0) * (ageMs / halfLifeMs))

            val totalListenedMin = (meaningfulSessions.sum() / 60_000.0).coerceAtMost(60.0)
            val frequencyScore = ln(1.0 + meaningfulSessions.size.toDouble()) +
                completedCount * 0.9 * (weights.completionWeight / 1.3) +
                replayBonus * 0.35 +
                totalListenedMin * 0.15

            val includeInRecent = recentClearedAtMs <= 0L || latestEvent.endedAtMs > recentClearedAtMs

            if (canUseArtistForRegion(latestEvent.artist, latestEvent.title, latestEvent.album, latestEvent.genre)) {
                recordDisplayArtist(latestEvent.artist)?.let { normArtist ->
                    addScore(historyArtists, normArtist, frequencyScore)
                    addScore(longTermArtists, normArtist, frequencyScore)
                    if (includeInRecent) {
                        addScore(recentArtists, normArtist, frequencyScore * decay)
                    }
                    if ((completedCount >= 1 || meaningfulSessions.size >= 2) &&
                        ageMs >= REDISCOVER_MIN_AGE_MS
                    ) {
                        rediscoverArtistKeys.add(normArtist)
                        rediscoverTrackKeys.add(buildTrackIdentityKey(latestEvent.title, latestEvent.artist))
                    }
                }
            }
            if (meaningfulSessions.size >= 2 || completedCount >= 1) {
                familiarKeys.add(buildTrackIdentityKey(latestEvent.title, latestEvent.artist))
            }
            recordLanguageAndGenre(
                latestEvent.title,
                latestEvent.artist,
                latestEvent.album,
                latestEvent.genre,
                weight = frequencyScore * 0.7,
                targetRecent = false
            )
            if (includeInRecent) {
                recordLanguageAndGenre(
                    latestEvent.title,
                    latestEvent.artist,
                    latestEvent.album,
                    latestEvent.genre,
                    weight = frequencyScore * decay * 0.7,
                    targetRecent = true
                )
            }
        }

        // Also include recently played online & local songs with playCount >= 1
        (recentlyPlayedOnline + recentlyPlayedLocal).forEachIndexed { idx, song ->
            if (song.playCount <= 0 && song.lastPlayedTimestamp <= 0L) return@forEachIndexed
            if (longTermResetAtMs > 0L && song.lastPlayedTimestamp <= longTermResetAtMs) return@forEachIndexed
            val songEvents = listeningBySongId[song.id]
            if (!songEvents.isNullOrEmpty()) {
                val maxSession = songEvents.groupBy { it.sessionToken }
                    .values.maxOfOrNull { segs -> segs.sumOf { it.listenedMs } } ?: 0L
                if (maxSession < weights.minMeaningfulListenMs) return@forEachIndexed
            }
            meaningfulHistoryCount++
            val ageMs = if (song.lastPlayedTimestamp > 0L) {
                (nowMs - song.lastPlayedTimestamp).coerceAtLeast(0L).toDouble()
            } else {
                (idx * 24L * 3600L * 1000L).toDouble()
            }
            val decay = exp(-ln(2.0) * (ageMs / halfLifeMs))
            val playWeight = (1.0 + ln((song.playCount.coerceAtLeast(1) + 1).toDouble()))
            val includeInRecent = recentClearedAtMs <= 0L || song.lastPlayedTimestamp > recentClearedAtMs

            if (canUseArtistForRegion(song.artist, song.title, song.album, song.genre)) {
                recordDisplayArtist(song.artist)?.let { normArtist ->
                    addScore(historyArtists, normArtist, playWeight * 0.85)
                    addScore(longTermArtists, normArtist, playWeight * 0.85)
                    if (includeInRecent) {
                        addScore(recentArtists, normArtist, playWeight * decay)
                    }
                    if (song.playCount >= 2 && ageMs >= REDISCOVER_MIN_AGE_MS) {
                        rediscoverArtistKeys.add(normArtist)
                        rediscoverTrackKeys.add(buildTrackIdentityKey(song.title, song.artist))
                    }
                }
            }
            if (song.playCount >= 2) {
                val uKey = normalizeTrackUrl(song.contentUrl)
                if (uKey.isNotBlank()) familiarKeys.add(uKey)
                familiarKeys.add(buildTrackIdentityKey(song.title, song.artist))
            }
            recordLanguageAndGenre(song.title, song.artist, song.album, song.genre, weight = playWeight * 0.55)
            if (includeInRecent) {
                recordLanguageAndGenre(song.title, song.artist, song.album, song.genre, weight = playWeight * decay * 0.55, targetRecent = true)
            }
        }

        // --- Signal E: Local Interaction Feedback (Play Next, Repeated, Search Selections, More Like This, Playlist Removals) ---
        val includeRecentInteractions = recentClearedAtMs <= 0L || interactions.lastUpdatedAtMs > recentClearedAtMs
        interactions.playNextArtistCounts.forEach { (artistNorm, count) ->
            if (count > 0 && includeRecentInteractions) {
                addScore(recentArtists, artistNorm, count * 1.1)
            }
        }
        interactions.repeatedArtistCounts.forEach { (artistNorm, count) ->
            if (count > 0) {
                addScore(historyArtists, artistNorm, count * 1.3)
                addScore(longTermArtists, artistNorm, count * 1.3)
            }
        }
        if (includeRecentInteractions) {
            interactions.searchSelectedArtistCounts.forEach { (artistNorm, count) ->
                if (count > 0 && canUseArtistForRegion(artistNorm)) {
                    addScore(recentArtists, artistNorm, count * weights.searchSignalWeight)
                }
            }
        }
        interactions.moreLikeThisTraitCounts.forEach { (traitKey, count) ->
            if (count <= 0) return@forEach
            val clean = traitKey.substringAfter(":", traitKey)
            when {
                traitKey.startsWith("genre:") -> addScore(genres, clean, count * 1.5)
                traitKey.startsWith("mood:") -> addScore(moods, clean.replaceFirstChar { it.uppercase() }, count * 1.5)
                traitKey.startsWith("lang:") -> addScore(languages, clean.replaceFirstChar { it.uppercase() }, count * 1.5)
                traitKey.startsWith("artist:") -> addScore(likedArtists, clean, count * 2.0)
            }
        }

        if (discoverLanguage != DiscoverMusicLanguage.ALL) {
            addScore(languages, discoverLanguage.label, 3.0)
        }

        // --- Signal F: Music Taste Onboarding (tapers gently as real listening grows) ---
        val onboardingActive = longTermResetAtMs <= 0L
        val onboardingAdaptationFactor = if (onboardingActive) 1.0 / (1.0 + meaningfulHistoryCount * 0.06) else 0.0
        val onboardingArtists = LinkedHashMap<String, Double>()
        val onboardingLikedTrackUrls = LinkedHashSet<String>()
        val onboardingPassedTrackUrls = LinkedHashSet<String>()
        val onboardingPassedArtistCounts = LinkedHashMap<String, Int>()

        if (onboardingActive) {
            musicTasteProfile.selectedArtists.forEachIndexed { idx, artist ->
                if (isValidArtistName(artist.name)) {
                    recordDisplayArtist(artist.name)?.let { normArtist ->
                        val positionWeight = (3.4 - (idx * 0.12).coerceAtMost(1.2)) * onboardingAdaptationFactor
                        addScore(onboardingArtists, normArtist, positionWeight)
                        addScore(longTermArtists, normArtist, positionWeight)
                    }
                    detectIndianLanguage(artist.name, artist.name)?.let { lang ->
                        addScore(languages, lang, 2.2 * onboardingAdaptationFactor)
                    }
                }
            }
            musicTasteProfile.selectedGenres.forEach { genre ->
                val normGenre = normalizeKey(genre)
                if (normGenre.isNotBlank()) {
                    addScore(genres, normGenre, 2.8 * onboardingAdaptationFactor)
                    addScore(longTermGenres, normGenre, 2.8 * onboardingAdaptationFactor)
                    MusicTasteCatalog.REGIONAL_GENRE_TO_LANGUAGE[normGenre]?.let { mappedLang ->
                        addScore(languages, mappedLang, 2.8 * onboardingAdaptationFactor)
                    }
                }
            }
            musicTasteProfile.likedDiscoveryTracks.forEach { track ->
                val urlKey = normalizeTrackUrl(track.contentUrl)
                if (urlKey.isNotBlank()) onboardingLikedTrackUrls.add(urlKey)
                if (isValidArtistName(track.artist)) {
                    recordDisplayArtist(track.artist)?.let { normArtist ->
                        addScore(onboardingArtists, normArtist, 2.0 * onboardingAdaptationFactor)
                    }
                }
                recordLanguageAndGenre(track.title, track.artist, track.album, "", weight = 1.6 * onboardingAdaptationFactor)
            }
            musicTasteProfile.passedDiscoveryTracks.forEach { track ->
                val urlKey = normalizeTrackUrl(track.contentUrl)
                if (urlKey.isNotBlank()) onboardingPassedTrackUrls.add(urlKey)
                val normArtist = normalizeKey(track.artist)
                if (normArtist.isNotBlank()) {
                    onboardingPassedArtistCounts[normArtist] = (onboardingPassedArtistCounts[normArtist] ?: 0) + 1
                }
            }
        }

        val hasPersonalizationSignals = allLiked.isNotEmpty() ||
            activeFollowedArtists.isNotEmpty() ||
            (longTermResetAtMs <= 0L && favouriteLocalArtists.isNotEmpty()) ||
            playlistTrackTotal > 0 ||
            meaningfulHistoryCount > 0 ||
            interactions.hasAnyPositiveSignals ||
            (onboardingActive && musicTasteProfile.hasAnyPreferences) ||
            sessionProfile.hasActiveSession

        // Combine weighted artist affinities to derive top seed queries (excluding blocked artists!)
        val allArtistKeys = (
            followedArtists.keys +
                likedArtists.keys +
                playlistArtists.keys +
                historyArtists.keys +
                recentArtists.keys +
                onboardingArtists.keys
            )
        val combinedArtistPriority = allArtistKeys.filter { it !in interactions.blockedArtistKeys }.associateWith { key ->
            val positive = (followedArtists[key] ?: 0.0) * weights.followedArtistWeight +
                (likedArtists[key] ?: 0.0) * weights.likedSongsSimilarityWeight +
                (playlistArtists[key] ?: 0.0) * weights.playlistSimilarityWeight +
                (historyArtists[key] ?: 0.0) * weights.listeningHistoryWeight +
                (recentArtists[key] ?: 0.0) * weights.recentListeningWeight +
                (onboardingArtists[key] ?: 0.0) * weights.onboardingArtistWeight
            val dislikeHits = interactions.dislikedArtistCounts[key] ?: 0
            val passedHits = onboardingPassedArtistCounts[key] ?: 0
            val repeatedSkipHits = (interactions.skippedArtistCounts[key] ?: 0)
                .takeIf { it >= weights.repeatedSkipThreshold } ?: 0
            val removedHits = interactions.playlistRemovedArtistCounts[key] ?: 0
            positive +
                (dislikeHits * weights.dislikeArtistPenalty) +
                (passedHits * weights.onboardingPassedArtistPenalty) +
                (repeatedSkipHits * weights.skipPenalty * 0.45) +
                (removedHits * weights.playlistRemovalPenalty)
        }.filterValues { it > 0.25 }

        val topArtistKeys = combinedArtistPriority.entries
            .sortedByDescending { it.value }
            .map { it.key }
        val topDisplayArtists = topArtistKeys.mapNotNull { displayArtistNames[it] }.take(6)

        val topLanguages = languages.entries.sortedByDescending { it.value }.map { it.key }
        val topGenres = genres.entries.sortedByDescending { it.value }.map { it.key }
        val topMoods = moods.entries.sortedByDescending { it.value }.map { it.key }

        val longTermProfile = LongTermTasteProfile(
            artistScores = longTermArtists,
            genreScores = longTermGenres,
            languageScores = longTermLanguages,
            moodScores = longTermMoods,
            albums = albums,
            displayArtistNames = displayArtistNames,
            meaningfulTrackCount = meaningfulHistoryCount + allLiked.size
        )

        val recentProfile = RecentTasteProfile(
            artistScores = recentArtists,
            genreScores = recentGenres,
            languageScores = recentLanguages,
            moodScores = recentMoods,
            searchKeywords = if (includeRecentInteractions) interactions.searchQueryKeywords.toSet() else emptySet(),
            displayArtistNames = displayArtistNames.filterKeys { it in recentArtists }
        )

        val distinctArtists = allArtistKeys.size
        val distinctStyles = (genres.keys + moods.keys + languages.keys).size
        val diversityPercent = if (!hasPersonalizationSignals) 0 else {
            ((distinctArtists * 8 + distinctStyles * 12).coerceIn(15, 98))
        }
        val styleDescriptors = buildList {
            topMoods.take(2).forEach { add(it) }
            topGenres.take(2).forEach { g ->
                add(g.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } })
            }
            if (isEmpty() && topLanguages.isNotEmpty()) add("${topLanguages.first()} melodies")
        }.distinct().take(4)

        val musicDna = MusicDnaSummary(
            topArtists = topDisplayArtists.take(5),
            topGenres = topGenres.take(5).map { g -> g.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } } },
            topLanguages = topLanguages.take(4),
            topMoods = topMoods.take(4),
            styleDescriptors = styleDescriptors,
            diversityPercent = diversityPercent
        )

        val seedQueries = buildSeedQueries(
            hasPersonalizationSignals = hasPersonalizationSignals,
            followedArtists = followedArtists.filterKeys { it !in interactions.blockedArtistKeys },
            playlistArtists = playlistArtists.filterKeys { it !in interactions.blockedArtistKeys },
            playlistNamesByArtist = playlistNamesByArtist,
            displayArtistNames = displayArtistNames,
            topArtistKeys = topArtistKeys,
            topLanguages = topLanguages,
            topGenres = topGenres,
            topMoods = if (sessionProfile.hasActiveSession && sessionProfile.dominantMoodLabel != null) {
                listOf(sessionProfile.dominantMoodLabel) + topMoods.filterNot { it == sessionProfile.dominantMoodLabel }
            } else {
                topMoods
            },
            countryCode = cleanCountry,
            languageCode = cleanLang,
            discoverLanguage = discoverLanguage
        )

        val summarySubtitle = when {
            !hasPersonalizationSignals -> COLD_START_MESSAGE
            topDisplayArtists.size >= 2 ->
                "Curated from ${topDisplayArtists[0]}, ${topDisplayArtists[1]} & your taste"
            topDisplayArtists.size == 1 ->
                "Personalized around ${topDisplayArtists[0]} & your listening"
            topMoods.isNotEmpty() ->
                "Because you enjoy ${topMoods.first().lowercase(Locale.ROOT)} music"
            topLanguages.isNotEmpty() ->
                "Personalized ${topLanguages.first()} & regional picks"
            topGenres.isNotEmpty() ->
                "Tuned for ${topGenres.first().replaceFirstChar { it.uppercase() }} lovers"
            else -> "Tuned to your likes, playlists & listening"
        }

        return SonoraUserTasteProfile(
            hasPersonalizationSignals = hasPersonalizationSignals,
            countryCode = cleanCountry,
            languageCode = cleanLang,
            discoverLanguage = discoverLanguage,
            strictIndiaOnly = enforceStrictIndia,
            followedArtistScores = followedArtists,
            likedArtistScores = likedArtists,
            playlistArtistScores = playlistArtists,
            historyArtistScores = historyArtists,
            recentArtistScores = recentArtists,
            preferredGenres = genres,
            preferredLanguages = languages,
            preferredAlbums = albums,
            preferredMoods = moods,
            playlistNamesByArtist = playlistNamesByArtist,
            likedTrackKeys = likedTrackKeys,
            familiarFavoriteKeys = familiarKeys,
            topDisplayArtists = topDisplayArtists,
            seedQueries = seedQueries,
            summarySubtitle = summarySubtitle,
            onboardingArtistScores = onboardingArtists,
            onboardingLikedTrackUrls = onboardingLikedTrackUrls,
            onboardingPassedTrackUrls = onboardingPassedTrackUrls,
            onboardingPassedArtistCounts = onboardingPassedArtistCounts,
            longTermProfile = longTermProfile,
            recentProfile = recentProfile,
            sessionProfile = sessionProfile,
            musicDna = musicDna,
            personalizationEnabled = true,
            personalizationPaused = privacySettings.paused,
            rediscoverArtistKeys = rediscoverArtistKeys,
            rediscoverTrackKeys = rediscoverTrackKeys,
            referenceFavoriteTracks = referenceFavoriteTracks
        )
    }

    private fun buildSeedQueries(
        hasPersonalizationSignals: Boolean,
        followedArtists: Map<String, Double>,
        playlistArtists: Map<String, Double>,
        playlistNamesByArtist: Map<String, String>,
        displayArtistNames: Map<String, String>,
        topArtistKeys: List<String>,
        topLanguages: List<String>,
        topGenres: List<String>,
        topMoods: List<String>,
        countryCode: String,
        languageCode: String,
        discoverLanguage: DiscoverMusicLanguage
    ): List<SonoraSeedQuery> {
        fun scoped(raw: String): String = RegionMusicEligibilityFilter.scopeRecommendationQuery(
            baseQuery = raw,
            countryCode = countryCode,
            discoverLanguage = discoverLanguage
        )

        val queries = mutableListOf<SonoraSeedQuery>()

        if (!hasPersonalizationSignals) {
            if (RegionMusicEligibilityFilter.isIndiaRegion(countryCode)) {
                val langHint = if (discoverLanguage != DiscoverMusicLanguage.ALL) {
                    discoverLanguage.searchKeyword
                } else {
                    OnlineRecommendationEngine.resolveLocaleMusicHint(countryCode, languageCode, discoverLanguage)
                        .ifBlank { "Indian Hindi Bollywood" }
                }
                queries += SonoraSeedQuery(
                    query = scoped("$langHint popular hit songs"),
                    reasonHint = "Discovery Pick",
                    priority = 3.0,
                    languageTag = discoverLanguage.takeIf { it != DiscoverMusicLanguage.ALL }?.label
                )
                queries += SonoraSeedQuery(
                    query = scoped("Indian indie acoustic melody new songs"),
                    reasonHint = "Fresh Indian Discovery",
                    priority = 2.4
                )
                queries += SonoraSeedQuery(
                    query = scoped("Indian regional hit songs Hindi Punjabi Tamil Telugu Odia"),
                    reasonHint = "Regional Discovery",
                    priority = 2.0
                )
            } else {
                queries += SonoraSeedQuery(
                    query = "top popular hit songs $countryCode",
                    reasonHint = "Discovery Pick",
                    priority = 3.0
                )
                queries += SonoraSeedQuery(
                    query = "fresh new music releases $countryCode",
                    reasonHint = "Fresh Discovery",
                    priority = 2.4
                )
            }
            return queries
        }

        // 1. Highest priority: Followed artist releases & similar artists
        val topFollowedKey = followedArtists.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .firstOrNull { it in topArtistKeys }
        if (topFollowedKey != null) {
            val artistName = displayArtistNames[topFollowedKey].orEmpty()
            if (artistName.isNotBlank()) {
                queries += SonoraSeedQuery(
                    query = scoped("$artistName latest popular songs"),
                    reasonHint = "Followed Artist",
                    priority = 5.0,
                    artistSeed = artistName
                )
                queries += SonoraSeedQuery(
                    query = scoped("artists similar to $artistName songs"),
                    reasonHint = "Similar to $artistName",
                    priority = 4.2,
                    artistSeed = artistName
                )
            }
        }

        // 2. Top liked / history / playlist artist discoveries
        topArtistKeys.filter { it != topFollowedKey }.take(2).forEachIndexed { idx, key ->
            val artistName = displayArtistNames[key].orEmpty()
            if (artistName.isNotBlank()) {
                val playlistName = playlistNamesByArtist[key]
                val reason = if (!playlistName.isNullOrBlank() && (playlistArtists[key] ?: 0.0) > 0.0) {
                    "Matches $playlistName"
                } else {
                    "Inspired by $artistName"
                }
                queries += SonoraSeedQuery(
                    query = scoped("$artistName best songs mix"),
                    reasonHint = reason,
                    priority = 3.8 - idx * 0.4,
                    artistSeed = artistName
                )
            }
        }

        // 3. Regional language & genre/mood preference seed
        val topLang = topLanguages.firstOrNull()
        val topMood = topMoods.firstOrNull()
        val topGenre = topGenres.firstOrNull()
        if (!topLang.isNullOrBlank()) {
            val moodPart = topMood?.lowercase(Locale.ROOT) ?: "hit"
            queries += SonoraSeedQuery(
                query = scoped("$topLang $moodPart songs"),
                reasonHint = "$topLang Picks",
                priority = 3.2,
                languageTag = topLang
            )
        } else if (!topGenre.isNullOrBlank() || !topMood.isNullOrBlank()) {
            val seedText = listOfNotNull(topMood, topGenre, "songs").joinToString(" ")
            queries += SonoraSeedQuery(
                query = scoped(seedText),
                reasonHint = topMood?.let { "$it Vibe" } ?: "For Your Taste",
                priority = 2.9
            )
        }

        return queries.distinctBy { normalizeKey(it.query) }
    }

    private data class ScoredCandidate(
        val item: RecommendedSongItem,
        val normArtist: String,
        val detectedMoods: Set<String>,
        val maxSimilarity: Double,
        val longTermAffinity: Double,
        val recentAffinity: Double,
        val sessionAffinity: Double,
        val followedScore: Double,
        val isRediscover: Boolean,
        val verifiedReleaseYear: Int?
    )

    private fun scoreCandidatePool(
        candidates: List<OnlineTrack>,
        profile: SonoraUserTasteProfile,
        interactions: UserMusicInteractionSignal,
        unavailableTrackUrls: Set<String>,
        weights: SonoraRecommendWeights,
        refreshGeneration: Int,
        audioFeaturesByUrl: Map<String, AudioFeatureMetadata>
    ): List<ScoredCandidate> {
        if (candidates.isEmpty()) return emptyList()

        val normalizedUnavailable = unavailableTrackUrls.map { normalizeTrackUrl(it) }.toSet()
        val normalizedDislikedUrls = (
            interactions.dislikedTrackUrls.map { normalizeTrackUrl(it) } +
                interactions.notInterestedTrackUrls.map { normalizeTrackUrl(it) } +
                profile.onboardingPassedTrackUrls
            ).toSet()
        val excludedTrackIds = interactions.dislikedTrackIds + interactions.notInterestedTrackIds
        val recentlyShownSet = interactions.recentlyShownTrackUrls.map { normalizeTrackUrl(it) }.toSet()
        val blockedArtists = interactions.blockedArtistKeys
        val moreLikeUrls = interactions.moreLikeThisTrackUrls.map { normalizeTrackUrl(it) }.toSet()
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        // 1. Validate playable metadata & exclude unavailable / explicitly blocked / disliked / not interested
        val validCandidates = candidates.filter { track ->
            if (!isCandidateMetadataPlayable(track)) return@filter false
            val normUrl = normalizeTrackUrl(track.contentUrl)
            if (normUrl in normalizedUnavailable) return@filter false
            if (track.stableId in excludedTrackIds || normUrl in normalizedDislikedUrls) return@filter false
            val normArtist = normalizeKey(track.artist)
            if (normArtist.isNotBlank() && normArtist in blockedArtists) return@filter false
            true
        }

        // 2. Deduplicate by stableId, canonical URL, and title|artist
        val seenUrls = HashSet<String>()
        val seenIds = HashSet<Long>()
        val seenTitleArtist = HashSet<String>()
        val deduped = mutableListOf<OnlineTrack>()
        for (track in validCandidates) {
            val normUrl = normalizeTrackUrl(track.contentUrl)
            val titleArtistKey = buildTrackIdentityKey(track.title, track.artist)
            if (normUrl in seenUrls || track.stableId in seenIds || titleArtistKey in seenTitleArtist) {
                continue
            }
            seenUrls.add(normUrl)
            seenIds.add(track.stableId)
            seenTitleArtist.add(titleArtistKey)
            deduped.add(track)
        }

        // 3. Enforce strict India region eligibility
        val regionEligible = if (profile.strictIndiaOnly) {
            RegionMusicEligibilityFilter.filterTracksForRegion(deduped, profile.countryCode)
        } else {
            deduped
        }
        if (regionEligible.isEmpty()) return emptyList()

        // Non-personalized clean discovery ranking when personalization is disabled
        if (!profile.personalizationEnabled) {
            return regionEligible.map { track ->
                val detectedLang = detectIndianLanguage(track.title, track.artist, track.album)
                val normUrl = normalizeTrackUrl(track.contentUrl)
                val verifiedYear = extractVerifiedReleaseYear(track.title, track.album)
                val baseScore = (if (!track.artworkUrl.isNullOrBlank()) 0.4 else 0.0) +
                    (if (track.durationMs in 90_000L..420_000L) 0.4 else 0.0) +
                    (if (track.viewCount > 10_000L) (ln(track.viewCount.toDouble()) / 30.0).coerceAtMost(weights.popularityCapBonus) else 0.0) +
                    (if (refreshGeneration > 0) (abs((normUrl + "#" + refreshGeneration).hashCode() % 1000) / 1000.0 - 0.5) * 0.9 else 0.0) +
                    (if (normUrl in recentlyShownSet) weights.previouslyShownPenalty * 0.5 else 0.0)
                ScoredCandidate(
                    item = RecommendedSongItem(
                        track = track,
                        score = baseScore,
                        reasonLabel = if (!detectedLang.isNullOrBlank()) "$detectedLang Discovery" else "Discovery Pick",
                        isFamiliarFavorite = false,
                        detectedLanguage = detectedLang
                    ),
                    normArtist = normalizeKey(track.artist),
                    detectedMoods = detectMoods("${track.title} ${track.album}"),
                    maxSimilarity = 0.0,
                    longTermAffinity = 0.0,
                    recentAffinity = 0.0,
                    sessionAffinity = 0.0,
                    followedScore = 0.0,
                    isRediscover = false,
                    verifiedReleaseYear = verifiedYear
                )
            }.sortedByDescending { it.item.score }
        }

        // 4. Multi-factor hybrid weighted scoring
        val maxFollowed = profile.followedArtistScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxLiked = profile.likedArtistScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxPlaylist = profile.playlistArtistScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxHistory = profile.historyArtistScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxRecent = profile.recentArtistScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxLang = profile.preferredLanguages.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxGenre = profile.preferredGenres.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxLongTerm = profile.longTermProfile.artistScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxOnboardingArtist = profile.onboardingArtistScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxSessionMood = profile.sessionProfile.moodScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxSessionLang = profile.sessionProfile.languageScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0

        return regionEligible.map { track ->
            val normArtist = normalizeKey(track.artist)
            val normAlbum = normalizeKey(track.album)
            val normUrl = normalizeTrackUrl(track.contentUrl)
            val titleArtistKey = buildTrackIdentityKey(track.title, track.artist)
            val detectedLang = detectIndianLanguage(track.title, track.artist, track.album)
            val trackText = normalizeKey("${track.title} ${track.album} ${track.artist}")
            val detectedMoods = detectMoods(trackText)
            val verifiedYear = extractVerifiedReleaseYear(track.title, track.album)

            val isAlreadyLiked = track.isFavorite ||
                normUrl in profile.likedTrackKeys ||
                titleArtistKey in profile.likedTrackKeys
            val isFamiliar = isAlreadyLiked ||
                normUrl in profile.familiarFavoriteKeys ||
                titleArtistKey in profile.familiarFavoriteKeys
            val isRediscover = normUrl in profile.rediscoverTrackKeys ||
                titleArtistKey in profile.rediscoverTrackKeys ||
                (normArtist in profile.rediscoverArtistKeys && !isAlreadyLiked)

            val followedScore = ((profile.followedArtistScores[normArtist] ?: 0.0) / maxFollowed) *
                weights.followedArtistWeight
            val likedArtistSim = ((profile.likedArtistScores[normArtist] ?: 0.0) / maxLiked) *
                weights.likedSongsSimilarityWeight
            val albumSim = if (normAlbum.isNotBlank() && normAlbum in profile.preferredAlbums) {
                0.75 * weights.likedSongsSimilarityWeight
            } else {
                0.0
            }
            val playlistSim = ((profile.playlistArtistScores[normArtist] ?: 0.0) / maxPlaylist) *
                weights.playlistSimilarityWeight
            val historyScore = ((profile.historyArtistScores[normArtist] ?: 0.0) / maxHistory) *
                weights.listeningHistoryWeight
            val recentScore = ((profile.recentArtistScores[normArtist] ?: 0.0) / maxRecent) *
                weights.recentListeningWeight

            // Layered Long-Term & Recent similarities
            val longTermAffinity = ((profile.longTermProfile.artistScores[normArtist] ?: 0.0) / maxLongTerm) *
                weights.longTermSimilarityWeight * 0.45
            val recentKeywordHit = profile.recentProfile.searchKeywords.any { kw -> containsTokenOrPhrase(trackText, kw) }
            val recentAffinity = recentScore + if (recentKeywordHit) weights.searchSignalWeight else 0.0

            // Ephemeral Session mood/language affinity (never alters long-term profile)
            var sessionAffinity = 0.0
            if (profile.sessionProfile.hasActiveSession) {
                val sessMoodMatch = detectedMoods.mapNotNull { profile.sessionProfile.moodScores[it] }.maxOrNull() ?: 0.0
                if (sessMoodMatch > 0.0) {
                    sessionAffinity += (sessMoodMatch / maxSessionMood) * weights.sessionMoodWeight
                }
                if (detectedLang != null) {
                    val sessLang = profile.sessionProfile.languageScores[detectedLang] ?: 0.0
                    if (sessLang > 0.0) {
                        sessionAffinity += (sessLang / maxSessionLang) * (weights.sessionMoodWeight * 0.55)
                    }
                }
            }

            // Multi-characteristic similarity to favourite reference tracks (no fabricated features)
            val candFeatures = audioFeaturesByUrl[normUrl]
            val maxSimilarity = profile.referenceFavoriteTracks
                .filterNot { normalizeTrackUrl(it.contentUrl) == normUrl }
                .maxOfOrNull { ref ->
                    computeTrackSimilarity(
                        candidate = track,
                        reference = ref,
                        candidateFeatures = candFeatures,
                        referenceFeatures = audioFeaturesByUrl[normalizeTrackUrl(ref.contentUrl)]
                    )
                } ?: 0.0
            val trackSimilarityScore = maxSimilarity * weights.trackSimilarityWeight

            val langScore = if (detectedLang != null && detectedLang in profile.preferredLanguages) {
                ((profile.preferredLanguages[detectedLang] ?: 0.0) / maxLang) * weights.genreAndLanguageWeight
            } else if (profile.discoverLanguage != DiscoverMusicLanguage.ALL &&
                detectedLang.equals(profile.discoverLanguage.label, ignoreCase = true)
            ) {
                weights.genreAndLanguageWeight
            } else {
                0.0
            }

            val genreMatch = profile.preferredGenres.entries
                .firstOrNull { (g, _) -> containsTokenOrPhrase(trackText, g) }
                ?.let { (_, v) -> (v / maxGenre) * (weights.genreAndLanguageWeight * 0.7) }
                ?: 0.0
            val moodMatch = detectedMoods
                .mapNotNull { profile.preferredMoods[it] }
                .maxOrNull()
                ?.let { (it / 3.0).coerceAtMost(1.0) * (weights.genreAndLanguageWeight * 0.5) }
                ?: 0.0

            // Freshness & availability quality (popularity capped so it never dominates alone!)
            var freshnessQuality = 0.0
            if (!track.artworkUrl.isNullOrBlank()) freshnessQuality += 0.35
            if (track.durationMs in 90_000L..420_000L) freshnessQuality += 0.35
            if (track.viewCount > 10_000L) {
                freshnessQuality += (ln(track.viewCount.toDouble()) / 30.0).coerceAtMost(weights.popularityCapBonus)
            }
            if (verifiedYear != null && verifiedYear >= currentYear - 1) {
                freshnessQuality += 0.25
            }
            val freshnessScore = freshnessQuality * weights.freshnessAndAvailabilityWeight

            // Discovery bonus for unfamiliar artists matching taste
            val isUnfamiliarArtist = normArtist !in profile.followedArtistScores &&
                normArtist !in profile.likedArtistScores &&
                normArtist !in profile.historyArtistScores
            val discoveryBonus = if (isUnfamiliarArtist && (langScore > 0.0 || moodMatch > 0.0 || maxSimilarity > 0.35)) {
                weights.discoveryValueWeight * 0.65
            } else {
                0.0
            }

            // Interaction adjustments (fair skip handling + strong explicit feedback!)
            var interactionScore = 0.0
            val playNextArtistHits = interactions.playNextArtistCounts[normArtist] ?: 0
            if (playNextArtistHits > 0) {
                interactionScore += (playNextArtistHits.coerceAtMost(4) * 0.45) * weights.positiveInteractionBoost
            }
            val repeatedArtistHits = interactions.repeatedArtistCounts[normArtist] ?: 0
            if (repeatedArtistHits > 0) {
                interactionScore += (repeatedArtistHits.coerceAtMost(4) * 0.4) * weights.positiveInteractionBoost
            }
            val searchArtistHits = interactions.searchSelectedArtistCounts[normArtist] ?: 0
            if (searchArtistHits > 0) {
                interactionScore += (searchArtistHits.coerceAtMost(4) * 0.35) * weights.searchSignalWeight
            }

            // Single skip != dislike! Only repeated skips apply meaningful penalty.
            val trackSkips = interactions.skippedTrackCounts[track.stableId] ?: 0
            val artistSkips = interactions.skippedArtistCounts[normArtist] ?: 0
            if (trackSkips == 1) {
                interactionScore += weights.ordinarySingleSkipPenalty
            } else if (trackSkips >= weights.repeatedSkipThreshold) {
                interactionScore += (trackSkips - 1).coerceAtMost(4) * weights.skipPenalty
            }
            if (artistSkips >= weights.repeatedSkipThreshold) {
                interactionScore += (artistSkips - 1).coerceAtMost(4) * (weights.skipPenalty * 0.45)
            }

            val removedArtistHits = interactions.playlistRemovedArtistCounts[normArtist] ?: 0
            if (removedArtistHits > 0) {
                interactionScore += removedArtistHits.coerceAtMost(3) * weights.playlistRemovalPenalty
            }
            if (normUrl in interactions.playlistRemovedTrackUrls) {
                interactionScore += weights.playlistRemovalPenalty
            }

            val dislikedArtistHits = interactions.dislikedArtistCounts[normArtist] ?: 0
            if (dislikedArtistHits > 0) {
                interactionScore += dislikedArtistHits.coerceAtMost(3) * weights.dislikeArtistPenalty
            }

            // Reversible "More Like This" & "Less Like This" trait adjustments
            if (normUrl in moreLikeUrls) interactionScore += weights.moreLikeThisBoost
            if ((interactions.moreLikeThisTraitCounts["artist:$normArtist"] ?: 0) > 0) {
                interactionScore += weights.moreLikeThisBoost * 0.85
            }
            if (detectedLang != null && (interactions.moreLikeThisTraitCounts["lang:${detectedLang.lowercase(Locale.ROOT)}"] ?: 0) > 0) {
                interactionScore += weights.moreLikeThisBoost * 0.45
            }
            if (detectedMoods.any { (interactions.moreLikeThisTraitCounts["mood:${it.lowercase(Locale.ROOT)}"] ?: 0) > 0 }) {
                interactionScore += weights.moreLikeThisBoost * 0.55
            }

            if ((interactions.lessLikeThisTraitCounts["artist:$normArtist"] ?: 0) > 0) {
                interactionScore += weights.lessLikeThisPenalty
            }
            if (detectedLang != null && (interactions.lessLikeThisTraitCounts["lang:${detectedLang.lowercase(Locale.ROOT)}"] ?: 0) > 0) {
                interactionScore += weights.lessLikeThisPenalty * 0.55
            }
            if (detectedMoods.any { (interactions.lessLikeThisTraitCounts["mood:${it.lowercase(Locale.ROOT)}"] ?: 0) > 0 }) {
                interactionScore += weights.lessLikeThisPenalty * 0.65
            }

            val alreadyLikedAdj = if (isAlreadyLiked) weights.alreadyLikedPenalty else 0.0
            val repeatShownAdj = if (normUrl in recentlyShownSet) weights.previouslyShownPenalty else 0.0

            val rotationJitter = if (refreshGeneration > 0) {
                val hash = abs((normUrl + "#" + refreshGeneration).hashCode() % 1000) / 1000.0
                (hash - 0.5) * 1.15
            } else {
                0.0
            }

            val onboardingArtistScore = ((profile.onboardingArtistScores[normArtist] ?: 0.0) / maxOnboardingArtist) *
                weights.onboardingArtistWeight
            val onboardingLikedBoost = if (normUrl in profile.onboardingLikedTrackUrls) {
                weights.onboardingLikedTrackBoost
            } else {
                0.0
            }
            val onboardingPassedHits = profile.onboardingPassedArtistCounts[normArtist] ?: 0
            if (onboardingPassedHits > 0) {
                interactionScore += onboardingPassedHits.coerceAtMost(3) * weights.onboardingPassedArtistPenalty
            }

            val totalScore = followedScore + likedArtistSim + albumSim + playlistSim +
                historyScore + recentAffinity + longTermAffinity + sessionAffinity +
                trackSimilarityScore + langScore + genreMatch + moodMatch +
                onboardingArtistScore + onboardingLikedBoost + discoveryBonus +
                freshnessScore + interactionScore + alreadyLikedAdj + repeatShownAdj + rotationJitter

            val reasonLabel = resolveReasonLabel(
                profile = profile,
                normArtist = normArtist,
                displayArtist = track.artist,
                followedScore = followedScore,
                likedScore = likedArtistSim + albumSim + onboardingArtistScore,
                playlistScore = playlistSim,
                historyScore = historyScore + recentScore,
                sessionAffinity = sessionAffinity,
                detectedMood = detectedMoods.firstOrNull { it in profile.preferredMoods },
                detectedLang = detectedLang,
                isFamiliar = isFamiliar,
                isUnfamiliar = isUnfamiliarArtist
            )

            ScoredCandidate(
                item = RecommendedSongItem(
                    track = track,
                    score = totalScore,
                    reasonLabel = reasonLabel,
                    isFamiliarFavorite = isFamiliar,
                    detectedLanguage = detectedLang
                ),
                normArtist = normArtist,
                detectedMoods = detectedMoods,
                maxSimilarity = maxSimilarity,
                longTermAffinity = longTermAffinity + followedScore + likedArtistSim,
                recentAffinity = recentAffinity,
                sessionAffinity = sessionAffinity,
                followedScore = followedScore,
                isRediscover = isRediscover,
                verifiedReleaseYear = verifiedYear
            )
        }.sortedByDescending { it.item.score }
    }

    /**
     * Ranks real candidate [OnlineTrack]s using configurable weighted scoring, strict region
     * filtering, deduplication, artist diversity caps, familiar/discovery mixing, and refresh rotation.
     */
    fun rankRecommendations(
        candidates: List<OnlineTrack>,
        profile: SonoraUserTasteProfile,
        interactions: UserMusicInteractionSignal = UserMusicInteractionSignal(),
        unavailableTrackUrls: Set<String> = emptySet(),
        weights: SonoraRecommendWeights = SonoraRecommendWeights(),
        refreshGeneration: Int = 0,
        audioFeaturesByUrl: Map<String, AudioFeatureMetadata> = emptyMap()
    ): List<RecommendedSongItem> {
        val scored = scoreCandidatePool(
            candidates = candidates,
            profile = profile,
            interactions = interactions,
            unavailableTrackUrls = unavailableTrackUrls,
            weights = weights,
            refreshGeneration = refreshGeneration,
            audioFeaturesByUrl = audioFeaturesByUrl
        ).map { it.item }

        return selectDiverseItems(
            scored = scored,
            target = weights.targetCount.coerceAtLeast(1),
            maxPerArtist = weights.maxTracksPerArtist.coerceAtLeast(1),
            familiarRatio = weights.familiarFavoriteRatio
        )
    }

    /**
     * Generates all distinct categorized recommendation shelves with cross-section
     * deduplication, privacy-safe explanations, and strict region eligibility.
     */
    fun rankCategorizedRecommendations(
        candidates: List<OnlineTrack>,
        profile: SonoraUserTasteProfile,
        interactions: UserMusicInteractionSignal = UserMusicInteractionSignal(),
        unavailableTrackUrls: Set<String> = emptySet(),
        weights: SonoraRecommendWeights = SonoraRecommendWeights(),
        refreshGeneration: Int = 0,
        audioFeaturesByUrl: Map<String, AudioFeatureMetadata> = emptyMap(),
        sectionLimit: Int = 10
    ): Pair<List<RecommendedSongItem>, List<CategorizedRecommendationSection>> {
        val scoredPool = scoreCandidatePool(
            candidates = candidates,
            profile = profile,
            interactions = interactions,
            unavailableTrackUrls = unavailableTrackUrls,
            weights = weights,
            refreshGeneration = refreshGeneration,
            audioFeaturesByUrl = audioFeaturesByUrl
        )
        if (scoredPool.isEmpty()) return emptyList<RecommendedSongItem>() to emptyList()

        val madeForYou = selectDiverseItems(
            scored = scoredPool.map { it.item.copy(category = RecommendationCategory.MADE_FOR_YOU) },
            target = weights.targetCount.coerceAtLeast(1),
            maxPerArtist = weights.maxTracksPerArtist.coerceAtLeast(1),
            familiarRatio = weights.familiarFavoriteRatio
        )

        val usedAcrossSections = HashSet<String>()
        fun pickUnique(
            category: RecommendationCategory,
            title: String,
            subtitle: String,
            items: List<ScoredCandidate>,
            reasonOverride: (ScoredCandidate) -> String = { it.item.reasonLabel },
            maxPerArtist: Int = 2,
            allowFallbackReuse: Boolean = false
        ): CategorizedRecommendationSection? {
            val fresh = items.filter { normalizeTrackUrl(it.item.track.contentUrl) !in usedAcrossSections }
            val pool = if (fresh.size >= 2 || !allowFallbackReuse) fresh else items
            val picked = selectDiverseItems(
                scored = pool.map { sc ->
                    sc.item.copy(
                        reasonLabel = reasonOverride(sc),
                        category = category
                    )
                },
                target = sectionLimit,
                maxPerArtist = maxPerArtist,
                familiarRatio = 0.5
            )
            if (picked.isEmpty()) return null
            picked.forEach { usedAcrossSections.add(normalizeTrackUrl(it.track.contentUrl)) }
            return CategorizedRecommendationSection(
                category = category,
                title = title,
                subtitle = subtitle,
                items = picked
            )
        }

        val sections = mutableListOf<CategorizedRecommendationSection>()
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        // 1. Made for You (reserve top items so other shelves stay fresh!)
        madeForYou.forEach { usedAcrossSections.add(normalizeTrackUrl(it.track.contentUrl)) }
        sections += CategorizedRecommendationSection(
            category = RecommendationCategory.MADE_FOR_YOU,
            title = RecommendationCategory.MADE_FOR_YOU.defaultTitle,
            subtitle = if (profile.personalizationEnabled) {
                profile.summarySubtitle
            } else {
                "Regional discovery picks with personalization turned off"
            },
            items = madeForYou
        )

        if (!profile.personalizationEnabled || !profile.hasPersonalizationSignals) {
            // Even in non-personalized / cold-start mode, provide clean discovery shelves
            val hidden = scoredPool.filter { it.item.track.viewCount in 1L..500_000L }
                .sortedByDescending { it.item.score }
            pickUnique(
                category = RecommendationCategory.HIDDEN_GEMS,
                title = RecommendationCategory.HIDDEN_GEMS.defaultTitle,
                subtitle = "Less familiar songs worth exploring",
                items = hidden,
                reasonOverride = { "Hidden Gem" }
            )?.let { sections += it }

            val verifiedNew = scoredPool.filter { (it.verifiedReleaseYear ?: 0) >= currentYear - 1 }
                .sortedByDescending { it.verifiedReleaseYear ?: 0 }
            pickUnique(
                category = RecommendationCategory.NEW_RELEASES,
                title = RecommendationCategory.NEW_RELEASES.defaultTitle,
                subtitle = "Verified recent releases",
                items = verifiedNew,
                reasonOverride = { sc -> "Released ${sc.verifiedReleaseYear}" }
            )?.let { sections += it }

            return madeForYou to sections
        }

        // 2. Your Current Mood (ephemeral listening session only!)
        if (profile.sessionProfile.hasActiveSession) {
            val moodLabel = profile.sessionProfile.dominantMoodLabel ?: profile.sessionProfile.dominantStyleLabel
            val moodCandidates = scoredPool.filter { it.sessionAffinity > 0.0 }
                .sortedByDescending { it.sessionAffinity }
            if (moodCandidates.isNotEmpty() && !moodLabel.isNullOrBlank()) {
                pickUnique(
                    category = RecommendationCategory.CURRENT_MOOD,
                    title = RecommendationCategory.CURRENT_MOOD.defaultTitle,
                    subtitle = "Adapted to your current $moodLabel session",
                    items = moodCandidates,
                    reasonOverride = { "Matches your session" },
                    allowFallbackReuse = true
                )?.let { sections += it }
            }
        }

        // 3. Your Music DNA
        val dnaCandidates = scoredPool.filter {
            it.longTermAffinity > 0.25 ||
                (it.item.detectedLanguage != null && it.item.detectedLanguage in profile.preferredLanguages)
        }.sortedByDescending { it.longTermAffinity + it.item.score * 0.4 }
        pickUnique(
            category = RecommendationCategory.YOUR_MUSIC_DNA,
            title = RecommendationCategory.YOUR_MUSIC_DNA.defaultTitle,
            subtitle = if (profile.musicDna.styleDescriptors.isNotEmpty()) {
                profile.musicDna.styleDescriptors.joinToString(" • ")
            } else {
                RecommendationCategory.YOUR_MUSIC_DNA.defaultSubtitle
            },
            items = dnaCandidates,
            reasonOverride = { sc ->
                sc.item.detectedLanguage?.let { "Core $it taste" } ?: "Matches Your DNA"
            },
            allowFallbackReuse = true
        )?.let { sections += it }

        // 4. More Like Your Favourites
        val simCandidates = scoredPool.filter { it.maxSimilarity >= 0.30 }
            .sortedByDescending { it.maxSimilarity }
        pickUnique(
            category = RecommendationCategory.MORE_LIKE_FAVOURITES,
            title = RecommendationCategory.MORE_LIKE_FAVOURITES.defaultTitle,
            subtitle = RecommendationCategory.MORE_LIKE_FAVOURITES.defaultSubtitle,
            items = simCandidates,
            reasonOverride = { sc ->
                val mood = sc.detectedMoods.firstOrNull { it in profile.preferredMoods }
                if (mood != null) "Because you enjoy ${mood.lowercase(Locale.ROOT)} music"
                else "Similar to your favourites"
            },
            allowFallbackReuse = true
        )?.let { sections += it }

        // 5. Your Favourite Artists
        val favArtistsCandidates = scoredPool.filter {
            it.followedScore > 0.0 ||
                it.normArtist in profile.likedArtistScores ||
                it.normArtist in profile.historyArtistScores
        }.sortedByDescending { it.followedScore * 2.0 + it.longTermAffinity }
        pickUnique(
            category = RecommendationCategory.FAVOURITE_ARTISTS,
            title = RecommendationCategory.FAVOURITE_ARTISTS.defaultTitle,
            subtitle = RecommendationCategory.FAVOURITE_ARTISTS.defaultSubtitle,
            items = favArtistsCandidates,
            reasonOverride = { sc ->
                if (sc.followedScore > 0.0) "Followed Artist" else "Artist you enjoy"
            },
            maxPerArtist = 2,
            allowFallbackReuse = true
        )?.let { sections += it }

        // 6. Rediscover (previously enjoyed, not played recently)
        val rediscoverCandidates = scoredPool.filter { it.isRediscover }
            .sortedByDescending { it.longTermAffinity }
        pickUnique(
            category = RecommendationCategory.REDISCOVER,
            title = RecommendationCategory.REDISCOVER.defaultTitle,
            subtitle = RecommendationCategory.REDISCOVER.defaultSubtitle,
            items = rediscoverCandidates,
            reasonOverride = { "Worth another listen" },
            allowFallbackReuse = true
        )?.let { sections += it }

        // 7. Your Next Discovery (new artists matching taste)
        val knownArtists = profile.followedArtistScores.keys +
            profile.likedArtistScores.keys +
            profile.historyArtistScores.keys
        val nextDiscovery = scoredPool.filter {
            it.normArtist !in knownArtists &&
                (it.maxSimilarity >= 0.25 ||
                    (it.item.detectedLanguage != null && it.item.detectedLanguage in profile.preferredLanguages) ||
                    it.detectedMoods.any { m -> m in profile.preferredMoods })
        }.sortedByDescending { it.item.score }
        pickUnique(
            category = RecommendationCategory.NEXT_DISCOVERY,
            title = RecommendationCategory.NEXT_DISCOVERY.defaultTitle,
            subtitle = RecommendationCategory.NEXT_DISCOVERY.defaultSubtitle,
            items = nextDiscovery,
            reasonOverride = { "New for you" },
            maxPerArtist = 1
        )?.let { sections += it }

        // 8. Beyond Your Taste (outside familiar artists & genres, still India-eligible when enabled)
        val familiarMoods = profile.preferredMoods.keys
        val familiarLangs = profile.preferredLanguages.keys
        val beyondTaste = scoredPool.filter {
            it.normArtist !in knownArtists &&
                (it.detectedMoods.none { m -> m in familiarMoods } ||
                    (it.item.detectedLanguage != null && it.item.detectedLanguage !in familiarLangs))
        }.sortedByDescending { it.item.score }
        pickUnique(
            category = RecommendationCategory.BEYOND_YOUR_TASTE,
            title = RecommendationCategory.BEYOND_YOUR_TASTE.defaultTitle,
            subtitle = RecommendationCategory.BEYOND_YOUR_TASTE.defaultSubtitle,
            items = beyondTaste,
            reasonOverride = { sc ->
                sc.item.detectedLanguage?.let { "Explore $it" } ?: "Explore something new"
            },
            maxPerArtist = 1
        )?.let { sections += it }

        // 9. Hidden Gems (less mainstream tracks matching taste; prefers unused tracks first)
        val hiddenGems = scoredPool.filter {
            it.item.track.viewCount in 1L..500_000L &&
                (it.maxSimilarity >= 0.20 ||
                    it.normArtist !in knownArtists)
        }.sortedByDescending { it.item.score }
        pickUnique(
            category = RecommendationCategory.HIDDEN_GEMS,
            title = RecommendationCategory.HIDDEN_GEMS.defaultTitle,
            subtitle = RecommendationCategory.HIDDEN_GEMS.defaultSubtitle,
            items = hiddenGems,
            reasonOverride = { "Hidden Gem" },
            maxPerArtist = 1,
            allowFallbackReuse = true
        )?.let { sections += it }

        // 10. New Releases (ONLY when verified release year/date info is genuinely present)
        val newReleases = scoredPool.filter { (it.verifiedReleaseYear ?: 0) >= currentYear - 1 }
            .sortedWith(
                compareByDescending<ScoredCandidate> { it.verifiedReleaseYear ?: 0 }
                    .thenByDescending { it.item.score }
            )
        pickUnique(
            category = RecommendationCategory.NEW_RELEASES,
            title = RecommendationCategory.NEW_RELEASES.defaultTitle,
            subtitle = RecommendationCategory.NEW_RELEASES.defaultSubtitle,
            items = newReleases,
            reasonOverride = { sc -> "Released ${sc.verifiedReleaseYear}" },
            allowFallbackReuse = true
        )?.let { sections += it }

        return madeForYou to sections
    }

    private fun selectDiverseItems(
        scored: List<RecommendedSongItem>,
        target: Int,
        maxPerArtist: Int,
        familiarRatio: Double
    ): List<RecommendedSongItem> {
        val maxFamiliar = (target * familiarRatio).toInt().coerceAtLeast(1)
        val selected = mutableListOf<RecommendedSongItem>()
        val artistCounts = HashMap<String, Int>()
        var familiarCount = 0

        fun tryAdd(item: RecommendedSongItem, allowOverFamiliar: Boolean): Boolean {
            if (selected.size >= target) return false
            val artistKey = normalizeKey(item.track.artist).ifBlank { "unknown_${item.track.stableId}" }
            val currentArtistCount = artistCounts[artistKey] ?: 0
            if (currentArtistCount >= maxPerArtist) return false
            if (item.isFamiliarFavorite && !allowOverFamiliar && familiarCount >= maxFamiliar) return false
            selected.add(item)
            artistCounts[artistKey] = currentArtistCount + 1
            if (item.isFamiliarFavorite) familiarCount++
            return true
        }

        for (item in scored) {
            if (selected.size >= target) break
            tryAdd(item, allowOverFamiliar = false)
        }

        if (selected.size < target) {
            val selectedIds = selected.map { it.track.stableId }.toHashSet()
            for (item in scored) {
                if (selected.size >= target) break
                if (item.track.stableId in selectedIds) continue
                if (tryAdd(item, allowOverFamiliar = true)) {
                    selectedIds.add(item.track.stableId)
                }
            }
        }

        return selected
    }

    private fun resolveReasonLabel(
        profile: SonoraUserTasteProfile,
        normArtist: String,
        displayArtist: String,
        followedScore: Double,
        likedScore: Double,
        playlistScore: Double,
        historyScore: Double,
        sessionAffinity: Double,
        detectedMood: String?,
        detectedLang: String?,
        isFamiliar: Boolean,
        isUnfamiliar: Boolean
    ): String {
        if (!profile.hasPersonalizationSignals) {
            return if (!detectedLang.isNullOrBlank()) "$detectedLang Discovery" else "Discovery Pick"
        }
        val playlistName = profile.playlistNamesByArtist[normArtist]
        return when {
            followedScore >= 1.0 -> "Followed Artist"
            sessionAffinity >= 1.2 -> "Matches your session"
            likedScore >= 0.9 && !isFamiliar -> "Similar to Liked"
            playlistScore >= 0.8 && !playlistName.isNullOrBlank() -> "Fits $playlistName"
            playlistScore >= 0.8 -> "Playlist Match"
            historyScore >= 0.9 && isFamiliar -> "Favorite Replay"
            !detectedMood.isNullOrBlank() -> "Because you enjoy ${detectedMood.lowercase(Locale.ROOT)}"
            historyScore >= 0.9 -> "Based on History"
            !detectedLang.isNullOrBlank() && detectedLang in profile.preferredLanguages -> "$detectedLang Pick"
            isUnfamiliar && !detectedLang.isNullOrBlank() -> "$detectedLang Discovery"
            displayArtist.isNotBlank() -> "Picked for You"
            else -> "Fresh Discovery"
        }
    }
}
