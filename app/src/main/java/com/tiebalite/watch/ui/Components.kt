package com.tiebalite.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.AppCard
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipColors
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.TimeTextDefaults
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tiebalite.watch.ScrollPosition
import com.tiebalite.watch.haptics.CrownScrollHelper
import com.tiebalite.watch.haptics.CrownScrollTarget
import com.tiebalite.watch.haptics.CrownScrollTargetRegistry
import com.tiebalite.watch.haptics.RotaryHapticManager
import com.tiebalite.watch.model.Media
import com.tiebalite.watch.model.Emoji
import com.tiebalite.watch.model.MediaType
import com.tiebalite.watch.model.ThreadSummary

val LocalIsActiveScreen = compositionLocalOf { true }

/**
 * 正文内联表情图：与文字同排混流，高度跟随当前字号
 *
 * 表情资源来自贴吧 CDN，解码上限按 2 倍屏幕密度预留，尺寸随正文缩放，
 * 高度按行高 1.15 倍对齐文字基线区域，避免撑破行距。
 */
@Composable
fun InlineEmoji(emoji: Emoji, fontSize: Int) {
    val context = LocalContext.current
    val request = remember(emoji.url, context) {
        ImageRequest.Builder(context)
            .data(emoji.url)
            .size(96, 96)
            .crossfade(false)
            .build()
    }
    val side = (fontSize * 1.15f).dp
    AsyncImage(
        model = request,
        contentDescription = emoji.label,
        modifier = Modifier
            .size(side)
            .padding(horizontal = 1.dp),
        contentScale = ContentScale.Fit
    )
}

/**
 * 正文排版：把表情占位标记换成内联表情图，普通文字保持原样
 *
 * 无表情时直接走纯文本路径，不产生额外的 AnnotatedString 分配。
 */
