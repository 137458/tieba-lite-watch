package com.tiebalite.watch.ui

/** Keeps lazy text measurements bounded without truncating content or splitting surrogate pairs. */
internal fun readingBlocks(text: String, limit: Int = 180): List<String> {
    require(limit >= 2)
    if (text.isEmpty()) return emptyList()
    val blocks = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        var end = (start + limit).coerceAtMost(text.length)
        if (end < text.length) {
            val split = (end - 1 downTo start + limit / 2).firstOrNull { text[it] in "\n。！？； " }
            if (split != null) end = split + 1
            if (Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) end--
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
            // 优先级 1: 双换行段落或单换行
            val newlineSplit = (end - 1 downTo start + limit / 2).firstOrNull { trimmed[it] == '\n' }
            if (newlineSplit != null) {
                end = newlineSplit + 1
            } else {
                // 优先级 2: 常见句末标点符号
                val punctSplit = (end - 1 downTo start + limit / 2).firstOrNull { trimmed[it] in "。！？；!?;…" }
                if (punctSplit != null) {
                    end = punctSplit + 1
                } else {
                    // 优先级 3: 逗号或空格软断点
                    val commaSplit = (end - 1 downTo (start + limit * 2 / 3)).firstOrNull { trimmed[it] in "，, 、 " }
                    if (commaSplit != null) {
                        end = commaSplit + 1
                    }
                }
            }
            // 保护 UTF-16 代理对（Surrogate Pair），防止 Emoji 乱码或崩溃
            if (Character.isHighSurrogate(trimmed[end - 1]) && Character.isLowSurrogate(trimmed[end])) {
                end--
            }
        }
        val chunk = trimmed.substring(start, end).trim()
        if (chunk.isNotEmpty()) {
            blocks.add(chunk)
        }
        start = end
    }
    return blocks
}

