package domain.celebration

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Exact 24-hour timing and copy contract for the MAYUR Happy New Year 2027 Celebration.
 *
 * Start: 01 January 2027, 00:00:00 IST (inclusive)
 * End:   02 January 2027, 00:00:00 IST (exclusive)
 * Zone:  Asia/Kolkata (IST, UTC+05:30)
 */
object NewYear2027Policy {

    val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

    val START_IST: ZonedDateTime = ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, IST_ZONE)
    val END_IST: ZonedDateTime = ZonedDateTime.of(2027, 1, 2, 0, 0, 0, 0, IST_ZONE)

    val START_EPOCH_MS: Long = START_IST.toInstant().toEpochMilli()
    val END_EPOCH_MS: Long = END_IST.toInstant().toEpochMilli()

    const val HEADING: String = "HAPPY NEW YEAR"
    const val YEAR_LABEL: String = "2027"
    const val DATE_BADGE: String = "01 • 01 • 2027"
    const val MESSAGE: String =
        "May this New Year bring you endless happiness, beautiful memories, good health, success and new beginnings. May every moment be filled with joy and every dream find its way to reality."
    const val SIGNATURE: String = "With love,\nTeam MAYUR"
    const val PRIMARY_ACTION_LABEL: String = "Celebrate with MAYUR"
    const val SHARE_ACTION_LABEL: String = "Share Greeting"
    const val SHARE_CAPTION: String =
        "Happy New Year 2027! Wishing you endless happiness, good health, success and new beginnings. — With love, Team MAYUR"

    enum class Window {
        BEFORE_EVENT,
        ACTIVE_24H,
        AFTER_EVENT
    }

    fun windowFor(epochMs: Long = System.currentTimeMillis()): Window = when {
        epochMs < START_EPOCH_MS -> Window.BEFORE_EVENT
        epochMs >= END_EPOCH_MS -> Window.AFTER_EVENT
        else -> Window.ACTIVE_24H
    }

    fun isActive(epochMs: Long = System.currentTimeMillis()): Boolean =
        windowFor(epochMs) == Window.ACTIVE_24H

    /**
     * Converts the device's local epoch timestamp to the current calendar view in IST
     * and returns milliseconds remaining until 02 January 2027, 00:00:00 IST.
     */
    fun remainingMsUntilEnd(epochMs: Long = System.currentTimeMillis()): Long {
        if (!isActive(epochMs)) return 0L
        return (END_EPOCH_MS - epochMs).coerceAtLeast(0L)
    }

    fun formattedIstTime(epochMs: Long): String {
        return Instant.ofEpochMilli(epochMs).atZone(IST_ZONE).toLocalDateTime().toString()
    }
}

/**
 * Pure lifecycle state machine ensuring:
 * - Popup appears on every fresh app launch and every return to foreground during 1 Jan 2027 IST.
 * - Dismissing hides it only for the current foreground session (never permanently blocked).
 * - Configuration changes (rotation) do not re-trigger a dismissed popup or stack duplicates.
 * - Strictly expires at 02 January 2027, 00:00:00 IST.
 * - Never overlaps duplicate dialogs.
 */
data class NewYear2027LifecycleState(
    val isPopupVisible: Boolean = false,
    val wentToBackground: Boolean = false,
    val dismissedInCurrentForeground: Boolean = false
) {
    fun onFreshLaunch(epochMs: Long): NewYear2027LifecycleState {
        return if (NewYear2027Policy.isActive(epochMs)) {
            NewYear2027LifecycleState(
                isPopupVisible = true,
                wentToBackground = false,
                dismissedInCurrentForeground = false
            )
        } else {
            NewYear2027LifecycleState()
        }
    }

    fun onAppBackgrounded(isChangingConfigurations: Boolean): NewYear2027LifecycleState {
        if (isChangingConfigurations) return this
        return copy(wentToBackground = true)
    }

    fun onAppForegrounded(epochMs: Long): NewYear2027LifecycleState {
        if (!NewYear2027Policy.isActive(epochMs)) {
            return NewYear2027LifecycleState()
        }
        // Returning from background re-opens the celebration popup even if dismissed earlier today.
        if (wentToBackground) {
            return NewYear2027LifecycleState(
                isPopupVisible = true,
                wentToBackground = false,
                dismissedInCurrentForeground = false
            )
        }
        // Same foreground session (e.g., configuration change or redundant ON_START): preserve current visibility.
        return if (!isPopupVisible && !dismissedInCurrentForeground) {
            copy(isPopupVisible = true)
        } else {
            this
        }
    }

    fun onDateOrTimeChanged(epochMs: Long): NewYear2027LifecycleState {
        return if (!NewYear2027Policy.isActive(epochMs)) {
            NewYear2027LifecycleState()
        } else if (!isPopupVisible && !dismissedInCurrentForeground) {
            copy(isPopupVisible = true)
        } else {
            this
        }
    }

    fun onDismissed(): NewYear2027LifecycleState {
        return copy(
            isPopupVisible = false,
            wentToBackground = false,
            dismissedInCurrentForeground = true
        )
    }

    fun onWindowExpired(): NewYear2027LifecycleState = NewYear2027LifecycleState()
}
