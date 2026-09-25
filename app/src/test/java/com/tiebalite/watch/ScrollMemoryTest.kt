package com.tiebalite.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScrollMemoryTest {
    @Test fun `save and get restore the saved position`() {
        val memory = ScrollPositionMemory()
        val key = ScrollPositionMemory.keyOf("thread", 42L)
        memory.save(key, ScrollPosition(7, 120))
        assertEquals(ScrollPosition(7, 120), memory.get(key))
    }

    @Test fun `different keys do not overwrite each other`() {
        val memory = ScrollPositionMemory()
        memory.save(ScrollPositionMemory.keyOf("thread", 1L), ScrollPosition(3, 0))
        memory.save(ScrollPositionMemory.keyOf("thread", 2L), ScrollPosition(9, 5))
        assertEquals(ScrollPosition(3, 0), memory.get(ScrollPositionMemory.keyOf("thread", 1L)))
        assertEquals(ScrollPosition(9, 5), memory.get(ScrollPositionMemory.keyOf("thread", 2L)))
    }

    @Test fun `top position removes the entry instead of overwriting`() {
        val memory = ScrollPositionMemory()
        val key = ScrollPositionMemory.keyOf("floor", 1L, 2L)
        memory.save(key, ScrollPosition(4, 30))
        memory.save(key, ScrollPosition(0, 0))
        assertNull(memory.get(key))
    }

    @Test fun `evicts least recently used beyond capacity`() {
        val memory = ScrollPositionMemory(capacity = 2)
        memory.save("a", ScrollPosition(1, 1))
        memory.save("b", ScrollPosition(2, 2))
        memory.get("a") // 访问刷新 a 的最近使用时间，淘汰的是更久未用的 b
        memory.save("c", ScrollPosition(3, 3))
        assertNull(memory.get("b"))
        assertEquals(ScrollPosition(1, 1), memory.get("a"))
        assertEquals(ScrollPosition(3, 3), memory.get("c"))
    }

    @Test fun `clear wipes all entries`() {
        val memory = ScrollPositionMemory()
        memory.save("k", ScrollPosition(1, 0))
        memory.clear()
        assertNull(memory.get("k"))
    }
}
