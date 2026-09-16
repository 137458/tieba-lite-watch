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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import com.tiebalite.watch.haptics.RotaryAccumulator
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
        item("navigation_forums") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(TiebaShapes.Pill)
                    .background(TiebaColors.SurfaceCardGradient)
                    .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Pill)
                    .wearBounceClick(onClick = onForums)
                    .semantics(mergeDescendants = true) { contentDescription = "关注的贴吧" }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(TiebaShapes.Pill)
                            .background(TiebaColors.Primary)
                    )
                    Text(
                        text = "★ 关注的贴吧",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TiebaColors.TextPrimary
                    )
                }
            }
        }
        item("navigation_settings") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(TiebaShapes.Pill)
                    .background(TiebaColors.SurfaceCardGradient)
                    .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Pill)
                    .wearBounceClick(onClick = onSettings)
                    .semantics(mergeDescendants = true) {
                        contentDescription = if (isLoggedIn) "设置与配网，账号已连接" else "设置与配网，账号未连接"
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(TiebaShapes.Pill)
                            .background(if (isLoggedIn) TiebaColors.AccentMint else TiebaColors.TextMuted)
                    )
                    Text(
                        text = "⚙ 设置与配网",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TiebaColors.TextPrimary
                    )
                }
            }
        }

        if (!isLoggedIn) {
            item("onboarding") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TiebaShapes.Card)
                        .background(TiebaColors.SurfaceCardGradient)
                        .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Card)
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "开启腕上贴吧",
                        fontSize = 14.5.sp,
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
                    ActionChip("连接账号", onSettings)
                }
            }
        } else {
            loadStatus(state) { vm.loadHome(refresh = true) }
            if (state is LoadState.Ready && threads.isEmpty()) {
                item("empty") { ReadingNote("暂无推荐内容") }
                item("settings") {
                    ActionChip(
                        label = "⚙ 设置与配网",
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
                        label = "⚙ 设置与配网",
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
private fun ForumItemCard(forum: Forum, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(TiebaShapes.SubCard)
            .background(TiebaColors.SurfaceCardGradient)
            .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.SubCard)
            .wearBounceClick(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${forum.name}吧",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = TiebaColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(TiebaShapes.Badge)
                        .background(TiebaColors.PrimaryContainer)
                        .border(0.6.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Badge)
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = "Lv.${forum.level}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = TiebaColors.Primary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(TiebaShapes.Badge)
                        .background(if (forum.isSigned) TiebaColors.AccentMintContainer else TiebaColors.SurfaceHighlight)
                        .border(
                            0.6.dp,
                            if (forum.isSigned) TiebaColors.MintRimLightBorder else TiebaColors.RimLightBorder,
                            TiebaShapes.Badge
                        )
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = if (forum.isSigned) "已签到" else "未签到",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (forum.isSigned) TiebaColors.AccentMint else TiebaColors.TextMuted
                    )
                }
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
        loadStatus(state, { vm.loadForums(true) }, skeletonCount = 4) { ForumItemCardSkeleton() }
        if (state is LoadState.Ready && forums.isEmpty()) item("empty") { ReadingNote("还没有关注的贴吧") }
        items(forums, key = { "forum:${it.name}" }) { forum ->
            ForumItemCard(forum = forum, onClick = { onForum(forum.name) })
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
                    .background(TiebaColors.SurfaceCardGradient)
                    .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Card)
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
                            .background(if (isLoggedIn) TiebaColors.AccentMint else TiebaColors.AccentAmber)
                    )
                    Text(
                        text = if (isLoggedIn) "账号状态 · 已连接" else "账号状态 · 未登录",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TiebaColors.TextPrimary
                    )
                }
                Text(
                    text = if (isLoggedIn) "凭证有效，可浏览推荐与关注吧" else "请在同一 Wi-Fi 下通过局域网配网导入凭证",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = TiebaColors.TextSecondary
                )
                if (isLoggedIn) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(TiebaShapes.Pill)
                                .background(TiebaColors.PrimaryContainer)
                                .border(0.8.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Pill)
                                .wearBounceClick { vm.verifyLogin() }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("验证登录状态", fontSize = 12.5.sp, color = TiebaColors.Primary, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(TiebaShapes.Pill)
                                .background(TiebaColors.AccentRoseContainer)
                                .border(0.8.dp, TiebaColors.RoseRimLightBorder, TiebaShapes.Pill)
                                .wearBounceClick { vm.clearCredentials() }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("退出当前账号", fontSize = 12.5.sp, color = TiebaColors.AccentRose, fontWeight = FontWeight.SemiBold)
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
                    .clip(TiebaShapes.Card)
                    .background(TiebaColors.SurfaceCardGradient)
                    .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Card)
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("正文字号", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TiebaColors.TextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(14 to "小 14", 16 to "中 16", 18 to "大 18").forEach { (size, label) ->
                        val selected = fontSize == size
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(TiebaShapes.Pill)
                                .background(if (selected) TiebaColors.PrimaryContainer else TiebaColors.SurfaceCardSecondary)
                                .border(
                                    0.8.dp,
                                    if (selected) TiebaColors.PrimaryRimLightBorder else TiebaColors.RimLightBorder,
                                    TiebaShapes.Pill
                                )
                                .wearBounceClick { vm.setFontSize(size) }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) TiebaColors.Primary else TiebaColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                    .clip(TiebaShapes.Card)
                    .background(TiebaColors.SurfaceCardGradient)
                    .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Card)
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("表冠转动方向", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TiebaColors.TextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(false to "自然方向", true to "反向滚动").forEach { (inverted, label) ->
                        val selected = crownInverted == inverted
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(TiebaShapes.Pill)
                                .background(if (selected) TiebaColors.PrimaryContainer else TiebaColors.SurfaceCardSecondary)
                                .border(
                                    0.8.dp,
                                    if (selected) TiebaColors.PrimaryRimLightBorder else TiebaColors.RimLightBorder,
                                    TiebaShapes.Pill
                                )
                                .wearBounceClick {
                                    vm.setCrownInverted(inverted)
                                    RotaryHapticManager.performScrollTick(null, null)
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) TiebaColors.Primary else TiebaColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    text = if (!crownInverted) "自然：顺时针向下浏览 / 逆时针向上回退" else "反向：顺时针向上回退 / 逆时针向下浏览",
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    color = TiebaColors.TextMuted
                )
            }
        }

        // 配网服务卡片
        item("server") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TiebaShapes.Card)
                    .background(TiebaColors.SurfaceCardGradient)
                    .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Card)
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("局域网配网", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TiebaColors.TextPrimary)
                    Box(
                        modifier = Modifier
                            .clip(TiebaShapes.Badge)
                            .background(if (running) TiebaColors.AccentMintContainer else TiebaColors.SurfaceHighlight)
                            .border(
                                0.6.dp,
                                if (running) TiebaColors.MintRimLightBorder else TiebaColors.RimLightBorder,
                                TiebaShapes.Badge
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (running) "运行中" else "未开启",
                            fontSize = 10.sp,
                            color = if (running) TiebaColors.AccentMint else TiebaColors.TextMuted,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Text(
                    text = if (running) "使用手机相机扫码，或浏览器直接访问：" else "同 Wi-Fi 下手机打开浏览器即可直接导入 BDUSS 凭证。",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = TiebaColors.TextSecondary
                )
                if (running && address.isNotBlank() && address.startsWith("http")) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QrCodeImage(
                            content = address,
                            sizeDp = 124.dp
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(TiebaShapes.Badge)
                                .background(TiebaColors.PrimaryContainer)
                                .border(0.8.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Badge)
                                .padding(vertical = 5.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = address.removePrefix("http://"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TiebaColors.Primary
                            )
                        }
                    }
                } else if (running && address.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TiebaShapes.Badge)
                            .background(TiebaColors.SurfaceHighlight)
                            .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Badge)
                            .padding(vertical = 7.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = address,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TiebaColors.TextMuted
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
    val chunkCache = remember { mutableMapOf<Long, List<String>>() }
    val chunkedPosts = remember(posts) {
        posts.map { post ->
            post to chunkCache.getOrPut(post.id) { chunkPostContent(post.content, limit = 360) }
        }
    }

    RotaryScalingLazyColumn(state = listState) {
        item("title") { PageTitle(page?.title?.ifBlank { "帖子详情" } ?: "帖子详情", page?.forum?.name?.let { "${it}吧 · 正文" }) }
        loadStatus(state, { vm.loadThread(tid, true) }, skeletonCount = 3) { PostCardSkeleton(isOp = it == 0) }
        if (page != null && posts.isEmpty()) item("empty") { ReadingNote("暂无楼层内容") }

        // 长贴文本切片分块（Card Chunking）：每 300~500 字拆分独立卡片懒加载，杜绝单组件超大排版掉帧
        chunkedPosts.forEach { (post, chunks) ->
            if (chunks.size <= 1) {
                item("post:${post.id}") {
                    PostCard(
                        post = post,
                        fontSize = fontSize,
                        contentOverride = chunks.firstOrNull(),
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
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val scope = rememberCoroutineScope()
    LaunchedEffect(tid, pid, credentials.bduss, credentials.stoken) { vm.loadFloor(tid, pid) }
    val page = (state as? LoadState.Ready)?.value
    val replies = remember(page) { validItems(page?.posts.orEmpty()) { it.id } }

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
            .background(if (isOp) TiebaColors.OpCardGradient else TiebaColors.SurfaceCardGradient)
            .border(
                0.8.dp,
                if (isOp) TiebaColors.OpRimLightBorder else TiebaColors.RimLightBorder,
                TiebaShapes.Card
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 楼层头部：楼主专属高光与作者信息
        if (chunkConfig.showAuthorHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(TiebaShapes.MicroBadge)
                        .background(if (isOp) TiebaColors.PrimaryContainer else TiebaColors.SurfaceHighlight)
                        .border(
                            0.6.dp,
                            if (isOp) TiebaColors.PrimaryRimLightBorder else TiebaColors.RimLightBorder,
                            TiebaShapes.MicroBadge
                        )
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
                        color = if (isOp) TiebaColors.Primary else TiebaColors.TextMuted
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
                    Box(
                        modifier = Modifier
                            .clip(TiebaShapes.Badge)
                            .background(TiebaColors.SurfaceHighlight)
                            .border(0.6.dp, TiebaColors.RimLightBorder, TiebaShapes.Badge)
                            .padding(horizontal = 5.dp, vertical = 1.5.dp)
                    ) {
                        Text("${chunkConfig.index + 1}/${chunkConfig.total}", fontSize = 9.5.sp, color = TiebaColors.TextMuted)
                    }
                }
            }
        } else {
            // 切片延续卡片头部指示
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .clip(TiebaShapes.Badge)
                        .background(if (isOp) TiebaColors.PrimaryContainer else TiebaColors.SurfaceHighlight)
                        .border(
                            0.6.dp,
                            if (isOp) TiebaColors.PrimaryRimLightBorder else TiebaColors.RimLightBorder,
                            TiebaShapes.Badge
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isOp) "正文续 · ${chunkConfig.index + 1}/${chunkConfig.total}" else "${post.floor}楼续 · ${chunkConfig.index + 1}/${chunkConfig.total}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isOp) TiebaColors.Primary else TiebaColors.TextMuted
                    )
                }
                Text(
                    text = post.author.label,
                    color = TiebaColors.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 正文内容：自然连贯文本流排版，行高 1.55 倍，杜绝生硬截断
        if (displayContent.isNotBlank()) {
            val lineHeight = (fontSize * 1.55f).sp
            Text(
                text = displayContent.trim(),
                fontSize = fontSize.sp,
                lineHeight = lineHeight,
                color = TiebaColors.TextPrimary,
                modifier = Modifier.fillMaxWidth()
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

            // 楼中楼回复入口胶囊（触控弹性微缩放）
            if (post.replyCount > 0 || post.subPosts.isNotEmpty()) {
                val replyCount = maxOf(post.replyCount, post.subPosts.size)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(TiebaShapes.Pill)
                        .background(TiebaColors.SurfaceInteractive)
                        .border(0.6.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Pill)
                        .wearBounceClick { onFloor(post.id) }
                        .semantics(mergeDescendants = true) { contentDescription = "查看 $replyCount 条楼中楼回复" }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "查看 $replyCount 条楼中楼回复 →",
                        fontSize = 12.sp,
                        color = TiebaColors.Primary,
                        fontWeight = FontWeight.Medium
                    )
                }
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
            .background(TiebaColors.SurfaceCardGradient)
            .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.SubCard)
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
                    .border(0.6.dp, TiebaColors.RimLightBorder, TiebaShapes.MicroBadge)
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
            val lineHeight = (fontSize * 1.50f).sp
            Text(
                text = post.content.trim(),
                fontSize = fontSize.sp,
                lineHeight = lineHeight,
                color = TiebaColors.TextPrimary,
                modifier = Modifier.fillMaxWidth()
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

@Composable
fun ImageViewerScreen(vm: MainViewModel, onBack: () -> Unit = {}) {
    val url by vm.imageUrl.collectAsStateWithLifecycle()
    val originalUrl = remember(url) { com.tiebalite.watch.proto.TiebaProto.toOriginalImageUrl(url) }
    var scale by remember(originalUrl) { mutableFloatStateOf(1f) }
    var offsetX by remember(originalUrl) { mutableFloatStateOf(0f) }
    var offsetY by remember(originalUrl) { mutableFloatStateOf(0f) }
    var isLoading by remember(originalUrl) { mutableStateOf(true) }
    val context = LocalContext.current
    val view = LocalView.current
    val isActiveScreen = LocalIsActiveScreen.current
    val crownInverted = LocalCrownInverted.current
    val focusRequester = remember { FocusRequester() }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val rotaryAccumulator = remember(context, view, density) {
        RotaryAccumulator(RotaryAccumulator.DEFAULT_THRESHOLD * density) { RotaryHapticManager.performScrollTick(context, view) }
    }

    // 统一缩放与震动派发逻辑，全面对齐全局标准震动参数与防抖门限
    fun applyZoomDelta(pixelDelta: Float): Boolean {
        val effectiveDelta = if (crownInverted) -pixelDelta else pixelDelta
        if (abs(effectiveDelta) > 0.001f) {
            val oldScale = scale
            val newScale = CrownScrollHelper.calculateRotaryZoom(scale, effectiveDelta)
            if (newScale != oldScale) {
                scale = newScale
                if (newScale <= 1f) {
                    offsetX = 0f
                    offsetY = 0f
                }
                rotaryAccumulator.onDelta(effectiveDelta)
                if ((newScale == 1f && oldScale > 1f) || (newScale == 4f && oldScale < 4f)) {
                    RotaryHapticManager.performBoundaryFeedback(context, view)
                }
            }
            return true
        }
        return false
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
                onSuccess = { _, _ -> isLoading = false },
                onError = { _, _ -> isLoading = false }
            )
            .build()
    }

    // 焦点自动找回（Lifecycle Self-Healing）：在页面恢复 RESUMED 状态时主动调度 requestFocus
    LifecycleResumeEffect(isActiveScreen) {
        if (isActiveScreen) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {}
        }
        onPauseOrDispose {}
    }

    // 绑定物理表冠总线：旋转即时缩放 + 门限防抖震动反馈
    DisposableEffect(originalUrl, context, view, isActiveScreen, crownInverted) {
        if (!isActiveScreen) {
            return@DisposableEffect onDispose {}
        }
        val unregister = com.tiebalite.watch.haptics.RotaryBus.register { rawDelta ->
            val pixelDelta = CrownScrollHelper.scaleDeltaToPixels(context, rawDelta)
            applyZoomDelta(pixelDelta)
        }
        onDispose {
            unregister()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(TiebaColors.Background)
            .focusRequester(focusRequester)
            .focusable()
            .onRotaryScrollEvent { event ->
                applyZoomDelta(event.verticalScrollPixels)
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
                            val maxX = (size.width * (scale - 1f) / 2f).coerceAtLeast(0f)
                            val maxY = (size.height * (scale - 1f) / 2f).coerceAtLeast(0f)
                            offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1.0001f) {
                            // 放大状态（scale > 1.0f）：执行单指拖动平移（Pan），必须完全消费事件，禁止向外冒泡
                            val pan = event.calculatePan()
                            val maxX = (size.width * (scale - 1f) / 2f).coerceAtLeast(0f)
                            val maxY = (size.height * (scale - 1f) / 2f).coerceAtLeast(0f)
                            offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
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
                RotaryHapticManager.performBoundaryFeedback(context, view)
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
                "← 返回"
            }
        }
    }
    Box(
        modifier = modifier
            .padding(bottom = 22.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clip(TiebaShapes.Pill)
            .background(Color(0xD912151D))
            .border(
                0.8.dp,
                if (isZoomed) TiebaColors.PrimaryRimLightBorder else TiebaColors.RimLightBorder,
                TiebaShapes.Pill
            )
            .wearBounceClick(onClick = if (isZoomed) onReset else onBack)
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
            color = if (isZoomed) TiebaColors.Primary else TiebaColors.TextPrimary
        )
    }
}
