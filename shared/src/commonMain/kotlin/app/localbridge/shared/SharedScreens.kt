package app.localbridge.shared

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.brand.LobbyActiveLogoMark
import app.localbridge.shared.brand.LobbyAnimatedLogoMark
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.brand.LobbyLogoStyle
import app.localbridge.shared.brand.parseBrandColor
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.components.SettingsSelectable
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Code
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Question
import com.adamglin.phosphoricons.bold.Star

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
 * Collapsible FAQ & troubleshooting accordions for the dedicated Help page.
 */
@Composable
fun HelpFaqSections() {
    val expandedMap = remember { mutableStateMapOf<Int, Boolean>().apply { this[0] = true } }
    val faqs = listOf(
        Triple(
            "How do I connect two devices?",
            "Same Wi-Fi, hotspot, or Wi-Fi Direct",
            "Connect both devices to the same Wi-Fi or phone hotspot, turn on LoBBY on Home, and make sure discovery and receiving are running on both devices. Local transfers do not need an internet connection."
        ),
        Triple(
            "Why isn't the other device showing up?",
            "Discovery, permissions & router isolation",
            "Check that sharing is on for both devices, Nearby Devices permission is allowed on Android, and the desktop receiver is running on port 8765. Allow LoBBY through the firewall on private networks, and avoid guest or public Wi-Fi that blocks device-to-device traffic (AP isolation)."
        ),
        Triple(
            "How do I send to a device without LoBBY?",
            "Browser & WebDAV mode",
            "Enable WebDAV & Browser access on Android or desktop, then open the exact local URL or scan the QR code in a browser on the same network. LoBBY only answers loopback/LAN hostnames, and optional Basic authentication and HTTPS/TLS are available in settings. Browser traffic is unencrypted unless TLS is enabled, so use it only on a trusted network and stop sharing when finished."
        ),
        Triple(
            "Why did a browser upload or request fail?",
            "Upload & API limits",
            "Browser/WebDAV uploads are capped at 4 GiB per request and JSON control requests at 512 KiB, with declared and streamed sizes both checked. Split larger uploads or copy files into the shared folder directly. Non-local hostnames and redirects are rejected by design."
        ),
        Triple(
            "Can I send between different networks?",
            "Direct P2P & relay-free QUIC",
            "Start Direct P2P on both devices and pair with a single-use invite link, code, or QR code. Direct P2P is relay-free, so both devices need a direct network path. Enable Internet discovery (DHT & UPnP) if a peer changes networks; restrictive or symmetric NATs may still block a connection because LoBBY never falls back to a relay."
        ),
        Triple(
            "How can I get faster transfer speeds?",
            "5 GHz links & direct transfers",
            "Use 5 GHz Wi-Fi or a 5 GHz hotspot instead of 2.4 GHz, or switch to Wi-Fi Direct 5G or Direct P2P when available. Actual speed depends on both devices, the link, and storage."
        ),
        Triple(
            "Where are received files saved?",
            "Shared folder & Transfer history",
            "On Android, completed files go to your chosen folder (default: Downloads/LobbyShare). On Windows and Linux desktop the default is Downloads/LoBBY, or ~/LoBBY Downloads when no Downloads folder exists. You can change the folder in Settings; recent transfers appear in Transfer history."
        ),
        Triple(
            "How do I update LoBBY?",
            "GitHub releases & package checks",
            "Use Settings → About → Check for updates. Update checks contact GitHub over HTTPS only, reject unexpected redirect endpoints, cap the download, and verify the expected file size and Android package before installation. If an update is blocked or you prefer a manual install, download the APK, MSI, DEB, or RPM from the official GitHub releases page."
        ),
        Triple(
            "What does Android backup include?",
            "Privacy & local backups",
            "Android cloud backup and device transfer exclude LoBBY security keys, Direct P2P trust state, transfer history, transfer performance state, local indexes, and the shared folder. Back up files you want to keep separately, and pair devices again after moving to a new phone."
        ),
        Triple(
            "Where can I report a bug?",
            "Diagnostics & issue tracker",
            "Open Settings → About → Loopback test & reset to run the loopback self-test and copy diagnostics, then report the issue at github.com/Code-xed/LoBBY/issues with your platform, LoBBY version, and steps to reproduce."
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        faqs.forEachIndexed { index, (question, subtitle, answer) ->
            SettingsAccordion(
                title = question,
                subtitle = subtitle,
                expanded = expandedMap[index] == true,
                onToggle = { expandedMap[index] = !(expandedMap[index] ?: false) }
            ) {
                Text(
                    text = answer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/**
 * Native 127.0.0.1 loopback pairing & encrypted transfer diagnostic section.
 */
@Composable
fun LoopbackSelfTestSection(
    loopbackRunning: Boolean,
    loopbackCopied: Boolean,
    loopbackSteps: List<String>,
    onRunLoopback: () -> Unit,
    onCopyLoopbackLogs: () -> Unit,
    title: String = "Native loopback self-test",
    description: String = "Test pairing, encrypted chunk transfer, and benchmark PUT over 127.0.0.1.",
    runLabel: String = "Run loopback test",
    runningLabel: String = "Running loopback test…",
    accent: Color = Color(0xFF64B5F6)
) {
    val feedback = LocalFeedback.current
    LobbySection(title = title, accent = accent) {
        LobbyGroupItem(index = 0, count = 1) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
                LobbyPrimaryButton(
                    text = if (loopbackRunning) runningLabel else runLabel,
                    icon = PhosphorIcons.Bold.Lightning,
                    loading = loopbackRunning,
                    enabled = !loopbackRunning,
                    onClick = {
                        feedback.playHaptic(HapticEvent.MEDIUM)
                        onRunLoopback()
                    }
                )
                if (loopbackSteps.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            feedback.selection()
                            onCopyLoopbackLogs()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape
                    ) {
                        Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (loopbackCopied) "Logs copied to clipboard" else "Copy logs")
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                loopbackSteps.forEach { step ->
                                    val stepColor = when {
                                        step.contains("✗") -> MaterialTheme.colorScheme.error
                                        step.contains("✓") -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                    Text(
                                        step,
                                        fontSize = 11.sp,
                                        fontFamily = JetBrainsMonoFamily(),
                                        color = stepColor
                                    )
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
fun AboutProjectAndSupportSections(
    brandConfig: LobbyBrandConfig,
    customLogoBitmap: ImageBitmap? = null,
    appVersion: String = "",
    onOpenUrl: (String) -> Unit
) {
    val feedback = LocalFeedback.current
    val versionTag = appVersion.trim().takeIf { it.isNotBlank() }?.let {
        if (it.startsWith("v", ignoreCase = true)) it else "v$it"
    }

    LobbySection(title = "The project", accent = Color(0xFF6366F1)) {
        LobbyGroupItem(index = 0, count = 3) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Full-width interactive logo playground
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(parseBrandColor(brandConfig.backgroundHex, Color(0xFF0B1119)))
                        .padding(horizontal = 16.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (brandConfig.logoStyle == LobbyLogoStyle.DITHERED) {
                        LobbyActiveLogoMark(
                            config = brandConfig,
                            customLogoBitmap = customLogoBitmap,
                            interactive = true,
                            customCornerRadiusDp = 26,
                            modifier = Modifier.size(144.dp)
                        )
                        Text(
                            text = "Drag across the logo",
                            fontSize = 11.sp,
                            color = parseBrandColor(brandConfig.taglineHex, Color(0xFF8B9AA8))
                        )
                    } else {
                        LobbyAnimatedLogoMark(
                            config = brandConfig,
                            customLogoBitmap = customLogoBitmap,
                            modifier = Modifier.size(124.dp)
                        )
                        Text(
                            text = brandConfig.logoStyle.title,
                            fontSize = 11.sp,
                            color = parseBrandColor(brandConfig.taglineHex, Color(0xFF8B9AA8))
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LoBBY",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        versionTag?.let { tag ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Text(
                                    text = tag,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "by Code-xed · Apache License 2.0",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Local-first file sharing over Wi-Fi and Wi-Fi Direct, with browser WebDAV access, 6-digit pairing, and parallel transfers.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }
        LobbyGroupItem(index = 1, count = 3) {
            SettingsRow(
                title = "GitHub repository",
                subtitle = "github.com/Code-xed/LoBBY",
                icon = PhosphorIcons.Bold.Code,
                accent = Color(0xFF6366F1),
                onClick = { onOpenUrl("https://github.com/Code-xed/LoBBY") }
            )
        }
        LobbyGroupItem(index = 2, count = 3) {
            SettingsRow(
                title = "Report a bug",
                subtitle = "github.com/Code-xed/LoBBY/issues",
                icon = PhosphorIcons.Bold.Question,
                accent = Color(0xFFFF6B6B),
                onClick = { onOpenUrl("https://github.com/Code-xed/LoBBY/issues") }
            )
        }
    }

    LobbySection(title = "Support LoBBY", accent = Color(0xFFFFB74D)) {
        LobbyGroupItem(index = 0, count = 1) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "LoBBY is free and open source. Support is optional.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
                LobbyBuyMeACoffeeButton(
                    onClick = {
                        feedback.selection()
                        onOpenUrl("https://buymeacoffee.com/codexed")
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .lobbyPressable(shape = RoundedCornerShape(12.dp)) {
                            onOpenUrl("https://github.com/Code-xed/LoBBY")
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.Star,
                        contentDescription = null,
                        tint = Color(0xFFFFB74D),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Star the repo on GitHub",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AboutLicensesSections(onOpenUrl: (String) -> Unit) {
    val expandedMap = remember { mutableStateMapOf<Int, Boolean>().apply { this[0] = true } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsAccordion(
            title = "Privacy & local network",
            subtitle = "No cloud, no accounts, and no analytics",
            expanded = expandedMap[0] == true,
            onToggle = { expandedMap[0] = !(expandedMap[0] ?: false) }
        ) {
            Text(
                "LoBBY does not require an account, cloud service, or analytics for local transfers. Native LAN and Direct P2P transfers are authenticated and encrypted; the optional WebDAV/browser interface is unencrypted unless you enable HTTPS/TLS. Local servers accept only loopback/LAN hostnames, reject redirects, and cap request and upload sizes. Update checks contact GitHub over HTTPS only.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Android cloud backup and device transfer exclude LoBBY security keys, Direct P2P trust state, transfer history, transfer performance state, local indexes, and the shared folder. This codebase contains no analytics or advertising integration; included third-party libraries and platform runtimes remain subject to their own licenses.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
        }

        SettingsAccordion(
            title = "Copyright & authorship",
            subtitle = "Copyright © 2026 Code-xed",
            expanded = expandedMap[1] == true,
            onToggle = { expandedMap[1] = !(expandedMap[1] ?: false) }
        ) {
            Text(
                "Copyright © 2026 Code-xed. LoBBY's original source code and project documentation are distributed under the Apache License, Version 2.0.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Third-party dependencies remain under their own licenses as listed in NOTICE and THIRD_PARTY_NOTICES.md. The LoBBY name and project identity identify this project and do not grant rights to third-party trademarks or logos.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            OutlinedButton(
                onClick = { onOpenUrl("https://github.com/Code-xed/LoBBY/blob/main/THIRD_PARTY_NOTICES.md") },
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("View third-party notices")
            }
        }

        SettingsAccordion(
            title = "Apache License 2.0",
            subtitle = "Full license terms on apache.org",
            expanded = expandedMap[2] == true,
            onToggle = { expandedMap[2] = !(expandedMap[2] ?: false) },
            badge = {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Text(
                        "Apache-2.0",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        ) {
            Text(
                "Licensed under the Apache License, Version 2.0. You may use, modify, and distribute this software in compliance with the License. The software is provided on an \"AS IS\" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "See LICENSE and NOTICE in the repository for the full license and attribution terms.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            OutlinedButton(
                onClick = { onOpenUrl("https://www.apache.org/licenses/LICENSE-2.0") },
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Read Apache License 2.0")
            }
        }
    }
}

@Composable
fun AboutAcknowledgementsSection(onOpenUrl: (String) -> Unit) {
    data class CreditItem(val name: String, val license: String, val role: String, val url: String)
    val credits = listOf(
        CreditItem("Kotlin standard library 2.0.21", "Apache-2.0", "Kotlin runtime and standard library for Android, desktop, and shared modules.", "https://kotlinlang.org"),
        CreditItem("kotlinx.coroutines (core and Swing) 1.9.0", "Apache-2.0", "Coroutines and structured concurrency for shared and desktop code.", "https://github.com/Kotlin/kotlinx.coroutines"),
        CreditItem("Compose Multiplatform 1.7.3", "Apache-2.0", "Shared Compose runtime, Foundation, Material 3, Resources, and Desktop UI.", "https://github.com/JetBrains/compose-multiplatform"),
        CreditItem("Compose Phosphor Icons 1.0.0", "MIT", "Crisp multiplatform vector icon set used across LoBBY.", "https://github.com/adamglin0/compose-phosphor-icon"),
        CreditItem("AndroidX Core KTX 1.15.0", "Apache-2.0", "Core Android Kotlin extensions and compatibility helpers.", "https://developer.android.com/jetpack/androidx/releases/core"),
        CreditItem("AndroidX DocumentFile 1.0.1", "Apache-2.0", "Scoped Storage Access Framework (SAF) file and folder handling.", "https://developer.android.com/jetpack/androidx/releases/documentfile"),
        CreditItem("AndroidX Activity Compose 1.10.0", "Apache-2.0", "Activity Compose integration and edge-to-edge system bars.", "https://developer.android.com/jetpack/androidx/releases/activity"),
        CreditItem("Jetpack Compose UI & Material 3", "Apache-2.0", "Compose BOM 2025.01.00 declarative UI, animations, and Material 3 components.", "https://developer.android.com/jetpack/compose"),
        CreditItem("jmDNS 3.5.9", "Apache-2.0", "Local network mDNS service discovery.", "https://github.com/jmdns/jmdns"),
        CreditItem("NanoHTTPD 2.3.1", "BSD-3-Clause", "Embedded HTTP server for local browser and native transfers.", "https://github.com/NanoHttpd/nanohttpd"),
        CreditItem("org.json 20240303", "Public Domain", "JSON parsing and serialization helpers.", "https://github.com/stleary/JSON-java"),
        CreditItem("ZXing Core 3.5.3", "Apache-2.0", "QR code matrix generation for browser connection links.", "https://github.com/zxing/zxing"),
        CreditItem("JNA 5.15.0", "Apache-2.0 / LGPL-2.1+", "Native library loading for the Direct P2P bindings.", "https://github.com/java-native-access/jna"),
        CreditItem("Direct P2P native crates", "Multiple licenses", "BLAKE3, RustCrypto, iroh, n0, thiserror, Tokio, and UniFFI compiled into the bundled native P2P libraries.", "https://github.com/Code-xed/LoBBY/blob/main/THIRD_PARTY_NOTICES.md"),
        CreditItem("Bundled WebDAV/browser UI", "MIT / ISC", "Offline React, React DOM, and Lucide React interface served by Android and desktop apps.", "https://github.com/Code-xed/LoBBY/blob/main/THIRD_PARTY_NOTICES.md"),
        CreditItem("Full third-party notices", "Multiple licenses", "Bundled OpenJDK/Skiko runtime notes, complete direct-dependency attribution, and license text links.", "https://github.com/Code-xed/LoBBY/blob/main/THIRD_PARTY_NOTICES.md")
    )
    val expandedMap = remember { mutableStateMapOf<Int, Boolean>() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        credits.forEachIndexed { index, credit ->
            SettingsAccordion(
                title = credit.name,
                subtitle = credit.role,
                expanded = expandedMap[index] == true,
                onToggle = { expandedMap[index] = !(expandedMap[index] ?: false) },
                badge = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Text(
                            credit.license,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            ) {
                Text(
                    "Distributed under ${credit.license}. Source and license notice:",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                OutlinedButton(
                    onClick = { onOpenUrl(credit.url) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("View project")
                }
            }
        }
    }
}

/**
 * Branded Buy Me a Coffee button with native vector steaming cup emblem.
 */
@Composable
fun LobbyBuyMeACoffeeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = if (spec.isGlass) RoundedCornerShape(16.dp) else CircleShape
    val bmcYellow = Color(0xFFFFDD00)
    val bmcInk = Color(0xFF141414)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .lobbyPressable(shape = shape, onClick = onClick),
        shape = shape,
        color = bmcYellow,
        contentColor = bmcInk
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            BuyMeACoffeeCupIcon(
                inkColor = bmcInk,
                heartColor = Color(0xFFFF5E5B),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Buy Me a Coffee",
                color = bmcInk,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun BuyMeACoffeeCupIcon(
    inkColor: Color,
    heartColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val strokeW = (w * 0.085f).coerceAtLeast(1.4f)

        // Steam wisps
        val steam1 = Path().apply {
            moveTo(w * 0.34f, h * 0.24f)
            quadraticTo(w * 0.28f, h * 0.14f, w * 0.36f, h * 0.06f)
        }
        val steam2 = Path().apply {
            moveTo(w * 0.54f, h * 0.24f)
            quadraticTo(w * 0.48f, h * 0.14f, w * 0.56f, h * 0.06f)
        }
        drawPath(steam1, color = inkColor, style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round))
        drawPath(steam2, color = inkColor, style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round))

        // Cup rim
        drawRoundRect(
            color = inkColor,
            topLeft = Offset(w * 0.14f, h * 0.30f),
            size = Size(w * 0.58f, h * 0.11f),
            style = Stroke(width = strokeW, join = StrokeJoin.Round)
        )

        // Cup body
        val cup = Path().apply {
            moveTo(w * 0.18f, h * 0.41f)
            lineTo(w * 0.24f, h * 0.88f)
            quadraticTo(w * 0.43f, h * 0.94f, w * 0.62f, h * 0.88f)
            lineTo(w * 0.68f, h * 0.41f)
            close()
        }
        drawPath(cup, color = inkColor, style = Stroke(width = strokeW, join = StrokeJoin.Round))

        // Right handle
        val handle = Path().apply {
            moveTo(w * 0.68f, h * 0.48f)
            cubicTo(w * 0.88f, h * 0.46f, w * 0.88f, h * 0.72f, w * 0.65f, h * 0.72f)
        }
        drawPath(handle, color = inkColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))

        // Signature heart inside cup
        val heart = Path().apply {
            moveTo(w * 0.43f, h * 0.74f)
            cubicTo(w * 0.32f, h * 0.65f, w * 0.32f, h * 0.54f, w * 0.39f, h * 0.54f)
            cubicTo(w * 0.415f, h * 0.54f, w * 0.43f, h * 0.565f, w * 0.43f, h * 0.58f)
            cubicTo(w * 0.43f, h * 0.565f, w * 0.445f, h * 0.54f, w * 0.47f, h * 0.54f)
            cubicTo(w * 0.54f, h * 0.54f, w * 0.54f, h * 0.65f, w * 0.43f, h * 0.74f)
            close()
        }
        drawPath(heart, color = heartColor)
    }
}
