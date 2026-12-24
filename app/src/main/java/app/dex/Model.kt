package app.dex

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.dex.archive.Archives
import app.dex.fs.Fs
import app.dex.fs.NeedsDigix
import app.dex.fs.Node
import app.dex.safety.Guard
import app.dex.safety.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    data object Home : Screen
    data class Browse(val path: String) : Screen
    data class Search(val root: String) : Screen
    data class Preview(val path: String) : Screen
    data object Cleaner : Screen
    data object Trash : Screen
    data object Digix : Screen
    data object Settings : Screen
    data object Control : Screen
    data class Apps(val view: String) : Screen
    data class AppInfo(val pkg: String) : Screen
    data object Reports : Screen
    data object Modes : Screen
    data object Diagnostics : Screen
    data class Archive(val path: String, val into: String) : Screen
    data class ReportText(val name: String) : Screen
}

enum class SortBy { NAME, DATE, SIZE, TYPE }

class Model(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("dex", Context.MODE_PRIVATE)

    val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen get() = stack.last()

    var showHidden by mutableStateOf(prefs.getBoolean("hidden", false)); private set
    var grid by mutableStateOf(prefs.getBoolean("grid", false)); private set
    var sortBy by mutableStateOf(SortBy.valueOf(prefs.getString("sort", "NAME")!!)); private set
    var sortDesc by mutableStateOf(prefs.getBoolean("desc", false)); private set
    val pins = mutableStateListOf<String>().apply { addAll(prefs.getStringSet("pins", emptySet())!!.sorted()) }

    /** Copy/cut buffer. */
    var clip by mutableStateOf<List<String>>(emptyList()); private set
    var clipCut by mutableStateOf(false); private set

    /** A running long operation ("Copying 3 items"), or null. */
    var busy by mutableStateOf<String?>(null); private set
    /** One-line message shown at the bottom, cleared by the UI. */
    var toast by mutableStateOf<String?>(null)
    /** Bumped whenever files change, so open folders reload. */
    var tick by mutableStateOf(0); private set

    /** The file shown in the Quick Look sheet, and its number in the list it came from (0 = none). */
    var quickLook by mutableStateOf<Node?>(null)
    var quickLookNo by mutableStateOf(0)
    /** Where the Browse tab goes back to. */
    var lastBrowse: String = Fs.root

    /** Last listing per folder: going back shows instantly, then refreshes. */
    val listCache = HashMap<String, List<Node>>()

    fun go(s: Screen) { stack.add(s) }
    fun back(): Boolean { if (stack.size <= 1) return false; stack.removeAt(stack.lastIndex); return true }
    fun home() { stack.clear(); stack.add(Screen.Home) }
    fun browse(path: String) = go(Screen.Browse(path))

    fun toggleHidden() { showHidden = !showHidden; prefs.edit().putBoolean("hidden", showHidden).apply() }
    fun toggleGrid() { grid = !grid; prefs.edit().putBoolean("grid", grid).apply() }
    fun sort(by: SortBy) {
        if (sortBy == by) sortDesc = !sortDesc else { sortBy = by; sortDesc = by == SortBy.DATE || by == SortBy.SIZE }
        prefs.edit().putString("sort", sortBy.name).putBoolean("desc", sortDesc).apply()
    }
    fun togglePin(path: String) {
        if (path in pins) pins.remove(path) else pins.add(path)
        prefs.edit().putStringSet("pins", pins.toSet()).apply()
    }

    fun arrange(list: List<Node>): List<Node> {
        val visible = if (showHidden) list else list.filter { !it.hidden }
        val cmp: Comparator<Node> = when (sortBy) {
            SortBy.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortBy.DATE -> compareBy { it.modified }
            SortBy.SIZE -> compareBy { it.size }
            SortBy.TYPE -> compareBy<Node> { it.ext }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val c = if (sortDesc) cmp.reversed() else cmp
        // Folders always first, like every desktop file manager.
        return visible.sortedWith(compareBy<Node> { !it.isDir }.then(c))
    }

    fun changed() { tick++ }

    fun work(label: String, block: suspend () -> String?) {
        if (busy != null) { toast = "Wait for \"$busy\" to finish"; return }
        busy = label
        viewModelScope.launch {
            val msg = try { withContext(Dispatchers.IO) { block() } }
                catch (_: NeedsDigix) { "That needs Digix. Start it from the home screen." }
                catch (e: Exception) { "Failed: ${e.message}" }
            busy = null
            changed()
            if (msg != null) toast = msg
        }
    }

    // --- file operations ---

    fun copy(paths: List<String>) { clip = paths; clipCut = false; toast = "${paths.size} copied. Open a folder and paste." }
    fun cut(paths: List<String>) {
        val blocked = paths.filter { Guard.check(it).level == Guard.Level.BLOCKED }
        if (blocked.isNotEmpty()) { toast = Guard.check(blocked[0]).reason; return }
        clip = paths; clipCut = true; toast = "${paths.size} cut. Open a folder and paste."
    }
    fun clearClip() { clip = emptyList() }

    fun paste(dest: String) {
        val items = clip; val move = clipCut
        if (items.any { dest == it || dest.startsWith("$it/") }) { toast = "Can't put a folder inside itself."; return }
        work(if (move) "Moving ${items.size}" else "Copying ${items.size}") {
            var failed = 0
            for (src in items) {
                val name = src.substringAfterLast('/')
                if (move && src.substringBeforeLast('/') == dest) continue
                val target = "$dest/${Fs.freeName(dest, name)}"
                val ok = if (move) Fs.rename(src, target) || (Fs.copy(src, target) && Fs.deleteTree(src))
                         else Fs.copy(src, target)
                if (!ok) failed++
            }
            if (move) clip = emptyList()
            if (failed > 0) "$failed of ${items.size} failed" else null
        }
    }

    fun trash(paths: List<String>) = work("Moving ${paths.size} to trash") {
        val moved = paths.count { Trash.put(it) }
        if (moved == paths.size) "Moved $moved to trash" else "Moved $moved of ${paths.size}. The rest couldn't be moved and were left alone."
    }

    fun rename(path: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty() || '/' in clean) { toast = "Names can't be empty or contain /"; return }
        if (Guard.check(path).level == Guard.Level.BLOCKED) { toast = Guard.check(path).reason; return }
        work("Renaming") {
            val target = "${path.substringBeforeLast('/')}/$clean"
            when {
                Fs.exists(target) -> "Something called \"$clean\" is already there"
                Fs.rename(path, target) -> null
                else -> "Couldn't rename"
            }
        }
    }

    fun mkdir(parent: String, name: String) = work("Creating folder") {
        val n = name.trim()
        if (n.isEmpty() || '/' in n) "Names can't be empty or contain /"
        else if (Fs.exists("$parent/$n")) "\"$n\" already exists"
        else if (Fs.mkdir("$parent/$n")) null else "Couldn't create the folder"
    }

    // --- archives ---

    var extracting by mutableStateOf(false); private set
    @Volatile private var stopExtract = false
    /** The archive waiting for a password, and whether the last one tried was wrong. */
    var passwordFor by mutableStateOf<String?>(null)
    var passwordWrong by mutableStateOf(false); private set

    fun cancelExtract() { stopExtract = true }
    fun openArchive(path: String) { passwordWrong = false; go(Screen.Archive(path, path.substringBeforeLast('/'))) }

    fun extract(path: String, into: String, password: String?) {
        if (busy != null) { toast = "Wait for \"$busy\" to finish"; return }
        val from = screen
        stopExtract = false; extracting = true; passwordWrong = false; busy = "Extracting"
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching {
                Archives.extract(path, into, password, { n, name -> viewModelScope.launch { if (extracting) busy = "Extracting ${app.dex.ui.fmtSize(n)} · ${name.substringAfterLast('/')}" } }, { stopExtract })
            } }
            extracting = false; busy = null; changed()
            r.onSuccess { d ->
                // Drop the temporary copy another app handed over; it can be large.
                if (path.startsWith(getApplication<Application>().cacheDir.path)) File(path).delete()
                toast = "Extracted ${d.files} files" + if (d.skipped.isEmpty()) "" else ". Skipped ${d.skipped.size} links or unsafe names."
                if (screen == from) { back(); browse(d.folder) }
            }.onFailure { e -> when (e) {
                is Archives.NeedsPassword -> { passwordWrong = e.wrong; passwordFor = path }
                is Archives.Cancelled -> toast = "Cancelled. Nothing was left behind."
                else -> toast = e.message ?: "Couldn't extract this"
            } }
        }
    }

    /** An archive handed over by another app: DEX reads its own temporary copy and extracts to Downloads. */
    fun openForeignArchive(ctx: Context, uri: android.net.Uri) = work("Opening the archive") {
        val r = ctx.contentResolver
        val name = (r.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "archive.zip")
            .substringAfterLast('/').replace("..", "_")
        val dir = File(ctx.cacheDir, "incoming").apply { deleteRecursively(); mkdirs() }
        val f = File(dir, name)
        (r.openInputStream(uri) ?: throw java.io.IOException("The other app didn't share the file")).use { i -> f.outputStream().use { i.copyTo(it) } }
        withContext(Dispatchers.Main) { passwordWrong = false; go(Screen.Archive(f.path, "${Fs.root}/Download")) }
        null
    }

    fun restore(items: List<Trash.Item>) = work("Restoring ${items.size}") {
        val bad = items.count { Trash.restore(it) == null }
        if (bad == 0) "Restored ${items.size}" else "$bad couldn't be restored"
    }

    fun purge(items: List<Trash.Item>) = work("Deleting ${items.size} forever") {
        items.forEach(Trash::purge); "Deleted forever"
    }

    // --- opening files in other apps ---

    fun mime(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "*/*"

    private fun uri(ctx: Context, path: String) = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(path))

    /** Files open in the Quick Look sheet first; from there Open goes to DEX's viewer or another app. */
    @Suppress("UNUSED_PARAMETER")
    fun openFile(ctx: Context, n: Node) { quickLookNo = 0; quickLook = n }

    fun open(ctx: Context, path: String) {
        if (Archives.handles(path.substringAfterLast('/'))) { openArchive(path); return }
        if (Fs.restricted(path)) { toast = "Other apps can't open files inside Android/data. Copy it out first."; return }
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri(ctx, path), mime(path))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: ActivityNotFoundException) { toast = "No app can open this" }
    }

    fun share(ctx: Context, paths: List<String>) {
        val files = paths.filter { !Fs.restricted(it) && File(it).isFile }
        if (files.isEmpty()) { toast = "Only files outside Android/data can be shared"; return }
        val uris = ArrayList(files.map { uri(ctx, it) })
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]).setType(mime(files[0]))
                else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).setType("*/*")
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
