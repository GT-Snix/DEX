package app.dex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dex.Model
import app.dex.Screen
import app.dex.clean.Cleaner
import app.dex.digix.Digix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CleanerScreen(m: Model) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<Cleaner.Group>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<String>() }
    val open = remember { mutableStateListOf<Cleaner.Kind>() }

    fun scan() {
        status = "Starting"; result = null; groups = null
        scope.launch {
            val g = withContext(Dispatchers.IO) { Cleaner.scan(ctx) { s -> status = s } }
            groups = g; status = null
            picked.clear(); picked.addAll(g.flatMap { it.items }.filter { it.sure }.map { it.path })
        }
    }
    val all = groups?.flatMap { it.items } ?: emptyList()
    val chosen = all.filter { it.path in picked }
    val chosenBytes = chosen.sumOf { it.bytes }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { m.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Cleaner", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (groups != null && status == null) TextButton(onClick = ::scan) { Text("Scan again") }
        }
        if (status != null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.raised)

        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!Digix.ready) item { DigixCard { m.go(Screen.Digix) } }
            if (groups == null && status == null) item {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Find space you can take back", style = MaterialTheme.typography.titleMedium)
                    Text("DEX checks app caches, folders left by apps you uninstalled, thumbnail caches, installer files, empty folders and large files. Nothing is deleted until you pick it and confirm. Protected folders are never touched.",
                        color = C.dim, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = ::scan, colors = ButtonDefaults.buttonColors(C.accent, C.onAccent)) { Text("Scan") }
                }
            }
            status?.let { s -> item { Text("$s…", color = C.dim, modifier = Modifier.padding(20.dp)) } }
            result?.let { r -> item { Text(r, color = C.ok, modifier = Modifier.padding(20.dp)) } }
            groups?.let { gs ->
                if (gs.isEmpty()) item { Hint("Nothing to clean. Your storage is tidy.") }
                gs.forEach { g ->
                    item(key = g.kind.name) {
                        val selIn = g.items.count { it.path in picked }
                        val expanded = g.kind in open
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.panel)) {
                            Row(Modifier.fillMaxWidth().clickable { if (expanded) open.remove(g.kind) else open.add(g.kind) }.padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(selIn == g.items.size, {
                                    if (selIn == g.items.size) picked.removeAll(g.items.map { it.path }.toSet())
                                    else g.items.forEach { if (it.path !in picked) picked.add(it.path) }
                                })
                                Column(Modifier.weight(1f)) {
                                    Text(g.kind.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${g.items.size} · ${fmtSize(g.bytes)}" + if (selIn in 1 until g.items.size) " · $selIn picked" else "", color = C.dim, style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = C.dim)
                            }
                            if (expanded) {
                                Text(g.explain, color = C.dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
                                g.items.take(300).forEach { it ->
                                    Row(Modifier.fillMaxWidth().clickable { if (it.path in picked) picked.remove(it.path) else picked.add(it.path) }.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(it.path in picked, { _ -> if (it.path in picked) picked.remove(it.path) else picked.add(it.path) })
                                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                            Text(it.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
                                            Text(it.note, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (it.sure) C.dim else C.warn, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Text(if (it.bytes > 0) fmtSize(it.bytes) else "", color = C.dim, style = MaterialTheme.typography.bodySmall)
                                        if (it.path != Cleaner.SYSTEM_TRIM) IconButton(onClick = { m.browse(if (java.io.File(it.path).isDirectory || it.path.contains("/Android/")) it.path else it.path.substringBeforeLast('/')) }) {
                                            Icon(Icons.Rounded.FolderOpen, "Show in folder", tint = C.faint)
                                        }
                                    }
                                }
                                if (g.items.size > 300) Text("Showing the 300 biggest of ${g.items.size}", color = C.dim, modifier = Modifier.padding(16.dp))
                            }
                        }
                    }
                }
            }
        }

        if (groups != null && status == null && chosen.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().background(C.panel).padding(12.dp)) {
                Button(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(C.accent, C.onAccent)) {
                    Text("Clean ${chosen.size} items · ${fmtSize(chosenBytes)}")
                }
            }
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete for good?") },
        text = {
            Text("Cleaned items skip the trash, because most are caches and leftovers that can't be useful again. " +
                "${chosen.size} items, about ${fmtSize(chosenBytes)}." +
                if (chosen.any { !it.sure }) "\n\nYou picked some items marked for review. Make sure you don't need them." else "",
                color = C.dim)
        },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                val list = chosen
                status = "Cleaning"
                scope.launch {
                    val (freed, failed) = withContext(Dispatchers.IO) { Cleaner.clean(list) { s -> status = "Cleaning $s" } }
                    status = null; groups = null; picked.clear(); m.changed()
                    result = "Freed ${fmtSize(freed)}, measured from free space before and after." +
                        if (failed.isEmpty()) "" else " Couldn't remove: ${failed.take(5).joinToString()}" + if (failed.size > 5) " and ${failed.size - 5} more." else "."
                }
            }) { Text("Delete", color = C.danger) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        containerColor = C.raised,
    )
}
