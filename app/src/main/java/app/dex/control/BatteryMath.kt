package app.dex.control

/** Works out how long the battery lasts from what was measured, and says nothing when there isn't enough to go on. */
object BatteryMath {
    const val NORMAL = "NORMAL"
    data class Sample(val time: Long, val charge: Long, val level: Int, val plugged: Boolean, val temp: Int, val screen: Boolean, val mode: String)
    /** Time left in minutes, as a range, and how much measuring it rests on. */
    data class Estimate(val low: Int, val high: Int, val measuredMinutes: Int, val drained: Double)

    fun parse(text: String): List<Sample> = text.lineSequence().mapNotNull { l ->
        val p = l.split(','); if (p.size < 7) return@mapNotNull null
        Sample(p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toLongOrNull() ?: 0, p[2].toIntOrNull() ?: return@mapNotNull null, p[3] == "1", p[4].toIntOrNull() ?: 0, p[5] == "1", p[6])
    }.toList()

    private class Step(val secs: Long, val pct: Double)

    /**
     * Drain between neighbouring samples, in percent of a full battery. Pairs that cross charging, a mode change or
     * the screen switching are left out, because the drain can't be put down to one or the other.
     */
    private fun steps(s: List<Sample>, mode: String, screen: Boolean, full: Double?): List<Step> = s.zipWithNext().mapNotNull { (a, b) ->
        val secs = b.time - a.time
        if (a.plugged || b.plugged || a.mode != mode || b.mode != mode || a.screen != screen || b.screen != screen) return@mapNotNull null
        // With the screen on a long gap means DEX wasn't measuring. With it off, the phone was asleep, which is the point.
        if (secs <= 0 || secs > (if (screen) 300 else 12 * 3600)) return@mapNotNull null
        val pct = if (full != null) (a.charge - b.charge) * 100.0 / full else (a.level - b.level).toDouble()
        // Rising charge means it was plugged in between the two samples.
        if (b.level > a.level || pct < -1.0) null else Step(secs, pct)
    }

    /** The full-battery charge in µAh implied by the phone's own counter, or null when the counter isn't usable. */
    fun full(s: List<Sample>): Double? = s.filter { it.charge > 100_000 && it.level >= 20 }.map { it.charge * 100.0 / it.level }.sorted()
        .takeIf { it.size >= 5 && it.last() < it.first() * 1.6 }?.let { it[it.size / 2] }

    const val MIN_MINUTES = 20
    const val MIN_DRAIN = 2.0

    fun estimate(all: List<Sample>, mode: String, screen: Boolean, levelNow: Int): Estimate? {
        val st = steps(all, mode, screen, full(all))
        val secs = st.sumOf { it.secs }; val pct = st.sumOf { it.pct }
        if (secs < MIN_MINUTES * 60 || pct < MIN_DRAIN) return null
        fun mins(s: Long, p: Double) = levelNow / (p / s) / 60
        // Split the measurements into two halves of equal time. How much they disagree is the honest error bar.
        var t = 0L; val first = st.takeWhile { t += it.secs; t <= secs / 2 }; val second = st.drop(first.size)
        val points = listOf(first, second).mapNotNull { h -> val p = h.sumOf { it.pct }; val q = h.sumOf { it.secs }; if (p > 0.3 && q > 0) mins(q, p) else null } + mins(secs, pct)
        val mid = mins(secs, pct)
        // Even steady use never repeats exactly, so the range is never tighter than 10% either way.
        return Estimate(minOf(points.min(), mid * 0.9).toInt(), maxOf(points.max(), mid * 1.1).toInt(), (secs / 60).toInt(), pct)
    }

    fun span(min: Int) = when { min < 60 -> "$min min"; min < 48 * 60 -> "${min / 60}h ${(min % 60) / 10 * 10}m"; else -> "%.1f days".format(min / 1440.0) }
}
