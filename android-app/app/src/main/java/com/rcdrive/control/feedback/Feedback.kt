package com.rcdrive.control.feedback

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Avisos sonoros y vibraciones (se pueden desactivar en Configuracion). */
class Feedback(context: Context) {
    private val tone: ToneGenerator? = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull()
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    var soundEnabled = true
    var vibrationEnabled = true

    enum class Kind { OBSTACLE, EMERGENCY, DISCONNECTED, CONNECTED, WARNING }

    fun signal(kind: Kind) {
        if (soundEnabled) runCatching {
            when (kind) {
                Kind.OBSTACLE -> tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 300)
                Kind.EMERGENCY -> tone?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 600)
                Kind.DISCONNECTED -> tone?.startTone(ToneGenerator.TONE_PROP_NACK, 400)
                Kind.CONNECTED -> tone?.startTone(ToneGenerator.TONE_PROP_ACK, 200)
                Kind.WARNING -> tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 200)
            }
        }
        if (vibrationEnabled) runCatching {
            val ms = when (kind) { Kind.EMERGENCY -> 400L; Kind.OBSTACLE -> 250L; Kind.DISCONNECTED -> 300L; else -> 60L }
            if (Build.VERSION.SDK_INT >= 26) vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            else @Suppress("DEPRECATION") vibrator?.vibrate(ms)
        }
    }

    fun tap() {
        if (vibrationEnabled) runCatching {
            if (Build.VERSION.SDK_INT >= 26) vibrator?.vibrate(VibrationEffect.createOneShot(20, 80))
        }
    }

    fun release() { runCatching { tone?.release() } }
}
