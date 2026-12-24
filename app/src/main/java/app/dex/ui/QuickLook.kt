package app.dex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.Model
import app.dex.Screen
import app.dex.fs.Fs
import app.dex.fs.Node
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Tapping a file slides this up: a preview, what it is, and the four things you usually want. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickLookSheet(m: Model) {
    val n = m.quickLook ?: return
    val ctx = LocalContext.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by remember(n.path) { mutableStateOf(false) }
    fun close() { m.quickLook = null }

    ModalBottomSheet(onDismissRequest = ::close, sheetState = state, containerColor = C.bg, scrimColor = Color.Black.copy(alpha = 0.45f),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("QUICK LOOK", fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                if (m.quickLookNo > 0) Text("No. %03d".format(m.quickLookNo), fontFamily = Mono, fontSize = 12.sp, color = C.dim)
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.size(width = 150.dp, height = 170.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFE9E1D0))
                .border(1.dp, C.line, RoundedCornerShape(6.dp)).padding(10.dp), contentAlignment = Alignment.Center) {
                if (n.ext in textExt && !Fs.restricted(n.path)) TextPeek(n)
                else BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { FileIcon(n, minOf(maxWidth, maxHeight), 2.dp) }
            }
            Spacer(Modifier.height(16.dp))
            Text(n.name, fontSize = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            Text("${typeLabel(n)} • ${fmtSize(n.size)} • ${fmtDate(n.modified)}", fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (app.dex.archive.Archives.handles(n.name)) "Extract" else "Open", filled = true, modifier = Modifier.weight(1f)) {
                    close()
                    if (n.ext in imageExt || n.ext in textExt) m.go(Screen.Preview(n.path)) else m.open(ctx, n.path)
                }
                Pill("Share", modifier = Modifier.weight(1f)) { m.share(ctx, listOf(n.path)) }
                Pill("Move", modifier = Modifier.weight(1f)) { m.cut(listOf(n.path)); close() }
                Pill("Delete", color = C.danger, modifier = Modifier.weight(1f)) { confirmDelete = true }
            }
        }
    }
    if (confirmDelete) DeleteDialog(listOf(n.path), onDismiss = { confirmDelete = false }) { ok -> m.trash(ok); confirmDelete = false; close() }
}

@Composable
private fun TextPeek(n: Node) {
    val text by produceState("", n.path) {
        value = withContext(Dispatchers.IO) {
            try { File(n.path).inputStream().use { String(it.readNBytes(1200)) } } catch (_: Exception) { "" }
        }
    }
    Text(text, fontFamily = Mono, fontSize = 7.sp, lineHeight = 9.sp, color = C.steel, overflow = TextOverflow.Clip,
        modifier = Modifier.fillMaxSize().background(Color.White).padding(6.dp))
}
