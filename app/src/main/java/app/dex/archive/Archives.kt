package app.dex.archive

import app.dex.fs.Fs
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Opens and extracts archives with libarchive. Nothing is ever written outside the folder it creates. */
object Archives {
    data class Entry(val path: String, val size: Long?, val isDir: Boolean, val locked: Boolean)
    data class Listing(val format: String, val entries: List<Entry>) {
        val locked get() = entries.any { it.locked }
        val files get() = entries.count { !it.isDir }
        val bytes get() = entries.sumOf { it.size ?: 0 }
    }
    data class Done(val folder: String, val files: Int, val skipped: List<String>)
    class NeedsPassword(val wrong: Boolean) : IOException()
    class Cancelled : IOException()

    /** One compressed file with no list of contents inside. */
    private val single = setOf("gz", "bz2", "xz", "zst", "lz4", "lzma", "lz", "z", "br").minus("br")
    private val packed = setOf("zip", "rar", "7z", "tar", "tgz", "tbz", "tbz2", "txz", "tzst", "tlz", "cab", "iso", "lha", "lzh", "cpio", "ar", "deb", "rpm",
        "jar", "war", "aar", "cbz", "cbr", "cb7", "cbt", "xapk", "apks", "apkm", "zipx")
    private val volume = Regex("(.+\\.(?:7z|zip|rar|tar))\\.(\\d{3})", RegexOption.IGNORE_CASE)
    private val oldRar = Regex("(.+)\\.r\\d\\d", RegexOption.IGNORE_CASE)
    private val newRar = Regex("(.+)\\.part(\\d+)\\.rar", RegexOption.IGNORE_CASE)

    /** ZIP has to come last: looking for it jumps to the end of the file, which breaks split RARs if it happens first. */
    private val formats: List<(Long) -> Unit> = listOf(Archive::readSupportFormatAr, Archive::readSupportFormatCpio, Archive::readSupportFormatLha, Archive::readSupportFormat7zip,
        Archive::readSupportFormatCab, Archive::readSupportFormatRar, Archive::readSupportFormatRar5, Archive::readSupportFormatIso9660, Archive::readSupportFormatZip)

    fun handles(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in packed || ext in single || volume.matches(name) || oldRar.matches(name)
    }

    /** All the parts of a split archive, in order. Tapping any part works. */
    fun parts(path: String): List<String> {
        val f = File(path); val siblings by lazy { f.parentFile?.listFiles()?.toList() ?: listOf(f) }
        fun numbered(re: Regex, base: String) = siblings.mapNotNull { s -> re.matchEntire(s.name)?.takeIf { it.groupValues[1].equals(base, true) }?.let { it.groupValues[2].toInt() to s.path } }
            .sortedBy { it.first }.let { l ->
                val gap = l.indices.firstOrNull { l[it].first != l[0].first + it }
                if (l.isEmpty() || l[0].first > 1 || gap != null) throw IOException("A part of this archive is missing. Put all the parts in one folder.")
                l.map { it.second }
            }
        newRar.matchEntire(f.name)?.let { return numbered(newRar, it.groupValues[1]) }
        volume.matchEntire(f.name)?.let { return numbered(volume, it.groupValues[1]) }
        val base = oldRar.matchEntire(f.name)?.groupValues?.get(1) ?: if (f.extension.equals("rar", true)) f.nameWithoutExtension else return listOf(path)
        val first = siblings.firstOrNull { it.name.equals("$base.rar", true) } ?: throw IOException("The first part, $base.rar, is missing.")
        return listOf(first.path) + siblings.filter { oldRar.matchEntire(it.name)?.groupValues?.get(1).equals(base, true) }.map { it.path }.sortedBy { it.lowercase() }
    }

    /** "photos.tar.gz" becomes "photos". */
    fun baseName(name: String): String {
        var n = (newRar.matchEntire(name) ?: volume.matchEntire(name) ?: oldRar.matchEntire(name))?.groupValues?.get(1) ?: name
        n = n.substringBeforeLast('.', n).ifEmpty { n }.let { if (n != name && !n.contains('.')) n else it }
        if (n.endsWith(".tar", true)) n = n.dropLast(4)
        return n.ifBlank { "Extracted" }
    }

