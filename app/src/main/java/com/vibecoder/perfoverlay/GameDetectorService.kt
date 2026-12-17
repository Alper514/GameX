package com.vibecoder.perfoverlay

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat

class GameDetectorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastPackage: String? = null
    private var overlayActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification()
        poll()
    }

    private fun poll() {
        val runnable = object : Runnable {
            override fun run() {
                checkForegroundApp()
                handler.postDelayed(this, 2000)
            }
        }
        handler.post(runnable)
    }

    private fun checkForegroundApp() {
        val pkg = getForegroundPackage() ?: return
        if (pkg == lastPackage) return
        lastPackage = pkg

        val isGame = isGameApp(pkg)

        if (isGame && !overlayActive) {
            startForegroundService(Intent(this, OverlayService::class.java))
            overlayActive = true
        } else if (!isGame && overlayActive) {
            stopService(Intent(this, OverlayService::class.java))
            overlayActive = false
        }
    }

    private fun isGameApp(pkg: String): Boolean {
        if (pkg == packageName) return false
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                info.category == ApplicationInfo.CATEGORY_GAME
            } else {
                @Suppress("DEPRECATION")
                (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun getForegroundPackage(): String? {
        return try {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            val begin = end - 10_000
            val events = usm.queryEvents(begin, end)
            var pkg: String? = null
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                ) {
                    pkg = event.packageName
                }
            }
            pkg
        } catch (e: Exception) {
            null
        }
    }

    private fun startForegroundWithNotification() {
        val channelId = "game_detector_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Oyun Algilama",
                NotificationManager.IMPORTANCE_MIN
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Oyun algilama aktif")
            .setContentText("Oyun actiginda panel otomatik acilir")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        startForeground(2, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}
