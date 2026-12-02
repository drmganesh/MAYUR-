package domain.movies

import java.time.LocalDate
import java.time.ZoneId

/**
 * Canonical timezone for all Indian theatrical movie release calculations.
 * Independent of the user's device timezone or physical location (zero GPS/location access).
 */
val INDIA_MOVIE_TIME_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

/**
 * Lifecycle state of an Indian theatrical movie release event calculated in [INDIA_MOVIE_TIME_ZONE].
 */
enum class MovieEventLifecycle(val displayLabel: String) {
    UPCOMING("Upcoming"),
    RELEASE_DAY_ACTIVE("Active Today"),
    EXPIRED("Expired")
}

/**
 * Official TMDB release_type codes documented at:
 * https://developer.themoviedb.org/reference/movie-release-dates
 *
 * Only types 2 (Theatrical limited) and 3 (Theatrical) qualify as Indian theatrical releases.
 */
object TmdbReleaseType {
    const val PREMIERE = 1
    const val THEATRICAL_LIMITED = 2
    const val THEATRICAL = 3
    const val DIGITAL = 4
    const val PHYSICAL = 5
    const val TV = 6

    fun isIndianTheatrical(type: Int): Boolean =
        type == THEATRICAL_LIMITED || type == THEATRICAL

    fun labelFor(type: Int): String = when (type) {
        THEATRICAL -> "Theatrical"
        THEATRICAL_LIMITED -> "Theatrical (Limited)"
        PREMIERE -> "Premiere"
        DIGITAL -> "Digital"
        PHYSICAL -> "Physical"
        TV -> "TV"
        else -> "Unknown"
    }
}

/**
 * Distinct full-screen background atmospheric styles used by individual [MovieAmbientProfile]s.
 */
enum class MovieAtmosphereStyle {
    COSMIC_NEBULA,
    CELESTIAL_TEMPLE_AURA,
    KINETIC_EMBER_STORM,
    ENCHANTED_MYTHIC_MIST,
    SOLAR_CHRONO_HORIZON,
    CRIMSON_WARFARE_HAZE,
    MONSOON_NOIR_NEON,
    GOLDEN_EPIC_RADIANCE,
    QUANTUM_STARLIGHT_RIFT,
    VELVET_ROYAL_DURBAR
}

/**
 * Distinct Canvas-rendered particle geometries used by individual [MovieAmbientProfile]s.
 */
enum class MovieParticleType {
    QUANTUM_ORBS,
    SACRED_EMBERS,
    KINETIC_STREAKS,
    ARCANE_RUNES,
    SOLAR_SHARDS,
    ASH_SPARKS,
    NEON_RAIN_PRISMS,
    DIVINE_LOTUS_MOTES,
    CHRONO_RINGS,
    ROYAL_GOLD_DUST
}

/**
 * Distinct particle trajectory kinematics used by individual [MovieAmbientProfile]s.
 */
enum class MovieParticleMovement {
    ORBITAL_VORTEX,
    SLOW_CELESTIAL_RISE,
    HIGH_VELOCITY_DIAGONAL,
    ENCHANTED_SINUSOIDAL_DRIFT,
    RADIAL_WARP_PULSE,
    TURBULENT_UPDRAFT,
    VERTICAL_SHIMMER_FALL,
    ROYAL_SWIRL_ASCENT
}

/**
 * Distinct ambient lighting treatments rendered across the Home background canvas.
 */
enum class MovieLightingStyle {
    BLUE_VIOLET_RIM,
    SACRED_GOD_RAYS,
    DRAMATIC_STROBE_SWEEP,
    BIOLUMINESCENT_BLOOM,
    SOLAR_ECLIPSE_CORONA,
    CRIMSON_HORIZON_GLOW,
    DUAL_NEON_WASH,
    WARM_TORCHLIGHT_FLICKER
}

/**
 * Ambient color palette for a specific movie's effect profile (ARGB Long values).
 */
data class MovieAmbientPalette(
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val accentArgb: Long,
    val glowArgb: Long,
    val scrimTintArgb: Long
)

/**
 * Configuration-driven ambient effect profile strictly bound to a single TMDB movie ID.
 * No movie receives a generic fallback profile if its TMDB movie ID is not mapped.
 */
data class MovieAmbientProfile(
    val tmdbMovieId: Int,
    val movieTitle: String,
    val indiaTheatricalReleaseDateIso: String? = null,
    val effectProfileId: String,
    val profileDisplayName: String,
    val tagline: String,
    val backgroundAtmosphere: MovieAtmosphereStyle,
    val particleType: MovieParticleType,
    val particleMovement: MovieParticleMovement,
    val lightingStyle: MovieLightingStyle,
    val ambientPalette: MovieAmbientPalette,
    val animationIntensity: Float = 0.72f,
    val soundReactive: Boolean = true,
    val effectDurationHours: Int = 24,
    val priority: Int = 50
) {
    val clampedIntensity: Float
        get() = animationIntensity.coerceIn(0.25f, 1.0f)
}

