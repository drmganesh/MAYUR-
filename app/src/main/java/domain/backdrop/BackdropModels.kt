package domain.backdrop

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.SonoraDustyRose

/**
 * Stable screen identifiers for Per-Screen Dynamic Backdrop configuration.
 * Keys are never localized or display-title-dependent so persisted overrides remain stable.
 */
enum class BackdropScreenId(
    val id: String,
    val displayName: String,
    val category: BackdropScreenCategory,
    val parentScreenId: String? = null
) {
    HOME("home", "Home", BackdropScreenCategory.DISCOVER),
    ONLINE_MUSIC("online_music", "Online Music", BackdropScreenCategory.DISCOVER),
    ONLINE_VIDEO("online_video", "Online Video", BackdropScreenCategory.DISCOVER),
    SEARCH("search", "Search", BackdropScreenCategory.DISCOVER),

    LIBRARY("library", "Library", BackdropScreenCategory.LIBRARY),
    OFFLINE_LIBRARY("offline_library", "Offline Library", BackdropScreenCategory.LIBRARY),
    PLAYLISTS("playlists", "Playlists", BackdropScreenCategory.LIBRARY),
    ARTISTS_ALBUMS("artists_albums", "Artists & Albums", BackdropScreenCategory.LIBRARY),
    DOWNLOADS("downloads", "Downloads", BackdropScreenCategory.LIBRARY),
    PLAYLIST_IMPORT("playlist_import", "Playlist Import", BackdropScreenCategory.LIBRARY),

    MUSIC_PLAYER("music_player", "Music Player", BackdropScreenCategory.PLAYBACK),
    QUEUE("queue", "Queue", BackdropScreenCategory.PLAYBACK),
    LYRICS("lyrics", "Lyrics", BackdropScreenCategory.PLAYBACK),

    EQUALIZER("equalizer", "Equalizer", BackdropScreenCategory.AUDIO_STUDIO),
    AUDIO_STUDIO("audio_studio", "Audio Studio", BackdropScreenCategory.AUDIO_STUDIO),
    STUDIO_ORBIT("studio_orbit", "Orbit Mode", BackdropScreenCategory.AUDIO_STUDIO, parentScreenId = "audio_studio"),
    STUDIO_AROUND("studio_around", "Around Mode", BackdropScreenCategory.AUDIO_STUDIO, parentScreenId = "audio_studio"),
    STUDIO_WIDE("studio_wide", "Wide Mode", BackdropScreenCategory.AUDIO_STUDIO, parentScreenId = "audio_studio"),
    STUDIO_HALL("studio_hall", "Hall Mode", BackdropScreenCategory.AUDIO_STUDIO, parentScreenId = "audio_studio"),

    PROFILE("profile", "Profile", BackdropScreenCategory.ACCOUNT_SETTINGS),
    SETTINGS("settings", "Settings", BackdropScreenCategory.ACCOUNT_SETTINGS),
    ANALYTICS("analytics", "Music Analytics", BackdropScreenCategory.ACCOUNT_SETTINGS),
    ACHIEVEMENTS("achievements", "Achievements & Pet", BackdropScreenCategory.ACCOUNT_SETTINGS),
    CHANNEL_DETAIL("channel_detail", "Channel Detail", BackdropScreenCategory.DISCOVER);

    companion object {
        private val byId: Map<String, BackdropScreenId> = entries.associateBy { it.id }

        fun fromId(id: String?): BackdropScreenId? = id?.let { byId[it] }
    }
}

enum class BackdropScreenCategory(val label: String) {
    DISCOVER("Discover & Browse"),
    LIBRARY("Library & Collections"),
    PLAYBACK("Player & Queue"),
    AUDIO_STUDIO("Equalizer & Audio Studio"),
    ACCOUNT_SETTINGS("Profile & Settings")
}

/**
 * Fallback palette rendering styles used when actual album artwork is unavailable or disabled.
 */
enum class BackdropStyle(
    val id: String,
    val displayName: String,
    val description: String,
    val usesBlurSlider: Boolean = false
) {
    SOFT_GRADIENT(
        id = "soft_gradient",
        displayName = "Soft Gradient",
        description = "Smooth atmospheric vertical blend"
    ),
    MULTI_COLOR_GRADIENT(
        id = "multi_color_gradient",
        displayName = "Multi-Color",
        description = "Layered multi-point color mesh"
    ),
    RADIAL_GRADIENT(
        id = "radial_gradient",
        displayName = "Radial Gradient",
        description = "Focused concentric spotlight bloom"
    ),
    LINEAR_GRADIENT(
        id = "linear_gradient",
        displayName = "Linear Gradient",
        description = "Crisp directional color sweep"
    ),
    BLURRED_ALBUM_ART(
        id = "blurred_album_art",
        displayName = "Blurred Cover",
        description = "Soft blurred album artwork backdrop",
        usesBlurSlider = true
    ),
    ABSTRACT_COLOR_WAVES(
        id = "abstract_color_waves",
        displayName = "Color Waves",
        description = "Flowing translucent ribbon waves"
    ),
    AMBIENT_COLOR_GLOW(
        id = "ambient_color_glow",
        displayName = "Ambient Glow",
        description = "Drifting luminous aurora orbs"
    ),
    DARK_CINEMATIC_GRADIENT(
        id = "dark_cinematic_gradient",
        displayName = "Dark Cinematic",
        description = "Deep high-contrast studio vignette"
    ),
    MINIMAL_SOLID(
        id = "minimal_solid",
        displayName = "Minimal Solid",
        description = "Clean tinted minimalist surface"
    );

    companion object {
        private val byId: Map<String, BackdropStyle> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropStyle = id?.let { byId[it] } ?: SOFT_GRADIENT
    }
}

/**
 * Seven distinct visual treatments for rendering the actual playing song's album art
 * image directly as the full-app backdrop.
 */
enum class BackdropArtworkStyle(
    val id: String,
    val displayName: String,
    val description: String,
    val usesBlurSlider: Boolean = true
) {
    FULL_COVER(
        id = "full_cover",
        displayName = "Full Cover",
        description = "Full-bleed playing album cover",
        usesBlurSlider = false
    ),
    BLURRED_COVER(
        id = "blurred_cover",
        displayName = "Blurred Cover",
        description = "Album art with adjustable smooth blur",
        usesBlurSlider = true
    ),
    SOFT_COVER(
        id = "soft_cover",
        displayName = "Soft Cover",
        description = "Recognizable artwork with soft veil",
        usesBlurSlider = true
    ),
    DARK_CINEMATIC(
        id = "dark_cinematic",
        displayName = "Dark Cinematic",
        description = "Artwork behind dramatic dark gradient",
        usesBlurSlider = true
    ),
    AMBIENT_COVER(
        id = "ambient_cover",
        displayName = "Ambient Cover",
        description = "Album art with subtle animated light",
        usesBlurSlider = true
    ),
    FROSTED_ARTWORK(
        id = "frosted_artwork",
        displayName = "Frosted Artwork",
        description = "Softly blurred cover with clarity veil",
        usesBlurSlider = true
    ),
    MINIMAL_ARTWORK(
        id = "minimal_artwork",
        displayName = "Minimal Artwork",
        description = "Subtle low-intensity background cover",
        usesBlurSlider = true
    );

    companion object {
        private val byId: Map<String, BackdropArtworkStyle> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropArtworkStyle = id?.let { byId[it] } ?: AMBIENT_COVER
    }
}

/**
 * Sixteen distinct procedural album-art-palette-driven artistic visual backdrop styles rendered
 * natively on Jetpack Compose Canvas with zero per-frame allocations and deterministic song seeding.
 */
