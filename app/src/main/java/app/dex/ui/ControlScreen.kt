package app.dex.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.dex.Model
import app.dex.Screen
import app.dex.control.Access
import app.dex.control.AppGuard
import app.dex.control.AppRow
import app.dex.control.Apps
import app.dex.control.Level
import app.dex.control.Line
import app.dex.control.Live
import app.dex.control.Phone
import app.dex.control.Proc
import app.dex.control.Report
import app.dex.control.Temp
import app.dex.digix.Digix
import app.dex.fs.Fs
import app.dex.safety.Pkgs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private suspend fun <T> io(f: () -> T): T = withContext(Dispatchers.IO) { f() }
private val card = RoundedCornerShape(10.dp)

@Composable
private fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(card).background(C.panel).border(1.dp, C.line, card)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(14.dp), content = content)

@Composable
private fun Section(t: String) = Label(t, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp))

@Composable
private fun Fact(name: String, value: String, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 5.dp)) {
        Text(name, fontSize = 13.sp, color = C.dim, modifier = Modifier.weight(0.45f).padding(end = 8.dp))
        Text(value, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.55f))
    }
}

@Composable
private fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(C.catFree)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(color))
    }

private fun ago(t: Long) = DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
private fun levelColor(l: Level) = when (l) { Level.CHECK -> C.danger; Level.NOTICE -> C.warn; Level.FINE -> C.ok }

