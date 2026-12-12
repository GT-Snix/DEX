package app.dex.safety

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

/** Installed apps, refreshed on demand. Needs QUERY_ALL_PACKAGES to see everything. */
object Pkgs {
    @Volatile private var map: Map<String, PackageInfo> = emptyMap()
    @Volatile private var labels: Map<String, String> = emptyMap()
    private lateinit var pm: PackageManager

    /** False until the first refresh finishes; the guard treats every app folder as protected until then. */
    @Volatile var loaded = false; private set

    fun init(ctx: Context) {
        pm = ctx.packageManager
        Thread { refresh() }.start()
    }

    @Synchronized fun refresh() {
        val list = pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        map = list.associateBy { it.packageName }
        labels = list.associate { it.packageName to (it.applicationInfo?.loadLabel(pm)?.toString() ?: it.packageName) }
        loaded = true
    }

    fun installed(pkg: String) = pkg in map
    fun label(pkg: String) = labels[pkg]
    fun info(pkg: String) = map[pkg]
    fun all(): Collection<PackageInfo> = map.values
    fun labelsLower(): Set<String> = labels.values.mapTo(HashSet()) { norm(it) }

    fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    fun manager() = pm
}
