package app.localbridge.shared.core

/**
 * Route patterns matched by every LoBBY receiver before dispatch.
 *
 * Shared so Android and desktop parse the same transfer and benchmark URLs,
 * including the same id character classes and capture groups.
 */
object LobbyRoutes {
    private const val ROOT = LobbyApi.ROOT

    val TRANSFER_CHUNK = Regex("^$ROOT/transfers/([A-Za-z0-9_-]+)/files/(\\d+)/chunks/(\\d+)$")
    val BENCHMARK_CHUNK = Regex("^$ROOT/benchmark/([A-Fa-f0-9]{32})/(\\d+)/(\\d+)/(\\d+)/(\\d+)$")
    val BENCHMARK_CLEANUP = Regex("^$ROOT/benchmark/([A-Fa-f0-9]{32})$")
    val TRANSFER_ID = Regex("^[A-Za-z0-9_-]{16,80}$")
}
