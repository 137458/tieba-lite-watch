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
