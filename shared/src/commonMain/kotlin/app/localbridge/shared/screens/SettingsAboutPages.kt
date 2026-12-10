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
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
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
    developerOptionsEnabled: Boolean,
    onToggleDeveloperOptions: (Boolean) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "About LoBBY",
        subtitle = "Local-first file sharing by Code-xed · Apache License 2.0.",
        eyebrow = "ABOUT",
        icon = PhosphorIcons.Bold.Info,
        accent = Color(0xFF64B5F6),
        onBack = onBack
    ) {
        AboutProjectAndSupportSections(
            brandConfig = brandConfig,
            customLogoBitmap = customLogoBitmap,
            onOpenUrl = onOpenUrl
        )

        LobbySection(title = "Help, legal & diagnostics", accent = Color(0xFF5B7CFA)) {
            LobbyGroupItem(index = 0, count = 4) {
                SettingsRow(
                    title = "Help & troubleshooting",
                    subtitle = "FAQs, connecting phones, and browser fallback tips",
                    icon = PhosphorIcons.Bold.Question,
                    accent = Color(0xFF64B5F6),
                    onClick = { onSelectCategory("about_help") }
                )
            }
            LobbyGroupItem(index = 1, count = 4) {
                SettingsRow(
                    title = "Licenses & privacy",
                    subtitle = "Privacy notice, copyright & Apache License 2.0",
                    icon = PhosphorIcons.Bold.ShieldCheck,
                    accent = Color(0xFF5B7CFA),
                    onClick = { onSelectCategory("about_licenses") }
                )
            }
            LobbyGroupItem(index = 2, count = 4) {
                SettingsRow(
                    title = "Open-source acknowledgements",
                    subtitle = "Third-party libraries and licenses used in LoBBY",
                    icon = PhosphorIcons.Bold.BookOpen,
                    accent = Color(0xFF5B7CFA),
                    onClick = { onSelectCategory("about_acknowledgements") }
                )
            }
            LobbyGroupItem(index = 3, count = 4) {
                SettingsRow(
                    title = "Loopback test & reset",
                    subtitle = "Local 127.0.0.1 transfer self-test and restore defaults",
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
                    subtitle = if (developerOptionsEnabled) {
                        "Brand & assets and UI Testing Lab are visible in Settings."
                    } else {
                        "Reveal Brand & Asset Studio and UI Testing Lab in Settings."
                    },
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
        subtitle = "Frequently asked questions and connection tips.",
        eyebrow = "HELP",
        icon = PhosphorIcons.Bold.Question,
        accent = Color(0xFF64B5F6),
        onBack = onBack,
        footerTip = "Internet access is not required for local Wi-Fi or hotspot transfers."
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
        subtitle = "Privacy notice, copyright, and Apache License 2.0.",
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
        title = "Open-source acknowledgements",
        subtitle = "Libraries and third-party notices used inside LoBBY.",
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
    onBack: () -> Unit
) {
    val feedback = LocalFeedback.current
    var confirmResetDialog by remember { mutableStateOf(false) }

    SettingsCategoryPage(
        title = "Loopback & reset",
        subtitle = "Local 127.0.0.1 transfer self-test and settings reset.",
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

        LobbySection(title = "Debug & file selector cache", accent = Color(0xFF25C7B2)) {
            LobbyGroupItem(index = 0, count = 1) {
                SettingsToggle(
                    title = "Persist file index & scroll state",
                    subtitle = "Caches folder listings, thumbnails (~5 MB LRU max), and scroll positions. Turn off to free caches immediately.",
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
                    title = "Reset appearance, sound and haptic settings",
                    subtitle = "Restores theme, sound, haptic, and motion defaults (keeps Circuit Flash, trust & storage).",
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
            text = { Text("Resets theme, progress style, sounds, haptics, and motion toggles to defaults. Your Circuit Flash customizer, paired devices, transfer tuning, and folders will be kept.") },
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
