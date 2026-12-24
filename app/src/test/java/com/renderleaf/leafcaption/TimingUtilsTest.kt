package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.TimingUtils
import org.junit.Assert.assertEquals
import org.junit.Test

class TimingUtilsTest {

    @Test
    fun formatsTimestampsAndDurations() {
        assertEquals("00:00.0", TimingUtils.formatTimestampMs(-50L))
        assertEquals("01:05.3", TimingUtils.formatTimestampMs(65_320L))
        assertEquals("0:09", TimingUtils.formatDurationMs(9_900L))
        assertEquals("2:15", TimingUtils.formatDurationMs(135_000L))
    }

    @Test
    fun normalizesWordTimingWithMinimumDuration() {
        assertEquals(0L to 50L, TimingUtils.normalizeWordTiming(-10L, -5L))
        assertEquals(500L to 550L, TimingUtils.normalizeWordTiming(500L, 400L))
        assertEquals(500L to 900L, TimingUtils.normalizeWordTiming(500L, 900L))
    }
}
