package app.dex.control

/** Decides which apps DEX may stop, disable or remove. System apps are refused unless they are on a short list of known extras. */
object AppGuard {
    enum class Action {
        STOP, DISABLE, ENABLE, REMOVE, RESTORE, GRANT_USAGE;

        fun command(pkg: String): List<String> = when (this) {
            STOP -> listOf("am", "force-stop", "--user", "0", pkg)
            DISABLE -> listOf("pm", "disable-user", "--user", "0", pkg)
            ENABLE -> listOf("pm", "enable", "--user", "0", pkg)
            // -k keeps the app's data and the copy on the system partition, so RESTORE can bring it back.
            REMOVE -> listOf("pm", "uninstall", "-k", "--user", "0", pkg)
            RESTORE -> listOf("cmd", "package", "install-existing", "--user", "0", pkg)
            GRANT_USAGE -> listOf("appops", "set", pkg, "GET_USAGE_STATS", "allow")
        }
    }

    /** Preinstalled apps the phone runs fine without. The first group was removed from the POCO M7 Plus this was built on. */
    val extras: Map<String, String> = mapOf(
        "com.miui.msa.global" to "Shows ads in Xiaomi's apps",
        "com.miui.analytics" to "Xiaomi usage analytics",
        "com.facebook.appmanager" to "Installs and updates Facebook apps in the background",
        "com.facebook.services" to "Facebook background services",
        "com.facebook.system" to "Facebook app installer",
        "com.xiaomi.glgm" to "Xiaomi Games",
        "com.xiaomi.mipicks" to "GetApps, Xiaomi's app store",
        "com.mi.globalminusscreen" to "App vault, the page left of the home screen",
        "com.miui.player" to "Xiaomi Music",
        "com.miui.miservice" to "Services & feedback",
        "com.miui.yellowpage" to "Yellow pages",
        "com.mi.android.globalFileexplorer" to "Xiaomi File Manager. DEX opens and extracts files instead",
        "com.xiaomi.barrage" to "Floating notifications in games",
        "com.indus.appstore" to "Indus Appstore",
        "com.google.android.apps.subscriptions.red" to "Google One",
        "com.google.android.videos" to "Google TV",
        "com.google.android.apps.tachyon" to "Google Meet",
    )

    private val name = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    fun validName(pkg: String) = pkg.length < 256 && name.matches(pkg)

    /** Why [pkg] can't be touched, or null if it can. */
    fun refuse(pkg: String, system: Boolean): String? = when {
        pkg == "app.dex" -> "DEX won't act on itself"
        system && pkg !in extras -> "This is part of the system. Changing it could break the phone, so DEX leaves it alone."
        else -> null
    }
}
