package app.dex.digix

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import androidx.compose.runtime.mutableStateOf
import app.dex.BuildConfig
import app.dex.control.AppGuard
import app.dex.control.Outcome
import app.dex.control.Report
import app.dex.fs.Backend
import app.dex.fs.Node
import app.dex.shell.IFileService
import java.io.File

/**
 * DEX's own privileged helper. Digix runs a small server as the shell user (see [Server]),
 * which can reach Android/data and Android/obb and trim app caches. This object is DEX's side
 * of the connection.
 */
object Digix {
    enum class State { STOPPED, STARTING, READY }

    val state = mutableStateOf(State.STOPPED)
    /** Last thing that went wrong while starting, in plain words; null when fine. */
    val problem = mutableStateOf<String?>(null)

    @Volatile private var svc: IFileService? = null
    val ready get() = svc != null

    /** For starting from a computer: `adb shell sh <this>`. Lives in DEX's own Android/data folder, which no other app can write. */
    const val SCRIPT = "/sdcard/Android/data/app.dex/files/digix.sh"
    const val USB_COMMAND = "adb shell sh $SCRIPT"

    /** The shell command that starts the server. Same text in the script and over Wireless debugging. */
    val startCommand = """
        APK=${'$'}(pm path ${Server.PKG} | head -n 1 | cut -d: -f2)
        if [ -z "${'$'}APK" ]; then echo "DEX is not installed"; exit 1; fi
        CLASSPATH="${'$'}APK" setsid app_process /system/bin --nice-name=${Server.NICE_NAME} ${Server::class.java.name} </dev/null >/dev/null 2>&1 &
        sleep 1
        if pidof ${Server.NICE_NAME} >/dev/null; then echo "Digix is running"; else echo "Digix did not start"; exit 1; fi
    """.trimIndent()

    /** Called whenever DEX starts: leaves the start script in place and tells a running server we're here. */
    fun hello(ctx: Context) {
        val dir = ctx.getExternalFilesDir(null) ?: return
        try {
            File(dir, "digix.sh").writeText("#!/system/bin/sh\n# Starts DEX's Digix helper as the shell user. Written by DEX.\n$startCommand\n")
            File(dir, "digix.hello").writeText(System.currentTimeMillis().toString())
        } catch (_: Exception) {}
    }

    /** The server handed us its binder. */
    fun attach(b: IBinder) {
        val s = IFileService.Stub.asInterface(b)
        val v = try { s.version() } catch (_: Exception) { return }
        if (v != BuildConfig.VERSION_CODE) {
            // An older Digix from before DEX was updated. Stop it; the next start runs the new code.
            try { s.exit() } catch (_: Exception) {}
            svc = null
            state.value = State.STOPPED
            problem.value = "DEX was updated, so Digix needs one more start."
            return
        }
        try { b.linkToDeath({ svc = null; state.value = State.STOPPED }, 0) } catch (_: Exception) { return }
        svc = s
        problem.value = null
        state.value = State.READY
    }

    fun stop() { try { svc?.exit() } catch (_: Exception) {}; svc = null; state.value = State.STOPPED }

    fun backend(): Backend? = svc?.let(::DigixBackend)
    fun diskStats(): String? = try { svc?.diskStats() } catch (_: Exception) { null }
    fun report(r: Report): String? = try { svc?.report(r.name)?.ifBlank { null } } catch (_: Exception) { null }
    /** Null when it worked, otherwise the reason it didn't. */
    fun appAction(a: AppGuard.Action, pkg: String): String? = try {
        (svc ?: return "That needs Digix").appAction(a.name, pkg).ifEmpty { null }
    } catch (e: Exception) { e.message ?: "Digix stopped" }
    fun currentMode(): String? = try { svc?.currentMode() } catch (_: Exception) { null }
    fun batteryLog(): String? = try { svc?.batteryLog() } catch (_: Exception) { null }
    fun applyMode(id: String, spec: String): List<Outcome>? = try {
        svc?.applyMode(id, spec)?.lines()?.mapNotNull { l -> l.split('\t').takeIf { it.size == 3 }?.let { Outcome(it[0], it[1] == "ok", it[2]) } }
    } catch (_: Exception) { null }
    fun trimCaches(): Boolean = try { svc?.trimCaches() == true } catch (_: Exception) { false }
}

/** Receives the server's binder. Only the shell user (or root) may call it, and Android requires them to hold INTERACT_ACROSS_USERS_FULL. */
class DigixProvider : ContentProvider() {
    override fun onCreate(): Boolean { context?.let(Digix::hello); return true }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val uid = Binder.getCallingUid()
        if (uid != 2000 && uid != 0) return null
        if (method == "digix") extras?.getBinder("binder")?.let(Digix::attach)
        return Bundle()
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

private class DigixBackend(private val s: IFileService) : Backend {
    override fun list(path: String): List<Node> = s.list(path).mapNotNull { line ->
        val p = line.split('\t', limit = 4)
        if (p.size < 4) null else Node("$path/${p[3]}", p[3], p[0] == "d", p[1].toLong(), p[2].toLong())
    }
    override fun count(path: String) = s.count(path)
    override fun size(path: String) = s.size(path)
    override fun exists(path: String) = s.exists(path)
    override fun mkdir(path: String) = s.mkdir(path)
    override fun rename(from: String, to: String) = s.rename(from, to)
    override fun deleteTree(path: String) = s.deleteTree(path)
    override fun copy(from: String, to: String) = s.copy(from, to)
}
