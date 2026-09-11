package com.tiebalite.watch.haptics

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/** Input units are selected by the caller, never inferred from the magnitude or device name. */
internal object CrownInputUnits {
    const val FALLBACK_SCROLL_FACTOR = 40f

    fun rawToPixels(rawDetents: Float, platformFactor: Float): Float {
        if (!rawDetents.isFinite()) return 0f
        val factor = platformFactor.takeIf { it.isFinite() && it > 1f } ?: FALLBACK_SCROLL_FACTOR
        return (rawDetents.toDouble() * factor).coerceIn(-Float.MAX_VALUE.toDouble(), Float.MAX_VALUE.toDouble()).toFloat()
    }
}

/** Main-thread queue. One bounded scalar rather than a coroutine/animation per input event. */
internal class CrownInputAccumulator(private val maxBacklog: Float = 320f) {
    init { require(maxBacklog.isFinite() && maxBacklog > 0f) }

    private var backlog = 0f
    private var lastFrameNanos: Long? = null
    private var tickPending = false

    fun add(pixels: Float): Boolean {
        if (!pixels.isFinite() || pixels == 0f) return false
        // Reverse immediately; the old direction must never delay new input.
        if (backlog != 0f && sign(backlog) != sign(pixels)) clear()
        backlog = (backlog.toDouble() + pixels).coerceIn(-maxBacklog.toDouble(), maxBacklog.toDouble()).toFloat()
        tickPending = true
        return true
    }

    fun pending(): Float = backlog

    /** Exponential approach with a finite tail; elapsed display time, not input event frequency. */
    fun takeFrame(frameNanos: Long): Float {
        if (backlog == 0f) return 0f
        val elapsed = lastFrameNanos?.let { (frameNanos - it).coerceIn(0L, 50_000_000L) }
            ?: 16_666_667L
        lastFrameNanos = frameNanos
        if (elapsed == 0L) return 0f
        val amount = if (abs(backlog) <= 0.1f) backlog else {
            backlog * (1.0 - exp(-elapsed / 32_000_000.0)).toFloat()
        }
        backlog -= amount
        if (backlog == 0f) lastFrameNanos = null
        return amount
    }

    /** Coalesced input gets one tick on consumption, not one tick on every smoothing-tail frame. */
    fun consumeTick(consumed: Float): Boolean {
        if (!consumed.isFinite() || consumed == 0f || !tickPending) return false
        tickPending = false
        return true
    }

    fun clear() {
        backlog = 0f
        lastFrameNanos = null
        tickPending = false
    }
}

/** Main-thread single slot. Replaced/unregistered routes are cleared and never kept on a stack. */
internal class CrownRouteOwner {
    private var token: Any? = null
    private var handler: ((Float) -> Boolean)? = null
    private var clearHandler: (() -> Unit)? = null
    private var touching = false

    fun register(newToken: Any, newHandler: (Float) -> Boolean, newClearHandler: () -> Unit) {
        if (token !== newToken) clearHandler?.invoke()
        token = newToken
        handler = newHandler
        clearHandler = newClearHandler
    }

    fun unregister(ownerToken: Any) {
        if (token !== ownerToken) return
        val clear = clearHandler
        token = null
        handler = null
        clearHandler = null
        clear?.invoke()
    }

    fun dispatch(pixels: Float): Boolean {
        if (!pixels.isFinite() || pixels == 0f || handler == null) return false
        // Swallow crown input during touch so it cannot escape to Compose's default handler.
        if (touching) return true
        return handler?.invoke(pixels) == true
    }

    fun dispatchTo(ownerToken: Any, pixels: Float): Boolean =
        isOwner(ownerToken) && dispatch(pixels)

    fun setTouching(value: Boolean) {
        touching = value
        if (value) clear()
    }

    fun clear() { clearHandler?.invoke() }
    fun isOwner(ownerToken: Any): Boolean = token === ownerToken
}

internal class HapticThrottle(private val intervalMillis: Long) {
    private var lastAcquiredAt: Long? = null

    @Synchronized
    fun tryAcquire(nowMillis: Long): Boolean {
        val previous = lastAcquiredAt
        if (previous != null && nowMillis >= previous && nowMillis - previous < intervalMillis) return false
        lastAcquiredAt = nowMillis
        return true
    }
}

/** Only actual travel away from an edge rearms it; idle time and failed attempts do not. */
internal class CrownBoundaryTracker {
    private var blockedDirection = 0f

    fun record(requested: Float, consumed: Float): Boolean {
        if (!requested.isFinite() || !consumed.isFinite() || requested == 0f) return false
        if (consumed != 0f) {
            blockedDirection = 0f
            return false
        }
        val direction = sign(requested)
        if (blockedDirection == direction) return false
        blockedDirection = direction
        return true
    }

    fun clear() { blockedDirection = 0f }
}
