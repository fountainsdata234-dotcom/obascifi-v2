package com.example.game.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.game.model.WeaponType

/**
 * Delivers crisp hardware tactile feedback for each bullet fired, footsteps/sprinting,
 * impacts, and explosions using modern VibrationEffect amplitudes.
 */
class TactileFeedbackManager(context: Context) {

    @Volatile var enabled: Boolean = true

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val hasVibrator: Boolean = vibrator?.hasVibrator() == true
    private var lastStepMs = 0L

    fun vibrateWeaponShot(weapon: WeaponType) {
        when (weapon) {
            WeaponType.PULSE_CARBINE -> pulse(durationMs = 15L, amplitude = 125)
            WeaponType.PLASMA_SCATTER -> pulse(durationMs = 28L, amplitude = 225)
            WeaponType.RAIL_LANCE -> pulse(durationMs = 38L, amplitude = 255)
        }
    }

    fun vibrateFootstep(isSprint: Boolean) {
        val now = android.os.SystemClock.uptimeMillis()
        val minInterval = if (isSprint) 220L else 360L
        if (now - lastStepMs < minInterval) return
        lastStepMs = now
        if (isSprint) {
            pulse(durationMs = 16L, amplitude = 115)
        } else {
            pulse(durationMs = 10L, amplitude = 62)
        }
    }

    fun vibrateLanding() {
        pulse(durationMs = 24L, amplitude = 155)
    }

    fun vibrateHitConfirm(isArmorOrKill: Boolean) {
        if (isArmorOrKill) {
            pulse(durationMs = 14L, amplitude = 105)
        } else {
            pulse(durationMs = 10L, amplitude = 75)
        }
    }

    fun vibratePlayerDamaged() {
        pulse(durationMs = 30L, amplitude = 190)
    }

    fun vibrateExplosion(distanceMeters: Float, isHeavy: Boolean) {
        val att = (1f - (distanceMeters / 55f)).coerceIn(0f, 1f)
        if (att <= 0.1f) return
        val dur = ((if (isHeavy) 58f else 42f) * (0.4f + att * 0.6f)).toLong().coerceIn(14L, 70L)
        val amp = ((if (isHeavy) 255f else 220f) * att).toInt().coerceIn(40, 255)
        pulse(durationMs = dur, amplitude = amp)
    }

    private fun pulse(durationMs: Long, amplitude: Int) {
        if (!enabled || !hasVibrator) return
        val vib = vibrator ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val safeAmp = if (vib.hasAmplitudeControl()) {
                    amplitude.coerceIn(1, 255)
                } else {
                    VibrationEffect.DEFAULT_AMPLITUDE
                }
                vib.vibrate(VibrationEffect.createOneShot(durationMs, safeAmp))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        } catch (_: Throwable) {
            // Gracefully ignore devices restricting background vibration
        }
    }
}