@Composable
fun ControlScreen(m: Model) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val digix = Digix.state.value
    val ready = digix == Digix.State.READY
    var live by remember { mutableStateOf<Live?>(null) }
    var temps by remember { mutableStateOf<List<Temp>?>(null) }
    var procs by remember { mutableStateOf<List<Proc>?>(null) }
    var access by remember { mutableStateOf<List<Access>?>(null) }
    var apps by remember { mutableStateOf(Apps.last) }
    var progress by remember { mutableFloatStateOf(0f) }
    var scans by remember { mutableStateOf(0) }
    val info by produceState<Pair<List<Pair<String, List<Line>>>, List<Line>>?>(null, digix) {
        value = io { val p = Phone.props(); Phone.hardware(ctx, p) to Phone.boot(p) }
    }

    // Readings only run while this screen is visible, so the control room doesn't drain what it's measuring.
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { live = io { Phone.live(ctx) }; delay(2000) } } }
    LaunchedEffect(owner, digix) {
        if (!ready) { temps = null; procs = null; access = null; return@LaunchedEffect }
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            access = io { Apps.accesses() }
            while (true) { temps = io { Phone.temps() }; procs = io { Phone.top() }; delay(5000) }
        }
    }
    LaunchedEffect(m.tick, digix, scans) {
        // m.tick changes on every return to DEX: rescan only when there's a reason to.
        if (ready && !Apps.usageAllowed(ctx)) io { Digix.appAction(AppGuard.Action.GRANT_USAGE, ctx.packageName) }
        val stale = Apps.last == null || scans > 0 || Apps.hadUsage != Apps.usageAllowed(ctx) ||
            Apps.last!!.size != ctx.packageManager.getInstalledPackages(0).size
        if (stale) { apps = null; apps = io { Apps.scan(ctx) { progress = it } } } else apps = Apps.last
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Control room") { TextButton(onClick = { scans++ }) { Text("Scan again", color = C.onRed) } }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { live?.let { LiveCard(it, temps) } }
            if (!ready) item { DigixCard { m.go(Screen.Digix) } }

            item {
                Row(Modifier.padding(horizontal = 16.dp).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Modes", filled = true, modifier = Modifier.weight(1f)) { m.go(Screen.Modes) }
                    Pill("Diagnostics", modifier = Modifier.weight(1f)) { m.go(Screen.Diagnostics) }
                }
            }
            item { Section("Apps") }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val a = apps
                    if (a == null) Card {
                        Text("Checking every installed app", fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
                    } else {
                        if (!Apps.hadUsage) Card(onClick = {
                            try { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
                            catch (_: Exception) { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                        }) {
                            Text("Allow usage access", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("Without it, Android hides real app sizes, last-used dates and data use. Tap, then switch DEX on.", fontSize = 12.sp, color = C.dim)
                        }
                        val check = a.filter { it.level == Level.CHECK }
                        AppCard("Worth checking", if (check.isEmpty()) "No app has a risky mix of powers and origin" else "Strong powers, or hidden, and not from a store", check.size, if (check.isEmpty()) C.ok else C.danger) { m.go(Screen.Apps("CHECK")) }
                        if (Apps.hadUsage) {
                            val un = a.filter(Apps::unused)
                            AppCard("Not used in ${Apps.UNUSED_DAYS} days", "Taking up ${fmtSize(un.sumOf { it.total })}", un.size, if (un.isEmpty()) C.ok else C.warn) { m.go(Screen.Apps("UNUSED")) }
                        }
                        val ex = a.count { it.pkg in AppGuard.extras }
                        AppCard("Preinstalled extras", "The phone works fine without these", ex, if (ex > 0) C.warn else C.ok) { m.go(Screen.Apps("EXTRAS")) }
                        AppCard("All apps", "${fmtSize(a.sumOf { it.total })}, biggest first", a.size, C.steel) { m.go(Screen.Apps("ALL")) }
                    }
                }
            }

            if (ready) {
                item { Section("Who used your sensors") }
                item {
                    Card(Modifier.padding(horizontal = 16.dp)) {
                        val l = access
                        when {
                            l == null -> Text("Reading Android's log…", fontSize = 13.sp, color = C.dim)
                            l.isEmpty() -> Text("No recorded use of the camera, microphone or location.", fontSize = 13.sp, color = C.dim)
                            else -> l.take(12).forEach { x ->
                                Row(Modifier.fillMaxWidth().clickable { m.go(Screen.AppInfo(x.pkg)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(Pkgs.label(x.pkg) ?: x.pkg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(x.what + if (x.background) " · in the background" else "", fontSize = 12.sp, color = if (x.background) C.warn else C.dim)
                                    }
                                    Text(ago(x.time), fontSize = 12.sp, color = C.dim)
                                }
                            }
                        }
                    }
                }
                item { Section("Busiest right now") }
                item {
                    Card(Modifier.padding(horizontal = 16.dp)) {
                        val l = procs
                        if (l == null) Text("Measuring…", fontSize = 13.sp, color = C.dim)
                        else {
                            Text("100% is one CPU core fully busy", fontSize = 11.sp, color = C.dim)
                            l.take(8).forEach { Fact(Pkgs.label(it.name.substringBefore(':')) ?: it.name, "%.0f%% CPU · %s RAM".format(it.cpu, it.ram)) }
                        }
                    }
                }
            }

            info?.let { (hw, boot) ->
                item { Section("Boot and system") }
                item { Card(Modifier.padding(horizontal = 16.dp)) { boot.forEach { Fact(it.name, it.value) } } }
                hw.forEach { (title, lines) ->
                    item(key = "hw:$title") {
                        var all by rememberSaveable { mutableStateOf(false) }
                        Section(title)
                        Card(Modifier.padding(horizontal = 16.dp)) {
                            (if (all) lines else lines.take(6)).forEach { Fact(it.name, it.value) }
                            if (lines.size > 6) Text(if (all) "Show fewer" else "Show all ${lines.size}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = C.warn,
                                modifier = Modifier.clickable { all = !all }.padding(vertical = 6.dp))
                        }
                    }
                }
            }
            item { Section("Raw data") }
            item {
                Card(Modifier.padding(horizontal = 16.dp), onClick = { m.go(Screen.Reports) }) {
                    Text("Open the reports", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("${Report.listed.size} unfiltered reports straight from Android, searchable and saveable", fontSize = 12.sp, color = C.dim)
                }
            }
        }
    }
}

@Composable
private fun AppCard(title: String, sub: String, n: Int, color: Color, onClick: () -> Unit) = Card(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium); Text(sub, fontSize = 12.sp, color = C.dim) }
        Text("$n", fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = color, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun LiveCard(l: Live, temps: List<Temp>?) {
    val soft = C.onInk.copy(alpha = 0.6f)
    Column(Modifier.padding(16.dp).fillMaxWidth().clip(card).background(C.ink).padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Memory", color = soft, fontSize = 12.sp)
                Text("${fmtRam(l.ramTotal - l.ramFree)} of ${fmtRam(l.ramTotal)}", color = C.onInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Bar((l.ramTotal - l.ramFree).toFloat() / l.ramTotal.coerceAtLeast(1), C.catDocs, Modifier.padding(vertical = 6.dp))
                Text(if (l.swapTotal > 0) "Swap ${fmtRam(l.swapTotal - l.swapFree)} of ${fmtRam(l.swapTotal)}" else "No swap", color = soft, fontSize = 11.sp)
            }
            Column(Modifier.weight(1f)) {
                Text(if (l.charging) "Battery, plugged in" else "Battery", color = soft, fontSize = 12.sp)
                Text(listOfNotNull(l.battery?.let { "$it%" }, l.batteryTemp?.let { "%.1f °C".format(it) }).joinToString(" · ").ifEmpty { "–" }, color = C.onInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Bar((l.battery ?: 0) / 100f, C.catImages, Modifier.padding(vertical = 6.dp))
                val watts = if (l.milliamps != null && l.volts != null) l.milliamps * l.volts / 1000f else null
                Text(listOfNotNull(l.milliamps?.let { "$it mA" }, watts?.let { "%.1f W".format(it) }, l.cycles?.let { "$it cycles" }).joinToString(" · ").ifEmpty { "–" }, color = soft, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("CPU cores, MHz", color = soft, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        l.coresMhz.indices.chunked(4).forEach { row ->
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { i ->
                    Column(Modifier.weight(1f)) {
                        Text(l.coresMhz[i]?.toString() ?: "–", color = C.onInk, fontFamily = Mono, fontSize = 12.sp)
                        Bar((l.coresMhz[i] ?: 0).toFloat() / (l.coresMax[i] ?: 1).coerceAtLeast(1), C.accent)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (!temps.isNullOrEmpty()) Text("Hottest: " + temps.take(4).joinToString("  ") { "${it.name} %.0f°".format(it.celsius) }, color = soft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        val min = l.uptime / 60_000
        Text("Running for ${min / 1440}d ${min / 60 % 24}h ${min % 60}m since the last restart", color = soft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Memory chips are sold in binary sizes, so RAM is counted that way (unlike storage). */
private fun fmtRam(b: Long) = "%.1f GB".format(b / 1073741824.0)

@Composable
private fun AppIcon(pkg: String, size: Int = 40) {
    val ctx = LocalContext.current
    val icon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, pkg) {
        value = io { try { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() } catch (_: Exception) { null } }
    }
    Box(Modifier.size(size.dp)) { icon?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize()) } }
}

@Composable
fun AppsScreen(m: Model, view: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var bySize by rememberSaveable { mutableStateOf(true) }
    var users by rememberSaveable { mutableStateOf(false) }
    val rows by produceState(Apps.last, m.tick) {
        val now = io { ctx.packageManager.getInstalledPackages(0).size }
        if (Apps.last == null || Apps.last!!.size != now) value = io { Apps.scan(ctx) {} }
    }
    val removed by produceState(emptyList<Pair<String, String>>(), rows, m.tick) { if (view == "EXTRAS") value = io { Apps.removed(ctx) } }
    val title = when (view) { "CHECK" -> "Worth checking"; "UNUSED" -> "Not used"; "EXTRAS" -> "Extras"; else -> "All apps" }
    val list = (rows ?: emptyList()).filter {
        when (view) { "CHECK" -> it.level == Level.CHECK; "UNUSED" -> Apps.unused(it); "EXTRAS" -> it.pkg in AppGuard.extras; else -> true }
    }.filter { (!users || !it.system) && (query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)) }
        .sortedByDescending { if (bySize) it.total else it.netBytes ?: 0 }

    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = { m.back() })
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Size", bySize) { bySize = true }
            Chip("Data used, 30 days", !bySize) { bySize = false }
            if (view == "ALL") Chip("Installed by you", users) { users = !users }
        }
        if (view == "ALL") OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Find an app") }, singleLine = true)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (view == "CHECK") item { Text("DEX reads what each app is allowed to do and where it came from. It doesn't scan for viruses, so treat this as a list to look over. Google Play Protect does the malware scanning.", fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(16.dp)) }
            if (rows == null) item { Hint("Checking apps…") } else if (list.isEmpty() && removed.isEmpty()) item { Hint("Nothing here.") }
            items(list, key = { it.pkg }) { a ->
                Row(Modifier.fillMaxWidth().clickable { m.go(Screen.AppInfo(a.pkg)) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(a.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val f = a.flags.firstOrNull()
                        Text(when {
                            view == "UNUSED" -> a.lastUsed?.let { "Last opened ${fmtDate(it)}" } ?: "No recorded use, installed ${fmtDate(a.installed)}"
                            !a.enabled -> "Disabled"
                            f != null -> f.title
                            a.system -> "System"
                            else -> a.source
                        }, fontSize = 12.sp, color = if (f != null && view != "UNUSED") levelColor(f.level) else C.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(if (bySize) fmtSize(a.total) else a.netBytes?.let(::fmtSize) ?: "–", fontSize = 13.sp, color = C.dim)
                }
                HorizontalDivider(color = C.line, modifier = Modifier.padding(start = 68.dp))
            }
            if (removed.isNotEmpty()) {
                item { Section("Already removed") }
                items(removed, key = { "gone:${it.first}" }) { (pkg, about) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(about, fontSize = 14.sp); Text(pkg, fontSize = 11.sp, color = C.dim) }
                        Pill("Bring back") { scope.launch { m.toast = io { Digix.appAction(AppGuard.Action.RESTORE, pkg) } ?: "Restored"; m.changed() } }
                    }
                }
            }
        }
    }
}

@Composable
fun AppInfoScreen(m: Model, pkg: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf<AppGuard.Action?>(null) }
    val installed = remember(m.tick) { try { ctx.packageManager.getApplicationInfo(pkg, 0) } catch (_: Exception) { null } }
    val a by produceState(Apps.last?.find { it.pkg == pkg }, pkg) { if (value == null) value = io { Apps.scan(ctx) {}.find { it.pkg == pkg } } }
    val access by produceState<List<Access>>(emptyList(), pkg) { value = io { Apps.accesses()?.filter { it.pkg == pkg } ?: emptyList() } }

    fun act(x: AppGuard.Action) = scope.launch {
        val problem = io { Digix.appAction(x, pkg) }
        m.toast = problem ?: when (x) {
            AppGuard.Action.STOP -> "Stopped. It can start again when opened or triggered."
            AppGuard.Action.DISABLE -> "Disabled"; AppGuard.Action.ENABLE -> "Enabled"; else -> "Removed. You can bring it back from Preinstalled extras."
        }
        m.changed()
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(a?.label ?: pkg, onBack = { m.back() })
        val r = a
        when {
            installed == null -> Hint("This app isn't installed any more.")
            r == null -> Hint("Reading…")
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(pkg, 56)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(r.label, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                            Text(pkg, fontSize = 12.sp, color = C.dim)
                            Text("Version ${r.version}" + if (!installed.enabled) " · disabled" else "", fontSize = 12.sp, color = C.dim)
                        }
                    }
                }
                if (r.flags.isNotEmpty()) item {
                    Card { r.flags.forEach { f ->
                        Column(Modifier.padding(vertical = 5.dp)) {
                            Text(f.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = levelColor(f.level))
                            Text(f.why, fontSize = 12.sp, color = C.dim)
                        }
                    } }
                }
                item {
                    Card {
                        Fact(if (r.measured) "App" else "App file only", fmtSize(r.code))
                        if (r.measured) { Fact("Data", fmtSize(r.data - r.cache)); Fact("Cache", fmtSize(r.cache)) }
                        Fact("Data used, 30 days", r.netBytes?.let(::fmtSize) ?: "–")
                        Fact("Last opened", r.lastUsed?.let(::fmtDate) ?: "–")
                        Fact("Installed", if (r.system) "Came with the phone" else fmtDate(r.installed)); Fact("From", r.source)
                        Fact("Built for", "API ${r.targetSdk}")
                    }
                }
                if (r.granted.isNotEmpty() || access.isNotEmpty()) item {
                    Card {
                        if (r.granted.isNotEmpty()) Fact("Allowed", r.granted.joinToString(", "))
                        access.forEach { Fact("${it.what} last used", ago(it.time) + if (it.background) ", in the background" else "") }
                    }
                }
                item {
                    val refuse = AppGuard.refuse(pkg, r.system)
                    if (refuse != null) Text(refuse, fontSize = 13.sp, color = C.dim)
                    else {
                        val on = Digix.state.value == Digix.State.READY
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (on) {
                                Pill("Stop", modifier = Modifier.weight(1f)) { act(AppGuard.Action.STOP) }
                                if (installed.enabled) Pill("Disable", modifier = Modifier.weight(1f)) { ask = AppGuard.Action.DISABLE }
                                else Pill("Enable", modifier = Modifier.weight(1f)) { act(AppGuard.Action.ENABLE) }
                            }
                            if (!r.system) Pill("Uninstall", color = C.danger, modifier = Modifier.weight(1f)) { ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }
                            else if (on) Pill("Remove", color = C.danger, modifier = Modifier.weight(1f)) { ask = AppGuard.Action.REMOVE }
                        }
                        if (!on) Text("Start Digix to stop or disable apps from here.", fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                item { Pill("Permissions and system settings", modifier = Modifier.fillMaxWidth()) {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                } }
            }
        }
    }
    ask?.let { x ->
        AlertDialog(onDismissRequest = { ask = null }, containerColor = C.raised,
            title = { Text(if (x == AppGuard.Action.REMOVE) "Remove ${a?.label}?" else "Disable ${a?.label}?") },
            text = { Text(if (x == AppGuard.Action.REMOVE) "It's removed for you but stays on the system partition, so you can bring it back later from Preinstalled extras."
                else "It stops running and disappears from the launcher. Its data stays, and you can enable it again here.", color = C.dim) },
            confirmButton = { TextButton(onClick = { ask = null; act(x) }) { Text(if (x == AppGuard.Action.REMOVE) "Remove" else "Disable", color = C.danger) } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } })
    }
}

@Composable
fun ReportsScreen(m: Model) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Reports", onBack = { m.back() })
        LazyColumn(Modifier.weight(1f)) {
            if (Digix.state.value != Digix.State.READY) item { DigixCard { m.go(Screen.Digix) } }
            items(Report.listed) { r ->
                Column(Modifier.fillMaxWidth().clickable { m.go(Screen.ReportText(r.name)) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(r.title, fontSize = 15.sp); Text(r.about, fontSize = 12.sp, color = C.dim)
                }
                HorizontalDivider(color = C.line, modifier = Modifier.padding(start = 16.dp))
            }
        }
    }
}

@Composable
fun ReportScreen(m: Model, name: String) {
    val r = Report.valueOf(name)
    val scope = rememberCoroutineScope()
    var find by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    val text by produceState<String?>(null, name, Digix.state.value) { loading = true; value = io { Phone.report(r) }; loading = false }
    val lines = remember(text, find) { text?.lines()?.filter { find.isBlank() || it.contains(find, true) } ?: emptyList() }
    Column(Modifier.fillMaxSize()) {
        TopBar(r.title, onBack = { m.back() }) {
            if (text != null) TextButton(onClick = {
                scope.launch {
                    m.toast = io { try {
                        val f = "dex-${r.name.lowercase()}-${System.currentTimeMillis() / 1000}.txt"
                        File("${Fs.root}/Download", f).writeText(text!!); "Saved to Downloads as $f. It can contain serial numbers, so look before sharing."
                    } catch (e: Exception) { "Couldn't save: ${e.message}" } }
                }
            }) { Text("Save", color = C.onRed) }
        }
        OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth().padding(16.dp), placeholder = { Text("Find in ${lines.size} lines") }, singleLine = true)
        when {
            loading -> Hint("Reading…")
            text == null -> Hint("This report needs Digix.")
            else -> SelectionContainer(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).width(1100.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                    items(lines) { Text(it, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp) }
                }
            }
        }
    }
}
