package app.dex.shell

import app.dex.control.AppGuard
import app.dex.control.Knob
import app.dex.control.Modes
import java.io.File

/**
 * Applies modes, inside the Digix process. Before changing anything it writes down what the setting was,
 * and that note stays on disk until the setting is put back, even across restarts.
 * After each change it asks Android for the value again: a command that "worked" but changed nothing is reported as refused.
 */
class ModeControl(private val dir: File = File("/data/local/tmp"), private val sh: (Array<out String>) -> Pair<Int, String>) {
    private val snapFile = File(dir, "dex_mode.before")
    private val idFile = File(dir, "dex_mode.id")

    private fun run(vararg c: String) = sh(c).second.trim()
    private fun get(table: String, key: String) = run("settings", "get", table, key)
    private fun put(table: String, key: String, v: String) = if (v == "null") run("settings", "delete", table, key) else run("settings", "put", table, key, v)

    val current: String get() = try { idFile.readText().trim() } catch (_: Exception) { "" }

    private fun loadSnap() = LinkedHashMap<Knob, String>().apply {
        if (snapFile.exists()) snapFile.readLines().forEach { l -> Knob.entries.firstOrNull { it.name == l.substringBefore('=') }?.let { put(it, l.substringAfter('=')) } }
    }
    private fun saveSnap(m: Map<Knob, String>) {
        val t = File(dir, "dex_mode.before.new"); t.writeText(m.entries.joinToString("\n") { "${it.key.name}=${it.value}" }); t.renameTo(snapFile)
    }

    /** An empty [spec] puts everything back. */
    @Synchronized fun apply(id: String, spec: String): String {
        val want = Modes.parse(spec) ?: return "Mode\tno\tNot a valid mode"
        val snap = loadSnap()
        val out = mutableListOf<String>()
        fun line(k: Knob, ok: Boolean, note: String) { out += "${k.title}\t${if (ok) "ok" else "no"}\t${note.replace('\t', ' ').replace('\n', ' ').take(200)}" }

        // Bring the radios back before anything else, and wake paused apps early: those matter most if something fails halfway.
        for (k in snap.keys.toList().sortedBy { if (it == Knob.PAUSE) 0 else 1 }) if (k !in want || k == Knob.PAUSE || k == Knob.GAMES) {
            val was = snap[k]!!
            restore(k, was)
            val ok = settle(3000) { same(k, was) }
            if (ok) { snap.remove(k); saveSnap(snap) }
            if (k !in want) line(k, ok, if (ok) "Back to how it was" else "Android wouldn't put this back. Check it in Settings.")
        }
        for ((k, v) in want) {
            if (k == Knob.CLOSE) { val (code, t) = sh(arrayOf("am", "kill-all")); line(k, code == 0, if (code == 0) "Asked Android to close idle background apps" else t); continue }
            if (k !in snap) {
                val now = if (k == Knob.PAUSE || k == Knob.GAMES) v.substringAfter('|') else read(k)
                if (now.isEmpty() || now == "?") { line(k, false, "This phone doesn't report this setting, so DEX left it alone"); continue }
                snap[k] = now; saveSnap(snap)
            }
            val said = write(k, v)
            val ok = settle(4000) { holds(k, v) }
            line(k, ok, if (ok) describe(k, v) else why(k, said))
        }
        idFile.writeText(if (want.isEmpty() && snap.isEmpty()) "" else if (want.isEmpty()) "PARTLY" else id.filter { it.isLetterOrDigit() }.take(20))
        return out.joinToString("\n")
    }

    private fun settle(ms: Long, ok: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (true) { if (ok()) return true; if (System.currentTimeMillis() > end) return false; Thread.sleep(250) }
    }

    private fun dataKey(): String { // Phones with two SIMs keep one switch per SIM.
        val sub = get("global", "multi_sim_data_call").toIntOrNull()
        return if (sub != null && get("global", "mobile_data$sub") != "null") "mobile_data$sub" else "mobile_data"
    }
    private fun onOff(v: String, vararg on: String) = when (v) { in on -> "1"; "null", "" -> "?"; else -> "0" }