enum class ArtisticBackdropStyle(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    COSMIC_FLOW(
        id = "cosmic_flow",
        displayName = "Cosmic Flow",
        shortLabel = "Cosmic",
        description = "Deep-space nebula swirls, glowing stardust and flowing light trails"
    ),
    AURORA_FLOW(
        id = "aurora_flow",
        displayName = "Aurora Flow",
        shortLabel = "Aurora",
        description = "Northern-light curtains with shimmering rays and layered gradients"
    ),
    FLUID_COLOR_WAVES(
        id = "fluid_color_waves",
        displayName = "Fluid Colour Waves",
        shortLabel = "Fluid Waves",
        description = "Overlapping silky colour ribbons twisting and blending organically"
    ),
    LIQUID_MARBLE(
        id = "liquid_marble",
        displayName = "Liquid Marble",
        shortLabel = "Marble",
        description = "Organic marbled colour strata with flowing luminous veins"
    ),
    INK_FLOW(
        id = "ink_flow",
        displayName = "Ink Flow",
        shortLabel = "Ink Flow",
        description = "Coloured ink plumes and swirling tendrils diffusing across deep shadows"
    ),
    FLORAL_GEOMETRY(
        id = "floral_geometry",
        displayName = "Floral Geometry",
        shortLabel = "Mandala",
        description = "Luminous mandala lines, symmetrical floral petals and sacred rings"
    ),
    BOTANICAL_GLOW(
        id = "botanical_glow",
        displayName = "Botanical Glow",
        shortLabel = "Botanical",
        description = "Delicate translucent leaves with illuminated veins and dewdrops"
    ),
    ENERGY_SPECTRUM(
        id = "energy_spectrum",
        displayName = "Energy Spectrum",
        shortLabel = "Spectrum",
        description = "Flowing harmonic frequency mesh waves and luminous spectrum lines"
    ),
    CELESTIAL_RINGS(
        id = "celestial_rings",
        displayName = "Celestial Rings",
        shortLabel = "Rings",
        description = "Sweeping orbital light trails, luminous arcs and orbiting stardust"
    ),
    LOTUS_BLOOM(
        id = "lotus_bloom",
        displayName = "Lotus Bloom",
        shortLabel = "Lotus",
        description = "Layered translucent luminous petals breathing softly with music"
    ),
    FIRE_AND_SMOKE(
        id = "fire_and_smoke",
        displayName = "Fire and Smoke",
        shortLabel = "Fire & Smoke",
        description = "Flowing warm flame curves colliding with cool curling smoke wisps"
    ),
    WATER_REFLECTIONS(
        id = "water_reflections",
        displayName = "Water Reflections",
        shortLabel = "Water",
        description = "Luminous concentric ripples, surface reflections and soft shimmer"
    ),
    DREAMSCAPE(
        id = "dreamscape",
        displayName = "Dreamscape",
        shortLabel = "Dreamscape",
        description = "Misty atmospheric silhouettes, celestial glow and dreamy haze layers"
    ),
    FRACTAL_FLOW(
        id = "fractal_flow",
        displayName = "Fractal Flow",
        shortLabel = "Fractal",
        description = "Repeating organic recursive geometry evolving in golden spirals"
    ),
    CRYSTAL_FROST(
        id = "crystal_frost",
        displayName = "Crystal Frost",
        shortLabel = "Frost",
        description = "Six-fold crystalline ice formations, faceted lines and diamond glints"
    ),
    MUSICAL_FLOW(
        id = "musical_flow",
        displayName = "Musical Flow",
        shortLabel = "Musical",
        description = "Flowing luminous melody ribbons with glowing musical-note forms"
    );

    companion object {
        private val byId: Map<String, ArtisticBackdropStyle> = entries.associateBy { it.id }

        private val legacyAliases: Map<String, ArtisticBackdropStyle> = mapOf(
            "fluid_color_art" to FLUID_COLOR_WAVES,
            "aurora_art" to AURORA_FLOW,
            "chromatic_waves" to FLUID_COLOR_WAVES,
            "liquid_color_bloom" to LOTUS_BLOOM,
            "spectrum_flow" to ENERGY_SPECTRUM,
            "particle_art" to CELESTIAL_RINGS,
            "geometric_art" to FLORAL_GEOMETRY,
            "cinematic_atmosphere" to FIRE_AND_SMOKE,
            "canvas_art" to LIQUID_MARBLE
        )

        fun fromId(id: String?): ArtisticBackdropStyle {
            if (id == null) return FLUID_COLOR_WAVES
            return byId[id] ?: legacyAliases[id] ?: FLUID_COLOR_WAVES
        }
    }
}

/**
 * Rendering performance preset controlling adaptive target FPS, curve detail, and particle budget.
 */
enum class BackdropPerformancePreset(
    val id: String,
    val displayName: String,
    val summary: String
) {
    LOW("low", "Low", "30 FPS • Battery saver & older devices"),
    BALANCED("balanced", "Balanced", "48 FPS • Smooth & power-efficient"),
    HIGH("high", "High", "60 FPS • Full detail on capable devices"),
    CUSTOM("custom", "Custom", "Uses your manual complexity & density");

    companion object {
        private val byId: Map<String, BackdropPerformancePreset> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropPerformancePreset = id?.let { byId[it] } ?: BALANCED
    }
}

/**
 * Eight backdrop layer combination modes supporting actual playing album art alone,
 * artistic album-art color art alone, or blended combinations of both.
 */
enum class BackdropCombinationMode(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val showsAlbumArt: Boolean,
    val showsArtisticLayer: Boolean,
    val forcedArtisticStyle: ArtisticBackdropStyle? = null
) {
    ALBUM_ART_ONLY(
        id = "album_art_only",
        displayName = "Album Art Only",
        shortLabel = "Album Art",
        showsAlbumArt = true,
        showsArtisticLayer = false
    ),
    ARTISTIC_COLORS_ONLY(
        id = "artistic_colors_only",
        displayName = "Artistic Colors Only",
        shortLabel = "Artistic Only",
        showsAlbumArt = false,
        showsArtisticLayer = true
    ),
    ALBUM_ART_FLUID(
        id = "album_art_fluid",
        displayName = "Album Art + Fluid Colour Waves",
        shortLabel = "Art + Fluid",
        showsAlbumArt = true,
        showsArtisticLayer = true,
        forcedArtisticStyle = ArtisticBackdropStyle.FLUID_COLOR_WAVES
    ),
    ALBUM_ART_AURORA(
        id = "album_art_aurora",
        displayName = "Album Art + Aurora Flow",
        shortLabel = "Art + Aurora",
        showsAlbumArt = true,
        showsArtisticLayer = true,
        forcedArtisticStyle = ArtisticBackdropStyle.AURORA_FLOW
    ),
    ALBUM_ART_INK_FLOW(
        id = "album_art_ink_flow",
        displayName = "Album Art + Ink Flow",
        shortLabel = "Art + Ink",
        showsAlbumArt = true,
        showsArtisticLayer = true,
        forcedArtisticStyle = ArtisticBackdropStyle.INK_FLOW
    ),
    ALBUM_ART_CHROMATIC_WAVES(
        id = "album_art_chromatic_waves",
        displayName = "Album Art + Energy Spectrum",
        shortLabel = "Art + Spectrum",
        showsAlbumArt = true,
        showsArtisticLayer = true,
        forcedArtisticStyle = ArtisticBackdropStyle.ENERGY_SPECTRUM
    ),
    ALBUM_ART_PARTICLE_ART(
        id = "album_art_particle_art",
        displayName = "Album Art + Celestial Rings",
        shortLabel = "Art + Rings",
        showsAlbumArt = true,
        showsArtisticLayer = true,
        forcedArtisticStyle = ArtisticBackdropStyle.CELESTIAL_RINGS
    ),
    ALBUM_ART_CINEMATIC(
        id = "album_art_cinematic",
        displayName = "Album Art + Cosmic Flow",
        shortLabel = "Art + Cosmic",
        showsAlbumArt = true,
        showsArtisticLayer = true,
        forcedArtisticStyle = ArtisticBackdropStyle.COSMIC_FLOW
    );

    companion object {
        private val byId: Map<String, BackdropCombinationMode> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropCombinationMode = id?.let { byId[it] } ?: ALBUM_ART_ONLY
    }
}

enum class MovementPresetLevel(
    val id: String,
    val displayName: String
) {
    LOW("low", "Low"),
    BALANCED("balanced", "Balanced"),
    HIGH("high", "High"),
    CUSTOM("custom", "Custom");

    companion object {
        private val byId: Map<String, MovementPresetLevel> = entries.associateBy { it.id }
        fun fromId(id: String?): MovementPresetLevel = id?.let { byId[it] } ?: BALANCED
    }
}

/**
 * Music character profile derived from live audio characteristics (energy, frequency balance,
 * dynamics) combined with available track metadata when Automatic Music-Style Selection is enabled.
 */
enum class MusicCharacterProfile(
    val id: String,
    val displayName: String,
    val suggestedStyle: ArtisticBackdropStyle,
    val speedScale: Float,
    val energyScale: Float
) {
    CALM_ACOUSTIC(
        id = "calm_acoustic",
        displayName = "Calm Acoustic",
        suggestedStyle = ArtisticBackdropStyle.BOTANICAL_GLOW,
        speedScale = 0.72f,
        energyScale = 0.78f
    ),
    ROMANTIC(
        id = "romantic",
        displayName = "Romantic",
        suggestedStyle = ArtisticBackdropStyle.LOTUS_BLOOM,
        speedScale = 0.78f,
        energyScale = 0.85f
    ),
    ELECTRONIC(
        id = "electronic",
        displayName = "Electronic",
        suggestedStyle = ArtisticBackdropStyle.ENERGY_SPECTRUM,
        speedScale = 1.24f,
        energyScale = 1.20f
    ),
    CLASSICAL(
        id = "classical",
        displayName = "Classical",
        suggestedStyle = ArtisticBackdropStyle.MUSICAL_FLOW,
        speedScale = 0.82f,
        energyScale = 0.92f
    ),
    ROCK(
        id = "rock",
        displayName = "Rock",
        suggestedStyle = ArtisticBackdropStyle.FIRE_AND_SMOKE,
        speedScale = 1.18f,
        energyScale = 1.16f
    ),
    DEVOTIONAL(
        id = "devotional",
        displayName = "Devotional",
        suggestedStyle = ArtisticBackdropStyle.FLORAL_GEOMETRY,
        speedScale = 0.70f,
        energyScale = 0.80f
    ),
    AMBIENT(
        id = "ambient",
        displayName = "Ambient",
        suggestedStyle = ArtisticBackdropStyle.COSMIC_FLOW,
        speedScale = 0.65f,
        energyScale = 0.74f
    ),
    BALANCED(
        id = "balanced",
        displayName = "Balanced",
        suggestedStyle = ArtisticBackdropStyle.FLUID_COLOR_WAVES,
        speedScale = 1.0f,
        energyScale = 1.0f
    );

    companion object {
        private val byId: Map<String, MusicCharacterProfile> = entries.associateBy { it.id }
        fun fromId(id: String?): MusicCharacterProfile = id?.let { byId[it] } ?: BALANCED
    }
}

/**
 * Legacy scale mode kept for backward compatibility with existing presets and settings.
 */
enum class BackdropImageScaleMode(
    val id: String,
    val displayName: String,
    val shortLabel: String
) {
    FILL_CROP("fill_crop", "Fill & Crop", "Fill"),
    FIT_CENTER("fit_center", "Fit Centered", "Fit"),
    ZOOMED_IMMERSIVE("zoomed_immersive", "Zoomed Fill", "Zoomed"),
    TOP_FOCUS("top_focus", "Top Focus", "Top");

    companion object {
        private val byId: Map<String, BackdropImageScaleMode> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropImageScaleMode = id?.let { byId[it] } ?: FILL_CROP
    }
}

