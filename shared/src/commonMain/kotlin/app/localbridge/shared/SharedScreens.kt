package app.localbridge.shared

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Copy

/**
 * Shared segmented selector for [TransferProfile] presets in Settings.
 */
@Composable
fun PerformanceProfileSelector(
    selectedProfile: TransferProfile,
    onSelectProfile: (TransferProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    SegmentedOptionCard(
        items = TransferProfile.values().toList(),
        selectedItem = selectedProfile,
        titleFor = { it.title },
        subtitleFor = { preset ->
            if (preset == TransferProfile.CUSTOM) {
                "Your saved custom sliders"
            } else {
                val p = TransferTuning.preset(preset)
                "${p.maxConnections} conn · ${p.maxParallelFiles} files · ${p.chunkSizeMiB} MiB"
            }
        },
        onSelect = onSelectProfile,
        modifier = modifier
    )
}

/**
 * Shared segmented selector for [ProgressBarStyle] in Settings.
 */
@Composable
fun ProgressStyleSelector(
    selectedStyle: ProgressBarStyle,
    onSelectStyle: (ProgressBarStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    SegmentedOptionCard(
        items = ProgressBarStyle.values().toList(),
        selectedItem = selectedStyle,
        titleFor = { it.title },
        subtitleFor = { it.subtitle },
        onSelect = onSelectStyle,
        modifier = modifier
    )
}

@Composable
private fun <T> SegmentedOptionCard(
    items: List<T>,
    selectedItem: T,
    titleFor: (T) -> String,
    subtitleFor: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, item ->
                val isSelected = selectedItem == item
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onSelect(item) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            titleFor(item),
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp
                        )
                        Text(
                            subtitleFor(item),
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                    if (isSelected) {
                        Text(
                            "Active",
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (index != items.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                }
            }
        }
    }
}

/**
 * Shared Help & About screen rendered across targets, delegating platform actions
 * (URL launching, loopback execution, clipboard copy) via callbacks.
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
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBackToSettings) { Text("← Settings") }
            Spacer(Modifier.weight(1f))
            SectionLabel(if (page == "help") "HELP" else "ABOUT")
        }
        Text("LoBBY", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(
            if (page == "help") "Help & troubleshooting" else "About LoBBY",
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (page == "help") {
                    InfoHeading("Connect devices")
                    Text("For now, connect both devices to the same Wi-Fi network or to the same manually created hotspot. Internet access is not required.")
                    InfoHeading("Device discovery")
                    Text("Turn on LoBBY on the receiving device so it can advertise its service. On the sending device, tap the discovered device or share files to LoBBY from Android’s Share menu.")
                    InfoHeading("Can't find another device?")
                    Text("Check that both devices are on the same network, that the router allows communication between clients, and that local-network access is not blocked by a guest network or firewall.")
                    InfoHeading("Browser compatibility")
                    Text("If the other device does not have a LoBBY app, use the displayed local address or scan the connection QR code in a browser on the same network.")
                    InfoHeading("Hotspot setup")
                    Text("You can create a hotspot manually in Android Settings and connect the other device. Automatic temporary hotspot setup and QR-based Wi-Fi joining are planned connection options, not yet enabled in this build.")
                } else {
                    InfoHeading("The project")
                    Text("LoBBY by Code-xed is a local-first file sharing project. Its direction is a shared, cross-platform transfer protocol with platform-specific networking adapters for Android, iOS and desktop systems.")
                    Text(
                        "Android builds provide local HTTP and mDNS discovery, secure paired native transfers with receiver approval, parallel chunk scheduling and a browser compatibility interface. The browser upload routes remain a separate legacy path without native pairing or encryption.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { onOpenUrl("https://github.com/Code-xed/Local-Bridge") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("View LoBBY on GitHub") }

                    InfoHeading("Privacy and network access")
                    Text("LoBBY does not require an account or cloud service for local transfers. The current browser server uses HTTP without encryption or authentication. Only run it on a trusted network, share folders you intend to expose, and stop sharing when finished.")
                    Text(
                        "This codebase contains no analytics or advertising integration. Android and included open-source libraries remain subject to their own platform and license terms.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )

                    InfoHeading("Copyright and license")
                    Text("Copyright © 2026 Code-xed. LoBBY's original source code and project documentation are distributed under the Apache License, Version 2.0.")
                    OutlinedButton(
                        onClick = { onOpenUrl("https://www.apache.org/licenses/LICENSE-2.0") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Read Apache License 2.0") }

                    InfoHeading("Open-source acknowledgements")
                    FossCredit("NanoHTTPD 2.3.1", "BSD 3-Clause", "https://github.com/NanoHttpd/nanohttpd", onOpenUrl)
                    FossCredit("AndroidX Core KTX 1.15.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/core", onOpenUrl)
                    FossCredit("AndroidX DocumentFile 1.0.1", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/documentfile", onOpenUrl)
                    FossCredit("AndroidX Activity Compose 1.10.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/activity", onOpenUrl)
                    FossCredit("Jetpack Compose UI and Material 3", "Apache-2.0", "https://developer.android.com/jetpack/compose", onOpenUrl)
                    FossCredit("ZXing Core 3.5.3", "Apache-2.0", "https://github.com/zxing/zxing", onOpenUrl)
                    Text("See THIRD_PARTY_NOTICES.md for additional dependency notices.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }
        if (page == "about") {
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
        if (page == "help") {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    InfoHeading("Native loopback self-test")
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
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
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
    }
}

@Composable
private fun FossCredit(
    name: String,
    license: String,
    url: String,
    onOpenUrl: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenUrl(url) }
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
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

@Composable
private fun InfoHeading(text: String) {
    Spacer(Modifier.height(12.dp))
    Text(text, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
}
