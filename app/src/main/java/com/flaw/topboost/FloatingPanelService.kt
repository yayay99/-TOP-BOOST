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

    private fun showCrosshair() {
        if (crosshairView != null || !gameForeground || !Settings.canDrawOverlays(this)) return
        val view = CrosshairOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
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
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(6, 5, 6, 5)
            setBackgroundColor(Color.rgb(29, 20, 43))
            visibility = View.GONE
        }
        val header = TextView(this).apply {
            text = "TOP BOOST"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(3, 3, 3, 5)
        }
        root.addView(header)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val boost = Button(this).apply {
            text = "⚡ BOOST"
            isAllCaps = false
            textSize = 11f
            minHeight = 36
            setPadding(8, 2, 8, 2)
            setOnClickListener {
                boostEnabled = !boostEnabled
                if (boostEnabled) {
                    // Stop periodic external latency probes while the game is active.
                    handler.removeCallbacks(pingMonitor)
                    pingValueView?.text = "OPTIMASI GAME • AKTIF"
                    text = "✓ BOOST AKTIF"
                    Toast.makeText(this@FloatingPanelService,
                        "Optimasi game aktif: aktivitas TOP BOOST yang tidak diperlukan dihentikan saat bermain agar panel tidak menambah beban. Performa game tetap bergantung pada perangkat dan sistem Android.",
                        Toast.LENGTH_LONG).show()
                } else {
                    text = "⚡ BOOST"
                    if (gameForeground) handler.post(pingMonitor)
                    Toast.makeText(this@FloatingPanelService,
                        "Mode optimasi game dinonaktifkan.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        boost.tag = "top_boost_button"
        root.addView(boost)

        pingValueView = TextView(this).apply {
            text = "PING INTERNET • menunggu game"
            setTextColor(Color.rgb(205, 170, 255))
            textSize = 11f
            setPadding(6, 6, 6, 4)
        }
        body.addView(pingValueView)

        val crosshairTitle = TextView(this).apply {
            text = "CROSSHAIR"
            setTextColor(Color.rgb(205, 170, 255))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(4, 12, 4, 3)
        }
        body.addView(crosshairTitle)

        val crosshairToggle = Button(this).apply {
            text = "🎯 CROSSHAIR: OFF"
            isAllCaps = false
            setOnClickListener {
                crosshairEnabled = !crosshairEnabled
                if (crosshairEnabled && gameForeground) showCrosshair() else hideCrosshair()
                text = if (crosshairEnabled) "🎯 CROSSHAIR: ON" else "🎯 CROSSHAIR: OFF"
            }
        }
        body.addView(crosshairToggle)

        val crosshairOptions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }
        fun crosshairOption(label: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 10f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { action() }
            }
        }
        crosshairOptions.addView(crosshairOption("BENTUK") {
            crosshairStyle = (crosshairStyle + 1) % 3
            crosshairView?.invalidate()
            Toast.makeText(this, when (crosshairStyle) {
                0 -> "Bentuk: plus"
                1 -> "Bentuk: titik"
                else -> "Bentuk: lingkaran"
            }, Toast.LENGTH_SHORT).show()
        })
        crosshairOptions.addView(crosshairOption("WARNA") {
            crosshairColorIndex = (crosshairColorIndex + 1) % crosshairColors.size
            crosshairView?.invalidate()
        })
        body.addView(crosshairOptions)

        val crosshairSizeLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
        }
        val crosshairSizeSlider = SeekBar(this).apply {
            max = 60
            progress = 20
        }
        fun updateCrosshairSize(value: Int) {
            crosshairSize = value.coerceAtLeast(8).toFloat()
            crosshairSizeLabel.text = "Ukuran crosshair: ${crosshairSize.toInt()}"
            crosshairView?.invalidate()
        }
        updateCrosshairSize(crosshairSizeSlider.progress + 8)
        crosshairSizeSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) =
                updateCrosshairSize(progress + 8)
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        body.addView(crosshairSizeLabel)
        body.addView(crosshairSizeSlider)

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
            text = "＋"
            isAllCaps = false
            minHeight = 30
            minWidth = 34
            textSize = 12f
            setPadding(4, 2, 4, 2)
            setOnClickListener {
                expanded = !expanded
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                if (expanded) {
                    root.setPadding(10, 8, 10, 8)
                    header.text = "TOP BOOST"
                    header.textSize = 13f
                    header.setPadding(4, 4, 4, 8)
                    text = "−"
                    minWidth = 0
                    minHeight = 0
                    textSize = 12f
                    setPadding(12, 8, 12, 8)
                } else {
                    root.setPadding(6, 5, 6, 5)
                    header.text = "TOP BOOST"
                    header.textSize = 11f
                    header.setPadding(3, 3, 3, 5)
                    text = "＋"
                    minWidth = 34
                    minHeight = 30
                    textSize = 12f
                    setPadding(2, 0, 2, 0)
                }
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

            // Compact draggable launcher, shown only while Free Fire is foreground.
            val bubble = TextView(this).apply {
                text = "✦"
                textSize = 25f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(111, 48, 190))
                    setStroke(2, Color.rgb(190, 135, 255))
                }
                elevation = 10f
                visibility = View.GONE
                contentDescription = "Buka menu TOP BOOST"
            }
            val bubbleSize = (52 * resources.displayMetrics.density).toInt()
            val bubbleLayout = WindowManager.LayoutParams(
                bubbleSize, bubbleSize,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 14
                y = 300
            }
            var touchDownX = 0f
            var touchDownY = 0f
            var originX = 0
            var originY = 0
            var dragged = false
            bubble.setOnTouchListener { view, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        touchDownX = event.rawX
                        touchDownY = event.rawY
                        originX = bubbleLayout.x
                        originY = bubbleLayout.y
                        dragged = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - touchDownX
                        val dy = event.rawY - touchDownY
                        if (kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6) dragged = true
                        if (dragged) {
                            bubbleLayout.x = (originX - dx).toInt()
                            bubbleLayout.y = (originY + dy).toInt()
                            try { windowManager.updateViewLayout(view, bubbleLayout) } catch (_: Exception) { }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragged) {
                            expanded = !expanded
                            root.visibility = if (expanded && gameForeground) View.VISIBLE else View.GONE
                            body.visibility = if (expanded) View.VISIBLE else View.GONE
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
        pingExecutor.shutdownNow()
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        panel = null
        floatingBubble?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        floatingBubble = null
        super.onDestroy()
    }
}
