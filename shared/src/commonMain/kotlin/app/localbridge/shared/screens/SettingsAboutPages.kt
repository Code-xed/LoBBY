package app.localbridge.shared.screens

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import app.localbridge.shared.AboutAcknowledgementsSection
import app.localbridge.shared.AboutLicensesSections
import app.localbridge.shared.AboutProjectAndSupportSections
import app.localbridge.shared.HelpFaqSections
import app.localbridge.shared.LoopbackSelfTestSection
import app.localbridge.shared.RemoteP2pDiagnosticsProvider
import app.localbridge.shared.RemoteP2pDiagnosticsSection
import app.localbridge.shared.UnavailableRemoteP2pDiagnosticsProvider
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyExpressiveShape
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.updater.AppUpdaterController
import app.localbridge.shared.updater.AppUpdaterSettingsSection
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.BookOpen
import com.adamglin.phosphoricons.bold.Code
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Gear
import com.adamglin.phosphoricons.bold.Info
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Lock
import com.adamglin.phosphoricons.bold.Question
import com.adamglin.phosphoricons.bold.ShieldCheck

@Composable
internal fun SettingsAboutPage(
    brandConfig: LobbyBrandConfig,
    customLogoBitmap: ImageBitmap?,
    appVersion: String = "",
    developerOptionsEnabled: Boolean,
    onToggleDeveloperOptions: (Boolean) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onBack: () -> Unit,
    updaterController: AppUpdaterController? = null
) {
    val heroSubtitle = if (appVersion.isNotBlank()) {
        "Version ${appVersion.trim().removePrefix("v")} · Apache License 2.0"
    } else {
        "Local file sharing · Apache License 2.0"
    }
    SettingsCategoryPage(
        title = "About LoBBY",
        subtitle = heroSubtitle,
        eyebrow = "ABOUT",
        icon = PhosphorIcons.Bold.Info,
        accent = Color(0xFF6366F1),
        tileShape = LobbyExpressiveShape.COOKIE_9,
        onBack = onBack
    ) {
        AboutProjectAndSupportSections(
            brandConfig = brandConfig,
            customLogoBitmap = customLogoBitmap,
            appVersion = appVersion,
            onOpenUrl = onOpenUrl
        )

        if (updaterController != null) {
            AppUpdaterSettingsSection(controller = updaterController)
        }

        LobbySection(title = "Help, legal & diagnostics", accent = Color(0xFF5B7CFA)) {
            LobbyGroupItem(index = 0, count = 4) {
                SettingsRow(
                    title = "Help & troubleshooting",
                    subtitle = "FAQ & connection tips",
                    icon = PhosphorIcons.Bold.Question,
                    accent = Color(0xFF64B5F6),
                    onClick = { onSelectCategory("about_help") }
                )
            }
            LobbyGroupItem(index = 1, count = 4) {
                SettingsRow(
                    title = "Licenses & privacy",
                    subtitle = "Privacy & Apache License 2.0",
                    icon = PhosphorIcons.Bold.ShieldCheck,
                    accent = Color(0xFF5B7CFA),
                    onClick = { onSelectCategory("about_licenses") }
                )
            }
            LobbyGroupItem(index = 2, count = 4) {
                SettingsRow(
                    title = "Open-source acknowledgements",
                    subtitle = "Libraries used in LoBBY",
                    icon = PhosphorIcons.Bold.BookOpen,
                    accent = Color(0xFF5B7CFA),
                    onClick = { onSelectCategory("about_acknowledgements") }
                )
            }
            LobbyGroupItem(index = 3, count = 4) {
                SettingsRow(
                    title = "Loopback test & reset",
                    subtitle = "Self-test, cache & defaults",
                    icon = PhosphorIcons.Bold.Lightning,
                    accent = Color(0xFFFF6B6B),
                    onClick = { onSelectCategory("about_diagnostics") }
                )
            }
        }

        LobbySection(title = "Developer", accent = Color(0xFFFF9F43)) {
            LobbyGroupItem(index = 0, count = 1) {
                SettingsToggle(
                    title = "Developer options",
                    subtitle = "Show Brand Studio & UI Testing Lab in Settings",
                    checked = developerOptionsEnabled,
                    onCheckedChange = onToggleDeveloperOptions,
                    icon = PhosphorIcons.Bold.Code,
                    accent = Color(0xFFFF9F43)
                )
            }
        }
    }
}

