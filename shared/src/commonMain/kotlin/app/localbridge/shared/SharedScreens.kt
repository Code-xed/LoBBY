package app.localbridge.shared

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.brand.LobbyAnimatedLogoMark
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.brand.LobbyDitheredLogo
import app.localbridge.shared.brand.parseBrandColor
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.components.SettingsSelectable
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.fill.Gear
import com.adamglin.phosphoricons.fill.ShieldCheck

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
 * Revamped Help & About subpages styled with [SettingsCategoryPage], [LobbySection],
 * [LobbyGroupItem], and [LobbyPrimaryButton], consistent with the redesigned Settings UI.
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
    brandConfig: LobbyBrandConfig = LobbyBrandConfig(),
    modifier: Modifier = Modifier
) {
    val feedback = LocalFeedback.current
    val isHelp = page == "help"

    Column(
        modifier
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .padding(top = 18.dp, bottom = 140.dp)
    ) {
        SettingsCategoryPage(
            title = if (isHelp) "Help & troubleshooting" else "About LoBBY",
            subtitle = if (isHelp) {
                "Local network setup tips and native 127.0.0.1 loopback diagnostics."
            } else {
                "Local-first file sharing by Code-xed · Apache License 2.0."
            },
            eyebrow = if (isHelp) "HELP" else "ABOUT",
            icon = if (isHelp) PhosphorIcons.Bold.Broadcast else PhosphorIcons.Fill.Gear,
            accent = if (isHelp) Color(0xFF64B5F6) else Color(0xFF5B7CFA),
            onBack = onBackToSettings,
            footerTip = if (isHelp) {
                "Internet access is not required for local Wi-Fi or hotspot transfers."
            } else {
                "See THIRD_PARTY_NOTICES.md for additional dependency notices."
            }
        ) {
            if (isHelp) {
                val helpTopics = listOf(
                    "Connect devices" to "For now, connect both devices to the same Wi-Fi network or to the same manually created hotspot. Internet access is not required.",
                    "Device discovery" to "Turn on LoBBY on the receiving device so it can advertise its service. On the sending device, tap the discovered device or share files to LoBBY from Android’s Share menu.",
                    "Can't find another device?" to "Check that both devices are on the same network, that the router allows communication between clients, and that local-network access is not blocked by a guest network or firewall.",
                    "Browser compatibility" to "If the other device does not have a LoBBY app, use the displayed local address or scan the connection QR code in a browser on the same network.",
                    "Hotspot setup" to "You can create a hotspot manually in Android Settings and connect the other device. Automatic temporary hotspot setup and QR-based Wi-Fi joining are planned connection options, not yet enabled in this build."
                )
                LobbySection(title = "Troubleshooting", accent = Color(0xFF64B5F6)) {
                    helpTopics.forEachIndexed { index, (heading, body) ->
                        LobbyGroupItem(index = index, count = helpTopics.size) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(heading, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }

                LobbySection(title = "Native loopback self-test", accent = Color(0xFF64B5F6)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "Test native pairing, encrypted chunked transfer, and benchmark PUT on this device over 127.0.0.1 without needing a second phone.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp
                            )
                            LobbyPrimaryButton(
                                text = if (loopbackRunning) "Running loopback test…" else "Run loopback test",
                                icon = PhosphorIcons.Bold.Broadcast,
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
            } else {
                AboutProjectAndSupportSections(brandConfig = brandConfig, onOpenUrl = onOpenUrl)
                AboutLicensesSections(onOpenUrl = onOpenUrl)
                AboutAcknowledgementsSection(onOpenUrl = onOpenUrl)
            }
        }
    }
}

@Composable
fun AboutProjectAndSupportSections(
    brandConfig: LobbyBrandConfig,
    onOpenUrl: (String) -> Unit
) {
    val feedback = LocalFeedback.current

    LobbySection(title = "Brand identity", accent = Color(0xFF25C7B2)) {
        LobbyGroupItem(index = 0, count = 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(parseBrandColor(brandConfig.backgroundHex, Color(0xFF0B1119)))
                    .padding(vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (brandConfig.dither.enabled) {
                    LobbyDitheredLogo(
                        config = brandConfig,
                        interactive = true,
                        modifier = Modifier.size(136.dp)
                    )
                    Text(
                        text = "Touch or drag across the dithered logo to scatter particles",
                        fontSize = 11.sp,
                        color = parseBrandColor(brandConfig.taglineHex, Color(0xFF8B9AA8))
                    )
                } else {
                    LobbyAnimatedLogoMark(
                        config = brandConfig,
                        modifier = Modifier.size(110.dp)
                    )
                }
            }
        }
    }

    LobbySection(title = "The project", accent = Color(0xFF5B7CFA)) {
        LobbyGroupItem(index = 0, count = 2) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LoBBY by Code-xed is a local-first file sharing project. Its direction is a shared, cross-platform transfer protocol with platform-specific networking adapters for Android, iOS and desktop systems.")
                Text(
                    "Android builds provide local HTTP and mDNS discovery, secure paired native transfers with receiver approval, parallel chunk scheduling and a browser compatibility interface.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }
        LobbyGroupItem(index = 1, count = 2) {
            SettingsRow(
                title = "View LoBBY on GitHub",
                subtitle = "github.com/Code-xed/Local-Bridge",
                icon = PhosphorIcons.Bold.PaperPlaneTilt,
                accent = Color(0xFF5B7CFA),
                onClick = { onOpenUrl("https://github.com/Code-xed/Local-Bridge") }
            )
        }
    }

    LobbySection(title = "Support LoBBY", accent = Color(0xFFFFB74D)) {
        LobbyGroupItem(index = 0, count = 1) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "LoBBY is free to use. If you want to support its continued development, contributions are entirely optional and do not unlock features.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
                LobbyBuyMeACoffeeButton(
                    onClick = {
                        feedback.selection()
                        onOpenUrl("https://buymeacoffee.com/codexed")
                    }
                )
            }
        }
    }
}

@Composable
fun AboutLicensesSections(onOpenUrl: (String) -> Unit) {
    LobbySection(title = "Privacy & license", accent = Color(0xFF5B7CFA)) {
        LobbyGroupItem(index = 0, count = 3) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Privacy and network access", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text("LoBBY does not require an account or cloud service for local transfers. Browser uploads use local HTTP without encryption — only enable WebDAV mode on a trusted network and stop sharing when finished.")
                Text(
                    "This codebase contains no analytics or advertising integration. Android and included open-source libraries remain subject to their own platform and license terms.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }
        LobbyGroupItem(index = 1, count = 3) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Copyright", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text("Copyright © 2026 Code-xed. LoBBY's original source code and project documentation are distributed under the Apache License, Version 2.0.")
            }
        }
        LobbyGroupItem(index = 2, count = 3) {
            SettingsRow(
                title = "Read Apache License 2.0",
                subtitle = "apache.org/licenses/LICENSE-2.0",
                icon = PhosphorIcons.Fill.ShieldCheck,
                accent = Color(0xFF5B7CFA),
                onClick = { onOpenUrl("https://www.apache.org/licenses/LICENSE-2.0") }
            )
        }
    }
}

@Composable
fun AboutAcknowledgementsSection(onOpenUrl: (String) -> Unit) {
    val credits = listOf(
        Triple("NanoHTTPD 2.3.1", "BSD 3-Clause", "https://github.com/NanoHttpd/nanohttpd"),
        Triple("AndroidX Core KTX 1.15.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/core"),
        Triple("AndroidX DocumentFile 1.0.1", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/documentfile"),
        Triple("AndroidX Activity Compose 1.10.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/activity"),
        Triple("Jetpack Compose UI and Material 3", "Apache-2.0", "https://developer.android.com/jetpack/compose"),
        Triple("ZXing Core 3.5.3", "Apache-2.0", "https://github.com/zxing/zxing"),
        Triple("Compose Phosphor Icons 1.0.0", "MIT", "https://github.com/adamglin0/compose-phosphor-icon")
    )
    LobbySection(title = "Third-party libraries", accent = Color(0xFF5B7CFA)) {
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
                            "Open",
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
