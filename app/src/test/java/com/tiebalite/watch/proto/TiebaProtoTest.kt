package com.tiebalite.watch.proto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TiebaProtoTest {
    @Test fun `writer and reader preserve int string and nested message`() {
        val nested = ProtoWriter().apply { string(2, "贴吧") }.bytes()
        val bytes = ProtoWriter().apply { int(1, 300); message(3, nested) }.bytes()
        val reader = ProtoReader(bytes)
        assertEquals(1, reader.tag().field)
        assertEquals(300L, reader.varint())
        assertEquals(3, reader.tag().field)
        val child = reader.message()
        assertEquals(2, child.tag().field)
        assertEquals("贴吧", child.string())
    }

    @Test fun `forum request matches expected core fields`() {
        val request = TiebaProto.encodeForumPage("android", 1)
        val root = ProtoReader(request)
        assertEquals(1, root.tag().field)
        val data = root.message()
        assertEquals(1, data.tag().field)
        assertEquals("android", data.string())
        assertEquals(2, data.tag().field)
        assertEquals(30L, data.varint())
    }

    @Test fun `normalizeMediaUrl upgrades http to https`() {
        assertEquals(
            "https://imgsrc.baidu.com/forum/pic/item/test.jpg",
            TiebaProto.normalizeMediaUrl("http://imgsrc.baidu.com/forum/pic/item/test.jpg")
        )
        assertEquals(
            "https://tb2.bdstatic.com/tb/static-common/img/avatar.png",
            TiebaProto.normalizeMediaUrl("https://tb2.bdstatic.com/tb/static-common/img/avatar.png")
        )
    }
}