@Composable
fun PostBodyText(
    content: String,
    placeholders: List<Emoji>,
    fontSize: Int,
    lineHeightMultiplier: Float = 1.55f,
    modifier: Modifier = Modifier
) {
    val lineHeight = (fontSize * lineHeightMultiplier).sp
    // 有占位标记就必须走内联路径，即使 placeholders 意外为空（分块缓存复用等异常），
    // 否则私用区字符会以纯文本渲染成生僻豆腐块
    if (placeholders.isEmpty() && !content.contains(com.tiebalite.watch.proto.TiebaProto.EMOJI_TOKEN)) {
        Text(
            text = content.trim(),
            fontSize = fontSize.sp,
            lineHeight = lineHeight,
            color = TiebaColors.TextPrimary,
            modifier = modifier.fillMaxWidth()
        )
        return
    }
    val annotated = remember(content, placeholders) { buildEmojiAnnotated(content, placeholders) }
    val emojiSize = (fontSize * 1.15f).sp
    Text(
        text = annotated,
        fontSize = fontSize.sp,
        lineHeight = lineHeight,
        color = TiebaColors.TextPrimary,
        inlineContent = placeholders.associate { emoji ->
            emoji.name to InlineTextContent(
                Placeholder(width = emojiSize, height = emojiSize, placeholderVerticalAlign = PlaceholderVerticalAlign.Center)
            ) {
                InlineEmoji(emoji, fontSize)
            }
        },
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * 点击时刻的一次瞬态齿轮触感确认，延续原有按压触觉反馈
 */
@Composable
internal fun rememberHapticTick(): () -> Unit {
    val context = LocalContext.current
    val view = LocalView.current
    return remember(context, view) { { RotaryHapticManager.performScrollTick(context, view) } }
}

/** 表层强调 Chip：暖棕底 + 米白文字（列表项、次级动作） */
@Composable
internal fun surfaceChipColors(
    backgroundColor: Color = TiebaColors.SurfaceCard,
    contentColor: Color = TiebaColors.TextPrimary,
    secondaryContentColor: Color = TiebaColors.TextMuted,
): ChipColors = ChipDefaults.chipColors(
    backgroundColor = backgroundColor,
    contentColor = contentColor,
    secondaryContentColor = secondaryContentColor,
    iconColor = contentColor,
)

/**
 * 带位置记忆的穿戴列表状态：离开页面时记下居中项，再次进入时精确复位
 *
 * 帖子楼层与楼中楼回复动辄数十上百条，看完退出再进来重新从顶部开始翻找代价很高，
 * 因此按路由键记忆位置。两个细节：
 * 1. 数据是异步到达的，首帧项数为 0 会把初值钳到顶部，所以列表就绪后（[contentReady]）
 *    再补一次精确复位，保证深层位置也能落到正确项上；
 * 2. 只在离开时写入一次，滚动过程中不做任何记录，避免高频状态写入拖慢滚动。
 *
 * @param memoryKey 路由键，不同帖子/楼中楼必须不同，否则会互相覆盖
 * @param contentReady 列表数据是否已就绪（用于判定补复位时机）
 */
@Composable
fun rememberPositionedListState(
    memoryKey: String,
    contentReady: Boolean,
    loadPosition: (String) -> ScrollPosition?,
    savePosition: (String, ScrollPosition) -> Unit
): ScalingLazyListState {
    val restored = remember(memoryKey) { loadPosition(memoryKey) }
    val state = rememberScalingLazyListState(
        initialCenterItemIndex = restored?.index ?: 0,
        initialCenterItemScrollOffset = restored?.offset ?: 0
    )
    var applied by remember(memoryKey) { mutableStateOf(restored == null) }
    LaunchedEffect(memoryKey, contentReady) {
        val target = restored
        if (!applied && target != null && contentReady) {
            applied = true
            state.scrollToItem(target.index, target.offset)
        }
    }
    DisposableEffect(memoryKey) {
        onDispose {
            savePosition(
                memoryKey,
                ScrollPosition(state.centerItemIndex, state.centerItemScrollOffset)
            )
        }
    }
    return state
}

@Composable
fun RotaryScalingLazyColumn(
    modifier: Modifier = Modifier,
    state: ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 0),
    showTimeText: Boolean = true,
    content: ScalingLazyListScope.() -> Unit
) {
    val isActiveScreen = LocalIsActiveScreen.current
    val context = LocalContext.current

    // 表冠滚动目标注册：Activity 顶层管线（正/反相偏好后）直接寻址本页滚动
    // （线性步进 + 24px 门限齿轮微振 + 松冠惯性滑动），替代依赖原生焦点存活的旧通路 ——
    // 后者在焦点迁移或 SwipeToDismiss 过渡期会使事件丢失，造成表冠无响应、无振感。
    // 仅前台页面持有目标：过渡期背景页保持注销，避免旧页面误抢当前前台的事件流。
    DisposableEffect(state, context, isActiveScreen) {
        if (!isActiveScreen) {
            return@DisposableEffect onDispose {}
        }
        val target = CrownScrollTarget { delta ->
            CrownScrollHelper.dispatchScroll(delta, state, context)
            true
        }
        CrownScrollTargetRegistry.activate(target)
        onDispose { CrownScrollTargetRegistry.deactivate(target) }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val safeInset = maxWidth * 0.105f
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(start = safeInset, end = safeInset, top = maxHeight * 0.20f, bottom = maxHeight * 0.30f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            scalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 0.88f, edgeAlpha = 0.85f),
            autoCentering = null,
            content = content,
        )

        // 上下边缘向背景色渐隐：主题色自适应（原生 Vignette 仅支持黑色渐变，亮色主题下不适用）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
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
                    Brush.verticalGradient(
                        listOf(Color.Transparent, TiebaColors.Background)
                    )
                )
        )

        if (showTimeText) {
            // 曲面时间文字不继承主题文字色（默认近白），亮色主题下需显式指定
            TimeText(
                modifier = Modifier.align(Alignment.TopCenter),
                timeTextStyle = TimeTextDefaults.timeTextStyle(color = TiebaColors.TextPrimary)
            )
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
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        subtitle?.let {
            Text(
                text = it,
                fontSize = 11.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Medium,
                color = readableInk(TiebaColors.Background, InkLevel.Muted),
                textAlign = TextAlign.Center
            )
        }
        Text(
            text = title,
            fontSize = 19.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.Bold,
            color = readableInk(TiebaColors.Background),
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
    accent: Boolean = false,
) {
    val tick = rememberHapticTick()
    Chip(
        onClick = { tick(); onClick() },
        modifier = modifier.fillMaxWidth(),
        colors = if (accent) ChipDefaults.primaryChipColors() else surfaceChipColors(),
        label = {
            Text(
                text = label,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        secondaryLabel = if (secondary != null) {
            {
                Text(
                    text = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else null
    )
}

@Composable
fun ReadingNote(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        color = readableInk(TiebaColors.Background, InkLevel.Muted),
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

/** 静态骨架条：暖棕面层上的高亮占位，无动画，保持加载态的安静感 */
@Composable
private fun SkeletonBar(
    height: Dp,
    modifier: Modifier = Modifier,
    widthFraction: Float? = null,
    shape: Shape = TiebaShapes.Pill,
) {
    val m = if (widthFraction != null) modifier.fillMaxWidth(widthFraction) else modifier
    Box(
        modifier = m
            .height(height)
            .clip(shape)
            .background(TiebaColors.SurfaceHighlight)
    )
}

@Composable
fun ThreadCardSkeleton() {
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
            SkeletonBar(height = 13.dp, modifier = Modifier.width(56.dp), shape = TiebaShapes.MicroBadge)
            SkeletonBar(height = 11.dp, modifier = Modifier.width(44.dp), shape = TiebaShapes.MicroBadge)
        }
        SkeletonBar(height = 15.dp, widthFraction = 0.86f, shape = TiebaShapes.SubCard)
        SkeletonBar(height = 15.dp, widthFraction = 0.55f, shape = TiebaShapes.SubCard)
        SkeletonBar(height = 64.dp, widthFraction = 1f, shape = TiebaShapes.Button)
        SkeletonBar(height = 11.dp, modifier = Modifier.width(88.dp), shape = TiebaShapes.MicroBadge)
    }
}

@Composable
fun PostCardSkeleton(isOp: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TiebaShapes.Card)
            .background(if (isOp) TiebaColors.SurfaceCardElevated else TiebaColors.SurfaceCard)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SkeletonBar(height = 13.dp, modifier = Modifier.width(48.dp), shape = TiebaShapes.MicroBadge)
            SkeletonBar(height = 12.dp, modifier = Modifier.width(80.dp), shape = TiebaShapes.MicroBadge)
        }
        SkeletonBar(height = 14.dp, widthFraction = 1f, shape = TiebaShapes.SubCard)
        SkeletonBar(height = 14.dp, widthFraction = 0.92f, shape = TiebaShapes.SubCard)
        SkeletonBar(height = 14.dp, widthFraction = 0.65f, shape = TiebaShapes.SubCard)
    }
}

@Composable
fun ForumItemCardSkeleton() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(TiebaShapes.Pill)
            .background(TiebaColors.SurfaceCard)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBar(height = 14.dp, modifier = Modifier.width(90.dp), shape = TiebaShapes.MicroBadge)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SkeletonBar(height = 12.dp, modifier = Modifier.width(34.dp), shape = TiebaShapes.MicroBadge)
                SkeletonBar(height = 12.dp, modifier = Modifier.width(42.dp), shape = TiebaShapes.MicroBadge)
            }
        }
    }
}

