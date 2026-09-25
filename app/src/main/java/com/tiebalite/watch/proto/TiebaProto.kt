package com.tiebalite.watch.proto

import com.tiebalite.watch.model.*

object TiebaProto {
    const val VERSION = "12.64.1.1"

    fun encodeForumPage(name: String, page: Int, sort: Int = 1): ByteArray {
        val data = ProtoWriter().apply {
            string(1, name); int(2, 30); int(3, 35); int(15, if (page == 1) 0 else page.toLong()); int(47, sort.toLong())
            message(39, common())
        }.bytes()
        return ProtoWriter().apply { message(1, data) }.bytes()
    }

    fun encodePersonalized(page: Int, bduss: String, cuid: String, stoken: String): ByteArray {
        val common = ProtoWriter().apply {
            int(1, 2); string(2, VERSION); string(7, cuid); int(8, System.currentTimeMillis())
            string(10, bduss); int(12, 1); string(30, stoken)
        }.bytes()
        val data = ProtoWriter().apply {
            message(1, common); int(4, if (page == 1) 1 else 2); int(5, 11); int(6, page.toLong())
            int(11, 1); int(23, 1)
        }.bytes()
        return ProtoWriter().apply { message(1, data) }.bytes()
    }

    fun encodeThreadPage(tid: Long, page: Int): ByteArray {
        val data = ProtoWriter().apply {
            int(4, tid); int(8, 1); int(9, 4); int(13, 30); int(18, page.toLong()); message(25, common())
        }.bytes()
        return ProtoWriter().apply { message(1, data) }.bytes()
    }

    fun encodeFloorPage(tid: Long, pid: Long, page: Int): ByteArray {
        val data = ProtoWriter().apply {
            message(9, common()); int(1, tid); int(2, pid); int(4, page.toLong())
        }.bytes()
        return ProtoWriter().apply { message(1, data) }.bytes()
    }

    private fun common() = ProtoWriter().apply { int(1, 2); string(2, VERSION) }.bytes()

    fun decodeForumPage(bytes: ByteArray): ForumPage {
        var forum = Forum()
        var hasMore = false
        var threadBytes = emptyList<ByteArray>()
        val users = mutableMapOf<Long, User>()
        responseData(bytes) { data ->
            val pending = mutableListOf<ByteArray>()
            while (!data.isEnd()) {
                val tag = data.tag()
                when (tag.field) {
                    2 -> forum = decodeForum(data.message())
                    4 -> hasMore = decodeHasMore(data.message())
                    7 -> pending += data.messageBytes()
                    17 -> decodeUser(data.message()).also { users[it.id] = it }
                    else -> data.skip(tag.wireType)
                }
            }
            threadBytes = pending
        }
        val threads = threadBytes.map { decodeThread(ProtoReader(it), users, forum.name) }.filterNot { it.second }
            .map { it.first }
        return ForumPage(forum, threads, hasMore)
    }

    fun decodePersonalized(bytes: ByteArray): List<ThreadSummary> {
        val result = mutableListOf<ThreadSummary>()
        responseData(bytes) { data ->
            while (!data.isEnd()) {
                val tag = data.tag()
                if (tag.field == 2) {
                    val item = decodeThread(data.message(), emptyMap(), "")
                    if (!item.second) result += item.first
                } else data.skip(tag.wireType)
            }
        }
        return result
    }

    fun decodeThreadPage(bytes: ByteArray): ThreadPage {
        var forum = Forum()
        var title = ""
        var tid = 0L
        var hasMore = false
        val users = mutableMapOf<Long, User>()
        var rawPosts = emptyList<ByteArray>()
        responseData(bytes) { data ->
            val pending = mutableListOf<ByteArray>()
            while (!data.isEnd()) {
                val tag = data.tag()
                when (tag.field) {
                    2 -> forum = decodeForum(data.message())
                    3 -> hasMore = decodeHasMore(data.message())
                    6 -> pending += data.messageBytes()
                    8 -> {
                        val thread = data.message()
                        while (!thread.isEnd()) {
                            val t = thread.tag()
                            when (t.field) {
                                1, 2 -> tid = thread.varint()
                                3 -> title = thread.string()
                                else -> thread.skip(t.wireType)
                            }
                        }
                    }
                    13 -> decodeUser(data.message()).also { users[it.id] = it }
                    else -> data.skip(tag.wireType)
                }
            }
            rawPosts = pending
        }
        return ThreadPage(title, forum, rawPosts.map { decodePost(ProtoReader(it), users, tid) }, hasMore)
    }

