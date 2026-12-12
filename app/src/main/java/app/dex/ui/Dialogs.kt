package app.dex.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.dex.clean.Cleaner
import app.dex.fs.Fs
import app.dex.safety.Guard
import app.dex.safety.Pkgs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TextDialog(title: String, initial: String, action: String, selectBase: Boolean = false, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val end = if (selectBase && initial.contains('.') && !initial.startsWith('.')) initial.lastIndexOf('.') else initial.length
    var v by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, end))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(v, { v = it }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onDone(v.text) })
        },
        confirmButton = { TextButton(onClick = { onDone(v.text) }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = C.raised,
    )
}

/** The app a path belongs to: Android/<kind>/<package>/..., or whoever created the file in Android's media index. */
private fun ownerOf(ctx: android.content.Context, path: String, isDir: Boolean): String? {
    val rel = path.removePrefix(Fs.root + "/").split('/')
    if (rel.size >= 3 && rel[0] == "Android" && rel[1] in setOf("data", "obb", "media")) {
        val pkg = rel[2]
        return Pkgs.label(pkg)?.let { "$it ($pkg)" } ?: "$pkg (not installed)"
    }
    val owners = if (isDir) Cleaner.owners(ctx, path) else try {
        ctx.contentResolver.query(android.provider.MediaStore.Files.getContentUri("external"),
            arrayOf(android.provider.MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
            "${android.provider.MediaStore.MediaColumns.DATA} = ?", arrayOf(path), null)
            ?.use { c -> if (c.moveToFirst()) setOfNotNull(c.getString(0)) else emptySet() } ?: emptySet()
    } catch (_: Exception) { emptySet() }
    if (owners.isEmpty()) return null
    return owners.take(3).joinToString { p -> Pkgs.label(p)?.let { "$it" } ?: "$p (not installed)" }
}

@Composable
fun InfoDialog(paths: List<String>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    data class Facts(val size: Long, val files: Int, val owner: String?, val modified: Long, val isDir: Boolean)
    val facts by produceState<Facts?>(null, paths) {
        value = withContext(Dispatchers.IO) {
            try {
                val one = paths.singleOrNull()
                val node = one?.let { p -> Fs.list(p.substringBeforeLast('/')).firstOrNull { it.path == p } }
                val isDir = node?.isDir ?: (one != null && java.io.File(one).isDirectory)
                Facts(
                    size = paths.sumOf { Fs.size(it) },
                    files = if (one != null && isDir) Fs.count(one) else paths.size,
                    owner = one?.let { ownerOf(ctx, it, isDir) },
                    modified = node?.modified ?: 0,
                    isDir = isDir,
                )
            } catch (_: Exception) { null }
        }
    }
    val one = paths.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(one?.substringAfterLast('/')?.ifEmpty { "/" } ?: "${paths.size} items", maxLines = 2) },
        text = {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val f = facts
                    if (one != null) Fact("Where", one)
                    Fact("Size", f?.let { fmtSize(it.size) } ?: "Measuring…")
                    if (f != null && one != null && f.isDir) Fact("Contains", "${f.files} items at the top level")
                    if (f != null && f.modified > 0) Fact("Modified", fmtDate(f.modified))
                    if (one != null) Fact("Belongs to", f?.owner ?: if (f == null) "…" else "No app on record")
                    if (one != null) {
                        val v = Guard.check(one)
                        Fact("Protection", when (v.level) {
                            Guard.Level.OK -> "None needed"
                            Guard.Level.CAREFUL -> "Asks before deleting. ${v.reason}"
                            Guard.Level.BLOCKED -> "Can't be deleted. ${v.reason}"
                        })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        containerColor = C.raised,
    )
}

@Composable
private fun Fact(k: String, v: String) {
    Row {
        Text(k, color = C.dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(92.dp))
        Text(v, style = MaterialTheme.typography.bodyMedium)
    }
}
