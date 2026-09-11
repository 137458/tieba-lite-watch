package com.tiebalite.watch.network

import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Timeout
import okio.buffer
import org.junit.Assert.*
import org.junit.Test

class AwaitBytesTest {
    private class FakeCall : Call {
        lateinit var callback: Callback
        var cancelled = false
        override fun request() = Request.Builder().url("https://example.com/").build()
        override fun enqueue(responseCallback: Callback) { callback = responseCallback }
        override fun execute(): Response = error("Must not execute synchronously")
        override fun cancel() { cancelled = true }
        override fun isExecuted() = this::callback.isInitialized
        override fun isCanceled() = cancelled
        override fun timeout() = Timeout.NONE
        override fun clone(): Call = FakeCall()
        fun respond(body: ResponseBody, code: Int = 200) {
            callback.onResponse(this, Response.Builder().request(request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("test").body(body).build())
        }
    }

    private class TrackedBody : ResponseBody() {
        var closed = false
        var read = false
        private val source = object : ForwardingSource(Buffer().writeUtf8("payload")) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                read = true
                return super.read(sink, byteCount)
            }
            override fun close() { closed = true; super.close() }
        }.buffer()
        override fun contentType(): MediaType? = null
        override fun contentLength() = 7L
        override fun source(): BufferedSource = source
    }

    @Test fun readsAndClosesSuccessfulResponse() = runBlocking {
        val call = FakeCall()
        val body = TrackedBody()
        val result = async(start = CoroutineStart.UNDISPATCHED) { call.awaitBytes() }
        call.respond(body)
        assertEquals("payload", result.await().bytes.toString(Charsets.UTF_8))
        assertTrue(body.closed)
    }

    @Test fun cancellationCancelsCallAndClosesLateBodyWithoutReading() = runBlocking {
        val call = FakeCall()
        val result = async(start = CoroutineStart.UNDISPATCHED) { call.awaitBytes() }
        result.cancel()
        assertTrue(call.cancelled)
        val body = TrackedBody()
        call.respond(body)
        result.join()
        assertTrue(result.isCancelled)
        assertTrue(body.closed)
        assertFalse(body.read)
    }

    @Test fun httpFailureClosesBody() = runBlocking {
        val call = FakeCall()
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            try { call.awaitBytes(); null } catch (error: IllegalStateException) { error }
        }
        val body = TrackedBody()
        call.respond(body, 503)
        assertTrue(result.await()!!.message!!.contains("503"))
        assertTrue(body.closed)
    }

    @Test fun lateFailureAfterCancellationDoesNotThrow() = runBlocking {
        val call = FakeCall()
        val result = async(start = CoroutineStart.UNDISPATCHED) { call.awaitBytes() }
        result.cancel()
        call.callback.onFailure(call, IOException("cancelled"))
        result.join()
        assertTrue(result.isCancelled)
    }
}
