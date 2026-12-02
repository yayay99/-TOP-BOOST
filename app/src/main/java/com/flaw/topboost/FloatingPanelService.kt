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
import android.util.Log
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

class FloatingPanelService : Service() {
    private lateinit var windowManager: WindowManager
    private var panel: LinearLayout? = null
    private var floatingBubble: TextView? = null
    private var expanded = false
    private var boostEnabled = false
    private var gameForeground = false
    private var crosshairView: CrosshairOverlayView? = null
    private var crosshairLayoutParams: WindowManager.LayoutParams? = null
    private var crosshairScreenWidth = 0
    private var crosshairScreenHeight = 0
    private var crosshairEnabled = false
    private val crosshairPrefs by lazy { getSharedPreferences("crosshair_settings", MODE_PRIVATE) }
    // Do not read Context-backed preferences before Android attaches this Service.
    private var crosshairStyle = 0
    private var crosshairColorIndex = 0
    private var crosshairSize = 28f
    private var crosshairOpacity = 90
    private val crosshairColors = intArrayOf(Color.RED, Color.rgb(64, 224, 208), Color.GREEN, Color.YELLOW, Color.WHITE, Color.BLACK)
    private var crosshairControls: LinearLayout? = null
    private var lastQueryTime = 0L
    private var pingValueView: TextView? = null
    private var ramMetricValue: TextView? = null
    private var cpuMetricValue: TextView? = null
    private var fpsMetricValue: TextView? = null
    private var extraMonitoringView: TextView? = null
    private var previousCpuTotal = 0L
    private var previousCpuIdle = 0L
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var serviceDestroyed = false
    private val macroViews = mutableListOf<TextView>()
    private val macroLayouts = mutableListOf<WindowManager.LayoutParams>()
    private var macroControls: LinearLayout? = null
    private var macroEnabled = false
    private var macroIntervalMs = 180L
    private var macroDurationMs = 45L
    private var macroActionMode = "TAP"
    private val macroPrefs by lazy { getSharedPreferences("macro_settings", MODE_PRIVATE) }
    private var macroSizeDp = 48


    private val monitor = object : Runnable {
        override fun run() {
            try {
                updateGameState()
                updateMonitoringMetrics()
            } catch (e: Exception) {
                // A UsageStats/overlay error must not crash the whole TOP BOOST process.
                Log.e("TOP-BOOST", "Panel monitor failed; will retry", e)
            } finally {
                if (!serviceDestroyed) {
                    handler.removeCallbacks(this)
                    val delayMs = when {
                        !gameForeground -> 6000L
                        boostEnabled -> 30000L
                        else -> when (monitoringPrefs.getString("refresh_level", "BALANCED")) {
                            "LOW" -> 15000L
                            "HIGH" -> 3000L
                            else -> 8000L
                        }
                    }
                    handler.postDelayed(this, delayMs)
                }
            }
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
            paint.alpha = (255 * crosshairOpacity / 100f).toInt()
            val gap = radius * 0.24f
            when (crosshairStyle) {
                0 -> {
                    canvas.drawLine(cx-radius,cy,cx-gap,cy,paint); canvas.drawLine(cx+gap,cy,cx+radius,cy,paint)
                    canvas.drawLine(cx,cy-radius,cx,cy-gap,paint); canvas.drawLine(cx,cy+gap,cx,cy+radius,paint)
                }
                1 -> { paint.style=Paint.Style.FILL; canvas.drawCircle(cx,cy,4f,paint); paint.style=Paint.Style.STROKE }
                2 -> { canvas.drawCircle(cx,cy,radius*.68f,paint); canvas.drawCircle(cx,cy,2.5f,paint) }
                3 -> {
                    canvas.drawLine(cx-radius,cy,cx+radius,cy,paint); canvas.drawLine(cx,cy-radius,cx,cy+radius,paint)
                    canvas.drawCircle(cx,cy,3f,paint)
                }
                4 -> {
                    canvas.drawLine(cx-radius,cy-radius,cx-gap,cy-gap,paint); canvas.drawLine(cx+gap,cy-gap,cx+radius,cy-radius,paint)
                    canvas.drawLine(cx-radius,cy+radius,cx-gap,cy+gap,paint); canvas.drawLine(cx+gap,cy+gap,cx+radius,cy+radius,paint)
                }
                5 -> {
                    canvas.drawCircle(cx,cy,radius*.72f,paint)
                    canvas.drawLine(cx-radius,cy,cx-radius*.78f,cy,paint); canvas.drawLine(cx+radius*.78f,cy,cx+radius,cy,paint)
                }
                else -> {
                    canvas.drawLine(cx-radius,cy,cx-radius*.35f,cy,paint); canvas.drawLine(cx+radius*.35f,cy,cx+radius,cy,paint)
                    canvas.drawLine(cx,cy-radius,cx,cy-radius*.35f,paint); canvas.drawLine(cx,cy+radius*.35f,cx,cy+radius,paint)
                    paint.style=Paint.Style.FILL; canvas.drawCircle(cx,cy,2.5f,paint); paint.style=Paint.Style.STROKE
                }
            }
        }
    }

    private var fireDragGuideView: View? = null
    private var fireDragControls: LinearLayout? = null
    private var fireDragEnabled = false
    private var fireDragLevel = 60
    private var fireDragProfile = "BALANCE"
    private var sensitivityX = 50
    private var sensitivityY = 50
    private var sensitivityControls: LinearLayout? = null
    private val sensitivityPrefs by lazy { getSharedPreferences("sensitivity_xy", MODE_PRIVATE) }
    private var generalControls: LinearLayout? = null
    private var orientationLocked = false
    private var monitoringControls: LinearLayout? = null
    private val monitoringPrefs by lazy { getSharedPreferences("monitoring_settings", MODE_PRIVATE) }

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
            val travel = 0.08f + (fireDragLevel / 100f) * 0.20f
            val y2 = y1 - height * travel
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

