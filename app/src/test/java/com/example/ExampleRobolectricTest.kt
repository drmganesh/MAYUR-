package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.Song
import com.example.service.SonoraNotificationManager
import domain.filter.MusicFolderFilter
import domain.model.FolderFilterSettings
import domain.model.FolderInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private fun songAt(id: Long, path: String, isDemo: Boolean = false): Song = Song(
        id = id,
        title = "Track $id",
        artist = "Artist $id",
        album = "Album $id",
        albumId = id * 10L,
        durationMs = 200_000L,
        uri = Uri.EMPTY,
        dataPath = path,
        mimeType = "audio/flac",
        sizeBytes = 10_000_000L,
        isDemoTrack = isDemo
    )

    @Test
    fun `verify app name resource matches MAYUR`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("MAYUR", appName)
    }

    @Test
    fun testNotificationConfigurationAndActions() {
        assertEquals(2026, SonoraNotificationManager.NOTIFICATION_ID)
        assertEquals("sonora_playback_channel", SonoraApplication.PLAYBACK_CHANNEL_ID)

        assertEquals("com.example.sonora.ACTION_PLAY", SonoraNotificationManager.ACTION_PLAY)
        assertEquals("com.example.sonora.ACTION_PAUSE", SonoraNotificationManager.ACTION_PAUSE)
        assertEquals("com.example.sonora.ACTION_NEXT", SonoraNotificationManager.ACTION_NEXT)
        assertEquals("com.example.sonora.ACTION_PREV", SonoraNotificationManager.ACTION_PREV)
        assertEquals("com.example.sonora.ACTION_SHUFFLE", SonoraNotificationManager.ACTION_SHUFFLE)
        assertEquals("com.example.sonora.ACTION_REPEAT", SonoraNotificationManager.ACTION_REPEAT)
        assertEquals("com.example.sonora.ACTION_STOP", SonoraNotificationManager.ACTION_STOP)
        assertEquals("com.example.sonora.ACTION_SEEK", SonoraNotificationManager.ACTION_SEEK)
    }

    @Test
    fun `multi-folder whitelist includes subfolders while blacklist overrides whitelist`() {
        val musicRoot = FolderInfo(path = "/storage/emulated/0/Music", name = "Music")
        val sdFlac = FolderInfo(path = "/storage/9C33-6BBD/Lossless", name = "Lossless")
        val blacklistedSubfolder = FolderInfo(path = "/storage/emulated/0/Music/VoiceMemos", name = "VoiceMemos")

        val songs = listOf(
            songAt(1L, "/storage/emulated/0/Music/Indie/Track1.flac"),
            songAt(2L, "/storage/9C33-6BBD/Lossless/Jazz/Miles.flac"),
            songAt(3L, "/storage/emulated/0/Music/VoiceMemos/Note.m4a"),
            songAt(4L, "/storage/emulated/0/Downloads/Podcast.mp3"),
            songAt(5L, "/storage/emulated/0/MusicExtra/NotMatched.mp3"),
            songAt(1L, "/storage/emulated/0/Music/Indie/Track1.flac") // duplicate ID
        )

        val settings = FolderFilterSettings(
            whitelistEnabled = true,
            whitelistedFolders = listOf(musicRoot, sdFlac),
            blacklistedFolders = listOf(blacklistedSubfolder)
        )

        val filtered = MusicFolderFilter.filterSongs(songs, settings)
        val filteredIds = filtered.map { it.id }

        assertEquals(listOf(1L, 2L), filteredIds)
        assertFalse("Blacklist must exclude VoiceMemos even inside /Music", filteredIds.contains(3L))
        assertFalse("Non-whitelisted Downloads must be excluded", filteredIds.contains(4L))
        assertFalse("Prefix-similar folder MusicExtra must not match Music", filteredIds.contains(5L))
    }

    @Test
    fun `whitelist disabled includes all songs except blacklisted folders and subfolders`() {
        val whatsappAudio = FolderInfo(path = "/storage/emulated/0/WhatsApp/Media/WhatsApp Audio", name = "WhatsApp Audio")
        val songs = listOf(
            songAt(10L, "/storage/emulated/0/Music/SongA.mp3"),
            songAt(11L, "/storage/emulated/0/Downloads/SongB.flac"),
            songAt(12L, "/storage/emulated/0/WhatsApp/Media/WhatsApp Audio/Sent/Voice.opus")
        )

        val settings = FolderFilterSettings(
            whitelistEnabled = false,
            whitelistedFolders = listOf(FolderInfo.defaultMusicFolder()),
            blacklistedFolders = listOf(whatsappAudio)
        )

        val filteredIds = MusicFolderFilter.filterSongs(songs, settings).map { it.id }
        assertTrue(filteredIds.contains(10L))
        assertTrue(filteredIds.contains(11L))
        assertFalse(filteredIds.contains(12L))
    }

    @Test
    fun `player appearance and gesture configs persist cleanly via SonoraPreferences`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = com.example.data.SonoraPreferences(context)

        val customAppearance = com.example.model.PlayerAppearanceConfig(
            artworkSize = com.example.model.ArtworkSizeOption.LARGE,
            cornerRadius = com.example.model.CornerRadiusOption.PILL,
            backgroundStyle = com.example.model.PlayerBackgroundStyle.BLURRED_ARTWORK,
            controlArrangement = com.example.model.ControlArrangement.SPLIT_WIDE,
            buttonShape = com.example.model.ButtonShapeOption.SQUIRCLE,
            typographyScale = 1.15f,
            seekbarThicknessScale = 1.25f,
            useDynamicAlbumAccent = false,
            animationIntensity = com.example.model.AnimationIntensity.SUBTLE,
            artworkAnimation = com.example.model.ArtworkAnimationOption.VINYL_SPIN,
            showAudioFormatMetadata = false,
            showAlbumMetadata = false,
            showLyricsShortcut = false,
            showQueueShortcut = true
        )
        prefs.playerAppearanceConfig = customAppearance
        val restoredAppearance = prefs.playerAppearanceConfig
        assertEquals(customAppearance.artworkSize, restoredAppearance.artworkSize)
        assertEquals(customAppearance.cornerRadius, restoredAppearance.cornerRadius)
        assertEquals(customAppearance.backgroundStyle, restoredAppearance.backgroundStyle)
        assertEquals(customAppearance.buttonShape, restoredAppearance.buttonShape)
        assertEquals(customAppearance.typographyScale, restoredAppearance.typographyScale, 0.01f)
        assertEquals(customAppearance.seekbarThicknessScale, restoredAppearance.seekbarThicknessScale, 0.01f)
        assertEquals(customAppearance.useDynamicAlbumAccent, restoredAppearance.useDynamicAlbumAccent)
        assertEquals(customAppearance.artworkAnimation, restoredAppearance.artworkAnimation)
        assertEquals(customAppearance.showAudioFormatMetadata, restoredAppearance.showAudioFormatMetadata)

        val customGesture = com.example.model.PlayerGestureConfig(
            gesturesEnabled = true,
            swipeArtworkEnabled = true,
            swipeLeftAction = com.example.model.SwipeAction.SEEK_15S,
            swipeRightAction = com.example.model.SwipeAction.CYCLE_STYLE,
            doubleTapEnabled = true,
            doubleTapAction = com.example.model.DoubleTapAction.TOGGLE_FAVORITE,
            singleTapAction = com.example.model.SingleTapAction.TOGGLE_CONTROLS_VISIBILITY,
            longPressStyleWheelEnabled = true,
            pinchZoomArtworkEnabled = false,
            swipeDownToMinimizeEnabled = true,
            swipeUpToOpenQueueEnabled = false,
            rightEdgeVolumeEnabled = true,
            leftEdgeBrightnessEnabled = false,
            swipeSensitivity = 1.35f,
            swipeThresholdDp = 84,
            hapticFeedbackEnabled = false
        )
        prefs.playerGestureConfig = customGesture
        val restoredGesture = prefs.playerGestureConfig
        assertEquals(customGesture.swipeLeftAction, restoredGesture.swipeLeftAction)
        assertEquals(customGesture.swipeRightAction, restoredGesture.swipeRightAction)
        assertEquals(customGesture.doubleTapAction, restoredGesture.doubleTapAction)
        assertEquals(customGesture.singleTapAction, restoredGesture.singleTapAction)
        assertEquals(customGesture.pinchZoomArtworkEnabled, restoredGesture.pinchZoomArtworkEnabled)
        assertEquals(customGesture.leftEdgeBrightnessEnabled, restoredGesture.leftEdgeBrightnessEnabled)
        assertEquals(customGesture.swipeSensitivity, restoredGesture.swipeSensitivity, 0.01f)
        assertEquals(customGesture.swipeThresholdDp, restoredGesture.swipeThresholdDp)
        assertEquals(customGesture.hapticFeedbackEnabled, restoredGesture.hapticFeedbackEnabled)

        prefs.miniPlayerStyle = com.example.model.MiniPlayerStyle.ARTWORK_FOCUS
        prefs.lockScreenStyle = com.example.model.LockScreenStyle.CLASSIC_DARK
        assertEquals(com.example.model.MiniPlayerStyle.ARTWORK_FOCUS, prefs.miniPlayerStyle)
        assertEquals(com.example.model.LockScreenStyle.CLASSIC_DARK, prefs.lockScreenStyle)
    }
}
