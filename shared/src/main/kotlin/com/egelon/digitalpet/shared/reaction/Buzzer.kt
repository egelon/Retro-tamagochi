package com.egelon.digitalpet.shared.reaction

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import com.egelon.digitalpet.core.content.Haptic

internal class Buzzer(context: Context) {
    private val vibrator = context.getSystemService(Vibrator::class.java)

    fun play(haptic: Haptic) {
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(PATTERNS.getValue(haptic), NO_REPEAT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
    }

    private companion object {
        const val NO_REPEAT = -1
        val PATTERNS = mapOf(
            Haptic.ATTENTION to longArrayOf(0, 220, 120, 220, 120, 320),
            Haptic.CONFIRM to longArrayOf(0, 40),
            Haptic.REJECT to longArrayOf(0, 40, 80, 40),
        )
    }
}
