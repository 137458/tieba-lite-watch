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

    @Test
    fun scaleDeltaToPixelsPassesThroughLargePixelDelta() {
        val pixels = CrownScrollHelper.scaleDeltaToPixels(null, 32f)
        assertEquals(32f, pixels, 0.001f)
    }

    @Test
    fun calculateRotaryZoomIncreasesScaleOnPositiveDelta() {
        val initial = 1.0f
        val zoomed = CrownScrollHelper.calculateRotaryZoom(initial, 36f)
        assertTrue(zoomed > 1.25f && zoomed <= 1.30f)
    }

    @Test
    fun calculateRotaryZoomDecreasesScaleOnNegativeDelta() {
        val initial = 2.0f
        val zoomed = CrownScrollHelper.calculateRotaryZoom(initial, -36f)
        assertTrue(zoomed < 1.65f && zoomed >= 1.50f)
    }

    @Test
    fun calculateRotaryZoomClampsToMinAndMax() {
        var scale = 1.0f
        repeat(15) {
            scale = CrownScrollHelper.calculateRotaryZoom(scale, 50f)
        }
        assertEquals(4.0f, scale, 0.001f)

        repeat(15) {
            scale = CrownScrollHelper.calculateRotaryZoom(scale, -50f)
        }
        assertEquals(1.0f, scale, 0.001f)
    }

    @Test
    fun rotaryBusRegistersAndDispatches() {
        var received = 0f
        val unregister = RotaryBus.register { delta ->
            received = delta
            true
        }
        val consumed = RotaryBus.dispatch(1.5f)
        assertTrue(consumed)
        assertEquals(1.5f, received, 0.001f)
        unregister()
        val consumedAfterUnregister = RotaryBus.dispatch(2.0f)
        assertFalse(consumedAfterUnregister)
    }
}

