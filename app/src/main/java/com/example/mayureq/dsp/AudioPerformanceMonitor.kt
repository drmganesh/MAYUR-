package com.example.mayureq.dsp

import com.example.mayureq.model.AudioPerformanceSnapshot
import com.example.mayureq.model.linearToDb
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free, zero-allocation real-time audio performance and metering monitor.
 * Safe to write on the audio thread and poll on the UI thread.
 */
class AudioPerformanceMonitor {
    private val processedFrames = AtomicLong(0L)
    private val clippedSamplesPrevented = AtomicLong(0L)
    private val parameterUpdates = AtomicLong(0L)
    private val totalBlocks = AtomicLong(0L)
    private val totalProcessNs = AtomicLong(0L)
    private val maxBlockProcessNs = AtomicLong(0L)
    private val overBudgetBlocks = AtomicLong(0L)
    private val lastBlockBudgetNs = AtomicLong(0L)

    // IEEE-754 float bits stored in AtomicInteger for zero-allocation lock-free reads/writes
    private val inputPeakBits = AtomicInteger(0f.toRawBits())
    private val outputPeakBits = AtomicInteger(0f.toRawBits())
    private val compGrBits = AtomicInteger(0f.toRawBits())
    private val limiterGrBits = AtomicInteger(0f.toRawBits())

    fun recordParameterUpdate() {
        parameterUpdates.incrementAndGet()
    }

    fun recordBlock(
        frameCount: Int,
        inputPeakLinear: Float,
        outputPeakLinear: Float,
        compressorGrDb: Float,
        limiterGrDb: Float,
        clippedPrevented: Long,
        elapsedNs: Long,
        sampleRateHz: Int = 48_000
    ) {
        processedFrames.addAndGet(frameCount.toLong())
        if (clippedPrevented > 0L) clippedSamplesPrevented.addAndGet(clippedPrevented)
        totalBlocks.incrementAndGet()
        if (elapsedNs >= 0L) {
            totalProcessNs.addAndGet(elapsedNs)
            var prevMax = maxBlockProcessNs.get()
            while (elapsedNs > prevMax) {
                if (maxBlockProcessNs.compareAndSet(prevMax, elapsedNs)) break
                prevMax = maxBlockProcessNs.get()
            }
            if (frameCount > 0 && sampleRateHz > 0) {
                val budgetNs = (frameCount.toLong() * 1_000_000_000L) / sampleRateHz.toLong()
                lastBlockBudgetNs.lazySet(budgetNs)
                if (elapsedNs > budgetNs / 2L) {
                    overBudgetBlocks.incrementAndGet()
                }
            }
        }

        // Smooth decay peak meters so UI readouts stay readable without stalling
        val prevIn = Float.fromBits(inputPeakBits.get())
        val nextIn = if (inputPeakLinear >= prevIn) inputPeakLinear else prevIn * 0.88f
        inputPeakBits.lazySet(nextIn.toRawBits())

        val prevOut = Float.fromBits(outputPeakBits.get())
        val nextOut = if (outputPeakLinear >= prevOut) outputPeakLinear else prevOut * 0.88f
        outputPeakBits.lazySet(nextOut.toRawBits())

        val prevComp = Float.fromBits(compGrBits.get())
        val nextComp = if (compressorGrDb >= prevComp) compressorGrDb else prevComp * 0.85f
        compGrBits.lazySet(nextComp.toRawBits())

        val prevLim = Float.fromBits(limiterGrBits.get())
        val nextLim = if (limiterGrDb >= prevLim) limiterGrDb else prevLim * 0.85f
        limiterGrBits.lazySet(nextLim.toRawBits())
    }

    fun snapshot(): AudioPerformanceSnapshot {
        val blocks = totalBlocks.get()
        val avgUs = if (blocks > 0L) (totalProcessNs.get().toFloat() / blocks.toFloat()) / 1000f else 0f
        val maxUs = maxBlockProcessNs.get().toFloat() / 1000f
        val inPeak = Float.fromBits(inputPeakBits.get()).toDouble()
        val outPeak = Float.fromBits(outputPeakBits.get()).toDouble()
        return AudioPerformanceSnapshot(
            processedFrames = processedFrames.get(),
            inputPeakDb = linearToDb(inPeak),
            outputPeakDb = linearToDb(outPeak),
            compressorGainReductionDb = Float.fromBits(compGrBits.get()).coerceAtLeast(0f),
            limiterGainReductionDb = Float.fromBits(limiterGrBits.get()).coerceAtLeast(0f),
            avgBlockProcessUs = avgUs,
            maxBlockProcessUs = maxUs,
            clippedSamplesPrevented = clippedSamplesPrevented.get(),
            parameterUpdateCount = parameterUpdates.get(),
            dspOverBudgetBlockCount = overBudgetBlocks.get(),
            lastBlockBudgetUs = lastBlockBudgetNs.get().toFloat() / 1000f
        )
    }

    fun resetMeters() {
        inputPeakBits.set(0f.toRawBits())
        outputPeakBits.set(0f.toRawBits())
        compGrBits.set(0f.toRawBits())
        limiterGrBits.set(0f.toRawBits())
        maxBlockProcessNs.set(0L)
        totalBlocks.set(0L)
        totalProcessNs.set(0L)
        overBudgetBlocks.set(0L)
        lastBlockBudgetNs.set(0L)
    }
}
