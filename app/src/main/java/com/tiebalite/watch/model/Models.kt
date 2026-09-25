package com.tiebalite.watch.model

data class User(
    val id: Long = 0,
    val name: String = "",
    val displayName: String = "",
    val portrait: String = "",
) {
    val label: String get() = displayName.ifBlank { name.ifBlank { id.toString() } }
}

enum class MediaType { IMAGE, VIDEO }

data class Media(
    val url: String,
    val thumbnail: String = url,
    val width: Int = 0,
    val height: Int = 0,
    val type: MediaType = MediaType.IMAGE,
)

/**
 * 贴吧表情（正文内联表情图）
 *
 * 字段布局由真机 `TiebaEmoji` 探针确认：type=2 内容块的 text 即表情文件名（无 .png 后缀，
 * 形如 image_emoticon27，旧表情无数字后缀），中文名在 field 11，protobuf 内所有 CDN 字段均为空，
 * 因此图片地址由文件名自行拼接。
 *
 * @param name 表情文件名，同时用作内联渲染的占位标记
 * @param label 中文名（如 狂汗 / 呵呵），缺失时回退为 name
 * @param url 表情图 CDN 地址
 */
data class Emoji(
    val name: String,
    val label: String = name,
    val url: String = "",
)

data class Forum(
    val id: Long = 0,
    val name: String = "",
    val avatar: String = "",
    val memberCount: Int = 0,
    val threadCount: Int = 0,
    val level: Int = 0,
    val isSigned: Boolean = false,
)

data class ThreadSummary(
    val id: Long = 0,
    val title: String = "",
    val summary: String = "",
    val author: User = User(),
    val forumName: String = "",
    val replyCount: Int = 0,
    val viewCount: Int = 0,
    val createdAt: Long = 0,
    val media: List<Media> = emptyList(),
    val isTop: Boolean = false,
    val isGood: Boolean = false,
)

data class SubPost(
    val id: Long = 0,
    val parentPostId: Long = 0,
    val threadId: Long = 0,
    val author: User = User(),
    val content: String = "",
    val floor: Int = 0,
    val createdAt: Long = 0,
    val emojis: List<Emoji> = emptyList(),
)

data class Post(
    val id: Long = 0,
    val threadId: Long = 0,
    val author: User = User(),
    val content: String = "",
    val floor: Int = 0,
    val createdAt: Long = 0,
    val replyCount: Int = 0,
    val media: List<Media> = emptyList(),
    val subPosts: List<SubPost> = emptyList(),
    val videoCover: String = "",
    val emojis: List<Emoji> = emptyList(),
)

data class ForumPage(val forum: Forum = Forum(), val threads: List<ThreadSummary> = emptyList(), val hasMore: Boolean = false, val currentPage: Int = 1)
data class ThreadPage(val title: String = "", val forum: Forum = Forum(), val posts: List<Post> = emptyList(), val hasMore: Boolean = false, val currentPage: Int = 1)
data class FloorPage(val posts: List<SubPost> = emptyList(), val hasMore: Boolean = false, val currentPage: Int = 1)
data class LoginResult(val user: User, val tbs: String)
data class SignAllResult(val total: Int, val succeeded: Int, val failed: Int)
