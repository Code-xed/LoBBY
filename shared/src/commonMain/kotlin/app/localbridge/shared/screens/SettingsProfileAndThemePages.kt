package app.localbridge.shared.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.LocalProfile
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.brand.LobbyBrandStudioContent
import app.localbridge.shared.brand.LobbyLauncherIcon
import app.localbridge.shared.brand.LobbyLogoAndIconSwitcherSection
import app.localbridge.shared.components.AppearanceOptionRow
import app.localbridge.shared.components.AppearanceSummaryRow
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyExpressiveShape
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.components.PalettePickerRow
import app.localbridge.shared.components.PaletteSwatchTile
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsPickerSheet
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.components.ThemeModePickerRow
import app.localbridge.shared.components.ThemePickerRow
import app.localbridge.shared.components.ThemePreviewTile
import app.localbridge.shared.components.paletteSwatchColors
import app.localbridge.shared.components.profileAvatarSwatchColor
import app.localbridge.shared.design.LobbyDesignFamily
import app.localbridge.shared.design.LobbyPaletteCollections
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.withPalette
import app.localbridge.shared.design.tokens.ThemeTokenImporter
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.home.CircuitFlashCustomizer
import app.localbridge.shared.home.CircuitFlashSettings
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Aperture
import com.adamglin.phosphoricons.bold.PaintBrush
import com.adamglin.phosphoricons.bold.Palette
import com.adamglin.phosphoricons.bold.Sparkle
import com.adamglin.phosphoricons.bold.Swatches
import com.adamglin.phosphoricons.bold.User