    fun decodeFloorPage(bytes: ByteArray, tid: Long, pid: Long): FloorPage {
        val posts = mutableListOf<SubPost>()
        var hasMore = false
        responseData(bytes) { data ->
            while (!data.isEnd()) {
                val tag = data.tag()
                when (tag.field) {
                    1 -> hasMore = decodeHasMore(data.message())
                    4 -> decodeSubPost(data.message(), tid, pid, emptyMap()).takeIf { it.id > 0 }?.let(posts::add)
                    else -> data.skip(tag.wireType)
                }
            }
        }
        return FloorPage(posts, hasMore)
    }

    private fun responseData(bytes: ByteArray, consume: (ProtoReader) -> Unit) {
        val root = ProtoReader(bytes)
        while (!root.isEnd()) {
            val tag = root.tag()
            when (tag.field) {
                1 -> {
                    val error = root.message(); var code = 0L; var message = ""
                    while (!error.isEnd()) {
                        val e = error.tag()
                        when (e.field) { 1 -> code = error.varint(); 2 -> message = error.string(); else -> error.skip(e.wireType) }
                    }
                    check(code == 0L) { "贴吧接口错误 [$code]: $message" }
                }
                2 -> consume(root.message())
                else -> root.skip(tag.wireType)
            }
        }
    }

