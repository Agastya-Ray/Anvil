package com.swastik.force5g

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import android.telecom.TelecomManager
import android.telephony.CellSignalStrengthNr
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*

/**
 * Loop:
 *  - On 4G: every cooldown, do up to 3 tries of "5G only". A try passes if 5G
 *    attaches within 30 s and stays usable for 8 s. Pass -> lock 5G. 3 fails ->
 *    back to auto, cooldown doubles (3 -> 6 -> 12 -> 15 min max).
 *  - Locked on 5G: if 5G is lost/unusable for 15 s -> auto (4G), retry after 60 s.
 *  - Phone got 5G by itself while on auto -> lock it.
 *  - Call ringing/active: unlock to auto (5G stays, 4G allowed for Jio's voice fallback).
 */
class LockService : Service() {

    companion object {
        const val ACTION_STOP = "stop"
        private const val CH = "lock"
        private const val NID = 5

        private const val ATTACH_TIMEOUT = 30_000L
        private const val STABLE = 8_000L
        private const val SETTLE = 15_000L
        private const val LOST_GRACE = 15_000L
        private const val RETRY_AFTER_LOSS = 60_000L
        private const val COOLDOWN_MIN = 3 * 60_000L
        private const val COOLDOWN_MAX = 15 * 60_000L
    }

