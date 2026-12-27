package domain.celebration

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Automatic date-based scheduling, countdown math, and copy contract for the
 * MAYUR New Year 2027 Special Celebration.
 *
 * Schedule (evaluated in the user's local timezone, offline-safe):
 * - 27–30 Dec 2026: [Phase.PREPARATION] (subtle preparation visuals + countdown)
 * - 31 Dec 2026:    [Phase.EVE_CELEBRATION] (full New Year atmosphere + countdown)
 * - 01 Jan 2027:    [Phase.NEW_YEAR_DAY_24H] (full celebration + 24-hour greeting card)
 * - Otherwise:      [Phase.INACTIVE] (automatically restores user's original theme)
 */
object NewYear2027Policy {

    val PREP_START_DATE: LocalDate = LocalDate.of(2026, 12, 27)
    val EVE_DATE: LocalDate = LocalDate.of(2026, 12, 31)
    val NEW_YEAR_DATE: LocalDate = LocalDate.of(2027, 1, 1)
    val END_EXCLUSIVE_DATE: LocalDate = LocalDate.of(2027, 1, 2)

    const val HEADING: String = "HAPPY NEW YEAR"
    const val YEAR_LABEL: String = "2027"
    const val FULL_GREETING: String = "HAPPY NEW YEAR 2027"
    const val DATE_BADGE: String = "01 • 01 • 2027"
    const val MESSAGE: String =
        "May the New Year bring happiness, new beginnings, beautiful memories and endless possibilities."
    const val SIGNATURE: String = "With love,\nTeam MAYUR"
    const val PRIMARY_ACTION_LABEL: String = "Celebrate with MAYUR"
    const val SHARE_ACTION_LABEL: String = "Share Greeting"
    const val SHARE_CAPTION: String =
        "Happy New Year 2027! May the New Year bring happiness, new beginnings, beautiful memories and endless possibilities. — Team MAYUR"

    enum class Phase {
        INACTIVE,
        PREPARATION,
        EVE_CELEBRATION,
        NEW_YEAR_DAY_24H;

        val isSeasonalThemeActive: Boolean
            get() = this != INACTIVE

        val isFullCelebration: Boolean
            get() = this == EVE_CELEBRATION || this == NEW_YEAR_DAY_24H

        val showCountdown: Boolean
            get() = this == PREPARATION || this == EVE_CELEBRATION

        val isGreetingCardWindow: Boolean
            get() = this == NEW_YEAR_DAY_24H
    }

    enum class Window {
        BEFORE_EVENT,
        ACTIVE_24H,
        AFTER_EVENT
    }

    @Immutable
    data class Countdown(
        val days: Long,
        val hours: Long,
        val minutes: Long,
        val seconds: Long,
        val totalRemainingMs: Long
    ) {
        val isComplete: Boolean get() = totalRemainingMs <= 0L

        fun compactLabel(): String = buildString {
            if (days > 0L) {
                append(days).append("d ")
            }
            append(hours.toString().padStart(2, '0')).append("h ")
            append(minutes.toString().padStart(2, '0')).append("m ")
            append(seconds.toString().padStart(2, '0')).append("s")
        }
    }

    private fun startInstant(date: LocalDate, zoneId: ZoneId): Instant =
        date.atStartOfDay(zoneId).toInstant()

    fun phaseFor(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Phase {
        val nowInstant = Instant.ofEpochMilli(epochMs)
        val prepStart = startInstant(PREP_START_DATE, zoneId)
        val eveStart = startInstant(EVE_DATE, zoneId)
        val newYearStart = startInstant(NEW_YEAR_DATE, zoneId)
        val endExclusive = startInstant(END_EXCLUSIVE_DATE, zoneId)
        return when {
            nowInstant.isBefore(prepStart) -> Phase.INACTIVE
            nowInstant.isBefore(eveStart) -> Phase.PREPARATION
            nowInstant.isBefore(newYearStart) -> Phase.EVE_CELEBRATION
            nowInstant.isBefore(endExclusive) -> Phase.NEW_YEAR_DAY_24H
            else -> Phase.INACTIVE
        }
    }

    fun windowFor(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Window {
        val nowInstant = Instant.ofEpochMilli(epochMs)
        val newYearStart = startInstant(NEW_YEAR_DATE, zoneId)
        val endExclusive = startInstant(END_EXCLUSIVE_DATE, zoneId)
        return when {
            nowInstant.isBefore(newYearStart) -> Window.BEFORE_EVENT
            !nowInstant.isBefore(endExclusive) -> Window.AFTER_EVENT
            else -> Window.ACTIVE_24H
        }
    }

    fun isActive(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean = windowFor(epochMs, zoneId) == Window.ACTIVE_24H

    fun isSeasonalThemePeriod(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean = phaseFor(epochMs, zoneId).isSeasonalThemeActive

    /**
     * Milliseconds remaining until 01 January 2027, 00:00:00 in the user's local timezone.
     * Returns 0 once midnight arrives or after the celebration ends.
     */
    fun countdownToNewYear(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Countdown {
        val targetMs = startInstant(NEW_YEAR_DATE, zoneId).toEpochMilli()
        val remainingMs = (targetMs - epochMs).coerceAtLeast(0L)
        val totalSeconds = remainingMs / 1_000L
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return Countdown(
            days = days,
            hours = hours,
            minutes = minutes,
            seconds = seconds,
            totalRemainingMs = remainingMs
        )
    }

    /**
     * Milliseconds remaining until the end of the 24-hour greeting window
     * (02 January 2027, 00:00:00 in the user's local timezone).
     */
    fun remainingMsUntilEnd(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        if (!isActive(epochMs, zoneId)) return 0L
        val endMs = startInstant(END_EXCLUSIVE_DATE, zoneId).toEpochMilli()
        return (endMs - epochMs).coerceAtLeast(0L)
    }

    /**
     * Next transition epoch (local timezone) so foreground screens can refresh right on
     * phase boundaries without polling continuously in the background.
     */
    fun nextTransitionEpochMs(
        epochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val nowInstant = Instant.ofEpochMilli(epochMs)
        val boundaries = listOf(
            startInstant(PREP_START_DATE, zoneId),
            startInstant(EVE_DATE, zoneId),
            startInstant(NEW_YEAR_DATE, zoneId),
            startInstant(END_EXCLUSIVE_DATE, zoneId)
        )
        return boundaries.firstOrNull { it.isAfter(nowInstant) }?.toEpochMilli()
    }

    fun formattedLocalTime(
        epochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDateTime().toString()
    }
}

/**
 * Pure lifecycle state machine for the 24-hour New Year 2027 Greeting Card:
 * - Shows automatically ONLY during 01 January 2027 (user local time) and ONLY if not already dismissed.
 * - Never repeatedly interrupts users on foreground/background bounces after dismissal.
 * - Supports explicit user-initiated viewing from the Home banner or Settings during the 24h window.
 * - Automatically closes/clears when the clock or timezone leaves 01 January 2027 local time.
 */
data class NewYear2027LifecycleState(
    val isPopupVisible: Boolean = false,
    val wentToBackground: Boolean = false,
    val dismissedInCurrentForeground: Boolean = false,
    val dismissedForWindow: Boolean = false
) {
    fun onFreshLaunch(
        epochMs: Long,
        alreadyDismissed: Boolean = dismissedForWindow,
        seasonalEnabled: Boolean = true,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): NewYear2027LifecycleState {
        return if (seasonalEnabled && !alreadyDismissed && NewYear2027Policy.isActive(epochMs, zoneId)) {
            NewYear2027LifecycleState(
                isPopupVisible = true,
                wentToBackground = false,
                dismissedInCurrentForeground = false,
                dismissedForWindow = false
            )
        } else {
            NewYear2027LifecycleState(
                isPopupVisible = false,
                wentToBackground = false,
                dismissedInCurrentForeground = alreadyDismissed,
                dismissedForWindow = alreadyDismissed
            )
        }
    }

    fun onAppBackgrounded(isChangingConfigurations: Boolean): NewYear2027LifecycleState {
        if (isChangingConfigurations) return this
        return copy(wentToBackground = true)
    }

    fun onAppForegrounded(
        epochMs: Long,
        alreadyDismissed: Boolean = dismissedForWindow,
        seasonalEnabled: Boolean = true,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): NewYear2027LifecycleState {
        if (!seasonalEnabled || !NewYear2027Policy.isActive(epochMs, zoneId)) {
            return copy(isPopupVisible = false, wentToBackground = false)
        }
        val persistedDismiss = alreadyDismissed || dismissedForWindow || dismissedInCurrentForeground
        if (persistedDismiss) {
            // Never repeatedly interrupt users after they have dismissed the greeting card.
            return copy(
                isPopupVisible = false,
                wentToBackground = false,
                dismissedForWindow = true,
                dismissedInCurrentForeground = true
            )
        }
        return if (!isPopupVisible) {
            copy(isPopupVisible = true, wentToBackground = false)
        } else {
            copy(wentToBackground = false)
        }
    }

    fun onDateOrTimeChanged(
        epochMs: Long,
        alreadyDismissed: Boolean = dismissedForWindow,
        seasonalEnabled: Boolean = true,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): NewYear2027LifecycleState {
        if (!seasonalEnabled || !NewYear2027Policy.isActive(epochMs, zoneId)) {
            return copy(isPopupVisible = false, wentToBackground = false)
        }
        val persistedDismiss = alreadyDismissed || dismissedForWindow || dismissedInCurrentForeground
        return if (!isPopupVisible && !persistedDismiss) {
            copy(isPopupVisible = true, wentToBackground = false)
        } else {
            this
        }
    }

    fun onOpenManually(
        epochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): NewYear2027LifecycleState {
        if (!NewYear2027Policy.isActive(epochMs, zoneId)) {
            return copy(isPopupVisible = false, wentToBackground = false)
        }
        return copy(
            isPopupVisible = true,
            wentToBackground = false
        )
    }

    fun onDismissed(): NewYear2027LifecycleState {
        return copy(
            isPopupVisible = false,
            wentToBackground = false,
            dismissedInCurrentForeground = true,
            dismissedForWindow = true
        )
    }

    fun onWindowExpired(): NewYear2027LifecycleState = NewYear2027LifecycleState()
}

/**
 * Intensity levels for MAYUR's temporary New Year 2027 visual layer.
 */
enum class NewYear2027Intensity(
    val id: String,
    val label: String,
    val description: String,
    val themeBlendStrength: Float,
    val particleCount: Int,
    val effectAlpha: Float
) {
    SUBTLE(
        id = "subtle",
        label = "Subtle",
        description = "Delicate champagne accents & minimal sparkles",
        themeBlendStrength = 0.55f,
        particleCount = 10,
        effectAlpha = 0.34f
    ),
    BALANCED(
        id = "balanced",
        label = "Balanced",
        description = "Warm midnight gold theme & gentle floating stars",
        themeBlendStrength = 0.78f,
        particleCount = 18,
        effectAlpha = 0.54f
    ),
    FESTIVE(
        id = "festive",
        label = "Festive",
        description = "Full New Year 2027 ambiance & soft firework glows",
        themeBlendStrength = 0.94f,
        particleCount = 26,
        effectAlpha = 0.74f
    );

    companion object {
        fun fromId(id: String?): NewYear2027Intensity =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BALANCED
    }
}
