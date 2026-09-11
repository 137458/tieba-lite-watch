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
}
