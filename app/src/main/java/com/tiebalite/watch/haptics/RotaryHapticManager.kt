package com.tiebalite.watch.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import java.lang.reflect.Method

object RotaryHapticManager {
    private val tickThrottle = HapticThrottle(20L)
    private val boundaryThrottle = HapticThrottle(180L)
    private val initializationLock = Any()

    private data class OemMotor(
        val service: Any,
        val vibrate: Method,
        val tick: Any,
        val boundary: Any,
    ) {
        fun play(atBoundary: Boolean): Boolean = runCatching {
            val result = vibrate.invoke(service, if (atBoundary) boundary else tick)
            // A void return is success; explicitly reported failure must still fall back.
            result !is Boolean || result
        }.getOrDefault(false)
    }

    private data class Capabilities(val oem: OemMotor?, val vibrator: Vibrator?)

    // Publish one complete immutable snapshot, never individual partially reflected fields.
    @Volatile private var capabilities: Capabilities? = null

    private val audioAttributes by lazy {
        AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .build()
    }

    /** Called off-main at startup, like the reference app. Never emits a vibration. */
    fun prewarm(context: Context) = initialize(context)

    fun initialize(context: Context) {
        if (capabilities != null) return
        synchronized(initializationLock) {
            if (capabilities != null) return
            val appContext = context.applicationContext
            val oem = runCatching {
                val motor = appContext.getSystemService("linearmotor") ?: return@runCatching null
                val hasMotor = motor.javaClass.getMethod("hasLinearMotorVibrator")
                    .apply { isAccessible = true }.invoke(motor) as? Boolean ?: false
                if (!hasMotor) return@runCatching null
                val builder = Class.forName("android.os.linearmotorvibrator.WaveformEffect\$Builder")
                val constructor = builder.getDeclaredConstructor().apply { isAccessible = true }
                val setStrength = builder.getMethod("setEffectStrength", Int::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                val setType = builder.getMethod("setEffectType", Int::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                val setLoop = builder.getMethod("setEffectLoop", Boolean::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                val build = builder.getMethod("build").apply { isAccessible = true }
                fun effect(type: Int): Any {
                    val instance = constructor.newInstance()
                    setStrength.invoke(instance, 2)
                    setType.invoke(instance, type)
                    setLoop.invoke(instance, false)
                    return requireNotNull(build.invoke(instance))
                }
                val tick = effect(302)
                val boundary = effect(301)
                val vibrate = motor.javaClass.getMethod("vibrate", tick.javaClass).apply { isAccessible = true }
                OemMotor(motor, vibrate, tick, boundary)
            }.getOrNull()
            // OEM reflection failure must not prevent the standard vibrator from being discovered.
            capabilities = Capabilities(oem, findVibrator(appContext))
        }
    }

    private fun findVibrator(context: Context): Vibrator? = runCatching {
        val appContext = context.applicationContext
        val managed = if (Build.VERSION.SDK_INT >= 31) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else null
        @Suppress("DEPRECATION")
        managed ?: appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }.getOrNull()

    private fun feedbackEnabled(context: Context, view: View?): Boolean {
        if (view?.isHapticFeedbackEnabled == false) return false
        // A declined View call alone does not mean the user disabled haptics (OEM support varies).
        // Check the actual setting before *all* paths; missing/unreadable settings retain fallback.
        return runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
        }.getOrDefault(true)
    }

    fun tick(context: Context, view: View? = null) = feedback(context, view, atBoundary = false)
    fun boundary(context: Context, view: View? = null) = feedback(context, view, atBoundary = true)

    private fun feedback(context: Context, view: View?, atBoundary: Boolean) {
        if (!feedbackEnabled(context, view)) return
        val throttle = if (atBoundary) boundaryThrottle else tickThrottle
        if (!throttle.tryAcquire(SystemClock.uptimeMillis())) return
        val ready = capabilities
        if (ready?.oem?.play(atBoundary) == true) return
        val constant = if (atBoundary) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK
        if (runCatching { view?.performHapticFeedback(constant) == true }.getOrDefault(false)) return
        // Never wait on the off-main reflection lock on the input/frame thread. While warming,
        // View and the standard vibrator remain usable, with no deferred vibration replay.
        val vibrator = if (ready != null) ready.vibrator else findVibrator(context)
        runCatching {
            if (vibrator?.hasVibrator() == true) {
                val effect = if (atBoundary) VibrationEffect.createOneShot(24, 180)
                else VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                vibrator.vibrate(effect, audioAttributes)
            }
        }
    }
}
