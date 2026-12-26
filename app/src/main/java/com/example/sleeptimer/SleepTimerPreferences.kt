package com.example.sleeptimer

import android.content.Context
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

/**
 * Isolated SharedPreferences store ("mayur_sleep_timer_v1") for Sleep Timer configuration,
 * saved recurring schedules, and active timer recovery state across process recreation / reboot.
 */
class SleepTimerPreferences(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun currentBootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)

    fun loadConfig(): SleepTimerConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return SleepTimerConfig()
        return runCatching {
            val o = JSONObject(raw)
            val schedulesArr = o.optJSONArray("schedules")
            val schedules = if (schedulesArr != null) {
                buildList {
                    for (i in 0 until schedulesArr.length()) {
                        schedulesArr.optJSONObject(i)?.let { s ->
                            decodeSchedule(s)?.let { add(it) }
                        }
                    }
                }
            } else emptyList()

            val daysArr = o.optJSONArray("customDaysOfWeek")
            val customDays = if (daysArr != null) {
                (0 until daysArr.length()).map { daysArr.optInt(it) }.filter { it in 1..7 }.toSet()
            } else setOf(1, 2, 3, 4, 5)

            SleepTimerConfig(
                selectedMode = enumOrDefault(o.optString("selectedMode"), SleepTimerMode.COUNTDOWN),
                countdownMinutes = o.optInt("countdownMinutes", 30),
                targetHour = o.optInt("targetHour", 23),
                targetMinute = o.optInt("targetMinute", 0),
                repeatMode = enumOrDefault(o.optString("repeatMode"), SleepScheduleRepeatMode.ONE_TIME),
                customDaysOfWeek = customDays,
                trackLimitCount = o.optInt("trackLimitCount", 3),
                fadeDurationSeconds = o.optInt("fadeDurationSeconds", 15),
                action = enumOrDefault(o.optString("action"), SleepTimerAction.FADE_OUT_AND_PAUSE),
                reminderMinutesBefore = o.optInt("reminderMinutesBefore", 2),
                clearQueueOnStop = o.optBoolean("clearQueueOnStop", false),
                schedules = schedules
            ).normalized()
        }.getOrDefault(SleepTimerConfig())
    }

    fun saveConfig(config: SleepTimerConfig) {
        val safe = config.normalized()
        val obj = JSONObject().apply {
            put("selectedMode", safe.selectedMode.name)
            put("countdownMinutes", safe.countdownMinutes)
            put("targetHour", safe.targetHour)
            put("targetMinute", safe.targetMinute)
            put("repeatMode", safe.repeatMode.name)
            put("customDaysOfWeek", JSONArray(safe.customDaysOfWeek.sorted()))
            put("trackLimitCount", safe.trackLimitCount)
            put("fadeDurationSeconds", safe.fadeDurationSeconds)
            put("action", safe.action.name)
            put("reminderMinutesBefore", safe.reminderMinutesBefore)
            put("clearQueueOnStop", safe.clearQueueOnStop)
            val arr = JSONArray()
            safe.schedules.forEach { arr.put(encodeSchedule(it)) }
            put("schedules", arr)
        }
        prefs.edit().putString(KEY_CONFIG, obj.toString()).apply()
    }

    fun loadActiveTimer(): PersistedActiveSleepTimer? {
        val raw = prefs.getString(KEY_ACTIVE_TIMER, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val status = enumOrDefault(o.optString("status"), SleepTimerStatus.IDLE)
            if (!status.isActive) return null
            PersistedActiveSleepTimer(
                status = status,
                activeMode = enumOrDefault(o.optString("activeMode"), SleepTimerMode.COUNTDOWN),
                activeAction = enumOrDefault(o.optString("activeAction"), SleepTimerAction.FADE_OUT_AND_PAUSE),
                fadeDurationSeconds = o.optInt("fadeDurationSeconds", 15),
                reminderMinutesBefore = o.optInt("reminderMinutesBefore", 0),
                clearQueueOnStop = o.optBoolean("clearQueueOnStop", false),
                totalDurationMs = o.optLong("totalDurationMs", 0L),
                deadlineElapsedRealtimeMs = o.optLong("deadlineElapsedRealtimeMs", 0L),
                deadlineWallClockMs = o.optLong("deadlineWallClockMs", 0L),
                pausedRemainingMs = o.optLong("pausedRemainingMs", 0L),
                tracksRemaining = o.optInt("tracksRemaining", 0),
                tracksTotal = o.optInt("tracksTotal", 0),
                activeScheduleId = o.optString("activeScheduleId").takeIf { it.isNotBlank() },
                activeScheduleLabel = o.optString("activeScheduleLabel").takeIf { it.isNotBlank() },
                reminderSent = o.optBoolean("reminderSent", false),
                executionToken = o.optLong("executionToken", 0L),
                bootCount = o.optInt("bootCount", -1)
            )
        }.getOrNull()
    }

    fun saveActiveTimer(timer: PersistedActiveSleepTimer?) {
        if (timer == null || !timer.status.isActive) {
            prefs.edit().remove(KEY_ACTIVE_TIMER).apply()
            return
        }
        val o = JSONObject().apply {
            put("status", timer.status.name)
            put("activeMode", timer.activeMode.name)
            put("activeAction", timer.activeAction.name)
            put("fadeDurationSeconds", timer.fadeDurationSeconds)
            put("reminderMinutesBefore", timer.reminderMinutesBefore)
            put("clearQueueOnStop", timer.clearQueueOnStop)
            put("totalDurationMs", timer.totalDurationMs)
            put("deadlineElapsedRealtimeMs", timer.deadlineElapsedRealtimeMs)
            put("deadlineWallClockMs", timer.deadlineWallClockMs)
            put("pausedRemainingMs", timer.pausedRemainingMs)
            put("tracksRemaining", timer.tracksRemaining)
            put("tracksTotal", timer.tracksTotal)
            put("activeScheduleId", timer.activeScheduleId ?: "")
            put("activeScheduleLabel", timer.activeScheduleLabel ?: "")
            put("reminderSent", timer.reminderSent)
            put("executionToken", timer.executionToken)
            put("bootCount", timer.bootCount)
        }
        prefs.edit().putString(KEY_ACTIVE_TIMER, o.toString()).apply()
    }

    fun loadLastExecutedToken(): Long = prefs.getLong(KEY_LAST_EXECUTED_TOKEN, 0L)

    fun saveLastExecutedToken(token: Long) {
        prefs.edit().putLong(KEY_LAST_EXECUTED_TOKEN, token).apply()
    }

    fun nextExecutionToken(): Long {
        val next = prefs.getLong(KEY_NEXT_TOKEN, 1L)
        prefs.edit().putLong(KEY_NEXT_TOKEN, next + 1L).apply()
        return next
    }

    private fun encodeSchedule(s: SleepScheduleEntry): JSONObject = JSONObject().apply {
        put("id", s.id)
        put("label", s.label)
        put("hour", s.hour)
        put("minute", s.minute)
        put("repeatMode", s.repeatMode.name)
        put("daysOfWeek", JSONArray(s.daysOfWeek.sorted()))
        put("enabled", s.enabled)
        put("fadeDurationSeconds", s.fadeDurationSeconds)
        put("action", s.action.name)
        put("reminderMinutesBefore", s.reminderMinutesBefore)
        put("clearQueueOnStop", s.clearQueueOnStop)
        put("zoneId", s.zoneId)
    }

    private fun decodeSchedule(o: JSONObject): SleepScheduleEntry? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val daysArr = o.optJSONArray("daysOfWeek")
        val days = if (daysArr != null) {
            (0 until daysArr.length()).map { daysArr.optInt(it) }.filter { it in 1..7 }.toSet()
        } else setOf(1, 2, 3, 4, 5, 6, 7)
        return SleepScheduleEntry(
            id = id,
            label = o.optString("label", "Bedtime"),
            hour = o.optInt("hour", 23),
            minute = o.optInt("minute", 0),
            repeatMode = enumOrDefault(o.optString("repeatMode"), SleepScheduleRepeatMode.DAILY),
            daysOfWeek = days,
            enabled = o.optBoolean("enabled", true),
            fadeDurationSeconds = o.optInt("fadeDurationSeconds", 30),
            action = enumOrDefault(o.optString("action"), SleepTimerAction.FADE_OUT_AND_PAUSE),
            reminderMinutesBefore = o.optInt("reminderMinutesBefore", 2),
            clearQueueOnStop = o.optBoolean("clearQueueOnStop", false),
            zoneId = o.optString("zoneId", "")
        ).normalized()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }

    companion object {
        const val PREFS_NAME = "mayur_sleep_timer_v1"
        private const val KEY_CONFIG = "sleep_timer_config_json"
        private const val KEY_ACTIVE_TIMER = "active_sleep_timer_json"
        private const val KEY_LAST_EXECUTED_TOKEN = "last_executed_token"
        private const val KEY_NEXT_TOKEN = "next_execution_token"
    }
}
