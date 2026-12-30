package domain.lyrics

import org.json.JSONArray
import org.json.JSONObject

/**
 * Categories for organizing all lyrics animation styles.
 */
enum class LyricsAnimationCategory(val displayName: String) {
    TYPING("Typing"),
    ZOOM("Zoom"),
    MOVEMENT("Movement"),
    LIGHT("Light"),
    CREATIVE("Creative"),
    CLASSIC("Classic"),
    SPATIAL("Spatial"),
    ORGANIC("Organic"),
    GEOMETRIC("3D & Geo"),
    PARTICLES("Particles"),
    EMOJI("Emoji")
}

/**
 * Complete collection of lyrics animations (27 existing + 39 new = 66 total, covering all
 * 40 requested Typing, Zoom, Movement, Light, and Creative animations with DRIFT preserved).
 *
 * Each style drives real GPU-accelerated transforms, text reveal, dynamic glow/sweep/blur,
 * or lightweight decorative particles strictly synchronized to authentic timestamps.
 * Capability flags ensure the UI exposes only controls relevant to the selected style.
 */
enum class LyricsAnimationStyle(
    val displayName: String,
    val subtitle: String,
    val category: LyricsAnimationCategory,
    val usesMovementDistance: Boolean = false,
    val usesPerspectiveDepth: Boolean = false,
    val usesScaleIntensity: Boolean = true,
    val usesParticleDensity: Boolean = false,
    val usesGlowIntensity: Boolean = true,
    val supportsEmoji: Boolean = false
) {
    // ─── A. Typing Animations (6) ──────────────────────────────────────────────
    TYPEWRITER(
        displayName = "Typewriter",
        subtitle = "Characters appear one by one in sync",
        category = LyricsAnimationCategory.TYPING,
        usesScaleIntensity = false,
        usesGlowIntensity = false
    ),
    REVERSE_TYPING(
        displayName = "Reverse Typing",
        subtitle = "Characters disappear one by one from the end",
        category = LyricsAnimationCategory.TYPING,
        usesScaleIntensity = false,
        usesGlowIntensity = false
    ),
    WORD_TYPING(
        displayName = "Word Typing",
        subtitle = "Words appear progressively one after another",
        category = LyricsAnimationCategory.TYPING,
        usesScaleIntensity = true,
        usesGlowIntensity = false
    ),
    CURSOR_TYPING(
        displayName = "Cursor Typing",
        subtitle = "Typewriter reveal paired with a blinking cursor",
        category = LyricsAnimationCategory.TYPING,
        usesScaleIntensity = false,
        usesGlowIntensity = true
    ),
    TERMINAL_REVEAL(
        displayName = "Terminal Reveal",
        subtitle = "Crisp stepped terminal burst with block cursor",
        category = LyricsAnimationCategory.TYPING,
        usesScaleIntensity = false,
        usesGlowIntensity = true
    ),
    PROGRESSIVE_REVEAL(
        displayName = "Progressive Reveal",
        subtitle = "Text gradually unveils left to right with soft fade",
        category = LyricsAnimationCategory.TYPING,
        usesScaleIntensity = false,
        usesGlowIntensity = true
    ),

    // ─── B. Zoom Animations (6) ────────────────────────────────────────────────
    ZOOM_IN(
        displayName = "Zoom In",
        subtitle = "Text smoothly enlarges into clear view",
        category = LyricsAnimationCategory.ZOOM
    ),
    ZOOM_OUT(
        displayName = "Zoom Out",
        subtitle = "Text smoothly shrinks from bold scale into view",
        category = LyricsAnimationCategory.ZOOM
    ),
    ZOOM_THROUGH(
        displayName = "Zoom Through",
        subtitle = "Text approaches dramatically from perspective depth",
        category = LyricsAnimationCategory.ZOOM,
        usesPerspectiveDepth = true
    ),
    ZOOM_FOCUS(
        displayName = "Zoom Focus",
        subtitle = "Soft out-of-focus text sharpens into focus",
        category = LyricsAnimationCategory.ZOOM,
        usesPerspectiveDepth = true
    ),
    MICRO_ZOOM(
        displayName = "Micro Zoom",
        subtitle = "Subtle restrained scale breathing transition",
        category = LyricsAnimationCategory.ZOOM
    ),
    CINEMATIC_ZOOM(
        displayName = "Cinematic Zoom",
        subtitle = "Slow dramatic wide-screen push-in entrance",
        category = LyricsAnimationCategory.ZOOM,
        usesPerspectiveDepth = true
    ),

    // ─── C. Movement Animations (8: 7 new + existing DRIFT) ────────────────────
    SLIDE_UP(
        displayName = "Slide Up",
        subtitle = "Clean upward entrance into active position",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),
    SLIDE_DOWN(
        displayName = "Slide Down",
        subtitle = "Gentle downward drop into active position",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),
    SLIDE_LEFT(
        displayName = "Slide Left",
        subtitle = "Horizontal sweep gliding in from the right",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),
    SLIDE_RIGHT(
        displayName = "Slide Right",
        subtitle = "Horizontal sweep gliding in from the left",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),
    FLOATING_TEXT(
        displayName = "Floating Text",
        subtitle = "Weightless buoyant hover with soft sway",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),
    DRIFT(
        displayName = "Drift",
        subtitle = "Gentle ambient drift through space",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),
    ELASTIC_ENTRANCE(
        displayName = "Elastic Entrance",
        subtitle = "Springy elastic overshoot settling smoothly",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),
    SMOOTH_BOUNCE(
        displayName = "Smooth Bounce",
        subtitle = "Cushioned damped vertical bounce on activation",
        category = LyricsAnimationCategory.MOVEMENT,
        usesMovementDistance = true
    ),

    // ─── D. Opacity & Light Animations (8) ─────────────────────────────────────
    FADE_IN(
        displayName = "Fade In",
        subtitle = "Pure smooth opacity entrance into focus",
        category = LyricsAnimationCategory.LIGHT,
        usesScaleIntensity = false,
        usesGlowIntensity = false
    ),
    FADE_OUT(
        displayName = "Fade Out",
        subtitle = "Bright hold that gently dissolves away",
        category = LyricsAnimationCategory.LIGHT,
        usesScaleIntensity = false,
        usesGlowIntensity = false
    ),
    GLOW_REVEAL(
        displayName = "Glow Reveal",
        subtitle = "Soft luminous aura blooming behind active lyrics",
        category = LyricsAnimationCategory.LIGHT,
        usesGlowIntensity = true
    ),
    NEON_PULSE(
        displayName = "Neon Pulse",
        subtitle = "Rhythmic neon glow pulsing with playback",
        category = LyricsAnimationCategory.LIGHT,
        usesGlowIntensity = true
    ),
    LIGHT_SWEEP(
        displayName = "Light Sweep",
        subtitle = "Diagonal specular beam gliding across the text",
        category = LyricsAnimationCategory.LIGHT,
        usesGlowIntensity = true
    ),
    BLUR_TO_CLEAR(
        displayName = "Blur to Clear",
        subtitle = "Soft atmospheric haze sharpening crisply into view",
        category = LyricsAnimationCategory.LIGHT,
        usesScaleIntensity = false,
        usesGlowIntensity = true
    ),
    SHIMMER_REVEAL(
        displayName = "Shimmer Reveal",
        subtitle = "Radiant shimmering highlight sweep across words",
        category = LyricsAnimationCategory.LIGHT,
        usesGlowIntensity = true,
        usesParticleDensity = true
    ),
    GRADIENT_FLOW(
        displayName = "Gradient Flow",
        subtitle = "Flowing chromatic light band moving through text",
        category = LyricsAnimationCategory.LIGHT,
        usesGlowIntensity = true
    ),

    // ─── E. Creative Animations (12) ───────────────────────────────────────────
    LETTER_STAGGER(
        displayName = "Letter Stagger",
        subtitle = "Individual letters cascade smoothly into clarity",
        category = LyricsAnimationCategory.CREATIVE,
        usesMovementDistance = true
    ),
    WORD_STAGGER(
        displayName = "Word Stagger",
        subtitle = "Words stagger rhythmically into full brightness",
        category = LyricsAnimationCategory.CREATIVE,
        usesMovementDistance = true
    ),
    WAVE_REVEAL(
        displayName = "Wave Reveal",
        subtitle = "Rising sine wave unveiling active lyrics",
        category = LyricsAnimationCategory.CREATIVE,
        usesMovementDistance = true
    ),
    ROTATION_ENTRANCE(
        displayName = "Rotation Entrance",
        subtitle = "Graceful angled rotation snapping into balance",
        category = LyricsAnimationCategory.CREATIVE,
        usesPerspectiveDepth = true
    ),
    FLIP_REVEAL(
        displayName = "Flip Reveal",
        subtitle = "3D card flip revealing each line or word",
        category = LyricsAnimationCategory.CREATIVE,
        usesPerspectiveDepth = true
    ),
    SPLIT_REVEAL(
        displayName = "Split Reveal",
        subtitle = "Parting curtain reveal expanding from the center",
        category = LyricsAnimationCategory.CREATIVE,
        usesMovementDistance = true
    ),
    GLITCH_REVEAL(
        displayName = "Glitch Reveal",
        subtitle = "Controlled digital jitter snapping sharply clean",
        category = LyricsAnimationCategory.CREATIVE,
        usesMovementDistance = true,
        usesParticleDensity = true
    ),
    CINEMATIC_FADE(
        displayName = "Cinematic Fade",
        subtitle = "Measured theatrical fade paired with slow drift",
        category = LyricsAnimationCategory.CREATIVE,
        usesGlowIntensity = true
    ),
    PARTICLE_REVEAL(
        displayName = "Particle Reveal",
        subtitle = "Floating spark motes converging around active text",
        category = LyricsAnimationCategory.CREATIVE,
        usesParticleDensity = true,
        usesGlowIntensity = true
    ),
    MAGNETIC_TEXT(
        displayName = "Magnetic Text",
        subtitle = "Subtle magnetic pull snapping cleanly toward center",
        category = LyricsAnimationCategory.CREATIVE,
        usesMovementDistance = true,
        usesPerspectiveDepth = true
    ),
    RIPPLE_REVEAL(
        displayName = "Ripple Reveal",
        subtitle = "Expanding concentric ripple pulse across lyrics",
        category = LyricsAnimationCategory.CREATIVE,
        usesParticleDensity = true,
        usesGlowIntensity = true
    ),
    ELASTIC_WAVE(
        displayName = "Elastic Wave",
        subtitle = "Resonant elastic undulation rippling along the beat",
        category = LyricsAnimationCategory.CREATIVE,
        usesMovementDistance = true
    ),

    // ─── Existing Built-in Styles (26 retained + DRIFT above = all 27 intact) ─
    TOWER(
        displayName = "Tower",
        subtitle = "Active words rise vertically in a stacked tower",
        category = LyricsAnimationCategory.SPATIAL,
        usesMovementDistance = true,
        usesPerspectiveDepth = true
    ),
    LENS(
        displayName = "Lens",
        subtitle = "Optical lens magnification over the active word",
        category = LyricsAnimationCategory.SPATIAL,
        usesPerspectiveDepth = true
    ),
    POP(
        displayName = "Pop",
        subtitle = "Crisp elastic scale pop into focus",
        category = LyricsAnimationCategory.CLASSIC
    ),
    WALL(
        displayName = "Wall",
        subtitle = "Spatial wall arrangement with depth tilt",
        category = LyricsAnimationCategory.GEOMETRIC,
        usesPerspectiveDepth = true
    ),
    FISHEYE(
        displayName = "Fisheye",
        subtitle = "Controlled wide-angle fisheye perspective",
        category = LyricsAnimationCategory.SPATIAL,
        usesPerspectiveDepth = true,
        usesMovementDistance = true
    ),
    FISHEYE_EMOJI(
        displayName = "Fisheye Emoji",
        subtitle = "Fisheye depth paired with restrained orbiting emojis",
        category = LyricsAnimationCategory.EMOJI,
        usesPerspectiveDepth = true,
        usesMovementDistance = true,
        supportsEmoji = true
    ),
    EMOJI_STACK(
        displayName = "Emoji Stack",
        subtitle = "Stacked decorative emojis animate beside active lyrics",
        category = LyricsAnimationCategory.EMOJI,
        usesMovementDistance = true,
        supportsEmoji = true
    ),
    WAVE(
        displayName = "Wave",
        subtitle = "Smooth travelling wave across active words",
        category = LyricsAnimationCategory.ORGANIC,
        usesMovementDistance = true
    ),
    SPIRAL(
        displayName = "Spiral",
        subtitle = "Words unwind along a smooth spiral into focus",
        category = LyricsAnimationCategory.ORGANIC,
        usesMovementDistance = true,
        usesPerspectiveDepth = true
    ),
    SHATTER(
        displayName = "Shatter",
        subtitle = "Controlled fragment snap-in on word transitions",
        category = LyricsAnimationCategory.PARTICLES,
        usesMovementDistance = true,
        usesParticleDensity = true
    ),
    FIREWORKS(
        displayName = "Fireworks",
        subtitle = "Subtle radial bursts on active word transitions",
        category = LyricsAnimationCategory.PARTICLES,
        usesParticleDensity = true,
        supportsEmoji = true
    ),
    SWARM(
        displayName = "Swarm",
        subtitle = "Coordinated orbiting particle swarm elements",
        category = LyricsAnimationCategory.PARTICLES,
        usesMovementDistance = true,
        usesParticleDensity = true
    ),
    BLACK_HOLE(
        displayName = "Black Hole",
        subtitle = "Gravitational spiral pull toward the active word",
        category = LyricsAnimationCategory.SPATIAL,
        usesMovementDistance = true,
        usesPerspectiveDepth = true,
        usesParticleDensity = true
    ),
    CYLINDER(
        displayName = "Cylinder",
        subtitle = "Lyrics curve around a rotating cylindrical drum",
        category = LyricsAnimationCategory.GEOMETRIC,
        usesPerspectiveDepth = true
    ),
    GLOBE(
        displayName = "Globe",
        subtitle = "Spherical spatial latitude/longitude arc",
        category = LyricsAnimationCategory.GEOMETRIC,
        usesPerspectiveDepth = true
    ),
    HELIX(
        displayName = "Helix",
        subtitle = "Interwoven double-helix vertical flow",
        category = LyricsAnimationCategory.ORGANIC,
        usesMovementDistance = true,
        usesPerspectiveDepth = true
    ),
    DNA(
        displayName = "DNA",
        subtitle = "Dual strand rhythm with connecting rung markers",
        category = LyricsAnimationCategory.ORGANIC,
        usesMovementDistance = true,
        usesPerspectiveDepth = true,
        usesParticleDensity = true
    ),
    TORNADO(
        displayName = "Tornado",
        subtitle = "Controlled rotating vertical vortex lift",
        category = LyricsAnimationCategory.SPATIAL,
        usesMovementDistance = true,
        usesPerspectiveDepth = true
    ),
    KNOT(
        displayName = "Knot",
        subtitle = "Interconnected trefoil looping path",
        category = LyricsAnimationCategory.GEOMETRIC,
        usesMovementDistance = true,
        usesPerspectiveDepth = true
    ),
    MOBIUS(
        displayName = "Möbius",
        subtitle = "Continuous twisted Möbius-strip path",
        category = LyricsAnimationCategory.GEOMETRIC,
        usesMovementDistance = true,
        usesPerspectiveDepth = true
    ),
    RIBBON(
        displayName = "Ribbon",
        subtitle = "Flowing S-curved ribbon sweep across the line",
        category = LyricsAnimationCategory.ORGANIC,
        usesMovementDistance = true
    ),
    ORBIT(
        displayName = "Orbit",
        subtitle = "Elliptical orbital drift around the active line",
        category = LyricsAnimationCategory.SPATIAL,
        usesMovementDistance = true,
        usesPerspectiveDepth = true,
        supportsEmoji = true
    ),
    ATOM(
        displayName = "Atom",
        subtitle = "Multi-plane atomic orbitals with drifting electrons",
        category = LyricsAnimationCategory.PARTICLES,
        usesPerspectiveDepth = true,
        usesParticleDensity = true
    ),
    TUNNEL(
        displayName = "Tunnel",
        subtitle = "Perspective depth zoom from vanishing center",
        category = LyricsAnimationCategory.GEOMETRIC,
        usesPerspectiveDepth = true
    ),
    CUBE(
        displayName = "Cube",
        subtitle = "Rotating cubic facet snap on word transitions",
        category = LyricsAnimationCategory.GEOMETRIC,
        usesPerspectiveDepth = true
    ),
    CLASSIC(
        displayName = "Classic",
        subtitle = "Clean traditional synchronized word highlight",
        category = LyricsAnimationCategory.CLASSIC,
        usesScaleIntensity = false,
        usesGlowIntensity = false
    )
}

