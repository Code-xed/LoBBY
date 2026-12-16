package app.localbridge.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage

/**
 * Small desktop notification bridge. Uses the system tray when the desktop
 * environment supports it and silently degrades to the in-app notice bar when it
 * does not (headless CI, minimal Linux session, etc.).
 *
 * The tray menu is also the desktop equivalent of Android's foreground receiver:
 * it can reopen the window, start/stop receiving, and quit while the window is hidden.
 */
object DesktopNotifier {
    private var trayIcon: TrayIcon? = null
    private var trayAttempted = false
    private var trayMenuInstalled = false

    fun notify(title: String, text: String) {
        val tray = ensureTray(null) ?: return
        runCatching { tray.displayMessage(title.take(64), text.take(180), TrayIcon.MessageType.NONE) }
    }

    fun installTray(
        onShow: () -> Unit,
        onStartReceiver: () -> Unit,
        onStopReceiver: () -> Unit,
        onQuit: () -> Unit
    ): Boolean = ensureTray(TrayActions(onShow, onStartReceiver, onStopReceiver, onQuit)) != null

    fun trayInstalled(): Boolean = trayIcon != null

    @Synchronized
    fun dispose() {
        trayIcon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        trayIcon = null
        trayAttempted = false
        trayMenuInstalled = false
    }

    private data class TrayActions(
        val show: () -> Unit,
        val startReceiver: () -> Unit,
        val stopReceiver: () -> Unit,
        val quit: () -> Unit
    )

    @Synchronized
    private fun ensureTray(actions: TrayActions?): TrayIcon? {
        trayIcon?.let { existing ->
            if (actions != null && !trayMenuInstalled) {
                configureMenu(existing, actions)
                trayMenuInstalled = true
            }
            return existing
        }
        if (trayAttempted) return null
        trayAttempted = true
        return runCatching {
            if (!SystemTray.isSupported()) return null
            val added = TrayIcon(trayIconImage(), "LoBBY").apply {
                isImageAutoSize = true
                toolTip = "LoBBY"
            }
            if (actions != null) {
                configureMenu(added, actions)
                trayMenuInstalled = true
            }
            SystemTray.getSystemTray().add(added)
            trayIcon = added
            added
        }.getOrNull()
    }

    private fun configureMenu(tray: TrayIcon, actions: TrayActions) {
        tray.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(event: MouseEvent) {
                if (event.clickCount >= 2) actions.show()
            }
        })
        tray.popupMenu = PopupMenu().apply {
            add(MenuItem("Show LoBBY").apply { addActionListener { actions.show() } })
            addSeparator()
            add(MenuItem("Start receiving").apply { addActionListener { actions.startReceiver() } })
            add(MenuItem("Stop receiving").apply { addActionListener { actions.stopReceiver() } })
            addSeparator()
            add(MenuItem("Quit LoBBY").apply { addActionListener { actions.quit() } })
        }
    }

    private fun trayIconImage(): BufferedImage {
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
