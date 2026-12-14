package app.localbridge.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedContractsTest {
    @Test
    fun transferFilesArrayCarriesOptionalPreviewPayload() {
        val withPreview = app.localbridge.shared.core.LobbyWire.filesArray(
            listOf(TransferFileInfo("photo.jpg", 10L, "image/jpeg", "abc+/="))
        )
        assertEquals(
            "[{\"name\":\"photo.jpg\",\"size\":10,\"mime\":\"image\\/jpeg\",\"preview\":\"abc+\\/=\"}]",
            withPreview
        )

        val withoutPreview = app.localbridge.shared.core.LobbyWire.filesArray(
            listOf(TransferFileInfo("notes.txt", 4L, "text/plain"))
        )
        assertFalse(withoutPreview.contains("preview"))
    }

    @Test
    fun discoveredDeviceBuildsIpv4AndIpv6BaseUrls() {
        val ipv4 = DiscoveredDevice(name = "Pixel", host = "192.168.1.42", port = 8080)
        assertEquals("http://192.168.1.42:8080", ipv4.baseUrl)

        val ipv6 = DiscoveredDevice(name = "Laptop", host = "fe80::1", port = 8443)
        assertEquals("http://[fe80::1]:8443", ipv6.baseUrl)
    }

    @Test
    fun devicePlatformParsesTxtAttributesSafely() {
        assertEquals(DevicePlatform.ANDROID, DevicePlatform.fromTxt("android"))
        assertEquals(DevicePlatform.IOS, DevicePlatform.fromTxt(" iOS "))
        assertEquals(DevicePlatform.WINDOWS, DevicePlatform.fromTxt("WINDOWS"))
        assertEquals(DevicePlatform.LINUX, DevicePlatform.fromTxt("linux"))
        assertEquals(DevicePlatform.MACOS, DevicePlatform.fromTxt("macos"))
        assertEquals(DevicePlatform.UNKNOWN, DevicePlatform.fromTxt("solaris"))
        assertEquals(DevicePlatform.UNKNOWN, DevicePlatform.fromTxt(null))
    }

    @Test
    fun transferTuningPresetsAndNormalizationStayWithinBounds() {
        TransferProfile.values().forEach { profile ->
            val tuning = TransferTuning.preset(profile)
            assertTrue(tuning.maxParallelFiles in 1..8)
            assertTrue(tuning.connectionsPerFile in 1..8)
            assertTrue(tuning.maxConnections in 1..24)
            assertTrue(tuning.chunkSizeMiB in 1..32)
            assertTrue(tuning.bufferKiB in 64..1024)
        }

        val extreme = TransferTuning(
            maxParallelFiles = 99,
            connectionsPerFile = 0,
            maxConnections = 100,
            chunkSizeMiB = 0,
            bufferKiB = 4096
        ).normalized()
        assertEquals(8, extreme.maxParallelFiles)
        assertEquals(1, extreme.connectionsPerFile)
        assertEquals(24, extreme.maxConnections)
        assertEquals(1, extreme.chunkSizeMiB)
        assertEquals(1024, extreme.bufferKiB)
    }

    @Test
    fun historyStorePortTracksSeenAndRemovedEntries() {
        val entries = mutableListOf(
            TransferHistoryEntry("1", "photo.jpg", "Alice", 1024L, "image/jpeg", 100L, "completed"),
            TransferHistoryEntry("2", "notes.txt", "Bob", 256L, "text/plain", 200L, "failed")
        )
        var lastSeen = 50L
        val store = object : HistoryStorePort {
            override fun load(): List<TransferHistoryEntry> = entries.toList()
            override fun remove(id: String, name: String) {
                entries.removeAll { it.id == id && it.name == name }
            }
            override fun clear() {
                entries.clear()
                lastSeen = 300L
            }
            override fun markAllSeen() {
                lastSeen = 300L
            }
            override fun hasUnseen(entries: List<TransferHistoryEntry>): Boolean =
                entries.any { it.status == "completed" && it.timestamp > lastSeen }
        }

        assertTrue(store.hasUnseen())
        store.markAllSeen()
        assertFalse(store.hasUnseen())

        store.remove("1", "photo.jpg")
        assertEquals(1, store.load().size)
        store.clear()
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun webdavInterfacePortPersistsSelection() {
        val interfaces = listOf(
            WebdavInterfaceInfo("default", "Classic"),
            WebdavInterfaceInfo("modern", "Modern")
        )
        var selected = "default"
        val port = object : WebdavInterfacePort {
            override fun loadInterfaces(): List<WebdavInterfaceInfo> = interfaces
            override fun selectedInterfaceId(): String = selected
            override fun saveSelectedInterface(id: String) {
                selected = id
            }
        }

        assertEquals("default", port.selectedInterfaceId())
        port.saveSelectedInterface("modern")
        assertEquals("modern", port.selectedInterfaceId())
        assertEquals(2, port.loadInterfaces().size)
    }

    @Test
    fun transferProgressResolvesSendPhaseAndHistoryDefaultsDirection() {
        val sending = TransferProgress(status = "Sending", transferredBytes = 10L, totalBytes = 100L)
        assertEquals(SendPhase.SENDING, sending.resolvedPhase())

        val done = TransferProgress(status = "Transfer complete", finished = true)
        assertEquals(SendPhase.COMPLETED, done.resolvedPhase())

        val cancelled = TransferProgress(status = "Transfer cancelled", finished = true, error = "Transfer cancelled")
        assertEquals(SendPhase.CANCELLED, cancelled.resolvedPhase())

        val explicit = TransferProgress(status = "Any", phase = SendPhase.AWAITING_ACCEPTANCE)
        assertEquals(SendPhase.AWAITING_ACCEPTANCE, explicit.resolvedPhase())

        val receivedEntry = TransferHistoryEntry("1", "a.bin", "Peer", 10L, "application/octet-stream", 1L, "completed")
        assertEquals("in", receivedEntry.direction)
    }

    @Test
    fun proximityPortScaffoldExposesCapabilityAndHints() {
        assertTrue(NoOpProximityPort.currentCapability() is ProximityCapability.Unsupported)
        var reported: ProximityCapability? = null
        NoOpProximityPort.start(onCapabilityChanged = { reported = it }, onHint = {})
        assertTrue(reported is ProximityCapability.Unsupported)

        val hint = ProximityHint(deviceId = "abc123", nonce = "n1")
        assertEquals("abc123", hint.deviceId)
        assertEquals("n1", hint.nonce)
    }
}