    /** The refresh-rate settings: Android's own pair, then the two HyperOS uses. */
    private val rateKeys = listOf("system" to "peak_refresh_rate", "system" to "min_refresh_rate", "secure" to "user_refresh_rate", "secure" to "miui_refresh_rate")

    private fun read(k: Knob): String = when (k) {
        Knob.REFRESH -> rateKeys.joinToString("|") { get(it.first, it.second) }
        Knob.BRIGHTNESS -> (Regex("mBrightnessState=([0-9.]+)").find(run("dumpsys", "display"))?.groupValues?.get(1))
            ?.takeIf { it.toFloatOrNull()?.let { f -> f > 0f } == true }?.let { it + "|" + get("system", "screen_brightness_mode") } ?: "?"
        Knob.TIMEOUT -> get("system", "screen_off_timeout")
        Knob.SAVER -> onOff(get("global", "low_power").let { if (it == "null") "0" else it }, "1")
        Knob.BG_DATA -> run("cmd", "netpolicy", "get", "restrict-background").let { if ("enabled" in it) "0" else if ("disabled" in it) "1" else "?" }
        Knob.DATA -> onOff(get("global", dataKey()), "1")
        Knob.WIFI -> onOff(get("global", "wifi_on"), "1", "2")
        Knob.BLUETOOTH -> onOff(get("global", "bluetooth_on"), "1", "2")
        Knob.LOCATION -> onOff(get("secure", "location_mode"), "1", "2", "3")
        Knob.GAMES, Knob.PAUSE, Knob.CLOSE -> ""
    }

    private fun write(k: Knob, v: String): String = when (k) {
        // Both ends of the range are set, so the screen holds this rate instead of drifting.
        Knob.REFRESH -> rateKeys.mapIndexed { i, (t, key) -> if (i < 2) put(t, key, "$v.0") else if (get(t, key) != "null") put(t, key, v) else "" }.joinToString(" ").trim()
        Knob.BRIGHTNESS -> put("system", "screen_brightness_mode", "0") + run("cmd", "display", "set-brightness", "${v.toInt() / 100f}")
        Knob.TIMEOUT -> put("system", "screen_off_timeout", "${v.toInt() * 1000}")
        Knob.SAVER -> run("cmd", "power", "set-mode", v)
        Knob.BG_DATA -> run("cmd", "netpolicy", "set", "restrict-background", if (v == "0") "true" else "false")
        Knob.DATA -> run("cmd", "phone", "data", if (v == "1") "enable" else "disable")
        Knob.WIFI -> run("cmd", "wifi", "set-wifi-enabled", if (v == "1") "enabled" else "disabled")
        Knob.BLUETOOTH -> run("cmd", "bluetooth_manager", if (v == "1") "enable" else "disable")
        Knob.LOCATION -> run("cmd", "location", "set-location-enabled", if (v == "1") "true" else "false")
        Knob.GAMES -> v.substringAfter('|').split(',').filter(AppGuard::validName).joinToString(" ") { p ->
            if (v.startsWith("fps")) run("cmd", "game", "set", "--fps", v.substringBefore('|').drop(3), p) else run("cmd", "game", "mode", "performance", p)
        }
        Knob.PAUSE -> { val l = mine(v); if (l.isEmpty()) "" else run("pm", "suspend", "--user", "0", *l.toTypedArray()) }
        Knob.CLOSE -> ""
    }

    /** Only apps the user installed can be paused, never DEX, whatever the caller asked for. */
    private fun mine(v: String): List<String> {
        val own = run("pm", "list", "packages", "-3", "--user", "0").lines().map { it.removePrefix("package:").trim() }.toSet()
        return v.split(',').filter { AppGuard.validName(it) && it in own && it != "app.dex" }
    }
    private fun suspended(p: String) = Regex("User 0:.*?suspended=(true|false)").find(run("dumpsys", "package", p))?.groupValues?.get(1) == "true"