    private fun text(b: ByteArray?): String? = b?.let {
        try { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(it)).toString() }
        // Old Windows ZIPs name files in the DOS code page.
        catch (_: Exception) { String(it, try { Charset.forName("IBM437") } catch (_: Exception) { Charsets.ISO_8859_1 }) }
    }

    /**
     * Turns a name from inside an archive into a safe relative path, or null if it tries to climb out.
     * Hostile archives use "../" or absolute paths to overwrite files elsewhere.
     */
    fun safe(raw: String): String? {
        val parts = raw.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || ".." in parts) return null
        return parts.joinToString("/") { p -> p.map { c -> if (c < ' ' || c in ":*?\"<>|") '_' else c }.joinToString("") }
    }

    private inline fun <T> read(path: String, password: String?, block: (Long) -> T): T {
        val files = parts(path)
        val a = Archive.readNew()
        try {
            Archive.readSupportFilterAll(a)
            // Without this, libarchive refuses any name that isn't plain English.
            Archive.setCharset(a, "UTF-8".toByteArray())
            Archive.readSupportFormatTar(a)
            if (File(path).extension.lowercase() in single) Archive.readSupportFormatRaw(a)
            // Named one by one to leave out libarchive's plain-text "mtree" format, which mistakes ordinary text for an archive.
            else for (add in formats) add(a)
            if (password != null) Archive.readAddPassphrase(a, password.toByteArray())
            Archive.readOpenFileNames(a, files.map { it.toByteArray() }.toTypedArray(), 256 * 1024)
            return block(a)
        } catch (e: ArchiveException) {
            throw explain(e, password)
        } finally { try { Archive.readFree(a) } catch (_: Exception) {} }
    }

    private fun explain(e: ArchiveException, password: String?): IOException {
        val m = e.message ?: ""
        return when {
            m.contains("passphrase", true) -> NeedsPassword(password != null)
            m.contains("encrypt", true) || m.contains("crypto", true) -> IOException(LOCKED)
            m.contains("Unrecognized archive format", true) -> IOException("This isn't an archive DEX can read, or it's damaged.")
            m.contains("truncated", true) || m.contains("CRC", true) || m.contains("checksum", true) -> IOException("This archive is damaged or incomplete ($m).")
            else -> IOException(m.ifEmpty { "Couldn't read this archive" })
        }
    }

    private fun nameOf(e: Long, path: String, raw: Boolean) = if (raw) baseName(File(path).name)
        else text(ArchiveEntry.pathname(e)) ?: ArchiveEntry.pathnameUtf8(e) ?: "unnamed"

    fun list(path: String, password: String? = null, limit: Int = 100_000): Listing = read(path, password) { a ->
        val out = mutableListOf<Entry>()
        while (out.size < limit) {
            val e = Archive.readNextHeader(a); if (e == 0L) break
            val raw = Archive.format(a) == Archive.FORMAT_RAW
            out += Entry(nameOf(e, path, raw), if (ArchiveEntry.sizeIsSet(e)) ArchiveEntry.size(e) else null,
                ArchiveEntry.filetype(e) == ArchiveEntry.AE_IFDIR, ArchiveEntry.isEncrypted(e))
        }
        val l = Listing(text(Archive.formatName(a)) ?: "Archive", out)
        // libarchive can unlock ZIP only. For old RARs it would otherwise try to unpack the scrambled data.
        if (l.locked && !l.format.startsWith("ZIP")) throw IOException(LOCKED)
        l
    }

    /**
     * Extracts into a new folder inside [into]. If anything fails, that new folder is removed again,
     * so there is never a half-finished copy that looks complete.
     */
    fun extract(path: String, into: String, password: String?, progress: (Long, String) -> Unit, cancelled: () -> Boolean): Done {
        val listing = list(path, password)
        val space = Fs.space(into).free
        if (listing.bytes > space - RESERVE) throw IOException("Not enough space: this needs ${app.dex.ui.fmtSize(listing.bytes)} and ${app.dex.ui.fmtSize(space)} is free.")
        val names = listing.entries.mapNotNull { safe(it.path) }
        // If everything already sits in one folder, use that folder instead of nesting it in another.
        val top = names.map { it.substringBefore('/') }.distinct().singleOrNull()
            ?.takeIf { t -> names.any { it.startsWith("$t/") } && listing.entries.none { !it.isDir && safe(it.path) == t } }
        val folder = File(into, Fs.freeName(into, top ?: baseName(File(path).name)))
        if (!folder.mkdirs()) throw IOException("Couldn't create a folder in ${into.substringAfterLast('/')}")
        val root = folder.canonicalPath
        val skipped = mutableListOf<String>()
        var files = 0; var written = 0L; var checked = 0L
        try {
            read(path, password) { a ->
                val buf = ByteBuffer.allocateDirect(256 * 1024)
                while (true) {
                    if (cancelled()) throw Cancelled()
                    val e = Archive.readNextHeader(a); if (e == 0L) break
                    val raw = Archive.format(a) == Archive.FORMAT_RAW
                    val name = nameOf(e, path, raw)
                    if (name == "." || name == "./") continue
                    val rel = safe(name)?.let { if (top != null) it.removePrefix(top).trimStart('/') else it }
                    if (rel == null) { skipped += name; continue }
                    if (rel.isEmpty()) continue
                    val out = File(folder, rel)
                    if (!out.canonicalPath.startsWith("$root/")) { skipped += name; continue }
                    when (ArchiveEntry.filetype(e)) {
                        ArchiveEntry.AE_IFDIR -> { out.mkdirs(); continue }
                        ArchiveEntry.AE_IFREG, 0 -> {}
                        else -> { skipped += name; continue } // links and devices have no place in shared storage
                    }
                    out.parentFile?.mkdirs()
                    // Two entries can share a name, or differ only by case, which Android storage treats as the same file.
                    val target = if (out.exists()) File(out.parentFile, Fs.freeName(out.parent!!, out.name)) else out
                    FileOutputStream(target).use { os ->
                        while (true) {
                            if (cancelled()) throw Cancelled()
                            buf.clear(); Archive.readData(a, buf); buf.flip()
                            if (!buf.hasRemaining()) break
                            written += buf.remaining()
                            while (buf.hasRemaining()) os.channel.write(buf)
                            // Archives can lie about sizes, so keep an eye on the real free space too.
                            if (written - checked > 32_000_000) {
                                checked = written; progress(written, rel)
                                if (Fs.space(into).free < RESERVE) throw IOException("Stopped: the phone was running out of space.")
                            }
                        }
                    }
                    if (ArchiveEntry.mtimeIsSet(e)) target.setLastModified(ArchiveEntry.mtime(e) * 1000)
                    files++
                    if (files % 25 == 0) progress(written, rel)
                }
            }
        } catch (e: Exception) { folder.deleteRecursively(); throw e }
        if (files == 0 && skipped.isNotEmpty()) { folder.deleteRecursively(); throw IOException("Nothing in this archive could be extracted safely.") }
        return Done(folder.path, files, skipped)
    }

    private const val LOCKED = "This archive is locked with a password. DEX can open locked ZIP files, but not locked RAR or 7z files."
    private const val RESERVE = 200_000_000L
}
