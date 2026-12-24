package app.dex.digix

import android.content.AttributionSource
import android.content.pm.ProviderInfo
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.system.Os
import app.dex.shell.FileService
import java.io.File

/**
 * Digix's server. It is not started by Android like an app: the start command runs
 *
 *     CLASSPATH=<DEX's APK> app_process /system/bin --nice-name=dex_digix app.dex.digix.Server
 *
 * as the shell user (from adb over USB, or from DEX itself over Wireless debugging).
 * It then hands a [FileService] binder to DEX through DEX's [DigixProvider], the same
 * trick Shizuku's server uses, and stays alive until the phone restarts.
 *
 * DEX can't reach this process on its own, so when DEX starts it touches [HELLO];
 * the server notices the new timestamp and hands the binder over again.
 */
object Server {
    const val PKG = "app.dex"
    const val AUTHORITY = "app.dex.digix"
    const val NICE_NAME = "dex_digix"
    const val HELLO = "/storage/emulated/0/Android/data/app.dex/files/digix.hello"
    private const val PID_FILE = "/data/local/tmp/dex_digix.pid"

    private fun log(msg: String) = System.err.println("digix: $msg")

    @JvmStatic
    fun main(args: Array<String>) {
        val uid = Os.getuid()
        if (uid != 2000 && uid != 0) { log("must run as shell or root, not uid $uid"); return }
        replaceOld()
        @Suppress("DEPRECATION") Looper.prepareMainLooper()
        val svc = FileService()
        Thread({ watch(svc) }, "digix-watch").apply { isDaemon = true }.start()
        svc.startBatteryLog()
        log("running as uid $uid, pid ${Os.getpid()}")
        Looper.loop()
    }

    /** Only one Digix at a time: a new start (for example after DEX updates) replaces the old one. */
    private fun replaceOld() {
        val f = File(PID_FILE)
        val old = f.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull()
        if (old != null && old != Os.getpid()) {
            val cmd = File("/proc/$old/cmdline").takeIf { it.exists() }?.readText() ?: ""
            if (cmd.startsWith(NICE_NAME)) android.os.Process.killProcess(old)
        }
        f.writeText(Os.getpid().toString())
    }

    private fun watch(svc: FileService) {
        var seen = Long.MIN_VALUE
        var tries = 0
        while (true) {
            val stamp = File(HELLO).lastModified()
            if (stamp != seen) {
                if (deliver(svc)) { seen = stamp; tries = 0 }
                // Asking for DEX's provider launches DEX, so don't keep knocking if it isn't answering.
                else if (++tries >= 5) { seen = stamp; tries = 0 }
            }
            Thread.sleep(1000)
        }
    }

    /** Gives [svc] to DEX through DEX's content provider. Only works if the provider really belongs to app.dex. */
    private fun deliver(svc: FileService): Boolean = try {
        val sm = Class.forName("android.os.ServiceManager")
        val amBinder = sm.getMethod("getService", String::class.java).invoke(null, "activity") as IBinder
        val am = Class.forName("android.app.IActivityManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, amBinder)!!
        val get = am.javaClass.methods.first { it.name == "getContentProviderExternal" && it.parameterTypes.size == 4 }
        // Token null: system_server then counts references instead of keying on our binder (see Shizuku's notes).
        val holder = get.invoke(am, AUTHORITY, 0, null, AUTHORITY)
        if (holder == null) { log("DEX's provider not found"); false } else {
            val info = holder.javaClass.getField("info").get(holder) as ProviderInfo
            if (info.packageName != PKG) { log("provider belongs to ${info.packageName}, refusing"); false } else {
                svc.allowedUid = info.applicationInfo.uid
                val provider = holder.javaClass.getField("provider").get(holder)!!
                val call = provider.javaClass.methods.first {
                    it.name == "call" && it.parameterTypes.size == 5 && it.parameterTypes[0] == AttributionSource::class.java
                }
                val extras = Bundle().apply { putBinder("binder", svc) }
                call.invoke(provider, AttributionSource.Builder(Os.getuid()).build(), AUTHORITY, "digix", null, extras)
                try {
                    am.javaClass.methods.first { it.name == "removeContentProviderExternal" && it.parameterTypes.size == 2 }
                        .invoke(am, AUTHORITY, null)
                } catch (_: Throwable) {}
                log("handed binder to DEX (uid ${svc.allowedUid})")
                true
            }
        }
    } catch (t: Throwable) {
        log("deliver failed: ${(t.cause ?: t)}")
        false
    }
}
