package com.swastik.force5g

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Status {
    val text = MutableStateFlow("Stopped")
    val log = MutableStateFlow<List<String>>(emptyList())
    val running = MutableStateFlow(false)
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized
    fun log(msg: String) {
        log.value = (listOf("${fmt.format(Date())}  $msg") + log.value).take(100)
    }
}

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    fun enabled(c: Context) = p(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()
}
