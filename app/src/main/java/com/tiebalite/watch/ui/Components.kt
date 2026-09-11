package com.tiebalite.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.*
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.input.pointer.pointerInput
import com.tiebalite.watch.haptics.CrownScrollHelper
import com.tiebalite.watch.haptics.InertialCrownScroller
import com.tiebalite.watch.model.Media
import com.tiebalite.watch.model.MediaType
import com.tiebalite.watch.model.ThreadSummary

val ReadingMuted = Color(0xFFABB3BF)
private val ReadingSurface = Color(0xFF11151B)

val LocalIsActiveScreen = androidx.compose.runtime.compositionLocalOf { true }
val LocalCrownInverted = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun RotaryScalingLazyColumn(
    modifier: Modifier = Modifier,
    state: androidx.wear.compose.foundation.lazy.ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 0),
    showTimeText: Boolean = true,
    content: ScalingLazyListScope.() -> Unit
) {
    val isActiveScreen = LocalIsActiveScreen.current
    val crownInverted = LocalCrownInverted.current
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()

    val inertialScroller = remember(state, context, view, coroutineScope) {
        InertialCrownScroller(coroutineScope, state, context, view)
    }

    LaunchedEffect(isActiveScreen) {
        if (isActiveScreen) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {}
        }
    }

    DisposableEffect(inertialScroller, isActiveScreen, crownInverted) {
        if (!isActiveScreen) {
            return@DisposableEffect onDispose {}
        }
        val unregister = com.tiebalite.watch.haptics.RotaryBus.register { delta ->
            val effectiveDelta = if (crownInverted) -delta else delta
            inertialScroller.onCrownDelta(effectiveDelta)
            true
        }
        onDispose {
            unregister()
            inertialScroller.cancelFling()
        }
    }

    LaunchedEffect(state.isScrollInProgress) {
        if (state.isScrollInProgress && !inertialScroller.isFlinging) {
            inertialScroller.cancelFling()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(inertialScroller) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            inertialScroller.cancelFling()
                        }
                    }
                }
            }
    ) {
        val safeInset = maxWidth * 0.105f
        ScalingLazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onRotaryScrollEvent { event ->
                    val effectiveDelta = if (crownInverted) -event.verticalScrollPixels else event.verticalScrollPixels
                    inertialScroller.onCrownDelta(effectiveDelta)
                    true
                },
            state = state,
            contentPadding = PaddingValues(start = safeInset, end = safeInset, top = maxHeight * 0.20f, bottom = maxHeight * 0.30f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            scalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 1f, edgeAlpha = 1f),
            autoCentering = null,
            content = content,
        )
        if (showTimeText) {
            TimeText(modifier = Modifier.align(Alignment.TopCenter))
        }
        PositionIndicator(scalingLazyListState = state)
    }
}

@Composable
fun PageTitle(title: String, subtitle: String? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        subtitle?.let {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF161E2E))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = it,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF68A9FF),
                    textAlign = TextAlign.Center
                )
            }
        }
        Text(
            text = title,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFF3F5F8),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ActionChip(
    label: String,
    onClick: () -> Unit,
    secondary: String? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF171920))
            .border(0.8.dp, Color(0xFF282C37), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFE2E6EE),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (secondary != null) {
                Text(
                    text = secondary,
                    fontSize = 11.sp,
                    color = Color(0xFF9098A6),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ReadingNote(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        color = ReadingMuted,
        fontSize = 12.5.sp,
        lineHeight = 19.sp,
        textAlign = TextAlign.Center
    )
}

@Composable
fun LoadingItem() {
    Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp,
            indicatorColor = Color(0xFF68A9FF)
        )
    }
}

@Composable
fun ErrorItem(message: String, retry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF231518))
            .border(0.8.dp, Color(0xFF4A252B), RoundedCornerShape(14.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ReadingNote(message)
        ActionChip("重新加载", retry)
    }
}

@Composable
fun LoadMoreChip(hasMore: Boolean, refreshing: Boolean, onLoadMore: () -> Unit) {
    if (refreshing) {
        LoadingItem()
    } else if (hasMore) {
        ActionChip("加载下一页", onLoadMore, "点击继续加载")
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("— 已经到底了 —", fontSize = 11.sp, color = Color(0xFF5E6573))
        }
    }
}

@Composable
fun BackToTopChip(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1E222D))
            .border(0.8.dp, Color(0xFF2C3444), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("↑ 回到顶部", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF8EBFFF))
    }
}

@Composable
fun ThreadCard(thread: ThreadSummary, onClick: () -> Unit, onImage: (String) -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF13151B))
            .border(0.8.dp, Color(0xFF242833), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 顶部吧名徽章与回复数
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF1A2436))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = thread.forumName.ifBlank { "贴吧" },
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF68A9FF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF1B1D25))
                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = "${thread.replyCount} 评",
                    fontSize = 10.sp,
                    color = Color(0xFF9098A6)
                )
            }
        }

        // 标题
        Text(
            text = thread.title.ifBlank { "无标题帖子" },
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFF0F3F8),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        // 摘要
        if (thread.summary.isNotBlank() && thread.summary != thread.title) {
            Text(
                text = thread.summary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = Color(0xFF9EA6B4),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 缩略图
        thread.media.firstOrNull()?.let { WatchImage(it, onImage) }

        // 底部作者
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 1.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF5CE1B9))
            )
            Text(
                text = thread.author.label,
                fontSize = 10.5.sp,
                color = Color(0xFF7A8392),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun WatchImage(media: Media, onImage: (String) -> Unit) {
    val context = LocalContext.current
    val url = media.thumbnail.ifBlank { media.url }
    if (url.isBlank()) return
    val request = remember(url, context) { ImageRequest.Builder(context).data(url).size(466, 466).crossfade(false).build() }
    val ratio = if (media.width > 0 && media.height > 0) (media.width.toFloat() / media.height).coerceIn(0.9f, 1.8f) else 1.5f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AsyncImage(
            model = request,
            contentDescription = "点击查看大图",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1B1E26))
                .border(0.6.dp, Color(0xFF2C3240), RoundedCornerShape(10.dp))
                .clickable { onImage(com.tiebalite.watch.proto.TiebaProto.toOriginalImageUrl(media.url.ifBlank { url })) },
            contentScale = ContentScale.Crop
        )
        if (media.type == MediaType.VIDEO) {
            Text("暂不支持手表播放", fontSize = 10.sp, color = ReadingMuted)
        }
    }
}
