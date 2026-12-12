package app.dex.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.Model
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Quick look: images (pinch to zoom) and text files, without leaving DEX. */
@Composable
fun Preview(m: Model, path: String) {
    val ctx = LocalContext.current
    val ext = path.substringAfterLast('.', "").lowercase()
    Column(Modifier.fillMaxSize().background(C.bg)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { m.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text(path.substringAfterLast('/'), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { m.share(ctx, listOf(path)) }) { Icon(Icons.Rounded.Share, "Share") }
            IconButton(onClick = { m.open(ctx, path) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open with") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ext in imageExt) ImageView(path) else TextView(path)
        }
    }
}

@Composable
private fun ImageView(path: String) {
    val px = LocalConfiguration.current.screenHeightDp * 3
    val bmp by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { d, info, _ ->
                    val s = info.size; val longest = maxOf(s.width, s.height)
                    if (longest > px) d.setTargetSampleSize((longest + px - 1) / px)
                }
            } catch (_: Exception) { null }
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val b = bmp
    if (b == null) { Hint("Loading…"); return }
    Image(b.asImageBitmap(), null, Modifier.fillMaxSize()
        .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 8f)
                offset = if (scale == 1f) Offset.Zero else offset + pan
            }
        }
        .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y))
}

@Composable
private fun TextView(path: String) {
    val text by produceState<String?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                val f = File(path); val cap = 512 * 1024
                val bytes = f.inputStream().use { it.readNBytes(cap) }
                String(bytes) + if (f.length() > cap) "\n\n[Showing the first 512 KB of ${fmtSize(f.length())}]" else ""
            } catch (e: Exception) { "Couldn't read: ${e.message}" }
        }
    }
    val t = text ?: run { Hint("Loading…"); return }
    SelectionContainer {
        Text(t, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(14.dp))
    }
}
