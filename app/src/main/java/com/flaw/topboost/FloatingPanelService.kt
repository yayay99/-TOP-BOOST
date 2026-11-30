package com.flaw.topboost

import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
    private var expanded = true
    private var gameForeground = false
    private var lastQueryTime = 0L
    private val handler = Handler(Looper.getMainLooper())

    private val monitor = object : Runnable {
        override fun run() {
            updateGameState()
            handler.postDelayed(this, 900L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this) || !hasUsageAccess()) {
            Toast.makeText(this, "Izinkan overlay dan akses penggunaan aplikasi untuk TOP BOOST.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (panel == null) showPanel()
        if (lastQueryTime == 0L) lastQueryTime = System.currentTimeMillis() - 15_000L
        handler.removeCallbacks(monitor)
        handler.post(monitor)
        return START_NOT_STICKY
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun updateGameState() {
        val now = System.currentTimeMillis()
        val usage = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usage.queryEvents(lastQueryTime, now)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                gameForeground = event.packageName == "com.dts.freefireth" ||
                    event.packageName == "com.dts.freefiremax"
            }
        }
        lastQueryTime = now
        panel?.visibility = if (gameForeground) View.VISIBLE else View.GONE
    }

    private fun showPanel() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 12)
            setBackgroundColor(Color.rgb(29, 20, 43))
            visibility = View.GONE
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
        val stop = Button(this).apply {
            text = "MATIKAN PANEL"
            setOnClickListener { stopSelf() }
        }
        body.addView(stop)
        val toggle = Button(this).apply {
            text = "KECILKAN PANEL"
            isAllCaps = false
            setOnClickListener {
                expanded = !expanded
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                text = if (expanded) "KECILKAN PANEL" else "BUKA PANEL"
            }
        }
        root.addView(body)
        root.addView(toggle)

        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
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
        handler.removeCallbacks(monitor)
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        panel = null
        super.onDestroy()
    }
}
