# MAYUR v1.4.9 — Upgraded 15-Band Equalizer, Audio Presets & Lag-Free Online Streaming

## What's New

### Upgraded 15-Band Equalizer & 16 Audio Presets
- **Precision 15-Band DSP Tuning (25 Hz – 16 kHz)**: Re-engineered all 15 independent biquad peaking bands with accurate frequency mapping, expanded ±15 dB gain control, smooth real-time parameter ramping, and zero playback interruptions while adjusting sliders.
- **Preamp, Auto-Headroom & Anti-Clipping Limiter**: Added dedicated preamp control with automatic headroom compensation and a transparent soft-knee limiter so heavy bass or treble boosts stay clean, loud, and distortion-free.
- **16 Curated Audio Presets + Custom Saving**: Added 16 professionally voiced presets (*Flat, Pop, Rock, Classical, Jazz, Electronic / EDM, Hip-Hop, Bass Boost, Vocal Clarity, Acoustic, Live / Concert, Podcast / Speech, Bollywood / Filmi, Cinema / Movie, Lo-Fi / Chill, Late Night*) alongside custom user preset persistence and one-tap Reset.

### Faster Online Audio Playback & Improved Sound Quality
- **Faster Startup & Zero Mid-Track Cutoffs**: Separated progressive audio streaming onto a dedicated HTTP/2 connection-pooled client without artificial call timeouts, cutting startup delay and eliminating unexpected mid-song stalls.
- **Network-Aware Music Buffering**: Tuned Media3/ExoPlayer buffering specifically for online music with snappier initial playback on Wi-Fi, deeper dropout protection on cellular/unstable networks, and lower memory usage.
- **Cleaner 32-Bit Float Audio Path**: Enabled native 32-bit floating-point PCM output directly into MAYUR's single 15-band DSP chain (API 26+), preserving full dynamic headroom without redundant 16-bit quantization or resampling.
- **Smart Stream Selection & Instant Recovery**: Improved audio quality selection with truthful codec/bitrate/sample-rate metadata, instant fast-fail refresh for expired stream links, automatic playback resume after network reconnection, and a fix for a recursive audio-session callback crash.

### Previously Included
- **v1.4.8**: Cinematic original movie poster Home header backdrop on verified India theatrical release dates and ultra-smooth scrolling & artwork performance optimization.
- **v1.4.7**: Expanded Ambient Weather Mode to all 28 Indian states and 8 union territories with live searchable India geocoding, saved locations, snowfall support, and zero GPS tracking.
- **v1.4.6**: Removed the technical provider subtitle from the Online Music header for a cleaner layout and improved visual hierarchy.
- **v1.4.5**: Upgraded official GitHub Releases in-app updater (`drmganesh/MAYUR-`), cryptographic APK Signature Scheme v2/v3 verification, `mayur-update.json` metadata & SHA-256 verification, and automated signed release workflow.
- **v1.4.4**: Unlimited guest streaming without login walls and smarter account unlocks.
- **v1.4.3**: 28 real activity-driven achievements, 13 unlockable profile badges, 24 wearable 3D cosmetics in the 360° MAYUR Pet Wardrobe, and faster startup/swipe animations.
- **v1.4.2**: Complete MAYUR rebrand (*Where Sound Becomes Art.*) and interactive 3D 360° MAYUR virtual pet on Home.

---

## Release Metadata
- Version Name: 1.4.9
- Version Code: 16
- Min Android Version: Android 8.0 (API 26)
- Target Android Version: Android 16 (API 36)
- Official Releases: https://github.com/drmganesh/MAYUR-/releases
- Privacy: Zero GPS access, zero device location tracking, zero calendar/contacts access.
