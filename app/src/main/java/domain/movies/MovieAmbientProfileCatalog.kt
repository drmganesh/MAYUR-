package domain.movies

import org.json.JSONObject

/**
 * Configuration-driven catalogue of bespoke movie-specific ambient effect profiles
 * mapped strictly by official TMDB movie ID.
 *
 * Design principles:
 * - Every mapped Indian theatrical release has its own tailored visual language
 *   (atmosphere, particle geometry, movement kinematics, lighting, color palette, and priority).
 * - Never auto-assigns a generic effect to unmapped movies or by genre alone.
 * - New profiles can be added purely via data entries here or persisted in Room's
 *   `custom_movie_ambient_profiles` table without changing the ambient rendering engine.
 */
object MovieAmbientProfileCatalog {

    val builtInProfiles: List<MovieAmbientProfile> = listOf(
        // 1. Kalki 2898 AD — Futuristic dystopian sci-fi & mythic cyberpunk energy
        MovieAmbientProfile(
            tmdbMovieId = 801688,
            movieTitle = "Kalki 2898 AD",
            indiaTheatricalReleaseDateIso = "2024-06-27",
            effectProfileId = "kalki_2898_cosmic_rift",
            profileDisplayName = "Cosmic Quantum Rift",
            tagline = "Deep cosmic nebula, orbital quantum orbs & blue-violet space distortion",
            backgroundAtmosphere = MovieAtmosphereStyle.COSMIC_NEBULA,
            particleType = MovieParticleType.QUANTUM_ORBS,
            particleMovement = MovieParticleMovement.ORBITAL_VORTEX,
            lightingStyle = MovieLightingStyle.BLUE_VIOLET_RIM,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFF38BDF8,
                secondaryArgb = 0xFF8B5CF6,
                accentArgb = 0xFFF59E0B,
                glowArgb = 0xFF6366F1,
                scrimTintArgb = 0xFF070B1A
            ),
            animationIntensity = 0.78f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 96
        ),

