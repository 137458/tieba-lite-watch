package com.tiebalite.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.SelectableChip
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tiebalite.watch.LoadState
import com.tiebalite.watch.MainViewModel
import com.tiebalite.watch.ScrollPositionMemory
import com.tiebalite.watch.haptics.CrownScrollHelper
import com.tiebalite.watch.haptics.CrownScrollTarget
import com.tiebalite.watch.haptics.CrownScrollTargetRegistry
import com.tiebalite.watch.haptics.RotaryHapticManager
import com.tiebalite.watch.model.*
import com.tiebalite.watch.model.Emoji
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
    val scope = rememberCoroutineScope()

    LaunchedEffect(credentials.bduss, credentials.stoken) {
        if (credentials.bduss.isNotBlank()) vm.loadHome()
    }
    val threads = remember(state) { validItems((state as? LoadState.Ready)?.value.orEmpty()) { it.id } }
    // 列表位置记忆：从帖子返回推荐流时保持在原处，不再回到顶部
    val listState = rememberPositionedListState(
        memoryKey = ScrollPositionMemory.keyOf("home"),
        contentReady = threads.isNotEmpty(),
        loadPosition = vm::rememberedScroll,
        savePosition = vm::rememberScroll
    )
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
        item("navigation_forums") {
            ActionChip(
                label = "关注的贴吧",
                onClick = onForums,
                accent = true,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "关注的贴吧" }
            )
        }
        item("navigation_settings") {
            ActionChip(
                label = "设置与配网",
                onClick = onSettings,
                secondary = if (isLoggedIn) "账号已连接" else "未登录",
                accent = true,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = if (isLoggedIn) "设置与配网，账号已连接" else "设置与配网，账号未连接"
                }
            )
        }

        if (!isLoggedIn) {
            item("onboarding") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TiebaShapes.Card)
                        .background(TiebaColors.SurfaceCard)
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "开启腕上贴吧",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TiebaColors.TextPrimary
                    )
                    Text(
                        text = "把喜欢的贴吧戴在手腕上。连接同一 Wi-Fi，在设置中开启局域网配网导入 BDUSS 凭证。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = TiebaColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(2.dp))
                    ActionChip("连接账号", onSettings, accent = true)
                }
            }
        } else {
            loadStatus(state) { vm.loadHome(refresh = true) }
            if (state is LoadState.Ready && threads.isEmpty()) {
                item("empty") { ReadingNote("暂无推荐内容") }
                item("settings") {
                    ActionChip(
                        label = "设置与配网",
                        secondary = if (isLoggedIn) "账号已连接" else "待导入凭证",
                        onClick = onSettings
                    )
                }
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
                item("settings") {
                    ActionChip(
                        label = "设置与配网",
                        secondary = if (isLoggedIn) "账号已连接" else "待导入凭证",
                        onClick = onSettings
                    )
                }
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
        item("sign") { ActionChip("一键签到", vm::signAll, accent = true) }
        loadStatus(state, { vm.loadForums(true) }, skeletonCount = 4) { ForumItemCardSkeleton() }
        if (state is LoadState.Ready && forums.isEmpty()) item("empty") { ReadingNote("还没有关注的贴吧") }
        items(forums, key = { "forum:${it.name}" }) { forum ->
            val tick = rememberHapticTick()
            Chip(
                onClick = { tick(); onForum(forum.name) },
                modifier = Modifier.fillMaxWidth(),
                colors = surfaceChipColors(),
                label = {
                    Text(
                        text = "${forum.name}吧",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                secondaryLabel = {
                    Text(
                        text = "Lv.${forum.level} · ${if (forum.isSigned) "已签到" else "未签到"}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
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
                    .clip(TiebaShapes.Card)
                    .background(TiebaColors.SurfaceCard)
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
                            .clip(TiebaShapes.Pill)
                            .background(if (isLoggedIn) TiebaColors.AccentSuccess else TiebaColors.AccentWarning)
                    )
                    Text(
                        text = if (isLoggedIn) "账号状态 · 已连接" else "账号状态 · 未登录",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = readableInk(TiebaColors.SurfaceCard)
                    )
                }
                Text(
                    text = if (isLoggedIn) "凭证有效，可浏览推荐与关注吧" else "请在同一 Wi-Fi 下通过局域网配网导入凭证",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = readableInk(TiebaColors.SurfaceCard, InkLevel.Secondary)
                )
                if (isLoggedIn) {
                    ActionChip("验证登录状态", { vm.verifyLogin() }, accent = true)
                    val tick = rememberHapticTick()
                    Chip(
                        onClick = { tick(); vm.clearCredentials() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.chipColors(
                            backgroundColor = TiebaColors.AccentDangerContainer,
                            contentColor = TiebaColors.AccentDanger,
                            secondaryContentColor = TiebaColors.AccentDanger,
                            iconColor = TiebaColors.AccentDanger,
                        ),
                        label = { Text("退出当前账号", maxLines = 1) }
                    )
                }
            }
        }

        // 正文字号选择：原生单选 Chip
        item("fontSize") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "正文字号",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = readableInk(TiebaColors.Background, InkLevel.Secondary),
                    modifier = Modifier.padding(start = 4.dp)
                )
                listOf(14 to "小号 · 14", 16 to "中号 · 16", 18 to "大号 · 18").forEach { (size, label) ->
                    SelectableChip(
                        selected = fontSize == size,
                        onClick = { vm.setFontSize(size) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        // 表冠转动方向：原生单选 Chip
        item("crownDirection") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "表冠转动方向",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = readableInk(TiebaColors.Background, InkLevel.Secondary),
                    modifier = Modifier.padding(start = 4.dp)
                )
                listOf(
                    false to ("自然方向" to "顺时针向下浏览"),
                    true to ("反向滚动" to "顺时针向上回退"),
                ).forEach { (inverted, labels) ->
                    val tick = rememberHapticTick()
                    SelectableChip(
                        selected = crownInverted == inverted,
                        onClick = {
                            vm.setCrownInverted(inverted)
                            tick()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(labels.first, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(labels.second, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        // 配网服务卡片
        item("server") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TiebaShapes.Card)
                    .background(TiebaColors.SurfaceCard)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("局域网配网", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = readableInk(TiebaColors.SurfaceCard))
                    Text(
                        text = if (running) "运行中" else "未开启",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (running) TiebaColors.AccentSuccess else readableInk(TiebaColors.SurfaceCard, InkLevel.Muted)
                    )
                }
                Text(
                    text = if (running) "使用手机相机扫码，或浏览器直接访问：" else "同 Wi-Fi 下手机打开浏览器即可直接导入 BDUSS 凭证。",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = readableInk(TiebaColors.SurfaceCard, InkLevel.Secondary)
                )
                if (running && address.isNotBlank() && address.startsWith("http")) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QrCodeImage(
                            content = address,
                            sizeDp = 124.dp
                        )
                        Text(
                            text = address.removePrefix("http://"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TiebaColors.Primary
                        )
                    }
                } else if (running && address.isNotBlank()) {
                    Text(
                        text = address,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = readableInk(TiebaColors.SurfaceCard, InkLevel.Muted),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        item("serverToggle") {
            ToggleChip(
                checked = running,
                onCheckedChange = { vm.toggleServer() },
                label = { Text("配网服务", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                toggleControl = { Switch(checked = running) },
                modifier = Modifier.fillMaxWidth()
            )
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
    val scope = rememberCoroutineScope()
    LaunchedEffect(name, credentials.bduss, credentials.stoken) { vm.loadForum(name) }
    val page = (state as? LoadState.Ready)?.value
    val threads = remember(page) { validItems(page?.threads.orEmpty()) { it.id } }
    // 列表位置记忆：看完帖子返回吧内主题列表时保持在原处
    val listState = rememberPositionedListState(
        memoryKey = ScrollPositionMemory.keyOf("forum", name),
        contentReady = threads.isNotEmpty(),
        loadPosition = vm::rememberedScroll,
        savePosition = vm::rememberScroll
    )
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
    val scope = rememberCoroutineScope()
    LaunchedEffect(tid, credentials.bduss, credentials.stoken) { vm.loadThread(tid) }
    val page = (state as? LoadState.Ready)?.value
    val posts = remember(page) { validItems(page?.posts.orEmpty()) { it.id } }
    // 位置记忆：从楼中楼返回帖子详情时停在原楼层，不再从头翻
    val listState = rememberPositionedListState(
        memoryKey = ScrollPositionMemory.keyOf("thread", tid),
        contentReady = posts.isNotEmpty(),
        loadPosition = vm::rememberedScroll,
        savePosition = vm::rememberScroll
    )
    val chunkCache = remember { mutableMapOf<Long, List<String>>() }
    val chunkedPosts = remember(posts) {
        posts.map { post ->
            val chunks = chunkCache.getOrPut(post.id) { chunkPostContent(post.content, limit = 360) }
            // 表情占位按分块顺序切片：任意切分点都能还原出正确的图文对应关系
            post to (chunks to assignChunkEmojis(chunks, post.emojis))
        }
    }

    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle(page?.title?.ifBlank { "帖子详情" } ?: "帖子详情", page?.forum?.name?.let { "${it}吧 · 正文" }) }
        loadStatus(state, { vm.loadThread(tid, true) }, skeletonCount = 3) { PostCardSkeleton(isOp = it == 0) }
        if (page != null && posts.isEmpty()) item("empty") { ReadingNote("暂无楼层内容") }

        // 长贴文本切片分块（Card Chunking）：每 300~500 字拆分独立卡片懒加载，杜绝单组件超大排版掉帧
        chunkedPosts.forEach { (post, payload) ->
            val (chunks, emojiChunks) = payload
            if (chunks.size <= 1) {
                item("post:${post.id}") {
                    PostCard(
                        post = post,
                        fontSize = fontSize,
                        contentOverride = chunks.firstOrNull(),
                        chunkEmojis = emojiChunks.firstOrNull().orEmpty(),
                        chunkConfig = ChunkConfig.Single,
                        onFloor = onFloor,
                        onImage = onImage
                    )
                }
            } else {
                // 分块 1：带楼层标记与作者头部的起始卡片
                item("post:${post.id}:0") {
                    PostCard(
                        post = post,
                        fontSize = fontSize,
                        contentOverride = chunks[0],
                        chunkEmojis = emojiChunks[0],
                        chunkConfig = ChunkConfig(index = 0, total = chunks.size, showAuthorHeader = true, showMediaAndFooter = false),
                        onFloor = onFloor,
                        onImage = onImage
                    )
                }
                // 分块 2..N-1：独立的中间正文纯文本卡片
                for (i in 1 until chunks.size - 1) {
                    item("post:${post.id}:$i") {
                        PostCard(
                            post = post,
                            fontSize = fontSize,
                            contentOverride = chunks[i],
                            chunkEmojis = emojiChunks[i],
                            chunkConfig = ChunkConfig(index = i, total = chunks.size, showAuthorHeader = false, showMediaAndFooter = false),
                            onFloor = onFloor,
                            onImage = onImage
                        )
                    }
                }
                // 结尾分块：正文尾段 + 媒体内容 + 楼中楼回复入口
                val lastIdx = chunks.size - 1
                item("post:${post.id}:$lastIdx") {
                    PostCard(
                        post = post,
                        fontSize = fontSize,
                        contentOverride = chunks[lastIdx],
                        chunkEmojis = emojiChunks[lastIdx],
                        chunkConfig = ChunkConfig(index = lastIdx, total = chunks.size, showAuthorHeader = false, showMediaAndFooter = true),
                        onFloor = onFloor,
                        onImage = onImage
                    )
                }
            }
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
    val scope = rememberCoroutineScope()
    LaunchedEffect(tid, pid, credentials.bduss, credentials.stoken) { vm.loadFloor(tid, pid) }
    val page = (state as? LoadState.Ready)?.value
    val replies = remember(page) { validItems(page?.posts.orEmpty()) { it.id } }
    // 评论位置记忆：楼中楼回复看一半退出再进来停在原处
    val listState = rememberPositionedListState(
        memoryKey = ScrollPositionMemory.keyOf("floor", tid, pid),
        contentReady = replies.isNotEmpty(),
        loadPosition = vm::rememberedScroll,
        savePosition = vm::rememberScroll
    )

    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle("楼中楼", "继续对话") }
        loadStatus(state, { vm.loadFloor(tid, pid, true) }, skeletonCount = 3) { PostCardSkeleton() }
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

/**
 * 长贴正文切片分块配置，消除参数泥团
 */
data class ChunkConfig(
    val index: Int = 0,
    val total: Int = 1,
    val showAuthorHeader: Boolean = true,
    val showMediaAndFooter: Boolean = true
) {
    val isSingle: Boolean get() = total <= 1

    companion object {
        val Single = ChunkConfig()
    }
}

@Composable
private fun PostCard(
    post: Post,
    fontSize: Int,
    contentOverride: String? = null,
    chunkEmojis: List<Emoji> = post.emojis,
    chunkConfig: ChunkConfig = ChunkConfig.Single,
    onFloor: (Long) -> Unit,
    onImage: (String) -> Unit
) {
    val isOp = post.floor == 1
    val displayContent = contentOverride ?: post.content
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TiebaShapes.Card)
            .background(if (isOp) TiebaColors.SurfaceCardElevated else TiebaColors.SurfaceCard)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 楼层头部：楼主专属暖陶标识与作者信息
        if (chunkConfig.showAuthorHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(TiebaShapes.MicroBadge)
                        .background(if (isOp) TiebaColors.AccentOpContainer else TiebaColors.SurfaceHighlight)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = when (post.floor) {
                            1 -> "楼主 · OP"
                            0 -> "回复"
                            else -> "${post.floor} 楼"
                        },
                        fontSize = 11.sp,
                        fontWeight = if (isOp) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isOp) TiebaColors.AccentOp else TiebaColors.TextMuted
                    )
                }
                Text(
                    text = post.author.label,
                    color = TiebaColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!chunkConfig.isSingle) {
                    Text(
                        text = "${chunkConfig.index + 1}/${chunkConfig.total}",
                        fontSize = 10.sp,
                        color = TiebaColors.TextMuted
                    )
                }
            }
        } else {
            // 切片延续卡片头部指示
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isOp) "续 ${chunkConfig.index + 1}/${chunkConfig.total}" else "${post.floor}楼 · ${chunkConfig.index + 1}/${chunkConfig.total}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isOp) TiebaColors.AccentOp else TiebaColors.TextMuted
                )
                Text(
                    text = post.author.label,
                    color = TiebaColors.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 正文内容：自然连贯文本流排版，行高 1.55 倍，表情按占位标记内联混排，杜绝生硬截断
        if (displayContent.isNotBlank()) {
            PostBodyText(
                content = displayContent,
                placeholders = chunkEmojis,
                fontSize = fontSize,
                lineHeightMultiplier = 1.55f
            )
        }

        if (chunkConfig.showMediaAndFooter) {
            // 媒体内容
            val media = post.media.firstOrNull() ?: post.videoCover.takeIf { it.isNotBlank() }?.let { Media(it, type = MediaType.VIDEO) }
            if (media != null) {
                WatchImage(media, onImage)
            }

            if (displayContent.isBlank() && media == null) {
                ReadingNote("此楼暂无可显示内容")
            }

            // 楼中楼回复入口（原生 Chip）
            if (post.replyCount > 0 || post.subPosts.isNotEmpty()) {
                val replyCount = maxOf(post.replyCount, post.subPosts.size)
                val tick = rememberHapticTick()
                Chip(
                    onClick = { tick(); onFloor(post.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = "查看 $replyCount 条楼中楼回复" },
                    colors = surfaceChipColors(
                        backgroundColor = TiebaColors.SurfaceInteractive,
                        contentColor = TiebaColors.Primary,
                    ),
                    label = {
                        Text(
                            text = "查看 $replyCount 条楼中楼回复",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
            .clip(TiebaShapes.SubCard)
            .background(TiebaColors.SurfaceCardSecondary)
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
                    .clip(TiebaShapes.MicroBadge)
                    .background(TiebaColors.SurfaceHighlight)
                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = "回复",
                    fontSize = 10.5.sp,
                    color = TiebaColors.TextMuted
                )
            }
            Text(
                text = post.author.label,
                color = TiebaColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (post.content.isNotBlank()) {
            PostBodyText(
                content = post.content,
                placeholders = post.emojis,
                fontSize = fontSize,
                lineHeightMultiplier = 1.50f
            )
        }
    }
}

private fun <T> ScalingLazyListScope.loadStatus(
    state: LoadState<T>,
    retry: () -> Unit
) {
    loadStatus(state, retry, skeletonCount = 3) { ThreadCardSkeleton() }
}

private fun <T> ScalingLazyListScope.loadStatus(
    state: LoadState<T>,
    retry: () -> Unit,
    skeletonCount: Int,
    skeletonItem: @Composable (Int) -> Unit
) {
    when (state) {
        LoadState.Loading -> {
            items(skeletonCount, key = { "skeleton:$it" }) { index ->
                skeletonItem(index)
            }
        }
        is LoadState.Failed -> item("error") { ErrorItem(state.message, retry) }
        is LoadState.Ready -> {
            if (state.refreshing) item("refreshing") { ReadingNote("正在更新，仍可继续阅读") }
            state.refreshError?.let { message -> item("refreshError") { ErrorItem("更新未完成：$message", retry) } }
        }
    }
}

/**
 * 表冠旋转缩放曲线（指数缩放，约 5-6 档平滑遍历 1.0x - 4.0x）
 *
 * @param detents 表冠物理档位数（已经表冠管线线性标定：12 单位 = 一档 = 64px）
 */
private fun calculateRotaryZoom(
    currentScale: Float,
    detents: Float
): Float {
    if (abs(detents) < 0.0001f) return currentScale
    val zoomFactor = if (detents > 0f) {
        1f + (abs(detents) * 0.28f).coerceAtMost(0.8f)
    } else {
        1f / (1f + (abs(detents) * 0.28f).coerceAtMost(0.8f))
    }
    return (currentScale * zoomFactor).coerceIn(1f, 4f)
}

@Composable
fun ImageViewerScreen(vm: MainViewModel, onBack: () -> Unit = {}) {
    val url by vm.imageUrl.collectAsStateWithLifecycle()
    val originalUrl = remember(url) { com.tiebalite.watch.proto.TiebaProto.toOriginalImageUrl(url) }
    var scale by remember(originalUrl) { mutableFloatStateOf(1f) }
    var offsetX by remember(originalUrl) { mutableFloatStateOf(0f) }
    var offsetY by remember(originalUrl) { mutableFloatStateOf(0f) }
    var imageSize by remember(originalUrl) { mutableStateOf(IntSize.Zero) }
    var viewportSize by remember(originalUrl) { mutableStateOf(IntSize.Zero) }
    var isLoading by remember(originalUrl) { mutableStateOf(true) }
    val latestScale by rememberUpdatedState(scale)
    val latestImageSize by rememberUpdatedState(imageSize)
    val latestViewportSize by rememberUpdatedState(viewportSize)
    val context = LocalContext.current
    val view = LocalView.current
    val isActiveScreen = LocalIsActiveScreen.current

    fun clampOffsets(viewportWidth: Int, viewportHeight: Int, currentScale: Float = scale) {
        val bounds = imagePanBounds(
            viewportWidth.toFloat(), viewportHeight.toFloat(), imageSize.width, imageSize.height, currentScale
        )
        offsetX = offsetX.coerceIn(-bounds.x, bounds.x)
        offsetY = offsetY.coerceIn(-bounds.y, bounds.y)
    }

    // 统一缩放与震动派发逻辑：位移按表冠管线线性标定（12 单位 = 一档 = 64px）换算为档位，
    // 振感走调速档位门限（每物理档位恰好一振），与滚动页 24px 门限并列构成全应用统一振感节奏。
    // 触边（1.0x / 4.0x）静默钳制，不响任何振感（对齐表冠管线的边界产品决策）
    fun applyZoomDelta(rawDelta: Float): Boolean {
        if (abs(rawDelta) <= 0.001f) return false
        val detents = CrownScrollHelper.normalizeToPixels(rawDelta) / CrownScrollHelper.DEFAULT_STEP_PIXELS
        val oldScale = scale
        val newScale = calculateRotaryZoom(scale, detents)
        if (newScale != oldScale) {
            scale = newScale
            clampOffsets(viewportSize.width, viewportSize.height, newScale)
            CrownScrollHelper.dispatchAdjustTick(rawDelta, context, view)
        }
        return true
    }

    // 内存硬约束：全局单图最大采样/解码尺寸限制为 466px（对齐手表 466x466 屏幕）
    val request = remember(originalUrl, context) {
        ImageRequest.Builder(context)
            .data(originalUrl)
            .size(466, 466)
            .allowRgb565(true)
            .crossfade(false)
            .listener(
                onStart = { isLoading = true },
                onSuccess = { _, result ->
                    isLoading = false
                    imageSize = IntSize(result.drawable.intrinsicWidth, result.drawable.intrinsicHeight)
                    val viewport = latestViewportSize
                    clampOffsets(viewport.width, viewport.height, latestScale)
                },
                onError = { _, _ -> isLoading = false }
            )
            .build()
    }

    // 表冠滚动目标注册：Activity 顶层管线（正/反相偏好后）直接寻址本页缩放
    // （线性标定换档 + 每档齿轮微振），替代依赖原生焦点存活的旧通路
    DisposableEffect(originalUrl, context, view, isActiveScreen) {
        if (!isActiveScreen) {
            return@DisposableEffect onDispose {}
        }
        val target = CrownScrollTarget { delta ->
            applyZoomDelta(delta)
        }
        CrownScrollTargetRegistry.activate(target)
        onDispose { CrownScrollTargetRegistry.deactivate(target) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(TiebaColors.Background)
            .onSizeChanged { newSize ->
                if (viewportSize != newSize) {
                    viewportSize = newSize
                    clampOffsets(newSize.width, newSize.height)
                }
            }
            .pointerInput(originalUrl) {
                // 手势优先级状态机：全屏图片缩放预览组件与 SwipeToDismissBox 手势冲突隔离
                // 1. 当图片放大（scale > 1.0f）或平移（Pan）时，完全消费触摸事件，禁止向外冒泡给系统返回手势
                // 2. 仅当图片缩放比例为原始 1.0x、且触点位于屏幕左侧边缘向右拖动时，才允许手势移交回 SwipeToDismissBox
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val startY = down.position.y
                    val edgeThreshold = size.width * 0.18f
                    val isEdgeStart = startX <= edgeThreshold

                    // 放大状态（scale > 1.0f）立即消费 DOWN 事件，严密杜绝向外冒泡给系统返回手势
                    if (scale > 1.0001f) {
                        down.consume()
                    }

                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        val currentChange = event.changes.firstOrNull { it.pressed }

                        if (fingers >= 2) {
                            // 双指及以上：执行多指缩放与平移，必须完全消费触摸事件
                            val zoomDelta = event.calculateZoom()
                            val newScale = (scale * zoomDelta).coerceIn(1f, 4f)
                            scale = newScale
                            val pan = event.calculatePan()
                            val currentImageSize = latestImageSize
                            val bounds = imagePanBounds(
                                size.width.toFloat(), size.height.toFloat(), currentImageSize.width, currentImageSize.height, scale
                            )
                            offsetX = (offsetX + pan.x).coerceIn(-bounds.x, bounds.x)
                            offsetY = (offsetY + pan.y).coerceIn(-bounds.y, bounds.y)
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1.0001f) {
                            // 放大状态（scale > 1.0f）：执行单指拖动平移（Pan），必须完全消费事件，禁止向外冒泡
                            val pan = event.calculatePan()
                            val currentImageSize = latestImageSize
                            val bounds = imagePanBounds(
                                size.width.toFloat(), size.height.toFloat(), currentImageSize.width, currentImageSize.height, scale
                            )
                            offsetX = (offsetX + pan.x).coerceIn(-bounds.x, bounds.x)
                            offsetY = (offsetY + pan.y).coerceIn(-bounds.y, bounds.y)
                            event.changes.forEach { it.consume() }
                        } else {
                            // 图片处于原始 1.0x 状态
                            if (currentChange != null) {
                                val totalDragX = currentChange.position.x - startX
                                val totalDragY = currentChange.position.y - startY
                                val isRightSwipe = totalDragX > 8f && totalDragX > abs(totalDragY) * 1.2f

                                if (isEdgeStart && isRightSwipe) {
                                    // 仅当触点位于屏幕左侧边缘且向右拖动时，才允许手势移交回 SwipeToDismissBox
                                    // 不消费触摸事件，让系统或父级容器接收事件触发右滑返回
                                } else {
                                    // 其余非边缘滑动完全消费，避免中屏误操作触发意外返回
                                    if (abs(totalDragX) > 4f || abs(totalDragY) > 4f) {
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = request,
            contentDescription = "全屏图片，表冠或双指缩放",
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
                modifier = Modifier
                    .size(26.dp)
                    .semantics { contentDescription = "正在加载图片" },
                strokeWidth = 2.dp,
                indicatorColor = TiebaColors.Primary
            )
        }

        // 底部居中安全浮动胶囊：根据当前缩放状态智能承接「复位 1.0x」或「返回」（位于圆屏几何安全区内）
        ZoomStatusPill(
            scaleProvider = { scale },
            onReset = {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
                // 复位确认振感（对齐表冠管线的成功确认通道）
                RotaryHapticManager.performSuccessFeedback(context)
            },
            onBack = onBack,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/**
 * 缩放与安全退出浮动指示胶囊
 * 位于底部中心几何安全区，隔离 scale 状态高频变化导致的父级重组开销
 */
// 底部浮动胶囊深棕底：文字墨色由 readableInk 依此底色自动反色
private val ZoomPillBackground = Color(0xE624190F)

@Composable
private fun ZoomStatusPill(
    scaleProvider: () -> Float,
    onReset: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isZoomed by remember {
        derivedStateOf { scaleProvider() > 1.05f }
    }
    val scaleText by remember {
        derivedStateOf {
            if (isZoomed) {
                String.format(java.util.Locale.US, "%.1fx · 点击复位", scaleProvider())
            } else {
                "返回"
            }
        }
    }
    val tick = rememberHapticTick()
    Box(
        modifier = modifier
            .padding(bottom = 22.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clip(TiebaShapes.Pill)
            .background(ZoomPillBackground)
            .clickable { tick(); (if (isZoomed) onReset else onBack)() }
            .semantics(mergeDescendants = true) {
                contentDescription = if (isZoomed) "点击复位图片" else "返回上一页"
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = scaleText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (isZoomed) TiebaColors.Primary else readableInk(ZoomPillBackground)
        )
    }
}