    private fun showFireDragControls() {
        if (fireDragControls != null) {
            fireDragControls?.visibility = View.VISIBLE
            return
        }
        val prefs = getSharedPreferences("fire_drag_settings", MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpMacro(10), dpMacro(8), dpMacro(10), dpMacro(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(245, 16, 13, 25))
                cornerRadius = dpMacro(14).toFloat()
                setStroke(dpMacro(1), Color.rgb(145, 85, 220))
            }
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(TextView(this).apply {
            text = "FIRE DRAG  •  $fireDragProfile"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, dpMacro(32), 1f))
        val close = TextView(this).apply {
            text = "×"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener { fireDragControls?.visibility = View.GONE }
        }
        heading.addView(close, LinearLayout.LayoutParams(dpMacro(32), dpMacro(32)))
        box.addView(heading)

        val valueLabel = TextView(this).apply {
            text = "DRAG LEVEL  •  $fireDragLevel / 100"
            textSize = 10f
            setTextColor(Color.rgb(205, 170, 255))
        }
        box.addView(valueLabel)
        val slider = SeekBar(this).apply {
            max = 99
            progress = fireDragLevel - 1
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    fireDragLevel = progress + 1
                    fireDragProfile = "CUSTOM"
                    valueLabel.text = "DRAG LEVEL  •  $fireDragLevel / 100"
                    heading.getChildAt(0).let { (it as TextView).text = "FIRE DRAG  •  $fireDragProfile" }
                    prefs.edit().putInt("drag_level", fireDragLevel).putString("drag_profile", fireDragProfile).apply()
                    fireDragGuideView?.invalidate()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        box.addView(slider)

        val presets = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun preset(label: String, level: Int) = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(if (fireDragProfile == label) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                cornerRadius = dpMacro(8).toFloat()
                setStroke(dpMacro(1), Color.rgb(115, 76, 155))
            }
            setOnClickListener {
                fireDragLevel = level
                fireDragProfile = label
                slider.progress = level - 1
                valueLabel.text = "DRAG LEVEL  •  $fireDragLevel / 100"
                (heading.getChildAt(0) as TextView).text = "FIRE DRAG  •  $fireDragProfile"
                prefs.edit().putInt("drag_level", level).putString("drag_profile", label).apply()
                fireDragGuideView?.invalidate()
            }
        }
        listOf(Triple("LOW", 35, 1), Triple("BALANCE", 60, 2), Triple("FAST", 85, 3)).forEach { item ->
            presets.addView(preset(item.first, item.second),
                LinearLayout.LayoutParams(0, dpMacro(36), 1f).apply { if (item.third > 1) leftMargin = dpMacro(5) })
        }
        box.addView(presets)

        val note = TextView(this).apply {
            text = "Panduan drag manual • bukan auto-aim"
            textSize = 9f
            setTextColor(Color.LTGRAY)
            setPadding(0, dpMacro(5), 0, 0)
        }
        box.addView(note)
        // Keep Fire Drag settings inside the floating TOP BOOST panel,
        // directly below its main controls (not as a separate overlay window).
        try {
            panel?.addView(box, 1)
            fireDragControls = box
        } catch (_: Exception) { }
    }

