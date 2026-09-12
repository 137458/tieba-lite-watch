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

    @Test
    fun rotaryAccumulatorDefaultThresholdIsFourteen() {
        assertEquals(14f, RotaryAccumulator.DEFAULT_THRESHOLD, 0f)
        var tickCount = 0
        val accumulator = RotaryAccumulator { tickCount++ }
        assertEquals(14f, accumulator.threshold, 0f)
        assertFalse(accumulator.onDelta(10f))
        assertTrue(accumulator.onDelta(5f))
        assertEquals(1, tickCount)
    }

    @Test
    fun rotaryAccumulatorTriggersOnceAndClearsAtThreshold() {
        var tickCount = 0
        val accumulator = RotaryAccumulator(threshold = 28f) {
            tickCount++
        }

        // 累计位移未达 28f 阈值
        assertFalse(accumulator.onDelta(10f))
        assertFalse(accumulator.onDelta(10f))
        assertEquals(0, tickCount)
        assertEquals(20f, accumulator.currentAccumulated, 0.001f)

        // 累计达到 30f >= 28f：触发一次微振并清零计数器
        assertTrue(accumulator.onDelta(10f))
        assertEquals(1, tickCount)
        assertEquals(0f, accumulator.currentAccumulated, 0.001f)

        // 再次累加
        assertFalse(accumulator.onDelta(15f))
        assertEquals(1, tickCount)
        assertEquals(15f, accumulator.currentAccumulated, 0.001f)

        // 重置清零
        accumulator.reset()
        assertEquals(0f, accumulator.currentAccumulated, 0.001f)
    }

    @Test
    fun rotaryAccumulatorHandlesOppositeDirections() {
        var tickCount = 0
        val accumulator = RotaryAccumulator(threshold = 24f) {
            tickCount++
        }

        // 绝对值累加位移
        accumulator.onDelta(-12f)
        accumulator.onDelta(12f)
        assertEquals(1, tickCount)
        assertEquals(0f, accumulator.currentAccumulated, 0.001f)
    }

    @Test
    fun dispatchScrollDispatchesPositiveDeltaToScrollableState() {
        var receivedDelta = 0f
        val mockState = object : androidx.compose.foundation.gestures.ScrollableState {
            override val isScrollInProgress: Boolean = false
            override fun dispatchRawDelta(delta: Float): Float {
                receivedDelta = delta
                return delta
            }
            override suspend fun scroll(
                scrollPriority: androidx.compose.foundation.MutatePriority,
                block: suspend androidx.compose.foundation.gestures.ScrollScope.() -> Unit
            ) {}
        }
        // 顺时针旋转一格（rawOrPixelDelta = 1.0f），折算为 40px 正向滚动
        CrownScrollHelper.dispatchScroll(1.0f, mockState, null, null)
        assertEquals(40f, receivedDelta, 0.001f)

        // 逆时针旋转一格（rawOrPixelDelta = -1.0f），折算为 -40px 负向滚动
        CrownScrollHelper.dispatchScroll(-1.0f, mockState, null, null)
        assertEquals(-40f, receivedDelta, 0.001f)
    }
}

