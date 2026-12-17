package com.vibecoder.perfoverlay

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.*
import android.view.*
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.io.RandomAccessFile
import java.util.concurrent.Executors

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var params: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var panelOpen = false

    private var crosshairView: View? = null
    private var crosshairParams: WindowManager.LayoutParams? = null
    private var crosshairShown = false

    private var updateIntervalMs = 1500L
    private var fpsTickCounter = 0
    private val fpsExecutor = Executors.newSingleThreadExecutor()

    private var prevIdle = 0L
    private var prevTotal = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification()

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_layout, null)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = 0
        params.y = 300

        windowManager.addView(overlayView, params)
        setupInteractions()
        startUpdating()
    }

    private fun setupInteractions() {
        val tabHandle = overlayView.findViewById<View>(R.id.tabHandle)
        val panel = overlayView.findViewById<View>(R.id.panel)
        val closeBtn = overlayView.findViewById<TextView>(R.id.txtClose)

        val btnXMode = overlayView.findViewById<TextView>(R.id.btnXMode)
        val btnBattery = overlayView.findViewById<TextView>(R.id.btnBattery)
        val btnBalance = overlayView.findViewById<TextView>(R.id.btnBalance)
        val btnCrosshair = overlayView.findViewById<TextView>(R.id.btnCrosshair)

        closeBtn.setOnClickListener {
            panelOpen = false
            panel.visibility = View.GONE
        }

        fun setActiveMode(active: TextView) {
            listOf(btnXMode, btnBattery, btnBalance).forEach {
                it.setBackgroundResource(R.drawable.stat_box_bg)
            }
            active.setBackgroundResource(R.drawable.badge_fps)
        }

        btnXMode.setOnClickListener {
            updateIntervalMs = 500L
            setActiveMode(btnXMode)
        }
        btnBattery.setOnClickListener {
            updateIntervalMs = 3000L
            setActiveMode(btnBattery)
        }
        btnBalance.setOnClickListener {
            updateIntervalMs = 1500L
            setActiveMode(btnBalance)
        }

        btnCrosshair.setOnClickListener {
            toggleCrosshair()
            btnCrosshair.setBackgroundResource(
                if (crosshairShown) R.drawable.badge_fps else R.drawable.stat_box_bg
            )
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var isDragging = false
        val dragThreshold = 15

        tabHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (!isDragging && (Math.abs(dx) > dragThreshold || Math.abs(dy) > dragThreshold)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        windowManager.updateViewLayout(overlayView, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        panelOpen = !panelOpen
                        panel.visibility = if (panelOpen) View.VISIBLE else View.GONE
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun toggleCrosshair() {
        if (crosshairShown) {
            crosshairView?.let { windowManager.removeView(it) }
            crosshairShown = false
            return
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        crosshairParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        crosshairView = LayoutInflater.from(this).inflate(R.layout.crosshair_overlay, null)
        windowManager.addView(crosshairView, crosshairParams)
        crosshairShown = true
    }

    private fun startUpdating() {
        val runnable = object : Runnable {
            override fun run() {
                updateStats()
                handler.postDelayed(this, updateIntervalMs)
            }
        }
        handler.post(runnable)
    }

    private fun updateStats() {
        val txtCpu = overlayView.findViewById<TextView>(R.id.txtCpu)
        val txtRam = overlayView.findViewById<TextView>(R.id.txtRam)
        val txtBattery = overlayView.findViewById<TextView>(R.id.txtBattery)
        val txtFps = overlayView.findViewById<TextView>(R.id.txtFps)

        txtCpu.text = "${readCpuUsage()}%"

        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val usedMb = (mi.totalMem - mi.availMem) / (1024 * 1024)
        txtRam.text = "$usedMb MB"

        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        txtBattery.text = "$level%"

        // FPS, shell komutu daha agir oldugu icin daha seyrek (her 2 ciftte bir) okunuyor
        fpsTickCounter++
        if (fpsTickCounter >= 2) {
            fpsTickCounter = 0
            if (ShizukuHelper.isAvailable() && ShizukuHelper.hasPermission()) {
                fpsExecutor.execute {
                    val pkg = ShizukuHelper.getForegroundPackage()
                    val fps = if (pkg != null) ShizukuHelper.getAverageFps(pkg) else -1
                    handler.post {
                        txtFps.text = if (fps >= 0) "$fps" else "--"
                    }
                }
            } else {
                txtFps.text = "--"
            }
        }
    }

    private fun readCpuUsage(): Int {
        return try {
            val reader = RandomAccessFile("/proc/stat", "r")
            val load = reader.readLine()
            reader.close()
            val toks = load.split(" ").filter { it.isNotBlank() }
            val user = toks[1].toLong()
            val nice = toks[2].toLong()
            val system = toks[3].toLong()
            val idle = toks[4].toLong()
            val iowait = toks[5].toLong()

            val total = user + nice + system + idle + iowait
            val idleTotal = idle + iowait

            val diffTotal = total - prevTotal
            val diffIdle = idleTotal - prevIdle

            prevTotal = total
            prevIdle = idleTotal

            if (diffTotal <= 0) 0
            else (100 * (diffTotal - diffIdle) / diffTotal).toInt().coerceIn(0, 100)
        } catch (e: Exception) {
            -1
        }
    }

    private fun startForegroundWithNotification() {
        val channelId = "perf_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Performans Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Perf Overlay calisiyor")
            .setContentText("Durdurmak icin bildirime dokun")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        startForeground(1, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        fpsExecutor.shutdownNow()
        if (::overlayView.isInitialized) {
            try { windowManager.removeView(overlayView) } catch (e: Exception) {}
        }
        crosshairView?.let {
            try { windowManager.removeView(it) } catch (e: Exception) {}
        }
    }
}
