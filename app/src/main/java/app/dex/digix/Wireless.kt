package app.dex.digix

import android.content.Context
import android.os.Build
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File
import java.net.NetworkInterface
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Starts Digix without a computer, through Android's Wireless debugging.
 * DEX acts as its own adb client: it pairs once with the code Android shows,
 * then connects to adbd on this phone and runs [Digix.startCommand].
 *
 * DEX only ever connects to 127.0.0.1. Ports found over mDNS are used only if they
 * were announced by one of this phone's own network addresses.
 */
object Wireless {
    private const val PREFS = "digix"

    fun paired(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).getBoolean("paired", false)
    private fun setPaired(ctx: Context, v: Boolean) = ctx.getSharedPreferences(PREFS, 0).edit().putBoolean("paired", v).apply()

    class NotPaired : Exception("DEX isn't paired with Wireless debugging yet")
    class NoWirelessDebugging : Exception("Wireless debugging is off, or Wi-Fi isn't connected")

    /** Waits up to [timeoutMs] for this phone to announce an adb service of [type]. Returns its port. */
    fun findPort(ctx: Context, type: String, timeoutMs: Long): Int? {
        val mine = NetworkInterface.getNetworkInterfaces().asSequence()
            .flatMap { it.inetAddresses.asSequence() }.map { it.hostAddress }.toSet()
        val port = AtomicInteger(-1)
        val latch = CountDownLatch(1)
        val mdns = AdbMdns(ctx, type) { host, p ->
            if (host != null && host.hostAddress in mine && p > 0) { port.set(p); latch.countDown() }
        }
        mdns.start()
        try { latch.await(timeoutMs, TimeUnit.MILLISECONDS) } finally { mdns.stop() }
        return port.get().takeIf { it > 0 }
    }

    /** Pairs with the code from Settings > Wireless debugging > Pair device with pairing code. */
    fun pair(ctx: Context, port: Int, code: String) {
        val ok = Keys.manager(ctx).pair("127.0.0.1", port, code.trim())
        if (!ok) throw IllegalStateException("Pairing was refused. Check the code and try again.")
        setPaired(ctx, true)
    }

    /** Connects to this phone's adbd and starts the Digix server. Returns what the start command printed. */
    fun start(ctx: Context): String {
        val port = findPort(ctx, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 5000) ?: throw NoWirelessDebugging()
        val m = Keys.manager(ctx)
        try {
            if (!m.connect("127.0.0.1", port)) throw IllegalStateException("adb refused the connection")
        } catch (e: AdbPairingRequiredException) {
            setPaired(ctx, false); throw NotPaired()
        }
        try {
            m.openStream("shell:" + Digix.startCommand).use { s ->
                return s.openInputStream().bufferedReader().readText().trim()
            }
        } finally {
            try { m.disconnect() } catch (_: Exception) {}
        }
    }
}

/** DEX's adb identity: an RSA key and a self-signed certificate, made once and kept in DEX's private storage. */
private class Keys private constructor(ctx: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val cert: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        setHostAddress("127.0.0.1")
        val keyFile = File(ctx.filesDir, "digix.key")
        val certFile = File(ctx.filesDir, "digix.crt")
        if (keyFile.exists() && certFile.exists()) {
            key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        } else {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            key = pair.private
            val name = X500Name("CN=DEX Digix")
            val from = Date(); val to = Date(from.time + 30L * 365 * 24 * 3600 * 1000)
            val info = X509CertInfo().apply {
                set("version", CertificateVersion(2))
                set("serialNumber", CertificateSerialNumber((System.nanoTime() and 0x7fffffff).toInt()))
                set("algorithmID", CertificateAlgorithmId(AlgorithmId.get("SHA512withRSA")))
                set("subject", CertificateSubjectName(name))
                set("key", CertificateX509Key(pair.public))
                set("validity", CertificateValidity(from, to))
                set("issuer", CertificateIssuerName(name))
                set("extensions", CertificateExtensions().apply {
                    set("SubjectKeyIdentifier", SubjectKeyIdentifierExtension(KeyIdentifier(pair.public).identifier))
                })
            }
            cert = X509CertImpl(info).apply { sign(key, "SHA512withRSA") }
            keyFile.writeBytes(key.encoded)
            certFile.writeBytes(cert.encoded)
        }
    }

    override fun getPrivateKey() = key
    override fun getCertificate() = cert
    override fun getDeviceName() = "DEX"

    companion object {
        @Volatile private var inst: Keys? = null
        fun manager(ctx: Context): Keys {
            // Pairing reads TLS keying material through Android's built-in Conscrypt, which Android marks as hidden.
            // Only that package is exempted.
            HiddenApiBypass.addHiddenApiExemptions("Lcom/android/org/conscrypt/")
            return inst ?: synchronized(this) { inst ?: Keys(ctx.applicationContext).also { inst = it } }
        }
    }
}