/**
 * Studio crop & framing modes preserving original artwork aspect ratio without distortion.
 */
enum class BackdropCropMode(
    val id: String,
    val displayName: String,
    val shortLabel: String
) {
    FILL_SCREEN("fill_screen", "Fill Screen", "Fill"),
    FIT_IMAGE("fit_image", "Fit Image", "Fit"),
    CENTER_CROP("center_crop", "Center Crop", "Center"),
    ASPECT_FILL("aspect_fill", "Aspect Fill", "Aspect"),
    CUSTOM_CROP("custom_crop", "Custom Crop", "Custom");

    companion object {
        private val byId: Map<String, BackdropCropMode> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropCropMode = id?.let { byId[it] } ?: FILL_SCREEN

        fun fromLegacyScaleMode(mode: BackdropImageScaleMode): BackdropCropMode = when (mode) {
            BackdropImageScaleMode.FILL_CROP -> FILL_SCREEN
            BackdropImageScaleMode.FIT_CENTER -> FIT_IMAGE
            BackdropImageScaleMode.ZOOMED_IMMERSIVE -> ASPECT_FILL
            BackdropImageScaleMode.TOP_FOCUS -> CENTER_CROP
        }
    }
}

enum class BackdropBackgroundAlignment(
    val id: String,
    val displayName: String
) {
    CENTER("center", "Center"),
    TOP_CENTER("top_center", "Top"),
    BOTTOM_CENTER("bottom_center", "Bottom"),
    CENTER_START("center_start", "Left"),
    CENTER_END("center_end", "Right"),
    TOP_START("top_start", "Top Left"),
    TOP_END("top_end", "Top Right"),
    BOTTOM_START("bottom_start", "Bottom Left"),
    BOTTOM_END("bottom_end", "Bottom Right");

    companion object {
        private val byId: Map<String, BackdropBackgroundAlignment> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropBackgroundAlignment = id?.let { byId[it] } ?: CENTER
    }
}

enum class BackdropBlurDirection(
    val id: String,
    val displayName: String
) {
    UNIFORM("uniform", "Uniform"),
    HORIZONTAL("horizontal", "Horizontal"),
    VERTICAL("vertical", "Vertical"),
    RADIAL_SOFT("radial_soft", "Edge Soft");

    companion object {
        private val byId: Map<String, BackdropBlurDirection> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropBlurDirection = id?.let { byId[it] } ?: UNIFORM
    }
}

enum class BackdropOverlayType(
    val id: String,
    val displayName: String
) {
    NONE("none", "None"),
    BLACK("black", "Black"),
    WHITE("white", "White"),
    CUSTOM_SOLID("custom_solid", "Solid Color"),
    ALBUM_ART_COLOR("album_art_color", "Album Color"),
    GRADIENT("gradient", "Gradient"),
    MULTI_COLOR_GRADIENT("multi_color_gradient", "Multi-Color"),
    DARK_CINEMATIC("dark_cinematic", "Dark Cinematic");

    companion object {
        private val byId: Map<String, BackdropOverlayType> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropOverlayType = id?.let { byId[it] } ?: DARK_CINEMATIC
    }
}

enum class BackdropOverlayBlendMode(
    val id: String,
    val displayName: String
) {
    NORMAL("normal", "Normal"),
    MULTIPLY("multiply", "Multiply"),
    SCREEN("screen", "Screen"),
    OVERLAY("overlay", "Overlay"),
    SOFT_LIGHT("soft_light", "Soft Light");

    companion object {
        private val byId: Map<String, BackdropOverlayBlendMode> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropOverlayBlendMode = id?.let { byId[it] } ?: NORMAL
    }
}

enum class BackdropAnimationDirection(
    val id: String,
    val displayName: String
) {
    CLOCKWISE("clockwise", "Clockwise"),
    COUNTER_CLOCKWISE("counter_clockwise", "Counter-CW"),
    LEFT_TO_RIGHT("left_to_right", "Left → Right"),
    RIGHT_TO_LEFT("right_to_left", "Right → Left"),
    TOP_TO_BOTTOM("top_to_bottom", "Top → Bottom"),
    BOTTOM_TO_TOP("bottom_to_top", "Bottom → Top");

    companion object {
        private val byId: Map<String, BackdropAnimationDirection> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropAnimationDirection = id?.let { byId[it] } ?: LEFT_TO_RIGHT
    }
}

enum class BackdropQualityTier(
    val id: String,
    val displayName: String,
    val maxDisplayEdgePx: Int,
    val maxBlurEdgePx: Int,
    val maxBlurRadiusDp: Float
) {
    PERFORMANCE("performance", "Performance", 320, 72, 24f),
    BALANCED("balanced", "Balanced", 512, 112, 36f),
    HIGH("high", "High", 768, 160, 48f);

    companion object {
        private val byId: Map<String, BackdropQualityTier> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropQualityTier = id?.let { byId[it] } ?: BALANCED
    }
}

enum class BackdropCrossfadeStyle(
    val id: String,
    val displayName: String
) {
    SMOOTH_CROSSFADE("smooth", "Smooth Crossfade"),
    DIP_TO_DARK("dip_dark", "Soft Dip"),
    INSTANT("instant", "Instant");

    companion object {
        private val byId: Map<String, BackdropCrossfadeStyle> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropCrossfadeStyle = id?.let { byId[it] } ?: SMOOTH_CROSSFADE
    }
}

enum class BackdropGradientDirection(
    val id: String,
    val displayName: String,
    val shortLabel: String
) {
    TOP_TO_BOTTOM("top_bottom", "Top to Bottom", "Top ↓"),
    BOTTOM_TO_TOP("bottom_top", "Bottom to Top", "Bottom ↑"),
    LEFT_TO_RIGHT("left_right", "Left to Right", "Left →"),
    RIGHT_TO_LEFT("right_left", "Right to Left", "Right ←"),
    DIAGONAL_TL_BR("diag_tl_br", "Diagonal ↘", "Diag ↘"),
    DIAGONAL_TR_BL("diag_tr_bl", "Diagonal ↙", "Diag ↙"),
    CENTER_RADIAL("center_radial", "Center Out", "Center");

    companion object {
        private val byId: Map<String, BackdropGradientDirection> = entries.associateBy { it.id }
        fun fromId(id: String?): BackdropGradientDirection = id?.let { byId[it] } ?: TOP_TO_BOTTOM
    }
}

object BackdropPresetIds {
    // Built-in Artistic Dynamic Backdrop presets
    const val ART_AURORA_DREAM = "builtin_art_aurora_dream"
    const val ART_FLUID_MOTION = "builtin_art_fluid_motion"
    const val ART_INK_UNIVERSE = "builtin_art_ink_universe"
    const val ART_CHROMATIC_PULSE = "builtin_art_chromatic_pulse"
    const val ART_DREAMSCAPE = "builtin_art_dreamscape"
    const val ART_CINEMATIC_DEPTH = "builtin_art_cinematic_depth"
    const val ART_NEON_FLOW = "builtin_art_neon_flow"
    const val ART_DEEP_OCEAN = "builtin_art_deep_ocean"
    const val ART_GOLDEN_ATMOSPHERE = "builtin_art_golden_atmosphere"
    const val ART_CANVAS_MOTION = "builtin_art_canvas_motion"
    const val ART_MINIMAL_AMBIENT = "builtin_art_minimal_ambient"
    const val ART_MUSIC_ENERGY = "builtin_art_music_energy"
    const val ART_COSMIC_NEBULA = "builtin_art_cosmic_nebula"
    const val ART_BOTANICAL_GLOW = "builtin_art_botanical_glow"
    const val ART_CRYSTAL_FROST = "builtin_art_crystal_frost"
    const val ART_MUSICAL_FLOW = "builtin_art_musical_flow"

    // Actual Album Art presets
    const val ORIGINAL_ALBUM_ART = "builtin_original_album_art"
    const val FULL_COVER = "builtin_full_cover"
    const val SOFT_BLUR = "builtin_soft_blur"
    const val DYNAMIC_ALBUM_ART = "builtin_dynamic_album_art"
    const val CINEMATIC_DARK = "builtin_cinematic_dark"
    const val DARK_FADE = "builtin_dark_fade"
    const val MINIMAL = "builtin_minimal"
    const val MONOCHROME = "builtin_monochrome"
    const val CUSTOM = "builtin_custom"

    // Legacy IDs preserved for backward-compatible lookups
    const val AURORA = "builtin_aurora"
    const val OCEAN = "builtin_ocean"
    const val MIDNIGHT = "builtin_midnight"
    const val SUNSET = "builtin_sunset"
    const val NEON = "builtin_neon"
    const val DEEP_PURPLE = "builtin_deep_purple"
}

/**
 * Full configuration describing how a backdrop renders across all album-art, artistic,
 * music-synchronized movement, and studio adjustment categories.
 *
 * CRITICAL DEFAULT: [enabled] and [musicSyncEnabled] default to `false` for every new
 * installation so MAYUR uses its original backgrounds with zero backdrop processing until
 * the user explicitly enables Dynamic Backdrop.
 */
