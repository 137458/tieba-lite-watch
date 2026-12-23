package com.tiebalite.watch.proto

import com.tiebalite.watch.model.Emoji
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class TiebaProtoDecodeCoverageTest {
    private fun responseData(data: ByteArray): ByteArray =
        ProtoWriter().apply { message(2, data) }.bytes()

    private fun hasMoreFields(current: Long, total: Long, explicit: Boolean? = null): ByteArray {
        val fallback = ProtoWriter().apply { int(3, current); int(5, total) }.bytes()
        return if (explicit == null) fallback else fallback + byteArrayOf(
            0x30.toByte(), if (explicit) 1.toByte() else 0.toByte()
        )
    }

    private fun threadPage(fields: ByteArray): ByteArray = responseData(
        ProtoWriter().apply { message(3, fields) }.bytes()
    )

    private fun floorPage(fields: ByteArray): ByteArray = responseData(
        ProtoWriter().apply { message(1, fields) }.bytes()
    )

    private fun fixed64(field: Int, bytes: ByteArray): ByteArray {
        require(bytes.size == 8)
        val tag = ProtoWriter().apply { tag(field, 1) }.bytes()
        return tag + bytes
    }

    private fun emojiPiece(name: String, label: String): ByteArray = ProtoWriter().apply {
        int(1, 2)
        string(2, name)
        string(11, label)
    }.bytes()

    @Test
    fun unknownFixed64IsSkippedAtResponseAndNestedMessageLevels() {
        val fixed = fixed64(101, byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7))
        val thread = ProtoWriter().apply {
            int(1, 17)
            string(3, "still decoded")
        }.bytes() + fixed64(100, byteArrayOf(7, 6, 5, 4, 3, 2, 1, 0))
        val data = ProtoWriter().apply { message(7, thread) }.bytes() + fixed
        val response = responseData(data) + fixed

        val page = TiebaProto.decodeForumPage(response)

        assertEquals(listOf("still decoded"), page.threads.map { it.title })
    }

    @Test
    fun truncatedFixed64UnknownFieldFailsThroughPublicDecoder() {
        val partialFixed64 = byteArrayOf(0xA9.toByte(), 0x06, 1, 2, 3, 4, 5, 6, 7)
        val response = responseData(ProtoWriter().apply { string(100, "known") }.bytes() + partialFixed64)

        try {
            TiebaProto.decodeForumPage(response)
            fail("截断 fixed64 未知字段必须抛出")
        } catch (expected: IllegalArgumentException) {
            assertEquals("Truncated protobuf field", expected.message)
        }
    }

    @Test
    fun threadAndFloorHasMoreHonorExplicitBitAndFallback() {
        val cases = listOf(
            hasMoreFields(1, 9, explicit = false) to false,
            hasMoreFields(9, 9, explicit = true) to true,
            hasMoreFields(1, 9) to true,
            hasMoreFields(9, 9) to false
        )

        cases.forEach { (fields, expected) ->
            assertEquals(expected, TiebaProto.decodeThreadPage(threadPage(fields)).hasMore)
            assertEquals(expected, TiebaProto.decodeFloorPage(floorPage(fields), 10, 20).hasMore)
        }
    }

    @Test
    fun floorSubPostPreservesMultipleEmojiOrderAndTextPosition() {
        val subPost = ProtoWriter().apply {
            int(1, 41)
            message(2, ProtoWriter().apply { int(1, 0); string(2, "before") }.bytes())
            message(2, emojiPiece("image_emoticon27", "汗"))
            message(2, ProtoWriter().apply { int(1, 0); string(2, "between") }.bytes())
            message(2, emojiPiece("image_emoticon4", "啊"))
        }.bytes()
        val response = responseData(ProtoWriter().apply { message(4, subPost) }.bytes())

        val reply = TiebaProto.decodeFloorPage(response, 10, 20).posts.single()

        assertEquals("before${TiebaProto.EMOJI_TOKEN}between${TiebaProto.EMOJI_TOKEN}", reply.content)
        assertEquals(
            listOf(
                Emoji("image_emoticon27", "汗", "https://tb2.bdstatic.com/tb/editor/images/client/image_emoticon27.png"),
                Emoji("image_emoticon4", "啊", "https://tb2.bdstatic.com/tb/editor/images/client/image_emoticon4.png")
            ),
            reply.emojis
        )
    }

    @Test
    fun publicDecoderPreservesUtf8ForumAndThreadText() {
        val forum = ProtoWriter().apply { string(2, "贴吧-茶壶🫖") }.bytes()
        val thread = ProtoWriter().apply { int(1, 17); string(3, "表情🙂与中文") }.bytes()
        val data = ProtoWriter().apply {
            message(2, forum)
            message(7, thread)
        }.bytes()

        val page = TiebaProto.decodeForumPage(responseData(data))

        assertEquals("贴吧-茶壶🫖", page.forum.name)
        assertEquals("表情🙂与中文", page.threads.single().title)
    }

    @Test
    fun truncatedVarintPropagatesThroughPublicDecoder() {
        val response = responseData(byteArrayOf(0x80.toByte()))

        try {
            TiebaProto.decodeForumPage(response)
            fail("公开 decoder 必须传播截断 varint")
        } catch (expected: IllegalStateException) {
            assertEquals("Truncated protobuf varint", expected.message)
        }
    }
}
