package app.dex.ui

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dex.Model
import app.dex.Screen
import app.dex.fs.Fs
import app.dex.fs.Node
import app.dex.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Place(val label: String, val path: String, val icon: ImageVector)

fun places(ctx: Context): List<Place> {
    val r = Fs.root
    val base = listOf(
        Place("Phone storage", r, Icons.Rounded.Smartphone),
        Place("Downloads", "$r/Download", Icons.Rounded.Download),
        Place("Camera", "$r/DCIM/Camera", Icons.Rounded.PhotoCamera),
        Place("Pictures", "$r/Pictures", Icons.Rounded.Image),
        Place("Documents", "$r/Documents", Icons.Rounded.Description),
        Place("Movies", "$r/Movies", Icons.Rounded.Movie),
        Place("Music", "$r/Music", Icons.Rounded.LibraryMusic),
    ).filter { java.io.File(it.path).isDirectory }
    val sm = ctx.getSystemService(StorageManager::class.java)
    val sd = sm.storageVolumes.filter { it.isRemovable && it.directory != null }
        .map { Place(it.getDescription(ctx), it.directory!!.absolutePath, Icons.Rounded.SdStorage) }
    return base + sd
}

/** Recently changed files, straight from Android's media index (fast, no folder walking). */
private fun recents(ctx: Context): List<Node> = try {
    val args = Bundle().apply {
        putString(ContentResolver.QUERY_ARG_SQL_SELECTION,
            "${MediaStore.MediaColumns.MIME_TYPE} IS NOT NULL AND ${MediaStore.MediaColumns.DATA} NOT LIKE ? AND ${MediaStore.MediaColumns.DATA} NOT LIKE ?")
        putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("${Fs.root}/Android/%", "%/.%"))
        putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.DATE_MODIFIED))
        putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        putInt(ContentResolver.QUERY_ARG_LIMIT, 24)
    }
    ctx.contentResolver.query(MediaStore.Files.getContentUri("external"),
        arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED), args, null)
        ?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val p = c.getString(0) ?: continue
                    if (!java.io.File(p).isFile) continue
                    add(Node(p, p.substringAfterLast('/'), false, c.getLong(1), c.getLong(2) * 1000))
                }
            }
        } ?: emptyList()
} catch (_: Exception) { emptyList() }

@Composable
fun Home(m: Model, wide: Boolean) {
    val ctx = LocalContext.current
    val tick = m.tick
    val space by produceState(Fs.space(), tick) { value = withContext(Dispatchers.IO) { Fs.space() } }
    val recent by produceState(emptyList<Node>(), tick) { value = withContext(Dispatchers.IO) { recents(ctx) } }

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("DEX", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { m.go(Screen.Search(Fs.root)) }) { Icon(Icons.Rounded.Search, "Search") }
            }
        }
        item { StorageCard(space) { m.browse(Fs.root) } }
        item { ShizukuCard() }
        item { Section("Places") }
        items(places(ctx)) { p -> PlaceRow(p.icon, p.label, null) { m.browse(p.path) } }
        if (m.pins.isNotEmpty()) {
            item { Section("Pinned") }
            items(m.pins.toList()) { p -> PlaceRow(Icons.Rounded.PushPin, p.substringAfterLast('/'), p.removePrefix(Fs.root).ifEmpty { "/" }) { m.browse(p) } }
        }
        item { Section("Tools") }
        item { PlaceRow(Icons.Rounded.CleaningServices, "Cleaner", "Leftovers, caches and junk") { m.go(Screen.Cleaner) } }
        item { PlaceRow(Icons.Rounded.Delete, "Trash", "Deleted items stay 30 days") { m.go(Screen.Trash) } }
        if (recent.isNotEmpty() && !wide) {
            item { Section("Recent") }
            item {
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(recent, key = { it.path }) { n ->
                        Column(Modifier.width(92.dp).clip(RoundedCornerShape(10.dp)).clickable { m.openFile(ctx, n) }.padding(2.dp)) {
                            FileIcon(n, 88.dp, 10.dp)
                            Text(n.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.dim, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Section(t: String) = Text(t.uppercase(), style = MaterialTheme.typography.labelMedium, color = C.faint, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 6.dp))

@Composable
fun PlaceRow(icon: ImageVector, label: String, sub: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = C.steel, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = C.dim, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
    }
}

@Composable
private fun StorageCard(s: Fs.Space, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.panel).clickable(onClick = onClick).padding(16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmtSize(s.used), style = MaterialTheme.typography.headlineSmall)
            Text("  used of ${fmtSize(s.total)}", color = C.dim, modifier = Modifier.padding(bottom = 3.dp).weight(1f))
            Icon(Icons.Rounded.ChevronRight, null, tint = C.faint)
        }
        Spacer(Modifier.height(10.dp))
        val f = if (s.total > 0) s.used.toFloat() / s.total else 0f
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.raised)) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(if (f > 0.9f) C.danger else C.accent))
        }
        Spacer(Modifier.height(6.dp))
        Text("${fmtSize(s.free)} free", style = MaterialTheme.typography.bodySmall, color = C.dim)
    }
}

@Composable
fun ShizukuCard() {
    val ctx = LocalContext.current
    val st = Shell.state.value
    if (st == Shell.State.READY) return
    val (title, body, action) = when (st) {
        Shell.State.NOT_INSTALLED -> Triple("Install Shizuku for full access",
            "Android hides Android/data and Android/obb from every file manager. Shizuku lets DEX read and clean them, and trim app caches.", "Get Shizuku")
        Shell.State.NOT_RUNNING -> Triple("Shizuku is not running",
            "Open Shizuku and start it with Wireless debugging, or from a computer with adb. It stops when the phone restarts.", "Open Shizuku")
        Shell.State.NO_PERMISSION -> Triple("Allow DEX in Shizuku", "DEX needs your OK once to use Shizuku.", "Allow")
        else -> Triple("Connecting to Shizuku", "One moment.", null)
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.panel).padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodySmall, color = C.dim, modifier = Modifier.padding(top = 4.dp, end = 8.dp).widthIn(max = 560.dp))
        if (action != null) TextButton(onClick = {
            when (st) {
                Shell.State.NOT_INSTALLED -> try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${Shell.SHIZUKU_PKG}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Shell.State.NOT_RUNNING -> ctx.packageManager.getLaunchIntentForPackage(Shell.SHIZUKU_PKG)?.let { ctx.startActivity(it) }
                else -> Shell.requestPermission()
            }
        }, modifier = Modifier.align(Alignment.End)) { Text(action) }
        else Spacer(Modifier.height(10.dp))
    }
}
