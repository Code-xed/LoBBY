package app.localbridge.state

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import app.localbridge.AndroidPlatformHelpers
import app.localbridge.ConfigBackupStore
import app.localbridge.LobbyIdentity
import app.localbridge.LobbyPreferencesStore
import app.localbridge.LobbyServerService
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.LocalProfile
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.brand.LobbyLauncherIcon
import app.localbridge.shared.brand.LobbyLogoStyle
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyPaletteCollections
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.design.MotionOptions
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.presets.LobbyBuiltInThemes
import app.localbridge.shared.feedback.FeedbackSettings
import app.localbridge.shared.home.CircuitFlashSettings

/**
 * Owns appearance, theme, radar, brand, feedback, developer-options, and local profile state.
 */
@Stable
internal class LobbyAppearanceController(
    private val context: Context,
    private val store: LobbyPreferencesStore
) {
    val defaultProfileName: String = Build.MODEL ?: "LoBBY Device"
    val localPlatform: DevicePlatform =
        if (context.resources.configuration.smallestScreenWidthDp >= 600) DevicePlatform.TABLET else DevicePlatform.ANDROID

    var feedbackSettings by mutableStateOf(store.loadFeedbackSettings())
    var motionOptions by mutableStateOf(store.loadMotionOptions())
    var themeMode by mutableStateOf(store.loadThemeMode())
    var themePack by mutableStateOf(store.loadThemePack())
    var customThemes by mutableStateOf(store.loadCustomThemes())
    var activeThemeId by mutableStateOf(store.loadActiveThemeId())
    var activePaletteId by mutableStateOf(store.loadPaletteId())
    var pendingThemeImportText by mutableStateOf<String?>(null)
    var dynamicColor by mutableStateOf(store.prefs.getBoolean("dynamic_color", false))
    var animationMode by mutableStateOf(store.loadAnimationMode())
    var radarStyle by mutableStateOf(store.loadRadarStyle())
    var circuitFlashSettings by mutableStateOf(store.loadCircuitFlashSettings())
    var matchRadarAccent by mutableStateOf(store.prefs.getBoolean("match_radar_accent", true))
    var progressBarStyle by mutableStateOf(store.loadProgressBarStyle())
    var brandConfig by mutableStateOf(store.loadBrandConfig())
    var customLogoBitmap by mutableStateOf<ImageBitmap?>(AndroidPlatformHelpers.loadCustomLogoBitmap(context))
    var developerOptionsEnabled by mutableStateOf(store.prefs.getBoolean("developer_options_enabled", false))
    var localProfile by mutableStateOf(store.loadLocalProfile(defaultProfileName))

    val activeTheme: LobbyThemeDefinition
        get() = LobbyThemeRegistry.resolveDefinition(activeThemeId, customThemes)

    fun selectThemeMode(mode: ThemeMode) {
        themeMode = mode
        store.saveThemeMode(mode)
    }

    fun toggleDynamicColor(enabled: Boolean) {
        dynamicColor = enabled
        store.prefs.edit().putBoolean("dynamic_color", enabled).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun selectAnimationMode(mode: AnimationMode) {
        animationMode = mode
        store.saveAnimationMode(mode)
    }

    fun updateFeedbackSettings(updated: FeedbackSettings) {
        feedbackSettings = updated
        store.saveFeedbackSettings(updated)
    }

    fun updateMotionOptions(updated: MotionOptions) {
        motionOptions = updated
        store.saveMotionOptions(updated)
    }

    fun selectProgressStyle(style: ProgressBarStyle) {
        progressBarStyle = style
        store.saveProgressBarStyle(style)
    }

    fun selectRadarStyle(style: RadarStyle) {
        radarStyle = style
        store.saveRadarStyle(style)
    }

    fun updateCircuitFlashSettings(updated: CircuitFlashSettings) {
        circuitFlashSettings = updated
        store.saveCircuitFlashSettings(updated)
    }

    fun toggleMatchRadarAccent(enabled: Boolean) {
        matchRadarAccent = enabled
        store.prefs.edit().putBoolean("match_radar_accent", enabled).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun selectThemePack(pack: LobbyThemePack) {
        themePack = pack
        activeThemeId = pack.id
        store.saveThemeSelection(pack.id, pack)
    }

    fun selectTheme(def: LobbyThemeDefinition) {
        activeThemeId = def.id
        themePack = if (def.family.isGlassFamily) LobbyThemePack.IOS_GLASS else LobbyThemePack.OBSIDIAN
        store.saveThemeSelection(def.id, themePack)
    }

    fun selectPalette(paletteId: String) {
        val normalized = LobbyPaletteCollections.normalizeId(paletteId)
        activePaletteId = normalized
        store.savePaletteId(normalized)
    }

    fun importCustomTheme(imported: LobbyThemeDefinition): String {
        val deduplicated = customThemes.filterNot { it.id == imported.id } + imported
        customThemes = deduplicated
        activeThemeId = imported.id
        store.saveCustomThemes(deduplicated, imported.id)
        return "Imported theme: ${imported.name}"
    }

    fun importCustomThemes(batch: List<LobbyThemeDefinition>): String? {
        val selected = batch.firstOrNull() ?: return null
        val incomingIds = batch.mapTo(hashSetOf()) { it.id }
        val deduplicated = customThemes.filterNot { it.id in incomingIds } + batch
        customThemes = deduplicated
        activeThemeId = selected.id
        store.saveCustomThemes(deduplicated, selected.id)
        return "Imported ${batch.size} themes (active: ${selected.name})"
    }

    fun deleteCustomTheme(removeId: String) {
        val updated = customThemes.filterNot { it.id == removeId }
        customThemes = updated
        if (activeThemeId == removeId) {
            activeThemeId = LobbyBuiltInThemes.ID_MATERIAL_3
        }
        store.saveCustomThemes(updated, activeThemeId)
    }

    fun updateBrandConfig(updated: LobbyBrandConfig) {
        brandConfig = updated
        store.saveBrandConfig(updated)
    }

    fun applyCustomLogoFromUri(uri: Uri): Boolean {
        val saved = AndroidPlatformHelpers.saveCustomLogoFromUri(context, uri) ?: return false
        customLogoBitmap = saved
        val updated = brandConfig.withLogoStyle(LobbyLogoStyle.CUSTOM_IMAGE)
        updateBrandConfig(updated)
        return true
    }

    fun clearCustomLogo() {
        AndroidPlatformHelpers.clearCustomLogo(context)
        customLogoBitmap = null
        if (brandConfig.logoStyle == LobbyLogoStyle.CUSTOM_IMAGE) {
            updateBrandConfig(brandConfig.withLogoStyle(LobbyLogoStyle.DITHERED))
        }
    }

    fun applyLauncherIcon(target: LobbyLauncherIcon) {
        AndroidPlatformHelpers.applyLauncherIcon(context, target)
    }

    fun toggleDeveloperOptions(enabled: Boolean) {
        developerOptionsEnabled = enabled
        store.prefs.edit().putBoolean("developer_options_enabled", enabled).apply()
    }

    fun updateProfile(updated: LocalProfile, serverRunning: Boolean, sharePath: String): String {
        localProfile = updated
        store.saveLocalProfile(updated)
        if (serverRunning) {
            LobbyServerService.activeDiscovery?.advertise(
                LobbyServerService.activePort ?: app.localbridge.shared.core.LobbyPorts.DEFAULT,
                "LoBBY-${updated.displayName}",
                sharePath,
                LobbyIdentity.get(context).deviceId,
                updated.avatarId,
                updated.avatarColorId
            )
        }
        return "Profile saved: ${updated.displayName}"
    }

    fun resetAppearanceAndFeedback(): String {
        themeMode = ThemeMode.DARK
        themePack = LobbyThemePack.OBSIDIAN
        activeThemeId = LobbyBuiltInThemes.ID_MATERIAL_3
        activePaletteId = LobbyPaletteCollections.ID_THEME_DEFAULT
        dynamicColor = false
        progressBarStyle = ProgressBarStyle.WORMY_LINE
        animationMode = AnimationMode.FULL
        matchRadarAccent = true
        motionOptions = MotionOptions()
        feedbackSettings = FeedbackSettings()
        store.resetAppearanceAndFeedback()
        return "Appearance, sound & haptic settings reset"
    }
}
