package app.localbridge.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/**
 * Small desktop notification bridge. Uses the system tray when the desktop
 * environment supports it and silently degrades to the in-app notice bar when it
 * does not (headless CI, minimal Linux session, etc.).
 */
object DesktopNotifier {
    private var trayIcon: TrayIcon? = null
    private var trayAttempted = false

    fun notify(title: String, text: String) {
        val tray = ensureTray() ?: return
        runCatching { tray.displayMessage(title.take(64), text.take(180), TrayIcon.MessageType.NONE) }
    }

    @Synchronized
    private fun ensureTray(): TrayIcon? {
        trayIcon?.let { return it }
        if (trayAttempted) return null
        trayAttempted = true
        return runCatching {
            if (!SystemTray.isSupported()) return null
            val icon = trayIcon()
            val added = TrayIcon(icon, "LoBBY").apply {
                isImageAutoSize = true
                toolTip = "LoBBY"
            }
            SystemTray.getSystemTray().add(added)
            trayIcon = added
            added
        }.getOrNull()
    }

    @Synchronized
    fun dispose() {
        trayIcon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        trayIcon = null
        trayAttempted = false
    }

    private fun trayIcon(): BufferedImage {
        val size = 32
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val graphics: Graphics2D = image.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            graphics.color = Color(0x0B1220)
            graphics.fillRoundRect(0, 0, size, size, 10, 10)
            graphics.color = Color(0x67E8F9)
            graphics.stroke = BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            graphics.drawRoundRect(6, 6, size - 12, size - 12, 8, 8)
            graphics.font = Font(Font.SANS_SERIF, Font.BOLD, 15)
            graphics.drawString("L", 11, 22)
        } finally {
            graphics.dispose()
        }
        return image
    }
}
