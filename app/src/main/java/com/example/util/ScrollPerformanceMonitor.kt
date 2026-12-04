package com.example.util

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Immutable frame-timing summary captured with zero main-thread allocations.
 */
data class ScrollJankSnapshot(
    val refreshRateHz: Float = 60f,
    val frameBudgetNanos: Long = 16_666_667L,
    val totalFrames: Int = 0,
    val jankyFrames: Int = 0,
    val worstFrameNanos: Long = 0L
) {
    val jankPercent: Float
        get() = if (totalFrames <= 0) 0f else (jankyFrames.toFloat() * 100f) / totalFrames.toFloat()
}

/**
 * Pure refresh-rate-aware frame budget evaluator (60Hz / 90Hz / 120Hz / 144Hz).
 */
object ScrollFrameBudgetEvaluator {
    private const val NANOS_PER_SECOND = 1_000_000_000.0

    fun computeFrameBudgetNanos(refreshRateHz: Float): Long {
        val safeHz = refreshRateHz.takeIf { it.isFinite() && it >= 24f }?.coerceIn(24f, 240f) ?: 60f
        return (NANOS_PER_SECOND / safeHz.toDouble()).toLong()
    }

    fun isJankyFrame(totalDurationNanos: Long, frameBudgetNanos: Long): Boolean {
        if (totalDurationNanos <= 0L || frameBudgetNanos <= 0L) return false
        // Allow a 1ms scheduling margin to avoid false positives from minor VSYNC jitter
        return totalDurationNanos > frameBudgetNanos + 1_000_000L
    }
}

/**
 * Lightweight, off-main-thread frame-jank monitor backed by [Window.OnFrameMetricsAvailableListener]
 * (API 24+, compatible with Android 8.0–16 / API 26–36).
 *
 * Reports frame timing metrics on a dedicated low-priority HandlerThread so monitoring itself
 * never adds main-thread work or causes scrolling stutter.
 */
class ScrollPerformanceMonitor {
    private val totalFrames = AtomicInteger(0)
    private val jankyFrames = AtomicInteger(0)
    private val worstFrameNanos = AtomicLong(0L)

    private val _snapshot = MutableStateFlow(ScrollJankSnapshot())
    val snapshot: StateFlow<ScrollJankSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var refreshRateHz: Float = 60f

    @Volatile
    private var frameBudgetNanos: Long = ScrollFrameBudgetEvaluator.computeFrameBudgetNanos(60f)

    private var handlerThread: HandlerThread? = null
    private var attachedWindow: Window? = null
    private var metricsListener: Window.OnFrameMetricsAvailableListener? = null

    fun attach(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val window = activity.window ?: return
        if (attachedWindow === window && metricsListener != null) return

        detach()

        refreshRateHz = resolveDisplayRefreshRate(activity)
        frameBudgetNanos = ScrollFrameBudgetEvaluator.computeFrameBudgetNanos(refreshRateHz)

        val thread = HandlerThread("mayur_frame_metrics", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply {
            start()
        }
        val handler = Handler(thread.looper)

        val listener = createListener()
        runCatching {
            window.addOnFrameMetricsAvailableListener(listener, handler)
            handlerThread = thread
            attachedWindow = window
            metricsListener = listener
        }.onFailure {
            thread.quitSafely()
        }
    }

    fun detach() {
        val window = attachedWindow
        val listener = metricsListener
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && window != null && listener != null) {
            runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
        }
        attachedWindow = null
        metricsListener = null
        handlerThread?.quitSafely()
        handlerThread = null
    }

    fun reset() {
        totalFrames.set(0)
        jankyFrames.set(0)
        worstFrameNanos.set(0L)
        _snapshot.value = ScrollJankSnapshot(
            refreshRateHz = refreshRateHz,
            frameBudgetNanos = frameBudgetNanos
        )
    }

    internal fun recordFrameDurationForTest(totalDurationNanos: Long, overrideRefreshHz: Float? = null) {
        if (overrideRefreshHz != null) {
            refreshRateHz = overrideRefreshHz
            frameBudgetNanos = ScrollFrameBudgetEvaluator.computeFrameBudgetNanos(overrideRefreshHz)
        }
        onFrameDuration(totalDurationNanos)
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private fun createListener(): Window.OnFrameMetricsAvailableListener {
        return Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
            val totalDuration = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
            onFrameDuration(totalDuration)
        }
    }

    private fun onFrameDuration(totalDurationNanos: Long) {
        if (totalDurationNanos <= 0L) return
        val total = totalFrames.incrementAndGet()
        val isJank = ScrollFrameBudgetEvaluator.isJankyFrame(totalDurationNanos, frameBudgetNanos)
        val janky = if (isJank) jankyFrames.incrementAndGet() else jankyFrames.get()
        var currentWorst = worstFrameNanos.get()
        while (totalDurationNanos > currentWorst && !worstFrameNanos.compareAndSet(currentWorst, totalDurationNanos)) {
            currentWorst = worstFrameNanos.get()
        }
        // Publish periodically (or on jank) to avoid unnecessary StateFlow churn on every VSYNC
        if (isJank || total % 30 == 0) {
            _snapshot.value = ScrollJankSnapshot(
                refreshRateHz = refreshRateHz,
                frameBudgetNanos = frameBudgetNanos,
                totalFrames = total,
                jankyFrames = janky,
                worstFrameNanos = worstFrameNanos.get()
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplayRefreshRate(activity: Activity): Float {
        return runCatching {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                activity.windowManager?.defaultDisplay
            }
            display?.refreshRate?.takeIf { it.isFinite() && it >= 24f } ?: 60f
        }.getOrDefault(60f)
    }
}
