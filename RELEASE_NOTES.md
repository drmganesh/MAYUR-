# MAYUR v1.4.8 — Cinematic Movie Poster Backdrop & Ultra-Smooth Scrolling

## What's New

### Cinematic Movie Poster Home Header Backdrop
- **Original Theatrical Poster Atmosphere**: When an Ambient Movie event is active on its verified India theatrical release date (IST), MAYUR now displays the official original movie poster as a faded, edge-to-edge cinematic backdrop across the top Home header.
- **Readable & Seamless Blending**: Uses a subtle translucent dark vignette and bottom gradient fade so profile, greeting, Online Music switcher, settings, festival indicator, Your Mix, and virtual pet MAYUR stay sharp and fully interactive.
- **Release-Day Precision & Clean Cleanup**: Activates strictly on verified Indian theatrical release dates, scales smoothly without stretching or distortion, includes gentle scroll parallax, and removes itself cleanly when the event ends or is disabled.

### Ultra-Smooth Scrolling & UI Performance Optimization
- **Zero-Lag Home & Carousel Scrolling**: Removed forced carousel snap-locking so horizontal music shelves glide naturally with native momentum, eliminated full-screen Home recompositions on scroll start/stop, and tuned gesture detection so vertical scrolling starts immediately without touch delay.
- **Isolated Mini-Player & Playback Updates**: Decoupled playback progress ticks and 20–30Hz visualizer updates from the mini-player shell and bottom chrome so only the compact seekbar updates while you browse and scroll.
- **Faster, Lighter Artwork Loading**: Added a persistent 48 MB online artwork disk cache, bounded concurrent bitmap decoding, in-flight request deduplication, role-matched image downsampling, idle carousel preloading, and lighter card elevation shadows.
- **Scroll-Aware Ambient Effects & 3D Pet**: Weather, Festival, Movie ambient layers, and the 3D virtual pet MAYUR now pause frame stepping smoothly while scrolling and resume instantly when settled, with zero per-frame path allocations and off-main-thread frame-jank monitoring across 60/90/120Hz displays.

### Previously Included
- **v1.4.7**: Expanded Ambient Weather Mode to all 28 Indian states and 8 union territories with live searchable India geocoding, saved locations, snowfall support, and zero GPS tracking.
- **v1.4.6**: Removed the technical provider subtitle from the Online Music header for a cleaner layout and improved visual hierarchy.
- **v1.4.5**: Upgraded official GitHub Releases in-app updater (`drmganesh/MAYUR-`), fixed cryptographic APK Signature Scheme v2/v3 verification, `mayur-update.json` metadata & SHA-256 verification, staged safe downloads, and automated signed release workflow.
- **v1.4.4**: Unlimited guest streaming without login walls and smarter account unlocks.
- **v1.4.3**: 28 real activity-driven achievements, 13 unlockable profile badges, 24 wearable 3D cosmetics in the 360° MAYUR Pet Wardrobe, and faster startup/swipe animations.
- **v1.4.2**: Complete MAYUR rebrand (*Where Sound Becomes Art.*) and interactive 3D 360° MAYUR virtual pet on Home.

---

## Release Metadata
- Version Name: 1.4.8
- Version Code: 15
- Min Android Version: Android 8.0 (API 26)
- Target Android Version: Android 16 (API 36)
- Official Releases: https://github.com/drmganesh/MAYUR-/releases
- Privacy: Zero GPS access, zero device location tracking, zero calendar/contacts access.
