package app.dex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.dex.Model
import app.dex.fs.Fs
import app.dex.fs.Node
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Name search under [root]. Walks the folders directly so it finds everything, not just media. Android/data and obb are skipped. */
@Composable
fun SearchScreen(m: Model, root: String) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    val hits = remember { mutableStateListOf<Node>() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    LaunchedEffect(q, m.showHidden) {
        hits.clear()
        val needle = q.trim().lowercase()
        if (needle.length < 2) return@LaunchedEffect
        delay(220) // wait for typing to settle
        running = true
        withContext(Dispatchers.IO) {
            val batch = ArrayList<Node>()
            File(root).walkTopDown()
                .onEnter { d -> d.name != ".dex-trash" && (m.showHidden || !d.name.startsWith(".") || d.path == root) && !Fs.restricted(d.path) }
                .forEach { f ->
                    ensureActive()
                    if (f.path == root || !f.name.lowercase().contains(needle)) return@forEach
                    if (!m.showHidden && f.name.startsWith(".")) return@forEach
                    batch += Node(f.path, f.name, f.isDirectory, if (f.isDirectory) 0 else f.length(), f.lastModified())
                    if (batch.size >= 20) { val b = batch.toList(); batch.clear(); withContext(Dispatchers.Main) { if (hits.size < 1000) hits.addAll(b) } }
                }
            val b = batch.toList(); withContext(Dispatchers.Main) { hits.addAll(b) }
        }
        running = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(C.red).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { m.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = C.onRed) }
            TextField(q, { q = it }, singleLine = true, modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text("Search in ${crumbs(root).last().first}") },
                colors = TextFieldDefaults.colors(focusedContainerColor = C.raised, unfocusedContainerColor = C.raised, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
        }
        Text(when {
            q.trim().length < 2 -> "Type at least 2 letters"
            running -> "Searching… ${hits.size} found"
            else -> "${hits.size} found"
        }, color = C.dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(hits, key = { it.path }) { n ->
                Column {
                    FileRow(n, 0, false, false, { if (n.isDir) m.browse(n.path) else m.openFile(ctx, n) }, { m.browse(n.parent) })
                    Text(n.parent.removePrefix(Fs.root).ifEmpty { "/" }, color = C.faint, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 72.dp, bottom = 4.dp))
                }
            }
        }
    }
}
