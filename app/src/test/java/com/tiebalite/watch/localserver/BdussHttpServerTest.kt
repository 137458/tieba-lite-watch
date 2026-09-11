package com.tiebalite.watch.localserver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BdussHttpServerTest {
    @Test
    fun extractBdussFromPureToken() {
        val token = "ABCDEF1234567890abcdef1234567890ABCDEF1234567890"
        assertEquals(token, BdussHttpServer.extractBduss(token))
    }

    @Test
    fun extractBdussFromPrefixedToken() {
        val token = "ABCDEF1234567890abcdef1234567890ABCDEF1234567890"
        assertEquals(token, BdussHttpServer.extractBduss("BDUSS=$token"))
    }

    @Test
    fun extractBdussAndStokenFromFullCookieString() {
        val bduss = "ABCDEF1234567890abcdef1234567890ABCDEF1234567890"
        val stoken = "stoken_sample_token_123456"
        val fullCookie = "BAIDUID=9999999999:FG=1; BDUSS=$bduss; STOKEN=$stoken; BIDUPSID=123456"

        assertEquals(bduss, BdussHttpServer.extractBduss(fullCookie))
        assertEquals(stoken, BdussHttpServer.extractStoken(fullCookie))
    }

    @Test
    fun extractInvalidBdussReturnsNull() {
        assertNull(BdussHttpServer.extractBduss(""))
        assertNull(BdussHttpServer.extractBduss("short"))
        assertNull(BdussHttpServer.extractBduss("has spaces in token string"))
    }
}
