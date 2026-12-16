package app.localbridge.desktop.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.DesktopSection
import app.localbridge.shared.LobbyExpressiveTheme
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
    @Timeout(240)
    fun `render desktop screens for CI artifacts`() = runDesktopComposeUiTest(width = 1180, height = 780) {
        val root = Files.createTempDirectory("lobby-screenshots").toFile()
        val output = File(System.getProperty("lobby.screenshotDir") ?: "build/screenshots").apply { mkdirs() }
        val controller = DesktopController(root)

        fun capture(name: String) {
            waitForIdle()
            val data = Image.makeFromBitmap(captureToImage().asSkiaBitmap())
                .encodeToData(EncodedImageFormat.PNG)
                ?: error("Could not encode $name")
            output.resolve(name).writeBytes(data.bytes)
        }

        try {
            setContent {
                LobbyExpressiveTheme(
                    animationMode = AnimationMode.NONE,
                    appActive = false
                ) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        LobbyDesktopContent(controller)
                    }
                }
            }

            capture("devices.png")

            controller.navigate(DesktopSection.TRANSFERS)
            capture("transfers.png")

            controller.navigate(DesktopSection.SETTINGS)
            capture("settings.png")
        } finally {
            controller.shutdown()
        }

        assertEquals(3, output.listFiles { file -> file.extension == "png" }?.size ?: 0)
    }
}
