package com.tiebalite.watch.ui

import org.junit.Assert.*
import org.junit.Test

class ReadingBlocksTest {
    @Test fun preservesLongTextExactly() {
        val original = "很长的正文。\n保持所有内容与换行。".repeat(150)
        val blocks = readingBlocks(original)
        assertEquals(original, blocks.joinToString(""))
        assertTrue(blocks.all { it.length <= 180 })
    }

    @Test fun doesNotSplitEmoji() {
        val original = "a".repeat(179) + "😀" + "正文".repeat(150)
        val blocks = readingBlocks(original)
        assertEquals(original, blocks.joinToString(""))
        assertTrue(blocks.none { Character.isHighSurrogate(it.last()) || Character.isLowSurrogate(it.first()) })
    }

    @Test fun ignoresInvalidAndDuplicateIds() {
        assertEquals(listOf(2L, 3L), validItems(listOf(0L, -1L, 2L, 2L, 3L)) { it })
        assertTrue(readingBlocks("").isEmpty())
    }

    @Test
    fun chunkPostContentReturnsSingleForShortText() {
        val text = "这是一段比较短的帖子正文，字数少于360字。"
        val chunks = chunkPostContent(text, limit = 360)
        assertEquals(1, chunks.size)
        assertEquals(text, chunks[0])
    }

    @Test
    fun chunkPostContentSplitsOnNewlinesAndLimits() {
        val paragraph = "这是第一段落内容，描述了手表客户端的使用体验。\n\n这是第二段落，包含详细的穿戴交互优化与表冠调校细节。"
        val longText = (paragraph + "\n\n").repeat(10)
        val chunks = chunkPostContent(longText, limit = 360)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 400 })
        assertTrue(chunks.all { it.isNotBlank() })
    }

    @Test
    fun chunkPostContentPreservesEmojis() {
        val textWithEmoji = "前缀文字".repeat(70) + "🔥🎉🚀" + "后续说明".repeat(80)
        val chunks = chunkPostContent(textWithEmoji, limit = 360)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.none { Character.isHighSurrogate(it.last()) || Character.isLowSurrogate(it.first()) })
    }

    @Test
    fun chunkCacheReusesPreviousResultsOnListAppend() {
        val cache = mutableMapOf<Long, List<String>>()
        var calculationCount = 0

        fun compute(id: Long, text: String): List<String> {
            return cache.getOrPut(id) {
                calculationCount++
                chunkPostContent(text, limit = 360)
            }
        }

        // 第 1 批：2 个帖子
        val post1 = 101L to "第一条短贴内容"
        val post2 = 102L to "第二条很长的帖子正文。".repeat(40)
        val batch1 = listOf(post1, post2)
        val result1 = batch1.map { (id, text) -> id to compute(id, text) }

        assertEquals(2, calculationCount)
        assertEquals(2, result1.size)

        // 第 2 批：追加第 3 个帖子
        val post3 = 103L to "第三条追加的帖子"
        val batch2 = listOf(post1, post2, post3)
        val result2 = batch2.map { (id, text) -> id to compute(id, text) }

        assertEquals(3, calculationCount) // 仅计算了新增的 post3，post1 与 post2 命中缓存
        assertEquals(result1[0].second, result2[0].second)
        assertEquals(result1[1].second, result2[1].second)
        assertEquals(1, result2[2].second.size)
    }

    // ---- 表情占位与分块的配合（正文占位标记按出现顺序还原为表情） ----

    private val emojiA = com.tiebalite.watch.model.Emoji("image_emoticon27", "狂汗")
    private val emojiB = com.tiebalite.watch.model.Emoji("image_emoticon4", "啊")
    private val token = com.tiebalite.watch.proto.TiebaProto.EMOJI_TOKEN

    @Test
    fun assignChunkEmojisDistributesInOrderAcrossChunks() {
        val chunks = listOf("前文${token}中间${token}", "尾段${token}")
        val assigned = assignChunkEmojis(chunks, listOf(emojiA, emojiB, emojiA))
        assertEquals(listOf(listOf(emojiA, emojiB), listOf(emojiA)), assigned)
    }

    @Test
    fun assignChunkEmojisReturnsEmptyWithoutEmojis() {
        val chunks = listOf("a${token}b", "c")
        assertEquals(
            listOf(emptyList<com.tiebalite.watch.model.Emoji>(), emptyList<com.tiebalite.watch.model.Emoji>()),
            assignChunkEmojis(chunks, emptyList())
        )
    }

    @Test
    fun assignChunkEmojisClampsWhenTokensExceedEmojis() {
        val assigned = assignChunkEmojis(listOf("$token", "$token"), listOf(emojiA))
        assertEquals(listOf(listOf(emojiA), emptyList<com.tiebalite.watch.model.Emoji>()), assigned)
    }

    @Test
    fun buildEmojiAnnotatedReplacesTokensInOrder() {
        // 占位标记依次消费表情列表：文字段保留，标签按占位顺序插入
        assertEquals("前狂汗后啊", buildEmojiAnnotated("前${token}后${token}", listOf(emojiA, emojiB)).text)
    }

    @Test
    fun buildEmojiAnnotatedFallsBackWhenPlaceholdersExhausted() {
        // 占位不足（分块缓存复用等异常路径）时退化为"[表情]"文字而非生僻豆腐块
        assertEquals("狂汗[表情]", buildEmojiAnnotated("$token$token", listOf(emojiA)).text)
        assertEquals("[表情]纯文本", buildEmojiAnnotated("${token}纯文本", emptyList()).text)
    }
}
