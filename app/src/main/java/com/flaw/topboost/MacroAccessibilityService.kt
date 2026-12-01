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

    @Volatile private var repeating = false
    private var repeatX = 0f
    private var repeatY = 0f
    private var repeatInterval = 180L
    private var gestureInFlight = false

    fun runMacro(x: Float, y: Float, intervalMs: Long) {
        dispatchTap(x, y)
    }

    fun startRepeatTap(x: Float, y: Float, intervalMs: Long) {
        repeatX = x
        repeatY = y
        repeatInterval = intervalMs.coerceIn(65L, 800L)
        if (repeating) return
        repeating = true
        sendNextRepeatTap()
    }

    fun stopRepeatTap() {
        repeating = false
        mainHandler.removeCallbacks(repeatRunnable)
    }

    private val repeatRunnable = Runnable { sendNextRepeatTap() }

    private fun sendNextRepeatTap() {
        if (!repeating || gestureInFlight) return
        val path = Path().apply {
            moveTo(repeatX, repeatY)
            lineTo(repeatX + 1f, repeatY + 1f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 45))
            .build()
        gestureInFlight = true
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                gestureInFlight = false
                if (repeating) mainHandler.postDelayed(repeatRunnable, repeatInterval)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                gestureInFlight = false
                if (repeating) mainHandler.postDelayed(repeatRunnable, repeatInterval)
            }
        }, null)
        if (!accepted) {
            gestureInFlight = false
            if (repeating) mainHandler.postDelayed(repeatRunnable, repeatInterval)
        }
    }

    private fun dispatchTap(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x + 1f, y + 1f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 45))
            .build()
        dispatchGesture(gesture, null, null)
    }

    override fun onDestroy() {
        stopRepeatTap()
        if (active === this) active = null
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        @Volatile var active: MacroAccessibilityService? = null
    }
}
