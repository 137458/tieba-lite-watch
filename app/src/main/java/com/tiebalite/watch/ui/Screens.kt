package com.tiebalite.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tiebalite.watch.LoadState
import com.tiebalite.watch.MainViewModel
import com.tiebalite.watch.haptics.CrownScrollHelper
import com.tiebalite.watch.haptics.RotaryHapticManager
import com.tiebalite.watch.model.*
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onForums: () -> Unit,
    onSettings: () -> Unit,
    onThread: (Long) -> Unit,
    onImage: (String) -> Unit
) {
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val state by vm.home.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val scope = rememberCoroutineScope()

    LaunchedEffect(credentials.bduss, credentials.stoken) {
        if (credentials.bduss.isNotBlank()) vm.loadHome()
    }
    val threads = remember(state) { validItems((state as? LoadState.Ready)?.value.orEmpty()) { it.id } }
    val isLoggedIn = credentials.bduss.isNotBlank()
    val isRefreshing = (state as? LoadState.Ready)?.refreshing == true

    // 智能触底检测：滑动接近末尾自动流式加载更多推荐帖子
    LaunchedEffect(listState, isLoggedIn, threads.size) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 3 && last >= total - 2
        }.collect { nearEnd ->
            if (nearEnd && isLoggedIn && (state is LoadState.Ready) && !(state as LoadState.Ready).refreshing) {
                vm.loadHome(refresh = false, append = true)
            }
        }
    }

    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle("贴吧轻腕", "腕上阅读 · 为你推荐") }
        item("navigation") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 关注吧快捷胶囊
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF171920))
                        .border(0.8.dp, Color(0xFF282C37), RoundedCornerShape(14.dp))
                        .clickable(onClick = onForums),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(RoundedCornerShape(2.5.dp))
                                .background(Color(0xFF68A9FF))
                        )
                        Text("关注吧", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE2E6EE))
                    }
                }

                // 设置快捷胶囊（带账号状态指示点）
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF171920))
                        .border(0.8.dp, Color(0xFF282C37), RoundedCornerShape(14.dp))
                        .clickable(onClick = onSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(RoundedCornerShape(2.5.dp))
                                .background(if (isLoggedIn) Color(0xFF5CE1B9) else Color(0xFFFFB84D))
                        )
                        Text("设置", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE2E6EE))
                    }
                }
            }
        }

        if (!isLoggedIn) {
            item("onboarding") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF13151B))
                        .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("开启腕上贴吧", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF0F3F8))
                    Text(
                        "把喜欢的贴吧戴在手腕上。连接同一 Wi-Fi，在设置中开启局域网配网导入 BDUSS 凭证。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = ReadingMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(2.dp))
                    ActionChip("连接账号", onSettings)
                }
            }
        } else {
            loadStatus(state) { vm.loadHome(refresh = true) }
            if (state is LoadState.Ready && threads.isEmpty()) {
                item("empty") { ReadingNote("暂无推荐内容") }
            }
            items(threads, key = { "thread:${it.id}" }) { ThreadCard(it, { onThread(it.id) }, onImage) }
            if (state is LoadState.Ready && threads.isNotEmpty()) {
                item("loadMore") {
                    LoadMoreChip(
                        hasMore = true,
                        refreshing = isRefreshing,
                        onLoadMore = { vm.loadHome(refresh = false, append = true) }
                    )
                }
                item("refresh") { ActionChip("换一批推荐", { vm.loadHome(refresh = true) }) }
                item("backToTop") { BackToTopChip { scope.launch { listState.animateScrollToItem(0) } } }
            }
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
    val crownInverted by vm.crownInverted.collectAsStateWithLifecycle()
    val isLoggedIn = credentials.bduss.isNotBlank()

    RotaryScalingLazyColumn {
        item("title") { PageTitle("设置", if (isLoggedIn) "账号已连接" else "未连接账号") }

        // 账号状态卡片
        item("account") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF13151B))
                    .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(RoundedCornerShape(3.5.dp))
                            .background(if (isLoggedIn) Color(0xFF5CE1B9) else Color(0xFFFFB84D))
                    )
                    Text(
                        text = if (isLoggedIn) "账号状态 · 已连接" else "账号状态 · 未登录",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF0F3F8)
                    )
                }
                Text(
                    text = if (isLoggedIn) "凭证有效，可浏览推荐与关注吧" else "请在同一 Wi-Fi 下通过局域网配网导入凭证",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = ReadingMuted
                )
                if (isLoggedIn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1E222D))
                                .border(0.8.dp, Color(0xFF2A3448), RoundedCornerShape(10.dp))
                                .clickable { vm.verifyLogin() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("验证登录", fontSize = 11.5.sp, color = Color(0xFF8EBFFF), fontWeight = FontWeight.Medium)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF26181B))
                                .border(0.8.dp, Color(0xFF48252C), RoundedCornerShape(10.dp))
                                .clickable { vm.clearCredentials() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("退出登录", fontSize = 11.5.sp, color = Color(0xFFFF8E8E), fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // 正文字号分段选择器
        item("fontSize") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF13151B))
                    .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(16.dp))
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("正文字号", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFD4D9E2))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(14 to "小 14", 16 to "中 16", 18 to "大 18").forEach { (size, label) ->
                        val selected = fontSize == size
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Color(0xFF1B2940) else Color(0xFF171920))
                                .border(
                                    0.8.dp,
                                    if (selected) Color(0xFF4B8AE6) else Color(0xFF282C37),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { vm.setFontSize(size) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) Color(0xFF8EBFFF) else Color(0xFF9EA6B4)
                            )
                        }
                    }
                }
            }
        }

        // 表冠转动方向卡片
        item("crownDirection") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF13151B))
                    .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(16.dp))
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("表冠转动方向", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFD4D9E2))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(false to "自然方向", true to "反向滚动").forEach { (inverted, label) ->
                        val selected = crownInverted == inverted
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Color(0xFF1B2940) else Color(0xFF171920))
                                .border(
                                    0.8.dp,
                                    if (selected) Color(0xFF4B8AE6) else Color(0xFF282C37),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    vm.setCrownInverted(inverted)
                                    RotaryHapticManager.performScrollTick(null, null)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) Color(0xFF8EBFFF) else Color(0xFF9EA6B4)
                            )
                        }
                    }
                }
                Text(
                    text = if (!crownInverted) "自然：顺时针向下浏览 / 逆时针向上回退" else "反向：顺时针向上回退 / 逆时针向下浏览",
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    color = ReadingMuted
                )
            }
        }

        // 配网服务卡片
        item("server") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF13151B))
                    .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(16.dp))
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("局域网配网", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF0F3F8))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (running) Color(0xFF173026) else Color(0xFF21242C))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (running) "运行中" else "未开启",
                            fontSize = 10.sp,
                            color = if (running) Color(0xFF5CE1B9) else Color(0xFF808896),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Text(
                    text = if (running) "使用手机或电脑浏览器访问：" else "同 Wi-Fi 下手机打开浏览器即可直接导入 BDUSS 凭证。",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = ReadingMuted
                )
                if (running && address.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF182232))
                            .border(0.8.dp, Color(0xFF2C4468), RoundedCornerShape(8.dp))
                            .padding(vertical = 7.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = address.removePrefix("http://"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF68A9FF)
                        )
                    }
                }
                ActionChip(
                    label = if (running) "关闭配网服务" else "开启配网服务",
                    onClick = { vm.toggleServer() }
                )
            }
        }

        error?.let { item("error") { ReadingNote(it) } }
        item("privacy") {
            ReadingNote("BDUSS 为登录凭据。仅在私有 Wi-Fi 导入，完成后建议关闭配网。")
        }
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
    val posts = remember(page) { validItems(page?.posts.orEmpty()) { it.id } }

    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle(page?.title?.ifBlank { "帖子详情" } ?: "帖子详情", page?.forum?.name?.let { "${it}吧 · 正文" }) }
        loadStatus(state) { vm.loadThread(tid, true) }
        if (page != null && posts.isEmpty()) item("empty") { ReadingNote("暂无楼层内容") }

        items(posts, key = { "post:${it.id}" }) { post ->
            PostCard(post = post, fontSize = fontSize, onFloor = onFloor, onImage = onImage)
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
    val replies = remember(page) { validItems(page?.posts.orEmpty()) { it.id } }

    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle("楼中楼", "继续对话") }
        loadStatus(state) { vm.loadFloor(tid, pid, true) }
        if (page != null && replies.isEmpty()) item("empty") { ReadingNote("还没有回复") }

        items(replies, key = { "reply:${it.id}" }) { post ->
            SubPostCard(post = post, fontSize = fontSize)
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

@Composable
private fun PostCard(
    post: Post,
    fontSize: Int,
    onFloor: (Long) -> Unit,
    onImage: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF13151B))
            .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 楼层头部：楼主标识与作者信息
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (post.floor == 1) Color(0xFF1E283C) else Color(0xFF1B1E28))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = when (post.floor) {
                        1 -> "楼主"
                        0 -> "回复"
                        else -> "${post.floor} 楼"
                    },
                    fontSize = 11.sp,
                    fontWeight = if (post.floor == 1) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (post.floor == 1) Color(0xFF68A9FF) else Color(0xFF9098A6)
                )
            }
            Text(
                text = post.author.label,
                color = Color(0xFFD4D9E2),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        // 正文内容：自然连贯文本流排版，行高 1.55 倍，杜绝生硬截断
        if (post.content.isNotBlank()) {
            val lineHeight = (fontSize * 1.55f).sp
            Text(
                text = post.content.trim(),
                fontSize = fontSize.sp,
                lineHeight = lineHeight,
                color = Color(0xFFECEFF4),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 媒体内容
        val media = post.media.firstOrNull() ?: post.videoCover.takeIf { it.isNotBlank() }?.let { Media(it, type = MediaType.VIDEO) }
        if (media != null) {
            WatchImage(media, onImage)
        }

        if (post.content.isBlank() && media == null) {
            ReadingNote("此楼暂无可显示内容")
        }

        // 楼中楼回复入口胶囊
        if (post.replyCount > 0 || post.subPosts.isNotEmpty()) {
            val replyCount = maxOf(post.replyCount, post.subPosts.size)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF181C26))
                    .border(0.6.dp, Color(0xFF283042), RoundedCornerShape(10.dp))
                    .clickable { onFloor(post.id) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "查看 $replyCount 条楼中楼回复 →",
                    fontSize = 11.5.sp,
                    color = Color(0xFF68A9FF),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun SubPostCard(
    post: SubPost,
    fontSize: Int
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF13151B))
            .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF1B1E28))
                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = "回复",
                    fontSize = 10.5.sp,
                    color = Color(0xFF9098A6)
                )
            }
            Text(
                text = post.author.label,
                color = Color(0xFFD4D9E2),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (post.content.isNotBlank()) {
            val lineHeight = (fontSize * 1.50f).sp
            Text(
                text = post.content.trim(),
                fontSize = fontSize.sp,
                lineHeight = lineHeight,
                color = Color(0xFFECEFF4),
                modifier = Modifier.fillMaxWidth()
            )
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
fun ImageViewerScreen(vm: MainViewModel, onBack: () -> Unit = {}) {
    val url by vm.imageUrl.collectAsStateWithLifecycle()
    val originalUrl = remember(url) { com.tiebalite.watch.proto.TiebaProto.toOriginalImageUrl(url) }
    var scale by remember(originalUrl) { mutableFloatStateOf(1f) }
    var offsetX by remember(originalUrl) { mutableFloatStateOf(0f) }
    var offsetY by remember(originalUrl) { mutableFloatStateOf(0f) }
    var isLoading by remember(originalUrl) { mutableStateOf(true) }
    var accumulatedZoomDelta by remember(originalUrl) { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val view = LocalView.current
    val isActiveScreen = LocalIsActiveScreen.current
    val crownInverted = LocalCrownInverted.current
    val focusRequester = remember { FocusRequester() }
    val request = remember(originalUrl, context) {
        ImageRequest.Builder(context)
            .data(originalUrl)
            .size(1280, 1280)
            .allowRgb565(true)
            .crossfade(false)
            .listener(
                onStart = { isLoading = true },
                onSuccess = { _, _ -> isLoading = false },
                onError = { _, _ -> isLoading = false }
            )
            .build()
    }

    LaunchedEffect(isActiveScreen) {
        if (isActiveScreen) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {}
        }
    }

    // 绑定物理表冠总线：旋转即时缩放 + 门限防抖震动反馈
    DisposableEffect(originalUrl, context, view, isActiveScreen, crownInverted) {
        if (!isActiveScreen) {
            return@DisposableEffect onDispose {}
        }
        val unregister = com.tiebalite.watch.haptics.RotaryBus.register { delta ->
            val effectiveDelta = if (crownInverted) -delta else delta
            if (abs(effectiveDelta) > 0.001f) {
                val oldScale = scale
                val newScale = CrownScrollHelper.calculateRotaryZoom(scale, effectiveDelta)
                if (newScale != oldScale) {
                    scale = newScale
                    if (newScale <= 1f) {
                        offsetX = 0f
                        offsetY = 0f
                    }
                    accumulatedZoomDelta += abs(effectiveDelta)
                    if (accumulatedZoomDelta >= 0.8f) {
                        accumulatedZoomDelta = 0f
                        RotaryHapticManager.performScrollTick(context, view)
                    }
                    if ((newScale == 1f && oldScale > 1f) || (newScale == 4f && oldScale < 4f)) {
                        RotaryHapticManager.performBoundaryFeedback(context, view)
                    }
                }
                true
            } else false
        }
        onDispose {
            unregister()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onRotaryScrollEvent { event ->
                val rawPixels = event.verticalScrollPixels
                val pixels = if (crownInverted) -rawPixels else rawPixels
                if (abs(pixels) > 0.01f) {
                    val oldScale = scale
                    val newScale = CrownScrollHelper.calculateRotaryZoom(scale, pixels)
                    if (newScale != oldScale) {
                        scale = newScale
                        if (newScale <= 1f) {
                            offsetX = 0f
                            offsetY = 0f
                        }
                        accumulatedZoomDelta += abs(pixels)
                        if (accumulatedZoomDelta >= 24f) {
                            accumulatedZoomDelta = 0f
                            RotaryHapticManager.performScrollTick(context, view)
                        }
                        if ((newScale == 1f && oldScale > 1f) || (newScale == 4f && oldScale < 4f)) {
                            RotaryHapticManager.performBoundaryFeedback(context, view)
                        }
                    }
                    true
                } else false
            }
            .pointerInput(originalUrl) {
                detectTapGestures(
                    onTap = {
                        if (scale <= 1.05f) {
                            onBack()
                        }
                    },
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                            RotaryHapticManager.performBoundaryFeedback(context, view)
                        } else {
                            scale = 2.5f
                            RotaryHapticManager.performScrollTick(context, view)
                        }
                    }
                )
            }
            .pointerInput(originalUrl) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val edgeReturn = down.position.x < size.width * 0.12f
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (event.changes.none { it.isConsumed } && (fingers >= 2 || (scale > 1f && !edgeReturn))) {
                            val zoomDelta = event.calculateZoom()
                            val newScale = (scale * zoomDelta).coerceIn(1f, 4f)
                            scale = newScale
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
            contentDescription = "全屏图片，表冠或双指缩放，双击缩放或复位",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            }
        )

        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.dp,
                indicatorColor = Color(0xFF68A9FF)
            )
        }

        // 左上角悬浮退出按钮
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 22.dp, start = 22.dp)
                .size(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xD912141A))
                .border(0.8.dp, Color(0xFF282D3B), RoundedCornerShape(16.dp))
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Text("←", fontSize = 15.sp, color = Color(0xFFE8EBEF), fontWeight = FontWeight.Bold)
        }

        // 缩放状态浮动胶囊（仅在已放大时显示，点击可直接复位 1.0x）
        if (scale > 1.05f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xD912141A))
                    .border(0.8.dp, Color(0xFF282D3B), RoundedCornerShape(14.dp))
                    .clickable {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                        RotaryHapticManager.performBoundaryFeedback(context, view)
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${String.format(java.util.Locale.US, "%.1f", scale)}x · 点击复位",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF68A9FF)
                )
            }
        }
    }
}
