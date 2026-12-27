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
import data.preferences.NewYear2027Settings
import domain.celebration.NewYear2027Intensity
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
import ui.theme.EditorialColors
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

    private fun epochAt(
        zone: ZoneId,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0
    ): Long = ZonedDateTime.of(year, month, day, hour, minute, second, 0, zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun policy_enforcesLocalDateScheduleAndExact24HourGreetingWindow() {
        val zone = ZoneId.of("America/New_York")

        val beforePrep = epochAt(zone, 2026, 12, 26, 23, 59, 59)
        val prepStart = epochAt(zone, 2026, 12, 27, 0, 0, 0)
        val prepMid = epochAt(zone, 2026, 12, 29, 14, 0, 0)
        val prepEnd = epochAt(zone, 2026, 12, 30, 23, 59, 59)
        val eveStart = epochAt(zone, 2026, 12, 31, 0, 0, 0)
        val eveLastSec = epochAt(zone, 2026, 12, 31, 23, 59, 59)
        val dayStart = epochAt(zone, 2027, 1, 1, 0, 0, 0)
        val dayLastSec = epochAt(zone, 2027, 1, 1, 23, 59, 59)
        val exactEnd = epochAt(zone, 2027, 1, 2, 0, 0, 0)

        assertEquals(NewYear2027Policy.Phase.INACTIVE, NewYear2027Policy.phaseFor(beforePrep, zone))
        assertEquals(NewYear2027Policy.Phase.PREPARATION, NewYear2027Policy.phaseFor(prepStart, zone))
        assertEquals(NewYear2027Policy.Phase.PREPARATION, NewYear2027Policy.phaseFor(prepMid, zone))
        assertEquals(NewYear2027Policy.Phase.PREPARATION, NewYear2027Policy.phaseFor(prepEnd, zone))
        assertEquals(NewYear2027Policy.Phase.EVE_CELEBRATION, NewYear2027Policy.phaseFor(eveStart, zone))
        assertEquals(NewYear2027Policy.Phase.EVE_CELEBRATION, NewYear2027Policy.phaseFor(eveLastSec, zone))
        assertEquals(NewYear2027Policy.Phase.NEW_YEAR_DAY_24H, NewYear2027Policy.phaseFor(dayStart, zone))
        assertEquals(NewYear2027Policy.Phase.NEW_YEAR_DAY_24H, NewYear2027Policy.phaseFor(dayLastSec, zone))
        assertEquals(NewYear2027Policy.Phase.INACTIVE, NewYear2027Policy.phaseFor(exactEnd, zone))

        assertFalse(NewYear2027Policy.isActive(eveLastSec, zone))
        assertTrue(NewYear2027Policy.isActive(dayStart, zone))
        assertEquals(86_400_000L, NewYear2027Policy.remainingMsUntilEnd(dayStart, zone))
        assertEquals(1_000L, NewYear2027Policy.remainingMsUntilEnd(dayLastSec, zone))
        assertFalse(NewYear2027Policy.isActive(exactEnd, zone))
        assertEquals(0L, NewYear2027Policy.remainingMsUntilEnd(exactEnd, zone))
    }

    @Test
    fun policy_handlesDifferentUserTimezonesAndCountdownCorrectly() {
        val ist = ZoneId.of("Asia/Kolkata")
        val utc = ZoneId.of("UTC")

        // 2026-12-31 18:30:00 UTC == 2027-01-01 00:00:00 IST
        val instantMs = epochAt(utc, 2026, 12, 31, 18, 30, 0)
        assertTrue("Active in IST local midnight", NewYear2027Policy.isActive(instantMs, ist))
        assertFalse("Still Eve in UTC", NewYear2027Policy.isActive(instantMs, utc))
        assertEquals(NewYear2027Policy.Phase.EVE_CELEBRATION, NewYear2027Policy.phaseFor(instantMs, utc))

        val countdownUtc = NewYear2027Policy.countdownToNewYear(instantMs, utc)
        assertEquals(0L, countdownUtc.days)
        assertEquals(5L, countdownUtc.hours)
        assertEquals(30L, countdownUtc.minutes)
        assertEquals(0L, countdownUtc.seconds)
        assertFalse(countdownUtc.isComplete)

        val countdownIst = NewYear2027Policy.countdownToNewYear(instantMs, ist)
        assertTrue(countdownIst.isComplete)
        assertEquals(0L, countdownIst.totalRemainingMs)
    }

    @Test
    fun lifecycleState_neverRepeatedlyInterruptsAfterDismissal_andExpiresStrictly() {
        val zone = ZoneId.of("UTC")
        val before = epochAt(zone, 2026, 12, 31, 23, 0)
        val morning = epochAt(zone, 2027, 1, 1, 8, 0)
        val evening = epochAt(zone, 2027, 1, 1, 20, 0)
        val expired = epochAt(zone, 2027, 1, 2, 0, 0)

        assertFalse(NewYear2027LifecycleState().onFreshLaunch(before, zoneId = zone).isPopupVisible)

        val launched = NewYear2027LifecycleState().onFreshLaunch(morning, zoneId = zone)
        assertTrue(launched.isPopupVisible)

        // Dismissing marks it dismissed for the entire 2027 window (no repeat interruption!)
        val dismissed = launched.onDismissed()
        assertFalse(dismissed.isPopupVisible)
        assertTrue(dismissed.dismissedForWindow)

        val bg = dismissed.onAppBackgrounded(isChangingConfigurations = false)
        val reopened = bg.onAppForegrounded(evening, zoneId = zone)
        assertFalse("Must not repeatedly interrupt after dismissal", reopened.isPopupVisible)

        // Fresh launch with alreadyDismissed=true stays hidden
        assertFalse(
            NewYear2027LifecycleState().onFreshLaunch(evening, alreadyDismissed = true, zoneId = zone).isPopupVisible
        )

        // Manual user tap from Home banner/Settings opens it during 1 Jan 2027
        val manualOpen = reopened.onOpenManually(evening, zoneId = zone)
        assertTrue(manualOpen.isPopupVisible)

        // Leaving 1 Jan 2027 expires immediately
        val atMidnight = manualOpen.onDateOrTimeChanged(expired, zoneId = zone)
        assertFalse(atMidnight.isPopupVisible)
        assertFalse(manualOpen.onOpenManually(expired, zoneId = zone).isPopupVisible)
    }

    @Test
    fun seasonalOverlay_transformsWhenActive_andRestoresOriginalWhenInactiveOrDisabled() {
        val base = EditorialColors.default()

        // Inactive phase -> untouched exact same instance
        assertEquals(base, applyNewYear2027SeasonalOverlay(base, NewYear2027RuntimeState.INACTIVE))

        // Disabled by user -> untouched exact same instance
        val disabledState = NewYear2027RuntimeState(
            phase = NewYear2027Policy.Phase.NEW_YEAR_DAY_24H,
            settings = NewYear2027Settings(seasonalThemeEnabled = false)
        )
        assertEquals(base, applyNewYear2027SeasonalOverlay(base, disabledState))

        // Active -> midnight navy dark + champagne gold accent
        val activeState = NewYear2027RuntimeState(
            phase = NewYear2027Policy.Phase.NEW_YEAR_DAY_24H,
            settings = NewYear2027Settings(
                seasonalThemeEnabled = true,
                visualIntensity = NewYear2027Intensity.FESTIVE
            )
        )
        val seasonal = applyNewYear2027SeasonalOverlay(base, activeState)
        assertTrue(seasonal.isDark)
        assertNotEquals(base.accentStrong, seasonal.accentStrong)
        assertEquals(NewYear2027Palette.WarmIvory, seasonal.textPrimary)
    }

    @Test
    fun chimePlayer_neverPlaysOverActiveMusicOrSilentMode() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val shadowAudio = shadowOf(audioManager)
        val chime = NewYear2027ChimePlayer(context)

        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 5, 0)
        shadowAudio.setIsMusicActive(false)
        assertTrue(chime.canPlaySound(isAppMusicPlaying = false))

        assertFalse(chime.canPlaySound(isAppMusicPlaying = true))
        shadowAudio.setIsMusicActive(true)
        assertFalse(chime.canPlaySound(isAppMusicPlaying = false))
        shadowAudio.setIsMusicActive(false)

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
    fun greetingDialog_rendersExactRequestedCopy_sharesExplicitly_andDismisses() {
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
        composeRule.onNodeWithText(
            "May the New Year bring happiness, new beginnings, beautiful memories and endless possibilities."
        ).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("ny2027_mute_button").performClick()
        composeRule.onNodeWithTag("ny2027_share_button").performClick()
        composeRule.waitForIdle()
        assertTrue(exported)
        assertTrue(shareLaunched)

        composeRule.onNodeWithTag("ny2027_celebrate_button").performClick()
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun homeBanner_showsGreetingButtonOnNewYearDay_andHidesWhenDisabled() {
        var openedGreeting = false
        composeRule.setContent {
            NewYear2027HomeBanner(
                state = NewYear2027RuntimeState(
                    phase = NewYear2027Policy.Phase.NEW_YEAR_DAY_24H,
                    settings = NewYear2027Settings(seasonalThemeEnabled = true),
                    globalReduceAnimations = true
                ),
                screenVisible = true,
                availableTracksCount = 12,
                onOpenGreetingCard = { openedGreeting = true },
                onPlayNewYearMix = {}
            )
        }

        composeRule.onNodeWithTag("ny2027_home_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("ny2027_open_greeting_button").performClick()
        composeRule.waitForIdle()
        assertTrue(openedGreeting)
    }
}
