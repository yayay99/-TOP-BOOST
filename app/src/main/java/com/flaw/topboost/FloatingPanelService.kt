package com.flaw.topboost

import android.app.AppOpsManager
import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.Build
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
    private var crosshairEnabled = false
    private val crosshairPrefs by lazy { getSharedPreferences("crosshair_settings", MODE_PRIVATE) }
    private var crosshairStyle = crosshairPrefs.getInt("style", 0).coerceIn(0, 6)
    private var crosshairColorIndex = crosshairPrefs.getInt("color", 0).coerceIn(0, 3)
    private var crosshairSize = crosshairPrefs.getFloat("size", 28f).coerceIn(12f, 64f)
    private var crosshairOpacity = crosshairPrefs.getInt("opacity", 90).coerceIn(15, 100)
    private val crosshairColors = intArrayOf(Color.WHITE, Color.CYAN, Color.RED, Color.YELLOW)
    private var crosshairControls: LinearLayout? = null
    private var lastQueryTime = 0L
    private var pingValueView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var serviceDestroyed = false
    private val macroViews = mutableListOf<TextView>()
    private val macroLayouts = mutableListOf<WindowManager.LayoutParams>()
    private var macroControls: LinearLayout? = null
    private var macroEnabled = false
    private var macroIntervalMs = 180L
    private var macroSizeDp = 48


    private val monitor = object : Runnable {
        override fun run() {
            try {
                updateGameState()
            } catch (e: Exception) {
                // A UsageStats/overlay error must not crash the whole TOP BOOST process.
                Log.e("TOP-BOOST", "Panel monitor failed; will retry", e)
            } finally {
                if (!serviceDestroyed) {
                    handler.removeCallbacks(this)
                    // Poll quickly while waiting for Free Fire to become foreground;
                    // keep a short interval during gameplay so panel visibility follows app switches.
                    handler.postDelayed(this, if (gameForeground) 2000L else 1500L)
                }
            }
        }
    }

    // Visual-only FPS counter: simulated values, not measured game performance.
    private val simulatedFps = object : Runnable {
        override fun run() {
            if (gameForeground && pingValueView != null) {
                val value = kotlin.random.Random.nextInt(0, 400)
                pingValueView?.text = "FPS SIMULASI • $value"
                handler.postDelayed(this, 850L)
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
    private var fireDragLevel = getSharedPreferences("fire_drag_settings", MODE_PRIVATE).getInt("drag_level", 60).coerceIn(1, 100)
    private var fireDragProfile = getSharedPreferences("fire_drag_settings", MODE_PRIVATE).getString("drag_profile", "BALANCE") ?: "BALANCE"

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
                text=listOf("PUTIH","CYAN","MERAH","KUNING")[index]; textSize=9f; gravity=Gravity.CENTER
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

    private fun startPanelForeground() {
        val channelId = "top_boost_panel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                channelId, "Panel TOP BOOST", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Menjaga panel otomatis TOP BOOST tetap aktif saat bermain." }
            manager.createNotificationChannel(channel)
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("TOP BOOST aktif")
            .setContentText("Panel otomatis sedang memantau Free Fire.")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                1001, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(1001, notification)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        serviceDestroyed = false
        return try {
            if (!Settings.canDrawOverlays(this) || !hasUsageAccess()) {
                Toast.makeText(this, "Izinkan overlay dan akses penggunaan aplikasi untuk TOP BOOST.", Toast.LENGTH_LONG).show()
                stopSelf(startId)
                START_NOT_STICKY
            } else {
                startPanelForeground()
                if (panel == null) showPanel()
                if (panel == null) {
                    Toast.makeText(this, "Panel tidak dapat dibuat. Periksa izin tampil di atas aplikasi.", Toast.LENGTH_LONG).show()
                    stopSelf(startId)
                    START_NOT_STICKY
                } else {
                    if (lastQueryTime == 0L) lastQueryTime = System.currentTimeMillis() - 15_000L
                    handler.removeCallbacks(monitor)
                    handler.post(monitor)
                    START_NOT_STICKY
                }
            }
        } catch (e: Exception) {
            Log.e("TOP-BOOST", "Unable to start floating panel service", e)
            Toast.makeText(this, "Layanan panel gagal: " + e.javaClass.simpleName, Toast.LENGTH_LONG).show()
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
        val queryStart = (now - 5 * 60_000L).coerceAtLeast(0L)
        val events = usage.queryEvents(queryStart, now)
        val event = UsageEvents.Event()
        var latestForegroundTime = 0L
        var latestForegroundPackage = ""

        // Use the newest foreground transition, not merely the newest FF event.
        // This prevents showing the overlay after the user has left the game.
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val foregroundEvent =
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (foregroundEvent) {
                val pkg = event.packageName.orEmpty()
                if (pkg.isNotBlank() &&
                    // Keep TOP BOOST in the event stream: when the user
                    // returns from Free Fire to this app, that transition must
                    // immediately mark the game as no longer foreground.
                    pkg != "com.android.systemui" &&
                    pkg != "com.android.permissioncontroller" &&
                    pkg != "com.google.android.permissioncontroller" &&
                    event.timeStamp >= latestForegroundTime
                ) {
                    latestForegroundTime = event.timeStamp
                    latestForegroundPackage = pkg
                }
            }
        }

        val wasGameForeground = gameForeground
        val latestEventIsRecent = latestForegroundTime > 0L &&
            now - latestForegroundTime <= 20_000L

        gameForeground = when {
            latestForegroundPackage == "com.dts.freefireth" ||
                latestForegroundPackage == "com.dts.freefiremax" -> true
            // A recent foreground event from another app means the game is no
            // longer in front. Do not let stale UsageStats override that fact.
            latestEventIsRecent -> false
            else -> {
                // Some Android vendor ROMs omit ACTIVITY_RESUMED events.
                // Use lastTimeUsed only when the event stream is stale/missing.
                val recentStats = usage.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY,
                    (now - 2 * 60_000L).coerceAtLeast(0L),
                    now
                )
                val recentGame = recentStats
                    .filter {
                        it.packageName == "com.dts.freefireth" ||
                            it.packageName == "com.dts.freefiremax"
                    }
                    .maxByOrNull { it.lastTimeUsed }
                recentGame != null && now - recentGame.lastTimeUsed <= 20_000L
            }
        }

        // Automatically open the full panel on the first detected game entry.
        if (gameForeground && !wasGameForeground) {
            expanded = true
            Log.d("TOP-BOOST", "Free Fire entered foreground; opening panel")
        }
        Log.d(
            "TOP-BOOST",
            "Foreground package=$latestForegroundPackage game=$gameForeground expanded=$expanded"
        )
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
            if (!handler.hasCallbacks(simulatedFps)) handler.post(simulatedFps)
        } else {
            handler.removeCallbacks(simulatedFps)
            // Safety: stop all repeating touch gestures immediately when Free Fire
            // loses foreground, before hiding the macro controls/markers.
            MacroAccessibilityService.active?.stopRepeatTap()
            hideMacroMarkers()
            macroControls?.visibility = View.GONE
            hideCrosshair()
            hideFireDragGuide()
            pingValueView?.text = "MONITORING • MENUNGGU GAME"
            fireDragControls?.visibility = View.GONE
            if (boostEnabled) {
                boostEnabled = false
                (panel?.findViewWithTag<Button>("top_boost_button"))?.text = "⚡ BOOST"
            }
        }
    }

    private fun toggleMacro() {
        macroEnabled = !macroEnabled
        if (macroEnabled) {
            if (macroViews.isEmpty()) addMacroMarker()
            showMacroControls()
            if (gameForeground) showMacroMarkers()
            Toast.makeText(this, "Repeat Tap aktif. Geser bulatan ke posisi target; tahan untuk mengulang tap, lepaskan untuk berhenti.", Toast.LENGTH_LONG).show()
        } else {
            // Turning the macro off must cancel any repeating gesture.
            MacroAccessibilityService.active?.stopRepeatTap()
            hideMacroMarkers()
            macroControls?.visibility = View.GONE
            Toast.makeText(this, "Repeat Tap dimatikan.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addMacroMarker() {
        if (macroViews.size >= 3) {
            Toast.makeText(this, "Maksimal 3 titik Repeat Tap.", Toast.LENGTH_SHORT).show()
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
            if (!moved && macroEnabled && gameForeground) {
                val macro = MacroAccessibilityService.active
                if (macro != null) {
                    repeatStarted = true
                    macro.startRepeatTap(lp.x + lp.width / 2f, lp.y + lp.height / 2f, macroIntervalMs)
                }
            }
        }
        marker.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = lp.x; startY = lp.y; moved = false; repeatStarted = false
                    handler.removeCallbacks(holdToRepeat)
                    handler.postDelayed(holdToRepeat, 280L)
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
                            Toast.makeText(this, "Aktifkan izin Aksesibilitas TOP BOOST untuk menjalankan Repeat Tap.", Toast.LENGTH_LONG).show()
                            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
                        } else {
                            macro.runMacro(lp.x + lp.width / 2f, lp.y + lp.height / 2f, macroIntervalMs)
                        }
                    }
                    true
                }
                else -> false
            }
        }
        macroViews.add(marker)
        macroLayouts.add(lp)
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
            text = "REPEAT TAP  ${macroViews.size}/3"; setTextColor(Color.WHITE)
            textSize = 11f; typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, dpMacro(34), 1f))
        top.addView(smallButton("＋ BULATAN") { addMacroMarker() })
        top.addView(smallButton("×") { toggleMacro() }.apply { setPadding(dpMacro(12), dpMacro(7), dpMacro(12), dpMacro(7)) },
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dpMacro(5) })
        box.addView(top)
        val speedLabel = TextView(this).apply {
            text = "ULANGAN SAAT DITAHAN  •  ${macroIntervalMs} ms"
            setTextColor(Color.rgb(205, 170, 255)); textSize = 10f
            setPadding(0, dpMacro(5), 0, 0)
        }
        box.addView(speedLabel)
        val speed = SeekBar(this).apply {
            max = 100
            progress = ((500L - macroIntervalMs) * 100L / 455L).toInt().coerceIn(0, 100)
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(165, 95, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(210, 175, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    macroIntervalMs = (500L - progress * 4.55).toLong().coerceIn(45L, 500L)
                    speedLabel.text = "ULANGAN SAAT DITAHAN  •  ${macroIntervalMs} ms"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        box.addView(speed)
        val sizeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sizeRow.addView(TextView(this).apply {
            text = "UKURAN BULATAN"; setTextColor(Color.WHITE); textSize = 10f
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

    private fun showPanel() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
        val purple = Color.rgb(160, 92, 255)
        val neon = Color.rgb(190, 130, 255)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.argb(246, 8, 15, 19))
                cornerRadius = dp(17).toFloat()
                setStroke(dp(2), purple)
            }
            visibility = View.GONE
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brand = TextView(this).apply {
            text = "✦  TOP BOOST"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(neon); gravity = Gravity.CENTER
        }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(25), 1f))
        val close = TextView(this).apply {
            text = "×"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setOnClickListener { expanded = false; root.visibility = View.GONE }
        }
        header.addView(close, LinearLayout.LayoutParams(dp(34), dp(28)))
        root.addView(header)

        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun feature(label: String, symbol: String, onTap: () -> Unit): TextView = TextView(this).apply {
            text = "$symbol\n$label"; gravity = Gravity.CENTER; textSize = 9f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            setPadding(dp(3), dp(4), dp(3), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.rgb(17, 24, 29)); cornerRadius = dp(9).toFloat()
                setStroke(dp(1), Color.rgb(67, 58, 84))
            }
            setOnClickListener { onTap() }
        }
        fun addGrid(parent: LinearLayout, items: List<Triple<String, String, () -> Unit>>) {
            val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            for (rowIndex in 0..1) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                for (column in 0..2) {
                    val item = items[rowIndex * 3 + column]
                    row.addView(feature(item.first, item.second, item.third),
                        LinearLayout.LayoutParams(0, dp(57), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
                }
                grid.addView(row)
            }
            parent.addView(grid, LinearLayout.LayoutParams(0, dp(120), 3f))
        }
        fun item(label: String, symbol: String, onTap: () -> Unit) = Triple(label, symbol, onTap)
        addGrid(body, listOf(
            item("Edit\nMapping", "♙") { showMacroControls() },
            item("Pengaturan\nUmum", "⚙") { Toast.makeText(this, "Pengaturan panel TOP BOOST", Toast.LENGTH_SHORT).show() },
            item("Monitoring\nInfo", "◉") { pingValueView?.text = "MONITORING • berjalan" },
            item("Crosshair\nAssistant", "⊕") {
                crosshairEnabled = !crosshairEnabled
                if (crosshairEnabled && gameForeground) { showCrosshair(); showCrosshairControls() }
                else { hideCrosshair(); crosshairControls?.visibility = View.GONE }
            },
            item("Pengaturan\nSensitivity", "〰") { showFireDragControls() },
            item("Skala\nResolusi", "▣") { Toast.makeText(this, "Skala resolusi mengikuti pengaturan game/perangkat.", Toast.LENGTH_SHORT).show() }
        ))
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(6), 0, dp(6), 0)
        }
        val stats = TextView(this).apply {
            text = "RAM       FPS       CPU\n--%       --       --%"
            gravity = Gravity.CENTER; textSize = 12f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(neon)
            background = GradientDrawable().apply {
                setColor(Color.rgb(10, 24, 25)); cornerRadius = dp(30).toFloat()
                setStroke(dp(2), purple)
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        center.addView(stats, LinearLayout.LayoutParams(dp(150), dp(76)))
        val boost = TextView(this).apply {
            text = if (boostEnabled) "⚡ BOOST AKTIF" else "⚡ BOOST"
            gravity = Gravity.CENTER; textSize = 13f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(if (boostEnabled) Color.rgb(91, 48, 139) else Color.rgb(37, 22, 56))
                cornerRadius = dp(12).toFloat(); setStroke(dp(2), neon)
            }
            setOnClickListener {
                boostEnabled = !boostEnabled
                text = if (boostEnabled) "⚡ BOOST AKTIF" else "⚡ BOOST"
                pingValueView?.text = if (boostEnabled) "BOOST • optimasi panel aktif" else "BOOST • nonaktif"
                Toast.makeText(this@FloatingPanelService,
                    if (boostEnabled) "Mode optimasi panel aktif." else "Mode optimasi panel dimatikan.",
                    Toast.LENGTH_SHORT).show()
            }
        }
        center.addView(boost, LinearLayout.LayoutParams(dp(142), dp(43)).apply { topMargin = dp(7) })
        body.addView(center, LinearLayout.LayoutParams(0, dp(120), 2f))
        addGrid(body, listOf(
            item("Kunci\nOrientasi", "⟳") { Toast.makeText(this, "Kunci orientasi: atur dari panel cepat Android.", Toast.LENGTH_SHORT).show() },
            item("Tampilkan\nKoordinat", "◎") { Toast.makeText(this, "Koordinat sentuhan memerlukan izin/fitur tambahan.", Toast.LENGTH_SHORT).show() },
            Triple("Tampilan\nSentuhan", "◌") { Toast.makeText(this, "Indikator sentuhan mengikuti pengaturan Android.", Toast.LENGTH_SHORT).show() },
            item("Pembersih\nRAM", "♜") { System.gc(); Toast.makeText(this, "Permintaan pembersihan memori dikirim ke Android.", Toast.LENGTH_SHORT).show() },
            item("Kembali ke\nAplikasi", "↶") {
                expanded = false; root.visibility = View.GONE
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(it)
                }
            },
            item("Matikan\nAplikasi", "⏻") { stopSelf() }
        ))
        root.addView(body)
        pingValueView = TextView(this).apply {
            text = "TOP BOOST • PANEL SIAP"; setTextColor(Color.rgb(174, 168, 190))
            textSize = 9f; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0)
        }
        root.addView(pingValueView)

        val panelPrefs = getSharedPreferences("floating_panel_position", MODE_PRIVATE)
        val layout = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - dp(12), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; x = 0; y = panelPrefs.getInt("y", dp(42)).coerceAtLeast(0) }
        var downY = 0f; var startY = layout.y
        brand.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downY = event.rawY; startY = layout.y; true }
                MotionEvent.ACTION_MOVE -> {
                    layout.y = (startY + event.rawY - downY).toInt().coerceAtLeast(0)
                    try { windowManager.updateViewLayout(root, layout) } catch (_: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP -> { panelPrefs.edit().putInt("y", layout.y).apply(); true }
                else -> false
            }
        }
        try {
            windowManager.addView(root, layout); panel = root
            val bubble = TextView(this).apply {
                text = "✦"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.rgb(111, 48, 190))
                    setStroke(dp(2), neon)
                }
                elevation = dp(8).toFloat(); visibility = View.GONE
                contentDescription = "Buka atau tutup panel TOP BOOST"
            }
            val bubbleSize = dp(46)
            val bubbleLayout = WindowManager.LayoutParams(
                bubbleSize, bubbleSize, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; x = dp(8); y = 0 }
            var downX = 0f; var bubbleDownY = 0f; var startX = 0; var bubbleStartY = 0; var dragged = false
            bubble.setOnTouchListener { view, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX; bubbleDownY = event.rawY
                        startX = bubbleLayout.x; bubbleStartY = bubbleLayout.y; dragged = false; true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX; val dy = event.rawY - bubbleDownY
                        if (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6)) dragged = true
                        if (dragged) {
                            bubbleLayout.x = (startX - dx).toInt(); bubbleLayout.y = (bubbleStartY + dy).toInt()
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
            windowManager.addView(bubble, bubbleLayout); floatingBubble = bubble
        } catch (e: Exception) {
            Log.e("TOP-BOOST", "Failed to attach floating panel window", e)
            Toast.makeText(this, "Panel gagal ditampilkan: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
            try { if (root.parent != null) windowManager.removeView(root) } catch (_: Exception) { }
            panel = null; stopSelf()
        }
    }

    override fun onDestroy() {
        serviceDestroyed = true
        // Never leave an accessibility repeat gesture running after panel shutdown.
        MacroAccessibilityService.active?.stopRepeatTap()
        handler.removeCallbacks(monitor)
        handler.removeCallbacks(simulatedFps)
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
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
