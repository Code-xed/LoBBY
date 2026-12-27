package app.localbridge.desktop.core

import app.localbridge.shared.updater.AppUpdaterPlatform
import app.localbridge.shared.updater.DesktopUpdaterRuntime
import app.localbridge.shared.updater.LinuxInstallMethod
import app.localbridge.shared.updater.clearOldUpdates
import app.localbridge.shared.updater.linuxInstallerCommand
import app.localbridge.shared.updater.linuxLauncherPathFrom
import app.localbridge.shared.updater.linuxUpdateFileExtensions
import app.localbridge.shared.updater.resolveLinuxInstallMethod
import app.localbridge.shared.updater.updateDirectory
import app.localbridge.shared.updater.validateUpdateInstallerPath
import app.localbridge.shared.updater.windowsInstallerCommand
import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class DesktopUpdaterTest {
    @Test
    fun `update directory is created under the data root`() {
        withTempDir { root ->
            val directory = updateDirectory(root.toPath())

            assertEquals(root.toPath().resolve("updates"), directory)
            assertTrue(Files.isDirectory(directory))
        }
    }

    @Test
    fun `clear old updates removes matching installers and stale partials but keeps pending files`() {
        withTempDir { root ->
            val directory = updateDirectory(root.toPath())
            val pending = Files.createFile(directory.resolve("LoBBY-update-pending.part"))
            val oldWindowsInstaller = Files.createFile(directory.resolve("LOBBY-1.2.3.msi"))
            val oldLinuxInstaller = Files.createFile(directory.resolve("LOBBY-1.2.3.deb"))
            val uppercaseExtension = Files.createFile(directory.resolve("LOBBY-1.2.4.MSI"))
            val stalePartial = Files.createFile(directory.resolve("LoBBY-update-old.PART"))
            val unrelatedRpm = Files.createFile(directory.resolve("LOBBY-1.2.3.rpm"))
            val unrelatedText = Files.createFile(directory.resolve("notes.txt"))
            val unrelatedPartial = Files.createFile(directory.resolve("download.part"))
            val nestedFolder = Files.createDirectory(directory.resolve("nested.msi"))

            clearOldUpdates(directory, listOf(".msi", ".deb"), pending)

            assertFalse(Files.exists(oldWindowsInstaller))
            assertFalse(Files.exists(oldLinuxInstaller))
            assertFalse(Files.exists(uppercaseExtension))
            assertFalse(Files.exists(stalePartial))
            assertTrue(Files.exists(pending))
            assertTrue(Files.exists(unrelatedRpm))
            assertTrue(Files.exists(unrelatedText))
            assertTrue(Files.exists(unrelatedPartial))
            assertTrue(Files.exists(nestedFolder))
        }
    }

    @Test
    fun `installer commands launch the expected platforms`() {
        val msi = File("/tmp/LOBBY-1.2.3.msi")
        val upperMsi = File("/tmp/LOBBY-1.2.3.MSI")
        val otherWindowsFile = File("/tmp/LOBBY-setup.exe")
        val deb = File("/tmp/LOBBY-1.2.3.deb")

        assertEquals(listOf("msiexec", "/i", msi.absolutePath), windowsInstallerCommand(msi))
        assertEquals(listOf("msiexec", "/i", upperMsi.absolutePath), windowsInstallerCommand(upperMsi))
        assertEquals(listOf(otherWindowsFile.absolutePath), windowsInstallerCommand(otherWindowsFile))
        assertEquals(listOf("xdg-open", deb.absolutePath), linuxInstallerCommand(deb))
    }

    @Test
    fun `linux update extensions and install detection follow package ownership`() {
        assertEquals(listOf(".rpm"), linuxUpdateFileExtensions(LinuxInstallMethod.RPM))
        assertEquals(listOf(".deb"), linuxUpdateFileExtensions(LinuxInstallMethod.DEB))
        assertEquals(
            listOf(".deb", ".rpm"),
            linuxUpdateFileExtensions(LinuxInstallMethod.UNKNOWN)
        )

        val launcher = "/opt/lobby/bin/LOBBY"
        assertEquals(
            LinuxInstallMethod.UNKNOWN,
            resolveLinuxInstallMethod(null, { true }, { true })
        )
        assertEquals(
            LinuxInstallMethod.UNKNOWN,
            resolveLinuxInstallMethod("   ", { true }, { true })
        )
        assertEquals(
            LinuxInstallMethod.RPM,
            resolveLinuxInstallMethod(launcher, { it == launcher }, { true })
        )
        assertEquals(
            LinuxInstallMethod.DEB,
            resolveLinuxInstallMethod(launcher, { false }, { it == launcher })
        )
        assertEquals(
            LinuxInstallMethod.UNKNOWN,
            resolveLinuxInstallMethod(launcher, { false }, { false })
        )
    }

    @Test
    fun `linux launcher path prefers jpackage and ignores generic java processes`() {
        val packagedLauncher = "/opt/lobby/bin/LOBBY"
        assertEquals(packagedLauncher, linuxLauncherPathFrom(packagedLauncher, "/usr/bin/java"))
        assertEquals(packagedLauncher, linuxLauncherPathFrom(null, packagedLauncher))
        assertNull(linuxLauncherPathFrom(null, "/usr/bin/java"))
        assertNull(linuxLauncherPathFrom("  ", "java"))
        assertNull(linuxLauncherPathFrom(null, "   "))
    }

    @Test
    fun `updater preferences are isolated per initialized data directory`() {
        withTempDir { root ->
            val firstRoot = File(root, "first").apply { mkdirs() }
            val secondRoot = File(root, "second").apply { mkdirs() }

            DesktopUpdaterRuntime.initialize(firstRoot)
            AppUpdaterPlatform.setUpdateChannel("beta")
            AppUpdaterPlatform.setIgnoredTag("2.0.0")
            assertEquals("beta", AppUpdaterPlatform.getUpdateChannel())
            assertEquals("2.0.0", AppUpdaterPlatform.getIgnoredTag())
            assertTrue(File(firstRoot, "updater.properties").isFile)

            DesktopUpdaterRuntime.initialize(secondRoot)
            assertNull(AppUpdaterPlatform.getUpdateChannel())
            assertNull(AppUpdaterPlatform.getIgnoredTag())

            DesktopUpdaterRuntime.initialize(firstRoot)
            assertEquals("beta", AppUpdaterPlatform.getUpdateChannel())
            assertEquals("2.0.0", AppUpdaterPlatform.getIgnoredTag())
            AppUpdaterPlatform.setIgnoredTag(null)
            assertNull(AppUpdaterPlatform.getIgnoredTag())
        }
    }

    @Test
    fun `delete downloaded update only removes files inside the update directory`() {
        withTempDir { root ->
            DesktopUpdaterRuntime.initialize(root)
            val updates = updateDirectory(root.toPath()).toFile()
            val downloaded = File(updates, "LOBBY-2.0.0.msi").apply { writeText("installer") }
            val outside = File(root, "LOBBY-outside.msi").apply { writeText("keep") }

            AppUpdaterPlatform.deleteDownloadedUpdate(downloaded.absolutePath)
            AppUpdaterPlatform.deleteDownloadedUpdate(outside.absolutePath)

            assertFalse(downloaded.exists())
            assertTrue(outside.exists())
        }
    }

    @Test
    fun `installer validation only accepts regular installers inside the update directory`() {
        withTempDir { root ->
            val updates = updateDirectory(root.toPath())
            val valid = Files.createFile(updates.resolve("LOBBY-2.0.0.msi")).apply {
                Files.write(this, byteArrayOf(1, 2, 3))
            }
            assertEquals(
                valid.toAbsolutePath().normalize(),
                validateUpdateInstallerPath(valid.toString(), updates, listOf(".msi"))
            )

            val outside = Files.createFile(root.toPath().resolve("LOBBY-2.0.0.msi")).apply {
                Files.write(this, byteArrayOf(1))
            }
            kotlin.test.assertFailsWith<IllegalArgumentException> {
                validateUpdateInstallerPath(outside.toString(), updates, listOf(".msi"))
            }

            val wrongExtension = Files.createFile(updates.resolve("LOBBY-2.0.0.exe")).apply {
                Files.write(this, byteArrayOf(1))
            }
            kotlin.test.assertFailsWith<IllegalArgumentException> {
                validateUpdateInstallerPath(wrongExtension.toString(), updates, listOf(".msi"))
            }

            val emptyInstaller = Files.createFile(updates.resolve("LOBBY-empty.msi"))
            kotlin.test.assertFailsWith<IllegalArgumentException> {
                validateUpdateInstallerPath(emptyInstaller.toString(), updates, listOf(".msi"))
            }

            val symlink = updates.resolve("LOBBY-link.msi")
            val linkCreated = runCatching {
                Files.createSymbolicLink(symlink, outside)
            }.isSuccess
            if (linkCreated) {
                kotlin.test.assertFailsWith<IllegalArgumentException> {
                    validateUpdateInstallerPath(symlink.toString(), updates, listOf(".msi"))
                }
            }
        }
    }

    @Test
    fun `packaged version resource is generated for the desktop runtime`() {
        val stream = assertNotNull(javaClass.classLoader.getResourceAsStream("lobby-version.properties"))
        val properties = Properties()
        stream.use { properties.load(it) }
        val versionName = properties.getProperty("versionName")

        assertFalse(versionName.isNullOrBlank())
        assertEquals(versionName, DesktopUpdaterRuntime.versionName)
    }

    private fun withTempDir(block: (File) -> Unit) {
        val root = Files.createTempDirectory("lobby-desktop-updater-test").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }
}
