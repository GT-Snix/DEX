package app.dex.shell

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.compose.runtime.mutableStateOf
import app.dex.BuildConfig
import app.dex.fs.Backend
import app.dex.fs.Node
import rikka.shizuku.Shizuku

/** Connection to Shizuku and to DEX's shell-side [FileService]. */
object Shell {
    enum class State { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, CONNECTING, READY }

    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

    val state = mutableStateOf(State.NOT_RUNNING)
    @Volatile private var svc: IFileService? = null
    val ready get() = svc != null
    private lateinit var app: Context

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, FileService::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                svc = IFileService.Stub.asInterface(binder)
                state.value = State.READY
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            svc = null
            refresh()
        }
    }

    fun init(ctx: Context) {
        app = ctx.applicationContext
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener { svc = null; refresh() }
        Shizuku.addRequestPermissionResultListener { _, result ->
            if (result == PackageManager.PERMISSION_GRANTED) refresh() else state.value = State.NO_PERMISSION
        }
        refresh()
    }

    fun refresh() {
        if (!::app.isInitialized) return
        val installed = try { app.packageManager.getPackageInfo(SHIZUKU_PKG, 0); true } catch (_: Exception) { false }
        state.value = when {
            svc != null -> State.READY
            !installed -> State.NOT_INSTALLED
            !Shizuku.pingBinder() -> State.NOT_RUNNING
            Shizuku.isPreV11() -> State.NOT_RUNNING
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> State.NO_PERMISSION
            else -> { bind(); State.CONNECTING }
        }
    }

    private fun bind() = try { Shizuku.bindUserService(args, conn) } catch (_: Exception) { state.value = State.NOT_RUNNING }

    fun requestPermission() = try { Shizuku.requestPermission(7) } catch (_: Exception) { refresh() }

    fun backend(): Backend? = svc?.let(::ShellBackend)

    fun diskStats(): String? = try { svc?.diskStats() } catch (_: Exception) { null }
    fun trimCaches(): Boolean = try { svc?.trimCaches() == true } catch (_: Exception) { false }
}

private class ShellBackend(private val s: IFileService) : Backend {
    override fun list(path: String): List<Node> = s.list(path).mapNotNull { line ->
        val p = line.split('\t', limit = 4)
        if (p.size < 4) null else Node("$path/${p[3]}", p[3], p[0] == "d", p[1].toLong(), p[2].toLong())
    }
    override fun count(path: String) = s.count(path)
    override fun size(path: String) = s.size(path)
    override fun exists(path: String) = s.exists(path)
    override fun mkdir(path: String) = s.mkdir(path)
    override fun rename(from: String, to: String) = s.rename(from, to)
    override fun deleteTree(path: String) = s.deleteTree(path)
    override fun copy(from: String, to: String) = s.copy(from, to)
}