@Immutable
data class BackdropConfiguration(
    val enabled: Boolean = false,
    val useActualAlbumArtImage: Boolean = true,
    val artworkStyle: BackdropArtworkStyle = BackdropArtworkStyle.AMBIENT_COVER,
    val imageScaleMode: BackdropImageScaleMode = BackdropImageScaleMode.FILL_CROP,
    val useAlbumArtColors: Boolean = true,
    val style: BackdropStyle = BackdropStyle.SOFT_GRADIENT,
    val primaryColorArgb: Int = 0xFF7B4A58.toInt(),
    val secondaryColorArgb: Int = 0xFF2B3552.toInt(),
    val tertiaryColorArgb: Int = 0xFF1F4C5A.toInt(),
    val gradientDirection: BackdropGradientDirection = BackdropGradientDirection.TOP_TO_BOTTOM,
    val gradientIntensity: Float = 0.65f,

    // --- Artistic Backdrop & Combination Mode ---
    val combinationMode: BackdropCombinationMode = BackdropCombinationMode.ALBUM_ART_ONLY,
    val artisticStyle: ArtisticBackdropStyle = ArtisticBackdropStyle.FLUID_COLOR_WAVES,
    val artisticIntensity: Float = 0.78f,
    val artisticBlendIntensity: Float = 0.56f,
    val autoMusicStyleSelection: Boolean = false,
    val performancePreset: BackdropPerformancePreset = BackdropPerformancePreset.BALANCED,
    val patternComplexity: Float = 0.62f,
    val glowIntensity: Float = 0.68f,
    val backgroundDarkness: Float = 0.42f,

    // --- Music-Synchronized Movement & Motion Controls ---
    val musicSyncEnabled: Boolean = false,
    val reduceMotionOverride: Boolean = false,
    val movementPresetLevel: MovementPresetLevel = MovementPresetLevel.BALANCED,
    val movementIntensity: Float = 0.58f,
    val musicSensitivity: Float = 0.65f,
    val bassResponse: Float = 0.72f,
    val midrangeResponse: Float = 0.56f,
    val trebleResponse: Float = 0.52f,
    val beatResponse: Float = 0.64f,
    val particleDensity: Float = 0.55f,
    val waveAmplitude: Float = 0.58f,
    val colorBloomIntensity: Float = 0.62f,
    val backgroundDepth: Float = 0.60f,
    val animationSmoothness: Float = 0.72f,

    // --- Per-Style Functional Artistic Controls ---
    val flowSpeed: Float = 0.55f,
    val flowDirection: BackdropAnimationDirection = BackdropAnimationDirection.LEFT_TO_RIGHT,
    val fluidSoftness: Float = 0.62f,
    val colorBlending: Float = 0.65f,
    val auroraRibbonIntensity: Float = 0.68f,
    val auroraLayerCount: Int = 4,
    val inkDiffusionSpeed: Float = 0.52f,
    val inkSpreadRadius: Float = 0.62f,
    val inkColorDensity: Float = 0.65f,
    val waveCount: Int = 4,
    val waveFrequency: Float = 0.52f,
    val particleSize: Float = 0.52f,
    val cinematicDarkness: Float = 0.58f,
    val fractalComplexity: Float = 0.54f,

    // --- Crop & Position ---
    val cropMode: BackdropCropMode = BackdropCropMode.FILL_SCREEN,
    val horizontalPosition: Float = 0.5f,
    val verticalPosition: Float = 0.5f,
    val imageScale: Float = 1.0f,
    val cropWidthFraction: Float = 1.0f,
    val cropHeightFraction: Float = 1.0f,
    val offsetXFraction: Float = 0.0f,
    val offsetYFraction: Float = 0.0f,
    val showCropGrid: Boolean = false,
    val backgroundAlignment: BackdropBackgroundAlignment = BackdropBackgroundAlignment.CENTER,

    // --- Blur ---
    val blurIntensity: Float = 0.45f,
    val blurRadiusDp: Float = 16.0f,
    val backgroundSoftness: Float = 0.20f,
    val blurDirection: BackdropBlurDirection = BackdropBlurDirection.UNIFORM,

    // --- Fade & Transparency (imageOpacity is strictly independent from overlayOpacity) ---
    val imageOpacity: Float = 0.86f,
    val backgroundOpacity: Float = 0.86f,
    val backgroundFade: Float = 0.0f,
    val topFade: Float = 0.0f,
    val bottomFade: Float = 0.0f,
    val leftFade: Float = 0.0f,
    val rightFade: Float = 0.0f,
    val centerFade: Float = 0.0f,
    val edgeFade: Float = 0.0f,
    val darkFadeOverlay: Float = 0.0f,
    val lightFadeOverlay: Float = 0.0f,
    val fadeDirection: BackdropGradientDirection = BackdropGradientDirection.TOP_TO_BOTTOM,

    // --- Color & Image Adjustments (13 independent controls) ---
    val backgroundBrightness: Float = 0.94f,
    val contrast: Float = 1.0f,
    val backgroundSaturation: Float = 1.06f,
    val temperature: Float = 0.0f,
    val tint: Float = 0.0f,
    val exposure: Float = 0.0f,
    val highlights: Float = 0.0f,
    val shadows: Float = 0.0f,
    val gamma: Float = 1.0f,
    val vibrance: Float = 0.0f,
    val grayscale: Float = 0.0f,
    val vignette: Float = 0.0f,
    val sharpness: Float = 0.0f,

    // --- Overlay Customization (independent from image brightness & opacity) ---
    val overlayType: BackdropOverlayType = BackdropOverlayType.DARK_CINEMATIC,
    val overlayOpacity: Float = 0.44f,
    val overlayColorArgb: Int = 0xFF0A0C12.toInt(),
    val overlaySecondaryColorArgb: Int = 0xFF1F2A44.toInt(),
    val overlayGradientDirection: BackdropGradientDirection = BackdropGradientDirection.TOP_TO_BOTTOM,
    val overlayGradientIntensity: Float = 0.65f,
    val overlayBlendMode: BackdropOverlayBlendMode = BackdropOverlayBlendMode.NORMAL,
    val darkOverlayIntensity: Float = 0.44f,
    val colorOverlayIntensity: Float = 0.24f,

    // --- Ambient Effects ---
    val animationEnabled: Boolean = true,
    val animationSpeed: Float = 0.50f,
    val ambientColorGlowEnabled: Boolean = true,
    val ambientGlowIntensity: Float = 0.50f,
    val ambientGlowSpeed: Float = 0.50f,
    val edgeLightingEnabled: Boolean = false,
    val edgeLightingIntensity: Float = 0.45f,
    val edgeLightingSpeed: Float = 0.50f,
    val edgeLightingDirection: BackdropAnimationDirection = BackdropAnimationDirection.CLOCKWISE,
    val ambientColorMovementEnabled: Boolean = false,
    val ambientColorMovementIntensity: Float = 0.40f,
    val ambientColorMovementSpeed: Float = 0.45f,
    val ambientColorMovementDirection: BackdropAnimationDirection = BackdropAnimationDirection.LEFT_TO_RIGHT,
    val lightSweepEnabled: Boolean = false,
    val lightSweepIntensity: Float = 0.35f,
    val lightSweepSpeed: Float = 0.40f,
    val lightSweepDirection: BackdropAnimationDirection = BackdropAnimationDirection.LEFT_TO_RIGHT,
    val slowColorTransitionsEnabled: Boolean = true,
    val slowColorTransitionSpeed: Float = 0.50f,
    val gentleBackgroundAnimationEnabled: Boolean = false,
    val gentleBackgroundAnimationIntensity: Float = 0.35f,
    val gentleBackgroundAnimationSpeed: Float = 0.40f,

    // --- Advanced Quality & Transition Controls ---
    val maxBlurQuality: BackdropQualityTier = BackdropQualityTier.BALANCED,
    val imageRenderingQuality: BackdropQualityTier = BackdropQualityTier.BALANCED,
    val gradientSmoothness: Float = 0.70f,
    val edgeFeathering: Float = 0.0f,
    val noiseReduction: Float = 0.0f,
    val transitionDurationMs: Int = 640,
    val crossfadeStyle: BackdropCrossfadeStyle = BackdropCrossfadeStyle.SMOOTH_CROSSFADE,

    val presetId: String = BackdropPresetIds.DYNAMIC_ALBUM_ART
) {
    val effectiveArtisticStyle: ArtisticBackdropStyle
        get() = combinationMode.forcedArtisticStyle ?: artisticStyle

    val showsAlbumArtLayer: Boolean
        get() = combinationMode.showsAlbumArt && useActualAlbumArtImage

    val showsArtisticLayer: Boolean
        get() = combinationMode.showsArtisticLayer

    val activeStyleDisplayName: String
        get() = when (combinationMode) {
            BackdropCombinationMode.ALBUM_ART_ONLY ->
                if (useActualAlbumArtImage) artworkStyle.displayName else style.displayName
            BackdropCombinationMode.ARTISTIC_COLORS_ONLY ->
                artisticStyle.displayName
            else -> combinationMode.displayName
        }

    val hasAnyAmbientMotionEnabled: Boolean
        get() = !reduceMotionOverride && (
            musicSyncEnabled ||
                (animationEnabled && (
                    combinationMode.showsArtisticLayer ||
                        ambientColorGlowEnabled ||
                        edgeLightingEnabled ||
                        ambientColorMovementEnabled ||
                        lightSweepEnabled ||
                        gentleBackgroundAnimationEnabled ||
                        artworkStyle == BackdropArtworkStyle.AMBIENT_COVER
                    ))
            )

    val requiresCpuPixelProcessing: Boolean
        get() = kotlin.math.abs(highlights) > 0.02f ||
            kotlin.math.abs(shadows) > 0.02f ||
            kotlin.math.abs(gamma - 1.0f) > 0.02f ||
            kotlin.math.abs(vibrance) > 0.02f ||
            kotlin.math.abs(sharpness) > 0.02f ||
            noiseReduction > 0.02f

    fun applyMovementPreset(level: MovementPresetLevel): BackdropConfiguration = when (level) {
        MovementPresetLevel.LOW -> copy(
            movementPresetLevel = MovementPresetLevel.LOW,
            movementIntensity = 0.30f,
            animationSpeed = 0.32f,
            musicSensitivity = 0.40f,
            bassResponse = 0.42f,
            midrangeResponse = 0.36f,
            trebleResponse = 0.32f,
            beatResponse = 0.35f,
            particleDensity = 0.32f,
            waveAmplitude = 0.34f,
            colorBloomIntensity = 0.38f,
            backgroundDepth = 0.45f,
            animationSmoothness = 0.86f,
            transitionDurationMs = 900
        )
        MovementPresetLevel.BALANCED -> copy(
            movementPresetLevel = MovementPresetLevel.BALANCED,
            movementIntensity = 0.58f,
            animationSpeed = 0.52f,
            musicSensitivity = 0.65f,
            bassResponse = 0.72f,
            midrangeResponse = 0.56f,
            trebleResponse = 0.52f,
            beatResponse = 0.64f,
            particleDensity = 0.55f,
            waveAmplitude = 0.58f,
            colorBloomIntensity = 0.62f,
            backgroundDepth = 0.60f,
            animationSmoothness = 0.72f,
            transitionDurationMs = 640
        )
        MovementPresetLevel.HIGH -> copy(
            movementPresetLevel = MovementPresetLevel.HIGH,
            movementIntensity = 0.88f,
            animationSpeed = 0.88f,
            musicSensitivity = 0.90f,
            bassResponse = 0.94f,
            midrangeResponse = 0.78f,
            trebleResponse = 0.82f,
            beatResponse = 0.90f,
            particleDensity = 0.84f,
            waveAmplitude = 0.86f,
            colorBloomIntensity = 0.88f,
            backgroundDepth = 0.82f,
            animationSmoothness = 0.56f,
            transitionDurationMs = 420
        )
        MovementPresetLevel.CUSTOM -> copy(movementPresetLevel = MovementPresetLevel.CUSTOM)
    }.sanitized()

    fun applyPerformancePreset(preset: BackdropPerformancePreset): BackdropConfiguration = when (preset) {
        BackdropPerformancePreset.LOW -> copy(
            performancePreset = BackdropPerformancePreset.LOW,
            patternComplexity = 0.38f,
            particleDensity = 0.34f,
            glowIntensity = 0.50f,
            maxBlurQuality = BackdropQualityTier.PERFORMANCE,
            imageRenderingQuality = BackdropQualityTier.PERFORMANCE
        )
        BackdropPerformancePreset.BALANCED -> copy(
            performancePreset = BackdropPerformancePreset.BALANCED,
            patternComplexity = 0.62f,
            particleDensity = 0.55f,
            glowIntensity = 0.68f,
            maxBlurQuality = BackdropQualityTier.BALANCED,
            imageRenderingQuality = BackdropQualityTier.BALANCED
        )
        BackdropPerformancePreset.HIGH -> copy(
            performancePreset = BackdropPerformancePreset.HIGH,
            patternComplexity = 0.90f,
            particleDensity = 0.84f,
            glowIntensity = 0.86f,
            maxBlurQuality = BackdropQualityTier.HIGH,
            imageRenderingQuality = BackdropQualityTier.HIGH
        )
        BackdropPerformancePreset.CUSTOM -> copy(performancePreset = BackdropPerformancePreset.CUSTOM)
    }.sanitized()

    fun sanitized(): BackdropConfiguration = copy(
        gradientIntensity = gradientIntensity.coerceIn(0.05f, 1.0f),
        artisticIntensity = artisticIntensity.coerceIn(0.0f, 1.0f),
        artisticBlendIntensity = artisticBlendIntensity.coerceIn(0.0f, 1.0f),
        patternComplexity = patternComplexity.coerceIn(0.15f, 1.0f),
        glowIntensity = glowIntensity.coerceIn(0.0f, 1.0f),
        backgroundDarkness = backgroundDarkness.coerceIn(0.0f, 1.0f),
        movementIntensity = movementIntensity.coerceIn(0.0f, 1.0f),
        musicSensitivity = musicSensitivity.coerceIn(0.0f, 1.0f),
        bassResponse = bassResponse.coerceIn(0.0f, 1.0f),
        midrangeResponse = midrangeResponse.coerceIn(0.0f, 1.0f),
        trebleResponse = trebleResponse.coerceIn(0.0f, 1.0f),
        beatResponse = beatResponse.coerceIn(0.0f, 1.0f),
        particleDensity = particleDensity.coerceIn(0.10f, 1.0f),
        waveAmplitude = waveAmplitude.coerceIn(0.10f, 1.0f),
        colorBloomIntensity = colorBloomIntensity.coerceIn(0.0f, 1.0f),
        backgroundDepth = backgroundDepth.coerceIn(0.0f, 1.0f),
        animationSmoothness = animationSmoothness.coerceIn(0.10f, 1.0f),
        flowSpeed = flowSpeed.coerceIn(0.10f, 1.50f),
        fluidSoftness = fluidSoftness.coerceIn(0.10f, 1.0f),
        colorBlending = colorBlending.coerceIn(0.10f, 1.0f),
        auroraRibbonIntensity = auroraRibbonIntensity.coerceIn(0.10f, 1.0f),
        auroraLayerCount = auroraLayerCount.coerceIn(2, 6),
        inkDiffusionSpeed = inkDiffusionSpeed.coerceIn(0.10f, 1.50f),
        inkSpreadRadius = inkSpreadRadius.coerceIn(0.15f, 1.0f),
        inkColorDensity = inkColorDensity.coerceIn(0.15f, 1.0f),
        waveCount = waveCount.coerceIn(2, 8),
        waveFrequency = waveFrequency.coerceIn(0.15f, 1.50f),
        particleSize = particleSize.coerceIn(0.15f, 1.0f),
        cinematicDarkness = cinematicDarkness.coerceIn(0.0f, 1.0f),
        fractalComplexity = fractalComplexity.coerceIn(0.15f, 1.0f),
        horizontalPosition = horizontalPosition.coerceIn(0.0f, 1.0f),
        verticalPosition = verticalPosition.coerceIn(0.0f, 1.0f),
        imageScale = imageScale.coerceIn(0.50f, 3.50f),
        cropWidthFraction = cropWidthFraction.coerceIn(0.25f, 1.0f),
        cropHeightFraction = cropHeightFraction.coerceIn(0.25f, 1.0f),
        offsetXFraction = offsetXFraction.coerceIn(-0.50f, 0.50f),
        offsetYFraction = offsetYFraction.coerceIn(-0.50f, 0.50f),
        blurIntensity = blurIntensity.coerceIn(0.0f, 1.0f),
        blurRadiusDp = blurRadiusDp.coerceIn(0.0f, 48.0f),
        backgroundSoftness = backgroundSoftness.coerceIn(0.0f, 1.0f),
        imageOpacity = imageOpacity.coerceIn(0.0f, 1.0f),
        backgroundOpacity = backgroundOpacity.coerceIn(0.10f, 1.0f),
        backgroundFade = backgroundFade.coerceIn(0.0f, 1.0f),
        topFade = topFade.coerceIn(0.0f, 1.0f),
        bottomFade = bottomFade.coerceIn(0.0f, 1.0f),
        leftFade = leftFade.coerceIn(0.0f, 1.0f),
        rightFade = rightFade.coerceIn(0.0f, 1.0f),
        centerFade = centerFade.coerceIn(0.0f, 1.0f),
        edgeFade = edgeFade.coerceIn(0.0f, 1.0f),
        darkFadeOverlay = darkFadeOverlay.coerceIn(0.0f, 1.0f),
        lightFadeOverlay = lightFadeOverlay.coerceIn(0.0f, 1.0f),
        backgroundBrightness = backgroundBrightness.coerceIn(0.30f, 1.70f),
        contrast = contrast.coerceIn(0.40f, 1.80f),
        backgroundSaturation = backgroundSaturation.coerceIn(0.0f, 2.0f),
        temperature = temperature.coerceIn(-1.0f, 1.0f),
        tint = tint.coerceIn(-1.0f, 1.0f),
        exposure = exposure.coerceIn(-1.5f, 1.5f),
        highlights = highlights.coerceIn(-1.0f, 1.0f),
        shadows = shadows.coerceIn(-1.0f, 1.0f),
        gamma = gamma.coerceIn(0.50f, 2.0f),
        vibrance = vibrance.coerceIn(-1.0f, 1.0f),
        grayscale = grayscale.coerceIn(0.0f, 1.0f),
        vignette = vignette.coerceIn(0.0f, 1.0f),
        sharpness = sharpness.coerceIn(-1.0f, 1.0f),
        overlayOpacity = overlayOpacity.coerceIn(0.0f, 0.95f),
        overlayGradientIntensity = overlayGradientIntensity.coerceIn(0.0f, 1.0f),
        darkOverlayIntensity = darkOverlayIntensity.coerceIn(0.0f, 0.92f),
        colorOverlayIntensity = colorOverlayIntensity.coerceIn(0.0f, 0.85f),
        ambientGlowIntensity = ambientGlowIntensity.coerceIn(0.0f, 1.0f),
        ambientGlowSpeed = ambientGlowSpeed.coerceIn(0.15f, 1.50f),
        edgeLightingIntensity = edgeLightingIntensity.coerceIn(0.0f, 1.0f),
        edgeLightingSpeed = edgeLightingSpeed.coerceIn(0.15f, 1.50f),
        ambientColorMovementIntensity = ambientColorMovementIntensity.coerceIn(0.0f, 1.0f),
        ambientColorMovementSpeed = ambientColorMovementSpeed.coerceIn(0.15f, 1.50f),
        lightSweepIntensity = lightSweepIntensity.coerceIn(0.0f, 1.0f),
        lightSweepSpeed = lightSweepSpeed.coerceIn(0.15f, 1.50f),
        slowColorTransitionSpeed = slowColorTransitionSpeed.coerceIn(0.15f, 1.50f),
        gentleBackgroundAnimationIntensity = gentleBackgroundAnimationIntensity.coerceIn(0.0f, 1.0f),
        gentleBackgroundAnimationSpeed = gentleBackgroundAnimationSpeed.coerceIn(0.15f, 1.50f),
        animationSpeed = animationSpeed.coerceIn(0.15f, 1.50f),
        gradientSmoothness = gradientSmoothness.coerceIn(0.0f, 1.0f),
        edgeFeathering = edgeFeathering.coerceIn(0.0f, 1.0f),
        noiseReduction = noiseReduction.coerceIn(0.0f, 1.0f),
        transitionDurationMs = transitionDurationMs.coerceIn(0, 2000)
    )

    companion object {
        fun defaultGlobal(): BackdropConfiguration = BackdropConfiguration()
    }
}

