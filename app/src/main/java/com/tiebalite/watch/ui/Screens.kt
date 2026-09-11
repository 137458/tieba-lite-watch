package com.tiebalite.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import com.tiebalite.watch.haptics.CrownEventRouter
import com.tiebalite.watch.haptics.RotaryHapticManager
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.tiebalite.watch.LoadState
import com.tiebalite.watch.MainViewModel
import com.tiebalite.watch.model.*

@Composable
fun HomeScreen(vm: MainViewModel, onForums: () -> Unit, onSettings: () -> Unit, onThread: (Long) -> Unit, onImage: (String) -> Unit) {
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val state by vm.home.collectAsStateWithLifecycle()
    LaunchedEffect(credentials.bduss, credentials.stoken) { if (credentials.bduss.isNotBlank()) vm.loadHome() }
    val threads = remember(state) { validItems((state as? LoadState.Ready)?.value.orEmpty()) { it.id } }
    RotaryScalingLazyColumn {
        item("title") { PageTitle("贴吧轻腕", "腕上阅读 · 为你推荐") }
        item("navigation") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactChip(onClick = onForums, label = { Text("关注吧") }, modifier = Modifier.weight(1f))
                CompactChip(onClick = onSettings, label = { Text("设置") }, modifier = Modifier.weight(1f))
            }
        }
        if (credentials.bduss.isBlank()) {
            item("login") { ReadingNote("把喜欢的贴吧戴在腕上。\n连接同一 Wi-Fi，在设置中导入 BDUSS 后开始阅读。") }
            item("setup") { ActionChip("连接账号", onSettings) }
        } else {
            loadStatus(state) { vm.loadHome(true) }
            if (state is LoadState.Ready && threads.isEmpty()) item("empty") { ReadingNote("暂无推荐内容") }
            items(threads, key = { "thread:${it.id}" }) { ThreadCard(it, { onThread(it.id) }, onImage) }
            if (state is LoadState.Ready) item("refresh") { ActionChip("换一批推荐", { vm.loadHome(true) }) }
        }
    }
}

@Composable
fun ForumsScreen(vm: MainViewModel, onForum: (String) -> Unit) {
    val state by vm.forums.collectAsStateWithLifecycle()
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    LaunchedEffect(credentials.bduss, credentials.stoken) { vm.loadForums() }
    val forums = remember(state) { (state as? LoadState.Ready)?.value.orEmpty().filter { it.name.isNotBlank() }.distinctBy { it.name } }
    RotaryScalingLazyColumn {
        item("title") { PageTitle("关注的贴吧", "我的社区") }
        item("sign") { ActionChip("一键签到", vm::signAll) }
        loadStatus(state) { vm.loadForums(true) }
        if (state is LoadState.Ready && forums.isEmpty()) item("empty") { ReadingNote("还没有关注的贴吧") }
        items(forums, key = { "forum:${it.name}" }) { forum -> ActionChip("${forum.name}吧", { onForum(forum.name) }, "Lv.${forum.level} · ${if (forum.isSigned) "今日已签到" else "未签到"}") }
        if (state is LoadState.Ready) item("refresh") { ActionChip("刷新列表", { vm.loadForums(true) }) }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val running by vm.serverRunning.collectAsStateWithLifecycle()
    val address by vm.serverAddress.collectAsStateWithLifecycle()
    val error by vm.serverError.collectAsStateWithLifecycle()
    val fontSize by vm.fontSize.collectAsStateWithLifecycle()
    RotaryScalingLazyColumn {
        item("title") { PageTitle("连接与设置", if (credentials.bduss.isBlank()) "尚未连接账号" else "账号凭证已保存") }
        item("font") {
            ActionChip("阅读字号 · ${fontSize}sp", {
                val next = when (fontSize) {
                    14 -> 16
                    16 -> 18
                    else -> 14
                }
                vm.setFontSize(next)
            }, "点击切换 14 / 16 / 18sp")
        }
        item("intro") { ReadingNote("01  手表与手机连接同一 Wi-Fi\n02  开启配网，浏览器输入地址\n03  提交 BDUSS，回到首页阅读") }
        item("toggle") { ActionChip(if (running) "关闭配网服务" else "开启局域网配网", { vm.toggleServer() }) }
        if (running) item("address") { PageTitle(address.removePrefix("http://"), "浏览器访问 · HTTP") }
        error?.let { item("error") { ReadingNote(it) } }
        if (credentials.bduss.isNotBlank()) {
            item("verify") { ActionChip("验证账号", { vm.verifyLogin() }) }
            item("clear") { ActionChip("清除登录凭证", { vm.clearCredentials() }) }
        }
        item("privacy") { ReadingNote("BDUSS 等同登录凭证。仅在可信 Wi-Fi 上短暂开启配网，提交后关闭；请勿分享地址或凭证。") }
    }
}

@Composable
fun ForumScreen(vm: MainViewModel, name: String, onThread: (Long) -> Unit, onImage: (String) -> Unit) {
    val flow = remember(vm, name) { vm.forumState(name) }
    val state by flow.collectAsStateWithLifecycle()
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val scope = rememberCoroutineScope()
    LaunchedEffect(name, credentials.bduss, credentials.stoken) { vm.loadForum(name) }
    val page = (state as? LoadState.Ready)?.value
    val threads = remember(page) { validItems(page?.threads.orEmpty()) { it.id } }
    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle("${name}吧", "社区 · 最新话题") }
        loadStatus(state) { vm.loadForum(name, true) }
        page?.let { item("count") { ReadingNote("${it.forum.memberCount} 位吧友 · ${it.forum.threadCount} 个主题") } }
        if (page != null && threads.isEmpty()) item("empty") { ReadingNote("这里还没有帖子") }
        items(threads, key = { "thread:${it.id}" }) { ThreadCard(it, { onThread(it.id) }, onImage) }
        if (page != null) {
            item("loadMore") {
                LoadMoreChip(page.hasMore, (state as? LoadState.Ready)?.refreshing == true) {
                    vm.loadForum(name, refresh = false, append = true)
                }
            }
            item("refresh") { ActionChip("刷新帖子", { vm.loadForum(name, true) }) }
            item("backToTop") { BackToTopChip { scope.launch { listState.animateScrollToItem(0) } } }
        }
    }
}

