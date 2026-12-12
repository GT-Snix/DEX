package app.dex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import app.dex.Model
import app.dex.Screen
import app.dex.SortBy
import app.dex.fs.Fs
import app.dex.fs.NeedsDigix
import app.dex.fs.Node
import app.dex.safety.Guard
import app.dex.digix.Digix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface Dialog {
    data class Rename(val path: String) : Dialog
    data object NewFolder : Dialog
    data class Delete(val paths: List<String>) : Dialog
    data class Info(val paths: List<String>) : Dialog
    data object GoTo : Dialog
}

/** Friendly label for a path segment, so the bar reads "Phone › Download" and not "storage › emulated › 0". */
fun crumbs(path: String): List<Pair<String, String>> {
    val r = Fs.root
    if (path.startsWith(r)) {
        val out = mutableListOf("Phone" to r)
        path.removePrefix(r).split('/').filter { it.isNotEmpty() }.fold(r) { acc, s -> "$acc/$s".also { out += s to it } }
        return out
    }
    val out = mutableListOf<Pair<String, String>>()
    path.split('/').filter { it.isNotEmpty() }.fold("") { acc, s -> "$acc/$s".also { out += s to it } }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Browser(m: Model, path: String, showBack: Boolean) {
    val ctx = LocalContext.current
    var nodes by remember(path) { mutableStateOf(m.listCache[path]) }
    var error by remember(path) { mutableStateOf<String?>(null) }
    val sel = remember(path) { mutableStateListOf<String>() }
    var filter by remember(path) { mutableStateOf(Filter.ALL) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    val shellState = Digix.state.value
    m.lastBrowse = path

    LaunchedEffect(path, m.tick, shellState) {
        try {
            val l = withContext(Dispatchers.IO) {
                if (!Fs.exists(path)) throw IllegalStateException("This folder doesn't exist any more.")
                Fs.list(path)
            }
            nodes = l; m.listCache[path] = l; error = null
            sel.retainAll(l.map { it.path }.toSet())
        } catch (_: NeedsDigix) { error = "digix"; nodes = emptyList() }
        catch (e: Exception) { error = e.message ?: "Couldn't open this folder"; nodes = emptyList() }
    }
    val arranged = remember(nodes, m.showHidden, m.sortBy, m.sortDesc) { nodes?.let(m::arrange) }
    val shown = remember(arranged, filter) { arranged?.filter { filter.matches(it) } }
    val available = remember(arranged) { Filter.entries.filter { f -> f == Filter.ALL || arranged?.any { f.matches(it) } == true } }
    val selecting = sel.isNotEmpty()
    BackHandler(selecting) { sel.clear() }
    BackHandler(!selecting && filter != Filter.ALL) { filter = Filter.ALL }

    fun tap(n: Node) {
        when {
            selecting -> if (n.path in sel) sel.remove(n.path) else sel.add(n.path)
            n.isDir -> m.browse(n.path)
            else -> { m.quickLookNo = (shown?.indexOf(n) ?: -1) + 1; m.quickLook = n }
        }
    }
    fun long(n: Node) { if (n.path !in sel) sel.add(n.path) }

    Column(Modifier.fillMaxSize()) {
        // --- red header ---
        if (selecting) {
            TopBar("${sel.size} selected", onBack = { sel.clear() }) {
                IconButton(onClick = { shown?.let { l -> sel.clear(); sel.addAll(l.map { it.path }) } }) { Icon(Icons.Rounded.SelectAll, "Select all") }
            }
        } else {
            TopBar("Browse / ${crumbs(path).last().first}", onBack = if (showBack) ({ m.back() }) else null) {
                IconButton(onClick = { m.go(Screen.Search(path)) }) { Icon(Icons.Rounded.Search, "Search here") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "View and sort") }
                    DropdownMenu(menu, { menu = false }, containerColor = C.raised) {
                        SortBy.entries.forEach { s ->
                            val arrow = if (m.sortBy == s) if (m.sortDesc) "  ↓" else "  ↑" else ""
                            DropdownMenuItem({ Text("Sort by ${s.name.lowercase()}$arrow") }, { m.sort(s); menu = false })
                        }
                        HorizontalDivider(color = C.line)
                        DropdownMenuItem({ Text(if (m.grid) "List view" else "Grid view") }, { m.toggleGrid(); menu = false })
                        DropdownMenuItem({ Text(if (m.showHidden) "Hide hidden files" else "Show hidden files") }, { m.toggleHidden(); menu = false })
                        DropdownMenuItem({ Text("New folder") }, { dialog = Dialog.NewFolder; menu = false })
                        DropdownMenuItem({ Text(if (path in m.pins) "Unpin from Places" else "Pin to Places") }, { m.togglePin(path); menu = false })
                        DropdownMenuItem({ Text("Go to path…") }, { dialog = Dialog.GoTo; menu = false })
                        DropdownMenuItem({ Text("Folder info") }, { dialog = Dialog.Info(listOf(path)); menu = false })
                    }
                }
            }
        }
        // --- path: every segment is a button, long-press to type a path ---
        val c = crumbs(path)
        val crumbState = rememberLazyListState()
        LaunchedEffect(path) { crumbState.scrollToItem(c.lastIndex.coerceAtLeast(0)) }
        LazyRow(state = crumbState, contentPadding = PaddingValues(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(36.dp)) {
            itemsIndexed(c) { i, (label, p) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i > 0) Icon(Icons.Rounded.ChevronRight, null, tint = C.faint, modifier = Modifier.size(16.dp))
                    Text(label, fontSize = 14.sp, color = if (i == c.lastIndex) C.text else C.dim, fontWeight = if (i == c.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                            .combinedClickable(onClick = { if (p != path) m.browse(p) }, onLongClick = { dialog = Dialog.GoTo })
                            .padding(horizontal = 6.dp, vertical = 4.dp))
                }
            }
        }
        // --- type filters ---
        if (available.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            items(available) { f -> Chip(f.label, f == filter) { filter = f } }
        }
        val all = arranged?.size ?: 0
        val sortWord = when (m.sortBy) { SortBy.NAME -> "name"; SortBy.DATE -> "date"; SortBy.SIZE -> "size"; SortBy.TYPE -> "type" }
        Text(
            (if (filter == Filter.ALL) "$all items" else "${shown?.size ?: 0} of $all items") + " • Sorted by $sortWord",
            fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp),
        )
        HorizontalDivider(color = C.line)

        // --- content ---
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val list = shown
            when {
                error == "digix" -> Column(Modifier.padding(top = 24.dp)) {
                    Text("Android keeps this folder from normal apps.", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
                    Text("Every file manager hits this since Android 11. With Digix running, DEX reads it as the shell user, the same way adb does.",
                        color = C.dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                    DigixCard { m.go(Screen.Digix) }
                }
                error != null -> Hint(error!!)
                list == null -> Hint("Loading…")
                list.isEmpty() -> Hint(if (nodes.isNullOrEmpty()) "Empty folder" else if (filter != Filter.ALL) "Nothing of that type here." else "Only hidden files here. Show them from the sort menu.")
                m.grid -> LazyVerticalGrid(GridCells.Adaptive(100.dp), contentPadding = PaddingValues(10.dp, 10.dp, 10.dp, 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { it.path }) { n -> FileTile(n, n.path in sel, { tap(n) }, { long(n) }) }
                }
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    itemsIndexed(list, key = { _, n -> n.path }) { i, n -> FileRow(n, i + 1, n.path in sel, selecting, { tap(n) }, { long(n) }) }
                }
            }
        }

        // --- bottom bars ---
        if (selecting) {
            val one = sel.singleOrNull()
            Row(Modifier.fillMaxWidth().background(C.panel).padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Action(Icons.Rounded.ContentCopy, "Copy") { m.copy(sel.toList()); sel.clear() }
                Action(Icons.Rounded.ContentCut, "Move") { m.cut(sel.toList()); if (m.clip.isNotEmpty()) sel.clear() }
                if (one != null) Action(Icons.Rounded.DriveFileRenameOutline, "Rename") { dialog = Dialog.Rename(one) }
                Action(Icons.Rounded.Share, "Share") { m.share(ctx, sel.toList()) }
                Action(Icons.Rounded.Info, "Info") { dialog = Dialog.Info(sel.toList()) }
                Action(Icons.Rounded.Delete, "Delete") { dialog = Dialog.Delete(sel.toList()) }
            }
        } else if (m.clip.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(C.ink).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ContentPaste, null, tint = C.accent, modifier = Modifier.size(20.dp))
                Text("  ${m.clip.size} ${if (m.clipCut) "to move" else "to copy"}", modifier = Modifier.weight(1f), color = C.onInk)
                TextButton(onClick = { m.clearClip() }) { Text("Cancel", color = C.onInk.copy(alpha = 0.7f)) }
                Pill(if (m.clipCut) "Move here" else "Paste here", filled = true) { if (m.busy == null) m.paste(path) }
            }
        }
    }

    when (val d = dialog) {
        is Dialog.Rename -> TextDialog("Rename", d.path.substringAfterLast('/'), "Rename", selectBase = true, onDismiss = { dialog = null }) { m.rename(d.path, it); sel.clear(); dialog = null }
        Dialog.NewFolder -> TextDialog("New folder", "", "Create", onDismiss = { dialog = null }) { m.mkdir(path, it); dialog = null }
        Dialog.GoTo -> TextDialog("Go to path", path, "Go", onDismiss = { dialog = null }) { p -> dialog = null; m.browse(p.trimEnd('/').ifEmpty { "/" }) }
        is Dialog.Delete -> DeleteDialog(d.paths, onDismiss = { dialog = null }) { ok -> m.trash(ok); sel.clear(); dialog = null }
        is Dialog.Info -> InfoDialog(d.paths) { dialog = null }
        null -> {}
    }
}

