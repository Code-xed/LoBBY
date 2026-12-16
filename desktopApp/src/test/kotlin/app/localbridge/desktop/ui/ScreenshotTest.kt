package app.localbridge.desktop.ui

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.DesktopSection
import app.localbridge.shared.design.AnimationMode
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.io.File
import java.nio.file.Files

class ScreenshotTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    @Timeout(120)
    fun `render desktop screens for CI artifacts`() = runDesktopComposeUiTest(width = 1180, height = 780) {
        // Pause the virtual clock so endless idle effects cannot keep waitForIdle busy.
        mainClock.autoAdvance = false
        val root = Files.createTempDirectory("lobby-screenshots").toFile()
        val output = File(System.getProperty("lobby.screenshotDir") ?: "build/screenshots").apply { mkdirs() }
        println("LOBBY_SCREENSHOT: creating controller")
        val controller = DesktopController(root)

        fun capture(name: String) {
            repeat(3) { mainClock.advanceTimeByFrame() }
            waitForIdle()
            val data = Image.makeFromBitmap(captureToImage().asSkiaBitmap())
                .encodeToData(EncodedImageFormat.PNG)
                ?: error("Could not encode $name")
            output.resolve(name).writeBytes(data.bytes)
            println("LOBBY_SCREENSHOT: wrote $name")
        }

        try {
            println("LOBBY_SCREENSHOT: setting content")
            setContent {
                LobbyDesktopContent(
                    controller = controller,
                    animationMode = AnimationMode.OFF,
                    appActive = false
                )
            }

            capture("devices.png")

            controller.navigate(DesktopSection.TRANSFERS)
            capture("transfers.png")

            controller.navigate(DesktopSection.SETTINGS)
            capture("settings.png")
        } finally {
            println("LOBBY_SCREENSHOT: shutting down")
            controller.shutdown()
            println("LOBBY_SCREENSHOT: shutdown complete")
        }

        assertEquals(3, output.listFiles { file -> file.extension == "png" }?.size ?: 0)
    }
}
