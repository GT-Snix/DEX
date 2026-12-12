package app.dex.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.BuildConfig
import app.dex.Model
import app.dex.Screen
import app.dex.digix.Digix

@Composable
fun SettingsScreen(m: Model) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", onBack = { m.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Label("Browsing", Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp))
            Toggle("Show hidden files", "Files and folders whose names start with a dot", m.showHidden) { m.toggleHidden() }
            Toggle("Grid view", "Thumbnails instead of a list", m.grid) { m.toggleGrid() }
            Label("Tools", Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp))
            Link("Digix", if (Digix.ready) "Running · full access" else "Not running") { m.go(Screen.Digix) }
            Link("Trash", "Deleted items stay 30 days") { m.go(Screen.Trash) }
            Link("Cleaner", "Leftovers, caches and junk") { m.go(Screen.Cleaner) }
            Label("About", Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp))
            Text("DEX ${BuildConfig.VERSION_NAME} · Directory Exploration eXperience", fontSize = 13.sp, color = C.dim, modifier = Modifier.padding(horizontal = 16.dp))
            Text("Never talks to the internet. The only connection it makes is to this phone, to start Digix.", fontSize = 13.sp, color = C.dim, modifier = Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun Toggle(title: String, sub: String, on: Boolean, flip: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = flip).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, fontSize = 15.sp); Text(sub, fontSize = 12.sp, color = C.dim) }
        Switch(on, { flip() }, colors = SwitchDefaults.colors(checkedTrackColor = C.accent, checkedThumbColor = C.ink, uncheckedTrackColor = C.panel, uncheckedBorderColor = C.line, uncheckedThumbColor = C.faint))
    }
    HorizontalDivider(color = C.line, modifier = Modifier.padding(start = 16.dp))
}

@Composable
private fun Link(title: String, sub: String, go: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = go).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, fontSize = 15.sp); Text(sub, fontSize = 12.sp, color = C.dim)
    }
    HorizontalDivider(color = C.line, modifier = Modifier.padding(start = 16.dp))
}
