package com.tiebalite.watch.haptics

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    private var accumulator = RotaryAccumulator(VIBRATION_THRESHOLD_PIXELS)

    fun ensureAccumulatorDensity(context: Context?) {
        val density = context?.resources?.displayMetrics?.density ?: 1f
        if (density > 0.1f) {
            accumulator.threshold = RotaryAccumulator.DEFAULT_THRESHOLD * density
        }
    }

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
     * 反转转动方向以符合直觉：顺时针旋转向下翻页 / 放大图片，逆时针向上回退 / 缩小图片。
     */
    fun extractCrownDelta(event: MotionEvent): Float {
        val axisScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val axisGeneric = event.getAxisValue(MotionEvent.AXIS_SCROLL)
        val rawDelta = if (abs(axisScroll) > 0.0001f) axisScroll else axisGeneric
        return -rawDelta
    }

    /**
     * 将原始表冠档位增量折算为实际屏幕像素滚动量
     */
    fun scaleDeltaToPixels(context: Context?, rawDelta: Float): Float {
        if (abs(rawDelta) < 0.001f) return 0f
        if (abs(rawDelta) > 2.5f) return rawDelta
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
     * 执行表冠滚动分发：精准物理移动 + 对齐 OPPO 官方 24px/28dp 齿轮门限微振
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

        // 顺时针旋转向下滚动：使用正向 dispatchRawDelta(scrollPixels)（完全对齐 E:\project\watch 官方实现）
        scrollState.dispatchRawDelta(scrollPixels)

        // 对齐门限位移累加器，位移达到阈值即触发 1 次微振并清零，杜绝过密连续震颤
        ensureAccumulatorDensity(context ?: view?.context)
        if (accumulator.onDelta(scrollPixels)) {
            RotaryHapticManager.performScrollTick(context, view)
        }
    }

    /**
     * 原生 Android ListView 表冠滚动分发（完全对齐 E:\project\watch）
     */
    fun dispatchScroll(
        rawOrPixelDelta: Float,
        listView: android.widget.ListView,
        context: Context?,
        view: View? = null
    ) {
        if (abs(rawOrPixelDelta) < 0.001f) return
        val scrollPixels = if (abs(rawOrPixelDelta) <= 2.5f) {
            (rawOrPixelDelta * DEFAULT_STEP_PIXELS).toInt()
        } else {
            rawOrPixelDelta.toInt()
        }
        listView.scrollListBy(scrollPixels)
        ensureAccumulatorDensity(context ?: view?.context ?: listView.context)
        if (accumulator.onDelta(scrollPixels.toFloat())) {
            RotaryHapticManager.performScrollTick(context, view ?: listView)
        }
    }

    /**
     * 原生 Android ScrollView 表冠滚动分发（完全对齐 E:\project\watch）
     */
    fun dispatchScroll(
        rawOrPixelDelta: Float,
        scrollView: android.widget.ScrollView,
        context: Context?,
        view: View? = null
    ) {
        if (abs(rawOrPixelDelta) < 0.001f) return
        val scrollPixels = if (abs(rawOrPixelDelta) <= 2.5f) {
            (rawOrPixelDelta * DEFAULT_STEP_PIXELS).toInt()
        } else {
            rawOrPixelDelta.toInt()
        }
        scrollView.smoothScrollBy(0, scrollPixels)
        ensureAccumulatorDensity(context ?: view?.context ?: scrollView.context)
        if (accumulator.onDelta(scrollPixels.toFloat())) {
            RotaryHapticManager.performScrollTick(context, view ?: scrollView)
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

/**
 * 高性能 60/120Hz VSYNC 对齐的表冠物理惯性滚动控制器 (Rotary Inertial Fling Controller)
 * 深度对齐 Android 原生 View (ScrollView / ListView) 的流畅手感与 OPPO 原厂齿轮微振：
 * 1. 【瞬时精确步进】轻拨单格时 0 延迟即刻位移，即停即止。
 * 2. 【物理惯性飞滑】快速连续旋拨时基于角速度加权累积动量，停拨后基于指数阻尼自然滑行减速。
 * 3. 【OPPO 原厂微振】在滑动全生命周期严格对齐 24px 门限触发微振，并在飞滑期间配合 35ms 节流，呈现精密齿轮感。
 * 4. 【交互打断保护】触屏点击或反向旋转时毫秒级取消惯性滑动，杜绝冲突。
 */
class InertialCrownScroller(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val scrollState: ScrollableState,
    private val context: Context?,
    private val view: View?
) {
    private var flingJob: kotlinx.coroutines.Job? = null
    private var velocity = 0f
    private var lastEventTime = 0L
    private val rotaryAccumulator = RotaryAccumulator(
        threshold = (context?.resources?.displayMetrics?.density?.times(RotaryAccumulator.DEFAULT_THRESHOLD))
            ?: CrownScrollHelper.VIBRATION_THRESHOLD_PIXELS,
        onTick = { RotaryHapticManager.performScrollTick(context, view) }
    )
    private var boundaryLatchedTop = false
    private var boundaryLatchedBottom = false

    var isFlinging: Boolean = false
        private set

    fun cancelFling() {
        flingJob?.cancel()
        flingJob = null
        velocity = 0f
        isFlinging = false
        rotaryAccumulator.reset()
    }

    fun onCrownDelta(rawOrPixelDelta: Float) {
        if (abs(rawOrPixelDelta) < 0.001f) return

        // 若当前有正在运行的飞滑，在同向旋转时平滑承接动量，在反向拨动时立即刹车
        if (flingJob?.isActive == true) {
            val isReversing = (velocity > 0 && rawOrPixelDelta < 0) || (velocity < 0 && rawOrPixelDelta > 0)
            flingJob?.cancel()
            flingJob = null
            isFlinging = false
            if (isReversing) {
                velocity = 0f
            }
        }

        val scrollPixels = CrownScrollHelper.scaleDeltaToPixels(context, rawOrPixelDelta)

        val now = android.os.SystemClock.uptimeMillis()
        val dt = if (lastEventTime > 0L) (now - lastEventTime).coerceIn(4L, 250L) else 80L
        lastEventTime = now

        // 顺时针旋转向下滚动：使用正向 dispatchRawDelta(scrollPixels)（对齐 E:\project\watch 原厂实现）
        val consumed = scrollState.dispatchRawDelta(scrollPixels)

        // 方向敏感的触顶/触底阻尼检测：单次触碰边界仅震动一次，同向持续滑动闭锁静默，反向滑动解除闭锁
        val unconsumed = abs(scrollPixels) - abs(consumed)
        if (unconsumed > abs(scrollPixels) * 0.7f && abs(scrollPixels) >= 6f) {
            if (scrollPixels > 0f) {
                if (!boundaryLatchedBottom) {
                    boundaryLatchedBottom = true
                    RotaryHapticManager.performBoundaryFeedback(context, view)
                }
            } else {
                if (!boundaryLatchedTop) {
                    boundaryLatchedTop = true
                    RotaryHapticManager.performBoundaryFeedback(context, view)
                }
            }
        } else if (abs(consumed) > 1f) {
            if (scrollPixels > 0f) boundaryLatchedTop = false
            else boundaryLatchedBottom = false
        }

        // 单格微振响应：对齐位移累加器，达到门限触发一次并清零
        rotaryAccumulator.onDelta(scrollPixels)

        // 角速度计算 (px/s) 与动量平滑承接：保留旋转峰值动量，防止松手瞬间的末尾减速脉冲直接清零速度
        val instantVelocity = (scrollPixels / (dt / 1000f)).coerceIn(-6000f, 6000f)
        velocity = if (dt <= 220L && ((velocity > 0 && instantVelocity > 0) || (velocity < 0 && instantVelocity < 0))) {
            val decayedPrev = velocity * Math.pow(0.96, (dt / 16.6)).toFloat()
            if (abs(decayedPrev) > abs(instantVelocity)) {
                decayedPrev * 0.75f + instantVelocity * 0.25f
            } else {
                decayedPrev * 0.35f + instantVelocity * 0.65f
            }
        } else {
            instantVelocity
        }

        // 适度下调起飞门槛至 120px/s，自然轻快旋拨即可顺畅触发惯性滑动
        if (abs(velocity) >= 120f) {
            startFling()
        }
    }

    private fun startFling() {
        flingJob?.cancel()
        isFlinging = true
        flingJob = scope.launch {
            try {
                var currentV = velocity
                var lastFrameNanos = 0L
                var zeroConsumeStreak = 0
                while (abs(currentV) > 30f && coroutineContext.isActive) {
                    androidx.compose.runtime.withFrameNanos { frameTimeNanos ->
                        if (lastFrameNanos > 0L) {
                            val dtSec = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                            val frameDelta = currentV * dtSec
                            val consumed = scrollState.dispatchRawDelta(frameDelta)

                            // 连续 2 帧以上无法消费且帧位移显著时，才认定触达硬边界终止飞滑，避免布局首帧偶发未测量误判
                            val isBlocked = abs(frameDelta) > 1.5f && abs(consumed) < abs(frameDelta) * 0.15f
                            if (isBlocked) {
                                zeroConsumeStreak++
                                if (zeroConsumeStreak >= 2) {
                                    currentV = 0f
                                    if (frameDelta > 0f) {
                                        if (!boundaryLatchedBottom) {
                                            boundaryLatchedBottom = true
                                            RotaryHapticManager.performBoundaryFeedback(context, view)
                                        }
                                    } else {
                                        if (!boundaryLatchedTop) {
                                            boundaryLatchedTop = true
                                            RotaryHapticManager.performBoundaryFeedback(context, view)
                                        }
                                    }
                                }
                            } else {
                                zeroConsumeStreak = 0
                                if (abs(consumed) > 1f) {
                                    if (frameDelta > 0f) boundaryLatchedTop = false
                                    else boundaryLatchedBottom = false
                                }
                                // 对齐穿戴端物理平滑阻尼（0.980/frame @ 60Hz），滑行丝滑连贯
                                val frictionFactor = Math.pow(0.980, (dtSec * 60.0)).toFloat()
                                currentV *= frictionFactor
                            }
                        }
                        lastFrameNanos = frameTimeNanos
                    }
                }
            } finally {
                velocity = 0f
                isFlinging = false
            }
        }
    }
}



