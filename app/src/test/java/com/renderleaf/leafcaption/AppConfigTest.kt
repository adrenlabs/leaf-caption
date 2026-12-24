package com.renderleaf.leafcaption

import org.junit.Assert.assertTrue
import org.junit.Test

class AppConfigTest {
    @Test
    fun versionCodeIsPositive() {
        assertTrue(BuildConfig.VERSION_CODE > 0)
    }
}