        // 2. Ramayana: Part 1 — Mythological celestial radiance & sacred golden rays
        MovieAmbientProfile(
            tmdbMovieId = 1184776,
            movieTitle = "Ramayana: Part 1",
            indiaTheatricalReleaseDateIso = "2026-11-06",
            effectProfileId = "ramayana_celestial_rays",
            profileDisplayName = "Celestial Golden Dawn",
            tagline = "Sacred golden light rays, ancient temple aura & slow-rising divine embers",
            backgroundAtmosphere = MovieAtmosphereStyle.CELESTIAL_TEMPLE_AURA,
            particleType = MovieParticleType.SACRED_EMBERS,
            particleMovement = MovieParticleMovement.SLOW_CELESTIAL_RISE,
            lightingStyle = MovieLightingStyle.SACRED_GOD_RAYS,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFFFD54F,
                secondaryArgb = 0xFFFF8F00,
                accentArgb = 0xFFFFF3C4,
                glowArgb = 0xFFF59E0B,
                scrimTintArgb = 0xFF140D05
            ),
            animationIntensity = 0.74f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 100
        ),

        // 3. Pushpa 2: The Rule — Fiery sandalwood ember storm & crimson updraft
        MovieAmbientProfile(
            tmdbMovieId = 857598,
            movieTitle = "Pushpa 2: The Rule",
            indiaTheatricalReleaseDateIso = "2024-12-05",
            effectProfileId = "pushpa2_red_sandal_embers",
            profileDisplayName = "Wildfire Sandalwood Embers",
            tagline = "Turbulent ember sparks & dramatic crimson-amber horizon glow",
            backgroundAtmosphere = MovieAtmosphereStyle.KINETIC_EMBER_STORM,
            particleType = MovieParticleType.ASH_SPARKS,
            particleMovement = MovieParticleMovement.TURBULENT_UPDRAFT,
            lightingStyle = MovieLightingStyle.CRIMSON_HORIZON_GLOW,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFEF4444,
                secondaryArgb = 0xFFF97316,
                accentArgb = 0xFFFDE047,
                glowArgb = 0xFFDC2626,
                scrimTintArgb = 0xFF1A0707
            ),
            animationIntensity = 0.80f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 95
        ),

        // 4. War 2 — High-velocity tactical spy-action streaks & sweeping steel light
        MovieAmbientProfile(
            tmdbMovieId = 1124620,
            movieTitle = "War 2",
            indiaTheatricalReleaseDateIso = "2025-08-14",
            effectProfileId = "war2_kinetic_strikes",
            profileDisplayName = "Tactical Kinetic Sweep",
            tagline = "Fast diagonal energy streaks, controlled steel sparks & dramatic rim sweeps",
            backgroundAtmosphere = MovieAtmosphereStyle.CRIMSON_WARFARE_HAZE,
            particleType = MovieParticleType.KINETIC_STREAKS,
            particleMovement = MovieParticleMovement.HIGH_VELOCITY_DIAGONAL,
            lightingStyle = MovieLightingStyle.DRAMATIC_STROBE_SWEEP,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFF38BDF8,
                secondaryArgb = 0xFFE11D48,
                accentArgb = 0xFFE2E8F0,
                glowArgb = 0xFF0EA5E9,
                scrimTintArgb = 0xFF0A0F18
            ),
            animationIntensity = 0.82f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 92
        ),

        // 5. Kantara: A Legend Chapter-1 — Folklore sacred forest mist & torchlight motes
        MovieAmbientProfile(
            tmdbMovieId = 1210794,
            movieTitle = "Kantara: A Legend Chapter-1",
            indiaTheatricalReleaseDateIso = "2025-10-02",
            effectProfileId = "kantara_sacred_grove",
            profileDisplayName = "Sacred Grove Torchlight",
            tagline = "Enchanted mystic forest haze, warm torchlight flicker & floating sacred motes",
            backgroundAtmosphere = MovieAtmosphereStyle.ENCHANTED_MYTHIC_MIST,
            particleType = MovieParticleType.DIVINE_LOTUS_MOTES,
            particleMovement = MovieParticleMovement.SLOW_CELESTIAL_RISE,
            lightingStyle = MovieLightingStyle.WARM_TORCHLIGHT_FLICKER,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFFF6D00,
                secondaryArgb = 0xFFFFC107,
                accentArgb = 0xFF26A69A,
                glowArgb = 0xFFE65100,
                scrimTintArgb = 0xFF120C06
            ),
            animationIntensity = 0.72f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 94
        ),

        // 6. Toxic: A Fairy Tale for Grown-Ups — Moody monsoon noir & neon prism rain
        MovieAmbientProfile(
            tmdbMovieId = 1217494,
            movieTitle = "Toxic: A Fairy Tale for Grown-Ups",
            indiaTheatricalReleaseDateIso = "2026-03-19",
            effectProfileId = "toxic_noir_neon_rain",
            profileDisplayName = "Noir Emerald Prism",
            tagline = "Atmospheric dark noir wash, emerald-magenta neon prisms & vertical shimmer",
            backgroundAtmosphere = MovieAtmosphereStyle.MONSOON_NOIR_NEON,
            particleType = MovieParticleType.NEON_RAIN_PRISMS,
            particleMovement = MovieParticleMovement.VERTICAL_SHIMMER_FALL,
            lightingStyle = MovieLightingStyle.DUAL_NEON_WASH,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFF10B981,
                secondaryArgb = 0xFFEC4899,
                accentArgb = 0xFF6EE7B7,
                glowArgb = 0xFF059669,
                scrimTintArgb = 0xFF06110E
            ),
            animationIntensity = 0.76f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 91
        ),

        // 7. Spirit — Gritty crimson nocturnal cop-thriller lighting & sharp sparks
        MovieAmbientProfile(
            tmdbMovieId = 882277,
            movieTitle = "Spirit",
            indiaTheatricalReleaseDateIso = null,
            effectProfileId = "spirit_crimson_nocturne",
            profileDisplayName = "Crimson Nocturne Pulse",
            tagline = "Deep crimson haze, razor-sharp kinetic streaks & moody low-angle horizon light",
            backgroundAtmosphere = MovieAtmosphereStyle.CRIMSON_WARFARE_HAZE,
            particleType = MovieParticleType.KINETIC_STREAKS,
            particleMovement = MovieParticleMovement.TURBULENT_UPDRAFT,
            lightingStyle = MovieLightingStyle.CRIMSON_HORIZON_GLOW,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFFB7185,
                secondaryArgb = 0xFF9F1239,
                accentArgb = 0xFFFDA4AF,
                glowArgb = 0xFFBE123C,
                scrimTintArgb = 0xFF14060A
            ),
            animationIntensity = 0.75f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 89
        ),

        // 8. Brahmāstra: Part One – Shiva — Astraverse solar eclipse & glowing arcane runes
        MovieAmbientProfile(
            tmdbMovieId = 496331,
            movieTitle = "Brahmāstra: Part One – Shiva",
            indiaTheatricalReleaseDateIso = "2022-09-09",
            effectProfileId = "brahmastra_agniastra_corona",
            profileDisplayName = "Astraverse Solar Corona",
            tagline = "Radiant eclipse corona, radial energy pulse & glowing mystic runes",
            backgroundAtmosphere = MovieAtmosphereStyle.SOLAR_CHRONO_HORIZON,
            particleType = MovieParticleType.ARCANE_RUNES,
            particleMovement = MovieParticleMovement.RADIAL_WARP_PULSE,
            lightingStyle = MovieLightingStyle.SOLAR_ECLIPSE_CORONA,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFFF7043,
                secondaryArgb = 0xFFFFCA28,
                accentArgb = 0xFFAB47BC,
                glowArgb = 0xFFFF5722,
                scrimTintArgb = 0xFF160A06
            ),
            animationIntensity = 0.77f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 88
        ),

        // 9. RRR — Fire & water epic duality with radiant golden-cyan energy shards
        MovieAmbientProfile(
            tmdbMovieId = 579974,
            movieTitle = "RRR",
            indiaTheatricalReleaseDateIso = "2022-03-25",
            effectProfileId = "rrr_fire_water_duality",
            profileDisplayName = "Fire & Water Epic",
            tagline = "Golden-amber flames balanced with electric turquoise water shards",
            backgroundAtmosphere = MovieAtmosphereStyle.GOLDEN_EPIC_RADIANCE,
            particleType = MovieParticleType.SOLAR_SHARDS,
            particleMovement = MovieParticleMovement.TURBULENT_UPDRAFT,
            lightingStyle = MovieLightingStyle.WARM_TORCHLIGHT_FLICKER,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFFF8F00,
                secondaryArgb = 0xFF00BCD4,
                accentArgb = 0xFFFFE082,
                glowArgb = 0xFFFF6F00,
                scrimTintArgb = 0xFF110D08
            ),
            animationIntensity = 0.78f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 90
        ),

        // 10. Coolie — Metallic gold mass-action swagger with sweeping industrial light
        MovieAmbientProfile(
            tmdbMovieId = 1174618,
            movieTitle = "Coolie",
            indiaTheatricalReleaseDateIso = "2025-08-14",
            effectProfileId = "coolie_gilded_steel",
            profileDisplayName = "Gilded Steel Rush",
            tagline = "Brushed gold dust motes, sweeping spotlight flares & crisp industrial motion",
            backgroundAtmosphere = MovieAtmosphereStyle.GOLDEN_EPIC_RADIANCE,
            particleType = MovieParticleType.ROYAL_GOLD_DUST,
            particleMovement = MovieParticleMovement.HIGH_VELOCITY_DIAGONAL,
            lightingStyle = MovieLightingStyle.DRAMATIC_STROBE_SWEEP,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFFACC15,
                secondaryArgb = 0xFFD97706,
                accentArgb = 0xFFFEF08A,
                glowArgb = 0xFFEAB308,
                scrimTintArgb = 0xFF121006
            ),
            animationIntensity = 0.76f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 90
        ),

        // 11. The Raja Saab — Enchanted royal-fantasy glow with floating arcane energy
        MovieAmbientProfile(
            tmdbMovieId = 1229269,
            movieTitle = "The Raja Saab",
            indiaTheatricalReleaseDateIso = "2026-01-09",
            effectProfileId = "raja_saab_enchanted_manor",
            profileDisplayName = "Enchanted Twilight Bloom",
            tagline = "Bioluminescent violet-teal mist, drifting arcane motifs & ethereal bloom",
            backgroundAtmosphere = MovieAtmosphereStyle.ENCHANTED_MYTHIC_MIST,
            particleType = MovieParticleType.ARCANE_RUNES,
            particleMovement = MovieParticleMovement.ENCHANTED_SINUSOIDAL_DRIFT,
            lightingStyle = MovieLightingStyle.BIOLUMINESCENT_BLOOM,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFA855F7,
                secondaryArgb = 0xFF2DD4BF,
                accentArgb = 0xFFE9D5FF,
                glowArgb = 0xFF9333EA,
                scrimTintArgb = 0xFF0E0818
            ),
            animationIntensity = 0.70f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 87
        ),

        // 12. King — Velvet dark-gold royal aura & swirling sovereign shimmer
        MovieAmbientProfile(
            tmdbMovieId = 1262591,
            movieTitle = "King",
            indiaTheatricalReleaseDateIso = "2026-12-24",
            effectProfileId = "king_sovereign_velvet",
            profileDisplayName = "Sovereign Velvet Aura",
            tagline = "Deep velvet-obsidian atmosphere, swirling gold dust & warm crown-light halo",
            backgroundAtmosphere = MovieAtmosphereStyle.VELVET_ROYAL_DURBAR,
            particleType = MovieParticleType.ROYAL_GOLD_DUST,
            particleMovement = MovieParticleMovement.ROYAL_SWIRL_ASCENT,
            lightingStyle = MovieLightingStyle.WARM_TORCHLIGHT_FLICKER,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFEAB308,
                secondaryArgb = 0xFF9333EA,
                accentArgb = 0xFFFEF3C7,
                glowArgb = 0xFFCA8A04,
                scrimTintArgb = 0xFF100B14
            ),
            animationIntensity = 0.74f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 93
        ),

        // 13. Alpha — Sleek quantum espionage rings & dual cyan-violet prism wash
        MovieAmbientProfile(
            tmdbMovieId = 1294203,
            movieTitle = "Alpha",
            indiaTheatricalReleaseDateIso = "2026-04-17",
            effectProfileId = "alpha_quantum_pulse",
            profileDisplayName = "Quantum Horizon Rings",
            tagline = "Precision chrono rings, orbital motion & cool cyan-indigo stealth lighting",
            backgroundAtmosphere = MovieAtmosphereStyle.QUANTUM_STARLIGHT_RIFT,
            particleType = MovieParticleType.CHRONO_RINGS,
            particleMovement = MovieParticleMovement.ORBITAL_VORTEX,
            lightingStyle = MovieLightingStyle.DUAL_NEON_WASH,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFF22D3EE,
                secondaryArgb = 0xFF818CF8,
                accentArgb = 0xFFCFFAFE,
                glowArgb = 0xFF06B6D4,
                scrimTintArgb = 0xFF061019
            ),
            animationIntensity = 0.72f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 86
        ),

        // 14. Baahubali 2: The Conclusion — Grand ancient kingdom radiance & royal golden ascent
        MovieAmbientProfile(
            tmdbMovieId = 350312,
            movieTitle = "Baahubali 2: The Conclusion",
            indiaTheatricalReleaseDateIso = "2017-04-28",
            effectProfileId = "baahubali2_mahishmati_gold",
            profileDisplayName = "Mahishmati Golden Rays",
            tagline = "Imperial temple radiance, sweeping celestial beams & ascending sacred embers",
            backgroundAtmosphere = MovieAtmosphereStyle.CELESTIAL_TEMPLE_AURA,
            particleType = MovieParticleType.SACRED_EMBERS,
            particleMovement = MovieParticleMovement.ROYAL_SWIRL_ASCENT,
            lightingStyle = MovieLightingStyle.SACRED_GOD_RAYS,
            ambientPalette = MovieAmbientPalette(
                primaryArgb = 0xFFF59E0B,
                secondaryArgb = 0xFFB45309,
                accentArgb = 0xFFFEF08A,
                glowArgb = 0xFFD97706,
                scrimTintArgb = 0xFF140D05
            ),
            animationIntensity = 0.75f,
            soundReactive = true,
            effectDurationHours = 24,
            priority = 88
        )
    )

    private val builtInByMovieId: Map<Int, MovieAmbientProfile> =
        builtInProfiles.associateBy { it.tmdbMovieId }

    val trackedTmdbMovieIds: List<Int>
        get() = builtInProfiles.map { it.tmdbMovieId }

    /**
     * Resolves an exact movie-to-effect mapping by TMDB movie ID.
     * Custom configured profiles override built-in entries for the same TMDB movie ID.
     *
     * Returns `null` when no profile matches [tmdbMovieId] — never returns a generic movie effect.
     */
    fun findExactProfile(
        tmdbMovieId: Int,
        customProfiles: Map<Int, MovieAmbientProfile> = emptyMap()
    ): MovieAmbientProfile? {
        return customProfiles[tmdbMovieId] ?: builtInByMovieId[tmdbMovieId]
    }

    fun mergedProfiles(customProfiles: Map<Int, MovieAmbientProfile> = emptyMap()): List<MovieAmbientProfile> {
        val merged = LinkedHashMap<Int, MovieAmbientProfile>()
        builtInProfiles.forEach { merged[it.tmdbMovieId] = it }
        customProfiles.values.forEach { merged[it.tmdbMovieId] = it }
        return merged.values.sortedWith(
            compareByDescending<MovieAmbientProfile> { it.priority }
                .thenBy { it.movieTitle }
        )
    }

    fun toJson(profile: MovieAmbientProfile): String {
        return JSONObject().apply {
            put("tmdbMovieId", profile.tmdbMovieId)
            put("movieTitle", profile.movieTitle)
            if (profile.indiaTheatricalReleaseDateIso != null) {
                put("indiaTheatricalReleaseDateIso", profile.indiaTheatricalReleaseDateIso)
            }
            put("effectProfileId", profile.effectProfileId)
            put("profileDisplayName", profile.profileDisplayName)
            put("tagline", profile.tagline)
            put("backgroundAtmosphere", profile.backgroundAtmosphere.name)
            put("particleType", profile.particleType.name)
            put("particleMovement", profile.particleMovement.name)
            put("lightingStyle", profile.lightingStyle.name)
            put("primaryArgb", profile.ambientPalette.primaryArgb)
            put("secondaryArgb", profile.ambientPalette.secondaryArgb)
            put("accentArgb", profile.ambientPalette.accentArgb)
            put("glowArgb", profile.ambientPalette.glowArgb)
            put("scrimTintArgb", profile.ambientPalette.scrimTintArgb)
            put("animationIntensity", profile.animationIntensity.toDouble())
            put("soundReactive", profile.soundReactive)
            put("effectDurationHours", profile.effectDurationHours)
            put("priority", profile.priority)
        }.toString()
    }

    fun fromJson(rawJson: String): MovieAmbientProfile? {
        return runCatching {
            val obj = JSONObject(rawJson)
            val tmdbId = obj.getInt("tmdbMovieId")
            MovieAmbientProfile(
                tmdbMovieId = tmdbId,
                movieTitle = obj.getString("movieTitle"),
                indiaTheatricalReleaseDateIso = obj.optString("indiaTheatricalReleaseDateIso", "")
                    .takeIf { it.isNotBlank() },
                effectProfileId = obj.getString("effectProfileId"),
                profileDisplayName = obj.optString("profileDisplayName", "Custom Movie Effect"),
                tagline = obj.optString("tagline", ""),
                backgroundAtmosphere = MovieAtmosphereStyle.valueOf(obj.getString("backgroundAtmosphere")),
                particleType = MovieParticleType.valueOf(obj.getString("particleType")),
                particleMovement = MovieParticleMovement.valueOf(obj.getString("particleMovement")),
                lightingStyle = MovieLightingStyle.valueOf(obj.getString("lightingStyle")),
                ambientPalette = MovieAmbientPalette(
                    primaryArgb = obj.getLong("primaryArgb"),
                    secondaryArgb = obj.getLong("secondaryArgb"),
                    accentArgb = obj.getLong("accentArgb"),
                    glowArgb = obj.getLong("glowArgb"),
                    scrimTintArgb = obj.getLong("scrimTintArgb")
                ),
                animationIntensity = obj.optDouble("animationIntensity", 0.72).toFloat(),
                soundReactive = obj.optBoolean("soundReactive", true),
                effectDurationHours = obj.optInt("effectDurationHours", 24),
                priority = obj.optInt("priority", 50)
            )
        }.getOrNull()
    }
}
