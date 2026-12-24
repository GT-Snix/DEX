package app.dex.ui

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.Model
import app.dex.Screen
import app.dex.control.BatteryMath
import app.dex.control.Knob
import app.dex.control.Mode
import app.dex.control.Modes
import app.dex.control.Outcome
import app.dex.digix.Digix
import app.dex.safety.Pkgs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Facts(val rates: List<Int>, val games: List<String>, val pausable: List<String>)

/** Apps "Calls only" may pause: yours, minus whatever handles calls, messages, typing and the home screen. */
private fun facts(ctx: Context): Facts {
    val pm = ctx.packageManager
    val rates = ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).supportedModes.map { Math.round(it.refreshRate) }.distinct().sorted()
    val yours = Pkgs.all().mapNotNull { it.applicationInfo }.filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != ctx.packageName }
    val keep = buildSet {
        ctx.getSystemService(TelecomManager::class.java).defaultDialerPackage?.let(::add)
        Telephony.Sms.getDefaultSmsPackage(ctx)?.let(::add)
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')?.let(::add)
        pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.let(::add)
    }
    fun paused(p: String) = try { pm.isPackageSuspended(p) } catch (_: Exception) { true }
    @Suppress("DEPRECATION")
    return Facts(rates, yours.filter { it.category == ApplicationInfo.CATEGORY_GAME || it.flags and ApplicationInfo.FLAG_IS_GAME != 0 }.map { it.packageName },
        yours.map { it.packageName }.filter { it !in keep && !paused(it) })
}

private const val PRO = "PRO"
private const val MODE_PREFS = "modes"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModesScreen(m: Model) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences(MODE_PREFS, Context.MODE_PRIVATE) }
    val ready = Digix.state.value == Digix.State.READY
    var current by remember { mutableStateOf<String?>(null) }
    var log by remember { mutableStateOf<List<BatteryMath.Sample>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<Pair<String, List<Outcome>>?>(null) }
    var ask by remember { mutableStateOf<Mode?>(null) }
    var level by remember { mutableStateOf(0) }
    val facts by produceState<Facts?>(null, current) { value = withContext(Dispatchers.IO) { if (!Pkgs.loaded) Pkgs.refresh(); facts(ctx) } }
    val pro = remember { mutableStateMapOf<Knob, String>().apply { putAll(Modes.parse(prefs.getString("pro", "")!!) ?: emptyMap()) } }

    LaunchedEffect(ready) {
        while (true) {
            level = ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (ready) withContext(Dispatchers.IO) {
                current = Digix.currentMode()
                log = BatteryMath.parse(Digix.batteryLog() ?: "")
            }
            delay(30_000)
        }
    }
    fun apply(mode: Mode?) {
        busy = mode?.title ?: "Normal"; results = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { Digix.applyMode(mode?.id ?: "", mode?.spec ?: "") }
            current = withContext(Dispatchers.IO) { Digix.currentMode() }
            results = (mode?.title ?: "Normal") to (r ?: listOf(Outcome("Digix", false, "It stopped answering. Start it again and check the mode.")))
            busy = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Modes", onBack = { m.back() })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!ready) item { DigixCard { m.go(Screen.Digix) }; Text("Changing these settings needs Digix. If a mode was on when the phone restarted, start Digix and pick Normal to undo it.", fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(16.dp)) }
            else item {
                Text("Times come only from what DEX measured on this phone. A mode shows no time until it has been used for ${BatteryMath.MIN_MINUTES} minutes and ${BatteryMath.MIN_DRAIN.toInt()}% of battery, off the charger. Heavier or lighter use changes them.", fontSize = 12.sp, color = C.dim)
            }
            busy?.let { b -> item { Panel { Text("Switching to $b and checking each change…", fontSize = 14.sp); LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = C.accent, trackColor = C.line) } } }
            results?.let { (title, l) -> item {
                Panel {
                    val bad = l.count { !it.ok }
                    Text(if (bad == 0) "$title: everything took effect" else "$title: $bad of ${l.size} didn't take effect", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (bad == 0) C.ok else C.warn)
                    l.forEach { o ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(o.knob, fontSize = 13.sp, color = C.dim, modifier = Modifier.weight(0.4f).padding(end = 8.dp))
                            Text(o.note, fontSize = 13.sp, color = if (o.ok) C.text else C.warn, modifier = Modifier.weight(0.6f))
                        }
                    }
                }
            } }
            if (ready) {
                item { ModeCard("Normal", "Your own settings, exactly as they were before any mode.", current.isNullOrEmpty(), log, BatteryMath.NORMAL, level, if (current.isNullOrEmpty()) null else "Put everything back", busy == null, { apply(null) }) }
                facts?.let { f ->
                    items(Modes.presets(f.rates, f.games, f.pausable).size) { i ->
                        val mode = Modes.presets(f.rates, f.games, f.pausable)[i]
                        ModeCard(mode.title, mode.about, current == mode.id, log, mode.id, level, "Turn on", busy == null, { if (mode.id == "CALLS") ask = mode else apply(mode) })
                    }
                    item {
                        ModeCard("Pro", "Your own mix. Leave anything on \"Same\" and DEX won't touch it.", current == PRO, log, PRO, level, if (pro.isEmpty()) null else "Turn on", busy == null, {
                            apply(Mode(PRO, "Pro", "", pro.toMap().mapValues { (k, v) -> if (k == Knob.GAMES) "${v.substringBefore('|')}|${f.games.joinToString(",")}" else v }))
                        }) {
                            @Composable fun choice(k: Knob, options: List<Pair<String, String>>, note: String? = null) {
                                Text(k.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (listOf("Same" to "") + options).forEach { (label, v) ->
                                        Chip(label, (pro[k] ?: "") == v) {
                                            if (v.isEmpty()) pro.remove(k) else pro[k] = v
                                            prefs.edit().putString("pro", pro.entries.joinToString("\n") { "${it.key.name}=${it.value}" }).apply()
                                        }
                                    }
                                }
                                note?.let { Text(it, fontSize = 11.sp, color = C.dim, modifier = Modifier.padding(top = 4.dp)) }
                            }
                            val onOff = listOf("On" to "1", "Off" to "0")
                            choice(Knob.REFRESH, f.rates.map { "$it Hz" to "$it" }, "These are the rates this screen reports.")
                            if (f.games.isNotEmpty()) choice(Knob.GAMES, listOf("Performance" to "performance|x") + f.rates.flatMap { r -> listOf(r, r / 2) }.filter { it >= 30 }.distinct().sorted().map { "$it FPS" to "fps$it|x" },
                                "For ${f.games.size} apps registered as games. The screen can run at 120 Hz while games are held to 60 FPS. Android only does this for games.")
                            else Text("Game frame-rate limits appear here once an app registered as a game is installed.", fontSize = 11.sp, color = C.dim, modifier = Modifier.padding(top = 10.dp))
                            choice(Knob.BRIGHTNESS, listOf(10, 25, 50, 75, 100).map { "$it%" to "$it" })
                            choice(Knob.TIMEOUT, listOf("15 s" to "15", "30 s" to "30", "1 min" to "60", "5 min" to "300", "10 min" to "600"))
                            choice(Knob.SAVER, onOff, "Android refuses to turn this on while charging.")
                            choice(Knob.BG_DATA, onOff); choice(Knob.DATA, onOff); choice(Knob.WIFI, onOff); choice(Knob.BLUETOOTH, onOff); choice(Knob.LOCATION, onOff)
                            choice(Knob.CLOSE, listOf("Yes" to "1"))
                        }
                    }
                }
            }
        }
    }
    ask?.let { mode ->
        AlertDialog(onDismissRequest = { ask = null }, containerColor = C.raised, title = { Text("Calls only?") },
            text = { Text("${facts?.pausable?.size ?: 0} apps you installed will be greyed out and silent, including WhatsApp and any alarm or banking app you added. Wi-Fi and mobile data go off, so only normal calls and SMS get through.\n\nPick Normal to undo it. If the phone restarts first, turn Wi-Fi on yourself and start Digix again, because only Digix can wake the paused apps. Don't uninstall DEX while this is on.", color = C.dim) },
            confirmButton = { TextButton(onClick = { ask = null; apply(mode) }) { Text("Turn on") } }, dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } })
    }
}