/**
 * Bundled built-in font families guaranteed to exist in res/font/ with full native Android
 * Unicode/Indic fallback chains (Devanagari, Odia, Bengali, Tamil, etc.).
 */
enum class LyricsFontBase {
    OUTFIT,
    PLUS_JAKARTA
}

/**
 * Exactly 2 retained built-in font styles backed by MAYUR's real bundled Outfit and
 * Plus Jakarta Sans fonts (30 legacy system-based font pairs removed).
 * Unlimited user-imported TTF/OTF fonts continue to be supported via [LyricsCustomFontManager].
 */
enum class LyricsFontPairId(
    val displayName: String,
    val styleTag: String,
    val activeBase: LyricsFontBase,
    val completedBase: LyricsFontBase,
    val upcomingBase: LyricsFontBase,
    val supportingBase: LyricsFontBase,
    val activeWeightValue: Int,
    val inactiveWeightValue: Int,
    val activeLetterSpacingSp: Float = 0f,
    val inactiveLetterSpacingSp: Float = 0f,
    val italicActiveDefault: Boolean = false,
    val italicSupportingDefault: Boolean = true
) {
    STAGE_GEOMETRIC("Stage Geometric", "Geometric", LyricsFontBase.OUTFIT, LyricsFontBase.OUTFIT, LyricsFontBase.PLUS_JAKARTA, LyricsFontBase.PLUS_JAKARTA, 800, 600, -0.3f, 0f),
    STUDIO_CLEAN("Studio Clean", "Modern Sans", LyricsFontBase.PLUS_JAKARTA, LyricsFontBase.PLUS_JAKARTA, LyricsFontBase.PLUS_JAKARTA, LyricsFontBase.PLUS_JAKARTA, 700, 500, 0f, 0.1f)
}

