# MAYUR v1.4.5 — Upgraded GitHub App Updater & Verified APK Signing

## What's New

### Official GitHub Releases App Updater (`drmganesh/MAYUR-`)
- **Direct Official Repository Integration**: Switched MAYUR's built-in updater to check the official `drmganesh/MAYUR-` GitHub repository's latest stable release automatically using the public GitHub API—no GitHub login or personal access token required.
- **Structured Release Metadata (`mayur-update.json`)**: Validates `versionName`, `versionCode`, exact `packageName`, `minimumSdk`, target APK asset name, SHA-256 digest, and release notes before offering an update.
- **Smart APK Asset Selection**: Prefers universal APKs when available, selects ABI-compatible builds automatically when needed, and rejects source archives, ZIP files, mapping files, or unsigned builds.

### Fixed APK Signature Verification & Safer Downloads
- **Resolved "Verification Failed" Issue**: Upgraded signature verification to cryptographically validate APK Signature Scheme v2/v3 (with v1 fallback) and match the downloaded APK's signing certificate against the installed MAYUR application's trusted signing certificate without weakening Android security.
- **SHA-256 Integrity & Compatibility Checks**: Verifies downloaded APK checksums alongside package ID, `versionCode` monotonicity (preventing same-version loops or downgrades), minimum Android SDK level, and device CPU architecture compatibility.
- **Staged Atomic Downloads**: Downloads updates to a temporary file first, rejects HTML/error responses and truncated files, verifies completeness before staging, and preserves any previously verified APK if a retry fails.
- **Standard Android Installation Flow**: Launches Android's official installer using secure `FileProvider` content URIs (`content://`), handles unknown-app permission cleanly on Android 8–16, and keeps music playback uninterrupted while checking or downloading.

### Upgraded App Updates UI & Diagnostics
- **Complete Update States in Settings**: Displays live status badges (**Checking**, **Update Available**, **Up to Date**, **Downloading**, **Verifying**, **Ready to Install**, **Verification Failed**, **No Release**, and **Network Error**) along with release date, APK size, release notes preview, and progress bars.
- **Accurate, Actionable Error Messages**: Clearly distinguishes network errors, incomplete downloads, invalid files, signing certificate mismatches (including debug-vs-release installs), missing releases, and missing compatible APKs, with one-tap links to open the official GitHub Repository or Releases page.

### Automated Signed Release Pipeline
- **Consistent Signed Releases**: Updated the GitHub Actions release workflow to sign official release builds with existing secure signing secrets, verify signatures with `apksigner` and metadata with `aapt2`, and publish the verified APK alongside its `.sha256` checksum and `mayur-update.json` metadata.

### Previously Included
- **v1.4.4**: Unlimited guest streaming without login walls and smarter account unlocks.
- **v1.4.3**: 28 real activity-driven achievements, 13 unlockable profile badges, 24 wearable 3D cosmetics in the 360° MAYUR Pet Wardrobe, and faster startup/swipe animations.
- **v1.4.2**: Complete MAYUR rebrand (*Where Sound Becomes Art.*) and interactive 3D 360° MAYUR virtual pet on Home.
- **v1.4.1**: 3-step Personalized Music Taste onboarding & Profile editor, video-only Android System PiP fix, and refined floating PiP.

---

## Release Metadata
- Version Name: 1.4.5
- Version Code: 12
- Min Android Version: Android 8.0 (API 26)
- Target Android Version: Android 16 (API 36)
- Official Releases: https://github.com/drmganesh/MAYUR-/releases
- Privacy: Zero GPS access, zero device location tracking, zero calendar/contacts access.
