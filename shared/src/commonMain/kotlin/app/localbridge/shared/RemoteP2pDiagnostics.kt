package app.localbridge.shared

/**
 * Result of a local, relay-free direct P2P self-test.
 *
 * This contract is platform-neutral so iOS targets still compile; native
 * providers for Android and desktop live outside `commonMain`.
 */
data class RemoteP2pSelfTestResult(
    val success: Boolean,
    val summary: String,
    val steps: List<String>
)

/**
 * Platform-neutral diagnostics facade for the experimental relay-free P2P
 * transport. Implementations must be safe to call from the UI coroutine.
 */
interface RemoteP2pDiagnosticsProvider {
    /** False when the native provider is not bundled in this build. */
    val available: Boolean

    /**
     * Binds two local nodes on `127.0.0.1`, trusts them mutually, verifies a
     * direct path, exchanges an authenticated ping, and closes everything.
     * Discovery and external network access must stay disabled.
     *
     * [onStep] is invoked as each diagnostic step completes so the UI can
     * stream progress; the returned result contains the complete step list.
     */
    suspend fun runDirectLoopbackSelfTest(
        onStep: (String) -> Unit
    ): RemoteP2pSelfTestResult
}

/** Default provider for builds where the experimental remote P2P feature is not enabled. */
object UnavailableRemoteP2pDiagnosticsProvider : RemoteP2pDiagnosticsProvider {
    override val available: Boolean = false

    override suspend fun runDirectLoopbackSelfTest(
        onStep: (String) -> Unit
    ): RemoteP2pSelfTestResult = RemoteP2pSelfTestResult(
        success = false,
        summary = "Remote P2P is not enabled in this build",
        steps = emptyList()
    )
}
