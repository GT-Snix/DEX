package app.dex.shell

import app.dex.control.BatteryMath
import java.io.File

/**
 * Notes the battery level once a minute while the phone is awake, so time estimates come from this phone and this owner.
 * It holds no wakelock: while the phone sleeps, so does this.
 */
class BatteryLog(private val file: File = File("/data/local/tmp/dex_battery.log"), private val mode: () -> String, private val sh: (Array<out String>) -> Pair<Int, String>) {
    fun loop() {
        while (true) {
            try { sample() } catch (_: Throwable) {}
            Thread.sleep(60_000)
        }
    }

    @Synchronized fun sample() {
        val b = sh(arrayOf("dumpsys", "battery")).second
        fun n(k: String) = Regex("^\\s*$k: (-?\\d+)", RegexOption.MULTILINE).find(b)?.groupValues?.get(1)
        val level = n("level") ?: return
        val on = sh(arrayOf("cmd", "deviceidle", "get", "screen")).second.trim() == "true"
        val plugged = b.contains("powered: true")
        file.appendText("${System.currentTimeMillis() / 1000},${n("Charge counter") ?: 0},$level,${if (plugged) 1 else 0},${n("temperature") ?: 0},${if (on) 1 else 0},${mode().ifEmpty { BatteryMath.NORMAL }}\n")
        if (file.length() > 700_000) file.readLines().let { l -> file.writeText(l.takeLast(l.size / 2).joinToString("\n", postfix = "\n")) }
    }
    /** The newest part: about four days awake, which also fits in one binder reply. */
    fun text() = try { file.readLines().takeLast(5000).joinToString("\n") } catch (_: Exception) { "" }
}
