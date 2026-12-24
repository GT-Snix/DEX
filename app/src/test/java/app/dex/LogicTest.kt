package app.dex

import app.dex.archive.Archives
import app.dex.control.BatteryMath
import app.dex.control.BatteryMath.Sample
import app.dex.control.Knob
import app.dex.control.Modes
import app.dex.shell.ModeControl
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class LogicTest {
    /** [rate] percent per hour of a 7000 mAh battery, one sample a minute. */
    private fun drain(mins: Int, rate: Double, start: Int = 90, mode: String = "GAME", screen: Boolean = true, counter: Boolean = true, t0: Long = 0) = (0..mins).map {
        val pct = start - rate * it / 60
        Sample(t0 + it * 60L, if (counter) (pct * 70_000).toLong() else 0, Math.ceil(pct).toInt(), false, 300, screen, mode)
    }

    @Test fun steadyDrainGivesTheRightTime() {
        val e = BatteryMath.estimate(drain(60, 10.0), "GAME", true, 80)!!   // 80% at 10%/h = 8h
        assertTrue("$e", e.low in 420..480 && e.high in 480..540)
        val l = BatteryMath.estimate(drain(120, 10.0, counter = false), "GAME", true, 80)!!
        assertTrue("$l", 480 in l.low..l.high)
    }
    @Test fun saysNothingWithoutEnoughData() {
        assertNull(BatteryMath.estimate(drain(15, 30.0), "GAME", true, 80))
        assertNull(BatteryMath.estimate(drain(60, 1.0), "GAME", true, 80))
        assertNull(BatteryMath.estimate(drain(60, 10.0), "SAVER", true, 80))
        assertNull(BatteryMath.estimate(drain(60, 10.0), "GAME", false, 80))
        assertNull(BatteryMath.estimate(emptyList(), "GAME", true, 80))
    }
    @Test fun chargingInBetweenIsIgnored() {
        val a = drain(40, 10.0); val b = drain(40, 10.0, start = 95, t0 = 3000)
        val e = BatteryMath.estimate(a + b, "GAME", true, 80)!!
        assertTrue("$e", 480 in e.low..e.high && e.high < 560)
        assertNull(BatteryMath.estimate(drain(60, 10.0).map { it.copy(plugged = true) }, "GAME", true, 80))
    }
    @Test fun unevenUseWidensTheRange() {
        val a = drain(30, 8.0); val b = drain(30, 24.0, start = 86, t0 = 1860)
        val e = BatteryMath.estimate(a + b, "GAME", true, 80)!!
        assertTrue("$e", e.low <= 220 && e.high >= 550)
    }
    @Test fun sleepingGapsCount() {
        val s = (0..6).map { Sample(it * 3600L, ((90 - it) * 70_000).toLong(), 90 - it, false, 280, false, "CALLS") }
        val e = BatteryMath.estimate(s, "CALLS", false, 84)!!
        assertTrue("$e", 84 * 60 in e.low..e.high)
    }

    @Test fun hostileNamesCannotEscape() {
        assertNull(Archives.safe("../../evil")); assertNull(Archives.safe("a/../../b")); assertNull(Archives.safe("..\\evil"))
        assertEquals("etc/passwd", Archives.safe("/etc/passwd")); assertEquals("a/b.txt", Archives.safe("./a//b.txt")); assertEquals("C_/x", Archives.safe("C:\\x"))
    }
    @Test fun names() {
        assertEquals("photos", Archives.baseName("photos.tar.gz")); assertEquals("a", Archives.baseName("a.zip")); assertEquals("a", Archives.baseName("a.part01.rar"))
        assertEquals("a", Archives.baseName("a.7z.001")); assertEquals("a", Archives.baseName("a.r00")); assertEquals("my.file", Archives.baseName("my.file.rar")); assertEquals("notes.txt", Archives.baseName("notes.txt.gz"))
        assertTrue(Archives.handles("X.RAR")); assertTrue(Archives.handles("a.7z.003")); assertFalse(Archives.handles("a.apk")); assertFalse(Archives.handles("a.pdf"))
    }
    @Test fun missingPartIsNoticed() {
        val d = Files.createTempDirectory("p").toFile()
        listOf("a.part1.rar", "a.part2.rar", "a.part10.rar").forEach { d.resolve(it).writeText("") }
        assertThrows(java.io.IOException::class.java) { Archives.parts(d.resolve("a.part2.rar").path) }
        (3..9).forEach { d.resolve("a.part$it.rar").writeText("") }
        assertTrue(Archives.parts(d.resolve("a.part2.rar").path).let { it.size == 10 && it[9].endsWith("part10.rar") })
    }

    @Test fun modeTextCannotCarryCommands() {
        assertNull(Modes.parse("REFRESH=120;reboot")); assertNull(Modes.parse("PAUSE=a.b c")); assertNull(Modes.parse("NOPE=1")); assertNull(Modes.parse("BRIGHTNESS=0"))
        assertEquals(mapOf(Knob.REFRESH to "120"), Modes.parse("REFRESH=120"))
    }

    /** A pretend phone that keeps settings in a map. */
    private class Fake(val refuse: Set<String> = emptySet()) {
        val s = HashMap(mapOf("system screen_off_timeout" to "60000", "global wifi_on" to "1", "global low_power" to "0"))
        fun sh(c: Array<out String>): Pair<Int, String> {
            if (c[0] == "settings") { val k = "${c[2]} ${c[3]}"; return when (c[1]) {
                "get" -> 0 to (s[k] ?: "null"); "delete" -> { s.remove(k); 0 to "" }
                else -> { if (k !in refuse) s[k] = c[4]; 0 to "" } } }
            if (c.take(3) == listOf("cmd", "wifi", "set-wifi-enabled")) s["global wifi_on"] = if (c[3] == "enabled") "1" else "0"
            return 0 to ""
        }
    }
    private fun control(f: Fake) = Files.createTempDirectory("m").toFile().let { d -> { ModeControl(d, f::sh) } }

    @Test fun switchingModesThenNormalRestoresTheOriginals() {
        val f = Fake(); val before = HashMap(f.s); val c = control(f)
        c().apply("A", "TIMEOUT=15\nWIFI=0\nREFRESH=60"); assertEquals("15000", f.s["system screen_off_timeout"]); assertEquals("0", f.s["global wifi_on"])
        c().apply("B", "TIMEOUT=600"); assertEquals("1", f.s["global wifi_on"]); assertEquals("600000", f.s["system screen_off_timeout"]); assertEquals("B", c().current)
        val r = c().apply("", ""); assertEquals(before, HashMap(f.s)); assertEquals("", c().current); assertFalse(r, r.contains("\tno\t"))
    }
    @Test fun refusalIsReportedNotHidden() {
        val r = control(Fake(setOf("system screen_off_timeout")))().apply("A", "TIMEOUT=15")
        assertTrue(r, r.contains("\tno\t"))
    }
}
