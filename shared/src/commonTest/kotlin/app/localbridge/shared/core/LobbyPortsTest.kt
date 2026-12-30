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
    fun secondaryProfilesGetDistinctPreferredPorts() {
        assertEquals(0, LobbyPorts.profileSlotForUserId(0))
        assertEquals(1, LobbyPorts.profileSlotForUserId(10))
        assertEquals(2, LobbyPorts.profileSlotForUserId(11))
        assertEquals(LobbyPorts.DEFAULT, LobbyPorts.preferredForProfile(0))
        assertEquals(LobbyPorts.DEFAULT + LobbyPorts.PROFILE_PORT_STRIDE, LobbyPorts.preferredForProfile(1))
        assertTrue(
            LobbyPorts.candidates(LobbyPorts.preferredForProfile(0)).first() !=
                LobbyPorts.candidates(LobbyPorts.preferredForProfile(1)).first()
        )
    }

    @Test
    fun profilePreferredPortsStaySanitizedAndInRange() {
        assertEquals(LobbyPorts.DEFAULT, LobbyPorts.preferredForProfile(-3))
        val highest = LobbyPorts.preferredForProfile(999)
        assertEquals(
            LobbyPorts.DEFAULT + LobbyPorts.MAX_PROFILE_SLOT * LobbyPorts.PROFILE_PORT_STRIDE,
            highest
        )
        assertTrue(LobbyPorts.candidates(highest).all { it in 1..65535 })
    }

    @Test
    fun localDiscoveryCandidatesCoverAllProfileSlots() {
        val ports = LobbyPorts.localDiscoveryCandidates()
        assertEquals(ports.sorted(), ports)
        assertEquals(ports.distinct(), ports)
        assertEquals(LobbyPorts.DEFAULT, ports.first())
        assertEquals(
            LobbyPorts.DEFAULT +
                LobbyPorts.MAX_PROFILE_SLOT * LobbyPorts.PROFILE_PORT_STRIDE +
                LobbyPorts.FALLBACK_COUNT - 1,
            ports.last()
        )
        assertEquals(
            LobbyPorts.FALLBACK_COUNT + LobbyPorts.MAX_PROFILE_SLOT * LobbyPorts.PROFILE_PORT_STRIDE,
            ports.size
        )
        for (slot in 0..LobbyPorts.MAX_PROFILE_SLOT) {
            val profileCandidates = LobbyPorts.candidates(LobbyPorts.preferredForProfile(slot))
            assertTrue(ports.containsAll(profileCandidates))
        }
        assertTrue(ports.all { it in 1..65535 })
    }

    @Test
    fun webdavUrlsUseTheSecureSchemeAndBracketIpv6() {
        assertEquals("http://192.168.1.5:8765", LobbyPorts.webdavUrl("192.168.1.5", 8765, false))
        assertEquals("https://192.168.1.5:8766", LobbyPorts.webdavUrl("192.168.1.5", 8766, true))
        assertEquals("https://[fe80::1]:8766", LobbyPorts.webdavUrl("fe80::1", 8766, true))
    }
}
