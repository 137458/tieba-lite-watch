package com.tiebalite.watch

/**
 * 列表滚动位置（居中项下标 + 项内像素偏移）
 *
 * 穿戴端 [androidx.wear.compose.foundation.lazy.ScalingLazyListState] 以"居中项"为基准，
 * 记录中心项与偏移即可精确复现离开时的画面。
 */
data class ScrollPosition(val index: Int, val offset: Int)

/**
 * 路由滚动位置记忆（进程内，LRU 有界）
 *
 * 解决"帖子/楼中楼评论看完返回后再进来又回到顶部"的问题：页面离开时记下当前居中项，
 * 再次进入时用它作为列表初值。与 [RouteLoads] 一样是会话级缓存——进程结束即失效，
 * 不做落盘，避免滚动过程中的高频写入。
 *
 * 键由路由与 ID 拼成（见 [keyOf]），不同帖子、不同楼中楼互不覆盖。
 */
internal class ScrollPositionMemory(private val capacity: Int = 24) {

    private val entries = LinkedHashMap<String, ScrollPosition>(16, 0.75f, true)

    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    @Synchronized
    fun save(key: String, position: ScrollPosition) {
        // 顶部位置没有记忆价值，反而会覆盖掉真正需要恢复的深层位置
        if (position.index <= 0 && position.offset <= 0) {
            entries.remove(key)
            return
        }
        entries[key] = position
        while (entries.size > capacity) {
            entries.remove(entries.entries.iterator().next().key)
        }
    }

    @Synchronized
    fun get(key: String): ScrollPosition? = entries[key]

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        fun keyOf(vararg parts: Any?): String = parts.joinToString("|") { it?.toString().orEmpty() }
    }
}
