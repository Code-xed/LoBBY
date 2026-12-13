package app.localbridge.shared.home

/**
 * Optional hardening for the browser/WebDAV endpoint.
 *
 * Defaults deliberately mirror the original LoBBY behaviour: local HTTP with
 * no sign-in. Native LoBBY transfers never use these settings; they always run
 * over the encrypted LAN protocol on the main receiver.
 */
data class WebdavSecuritySettings(
    val requireAuth: Boolean = false,
    val username: String = "",
    val password: String = "",
    val httpsEnabled: Boolean = false,
    val certificateLabel: String? = null,
    val certificatePassword: String = ""
) {
    /** True when the configured sign-in has both a username and a password. */
    val authConfigured: Boolean
        get() = !requireAuth || (username.isNotBlank() && password.isNotBlank())

    /** True when HTTPS can be attempted with the saved certificate. */
    val httpsConfigured: Boolean
        get() = !httpsEnabled || certificateLabel != null
}
