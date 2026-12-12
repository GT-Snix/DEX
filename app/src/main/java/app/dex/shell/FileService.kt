package app.dex.shell

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import app.dex.BuildConfig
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

    private fun run(vararg cmd: String): Pair<Int, String> = try {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor() to out
    } catch (e: Exception) { -1 to (e.message ?: "") }
}