    private fun decodeHasMore(reader: ProtoReader): Boolean {
        var current = 0L; var total = 0L; var explicit: Boolean? = null
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                3 -> current = reader.varint()
                5 -> total = reader.varint()
                6 -> explicit = reader.varint() != 0L
                else -> reader.skip(tag.wireType)
            }
        }
        return explicit ?: (current < total)
    }

    private fun decodeForum(reader: ProtoReader): Forum {
        var id = 0L; var name = ""; var avatar = ""; var members = 0; var threads = 0
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                1 -> id = reader.varint(); 2 -> name = reader.string(); 4 -> avatar = normalizeMediaUrl(reader.string())
                9 -> members = reader.varint().toInt(); 10 -> threads = reader.varint().toInt()
                else -> reader.skip(tag.wireType)
            }
        }
        return Forum(id, name, avatar, members, threads)
    }

    private fun decodeUser(reader: ProtoReader): User {
        var id = 0L; var name = ""; var display = ""; var portrait = ""
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                2 -> id = reader.varint(); 3 -> name = reader.string(); 4 -> display = reader.string(); 5 -> portrait = normalizeMediaUrl(reader.string())
                else -> reader.skip(tag.wireType)
            }
        }
        return User(id, name, display, portrait)
    }

    private fun decodeThread(reader: ProtoReader, users: Map<Long, User>, defaultForum: String): Pair<ThreadSummary, Boolean> {
        var id = 0L; var title = ""; var summary = ""; var replies = 0; var views = 0; var author = User()
        var authorId = 0L; var forum = defaultForum; var created = 0L; var top = false; var good = false; var ad = false
        val media = mutableListOf<Media>()
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                1, 2 -> id = reader.varint(); 3 -> title = reader.string(); 4 -> replies = reader.varint().toInt()
                5 -> views = reader.varint().toInt(); 9 -> top = reader.varint() != 0L; 10 -> good = reader.varint() != 0L
                18 -> author = decodeUser(reader.message())
                21 -> summary += decodeAbstract(reader.message())
                22 -> media += decodeMedia(reader.message())
                28 -> forum = reader.string(); 45 -> created = reader.varint(); 56 -> authorId = reader.varint()
                59 -> ad = reader.varint() != 0L
                79 -> decodeVideo(reader.message()).takeIf { it.url.isNotEmpty() }?.let(media::add)
                else -> reader.skip(tag.wireType)
            }
        }
        if (authorId > 0) author = users[authorId] ?: author.copy(id = authorId)
        return ThreadSummary(id, title, summary, author, forum, replies, views, created, media, top, good) to ad
    }

    private fun decodeAbstract(reader: ProtoReader): String {
        var text = ""
        while (!reader.isEnd()) { val tag = reader.tag(); if (tag.field == 2) text += reader.string() else reader.skip(tag.wireType) }
        return text
    }

    internal fun decodeMedia(reader: ProtoReader): Media {
        var type = MediaType.IMAGE; var small = ""; var big = ""; var source = ""; var original = ""; var width = 0; var height = 0
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                1 -> type = if (reader.varint() == 1L) MediaType.VIDEO else MediaType.IMAGE
                2 -> small = reader.string(); 3 -> big = reader.string(); 8 -> source = reader.string()
                10 -> width = reader.varint().toInt(); 11 -> height = reader.varint().toInt(); 15 -> original = reader.string()
                else -> reader.skip(tag.wireType)
            }
        }
        val bestCandidate = original.ifBlank { big.ifBlank { source.ifBlank { small } } }
        val thumbCandidate = small.ifBlank { bestCandidate }
        return Media(
            toOriginalImageUrl(bestCandidate),
            toOriginalImageUrl(thumbCandidate),
            width,
            height,
            type
        )
    }

    fun normalizeMediaUrl(url: String): String {
        if (url.startsWith("//")) {
            return "https:$url"
        }
        if (url.startsWith("http://", ignoreCase = true)) {
            return "https://" + url.substring(7)
        }
        return url
    }

    /**
     * 将百度贴吧缩略图/CDN 大图链接转换为官方未压缩原图标准路径
     * 贴吧原图统一分发节点：https://imgsrc.baidu.com/forum/pic/item/<pic_id.ext>
     */
    fun toOriginalImageUrl(url: String): String {
        if (url.isBlank()) return url
        val safe = normalizeMediaUrl(url)
        val isBaidu = safe.contains("baidu.com", ignoreCase = true) || safe.contains("bdstatic.com", ignoreCase = true)
        if (!isBaidu) return safe

        // 若已经是贴吧原图标准路径且为稳定分发节点，直接返回
        if (safe.contains("imgsrc.baidu.com/forum/pic/item/", ignoreCase = true)) {
            return safe
        }

        // 仅转换论坛帖子图片（带 /forum/ 或长哈希图片 ID），避免误伤头像与静态图标
        val isForumImage = safe.contains("/forum/", ignoreCase = true)
        val lastSlash = safe.lastIndexOf('/')
        if (lastSlash != -1) {
            val fileName = safe.substring(lastSlash + 1).substringBefore('?')
            val isPicFileName = fileName.matches(Regex("""[a-zA-Z0-9_-]+\.(?:jpg|jpeg|png|gif|webp|bmp)""", RegexOption.IGNORE_CASE))
            if (isPicFileName && (isForumImage || fileName.length >= 24)) {
                return "https://imgsrc.baidu.com/forum/pic/item/$fileName"
            }
        }
        return safe
    }

    private fun decodeVideo(reader: ProtoReader): Media {
        var cover = ""; var width = 0; var height = 0
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) { 4 -> width = reader.varint().toInt(); 5 -> height = reader.varint().toInt(); 6 -> cover = reader.string(); else -> reader.skip(tag.wireType) }
        }
        val safeCover = normalizeMediaUrl(cover)
        return Media(safeCover, safeCover, width, height, MediaType.VIDEO)
    }

    private data class Content(
        val text: String,
        val media: Media?,
        val videoCover: String,
        val emoji: Emoji? = null
    )

    /**
     * 表情内联占位标记：正文里单个 BMP 私用区字符。
     *
     * 表情块是独立的内容块，正文由多个块拼接而成，因此在块内留下占位标记，
     * 渲染时按出现顺序换回表情图，才能保住文字与表情的原始前后关系。
     * 私用区字符不会被正常文本命中，且是单个 UTF-16 单元，不会在分块时被拆断。
     */
    const val EMOJI_TOKEN = '\uE000'

    /** 表情图 CDN 根地址（真机探针确认 protobuf 内不含图片地址，由文件名拼接） */
    private const val EMOJI_CDN = "https://tb2.bdstatic.com/tb/editor/images/client/"

    /** 表情文件名白名单：字母数字下划线，长度受限，杜绝异常数据拼出任意地址 */
    private val emojiNamePattern = Regex("""^[A-Za-z0-9_]{1,64}$""")

    /**
     * 由表情文件名构造结构化表情。
     *
     * 真机 `TiebaEmoji` 探针确认：type=2 内容块的 text 就是表情文件名（无 .png 后缀，
     * 形如 image_emoticon27；旧表情无数字后缀，即 image_emoticon）；中文名在 field 11；
     * link/cover/small/big/original 全部为空，图片地址必须自行拼接。
     */
    fun emojiFromPiece(name: String, label: String): Emoji? {
        val safeName = name.trim()
        if (!emojiNamePattern.matches(safeName)) return null
        return Emoji(
            name = safeName,
            label = label.trim().ifBlank { safeName },
            url = "$EMOJI_CDN$safeName.png"
        )
    }

    private fun decodeContent(reader: ProtoReader): Content {
        var type = 0L; var text = ""; var link = ""; var cover = ""; var small = ""; var big = ""; var original = ""; var size = ""
        var emojiLabel = ""
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                1 -> type = reader.varint(); 2 -> text = reader.string(); 3 -> link = reader.string(); 4 -> cover = reader.string()
                5 -> size = reader.string(); 8 -> small = reader.string(); 9 -> big = reader.string(); 25 -> original = reader.string()
                // field 11 = 表情中文名（探针实证）；必须单独取用，不能混入 text——
                // 部分楼层的 text 与中文名完全一致，追加会导致正文重复一遍表情名
                11 -> emojiLabel = reader.string()
                else -> reader.skip(tag.wireType)
            }
        }
        val dimensions = size.split(',').mapNotNull(String::toIntOrNull)
        val width = dimensions.getOrElse(0) { 0 }; val height = dimensions.getOrElse(1) { 0 }
        return when (type) {
            3L, 20L -> {
                val candidate = original.ifBlank { big.ifBlank { small } }
                Content("", Media(toOriginalImageUrl(candidate), toOriginalImageUrl(small.ifBlank { candidate }), width, height), "")
            }
            5L -> Content("暂不支持手表播放", null, normalizeMediaUrl(cover))
            // 表情块：正文位置插入占位标记，正文之外单独携带表情数据供内联渲染
            2L, 11L -> {
                val emoji = emojiFromPiece(text, emojiLabel)
                if (emoji == null) Content(if (text.isBlank()) "" else "[表情]", null, "")
                else Content(EMOJI_TOKEN.toString(), null, "", emoji)
            }
            else -> Content(text.ifBlank { link }, null, "")
        }
    }

    private fun decodePost(reader: ProtoReader, users: Map<Long, User>, tid: Long): Post {
        var id = 0L; var floor = 0; var created = 0L; var authorId = 0L; var replies = 0; var videoCover = ""
        val text = StringBuilder(); val media = mutableListOf<Media>(); val subPosts = mutableListOf<SubPost>()
        val emojis = mutableListOf<Emoji>()
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                1 -> id = reader.varint(); 3 -> floor = reader.varint().toInt(); 4 -> created = reader.varint()
                5 -> decodeContent(reader.message()).also {
                    text.append(it.text); it.media?.let(media::add)
                    it.emoji?.let(emojis::add)
                    if (it.videoCover.isNotEmpty()) videoCover = it.videoCover
                }
                13 -> replies = reader.varint().toInt()
                15 -> {
                    val wrapper = reader.message()
                    while (!wrapper.isEnd()) { val st = wrapper.tag(); if (st.field == 2) subPosts += decodeSubPost(wrapper.message(), tid, id, users) else wrapper.skip(st.wireType) }
                }
                19 -> authorId = reader.varint()
                29 -> decodeVideo(reader.message()).also { if (it.url.isNotEmpty()) videoCover = it.url }
                else -> reader.skip(tag.wireType)
            }
        }
        return Post(id, tid, users[authorId] ?: User(id = authorId), text.toString(), floor, created, replies, media, subPosts, videoCover, emojis)
    }

    private fun decodeSubPost(reader: ProtoReader, tid: Long, pid: Long, users: Map<Long, User>): SubPost {
        var id = 0L; var authorId = 0L; var author = User(); var floor = 0; var created = 0L; val text = StringBuilder()
        val emojis = mutableListOf<Emoji>()
        while (!reader.isEnd()) {
            val tag = reader.tag()
            when (tag.field) {
                1 -> id = reader.varint()
                2 -> decodeContent(reader.message()).also { text.append(it.text); it.emoji?.let(emojis::add) }
                3 -> created = reader.varint()
                4 -> authorId = reader.varint(); 6 -> floor = reader.varint().toInt(); 7 -> author = decodeUser(reader.message())
                else -> reader.skip(tag.wireType)
            }
        }
        if (authorId > 0) author = users[authorId] ?: author.copy(id = authorId)
        return SubPost(id, pid, tid, author, text.toString(), floor, created, emojis)
    }
}
