package com.tiebalite.watch

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class RouteLoadsTest {
    private fun checkLoads(test: suspend (RouteLoads<String, String>) -> Unit) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try { test(RouteLoads(scope, 2)) } finally { scope.cancel() }
    }

    @Test fun differentRoutesFinishOutOfOrderWithoutCrossTalk() = checkLoads { loads ->
        val a = loads.state("a")
        val b = loads.state("b")
        val result = CompletableDeferred<String>()
        val first = loads.load("a") { result.await() }
        loads.load("b") { "B" }.join()
        assertEquals(LoadState.Loading, a.value)
        assertEquals(LoadState.Ready("B"), b.value)
        result.complete("A")
        first.join()
        assertEquals(LoadState.Ready("A"), a.value)
        assertEquals(LoadState.Ready("B"), b.value)
    }

    @Test fun deduplicatesAndCachesUntilExplicitRefresh() = checkLoads { loads ->
        var calls = 0
        val result = CompletableDeferred<String>()
        val first = loads.load("a") { calls++; result.await() }
        assertSame(first, loads.load("a") { error("duplicate") })
        assertSame(first, loads.load("a", refresh = true) { error("duplicate refresh") })
        result.complete("A")
        first.join()
        loads.load("a") { error("cached") }.join()
        val refreshed = CompletableDeferred<String>()
        val job = loads.load("a", refresh = true) { calls++; refreshed.await() }
        assertEquals(LoadState.Ready("A", refreshing = true), loads.state("a").value)
        refreshed.complete("new A")
        job.join()
        assertEquals(LoadState.Ready("new A"), loads.state("a").value)
        assertEquals(2, calls)
    }

    @Test fun failureRetriesAndRefreshFailureKeepsReady() = checkLoads { loads ->
        loads.load("a") { error("offline") }.join()
        assertEquals(LoadState.Failed("offline"), loads.state("a").value)
        loads.load("a") { "A" }.join()
        loads.load("a", refresh = true) { error("offline") }.join()
        assertEquals(LoadState.Ready("A", refreshError = "offline"), loads.state("a").value)
    }

    @Test fun evictionIsBoundedAndExistingHandleCanReload() = checkLoads { loads ->
        val a = loads.state("a")
        loads.load("a") { "A" }.join()
        loads.load("b") { "B" }.join()
        loads.load("c") { "C" }.join()
        assertEquals(LoadState.Loading, a.value)
        loads.load("a") { "new A" }.join()
        assertEquals(LoadState.Ready("new A"), a.value)
    }

    @Test fun evictionCancelsInFlightWorkAndRejectsLatePayload() = checkLoads { loads ->
        val state = loads.state("a")
        val result = CompletableDeferred<String>()
        val first = loads.load("a") { withContext(NonCancellable) { result.await() } }
        loads.load("b") { "B" }.join()
        loads.load("c") { "C" }.join()
        result.complete("evicted")
        first.join()
        assertTrue(first.isCancelled)
        assertEquals(LoadState.Loading, state.value)
        loads.load("a") { "reloaded" }.join()
        assertEquals(LoadState.Ready("reloaded"), state.value)
    }

    @Test fun invalidationRejectsLateNonCooperativeResponse() = checkLoads { loads ->
        val state = loads.state("a")
        val result = CompletableDeferred<String>()
        val old = loads.load("a") { withContext(NonCancellable) { result.await() } }
        loads.invalidate()
        assertEquals(LoadState.Loading, state.value)
        loads.load("a") { "new account" }.join()
        result.complete("old account")
        old.join()
        assertTrue(old.isCancelled)
        assertEquals(LoadState.Ready("new account"), state.value)
    }

    @Test fun cancellationPropagatesAndAllowsRetry() = checkLoads { loads ->
        val first = loads.load("a") { CompletableDeferred<String>().await() }
        first.cancel()
        first.join()
        assertTrue(first.isCancelled)
        assertEquals(LoadState.Loading, loads.state("a").value)
        loads.load("a") { "retry" }.join()
        val refresh = loads.load("a", refresh = true) { CompletableDeferred<String>().await() }
        refresh.cancel()
        refresh.join()
        assertEquals(LoadState.Ready("retry"), loads.state("a").value)
    }

    @Test fun loadAppendMergesExistingAndNewData() = checkLoads { loads ->
        loads.load("list") { "Page1" }.join()
        assertEquals(LoadState.Ready("Page1"), loads.state("list").value)
        loads.loadAppend("list", merge = { old, new -> "$old, $new" }) { "Page2" }.join()
        assertEquals(LoadState.Ready("Page1, Page2"), loads.state("list").value)
    }

    @Test fun appendIsSingleFlightAndRefreshFailureKeepsReadyValue() = checkLoads { loads ->
        loads.load("list") { "Page1" }.join()
        val result = CompletableDeferred<String>()
        var calls = 0
        val merge: (String, String) -> String = { old, new -> "$old, $new" }
        val first = loads.loadAppend("list", merge) { current ->
            calls++
            assertEquals("Page1", current)
            result.await()
        }

        assertSame(first, loads.loadAppend("list", merge) { error("duplicate append") })
        assertEquals(LoadState.Ready("Page1", refreshing = true), loads.state("list").value)
        result.complete("Page2")
        first.join()
        assertEquals(1, calls)
        assertEquals(LoadState.Ready("Page1, Page2"), loads.state("list").value)

        loads.loadAppend("list", merge) { error("offline") }.join()
        assertEquals(LoadState.Ready("Page1, Page2", refreshError = "offline"), loads.state("list").value)
    }

    @Test fun cancelledLoadCannotPublishLateSuccessForSameEntry() = checkLoads { loads ->
        val state = loads.state("a")
        loads.load("a") { "old" }.join()

        val job = loads.load("a", refresh = true) {
            currentCoroutineContext()[Job]!!.cancel()
            "late success"
        }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(LoadState.Ready("old"), state.value)
    }

    @Test fun cancelledLoadCannotPublishLateFailureForSameEntry() = checkLoads { loads ->
        val state = loads.state("a")
        val job = loads.load("a") {
            currentCoroutineContext()[Job]!!.cancel()
            error("late failure")
        }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(LoadState.Loading, state.value)
    }

    @Test fun cancelledAppendCannotMergeLateSuccessForSameEntry() = checkLoads { loads ->
        val state = loads.state("list")
        loads.load("list") { "Page1" }.join()
        var mergeCalls = 0
        val job = loads.loadAppend("list", merge = { old, new ->
            mergeCalls++
            "$old, $new"
        }) {
            currentCoroutineContext()[Job]!!.cancel()
            "late page"
        }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(0, mergeCalls)
        assertEquals(LoadState.Ready("Page1"), state.value)
    }

    @Test fun cancelledAppendCannotPublishLateFailureForSameEntry() = checkLoads { loads ->
        val state = loads.state("list")
        loads.load("list") { "Page1" }.join()
        val job = loads.loadAppend("list", merge = { old, new -> "$old, $new" }) {
            currentCoroutineContext()[Job]!!.cancel()
            error("late append failure")
        }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(LoadState.Ready("Page1"), state.value)
    }

    @Test fun readingExistingRouteRefreshesItsLruPosition() = checkLoads { loads ->
        val a = loads.state("a")
        val b = loads.state("b")
        loads.load("a") { "A" }.join()
        loads.load("b") { "B" }.join()

        assertEquals(LoadState.Ready("A"), loads.state("a").value)
        loads.load("c") { "C" }.join()

        assertEquals(LoadState.Ready("A"), a.value)
        assertEquals(LoadState.Loading, b.value)
        assertEquals(LoadState.Ready("C"), loads.state("c").value)
    }
}
