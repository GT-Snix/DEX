package app.dex.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.BatteryManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.dex.Model
import app.dex.Screen
import app.dex.control.Live
import app.dex.control.Phone
import app.dex.control.Temp
import app.dex.digix.Digix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
private fun Box1(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.panel).border(1.dp, C.line, RoundedCornerShape(10.dp)).padding(14.dp), content = content)

@Composable
private fun Row2(name: String, value: String, color: Color = C.text) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
    Text(name, fontSize = 13.sp, color = C.dim, modifier = Modifier.weight(0.5f).padding(end = 8.dp))
    Text(value, fontSize = 13.sp, color = color, textAlign = TextAlign.End, modifier = Modifier.weight(0.5f))
}

private fun health(h: Int) = when (h) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "Good"; BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"; BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Voltage too high"; BatteryManager.BATTERY_HEALTH_COLD -> "Too cold"; BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failing"; else -> "–"
}

private val sensors = listOf(Sensor.TYPE_ACCELEROMETER to "Motion", Sensor.TYPE_GYROSCOPE to "Rotation", Sensor.TYPE_MAGNETIC_FIELD to "Compass", Sensor.TYPE_LIGHT to "Light", Sensor.TYPE_PROXIMITY to "Proximity")

@Composable
fun DiagnosticsScreen(m: Model) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ready = Digix.state.value == Digix.State.READY
    var live by remember { mutableStateOf<Live?>(null) }
    var temps by remember { mutableStateOf<List<Temp>?>(null) }
    var speed by remember { mutableStateOf<String?>(null) }
    var full by remember { mutableStateOf<String?>(null) }
    val values = remember { mutableStateMapOf<Int, String>() }
    val battery by produceState<List<Phone.Capacity>>(emptyList(), ready) { value = withContext(Dispatchers.IO) { Phone.capacities(ctx) } }

    LaunchedEffect(ready) { while (true) { live = withContext(Dispatchers.IO) { Phone.live(ctx) }; if (ready) temps = withContext(Dispatchers.IO) { Phone.temps() }; delay(2000) } }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { values[e.sensor.type] = e.values.take(if (e.sensor.type == Sensor.TYPE_LIGHT || e.sensor.type == Sensor.TYPE_PROXIMITY) 1 else 3).joinToString("  ") { "%.1f".format(it) } +
                when (e.sensor.type) { Sensor.TYPE_LIGHT -> " lux"; Sensor.TYPE_PROXIMITY -> " cm"; Sensor.TYPE_MAGNETIC_FIELD -> " µT"; Sensor.TYPE_GYROSCOPE -> " rad/s"; else -> " m/s²" } }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sensors.forEach { (t, _) -> sm.getDefaultSensor(t)?.let { sm.registerListener(l, it, 300_000) } }
        onDispose { sm.unregisterListener(l) }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Diagnostics", onBack = { m.back() })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Text("Readings come straight from the phone's own sensors and are shown as reported. A dash means the phone wouldn't say.", fontSize = 12.sp, color = C.dim, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) }
            item { Label("Battery", Modifier.padding(16.dp)) }
            item { Box1 {
                Row2("Charge", live?.battery?.let { "$it%" } ?: "–")
                Row2("Temperature", live?.batteryTemp?.let { "%.1f °C".format(it) } ?: "–", if ((live?.batteryTemp ?: 0f) >= 45f) C.danger else C.text)
                Row2("Voltage", live?.volts?.let { "%.3f V".format(it) } ?: "–")
                Row2(if (live?.charging == true) "Current, plugged in" else "Current draw", live?.milliamps?.let { "$it mA" } ?: "–")
                Row2("Charge cycles", live?.cycles?.toString() ?: "–")
                Row2("Android's verdict", health(live?.healthCode ?: 0))
            } }
            item { Label("Battery health", Modifier.padding(16.dp)) }
            item { Box1 {
                val rated = battery.firstOrNull { it.rated }
                battery.forEach { c ->
                    Row2(c.name, "${c.mah} mAh" + if (!c.rated && rated != null) " · ${c.mah * 100 / rated.mah}%" else "", if (rated != null && c.mah > rated.mah * 1.15) C.warn else C.text)
                    if (rated != null && c.mah > rated.mah * 1.15) Text("Far above the rated capacity, so this reading can't be right.", fontSize = 11.sp, color = C.warn)
                    Text(c.source, fontSize = 11.sp, color = C.dim, modifier = Modifier.padding(bottom = 4.dp))
                }
                if (battery.none { !it.rated }) Text("This phone hasn't given a capacity reading.", fontSize = 13.sp, color = C.dim)
                Text("Percentages compare with the rated capacity. When they disagree, none is exact. A slow full charge from under 15% makes them better.", fontSize = 11.sp, color = C.dim, modifier = Modifier.padding(top = 6.dp))
            } }
            item { Label("Temperatures", Modifier.padding(16.dp)) }
            if (!ready) item { DigixCard { m.go(Screen.Digix) } } else item { Box1 {
                if (temps.isNullOrEmpty()) Text(if (temps == null) "Reading…" else "This phone doesn't share its sensors.", fontSize = 13.sp, color = C.dim)
                temps?.forEach { Row2(it.name, "%.1f °C".format(it.celsius) + if (it.status > 0) " · ${throttle(it.status)}" else "", if (it.status > 1) C.danger else C.text) }
            } }
            item { Label("Live sensors", Modifier.padding(16.dp)) }
            item { Box1 {
                val sm = remember { ctx.getSystemService(SensorManager::class.java) }
                sensors.forEach { (t, name) -> Row2(name, if (sm.getDefaultSensor(t) == null) "Not fitted" else values[t] ?: "No reading yet") }
                Text("Move the phone, cover the top, or shine a light: a working sensor changes.", fontSize = 11.sp, color = C.dim, modifier = Modifier.padding(top = 4.dp))
            } }
            item { Label("Tests", Modifier.padding(16.dp)) }
            item { Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Screen colours", modifier = Modifier.weight(1f)) { full = "COLOURS" }
                    Pill("Touch", modifier = Modifier.weight(1f)) { full = "TOUCH" }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Speaker", modifier = Modifier.weight(1f)) { scope.launch(Dispatchers.IO) { tone() } }
                    Pill("Vibration", modifier = Modifier.weight(1f)) { ctx.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(600, 255)) }
                }
                Pill(if (speed == "") "Writing…" else "Storage write speed", modifier = Modifier.fillMaxWidth()) {
                    if (speed != "") { speed = ""; scope.launch { speed = withContext(Dispatchers.IO) { writeSpeed(ctx.cacheDir) } } }
                }
                if (!speed.isNullOrEmpty()) Text(speed!!, fontSize = 13.sp)
            } }
        }
    }
    full?.let { f ->
        Dialog(onDismissRequest = { full = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { if (f == "TOUCH") TouchTest { full = null } else Colours { full = null } }
    }
}

private fun throttle(s: Int) = listOf("", "slightly limited", "limited", "heavily limited", "critical", "emergency", "shutting down").getOrElse(s) { "" }

/** Writes 256 MB of random data and waits until the storage chip has really taken it. */
private fun writeSpeed(dir: File): String {
    val f = File(dir, "speed.tmp")
    return try {
        if (dir.usableSpace < 1_000_000_000) return "Needs 1 GB free to test fairly."
        val block = ByteArray(4 * 1024 * 1024).also { java.util.Random().nextBytes(it) }
        val t = System.nanoTime()
        FileOutputStream(f).use { o -> repeat(64) { o.write(block) }; o.fd.sync() }
        "%.0f MB/s, writing 268 MB in one go".format(64.0 * block.size / 1e6 / ((System.nanoTime() - t) / 1e9))
    } catch (e: Exception) { "Couldn't test: ${e.message}" } finally { f.delete() }
}

private fun tone() = try {
    val rate = 44100
    val data = ShortArray(rate) { (kotlin.math.sin(2 * Math.PI * 440 * it / rate) * 12000).toInt().toShort() }
    val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes(data.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
    t.write(data, 0, data.size); t.play(); Thread.sleep(1100); t.release()
} catch (_: Exception) {}

@Composable
private fun Colours(done: () -> Unit) {
    val list = listOf(Color.Red, Color.Green, Color.Blue, Color.White, Color.Black)
    var i by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(list[i]).clickable { if (i == list.lastIndex) done() else i++ }, contentAlignment = Alignment.Center) {
        if (i == 0) Text("Look for dots that don't match. Tap for the next colour.", color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun TouchTest(done: () -> Unit) {
    val cols = 8; val rows = 16
    val hit = remember { mutableStateMapOf<Int, Boolean>() }
    BackHandler(onBack = done)
    BoxWithConstraints(Modifier.fillMaxSize().background(C.ink).pointerInput(Unit) {
        awaitEachGesture {
            do {
                val e = awaitPointerEvent()
                e.changes.forEach { c ->
                    val x = (c.position.x / size.width * cols).toInt(); val y = (c.position.y / size.height * rows).toInt()
                    if (x in 0 until cols && y in 0 until rows) hit[y * cols + x] = true
                    c.consume()
                }
            } while (e.changes.any { it.pressed })
        }
    }) {
        Column { repeat(rows) { y -> Row(Modifier.weight(1f)) { repeat(cols) { x ->
            Box(Modifier.weight(1f).fillMaxSize().border(0.5.dp, Color.DarkGray).background(if (hit[y * cols + x] == true) C.ok else Color.Transparent))
        } } } }
        Text(if (hit.size == cols * rows) "Every part of the screen responds. Go back to finish." else "Drag over every square. ${cols * rows - hit.size} left. Go back to stop.",
            color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center))
    }
}
