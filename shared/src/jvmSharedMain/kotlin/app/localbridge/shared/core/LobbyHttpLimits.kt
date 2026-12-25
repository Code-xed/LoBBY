package app.localbridge.shared.core

/** Shared bounds for inbound LAN HTTP request bodies. */
object LobbyHttpLimits {
    const val MAX_JSON_BODY_BYTES: Long = 512L * 1024L
    const val MAX_BROWSER_UPLOAD_BYTES: Long = 4L * 1024L * 1024L * 1024L
}
