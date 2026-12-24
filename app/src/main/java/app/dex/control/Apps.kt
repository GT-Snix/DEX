package app.dex.control

import android.Manifest
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Process
import android.provider.Settings
import android.text.format.DateUtils
import app.dex.digix.Digix
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

enum class Level { FINE, NOTICE, CHECK }

/** Something worth knowing about an app. [level] CHECK means the user should look; it never means "this is malware". */
data class Flag(val level: Level, val title: String, val why: String)

data class AppRow(
    val pkg: String, val label: String, val system: Boolean, val enabled: Boolean,
    val code: Long, val data: Long, val cache: Long, val measured: Boolean,
    val installed: Long, val lastUsed: Long?, val netBytes: Long?,
    val source: String, val version: String, val targetSdk: Int, val granted: List<String>, val flags: List<Flag>,
) {
    val total get() = code + data
    val level get() = flags.maxOfOrNull { it.level } ?: Level.FINE
}

data class Access(val pkg: String, val what: String, val time: Long, val background: Boolean)

object Apps {
    @Volatile var last: List<AppRow>? = null; private set
    /** When usage access was missing at scan time, sizes and last-used dates are incomplete. */
    @Volatile var hadUsage = false; private set

    fun usageAllowed(ctx: Context) = ctx.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED

    private const val DAY = DateUtils.DAY_IN_MILLIS
    const val UNUSED_DAYS = 60

    fun unused(a: AppRow): Boolean {
        if (a.system || !hadUsage || a.pkg == "app.dex") return false
        return System.currentTimeMillis() - maxOf(a.lastUsed ?: 0, a.installed) > UNUSED_DAYS * DAY
    }

    @Synchronized fun scan(ctx: Context, progress: (Float) -> Unit): List<AppRow> {
        val pm = ctx.packageManager
        val usage = usageAllowed(ctx)
        val now = System.currentTimeMillis()
        val used = if (usage) lastUsed(ctx, now) else emptyMap()
        val net = if (usage) network(ctx, now) else null
        val special = Special(ctx)
        val list = pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            .filter { it.applicationInfo != null }
        val shareUid = list.groupingBy { it.applicationInfo!!.uid }.eachCount()
        val stats = ctx.getSystemService(StorageStatsManager::class.java)
        val rows = list.mapIndexed { i, p ->
            if (i % 8 == 0) progress(i.toFloat() / list.size)
            val ai = p.applicationInfo!!
            val s = if (usage) try { stats.queryStatsForPackage(ai.storageUuid, p.packageName, Process.myUserHandle()) } catch (_: Exception) { null } else null
            val system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            val source = source(pm, p.packageName, system)
            AppRow(
                p.packageName, ai.loadLabel(pm).toString(), system, ai.enabled,
                s?.appBytes ?: apkSize(ai), s?.dataBytes ?: 0, s?.cacheBytes ?: 0, s != null,
                p.firstInstallTime, used[p.packageName],
                // Android counts data per user id. When several packages share one, the figure can't be pinned on any of them.
                if (shareUid[ai.uid] == 1) net?.let { it[ai.uid] ?: 0 } else null,
                source.first, p.versionName ?: "?", ai.targetSdkVersion, granted(p), flags(pm, p, system, source.second, special),
            )
        }
        hadUsage = usage
        last = rows
        return rows
    }

    private fun apkSize(ai: ApplicationInfo) =
        (listOfNotNull(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList())).sumOf { File(it).length() }

    private fun lastUsed(ctx: Context, now: Long): Map<String, Long> {
        val m = HashMap<String, Long>()
        val us = ctx.getSystemService(UsageStatsManager::class.java)
        for (kind in listOf(UsageStatsManager.INTERVAL_YEARLY, UsageStatsManager.INTERVAL_MONTHLY, UsageStatsManager.INTERVAL_DAILY))
            us.queryUsageStats(kind, now - 730 * DAY, now)?.forEach { s ->
                // lastTimeUsed is near 1970 for apps that only ever ran in the background.
                if (s.lastTimeUsed > 365 * DAY) m.merge(s.packageName, s.lastTimeUsed, ::maxOf)
            }
        return m
    }

