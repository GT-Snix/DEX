package app.dex.shell

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import app.dex.BuildConfig
import app.dex.control.AppGuard
import app.dex.control.Report
import app.dex.fs.Local
import java.io.File
import kotlin.system.exitProcess

/**
 * Lives in the Digix server process, which runs as the shell user (uid 2000),
 * the same user `adb shell` runs as. That user can read Android/data and Android/obb.
 * Only fixed operations are exposed: no arbitrary commands.
 */
class FileService : IFileService.Stub() {

    /** Only DEX itself may call in. Set by the server when it hands this binder to DEX. */
    @Volatile var allowedUid = -1

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code in IBinder.FIRST_CALL_TRANSACTION..IBinder.LAST_CALL_TRANSACTION) {
            val caller = Binder.getCallingUid()
            if (caller != allowedUid) throw SecurityException("Digix only answers DEX (uid $allowedUid), not uid $caller")
        }
        return super.onTransact(code, data, reply, flags)
    }

    override fun destroy() = exitProcess(0)
    override fun exit() = destroy()
    override fun version() = BuildConfig.VERSION_CODE

    // One line per entry: kind, size, mtime, name (tab separated).
    override fun list(path: String): Array<String> =
        File(path).listFiles()?.map { f ->
            "${if (f.isDirectory) 'd' else 'f'}\t${if (f.isDirectory) 0 else f.length()}\t${f.lastModified()}\t${f.name}"
        }?.toTypedArray() ?: emptyArray()

    override fun count(path: String) = File(path).list()?.size ?: 0
    override fun size(path: String) = Local.sizeOf(File(path))
    override fun exists(path: String) = File(path).exists()
    override fun mkdir(path: String) = File(path).mkdirs()
    override fun rename(from: String, to: String) = File(from).renameTo(File(to))
    override fun deleteTree(path: String) = File(path).deleteRecursively()
    override fun copy(from: String, to: String) = try { Local.copyTree(File(from), File(to)) } catch (_: Exception) { false }

    override fun diskStats(): String = run("dumpsys", "diskstats").second

    /** Android's own cache trim: asks the system to free app caches until a huge target is reached, i.e. all of them. */
    override fun trimCaches(): Boolean = run("pm", "trim-caches", "9999G").first == 0

    /** One of the read-only reports in [Report]. The name picks a fixed command; no text from the caller is ever run. */
    override fun report(name: String): String {
        val r = Report.entries.firstOrNull { it.name == name } ?: return ""
        val out = r.shell.joinToString("\n") { cmd ->
            val text = run(*cmd.toTypedArray()).second
            r.keep?.let { k -> text.lineSequence().filter { k.containsMatchIn(it) }.joinToString("\n") } ?: text
        }
        // A binder reply has to stay under about 1 MB.
        return if (out.length <= MAX_REPORT) out else out.take(MAX_REPORT) + "\n[cut here: the full report is ${out.length} characters]"
    }

    /** Returns "" when it worked, otherwise what Android said. [AppGuard] is checked here as well as in the UI. */
    override fun appAction(action: String, pkg: String): String {
        val a = AppGuard.Action.entries.firstOrNull { it.name == action } ?: return "Unknown action"
        if (!AppGuard.validName(pkg)) return "Not a package name"
        if (a != AppGuard.Action.GRANT_USAGE) {
            val system = pkg in run("pm", "list", "packages", "-s", "-u", "--user", "0").second.lines().map { it.removePrefix("package:").trim() }
            AppGuard.refuse(pkg, system)?.let { return it }
        } else if (pkg != BuildConfig.APPLICATION_ID) return "Only for DEX itself"
        val (code, out) = run(*a.command(pkg).toTypedArray())
        val bad = code != 0 || out.contains("Failure") || out.contains("Exception") || out.contains("Error")
        return if (bad) out.trim().lines().firstOrNull()?.take(200)?.ifEmpty { null } ?: "Android refused (code $code)" else ""
    }

    private val modes = ModeControl { run(*it) }
    private val battery = BatteryLog(mode = { modes.current }) { run(*it) }
    /** Started by the server only, so nothing runs twice. */
    fun startBatteryLog() = Thread({ battery.loop() }, "digix-battery").apply { isDaemon = true }.start()
    override fun applyMode(id: String, spec: String): String { battery.sample(); return modes.apply(id, spec).also { battery.sample() } }
    override fun currentMode(): String = modes.current
    override fun batteryLog(): String = battery.text()

    private companion object { const val MAX_REPORT = 240_000 }

    private fun run(vararg cmd: String): Pair<Int, String> = try {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor() to out
    } catch (e: Exception) { -1 to (e.message ?: "") }
}
