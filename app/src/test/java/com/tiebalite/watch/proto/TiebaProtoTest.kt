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
            "https://imgsrc.baidu.com/forum/pic/item/test.jpg",
            TiebaProto.normalizeMediaUrl("//imgsrc.baidu.com/forum/pic/item/test.jpg")
        )
        assertEquals(
            "https://tb2.bdstatic.com/tb/static-common/img/avatar.png",
            TiebaProto.normalizeMediaUrl("https://tb2.bdstatic.com/tb/static-common/img/avatar.png")
        )
    }

    @Test fun `toOriginalImageUrl converts various tieba thumbnails to canonical pic item url`() {
        // w=580 cdn thumbnail
        assertEquals(
            "https://imgsrc.baidu.com/forum/pic/item/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg",
            TiebaProto.toOriginalImageUrl("http://tiebapic.baidu.com/forum/w%3D580/sign=61eeea7c5466d0167e199e20a72ad498/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg")
        )
        // abpic thumbnail
        assertEquals(
            "https://imgsrc.baidu.com/forum/pic/item/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg",
            TiebaProto.toOriginalImageUrl("https://imgsrc.baidu.com/forum/abpic/item/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg")
        )
        // canonical pic item url remains canonical on imgsrc
        assertEquals(
            "https://imgsrc.baidu.com/forum/pic/item/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg",
            TiebaProto.toOriginalImageUrl("https://imgsrc.baidu.com/forum/pic/item/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg")
        )
        // tiebapic item url converts to stable imgsrc node
        assertEquals(
            "https://imgsrc.baidu.com/forum/pic/item/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg",
            TiebaProto.toOriginalImageUrl("https://tiebapic.baidu.com/forum/pic/item/1f7150dfb48f8c54f1e3359f2d292df5e0fe7f74.jpg")
        )
        // avatars and static icons are not mistakenly modified
        assertEquals(
            "https://tb2.bdstatic.com/tb/static-common/img/avatar.png",
            TiebaProto.toOriginalImageUrl("https://tb2.bdstatic.com/tb/static-common/img/avatar.png")
        )
    }

    @Test fun `decodeMedia ensures both thumbnail and url point to imgsrc node`() {
        val mediaBytes = ProtoWriter().apply {
            int(1, 0) // type = IMAGE
            string(2, "http://tiebapic.baidu.com/forum/w%3D580/sign=abc/test_thumb.jpg")
            string(3, "http://tiebapic.baidu.com/forum/w%3D1000/sign=def/test_big.jpg")
            string(15, "http://tiebapic.baidu.com/forum/pic/item/test_orig.jpg")
            int(10, 300)
            int(11, 200)
        }.bytes()
        val media = TiebaProto.decodeMedia(ProtoReader(mediaBytes))
        assertEquals("https://imgsrc.baidu.com/forum/pic/item/test_orig.jpg", media.url)
        assertEquals("https://imgsrc.baidu.com/forum/pic/item/test_thumb.jpg", media.thumbnail)
        assertEquals(300, media.width)
        assertEquals(200, media.height)
    }
}