enum class LyricsGradientMode(val displayName: String) {
    SOLID("Solid"),
    LINEAR("Linear"),
    RADIAL("Radial"),
    MULTI_COLOR("Multi-Color")
}

enum class LyricsGradientDirection(val displayName: String) {
    HORIZONTAL("Horizontal"),
    VERTICAL("Vertical"),
    DIAGONAL_DOWN("Diag ↘"),
    DIAGONAL_UP("Diag ↗")
}

enum class LyricsTextAlignMode(val displayName: String) {
    START("Left"),
    CENTER("Center"),
    END("Right")
}

enum class LyricsBackgroundMode(val displayName: String) {
    ALBUM_ART("Album Art"),
    SOLID_COLOR("Solid"),
    GRADIENT("Gradient")
}

/**
 * Serializable custom mixed-style preset saved locally by the user.
 */
data class LyricsCustomPreset(
    val id: String,
    val name: String,
    val animationStyle: LyricsAnimationStyle,
    val fontPair: LyricsFontPairId,
    val useCustomWordColors: Boolean,
    val activeWordColorArgb: Long,
    val completedWordColorArgb: Long,
    val upcomingWordColorArgb: Long,
    val gradientMode: LyricsGradientMode,
    val shadowEnabled: Boolean,
    val glowEnabled: Boolean,
    val emojiEnabled: Boolean
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("animationStyle", animationStyle.name)
        put("fontPair", fontPair.name)
        put("useCustomWordColors", useCustomWordColors)
        put("activeWordColorArgb", activeWordColorArgb)
        put("completedWordColorArgb", completedWordColorArgb)
        put("upcomingWordColorArgb", upcomingWordColorArgb)
        put("gradientMode", gradientMode.name)
        put("shadowEnabled", shadowEnabled)
        put("glowEnabled", glowEnabled)
        put("emojiEnabled", emojiEnabled)
    }

    companion object {
        fun fromJson(obj: JSONObject): LyricsCustomPreset? {
            val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: return null
            val name = obj.optString("name", "").takeIf { it.isNotBlank() } ?: return null
            val style = obj.optString("animationStyle", "")
                .let { runCatching { LyricsAnimationStyle.valueOf(it) }.getOrNull() }
                ?: LyricsAnimationStyle.CLASSIC
            val pair = obj.optString("fontPair", "")
                .let { runCatching { LyricsFontPairId.valueOf(it) }.getOrNull() }
                ?: LyricsFontPairId.STAGE_GEOMETRIC
            val grad = obj.optString("gradientMode", "")
                .let { runCatching { LyricsGradientMode.valueOf(it) }.getOrNull() }
                ?: LyricsGradientMode.SOLID
            return LyricsCustomPreset(
                id = id,
                name = name.take(32),
                animationStyle = style,
                fontPair = pair,
                useCustomWordColors = obj.optBoolean("useCustomWordColors", false),
                activeWordColorArgb = obj.optLong("activeWordColorArgb", 0xFFFFD54FL),
                completedWordColorArgb = obj.optLong("completedWordColorArgb", 0xFFFFFFFFL),
                upcomingWordColorArgb = obj.optLong("upcomingWordColorArgb", 0x99FFFFFFL),
                gradientMode = grad,
                shadowEnabled = obj.optBoolean("shadowEnabled", false),
                glowEnabled = obj.optBoolean("glowEnabled", false),
                emojiEnabled = obj.optBoolean("emojiEnabled", false)
            )
        }

        fun listToJson(presets: List<LyricsCustomPreset>): String {
            val arr = JSONArray()
            presets.take(20).forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<LyricsCustomPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length().coerceAtMost(20)) {
                        arr.optJSONObject(i)?.let { fromJson(it) }?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * Extended visual, animation, typography, effect, background, positioning, and emoji config
 * persisted alongside existing [LyricsAppearanceConfig] preferences without resetting user data.
 */
data class LyricsVisualConfig(
    // Display Mode
    val focusedWordAnimationEnabled: Boolean = false,
    val singleLineAnimatedLyricsEnabled: Boolean = false,
    val focusWordSingleLineEnabled: Boolean = false,

    // English Transliteration (optional, default OFF, never translates or modifies original lyrics)
    val transliterationEnabled: Boolean = false,
    val transliterationDisplayMode: TransliterationDisplayMode = TransliterationDisplayMode.ENGLISH_TRANSLITERATION,
    val transliterationLanguage: LyricsTransliterationLanguage = LyricsTransliterationLanguage.AUTO,
    val transliterationFontSizeMultiplier: Float = 0.84f,
    val transliterationFontFamily: LyricsFontFamilyOption = LyricsFontFamilyOption.PLUS_JAKARTA,
    val transliterationLineSpacingDp: Float = 4f,
    val transliterationTextAlignment: LyricsTextAlignMode = LyricsTextAlignMode.START,
    val useSeparateTransliterationAlignment: Boolean = false,

    // Animation
    val animationEnabled: Boolean = true,
    val animationStyle: LyricsAnimationStyle = LyricsAnimationStyle.POP,
    val animationSpeed: Float = 1.0f,
    val animationIntensity: Float = 0.85f,
    val movementDistance: Float = 0.65f,
    val perspectiveDepth: Float = 0.65f,
    val scaleIntensity: Float = 0.70f,
    val transitionSmoothness: Float = 0.70f,
    val particleDensity: Float = 0.60f,
    val glowIntensity: Float = 0.55f,
    val backgroundVisualIntensity: Float = 0.50f,

    // 2 Retained Built-in Fonts + Unlimited Custom Imported Fonts + Granular Typography
    val fontPair: LyricsFontPairId = LyricsFontPairId.STAGE_GEOMETRIC,
    val useFontPair: Boolean = false,
    val customFontId: String? = null,
    val wordCapitalization: LyricsWordCapitalization = LyricsWordCapitalization.ORIGINAL,
    val activeWordSizeMultiplier: Float = 1.06f,
    val completedWordSizeMultiplier: Float = 1.00f,
    val upcomingWordSizeMultiplier: Float = 0.96f,
    val activeWordWeight: LyricsFontWeightOption = LyricsFontWeightOption.EXTRABOLD,
    val letterSpacingSp: Float = 0.0f,
    val italicActiveWord: Boolean = false,
    val italicSupporting: Boolean = true,
    val textAlignment: LyricsTextAlignMode = LyricsTextAlignMode.START,

    // Word Highlight Editor
    val useCustomWordColors: Boolean = false,
    val activeWordColorArgb: Long = 0xFFFFD54FL,
    val completedWordColorArgb: Long = 0xFFFFFFFFL,
    val upcomingWordColorArgb: Long = 0x80FFFFFFL,
    val highlightOpacity: Float = 1.0f,
    val highlightTransitionSmoothness: Float = 0.75f,
    val activeWordEmphasis: Float = 0.75f,

    // Gradient Effects
    val gradientMode: LyricsGradientMode = LyricsGradientMode.SOLID,
    val gradientDirection: LyricsGradientDirection = LyricsGradientDirection.HORIZONTAL,
    val gradientStartArgb: Long = 0xFFFFD54FL,
    val gradientMiddleArgb: Long = 0xFFFF6B9DL,
    val gradientEndArgb: Long = 0xFF4DD0E1L,
    val gradientIntensity: Float = 0.85f,

    // Text Shadow
    val shadowEnabled: Boolean = false,
    val shadowColorArgb: Long = 0xCC000000L,
    val shadowBlurPx: Float = 8f,
    val shadowOffsetX: Float = 0f,
    val shadowOffsetY: Float = 3f,
    val shadowOpacity: Float = 0.72f,

    // Glow
    val glowEnabled: Boolean = false,
    val glowColorArgb: Long = 0xFFFFD54FL,
    val glowRadiusPx: Float = 18f,
    val glowActiveWordOnly: Boolean = true,

    // Background Customization (harmonizes with DynamicBackdropLayer & album art)
    val backgroundMode: LyricsBackgroundMode = LyricsBackgroundMode.ALBUM_ART,
    val backgroundColorArgb: Long = 0xFF0A0D14L,
    val backgroundSecondaryColorArgb: Long = 0xFF1D1330L,
    val backgroundTransparency: Float = 0.0f,

    // Alignment, Positioning & Spacing
    val horizontalOffsetFraction: Float = 0.0f,
    val verticalPositionFraction: Float = 0.0f,
    val activeLinePositionFraction: Float = 0.24f,
    val contentWidthFraction: Float = 1.0f,
    val lineGapDp: Float = 14f,
    val activeWordSpacingDp: Float = 0f,

    // Emoji Decorations (strictly separate from lyric text!)
    val emojiEnabled: Boolean = false,
    val emojiDensity: Float = 0.50f,
    val emojiSizeMultiplier: Float = 1.0f,

    // User-saved mixed style presets
    val customPresets: List<LyricsCustomPreset> = emptyList(),
    val activeCustomPresetId: String? = null
) {
    fun clamped(): LyricsVisualConfig = copy(
        transliterationFontSizeMultiplier = transliterationFontSizeMultiplier.coerceIn(0.60f, 1.40f),
        transliterationLineSpacingDp = transliterationLineSpacingDp.coerceIn(0f, 20f),
        animationSpeed = animationSpeed.coerceIn(MIN_ANIM_SPEED, MAX_ANIM_SPEED),
        animationIntensity = animationIntensity.coerceIn(0f, 1f),
        movementDistance = movementDistance.coerceIn(0f, 1f),
        perspectiveDepth = perspectiveDepth.coerceIn(0f, 1f),
        scaleIntensity = scaleIntensity.coerceIn(0f, 1f),
        transitionSmoothness = transitionSmoothness.coerceIn(0f, 1f),
        particleDensity = particleDensity.coerceIn(0f, 1f),
        glowIntensity = glowIntensity.coerceIn(0f, 1f),
        backgroundVisualIntensity = backgroundVisualIntensity.coerceIn(0f, 1f),
        customFontId = customFontId?.trim()?.takeIf { it.isNotEmpty() },
        activeWordSizeMultiplier = activeWordSizeMultiplier.coerceIn(0.85f, 1.40f),
        completedWordSizeMultiplier = completedWordSizeMultiplier.coerceIn(0.80f, 1.25f),
        upcomingWordSizeMultiplier = upcomingWordSizeMultiplier.coerceIn(0.75f, 1.15f),
        letterSpacingSp = letterSpacingSp.coerceIn(-1.5f, 4.0f),
        highlightOpacity = highlightOpacity.coerceIn(0.25f, 1.0f),
        highlightTransitionSmoothness = highlightTransitionSmoothness.coerceIn(0f, 1f),
        activeWordEmphasis = activeWordEmphasis.coerceIn(0f, 1f),
        gradientIntensity = gradientIntensity.coerceIn(0f, 1f),
        shadowBlurPx = shadowBlurPx.coerceIn(0f, 28f),
        shadowOffsetX = shadowOffsetX.coerceIn(-12f, 12f),
        shadowOffsetY = shadowOffsetY.coerceIn(-12f, 12f),
        shadowOpacity = shadowOpacity.coerceIn(0f, 1f),
        glowRadiusPx = glowRadiusPx.coerceIn(2f, 36f),
        backgroundTransparency = backgroundTransparency.coerceIn(0f, 0.85f),
        horizontalOffsetFraction = horizontalOffsetFraction.coerceIn(-0.20f, 0.20f),
        verticalPositionFraction = verticalPositionFraction.coerceIn(-0.15f, 0.15f),
        activeLinePositionFraction = activeLinePositionFraction.coerceIn(0.05f, 0.55f),
        contentWidthFraction = contentWidthFraction.coerceIn(0.65f, 1.0f),
        lineGapDp = lineGapDp.coerceIn(4f, 40f),
        activeWordSpacingDp = activeWordSpacingDp.coerceIn(0f, 12f),
        emojiDensity = emojiDensity.coerceIn(0.1f, 1.0f),
        emojiSizeMultiplier = emojiSizeMultiplier.coerceIn(0.6f, 1.6f),
        customPresets = customPresets.take(20)
    )

    companion object {
        val DEFAULT = LyricsVisualConfig()
        const val MIN_ANIM_SPEED = 0.4f
        const val MAX_ANIM_SPEED = 2.0f
    }
}
