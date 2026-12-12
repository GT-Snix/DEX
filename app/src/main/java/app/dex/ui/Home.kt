package app.dex.ui

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.Model
import app.dex.Screen
import app.dex.digix.Digix
import app.dex.fs.Fs
import app.dex.fs.Node
import app.dex.safety.Pkgs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class Place(val label: String, val path: String, val icon: ImageVector)

fun places(ctx: Context): List<Place> {
    val r = Fs.root
    val base = listOf(
        Place("Phone", r, Icons.Rounded.Smartphone),
        Place("Downloads", "$r/Download", Icons.Rounded.Download),
        Place("Camera", "$r/DCIM/Camera", Icons.Rounded.PhotoCamera),
        Place("Pictures", "$r/Pictures", Icons.Rounded.Image),
        Place("Documents", "$r/Documents", Icons.Rounded.Description),
        Place("Movies", "$r/Movies", Icons.Rounded.Movie),
        Place("Music", "$r/Music", Icons.Rounded.MusicNote),
    ).filter { File(it.path).isDirectory }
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
                    if (!File(p).isFile) continue
                    add(Node(p, p.substringAfterLast('/'), false, c.getLong(1), c.getLong(2) * 1000))
                }
            }
        } ?: emptyList()
} catch (_: Exception) { emptyList() }

/** Where the used space went, by kind, from Android's media index plus installed apps. */
data class Breakdown(val images: Long = 0, val video: Long = 0, val docs: Long = 0, val audio: Long = 0, val apps: Long = 0)

private val docMimes = listOf("application/pdf", "application/msword", "application/vnd.", "text/")

private fun breakdown(ctx: Context): Breakdown {
    var img = 0L; var vid = 0L; var aud = 0L; var doc = 0L
    try {
        ctx.contentResolver.query(MediaStore.Files.getContentUri("external"),
            arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE),
            "${MediaStore.MediaColumns.SIZE} > 0", null, null)?.use { c ->
            while (c.moveToNext()) {
                val size = c.getLong(2)
                when (c.getInt(0)) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> img += size
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> vid += size
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> aud += size
                    else -> { val m = c.getString(1) ?: ""; if (docMimes.any { m.startsWith(it) }) doc += size }
                }
            }
        }
    } catch (_: Exception) {}
    return Breakdown(img, vid, doc, aud, appsSize())
}

/**
 * With Digix: app code + data as Android last measured it (what Settings counts as Apps).
 * Without Digix only the installed APK files are readable, so that's what's counted.
 */
private fun appsSize(): Long {
    Digix.diskStats()?.let { t ->
        fun sum(key: String) = Regex("$key: \\[(.*?)]").find(t)?.groupValues?.get(1)?.split(',')?.sumOf { it.trim().toLongOrNull() ?: 0 } ?: 0
        val s = sum("App Sizes") + sum("App Data Sizes")
        if (s > 0) return s
    }
    return Pkgs.all().sumOf { p ->
        val ai = p.applicationInfo ?: return@sumOf 0L
        (listOfNotNull(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList())).sumOf { File(it).length() }
    }
}

