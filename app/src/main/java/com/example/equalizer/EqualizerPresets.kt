package com.example.equalizer

data class SoundProfile(
    val id: String,
    val name: String,
    val description: String,
    val tilt: Float,
    val contour: Float,
    val macroProfile: MacroProfile = MacroProfile.BROAD,
    val manualGains: FloatArray? = null,
    val nightModeCompression: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as SoundProfile
        return id == other.id &&
            name == other.name &&
            description == other.description &&
            tilt == other.tilt &&
            contour == other.contour &&
            macroProfile == other.macroProfile &&
            nightModeCompression == other.nightModeCompression &&
            (manualGains?.contentEquals(other.manualGains) ?: (other.manualGains == null))
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + description.hashCode()
        result = 31 * result + tilt.hashCode()
        result = 31 * result + contour.hashCode()
        result = 31 * result + macroProfile.hashCode()
        result = 31 * result + nightModeCompression.hashCode()
        result = 31 * result + (manualGains?.contentHashCode() ?: 0)
        return result
    }
}

object EqualizerPresets {

    const val CUSTOM_PRESET_ID = "custom"
    const val FLAT_PRESET_ID = "flat"

    // 8 dynamic acoustic profiles mapped to the 2D Tonal Pad
    val PROFILES: List<SoundProfile> = listOf(
        SoundProfile(
            id = "balanced",
            name = "Balanced",
            description = "Pure studio neutrality with faithful instrument separation",
            tilt = 0.0f,
            contour = 0.0f,
            macroProfile = MacroProfile.BROAD
        ),
        SoundProfile(
            id = "warm",
            name = "Warm",
            description = "Rich analog low-end weight with smooth, velvety highs",
            tilt = -0.55f,
            contour = 0.05f,
            macroProfile = MacroProfile.BROAD
        ),
        SoundProfile(
            id = "vocal",
            name = "Vocal",
            description = "Intimate, articulate vocals with crisp harmonic clarity",
            tilt = 0.05f,
            contour = 0.55f,
            macroProfile = MacroProfile.FOCUSED
        ),
        SoundProfile(
            id = "bright",
            name = "Bright",
            description = "Sparkling upper harmonics and airy acoustic brilliance",
            tilt = 0.55f,
            contour = 0.0f,
            macroProfile = MacroProfile.BROAD
        ),
        SoundProfile(
            id = "broad",
            name = "Broad",
            description = "Panoramic open soundstage with gentle bass warmth and spacious air",
            tilt = 0.0f,
            contour = -0.55f,
            macroProfile = MacroProfile.BROAD
        ),
        SoundProfile(
            id = "focused",
            name = "Focused",
            description = "Controlled midrange definition with heightened musical precision",
            tilt = 0.0f,
            contour = 0.60f,
            macroProfile = MacroProfile.FOCUSED
        ),
        SoundProfile(
            id = "deep",
            name = "Deep",
            description = "Thumping sub-bass impact and resonant depth for electronic and modern beats",
            tilt = -0.45f,
            contour = -0.40f,
            macroProfile = MacroProfile.BROAD
        ),
        SoundProfile(
            id = "natural",
            name = "Natural",
            description = "Gentle acoustic compensation for authentic, fatigue-free listening",
            tilt = -0.15f,
            contour = -0.12f,
            macroProfile = MacroProfile.BROAD
        )
    )