@Composable
fun ErrorItem(message: String, retry: () -> Unit) {
    val tick = rememberHapticTick()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TiebaShapes.SubCard)
            .background(TiebaColors.AccentDangerContainer)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = message,
            color = TiebaColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center
        )
        Chip(
            onClick = { tick(); retry() },
            modifier = Modifier.fillMaxWidth(),
            colors = surfaceChipColors(
                backgroundColor = TiebaColors.SurfaceCard,
                contentColor = TiebaColors.AccentDanger,
            ),
            label = { Text("重试", maxLines = 1) }
        )
    }
}

@Composable
fun LoadMoreChip(hasMore: Boolean, refreshing: Boolean, onLoadMore: () -> Unit) {
    if (refreshing) {
        LoadingItem()
    } else if (hasMore) {
        val tick = rememberHapticTick()
        Chip(
            onClick = { tick(); onLoadMore() },
            modifier = Modifier.fillMaxWidth(),
            colors = surfaceChipColors(backgroundColor = TiebaColors.SurfaceInteractive),
            label = { Text("加载下一页", maxLines = 1) }
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("没有更多了", fontSize = 11.sp, color = TiebaColors.TextCaption)
        }
    }
}

@Composable
fun BackToTopChip(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tick = rememberHapticTick()
    Chip(
        onClick = { tick(); onClick() },
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = "回到顶部" },
        colors = surfaceChipColors(backgroundColor = TiebaColors.SurfaceInteractive, contentColor = TiebaColors.Primary),
        label = { Text("回到顶部", maxLines = 1) }
    )
}

@Composable
fun ThreadCard(thread: ThreadSummary, onClick: () -> Unit, onImage: (String) -> Unit = {}) {
    val tick = rememberHapticTick()
    AppCard(
        onClick = { tick(); onClick() },
        modifier = Modifier.fillMaxWidth(),
        appName = {
            Text(
                text = thread.forumName.ifBlank { "贴吧" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        time = {
            Text(
                text = "${thread.replyCount} 回复",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        title = {
            Text(
                text = thread.title.ifBlank { "无标题帖子" },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (thread.summary.isNotBlank() && thread.summary != thread.title) {
                    Text(
                        text = thread.summary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = TiebaColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                thread.media.firstOrNull()?.let { WatchImage(it, onImage) }
                Text(
                    text = thread.author.label,
                    fontSize = 11.sp,
                    color = TiebaColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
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
                .clip(TiebaShapes.Button)
                .background(TiebaColors.SurfaceHighlight)
                .clickable { onImage(com.tiebalite.watch.proto.TiebaProto.toOriginalImageUrl(media.url.ifBlank { url })) },
            contentScale = ContentScale.Crop
        )
        if (media.type == MediaType.VIDEO) {
            Text("视频暂不支持手表播放", fontSize = 10.5.sp, color = TiebaColors.TextMuted)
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
    sizeDp: Dp = 120.dp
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
            .clip(TiebaShapes.Button)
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
