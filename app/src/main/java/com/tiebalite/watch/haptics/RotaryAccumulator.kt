package com.tiebalite.watch.haptics

import kotlin.math.abs

/**
 * 表冠步进位移累加器与触感防抖器 (Rotary Step Accumulator)
 *
 * 针对 Wear OS / ColorOS Watch 物理旋转表冠：
 * 1. 设定物理步进门限（推荐 12dp~20dp，默认 14dp 像素阈值）。
 * 2. 累计旋转位移达到阈值时才派发一次微振（单格对齐 1 振）并立即清零计数器。
 * 3. 兼顾单格轻拨的即时触感响应，并消除高速旋拨或快速飞滑时马达高频连震、粘滞杂音与电机啸叫。
 */
class RotaryAccumulator(
    var threshold: Float = DEFAULT_THRESHOLD,
    private val onTick: () -> Unit = {}
) {
    companion object {
        const val DEFAULT_THRESHOLD = 14f
        const val MIN_RECOMMENDED_THRESHOLD = 12f
        const val MAX_RECOMMENDED_THRESHOLD = 20f
    }

    private var accumulated = 0f

    val currentAccumulated: Float
        get() = accumulated

    /**
     * 接收旋转位移增量。
     * 当累计偏移达到 [threshold] 时触发 [onTick] 并重置累加器。
     * @return 达到阈值触发了震动步进返回 true，否则返回 false
     */
    fun onDelta(delta: Float): Boolean {
        if (abs(delta) < 0.001f) return false
        accumulated += abs(delta)
        if (accumulated >= threshold) {
            accumulated = 0f
            onTick()
            return true
        }
        return false
    }

    /**
     * 重置累计位移计数器
     */
    fun reset() {
        accumulated = 0f
    }
}