private data class ReadablePost(val post: Post, val blocks: List<String>)
private data class ReadableReply(val post: SubPost, val blocks: List<String>)

@Composable
fun ThreadScreen(vm: MainViewModel, tid: Long, onFloor: (Long) -> Unit, onImage: (String) -> Unit) {
    val flow = remember(vm, tid) { vm.threadState(tid) }
    val state by flow.collectAsStateWithLifecycle()
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val fontSize by vm.fontSize.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val scope = rememberCoroutineScope()
    LaunchedEffect(tid, credentials.bduss, credentials.stoken) { vm.loadThread(tid) }
    val page = (state as? LoadState.Ready)?.value
    val posts = remember(page) { validItems(page?.posts.orEmpty()) { it.id }.map { ReadablePost(it, readingBlocks(it.content)) } }
    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle(page?.title?.ifBlank { "帖子详情" } ?: "帖子详情", page?.forum?.name?.let { "${it}吧 · 正文" }) }
        loadStatus(state) { vm.loadThread(tid, true) }
        if (page != null && posts.isEmpty()) item("empty") { ReadingNote("暂无楼层内容") }
        posts.forEach { (post, blocks) ->
            item("post:${post.id}:author") { AuthorLine("${post.floor} 楼", post.author.label) }
            blocks.forEachIndexed { index, text -> item("post:${post.id}:text:$index") { BodyText(text, fontSize) } }
            val media = post.media.firstOrNull() ?: post.videoCover.takeIf { it.isNotBlank() }?.let { Media(it, type = MediaType.VIDEO) }
            if (media != null) item("post:${post.id}:media") { WatchImage(media, onImage) }
            if (blocks.isEmpty() && media == null) item("post:${post.id}:empty") { ReadingNote("此楼暂无可显示内容") }
            if (post.replyCount > 0 || post.subPosts.isNotEmpty()) item("post:${post.id}:replies") {
                ActionChip("查看楼中楼", { onFloor(post.id) }, "${maxOf(post.replyCount, post.subPosts.size)} 条回复")
            }
            item("post:${post.id}:divider") { Box(Modifier.fillMaxWidth(0.8f).height(1.dp).background(Color(0xFF232A34))) }
        }
        if (page != null) {
            item("loadMore") {
                LoadMoreChip(page.hasMore, (state as? LoadState.Ready)?.refreshing == true) {
                    vm.loadThread(tid, refresh = false, append = true)
                }
            }
            item("refresh") { ActionChip("刷新楼层", { vm.loadThread(tid, true) }) }
            item("backToTop") { BackToTopChip { scope.launch { listState.animateScrollToItem(0) } } }
        }
    }
}

