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
}
