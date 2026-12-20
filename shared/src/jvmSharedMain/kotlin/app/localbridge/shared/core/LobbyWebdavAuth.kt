package app.localbridge.shared.core

import java.security.MessageDigest
import java.util.Base64

/**
 * HTTP Basic authentication shared by the Android and desktop WebDAV/browser
 * endpoints. Credential comparison is constant-time for equal-length inputs.
 */
object LobbyWebdavAuth {
    fun allowsBasic(header: String?, username: String, password: String): Boolean {
        val raw = header?.trim().orEmpty()
        if (!raw.startsWith("Basic ", ignoreCase = true)) return false
        val decoded = runCatching {
            String(Base64.getDecoder().decode(raw.substring(6).trim()), Charsets.UTF_8)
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
