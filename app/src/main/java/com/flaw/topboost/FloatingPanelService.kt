package com.flaw.topboost

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class FloatingPanelService : Service() {
    private lateinit var windowManager: WindowManager
    private var panel: LinearLayout? = null
    private var controls: LinearLayout? = null
    private var expanded = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (panel == null) showPanel()
        return START_NOT_STICKY
    }

    private fun showPanel() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 12)
            setBackgroundColor(Color.rgb(29, 20, 43))
        }
        val header = TextView(this).apply {
            text = "TOP BOOST  •  FLAW FPS-ST"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(6, 6, 6, 12)
        }
        root.addView(header)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        controls = body
        val boost = Button(this).apply {
            text = "⚡ BOOST"
            isAllCaps = false
            setOnClickListener {
                Toast.makeText(this@FloatingPanelService,
                    "Panel aktif. Android membatasi optimasi aplikasi lain tanpa akses sistem.",
                    Toast.LENGTH_LONG).show()
            }
        }
        body.addView(boost)
        val openApp = Button(this).apply {
            text = "BUKA TOP BOOST"
            setOnClickListener {
                val launch = packageManager.getLaunchIntentForPackage(packageName)
                launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (launch != null) startActivity(launch)
            }
        }
        body.addView(openApp)
        lateinit var toggle: Button
        val hide = Button(this).apply {
            text = "KECILKAN PANEL"
            setOnClickListener {
                expanded = false
                body.visibility = View.GONE
                toggle.text = "BUKA PANEL"
            }
        }
        body.addView(hide)
        root.addView(body)

        toggle = Button(this).apply {
            text = "KECILKAN PANEL"
            isAllCaps = false
            setOnClickListener {
                expanded = !expanded
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                text = if (expanded) "KECILKAN PANEL" else "BUKA PANEL"
            }
        }
        root.addView(toggle)

        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 18
            y = 180
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = layout.x
                    startY = layout.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    layout.x = (startX + downX - event.rawX).toInt()
                    layout.y = (startY + event.rawY - downY).toInt()
                    try { windowManager.updateViewLayout(root, layout) } catch (_: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP -> true
                else -> false
            }
        }

        try {
            windowManager.addView(root, layout)
            panel = root
        } catch (_: Exception) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        panel = null
        super.onDestroy()
    }
}