@Composable
internal fun SettingsAppearancePage(
    availableThemes: List<LobbyThemeDefinition>,
    activeThemeId: String,
    activePaletteId: String = LobbyPaletteCollections.ID_THEME_DEFAULT,
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    radarStyle: RadarStyle,
    matchRadarAccent: Boolean,
    circuitFlashSettings: CircuitFlashSettings,
    progressBarStyle: ProgressBarStyle,
    brandConfig: LobbyBrandConfig,
    customLogoBitmap: ImageBitmap?,
    developerOptionsEnabled: Boolean,
    pendingThemeImportText: String?,
    onConsumePendingThemeImportText: () -> Unit,
    onSelectTheme: (LobbyThemeDefinition) -> Unit,
    onSelectPalette: (String) -> Unit = {},
    onImportCustomTheme: (LobbyThemeDefinition) -> Unit,
    onImportCustomThemes: ((List<LobbyThemeDefinition>) -> Unit)?,
    onDeleteCustomTheme: (String) -> Unit,
    onCopyThemeJson: (String) -> Unit,
    onPickThemeFile: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectRadarStyle: (RadarStyle) -> Unit,
    onToggleMatchRadarAccent: (Boolean) -> Unit,
    onUpdateCircuitFlashSettings: (CircuitFlashSettings) -> Unit,
    onSelectProgressStyle: (ProgressBarStyle) -> Unit,
    onUpdateBrandConfig: (LobbyBrandConfig) -> Unit,
    onPickCustomLogo: () -> Unit,
    onClearCustomLogo: () -> Unit,
    onSelectLauncherIcon: (LobbyLauncherIcon) -> Unit,
    onOpenBrandStudio: () -> Unit,
    onOpenCircuitFlash: () -> Unit = {},
    onBack: () -> Unit
) {
    var showThemeImportSheet by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showPalettePicker by remember { mutableStateOf(false) }
    var showThemeModePicker by remember { mutableStateOf(false) }
    var showRadarStylePicker by remember { mutableStateOf(false) }
    var showProgressStylePicker by remember { mutableStateOf(false) }
    var importThemeName by remember { mutableStateOf("") }
    var importThemeRaw by remember { mutableStateOf("") }
    var importBaseFamily by remember { mutableStateOf(LobbyDesignFamily.MATERIAL_3) }
    var importError by remember { mutableStateOf<String?>(null) }
    var copiedThemeJson by remember { mutableStateOf(false) }

    LaunchedEffect(pendingThemeImportText) {
        if (!pendingThemeImportText.isNullOrBlank()) {
            importThemeRaw = pendingThemeImportText
            importError = null
            showThemeImportSheet = true
            onConsumePendingThemeImportText()
        }
    }

    val customThemesOnly = availableThemes.filter { it.sourceFormat != "builtin" }
    val activeTheme = LobbyThemeRegistry.resolveDefinition(activeThemeId, customThemesOnly)
    val paletteId = LobbyPaletteCollections.normalizeId(activePaletteId)
    val activePalette = LobbyPaletteCollections.byId(paletteId)
    val exportTheme = activeTheme.withPalette(paletteId)

    SettingsCategoryPage(
        title = "Appearance",
        subtitle = "Themes, radar & progress bar",
        eyebrow = "VISUALS",
        icon = PhosphorIcons.Bold.Palette,
        accent = Color(0xFFA855F7),
        tileShape = LobbyExpressiveShape.FLOWER_6,
        onBack = onBack
    ) {
        LobbySection(title = "Theme & design system", accent = Color(0xFF5B7CFA)) {
            LobbyGroupItem(index = 0, count = 4) {
                AppearanceSummaryRow(
                    label = "Theme",
                    value = activeTheme.name,
                    onClick = { showThemePicker = true },
                    trailing = { ThemePreviewTile(theme = exportTheme, size = 36.dp) }
                )
            }
            LobbyGroupItem(index = 1, count = 4) {
                AppearanceSummaryRow(
                    label = "Color palette",
                    value = activePalette?.name ?: "Theme default",
                    onClick = { showPalettePicker = true },
                    trailing = {
                        PaletteSwatchTile(
                            colors = paletteSwatchColors(activePalette, activeTheme),
                            size = 36.dp
                        )
                    }
                )
            }
            LobbyGroupItem(index = 2, count = 4) {
                AppearanceSummaryRow(
                    label = "Theme mode",
                    value = themeMode.title,
                    onClick = { showThemeModePicker = true }
                )
            }
            LobbyGroupItem(index = 3, count = 4) {
                SettingsToggle(
                    title = "Material You wallpaper palette",
                    subtitle = "Use Android 12+ system dynamic colors.",
                    checked = dynamicColor,
                    onCheckedChange = onToggleDynamicColor
                )
            }
        }

        LobbySection(title = "Home radar", accent = MaterialTheme.colorScheme.primary) {
            LobbyGroupItem(index = 0, count = 3) {
                AppearanceSummaryRow(
                    label = "Radar style",
                    value = radarStyle.title,
                    subtitle = radarStyle.subtitle,
                    onClick = { showRadarStylePicker = true }
                )
            }
            LobbyGroupItem(index = 1, count = 3) {
                SettingsToggle(
                    title = "Match UI accents to radar",
                    subtitle = "Tint controls and cards using the active radar palette",
                    checked = matchRadarAccent,
                    onCheckedChange = onToggleMatchRadarAccent
                )
            }
            LobbyGroupItem(index = 2, count = 3) {
                val sigColor = CircuitFlashSettings.parseHexColorOrNull(circuitFlashSettings.signalHex) ?: Color(0xFF96E4CB)
                val accColor = CircuitFlashSettings.parseHexColorOrNull(circuitFlashSettings.accentHex) ?: Color(0xFF88E7EA)
                AppearanceSummaryRow(
                    label = "Circuit Flash preview & config",
                    value = "${circuitFlashSettings.preset.name} · ${circuitFlashSettings.shape.name} · ${circuitFlashSettings.cellSizeDp.toInt()} dp",
                    subtitle = if (radarStyle == RadarStyle.CIRCUIT_FLASH) {
                        "Active on Home · tap to preview & customize"
                    } else {
                        "Switch Radar style to Circuit Flash or preview here"
                    },
                    onClick = onOpenCircuitFlash,
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(sigColor))
                            Box(Modifier.size(12.dp).clip(CircleShape).background(accColor))
                        }
                    }
                )
            }
        }

        LobbySection(title = "Progress bar", accent = Color(0xFF5B7CFA)) {
            LobbyGroupItem(index = 0, count = 2) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveProgressBar(progress = 0.68f, style = progressBarStyle)
                }
            }
            LobbyGroupItem(index = 1, count = 2) {
                AppearanceSummaryRow(
                    label = "Progress style",
                    value = progressBarStyle.title,
                    subtitle = progressBarStyle.subtitle,
                    onClick = { showProgressStylePicker = true }
                )
            }
        }

        LobbyLogoAndIconSwitcherSection(
            config = brandConfig,
            customLogoBitmap = customLogoBitmap,
            onUpdateConfig = onUpdateBrandConfig,
            onPickCustomLogo = onPickCustomLogo,
            onClearCustomLogo = onClearCustomLogo,
            onSelectLauncherIcon = onSelectLauncherIcon
        )

        if (developerOptionsEnabled) {
            LobbySection(title = "Brand & asset debugger", accent = Color(0xFF25C7B2)) {
                LobbyGroupItem(index = 0, count = 1) {
                    SettingsRow(
                        title = "Open Brand & Asset Studio",
                        subtitle = "Customize colors, dither engine, custom logo & fullscreen splash",
                        icon = PhosphorIcons.Bold.PaintBrush,
                        accent = Color(0xFF25C7B2),
                        onClick = onOpenBrandStudio
                    )
                }
            }
        }
    }

    if (showThemeImportSheet) {
        ThemeImportSheet(
            importThemeName = importThemeName,
            onImportThemeNameChange = { importThemeName = it.take(40) },
            importThemeRaw = importThemeRaw,
            onImportThemeRawChange = {
                importThemeRaw = it
                importError = null
            },
            importBaseFamily = importBaseFamily,
            onSelectBaseFamily = { importBaseFamily = it },
            importError = importError,
            onPickThemeFile = onPickThemeFile,
            onDismiss = { showThemeImportSheet = false },
            onApplyImport = {
                when (
                    val res = ThemeTokenImporter.importThemeBundle(
                        rawInput = importThemeRaw,
                        preferredName = importThemeName,
                        baseFamily = importBaseFamily
                    )
                ) {
                    is ThemeTokenImporter.BundleImportResult.Success -> {
                        if (res.themes.size > 1 && onImportCustomThemes != null) {
                            onImportCustomThemes(res.themes)
                        } else {
                            res.themes.forEach { onImportCustomTheme(it) }
                        }
                        importThemeName = ""
                        importThemeRaw = ""
                        importError = null
                        showThemeImportSheet = false
                    }
                    is ThemeTokenImporter.BundleImportResult.Failure -> {
                        importError = res.reason
                    }
                }
            }
        )
    }

    if (showThemePicker) {
        SettingsPickerSheet(
            title = "Theme",
            icon = PhosphorIcons.Bold.Palette,
            subtitle = "${activeTheme.family.title} · shapes, motion and components follow this preset.",
            maxListHeight = 420.dp,
            onDismissRequest = { showThemePicker = false },
            footer = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LobbyOutlinedButton(
                        onClick = {
                            showThemePicker = false
                            importError = null
                            showThemeImportSheet = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Import W3C / CSS", fontSize = 12.sp, maxLines = 1)
                    }
                    LobbyOutlinedButton(
                        onClick = {
                            onCopyThemeJson(ThemeTokenImporter.exportToW3cJson(exportTheme))
                            copiedThemeJson = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (copiedThemeJson) "Copied JSON ✓" else "Export JSON", fontSize = 12.sp, maxLines = 1)
                    }
                }
                if (activeTheme.sourceFormat != "builtin") {
                    TextButton(onClick = { onDeleteCustomTheme(activeTheme.id) }) {
                        Text("Remove \"${activeTheme.name}\"", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        ) {
            availableThemes.forEach { def ->
                ThemePickerRow(
                    theme = def,
                    paletteId = paletteId,
                    selected = activeTheme.id == def.id,
                    onClick = {
                        copiedThemeJson = false
                        onSelectTheme(def)
                    }
                )
            }
        }
    }

    if (showPalettePicker) {
        SettingsPickerSheet(
            title = "Color palette",
            icon = PhosphorIcons.Bold.Swatches,
            subtitle = "Recolors ${activeTheme.name} for light and dark; shapes and motion stay.",
            maxListHeight = 440.dp,
            onDismissRequest = { showPalettePicker = false }
        ) {
            PalettePickerRow(
                palette = null,
                theme = activeTheme,
                selected = paletteId == LobbyPaletteCollections.ID_THEME_DEFAULT,
                onClick = {
                    copiedThemeJson = false
                    onSelectPalette(LobbyPaletteCollections.ID_THEME_DEFAULT)
                }
            )
            LobbyPaletteCollections.all.forEach { palette ->
                PalettePickerRow(
                    palette = palette,
                    theme = activeTheme,
                    selected = paletteId == palette.id,
                    onClick = {
                        copiedThemeJson = false
                        onSelectPalette(palette.id)
                    }
                )
            }
        }
    }

    if (showThemeModePicker) {
        SettingsPickerSheet(
            title = "Theme mode",
            icon = PhosphorIcons.Bold.Palette,
            subtitle = "Choose how LoBBY adapts to light and dark.",
            onDismissRequest = { showThemeModePicker = false }
        ) {
            ThemeMode.values().forEach { mode ->
                ThemeModePickerRow(
                    mode = mode,
                    selected = themeMode == mode,
                    onClick = { onSelectThemeMode(mode) }
                )
            }
        }
    }

    if (showRadarStylePicker) {
        SettingsPickerSheet(
            title = "Radar style",
            icon = PhosphorIcons.Bold.Aperture,
            subtitle = "Choose the Home radar canvas and device layout.",
            onDismissRequest = { showRadarStylePicker = false },
            footer = {
                LobbyOutlinedButton(
                    onClick = {
                        showRadarStylePicker = false
                        onOpenCircuitFlash()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Circuit Flash preview & config")
                }
            }
        ) {
            RadarStyle.values().forEach { style ->
                AppearanceOptionRow(
                    title = style.title,
                    subtitle = style.subtitle,
                    selected = radarStyle == style,
                    onClick = { onSelectRadarStyle(style) }
                )
            }
        }
    }

    if (showProgressStylePicker) {
        SettingsPickerSheet(
            title = "Progress style",
            icon = PhosphorIcons.Bold.Sparkle,
            subtitle = "Shown on active transfer progress cards.",
            onDismissRequest = { showProgressStylePicker = false },
            preview = {
                ExpressiveProgressBar(progress = 0.68f, style = progressBarStyle)
            }
        ) {
            ProgressBarStyle.values().forEach { st ->
                AppearanceOptionRow(
                    title = st.title,
                    subtitle = st.subtitle,
                    selected = progressBarStyle == st,
                    onClick = { onSelectProgressStyle(st) }
                )
            }
        }
    }
}

@Composable
internal fun SettingsCircuitFlashPage(
    radarStyle: RadarStyle,
    matchRadarAccent: Boolean,
    circuitFlashSettings: CircuitFlashSettings,
    onSelectRadarStyle: (RadarStyle) -> Unit,
    onToggleMatchRadarAccent: (Boolean) -> Unit,
    onUpdateCircuitFlashSettings: (CircuitFlashSettings) -> Unit,
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Circuit Flash",
        subtitle = "Live radar preview, presets, colors & parameters",
        eyebrow = "RADAR STUDIO",
        icon = PhosphorIcons.Bold.Aperture,
        accent = Color(0xFF25C7B2),
        tileShape = LobbyExpressiveShape.COOKIE_12,
        onBack = onBack
    ) {
        LobbySection(title = "Home integration", accent = MaterialTheme.colorScheme.primary) {
            LobbyGroupItem(index = 0, count = 2) {
                SettingsToggle(
                    title = "Use Circuit Flash on Home",
                    subtitle = if (radarStyle == RadarStyle.CIRCUIT_FLASH) {
                        "Active dot-matrix radar on Home"
                    } else {
                        "Pond Radar is currently active on Home"
                    },
                    checked = radarStyle == RadarStyle.CIRCUIT_FLASH,
                    onCheckedChange = { enabled ->
                        onSelectRadarStyle(if (enabled) RadarStyle.CIRCUIT_FLASH else RadarStyle.POND_RADAR)
                    }
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsToggle(
                    title = "Match UI accents to radar",
                    subtitle = "Tint controls and cards using the active radar palette",
                    checked = matchRadarAccent,
                    onCheckedChange = onToggleMatchRadarAccent
                )
            }
        }

        LobbySection(title = "Preview & configuration", accent = Color(0xFF25C7B2)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(Modifier.padding(14.dp)) {
                    CircuitFlashCustomizer(
                        settings = circuitFlashSettings,
                        onUpdateSettings = onUpdateCircuitFlashSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeImportSheet(
    importThemeName: String,
    onImportThemeNameChange: (String) -> Unit,
    importThemeRaw: String,
    onImportThemeRawChange: (String) -> Unit,
    importBaseFamily: LobbyDesignFamily,
    onSelectBaseFamily: (LobbyDesignFamily) -> Unit,
    importError: String?,
    onPickThemeFile: () -> Unit,
    onDismiss: () -> Unit,
    onApplyImport: () -> Unit
) {
    LobbySheet(onDismissRequest = onDismiss) {
        SheetHeader(
            title = "Import custom theme",
            icon = PhosphorIcons.Bold.Swatches,
            subtitle = "Supports TailwindThemeMaker (:root / .dark CSS or JSON) and W3C Design Tokens JSON."
        )
        LobbyTextField(
            value = importThemeName,
            onValueChange = onImportThemeNameChange,
            label = { Text("Theme name (optional)") },
            placeholder = { Text("e.g. Tokyo Night Glass") },
            singleLine = true
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Base component family", style = MaterialTheme.typography.labelLarge)
            listOf(
                LobbyDesignFamily.MATERIAL_3,
                LobbyDesignFamily.APPLE_GLASS,
                LobbyDesignFamily.IOS_GLASSMORPHISM,
                LobbyDesignFamily.FLUENT_UI
            ).chunked(2).forEach { rowFamilies ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowFamilies.forEach { fam ->
                        LobbyFilterChip(
                            selected = importBaseFamily == fam,
                            onClick = { onSelectBaseFamily(fam) },
                            label = fam.title,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        LobbyTextField(
            value = importThemeRaw,
            onValueChange = onImportThemeRawChange,
            label = { Text("TailwindThemeMaker CSS/JSON or W3C JSON") },
            placeholder = { Text(":root { --primary: oklch(...); --radius: 0.75rem; }") },
            singleLine = false,
            minLines = 4,
            maxLines = 8,
            isError = importError != null
        )
        importError?.let { err ->
            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        LobbyOutlinedButton(
            onClick = onPickThemeFile,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Load .json or .css file from storage")
        }
        LobbyPrimaryButton(
            text = "Import & Apply Theme",
            onClick = onApplyImport
        )
    }
}

@Composable
internal fun SettingsBrandStudioPage(
    brandConfig: LobbyBrandConfig,
    onUpdateBrandConfig: (LobbyBrandConfig) -> Unit,
    onLaunchSplashPreview: () -> Unit,
    customLogoBitmap: ImageBitmap?,
    onPickCustomLogo: () -> Unit,
    onClearCustomLogo: () -> Unit,
    onSelectLauncherIcon: (LobbyLauncherIcon) -> Unit,
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Brand & asset studio",
        subtitle = "Logos, icons, splash & brand colors",
        eyebrow = "DEBUGGER",
        icon = PhosphorIcons.Bold.Aperture,
        accent = Color(0xFFEC4899),
        tileShape = LobbyExpressiveShape.COOKIE_12,
        onBack = onBack
    ) {
        LobbyBrandStudioContent(
            config = brandConfig,
            onUpdateConfig = onUpdateBrandConfig,
            onLaunchFullscreenSplash = onLaunchSplashPreview,
            customLogoBitmap = customLogoBitmap,
            onPickCustomLogo = onPickCustomLogo,
            onClearCustomLogo = onClearCustomLogo,
            onSelectLauncherIcon = onSelectLauncherIcon
        )
    }
}

@Composable
internal fun SettingsProfileSheet(
    localProfile: LocalProfile,
    localPlatform: DevicePlatform,
    defaultDeviceName: String,
    onDismiss: () -> Unit,
    onUpdateProfile: (LocalProfile) -> Unit
) {
    val feedback = LocalFeedback.current
    var draftName by remember { mutableStateOf(localProfile.displayName) }
    var draftAvatarId by remember { mutableStateOf(localProfile.avatarId) }
    var draftColorId by remember { mutableStateOf(localProfile.avatarColorId) }

    LobbySheet(onDismissRequest = onDismiss) {
        val previewName = draftName.trim().ifBlank { defaultDeviceName }
        SheetHeader(
            title = "My Profile",
            icon = PhosphorIcons.Bold.User,
            subtitle = "Shown to nearby devices"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DeviceAvatarV2(
                name = previewName,
                trusted = true,
                platform = localPlatform,
                size = 70.dp,
                avatarId = draftAvatarId,
                avatarColorId = draftColorId
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = previewName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${localPlatform.label} · ${ProfileAvatarPreset.fromId(draftAvatarId).label} · ${ProfileAvatarColorPreset.fromId(draftColorId).label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        LobbyTextField(
            value = draftName,
            onValueChange = { draftName = it.take(36) },
            singleLine = true,
            label = { Text("Display name") },
            placeholder = { Text(defaultDeviceName) },
            trailingIcon = if (draftName.trim() != defaultDeviceName) {
                {
                    TextButton(onClick = { draftName = defaultDeviceName }) {
                        Text("Reset")
                    }
                }
            } else null,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "Color",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProfileAvatarColorPreset.values().forEach { colorPreset ->
                val swatch = profileAvatarSwatchColor(colorPreset.id, MaterialTheme.colorScheme.primary)
                val selected = colorPreset.id == draftColorId
                Surface(
                    shape = CircleShape,
                    color = swatch,
                    border = if (selected) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    onClick = {
                        feedback.selection()
                        draftColorId = colorPreset.id
                    },
                    modifier = Modifier.size(32.dp)
                ) {}
            }
        }
        Text(
            text = "Avatar",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val presets = ProfileAvatarPreset.values().toList()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.chunked(4).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val selected = preset.id == draftAvatarId
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            onClick = {
                                feedback.selection()
                                draftAvatarId = preset.id
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DeviceAvatarV2(
                                    name = previewName,
                                    trusted = false,
                                    platform = DevicePlatform.UNKNOWN,
                                    size = 40.dp,
                                    avatarId = preset.id,
                                    avatarColorId = draftColorId
                                )
                                Text(
                                    text = preset.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
        LobbyPrimaryButton(
            text = "Save Profile",
            onClick = {
                feedback.playHaptic(HapticEvent.MEDIUM)
                onUpdateProfile(LocalProfile(previewName, draftAvatarId, draftColorId))
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