/**
 * Per-screen override wrapper.
 * When [useGlobalSettings] is true, the screen inherits global (or parent screen) settings dynamically.
 */
@Immutable
data class PerScreenBackdropSettings(
    val screenId: String,
    val useGlobalSettings: Boolean = true,
    val config: BackdropConfiguration = BackdropConfiguration.defaultGlobal()
)

@Immutable
data class BackdropPreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val config: BackdropConfiguration
)

/**
 * Complete persisted backdrop customization state.
 */
@Immutable
data class DynamicBackdropSettingsState(
    val globalConfig: BackdropConfiguration = BackdropConfiguration.defaultGlobal(),
    val screenOverrides: Map<String, PerScreenBackdropSettings> = emptyMap(),
    val customPresets: List<BackdropPreset> = emptyList()
) {
    val allPresets: List<BackdropPreset>
        get() = BuiltInBackdropPresets.all + customPresets

    /**
     * Master Dynamic Backdrop toggle. When false, MAYUR uses its original backgrounds everywhere,
     * skips artwork/palette extraction, skips music analysis, and preserves all saved overrides.
     */
    val isMasterEnabled: Boolean
        get() = globalConfig.enabled

    /**
     * True only when the master backdrop feature is enabled AND either the global configuration or
     * at least one active per-screen override has Music-Synchronized Movement turned on.
     */
    val isAnyMusicSyncEnabled: Boolean
        get() = isMasterEnabled && (
            globalConfig.musicSyncEnabled ||
                screenOverrides.values.any { !it.useGlobalSettings && it.config.enabled && it.config.musicSyncEnabled }
            )

    /**
     * Resolves the saved [BackdropConfiguration] for [screenId] preserving its customized parameters
     * regardless of the master switch (used by Settings / Studio editors and Copy Settings).
     */
    fun resolveSavedConfigForScreen(screenId: BackdropScreenId): BackdropConfiguration {
        val direct = screenOverrides[screenId.id]
        if (direct != null && !direct.useGlobalSettings) {
            return direct.config.sanitized()
        }
        val parentId = screenId.parentScreenId
        if (parentId != null) {
            val parentOverride = screenOverrides[parentId]
            if (parentOverride != null && !parentOverride.useGlobalSettings) {
                return parentOverride.config.sanitized()
            }
        }
        return globalConfig.sanitized()
    }

    /**
     * Resolves the effective runtime [BackdropConfiguration] for [screenId] using clear inheritance:
     * 1. Explicit per-screen override (`useGlobalSettings == false`)
     * 2. Parent screen override (e.g., Orbit/Around/Wide/Hall inherit Audio Studio if customized)
     * 3. Global default configuration
     *
     * When the master Dynamic Backdrop switch (`globalConfig.enabled`) is OFF, returns the resolved
     * configuration with `enabled = false` and `musicSyncEnabled = false` so no backdrop renders or
     * animates while all saved settings stay intact for re-enabling.
     */
    fun resolveForScreen(screenId: BackdropScreenId): BackdropConfiguration {
        val saved = resolveSavedConfigForScreen(screenId)
        return if (!globalConfig.enabled) {
            saved.copy(enabled = false, musicSyncEnabled = false)
        } else {
            saved
        }
    }

    fun isScreenCustomized(screenId: BackdropScreenId): Boolean {
        val direct = screenOverrides[screenId.id]
        return direct != null && !direct.useGlobalSettings
    }

    fun customizedScreenCount(): Int = screenOverrides.values.count { !it.useGlobalSettings }
}

