package com.vibecoder.perfoverlay

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

object ShizukuHelper {

    const val REQUEST_CODE = 9001

    fun isAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    fun requestPermission() {
        try {
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (e: Throwable) {
        }
    }

    private fun runShell(cmd: String): String {
        return try {
            val clazz = Class.forName("rikka.shizuku.Shizuku")
            val method = clazz.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val process = method.invoke(null, arrayOf("sh", "-c", cmd), null, null)

            val inputStream = process.javaClass.getMethod("getInputStream")
                .invoke(process) as InputStream
            val output = BufferedReader(InputStreamReader(inputStream)).readText()

            process.javaClass.getMethod("waitFor").invoke(process)
            output
        } catch (e: Throwable) {
            ""
        }
    }

    fun getForegroundPackage(): String? {
        val out = runShell("dumpsys window windows")
        val regex = Regex("mCurrentFocus=Window\\{[^ ]+ [^ ]+ ([a-zA-Z0-9_.]+)/")
        return regex.find(out)?.groupValues?.get(1)
    }

    /** Son framestats penceresindeki ortalama FPS, okunamazsa -1 */
    fun getAverageFps(packageName: String): Int {
        val out = runShell("dumpsys gfxinfo $packageName framestats")
        val timestamps = mutableListOf<Long>()
        var inData = false
        for (line in out.lineSequence()) {
            if (line.contains("---PROFILEDATA---")) {
                inData = !inData
                continue
            }
            if (inData) {
                val ts = line.substringBefore(",").trim().toLongOrNull()
                if (ts != null && ts > 0) timestamps.add(ts)
            }
        }
        if (timestamps.size < 2) return -1
        val sorted = timestamps.sorted()
        val durationNs = sorted.last() - sorted.first()
        if (durationNs <= 0) return -1
        val fps = (sorted.size - 1) * 1_000_000_000.0 / durationNs
        return fps.toInt().coerceIn(0, 240)
    }
}
