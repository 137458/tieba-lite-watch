package com.tiebalite.watch.localserver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.tiebalite.watch.util.QrCode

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

    @Test
    fun extractBdussWithQuotesAndTrailingSemicolon() {
        val bduss = "ABCDEF1234567890abcdef1234567890ABCDEF1234567890"
        val cookie = "BDUSS=\"$bduss\"; other=123"
        assertEquals(bduss, BdussHttpServer.extractBduss(cookie))
    }

    @Test
    fun qrCodeGeneratorProducesValidMatrix() {
        val url = "http://192.168.1.100:8888"
        val qr = QrCode.encodeText(url, QrCode.Ecc.LOW)
        assertTrue(qr.size >= 21)
        // 验证左上角、右上角、左下角寻象图形核心（3x3 黑色方块）
        assertTrue(qr.getModule(3, 3))
        assertTrue(qr.getModule(qr.size - 4, 3))
        assertTrue(qr.getModule(3, qr.size - 4))
    }
}
