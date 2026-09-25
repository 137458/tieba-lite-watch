package com.tiebalite.watch.proto

import com.tiebalite.watch.model.Emoji
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    // ---- 表情内容块（真机探针实证的字段布局：type=2 text=文件名、f11=中文名） ----

    private fun emojiPiece(name: String, label: String = ""): ByteArray =
        ProtoWriter().apply {
            int(1, 2)
            string(2, name)
            if (label.isNotEmpty()) string(11, label)
        }.bytes()

    @Test fun `emojiFromPiece builds CDN url and validates name whitelist`() {
        assertEquals(
            Emoji("image_emoticon27", "狂汗", "https://tb2.bdstatic.com/tb/editor/images/client/image_emoticon27.png"),
            TiebaProto.emojiFromPiece("image_emoticon27", "狂汗")
        )
        // 中文名缺失时回退为文件名（旧表情如 image_emoticon 无数字后缀）
        assertEquals("image_emoticon", TiebaProto.emojiFromPiece("image_emoticon", "")?.label)
        // 白名单：拒绝带后缀、路径分隔符、空名与超长名，杜绝异常数据拼出任意地址
        assertNull(TiebaProto.emojiFromPiece("image_emoticon27.png", "狂汗"))
        assertNull(TiebaProto.emojiFromPiece("a/b", "狂汗"))
        assertNull(TiebaProto.emojiFromPiece("", "狂汗"))
        assertNull(TiebaProto.emojiFromPiece("a".repeat(65), "狂汗"))
        assertNotNull(TiebaProto.emojiFromPiece("a".repeat(64), "狂汗"))
    }

    @Test fun `decodeThreadPage extracts inline emoji pieces in order`() {
        val post = ProtoWriter().apply {
            int(1, 101L)
            int(3, 2)
            message(5, ProtoWriter().apply { int(1, 0); string(2, "前文") }.bytes())
            message(5, emojiPiece("image_emoticon27", "狂汗"))
            message(5, ProtoWriter().apply { int(1, 0); string(2, "后文") }.bytes())
            message(5, emojiPiece("image_emoticon4", "啊"))
        }.bytes()
        val data = ProtoWriter().apply {
            message(6, post)
            message(8, ProtoWriter().apply { int(1, 42L) }.bytes())
        }.bytes()

        val page = TiebaProto.decodeThreadPage(ProtoWriter().apply { message(2, data) }.bytes())
        val decoded = page.posts.single()
        // 正文占位与表情列表一一对应且保序；中文名（f11）不得混入正文造成重复
        assertEquals("前文${TiebaProto.EMOJI_TOKEN}后文${TiebaProto.EMOJI_TOKEN}", decoded.content)
        assertEquals(
            listOf(
                Emoji("image_emoticon27", "狂汗", "https://tb2.bdstatic.com/tb/editor/images/client/image_emoticon27.png"),
                Emoji("image_emoticon4", "啊", "https://tb2.bdstatic.com/tb/editor/images/client/image_emoticon4.png")
            ),
            decoded.emojis
        )
    }

    @Test fun `emoji piece with unsafe name degrades to literal text`() {
        val post = ProtoWriter().apply {
            int(1, 5L)
            message(5, emojiPiece("../evil", "恶意"))
        }.bytes()
        val data = ProtoWriter().apply { message(6, post) }.bytes()

        val page = TiebaProto.decodeThreadPage(ProtoWriter().apply { message(2, data) }.bytes())
        val decoded = page.posts.single()
        assertEquals("[表情]", decoded.content)
        assertEquals(emptyList<Emoji>(), decoded.emojis)
    }

    @Test fun `decodeFloorPage extracts emoji from sub post replies`() {
        val subPost = ProtoWriter().apply {
            int(1, 9L)
            message(2, emojiPiece("image_emoticon"))
        }.bytes()
        val data = ProtoWriter().apply { message(4, subPost) }.bytes()

        val page = TiebaProto.decodeFloorPage(ProtoWriter().apply { message(2, data) }.bytes(), 1L, 2L)
        val reply = page.posts.single()
        assertEquals(9L, reply.id)
        assertEquals(TiebaProto.EMOJI_TOKEN.toString(), reply.content)
        assertEquals(
            listOf(Emoji("image_emoticon", "image_emoticon", "https://tb2.bdstatic.com/tb/editor/images/client/image_emoticon.png")),
            reply.emojis
        )
    }
}
