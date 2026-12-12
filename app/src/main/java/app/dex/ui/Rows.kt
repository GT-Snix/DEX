package app.dex.ui

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dex.fs.Fs
import app.dex.fs.Node
import app.dex.safety.Guard
import app.dex.safety.Pkgs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File

val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "avif")
val videoExt = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi", "m4v")
val audioExt = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "amr")
val textExt = setOf("txt", "md", "log", "json", "xml", "csv", "ini", "conf", "cfg", "yml", "yaml", "kt", "java", "py", "js", "ts", "html", "css", "sh", "c", "h", "cpp", "rs", "go", "toml", "properties", "srt")

data class Kind(val icon: ImageVector, val tint: Color)

fun kindOf(n: Node): Kind = when {
    n.isDir -> Kind(Icons.Rounded.Folder, C.accent)
    n.ext in imageExt -> Kind(Icons.Rounded.Image, Color(0xFF7FB6E8))
    n.ext in videoExt -> Kind(Icons.Rounded.Movie, Color(0xFFD08AE0))
    n.ext in audioExt -> Kind(Icons.Rounded.AudioFile, Color(0xFFE88F7F))
    n.ext == "pdf" -> Kind(Icons.Rounded.PictureAsPdf, Color(0xFFE5675C))
    n.ext == "apk" || n.ext == "apks" || n.ext == "xapk" -> Kind(Icons.Rounded.Android, Color(0xFF8BC48A))
    n.ext in setOf("zip", "rar", "7z", "tar", "gz", "xz") -> Kind(Icons.Rounded.FolderZip, C.steel)
    n.ext in setOf("xls", "xlsx", "ods") -> Kind(Icons.Rounded.TableChart, Color(0xFF6FBF8E))
    n.ext in setOf("doc", "docx", "odt", "rtf") -> Kind(Icons.Rounded.Article, Color(0xFF7FA3E8))
    n.ext in setOf("kt", "java", "py", "js", "ts", "c", "h", "cpp", "rs", "go", "sh", "html", "css", "json", "xml") -> Kind(Icons.Rounded.Code, C.steel)
    n.ext in textExt -> Kind(Icons.Rounded.Description, C.steel)
    else -> Kind(Icons.Rounded.InsertDriveFile, C.dim)
}

// --- thumbnails: small, cached, at most 3 decoded at once so scrolling stays smooth ---

private val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}
private val missing = HashSet<String>()
@OptIn(ExperimentalCoroutinesApi::class)
private val thumbIo = Dispatchers.IO.limitedParallelism(3)

private fun wantsThumb(n: Node) = !n.isDir && !Fs.restricted(n.path) && (n.ext in imageExt || n.ext in videoExt || n.ext == "apk" || n.ext == "pdf")

private fun makeThumb(n: Node): Bitmap? = try {
    val f = File(n.path); val s = Size(192, 192)
    when {
        n.ext in imageExt -> ThumbnailUtils.createImageThumbnail(f, s, null)
        n.ext in videoExt -> ThumbnailUtils.createVideoThumbnail(f, s, null)
        n.ext == "pdf" -> android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { r ->
                r.openPage(0).use { pg ->
                    val w = 240; val h = (w * pg.height.toFloat() / pg.width).toInt().coerceIn(1, 480)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                        b.eraseColor(android.graphics.Color.WHITE)
                        pg.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
        else -> {
            val pm = Pkgs.manager()
            pm.getPackageArchiveInfo(n.path, 0)?.applicationInfo?.let { ai ->
                ai.sourceDir = n.path; ai.publicSourceDir = n.path
                val d = ai.loadIcon(pm)
                val b = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, 144, 144); d.draw(android.graphics.Canvas(b)); b
            }
        }
    }
} catch (_: Exception) { null }

@Composable
fun FileIcon(n: Node, size: Dp, round: Dp = 8.dp) {
    val key = "${n.path}@${n.modified}"
    val bmp by produceState(thumbs.get(key), key) {
        if (value == null && wantsThumb(n) && key !in missing) {
            value = withContext(thumbIo) { makeThumb(n) }?.also { thumbs.put(key, it) }
            if (value == null) missing += key
        }
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(round)), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = if (n.ext == "apk" || n.ext == "pdf") ContentScale.Fit else ContentScale.Crop)
        } else {
            val k = kindOf(n)
            Box(Modifier.fillMaxSize().background(k.tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(k.icon, null, tint = k.tint, modifier = Modifier.size(size * 0.58f))
            }
        }
    }
}

/** "Folder • 12 items • 08 Dec 2026" or "PDF Document • 4.2 MB • 12 Dec 2026". */
@Composable
fun subtitle(n: Node): String {
    if (!n.isDir) return "${typeLabel(n)} • ${fmtSize(n.size)} • ${fmtDate(n.modified)}"
    val count by produceState<Int?>(null, n.path, n.modified) {
        value = withContext(Dispatchers.IO) { try { Fs.count(n.path) } catch (_: Exception) { null } }
    }
    val c = count ?: return "Folder • ${fmtDate(n.modified)}"
    return "Folder • ${if (c == 1) "1 item" else "$c items"} • ${fmtDate(n.modified)}"
}

/** The outlined glyph square used in lists. */
@Composable
fun Glyph(n: Node, size: Dp = 44.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(C.raised).border(1.dp, C.line, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        Icon(kindOf(n).icon, null, tint = C.steel, modifier = Modifier.size(size * 0.5f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(n: Node, index: Int, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    val locked = Guard.check(n.path).level == Guard.Level.BLOCKED
    Column {
        Row(
            Modifier.fillMaxWidth()
                .background(if (selected) C.accent.copy(alpha = 0.22f) else Color.Transparent)
                .combinedClickable(onClick = onClick, onLongClick = onLong)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Glyph(n)
                if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = C.ink, modifier = Modifier.size(18.dp).align(Alignment.BottomEnd).background(C.accent, RoundedCornerShape(9.dp)))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(n.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, color = if (n.hidden) C.dim else C.text)
                Text(subtitle(n), fontSize = 12.sp, color = C.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            if (locked && !selecting) Icon(Icons.Rounded.Lock, "Protected", tint = C.faint, modifier = Modifier.size(14.dp).padding(end = 2.dp))
            if (index > 0) Text("No. %03d".format(index), fontFamily = Mono, fontSize = 11.sp, color = C.faint)
        }
        HorizontalDivider(color = C.line, modifier = Modifier.padding(start = 16.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileTile(n: Node, selected: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp))
            .background(if (selected) C.accent.copy(alpha = 0.14f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            BoxFill { FileIcon(n, it, 10.dp) }
            if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = C.accent, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).background(C.bg, RoundedCornerShape(10.dp)))
        }
        Text(n.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, color = if (n.hidden) C.dim else C.text)
    }
}

@Composable
private fun BoxFill(content: @Composable (Dp) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content(maxWidth) }
}
