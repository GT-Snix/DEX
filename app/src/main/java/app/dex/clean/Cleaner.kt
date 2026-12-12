package app.dex.clean

import android.content.Context
import android.content.pm.PackageManager
import android.provider.MediaStore
import app.dex.fs.Fs
import app.dex.fs.Local
import app.dex.safety.Guard
import app.dex.safety.Pkgs
import app.dex.shell.Shell
import java.io.File

/**
 * Finds space that can be given back. Every finding says why it was flagged.
 * `sure` findings are pre-selected; the rest are for the user to review.
 */
object Cleaner {
    enum class Kind(val title: String) {
        APP_CACHES("App caches"),
        EXTERNAL_CACHES("App cache folders"),
        ORPHANS("Left behind by uninstalled apps"),
        UNCLAIMED("Folders no installed app claims"),
        THUMBNAILS("Thumbnail caches"),
        APKS("Installer files (APK)"),
        EMPTY("Empty folders"),
        LARGE("Large files"),
    }

    data class Item(val path: String, val label: String, val note: String, val bytes: Long, val sure: Boolean)
    data class Group(val kind: Kind, val explain: String, val items: List<Item>) { val bytes get() = items.sumOf { it.bytes } }

    /** Marker path for the system cache trim, which is one action rather than files. */
    const val SYSTEM_TRIM = "dex:trim-caches"

    fun scan(ctx: Context, progress: (String) -> Unit): List<Group> {
        Pkgs.refresh()
        val out = mutableListOf<Group>()
        fun add(k: Kind, explain: String, items: List<Item>) { if (items.isNotEmpty()) out += Group(k, explain, items.sortedByDescending { it.bytes }) }

        if (Shell.ready) {
            progress("Reading app cache sizes from Android")
            add(Kind.APP_CACHES, "Caches inside each app's private storage, as last measured by Android. Apps rebuild them when needed. DEX asks Android to trim them, the same way Settings does.", systemCaches())
            progress("Looking inside Android/data")
            add(Kind.EXTERNAL_CACHES, "The cache folder inside each app's Android/data folder. Apps recreate it as needed.", externalCaches())
        }
        progress("Checking app folders against installed apps")
        add(Kind.ORPHANS, "Android/data, obb and media folders whose app is no longer installed. Nothing uses them.", orphans())
        progress("Checking top-level folders")
        add(Kind.UNCLAIMED, "Folders at the top of your storage that no installed app has written to or is named after. Usually left by apps you removed, but look before you clean.", unclaimed(ctx))
        progress("Looking for thumbnail caches")
        add(Kind.THUMBNAILS, "Small preview images the gallery rebuilds by itself.", thumbnails())
        progress("Looking for installer files")
        add(Kind.APKS, "APK files. Ones for apps already installed at the same or newer version are safe to remove.", apks())
        progress("Looking for empty folders")
        add(Kind.EMPTY, "Folders with nothing in them, outside the system folders.", empties())
        progress("Looking for large files")
        add(Kind.LARGE, "Files over 200 MB. Nothing wrong with them; this is just where the space is.", large())
        return out
    }

    // --- system caches (needs Shizuku) ---

    private fun systemCaches(): List<Item> {
        val text = Shell.diskStats() ?: return emptyList()
        fun arr(key: String) = Regex("$key: \\[(.*?)]").find(text)?.groupValues?.get(1)
        val names = arr("Package Names")?.split(',')?.map { it.trim().trim('"') } ?: return emptyList()
        val caches = arr("Cache Sizes")?.split(',')?.map { it.trim().toLongOrNull() ?: 0 } ?: return emptyList()
        if (names.size != caches.size) return emptyList()
        val total = caches.sum()
        if (total < 1_000_000) return emptyList()
        val top = names.zip(caches).sortedByDescending { it.second }.take(5)
            .joinToString(", ") { "${Pkgs.label(it.first) ?: it.first} ${app.dex.ui.fmtSize(it.second)}" }
        return listOf(Item(SYSTEM_TRIM, "All app caches", "Biggest: $top", total, sure = true))
    }

    private fun externalCaches(): List<Item> {
        val base = "${Fs.root}/Android/data"
        return Fs.list(base).filter { it.isDir && Pkgs.installed(it.name) }.mapNotNull { app ->
            val c = "${app.path}/cache"
            if (!Fs.exists(c)) return@mapNotNull null
            val n = Fs.size(c)
            if (n < 512 * 1024) null else Item(c, Pkgs.label(app.name) ?: app.name, app.name, n, sure = true)
        }
    }

    // --- leftovers ---

    private fun orphans(): List<Item> = listOf("data", "obb", "media").flatMap { kind ->
        val base = "${Fs.root}/Android/$kind"
        if (!Fs.canRead(base)) return@flatMap emptyList()
        Fs.list(base).filter { it.isDir && it.name.contains('.') && !Pkgs.installed(it.name) }.map {
            Item(it.path, it.name, "Android/$kind · app not installed", Fs.size(it.path), sure = true)
        }
    }

