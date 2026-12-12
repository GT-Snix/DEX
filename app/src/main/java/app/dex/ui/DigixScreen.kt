package app.dex.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dex.Model
import app.dex.digix.Digix
import app.dex.digix.PairingService
import app.dex.digix.Wireless
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Starts Digix over Wireless debugging. Safe to call from anywhere; reports through [Digix.problem]. */
suspend fun startDigix(ctx: Context) {
    if (Digix.ready || Digix.state.value == Digix.State.STARTING) return
    Digix.state.value = Digix.State.STARTING
    Digix.problem.value = null
    try {
        withContext(Dispatchers.IO) { Wireless.start(ctx) }
        // The server hands its binder over within a second or two.
        repeat(40) { if (Digix.ready) return; delay(100) }
        Digix.problem.value = "Digix started but didn't answer. Try once more."
    } catch (_: Wireless.NoWirelessDebugging) {
        Digix.problem.value = "Turn on Wireless debugging (Wi-Fi must be connected), then tap Start."
    } catch (_: Wireless.NotPaired) {
        Digix.problem.value = "DEX isn't paired any more. Pair it again below."
    } catch (e: Exception) {
        Digix.problem.value = e.message ?: e.javaClass.simpleName
    } finally {
        if (!Digix.ready) Digix.state.value = Digix.State.STOPPED
    }
}

/** Small card for places that need Digix. Hidden once it's running. */
@Composable
fun DigixCard(onOpen: () -> Unit) {
    if (Digix.state.value == Digix.State.READY) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val paired = Wireless.paired(ctx)
    val starting = Digix.state.value == Digix.State.STARTING
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.panel).padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
        Text(if (paired) "Digix is off" else "Set up Digix for full access", style = MaterialTheme.typography.titleMedium)
        Text(Digix.problem.value ?: "Android hides Android/data and Android/obb from every file manager. Digix, DEX's built-in helper, can reach them and trim app caches.",
            style = MaterialTheme.typography.bodySmall, color = if (Digix.problem.value != null) C.warn else C.dim, modifier = Modifier.padding(top = 4.dp, end = 8.dp))
        Row(Modifier.align(Alignment.End)) {
            TextButton(onClick = onOpen) { Text(if (paired) "Details" else "Set up", color = C.dim) }
            if (paired) TextButton(onClick = { scope.launch { startDigix(ctx) } }, enabled = !starting) { Text(if (starting) "Starting…" else "Start") }
        }
    }
}

@Composable
fun DigixScreen(m: Model) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = Digix.state.value
    var paired by remember { mutableStateOf(Wireless.paired(ctx)) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { PairingService.start(ctx) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { m.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Digix", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(when (st) { Digix.State.READY -> C.ok; Digix.State.STARTING -> C.warn; else -> C.faint }))
                Spacer(Modifier.width(10.dp))
                Text(when (st) { Digix.State.READY -> "Running"; Digix.State.STARTING -> "Starting…"; else -> "Not running" }, style = MaterialTheme.typography.titleMedium)
            }
            Digix.problem.value?.let { Text(it, color = C.warn) }
            Text("Digix is DEX's built-in helper. It runs a small part of DEX as the shell user, the same user adb uses, so DEX can open Android/data and Android/obb and ask Android to trim app caches. It only does those file jobs, only answers DEX, and stops when the phone restarts.",
                color = C.dim, style = MaterialTheme.typography.bodyMedium)

            if (st == Digix.State.READY) {
                OutlinedButton(onClick = { Digix.stop() }) { Text("Stop Digix") }
                Text("You can turn Wireless debugging off now. Digix keeps running until you restart the phone.", color = C.dim, style = MaterialTheme.typography.bodySmall)
            } else if (paired) {
                Button(onClick = { scope.launch { startDigix(ctx); paired = Wireless.paired(ctx) } }, enabled = st != Digix.State.STARTING,
                    colors = ButtonDefaults.buttonColors(C.accent, C.onAccent)) { Text("Start Digix") }
                Text("Needs Wi-Fi and Wireless debugging turned on. After Digix starts you can turn Wireless debugging off again.", color = C.dim, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { ctx.startActivity(PairingService.developerSettings()) }) { Text("Open Wireless debugging") }
            }

            Section2(if (paired) "Pair again" else "Pair once (no computer needed)")
            Step(1, "Connect to Wi-Fi. In Developer options, turn on Wireless debugging.")
            Step(2, "Tap Start pairing below. A DEX notification appears.")
            Step(3, "In Wireless debugging, tap \"Pair device with pairing code\". Pull down the notification and type the 6-digit code into it.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { ctx.startActivity(PairingService.developerSettings()) }) { Text("Developer options") }
                Button(onClick = {
                    if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) PairingService.start(ctx)
                    else askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                }, colors = ButtonDefaults.buttonColors(C.accent, C.onAccent)) { Text("Start pairing") }
            }

            Section2("From a computer instead")
            Text("With USB debugging on and the phone plugged in, run:", color = C.dim, style = MaterialTheme.typography.bodyMedium)
            SelectionContainer {
                Text(Digix.USB_COMMAND, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.panel).padding(12.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section2(t: String) = Text(t.uppercase(), style = MaterialTheme.typography.labelMedium, color = C.faint, modifier = Modifier.padding(top = 10.dp))

@Composable
private fun Step(n: Int, t: String) = Row {
    Text("$n", color = C.accent, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(22.dp))
    Text(t, style = MaterialTheme.typography.bodyMedium)
}
