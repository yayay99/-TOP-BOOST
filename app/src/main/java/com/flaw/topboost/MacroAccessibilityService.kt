package com.flaw.topboost

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class MacroAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun runMacro(x: Float, y: Float, intervalMs: Long) {
        repeatTap(x, y, intervalMs.coerceIn(45L, 800L), 5)
    }

    private fun repeatTap(x: Float, y: Float, interval: Long, remaining: Int) {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x + 1f, y + 1f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 45))
            .build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (remaining > 1) mainHandler.postDelayed(
                    { repeatTap(x, y, interval, remaining - 1) }, interval
                )
            }
        }, null)
    }

    override fun onDestroy() {
        if (active === this) active = null
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        @Volatile var active: MacroAccessibilityService? = null
    }
}
