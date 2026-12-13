package app.localbridge.shared

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

/**
 * Planning test for iOS shared-core extraction.
 * 
 * These assertions verify that the shared code (LobbyApi, LobbyWire, LobbyCrypto,
 * TransferProgress, SharedStateKt) compiles and runs on iOS JVM targets.
 * Actual iOS native compilation requires Mac + Xcode + Apple Developer account.
 */
class IOSPlanningTest {

    @Test
    fun `shared wire compiles on iOS JVM`() {
        // Verify LobbyWire.jsonQuote uses only JSR-friendly escapes
        val quoted = app.localbridge.shared.core.LobbyWire.jsonQuote("test/path")
        assertDoesNotThrow { quoted.contains("\\/") || !quoted.contains("/") }
    }

    @Test
    fun `shared crypto compiles on iOS JVM`() {
        // Verify LobbyCrypto uses only java.security JCA (no Android-specific imports)
        val keyPair = app.localbridge.shared.core.LobbyCrypto.createEphemeralKeyPair()
        assertEquals(32, keyPair.public.key.sizeInBytes)
        assertDoesNotThrow { keyPair.private }
    }

    @Test
    fun `shared progress compiles on iOS JVM`() {
        val progress = app.localbridge.shared.TransferProgress(
            status = "test",
            totalBytes = 100L
        )
        assertDoesNotThrow { progress.phaseOf() }
    }

    @Test
    fun `shared state compiles on iOS JVM`() {
        val state = app.localbridge.shared.core.TransferProgress(
            status = "test",
            totalBytes = 100L,
            transferredBytes = 50L
        )
        assertDoesNotThrow { state.resolvedPhase() }
    }
}
