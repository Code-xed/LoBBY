package app.localbridge.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsSelectable
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Copy

/**
 * Shared selectable cards for [TransferProfile] presets in Settings.
 */
@Composable
fun PerformanceProfileSelector(
    selectedProfile: TransferProfile,
    onSelectProfile: (TransferProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TransferProfile.values().forEach { preset ->
            val subtitle = if (preset == TransferProfile.CUSTOM) {
                "Your saved custom sliders"
            } else {
                val p = TransferTuning.preset(preset)
                "${p.maxConnections} conn · ${p.maxParallelFiles} files · ${p.chunkSizeMiB} MiB"
            }
            SettingsSelectable(
                title = preset.title,
                subtitle = subtitle,
                selected = selectedProfile == preset,
                onClick = { onSelectProfile(preset) }
            )
        }
    }
}

/**
 * Shared selectable cards for [ProgressBarStyle] in Settings.
 */
@Composable
fun ProgressStyleSelector(
    selectedStyle: ProgressBarStyle,
    onSelectStyle: (ProgressBarStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProgressBarStyle.values().forEach { option ->
            SettingsSelectable(
                title = option.title,
                subtitle = option.subtitle,
                selected = selectedStyle == option,
                onClick = { onSelectStyle(option) }
            )
        }
    }
}

/**
 * Shared Help & About screen rendered across targets, styled with [LobbySection]
 * and [LobbyGroupItem] while delegating platform actions via callbacks.
 */
@Composable
fun SharedInfoPage(
    page: String,
    onBackToSettings: () -> Unit,
    onOpenUrl: (String) -> Unit,
    loopbackRunning: Boolean,
    loopbackCopied: Boolean,
    loopbackSteps: List<String>,
    onRunLoopback: () -> Unit,
    onCopyLoopbackLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .padding(top = 18.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBackToSettings) { Text("← Settings") }
            Spacer(Modifier.weight(1f))
            SectionLabel(if (page == "help") "HELP" else "ABOUT")
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("LoBBY", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(
                if (page == "help") "Help & troubleshooting" else "About LoBBY",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (page == "help") {
            val helpTopics = listOf(
                "Connect devices" to "For now, connect both devices to the same Wi-Fi network or to the same manually created hotspot. Internet access is not required.",
                "Device discovery" to "Turn on LoBBY on the receiving device so it can advertise its service. On the sending device, tap the discovered device or share files to LoBBY from Android’s Share menu.",
                "Can't find another device?" to "Check that both devices are on the same network, that the router allows communication between clients, and that local-network access is not blocked by a guest network or firewall.",
                "Browser compatibility" to "If the other device does not have a LoBBY app, use the displayed local address or scan the connection QR code in a browser on the same network.",
                "Hotspot setup" to "You can create a hotspot manually in Android Settings and connect the other device. Automatic temporary hotspot setup and QR-based Wi-Fi joining are planned connection options, not yet enabled in this build."
            )
            LobbySection(title = "Troubleshooting") {
                helpTopics.forEachIndexed { index, (heading, body) ->
                    LobbyGroupItem(index = index, count = helpTopics.size) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(heading, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            LobbySection(title = "Native loopback self-test") {
                LobbyGroupItem(index = 0, count = 1) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Test native pairing, encrypted chunked transfer, and benchmark PUT on this device over 127.0.0.1 without needing a second phone.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = onRunLoopback,
                            enabled = !loopbackRunning,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(if (loopbackRunning) "Running loopback test…" else "Run loopback test")
                        }
                        if (loopbackSteps.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onCopyLoopbackLogs,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (loopbackCopied) "Logs copied to clipboard" else "Copy logs")
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SelectionContainer {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        loopbackSteps.forEach { step ->
                                            val stepColor = when {
                                                step.contains("✗") -> MaterialTheme.colorScheme.error
                                                step.contains("✓") -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                            Text(step, fontSize = 11.sp, color = stepColor)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LobbySection(title = "The project") {
                LobbyGroupItem(index = 0, count = 3) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("LoBBY by Code-xed is a local-first file sharing project. Its direction is a shared, cross-platform transfer protocol with platform-specific networking adapters for Android, iOS and desktop systems.")
                        Text(
                            "Android builds provide local HTTP and mDNS discovery, secure paired native transfers with receiver approval, parallel chunk scheduling and a browser compatibility interface. The browser upload routes remain a separate legacy path without native pairing or encryption.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = { onOpenUrl("https://github.com/Code-xed/Local-Bridge") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("View LoBBY on GitHub") }
                    }
                }
                LobbyGroupItem(index = 1, count = 3) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Privacy and network access", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        Text("LoBBY does not require an account or cloud service for local transfers. The current browser server uses HTTP without encryption or authentication. Only run it on a trusted network, share folders you intend to expose, and stop sharing when finished.")
                        Text(
                            "This codebase contains no analytics or advertising integration. Android and included open-source libraries remain subject to their own platform and license terms.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
                LobbyGroupItem(index = 2, count = 3) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Copyright and license", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        Text("Copyright © 2026 Code-xed. LoBBY's original source code and project documentation are distributed under the Apache License, Version 2.0.")
                        OutlinedButton(
                            onClick = { onOpenUrl("https://www.apache.org/licenses/LICENSE-2.0") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Read Apache License 2.0") }
                    }
                }
            }

            val credits = listOf(
                Triple("NanoHTTPD 2.3.1", "BSD 3-Clause", "https://github.com/NanoHttpd/nanohttpd"),
                Triple("AndroidX Core KTX 1.15.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/core"),
                Triple("AndroidX DocumentFile 1.0.1", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/documentfile"),
                Triple("AndroidX Activity Compose 1.10.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/activity"),
                Triple("Jetpack Compose UI and Material 3", "Apache-2.0", "https://developer.android.com/jetpack/compose"),
                Triple("ZXing Core 3.5.3", "Apache-2.0", "https://github.com/zxing/zxing")
            )
            LobbySection(title = "Open-source acknowledgements") {
                credits.forEachIndexed { index, (name, license, url) ->
                    LobbyGroupItem(
                        index = index,
                        count = credits.size,
                        onClick = { onOpenUrl(url) }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(name, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Text(
                                        license,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)) {
                                Text(
                                    "View project ↗",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            Text(
                "See THIRD_PARTY_NOTICES.md for additional dependency notices.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )

            BouncyCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Support LoBBY", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "LoBBY is free to use. If you want to support its continued development, contributions are entirely optional and do not unlock features.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = { onOpenUrl("https://buymeacoffee.com/code.xed") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape
                    ) { Text("☕  Buy Me a Coffee") }
                }
            }
        }
    }
}
