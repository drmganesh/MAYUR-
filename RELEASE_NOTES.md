# MAYUR v1.5.2 — Ultra-Smooth UI Performance, Dynamic Backdrop Studio & Adaptive 120 Hz Fluidity

## What's New

### Extreme UI Fluidity, Scrolling & Animation Optimization
- **Ultra-Smooth Scrolling Everywhere**: Stabilized core music, playlist, video, and spatial models across Jetpack Compose so Home, Library, Online Music, Online Video, Search, Queue, Equalizer, Audio Studio, and Settings scroll cleanly without micro-stutters or unnecessary recompositions.
- **Draw-Phase Zero-Jank Animations**: Moved continuous animations across loading shimmers, playing artwork pulses, seekbar style cards, mini-player progress rings, and 11 full-screen Now Playing styles (*Morph, Floating Artwork, Cassette, CD, Retro Walkman, Premium Gradient, Audio Visualizer, Aurora, Liquid Music, Particle Flow, Spatial 3D*) strictly into the GPU draw / `graphicsLayer` phase.
- **Lower GPU & Memory Overhead**: Eliminated per-frame `Path` and `Brush` allocations inside player canvases, spatial audio visualizers, seekbars, and backdrops; added lifecycle-aware state collection across major screens and automatic artwork/Coil cache trimming under OS memory pressure.
- **Adaptive 60 / 90 / 120 Hz & Thermal Pacing**: Added live display refresh-rate awareness and Android thermal-pressure monitoring (API 29+) that automatically scales real-time GPU blur and heavy ambient effects on warm, low-RAM, or Battery Saver devices without disrupting playback.
- **Instant Touch & Gesture Response**: Reduced player single-tap latency, tightened swipe/scroll coordination, and gated live FFT/waveform updates strictly to styles that display them.

### Dynamic Album Art Backdrop Studio & Artistic Backdrops
- **Backdrop Adjustment Studio**: Customize actual album-art backgrounds in real time (`Settings → Dynamic Backdrop → Customize Backdrop`) with Fill/Fit/Center/Aspect/Custom crop modes, pinch-to-zoom, drag-to-reposition, double-tap reset, blur, opacity, brightness, color overlays, before/after preview, and saved custom presets.
- **Smooth Artistic & Music-Synchronized Backdrops**: Added flowing album-palette artistic patterns with music-reactive movement and cached rendering resources—**disabled by default** so zero background effects or extra resources run unless you turn Dynamic Backdrop on.

### Playback & Reliability Fixes
- **Online Stream Compatibility Fix**: Resolved Media3/ExoPlayer source extractor errors (`UnrecognizedInputFormatException`) for cleaner, more reliable online playback.

### Previously Included
- **v1.5.0 – v1.5.1**: Studio Audio & Spatial refinements, online video & mini-player enhancements, and stability improvements.
- **v1.4.9**: Upgraded 15-Band Equalizer, 16 Audio Presets, 32-bit float audio path, and faster lag-free online streaming.
- **v1.4.8**: Cinematic original movie poster Home header backdrop on verified India theatrical release dates and scrolling/artwork optimization.
- **v1.4.7**: Expanded Ambient Weather Mode to all 28 Indian states and 8 union territories with live searchable India geocoding, saved locations, snowfall support, and zero GPS tracking.
- **v1.4.5**: Official GitHub Releases in-app updater (`drmganesh/MAYUR-`), cryptographic APK Signature Scheme v2/v3 verification, and SHA-256 verification.

---

## Release Metadata
- Version Name: 1.5.2
- Version Code: 19
- Min Android Version: Android 8.0 (API 26)
- Target Android Version: Android 16 (API 36)
- Official Releases: https://github.com/drmganesh/MAYUR-/releases
- Privacy: Zero GPS access, zero device location tracking, zero calendar/contacts access.