@Composable
fun Hint(t: String) = Text(t, color = C.dim, modifier = Modifier.padding(24.dp))

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = C.text, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = C.dim)
    }
}

/** Lists what will go to the trash, what is protected and why, and warns about careful items. */
@Composable
fun DeleteDialog(paths: List<String>, onDismiss: () -> Unit, onConfirm: (List<String>) -> Unit) {
    val verdicts = remember(paths) { paths.associateWith { Guard.check(it) } }
    val blocked = verdicts.filter { it.value.level == Guard.Level.BLOCKED }
    val careful = verdicts.filter { it.value.level == Guard.Level.CAREFUL }
    val allowed = paths.filter { it !in blocked }
    var understood by remember { mutableStateOf(false) }
    val needsAck = careful.isNotEmpty()

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (allowed.isEmpty()) "Protected" else "Move to trash?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (allowed.isNotEmpty()) Text(
                    if (allowed.size == 1) "\"${allowed[0].substringAfterLast('/')}\" goes to DEX's trash. You can restore it for 30 days."
                    else "${allowed.size} items go to DEX's trash. You can restore them for 30 days.", color = C.dim)
                blocked.entries.take(4).forEach { (p, v) ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.danger.copy(alpha = 0.12f)).padding(10.dp)) {
                        Text("Won't delete ${p.substringAfterLast('/')}", color = C.danger, style = MaterialTheme.typography.labelLarge)
                        Text(v.reason, style = MaterialTheme.typography.bodySmall, color = C.text)
                    }
                }
                if (blocked.size > 4) Text("…and ${blocked.size - 4} more protected items", color = C.dim)
                careful.entries.take(3).forEach { (p, v) ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.warn.copy(alpha = 0.12f)).padding(10.dp)) {
                        Text(p.substringAfterLast('/'), color = C.warn, style = MaterialTheme.typography.labelLarge)
                        Text(v.reason, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (needsAck) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(understood, { understood = it })
                    Text("I know what this is", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            if (allowed.isNotEmpty()) TextButton(onClick = { onConfirm(allowed) }, enabled = !needsAck || understood) {
                Text(if (blocked.isEmpty()) "Move to trash" else "Trash the other ${allowed.size}", color = C.danger)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (allowed.isEmpty()) "OK" else "Cancel") } },
        containerColor = C.raised,
    )
}
