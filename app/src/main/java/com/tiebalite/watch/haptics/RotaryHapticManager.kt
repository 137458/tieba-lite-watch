package com.tiebalite.watch.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import java.lang.reflect.Method

/**
 * 表冠旋转与线性马达触觉管理器
 * 对齐 E:\project\watch 官方逆向实现：
 * 1. 优先调用 View 级 CLOCK_TICK（带 FLAG_IGNORE_VIEW_SETTING 与 FLAG_IGNORE_GLOBAL_SETTING），直接触发 ColorOS Watch 原厂表冠刻度感
 * 2. 备选直调 OPPO 底层私有 linearmotor 服务（Waveform 302）
 * 3. 通用 Android 8ms 瞬态脉冲保底
 */
object RotaryHapticManager {

    private const val TAG = "RotaryHaptic"

    @Volatile
    private var lastVibrateTime = 0L
    private const val MIN_TICK_INTERVAL_MS = 30L

    // OPPO Linearmotor 反射缓存
    @Volatile private var oplusLinearMotorInitialized = false
    private var oplusLinearMotorService: Any? = null
    private var oplusVibrateMethod: Method? = null
    private var oplusPrebuiltTickEffect: Any? = null
    private var oplusPrebuiltBoundaryEffect: Any? = null

    // 标准 Vibrator 缓存
    @Volatile private var cachedVibrator: Vibrator? = null
    @Volatile private var vibratorInitialized = false

    private val touchAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .build()
    }

    /**
     * 预初始化 OPPO 官方 Linearmotor 引擎
     */
    fun initOplusLinearmotor(context: Context) {
        if (oplusLinearMotorInitialized) return
        synchronized(this) {
            if (oplusLinearMotorInitialized) return
            try {
                val appContext = context.applicationContext
                val service = appContext.getSystemService("linearmotor")
                if (service != null) {
                    val serviceClass = service.javaClass
                    val hasMotorMethod = serviceClass.getMethod("hasLinearMotorVibrator").apply { isAccessible = true }
                    val hasMotor = hasMotorMethod.invoke(service) as? Boolean ?: false

                    if (hasMotor) {
                        oplusLinearMotorService = service
                        val builderClass = Class.forName("android.os.linearmotorvibrator.WaveformEffect\$Builder")
                        val buildMethod = builderClass.getMethod("build").apply { isAccessible = true }
                        val setStrengthMethod = builderClass.getMethod("setEffectStrength", Int::class.javaPrimitiveType).apply { isAccessible = true }
                        val setTypeMethod = builderClass.getMethod("setEffectType", Int::class.javaPrimitiveType).apply { isAccessible = true }
                        val setLoopMethod = builderClass.getMethod("setEffectLoop", Boolean::class.javaPrimitiveType).apply { isAccessible = true }

                        // 构造 302 官方表冠齿轮微振波形
                        val tickBuilder = builderClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
                        setStrengthMethod.invoke(tickBuilder, 2)
                        setTypeMethod.invoke(tickBuilder, 302)
                        setLoopMethod.invoke(tickBuilder, false)
                        oplusPrebuiltTickEffect = buildMethod.invoke(tickBuilder)

                        // 构造 301 触底边界波形
                        val boundaryBuilder = builderClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
                        setStrengthMethod.invoke(boundaryBuilder, 2)
                        setTypeMethod.invoke(boundaryBuilder, 301)
                        setLoopMethod.invoke(boundaryBuilder, false)
                        oplusPrebuiltBoundaryEffect = buildMethod.invoke(boundaryBuilder)

                        oplusVibrateMethod = serviceClass.getMethod("vibrate", oplusPrebuiltTickEffect!!.javaClass).apply { isAccessible = true }
                        Log.i(TAG, "OPPO Official Linearmotor initialized successfully (Waveform 302)")
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Linearmotor reflection failed: ${e.message}", e)
            }
            oplusLinearMotorInitialized = true
        }
    }

    private fun getVibratorFast(context: Context): Vibrator? {
        if (!vibratorInitialized) {
            synchronized(this) {
                if (!vibratorInitialized) {
                    val appContext = context.applicationContext
                    cachedVibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                        manager?.defaultVibrator
                    } else {
                        @Suppress("DEPRECATION")
                        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    }
                    vibratorInitialized = true
                }
            }
        }
        return cachedVibrator
    }

    /**
     * 触发表冠旋转一格时的微振反馈（严格对齐 E:\project\watch 原版三级触觉通道）
     */
    @Suppress("DEPRECATION")
    fun performScrollTick(context: Context?, view: View? = null) {
        val now = try { SystemClock.uptimeMillis() } catch (_: Throwable) { System.currentTimeMillis() }
        if (now - lastVibrateTime < MIN_TICK_INTERVAL_MS) {
            return
        }
        lastVibrateTime = now

        // 1. 优先调用 View 级触觉反馈（ColorOS Watch / Wear OS 底层直调原厂齿轮瞬态波形，触发后即时返回）
        view?.let { v ->
            try {
                val flags = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                if (v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, flags)) {
                    return
                }
            } catch (_: Throwable) {}
        }

        val ctx = context ?: view?.context?.applicationContext ?: return

        // 2. OPPO 私有 Linearmotor 原厂 302 瞬态齿轮波形直调
        try {
            if (!oplusLinearMotorInitialized) {
                initOplusLinearmotor(ctx)
            }
            if (oplusLinearMotorService != null && oplusVibrateMethod != null && oplusPrebuiltTickEffect != null) {
                oplusVibrateMethod!!.invoke(oplusLinearMotorService, oplusPrebuiltTickEffect)
                return
            }
        } catch (_: Throwable) {}

        // 3. 通用 Android 马达极短瞬态脉冲保底（8ms 瞬态杜绝长蜂鸣与拖尾）
        try {
            val vibrator = getVibratorFast(ctx)
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vibrator.vibrate(
                        VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK),
                        touchAudioAttributes
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(8, 120),
                        touchAudioAttributes
                    )
                }
            }
        } catch (_: Throwable) {}
    }

    /**
     * 触底/触顶边界振感
     */
    @Suppress("DEPRECATION")
    fun performBoundaryFeedback(context: Context?, view: View? = null) {
        // 1. 优先调用 View 级长触感
        view?.let { v ->
            try {
                val flags = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                if (v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, flags)) {
                    return
                }
            } catch (_: Throwable) {}
        }

        val ctx = context ?: view?.context?.applicationContext ?: return

        // 2. OPPO 私有 Linearmotor 301 边界波形直调
        try {
            if (!oplusLinearMotorInitialized) {
                initOplusLinearmotor(ctx)
            }
            if (oplusLinearMotorService != null && oplusVibrateMethod != null && oplusPrebuiltBoundaryEffect != null) {
                oplusVibrateMethod!!.invoke(oplusLinearMotorService, oplusPrebuiltBoundaryEffect)
                return
            }
        } catch (_: Throwable) {}

        // 3. 通用 Vibrator 边界保底
        try {
            val vibrator = getVibratorFast(ctx)
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(24, 255),
                        touchAudioAttributes
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(24)
                }
            }
        } catch (_: Throwable) {}
    }
}
