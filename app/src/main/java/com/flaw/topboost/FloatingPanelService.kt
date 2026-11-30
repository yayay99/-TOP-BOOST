package com.flaw.topboost

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class FloatingPanelService : Service() {
    private lateinit var windowManager: WindowManager
    private var panel: LinearLayout? = null
    private var expanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (panel == null) showBubble()
        return START_STICKY
    }

    private fun params(width: Int, height: Int): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                   else WindowManager.LayoutParams.TYPE_PHONE
        return WindowManager.LayoutParams(width, height, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.END; x = 18; y = 180 }
    }

    private fun showBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 12)
            setBackgroundColor(Color.rgb(31, 20, 47))
        }
        val head = TextView(this).apply {
            text = "TOP BOOST  •  ×"
            setTextColor(Color.WHITE); textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { toggle() }
        }
        root.addView(head)
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        val boost = Button(this).apply {
            text = "⚡ BOOST"
            setOnClickListener {
                Toast.makeText(this@FloatingPanelService,
                    "TOP BOOST: panel aktif. Pengaturan sistem tetap mengikuti batas Android.",
                    Toast.LENGTH_LONG).show()
            }
        }
        val open = Button(this).apply {
            text = "BUKA TOP BOOST"
            setOnClickListener {
                val launch = packageManager.getLaunchIntentForPackage(packageName)
                launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (launch != null) startActivity(launch)
            }
        }
        val close = Button(this).apply {
            text = "TUTUP PANEL"
            setOnClickListener { stopSelf() }
        }
        controls.addView(boost); controls.addView(open); controls.addView(close)
        root.addView(controls)
        head.setOnLongClickListener {
            expanded = !expanded
            controls.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
            true
        }
        panel = root
        val layout = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        head.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; startX = layout.x; startY = layout.y; true }
                MotionEvent.ACTION_MOVE -> {
                    layout.x = (startX + downX - event.rawX).toInt()
                    layout.y = (startY + event.rawY - downY).toInt()
                    try { windowManager.updateViewLayout(root, layout) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }
        windowManager.addView(root, layout)
    }

    private fun toggle() {
        expanded = !expanded
        val controls = panel?.getChildAt(1) ?: return
        controls.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
    }

    override fun onDestroy() {
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panel = null
        super.onDestroy()
    }
}
