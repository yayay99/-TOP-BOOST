package com.flaw.topboost

import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.os.SystemClock
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

class FloatingPanelService : Service() {
    private lateinit var windowManager: WindowManager
    private var panel: LinearLayout? = null
    private var floatingBubble: TextView? = null
    private var expanded = false
    private var boostEnabled = false
    private var gameForeground = false
    private var crosshairView: CrosshairOverlayView? = null
    private var crosshairEnabled = false
    private var crosshairStyle = 0
    private var crosshairColorIndex = 0
    private var crosshairSize = 28f
    private val crosshairColors = intArrayOf(Color.WHITE, Color.CYAN, Color.RED, Color.YELLOW)
    private var lastQueryTime = 0L
    private var pingValueView: TextView? = null
    private val pingExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private val monitor = object : Runnable {
        override fun run() {
            updateGameState()
            // Poll less often while gaming to reduce TOP BOOST's own CPU wakeups.
            handler.postDelayed(this, if (boostEnabled) 6000L else 4000L)
        }
    }

    private val pingMonitor = object : Runnable {
        override fun run() {
            if (!gameForeground || panel == null) return
            pingExecutor.execute {
                val result = measureInternetLatency()
                handler.post { pingValueView?.text = "PING INTERNET • $result" }
            }
            handler.postDelayed(this, 15000L)
        }
    }

