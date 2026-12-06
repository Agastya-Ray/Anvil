package com.swastik.force5g

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Prefs.enabled(c)) ContextCompat.startForegroundService(c, Intent(c, LockService::class.java))
    }
}