    private enum class Mode { AUTO, HOLD }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private lateinit var tm: TelephonyManager
    private lateinit var telecom: TelecomManager
    private var slot = 0
    private var originalMask: Long? = null
    private var currentMask: Long? = null
    private var lastNotif = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        telecom = getSystemService(TelecomManager::class.java)
        tm = getSystemService(TelephonyManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "5G Lock", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(this, NID, notif("Starting…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        Status.running.value = true
        if (job == null) {
            Status.log("Service started")
            job = scope.launch { loop() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        if (Shell.ready) {
            val restore = originalMask ?: Radio.AUTO
            val err = Radio.set(slot, restore)
            Status.log(if (err == null) "Stopped, restored ${Radio.name(restore)}" else "Stopped, restore failed: $err")
        } else Status.log("Stopped")
        Status.running.value = false
        Status.text.value = "Stopped"
        scope.cancel()
        super.onDestroy()
    }

    // ---------- state ----------

    private data class Snap(val type: Int, val nrSeen: Boolean, val nrLevel: Int, val nrRsrp: Int) {
        val on5g get() = type == TelephonyManager.NETWORK_TYPE_NR && (!nrSeen || nrLevel >= 1)
        val desc get() = typeName(type) + if (nrSeen) " · NR lvl $nrLevel ($nrRsrp dBm)" else ""
    }

    @SuppressLint("MissingPermission")
    private fun snap(): Snap {
        val t = try { tm.dataNetworkType } catch (e: SecurityException) { TelephonyManager.NETWORK_TYPE_UNKNOWN }
        val nr = tm.signalStrength?.getCellSignalStrengths(CellSignalStrengthNr::class.java)?.firstOrNull()
        return Snap(t, nr != null, nr?.level ?: 0, nr?.ssRsrp ?: 0)
    }

    @SuppressLint("MissingPermission")
    private fun inCall(): Boolean = try { telecom.isInCall } catch (e: SecurityException) { false }

    private fun now() = SystemClock.elapsedRealtime()

    private fun initRadio() {
        val subId = SubscriptionManager.getDefaultDataSubscriptionId()
        slot = SubscriptionManager.getSlotIndex(subId).coerceAtLeast(0)
        tm = getSystemService(TelephonyManager::class.java).createForSubscriptionId(subId)
        if (originalMask == null) originalMask = Radio.get(slot)
        Status.log("Data SIM slot ${slot + 1} (${tm.networkOperatorName}) · was ${Radio.name(originalMask)}")
    }

    private fun setMask(mask: Long): Boolean {
        if (currentMask == mask) return true
        val err = Radio.set(slot, mask)
        return if (err == null) { currentMask = mask; true } else { Status.log("Set ${Radio.name(mask)} failed: $err"); false }
    }

    private fun show(text: String) {
        Status.text.value = text
        if (text != lastNotif) {
            lastNotif = text
            getSystemService(NotificationManager::class.java).notify(NID, notif(text))
        }
    }

    // ---------- main loop ----------

    private suspend fun loop() {
        var mode = Mode.AUTO
        var nextTryAt = 0L
        var cooldown = COOLDOWN_MIN
        var badSince = 0L
        var connected = false
        var wasInCall = false

        while (currentCoroutineContext().isActive) {
            if (!Shell.ready) {
                if (connected) Status.log("Shizuku lost – waiting")
                connected = false
                currentMask = null
                Shell.bind()
                show(if (!Shell.shizukuRunning()) "Waiting: start Shizuku" else if (!Shell.shizukuGranted()) "Waiting: allow Shizuku access" else "Connecting to Shizuku…")
                delay(5000); continue
            }
            if (!connected) {
                connected = true
                Status.log("Shizuku connected")
                initRadio()
                mode = Mode.AUTO; nextTryAt = 0
            }

            if (inCall()) {
                if (!wasInCall) Status.log("Call → unlocked (5G + 4G allowed)")
                wasInCall = true
                setMask(Radio.AUTO)
                mode = Mode.AUTO
                show("In call · lock paused")
                delay(3000); continue
            }
            if (wasInCall) { wasInCall = false; nextTryAt = now() + 10_000; Status.log("Call ended") }

            val s = snap()
            when (mode) {
                Mode.HOLD -> {
                    if (s.on5g) {
                        badSince = 0
                        show("5G locked · ${s.desc}")
                    } else {
                        if (badSince == 0L) badSince = now()
                        val gone = now() - badSince
                        show("5G weak/lost ${gone / 1000}s · ${s.desc}")
                        if (gone > LOST_GRACE) {
                            Status.log("5G lost → back to 4G")
                            setMask(Radio.AUTO)
                            mode = Mode.AUTO
                            nextTryAt = now() + RETRY_AFTER_LOSS
                            cooldown = COOLDOWN_MIN
                            badSince = 0
                        }
                    }
                }
                Mode.AUTO -> {
                    if (currentMask == null) setMask(Radio.AUTO)
                    if (s.on5g) {
                        Status.log("Got 5G → locking")
                        if (setMask(Radio.NR)) { mode = Mode.HOLD; cooldown = COOLDOWN_MIN }
                    } else if (now() >= nextTryAt) {
                        if (tryRounds()) {
                            mode = Mode.HOLD; cooldown = COOLDOWN_MIN
                        } else {
                            nextTryAt = now() + cooldown
                            Status.log("3 tries failed → 4G, next round in ${cooldown / 60000} min")
                            cooldown = (cooldown * 2).coerceAtMost(COOLDOWN_MAX)
                        }
                    } else {
                        show("4G · next 5G try in ${(nextTryAt - now()) / 1000}s · ${s.desc}")
                    }
                }
            }
            delay(3000)
        }
    }

    private suspend fun tryRounds(): Boolean {
        for (i in 1..3) {
            if (inCall()) return false
            show("Try $i/3: forcing 5G…")
            Status.log("Try $i/3: forcing 5G")
            if (!setMask(Radio.NR)) return false
            if (waitFor5G(i)) {
                Status.log("Try $i: 5G OK → locked · ${snap().desc}")
                return true
            }
            Status.log("Try $i: no usable 5G")
            setMask(Radio.AUTO)
            if (i < 3) { show("Back on 4G, settling before try ${i + 1}…"); delay(SETTLE) }
        }
        return false
    }

    private suspend fun waitFor5G(i: Int): Boolean {
        val end = now() + ATTACH_TIMEOUT
        var goodSince = 0L
        while (now() < end || goodSince != 0L) {
            if (inCall()) return false
            val s = snap()
            if (s.on5g) {
                if (goodSince == 0L) goodSince = now()
                if (now() - goodSince >= STABLE) return true
            } else {
                goodSince = 0L
                if (now() >= end) break
            }
            show("Try $i/3 · waiting for 5G · ${s.desc}")
            delay(2000)
        }
        return false
    }

    // ---------- notification ----------

    private fun notif(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, LockService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CH)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("5G Lock")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }
}

fun typeName(t: Int) = when (t) {
    TelephonyManager.NETWORK_TYPE_NR -> "5G"
    TelephonyManager.NETWORK_TYPE_LTE, 19 -> "4G"
    TelephonyManager.NETWORK_TYPE_UNKNOWN -> "no data"
    TelephonyManager.NETWORK_TYPE_IWLAN -> "WiFi-calling"
    else -> "type $t"
}
