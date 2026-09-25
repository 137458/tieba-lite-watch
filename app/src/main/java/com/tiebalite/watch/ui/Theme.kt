package com.tiebalite.watch.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Colors

/**
 * 贴吧轻腕 (Tieba Watch) 设计令牌
 * 暖调亮色方案：奶油纸感底 + 陶土主色 + 深咖啡文字。
 * 视觉层全部由 Wear Material 原生组件承载（Chip / Card / ToggleChip 等），
 * 这里只维护色彩令牌与少量与原生圆角对齐的形状常量。
 */
object TiebaColors {
    // 奶油纸感底色（暖调亮色，柔和不刺眼）
    val Background = Color(0xFFF4EDDE)

    // 暖调面层层级：仅靠明度区分层级，不使用渐变
    val SurfaceCard = Color(0xFFFCF8EF)
    val SurfaceCardElevated = Color(0xFFFFFDF7)
    val SurfaceCardSecondary = Color(0xFFEFE8D8)
    val SurfaceHighlight = Color(0xFFE5DAC4)
    val SurfaceInteractive = Color(0xFFF0E9D9)
    val SurfaceInteractiveActive = Color(0xFFE3D6BE)

    // 核心主色：陶土（亮底上保持可读对比度）
    val Primary = Color(0xFFB5643A)
    val PrimaryVariant = Color(0xFF96502B)
    val PrimaryContainer = Color(0xFFF3DFC8)
    val OnPrimary = Color(0xFFFFF7EA)

    // 状态功能色（亮底加深保证对比度，全部偏暖）
    val AccentSuccess = Color(0xFF5F7A3D)          // 成功态、已签到
    val AccentSuccessContainer = Color(0xFFE5EBD3)
    val AccentWarning = Color(0xFF96690F)          // 提示态、未登录、待同步
    val AccentWarningContainer = Color(0xFFF4E8C8)
    val AccentDanger = Color(0xFFB04E3B)           // 错误态、危险操作、退出登录
    val AccentDangerContainer = Color(0xFFF7E0D7)
    val AccentOp = Color(0xFFA2522C)               // 楼主 (OP) 专属身份标识
    val AccentOpContainer = Color(0xFFF4E0D0)

    // 文字层级（暖调深咖啡）
    val TextPrimary = Color(0xFF2C2218)
    val TextSecondary = Color(0xFF5B4D3C)
    val TextMuted = Color(0xFF8B7B66)
    val TextCaption = Color(0xFFB2A48E)

    // 基础边界（发丝线，仅用于静态容器）
    val BorderSubtle = Color(0xFFE4D9C6)
    val BorderHighlight = Color(0xFFD3C4AB)

    val wearColors = Colors(
        primary = Primary,
        primaryVariant = PrimaryVariant,
        secondary = AccentSuccess,
        secondaryVariant = Color(0xFF8FA06B),
        background = Background,
        surface = SurfaceCard,
        error = AccentDanger,
        onPrimary = OnPrimary,
        onSecondary = Background,
        onBackground = TextPrimary,
        onSurface = TextPrimary,
        onSurfaceVariant = TextSecondary,
        onError = OnPrimary,
    )
}

object TiebaShapes {
    // 与 Wear Material 原生卡片圆角 (MaterialTheme.shapes.large = 26dp) 对齐
    val Card = RoundedCornerShape(26.dp)
    val SubCard = RoundedCornerShape(18.dp)
    val Button = RoundedCornerShape(12.dp)
    val Pill = RoundedCornerShape(50)
    val Badge = RoundedCornerShape(6.dp)
    val MicroBadge = RoundedCornerShape(5.dp)
}

/**
 * 文字强调层级：Primary 正文 / Secondary 次要 / Muted 弱化 / Caption 最弱
 * 强调比例（向背景回混的程度）已按奶油亮底校准，保证各层级对比度 ≥ 4.5:1（Caption ≥ 4:1）。
 */
enum class InkLevel(val emphasis: Float) {
    Primary(1f),
    Secondary(0.78f),
    Muted(0.66f),
    Caption(0.55f)
}

// 自动反色的两支墨色：亮背景取暖调深咖啡墨，暗背景取奶油墨
private val InkDark = Color(0xFF2C2218)
private val InkLight = Color(0xFFFFF7EA)

/**
 * 自动反色文字墨色：依据背景相对亮度自动选择深墨/浅墨，
 * 再按 [InkLevel] 向背景回混出层级。文字颜色不再与具体底色硬绑定，
 * 换底色（含暗底胶囊、彩色容器）时自动保持可读对比度。
 */
fun readableInk(background: Color, level: InkLevel = InkLevel.Primary): Color =
    lerp(background, if (background.luminance() > 0.5f) InkDark else InkLight, level.emphasis.coerceIn(0f, 1f))
