package app.dex.digix

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.provider.Settings
import io.github.muntashirakon.adb.android.AdbMdns
import kotlin.concurrent.thread

/**
 * Android only shows the pairing code while its Settings dialog is open, so DEX takes the code
 * from a notification you can type into without leaving Settings (Shizuku does the same).
 * Runs as a short foreground service so it isn't frozen while you're in Settings.
 */
class PairingService : Service() {
    companion object {
        private const val CHANNEL = "digix"
        private const val ID = 4711
        private const val ACTION_REPLY = "app.dex.digix.REPLY"
        private const val ACTION_STOP = "app.dex.digix.STOP"
        private const val KEY_CODE = "code"

        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, PairingService::class.java))

        fun developerSettings(): Intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Volatile private var port = -1
    @Volatile private var searching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Digix", NotificationManager.IMPORTANCE_HIGH))
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_REPLY -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString().orEmpty()
                show("Pairing…", "Checking the code with Android.", progress = true)
                thread { finishPairing(code) }
            }
            else -> {
                startForeground(ID, note("Waiting for the pairing code", "In Wireless debugging, tap \"Pair device with pairing code\". Then enter the code here.", progress = true),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
                if (!searching) thread { search() }
            }
        }
        return START_NOT_STICKY
    }

    private fun search() {
        searching = true
        val p = Wireless.findPort(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING, 150_000)
        searching = false
        if (p == null) { show("Didn't see a pairing code", "Open Wireless debugging and tap \"Pair device with pairing code\", then try again from DEX."); stopSelf(); return }
        port = p
        show("Enter the pairing code", "Type the 6-digit code shown in Settings.", reply = true)
    }

    private fun finishPairing(code: String) {
        try {
            Wireless.pair(this, port, code)
            show("Paired. Starting Digix…", "One moment.", progress = true)
            val out = Wireless.start(this)
            show("Digix is running", out.ifEmpty { "You can turn Wireless debugging off now." })
        } catch (e: Exception) {
            show("Couldn't finish", e.message ?: e.javaClass.simpleName, reply = port > 0)
            return
        }
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun show(title: String, text: String, progress: Boolean = false, reply: Boolean = false) =
        getSystemService(NotificationManager::class.java).notify(ID, note(title, text, progress, reply))

    private fun note(title: String, text: String, progress: Boolean = false, reply: Boolean = false): Notification {
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(false)
        if (progress) b.setProgress(0, 0, true)
        if (reply) {
            val pi = PendingIntent.getService(this, 1, Intent(this, PairingService::class.java).setAction(ACTION_REPLY),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val input = RemoteInput.Builder(KEY_CODE).setLabel("Pairing code").build()
            b.addAction(Notification.Action.Builder(null, "Enter code", pi).addRemoteInput(input).build())
        }
        val stop = PendingIntent.getService(this, 2, Intent(this, PairingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        b.addAction(Notification.Action.Builder(null, "Cancel", stop).build())
        return b.build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }
}
