package com.skybound.wildhorizons.core

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

// ---------------------------------------------------------------------------
// Native haptics adapter (replaces the WebView JavascriptInterface bridge).
// ---------------------------------------------------------------------------

object Haptics {

    fun buzz(context: Context, milliseconds: Long) {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.vibrate(
                VibrationEffect.createOneShot(
                    milliseconds.coerceIn(8L, 160L),
                    VibrationEffect.DEFAULT_AMPLITUDE
                )
            )
        } catch (_: Throwable) {
        }
    }
}
