package com.waylens.ai.safety

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * VibrationManager — provides independently controllable haptic pulses for safety alerts.
 *
 * Milestone 9: Proximity Safety Alerts.
 */
class VibrationManager(private val context: Context) {

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    var isEnabled: Boolean = true

    /**
     * Triggers haptic pulse corresponding to the alert severity level.
     */
    fun vibrateForAlert(severity: AlertSeverity) {
        if (!isEnabled || !severity.isAlert) return

        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        try {
            when (severity) {
                AlertSeverity.URGENT -> {
                    // Double heavy warning pulse: 180ms pulse, 80ms gap, 180ms pulse
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val timings = longArrayOf(0, 180, 80, 180)
                        val amplitudes = intArrayOf(0, 255, 0, 255)
                        vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
                    } else {
                        @Suppress("DEPRECATION")
                        vib.vibrate(longArrayOf(0, 180, 80, 180), -1)
                    }
                }
                AlertSeverity.WARNING -> {
                    // Single solid alert pulse: 160ms
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib.vibrate(VibrationEffect.createOneShot(160, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vib.vibrate(160)
                    }
                }
                AlertSeverity.CAUTION -> {
                    // Gentle short pulse: 60ms
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib.vibrate(VibrationEffect.createOneShot(60, 128))
                    } else {
                        @Suppress("DEPRECATION")
                        vib.vibrate(60)
                    }
                }
                AlertSeverity.NONE -> { /* No vibration */ }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error triggering haptic feedback", e)
        }
    }

    /** Cancel any ongoing vibration */
    fun cancel() {
        try {
            vibrator?.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Error cancelling vibration", e)
        }
    }

    companion object {
        private const val TAG = "WayLens_Vibe"
    }
}
