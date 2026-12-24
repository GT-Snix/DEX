package app.dex.control

/** One thing a mode can change. [pattern] is every value DEX's helper will accept for it. */
enum class Knob(val title: String, val pattern: Regex) {
    REFRESH("Screen refresh rate", Regex("\\d{2,3}")),
    BRIGHTNESS("Brightness", Regex("[1-9]\\d?|100")),
    TIMEOUT("Screen turns off after", Regex("\\d{2,4}")),
    SAVER("Android battery saver", Regex("[01]")),
    BG_DATA("Background data", Regex("[01]")),
    DATA("Mobile data", Regex("[01]")),
    WIFI("Wi-Fi", Regex("[01]")),
    BLUETOOTH("Bluetooth", Regex("[01]")),
    LOCATION("Location", Regex("[01]")),
    GAMES("Games", Regex("(performance|fps\\d{2,3})\\|[A-Za-z0-9_.,]+")),
    CLOSE("Close background apps", Regex("1")),
    PAUSE("Pause your apps", Regex("[A-Za-z0-9_.,]+"));
}

data class Mode(val id: String, val title: String, val about: String, val knobs: Map<Knob, String>) {
    val spec get() = knobs.entries.joinToString("\n") { "${it.key.name}=${it.value}" }
}

/** What really happened to one setting, after reading it back from Android. */
data class Outcome(val knob: String, val ok: Boolean, val note: String)

object Modes {
    fun parse(spec: String): Map<Knob, String>? {
        val out = LinkedHashMap<Knob, String>()
        for (line in spec.lines().filter { it.isNotBlank() }) {
            val k = Knob.entries.firstOrNull { it.name == line.substringBefore('=') } ?: return null
            val v = line.substringAfter('=', ""); if (!k.pattern.matches(v)) return null
            out[k] = v
        }
        return out
    }

    /** [rates] are the refresh rates this screen reports. [games] and [pausable] are package names. */
    fun presets(rates: List<Int>, games: List<String>, pausable: List<String>): List<Mode> {
        val low = rates.filter { it >= 60 }.minOrNull()?.toString(); val high = rates.maxOrNull()?.toString()
        fun build(vararg p: Pair<Knob, String?>) = p.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
        return listOf(
            Mode("CALLS", "Calls only", "The bare minimum. Phone calls and SMS keep working. Your own apps are paused, and Wi-Fi, mobile data, Bluetooth and location go off.",
                build(Knob.PAUSE to pausable.joinToString(",").ifEmpty { null }, Knob.SAVER to "1", Knob.BG_DATA to "0", Knob.DATA to "0", Knob.WIFI to "0", Knob.BLUETOOTH to "0",
                    Knob.LOCATION to "0", Knob.REFRESH to low, Knob.BRIGHTNESS to "20", Knob.TIMEOUT to "15")),
            Mode("SAVER", "Battery saver", "Everything still works, but apps wait their turn. The screen runs at its lowest smooth rate and background data is off.",
                build(Knob.SAVER to "1", Knob.BG_DATA to "0", Knob.REFRESH to low, Knob.TIMEOUT to "30")),
            Mode("FAST", "Performance", "Removes the limits Android sets to save power, and runs the screen at its fastest. It can't overclock the chip; no app can without root.",
                build(Knob.SAVER to "0", Knob.BG_DATA to "1", Knob.REFRESH to high)),
            Mode("GAME", "Game", "Fastest screen, background apps closed, and Android's performance mode for games that support it.",
                build(Knob.CLOSE to "1", Knob.SAVER to "0", Knob.REFRESH to high, Knob.TIMEOUT to "600",
                    Knob.GAMES to if (games.isEmpty()) null else "performance|${games.joinToString(",")}")),
        )
    }
}