    private fun holds(k: Knob, v: String): Boolean = when (k) {
        Knob.REFRESH -> read(k).split('|')[0].toFloatOrNull()?.toInt() == v.toInt()
        Knob.BRIGHTNESS -> read(k).substringBefore('|').toFloatOrNull()?.let { kotlin.math.abs(it - v.toInt() / 100f) < 0.03f } == true
        Knob.TIMEOUT -> read(k) == "${v.toInt() * 1000}"
        Knob.GAMES -> v.substringAfter('|').split(',').any { p -> run("cmd", "game", "list-modes", p).substringAfter("current mode:", "").substringBefore(',').trim() == (if (v.startsWith("fps")) "custom" else "performance") }
        Knob.PAUSE -> mine(v).let { l -> l.isEmpty() || l.count(::suspended) > 0 }
        Knob.CLOSE -> true
        else -> read(k) == v
    }

    private fun restore(k: Knob, was: String) {
        when (k) {
            Knob.REFRESH -> was.split('|').forEachIndexed { i, x -> val (t, key) = rateKeys[i]; if (get(t, key) != x) put(t, key, x) }
            Knob.BRIGHTNESS -> { run("cmd", "display", "set-brightness", was.substringBefore('|')); put("system", "screen_brightness_mode", was.substringAfter('|')) }
            Knob.TIMEOUT -> put("system", "screen_off_timeout", was)
            Knob.GAMES -> was.split(',').filter(AppGuard::validName).forEach { run("cmd", "game", "mode", "standard", it) }
            Knob.PAUSE -> { val l = mine(was); if (l.isNotEmpty()) run("pm", "unsuspend", "--user", "0", *l.toTypedArray()) }
            else -> write(k, was)
        }
    }
    private fun same(k: Knob, was: String) = when (k) {
        Knob.GAMES -> true
        Knob.PAUSE -> mine(was).none(::suspended)
        Knob.BRIGHTNESS -> was.endsWith("|1") || holdsBrightness(was)
        else -> read(k) == was
    }
    private fun holdsBrightness(was: String): Boolean {
        val a = read(Knob.BRIGHTNESS).substringBefore('|').toFloatOrNull() ?: return false
        return kotlin.math.abs(a - was.substringBefore('|').toFloat()) < 0.03f
    }

    private fun describe(k: Knob, v: String) = when (k) {
        // The setting being saved doesn't prove the screen obeyed, so say what it is really doing.
        Knob.REFRESH -> { Thread.sleep(700); Regex("renderFrameRate ([0-9.]+)").find(run("dumpsys", "display"))?.groupValues?.get(1)?.toFloatOrNull()
            ?.let { "Set to $v Hz. The screen is at ${Math.round(it)} Hz right now" } ?: "Set to $v Hz, but this phone doesn't show the real rate" }
        Knob.BRIGHTNESS -> "$v%"
        Knob.TIMEOUT -> if (v.toInt() < 60) "$v seconds" else "${v.toInt() / 60} min"
        Knob.GAMES -> v.substringAfter('|').split(',').let { l ->
            val wanted = if (v.startsWith("fps")) "custom" else "performance"
            val n = l.count { p -> run("cmd", "game", "list-modes", p).substringAfter("current mode:", "").substringBefore(',').trim() == wanted }
            (if (v.startsWith("fps")) "Asked for ${v.substringBefore('|').drop(3)} FPS" else "Performance mode") + ": accepted for $n of ${l.size}"
        }
        Knob.PAUSE -> mine(v).let { l -> "${l.count(::suspended)} of ${l.size} paused" }
        else -> if (v == "1") "On" else "Off"
    }

    private fun why(k: Knob, said: String): String = when {
        k == Knob.SAVER && run("dumpsys", "battery").contains(Regex("powered: true")) -> "Android doesn't allow battery saver while charging"
        k == Knob.GAMES -> "None of your games support it"
        said.contains("SecurityException") || said.contains("ermission") -> "Blocked. On Xiaomi phones, turn on \"USB debugging (Security settings)\" in Developer options"
        said.isNotEmpty() -> "Refused: $said"
        else -> "Android accepted it but nothing changed"
    }
}
