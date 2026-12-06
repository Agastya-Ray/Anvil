package com.swastik.force5g

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private lateinit var checks: TextView
    private lateinit var statusTv: TextView
    private lateinit var logTv: TextView
    private lateinit var toggle: Button

    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refresh() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        fun btn(t: String, f: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; setOnClickListener { f() }
        }.also { root.addView(it) }

        root.addView(TextView(this).apply { text = "5G Lock"; textSize = 24f })
        checks = TextView(this).apply { textSize = 14f; setPadding(0, pad / 2, 0, pad / 2) }.also { root.addView(it) }
        btn("1 · Install / open Shizuku") { openShizuku() }
        btn("2 · Allow Shizuku access") { askShizuku() }
        btn("3 · Allow phone + notifications") {
            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        btn("4 · Turn off battery optimisation") { batteryOpt() }
        toggle = btn("Start") { toggle() }
        statusTv = TextView(this).apply { textSize = 16f; setPadding(0, pad, 0, pad / 2) }.also { root.addView(it) }
        logTv = TextView(this).apply { typeface = Typeface.MONOSPACE; textSize = 11f }.also { root.addView(it) }

        setContentView(ScrollView(this).apply { addView(root) })
        Shizuku.addRequestPermissionResultListener(shizukuListener)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { Status.text.collect { statusTv.text = it } }
                launch { Status.log.collect { logTv.text = it.joinToString("\n") } }
                launch { Status.running.collect { toggle.text = if (it) "■  Stop" else "▶  Start" } }
            }
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
        super.onDestroy()
    }

    override fun onResume() { super.onResume(); refresh() }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r); refresh()
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun batteryFree() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun refresh() {
        fun m(b: Boolean) = if (b) "✅" else "❌"
        checks.text = """
            ${m(Shell.shizukuRunning())} Shizuku running
            ${m(Shell.shizukuGranted())} Shizuku access
            ${m(granted(Manifest.permission.READ_PHONE_STATE))} Phone permission
            ${m(granted(Manifest.permission.POST_NOTIFICATIONS))} Notifications
            ${m(batteryFree())} Battery unrestricted
        """.trimIndent()
    }

    private fun openShizuku() {
        val pkg = "moe.shizuku.privileged.api"
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        val i = launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
        try { startActivity(i) } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
        }
    }

    private fun askShizuku() {
        when {
            !Shell.shizukuRunning() -> toast("Start Shizuku first (step 1)")
            Shell.shizukuGranted() -> toast("Already allowed")
            else -> Shizuku.requestPermission(1)
        }
    }

    @SuppressLint("BatteryLife")
    private fun batteryOpt() {
        if (batteryFree()) { toast("Already off"); return }
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    }

    private fun toggle() {
        if (Status.running.value) {
            startService(Intent(this, LockService::class.java).setAction(LockService.ACTION_STOP))
            return
        }
        if (!granted(Manifest.permission.READ_PHONE_STATE)) { toast("Do step 3 first"); return }
        Prefs.setEnabled(this, true)
        ContextCompat.startForegroundService(this, Intent(this, LockService::class.java))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