    /** Bytes sent and received per app over the last 30 days, Wi-Fi and mobile together. */
    private fun network(ctx: Context, now: Long): Map<Int, Long>? {
        val nm = ctx.getSystemService(NetworkStatsManager::class.java)
        val m = HashMap<Int, Long>()
        var worked = false
        @Suppress("DEPRECATION")
        for (type in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) try {
            nm.querySummary(type, null, now - 30 * DAY, now)?.use { s ->
                worked = true
                val b = NetworkStats.Bucket()
                while (s.hasNextBucket()) { s.getNextBucket(b); m.merge(b.uid, b.rxBytes + b.txBytes, Long::plus) }
            }
        } catch (_: Exception) {}
        return m.takeIf { worked }
    }

    private val stores = mapOf(
        "com.android.vending" to "Google Play", "com.xiaomi.mipicks" to "GetApps", "com.xiaomi.market" to "Xiaomi store",
        "org.fdroid.fdroid" to "F-Droid", "com.indus.appstore" to "Indus Appstore", "com.amazon.venezia" to "Amazon Appstore",
        "com.sec.android.app.samsungapps" to "Galaxy Store", "com.aurora.store" to "Aurora Store",
    )

    /** Where the app came from, and whether that was outside an app store. */
    private fun source(pm: PackageManager, pkg: String, system: Boolean): Pair<String, Boolean> {
        val by = try { pm.getInstallSourceInfo(pkg).installingPackageName } catch (_: Exception) { null }
        return when {
            by in stores -> stores[by]!! to false
            system -> "Came with the phone" to false
            by == null -> "Unknown (adb or an APK file)" to true
            else -> "APK file, through ${try { pm.getApplicationInfo(by, 0).loadLabel(pm) } catch (_: Exception) { by }}" to true
        }
    }

    private val shown = mapOf(
        Manifest.permission.CAMERA to "Camera", Manifest.permission.RECORD_AUDIO to "Microphone",
        Manifest.permission.ACCESS_FINE_LOCATION to "Precise location", Manifest.permission.ACCESS_COARSE_LOCATION to "Approximate location",
        Manifest.permission.ACCESS_BACKGROUND_LOCATION to "Location in the background",
        Manifest.permission.READ_SMS to "Read SMS", Manifest.permission.RECEIVE_SMS to "Receive SMS", Manifest.permission.SEND_SMS to "Send SMS",
        Manifest.permission.READ_CONTACTS to "Contacts", Manifest.permission.READ_CALL_LOG to "Call log",
        Manifest.permission.CALL_PHONE to "Make calls", Manifest.permission.READ_PHONE_STATE to "Phone state",
        Manifest.permission.READ_CALENDAR to "Calendar", Manifest.permission.READ_MEDIA_IMAGES to "Photos",
        Manifest.permission.READ_MEDIA_VIDEO to "Videos", Manifest.permission.READ_MEDIA_AUDIO to "Audio files",
        Manifest.permission.BODY_SENSORS to "Body sensors",
    )