    private inner class CrosshairOverlayView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = crosshairSize
            paint.color = crosshairColors[crosshairColorIndex]
            when (crosshairStyle) {
                0 -> {
                    canvas.drawLine(cx - radius, cy, cx - 7f, cy, paint)
                    canvas.drawLine(cx + 7f, cy, cx + radius, cy, paint)
                    canvas.drawLine(cx, cy - radius, cx, cy - 7f, paint)
                    canvas.drawLine(cx, cy + 7f, cx, cy + radius, paint)
                }
                1 -> {
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy, 4f, paint)
                    paint.style = Paint.Style.STROKE
                }
                else -> {
                    canvas.drawCircle(cx, cy, radius * 0.65f, paint)
                    canvas.drawLine(cx - radius, cy, cx - radius * 0.72f, cy, paint)
                    canvas.drawLine(cx + radius * 0.72f, cy, cx + radius, cy, paint)
                    canvas.drawLine(cx, cy - radius, cx, cy - radius * 0.72f, paint)
                    canvas.drawLine(cx, cy + radius * 0.72f, cx, cy + radius, paint)
                }
            }
        }
    }

    private var fireDragGuideView: View? = null
    private var fireDragEnabled = false

    private inner class FireDragGuideOverlay(context: Context) : View(context) {
        private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 190, 135, 255)
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x = width * 0.82f
            val y1 = height * 0.78f
            val y2 = height * 0.64f
            canvas.drawLine(x, y1, x, y2, guidePaint)
            canvas.drawLine(x, y2, x - 18f, y2 + 20f, guidePaint)
            canvas.drawLine(x, y2, x + 18f, y2 + 20f, guidePaint)
        }
    }

    private fun showFireDragGuide() {
        if (fireDragGuideView != null || !gameForeground || !Settings.canDrawOverlays(this)) return
        val view = FireDragGuideOverlay(this)
        val metrics = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val params = WindowManager.LayoutParams(
            metrics.widthPixels, metrics.heightPixels,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = 0 }
        try {
            windowManager.addView(view, params)
            fireDragGuideView = view
        } catch (_: Exception) { fireDragEnabled = false }
    }

    private fun hideFireDragGuide() {
        fireDragGuideView?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        fireDragGuideView = null
    }

    private fun showCrosshair() {
        if (crosshairView != null || !gameForeground || !Settings.canDrawOverlays(this)) return
        val view = CrosshairOverlayView(this)
        // Use the full overlay window bounds and draw at its exact midpoint.
        // Avoid getRealMetrics dimensions, which can be offset by system bars/cutouts.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.FILL
            x = 0
            y = 0
        }
        try {
            windowManager.addView(view, params)
            crosshairView = view
        } catch (_: Exception) {
            crosshairEnabled = false
            Toast.makeText(this, "Crosshair tidak dapat ditampilkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideCrosshair() {
        crosshairView?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        crosshairView = null
    }

    private fun measureInternetLatency(): String {
        return try {
            val started = SystemClock.elapsedRealtime()
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress("1.1.1.1", 443), 1500)
            }
            val ms = SystemClock.elapsedRealtime() - started
            when {
                ms < 50 -> "$ms ms • TARGET"
                ms < 100 -> "$ms ms • SEDANG"
                else -> "$ms ms • TINGGI"
            }
        } catch (_: Exception) {
            "N/A"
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
        val desiredVisibility = if (gameForeground) View.VISIBLE else View.GONE
        floatingBubble?.let { bubble ->
            if (bubble.visibility != desiredVisibility) bubble.visibility = desiredVisibility
        }
        panel?.let { currentPanel ->
            val panelVisibility = if (gameForeground && expanded) View.VISIBLE else View.GONE
            if (currentPanel.visibility != panelVisibility) currentPanel.visibility = panelVisibility
        }
        if (gameForeground) {
            if (crosshairEnabled) showCrosshair()
            if (!boostEnabled && !handler.hasCallbacks(pingMonitor)) handler.post(pingMonitor)
            if (boostEnabled) pingValueView?.text = "OPTIMASI GAME • AKTIF"
        } else {
            hideCrosshair()
            hideFireDragGuide()
            handler.removeCallbacks(pingMonitor)
            pingValueView?.text = "PING INTERNET • —"
            if (boostEnabled) {
                boostEnabled = false
                // Restore the button label when the game closes.
                (panel?.findViewWithTag<Button>("top_boost_button"))?.text = "⚡ BOOST"
            }
        }
    }

    private fun showPanel() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(238, 16, 13, 25))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(145, 85, 220))
            }
            visibility = View.GONE
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "TOP BOOST"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(5), 0, dp(7), 0)
        }
        controls.addView(title, LinearLayout.LayoutParams(dp(76), dp(42)))

        fun action(label: String, active: Boolean = false, onTap: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(if (active) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), Color.rgb(91, 67, 119))
                }
                setPadding(dp(7), 0, dp(7), 0)
                setOnClickListener { onTap() }
            }
        }

        val boost = action("⚡ BOOST") {
            boostEnabled = !boostEnabled
            if (boostEnabled) {
                handler.removeCallbacks(pingMonitor)
                pingValueView?.text = "OPTIMASI PANEL AKTIF"
                Toast.makeText(this@FloatingPanelService, "Aktivitas latar TOP BOOST dikurangi selama bermain.", Toast.LENGTH_SHORT).show()
            } else {
                if (gameForeground) handler.post(pingMonitor)
                Toast.makeText(this@FloatingPanelService, "Optimasi panel dimatikan.", Toast.LENGTH_SHORT).show()
            }
        }
        controls.addView(boost, LinearLayout.LayoutParams(dp(72), dp(40)).apply { marginEnd = dp(5) })

        val drag = action("↗ FIRE DRAG") {
            fireDragEnabled = !fireDragEnabled
            if (fireDragEnabled && gameForeground) showFireDragGuide() else hideFireDragGuide()
            Toast.makeText(this@FloatingPanelService,
                if (fireDragEnabled) "Panduan Fire Drag aktif — lakukan swipe manual." else "Panduan Fire Drag dimatikan.",
                Toast.LENGTH_SHORT).show()
        }
        controls.addView(drag, LinearLayout.LayoutParams(dp(82), dp(40)).apply { marginEnd = dp(5) })

        val cross = action("◎ CROSS") {
            crosshairEnabled = !crosshairEnabled
            if (crosshairEnabled && gameForeground) showCrosshair() else hideCrosshair()
            Toast.makeText(this@FloatingPanelService,
                if (crosshairEnabled) "Crosshair aktif." else "Crosshair dimatikan.",
                Toast.LENGTH_SHORT).show()
        }
        controls.addView(cross, LinearLayout.LayoutParams(dp(68), dp(40)).apply { marginEnd = dp(5) })

        val close = action("×") {
            expanded = false
            root.visibility = View.GONE
        }
        controls.addView(close, LinearLayout.LayoutParams(dp(34), dp(40)))
        root.addView(controls)

        pingValueView = TextView(this).apply {
            text = "PING INTERNET • menunggu game"
            setTextColor(Color.rgb(205, 170, 255))
            textSize = 10f
            setPadding(dp(5), dp(5), dp(5), 0)
        }
        root.addView(pingValueView)

        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(48)
        }

        try {
            windowManager.addView(root, layout)
            panel = root

            val bubble = TextView(this).apply {
                text = "✦"
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(111, 48, 190))
                    setStroke(dp(2), Color.rgb(190, 135, 255))
                }
                elevation = dp(8).toFloat()
                visibility = View.GONE
                contentDescription = "Buka atau tutup panel TOP BOOST"
            }
            val bubbleSize = dp(46)
            val bubbleLayout = WindowManager.LayoutParams(
                bubbleSize, bubbleSize,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                x = dp(8)
                y = 0
            }
            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            var dragged = false
            bubble.setOnTouchListener { view, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX; downY = event.rawY
                        startX = bubbleLayout.x; startY = bubbleLayout.y
                        dragged = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6)) dragged = true
                        if (dragged) {
                            bubbleLayout.x = (startX - dx).toInt()
                            bubbleLayout.y = (startY + dy).toInt()
                            try { windowManager.updateViewLayout(view, bubbleLayout) } catch (_: Exception) { }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragged) {
                            expanded = !expanded
                            root.visibility = if (expanded && gameForeground) View.VISIBLE else View.GONE
                        }
                        true
                    }
                    else -> false
                }
            }
            windowManager.addView(bubble, bubbleLayout)
            floatingBubble = bubble
        } catch (_: Exception) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(monitor)
        handler.removeCallbacks(pingMonitor)
        hideCrosshair()
        hideFireDragGuide()
        pingExecutor.shutdownNow()
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        panel = null
        floatingBubble?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        floatingBubble = null
        super.onDestroy()
    }
}
