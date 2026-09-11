package com.tiebalite.watch.haptics

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.gestures.ScrollableState
import kotlin.math.abs

/**
 * OPPO Watch (ColorOS Watch / Wear OS) 表冠转动与触觉交互管理器
 * 源码完全对齐 E:\project\watch:
 * 1. 0 协程/0 队列：直接调用 dispatchRawDelta 同步位移，杜绝输入粘连与手势阻塞
 * 2. 每次转动同步触发 1 次微振（单格对齐 1 振）
 */
object CrownScrollHelper {

    const val DEFAULT_STEP_PIXELS = 40f
    const val VIBRATION_THRESHOLD_PIXELS = 24f

    @Volatile
    private var accumulatedDistance = 0f

    /**
     * 判断 MotionEvent 是否为表冠滚动事件
     */
    fun isCrownScrollEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_SCROLL) return false
        val source = event.source
        return (source and InputDevice.SOURCE_ROTARY_ENCODER) == InputDevice.SOURCE_ROTARY_ENCODER ||
                (source and InputDevice.SOURCE_CLASS_POINTER) != 0 ||
                (source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
    }

    /**
     * 极性归一化提取表冠旋转增量（顺时针向下滚动为正数 +，逆时针向上滚动为负数 -）
     * 严格对齐 E:\project\watch 逆向自 HeyLauncher 的官方规范：
     * 1. SOURCE_ROTARY_ENCODER：AXIS_SCROLL 向下顺时针旋转原生即为正数 (+)
     * 2. SOURCE_MOUSE / SOURCE_CLASS_POINTER：AXIS_VSCROLL 向下顺时针原生为负数 (-)，取反 (-) 后归一为正数 (+)
     */
    fun extractCrownDelta(event: MotionEvent): Float {
        if (event.action != MotionEvent.ACTION_SCROLL) return 0f
        val source = event.source

        val axisScroll = event.getAxisValue(MotionEvent.AXIS_SCROLL)
        val axisVScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)

        return if ((source and InputDevice.SOURCE_ROTARY_ENCODER) != 0 && abs(axisScroll) > 0.0001f) {
            axisScroll
        } else if (abs(axisVScroll) > 0.0001f) {
            -axisVScroll
        } else if (abs(axisScroll) > 0.0001f) {
            axisScroll
        } else {
            0f
        }
    }

    /**
     * 将原始表冠档位增量折算为实际屏幕像素滚动量
     */
    fun scaleDeltaToPixels(context: Context?, rawDelta: Float): Float {
        if (abs(rawDelta) < 0.0001f) return 0f
        val scrollFactor = if (context != null) {
            try {
                ViewConfiguration.get(context).scaledVerticalScrollFactor
            } catch (_: Throwable) {
                DEFAULT_STEP_PIXELS
            }
        } else {
            DEFAULT_STEP_PIXELS
        }
        val factor = if (scrollFactor > 1f) scrollFactor else DEFAULT_STEP_PIXELS
        return rawDelta * factor
    }

    /**
     * 执行表冠滚动分发：精准物理移动 + 对齐 OPPO 官方 24px 齿轮门限微振
     */
    fun dispatchScroll(
        rawOrPixelDelta: Float,
        scrollState: ScrollableState,
        context: Context?,
        view: View? = null
    ) {
        if (abs(rawOrPixelDelta) < 0.001f) return

        val scrollPixels = if (abs(rawOrPixelDelta) <= 2.5f) {
            rawOrPixelDelta * DEFAULT_STEP_PIXELS
        } else {
            rawOrPixelDelta
        }

        // 顺时针旋转向下滚动（scrollPixels > 0）：Compose 需传负向偏移 -scrollPixels 驱动内容上移翻页
        scrollState.dispatchRawDelta(-scrollPixels)

        // 对齐 OPPO 原厂 24px 齿轮门限累加，位移达到阈值即触发 1 次微振，杜绝过密连续震颤
        accumulatedDistance += abs(scrollPixels)
        if (accumulatedDistance >= VIBRATION_THRESHOLD_PIXELS) {
            accumulatedDistance = 0f
            RotaryHapticManager.performScrollTick(context, view)
        }
    }

    /**
     * 兼容快捷方法：处理 Compose onRotaryScrollEvent 或原始事件
     */
    fun handleRotaryScroll(
        pixelDelta: Float,
        scrollState: ScrollableState,
        context: Context?,
        view: View? = null
    ) {
        dispatchScroll(pixelDelta, scrollState, context, view)
    }

    /**
     * 计算表冠旋转缩放比例（指数缩放，5-6 格平滑遍历 1.0x - 4.0x）
     */
    fun calculateRotaryZoom(
        currentScale: Float,
        rawOrPixelDelta: Float,
        minScale: Float = 1f,
        maxScale: Float = 4f
    ): Float {
        if (abs(rawOrPixelDelta) < 0.001f) return currentScale
        val detents = if (abs(rawOrPixelDelta) <= 2.5f) {
            rawOrPixelDelta
        } else {
            rawOrPixelDelta / 36f
        }
        val zoomFactor = if (detents > 0f) {
            1f + (abs(detents) * 0.28f).coerceAtMost(0.8f)
        } else {
            1f / (1f + (abs(detents) * 0.28f).coerceAtMost(0.8f))
        }
        return (currentScale * zoomFactor).coerceIn(minScale, maxScale)
    }
}

fun MotionEvent.isCrownScrollEvent(): Boolean = CrownScrollHelper.isCrownScrollEvent(this)
fun MotionEvent.getCrownScrollDelta(): Float = CrownScrollHelper.extractCrownDelta(this)

/**
 * 全局物理表冠事件总线
 * 彻底解决 Wear OS Compose 中 Focus 丢失导致 onRotaryScrollEvent 失效的顽疾。
 * Activity 层捕获 GenericMotionEvent 后直通当前活跃屏幕，确保旋转与震动 100% 稳定触发。
 */
object RotaryBus {
    private val consumers = java.util.Collections.synchronizedList(mutableListOf<(delta: Float) -> Boolean>())

    fun register(consumer: (delta: Float) -> Boolean): () -> Unit {
        consumers.add(consumer)
        return {
            consumers.remove(consumer)
        }
    }

    fun setConsumer(consumer: ((delta: Float) -> Boolean)?): () -> Unit {
        if (consumer == null) return {}
        return register(consumer)
    }

    fun dispatch(delta: Float): Boolean {
        val current = synchronized(consumers) { consumers.lastOrNull() } ?: return false
        return current.invoke(delta)
    }
}


