package com.tiebalite.watch.proto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * decode 边界行为固化（清单见 ENGINEERING.md「测试」节）：
 * 错误响应、截断输入、未知字段、hasMore 回退、广告过滤。
 */
class TiebaProtoBoundaryTest {
    private fun forumPage(data: ByteArray): ByteArray =
        ProtoWriter().apply { message(2, data) }.bytes()

    private fun hasMorePage(fields: ByteArray): ByteArray =
        forumPage(ProtoWriter().apply { message(4, fields) }.bytes())

    @Test fun `decode throws with code and message when errorno is not zero`() {
        val error = ProtoWriter().apply { int(1, 5L); string(2, "服务内部错误") }.bytes()
        val bytes = ProtoWriter().apply { message(1, error) }.bytes()
        try {
            TiebaProto.decodeForumPage(bytes)
            fail("errorno != 0 必须抛出")
        } catch (expected: IllegalStateException) {
            assertEquals("贴吧接口错误 [5]: 服务内部错误", expected.message)
        }
    }

    @Test fun `error field with zero code decodes as success`() {
        val error = ProtoWriter().apply { int(1, 0L) }.bytes()
        val data = ProtoWriter().apply { int(98, 123456L) }.bytes()
        val bytes = ProtoWriter().apply { message(1, error); message(2, data) }.bytes()

        val page = TiebaProto.decodeForumPage(bytes)

        assertEquals(0, page.threads.size)
        assertFalse(page.hasMore)
    }

    @Test fun `truncated varint fails with explicit message`() {
        val reader = ProtoReader(byteArrayOf(0x80.toByte()))
        try {
            reader.varint()
            fail("截断 varint 必须抛出")
        } catch (expected: IllegalStateException) {
            assertEquals("Truncated protobuf varint", expected.message)
        }
    }

    @Test fun `truncated message length fails with explicit message and propagates through decode`() {
        // field 2（length-delimited）声明 10 字节，实际只剩 3 字节
        val bytes = byteArrayOf(0x12, 0x0A, 0x01, 0x02, 0x03)
        try {
            ProtoReader(bytes).message()
            fail("截断 message 必须抛出")
        } catch (expected: IllegalArgumentException) {
            assertEquals("Truncated protobuf message", expected.message)
        }
        try {
            TiebaProto.decodeForumPage(bytes)
            fail("decode 必须让截断异常继续传播")
        } catch (expected: IllegalArgumentException) {
            assertEquals("Truncated protobuf message", expected.message)
        }
    }

    @Test fun `unknown fields are skipped at root inside forum and inside threads`() {
        val thread = ProtoWriter().apply {
            int(1, 101L); string(3, "正常贴")
            int(99, 7L); string(100, "future")
        }.bytes()
        // field 101 wire type 5（fixed32）：ProtoWriter 无此原语，手工编码
        val unknownFixed32 = byteArrayOf(0xAD.toByte(), 0x06, 0x01, 0x02, 0x03, 0x04)
        val data = ProtoWriter().apply {
            message(2, ProtoWriter().apply { string(2, "android") }.bytes())
            message(4, ProtoWriter().apply { int(3, 5L); int(5, 9L) }.bytes())
            message(7, thread)
            int(98, 123456L)
            string(100, "未知字段")
        }.bytes()

        val page = TiebaProto.decodeForumPage(forumPage(data) + unknownFixed32)

        assertEquals("android", page.forum.name)
        assertEquals(listOf("正常贴"), page.threads.map { it.title })
        assertTrue(page.hasMore)
    }

    @Test fun `hasMore explicit bit wins over current and total fallback`() {
        // 显式 false：ProtoWriter 零值不写出，手工补 tag(6)=0x30 与零值
        val explicitFalse = ProtoWriter().apply { int(3, 1L); int(5, 9L) }.bytes() + byteArrayOf(0x30, 0x00)
        val explicitTrue = ProtoWriter().apply { int(3, 5L); int(5, 5L); int(6, 1L) }.bytes()
        val fallbackTrue = ProtoWriter().apply { int(3, 1L); int(5, 9L) }.bytes()
        val fallbackFalse = ProtoWriter().apply { int(3, 9L); int(5, 9L) }.bytes()

        assertFalse(TiebaProto.decodeForumPage(hasMorePage(explicitFalse)).hasMore)
        assertTrue(TiebaProto.decodeForumPage(hasMorePage(explicitTrue)).hasMore)
        assertTrue(TiebaProto.decodeForumPage(hasMorePage(fallbackTrue)).hasMore)
        assertFalse(TiebaProto.decodeForumPage(hasMorePage(fallbackFalse)).hasMore)
    }

    @Test fun `ad threads are filtered from forum page`() {
        val normal = ProtoWriter().apply { int(1, 101L); string(3, "正常贴") }.bytes()
        val ad = ProtoWriter().apply { int(1, 102L); string(3, "广告贴"); int(59, 1L) }.bytes()
        val data = ProtoWriter().apply { message(7, normal); message(7, ad) }.bytes()

        val page = TiebaProto.decodeForumPage(forumPage(data))

        assertEquals(listOf("正常贴"), page.threads.map { it.title })
    }
}
