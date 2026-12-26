package com.example.sleeptimer

import android.content.Context
import android.os.SystemClock
import com.example.model.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.UUID

/**
 * Callback bridge decoupling [SleepTimerController] from [com.example.viewmodel.SonoraViewModel]
 * and [com.example.service.SonoraMusicService] so both production playback and JVM tests work identically.
 */
interface SleepTimerPlaybackBridge {
    fun isCurrentlyPlaying(): Boolean
    fun setFadeVolumeScale(scale: Float)
    fun pausePlayback()
    fun stopPlayback(clearQueue: Boolean)
    fun onTimerCompletedMessage(message: String)
}

/**
 * Single-instance coordinator for MAYUR's Advanced Sleep Timer System.
 *
 * Guarantees:
 * - Monotonic elapsedRealtime clock for active countdown accuracy.
 * - Wall-clock + java.time ZonedDateTime for DST/time-zone-safe schedules.
 * - Smooth cosine fade-out strictly via playback volume multiplier (never device master volume).
 * - Tokenized idempotency preventing duplicate pause/stop execution.
 * - Process recreation & device reboot recovery.
 */
class SleepTimerController internal constructor(
    private val preferences: SleepTimerPreferences,
    private val alarmBridge: SleepTimerAlarmBridge,
    private val notifier: SleepTimerNotificationBridge,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() }
) {
    private val _config = MutableStateFlow(preferences.loadConfig())
    val config: StateFlow<SleepTimerConfig> = _config.asStateFlow()

    private val _state = MutableStateFlow(
        SleepTimerState(
            activeMode = _config.value.selectedMode,
            activeAction = _config.value.action,
            fadeDurationSeconds = _config.value.fadeDurationSeconds,
            reminderMinutesBefore = _config.value.reminderMinutesBefore,
            clearQueueOnStop = _config.value.clearQueueOnStop,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
    )
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    @Volatile
    private var playbackBridge: SleepTimerPlaybackBridge? = null

    @Volatile
    private var fallbackServiceBridge: SleepTimerPlaybackBridge? = null

    private var tickerJob: Job? = null
    private var fadeJob: Job? = null
    private var lastExecutedToken: Long = preferences.loadLastExecutedToken()

    init {
        restoreFromPersistence(isBoot = false)
        rescheduleAllEnabledSchedules()
    }

    fun attachPlaybackBridge(bridge: SleepTimerPlaybackBridge?) {
        playbackBridge = bridge
        // If playback is idle when UI reattaches, keep fade scale neutral
        if (!_state.value.isActive || _state.value.status == SleepTimerStatus.PAUSED) {
            bridge?.setFadeVolumeScale(1.0f)
        }
    }

    fun attachFallbackServiceBridge(bridge: SleepTimerPlaybackBridge?) {
        fallbackServiceBridge = bridge
    }

    private fun activeBridge(): SleepTimerPlaybackBridge? = playbackBridge ?: fallbackServiceBridge

    fun updateConfig(transform: (SleepTimerConfig) -> SleepTimerConfig) {
        val next = transform(_config.value).normalized()
        _config.value = next
        preferences.saveConfig(next)
        if (!_state.value.isActive) {
            _state.value = _state.value.copy(
                activeMode = next.selectedMode,
                activeAction = next.action,
                fadeDurationSeconds = next.fadeDurationSeconds,
                reminderMinutesBefore = next.reminderMinutesBefore,
                clearQueueOnStop = next.clearQueueOnStop,
                exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
            )
        }
    }

    fun startFromCurrentConfig(): SleepTimerState {
        val cfg = _config.value
        return when (cfg.selectedMode) {
            SleepTimerMode.COUNTDOWN -> startCountdown(
                durationMs = cfg.countdownMinutes * 60_000L,
                action = cfg.action,
                fadeSeconds = effectiveFadeSeconds(cfg.action, cfg.fadeDurationSeconds),
                reminderMinutes = cfg.reminderMinutesBefore,
                clearQueueOnStop = cfg.clearQueueOnStop
            )
            SleepTimerMode.END_OF_SONG -> startEndOfSong(
                action = cfg.action,
                fadeSeconds = effectiveFadeSeconds(cfg.action, cfg.fadeDurationSeconds),
                clearQueueOnStop = cfg.clearQueueOnStop
            )
            SleepTimerMode.END_OF_QUEUE -> startEndOfQueue(
                action = cfg.action,
                fadeSeconds = effectiveFadeSeconds(cfg.action, cfg.fadeDurationSeconds),
                clearQueueOnStop = cfg.clearQueueOnStop
            )
            SleepTimerMode.SPECIFIC_TIME -> startSpecificTime(
                hour = cfg.targetHour,
                minute = cfg.targetMinute,
                repeatMode = cfg.repeatMode,
                customDays = cfg.customDaysOfWeek,
                action = cfg.action,
                fadeSeconds = effectiveFadeSeconds(cfg.action, cfg.fadeDurationSeconds),
                reminderMinutes = cfg.reminderMinutesBefore,
                clearQueueOnStop = cfg.clearQueueOnStop
            )
            SleepTimerMode.TRACK_LIMIT -> startTrackLimit(
                trackCount = cfg.trackLimitCount,
                action = cfg.action,
                fadeSeconds = effectiveFadeSeconds(cfg.action, cfg.fadeDurationSeconds),
                clearQueueOnStop = cfg.clearQueueOnStop
            )
        }
    }

    fun startCountdown(
        durationMs: Long,
        action: SleepTimerAction = _config.value.action,
        fadeSeconds: Int = effectiveFadeSeconds(action, _config.value.fadeDurationSeconds),
        reminderMinutes: Int = _config.value.reminderMinutesBefore,
        clearQueueOnStop: Boolean = _config.value.clearQueueOnStop
    ): SleepTimerState {
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        cancelActiveJobsAndAlarms(resetFade = true)
        val token = preferences.nextExecutionToken()
        val nowElapsed = elapsedClockMs()
        val nowWall = wallClockMs()
        val deadlineElapsed = nowElapsed + safeDuration
        val deadlineWall = nowWall + safeDuration

        val next = SleepTimerState(
            status = SleepTimerStatus.RUNNING,
            activeMode = SleepTimerMode.COUNTDOWN,
            activeAction = action,
            fadeDurationSeconds = fadeSeconds.coerceIn(0, SleepTimerDefaults.MAX_FADE_SECONDS),
            reminderMinutesBefore = reminderMinutes.coerceIn(0, SleepTimerDefaults.MAX_REMINDER_MINUTES),
            clearQueueOnStop = clearQueueOnStop,
            totalDurationMs = safeDuration,
            remainingMs = safeDuration,
            deadlineElapsedRealtimeMs = deadlineElapsed,
            deadlineWallClockMs = deadlineWall,
            executionToken = token,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
        _state.value = next
        persistActive(next)
        alarmBridge.scheduleCountdownExpiry(deadlineElapsed, token)
        scheduleReminderIfNeeded(next, nowElapsed, nowWall, isCountdown = true)
        startTicker()
        return next
    }

    fun startSpecificTime(
        hour: Int,
        minute: Int,
        repeatMode: SleepScheduleRepeatMode = SleepScheduleRepeatMode.ONE_TIME,
        customDays: Set<Int> = _config.value.customDaysOfWeek,
        action: SleepTimerAction = _config.value.action,
        fadeSeconds: Int = effectiveFadeSeconds(action, _config.value.fadeDurationSeconds),
        reminderMinutes: Int = _config.value.reminderMinutesBefore,
        clearQueueOnStop: Boolean = _config.value.clearQueueOnStop,
        scheduleId: String? = null,
        scheduleLabel: String? = null
    ): SleepTimerState {
        val nowWall = wallClockMs()
        val nowElapsed = elapsedClockMs()
        val zone = zoneProvider()
        val targetWall = SleepTimerScheduleMath.computeNextTriggerMillis(
            hour = hour,
            minute = minute,
            repeatMode = repeatMode,
            daysOfWeek = customDays,
            zoneId = zone,
            nowEpochMs = nowWall
        ) ?: return _state.value

        cancelActiveJobsAndAlarms(resetFade = true)
        val remaining = (targetWall - nowWall).coerceAtLeast(1_000L)
        val token = preferences.nextExecutionToken()

        val next = SleepTimerState(
            status = SleepTimerStatus.RUNNING,
            activeMode = SleepTimerMode.SPECIFIC_TIME,
            activeAction = action,
            fadeDurationSeconds = fadeSeconds.coerceIn(0, SleepTimerDefaults.MAX_FADE_SECONDS),
            reminderMinutesBefore = reminderMinutes.coerceIn(0, SleepTimerDefaults.MAX_REMINDER_MINUTES),
            clearQueueOnStop = clearQueueOnStop,
            totalDurationMs = remaining,
            remainingMs = remaining,
            deadlineElapsedRealtimeMs = nowElapsed + remaining,
            deadlineWallClockMs = targetWall,
            activeScheduleId = scheduleId,
            activeScheduleLabel = scheduleLabel,
            executionToken = token,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
        _state.value = next
        persistActive(next)
        alarmBridge.scheduleSpecificTimeStop(targetWall, token)
        scheduleReminderIfNeeded(next, nowElapsed, nowWall, isCountdown = false)
        startTicker()
        return next
    }

    fun startEndOfSong(
        action: SleepTimerAction = _config.value.action,
        fadeSeconds: Int = effectiveFadeSeconds(action, _config.value.fadeDurationSeconds),
        clearQueueOnStop: Boolean = _config.value.clearQueueOnStop
    ): SleepTimerState {
        cancelActiveJobsAndAlarms(resetFade = true)
        val token = preferences.nextExecutionToken()
        val next = SleepTimerState(
            status = SleepTimerStatus.WAITING_TRACK_END,
            activeMode = SleepTimerMode.END_OF_SONG,
            activeAction = action,
            fadeDurationSeconds = fadeSeconds.coerceIn(0, SleepTimerDefaults.MAX_FADE_SECONDS),
            clearQueueOnStop = clearQueueOnStop,
            tracksRemaining = 1,
            tracksTotal = 1,
            executionToken = token,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
        _state.value = next
        persistActive(next)
        return next
    }

    fun startEndOfQueue(
        action: SleepTimerAction = _config.value.action,
        fadeSeconds: Int = effectiveFadeSeconds(action, _config.value.fadeDurationSeconds),
        clearQueueOnStop: Boolean = _config.value.clearQueueOnStop
    ): SleepTimerState {
        cancelActiveJobsAndAlarms(resetFade = true)
        val token = preferences.nextExecutionToken()
        val next = SleepTimerState(
            status = SleepTimerStatus.WAITING_QUEUE_END,
            activeMode = SleepTimerMode.END_OF_QUEUE,
            activeAction = action,
            fadeDurationSeconds = fadeSeconds.coerceIn(0, SleepTimerDefaults.MAX_FADE_SECONDS),
            clearQueueOnStop = clearQueueOnStop,
            executionToken = token,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
        _state.value = next
        persistActive(next)
        return next
    }

    fun startTrackLimit(
        trackCount: Int,
        action: SleepTimerAction = _config.value.action,
        fadeSeconds: Int = effectiveFadeSeconds(action, _config.value.fadeDurationSeconds),
        clearQueueOnStop: Boolean = _config.value.clearQueueOnStop
    ): SleepTimerState {
        val safeCount = trackCount.coerceIn(1, SleepTimerDefaults.MAX_TRACK_LIMIT)
        cancelActiveJobsAndAlarms(resetFade = true)
        val token = preferences.nextExecutionToken()
        val next = SleepTimerState(
            status = SleepTimerStatus.RUNNING,
            activeMode = SleepTimerMode.TRACK_LIMIT,
            activeAction = action,
            fadeDurationSeconds = fadeSeconds.coerceIn(0, SleepTimerDefaults.MAX_FADE_SECONDS),
            clearQueueOnStop = clearQueueOnStop,
            tracksRemaining = safeCount,
            tracksTotal = safeCount,
            executionToken = token,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
        _state.value = next
        persistActive(next)
        return next
    }

    fun pauseTimer() {
        val cur = _state.value
        if (cur.status != SleepTimerStatus.RUNNING && cur.status != SleepTimerStatus.FADING_OUT) return
        if (cur.activeMode != SleepTimerMode.COUNTDOWN) return
        val remaining = (cur.deadlineElapsedRealtimeMs - elapsedClockMs()).coerceAtLeast(1_000L)
        tickerJob?.cancel()
        fadeJob?.cancel()
        alarmBridge.cancelActiveTimerAlarms()
        notifier.dismissReminderNotification()
        activeBridge()?.setFadeVolumeScale(1.0f)

        val paused = cur.copy(
            status = SleepTimerStatus.PAUSED,
            remainingMs = remaining,
            pausedRemainingMs = remaining,
            fadeProgress = 0f
        )
        _state.value = paused
        persistActive(paused)
    }

    fun resumeTimer() {
        val cur = _state.value
        if (cur.status != SleepTimerStatus.PAUSED || cur.pausedRemainingMs <= 0L) return
        val nowElapsed = elapsedClockMs()
        val nowWall = wallClockMs()
        val deadlineElapsed = nowElapsed + cur.pausedRemainingMs
        val deadlineWall = nowWall + cur.pausedRemainingMs
        val resumed = cur.copy(
            status = SleepTimerStatus.RUNNING,
            remainingMs = cur.pausedRemainingMs,
            deadlineElapsedRealtimeMs = deadlineElapsed,
            deadlineWallClockMs = deadlineWall,
            pausedRemainingMs = 0L,
            fadeProgress = 0f
        )
        _state.value = resumed
        persistActive(resumed)
        alarmBridge.scheduleCountdownExpiry(deadlineElapsed, resumed.executionToken)
        scheduleReminderIfNeeded(resumed, nowElapsed, nowWall, isCountdown = true)
        startTicker()
    }

    fun extendActiveTimerByMinutes(minutes: Int) {
        if (minutes <= 0) return
        val cur = _state.value
        if (!cur.isActive) return
        val addMs = minutes * 60_000L
        if (cur.status == SleepTimerStatus.PAUSED) {
            val nextRem = cur.pausedRemainingMs + addMs
            val updated = cur.copy(pausedRemainingMs = nextRem, remainingMs = nextRem, totalDurationMs = cur.totalDurationMs + addMs)
            _state.value = updated
            persistActive(updated)
            return
        }
        if (cur.activeMode == SleepTimerMode.COUNTDOWN || cur.activeMode == SleepTimerMode.SPECIFIC_TIME) {
            val nowElapsed = elapsedClockMs()
            val nowWall = wallClockMs()
            val newDeadlineElapsed = maxOf(cur.deadlineElapsedRealtimeMs, nowElapsed) + addMs
            val newDeadlineWall = maxOf(cur.deadlineWallClockMs, nowWall) + addMs
            val newRem = (newDeadlineElapsed - nowElapsed).coerceAtLeast(1_000L)
            activeBridge()?.setFadeVolumeScale(1.0f)
            notifier.dismissReminderNotification()
            val updated = cur.copy(
                status = SleepTimerStatus.RUNNING,
                totalDurationMs = maxOf(cur.totalDurationMs + addMs, newRem),
                remainingMs = newRem,
                deadlineElapsedRealtimeMs = newDeadlineElapsed,
                deadlineWallClockMs = newDeadlineWall,
                fadeProgress = 0f,
                reminderSent = false
            )
            _state.value = updated
            persistActive(updated)
            if (cur.activeMode == SleepTimerMode.COUNTDOWN) {
                alarmBridge.scheduleCountdownExpiry(newDeadlineElapsed, updated.executionToken)
            } else {
                alarmBridge.scheduleSpecificTimeStop(newDeadlineWall, updated.executionToken)
            }
            scheduleReminderIfNeeded(updated, nowElapsed, nowWall, isCountdown = cur.activeMode == SleepTimerMode.COUNTDOWN)
            startTicker()
        }
    }

    fun cancelTimer() {
        cancelActiveJobsAndAlarms(resetFade = true)
        val cfg = _config.value
        _state.value = SleepTimerState(
            status = SleepTimerStatus.IDLE,
            activeMode = cfg.selectedMode,
            activeAction = cfg.action,
            fadeDurationSeconds = cfg.fadeDurationSeconds,
            reminderMinutesBefore = cfg.reminderMinutesBefore,
            clearQueueOnStop = cfg.clearQueueOnStop,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
        preferences.saveActiveTimer(null)
    }

    fun dismissCompletionMessage() {
        _state.value = _state.value.copy(lastCompletionMessage = null)
    }

    /**
     * Restores normal playback volume whenever the user manually resumes playback or starts a new session
     * (never permanently lowers volume after a fade-out).
     */
    fun onPlaybackStartedOrResumed() {
        val cur = _state.value
        if (cur.status != SleepTimerStatus.FADING_OUT) {
            activeBridge()?.setFadeVolumeScale(1.0f)
        }
    }

    /**
     * Called during playback progress updates (~4 Hz) so End-of-Song / End-of-Queue / Track-Limit
     * can perform a smooth fade-out near the end of the final track without modifying Media3/ExoPlayer.
     */
    fun onTrackProgress(positionMs: Long, durationMs: Long, isLastInQueue: Boolean, repeatMode: RepeatMode) {
        val cur = _state.value
        if (!cur.isActive || cur.fadeDurationSeconds <= 0 || durationMs <= 2_000L) return
        val shouldFadeThisTrack = when (cur.status) {
            SleepTimerStatus.WAITING_TRACK_END -> true
            SleepTimerStatus.WAITING_QUEUE_END -> isLastInQueue && repeatMode == RepeatMode.OFF
            SleepTimerStatus.RUNNING -> cur.activeMode == SleepTimerMode.TRACK_LIMIT && cur.tracksRemaining == 1
            else -> false
        }
        if (!shouldFadeThisTrack) return

        val remainingTrackMs = (durationMs - positionMs).coerceAtLeast(0L)
        val fadeMs = (cur.fadeDurationSeconds * 1_000L).coerceAtMost(durationMs / 2L)
        if (fadeMs > 0L && remainingTrackMs in 0..fadeMs) {
            val progress = (1f - remainingTrackMs.toFloat() / fadeMs.toFloat()).coerceIn(0f, 1f)
            val gain = SleepTimerScheduleMath.fadeGainForProgress(progress)
            activeBridge()?.setFadeVolumeScale(gain)
            if (cur.fadeProgress != progress) {
                _state.value = cur.copy(fadeProgress = progress)
            }
        }
    }

    /**
     * Called from playback track-completion handlers (foreground, background, or autonomous service).
     * Returns `true` if the Sleep Timer handled the completion and playback should STOP here
     * instead of advancing to the next song.
     */
    fun onTrackCompleted(
        isLastInQueue: Boolean,
        repeatMode: RepeatMode,
        isAutoRadioActive: Boolean
    ): Boolean {
        val cur = _state.value
        if (!cur.isActive) return false

        return when (cur.status) {
            SleepTimerStatus.WAITING_TRACK_END -> {
                executeTerminalAction(cur, message = "Sleep Timer stopped after current track")
                true
            }
            SleepTimerStatus.WAITING_QUEUE_END -> {
                val queueReachedEnd = isLastInQueue && repeatMode == RepeatMode.OFF && !isAutoRadioActive
                if (queueReachedEnd) {
                    executeTerminalAction(cur, message = "Sleep Timer stopped at end of queue")
                    true
                } else {
                    false
                }
            }
            SleepTimerStatus.RUNNING -> {
                if (cur.activeMode == SleepTimerMode.TRACK_LIMIT) {
                    val left = cur.tracksRemaining - 1
                    if (left <= 0) {
                        executeTerminalAction(cur, message = "Sleep Timer stopped after track limit")
                        true
                    } else {
                        val updated = cur.copy(tracksRemaining = left, fadeProgress = 0f)
                        _state.value = updated
                        persistActive(updated)
                        activeBridge()?.setFadeVolumeScale(1.0f)
                        false
                    }
                } else {
                    false
                }
            }
            else -> false
        }
    }

    // ---------------------------------------------------------------------------------------------
    // SAVED SCHEDULES (one-time, daily, weekdays, custom days)
    // ---------------------------------------------------------------------------------------------

    fun saveSchedule(entry: SleepScheduleEntry): SleepScheduleEntry {
        val normalized = entry.copy(
            id = entry.id.ifBlank { UUID.randomUUID().toString() },
            zoneId = zoneProvider().id
        ).normalized()
        val updatedList = _config.value.schedules.toMutableList()
        val idx = updatedList.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) updatedList[idx] = normalized else updatedList.add(normalized)
        updateConfig { it.copy(schedules = updatedList) }
        if (normalized.enabled) {
            val next = SleepTimerScheduleMath.computeNextTriggerForSchedule(normalized, wallClockMs(), zoneProvider())
            if (next != null) alarmBridge.scheduleRecurringEntry(normalized, next)
        } else {
            alarmBridge.cancelRecurringEntry(normalized.id)
        }
        return normalized
    }

    fun toggleScheduleEnabled(scheduleId: String, enabled: Boolean) {
        val existing = _config.value.schedules.firstOrNull { it.id == scheduleId } ?: return
        saveSchedule(existing.copy(enabled = enabled))
    }

    fun deleteSchedule(scheduleId: String) {
        alarmBridge.cancelRecurringEntry(scheduleId)
        updateConfig { cfg -> cfg.copy(schedules = cfg.schedules.filterNot { it.id == scheduleId }) }
    }

    fun rescheduleAllEnabledSchedules() {
        val nowWall = wallClockMs()
        val zone = zoneProvider()
        _config.value.schedules.forEach { schedule ->
            if (schedule.enabled) {
                val next = SleepTimerScheduleMath.computeNextTriggerForSchedule(schedule, nowWall, zone)
                if (next != null) {
                    alarmBridge.scheduleRecurringEntry(schedule, next)
                } else {
                    alarmBridge.cancelRecurringEntry(schedule.id)
                }
            } else {
                alarmBridge.cancelRecurringEntry(schedule.id)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // ALARM / SYSTEM CALLBACKS
    // ---------------------------------------------------------------------------------------------

    fun onAlarmExpired(token: Long) {
        val cur = _state.value
        if (!cur.isActive) return
        if (token > 0L && cur.executionToken != token) return
        if (cur.status == SleepTimerStatus.PAUSED || cur.status == SleepTimerStatus.WAITING_TRACK_END || cur.status == SleepTimerStatus.WAITING_QUEUE_END) {
            return
        }
        handleTimerExpiry(cur)
    }

    fun onReminderAlarm(token: Long) {
        val cur = _state.value
        if (!cur.isActive || cur.reminderSent) return
        if (token > 0L && cur.executionToken != token) return
        val remMs = remainingMsNow(cur)
        if (remMs <= 0L) return
        val label = SleepTimerScheduleMath.formatDurationCompact(remMs)
        notifier.showReminderNotification(label, cur.executionToken)
        val updated = cur.copy(reminderSent = true)
        _state.value = updated
        persistActive(updated)
    }

    fun onScheduleAlarmTriggered(scheduleId: String) {
        val schedule = _config.value.schedules.firstOrNull { it.id == scheduleId } ?: return
        if (!schedule.enabled) return

        // Always re-arm recurring schedules first (or disable one-time schedule)
        if (schedule.repeatMode == SleepScheduleRepeatMode.ONE_TIME) {
            saveSchedule(schedule.copy(enabled = false))
        } else {
            val nextTrigger = SleepTimerScheduleMath.computeNextTriggerForSchedule(
                schedule = schedule,
                nowEpochMs = wallClockMs() + 2_000L,
                systemZone = zoneProvider()
            )
            if (nextTrigger != null) {
                alarmBridge.scheduleRecurringEntry(schedule, nextTrigger)
            }
        }

        // Only trigger stop action if playback is actually active (never start music/interrupt idle state)
        val bridge = activeBridge()
        if (bridge == null || !bridge.isCurrentlyPlaying()) return

        val fadeSec = effectiveFadeSeconds(schedule.action, schedule.fadeDurationSeconds)
        val token = preferences.nextExecutionToken()
        val synthetic = SleepTimerState(
            status = SleepTimerStatus.RUNNING,
            activeMode = SleepTimerMode.SPECIFIC_TIME,
            activeAction = schedule.action,
            fadeDurationSeconds = fadeSec,
            clearQueueOnStop = schedule.clearQueueOnStop,
            activeScheduleId = schedule.id,
            activeScheduleLabel = schedule.label,
            executionToken = token
        )
        if (fadeSec > 0 && schedule.action != SleepTimerAction.STOP_AFTER_CURRENT_TRACK) {
            _state.value = synthetic
            beginFadeOutAndExecute(synthetic, "Sleep schedule '${schedule.label}' stopped playback")
        } else {
            handleTimerExpiry(synthetic)
        }
    }

    fun onDeviceBootOrClockChanged(isBoot: Boolean) {
        restoreFromPersistence(isBoot = isBoot)
        rescheduleAllEnabledSchedules()
    }

    internal fun tickOnceForTest() {
        processTick()
    }

    internal fun restoreFromPersistence(isBoot: Boolean) {
        val saved = preferences.loadActiveTimer() ?: return
        if (saved.executionToken > 0L && saved.executionToken == lastExecutedToken) {
            preferences.saveActiveTimer(null)
            return
        }
        val nowElapsed = elapsedClockMs()
        val nowWall = wallClockMs()
        val sameBoot = !isBoot && saved.bootCount >= 0 && saved.bootCount == preferences.currentBootCount()

        when (saved.status) {
            SleepTimerStatus.WAITING_TRACK_END, SleepTimerStatus.WAITING_QUEUE_END -> {
                _state.value = SleepTimerState(
                    status = saved.status,
                    activeMode = saved.activeMode,
                    activeAction = saved.activeAction,
                    fadeDurationSeconds = saved.fadeDurationSeconds,
                    clearQueueOnStop = saved.clearQueueOnStop,
                    tracksRemaining = saved.tracksRemaining,
                    tracksTotal = saved.tracksTotal,
                    executionToken = saved.executionToken,
                    exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
                )
            }
            SleepTimerStatus.PAUSED -> {
                _state.value = SleepTimerState(
                    status = SleepTimerStatus.PAUSED,
                    activeMode = saved.activeMode,
                    activeAction = saved.activeAction,
                    fadeDurationSeconds = saved.fadeDurationSeconds,
                    reminderMinutesBefore = saved.reminderMinutesBefore,
                    clearQueueOnStop = saved.clearQueueOnStop,
                    totalDurationMs = saved.totalDurationMs,
                    remainingMs = saved.pausedRemainingMs,
                    pausedRemainingMs = saved.pausedRemainingMs,
                    executionToken = saved.executionToken,
                    exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
                )
            }
            SleepTimerStatus.RUNNING, SleepTimerStatus.FADING_OUT -> {
                if (saved.activeMode == SleepTimerMode.TRACK_LIMIT) {
                    _state.value = SleepTimerState(
                        status = SleepTimerStatus.RUNNING,
                        activeMode = SleepTimerMode.TRACK_LIMIT,
                        activeAction = saved.activeAction,
                        fadeDurationSeconds = saved.fadeDurationSeconds,
                        clearQueueOnStop = saved.clearQueueOnStop,
                        tracksRemaining = saved.tracksRemaining.coerceAtLeast(1),
                        tracksTotal = saved.tracksTotal.coerceAtLeast(1),
                        executionToken = saved.executionToken,
                        exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
                    )
                    return
                }

                val remaining = if (saved.activeMode == SleepTimerMode.COUNTDOWN && sameBoot) {
                    saved.deadlineElapsedRealtimeMs - nowElapsed
                } else {
                    saved.deadlineWallClockMs - nowWall
                }

                if (remaining <= 0L) {
                    val overdueMs = -remaining
                    if (overdueMs <= SleepTimerDefaults.REBOOT_EXPIRY_GRACE_MS && activeBridge()?.isCurrentlyPlaying() == true) {
                        executeTerminalAction(
                            SleepTimerState(
                                status = SleepTimerStatus.RUNNING,
                                activeMode = saved.activeMode,
                                activeAction = saved.activeAction,
                                fadeDurationSeconds = saved.fadeDurationSeconds,
                                clearQueueOnStop = saved.clearQueueOnStop,
                                executionToken = saved.executionToken
                            ),
                            message = "Sleep Timer finished"
                        )
                    } else {
                        // Expired long ago while process/device was off -> clear cleanly without surprise stops
                        preferences.saveActiveTimer(null)
                        alarmBridge.cancelActiveTimerAlarms()
                    }
                    return
                }

                val restoredDeadlineElapsed = nowElapsed + remaining
                val restoredDeadlineWall = nowWall + remaining
                val restored = SleepTimerState(
                    status = SleepTimerStatus.RUNNING,
                    activeMode = saved.activeMode,
                    activeAction = saved.activeAction,
                    fadeDurationSeconds = saved.fadeDurationSeconds,
                    reminderMinutesBefore = saved.reminderMinutesBefore,
                    clearQueueOnStop = saved.clearQueueOnStop,
                    totalDurationMs = maxOf(saved.totalDurationMs, remaining),
                    remainingMs = remaining,
                    deadlineElapsedRealtimeMs = restoredDeadlineElapsed,
                    deadlineWallClockMs = restoredDeadlineWall,
                    activeScheduleId = saved.activeScheduleId,
                    activeScheduleLabel = saved.activeScheduleLabel,
                    reminderSent = saved.reminderSent,
                    executionToken = saved.executionToken,
                    exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
                )
                _state.value = restored
                persistActive(restored)
                if (restored.activeMode == SleepTimerMode.COUNTDOWN) {
                    alarmBridge.scheduleCountdownExpiry(restoredDeadlineElapsed, restored.executionToken)
                } else {
                    alarmBridge.scheduleSpecificTimeStop(restoredDeadlineWall, restored.executionToken)
                }
                scheduleReminderIfNeeded(restored, nowElapsed, nowWall, isCountdown = restored.activeMode == SleepTimerMode.COUNTDOWN)
                startTicker()
            }
            SleepTimerStatus.IDLE, SleepTimerStatus.COMPLETED -> Unit
        }
    }

    // ---------------------------------------------------------------------------------------------
    // INTERNAL TICK, FADE & TERMINAL EXECUTION
    // ---------------------------------------------------------------------------------------------

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val cur = _state.value
                if (cur.status != SleepTimerStatus.RUNNING && cur.status != SleepTimerStatus.FADING_OUT) break
                processTick()
                val stepMs = if (_state.value.status == SleepTimerStatus.FADING_OUT) 100L else 500L
                delay(stepMs)
            }
        }
    }

    private fun processTick() {
        val cur = _state.value
        if (cur.status != SleepTimerStatus.RUNNING && cur.status != SleepTimerStatus.FADING_OUT) return
        if (cur.activeMode != SleepTimerMode.COUNTDOWN && cur.activeMode != SleepTimerMode.SPECIFIC_TIME) return

        val remaining = remainingMsNow(cur)
        if (remaining <= 0L) {
            handleTimerExpiry(cur)
            return
        }

        // Check in-process reminder fallback (guarantees reminder works even if alarm is slightly delayed)
        var reminderAlreadySent = cur.reminderSent
        if (!reminderAlreadySent && cur.reminderMinutesBefore > 0) {
            val reminderWindowMs = cur.reminderMinutesBefore * 60_000L
            if (remaining <= reminderWindowMs && cur.totalDurationMs > reminderWindowMs) {
                notifier.showReminderNotification(
                    SleepTimerScheduleMath.formatDurationCompact(remaining),
                    cur.executionToken
                )
                reminderAlreadySent = true
            }
        }

        // Smooth fade-out strictly inside fadeDurationSeconds before expiry
        val fadeWindowMs = cur.fadeDurationSeconds * 1_000L
        if (fadeWindowMs > 0L && remaining <= fadeWindowMs && cur.activeAction != SleepTimerAction.STOP_AFTER_CURRENT_TRACK) {
            val progress = (1f - remaining.toFloat() / fadeWindowMs.toFloat()).coerceIn(0f, 1f)
            val gain = SleepTimerScheduleMath.fadeGainForProgress(progress)
            activeBridge()?.setFadeVolumeScale(gain)
            _state.value = cur.copy(
                status = SleepTimerStatus.FADING_OUT,
                remainingMs = remaining,
                fadeProgress = progress,
                reminderSent = reminderAlreadySent
            )
        } else {
            _state.value = cur.copy(
                remainingMs = remaining,
                reminderSent = reminderAlreadySent
            )
        }
    }

    private fun handleTimerExpiry(cur: SleepTimerState) {
        if (cur.activeAction == SleepTimerAction.STOP_AFTER_CURRENT_TRACK) {
            tickerJob?.cancel()
            alarmBridge.cancelActiveTimerAlarms()
            notifier.dismissReminderNotification()
            val waiting = cur.copy(
                status = SleepTimerStatus.WAITING_TRACK_END,
                remainingMs = 0L,
                fadeProgress = 0f
            )
            _state.value = waiting
            persistActive(waiting)
            return
        }

        val label = when {
            !cur.activeScheduleLabel.isNullOrBlank() -> "Sleep schedule '${cur.activeScheduleLabel}' stopped playback"
            cur.activeAction.isStopPlayback -> "Sleep Timer stopped playback"
            else -> "Sleep Timer paused playback"
        }
        executeTerminalAction(cur, label)
    }

    private fun beginFadeOutAndExecute(cur: SleepTimerState, message: String) {
        fadeJob?.cancel()
        val durationMs = (cur.fadeDurationSeconds * 1_000L).coerceAtLeast(1_000L)
        val startElapsed = elapsedClockMs()
        _state.value = cur.copy(status = SleepTimerStatus.FADING_OUT, totalDurationMs = durationMs, remainingMs = durationMs)
        fadeJob = scope.launch {
            while (isActive) {
                val elapsed = (elapsedClockMs() - startElapsed).coerceAtLeast(0L)
                val progress = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val gain = SleepTimerScheduleMath.fadeGainForProgress(progress)
                activeBridge()?.setFadeVolumeScale(gain)
                _state.value = _state.value.copy(
                    remainingMs = (durationMs - elapsed).coerceAtLeast(0L),
                    fadeProgress = progress
                )
                if (progress >= 1f) break
                delay(100L)
            }
            executeTerminalAction(cur, message)
        }
    }

    private fun executeTerminalAction(cur: SleepTimerState, message: String) {
        // Atomic duplicate-execution guard
        if (cur.executionToken > 0L && cur.executionToken == lastExecutedToken) return
        if (cur.executionToken > 0L) {
            lastExecutedToken = cur.executionToken
            preferences.saveLastExecutedToken(cur.executionToken)
        }

        tickerJob?.cancel()
        fadeJob?.cancel()
        alarmBridge.cancelActiveTimerAlarms()
        notifier.dismissReminderNotification()
        preferences.saveActiveTimer(null)

        val bridge = activeBridge()
        if (cur.activeAction.isStopPlayback) {
            bridge?.stopPlayback(clearQueue = cur.clearQueueOnStop)
        } else {
            bridge?.pausePlayback()
        }
        // Always restore internal fade multiplier immediately after pausing/stopping so next resume is at normal volume
        bridge?.setFadeVolumeScale(1.0f)

        val cfg = _config.value
        _state.value = SleepTimerState(
            status = SleepTimerStatus.COMPLETED,
            activeMode = cfg.selectedMode,
            activeAction = cfg.action,
            fadeDurationSeconds = cfg.fadeDurationSeconds,
            reminderMinutesBefore = cfg.reminderMinutesBefore,
            clearQueueOnStop = cfg.clearQueueOnStop,
            fadeProgress = 0f,
            lastCompletionMessage = message,
            exactAlarmAvailable = alarmBridge.canScheduleExactAlarms()
        )
        bridge?.onTimerCompletedMessage(message)
        notifier.showCompletionNotification(message)
    }

    private fun scheduleReminderIfNeeded(
        state: SleepTimerState,
        nowElapsed: Long,
        nowWall: Long,
        isCountdown: Boolean
    ) {
        if (state.reminderMinutesBefore <= 0) return
        val reminderOffsetMs = state.reminderMinutesBefore * 60_000L
        if (state.remainingMs <= reminderOffsetMs + 5_000L) return
        if (isCountdown) {
            alarmBridge.scheduleReminder(
                triggerWallClockMs = state.deadlineElapsedRealtimeMs - reminderOffsetMs,
                token = state.executionToken,
                isElapsedRealtime = true
            )
        } else {
            alarmBridge.scheduleReminder(
                triggerWallClockMs = (state.deadlineWallClockMs - reminderOffsetMs).coerceAtLeast(nowWall + 1_000L),
                token = state.executionToken,
                isElapsedRealtime = false
            )
        }
    }

    private fun remainingMsNow(cur: SleepTimerState): Long {
        return if (cur.activeMode == SleepTimerMode.COUNTDOWN) {
            (cur.deadlineElapsedRealtimeMs - elapsedClockMs()).coerceAtLeast(0L)
        } else {
            (cur.deadlineWallClockMs - wallClockMs()).coerceAtLeast(0L)
        }
    }

    private fun effectiveFadeSeconds(action: SleepTimerAction, configuredFadeSeconds: Int): Int {
        return when {
            action.usesFadeOut -> if (configuredFadeSeconds > 0) configuredFadeSeconds else 15
            action == SleepTimerAction.STOP_AFTER_CURRENT_TRACK -> 0
            else -> configuredFadeSeconds
        }
    }

    private fun cancelActiveJobsAndAlarms(resetFade: Boolean) {
        tickerJob?.cancel()
        fadeJob?.cancel()
        alarmBridge.cancelActiveTimerAlarms()
        notifier.dismissReminderNotification()
        if (resetFade) {
            activeBridge()?.setFadeVolumeScale(1.0f)
        }
    }

    private fun persistActive(state: SleepTimerState) {
        if (!state.isActive) {
            preferences.saveActiveTimer(null)
            return
        }
        preferences.saveActiveTimer(
            PersistedActiveSleepTimer(
                status = state.status,
                activeMode = state.activeMode,
                activeAction = state.activeAction,
                fadeDurationSeconds = state.fadeDurationSeconds,
                reminderMinutesBefore = state.reminderMinutesBefore,
                clearQueueOnStop = state.clearQueueOnStop,
                totalDurationMs = state.totalDurationMs,
                deadlineElapsedRealtimeMs = state.deadlineElapsedRealtimeMs,
                deadlineWallClockMs = state.deadlineWallClockMs,
                pausedRemainingMs = state.pausedRemainingMs,
                tracksRemaining = state.tracksRemaining,
                tracksTotal = state.tracksTotal,
                activeScheduleId = state.activeScheduleId,
                activeScheduleLabel = state.activeScheduleLabel,
                reminderSent = state.reminderSent,
                executionToken = state.executionToken,
                bootCount = preferences.currentBootCount()
            )
        )
    }

    companion object {
        @Volatile
        private var instance: SleepTimerController? = null

        fun getInstance(context: Context): SleepTimerController {
            return instance ?: synchronized(this) {
                instance ?: SleepTimerController(
                    preferences = SleepTimerPreferences(context.applicationContext),
                    alarmBridge = SleepTimerScheduler(context.applicationContext),
                    notifier = SleepTimerNotifier(context.applicationContext)
                ).also { instance = it }
            }
        }
    }
}
