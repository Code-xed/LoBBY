package app.localbridge.server

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * Optional HTTP Basic authentication for the browser/WebDAV endpoint.
 *
 * Native LoBBY transfers are authenticated by the encrypted LAN protocol and
 * are not affected by this class.
 */
class WebdavAuth(private val username: String, private val password: String) {
    fun allows(authorizationHeader: String?): Boolean {
        val header = authorizationHeader?.trim().orEmpty()
        if (!header.startsWith("Basic ", ignoreCase = true)) return false
        val decoded = runCatching {
            String(Base64.decode(header.substring(6).trim(), Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: return false
        val separator = decoded.indexOf(':')
        if (separator < 0) return false
        val suppliedUser = decoded.substring(0, separator)
        val suppliedPassword = decoded.substring(separator + 1)
        val userMatches = MessageDigest.isEqual(
            suppliedUser.toByteArray(Charsets.UTF_8),
            username.toByteArray(Charsets.UTF_8)
        )
        val passwordMatches = MessageDigest.isEqual(
            suppliedPassword.toByteArray(Charsets.UTF_8),
            password.toByteArray(Charsets.UTF_8)
        )
        return userMatches && passwordMatches
    }
}

/** Loads a user-supplied PKCS#12 key store for the optional HTTPS listener. */
object WebdavTls {
    fun load(context: Context, uriString: String, password: String): SSLContext {
        val uri = Uri.parse(uriString)
        val keyStore = KeyStore.getInstance("PKCS12")
        val stream = context.contentResolver.openInputStream(uri)
            ?: error("Certificate could not be opened")
        stream.use { keyStore.load(it, password.toCharArray()) }
        val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        keyManagers.init(keyStore, password.toCharArray())
        return SSLContext.getInstance("TLS").apply {
            init(keyManagers.keyManagers, null, null)
        }
    }
}
