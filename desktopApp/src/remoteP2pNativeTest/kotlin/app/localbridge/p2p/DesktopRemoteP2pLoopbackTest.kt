package app.localbridge.p2p

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class DesktopRemoteP2pLoopbackTest {
    @Test
    fun providerRunsDirectLoopbackSelfTest() = runBlocking {
        val provider = DesktopRemoteP2pDiagnosticsProvider()
        assertTrue(provider.available, "native lobby_p2p_ffi library should resolve for opt-in desktop tests")

        val streamed = mutableListOf<String>()
        val result = provider.runDirectLoopbackSelfTest { step -> streamed += step }

        assertTrue(result.success, result.summary + "\n" + result.steps.joinToString("\n"))
        assertTrue(result.summary.contains("passed"), result.summary)
        assertTrue(result.steps.any { it.contains("isDirect=true") }, result.steps.joinToString("\n"))
        assertEquals(result.steps, streamed)
    }
}
