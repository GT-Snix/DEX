package app.dex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dex.Model
import app.dex.fs.Local
import app.dex.fs.Node
import app.dex.safety.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TrashScreen(m: Model) {
    val items by produceState<List<Pair<Trash.Item, Long>>?>(null, m.tick) {
        value = withContext(Dispatchers.IO) { Trash.list().map { it to Local.size(it.payload) } }
    }
    val sel = remember { mutableStateListOf<String>() }
    var ask by remember { mutableStateOf<List<Trash.Item>?>(null) }
    val list = items ?: emptyList()
    val chosen = list.map { it.first }.filter { it.id in sel }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { m.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Trash", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (list.isNotEmpty()) TextButton(onClick = { ask = list.map { it.first } }) { Text("Empty", color = C.danger) }
        }
        Text("Items are deleted for good after 30 days. Total ${fmtSize(list.sumOf { it.second })}.",
            color = C.dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
        when {
            items == null -> Hint("Loading…")
            list.isEmpty() -> Hint("Trash is empty.")
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(list, key = { it.first.id }) { (it, size) ->
                    val n = Node(it.payload, it.name, it.isDir, size, it.deletedAt)
                    Row(Modifier.fillMaxWidth().clickable { if (it.id in sel) sel.remove(it.id) else sel.add(it.id) }.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(it.id in sel, { _ -> if (it.id in sel) sel.remove(it.id) else sel.add(it.id) })
                        FileIcon(n, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                            Text("From ${it.origin.substringBeforeLast('/').removePrefix(app.dex.fs.Fs.root).ifEmpty { "/" }} · ${fmtDate(it.deletedAt)} · ${fmtSize(size)}",
                                color = C.dim, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        }
                    }
                }
            }
        }
        if (chosen.isNotEmpty()) Row(Modifier.fillMaxWidth().background(C.panel).padding(8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { ask = chosen }) { Text("Delete forever", color = C.danger) }
            TextButton(onClick = { m.restore(chosen); sel.clear() }) { Text("Restore ${chosen.size}") }
        }
    }

    ask?.let { victims ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Delete forever?") },
            text = { Text("${victims.size} items will be gone for good. This can't be undone.", color = C.dim) },
            confirmButton = { TextButton(onClick = { m.purge(victims); sel.clear(); ask = null }) { Text("Delete forever", color = C.danger) } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } },
            containerColor = C.raised,
        )
    }
}