@Composable
fun FloorScreen(vm: MainViewModel, tid: Long, pid: Long) {
    val flow = remember(vm, tid, pid) { vm.floorState(tid, pid) }
    val state by flow.collectAsStateWithLifecycle()
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val fontSize by vm.fontSize.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val scope = rememberCoroutineScope()
    LaunchedEffect(tid, pid, credentials.bduss, credentials.stoken) { vm.loadFloor(tid, pid) }
    val page = (state as? LoadState.Ready)?.value
    val replies = remember(page) { validItems(page?.posts.orEmpty()) { it.id }.map { ReadableReply(it, readingBlocks(it.content)) } }
    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle("楼中楼", "继续对话") }
        loadStatus(state) { vm.loadFloor(tid, pid, true) }
        if (page != null && replies.isEmpty()) item("empty") { ReadingNote("还没有回复") }
        replies.forEach { (post, blocks) ->
            item("reply:${post.id}:author") { AuthorLine("回复", post.author.label) }
            blocks.forEachIndexed { index, text -> item("reply:${post.id}:text:$index") { BodyText(text, fontSize) } }
            item("reply:${post.id}:divider") { Box(Modifier.fillMaxWidth(0.8f).height(1.dp).background(Color(0xFF232A34))) }
        }
        if (page != null) {
            item("loadMore") {
                LoadMoreChip(page.hasMore, (state as? LoadState.Ready)?.refreshing == true) {
                    vm.loadFloor(tid, pid, refresh = false, append = true)
                }
            }
            item("refresh") { ActionChip("刷新回复", { vm.loadFloor(tid, pid, true) }) }
            item("backToTop") { BackToTopChip { scope.launch { listState.animateScrollToItem(0) } } }
        }
    }
}

private fun <T> ScalingLazyListScope.loadStatus(state: LoadState<T>, retry: () -> Unit) {
    when (state) {
        LoadState.Loading -> item("loading") { LoadingItem() }
        is LoadState.Failed -> item("error") { ErrorItem(state.message, retry) }
        is LoadState.Ready -> {
            if (state.refreshing) item("refreshing") { ReadingNote("正在更新，仍可继续阅读") }
            state.refreshError?.let { message -> item("refreshError") { ErrorItem("更新未完成：$message", retry) } }
        }
    }
}

@Composable
private fun AuthorLine(label: String, author: String) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = ReadingMuted, fontSize = 11.sp)
        Text(author, color = MaterialTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun BodyText(text: String, fontSize: Int = 16) {
    val lineHeight = (fontSize * 1.55f).sp
    Text(text, modifier = Modifier.fillMaxWidth(), fontSize = fontSize.sp, lineHeight = lineHeight, color = Color(0xFFE8EBEF))
}

@Composable
fun ImageViewerScreen(vm: MainViewModel) {
    val url by vm.imageUrl.collectAsStateWithLifecycle()
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offsetX by remember(url) { mutableFloatStateOf(0f) }
    var offsetY by remember(url) { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focusRequester = remember { FocusRequester() }
    val ownerToken = remember { Any() }
    val request = remember(url, context) { ImageRequest.Builder(context).data(url).size(466, 466).crossfade(false).build() }

    DisposableEffect(lifecycle, ownerToken, view, focusRequester) {
        fun handleCrownZoom(pixels: Float): Boolean {
            if (abs(pixels) < 0.01f) return false
            val oldScale = scale
            val zoomDelta = (pixels / 160f)
            val newScale = (scale + zoomDelta).coerceIn(1f, 4f)
            if (newScale != oldScale) {
                scale = newScale
                if (newScale <= 1f) {
                    offsetX = 0f
                    offsetY = 0f
                }
                RotaryHapticManager.tick(context, view)
                if (newScale == 1f || newScale == 4f) {
                    RotaryHapticManager.boundary(context, view)
                }
                return true
            }
            return false
        }

        val resumeRoute = {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && view.hasWindowFocus()) {
                CrownEventRouter.register(ownerToken, ::handleCrownZoom, { })
                runCatching { focusRequester.requestFocus() }
            }
        }
        val clearRoute = {
            CrownEventRouter.unregister(ownerToken)
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumeRoute()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> clearRoute()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        resumeRoute()
        onDispose {
            lifecycle.removeObserver(observer)
            clearRoute()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onRotaryScrollEvent {
                CrownEventRouter.dispatchTo(ownerToken, it.verticalScrollPixels)
            }
            .pointerInput(url) {
                detectTapGestures(onDoubleTap = { scale = 1f; offsetX = 0f; offsetY = 0f })
            }
            .pointerInput(url) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val edgeReturn = down.position.x < size.width * 0.12f
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // Leave unzoomed single-finger and left-edge gestures to swipe-dismiss navigation.
                        if (event.changes.none { it.isConsumed } && (fingers >= 2 || (scale > 1f && !edgeReturn))) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 4f)
                            val pan = event.calculatePan()
                            val maxX = size.width * (scale - 1f) / 2f
                            val maxY = size.height * (scale - 1f) / 2f
                            offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = request,
            contentDescription = "全屏图片，表冠或双指缩放，双击复位",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale; translationX = offsetX; translationY = offsetY
            }
        )
    }
}
