package com.tiebalite.watch.haptics

import org.junit.Assert.*
import org.junit.Test

class CrownPureHelpersTest {
    @Test fun rawInputUsesFactorRegardlessOfMagnitude() {
        assertEquals(96f, CrownInputUnits.rawToPixels(3f, 32f), 0f)
        assertEquals(-8f, CrownInputUnits.rawToPixels(-0.25f, 32f), 0f)
        for (factor in listOf(0f, 1f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(40f, CrownInputUnits.rawToPixels(1f, factor), 0f)
        }
        assertEquals(0f, CrownInputUnits.rawToPixels(Float.NaN, 40f), 0f)
    }

    @Test fun pixelInputIsNotRescaledAndFractionsArePreserved() {
        val input = CrownInputAccumulator()
        repeat(4) { input.add(0.025f) }
        assertEquals(0.1f, input.pending(), 0.00001f)
        assertEquals(0.1f, input.takeFrame(1L), 0.00001f)
    }

    @Test fun backlogIsBoundedEvenForHugeBursts() {
        val input = CrownInputAccumulator(100f)
        repeat(10) { input.add(Float.MAX_VALUE) }
        assertEquals(100f, input.pending(), 0f)
        assertFalse(input.add(Float.NaN))
        assertFalse(input.add(Float.POSITIVE_INFINITY))
        assertFalse(input.add(0f))
        assertEquals(100f, input.pending(), 0f)
    }

    @Test fun reversalDropsOldDirectionOnNextFrame() {
        val input = CrownInputAccumulator()
        input.add(200f)
        assertTrue(input.takeFrame(1L) > 0f)
        input.add(-12f)
        assertEquals(-12f, input.pending(), 0f)
        assertTrue(input.takeFrame(16_666_668L) < 0f)
    }

    @Test fun smoothingConservesDistanceAndEndsInFiniteFrames() {
        val input = CrownInputAccumulator()
        input.add(40f)
        input.add(20f)
        var total = 0f
        var frames = 0
        while (input.pending() != 0f && frames < 100) {
            total += input.takeFrame(1L + frames++ * 16_666_667L)
        }
        assertEquals(60f, total, 0.0001f)
        assertTrue(frames in 2..30)
    }

    @Test fun elapsedTimeControlsSmoothingAndStallsAreBounded() {
        fun remaining(secondFrame: Long): Float {
            val input = CrownInputAccumulator()
            input.add(100f)
            input.takeFrame(1L)
            input.takeFrame(secondFrame)
            return input.pending()
        }
        assertTrue(remaining(33_333_335L) < remaining(16_666_668L))
        assertEquals(remaining(50_000_001L), remaining(10_000_000_001L), 0f)
        assertEquals(remaining(1L), remaining(0L), 0f)
    }

    @Test fun ticksRequireNewInputAndActualConsumptionNotTailFrames() {
        val input = CrownInputAccumulator()
        input.add(40f)
        assertFalse(input.consumeTick(0f))
        assertTrue(input.consumeTick(2f))
        assertFalse(input.consumeTick(2f))
        input.add(10f)
        assertTrue(input.consumeTick(1f))
        input.clear()
        assertEquals(0f, input.pending(), 0f)
        assertFalse(input.consumeTick(1f))
    }

    @Test fun replacementClearsOldOwnerAndNeverRestoresIt() {
        val owner = CrownRouteOwner()
        val first = Any()
        val second = Any()
        var oldCalls = 0
        var oldClears = 0
        var newCalls = 0
        owner.register(first, { oldCalls++; true }, { oldClears++ })
        assertTrue(owner.dispatch(1f))
        owner.register(second, { newCalls++; true }, {})
        assertEquals(1, oldClears)
        assertFalse(owner.dispatchTo(first, 1f))
        owner.unregister(first)
        assertTrue(owner.dispatchTo(second, 1f))
        owner.unregister(second)
        assertFalse(owner.dispatch(1f))
        assertFalse(owner.isOwner(first))
        assertEquals(1, oldCalls)
        assertEquals(1, newCalls)
    }

    @Test fun sameTokenReregistrationDoesNotClearAndUnregisterReleasesCallbacks() {
        val owner = CrownRouteOwner()
        val token = Any()
        var clears = 0
        owner.register(token, { true }, { clears++ })
        owner.register(token, { true }, { clears++ })
        assertEquals(0, clears)
        owner.unregister(token)
        owner.clear()
        assertEquals(1, clears)
        assertFalse(owner.dispatch(1f))
    }

    @Test fun touchClearsQueueAndSwallowsInputUntilRelease() {
        val owner = CrownRouteOwner()
        val input = CrownInputAccumulator()
        owner.register(Any(), input::add, input::clear)
        owner.dispatch(40f)
        owner.setTouching(true)
        assertEquals(0f, input.pending(), 0f)
        assertTrue(owner.dispatch(40f))
        assertEquals(0f, input.pending(), 0f)
        owner.setTouching(false)
        assertTrue(owner.dispatch(40f))
        assertEquals(40f, input.pending(), 0f)
    }

    @Test fun throttleAllowsFirstTickAndExactTwentyMillisecondBoundary() {
        val throttle = HapticThrottle(20L)
        assertTrue(throttle.tryAcquire(0L))
        assertFalse(throttle.tryAcquire(0L))
        assertFalse(throttle.tryAcquire(19L))
        assertTrue(throttle.tryAcquire(20L))
        assertFalse(throttle.tryAcquire(21L))
        assertTrue(throttle.tryAcquire(40L))
    }

    @Test fun edgeIsLatchedUntilActualMotionOrAnotherEdge() {
        val tracker = CrownBoundaryTracker()
        assertTrue(tracker.record(40f, 0f))
        repeat(100) { assertFalse(tracker.record(40f, 0f)) }
        assertFalse(tracker.record(-4f, -4f))
        assertTrue(tracker.record(40f, 0f))
        assertTrue(tracker.record(-40f, 0f))
        tracker.clear()
        assertTrue(tracker.record(-40f, 0f))
    }
}
