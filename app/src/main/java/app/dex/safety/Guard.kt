package app.dex.safety

import app.dex.fs.Fs

/**
 * Decides whether a delete, move or rename is allowed.
 * BLOCKED items are never touched, whatever the user taps. CAREFUL items need an explicit second confirmation.
 */
object Guard {
    enum class Level { OK, CAREFUL, BLOCKED }
    data class Verdict(val level: Level, val reason: String = "")

    /** Folders Android and other apps expect to exist. Their contents can go; the folders themselves stay. */
    val standard = setOf(
        "Android", "DCIM", "Download", "Documents", "Pictures", "Movies", "Music", "Alarms",
        "Notifications", "Podcasts", "Ringtones", "Recordings", "Audiobooks",
    )

    private val careful = mapOf(
        "DCIM/Camera" to "Your camera photos and videos.",
        "DCIM/Screenshots" to "Your screenshots.",
        "Pictures/Screenshots" to "Your screenshots.",
        "Android/media/com.whatsapp" to "WhatsApp media: photos, voice notes and documents from chats.",
        "Documents" to "Your documents.",
    )

    fun check(path: String): Verdict {
        val root = Fs.root
        if (path == root || !path.startsWith("$root/")) {
            // Other volumes (SD cards) get the same top-level protection.
            if (path.trimEnd('/').count { it == '/' } <= 2) return Verdict(Level.BLOCKED, "This is the top of a storage volume.")
            return Verdict(Level.OK)
        }
        val rel = path.removePrefix("$root/")
        val parts = rel.split('/')

        if (parts[0] == ".dex-trash") return Verdict(Level.BLOCKED, "This is DEX's trash. Manage it from Trash.")
        if (parts.size == 1 && parts[0] in standard)
            return Verdict(Level.BLOCKED, "Android and other apps expect \"${parts[0]}\" to exist. You can delete what's inside it.")

        if (parts[0] == "Android") {
            if (parts.size == 2) return Verdict(Level.BLOCKED, "Android/${parts[1]} is managed by the system.")
            if (parts.size >= 3 && parts[1] in setOf("data", "obb", "media")) {
                val pkg = parts[2]
                if (!Pkgs.loaded) return Verdict(Level.BLOCKED, "DEX is still reading the list of installed apps. Try again in a moment.")
                val label = Pkgs.label(pkg) ?: pkg
                if (Pkgs.installed(pkg)) {
                    if (parts.size == 3) return Verdict(
                        Level.BLOCKED,
                        "$label is installed and keeps its files here. Deleting the folder can break it or lose its data. Clear its cache from Cleaner, or uninstall the app.",
                    )
                    if (parts.size >= 4 && parts[3] == "cache") return Verdict(Level.OK)
                    return Verdict(Level.CAREFUL, "This belongs to $label, which is installed. The app may lose data or stop working.")
                }
                return Verdict(Level.OK) // leftover from an app that is gone
            }
        }

        careful.entries.firstOrNull { rel == it.key || rel.startsWith(it.key + "/") }?.let {
            return Verdict(Level.CAREFUL, it.value)
        }
        return Verdict(Level.OK)
    }

    fun worst(paths: Collection<String>): Level = paths.maxOfOrNull { check(it).level } ?: Level.OK
}
