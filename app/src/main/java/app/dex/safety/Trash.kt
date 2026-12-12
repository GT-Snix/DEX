package app.dex.safety

import app.dex.fs.Fs
import java.io.File

/**
 * Deleting from the browser moves things here first: /sdcard/.dex-trash/<id>/<name> plus <id>/.origin.
 * A rename on the same storage is instant, so it costs nothing. Items older than 30 days are removed.
 */
object Trash {
    data class Item(val id: String, val origin: String, val name: String, val deletedAt: Long, val payload: String, val isDir: Boolean)

    val dir get() = File(Fs.root, ".dex-trash")
    private const val KEEP_DAYS = 30L

    private fun ensure() {
        if (!dir.exists()) dir.mkdirs()
        File(dir, ".nomedia").let { if (!it.exists()) it.createNewFile() }
    }

    /** Moves [path] into the trash. Returns false if it could not be moved (nothing is deleted then). */
    fun put(path: String): Boolean {
        if (Guard.check(path).level == Guard.Level.BLOCKED) return false
        ensure()
        val id = "${System.currentTimeMillis()}-${(1000..9999).random()}"
        val box = File(dir, id).apply { mkdirs() }
        File(box, ".origin").writeText(path)
        val name = path.substringAfterLast('/')
        val dest = "${box.absolutePath}/$name"
        if (Fs.rename(path, dest)) return true
        // Different filesystem (Android/data, SD card): copy, check, then delete.
        if (Fs.copy(path, dest) && Fs.deleteTree(path)) return true
        box.deleteRecursively()
        return false
    }

    fun list(): List<Item> = (dir.listFiles() ?: emptyArray()).filter { it.isDirectory }.mapNotNull { box ->
        val origin = File(box, ".origin").takeIf { it.exists() }?.readText() ?: return@mapNotNull null
        val payload = box.listFiles()?.firstOrNull { it.name != ".origin" } ?: return@mapNotNull null
        Item(box.name, origin, payload.name, box.name.substringBefore('-').toLongOrNull() ?: box.lastModified(), payload.absolutePath, payload.isDirectory)
    }.sortedByDescending { it.deletedAt }

    /** Puts the item back where it was. Returns the path it landed at, or null. */
    fun restore(item: Item): String? {
        val parent = item.origin.substringBeforeLast('/')
        if (!Fs.exists(parent)) Fs.mkdir(parent)
        val target = "$parent/${Fs.freeName(parent, item.name)}"
        val ok = Fs.rename(item.payload, target) || (Fs.copy(item.payload, target) && Fs.deleteTree(item.payload))
        if (!ok) return null
        File(dir, item.id).deleteRecursively()
        return target
    }

    fun purge(item: Item) = File(dir, item.id).deleteRecursively()

    fun purgeOld() {
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * 24 * 3600 * 1000
        list().filter { it.deletedAt < cutoff }.forEach(::purge)
    }
}
