package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.transcription.ProcessMemoryReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProcessMemoryReaderTest {

    @Test
    fun prefersVmHwmOverVmRss() {
        val sample = """
            Name:   leafcaption
            VmHWM:    353680 kB
            VmRSS:    298000 kB
        """.trimIndent()
        assertEquals(345L, ProcessMemoryReader.parsePeakRssMb(sample))
    }

    @Test
    fun fallsBackToVmRssWhenVmHwmMissing() {
        val sample = """
            Name:   leafcaption
            VmRSS:    204800 kB
        """.trimIndent()
        assertEquals(200L, ProcessMemoryReader.parsePeakRssMb(sample))
    }

    @Test
    fun returnsNullWhenMetricsMissing() {
        assertNull(ProcessMemoryReader.parsePeakRssMb("Name: leafcaption"))
    }
}