@Composable
internal fun SettingsAboutHelpPage(onBack: () -> Unit) {
    SettingsCategoryPage(
        title = "Help & troubleshooting",
        subtitle = "FAQ & connection tips",
        eyebrow = "HELP",
        icon = PhosphorIcons.Bold.Question,
        accent = Color(0xFF64B5F6),
        onBack = onBack
    ) {
        HelpFaqSections()
    }
}

@Composable
internal fun SettingsAboutLicensesPage(
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Licenses & privacy",
        subtitle = "",
        eyebrow = "LEGAL",
        icon = PhosphorIcons.Bold.Lock,
        accent = Color(0xFF5B7CFA),
        onBack = onBack
    ) {
        AboutLicensesSections(onOpenUrl = onOpenUrl)
    }
}

@Composable
internal fun SettingsAboutAcknowledgementsPage(
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Acknowledgements",
        subtitle = "",
        eyebrow = "CREDITS",
        icon = PhosphorIcons.Bold.BookOpen,
        accent = Color(0xFF5B7CFA),
        onBack = onBack,
        footerTip = "See THIRD_PARTY_NOTICES.md for full notice text."
    ) {
        AboutAcknowledgementsSection(onOpenUrl = onOpenUrl)
    }
}

@Composable
internal fun SettingsAboutDiagnosticsPage(
    loopbackRunning: Boolean,
    loopbackCopied: Boolean,
    loopbackSteps: List<String>,
    fileSelectorPersistenceEnabled: Boolean,
    onRunLoopback: () -> Unit,
    onCopyLoopbackLogs: () -> Unit,
    onToggleFileSelectorPersistence: (Boolean) -> Unit,
    onResetAppearanceAndFeedback: () -> Unit,
    remoteP2pDiagnostics: RemoteP2pDiagnosticsProvider = UnavailableRemoteP2pDiagnosticsProvider,
    onCopyRemoteP2pLogs: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val feedback = LocalFeedback.current
    var confirmResetDialog by remember { mutableStateOf(false) }

    SettingsCategoryPage(
        title = "Loopback & reset",
        subtitle = "",
        eyebrow = "DIAGNOSTICS",
        icon = PhosphorIcons.Bold.Lightning,
        accent = Color(0xFF64B5F6),
        onBack = onBack
    ) {
        LoopbackSelfTestSection(
            loopbackRunning = loopbackRunning,
            loopbackCopied = loopbackCopied,
            loopbackSteps = loopbackSteps,
            onRunLoopback = onRunLoopback,
            onCopyLoopbackLogs = onCopyLoopbackLogs
        )

        RemoteP2pDiagnosticsSection(
            provider = remoteP2pDiagnostics,
            onCopyLogs = onCopyRemoteP2pLogs
        )

        LobbySection(title = "File selector cache", accent = Color(0xFF25C7B2)) {
            LobbyGroupItem(index = 0, count = 1) {
                SettingsToggle(
                    title = "Cache folder index & scroll state",
                    subtitle = "Save folder listings and thumbnails (up to ~5 MB)",
                    icon = PhosphorIcons.Bold.FolderOpen,
                    accent = Color(0xFF25C7B2),
                    checked = fileSelectorPersistenceEnabled,
                    onCheckedChange = onToggleFileSelectorPersistence
                )
            }
        }

        LobbySection(title = "Reset settings", accent = Color(0xFFFF6B6B)) {
            LobbyGroupItem(index = 0, count = 1) {
                SettingsRow(
                    title = "Reset appearance, sound & haptics",
                    subtitle = "Keeps paired devices, tuning, and folders",
                    icon = PhosphorIcons.Bold.Gear,
                    accent = Color(0xFFFF6B6B),
                    onClick = { confirmResetDialog = true }
                )
            }
        }
    }

    if (confirmResetDialog) {
        LobbyDialog(
            onDismissRequest = { confirmResetDialog = false },
            title = { Text("Reset appearance & feedback?") },
            text = { Text("Resets theme, progress style, sounds, haptics, and motion to defaults. Paired devices and folders stay intact.") },
            confirmButton = {
                Button(onClick = {
                    feedback.playHaptic(HapticEvent.WARNING, preview = true)
                    onResetAppearanceAndFeedback()
                    confirmResetDialog = false
                }) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetDialog = false }) { Text("Cancel") }
            }
        )
    }
}
