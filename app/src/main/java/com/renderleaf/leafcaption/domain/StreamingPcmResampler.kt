package com.renderleaf.leafcaption.domain

/**
 * Stateful linear resampler that maintains fractional phase and previous sample across
 * successive decoder buffers, preventing phase resets and discontinuities at buffer boundaries.
 */
class StreamingPcmResampler(
    private val sourceSampleRate: Int,
    private val targetSampleRate: Int,
) {
    private var nextSourceIndex = 0.0
    private var hasPrevSample = false
    private var prevSample = 0f

    init {
        require(sourceSampleRate > 0) { "sourceSampleRate must be positive" }
        require(targetSampleRate > 0) { "targetSampleRate must be positive" }
    }

    fun process(monoPcm: ShortArray): FloatArray {
        if (monoPcm.isEmpty()) return FloatArray(0)

        if (sourceSampleRate == targetSampleRate) {
            return FloatArray(monoPcm.size) { i -> monoPcm[i] / SHORT_SCALE }
        }

        val step = sourceSampleRate.toDouble() / targetSampleRate.toDouble()
        val lastIndex = monoPcm.lastIndex.toDouble()
        val estimatedSize = ((monoPcm.size / step) + 2).toInt().coerceAtLeast(1)
        val out = ArrayList<Float>(estimatedSize)

        var pos = nextSourceIndex
        while (pos <= lastIndex) {
            val sample = if (pos < 0.0) {
                val frac = pos + 1.0 // pos in [-1, 0) interpolates between prevSample (-1) and monoPcm[0] (0)
                val s0 = if (hasPrevSample) prevSample else monoPcm[0] / SHORT_SCALE
                val s1 = monoPcm[0] / SHORT_SCALE
                (s0 + (s1 - s0) * frac.toFloat())
            } else {
                val idx0 = pos.toInt()
                val idx1 = idx0 + 1
                if (idx1 > monoPcm.lastIndex) {
                    break
                }
                val frac = (pos - idx0).toFloat()
                val s0 = monoPcm[idx0] / SHORT_SCALE
                val s1 = monoPcm[idx1] / SHORT_SCALE
                (s0 + (s1 - s0) * frac)
            }
            out.add(sample.coerceIn(-1f, 1f))
            pos += step
        }

        // Shift phase into the coordinate frame of the next buffer.
        nextSourceIndex = pos - monoPcm.size.toDouble()
        prevSample = monoPcm[monoPcm.lastIndex] / SHORT_SCALE
        hasPrevSample = true

        val result = FloatArray(out.size)
        for (i in out.indices) {
            result[i] = out[i]
        }
        return result
    }

    fun reset() {
        nextSourceIndex = 0.0
        hasPrevSample = false
        prevSample = 0f
    }

    private companion object {
        const val SHORT_SCALE = 32768.0f
    }
}
