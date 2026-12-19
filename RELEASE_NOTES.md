# MAYUR v1.5.3 — Smarter, Privacy-First Recommendations

## What's New

### Advanced Personalized Recommendation Engine (100% On-Device)
- **Layered Taste Profiles**: Combines three separate taste layers—**Long-Term** preferences, time-decayed **Recent** interests, and an ephemeral **Current Session Mood** that adapts to what you are listening to right now without permanently altering your long-term taste.
- **10 Deduplicated Discovery Categories**: Added **Made for You**, **Your Music DNA**, **More Like Your Favourites**, **Your Favourite Artists**, **Rediscover**, **Your Next Discovery**, **Beyond Your Taste**, **Your Current Mood**, **Hidden Gems**, and verified **New Releases** (shown only when real release year metadata is available).
- **Multi-Characteristic Similarity**: Matches tracks using verified metadata (artist, album, language, mood, duration, and release year) plus optional verified audio features when supplied—never fabricating missing audio features.
- **Fairer Skip Handling**: A single accidental skip is no longer treated as a dislike; repeated skips weigh gently, while explicit feedback always takes priority.

### Reversible Smart Feedback
- **Expanded Card Feedback Menu**: Added **More Like This**, **Less Like This**, **Not Interested**, **Don't Recommend This Song**, and **Don't Recommend This Artist** to recommendation cards.
- **Instant & Reversible**: Every negative or positive preference applies locally right away and can be reviewed or undone anytime.

### New Personalization & Privacy Controls
- **Settings → Online Music → Personalization Controls**:
  - Toggle personalized recommendations on or off (falls back to non-personalized regional discovery when off).
  - Pause personalization to freeze taste updates while keeping your existing profile.
  - Independently clear your **Recent Taste Profile**, reset your **Long-Term Taste Profile**, clear **Recommendation History**, or **Reset All Recommendation Data** with confirmation dialogs—without deleting music files, playlists, liked songs, or followed artists.
  - **Manage Disliked Songs & Artists** with one-tap undo/restore.
- **Guest & Offline Ready**: Works identically without signing in and keeps your saved taste profile available offline while excluding unplayable online tracks in offline-only mode.

### Strict Privacy
- All taste profiles, listening cues, feedback records, and recommendation history stay strictly on your device. Only ordinary catalogue search keywords are sent to configured music providers to fetch playable songs.

### Cleanup & Stability
- **YouTube InnerTube HQ Removed**: Completely removed the experimental YouTube InnerTube HQ audio provider and all related settings.
- **India-Only Discovery Preserved**: Continues strictly excluding foreign and unknown-origin tracks when India-only mode is active.
- **Automated Tests Added**: Added tests covering layered taste profiles, skip-vs-dislike fairness, reversible feedback, privacy controls, targeted resets, India-only filtering, and offline behavior.

### Previously Included
- **v1.5.2**: Ultra-smooth UI performance, Dynamic Album Art Backdrop Studio, adaptive 60/90/120 Hz & thermal pacing, and online stream compatibility fixes.
- **v1.5.0 – v1.5.1**: Studio Audio & Spatial refinements, online video & mini-player enhancements, and stability improvements.
- **v1.4.9**: Upgraded 15-Band Equalizer, 16 Audio Presets, 32-bit float audio path, and faster lag-free online streaming.
- **v1.4.8**: Cinematic original movie poster Home header backdrop on verified India theatrical release dates and scrolling/artwork optimization.
- **v1.4.7**: Expanded Ambient Weather Mode to all 28 Indian states and 8 union territories with live searchable India geocoding, saved locations, snowfall support, and zero GPS tracking.
- **v1.4.5**: Official GitHub Releases in-app updater (`drmganesh/MAYUR-`), cryptographic APK Signature Scheme v2/v3 verification, and SHA-256 verification.

---

## Release Metadata
- Version Name: 1.5.3
- Version Code: 20
- Min Android Version: Android 8.0 (API 26)
- Target Android Version: Android 16 (API 36)
- Official Releases: https://github.com/drmganesh/MAYUR-/releases
- Privacy: Zero GPS access, zero device location tracking, zero calendar/contacts access, zero remote upload of listening behavior or taste profiles.