    /**
     * 16 distinct professional 10-band equalizer presets tuned for standard ISO octave bands:
     * [31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k] Hz.
     */
    val AUDIO_PRESETS: List<SoundProfile> = listOf(
        SoundProfile(
            id = FLAT_PRESET_ID,
            name = "Flat",
            description = "Neutral frequency response with zero tonal coloration",
            tilt = 0f,
            contour = 0f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
        ),
        SoundProfile(
            id = "bass_boost",
            name = "Bass Boost",
            description = "Enhanced low frequencies with clean low-mid separation",
            tilt = -0.50f,
            contour = -0.15f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(4.8f, 5.5f, 3.4f, 0.4f, -0.5f, 0.0f, 0.5f, 0.6f, 0.5f, 0.0f)
        ),
        SoundProfile(
            id = "deep_bass",
            name = "Deep Bass",
            description = "Stronger sub-bass extension centered below 100 Hz",
            tilt = -0.65f,
            contour = -0.35f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(7.8f, 6.2f, 2.5f, -1.0f, -0.8f, 0.0f, 0.5f, 0.6f, 0.9f, 0.5f)
        ),
        SoundProfile(
            id = "treble_boost",
            name = "Treble Boost",
            description = "Enhanced upper frequencies for extra crispness and air",
            tilt = 0.65f,
            contour = 0.05f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(-0.5f, 0.0f, 0.0f, 0.0f, 0.2f, 1.0f, 2.2f, 4.0f, 5.8f, 5.5f)
        ),
        SoundProfile(
            id = "vocal",
            name = "Vocal",
            description = "Clearer vocal presence with trimmed bass rumble",
            tilt = 0.15f,
            contour = 0.65f,
            macroProfile = MacroProfile.FOCUSED,
            manualGains = floatArrayOf(-3.2f, -2.2f, -1.2f, -0.5f, 1.2f, 3.6f, 4.4f, 2.6f, 0.5f, -0.8f)
        ),
        SoundProfile(
            id = "acoustic",
            name = "Acoustic",
            description = "Natural tonal balance for acoustic instruments and vocals",
            tilt = 0.10f,
            contour = 0.25f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(0.8f, 1.6f, 1.2f, 0.8f, 1.4f, 2.2f, 2.6f, 2.4f, 2.8f, 1.8f)
        ),
        SoundProfile(
            id = "classical",
            name = "Classical",
            description = "Balanced orchestral dynamics with gentle low warmth and airy highs",
            tilt = 0.10f,
            contour = -0.25f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(2.4f, 2.2f, 0.8f, -0.6f, -0.8f, 0.0f, 1.2f, 2.3f, 3.2f, 3.8f)
        ),
        SoundProfile(
            id = "jazz",
            name = "Jazz",
            description = "Warm bass foundation with expressive midrange and brass detail",
            tilt = -0.10f,
            contour = 0.10f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(2.2f, 3.0f, 2.2f, 0.6f, -0.8f, 0.8f, 2.2f, 1.6f, 2.3f, 2.0f)
        ),
        SoundProfile(
            id = "rock",
            name = "Rock",
            description = "Punchy rhythm section with carved low-mids and forward guitars",
            tilt = 0.05f,
            contour = -0.35f,
            macroProfile = MacroProfile.FOCUSED,
            manualGains = floatArrayOf(3.8f, 3.6f, 1.4f, -2.0f, -1.0f, 1.6f, 3.0f, 3.8f, 3.2f, 2.0f)
        ),
        SoundProfile(
            id = "pop",
            name = "Pop",
            description = "Balanced commercial polish with lively lows and clear hooks",
            tilt = 0.05f,
            contour = 0.15f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(2.0f, 3.2f, 1.8f, -0.8f, -0.4f, 1.6f, 2.2f, 1.8f, 2.8f, 2.6f)
        ),
        SoundProfile(
            id = "electronic",
            name = "Electronic",
            description = "Deep electronic bass paired with articulate synth and hi-hat detail",
            tilt = -0.10f,
            contour = -0.55f,
            macroProfile = MacroProfile.FOCUSED,
            manualGains = floatArrayOf(5.8f, 4.8f, 1.5f, -1.6f, -0.6f, 1.2f, 2.4f, 3.6f, 4.8f, 4.0f)
        ),
        SoundProfile(
            id = "hip_hop",
            name = "Hip-Hop",
            description = "Strong sub-bass weight with crisp vocal intelligibility",
            tilt = -0.40f,
            contour = -0.25f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(6.4f, 5.4f, 2.6f, -1.0f, -1.2f, 1.6f, 3.0f, 2.0f, 1.6f, 1.5f)
        ),
        SoundProfile(
            id = "rnb",
            name = "R&B",
            description = "Warm bass groove with smooth, intimate vocals",
            tilt = -0.35f,
            contour = 0.10f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(4.4f, 4.4f, 2.4f, 0.0f, -0.4f, 2.0f, 2.6f, 1.0f, 1.2f, 1.2f)
        ),
        SoundProfile(
            id = "dance",
            name = "Dance",
            description = "Energetic kick punch and bright top-end sparkle",
            tilt = -0.05f,
            contour = -0.60f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(4.6f, 5.8f, 3.4f, -1.6f, -1.6f, 0.6f, 2.2f, 3.8f, 5.0f, 4.2f)
        ),
        SoundProfile(
            id = "podcast",
            name = "Podcast",
            description = "High speech intelligibility with rumble and sibilance reduction",
            tilt = 0.25f,
            contour = 0.80f,
            macroProfile = MacroProfile.FOCUSED,
            manualGains = floatArrayOf(-6.5f, -4.5f, -2.0f, 0.5f, 2.2f, 4.2f, 4.8f, 2.0f, -1.2f, -3.5f)
        ),
        SoundProfile(
            id = "night_mode",
            name = "Night Mode",
            description = "Gentle low-volume tonal shaping with dynamic range compression",
            tilt = -0.15f,
            contour = 0.30f,
            macroProfile = MacroProfile.BROAD,
            manualGains = floatArrayOf(-3.2f, -1.6f, 0.0f, 1.0f, 1.8f, 2.4f, 2.0f, 0.2f, -2.0f, -3.5f),
            nightModeCompression = true
        )
    )

    fun getById(id: String): SoundProfile {
        return PROFILES.find { it.id == id }
            ?: AUDIO_PRESETS.find { it.id == id }
            ?: PROFILES.first()
    }

    fun getAudioPresetById(id: String): SoundProfile? {
        if (id == "balanced") return AUDIO_PRESETS.first()
        return AUDIO_PRESETS.find { it.id == id }
    }

    fun findAnyById(id: String): SoundProfile? {
        return AUDIO_PRESETS.find { it.id == id } ?: PROFILES.find { it.id == id }
    }

    fun resolveDisplayName(selectedProfileId: String): String {
        if (selectedProfileId == CUSTOM_PRESET_ID) return "Custom"
        if (selectedProfileId.startsWith("user_")) return "Custom"
        return AUDIO_PRESETS.find { it.id == selectedProfileId }?.name
            ?: PROFILES.find { it.id == selectedProfileId }?.name
            ?: "Custom"
    }
}
