package app.dex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.fs.Node

/** The red header bar. Titles are set in monospace capitals, like a catalogue label. */
@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, logo: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    CompositionLocalProvider(LocalContentColor provides C.onRed) {
        Row(Modifier.fillMaxWidth().background(C.red).height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            else Spacer(Modifier.width(12.dp))
            if (logo) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.dex.R.drawable.logo), null, Modifier.height(28.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(title.uppercase(), fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 1.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            actions()
        }
    }
}

/** Monospace section label: "PLACES", "RECENT FILES". */
@Composable
fun Label(t: String, modifier: Modifier = Modifier) =
    Text(t.uppercase(), fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp, color = C.text, modifier = modifier)

enum class Tab(val label: String, val icon: ImageVector) { HOME("Home", Icons.Rounded.Home), BROWSE("Browse", Icons.Rounded.Folder), CLEAN("Clean", Icons.Rounded.CleaningServices), CONTROL("Control", Icons.Rounded.MonitorHeart) }

@Composable
fun BottomNav(current: Tab?, onTab: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.bg)) {
        HorizontalDivider(color = C.line)
        Row(Modifier.fillMaxWidth().height(62.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                val on = t == current
                val tint = if (on) Color(0xFFD99A26) else C.dim
                Column(Modifier.weight(1f).clickable { onTab(t) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(t.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                    Text(t.label, fontSize = 12.sp, color = tint, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(label, fontSize = 13.sp, color = if (selected) C.onInk else C.text,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) C.ink else C.panel)
            .border(1.dp, if (selected) C.ink else C.line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp))
}

/** Outlined button in the cream style ("Share", "Move", "Delete"). */
@Composable
fun Pill(label: String, filled: Boolean = false, color: Color = C.text, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (filled) C.onAccent else color,
        modifier = modifier.clip(RoundedCornerShape(8.dp))
            .background(if (filled) C.accent else C.raised)
            .border(1.dp, if (filled) C.accent else C.line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
}

// --- file types, shared by rows, chips and Quick Look ---

enum class Filter(val label: String) { ALL("All"), FOLDERS("Folders"), PDF("PDF"), SHEETS("Sheets"), IMAGES("Images"), VIDEOS("Videos"), AUDIO("Audio"), TEXT("Text"), DOCS("Docs"), ARCHIVES("Archives"), APKS("APKs") }

val sheetExt = setOf("xls", "xlsx", "ods", "csv", "tsv")
val docExt = setOf("doc", "docx", "odt", "rtf", "ppt", "pptx", "odp", "epub")
val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "xz", "bz2", "zst")

fun Filter.matches(n: Node): Boolean = when (this) {
    Filter.ALL -> true
    Filter.FOLDERS -> n.isDir
    Filter.PDF -> n.ext == "pdf"
    Filter.SHEETS -> n.ext in sheetExt
    Filter.IMAGES -> n.ext in imageExt
    Filter.VIDEOS -> n.ext in videoExt
    Filter.AUDIO -> n.ext in audioExt
    Filter.TEXT -> n.ext in textExt && n.ext !in sheetExt
    Filter.DOCS -> n.ext in docExt
    Filter.ARCHIVES -> n.ext in archiveExt
    Filter.APKS -> n.ext == "apk" || n.ext == "apks" || n.ext == "xapk"
}

/** "PDF Document", "Spreadsheet", "PNG Image"… */
fun typeLabel(n: Node): String = when {
    n.isDir -> "Folder"
    n.ext == "pdf" -> "PDF Document"
    n.ext in sheetExt -> "Spreadsheet"
    n.ext in imageExt -> "${n.ext.uppercase()} Image"
    n.ext in videoExt -> "${n.ext.uppercase()} Video"
    n.ext in audioExt -> "${n.ext.uppercase()} Audio"
    n.ext in archiveExt -> "${n.ext.uppercase()} Archive"
    n.ext == "apk" -> "Android App"
    n.ext in docExt -> "Document"
    n.ext in setOf("txt", "md", "log") -> "Text File"
    n.ext in textExt -> "${n.ext.uppercase()} File"
    n.ext.isEmpty() -> "File"
    else -> "${n.ext.uppercase()} File"
}
