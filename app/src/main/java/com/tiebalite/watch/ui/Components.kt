package com.tiebalite.watch.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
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
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.wear.compose.material.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tiebalite.watch.haptics.CrownScrollHelper
import com.tiebalite.watch.haptics.InertialCrownScroller
import com.tiebalite.watch.model.Media
import com.tiebalite.watch.model.MediaType
import com.tiebalite.watch.model.ThreadSummary

val ReadingMuted = TiebaColors.TextMuted
private val ReadingSurface = TiebaColors.SurfaceCard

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

    // 焦点自动找回（Lifecycle Self-Healing）：在页面恢复 RESUMED 状态时主动调度 requestFocus
    LifecycleResumeEffect(isActiveScreen) {
        if (isActiveScreen) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {}
        }
        onPauseOrDispose {}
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
            scalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 0.88f, edgeAlpha = 0.85f),
            autoCentering = null,
            content = content,
        )

        // 顶部与底部 Vignette 边缘消隐渐变蒙层：在圆屏上下边缘平滑淡入纯黑 AMOLED 物理表圈，杜绝硬生生裁切
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .align(Alignment.TopCenter)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(TiebaColors.Background, Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .align(Alignment.BottomCenter)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, TiebaColors.Background)
                    )
                )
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
                    .clip(TiebaShapes.Badge)
                    .background(TiebaColors.PrimaryContainer)
                    .border(0.6.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Badge)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = it,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TiebaColors.Primary,
                    textAlign = TextAlign.Center
                )
            }
        }
        Text(
            text = title,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            color = TiebaColors.TextPrimary,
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
            .defaultMinSize(minHeight = 48.dp)
            .clip(TiebaShapes.Pill)
            .background(TiebaColors.SurfaceCardGradient)
            .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Pill)
            .wearBounceClick(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
                color = TiebaColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (secondary != null) {
                Text(
                    text = secondary,
                    fontSize = 11.sp,
                    color = TiebaColors.TextMuted,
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
        color = TiebaColors.TextMuted,
        fontSize = 12.5.sp,
        lineHeight = 19.sp,
        textAlign = TextAlign.Center
    )
}

@Composable
fun LoadingItem() {
    Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier
                .size(22.dp)
                .semantics { contentDescription = "正在加载" },
            strokeWidth = 2.dp,
            indicatorColor = TiebaColors.Primary
        )
    }
}

/**
 * 穿戴端暗色胶囊微光骨架条 (Shimmer Capsule)
 * 轻量呼吸微光动画，防假死等待体验
 */
@Composable
fun ShimmerCapsule(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = TiebaShapes.Pill
) {
    val transition = rememberInfiniteTransition(label = "shimmerTransition")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerProgress"
    )
    val shimmerColor = androidx.compose.ui.graphics.lerp(
        start = Color(0xFF141720),
        stop = Color(0xFF262C3A),
        fraction = progress
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(shimmerColor)
    )
}

@Composable
fun ThreadCardSkeleton() {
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
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShimmerCapsule(modifier = Modifier.width(52.dp).height(16.dp), shape = TiebaShapes.Badge)
            ShimmerCapsule(modifier = Modifier.width(36.dp).height(16.dp), shape = TiebaShapes.Pill)
        }
        ShimmerCapsule(modifier = Modifier.fillMaxWidth(0.9f).height(16.dp))
        ShimmerCapsule(modifier = Modifier.fillMaxWidth(0.58f).height(14.dp))
        ShimmerCapsule(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = TiebaShapes.SubCard
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(top = 2.dp)
        ) {
            ShimmerCapsule(modifier = Modifier.size(6.dp), shape = TiebaShapes.Pill)
            ShimmerCapsule(modifier = Modifier.width(64.dp).height(12.dp))
        }
    }
}

@Composable
fun PostCardSkeleton(isOp: Boolean = false) {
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ShimmerCapsule(modifier = Modifier.width(48.dp).height(16.dp), shape = TiebaShapes.MicroBadge)
            ShimmerCapsule(modifier = Modifier.width(80.dp).height(14.dp))
        }
        ShimmerCapsule(modifier = Modifier.fillMaxWidth().height(14.dp))
        ShimmerCapsule(modifier = Modifier.fillMaxWidth(0.92f).height(14.dp))
        ShimmerCapsule(modifier = Modifier.fillMaxWidth(0.65f).height(14.dp))
    }
}

@Composable
fun ForumItemCardSkeleton() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TiebaShapes.SubCard)
            .background(TiebaColors.SurfaceCardGradient)
            .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.SubCard)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShimmerCapsule(modifier = Modifier.width(90.dp).height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ShimmerCapsule(modifier = Modifier.width(36.dp).height(16.dp), shape = TiebaShapes.Badge)
                ShimmerCapsule(modifier = Modifier.width(42.dp).height(16.dp), shape = TiebaShapes.Badge)
            }
        }
    }
}

