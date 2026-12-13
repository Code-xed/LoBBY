package app.localbridge.shared.core

/**
 * Port policy shared by the Android and desktop receivers.
 *
 * LoBBY historically advertised a hard-coded port. When another process (or a
 * stale receiver from a previous install) already held that port the server
 * could not bind while discovery kept advertising it, which made sending,
 * receiving and pairing appear to stall. Receivers now bind the first free
 * candidate and advertise the port they actually own.
 */
object LobbyPorts {
    /** Preferred receiving port. Only a hint; the bound port is authoritative. */
    const val DEFAULT = 8765

    /** Preferred port for the optional TLS WebDAV listener. */
    const val WEBDAV_TLS_DEFAULT = 8766

    /** How many consecutive ports to try before handing out an OS-chosen port. */
    const val FALLBACK_COUNT = 10

    /** Ports to try, starting at [preferred]. Never returns reserved port 0. */
    fun candidates(preferred: Int = DEFAULT): List<Int> {
        val start = preferred.coerceIn(1, 65535 - (FALLBACK_COUNT - 1))
        return (start until start + FALLBACK_COUNT).toList()
    }

    /**
     * Candidate list with port 0 appended. Binding port 0 lets the OS choose a
     * free port, so a receiver can always start.
     */
    fun withEphemeral(preferred: Int = DEFAULT): List<Int> = candidates(preferred) + 0

    /** Browser/WebDAV base URL for a host that is listening on [port]. */
    fun webdavUrl(host: String, port: Int, secure: Boolean): String {
        val formatted = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        return "${if (secure) "https" else "http"}://$formatted:$port"
    }
}