    private fun held(p: PackageInfo): Set<String> {
        val f = p.requestedPermissionsFlags ?: return emptySet()
        return p.requestedPermissions?.filterIndexed { i, _ -> f[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }?.toSet() ?: emptySet()
    }
    private fun granted(p: PackageInfo): List<String> { val h = held(p); return shown.filterKeys { it in h }.values.toList() }

    /** Powers that are switched on in Settings rather than asked for in a popup. */
    private class Special(private val ctx: Context) {
        private fun list(key: String) = (try { Settings.Secure.getString(ctx.contentResolver, key) } catch (_: Exception) { null })
            ?.split(':')?.mapNotNull { ComponentName.unflattenFromString(it)?.packageName }?.toSet() ?: emptySet()
        val accessibility = list("enabled_accessibility_services")
        val notifications = list("enabled_notification_listeners")
        val admins = try { ctx.getSystemService(DevicePolicyManager::class.java).activeAdmins?.map { it.packageName }?.toSet() } catch (_: Exception) { null } ?: emptySet()
        private val ops = ctx.getSystemService(AppOpsManager::class.java)
        fun allowed(op: String, p: PackageInfo) = try {
            ops.unsafeCheckOpNoThrow(op, p.applicationInfo!!.uid, p.packageName) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) { false }
        val launchable = ctx.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())).map { it.activityInfo.packageName }.toSet()
    }

    private fun flags(pm: PackageManager, p: PackageInfo, system: Boolean, sideloaded: Boolean, s: Special): List<Flag> {
        val pkg = p.packageName
        AppGuard.extras[pkg]?.let { return listOf(Flag(Level.NOTICE, "Preinstalled extra", "$it. The phone works without it.")) }
        if (system || pkg == "app.dex") return emptyList()
        val h = held(p)
        val out = mutableListOf<Flag>()
        // From a store, a strong power is worth knowing about. From an unknown APK it is how phone malware usually works.
        val strong = if (sideloaded) Level.CHECK else Level.NOTICE
        if (pkg in s.accessibility) out += Flag(strong, "Can read and control the screen", "Its accessibility service is on. It can see what you type and tap for you.")
        if (pkg in s.admins) out += Flag(strong, "Device admin", "It can lock the phone or resist being uninstalled.")
        if (pkg in s.notifications) out += Flag(Level.NOTICE, "Reads your notifications", "That includes message previews and one-time codes.")
        val sms = Manifest.permission.READ_SMS in h || Manifest.permission.RECEIVE_SMS in h
        if (sms) out += Flag(strong, "Reads your SMS", "SMS often carries bank and login codes.")
        if (Manifest.permission.ACCESS_BACKGROUND_LOCATION in h) out += Flag(Level.NOTICE, "Location all the time", "It can check where you are while you're not using it.")
        if (Manifest.permission.SYSTEM_ALERT_WINDOW in (p.requestedPermissions?.toSet() ?: emptySet()) && s.allowed(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, p))
            out += Flag(Level.NOTICE, "Draws over other apps", "Useful for bubbles, but also how fake login screens work.")
        if (Manifest.permission.REQUEST_INSTALL_PACKAGES in (p.requestedPermissions?.toSet() ?: emptySet()) && s.allowed("android:request_install_packages", p))
            out += Flag(Level.NOTICE, "Can install other apps", "You allowed it to open APK installs.")
        if (pkg !in s.launchable) out += Flag(if (sideloaded) Level.CHECK else Level.NOTICE, "No icon in the launcher", "You'd only find it here or in Settings. Normal for plug-ins and keyboards, odd for anything else.")
        val ai = p.applicationInfo!!
        if (ai.targetSdkVersion < 29) out += Flag(Level.NOTICE, "Built for old Android", "It targets API ${ai.targetSdkVersion}, so newer privacy limits don't fully apply to it.")
        if (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) out += Flag(Level.NOTICE, "Debug build", "Not a finished release. Fine if you made it yourself.")
        if (sideloaded) out += Flag(Level.NOTICE, "Not from an app store", "Nobody checked it for you. Fine if you know where it came from.")
        return out.sortedByDescending { it.level }
    }

    /** Preinstalled extras that were removed and can still be brought back. */
    fun removed(ctx: Context): List<Pair<String, String>> = AppGuard.extras.mapNotNull { (pkg, about) ->
        val ai = try { ctx.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong())) }
            catch (_: Exception) { return@mapNotNull null }
        if (ai.flags and ApplicationInfo.FLAG_INSTALLED != 0) null else pkg to about
    }

    // --- who used the camera, microphone and location ---

    private val opHead = Regex("^\\s+(CAMERA|RECORD_AUDIO|FINE_LOCATION|COARSE_LOCATION) \\(")
    private val pkgHead = Regex("^\\s+Package (\\S+):")
    private val access = Regex("Access: \\[([^]]*)] (\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d)")
    private val opNames = mapOf("CAMERA" to "Camera", "RECORD_AUDIO" to "Microphone", "FINE_LOCATION" to "Location", "COARSE_LOCATION" to "Location")

    fun parseAccess(text: String): List<Access> {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        var pkg: String? = null; var op: String? = null
        val found = HashMap<Pair<String, String>, Access>()
        for (line in text.lineSequence()) {
            pkgHead.find(line)?.let { pkg = it.groupValues[1]; op = null }
            opHead.find(line)?.let { op = it.groupValues[1] }
            val a = access.find(line) ?: continue
            val p = pkg ?: continue; val what = opNames[op ?: continue] ?: continue
            val t = try { fmt.parse(a.groupValues[2])?.time } catch (_: Exception) { null } ?: continue
            // The first part is the app's state at the time: top/fg are on screen, bg/cch are not.
            val bg = a.groupValues[1].substringBefore('-').let { it == "bg" || it == "cch" }
            val old = found[p to what]
            if (old == null || t > old.time) found[p to what] = Access(p, what, t, bg)
        }
        return found.values.sortedByDescending { it.time }
    }

    fun accesses(): List<Access>? = Digix.report(Report.PRIVACY)?.let(::parseAccess)
}
