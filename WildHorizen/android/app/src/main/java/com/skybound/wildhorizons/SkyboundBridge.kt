package com.skybound.wildhorizons

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.webkit.JavascriptInterface

class SkyboundBridge(private val activity: Activity) {

    private val prefs = activity.getSharedPreferences("skybound_wild_horizons", Context.MODE_PRIVATE)

    @JavascriptInterface
    fun triggerHaptic(durationMs: Int, amplitude: Int) {
        val ms = durationMs.coerceIn(8, 250).toLong()
        val amp = amplitude.coerceIn(1, 255)
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = activity.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            activity.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

        vibrator?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                it.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                @Suppress("DEPRECATION")
                it.vibrate(ms)
            }
        }
    }

    @JavascriptInterface
    fun saveJson(key: String, json: String) {
        prefs.edit().putString(key, json).apply()
    }

    @JavascriptInterface
    fun loadJson(key: String): String? {
        return prefs.getString(key, null)
    }

    @JavascriptInterface
    fun setKeepScreenOn(enabled: Boolean) {
        activity.runOnUiThread {
            if (enabled) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    @JavascriptInterface
    fun getDeviceTier(): String {
        val cores = Runtime.getRuntime().availableProcessors()
        return if (cores >= 8) "high" else if (cores >= 4) "medium" else "low"
    }
}
