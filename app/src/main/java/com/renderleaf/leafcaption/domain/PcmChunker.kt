package com.renderleaf.leafcaption.domain

import kotlin.math.sqrt

data class AudioChunk(
    val samples: FloatArray,
    val offsetMs: Long,
    val sampleRateHz: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioChunk) return false
        return offsetMs == other.offsetMs &&
            sampleRateHz == other.sampleRateHz &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = samples.contentHashCode()
        result = 31 * result + offsetMs.hashCode()
        result = 31 * result + sampleRateHz
        return result
    }
}

/**
 * Bounded-memory PCM chunker that emits windows of at most [maxChunkSamples] floats.
 * Once [softSplitSamples] are buffered, it looks for a short low-energy pause so speech
 * words are not cut in half across transcription chunks.
 */
class PcmChunker(
    val sampleRateHz: Int = 16_000,
    val softChunkSec: Int = 15,
    val maxChunkSec: Int = 25,
    val silenceRmsThreshold: Float = 0.01f,
    val minSilenceMs: Int = 200,
) {
    private val softSplitSamples = sampleRateHz * softChunkSec
    private val maxChunkSamples = sampleRateHz * maxChunkSec
    private val minSilenceSamples = (sampleRateHz * minSilenceMs) / 1000
    private val windowSize = (sampleRateHz * 50) / 1000 // 50ms RMS probe

    private var buffer = FloatArray(minOf(maxChunkSamples, sampleRateHz * 4))
    private var bufferedCount = 0
    private var emittedSamplesTotal = 0L

    suspend fun append(samples: FloatArray, onChunk: suspend (AudioChunk) -> Unit) {
        var inputOffset = 0
        while (inputOffset < samples.size) {
            val spaceLeft = maxChunkSamples - bufferedCount
            val toCopy = minOf(spaceLeft, samples.size - inputOffset)
            ensureCapacity(bufferedCount + toCopy)
            System.arraycopy(samples, inputOffset, buffer, bufferedCount, toCopy)
            bufferedCount += toCopy
            inputOffset += toCopy

            if (bufferedCount >= softSplitSamples) {
                val silenceSplit = findTrailingSilenceSplit()
                if (silenceSplit != null) {
                    emitPrefix(silenceSplit, onChunk)
                } else if (bufferedCount >= maxChunkSamples) {
                    val fallbackSplit = findLowestEnergySplit()
                    emitPrefix(fallbackSplit, onChunk)
                }
            }
        }
    }

    suspend fun flush(onChunk: suspend (AudioChunk) -> Unit) {
        if (bufferedCount > 0) {
            emitPrefix(bufferedCount, onChunk)
        }
    }

    fun bufferedSampleCount(): Int = bufferedCount

    private suspend fun emitPrefix(count: Int, onChunk: suspend (AudioChunk) -> Unit) {
        if (count <= 0) return
        val chunkSamples = buffer.copyOfRange(0, count)
        val offsetMs = (emittedSamplesTotal * 1000L) / sampleRateHz
        emittedSamplesTotal += count

        val remaining = bufferedCount - count
        if (remaining > 0) {
            System.arraycopy(buffer, count, buffer, 0, remaining)
        }
        bufferedCount = remaining

        onChunk(
            AudioChunk(
                samples = chunkSamples,
                offsetMs = offsetMs,
                sampleRateHz = sampleRateHz,
            ),
        )
    }

    private fun findTrailingSilenceSplit(): Int? {
        var silentSamples = 0
        var end = bufferedCount
        while (end - windowSize >= softSplitSamples / 2) {
            val start = end - windowSize
            val rms = computeRms(start, end)
            if (rms <= silenceRmsThreshold) {
                silentSamples += windowSize
                if (silentSamples >= minSilenceSamples) {
                    // Split in the middle of the detected silence region.
                    return end - (silentSamples / 2)
                }
            } else {
                silentSamples = 0
            }
            end = start
        }
        return null
    }

    private fun findLowestEnergySplit(): Int {
        var bestPos = bufferedCount
        var bestRms = Float.MAX_VALUE
        var start = softSplitSamples
        while (start + windowSize <= bufferedCount) {
            val rms = computeRms(start, start + windowSize)
            if (rms < bestRms) {
                bestRms = rms
                bestPos = start + (windowSize / 2)
            }
            start += windowSize
        }
        return bestPos.coerceIn(1, bufferedCount)
    }

    private fun computeRms(start: Int, end: Int): Float {
        var sumSq = 0.0
        val count = end - start
        if (count <= 0) return 0f
        for (i in start until end) {
            val s = buffer[i].toDouble()
            sumSq += s * s
        }
        return sqrt(sumSq / count).toFloat()
    }

    private fun ensureCapacity(required: Int) {
        if (required <= buffer.size) return
        val newSize = minOf(maxChunkSamples, maxOf(required, buffer.size * 2))
        buffer = buffer.copyOf(newSize)
    }
}
