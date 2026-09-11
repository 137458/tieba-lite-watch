package com.tiebalite.watch.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SignUtilsTest {
    @Test fun `sign sorts every key and keeps empty values`() {
        val params = linkedMapOf<String, Any?>("z" to 3, "empty" to "", "a" to "中文")
        assertEquals(SignUtils.md5("a=中文empty=z=3tiebaclient!!!"), SignUtils.sign(params))
    }

    @Test fun `value changes signature`() {
        assertNotEquals(SignUtils.sign(mapOf("a" to 1)), SignUtils.sign(mapOf("a" to 2)))
    }

    @Test fun `cuid has official galaxy format`() {
        val cuid = CuidGenerator.generate("0123456789abcdef0123456789abcdef")
        assertEquals(42, cuid.length)
        assertEquals("|V", cuid.substring(32, 34))
    }
}