@Composable
private fun Panel(on: Boolean = false, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.panel).border(if (on) 2.dp else 1.dp, if (on) C.accent else C.line, RoundedCornerShape(10.dp)).padding(14.dp), content = content)

@Composable
private fun ModeCard(title: String, about: String, on: Boolean, log: List<BatteryMath.Sample>, id: String, level: Int, action: String?, enabled: Boolean, onClick: () -> Unit, extra: (@Composable () -> Unit)? = null) = Panel(on) {
    var open by remember { mutableStateOf(false) }
    Text(title + if (on) " · on" else "", fontSize = 16.sp, fontWeight = FontWeight.Medium)
    Text(about, fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
    val using = remember(log, level) { BatteryMath.estimate(log, id, true, level) }
    val idle = remember(log, level) { BatteryMath.estimate(log, id, false, level) }
    fun say(e: BatteryMath.Estimate?) = e?.let { "${BatteryMath.span(it.low)} to ${BatteryMath.span(it.high)}" } ?: "Not measured yet"
    Text("From $level%, screen on: ${say(using)}", fontSize = 13.sp)
    Text("From $level%, screen off: ${say(idle)}", fontSize = 13.sp)
    val seen = (using?.measuredMinutes ?: 0) + (idle?.measuredMinutes ?: 0)
    if (seen > 0) Text("Based on ${BatteryMath.span(seen)} measured in this mode", fontSize = 11.sp, color = C.dim)
    if (extra != null) {
        Text(if (open) "Hide settings" else "Choose settings", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = C.warn, modifier = Modifier.clickable { open = !open }.padding(vertical = 8.dp))
        if (open) extra()
    }
    if (action != null && enabled) Pill(action, filled = !on, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), onClick = onClick)
}
