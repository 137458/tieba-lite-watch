package com.tiebalite.watch.ui

/**
 * 确保分割点不处于 UTF-16 代理对（Surrogate Pair，如 Emoji）中间
 */
internal fun adjustForSurrogatePair(text: CharSequence, splitIndex: Int): Int {
    if (splitIndex in 1 until text.length &&
        Character.isHighSurrogate(text[splitIndex - 1]) &&
        Character.isLowSurrogate(text[splitIndex])
    ) {
        return splitIndex - 1
    }
    return splitIndex
}

/**
 * 在 [fromIndex] 逆向回退至 [toIndex] 区间内寻找符合 [delimiters] 标点的安全断句位置
 */
internal fun findSafeSplitIndex(
    text: CharSequence,
    fromIndex: Int,
    toIndex: Int,
    delimiters: String
): Int? {
    val searchEnd = fromIndex.coerceAtMost(text.length - 1)
    val searchStart = toIndex.coerceAtLeast(0)
    for (i in searchEnd downTo searchStart) {
        if (text[i] in delimiters) {
            return i + 1
        }
    }
    return null
}

/** Keeps lazy text measurements bounded without truncating content or splitting surrogate pairs. */
internal fun readingBlocks(text: String, limit: Int = 180): List<String> {
    require(limit >= 2)
    if (text.isEmpty()) return emptyList()
    val blocks = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        var end = (start + limit).coerceAtMost(text.length)
        if (end < text.length) {
            val split = findSafeSplitIndex(text, end - 1, start + limit / 2, "\n。！？； ")
            if (split != null) end = split
            end = adjustForSurrogatePair(text, end)
        }
        blocks += text.substring(start, end)
        start = end
    }
    return blocks
}

internal fun <T> validItems(items: List<T>, id: (T) -> Long): List<T> =
    items.filter { id(it) > 0 }.distinctBy(id)

/**
 * 穿戴设备长贴正文切片分块 (Card Chunking)
 * 将单条超长帖子正文拆解为 300~500 字的独立卡片分块，
 * 优先按段落换行与标点自然断句，避免拆碎 UTF-16 代理对（Emoji 表情）。
 * 塞入 ScalingLazyColumn 进行视图懒加载，极大减轻单帧文本测量排版压力，保障高刷滚动丝滑度。
 */
fun chunkPostContent(text: String, limit: Int = 360): List<String> {
    require(limit >= 50) { "chunk limit must be at least 50" }
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList()
    if (trimmed.length <= limit) return listOf(trimmed)

    val blocks = mutableListOf<String>()
    var start = 0
    while (start < trimmed.length) {
        var end = (start + limit).coerceAtMost(trimmed.length)
        if (end < trimmed.length) {
            // 优先级 1: 换行分段；优先级 2: 句末标点；优先级 3: 逗号与空格软断点
            val split = findSafeSplitIndex(trimmed, end - 1, start + limit / 2, "\n")
                ?: findSafeSplitIndex(trimmed, end - 1, start + limit / 2, "。！？；!?;…")
                ?: findSafeSplitIndex(trimmed, end - 1, start + limit * 2 / 3, "，, 、 ")
            if (split != null) {
                end = split
            }
            end = adjustForSurrogatePair(trimmed, end)
        }
        val chunk = trimmed.substring(start, end).trim()
        if (chunk.isNotEmpty()) {
            blocks.add(chunk)
        }
        start = end
    }
    return blocks
}

