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
import app.localbridge.shared.components.SettingsCategoryPage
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
import com.adamglin.phosphoricons.bold.Info
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Question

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
    customLogoBitmap: ImageBitmap? = null,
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
            icon = if (isHelp) PhosphorIcons.Bold.Question else PhosphorIcons.Bold.Info,
            accent = if (isHelp) Color(0xFF64B5F6) else Color(0xFF5B7CFA),
            onBack = onBackToSettings,
            footerTip = if (isHelp) {
                "Internet access is not required for local Wi-Fi or hotspot transfers."
            } else {
                "See THIRD_PARTY_NOTICES.md for additional dependency notices."
            }
        ) {
            if (isHelp) {
                HelpFaqSections()
            } else {
                AboutProjectAndSupportSections(
                    brandConfig = brandConfig,
                    customLogoBitmap = customLogoBitmap,
                    onOpenUrl = onOpenUrl
                )
                AboutLicensesSections(onOpenUrl = onOpenUrl)
                AboutAcknowledgementsSection(onOpenUrl = onOpenUrl)
            }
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
            "Connect both devices to the same Wi-Fi network or to a hotspot created on one phone, then turn on LoBBY using the power icon inside the radar. Internet access is not needed."
        ),
        Triple(
            "Why isn't the other phone showing up?",
            "Checks for nearby discovery & router isolation",
            "Make sure LoBBY is turned on on both devices, Nearby Devices / Location permission is granted, and you aren't on a public/guest Wi-Fi that blocks device-to-device discovery."
        ),
        Triple(
            "How do I send to someone without the LoBBY app?",
            "Using Browser & WebDAV mode",
            "On the Home screen, turn on WebDAV & Browser access. A local address and QR code appear—scan or open that address in the other device's web browser."
        ),
        Triple(
            "How can I get faster transfer speeds?",
            "5 GHz links & direct transfers",
            "When possible, connect via 5 GHz Wi-Fi or a 5 GHz hotspot instead of 2.4 GHz, or switch the radar mode pill to Wi-Fi Direct 5G. You can also run a speed benchmark under Settings -> Transfers."
        ),
        Triple(
            "Where are received files saved?",
            "Shared folder & storage permissions",
            "Completed files go straight into your selected shared folder (usually Downloads/LoBBY) and are listed in Transfer History so you can open or re-share them anytime."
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
    onCopyLoopbackLogs: () -> Unit
) {
    val feedback = LocalFeedback.current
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
                if (brandConfig.logoStyle == LobbyLogoStyle.DITHERED) {
                    LobbyActiveLogoMark(
                        config = brandConfig,
                        customLogoBitmap = customLogoBitmap,
                        interactive = true,
                        customCornerRadiusDp = 24,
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
                        customLogoBitmap = customLogoBitmap,
                        modifier = Modifier.size(110.dp)
                    )
                    Text(
                        text = "Active logo style: ${brandConfig.logoStyle.title}",
                        fontSize = 11.sp,
                        color = parseBrandColor(brandConfig.taglineHex, Color(0xFF8B9AA8))
                    )
                }
            }
        }
    }

    LobbySection(title = "The project", accent = Color(0xFF5B7CFA)) {
        LobbyGroupItem(index = 0, count = 3) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LoBBY by Code-xed is a local-first file sharing project. Its direction is a shared, cross-platform transfer protocol with platform-specific networking adapters for Android, iOS and desktop systems.")
                Text(
                    "Android builds provide local HTTP and mDNS discovery, secure paired native transfers with receiver approval, parallel chunk scheduling and a browser compatibility interface.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }
        LobbyGroupItem(index = 1, count = 3) {
            SettingsRow(
                title = "View LoBBY on GitHub",
                subtitle = "github.com/Code-xed/LoBBY",
                icon = PhosphorIcons.Bold.Code,
                accent = Color(0xFF5B7CFA),
                onClick = { onOpenUrl("https://github.com/Code-xed/LoBBY") }
            )
        }
        LobbyGroupItem(index = 2, count = 3) {
            SettingsRow(
                title = "Report a bug",
                subtitle = "Open github.com/Code-xed/LoBBY/issues",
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
    val expandedMap = remember { mutableStateMapOf<Int, Boolean>().apply { this[0] = true } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsAccordion(
            title = "Privacy & local network",
            subtitle = "No cloud, no accounts, and no analytics",
            expanded = expandedMap[0] == true,
            onToggle = { expandedMap[0] = !(expandedMap[0] ?: false) }
        ) {
            Text(
                "LoBBY does not require an account or cloud service for local transfers. Browser uploads use local HTTP without encryption — only enable WebDAV mode on a trusted network and stop sharing when finished.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "This codebase contains no analytics or advertising integration. Android and included open-source libraries remain subject to their own platform and license terms.",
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
                "Licensed under the Apache License, Version 2.0. You may use, modify, and distribute this software in compliance with the License.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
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
        CreditItem("NanoHTTPD 2.3.1", "BSD 3-Clause", "Embedded HTTP server for local browser and native transfers.", "https://github.com/NanoHttpd/nanohttpd"),
        CreditItem("AndroidX Core KTX 1.15.0", "Apache-2.0", "Core Android Kotlin extensions and compatibility helpers.", "https://developer.android.com/jetpack/androidx/releases/core"),
        CreditItem("AndroidX DocumentFile 1.0.1", "Apache-2.0", "Scoped Storage Access Framework (SAF) file and folder handling.", "https://developer.android.com/jetpack/androidx/releases/documentfile"),
        CreditItem("AndroidX Activity Compose 1.10.0", "Apache-2.0", "Activity Compose integration and edge-to-edge system bars.", "https://developer.android.com/jetpack/androidx/releases/activity"),
        CreditItem("Jetpack Compose UI & Material 3", "Apache-2.0", "Cross-platform declarative UI, animations, and adaptive components.", "https://developer.android.com/jetpack/compose"),
        CreditItem("ZXing Core 3.5.3", "Apache-2.0", "QR code matrix generation for browser connection links.", "https://github.com/zxing/zxing"),
        CreditItem("Compose Phosphor Icons 1.0.0", "MIT", "Crisp multiplatform vector icon set used across LoBBY.", "https://github.com/adamglin0/compose-phosphor-icon")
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
