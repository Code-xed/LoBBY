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

    /**
     * Offset between per-profile preferred ports. The free port between slots
     * lets a profile's TLS WebDAV listener stay close to its native listener.
     */
    const val PROFILE_PORT_STRIDE = 2

    /** Highest profile slot whose preferred port still fits inside the default candidate range. */
    const val MAX_PROFILE_SLOT = (FALLBACK_COUNT - 1) / PROFILE_PORT_STRIDE

    /**
     * Maps an Android user id to a compact profile slot. The owner profile (0)
     * keeps the default port; secondary users/work profiles start on distinct
     * ports so two LoBBY instances in different profiles never advertise the
     * same address:port.
     */
    fun profileSlotForUserId(userId: Int): Int = when {
        userId <= 0 -> 0
        userId < 10 -> userId.coerceAtMost(MAX_PROFILE_SLOT)
        else -> 1 + ((userId - 10) % MAX_PROFILE_SLOT)
    }

    /** Preferred port for a profile slot; the owner profile stays on [DEFAULT]. */
    fun preferredForProfile(profileSlot: Int): Int {
        val slot = profileSlot.coerceIn(0, MAX_PROFILE_SLOT)
        return DEFAULT + slot * PROFILE_PORT_STRIDE
    }

    /** Ports to try, starting at [preferred]. Never returns reserved port 0. */
    fun candidates(preferred: Int = DEFAULT): List<Int> {
        val start = preferred.coerceIn(1, 65535 - (FALLBACK_COUNT - 1))
        return (start until start + FALLBACK_COUNT).toList()
    }

    /**
     * Every native receiver port a LoBBY profile on this device could bind.
     * Used for same-device discovery between separate Android profiles.
     */
    fun localDiscoveryCandidates(): List<Int> = buildSet {
        for (slot in 0..MAX_PROFILE_SLOT) {
            addAll(candidates(preferredForProfile(slot)))
        }
    }.sorted()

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