/**
 * Coordinated palette extracted from the currently playing track's album art,
 * clamped for smooth, contrast-safe background rendering on both light and dark themes.
 */
@Immutable
data class ExtractedBackdropPalette(
    val dominant: Color,
    val secondary: Color,
    val complementary: Color,
    val deepBase: Color,
    val highlight: Color,
    val artworkKey: String = "default",
    val isFallback: Boolean = true,
    val isMonochrome: Boolean = false
) {
    companion object {
        fun default(artworkKey: String = "default"): ExtractedBackdropPalette = ExtractedBackdropPalette(
            dominant = Color(0xFF6B4248),
            secondary = Color(0xFF28334A),
            complementary = Color(0xFF2C5B66),
            deepBase = Color(0xFF141114),
            highlight = SonoraDustyRose,
            artworkKey = artworkKey,
            isFallback = true,
            isMonochrome = false
        )

        fun fromManualConfig(config: BackdropConfiguration): ExtractedBackdropPalette {
            val primary = Color(config.primaryColorArgb)
            val secondary = Color(config.secondaryColorArgb)
            val tertiary = Color(config.tertiaryColorArgb)
            val deep = Color(
                red = (primary.red * 0.16f + secondary.red * 0.10f).coerceIn(0.03f, 0.24f),
                green = (primary.green * 0.16f + secondary.green * 0.10f).coerceIn(0.03f, 0.24f),
                blue = (primary.blue * 0.16f + secondary.blue * 0.10f).coerceIn(0.04f, 0.26f),
                alpha = 1f
            )
            val hi = Color(
                red = (primary.red * 0.72f + 0.28f).coerceIn(0f, 1f),
                green = (primary.green * 0.72f + 0.28f).coerceIn(0f, 1f),
                blue = (primary.blue * 0.72f + 0.28f).coerceIn(0f, 1f),
                alpha = 1f
            )
            return ExtractedBackdropPalette(
                dominant = primary,
                secondary = secondary,
                complementary = tertiary,
                deepBase = deep,
                highlight = hi,
                artworkKey = "manual_${config.primaryColorArgb}_${config.secondaryColorArgb}_${config.tertiaryColorArgb}",
                isFallback = false,
                isMonochrome = false
            )
        }
    }
}

/**
 * Curated built-in presets covering all 12 artistic album-art styles plus actual-cover treatments.
 */
