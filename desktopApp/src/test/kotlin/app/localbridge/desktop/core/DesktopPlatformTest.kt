package app.localbridge.desktop.core

import app.localbridge.shared.DevicePlatform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DesktopPlatformTest {
    @Test
    fun `maps desktop operating systems to shared platform tags`() {
        assertEquals(DevicePlatform.WINDOWS, DesktopPlatform.fromOsName("Windows 11"))
        assertEquals(DevicePlatform.LINUX, DesktopPlatform.fromOsName("Linux"))
        assertEquals(DevicePlatform.MACOS, DesktopPlatform.fromOsName("Mac OS X"))
        assertEquals(DevicePlatform.MACOS, DesktopPlatform.fromOsName("Darwin"))
        assertEquals(DevicePlatform.UNKNOWN, DesktopPlatform.fromOsName("Solaris"))
        assertEquals(DevicePlatform.UNKNOWN, DesktopPlatform.fromOsName(null))
    }
}
