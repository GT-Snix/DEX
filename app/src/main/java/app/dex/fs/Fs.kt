package app.dex.fs

import android.os.Environment
import android.os.StatFs
import app.dex.shell.Shell
import java.io.File

/** One file or folder as DEX shows it. Sizes are bytes, times are epoch millis. */
data class Node(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
) {
    val hidden get() = name.startsWith(".")
    val ext get() = if (isDir) "" else name.substringAfterLast('.', "").lowercase()
    val parent get() = path.substringBeforeLast('/')
}

/** What a backend can do. Local uses the app's own access, Shell runs as the adb shell user through Shizuku. */
interface Backend {
    fun list(path: String): List<Node>
    fun count(path: String): Int
    fun size(path: String): Long
    fun exists(path: String): Boolean
    fun mkdir(path: String): Boolean
    fun rename(from: String, to: String): Boolean
    fun deleteTree(path: String): Boolean
    fun copy(from: String, to: String): Boolean
}

/** Thrown when a path sits in Android/data or Android/obb and Shizuku is not connected. */
class NeedsShizuku : Exception("This folder needs Shizuku")

object Fs {
    val root: String = Environment.getExternalStorageDirectory().absolutePath

    /** Android 11+ hides these from every normal app, even with all-files access. */
    fun restricted(p: String): Boolean {
        val d = "$root/Android/data"
        val o = "$root/Android/obb"
        return p == d || p.startsWith("$d/") || p == o || p.startsWith("$o/")
    }

    fun canRead(p: String) = !restricted(p) || Shell.ready

    private fun pick(vararg paths: String): Backend =
        if (paths.any(::restricted)) Shell.backend() ?: throw NeedsShizuku() else Local

    fun list(path: String) = pick(path).list(path)
    fun count(path: String) = pick(path).count(path)
    fun size(path: String) = pick(path).size(path)
    fun exists(path: String) = pick(path).exists(path)
    fun mkdir(path: String) = pick(path).mkdir(path)
    fun rename(from: String, to: String) = pick(from, to).rename(from, to)
    fun deleteTree(path: String) = pick(path).deleteTree(path)
    fun copy(from: String, to: String) = pick(from, to).copy(from, to)

    /** "name (1).ext", "name (2).ext"... until nothing at [dir] has that name. */
    fun freeName(dir: String, name: String): String {
        if (!exists("$dir/$name")) return name
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var i = 1
        while (exists("$dir/$base ($i)$ext")) i++
        return "$base ($i)$ext"
    }

    data class Space(val total: Long, val free: Long) { val used get() = total - free }

    fun space(path: String = root): Space = try {
        val s = StatFs(path)
        Space(s.totalBytes, s.availableBytes)
    } catch (_: Exception) { Space(0, 0) }
}

object Local : Backend {
    private fun node(f: File) = Node(f.absolutePath, f.name, f.isDirectory, if (f.isDirectory) 0 else f.length(), f.lastModified())

    override fun list(path: String): List<Node> = File(path).listFiles()?.map(::node) ?: emptyList()
    override fun count(path: String) = File(path).list()?.size ?: 0
    override fun size(path: String): Long = sizeOf(File(path))
    override fun exists(path: String) = File(path).exists()
    override fun mkdir(path: String) = File(path).mkdirs()
    override fun rename(from: String, to: String) = File(from).renameTo(File(to))
    override fun deleteTree(path: String) = File(path).deleteRecursively()
    override fun copy(from: String, to: String) = copyTree(File(from), File(to))

    fun sizeOf(f: File): Long {
        if (!f.isDirectory) return f.length()
        var total = 0L
        val stack = ArrayDeque<File>().apply { add(f) }
        while (stack.isNotEmpty()) {
            val d = stack.removeLast()
            val kids = d.listFiles() ?: continue
            for (k in kids) {
                // Never follow symlinks: they can loop or point outside the tree.
                if (java.nio.file.Files.isSymbolicLink(k.toPath())) continue
                if (k.isDirectory) stack.add(k) else total += k.length()
            }
        }
        return total
    }

    fun copyTree(src: File, dst: File): Boolean {
        if (src.isDirectory) {
            if (!dst.exists() && !dst.mkdirs()) return false
            for (k in src.listFiles() ?: return false) if (!copyTree(k, File(dst, k.name))) return false
            dst.setLastModified(src.lastModified())
            return true
        }
        src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
        dst.setLastModified(src.lastModified())
        return dst.length() == src.length()
    }
}
