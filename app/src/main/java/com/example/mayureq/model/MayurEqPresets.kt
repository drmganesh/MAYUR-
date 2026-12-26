package com.example.mayureq.model

/**
 * Clean, neutral built-in reference presets designed specifically for the new MAYUR Equalizer.
 * Zero presets or parameters are imported from any legacy Equalizer or removed Tunex integration.
 */
object MayurEqPresets {

    fun builtInPresets(): List<MayurEqPreset> = listOf(
        MayurEqPreset(
            id = "mayur_flat",
            name = "Flat",
            isBuiltIn = true,
            config = MayurEqConfig.neutral().copy(activePresetName = "Flat")
        ),
        MayurEqPreset(
            id = "mayur_warm_vocal",
            name = "Warm Vocal",
            isBuiltIn = true,
            config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(
                    bandCount = 10,
                    minFreqHz = 31.5f,
                    maxFreqHz = 16_000f,
                    gainsDb = listOf(0.5f, 1.0f, 1.5f, 1.0f, 0.5f, 1.5f, 2.5f, 1.5f, 0.5f, 0.0f)
                ),
                activePresetName = "Warm Vocal"
            )
        ),
        MayurEqPreset(
            id = "mayur_deep_punch",
            name = "Deep Punch",
            isBuiltIn = true,
            config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(
                    bandCount = 10,
                    minFreqHz = 31.5f,
                    maxFreqHz = 16_000f,
                    gainsDb = listOf(3.5f, 4.0f, 2.5f, 0.5f, -0.5f, 0.0f, 0.5f, 1.5f, 2.0f, 1.5f)
                ),
                activePresetName = "Deep Punch"
            )
        ),
        MayurEqPreset(
            id = "mayur_acoustic_air",
            name = "Acoustic Air",
            isBuiltIn = true,
            config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(
                    bandCount = 10,
                    minFreqHz = 31.5f,
                    maxFreqHz = 16_000f,
                    gainsDb = listOf(-0.5f, 0.5f, 1.5f, 1.0f, 0.0f, 0.5f, 1.5f, 2.5f, 3.0f, 3.5f)
                ),
                activePresetName = "Acoustic Air"
            )
        ),
        MayurEqPreset(
            id = "mayur_late_night",
            name = "Late Night",
            isBuiltIn = true,
            config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(
                    bandCount = 10,
                    minFreqHz = 31.5f,
                    maxFreqHz = 16_000f,
                    gainsDb = listOf(1.5f, 1.0f, 0.0f, -0.5f, 0.0f, 0.5f, 0.5f, 0.0f, -0.5f, -1.0f)
                ),
                compressor = CompressorConfig(
                    enabled = true,
                    thresholdDb = -20f,
                    ratio = 3.5f,
                    attackMs = 8f,
                    releaseMs = 140f,
                    makeupGainDb = 2.5f
                ),
                limiter = LimiterConfig(enabled = true, thresholdDb = -0.5f),
                activePresetName = "Late Night"
            )
        ),
        MayurEqPreset(
            id = "mayur_parametric_ref",
            name = "Parametric Ref",
            isBuiltIn = true,
            config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.PARAMETRIC,
                parametricBands = listOf(
                    ParametricBand(id = 1L, frequencyHz = 45f, gainDb = 2.0f, q = 0.71f, filterType = MayurFilterType.LOW_SHELF),
                    ParametricBand(id = 2L, frequencyHz = 220f, gainDb = -1.5f, q = 1.4f, filterType = MayurFilterType.PEAKING),
                    ParametricBand(id = 3L, frequencyHz = 1_200f, gainDb = 1.0f, q = 1.2f, filterType = MayurFilterType.PEAKING),
                    ParametricBand(id = 4L, frequencyHz = 3_800f, gainDb = 1.5f, q = 2.0f, filterType = MayurFilterType.PEAKING),
                    ParametricBand(id = 5L, frequencyHz = 11_000f, gainDb = 2.0f, q = 0.71f, filterType = MayurFilterType.HIGH_SHELF)
                ),
                activePresetName = "Parametric Ref"
            )
        )
    )
}
