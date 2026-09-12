package com.tiebalite.watch.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Colors

/**
 * 贴吧轻腕 (Tieba Watch) 穿戴端专属设计系统规范 (Design System Tokens)
 * 专为圆形 466x466 AMOLED 屏幕进行光学与能耗调优。
 */
object TiebaColors {
    // 纯黑底色：AMOLED 完全熄灭像素，消除黑边并极大节省电量
    val Background = Color(0xFF000000)

    // 层级卡片曲面
    val SurfaceCard = Color(0xFF131620)
    val SurfaceCardElevated = Color(0xFF181C28)
    val SurfaceCardSecondary = Color(0xFF161A24)
    val SurfaceHighlight = Color(0xFF1F2536)
    val SurfaceCardGradient = Brush.verticalGradient(
        listOf(Color(0xFF181C28), Color(0xFF10131B))
    )
    val SurfaceInteractive = Color(0xFF1A1F2C)
    val SurfaceInteractiveActive = Color(0xFF222B3D)

    // 核心主色调 (电光蓝，小屏高对比度防眩光)
    val Primary = Color(0xFF4DA1FF)
    val PrimaryVariant = Color(0xFF2575FC)
    val PrimaryContainer = Color(0xFF15253D)
    val PrimaryBorder = Color(0xFF284D7D)

    // 状态功能色
    val AccentMint = Color(0xFF38D39F)          // 成功态、已连接、已签到
    val AccentMintContainer = Color(0xFF132D23)
    val AccentMintBorder = Color(0xFF1D4A39)

    val AccentAmber = Color(0xFFFBBF24)         // 提示态、未登录、待同步
    val AccentAmberContainer = Color(0xFF332612)
    val AccentAmberBorder = Color(0xFF5A431E)

    val AccentRose = Color(0xFFF87171)          // 错误态、危险操作、退出登录
    val AccentRoseContainer = Color(0xFF2F161A)
    val AccentRoseBorder = Color(0xFF5A252C)

    val AccentPurple = Color(0xFFA78BFA)        // 楼主 (OP) 专属身份标识
    val AccentPurpleContainer = Color(0xFF241C38)
    val AccentPurpleBorder = Color(0xFF4A3870)

    // 文字层级
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF8A94A6)
    val TextCaption = Color(0xFF5B6577)

    // 边界微光与描边
    val BorderSubtle = Color(0xFF222736)
    val BorderHighlight = Color(0xFF2D354A)

    val wearColors = Colors(
        primary = Primary,
        primaryVariant = PrimaryVariant,
        secondary = AccentMint,
        background = Background,
        surface = SurfaceCard,
        error = AccentRose,
        onPrimary = Background,
        onSecondary = Background,
        onBackground = TextPrimary,
        onSurface = TextPrimary,
        onError = Background,
    )
}

object TiebaShapes {
    // 18dp 契合圆屏屏幕曲率的外部主要卡片
    val Card = RoundedCornerShape(18.dp)
    // 14dp 次级卡片与行动组件
    val SubCard = RoundedCornerShape(14.dp)
    // 12dp 按钮与交互单元
    val Button = RoundedCornerShape(12.dp)
    // 50% 完全胶囊状
    val Pill = RoundedCornerShape(50)
    // 6dp 微型信息徽章
    val Badge = RoundedCornerShape(6.dp)
    // 4dp 紧凑标签
    val MicroBadge = RoundedCornerShape(4.dp)
}
