package app.localbridge.shared.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LobbyPortsTest {
    @Test
    fun candidatesStartAtPreferredPort() {
        val ports = LobbyPorts.candidates()
        assertEquals(LobbyPorts.DEFAULT, ports.first())
        assertEquals(LobbyPorts.FALLBACK_COUNT, ports.size)
        assertEquals(ports.sorted(), ports)
    }

    @Test
    fun ephemeralFallbackComesLast() {
        val ports = LobbyPorts.withEphemeral()
        assertEquals(0, ports.last())
        assertEquals(LobbyPorts.FALLBACK_COUNT + 1, ports.size)
        assertEquals(ports.dropLast(1), LobbyPorts.candidates())
    }

    @Test
    fun candidatesStayInsideTheTcpRangeNearTheTop() {
        val ports = LobbyPorts.candidates(65530)
        assertEquals(65526, ports.first())
        assertEquals(65535, ports.last())
        assertTrue(ports.all { it in 1..65535 })
    }

    @Test
    fun webdavUrlsUseTheSecureSchemeAndBracketIpv6() {
        assertEquals("http://192.168.1.5:8765", LobbyPorts.webdavUrl("192.168.1.5", 8765, false))
        assertEquals("https://192.168.1.5:8766", LobbyPorts.webdavUrl("192.168.1.5", 8766, true))
        assertEquals("https://[fe80::1]:8766", LobbyPorts.webdavUrl("fe80::1", 8766, true))
    }
}
