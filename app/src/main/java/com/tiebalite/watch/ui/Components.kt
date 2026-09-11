package com.tiebalite.watch.ui

import androidx.compose.foundation.background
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
import com.tiebalite.watch.haptics.CrownScrollHelper
import com.tiebalite.watch.model.Media
import com.tiebalite.watch.model.MediaType
import com.tiebalite.watch.model.ThreadSummary

val ReadingMuted = Color(0xFFABB3BF)
private val ReadingSurface = Color(0xFF11151B)

@Composable
fun RotaryScalingLazyColumn(
    modifier: Modifier = Modifier,
    state: androidx.wear.compose.foundation.lazy.ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 0),
    showTimeText: Boolean = true,
    content: ScalingLazyListScope.() -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val view = LocalView.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black)) {
        val safeInset = maxWidth * 0.105f
        ScalingLazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onRotaryScrollEvent { event ->
                    CrownScrollHelper.handleRotaryScroll(event.verticalScrollPixels, state, context, view)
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        subtitle?.let { Text(it, fontSize = 11.sp, color = MaterialTheme.colors.primary, maxLines = 2, textAlign = TextAlign.Center) }
        Text(title, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
fun ActionChip(label: String, onClick: () -> Unit, secondary: String? = null) {
    Chip(onClick = onClick, label = { Text(label, maxLines = 2) },
        secondaryLabel = secondary?.let { { Text(it, fontSize = 11.sp) } },
        colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth())
}

@Composable
fun ReadingNote(text: String) {
    Text(text, modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp), color = ReadingMuted, fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
}

@Composable
fun LoadingItem() {
    Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

@Composable
fun ErrorItem(message: String, retry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        ReadingNote("— 已经到底了 —")
    }
}

@Composable
fun BackToTopChip(onClick: () -> Unit) {
    CompactChip(
        onClick = onClick,
        label = { Text("↑ 回到顶部", fontSize = 11.sp) },
        colors = ChipDefaults.secondaryChipColors()
    )
}

@Composable
fun ThreadCard(thread: ThreadSummary, onClick: () -> Unit, onImage: (String) -> Unit = {}) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(ReadingSurface).clickable(onClick = onClick).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${thread.forumName.ifBlank { "贴吧" }} · ${thread.replyCount} 回复", fontSize = 11.sp, color = MaterialTheme.colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(thread.title.ifBlank { "无标题帖子" }, fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (thread.summary.isNotBlank() && thread.summary != thread.title) Text(thread.summary, fontSize = 14.sp, lineHeight = 21.sp, color = ReadingMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        thread.media.firstOrNull()?.let { WatchImage(it, onImage) }
        Text(thread.author.label, fontSize = 11.sp, color = ReadingMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        AsyncImage(model = request, contentDescription = "点击查看图片", modifier = Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1D242D)).clickable { onImage(media.url.ifBlank { url }) }, contentScale = ContentScale.Crop)
        if (media.type == MediaType.VIDEO) Text("暂不支持手表播放", fontSize = 11.sp, color = ReadingMuted)
    }
}