    private val systemish = Guard.standard + setOf("MIUI", "Xiaomi", ".dex-trash", "lost+found", ".Trash", ".thumbnails")

    private fun unclaimed(ctx: Context): List<Item> {
        val labels = Pkgs.labelsLower()
        val pkgParts = Pkgs.all().flatMap { it.packageName.split('.') }.filter { it.length > 3 }.mapTo(HashSet()) { Pkgs.norm(it) }
        return Local.list(Fs.root).filter { it.isDir && it.name !in systemish }.mapNotNull { dir ->
            val n = Pkgs.norm(dir.name)
            if (n.isEmpty() || n in labels || n in pkgParts) return@mapNotNull null
            val owners = owners(ctx, dir.path)
            if (owners.any { Pkgs.installed(it) }) return@mapNotNull null
            val why = if (owners.isEmpty()) "No installed app wrote here or is named after it"
                else "Written by ${owners.joinToString()}, not installed"
            Item(dir.path, dir.name, why, Local.size(dir.path), sure = false)
        }
    }

    /** Which apps created the media files in [dir], according to Android's media database. */
    fun owners(ctx: Context, dir: String): Set<String> = try {
        ctx.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            arrayOf(MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
            "${MediaStore.MediaColumns.DATA} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} IS NOT NULL",
            arrayOf("$dir/%"), null,
        )?.use { c -> buildSet { while (c.moveToNext() && size < 20) add(c.getString(0)) } } ?: emptySet()
    } catch (_: Exception) { emptySet() }

    // --- regenerable / redundant files ---

    private fun thumbnails(): List<Item> = listOf("DCIM/.thumbnails", "Pictures/.thumbnails", "Movies/.thumbnails", "Music/.thumbnails")
        .map { "${Fs.root}/$it" }.filter { File(it).isDirectory }
        .map { Item(it, it.removePrefix(Fs.root + "/"), "Rebuilt automatically", Local.size(it), sure = true) }
        .filter { it.bytes > 0 }

    private fun apks(): List<Item> {
        val pm = Pkgs.manager()
        return walk(maxDepth = 4).filter { !it.isDirectory && it.name.endsWith(".apk", true) }.map { f ->
            val info = try { pm.getPackageArchiveInfo(f.path, PackageManager.PackageInfoFlags.of(0)) } catch (_: Exception) { null }
            val have = info?.let { Pkgs.info(it.packageName) }
            val sure = info != null && have != null && have.longVersionCode >= info.longVersionCode
            val note = when {
                info == null -> "Can't read this APK"
                sure -> "${Pkgs.label(info.packageName)} is installed (same or newer)"
                have != null -> "Newer than the installed ${Pkgs.label(info.packageName)}"
                else -> "Not installed"
            }
            Item(f.path, f.name, note, f.length(), sure)
        }.toList()
    }

    private fun empties(): List<Item> = walk(maxDepth = 8)
        .filter { it.isDirectory && it.list()?.isEmpty() == true }
        .filter { Guard.check(it.path).level == Guard.Level.OK }
        .map { Item(it.path, it.path.removePrefix(Fs.root + "/"), "Empty", 0, sure = true) }
        .toList()

    private fun large(): List<Item> = walk(maxDepth = 10)
        .filter { it.isFile && it.length() > 200L * 1024 * 1024 }
        .map { Item(it.path, it.name, it.parent!!.removePrefix(Fs.root + "/"), it.length(), sure = false) }
        .toList()

    /** Shared storage, skipping Android/ (handled above), DEX's trash and hidden thumbnail caches. */
    private fun walk(maxDepth: Int): Sequence<File> = File(Fs.root).walkTopDown().maxDepth(maxDepth)
        .onEnter { d -> d.path == Fs.root || (d.name != "Android" || d.parentFile?.path != Fs.root) && d.name != ".dex-trash" && d.name != ".thumbnails" }
        .filter { it.path != Fs.root }

    /** Deletes the chosen items. Returns how many bytes Android now reports as freed. */
    fun clean(items: List<Item>, progress: (String) -> Unit): Pair<Long, List<String>> {
        val before = Fs.space().free
        val failed = mutableListOf<String>()
        for (it in items) {
            progress(it.label)
            if (it.path == SYSTEM_TRIM) { if (!Shell.trimCaches()) failed += "App caches"; continue }
            // The guard runs again here: a finding can never override it.
            if (Guard.check(it.path).level == Guard.Level.BLOCKED) { failed += "${it.label} (protected)"; continue }
            val ok = try { Fs.deleteTree(it.path) } catch (_: Exception) { false }
            if (!ok) failed += it.label
        }
        return (Fs.space().free - before).coerceAtLeast(0) to failed
    }
}