@Composable
fun Home(m: Model, wide: Boolean) {
    val ctx = LocalContext.current
    val tick = m.tick
    val digix = Digix.state.value
    val space by produceState(Fs.space(), tick) { value = withContext(Dispatchers.IO) { Fs.space() } }
    val parts by produceState<Breakdown?>(null, tick, digix) { value = withContext(Dispatchers.IO) { breakdown(ctx) } }
    val recent by produceState(emptyList<Node>(), tick) { value = withContext(Dispatchers.IO) { recents(ctx) } }

    Column(Modifier.fillMaxSize()) {
        TopBar("DEX", logo = true) {
            IconButton(onClick = { m.go(Screen.Search(Fs.root)) }) { Icon(Icons.Rounded.Search, "Search") }
            IconButton(onClick = { m.go(Screen.Settings) }) { Icon(Icons.Rounded.Settings, "Settings") }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 20.dp)) {
            item { StorageCard(space, parts) { m.browse(Fs.root) } }
            if (digix != Digix.State.READY) item { DigixCard { m.go(Screen.Digix) } }
            item { Label("Places", Modifier.padding(start = 16.dp, top = 18.dp, bottom = 10.dp)) }
            item {
                val tiles = places(ctx).map { p -> Tile(p.icon, p.label, p.path) { m.browse(p.path) } } +
                    m.pins.map { p -> Tile(Icons.Rounded.PushPin, p.substringAfterLast('/'), p) { m.browse(p) } } +
                    Tile(Icons.Rounded.CleaningServices, "Cleaner", null) { m.go(Screen.Cleaner) }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tiles.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { t -> Box(Modifier.weight(1f)) { PlaceTile(t) } }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (recent.isNotEmpty() && !wide) {
                item { Label("Recent files", Modifier.padding(start = 16.dp, top = 22.dp, bottom = 10.dp)) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recent, key = { it.path }) { n -> RecentCard(n) { m.quickLookNo = 0; m.quickLook = n } }
                    }
                }
            }
        }
    }
}

private class Tile(val icon: ImageVector, val label: String, val path: String?, val onClick: () -> Unit)

@Composable
private fun PlaceTile(t: Tile) {
    val count by produceState<Int?>(null, t.path) {
        val p = t.path ?: return@produceState
        value = withContext(Dispatchers.IO) { File(p).list()?.count { !it.startsWith(".") } }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(C.panel).border(1.dp, C.line, RoundedCornerShape(8.dp))
        .clickable(onClick = t.onClick).padding(horizontal = 9.dp, vertical = 10.dp)) {
        Icon(t.icon, null, tint = C.steel, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(t.label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (t.path == null) "Utilities" else count?.let { if (it == 1) "1 item" else "%,d items".format(it) } ?: " ",
            fontSize = 11.sp, color = C.dim, maxLines = 1)
    }
}

@Composable
private fun RecentCard(n: Node, onClick: () -> Unit) {
    Column(Modifier.width(112.dp).clip(RoundedCornerShape(8.dp)).background(C.panel).border(1.dp, C.line, RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1.45f).background(Color(0xFFE4DCCB)), contentAlignment = Alignment.Center) {
            FileIcon(n, maxWidth, 0.dp)
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(n.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(fmtSize(n.size), fontSize = 11.sp, color = C.dim)
        }
    }
}

@Composable
private fun StorageCard(s: Fs.Space, b: Breakdown?, onClick: () -> Unit) {
    val total = s.total.coerceAtLeast(1)
    val cats = listOf(
        Triple("Images", b?.images ?: 0, C.catImages), Triple("Video", b?.video ?: 0, C.catVideo),
        Triple("Docs", b?.docs ?: 0, C.catDocs), Triple("Audio", b?.audio ?: 0, C.catAudio),
        Triple("Apps", b?.apps ?: 0, C.catApps),
    )
    val other = (s.used - cats.sumOf { it.second }).coerceAtLeast(0)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.ink)
        .clickable(onClick = onClick).padding(16.dp)) {
        Text("${fmtSize(s.used)} of ${fmtSize(s.total)} used", color = C.onInk, fontSize = 19.sp, fontWeight = FontWeight.Medium)
        Text("${fmtSize(s.free)} free", color = C.onInk.copy(alpha = 0.6f), fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(3.dp)).background(C.catFree), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (b != null) {
                (cats.map { it.second to it.third } + (other to C.catOther)).forEach { (v, c) ->
                    val f = v.toFloat() / total
                    if (f > 0.002f) Box(Modifier.fillMaxHeight().weight(f).background(c))
                }
                val free = s.free.toFloat() / total
                if (free > 0.002f) Spacer(Modifier.weight(free))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            (cats + Triple("Other", other, C.catOther)).forEach { (name, v, c) ->
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
                        Spacer(Modifier.width(4.dp))
                        Text(name, color = C.onInk.copy(alpha = 0.65f), fontSize = 10.sp, maxLines = 1)
                    }
                    Text(if (b == null) "…" else fmtSize(v), color = C.onInk, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}
