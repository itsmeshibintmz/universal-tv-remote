package dev.shibin.remote

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.*
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Date
import javax.net.ssl.*
import javax.security.auth.x500.X500Principal

private const val ALIAS = "remote-identity"

private class ClientIdentity : X509ExtendedKeyManager() {
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    init {
        if (!store.containsAlias(ALIAS)) {
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                // Conscrypt performs RSA-PSS encoding before invoking the Keystore signing operation.
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setSignaturePaddings("PKCS1", "PSS")
                .setDigests(KeyProperties.DIGEST_NONE, "SHA-256", "SHA-384", "SHA-512")
                .setCertificateSubject(X500Principal("CN=Universal TV Remote"))
                .setCertificateNotAfter(Date(System.currentTimeMillis() + 20L * 365 * 86400000))
                .build()
            KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").apply {
                initialize(spec)
                generateKeyPair()
            }
        }
    }
    val certificate = store.getCertificate(ALIAS) as X509Certificate
    override fun getPrivateKey(alias: String) = store.getKey(ALIAS, null) as PrivateKey
    override fun getCertificateChain(alias: String) = arrayOf(certificate)
    override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
    override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
    override fun getServerAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
    override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
}

private val identity by lazy { ClientIdentity() }

private fun fingerprint(cert: X509Certificate) = Base64.encodeToString(
    MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded), Base64.NO_WRAP
)

private class TvTrust(private val expected: String?) : X509TrustManager {
    override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        throw CertificateException("Client authentication unavailable")
    }
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val leaf = chain.firstOrNull() ?: throw CertificateException("Missing identity")
        // Only pairing can bootstrap trust via the on-screen code.
        if (leaf.publicKey !is RSAPublicKey || (expected != null && fingerprint(leaf) != expected)) {
            throw CertificateException("TV identity changed")
        }
    }
}

internal class Connection : Closeable {
    private val socket = Socket()
    private lateinit var server: X509Certificate
    val pin get() = fingerprint(server)
    fun proof(code: String) = pairingProof(identity.certificate.publicKey as RSAPublicKey,
        server.publicKey as RSAPublicKey, code)

    fun connect(ip: String, savedPin: String?): Wire {
        val port = if (savedPin == null) 6467 else 6466
        val context = SSLContext.getInstance("TLS")
        context.init(arrayOf(identity), arrayOf(TvTrust(savedPin)), null)
        socket.connect(InetSocketAddress(ip, port), 5000)
        socket.tcpNoDelay = true
        val tls = context.socketFactory.createSocket(socket, ip, port, true) as SSLSocket
        tls.soTimeout = 15000
        tls.startHandshake()
        server = tls.session.peerCertificates.first() as X509Certificate
        return Wire(tls.inputStream, tls.outputStream)
    }

    override fun close() = socket.close()
}
