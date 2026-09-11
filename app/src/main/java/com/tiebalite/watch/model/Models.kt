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
)

data class ForumPage(val forum: Forum = Forum(), val threads: List<ThreadSummary> = emptyList(), val hasMore: Boolean = false, val currentPage: Int = 1)
data class ThreadPage(val title: String = "", val forum: Forum = Forum(), val posts: List<Post> = emptyList(), val hasMore: Boolean = false, val currentPage: Int = 1)
data class FloorPage(val posts: List<SubPost> = emptyList(), val hasMore: Boolean = false, val currentPage: Int = 1)
data class LoginResult(val user: User, val tbs: String)
data class SignAllResult(val total: Int, val succeeded: Int, val failed: Int)
