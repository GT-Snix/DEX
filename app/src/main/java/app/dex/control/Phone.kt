package app.dex.control

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.view.Display
import app.dex.digix.Digix
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File
import kotlin.math.abs

/** Live readings. Null means this phone wouldn't say; DEX shows a dash rather than guess. */
data class Live(
    val coresMhz: List<Int?>, val coresMax: List<Int?>, val ramTotal: Long, val ramFree: Long, val swapTotal: Long, val swapFree: Long,
    val battery: Int?, val charging: Boolean, val batteryTemp: Float?, val volts: Float?, val milliamps: Int?, val cycles: Int?,
    val uptime: Long, val healthCode: Int = 0,
)

data class Proc(val name: String, val ram: String, val cpu: Float)
data class Temp(val name: String, val celsius: Float, val status: Int = 0)
data class Line(val name: String, val value: String)

object Phone {
    private fun read(path: String) = try { File(path).readText().trim() } catch (_: Exception) { null }
    private fun mhz(core: Int, f: String) = read("/sys/devices/system/cpu/cpu$core/cpufreq/$f")?.toIntOrNull()?.div(1000)

    fun live(ctx: Context): Live {
        val n = Runtime.getRuntime().availableProcessors()
        val mem = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val mi = read("/proc/meminfo") ?: ""
        fun kb(k: String) = Regex("$k:\\s+(\\d+)").find(mi)?.groupValues?.get(1)?.toLongOrNull()?.times(1024) ?: 0
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val charging = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE && it != 0 }
        return Live(
            (0 until n).map { mhz(it, "scaling_cur_freq") }, (0 until n).map { mhz(it, "cpuinfo_max_freq") },
            mem.totalMem, mem.availMem, kb("SwapTotal"), kb("SwapFree"),
            b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)?.takeIf { it >= 0 }, charging,
            b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it != 0 }?.div(10f),
            b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)?.takeIf { it > 0 }?.let { if (it > 100) it / 1000f else it.toFloat() },
            // Android says microamps, but some phones report milliamps; and phones disagree about the sign.
            raw?.let { abs(if (abs(it) >= 10_000) it / 1000 else it) },
            if (Build.VERSION.SDK_INT >= 34) b?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it > 0 } else null,
            SystemClock.elapsedRealtime(), b?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0,
        )
    }

    /** `top` runs twice, a second apart; only the second round has real CPU figures. */
    fun parseTop(text: String): List<Proc> = text.lines().let { l -> l.drop(l.indexOfLast { "PID" in it && "ARGS" in it } + 1) }
        .mapNotNull { line ->
            val p = line.trim().split(Regex("\\s+"), limit = 5)
            val cpu = p.getOrNull(3)?.toFloatOrNull() ?: return@mapNotNull null
            val name = p.getOrNull(4)?.trim() ?: return@mapNotNull null
            if (name.startsWith("top ")) null else Proc(name.substringBefore(' ').substringAfterLast('/').ifEmpty { name }, p[2], cpu)
        }
    fun top(): List<Proc>? = Digix.report(Report.TOP)?.let(::parseTop)

    private val temp = Regex("Temperature\\{mValue=([-0-9.]+), mType=\\d+, mName=([^,]+), mStatus=(\\d+)")
    /** Live sensor values when the phone gives them; the cached list is only a fallback. */
    fun parseTemps(text: String): List<Temp> {
        val now = text.substringAfter("Current temperatures from HAL:", "").substringBefore("Current cooling devices")
        return temp.findAll(now.ifBlank { text }).mapNotNull { m -> m.groupValues[1].toFloatOrNull()?.let { Temp(m.groupValues[2], it, m.groupValues[3].toInt()) } }
            .filter { it.celsius in 1f..150f }.distinctBy { it.name }.sortedByDescending { it.celsius }.toList()
    }
    fun temps(): List<Temp>? = Digix.report(Report.THERMAL)?.let(::parseTemps)

    fun report(r: Report): String? = Digix.report(r) ?: if (r.open) try {
        r.shell.joinToString("\n") { ProcessBuilder(it).redirectErrorStream(true).start().inputStream.bufferedReader().readText() }
    } catch (_: Exception) { null } else null

    fun props(): Map<String, String> = report(Report.PROPS)?.let { t ->
        Regex("^\\[(.+?)]: \\[(.*)]$", RegexOption.MULTILINE).findAll(t).associate { it.groupValues[1] to it.groupValues[2] }
    } ?: emptyMap()

    /** The battery's capacity as set by the manufacturer, from Android's power profile. */
    @SuppressLint("PrivateApi")
    private fun ratedMah(ctx: Context): Int? = try {
        HiddenApiBypass.addHiddenApiExemptions("Lcom/android/internal/os/PowerProfile;")
        val c = Class.forName("com.android.internal.os.PowerProfile")
        (c.getMethod("getBatteryCapacity").invoke(c.getConstructor(Context::class.java).newInstance(ctx)) as Double).toInt().takeIf { it > 500 }
    } catch (_: Throwable) { null }

    data class Capacity(val name: String, val mah: Int, val source: String, val rated: Boolean = false)

    /** Every capacity figure this phone will give, each with where it came from. They are never blended into one number. */
    fun capacities(ctx: Context): List<Capacity> {
        val out = mutableListOf<Capacity>()
        val t = Digix.report(Report.HEALTH) ?: ""
        fun file(n: String) = Regex("/$n:(\\d+)").find(t)?.groupValues?.get(1)?.toLongOrNull()?.let { if (it > 100_000) (it / 1000).toInt() else it.toInt() }?.takeIf { it > 500 }
        val design = file("charge_full_design")
        (design ?: ratedMah(ctx))?.let { out += Capacity("Rated", it, if (design != null) "The battery's own chip" else "Set by the maker in Android", rated = true) }
        file("charge_full")?.let { out += Capacity("Full charge now", it, "The battery's own chip") }
        Regex("Last learned battery capacity: (\\d+) mAh").find(t)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 500 }
            ?.let { out += Capacity("Learned", it, "Android, from watching real charges") }
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val left = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        if (left > 100_000 && level in 20..100) out += Capacity("Worked out", (left / 10L / level).toInt(), "DEX, from the charge left ÷ $level%. Could be off by a few percent")
        return out
    }

    fun hardware(ctx: Context, p: Map<String, String>): List<Pair<String, List<Line>>> {
        fun s(v: String?) = v?.ifBlank { null } ?: "–"
        val out = mutableListOf<Pair<String, List<Line>>>()
        out += "Phone" to listOf(
            Line("Name", s(p["ro.product.marketname"] ?: "${Build.MANUFACTURER} ${Build.MODEL}")), Line("Model", Build.MODEL), Line("Codename", Build.DEVICE),
            Line("Chip", "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"), Line("CPU type", Build.SUPPORTED_ABIS.joinToString()),
        )
        out += "Software" to listOf(
            Line("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"), Line("Build", Build.VERSION.INCREMENTAL),
            Line("Security patch", Build.VERSION.SECURITY_PATCH), Line("Kernel", s(System.getProperty("os.version"))), Line("Baseband", s(Build.getRadioVersion())),
        )
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val left = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 100_000 }?.div(1000)
        val rated = ratedMah(ctx)
        // Dividing by a small percentage would magnify rounding, so only estimate above 20%.
        val full = if (left != null && level in 20..100) left * 100 / level else null
        out += "Battery" to listOf(
            Line("Rated capacity", rated?.let { "$it mAh" } ?: "–"), Line("Holds now (estimate)", full?.let { "about $it mAh" } ?: "–"),
            Line("Health (estimate)", if (full != null && rated != null) "about ${(full * 100 / rated).coerceAtMost(100)}%" else "–"),
        )
        ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.let { d ->
            out += "Screen" to listOf(
                Line("Resolution", "${d.mode.physicalWidth} × ${d.mode.physicalHeight}"),
                Line("Refresh rates", d.supportedModes.map { Math.round(it.refreshRate) }.distinct().sorted().joinToString(" / ") + " Hz"),
                Line("Running at", "${Math.round(d.mode.refreshRate)} Hz"),
            )
        }
        val cm = ctx.getSystemService(CameraManager::class.java)
        val cams = try { cm.cameraIdList.map { id ->
            val c = cm.getCameraCharacteristics(id)
            val px = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val f = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull()
            val side = when (c.get(CameraCharacteristics.LENS_FACING)) { CameraCharacteristics.LENS_FACING_FRONT -> "Front"; CameraCharacteristics.LENS_FACING_BACK -> "Back"; else -> "Other" }
            Line("$side ($id)", listOfNotNull(px?.let { "%.1f MP output".format(it.width * it.height / 1e6) }, f?.let { "f/$it" }).joinToString(", "))
        } } catch (_: Exception) { emptyList() }
        if (cams.isNotEmpty()) out += "Cameras" to cams
        out += "Sensors" to ctx.getSystemService(SensorManager::class.java).getSensorList(Sensor.TYPE_ALL)
            .distinctBy { it.name }.map { Line(it.name, it.vendor) }
        return out
    }

    /** Facts that decide whether, and how, this phone can take another ROM. */
    fun boot(p: Map<String, String>): List<Line> {
        fun v(k: String) = p[k]?.ifBlank { null }
        fun yes(k: String) = when (v(k)) { null -> "–"; "true", "1" -> "Yes"; else -> "No" }
        return listOf(
            Line("Bootloader", when (v("ro.boot.flash.locked") ?: v("ro.boot.vbmeta.device_state")) { "1", "locked" -> "Locked"; "0", "unlocked" -> "Unlocked"; else -> "–" }),
            Line("Verified boot", when (val s = v("ro.boot.verifiedbootstate")) { "green" -> "Green: original system"; "orange" -> "Orange: unlocked"; "yellow" -> "Yellow: custom key"; else -> s ?: "–" }),
            Line("Unlocking supported", yes("ro.oem_unlock_supported")), Line("Region", v("ro.miui.region") ?: v("ro.boot.hwc") ?: "–"),
            Line("Project Treble", yes("ro.treble.enabled")), Line("Dynamic partitions", yes("ro.boot.dynamic_partitions")),
            Line("System slots", v("ro.boot.slot_suffix")?.let { "A/B, running ${it.removePrefix("_").uppercase()}" } ?: "–"),
            Line("Vendor API level", v("ro.vendor.api_level") ?: v("ro.board.first_api_level") ?: "–"),
        )
    }
}
