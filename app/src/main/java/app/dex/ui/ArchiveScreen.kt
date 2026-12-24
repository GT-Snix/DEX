package app.dex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.Model
import app.dex.archive.Archives
import app.dex.fs.Fs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What's inside an archive, and one button to extract it into [into]. */
@Composable
fun ArchiveScreen(m: Model, path: String, into: String) {
    val result by produceState<Result<Archives.Listing>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            if (Fs.restricted(path)) Result.failure(Exception("Copy this file out of Android/data first, then extract it."))
            else runCatching { Archives.list(path) }
        }
    }
    val list = result?.getOrNull()
    var password by remember { mutableStateOf("") }
    val ask = m.passwordFor == path
    androidx.compose.runtime.LaunchedEffect(ask) { if (ask) password = "" }

    Column(Modifier.fillMaxSize()) {
        TopBar(path.substringAfterLast('/'), onBack = { m.back() })
        Column(Modifier.fillMaxWidth().background(C.panel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when {
                result == null -> Text("Reading…", color = C.dim)
                list == null -> Text(result!!.exceptionOrNull().let { if (it is Archives.NeedsPassword) "This archive hides its contents behind a password." else it?.message ?: "Couldn't read this archive" }, color = C.danger, fontSize = 14.sp)
                else -> {
                    Text("${list.files} files" + if (list.bytes > 0) ", ${fmtSize(list.bytes)} once extracted" else "", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(list.format + if (list.locked) " · locked with a password" else "", fontSize = 12.sp, color = C.dim)
                    Text("Goes into a new folder in ${into.removePrefix(Fs.root).trim('/').ifEmpty { "Phone" }}. The archive itself stays.", fontSize = 12.sp, color = C.dim)
                }
            }
            if (m.extracting) Pill("Cancel", modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { m.cancelExtract() }
            else if (list != null || result?.exceptionOrNull() is Archives.NeedsPassword)
                Pill("Extract", filled = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { if (list?.locked != false) m.passwordFor = path else m.extract(path, into, null) }
        }
        HorizontalDivider(color = C.line)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            val shown = list?.entries?.filter { !it.isDir }?.take(2000) ?: emptyList()
            items(shown) { e ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(e.path.substringAfterLast('/'), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        if ('/' in e.path) Text(e.path.substringBeforeLast('/'), fontSize = 11.sp, color = C.dim, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    }
                    Text(e.size?.let(::fmtSize) ?: "", fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (list != null && list.files > shown.size) item { Text("Showing the first ${shown.size} of ${list.files}. All of them are extracted.", fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(16.dp)) }
        }
    }
    if (ask) AlertDialog(onDismissRequest = { m.passwordFor = null }, containerColor = C.raised, title = { Text("Password") },
        text = {
            Column {
                if (m.passwordWrong) Text("That password didn't work.", color = C.danger, fontSize = 13.sp)
                OutlinedTextField(password, { password = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            }
        },
        confirmButton = { TextButton(onClick = { m.passwordFor = null; m.extract(path, into, password) }) { Text("Extract") } },
        dismissButton = { TextButton(onClick = { m.passwordFor = null }) { Text("Cancel") } })
}
