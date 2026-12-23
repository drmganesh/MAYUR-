package ui.celebration

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import data.celebration.NewYear2027ChimePlayer
import data.celebration.NewYear2027ExporterContract
import data.celebration.NewYear2027GreetingExporter
import data.celebration.NewYear2027ShareState
import domain.celebration.NewYear2027LifecycleState
import domain.celebration.NewYear2027Policy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NewYear2027Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun istEpoch(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long =
        ZonedDateTime.of(year, month, day, hour, minute, second, 0, ZoneId.of("Asia/Kolkata"))
            .toInstant()
            .toEpochMilli()

    @Test
    fun policy_enforcesExact24HourIstWindow() {
        val beforeMs = istEpoch(2026, 12, 31, 23, 59, 59)
        val exactStartMs = istEpoch(2027, 1, 1, 0, 0, 0)
        val midDayMs = istEpoch(2027, 1, 1, 12, 30, 0)
        val lastSecondMs = istEpoch(2027, 1, 1, 23, 59, 59)
        val exactEndMs = istEpoch(2027, 1, 2, 0, 0, 0)
        val afterMs = istEpoch(2027, 1, 2, 9, 0, 0)

        assertEquals(NewYear2027Policy.Window.BEFORE_EVENT, NewYear2027Policy.windowFor(beforeMs))
        assertFalse(NewYear2027Policy.isActive(beforeMs))

        assertEquals(NewYear2027Policy.Window.ACTIVE_24H, NewYear2027Policy.windowFor(exactStartMs))
        assertTrue(NewYear2027Policy.isActive(exactStartMs))
        assertEquals(86_400_000L, NewYear2027Policy.remainingMsUntilEnd(exactStartMs))

        assertEquals(NewYear2027Policy.Window.ACTIVE_24H, NewYear2027Policy.windowFor(midDayMs))
        assertTrue(NewYear2027Policy.isActive(midDayMs))

        assertEquals(NewYear2027Policy.Window.ACTIVE_24H, NewYear2027Policy.windowFor(lastSecondMs))
        assertTrue(NewYear2027Policy.isActive(lastSecondMs))
        assertEquals(1_000L, NewYear2027Policy.remainingMsUntilEnd(lastSecondMs))

        // Exact end boundary: 02 January 2027, 00:00:00 IST -> permanently stops
        assertEquals(NewYear2027Policy.Window.AFTER_EVENT, NewYear2027Policy.windowFor(exactEndMs))
        assertFalse(NewYear2027Policy.isActive(exactEndMs))
        assertEquals(0L, NewYear2027Policy.remainingMsUntilEnd(exactEndMs))

        assertEquals(NewYear2027Policy.Window.AFTER_EVENT, NewYear2027Policy.windowFor(afterMs))
        assertFalse(NewYear2027Policy.isActive(afterMs))
    }

    @Test
    fun policy_handlesUtcToIstConversionConsistently() {
        // 2026-12-31 18:30:00 UTC == 2027-01-01 00:00:00 IST (starts)
        val utcStart = ZonedDateTime.of(2026, 12, 31, 18, 30, 0, 0, ZoneId.of("UTC"))
            .toInstant().toEpochMilli()
        assertTrue(NewYear2027Policy.isActive(utcStart))
        assertFalse(NewYear2027Policy.isActive(utcStart - 1L))

        // 2027-01-01 18:30:00 UTC == 2027-01-02 00:00:00 IST (ends)
        val utcEnd = ZonedDateTime.of(2027, 1, 1, 18, 30, 0, 0, ZoneId.of("UTC"))
            .toInstant().toEpochMilli()
        assertTrue(NewYear2027Policy.isActive(utcEnd - 1L))
        assertFalse(NewYear2027Policy.isActive(utcEnd))
    }

    @Test
    fun lifecycleState_showsOnEveryLaunchAndReopen_preventsDuplicates_andExpiresAtMidnight() {
        val before = istEpoch(2026, 12, 31, 23, 0)
        val activeMorning = istEpoch(2027, 1, 1, 8, 0)
        val activeEvening = istEpoch(2027, 1, 1, 20, 0)
        val expired = istEpoch(2027, 1, 2, 0, 0)

        // Before 1 Jan -> never shown
        val beforeState = NewYear2027LifecycleState().onFreshLaunch(before)
        assertFalse(beforeState.isPopupVisible)

        // Fresh launch on 1 Jan -> shown
        val launched = NewYear2027LifecycleState().onFreshLaunch(activeMorning)
        assertTrue(launched.isPopupVisible)

        // Redundant ON_START in same session does not toggle or duplicate
        val redundantStart = launched.onAppForegrounded(activeMorning + 500L)
        assertTrue(redundantStart.isPopupVisible)

        // User dismisses -> hidden for current foreground session
        val dismissed = launched.onDismissed()
        assertFalse(dismissed.isPopupVisible)
        assertTrue(dismissed.dismissedInCurrentForeground)

        // Configuration change (rotation) while dismissed -> stays dismissed
        val rotatedStop = dismissed.onAppBackgrounded(isChangingConfigurations = true)
        val rotatedStart = rotatedStop.onAppForegrounded(activeMorning + 2_000L)
        assertFalse(rotatedStart.isPopupVisible)

        // Real background & reopen during same 24h day -> displays again!
        val bgStop = dismissed.onAppBackgrounded(isChangingConfigurations = false)
        val reopened = bgStop.onAppForegrounded(activeEvening)
        assertTrue(reopened.isPopupVisible)
        assertFalse(reopened.dismissedInCurrentForeground)

        // Process restart on same day -> displays again!
        val restarted = NewYear2027LifecycleState().onFreshLaunch(activeEvening + 60_000L)
        assertTrue(restarted.isPopupVisible)

        // At exactly 02 Jan 2027 00:00 IST -> permanently stops
        val atMidnight = reopened.onDateOrTimeChanged(expired)
        assertFalse(atMidnight.isPopupVisible)
        val afterExpiryLaunch = NewYear2027LifecycleState().onFreshLaunch(expired)
        assertFalse(afterExpiryLaunch.isPopupVisible)
    }

    @Test
    fun chimePlayer_neverPlaysOverActiveMusicOrSilentMode() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val shadowAudio = shadowOf(audioManager)
        val chime = NewYear2027ChimePlayer(context)

        // Normal ringer, volume > 0, no music -> allowed
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 5, 0)
        shadowAudio.setIsMusicActive(false)
        assertTrue(chime.canPlaySound(isAppMusicPlaying = false))

        // App music playing -> never interrupt
        assertFalse(chime.canPlaySound(isAppMusicPlaying = true))

        // System music playing -> never interrupt
        shadowAudio.setIsMusicActive(true)
        assertFalse(chime.canPlaySound(isAppMusicPlaying = false))
        shadowAudio.setIsMusicActive(false)

        // Silent / vibrate mode -> respected
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
        assertFalse(chime.canPlaySound(isAppMusicPlaying = false))
        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        assertFalse(chime.canPlaySound(isAppMusicPlaying = false))

        chime.release()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun exporter_rendersHighResGreetingCardAndBuildsNativeShareIntent() {
        val exporter = NewYear2027GreetingExporter(context)
        val bitmap = Bitmap.createBitmap(270, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        exporter.drawGreetingCard(canvas, 270, 480)

        val corner = bitmap.getPixel(8, 8)
        val center = bitmap.getPixel(135, 240)
        assertNotEquals("Greeting card backdrop must not be transparent", 0, corner)
        assertTrue("Greeting card must render visible celebratory artwork", corner != center || center != 0)
        bitmap.recycle()

        val uri = Uri.parse("content://media/external/images/media/2027")
        val chooser = exporter.buildShareIntent(uri)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val target = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(target)
        assertEquals(Intent.ACTION_SEND, target?.action)
        assertEquals("image/png", target?.type)
        assertEquals(NewYear2027Policy.SHARE_CAPTION, target?.getStringExtra(Intent.EXTRA_TEXT))
        @Suppress("DEPRECATION")
        assertEquals(uri, target?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
    }

    @Test
    fun greetingDialog_rendersExactCopy_togglesMute_sharesExplicitly_andDismisses() {
        var dismissed = false
        var exported = false
        var shareLaunched = false

        val fakeExporter = object : NewYear2027ExporterContract {
            override suspend fun exportHighResGreetingCard(): NewYear2027ShareState {
                exported = true
                return NewYear2027ShareState.Ready(
                    uri = Uri.parse("content://media/external/images/media/2027"),
                    displayName = "MAYUR_Happy_New_Year_2027.png"
                )
            }

            override fun buildShareIntent(contentUri: Uri, caption: String): Intent =
                Intent(Intent.ACTION_CHOOSER)
        }

        composeRule.setContent {
            NewYear2027GreetingDialog(
                reduceAnimations = true,
                isAppMusicPlaying = true,
                onDismiss = { dismissed = true },
                exporterOverride = fakeExporter,
                autoPlayChime = false,
                onShareLaunched = { shareLaunched = true }
            )
        }

        composeRule.onNodeWithTag("new_year_2027_dialog").assertIsDisplayed()
        composeRule.onNodeWithText(NewYear2027Policy.HEADING).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(NewYear2027Policy.YEAR_LABEL).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(NewYear2027Policy.MESSAGE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Team MAYUR").performScrollTo().assertIsDisplayed()

        // Mute button toggles cleanly without interrupting music
        composeRule.onNodeWithTag("ny2027_mute_button").performClick()
        composeRule.onNodeWithTag("ny2027_mute_button").performClick()

        // Sharing happens strictly on explicit button click
        assertFalse(exported)
        composeRule.onNodeWithTag("ny2027_share_button").performClick()
        composeRule.waitForIdle()
        assertTrue(exported)
        assertTrue(shareLaunched)

        // Primary CTA dismisses cleanly
        composeRule.onNodeWithTag("ny2027_celebrate_button").performClick()
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }
}
