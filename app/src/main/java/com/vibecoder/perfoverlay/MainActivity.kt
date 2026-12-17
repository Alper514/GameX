package com.vibecoder.perfoverlay

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var dotOverlay: View
    private lateinit var dotUsage: View
    private lateinit var dotShizuku: View

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { _, _ -> refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F0F1A"))
            setPadding(48, 90, 48, 60)
        }

        val title = TextView(this).apply {
            text = "Perf Overlay"
            textSize = 26f
            setTextColor(Color.WHITE)
        }
        val subtitle = TextView(this).apply {
            text = "Oyunlarda CPU / RAM / Pil / FPS paneli"
            textSize = 13f
            setTextColor(Color.parseColor("#99FFFFFF"))
            setPadding(0, 8, 0, 30)
        }

        root.addView(title)
        root.addView(subtitle)

        dotOverlay = addStepCard(
            root, "1", "Ekranin uzerinde gosterme izni",
            "Overlay panelinin ekranda gorunebilmesi icin gerekli.",
            "Izni Ac"
        ) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }

        dotUsage = addStepCard(
            root, "2", "Kullanim erisimi izni",
            "Hangi uygulamanin on planda (oyunda) oldugunu anlamak icin gerekli.",
            "Izni Ac"
        ) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        dotShizuku = addStepCard(
            root, "3", "Shizuku izni (gercek FPS icin)",
            "Shizuku uygulamasini kurup baslattiktan sonra buradan izin ver.",
            "Shizuku Izni Iste"
        ) {
            if (ShizukuHelper.isAvailable()) {
                ShizukuHelper.requestPermission()
            } else {
                dotShizuku.setBackgroundResource(R.drawable.status_dot_bad)
            }
        }

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#1AFFFFFF"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 2
            ).apply { topMargin = 30; bottomMargin = 30 }
        }
        root.addView(divider)

        val autoLabel = TextView(this).apply {
            text = "OTOMATIK OYUN ALGILAMA"
            textSize = 12f
            setTextColor(Color.parseColor("#FF7A1E"))
            setPadding(0, 0, 0, 10)
        }
        root.addView(autoLabel)

        val startAutoBtn = AppCompatButton(this).apply {
            text = "Otomatik Algilamayi Baslat"
            setOnClickListener {
                startForegroundService(Intent(this@MainActivity, GameDetectorService::class.java))
            }
        }
        val stopAutoBtn = AppCompatButton(this).apply {
            text = "Otomatik Algilamayi Durdur"
            setOnClickListener {
                stopService(Intent(this@MainActivity, GameDetectorService::class.java))
            }
        }
        root.addView(startAutoBtn)
        root.addView(stopAutoBtn)

        val manualLabel = TextView(this).apply {
            text = "MANUEL KONTROL"
            textSize = 12f
            setTextColor(Color.parseColor("#FF7A1E"))
            setPadding(0, 30, 0, 10)
        }
        root.addView(manualLabel)

        val manualStartBtn = AppCompatButton(this).apply {
            text = "Overlay'i Simdi Baslat"
            setOnClickListener {
                if (Settings.canDrawOverlays(this@MainActivity)) {
                    startForegroundService(Intent(this@MainActivity, OverlayService::class.java))
                }
            }
        }
        root.addView(manualStartBtn)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        refreshStatus()
    }

    private fun addStepCard(
        parent: LinearLayout,
        number: String,
        title: String,
        desc: String,
        buttonText: String,
        onClick: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(30, 24, 30, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dot = View(this).apply {
            setBackgroundResource(R.drawable.status_dot_bad)
            layoutParams = LinearLayout.LayoutParams(20, 20).apply { marginEnd = 16 }
        }

        val titleView = TextView(this).apply {
            text = "$number. $title"
            setTextColor(Color.WHITE)
            textSize = 15f
        }

        headerRow.addView(dot)
        headerRow.addView(titleView)

        val descView = TextView(this).apply {
            text = desc
            setTextColor(Color.parseColor("#99FFFFFF"))
            textSize = 12f
            setPadding(0, 8, 0, 16)
        }

        val btn = AppCompatButton(this).apply {
            text = buttonText
            setOnClickListener { onClick(); refreshStatus() }
        }

        card.addView(headerRow)
        card.addView(descView)
        card.addView(btn)
        parent.addView(card)

        return dot
    }

    private fun refreshStatus() {
        dotOverlay.setBackgroundResource(
            if (Settings.canDrawOverlays(this)) R.drawable.status_dot_ok else R.drawable.status_dot_bad
        )

        val usageGranted = try {
            val appOps = getSystemService(android.app.AppOpsManager::class.java)
            val mode = appOps.unsafeCheckOpNoThrow(
                "android:get_usage_stats", android.os.Process.myUid(), packageName
            )
            mode == android.app.AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
        dotUsage.setBackgroundResource(
            if (usageGranted) R.drawable.status_dot_ok else R.drawable.status_dot_bad
        )

        val shizukuOk = try {
            ShizukuHelper.isAvailable() && ShizukuHelper.hasPermission()
        } catch (e: Exception) {
            false
        }
        dotShizuku.setBackgroundResource(
            if (shizukuOk) R.drawable.status_dot_ok else R.drawable.status_dot_bad
        )
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
    }
}
