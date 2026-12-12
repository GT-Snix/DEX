package app.dex

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.dex.fs.Fs
import app.dex.safety.Pkgs
import app.dex.safety.Trash
import app.dex.digix.Digix
import app.dex.ui.Browser
import app.dex.ui.C
import app.dex.ui.CleanerScreen
import app.dex.ui.DexTheme
import app.dex.ui.Home
import app.dex.ui.Preview
import app.dex.ui.SearchScreen
import app.dex.ui.TrashScreen
import app.dex.ui.DigixScreen
import app.dex.ui.startDigix
import app.dex.digix.Wireless
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val m: Model by viewModels()
    private var granted by mutableStateOf(false)
    private var lastAuto = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Pkgs.init(this)
        if (savedInstanceState == null) handle(intent)
        setContent { DexTheme { if (granted) App(m) else AskAccess() } }
    }

    override fun onResume() {
        super.onResume()
        granted = Environment.isExternalStorageManager()
        Digix.hello(this)
        m.changed()
        if (granted) lifecycleScope.launch(Dispatchers.IO) { Pkgs.refresh(); Trash.purgeOld() }
        // If DEX is paired and Wireless debugging happens to be on, bring Digix up without asking.
        if (granted && !Digix.ready && Wireless.paired(this) && System.currentTimeMillis() - lastAuto > 60_000) {
            lastAuto = System.currentTimeMillis()
            lifecycleScope.launch { startDigix(this@MainActivity); if (!Digix.ready) Digix.problem.value = null }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    /** Other apps can ask DEX to show a folder, or the Downloads folder. */
    private fun handle(i: Intent?) {
        when (i?.action) {
            "android.intent.action.VIEW_DOWNLOADS" -> m.browse("${Fs.root}/Download")
            Intent.ACTION_VIEW -> {
                val d = i.data ?: return
                val p = when (d.scheme) {
                    "file" -> d.path
                    else -> d.path?.substringAfter("primary:", "")?.takeIf { it.isNotEmpty() }?.let { "${Fs.root}/$it" }
                } ?: return
                if (java.io.File(p).isDirectory || Fs.restricted(p)) m.browse(p.trimEnd('/'))
            }
        }
    }

    @Composable
    private fun AskAccess() {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(28.dp), verticalArrangement = Arrangement.Center) {
            Text("DEX", style = MaterialTheme.typography.headlineLarge, color = C.accent)
            Text("A file manager needs to see your files.", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            Text("Android calls this \"All files access\". DEX uses it to list, copy, move and clean files on this phone. DEX only ever connects to this phone itself (for Digix), so nothing it reads can leave the phone.",
                color = C.dim, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
            Button(onClick = {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            }, colors = ButtonDefaults.buttonColors(C.accent, C.onAccent)) { Text("Allow access") }
        }
    }
}

@Composable
fun App(m: Model) {
    val holder = rememberSaveableStateHolder()
    BackHandler(m.stack.size > 1) { m.back() }

    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 600.dp
        val s = m.screen
        Column(Modifier.fillMaxSize()) {
            m.busy?.let { b ->
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.raised)
                Text(b, style = MaterialTheme.typography.bodySmall, color = C.dim, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            }
            Row(Modifier.weight(1f)) {
                // On tablets and in landscape, Places stays on the left like a desktop sidebar.
                if (wide && s !is Screen.Home) {
                    Box(Modifier.width(300.dp).fillMaxHeight()) { Home(m, wide = true) }
                    VerticalDivider(color = C.line)
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // Each stack entry keeps its own scroll position when you come back to it.
                    holder.SaveableStateProvider("${m.stack.size}:$s") {
                        when (s) {
                            Screen.Home -> Home(m, wide = false)
                            is Screen.Browse -> Browser(m, s.path, showBack = true)
                            is Screen.Search -> SearchScreen(m, s.root)
                            is Screen.Preview -> Preview(m, s.path)
                            Screen.Cleaner -> CleanerScreen(m)
                            Screen.Trash -> TrashScreen(m)
                            Screen.Digix -> DigixScreen(m)
                        }
                    }
                }
            }
        }
        m.toast?.let { t ->
            LaunchedEffect(t) { delay(3500); if (m.toast == t) m.toast = null }
            Box(Modifier.align(Alignment.BottomCenter).padding(16.dp).padding(bottom = 64.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(t, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
