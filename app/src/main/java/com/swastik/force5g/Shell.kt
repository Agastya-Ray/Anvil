package com.swastik.force5g

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import rikka.shizuku.Shizuku
import kotlin.system.exitProcess

/** Runs inside Shizuku's shell-uid process. Shell uid holds MODIFY_PHONE_STATE. */
class ShellService : IShellService.Stub() {
    override fun destroy() { exitProcess(0) }

    override fun exec(cmd: String): String {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return "exit=${p.exitValue()}\n$out"
    }
}

/** App-side handle to the shell service. */
object Shell {
    @Volatile private var svc: IShellService? = null
    @Volatile private var bindAt = 0L
    private val main = Handler(Looper.getMainLooper())

    private val args = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, ShellService::class.java.name)
    ).daemon(false).processNameSuffix("shell").debuggable(BuildConfig.DEBUG).version(BuildConfig.VERSION_CODE)

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) svc = IShellService.Stub.asInterface(binder)
        }
        override fun onServiceDisconnected(name: ComponentName) { svc = null }
    }

    fun shizukuRunning(): Boolean = try { Shizuku.pingBinder() } catch (e: Throwable) { false }

    fun shizukuGranted(): Boolean = try {
        shizukuRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    val ready: Boolean get() = svc?.asBinder()?.isBinderAlive == true

    fun bind() {
        if (ready || !shizukuGranted()) return
        val now = SystemClock.elapsedRealtime()
        if (now - bindAt < 10_000) return
        bindAt = now
        main.post { try { Shizuku.bindUserService(args, conn) } catch (e: Throwable) { Status.log("Shizuku bind failed: ${e.message}") } }
    }

    /** Returns "exit=N\n<output>" or null if not connected. */
    fun run(cmd: String): String? = try { svc?.exec(cmd) } catch (e: Throwable) { svc = null; null }
}