object BuiltInBackdropPresets {
    val artisticPresets: List<BackdropPreset> = listOf(
        BackdropPreset(
            id = BackdropPresetIds.ART_AURORA_DREAM,
            name = "Aurora Dream",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.AURORA_FLOW,
                artisticIntensity = 0.86f,
                artisticBlendIntensity = 0.62f,
                patternComplexity = 0.72f,
                glowIntensity = 0.78f,
                backgroundDarkness = 0.42f,
                musicSyncEnabled = true,
                movementPresetLevel = MovementPresetLevel.BALANCED,
                movementIntensity = 0.62f,
                auroraRibbonIntensity = 0.82f,
                auroraLayerCount = 5,
                colorBloomIntensity = 0.70f,
                backgroundDepth = 0.72f,
                darkOverlayIntensity = 0.34f,
                overlayOpacity = 0.32f,
                animationEnabled = true,
                animationSpeed = 0.52f,
                presetId = BackdropPresetIds.ART_AURORA_DREAM
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_FLUID_MOTION,
            name = "Fluid Motion",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.FLUID_COLOR_WAVES,
                artisticIntensity = 0.86f,
                artisticBlendIntensity = 0.65f,
                patternComplexity = 0.70f,
                glowIntensity = 0.76f,
                backgroundDarkness = 0.38f,
                musicSyncEnabled = true,
                movementPresetLevel = MovementPresetLevel.BALANCED,
                movementIntensity = 0.66f,
                flowSpeed = 0.68f,
                fluidSoftness = 0.74f,
                colorBlending = 0.78f,
                colorBloomIntensity = 0.68f,
                darkOverlayIntensity = 0.32f,
                overlayOpacity = 0.30f,
                animationEnabled = true,
                animationSpeed = 0.58f,
                presetId = BackdropPresetIds.ART_FLUID_MOTION
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_INK_UNIVERSE,
            name = "Ink Universe",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ALBUM_ART_INK_FLOW,
                artisticStyle = ArtisticBackdropStyle.INK_FLOW,
                artisticIntensity = 0.82f,
                artisticBlendIntensity = 0.62f,
                patternComplexity = 0.68f,
                glowIntensity = 0.68f,
                backgroundDarkness = 0.48f,
                imageOpacity = 0.44f,
                blurIntensity = 0.55f,
                blurRadiusDp = 20.0f,
                musicSyncEnabled = true,
                movementIntensity = 0.56f,
                inkDiffusionSpeed = 0.64f,
                inkSpreadRadius = 0.76f,
                inkColorDensity = 0.78f,
                darkOverlayIntensity = 0.38f,
                overlayOpacity = 0.36f,
                animationEnabled = true,
                animationSpeed = 0.48f,
                presetId = BackdropPresetIds.ART_INK_UNIVERSE
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_CHROMATIC_PULSE,
            name = "Chromatic Pulse",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.ENERGY_SPECTRUM,
                artisticIntensity = 0.88f,
                artisticBlendIntensity = 0.68f,
                patternComplexity = 0.76f,
                glowIntensity = 0.84f,
                backgroundDarkness = 0.44f,
                musicSyncEnabled = true,
                movementPresetLevel = MovementPresetLevel.HIGH,
                movementIntensity = 0.78f,
                musicSensitivity = 0.80f,
                bassResponse = 0.86f,
                beatResponse = 0.82f,
                waveCount = 5,
                waveFrequency = 0.68f,
                waveAmplitude = 0.76f,
                darkOverlayIntensity = 0.36f,
                overlayOpacity = 0.34f,
                animationEnabled = true,
                animationSpeed = 0.70f,
                presetId = BackdropPresetIds.ART_CHROMATIC_PULSE
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_DREAMSCAPE,
            name = "Dreamscape",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.DREAMSCAPE,
                artisticIntensity = 0.82f,
                artisticBlendIntensity = 0.62f,
                patternComplexity = 0.64f,
                glowIntensity = 0.74f,
                backgroundDarkness = 0.36f,
                musicSyncEnabled = true,
                movementPresetLevel = MovementPresetLevel.LOW,
                movementIntensity = 0.42f,
                colorBloomIntensity = 0.74f,
                backgroundDepth = 0.84f,
                animationSmoothness = 0.86f,
                darkOverlayIntensity = 0.30f,
                overlayOpacity = 0.28f,
                animationEnabled = true,
                animationSpeed = 0.38f,
                presetId = BackdropPresetIds.ART_DREAMSCAPE
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_CINEMATIC_DEPTH,
            name = "Cinematic Depth",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.FIRE_AND_SMOKE,
                artisticIntensity = 0.84f,
                artisticBlendIntensity = 0.62f,
                patternComplexity = 0.70f,
                glowIntensity = 0.74f,
                backgroundDarkness = 0.56f,
                musicSyncEnabled = true,
                movementIntensity = 0.56f,
                cinematicDarkness = 0.72f,
                backgroundDepth = 0.86f,
                vignette = 0.44f,
                darkOverlayIntensity = 0.42f,
                overlayOpacity = 0.40f,
                animationEnabled = true,
                animationSpeed = 0.46f,
                presetId = BackdropPresetIds.ART_CINEMATIC_DEPTH
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_NEON_FLOW,
            name = "Neon Flow",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.FRACTAL_FLOW,
                artisticIntensity = 0.88f,
                artisticBlendIntensity = 0.72f,
                patternComplexity = 0.78f,
                glowIntensity = 0.84f,
                backgroundDarkness = 0.46f,
                musicSyncEnabled = true,
                movementPresetLevel = MovementPresetLevel.HIGH,
                movementIntensity = 0.80f,
                musicSensitivity = 0.84f,
                bassResponse = 0.88f,
                trebleResponse = 0.76f,
                waveAmplitude = 0.78f,
                colorBloomIntensity = 0.82f,
                backgroundSaturation = 1.24f,
                darkOverlayIntensity = 0.36f,
                overlayOpacity = 0.32f,
                animationEnabled = true,
                animationSpeed = 0.72f,
                presetId = BackdropPresetIds.ART_NEON_FLOW
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_DEEP_OCEAN,
            name = "Deep Ocean",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.WATER_REFLECTIONS,
                artisticIntensity = 0.84f,
                artisticBlendIntensity = 0.64f,
                patternComplexity = 0.66f,
                glowIntensity = 0.72f,
                backgroundDarkness = 0.46f,
                musicSyncEnabled = true,
                movementIntensity = 0.50f,
                flowSpeed = 0.46f,
                fluidSoftness = 0.82f,
                colorBlending = 0.80f,
                backgroundDepth = 0.80f,
                temperature = -0.18f,
                darkOverlayIntensity = 0.38f,
                overlayOpacity = 0.36f,
                animationEnabled = true,
                animationSpeed = 0.44f,
                presetId = BackdropPresetIds.ART_DEEP_OCEAN
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_GOLDEN_ATMOSPHERE,
            name = "Golden Atmosphere",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.LOTUS_BLOOM,
                artisticIntensity = 0.86f,
                artisticBlendIntensity = 0.64f,
                patternComplexity = 0.74f,
                glowIntensity = 0.84f,
                backgroundDarkness = 0.42f,
                musicSyncEnabled = true,
                movementIntensity = 0.54f,
                colorBloomIntensity = 0.82f,
                backgroundDepth = 0.70f,
                temperature = 0.24f,
                darkOverlayIntensity = 0.34f,
                overlayOpacity = 0.32f,
                animationEnabled = true,
                animationSpeed = 0.46f,
                presetId = BackdropPresetIds.ART_GOLDEN_ATMOSPHERE
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_CANVAS_MOTION,
            name = "Canvas Motion",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.LIQUID_MARBLE,
                artisticIntensity = 0.84f,
                artisticBlendIntensity = 0.62f,
                patternComplexity = 0.72f,
                glowIntensity = 0.72f,
                backgroundDarkness = 0.46f,
                musicSyncEnabled = true,
                movementIntensity = 0.46f,
                colorBlending = 0.76f,
                fluidSoftness = 0.74f,
                animationSmoothness = 0.84f,
                darkOverlayIntensity = 0.34f,
                overlayOpacity = 0.32f,
                animationEnabled = true,
                animationSpeed = 0.40f,
                presetId = BackdropPresetIds.ART_CANVAS_MOTION
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_MINIMAL_AMBIENT,
            name = "Minimal Ambient",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.FLORAL_GEOMETRY,
                artisticIntensity = 0.74f,
                artisticBlendIntensity = 0.52f,
                patternComplexity = 0.62f,
                glowIntensity = 0.64f,
                backgroundDarkness = 0.50f,
                musicSyncEnabled = false,
                movementPresetLevel = MovementPresetLevel.LOW,
                movementIntensity = 0.30f,
                backgroundDepth = 0.48f,
                darkOverlayIntensity = 0.42f,
                overlayOpacity = 0.40f,
                animationEnabled = true,
                animationSpeed = 0.30f,
                presetId = BackdropPresetIds.ART_MINIMAL_AMBIENT
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_MUSIC_ENERGY,
            name = "Music Energy",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.CELESTIAL_RINGS,
                artisticIntensity = 0.88f,
                artisticBlendIntensity = 0.68f,
                patternComplexity = 0.76f,
                glowIntensity = 0.86f,
                backgroundDarkness = 0.48f,
                musicSyncEnabled = true,
                movementPresetLevel = MovementPresetLevel.HIGH,
                movementIntensity = 0.86f,
                musicSensitivity = 0.90f,
                bassResponse = 0.92f,
                midrangeResponse = 0.76f,
                trebleResponse = 0.84f,
                beatResponse = 0.90f,
                particleDensity = 0.82f,
                particleSize = 0.60f,
                colorBloomIntensity = 0.84f,
                darkOverlayIntensity = 0.36f,
                overlayOpacity = 0.34f,
                animationEnabled = true,
                animationSpeed = 0.76f,
                presetId = BackdropPresetIds.ART_MUSIC_ENERGY
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_COSMIC_NEBULA,
            name = "Cosmic Nebula",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.COSMIC_FLOW,
                artisticIntensity = 0.88f,
                patternComplexity = 0.78f,
                glowIntensity = 0.86f,
                backgroundDarkness = 0.54f,
                particleDensity = 0.74f,
                musicSyncEnabled = true,
                animationEnabled = true,
                animationSpeed = 0.48f,
                presetId = BackdropPresetIds.ART_COSMIC_NEBULA
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_BOTANICAL_GLOW,
            name = "Botanical Glow",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.BOTANICAL_GLOW,
                artisticIntensity = 0.84f,
                patternComplexity = 0.74f,
                glowIntensity = 0.76f,
                backgroundDarkness = 0.48f,
                musicSyncEnabled = true,
                animationEnabled = true,
                animationSpeed = 0.40f,
                presetId = BackdropPresetIds.ART_BOTANICAL_GLOW
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_CRYSTAL_FROST,
            name = "Crystal Frost",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.CRYSTAL_FROST,
                artisticIntensity = 0.84f,
                patternComplexity = 0.76f,
                glowIntensity = 0.80f,
                backgroundDarkness = 0.44f,
                temperature = -0.20f,
                musicSyncEnabled = true,
                animationEnabled = true,
                animationSpeed = 0.42f,
                presetId = BackdropPresetIds.ART_CRYSTAL_FROST
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.ART_MUSICAL_FLOW,
            name = "Musical Flow",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                useAlbumArtColors = true,
                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                artisticStyle = ArtisticBackdropStyle.MUSICAL_FLOW,
                artisticIntensity = 0.86f,
                patternComplexity = 0.72f,
                glowIntensity = 0.82f,
                backgroundDarkness = 0.46f,
                musicSyncEnabled = true,
                animationEnabled = true,
                animationSpeed = 0.56f,
                presetId = BackdropPresetIds.ART_MUSICAL_FLOW
            )
        )
    )

    val albumArtPresets: List<BackdropPreset> = listOf(
        BackdropPreset(
            id = BackdropPresetIds.ORIGINAL_ALBUM_ART,
            name = "Original Album Art",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.FULL_COVER,
                cropMode = BackdropCropMode.FILL_SCREEN,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                blurIntensity = 0.0f,
                blurRadiusDp = 0.0f,
                backgroundSoftness = 0.0f,
                imageOpacity = 1.0f,
                backgroundOpacity = 1.0f,
                backgroundBrightness = 1.0f,
                contrast = 1.0f,
                backgroundSaturation = 1.0f,
                overlayType = BackdropOverlayType.NONE,
                overlayOpacity = 0.0f,
                darkOverlayIntensity = 0.16f,
                colorOverlayIntensity = 0.0f,
                ambientColorGlowEnabled = false,
                ambientGlowIntensity = 0.0f,
                animationEnabled = false,
                presetId = BackdropPresetIds.ORIGINAL_ALBUM_ART
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.FULL_COVER,
            name = "Full Cover",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.FULL_COVER,
                cropMode = BackdropCropMode.FILL_SCREEN,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                blurIntensity = 0.0f,
                blurRadiusDp = 0.0f,
                backgroundSoftness = 0.05f,
                imageOpacity = 0.94f,
                backgroundOpacity = 0.96f,
                bottomFade = 0.28f,
                backgroundBrightness = 0.96f,
                contrast = 1.04f,
                backgroundSaturation = 1.05f,
                vignette = 0.22f,
                overlayType = BackdropOverlayType.BLACK,
                overlayOpacity = 0.26f,
                darkOverlayIntensity = 0.26f,
                colorOverlayIntensity = 0.08f,
                ambientColorGlowEnabled = false,
                animationEnabled = false,
                presetId = BackdropPresetIds.FULL_COVER
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.SOFT_BLUR,
            name = "Soft Blur",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.BLURRED_COVER,
                cropMode = BackdropCropMode.FILL_SCREEN,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                blurIntensity = 0.65f,
                blurRadiusDp = 24.0f,
                backgroundSoftness = 0.42f,
                imageOpacity = 0.88f,
                backgroundOpacity = 0.92f,
                topFade = 0.18f,
                bottomFade = 0.34f,
                backgroundBrightness = 0.92f,
                contrast = 1.0f,
                backgroundSaturation = 1.08f,
                overlayType = BackdropOverlayType.ALBUM_ART_COLOR,
                overlayOpacity = 0.24f,
                darkOverlayIntensity = 0.36f,
                colorOverlayIntensity = 0.24f,
                ambientColorGlowEnabled = false,
                animationEnabled = false,
                presetId = BackdropPresetIds.SOFT_BLUR
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.CINEMATIC_DARK,
            name = "Deep Cinematic",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.DARK_CINEMATIC,
                cropMode = BackdropCropMode.FILL_SCREEN,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                style = BackdropStyle.DARK_CINEMATIC_GRADIENT,
                blurIntensity = 0.32f,
                blurRadiusDp = 12.0f,
                backgroundSoftness = 0.18f,
                imageOpacity = 0.84f,
                backgroundOpacity = 0.94f,
                topFade = 0.20f,
                bottomFade = 0.52f,
                edgeFade = 0.32f,
                backgroundBrightness = 0.82f,
                contrast = 1.16f,
                backgroundSaturation = 0.92f,
                shadows = -0.18f,
                vignette = 0.48f,
                overlayType = BackdropOverlayType.DARK_CINEMATIC,
                overlayOpacity = 0.62f,
                darkOverlayIntensity = 0.62f,
                colorOverlayIntensity = 0.16f,
                ambientColorGlowEnabled = true,
                ambientGlowIntensity = 0.25f,
                animationEnabled = true,
                animationSpeed = 0.35f,
                presetId = BackdropPresetIds.CINEMATIC_DARK
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.DARK_FADE,
            name = "Dark Fade",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.SOFT_COVER,
                cropMode = BackdropCropMode.FILL_SCREEN,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                blurIntensity = 0.28f,
                blurRadiusDp = 10.0f,
                backgroundSoftness = 0.20f,
                imageOpacity = 0.82f,
                backgroundOpacity = 0.92f,
                topFade = 0.35f,
                bottomFade = 0.68f,
                darkFadeOverlay = 0.46f,
                fadeDirection = BackdropGradientDirection.TOP_TO_BOTTOM,
                backgroundBrightness = 0.86f,
                contrast = 1.06f,
                backgroundSaturation = 0.96f,
                overlayType = BackdropOverlayType.BLACK,
                overlayOpacity = 0.40f,
                darkOverlayIntensity = 0.46f,
                colorOverlayIntensity = 0.10f,
                ambientColorGlowEnabled = false,
                animationEnabled = false,
                presetId = BackdropPresetIds.DARK_FADE
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.DYNAMIC_ALBUM_ART,
            name = "Ambient Glow",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.AMBIENT_COVER,
                cropMode = BackdropCropMode.FILL_SCREEN,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                style = BackdropStyle.SOFT_GRADIENT,
                blurIntensity = 0.45f,
                blurRadiusDp = 16.0f,
                backgroundSoftness = 0.24f,
                imageOpacity = 0.86f,
                backgroundOpacity = 0.90f,
                bottomFade = 0.26f,
                backgroundBrightness = 0.94f,
                contrast = 1.04f,
                backgroundSaturation = 1.12f,
                vibrance = 0.18f,
                overlayType = BackdropOverlayType.GRADIENT,
                overlayOpacity = 0.34f,
                overlayGradientIntensity = 0.65f,
                darkOverlayIntensity = 0.40f,
                colorOverlayIntensity = 0.24f,
                ambientColorGlowEnabled = true,
                ambientGlowIntensity = 0.56f,
                ambientGlowSpeed = 0.50f,
                edgeLightingEnabled = true,
                edgeLightingIntensity = 0.28f,
                gentleBackgroundAnimationEnabled = true,
                gentleBackgroundAnimationIntensity = 0.30f,
                animationEnabled = true,
                animationSpeed = 0.50f,
                presetId = BackdropPresetIds.DYNAMIC_ALBUM_ART
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.MINIMAL,
            name = "Minimal",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.MINIMAL_ARTWORK,
                cropMode = BackdropCropMode.FILL_SCREEN,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                style = BackdropStyle.MINIMAL_SOLID,
                blurIntensity = 0.40f,
                blurRadiusDp = 14.0f,
                backgroundSoftness = 0.35f,
                imageOpacity = 0.38f,
                backgroundOpacity = 0.86f,
                backgroundFade = 0.38f,
                edgeFade = 0.35f,
                backgroundBrightness = 0.88f,
                contrast = 0.94f,
                backgroundSaturation = 0.62f,
                overlayType = BackdropOverlayType.BLACK,
                overlayOpacity = 0.44f,
                darkOverlayIntensity = 0.48f,
                colorOverlayIntensity = 0.10f,
                ambientColorGlowEnabled = false,
                ambientGlowIntensity = 0.0f,
                animationEnabled = false,
                presetId = BackdropPresetIds.MINIMAL
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.MONOCHROME,
            name = "Monochrome",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.SOFT_COVER,
                cropMode = BackdropCropMode.CENTER_CROP,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                blurIntensity = 0.25f,
                blurRadiusDp = 10.0f,
                backgroundSoftness = 0.15f,
                imageOpacity = 0.84f,
                backgroundOpacity = 0.92f,
                bottomFade = 0.40f,
                backgroundBrightness = 0.92f,
                contrast = 1.24f,
                backgroundSaturation = 0.0f,
                grayscale = 1.0f,
                vignette = 0.42f,
                overlayType = BackdropOverlayType.BLACK,
                overlayOpacity = 0.38f,
                darkOverlayIntensity = 0.42f,
                colorOverlayIntensity = 0.0f,
                ambientColorGlowEnabled = false,
                animationEnabled = false,
                presetId = BackdropPresetIds.MONOCHROME
            )
        ),
        BackdropPreset(
            id = BackdropPresetIds.CUSTOM,
            name = "Custom",
            isBuiltIn = true,
            config = BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.SOFT_COVER,
                cropMode = BackdropCropMode.CUSTOM_CROP,
                imageScaleMode = BackdropImageScaleMode.FILL_CROP,
                useAlbumArtColors = true,
                blurIntensity = 0.35f,
                blurRadiusDp = 14.0f,
                backgroundSoftness = 0.22f,
                imageOpacity = 0.86f,
                backgroundOpacity = 0.90f,
                overlayType = BackdropOverlayType.GRADIENT,
                overlayOpacity = 0.34f,
                darkOverlayIntensity = 0.36f,
                colorOverlayIntensity = 0.20f,
                ambientColorGlowEnabled = true,
                ambientGlowIntensity = 0.35f,
                animationEnabled = true,
                animationSpeed = 0.45f,
                presetId = BackdropPresetIds.CUSTOM
            )
        )
    )

    val all: List<BackdropPreset> = artisticPresets + albumArtPresets

    fun findById(id: String?): BackdropPreset? = all.firstOrNull { it.id == id }
}

