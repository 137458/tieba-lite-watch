package com.tiebalite.watch.haptics

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Activity and Compose input callbacks, registration and cleanup all run on the main thread. */
object CrownEventRouter {
    private val routeOwner = CrownRouteOwner()

    fun register(ownerToken: Any, handler: (Float) -> Boolean, clearHandler: () -> Unit) =
        routeOwner.register(ownerToken, handler, clearHandler)

    fun unregister(ownerToken: Any) = routeOwner.unregister(ownerToken)
    fun dispatch(pixelDelta: Float): Boolean = routeOwner.dispatch(pixelDelta)
    fun dispatchTo(ownerToken: Any, pixelDelta: Float): Boolean = routeOwner.dispatchTo(ownerToken, pixelDelta)
    fun setTouching(touching: Boolean) = routeOwner.setTouching(touching)
    fun isOwner(ownerToken: Any): Boolean = routeOwner.isOwner(ownerToken)

    fun isCrown(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_SCROLL) return false
        // Match the reference: OPPO can report crown events as pointer-class scrolls.
        // This deliberately also accepts mouse wheels; no device-name or magnitude guesses.
        return (event.source and InputDevice.SOURCE_ROTARY_ENCODER) == InputDevice.SOURCE_ROTARY_ENCODER ||
            (event.source and InputDevice.SOURCE_CLASS_POINTER) != 0
    }

    /** Hardware axis units, normalized to positive forward scrolling (not Compose pixels). */
    fun rawDelta(event: MotionEvent): Float {
        val vertical = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val raw = if (vertical.isFinite() && vertical != 0f) vertical else event.getAxisValue(MotionEvent.AXIS_SCROLL)
        return if (raw.isFinite()) -raw else 0f
    }
}

object CrownScrollHelper {
    /** Only the raw MotionEvent path applies the platform scroll factor, with a 40px fallback. */
    fun rawDetentsToPixels(context: Context?, rawDetents: Float): Float {
        val factor = runCatching {
            context?.let { ViewConfiguration.get(it).scaledVerticalScrollFactor } ?: 0f
        }.getOrDefault(0f)
        return CrownInputUnits.rawToPixels(rawDetents, factor)
    }
}

private class CrownScrollSession {
    val input = CrownInputAccumulator()
    val boundary = CrownBoundaryTracker()
    val wake = Channel<Unit>(Channel.CONFLATED)
    var scrolling: Job? = null

    fun clear() {
        input.clear()
        boundary.clear()
        scrolling?.cancel()
        while (wake.tryReceive().isSuccess) { /* Drop stale wakeups as well as pixels. */ }
    }
}

fun Modifier.rotaryWithCustomHaptics(
    scrollState: ScrollableState,
    focusRequester: FocusRequester,
): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val ownerToken = remember { Any() }
    val session = remember(scrollState, lifecycle, view) { CrownScrollSession() }
    val scope = rememberCoroutineScope()
    val latestContext by rememberUpdatedState(context)
    val latestView by rememberUpdatedState(view)

    // Sleep when idle or paused. One scroll mutation drains coalesced input across display frames.
    LaunchedEffect(session, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                for (signal in session.wake) {
                    if (!CrownEventRouter.isOwner(ownerToken) || session.input.pending() == 0f) continue
                    // Touch can cancel the mutation without killing the worker for future crown input.
                    val job = launch {
                        try {
                            scrollState.scroll(MutatePriority.Default) {
                                while (session.input.pending() != 0f && CrownEventRouter.isOwner(ownerToken)) {
                                    val frame = withFrameNanos { it }
                                    if (!CrownEventRouter.isOwner(ownerToken)) break
                                    val requested = session.input.takeFrame(frame)
                                    if (requested == 0f) continue
                                    val consumed = scrollBy(requested)
                                    val atNewEdge = session.boundary.record(requested, consumed)
                                    if (session.input.consumeTick(consumed)) {
                                        RotaryHapticManager.tick(latestContext, latestView)
                                    }
                                    if (consumed == 0f) {
                                        session.input.clear()
                                        if (atNewEdge) RotaryHapticManager.boundary(latestContext, latestView)
                                    }
                                }
                            }
                        } finally {
                            session.input.clear()
                        }
                    }
                    session.scrolling = job
                    job.join()
                    session.scrolling = null
                }
            } finally {
                session.clear()
            }
        }
    }

    DisposableEffect(lifecycle, ownerToken, session, view, focusRequester) {
        var focusJob: Job? = null
        var disposed = false

        fun clearRoute() {
            focusJob?.cancel()
            CrownEventRouter.unregister(ownerToken)
            session.clear()
        }

        fun resumeRoute() {
            if (disposed || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !view.hasWindowFocus()) return
            CrownEventRouter.register(ownerToken, { pixels ->
                if (session.input.add(pixels)) {
                    session.wake.trySend(Unit)
                    true
                } else false
            }, session::clear)
            focusJob?.cancel()
            focusJob = scope.launch {
                // Compose's focus node must have been attached/layout before requesting focus.
                withFrameNanos { }
                if (!disposed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    view.hasWindowFocus() && CrownEventRouter.isOwner(ownerToken)) {
                    runCatching { focusRequester.requestFocus() }
                }
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumeRoute()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> clearRoute()
                else -> Unit
            }
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) resumeRoute() else clearRoute()
        }
        val treeObserver = view.viewTreeObserver
        treeObserver.addOnWindowFocusChangeListener(focusListener)
        lifecycle.addObserver(observer)
        resumeRoute()
        onDispose {
            disposed = true
            if (treeObserver.isAlive) treeObserver.removeOnWindowFocusChangeListener(focusListener)
            else view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            lifecycle.removeObserver(observer)
            clearRoute()
        }
    }

    // Compose has already scaled and signed these pixels. Never apply the raw conversion again.
    onRotaryScrollEvent { CrownEventRouter.dispatchTo(ownerToken, it.verticalScrollPixels) }
        .focusRequester(focusRequester)
        .focusable()
}