    private fun showCrosshairControls() {
        crosshairControls?.let { it.visibility = View.VISIBLE; return }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpMacro(9), dpMacro(7), dpMacro(9), dpMacro(7))
            background = GradientDrawable().apply {
                setColor(Color.argb(245, 16, 13, 25)); cornerRadius = dpMacro(12).toFloat()
                setStroke(dpMacro(1), Color.rgb(145, 85, 220))
            }
        }
        fun label(value: String) = TextView(this).apply {
            text=value; textSize=10f; setTextColor(Color.rgb(205,170,255))
        }
        box.addView(label("CROSSHAIR • 7 MODEL"))
        val styles=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        repeat(7) { index ->
            val b=TextView(this).apply {
                text=(index+1).toString(); gravity=Gravity.CENTER; textSize=11f
                setTextColor(Color.WHITE)
                background=GradientDrawable().apply {
                    setColor(if(crosshairStyle==index) Color.rgb(91,48,139) else Color.rgb(43,35,55))
                    cornerRadius=dpMacro(7).toFloat()
                }
                setOnClickListener {
                    crosshairStyle=index; crosshairPrefs.edit().putInt("style",index).apply()
                    crosshairView?.invalidate()
                }
            }
            styles.addView(b,LinearLayout.LayoutParams(0,dpMacro(30),1f).apply { if(index>0) leftMargin=dpMacro(3) })
        }
        box.addView(styles)
        box.addView(label("POSITION"))
        val positionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun positionButton(title: String, action: () -> Unit) = TextView(this).apply {
            text = title
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.rgb(43, 35, 55))
                cornerRadius = dpMacro(7).toFloat()
                setStroke(dpMacro(1), Color.rgb(115, 76, 155))
            }
            setOnClickListener { action() }
        }
        positionRow.addView(positionButton("↑") { moveCrosshairBy(0, -dpMacro(8)) }, LinearLayout.LayoutParams(0, dpMacro(30), 1f))
        positionRow.addView(positionButton("←") { moveCrosshairBy(-dpMacro(8), 0) }, LinearLayout.LayoutParams(0, dpMacro(30), 1f).apply { leftMargin = dpMacro(3) })
        positionRow.addView(positionButton("RESET") { resetCrosshairPosition() }, LinearLayout.LayoutParams(0, dpMacro(30), 1.5f).apply { leftMargin = dpMacro(3) })
        positionRow.addView(positionButton("→") { moveCrosshairBy(dpMacro(8), 0) }, LinearLayout.LayoutParams(0, dpMacro(30), 1f).apply { leftMargin = dpMacro(3) })
        positionRow.addView(positionButton("↓") { moveCrosshairBy(0, dpMacro(8)) }, LinearLayout.LayoutParams(0, dpMacro(30), 1f).apply { leftMargin = dpMacro(3) })
        box.addView(positionRow)
        box.addView(label("UKURAN"))
        box.addView(SeekBar(this).apply {
            max=52; progress=(crosshairSize-12f).toInt()
            setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s:SeekBar?,p:Int,fromUser:Boolean) {
                    crosshairSize=(p+12).toFloat(); crosshairPrefs.edit().putFloat("size",crosshairSize).apply(); crosshairView?.invalidate()
                }
                override fun onStartTrackingTouch(s:SeekBar?)=Unit
                override fun onStopTrackingTouch(s:SeekBar?)=Unit
            })
        })
        box.addView(label("OPASITAS"))
        box.addView(SeekBar(this).apply {
            max=85; progress=crosshairOpacity-15
            setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s:SeekBar?,p:Int,fromUser:Boolean) {
                    crosshairOpacity=p+15; crosshairPrefs.edit().putInt("opacity",crosshairOpacity).apply(); crosshairView?.invalidate()
                }
                override fun onStartTrackingTouch(s:SeekBar?)=Unit
                override fun onStopTrackingTouch(s:SeekBar?)=Unit
            })
        })
        val colors=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        crosshairColors.forEachIndexed { index,color ->
            val b=TextView(this).apply {
                text=listOf("MERAH","TIFFANY","HIJAU","KUNING","PUTIH","HITAM")[index]; textSize=8f; gravity=Gravity.CENTER
                setTextColor(color); setOnClickListener {
                    crosshairColorIndex=index; crosshairPrefs.edit().putInt("color",index).apply(); crosshairView?.invalidate()
                }
            }
            colors.addView(b,LinearLayout.LayoutParams(0,dpMacro(32),1f))
        }
        box.addView(colors)
        val close=TextView(this).apply {
            text="TUTUP"; gravity=Gravity.CENTER; textSize=10f; setTextColor(Color.WHITE)
            setOnClickListener { crosshairControls?.visibility=View.GONE }
        }
        box.addView(close,LinearLayout.LayoutParams(-1,dpMacro(30)))
        try { panel?.addView(box,2); crosshairControls=box } catch (_:Exception) { }
    }

    private fun showCrosshair() {
        if (crosshairView != null || !gameForeground || !Settings.canDrawOverlays(this)) return
        val view = CrosshairOverlayView(this)
        val prefs = crosshairPrefs
        val diameter = (crosshairSize * 2f + dpMacro(24)).toInt().coerceAtLeast(dpMacro(40))
        val screen = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(screen)
        val params = WindowManager.LayoutParams(
            diameter, diameter,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", (screen.widthPixels - diameter) / 2).coerceIn(0, (screen.widthPixels - diameter).coerceAtLeast(0))
            y = prefs.getInt("y", (screen.heightPixels - diameter) / 2).coerceIn(0, (screen.heightPixels - diameter).coerceAtLeast(0))
        }
        var downX = 0f
        var downY = 0f
        var startX = params.x
        var startY = params.y
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (startX + event.rawX - downX).toInt().coerceIn(0, (screen.widthPixels - params.width).coerceAtLeast(0))
                    params.y = (startY + event.rawY - downY).toInt().coerceIn(0, (screen.heightPixels - params.height).coerceAtLeast(0))
                    try { windowManager.updateViewLayout(v, params) } catch (_: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.edit().putInt("x", params.x).putInt("y", params.y).apply()
                    true
                }
                else -> false
            }
        }
        try {
            windowManager.addView(view, params)
            crosshairView = view
            crosshairLayoutParams = params
            crosshairScreenWidth = screen.widthPixels
            crosshairScreenHeight = screen.heightPixels
        } catch (_: Exception) {
            crosshairEnabled = false
            Toast.makeText(this, "Crosshair tidak dapat ditampilkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideCrosshair() {
        crosshairView?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        crosshairView = null
        crosshairLayoutParams = null
    }

    private fun moveCrosshairBy(dx: Int, dy: Int) {
        val view = crosshairView ?: return
        val params = crosshairLayoutParams ?: return
        params.x = (params.x + dx).coerceIn(0, (crosshairScreenWidth - params.width).coerceAtLeast(0))
        params.y = (params.y + dy).coerceIn(0, (crosshairScreenHeight - params.height).coerceAtLeast(0))
        try {
            windowManager.updateViewLayout(view, params)
            crosshairPrefs.edit().putInt("x", params.x).putInt("y", params.y).apply()
        } catch (_: Exception) { }
    }

    private fun resetCrosshairPosition() {
        val view = crosshairView ?: return
        val params = crosshairLayoutParams ?: return
        params.x = ((crosshairScreenWidth - params.width) / 2).coerceAtLeast(0)
        params.y = ((crosshairScreenHeight - params.height) / 2).coerceAtLeast(0)
        try {
            windowManager.updateViewLayout(view, params)
            crosshairPrefs.edit().putInt("x", params.x).putInt("y", params.y).apply()
        } catch (_: Exception) { }
    }

    override fun onCreate() {
        super.onCreate()
        // Load preferences only after the Service has a valid Context.
        crosshairStyle = crosshairPrefs.getInt("style", 0).coerceIn(0, 6)
        crosshairColorIndex = crosshairPrefs.getInt("color", 0).coerceIn(0, 5)
        crosshairSize = crosshairPrefs.getFloat("size", 28f).coerceIn(12f, 64f)
        crosshairOpacity = crosshairPrefs.getInt("opacity", 90).coerceIn(15, 100)
        val fireDragPrefs = getSharedPreferences("fire_drag_settings", MODE_PRIVATE)
        fireDragLevel = fireDragPrefs.getInt("drag_level", 60).coerceIn(1, 100)
        fireDragProfile = fireDragPrefs.getString("drag_profile", "BALANCE") ?: "BALANCE"
        sensitivityX = sensitivityPrefs.getInt("sensitivity_x", 50).coerceIn(0, 100)
        sensitivityY = sensitivityPrefs.getInt("sensitivity_y", 50).coerceIn(0, 100)
        macroIntervalMs = macroPrefs.getLong("interval_ms", 180L).coerceIn(1L, 1000L)
        macroDurationMs = macroPrefs.getLong("duration_ms", 45L).coerceIn(1L, 1000L)
        macroActionMode = macroPrefs.getString("action_mode", "TAP") ?: "TAP"
        macroSizeDp = getSharedPreferences("macro_positions", MODE_PRIVATE).getInt("size", 48).coerceIn(32, 76)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        serviceDestroyed = false
        return try {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Izin tampil di atas aplikasi belum diberikan.", Toast.LENGTH_LONG).show()
                stopSelf(startId)
                START_NOT_STICKY
            } else if (!hasUsageAccess()) {
                Toast.makeText(this, "Izin Akses penggunaan aplikasi belum diberikan.", Toast.LENGTH_LONG).show()
                stopSelf(startId)
                START_NOT_STICKY
            } else {
                if (panel == null) showPanel()
                if (panel == null) {
                    Toast.makeText(this, "Panel gagal dibuat. Buka kembali TOP BOOST dan periksa izin Overlay.", Toast.LENGTH_LONG).show()
                    stopSelf(startId)
                    START_NOT_STICKY
                } else {
                    if (lastQueryTime == 0L) lastQueryTime = System.currentTimeMillis() - 15_000L
                    handler.removeCallbacks(monitor)
                    handler.post(monitor)
                    Toast.makeText(this, "Layanan TOP BOOST aktif. Panel tampil saat Free Fire dibuka.", Toast.LENGTH_SHORT).show()
                    START_NOT_STICKY
                }
            }
        } catch (e: Exception) {
            Log.e("TOP-BOOST", "Unable to start floating panel service", e)
            Toast.makeText(this, "Panel gagal: ${e.javaClass.simpleName} — ${e.message ?: "tanpa detail"}", Toast.LENGTH_LONG).show()
            stopSelf(startId)
            START_NOT_STICKY
        }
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
        // Recheck a rolling window so a short/missed UsageEvents batch cannot
        // incorrectly hide the overlay while the game is still open.
        val queryStart = (now - 60_000L).coerceAtLeast(0L)
        val events = usage.queryEvents(queryStart, now)
        val event = UsageEvents.Event()
        var latestResumeTime = 0L
        var detectedGame = gameForeground
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                val pkg = event.packageName.orEmpty()
                // Ignore transient system UI and TOP BOOST itself. These can
                // appear during overlay interactions and are not game exits.
                if (pkg.isNotBlank() &&
                    pkg != packageName &&
                    pkg != "com.android.systemui" &&
                    pkg != "com.android.permissioncontroller" &&
                    pkg != "com.google.android.permissioncontroller" &&
                    event.timeStamp >= latestResumeTime
                ) {
                    latestResumeTime = event.timeStamp
                    detectedGame = pkg == "com.dts.freefireth" ||
                        pkg == "com.dts.freefiremax"
                }
            }
        }
        val wasGameForeground = gameForeground
        if (latestResumeTime > 0L) gameForeground = detectedGame
        if (gameForeground && !wasGameForeground) expanded = true
        if (!gameForeground && wasGameForeground) expanded = false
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
            if (macroEnabled) showMacroMarkers()
            if (crosshairEnabled) showCrosshair()
        } else {
            hideMacroMarkers()
            macroControls?.visibility = View.GONE
            hideCrosshair()
            hideFireDragGuide()
            pingValueView?.text = "MONITORING • MENUNGGU GAME"
            fireDragControls?.visibility = View.GONE
            sensitivityControls?.visibility = View.GONE
            generalControls?.visibility = View.GONE
            monitoringControls?.visibility = View.GONE
            if (boostEnabled) {
                boostEnabled = false
                (panel?.findViewWithTag<Button>("top_boost_button"))?.text = "⚡ BOOST"
            }
        }
    }

    private fun toggleMacro() {
        macroEnabled = !macroEnabled
        if (macroEnabled) {
            if (macroViews.isEmpty()) {
                val count = getSharedPreferences("macro_positions", MODE_PRIVATE).getInt("count", 1).coerceIn(1, 3)
                repeat(count) { addMacroMarker() }
            }
            showMacroControls()
            if (gameForeground) showMacroMarkers()
            Toast.makeText(this, "Mapping aktif: geser M1–M3 ke posisi kontrol, lalu pilih aksi Macro di panel.", Toast.LENGTH_LONG).show()
        } else {
            hideMacroMarkers()
            macroControls?.visibility = View.GONE
            Toast.makeText(this, "Edit Mapping ditutup.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addMacroMarker() {
        if (macroViews.size >= 3) {
            Toast.makeText(this, "Maksimal 3 titik Macro.", Toast.LENGTH_SHORT).show()
            return
        }
        val index = macroViews.size
        val prefs = getSharedPreferences("macro_positions", MODE_PRIVATE)
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        val x = prefs.getInt("x_$index", (width * (0.38f + index * 0.12f)).toInt())
        val y = prefs.getInt("y_$index", (height * 0.55f).toInt())
        val marker = TextView(this).apply {
            text = "M${index + 1}"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(235, 78, 35, 125))
                setStroke(dpMacro(2), Color.rgb(190, 135, 255))
            }
            elevation = dpMacro(8).toFloat()
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            dpMacro(macroSizeDp), dpMacro(macroSizeDp),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x.coerceIn(0, (width - dpMacro(macroSizeDp)).coerceAtLeast(0))
            this.y = y.coerceIn(0, (height - dpMacro(macroSizeDp)).coerceAtLeast(0))
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var repeatStarted = false
        val holdToRepeat = Runnable {
            if (!moved && macroEnabled && gameForeground && macroActionMode == "REPEAT TAP") {
                val macro = MacroAccessibilityService.active
                if (macro != null) {
                    repeatStarted = true
                    macro.startRepeatTap(lp.x + lp.width / 2f, lp.y + lp.height / 2f, macroIntervalMs, macroDurationMs)
                }
            }
        }
        marker.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = lp.x; startY = lp.y; moved = false; repeatStarted = false
                    handler.removeCallbacks(holdToRepeat)
                    if (macroActionMode == "REPEAT TAP") handler.postDelayed(holdToRepeat, 280L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (kotlin.math.abs(dx) > dpMacro(7) || kotlin.math.abs(dy) > dpMacro(7)) {
                        if (!moved) {
                            moved = true
                            handler.removeCallbacks(holdToRepeat)
                            if (repeatStarted) MacroAccessibilityService.active?.stopRepeatTap()
                        }
                    }
                    if (moved) {
                        lp.x = (startX + dx).toInt().coerceIn(0, (width - lp.width).coerceAtLeast(0))
                        lp.y = (startY + dy).toInt().coerceIn(0, (height - lp.height).coerceAtLeast(0))
                        try { windowManager.updateViewLayout(view, lp) } catch (_: Exception) { }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(holdToRepeat)
                    if (repeatStarted) {
                        MacroAccessibilityService.active?.stopRepeatTap()
                    } else if (moved) {
                        prefs.edit().putInt("x_$index", lp.x).putInt("y_$index", lp.y).apply()
                    } else {
                        val macro = MacroAccessibilityService.active
                        if (macro == null) {
                            Toast.makeText(this, "Aktifkan izin Aksesibilitas TOP BOOST untuk menjalankan Macro.", Toast.LENGTH_LONG).show()
                            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
                        } else {
                            if (macroActionMode == "DOUBLE TAP") {
                                macro.runDoubleTap(lp.x + lp.width / 2f, lp.y + lp.height / 2f, macroIntervalMs, macroDurationMs)
                            } else {
                                macro.runMacro(lp.x + lp.width / 2f, lp.y + lp.height / 2f, macroIntervalMs, macroDurationMs)
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }
        macroViews.add(marker)
        macroLayouts.add(lp)
        prefs.edit().putInt("count", macroViews.size).putInt("size", macroSizeDp).apply()
        if (macroEnabled && gameForeground) {
            try { windowManager.addView(marker, lp); marker.visibility = View.VISIBLE } catch (_: Exception) { }
        }
    }

    private fun dpMacro(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showMacroMarkers() {
        if (!macroEnabled || !::windowManager.isInitialized) return
        macroViews.forEachIndexed { index, view ->
            if (view.parent == null) {
                try {
                    windowManager.addView(view, macroLayouts[index])
                    view.visibility = View.VISIBLE
                } catch (_: Exception) { }
            } else view.visibility = View.VISIBLE
        }
    }

    private fun hideMacroMarkers() {
        macroViews.forEach { view ->
            if (view.parent != null) {
                try { windowManager.removeView(view) } catch (_: Exception) { }
            }
        }
    }

    private fun showMacroControls() {
        if (macroControls != null) {
            macroControls?.visibility = View.VISIBLE
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpMacro(10), dpMacro(8), dpMacro(10), dpMacro(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(245, 16, 13, 25))
                cornerRadius = dpMacro(14).toFloat()
                setStroke(dpMacro(1), Color.rgb(145, 85, 220))
            }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun smallButton(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label; gravity = Gravity.CENTER; textSize = 10f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.rgb(55, 38, 76)); cornerRadius = dpMacro(8).toFloat()
                setStroke(dpMacro(1), Color.rgb(115, 76, 155))
            }
            setPadding(dpMacro(9), dpMacro(7), dpMacro(9), dpMacro(7))
            setOnClickListener { onClick() }
        }
        top.addView(TextView(this).apply {
            text = "EDIT MAPPING  •  ${macroViews.size}/3 TITIK"; setTextColor(Color.WHITE)
            textSize = 11f; typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, dpMacro(34), 1f))
        top.addView(smallButton("＋ MACRO") { addMacroMarker() })
        top.addView(smallButton("×") { toggleMacro() }.apply { setPadding(dpMacro(12), dpMacro(7), dpMacro(12), dpMacro(7)) },
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dpMacro(5) })
        box.addView(top)
        box.addView(TextView(this).apply {
            text = "TARGET ACTION"
            textSize = 10f
            setTextColor(Color.rgb(205, 170, 255))
            setPadding(0, dpMacro(5), 0, dpMacro(4))
        })
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val modeViews = mutableMapOf<String, TextView>()
        listOf("TAP", "REPEAT TAP", "DOUBLE TAP", "RELEASE TAP").forEach { mode ->
            val item = TextView(this).apply {
                text = mode
                textSize = 8f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(if (macroActionMode == mode) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                    cornerRadius = dpMacro(7).toFloat()
                    setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                }
                setOnClickListener {
                    macroActionMode = mode
                    macroPrefs.edit().putString("action_mode", mode).apply()
                    modeViews.forEach { (key, view) ->
                        view.background = GradientDrawable().apply {
                            setColor(if (key == mode) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                            cornerRadius = dpMacro(7).toFloat()
                            setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                        }
                    }
                }
            }
            modeViews[mode] = item
            modeRow.addView(item, LinearLayout.LayoutParams(0, dpMacro(32), 1f).apply {
                if (mode != "TAP") leftMargin = dpMacro(3)
            })
        }
        box.addView(modeRow)

        val intervalLabel = TextView(this).apply {
            text = "TAP INTERVAL  •  ${macroIntervalMs} ms"
            setTextColor(Color.rgb(205, 170, 255)); textSize = 10f
            setPadding(0, dpMacro(5), 0, 0)
        }
        box.addView(intervalLabel)
        box.addView(SeekBar(this).apply {
            max = 100
            progress = ((macroIntervalMs - 1L) * 100L / 999L).toInt().coerceIn(0, 100)
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        macroIntervalMs = (1L + progress * 9.99).toLong().coerceIn(1L, 1000L)
                        macroPrefs.edit().putLong("interval_ms", macroIntervalMs).apply()
                    }
                    intervalLabel.text = "TAP INTERVAL  •  ${macroIntervalMs} ms"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })

        val durationLabel = TextView(this).apply {
            text = "TAP DURATION  •  ${macroDurationMs} ms"
            setTextColor(Color.rgb(205, 170, 255)); textSize = 10f
            setPadding(0, dpMacro(4), 0, 0)
        }
        box.addView(durationLabel)
        box.addView(SeekBar(this).apply {
            max = 100
            progress = ((macroDurationMs - 1L) * 100L / 999L).toInt().coerceIn(0, 100)
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        macroDurationMs = (1L + progress * 9.99).toLong().coerceIn(1L, 1000L)
                        macroPrefs.edit().putLong("duration_ms", macroDurationMs).apply()
                    }
                    durationLabel.text = "TAP DURATION  •  ${macroDurationMs} ms"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })
        val sizeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sizeRow.addView(TextView(this).apply {
            text = "UKURAN TITIK MAPPING"; setTextColor(Color.WHITE); textSize = 10f
        }, LinearLayout.LayoutParams(0, dpMacro(34), 1f))
        sizeRow.addView(smallButton("−") { resizeMacroMarkers(-4) })
        sizeRow.addView(smallButton("+") { resizeMacroMarkers(4) }.apply { }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dpMacro(5) })
        box.addView(sizeRow)
        val params = WindowManager.LayoutParams(
            dpMacro(250), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dpMacro(112) }
        try {
            windowManager.addView(box, params)
            macroControls = box
        } catch (_: Exception) { }
    }

    private fun resizeMacroMarkers(delta: Int) {
        macroSizeDp = (macroSizeDp + delta).coerceIn(32, 76)
        macroViews.forEachIndexed { index, view ->
            val lp = macroLayouts[index]
            lp.width = dpMacro(macroSizeDp); lp.height = dpMacro(macroSizeDp)
            try { if (view.parent != null) windowManager.updateViewLayout(view, lp) } catch (_: Exception) { }
        }
        getSharedPreferences("macro_positions", MODE_PRIVATE).edit().putInt("size", macroSizeDp).apply()
    }

    private fun applyMonitoringVisibility() {
        val metrics = panel?.findViewWithTag<LinearLayout>("monitoring_metrics") ?: return
        metrics.findViewWithTag<View>("metric_cpu")?.visibility =
            if (monitoringPrefs.getBoolean("cpu", true)) View.VISIBLE else View.GONE
        metrics.findViewWithTag<View>("metric_ram")?.visibility =
            if (monitoringPrefs.getBoolean("ram", true)) View.VISIBLE else View.GONE
        metrics.findViewWithTag<View>("metric_fps")?.visibility =
            if (monitoringPrefs.getBoolean("fps", true)) View.VISIBLE else View.GONE
    }

    private fun readCpuUsage(): Int? {
        return runCatching {
            val parts = java.io.File("/proc/stat").bufferedReader().use { it.readLine().trim().split(Regex("\\s+")) }
            val values = parts.drop(1).map { it.toLong() }
            val total = values.sum()
            val idle = values.getOrElse(3) { 0L } + values.getOrElse(4) { 0L }
            val deltaTotal = total - previousCpuTotal
            val deltaIdle = idle - previousCpuIdle
            previousCpuTotal = total
            previousCpuIdle = idle
            if (deltaTotal <= 0L) null else ((100.0 * (deltaTotal - deltaIdle).coerceAtLeast(0L) / deltaTotal).toInt()).coerceIn(0, 100)
        }.getOrNull()
    }

    private fun updateMonitoringMetrics() {
        if (panel == null) return
        val memory = android.app.ActivityManager.MemoryInfo()
        (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(memory)
        val ram = if (memory.totalMem > 0L) (((memory.totalMem - memory.availMem).toDouble() / memory.totalMem) * 100).toInt().coerceIn(0, 100) else 0
        ramMetricValue?.text = "$ram%"
        readCpuUsage()?.let { cpuMetricValue?.text = "$it%" }
        fpsMetricValue?.text = "--"

        val parts = mutableListOf<String>()
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (monitoringPrefs.getBoolean("battery", true)) {
            val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            if (level >= 0) parts.add("BAT $level%")
        }
        if (monitoringPrefs.getBoolean("temperature", false)) {
            val tenths = battery?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            if (tenths >= 0) parts.add("TEMP %.1f°C".format(tenths / 10f))
        }
        if (monitoringPrefs.getBoolean("time", true)) {
            parts.add(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()))
        }
        extraMonitoringView?.text = parts.joinToString("  •  ")
        extraMonitoringView?.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
        applyMonitoringVisibility()
    }

    private fun showMonitoringControls() {
        monitoringControls?.let { it.visibility = View.VISIBLE; return }
        val prefs = monitoringPrefs
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpMacro(10), dpMacro(8), dpMacro(10), dpMacro(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(248, 16, 13, 25))
                cornerRadius = dpMacro(14).toFloat()
                setStroke(dpMacro(1), Color.rgb(145, 85, 220))
            }
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(TextView(this).apply {
            text = "MONITORING INFO"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, dpMacro(30), 1f))
        heading.addView(TextView(this).apply {
            text = "×"; textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setOnClickListener { monitoringControls?.visibility = View.GONE }
        }, LinearLayout.LayoutParams(dpMacro(30), dpMacro(30)))
        box.addView(heading)
        box.addView(TextView(this).apply {
            text = "LEVEL REFRESH RATE"
            textSize = 10f
            setTextColor(Color.rgb(205, 170, 255))
            setPadding(0, dpMacro(4), 0, dpMacro(5))
        })
        val currentLevel = prefs.getString("refresh_level", "BALANCED") ?: "BALANCED"
        val levelButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val levelViews = mutableMapOf<String, TextView>()
        fun selectLevel(level: String) {
            prefs.edit().putString("refresh_level", level).apply()
            levelViews.forEach { (key, view) ->
                view.background = GradientDrawable().apply {
                    setColor(if (key == level) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                    cornerRadius = dpMacro(8).toFloat()
                    setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                }
            }
            handler.removeCallbacks(monitor)
            handler.post(monitor)
        }
        listOf("LOW" to "LOW", "BALANCED" to "BALANCED", "HIGH" to "HIGH").forEach { (key, label) ->
            val item = TextView(this).apply {
                text = label
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(if (key == currentLevel) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                    cornerRadius = dpMacro(8).toFloat()
                    setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                }
                setOnClickListener { selectLevel(key) }
            }
            levelViews[key] = item
            levelButtons.addView(item, LinearLayout.LayoutParams(0, dpMacro(32), 1f).apply {
                if (key != "LOW") leftMargin = dpMacro(5)
            })
        }
        box.addView(levelButtons)

        fun addToggle(title: String, key: String, default: Boolean) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = title
                textSize = 10f
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, dpMacro(32), 1f))
            row.addView(android.widget.Switch(this).apply {
                isChecked = prefs.getBoolean(key, default)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                    applyMonitoringVisibility()
                    updateMonitoringMetrics()
                }
            })
            box.addView(row)
        }
        addToggle("SHOW CPU MONITORING", "cpu", true)
        addToggle("SHOW RAM MONITORING", "ram", true)
        addToggle("SHOW BATTERY MONITORING", "battery", true)
        addToggle("SHOW TEMPERATURE MONITORING", "temperature", false)
        addToggle("SHOW FPS MONITORING", "fps", true)
        addToggle("SHOW TIME MONITORING", "time", true)
        box.addView(TextView(this).apply {
            text = "Refresh lebih tinggi dapat menambah beban pemantauan. FPS perangkat mungkin tidak tersedia di semua versi Android."
            textSize = 9f
            setTextColor(Color.LTGRAY)
            setPadding(0, dpMacro(5), 0, 0)
        })
        try {
            panel?.addView(box, 1)
            monitoringControls = box
        } catch (_: Exception) { }
    }

    private fun showGeneralControls() {
        generalControls?.let { it.visibility = View.VISIBLE; return }
        if (!Settings.System.canWrite(this)) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, "Izinkan TOP BOOST mengubah pengaturan sistem.", Toast.LENGTH_LONG).show()
            }
            return
        }
        val audio = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpMacro(10), dpMacro(8), dpMacro(10), dpMacro(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(248, 16, 13, 25))
                cornerRadius = dpMacro(14).toFloat()
                setStroke(dpMacro(1), Color.rgb(145, 85, 220))
            }
        }
        fun label(value: String) = TextView(this).apply {
            text = value
            textSize = 10f
            setTextColor(Color.rgb(205, 170, 255))
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(TextView(this).apply {
            text = "GENERAL SETTINGS"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, dpMacro(30), 1f))
        heading.addView(TextView(this).apply {
            text = "×"; textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setOnClickListener { generalControls?.visibility = View.GONE }
        }, LinearLayout.LayoutParams(dpMacro(30), dpMacro(30)))
        box.addView(heading)

        val brightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128).coerceIn(0, 255)
        val brightnessLabel = label("BRIGHTNESS • $brightness / 255")
        box.addView(brightnessLabel)
        box.addView(SeekBar(this).apply {
            max = 255
            progress = brightness
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    brightnessLabel.text = "BRIGHTNESS • $progress / 255"
                    if (fromUser) runCatching { Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, progress) }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })

        val maxVolume = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volume = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        val volumeLabel = label("VOLUME • $volume / $maxVolume")
        box.addView(volumeLabel)
        box.addView(SeekBar(this).apply {
            max = maxVolume
            progress = volume.coerceIn(0, maxVolume)
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    volumeLabel.text = "VOLUME • $progress / $maxVolume"
                    if (fromUser) runCatching { audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, progress, 0) }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })
        try {
            panel?.addView(box, 1)
            generalControls = box
        } catch (_: Exception) { }
    }

    private fun toggleOrientationLock() {
        if (!Settings.System.canWrite(this)) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { }
            Toast.makeText(this, "Izinkan TOP BOOST mengubah pengaturan sistem dahulu.", Toast.LENGTH_LONG).show()
            return
        }
        orientationLocked = !orientationLocked
        val success = runCatching {
            if (orientationLocked) {
                Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, 0)
                Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            } else {
                Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            }
        }.getOrDefault(false)
        if (!success) orientationLocked = !orientationLocked
        Toast.makeText(
            this,
            if (success && orientationLocked) "Orientasi dikunci ke portrait."
            else if (success) "Kunci orientasi dimatikan."
            else "Perangkat menolak perubahan orientasi.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showSensitivityControls() {
        sensitivityControls?.let {
            it.visibility = View.VISIBLE
            fireDragControls?.visibility = View.GONE
            return
        }
        fireDragControls?.visibility = View.GONE
        val prefs = sensitivityPrefs
        var selectedSide = "all"
        var valueX = prefs.getFloat("all_x", 1.0f).coerceIn(1.0f, 5.0f)
        var valueY = prefs.getFloat("all_y", 1.0f).coerceIn(1.0f, 5.0f)
        var globalMode = prefs.getBoolean("global_mode", false)
        val stagedValues = mutableMapOf(
            "all" to (valueX to valueY),
            "left" to (prefs.getFloat("left_x", 1.0f).coerceIn(1.0f, 5.0f) to prefs.getFloat("left_y", 1.0f).coerceIn(1.0f, 5.0f)),
            "right" to (prefs.getFloat("right_x", 1.0f).coerceIn(1.0f, 5.0f) to prefs.getFloat("right_y", 1.0f).coerceIn(1.0f, 5.0f))
        )

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpMacro(10), dpMacro(8), dpMacro(10), dpMacro(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(248, 16, 13, 25))
                cornerRadius = dpMacro(14).toFloat()
                setStroke(dpMacro(1), Color.rgb(145, 85, 220))
            }
        }
        fun text(value: String, size: Float = 10f, color: Int = Color.WHITE) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
            }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("SENSITIVITY SETTINGS", 11f).apply {
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, dpMacro(30), 1f))
        header.addView(text("×", 18f).apply {
            gravity = Gravity.CENTER
            setOnClickListener { sensitivityControls?.visibility = View.GONE }
        }, LinearLayout.LayoutParams(dpMacro(30), dpMacro(30)))
        box.addView(header)

        val globalRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        globalRow.addView(text("SENSITIVITY GLOBAL"), LinearLayout.LayoutParams(0, dpMacro(34), 1f))
        val globalSwitch = android.widget.Switch(this).apply {
            isChecked = globalMode
            setOnCheckedChangeListener { _, checked ->
                globalMode = checked
                if (checked) {
                    // Global mode mirrors the current ALL profile into LEFT and RIGHT.
                    val all = stagedValues["all"] ?: (valueX to valueY)
                    stagedValues["left"] = all
                    stagedValues["right"] = all
                    if (selectedSide != "all") {
                        selectedSide = "all"
                        valueX = all.first
                        valueY = all.second
                        tabButtons["all"]?.let { button ->
                            button.background = GradientDrawable().apply {
                                setColor(Color.rgb(91, 48, 139))
                                cornerRadius = dpMacro(8).toFloat()
                                setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                            }
                        }
                        tabButtons.filterKeys { it != "all" }.values.forEach { button ->
                            button.background = GradientDrawable().apply {
                                setColor(Color.rgb(43, 35, 55))
                                cornerRadius = dpMacro(8).toFloat()
                                setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                            }
                        }
                        refreshControls?.invoke()
                    }
                }
            }
        }
        globalRow.addView(globalSwitch)
        box.addView(globalRow)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dpMacro(5), 0, dpMacro(5))
        }
        val tabButtons = mutableMapOf<String, TextView>()
        var refreshControls: (() -> Unit)? = null
        fun loadSide(side: String) {
            selectedSide = side
            val pair = stagedValues[side] ?: (1.0f to 1.0f)
            valueX = pair.first
            valueY = pair.second
            tabButtons.forEach { (key, button) ->
                button.background = GradientDrawable().apply {
                    setColor(if (key == side) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                    cornerRadius = dpMacro(8).toFloat()
                    setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                }
                button.setTextColor(Color.WHITE)
            }
            refreshControls?.invoke()
        }
        listOf("left" to "LEFT", "all" to "ALL", "right" to "RIGHT").forEach { (key, label) ->
            val tab = text(label, 10f).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(if (key == selectedSide) Color.rgb(91, 48, 139) else Color.rgb(43, 35, 55))
                    cornerRadius = dpMacro(8).toFloat()
                    setStroke(dpMacro(1), Color.rgb(115, 76, 155))
                }
                setOnClickListener { loadSide(key) }
            }
            tabButtons[key] = tab
            tabs.addView(tab, LinearLayout.LayoutParams(0, dpMacro(32), 1f).apply {
                if (key != "left") leftMargin = dpMacro(5)
            })
        }
        box.addView(tabs)

        val xLabel = text("SENSITIVITY X: %.2f".format(valueX), 10f, Color.rgb(205, 170, 255))
        val xSlider = SeekBar(this).apply {
            max = 80
            progress = ((valueX - 1f) * 20f).toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
        }
        val yLabel = text("SENSITIVITY Y: %.2f".format(valueY), 10f, Color.rgb(205, 170, 255))
        val ySlider = SeekBar(this).apply {
            max = 80
            progress = ((valueY - 1f) * 20f).toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
        }
        xSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) valueX = 1f + progress / 20f
                xLabel.text = "SENSITIVITY X: %.2f".format(valueX)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        ySlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) valueY = 1f + progress / 20f
                yLabel.text = "SENSITIVITY Y: %.2f".format(valueY)
                if (fromUser) {
                    stagedValues[selectedSide] = valueX to valueY
                    if (globalMode) {
                        stagedValues["all"] = valueX to valueY
                        stagedValues["left"] = valueX to valueY
                        stagedValues["right"] = valueX to valueY
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        xSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) valueX = 1f + progress / 20f
                xLabel.text = "SENSITIVITY X: %.2f".format(valueX)
                if (fromUser) {
                    stagedValues[selectedSide] = valueX to valueY
                    if (globalMode) {
                        stagedValues["all"] = valueX to valueY
                        stagedValues["left"] = valueX to valueY
                        stagedValues["right"] = valueX to valueY
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        refreshControls = {
            xLabel.text = "SENSITIVITY X: %.2f".format(valueX)
            yLabel.text = "SENSITIVITY Y: %.2f".format(valueY)
            xSlider.progress = ((valueX - 1f) * 20f).toInt()
            ySlider.progress = ((valueY - 1f) * 20f).toInt()
        }
        box.addView(xLabel)
        box.addView(xSlider)
        box.addView(yLabel)
        box.addView(ySlider)

        box.addView(text(
            "Profil X/Y disimpan di TOP BOOST. Global menyamakan nilai ALL, LEFT, dan RIGHT. Pengaturan ini belum mengubah sensitivitas sentuhan Free Fire secara langsung.",
            9f, Color.LTGRAY
        ).apply { setPadding(0, dpMacro(5), 0, dpMacro(5)) })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun action(label: String, save: Boolean) = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(if (save) Color.rgb(103, 48, 160) else Color.rgb(43, 35, 55))
                cornerRadius = dpMacro(8).toFloat()
                setStroke(dpMacro(1), Color.rgb(115, 76, 155))
            }
            setOnClickListener {
                if (save) {
                    val edit = prefs.edit().putBoolean("global_mode", globalMode)
                    stagedValues.forEach { (side, pair) ->
                        edit.putFloat("${side}_x", pair.first).putFloat("${side}_y", pair.second)
                    }
                    edit.apply()
                    Toast.makeText(this@FloatingPanelService, "Sensitivity X/Y tersimpan.", Toast.LENGTH_SHORT).show()
                }
                sensitivityControls?.visibility = View.GONE
            }
        }
        actions.addView(action("CANCEL", false), LinearLayout.LayoutParams(0, dpMacro(34), 1f))
        actions.addView(action("SAVE", true), LinearLayout.LayoutParams(0, dpMacro(34), 1f).apply {
            leftMargin = dpMacro(7)
        })
        box.addView(actions)

        try {
            panel?.addView(box, 1)
            sensitivityControls = box
        } catch (_: Exception) { }
    }

    private fun showPanel() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(20, 15, 32), Color.rgb(8, 7, 15))).apply {
                cornerRadius = dp(15).toFloat()
                setStroke(dp(2), Color.rgb(164, 48, 255))
            }
            elevation = dp(12).toFloat()
            visibility = View.GONE
        }
        fun group() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        fun button(icon: String, label: String, tap: () -> Unit): LinearLayout {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                isClickable = true; isFocusable = true
                setOnClickListener { tap() }
            }
            cell.addView(TextView(this).apply {
                text = icon; textSize = 16f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.rgb(28, 23, 43))
                    setStroke(dp(1), Color.rgb(107, 75, 139))
                }
            }, LinearLayout.LayoutParams(dp(33), dp(33)))
            cell.addView(TextView(this).apply {
                text = label; textSize = 7.5f; gravity = Gravity.CENTER; maxLines = 2
                setTextColor(Color.WHITE); setPadding(0, dp(2), 0, 0)
            }, LinearLayout.LayoutParams(-1, dp(25)))
            return cell
        }
        fun grid(target: LinearLayout, items: List<Triple<String, String, () -> Unit>>) {
            items.chunked(3).forEach { chunk ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                chunk.forEach { item ->
                    row.addView(button(item.first, item.second, item.third), LinearLayout.LayoutParams(0, dp(59), 1f))
                }
                repeat(3 - chunk.size) { row.addView(View(this), LinearLayout.LayoutParams(0, dp(59), 1f)) }
                target.addView(row, LinearLayout.LayoutParams(-1, dp(59)))
            }
        }
        fun openPage(action: String, fallback: String) {
            try { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) { Toast.makeText(this, fallback, Toast.LENGTH_SHORT).show() }
        }

        val left = group()
        grid(left, listOf(
            Triple("☝", "Edit Mapping", { toggleMacro() }),
            Triple("⚙", "Pengaturan\nUmum", { showGeneralControls() }),
            Triple("∿", "Monitoring\nInfo", { showMonitoringControls() }),
            Triple("⊕", "Crosshair\nAssistant", {
                crosshairEnabled = !crosshairEnabled
                if (crosshairEnabled && gameForeground) { showCrosshair(); showCrosshairControls() }
                else { hideCrosshair(); crosshairControls?.visibility = View.GONE }
                Toast.makeText(this, if (crosshairEnabled) "Crosshair aktif." else "Crosshair dimatikan.", Toast.LENGTH_SHORT).show()
            }),
            Triple("〰", "Pengaturan\nSensitivity", { showSensitivityControls() }),
            Triple("▣", "Skala\nResolusi", {
                Toast.makeText(this, "Skala resolusi mengikuti pengaturan perangkat.", Toast.LENGTH_SHORT).show()
                openPage(Settings.ACTION_DISPLAY_SETTINGS, "Pengaturan layar tidak tersedia.")
            })
        ))
        left.layoutParams = LinearLayout.LayoutParams(0, dp(118), 1.2f)

        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(3), 0, dp(3), 0)
        }
        val metrics = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.rgb(17, 13, 28)); cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(112, 48, 180))
            }
            setPadding(dp(3), dp(4), dp(3), dp(4))
        }
        val mem = android.app.ActivityManager.MemoryInfo()
        (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(mem)
        val ram = if (mem.totalMem > 0L) (((mem.totalMem - mem.availMem).toDouble() / mem.totalMem) * 100).toInt().coerceIn(0, 100) else 0
        fun metric(name: String, value: String, color: Int): LinearLayout {
            val valueView = TextView(this).apply {
                text = value; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER; setTextColor(color)
            }
            when (name) {
                "RAM" -> ramMetricValue = valueView
                "CPU" -> cpuMetricValue = valueView
                "FPS" -> fpsMetricValue = valueView
            }
            return LinearLayout(this).apply {
                tag = "metric_${name.lowercase()}"
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(valueView)
                addView(TextView(this@FloatingPanelService).apply {
                    text = name; textSize = 8f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                })
            }
        }
        metrics.tag = "monitoring_metrics"
        metrics.addView(metric("RAM", "$ram%", Color.rgb(177, 66, 255)), LinearLayout.LayoutParams(0, dp(48), 1f))
        metrics.addView(metric("FPS", "--", Color.WHITE), LinearLayout.LayoutParams(0, dp(48), 1f))
        metrics.addView(metric("CPU", "--", Color.rgb(177, 66, 255)), LinearLayout.LayoutParams(0, dp(48), 1f))
        center.addView(metrics, LinearLayout.LayoutParams(-1, dp(56)))
        val boost = TextView(this).apply {
            text = "🚀  BOOST"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(73, 20, 137), Color.rgb(126, 37, 207), Color.rgb(73, 20, 137))).apply {
                cornerRadius = dp(12).toFloat(); setStroke(dp(2), Color.rgb(184, 83, 255))
            }
            setOnClickListener {
                boostEnabled = !boostEnabled
                pingValueView?.text = if (boostEnabled) "MODE RINGAN AKTIF • PEMERIKSAAN PANEL DIKURANGI" else "MODE RINGAN NONAKTIF"
                // Apply the new monitoring interval immediately instead of waiting
                // for the previous polling cycle to finish.
                handler.removeCallbacks(monitor)
                if (!serviceDestroyed) handler.post(monitor)
                Toast.makeText(
                    this@FloatingPanelService,
                    if (boostEnabled) "Mode ringan aktif: pemantauan TOP BOOST dikurangi. Tidak mengubah FPS game secara langsung."
                    else "Mode ringan dimatikan: pemantauan kembali normal.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        center.addView(boost, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(5) })
        extraMonitoringView = TextView(this).apply {
            textSize = 8f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            maxLines = 1
        }
        center.addView(extraMonitoringView, LinearLayout.LayoutParams(-1, dp(16)))
        center.layoutParams = LinearLayout.LayoutParams(0, dp(126), 1.35f)

        val right = group()
        grid(right, listOf(
            Triple("🔒", "Kunci\nOrientasi", { toggleOrientationLock() }),
            Triple("◎", "Tampilkan\nKoordinat", { openPage(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "Opsi pengembang tidak tersedia.") }),
            Triple("◌", "Tampilan\nSentuhan", { openPage(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "Opsi pengembang tidak tersedia.") }),
            Triple("♧", "Pembersih\nRAM", {
                val info = android.app.ActivityManager.MemoryInfo()
                (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(info)
                val freeMb = info.availMem / (1024L * 1024L)
                Toast.makeText(this, "RAM tersedia: \${freeMb} MB. Android mengelola memori otomatis.", Toast.LENGTH_LONG).show()
            }),
            Triple("↩", "Kembali ke\nAplikasi", {
                val launch = packageManager.getLaunchIntentForPackage("com.dts.freefireth")
                    ?: packageManager.getLaunchIntentForPackage("com.dts.freefiremax")
                if (launch != null) { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(launch) }
                else Toast.makeText(this, "Free Fire belum terpasang.", Toast.LENGTH_SHORT).show()
            }),
            Triple("⏻", "Matikan\nAplikasi", { stopSelf() })
        ))
        right.layoutParams = LinearLayout.LayoutParams(0, dp(118), 1.2f)

        root.addView(left, left.layoutParams)
        root.addView(center, center.layoutParams)
        root.addView(right, right.layoutParams)
        pingValueView = TextView(this).apply { text = "MONITORING • menunggu game"; textSize = 1f; setTextColor(Color.TRANSPARENT) }
        root.addView(pingValueView, LinearLayout.LayoutParams(1, 1))

        val prefs = getSharedPreferences("floating_panel_position", MODE_PRIVATE)
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; x = 0; y = prefs.getInt("y", dp(90)).coerceAtLeast(0) }

        var downY = 0f
        var startY = layout.y
        var moved = false
        metrics.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downY = event.rawY; startY = layout.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downY
                    if (kotlin.math.abs(dy) > dp(5)) moved = true
                    if (moved) { layout.y = (startY + dy).toInt().coerceAtLeast(0); try { windowManager.updateViewLayout(root, layout) } catch (_: Exception) { } }
                    true
                }
                MotionEvent.ACTION_UP -> { if (moved) prefs.edit().putInt("y", layout.y).apply(); true }
                else -> false
            }
        }

        try {
            windowManager.addView(root, layout)
            panel = root
            val bubble = TextView(this).apply {
                text = "✦"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.rgb(111, 48, 190))
                    setStroke(dp(2), Color.rgb(190, 135, 255))
                }
                elevation = dp(8).toFloat(); visibility = View.GONE
                contentDescription = "Buka atau tutup panel TOP BOOST"
            }
            val bubbleLayout = WindowManager.LayoutParams(dp(46), dp(46),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; x = dp(8); y = 0 }
            var downX = 0f
            var bubbleDownY = 0f
            var startX = 0
            var bubbleStartY = 0
            var dragged = false
            bubble.setOnTouchListener { view, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> { downX = event.rawX; bubbleDownY = event.rawY; startX = bubbleLayout.x; bubbleStartY = bubbleLayout.y; dragged = false; true }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX; val dy = event.rawY - bubbleDownY
                        if (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6)) dragged = true
                        if (dragged) { bubbleLayout.x = (startX - dx).toInt(); bubbleLayout.y = (bubbleStartY + dy).toInt(); try { windowManager.updateViewLayout(view, bubbleLayout) } catch (_: Exception) { } }
                        true
                    }
                    MotionEvent.ACTION_UP -> { if (!dragged) { expanded = !expanded; root.visibility = if (expanded && gameForeground) View.VISIBLE else View.GONE }; true }
                    else -> false
                }
            }
            try { windowManager.addView(bubble, bubbleLayout); floatingBubble = bubble }
            catch (bubbleError: Exception) {
                Log.e("TOP-BOOST", "Floating bubble could not be attached", bubbleError)
                try { if (root.parent != null) windowManager.removeView(root) } catch (_: Exception) { }
                panel = null
                throw bubbleError
            }
        } catch (e: Exception) {
            Log.e("TOP-BOOST", "Floating panel window could not be created", e)
            Toast.makeText(this, "Jendela panel gagal dibuat: \${e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
            try { if (root.parent != null) windowManager.removeView(root) } catch (_: Exception) { }
            panel = null
        }
    }

    override fun onDestroy() {
        serviceDestroyed = true
        handler.removeCallbacks(monitor)
        hideMacroMarkers()
        macroControls?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        macroControls = null
        fireDragControls?.let { view -> try { (view.parent as? LinearLayout)?.removeView(view) } catch (_: Exception) { } }
        fireDragControls = null
        hideCrosshair()
        hideFireDragGuide()
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        panel = null
        floatingBubble?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        floatingBubble = null
        super.onDestroy()
    }
}
