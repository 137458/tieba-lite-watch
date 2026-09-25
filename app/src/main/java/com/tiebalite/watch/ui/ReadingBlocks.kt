package com.tiebalite.watch.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.buildAnnotatedString
import com.tiebalite.watch.model.Emoji
import com.tiebalite.watch.proto.TiebaProto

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
 * 将正文中的表情占位标记按出现顺序换回表情实体（跨分块保持顺序）
 *
 * 正文由多个内容块拼接而成，表情块在拼接后的文本里只留下 [TiebaProto.EMOJI_TOKEN] 占位。
 * 分块（[chunkPostContent]）会把这段文本切成多张卡片，因此必须按「前面所有块已用掉多少个占位」
 * 推算本块的起始下标，才能在任意切分点都还原出正确的表情对应关系。
 *
 * @return 每个分块内按出现顺序排列的表情列表，长度与 [chunks] 一致
 */
internal fun assignChunkEmojis(chunks: List<String>, emojis: List<Emoji>): List<List<Emoji>> {
    if (emojis.isEmpty()) return List(chunks.size) { emptyList() }
    var used = 0
    return chunks.map { chunk ->
        val count = chunk.count { it == TiebaProto.EMOJI_TOKEN }
        if (count == 0) {
            emptyList()
        } else {
            val from = used.coerceAtMost(emojis.size)
            val to = (used + count).coerceAtMost(emojis.size)
            used += count
            emojis.subList(from, to).toList()
        }
    }
}

/**
 * 使用分块内的表情构造可内联渲染的正文
 *
 * 每个占位标记依次换成对应的表情图（[placeholders] 由 [assignChunkEmojis] 保证与出现顺序对齐），
 * 并把表情中文名作为替换内容，供读屏播报。
 */
internal fun buildEmojiAnnotated(
    chunk: String,
    placeholders: List<Emoji>
): AnnotatedString = buildAnnotatedString {
    var next = 0
    var index = 0
    while (index < chunk.length) {
        val char = chunk[index]
        when {
            char == TiebaProto.EMOJI_TOKEN && next < placeholders.size -> {
                val emoji = placeholders[next++]
                appendInlineContent(emoji.name, emoji.label)
            }
            // 占位不足（分块缓存复用等异常路径的兜底）：退化为文字，避免私用区字符渲染成生僻豆腐块
            char == TiebaProto.EMOJI_TOKEN -> append("[表情]")
            else -> append(char)
        }
        index++
    }
}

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