/**
 * Cached movie metadata fetched from TMDB with verified India (`IN`) theatrical release date info.
 */
data class CachedIndiaMovie(
    val tmdbMovieId: Int,
    val title: String,
    val originalTitle: String,
    val indiaTheatricalDateIso: String?,
    val releaseType: Int,
    val isVerifiedIndiaTheatrical: Boolean,
    val genres: List<String>,
    val keywords: List<String>,
    val posterPath: String?,
    val overview: String,
    val popularity: Double,
    val syncedAtEpochMs: Long,
    val sourceRegion: String = "IN"
)

/**
 * User-supplied manual release-date correction when TMDB's India theatrical date is inaccurate or delayed.
 */
data class MovieDateOverride(
    val tmdbMovieId: Int,
    val correctedIndiaDateIso: String,
    val note: String = "",
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Combined, lifecycle-resolved view of a cached Indian theatrical movie release.
 */
data class ResolvedIndiaMovieEvent(
    val movie: CachedIndiaMovie,
    val effectiveReleaseDate: LocalDate?,
    val isManualDateOverride: Boolean,
    val manualOverrideNote: String?,
    val lifecycle: MovieEventLifecycle?,
    val profile: MovieAmbientProfile?,
    val daysUntilRelease: Long?
) {
    val hasMappedProfile: Boolean get() = profile != null
    val isEligibleForActivationToday: Boolean
        get() = lifecycle == MovieEventLifecycle.RELEASE_DAY_ACTIVE &&
            (movie.isVerifiedIndiaTheatrical || isManualDateOverride) &&
            effectiveReleaseDate != null &&
            profile != null
}

/**
 * Deterministic Home-screen resolution result for Ambient Movies on the current `Asia/Kolkata` date.
 */
data class ActiveMovieAmbientResolution(
    val referenceDateIst: LocalDate,
    val isEnabled: Boolean,
    val activeEvent: ResolvedIndiaMovieEvent?,
    val activeMappedReleasesToday: List<ResolvedIndiaMovieEvent>,
    val nextScheduledMappedRelease: ResolvedIndiaMovieEvent?,
    val upcomingIndiaReleases: List<ResolvedIndiaMovieEvent>,
    val allResolvedMovies: List<ResolvedIndiaMovieEvent>,
    val isSelectedManually: Boolean,
    val isUsingOfflineCache: Boolean
) {
    val isEffectActive: Boolean
        get() = isEnabled && activeEvent != null && activeEvent.isEligibleForActivationToday

    val activeProfile: MovieAmbientProfile?
        get() = if (isEffectActive) activeEvent?.profile else null

    companion object {
        fun inactive(referenceDateIst: LocalDate = LocalDate.now(INDIA_MOVIE_TIME_ZONE)): ActiveMovieAmbientResolution =
            ActiveMovieAmbientResolution(
                referenceDateIst = referenceDateIst,
                isEnabled = false,
                activeEvent = null,
                activeMappedReleasesToday = emptyList(),
                nextScheduledMappedRelease = null,
                upcomingIndiaReleases = emptyList(),
                allResolvedMovies = emptyList(),
                isSelectedManually = false,
                isUsingOfflineCache = false
            )
    }
}

enum class TmdbCredentialKind(val displayLabel: String) {
    NONE("Not Configured"),
    V3_API_KEY("TMDB v3 API Key"),
    V4_READ_ACCESS_TOKEN("TMDB v4 Read Access Token")
}

enum class TmdbConnectionStatus(val displayLabel: String) {
    NOT_CONFIGURED("Not Configured"),
    SAVED_UNVERIFIED("Saved (Not Tested)"),
    TESTING("Testing Connection…"),
    CONNECTED("Connected to TMDB"),
    INVALID_KEY("Invalid API Key / Token"),
    NETWORK_ERROR("Network / Offline")
}

sealed interface AmbientMoviesSyncState {
    data object Idle : AmbientMoviesSyncState
    data object Syncing : AmbientMoviesSyncState
    data class Success(val syncedCount: Int, val verifiedIndiaCount: Int, val timestampMs: Long) : AmbientMoviesSyncState
    data class OfflineUsingCache(val cachedCount: Int) : AmbientMoviesSyncState
    data class MissingCredential(val message: String = "Add your TMDB API key to sync India theatrical releases.") : AmbientMoviesSyncState
    data class Error(val message: String) : AmbientMoviesSyncState
}
