package com.example.sleeptimer

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.sleeptimer.SleepTimerSheetContent
import ui.theme.EditorialColors
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xhdpi")
class MayurSleepTimerSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var prefs: SleepTimerPreferences
    private lateinit var alarms: FakeAlarmBridge
    private lateinit var notifier: FakeNotifier
    private lateinit var playback: FakePlaybackBridge

    private var fakeElapsedMs = 1_000_000L
    private var fakeWallMs = ZonedDateTime.of(2026, 3, 7, 22, 0, 0, 0, ZoneId.of("America/New_York"))
        .toInstant().toEpochMilli()
    private var fakeZone: ZoneId = ZoneId.of("America/New_York")

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(SleepTimerPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        prefs = SleepTimerPreferences(context)
        alarms = FakeAlarmBridge()
        notifier = FakeNotifier()
        playback = FakePlaybackBridge()
        fakeElapsedMs = 1_000_000L
        fakeWallMs = ZonedDateTime.of(2026, 3, 7, 22, 0, 0, 0, ZoneId.of("America/New_York"))
            .toInstant().toEpochMilli()
        fakeZone = ZoneId.of("America/New_York")
    }

    private fun newController(): SleepTimerController {
        val c = SleepTimerController(
            preferences = prefs,
            alarmBridge = alarms,
            notifier = notifier,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            elapsedClockMs = { fakeElapsedMs },
            wallClockMs = { fakeWallMs },
            zoneProvider = { fakeZone }
        )
        c.attachPlaybackBridge(playback)
        return c
    }

    @Test
    fun countdownPauseResumeExtendCancelAndExactExpiry() {
        val controller = newController()
        val started = controller.startCountdown(
            durationMs = 10 * 60_000L,
            action = SleepTimerAction.FADE_OUT_AND_PAUSE,
            fadeSeconds = 15,
            reminderMinutes = 2
        )
        assertEquals(SleepTimerStatus.RUNNING, started.status)
        assertEquals(10, started.remainingMinutesRoundedUp)
        assertTrue(alarms.countdownScheduledCount >= 1)
        assertTrue(alarms.reminderScheduledCount >= 1)

        // Advance 4 minutes monotonically
        fakeElapsedMs += 4 * 60_000L
        controller.tickOnceForTest()
        assertEquals(6 * 60_000L, controller.state.value.remainingMs)

        // Pause -> clock advances while paused -> remaining must not shrink
        controller.pauseTimer()
        assertEquals(SleepTimerStatus.PAUSED, controller.state.value.status)
        fakeElapsedMs += 3 * 60_000L
        assertEquals(6 * 60_000L, controller.state.value.pausedRemainingMs)

        // Resume & extend by 5 minutes -> 11 minutes left
        controller.resumeTimer()
        assertEquals(SleepTimerStatus.RUNNING, controller.state.value.status)
        controller.extendActiveTimerByMinutes(5)
        assertEquals(11 * 60_000L, controller.state.value.remainingMs)

        // Reminder triggers at <= 2m remaining
        fakeElapsedMs += 9 * 60_000L + 30_000L
        controller.tickOnceForTest()
        assertEquals(1, notifier.reminderCount)

        // Enter fade window (10s left of 15s fade)
        fakeElapsedMs += 1 * 60_000L + 20_000L
        controller.tickOnceForTest()
        assertEquals(SleepTimerStatus.FADING_OUT, controller.state.value.status)
        assertTrue("Expected smooth attenuation during fade", playback.lastVolumeScale < 0.8f && playback.lastVolumeScale > 0f)

        // Expire
        val token = controller.state.value.executionToken
        fakeElapsedMs += 15_000L
        controller.tickOnceForTest()
        assertEquals(SleepTimerStatus.COMPLETED, controller.state.value.status)
        assertEquals(1, playback.pauseCalls)
        assertEquals(0, playback.stopCalls)
        assertEquals("Volume must restore to 1.0f for next resume", 1.0f, playback.lastVolumeScale, 0.001f)
        assertEquals(1, notifier.completionCount)

        // Duplicate alarm firing with same token must be ignored
        controller.onAlarmExpired(token)
        assertEquals(1, playback.pauseCalls)
        assertEquals(1, notifier.completionCount)
    }

    @Test
    fun cancelTimerRestoresVolumeAndCancelsAlarms() {
        val controller = newController()
        controller.startCountdown(durationMs = 60_000L, fadeSeconds = 30)
        fakeElapsedMs += 45_000L
        controller.tickOnceForTest()
        assertTrue(playback.lastVolumeScale < 0.9f)

        controller.cancelTimer()
        assertEquals(SleepTimerStatus.IDLE, controller.state.value.status)
        assertEquals(1.0f, playback.lastVolumeScale, 0.001f)
        assertTrue(alarms.cancelActiveCount >= 1)
    }

    @Test
    fun endOfSongEndOfQueueAndTrackLimitWorkAccurately() {
        val controller = newController()

        // 1. End of Song
        controller.startEndOfSong(action = SleepTimerAction.FADE_OUT_AND_STOP, fadeSeconds = 20, clearQueueOnStop = false)
        controller.onTrackProgress(positionMs = 190_000L, durationMs = 200_000L, isLastInQueue = false, repeatMode = RepeatMode.ALL)
        assertTrue("End of song should fade near end", playback.lastVolumeScale < 0.8f)
        assertTrue(controller.onTrackCompleted(isLastInQueue = false, repeatMode = RepeatMode.ALL, isAutoRadioActive = false))
        assertEquals(1, playback.stopCalls)
        assertFalse("Queue must stay preserved when clearQueueOnStop is false", playback.lastClearQueueArg)

        // 2. End of Queue
        controller.startEndOfQueue(action = SleepTimerAction.PAUSE)
        assertFalse(controller.onTrackCompleted(isLastInQueue = false, repeatMode = RepeatMode.OFF, isAutoRadioActive = false))
        assertFalse(controller.onTrackCompleted(isLastInQueue = true, repeatMode = RepeatMode.ALL, isAutoRadioActive = false))
        assertTrue(controller.onTrackCompleted(isLastInQueue = true, repeatMode = RepeatMode.OFF, isAutoRadioActive = false))
        assertEquals(1, playback.pauseCalls)

        // 3. Track Limit (3 tracks)
        controller.startTrackLimit(trackCount = 3, action = SleepTimerAction.STOP, clearQueueOnStop = true)
        assertFalse(controller.onTrackCompleted(isLastInQueue = false, repeatMode = RepeatMode.OFF, isAutoRadioActive = false))
        assertEquals(2, controller.state.value.tracksRemaining)
        assertFalse(controller.onTrackCompleted(isLastInQueue = false, repeatMode = RepeatMode.OFF, isAutoRadioActive = false))
        assertEquals(1, controller.state.value.tracksRemaining)
        assertTrue(controller.onTrackCompleted(isLastInQueue = false, repeatMode = RepeatMode.OFF, isAutoRadioActive = false))
        assertEquals(2, playback.stopCalls)
        assertTrue("Queue clears only when explicitly opted in", playback.lastClearQueueArg)
    }

    @Test
    fun stopAfterCurrentTrackTransitionsCleanlyFromCountdown() {
        val controller = newController()
        controller.startCountdown(durationMs = 30_000L, action = SleepTimerAction.STOP_AFTER_CURRENT_TRACK)
        fakeElapsedMs += 31_000L
        controller.tickOnceForTest()
        assertEquals(SleepTimerStatus.WAITING_TRACK_END, controller.state.value.status)
        assertEquals(0, playback.stopCalls)

        assertTrue(controller.onTrackCompleted(isLastInQueue = false, repeatMode = RepeatMode.OFF, isAutoRadioActive = false))
        assertEquals(1, playback.stopCalls)
    }

    @Test
    fun cosineFadeCurveIsSmoothAndMonotonic() {
        var prev = 1.01f
        for (i in 0..100) {
            val g = SleepTimerScheduleMath.fadeGainForProgress(i / 100f)
            assertTrue("Fade gain must be monotonic non-increasing at step $i ($g > $prev)", g <= prev + 1e-5f)
            assertTrue(g in 0f..1f)
            prev = g
        }
        assertEquals(1.0f, SleepTimerScheduleMath.fadeGainForProgress(0f), 0.0001f)
        assertEquals(0.0f, SleepTimerScheduleMath.fadeGainForProgress(1f), 0.0001f)
    }

    @Test
    fun dstTransitionAndRecurringScheduleMathAreSafe() {
        val ny = ZoneId.of("America/New_York")
        // Spring-forward gap: 2026-03-08 02:30 does not exist in New York
        val beforeSpring = ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, ny).toInstant().toEpochMilli()
        val nextSpring = SleepTimerScheduleMath.computeNextTriggerMillis(
            hour = 2,
            minute = 30,
            repeatMode = SleepScheduleRepeatMode.DAILY,
            daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7),
            zoneId = ny,
            nowEpochMs = beforeSpring
        )
        assertNotNull(nextSpring)
        assertTrue(nextSpring!! > beforeSpring)

        // Weekdays schedule from Saturday night should land on Monday
        val saturdayNight = ZonedDateTime.of(2026, 3, 7, 23, 30, 0, 0, ny).toInstant().toEpochMilli()
        val nextWeekday = SleepTimerScheduleMath.computeNextTriggerMillis(
            hour = 23,
            minute = 0,
            repeatMode = SleepScheduleRepeatMode.WEEKDAYS,
            daysOfWeek = emptySet(),
            zoneId = ny,
            nowEpochMs = saturdayNight
        )
        assertNotNull(nextWeekday)
        val weekdayDay = java.time.Instant.ofEpochMilli(nextWeekday!!).atZone(ny).dayOfWeek.value
        assertEquals(1, weekdayDay) // Monday

        // One-time schedule disables itself after triggering, recurring stays enabled and re-arms
        val controller = newController()
        val oneTime = controller.saveSchedule(
            SleepScheduleEntry(label = "Once", hour = 23, minute = 0, repeatMode = SleepScheduleRepeatMode.ONE_TIME, action = SleepTimerAction.PAUSE, fadeDurationSeconds = 0)
        )
        val daily = controller.saveSchedule(
            SleepScheduleEntry(label = "Nightly", hour = 23, minute = 30, repeatMode = SleepScheduleRepeatMode.DAILY, action = SleepTimerAction.PAUSE, fadeDurationSeconds = 0)
        )
        val recurringBefore = alarms.recurringScheduledCount
        controller.onScheduleAlarmTriggered(oneTime.id)
        assertFalse(controller.config.value.schedules.first { it.id == oneTime.id }.enabled)
        assertEquals(1, playback.pauseCalls)

        // Playback must be active again before the recurring nightly schedule triggers
        playback.playing = true
        controller.onScheduleAlarmTriggered(daily.id)
        assertTrue(controller.config.value.schedules.first { it.id == daily.id }.enabled)
        assertTrue(alarms.recurringScheduledCount > recurringBefore)
        assertEquals(2, playback.pauseCalls)
    }

    @Test
    fun processRecreationAndRebootRecoveryWorkCleanly() {
        val controller1 = newController()
        controller1.startCountdown(durationMs = 20 * 60_000L, action = SleepTimerAction.PAUSE)
        // Advance 5 minutes and simulate fresh controller instance (process recreation)
        fakeElapsedMs += 5 * 60_000L
        fakeWallMs += 5 * 60_000L

        val controller2 = newController()
        assertEquals(SleepTimerStatus.RUNNING, controller2.state.value.status)
        assertEquals(15 * 60_000L, controller2.state.value.remainingMs)

        // Simulate reboot: elapsed clock resets to 10_000ms, wall clock moves +5 minutes
        fakeElapsedMs = 10_000L
        fakeWallMs += 5 * 60_000L
        controller2.onDeviceBootOrClockChanged(isBoot = true)
        assertEquals(SleepTimerStatus.RUNNING, controller2.state.value.status)
        assertEquals(10 * 60_000L, controller2.state.value.remainingMs)

        // Simulate reboot hours AFTER timer expired -> clears cleanly without unexpected playback stop
        fakeWallMs += 4 * 60 * 60_000L
        val controller3 = newController()
        controller3.onDeviceBootOrClockChanged(isBoot = true)
        assertFalse(controller3.state.value.isActive)
        assertEquals(0, playback.pauseCalls)
        assertNull(prefs.loadActiveTimer())
    }

    @Test
    fun sleepTimerUiSupportsAllModesPresetsAndControls() {
        val controller = newController()
        composeRule.setContent {
            SleepTimerSheetContent(
                controller = controller,
                currentSongTitle = "Midnight Drive",
                remainingQueueTracks = 4,
                colors = EditorialColors.default(),
                onDismiss = {}
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sleep_timer_dial").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_preset_15m").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(15, controller.config.value.countdownMinutes)

        composeRule.onNodeWithTag("sleep_timer_start_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(SleepTimerStatus.RUNNING, controller.state.value.status)

        composeRule.onNodeWithTag("sleep_timer_pause_btn").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(SleepTimerStatus.PAUSED, controller.state.value.status)

        composeRule.onNodeWithTag("sleep_timer_resume_btn").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(SleepTimerStatus.RUNNING, controller.state.value.status)

        composeRule.onNodeWithTag("sleep_timer_cancel_btn").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(SleepTimerStatus.IDLE, controller.state.value.status)

        composeRule.onNodeWithTag("sleep_mode_specific_time").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sleep_save_schedule_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, controller.config.value.schedules.size)
    }

    private class FakeAlarmBridge : SleepTimerAlarmBridge {
        var countdownScheduledCount = 0
        var reminderScheduledCount = 0
        var specificScheduledCount = 0
        var recurringScheduledCount = 0
        var cancelActiveCount = 0
        override fun canScheduleExactAlarms(): Boolean = true
        override fun scheduleCountdownExpiry(triggerElapsedRealtimeMs: Long, token: Long) { countdownScheduledCount++ }
        override fun scheduleReminder(triggerWallClockMs: Long, token: Long, isElapsedRealtime: Boolean) { reminderScheduledCount++ }
        override fun scheduleSpecificTimeStop(triggerWallClockMs: Long, token: Long) { specificScheduledCount++ }
        override fun scheduleRecurringEntry(schedule: SleepScheduleEntry, triggerWallClockMs: Long) { recurringScheduledCount++ }
        override fun cancelActiveTimerAlarms() { cancelActiveCount++ }
        override fun cancelRecurringEntry(scheduleId: String) {}
    }

    private class FakeNotifier : SleepTimerNotificationBridge {
        var reminderCount = 0
        var completionCount = 0
        override fun showReminderNotification(remainingLabel: String, token: Long) { reminderCount++ }
        override fun showCompletionNotification(message: String) { completionCount++ }
        override fun dismissReminderNotification() {}
    }

    private class FakePlaybackBridge : SleepTimerPlaybackBridge {
        var playing = true
        var lastVolumeScale = 1.0f
        var pauseCalls = 0
        var stopCalls = 0
        var lastClearQueueArg = false
        var lastCompletionMessage: String? = null
        override fun isCurrentlyPlaying(): Boolean = playing
        override fun setFadeVolumeScale(scale: Float) { lastVolumeScale = scale }
        override fun pausePlayback() { pauseCalls++; playing = false }
        override fun stopPlayback(clearQueue: Boolean) { stopCalls++; lastClearQueueArg = clearQueue; playing = false }
        override fun onTimerCompletedMessage(message: String) { lastCompletionMessage = message }
    }
}
