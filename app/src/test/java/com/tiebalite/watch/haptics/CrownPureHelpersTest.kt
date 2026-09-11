package com.tiebalite.watch.haptics

import org.junit.Assert.*
import org.junit.Test

class CrownPureHelpersTest {
    @Test
    fun defaultStepPixelsIsForty() {
        assertEquals(40f, CrownScrollHelper.DEFAULT_STEP_PIXELS, 0f)
    }

    @Test
    fun vibrationThresholdPixelsIsTwentyFour() {
        assertEquals(24f, CrownScrollHelper.VIBRATION_THRESHOLD_PIXELS, 0f)
    }

    @Test
    fun scaleDeltaToPixelsUsesFallbackWhenContextNull() {
        val pixels = CrownScrollHelper.scaleDeltaToPixels(null, 2f)
        assertEquals(80f, pixels, 0.001f)
    }

    @Test
    fun scaleDeltaToPixelsHandlesZero() {
        val pixels = CrownScrollHelper.scaleDeltaToPixels(null, 0f)
        assertEquals(0f, pixels, 0f)
    }
}