@Composable
fun ErrorItem(message: String, retry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TiebaShapes.SubCard)
            .background(TiebaColors.AccentRoseContainer)
            .border(0.8.dp, TiebaColors.RoseRimLightBorder, TiebaShapes.SubCard)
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
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .defaultMinSize(minHeight = 48.dp)
                .clip(TiebaShapes.Pill)
                .background(TiebaColors.SurfaceCardGradient)
                .border(0.8.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Pill)
                .wearBounceClick(onClick = onLoadMore)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("↓", fontSize = 13.sp, color = TiebaColors.Primary, fontWeight = FontWeight.Bold)
                Text("加载下一页", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = TiebaColors.TextPrimary)
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("— 已经到底了 —", fontSize = 11.sp, color = TiebaColors.TextCaption)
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
            .defaultMinSize(minHeight = 48.dp)
            .clip(TiebaShapes.Pill)
            .background(TiebaColors.SurfaceCardElevated)
            .border(0.8.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Pill)
            .wearBounceClick(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "回到顶部" }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("↑ 回到顶部", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TiebaColors.Primary)
    }
}

@Composable
fun ThreadCard(thread: ThreadSummary, onClick: () -> Unit, onImage: (String) -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TiebaShapes.Card)
            .background(TiebaColors.SurfaceCardGradient)
            .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.Card)
            .wearBounceClick(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 顶部复杂功能徽章行：吧名徽章 + 回复气泡微标
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(TiebaShapes.Badge)
                    .background(TiebaColors.PrimaryContainer)
                    .border(0.6.dp, TiebaColors.PrimaryRimLightBorder, TiebaShapes.Badge)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text("#", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TiebaColors.Primary)
                    Text(
                        text = thread.forumName.ifBlank { "贴吧" },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TiebaColors.Primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(TiebaShapes.Pill)
                    .background(TiebaColors.SurfaceHighlight)
                    .border(0.6.dp, TiebaColors.RimLightBorder, TiebaShapes.Pill)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text("💬", fontSize = 9.sp)
                    Text(
                        text = "${thread.replyCount}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TiebaColors.TextSecondary
                    )
                }
            }
        }

        // 标题
        Text(
            text = thread.title.ifBlank { "无标题帖子" },
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TiebaColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        // 摘要
        if (thread.summary.isNotBlank() && thread.summary != thread.title) {
            Text(
                text = thread.summary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = TiebaColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 缩略图
        thread.media.firstOrNull()?.let { WatchImage(it, onImage) }

        // 底部作者
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(top = 1.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(TiebaShapes.Pill)
                    .background(TiebaColors.AccentMint)
            )
            Text(
                text = thread.author.label,
                fontSize = 10.5.sp,
                color = TiebaColors.TextMuted,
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
    val request = remember(url, context) {
        ImageRequest.Builder(context)
            .data(url)
            .size(466, 466)
            .crossfade(false)
            .build()
    }
    val ratio = if (media.width > 0 && media.height > 0) (media.width.toFloat() / media.height).coerceIn(0.9f, 1.8f) else 1.5f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AsyncImage(
            model = request,
            contentDescription = "点击查看大图",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(TiebaShapes.SubCard)
                .background(TiebaColors.SurfaceHighlight)
                .border(0.8.dp, TiebaColors.RimLightBorder, TiebaShapes.SubCard)
                .clickable { onImage(com.tiebalite.watch.proto.TiebaProto.toOriginalImageUrl(media.url.ifBlank { url })) },
            contentScale = ContentScale.Crop
        )
        if (media.type == MediaType.VIDEO) {
            Text("暂不支持手表播放", fontSize = 10.sp, color = TiebaColors.TextMuted)
        }
    }
}

/**
 * 手表端极简纯黑白二维码渲染组件
 * 用于局域网配网，手机一扫即开输入页面
 */
@Composable
fun QrCodeImage(
    content: String,
    modifier: Modifier = Modifier,
    sizeDp: androidx.compose.ui.unit.Dp = 120.dp
) {
    val qr = remember(content) {
        if (content.isNotBlank() && content.startsWith("http")) {
            runCatching {
                com.tiebalite.watch.util.QrCode.encodeText(content, com.tiebalite.watch.util.QrCode.Ecc.LOW)
            }.getOrNull()
        } else null
    }
    if (qr == null) return

    val quietZone = 2
    val moduleCount = qr.size + quietZone * 2
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val cellSize = size.minDimension / moduleCount
            val offsetX = (size.width - cellSize * moduleCount) / 2f
            val offsetY = (size.height - cellSize * moduleCount) / 2f
            for (y in 0 until qr.size) {
                for (x in 0 until qr.size) {
                    if (qr.getModule(x, y)) {
                        drawRect(
                            color = Color.Black,
                            topLeft = androidx.compose.ui.geometry.Offset(
                                offsetX + (x + quietZone) * cellSize,
                                offsetY + (y + quietZone) * cellSize
                            ),
                            size = androidx.compose.ui.geometry.Size(cellSize + 0.4f, cellSize + 0.4f)
                        )
                    }
                }
            }
        }
    }
}