/**
 * Utility helpers for parsing and formatting HEX color values (#RRGGBB).
 */
object BackdropColorUtils {
    fun parseHexColor(input: String): Int? {
        val cleaned = input.trim().removePrefix("#").uppercase()
        val normalized = when (cleaned.length) {
            6 -> "FF$cleaned"
            8 -> cleaned
            else -> return null
        }
        return runCatching { normalized.toLong(16).toInt() }.getOrNull()
    }

    fun formatHexRgb(argb: Int): String {
        val rgb = argb and 0x00FFFFFF
        return String.format("#%06X", rgb)
    }

    val quickSwatches: List<Pair<String, Int>> = listOf(
        "Obsidian" to 0xFF0A0C12.toInt(),
        "Charcoal" to 0xFF1A1D26.toInt(),
        "Pure White" to 0xFFF7F8FC.toInt(),
        "Rose" to 0xFFB05B6C.toInt(),
        "Crimson" to 0xFF9E2A3B.toInt(),
        "Sunset" to 0xFFC9653B.toInt(),
        "Amber" to 0xFFB5802A.toInt(),
        "Emerald" to 0xFF1F7A68.toInt(),
        "Teal" to 0xFF186E82.toInt(),
        "Ocean" to 0xFF1F4E8C.toInt(),
        "Indigo" to 0xFF3A368C.toInt(),
        "Violet" to 0xFF6B3691.toInt(),
        "Magenta" to 0xFF962E7A.toInt(),
        "Slate" to 0xFF2C3442.toInt()
    )
}
