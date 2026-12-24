package app.localbridge

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.LocalProfile
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyPaletteCollections
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.MotionOptions
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.presets.LobbyBuiltInThemes
import app.localbridge.shared.design.tokens.ThemeTokenImporter
import app.localbridge.shared.feedback.FeedbackSettings
import app.localbridge.shared.feedback.HapticIntensity
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.screens.FileSortBy
import app.localbridge.shared.screens.FileViewStyle
import java.io.File

/**
 * Typed persistence facade over LoBBY's SharedPreferences ("localbridge" and "lobby_security").
 * Keeps raw key names and backup snapshots out of UI composables and MainActivity.
 */
internal class LobbyPreferencesStore(private val context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("localbridge", Context.MODE_PRIVATE)
    val securityPrefs: SharedPreferences = context.getSharedPreferences("lobby_security", Context.MODE_PRIVATE)

    fun loadFeedbackSettings(): FeedbackSettings = FeedbackSettings(
        soundEnabled = prefs.getBoolean("sound_enabled", true),
        soundVolume = prefs.getFloat("sound_volume", 0.7f),
        hapticEnabled = prefs.getBoolean("haptic_enabled", true),
        hapticIntensity = HapticIntensity.values().firstOrNull {
            it.name == prefs.getString("haptic_intensity", HapticIntensity.MEDIUM.name)
        } ?: HapticIntensity.MEDIUM,
        soundDeviceFound = prefs.getBoolean("sound_device_found", true),
        soundDeviceSelect = prefs.getBoolean("sound_device_select", true),
        soundConnected = prefs.getBoolean("sound_connected", true),
        soundSendStart = prefs.getBoolean("sound_send_start", true),
        soundIncoming = prefs.getBoolean("sound_incoming", true),
        soundReceiveStart = prefs.getBoolean("sound_receive_start", true),
        soundComplete = prefs.getBoolean("sound_complete", true),
        soundError = prefs.getBoolean("sound_error", true),
        soundTouch = prefs.getBoolean("sound_touch", false),
        hapticTaps = prefs.getBoolean("haptic_taps", true),
        hapticDeviceSelect = prefs.getBoolean("haptic_device_select", true),
        hapticConnection = prefs.getBoolean("haptic_connection", true),
        hapticComplete = prefs.getBoolean("haptic_complete", true),
        hapticErrors = prefs.getBoolean("haptic_errors", true)
    )

    fun saveFeedbackSettings(updated: FeedbackSettings) {
        prefs.edit()
            .putBoolean("sound_enabled", updated.soundEnabled)
            .putFloat("sound_volume", updated.soundVolume)
            .putBoolean("haptic_enabled", updated.hapticEnabled)
            .putString("haptic_intensity", updated.hapticIntensity.name)
            .putBoolean("sound_device_found", updated.soundDeviceFound)
            .putBoolean("sound_device_select", updated.soundDeviceSelect)
            .putBoolean("sound_connected", updated.soundConnected)
            .putBoolean("sound_send_start", updated.soundSendStart)
            .putBoolean("sound_incoming", updated.soundIncoming)
            .putBoolean("sound_receive_start", updated.soundReceiveStart)
            .putBoolean("sound_complete", updated.soundComplete)
            .putBoolean("sound_error", updated.soundError)
            .putBoolean("sound_touch", updated.soundTouch)
            .putBoolean("haptic_taps", updated.hapticTaps)
            .putBoolean("haptic_device_select", updated.hapticDeviceSelect)
            .putBoolean("haptic_connection", updated.hapticConnection)
            .putBoolean("haptic_complete", updated.hapticComplete)
            .putBoolean("haptic_errors", updated.hapticErrors)
            .apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadMotionOptions(): MotionOptions = MotionOptions(
        fxAmbient = prefs.getBoolean("fx_ambient", true),
        fxDroplet = prefs.getBoolean("fx_droplet", true),
        fxThemeReveal = prefs.getBoolean("fx_theme_reveal", true)
    )

    fun saveMotionOptions(updated: MotionOptions) {
        prefs.edit()
            .putBoolean("fx_ambient", updated.fxAmbient)
            .putBoolean("fx_droplet", updated.fxDroplet)
            .putBoolean("fx_theme_reveal", updated.fxThemeReveal)
            .apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadThemeMode(): ThemeMode {
        val saved = prefs.getString("theme_mode", ThemeMode.DARK.name)
        return ThemeMode.values().firstOrNull { it.name == saved } ?: ThemeMode.DARK
    }

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadThemePack(): LobbyThemePack {
        val saved = prefs.getString("theme_pack", LobbyThemePack.OBSIDIAN.name)
        return LobbyThemePack.values().firstOrNull { it.name == saved } ?: LobbyThemePack.OBSIDIAN
    }

    fun saveThemeSelection(themeId: String, pack: LobbyThemePack) {
        prefs.edit()
            .putString("theme_id", themeId)
            .putString("theme_pack", pack.name)
            .apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadCustomThemes(): List<LobbyThemeDefinition> =
        ThemeTokenImporter.deserializeCustomThemes(prefs.getString("custom_themes", null))

    fun saveCustomThemes(themes: List<LobbyThemeDefinition>, activeThemeId: String) {
        prefs.edit()
            .putString("custom_themes", ThemeTokenImporter.serializeCustomThemes(themes))
            .putString("theme_id", activeThemeId)
            .apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadActiveThemeId(): String {
        val savedId = prefs.getString("theme_id", null) ?: prefs.getString("theme_pack", null)
        return LobbyBuiltInThemes.migrateLegacyId(savedId)
    }

    fun loadPaletteId(): String =
        LobbyPaletteCollections.normalizeId(prefs.getString("color_palette", null))

    fun savePaletteId(paletteId: String) {
        prefs.edit().putString("color_palette", LobbyPaletteCollections.normalizeId(paletteId)).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadAnimationMode(): AnimationMode {
        val saved = prefs.getString("animation_mode", AnimationMode.FULL.name)
        return AnimationMode.values().firstOrNull { it.name == saved } ?: AnimationMode.FULL
    }

    fun saveAnimationMode(mode: AnimationMode) {
        prefs.edit().putString("animation_mode", mode.name).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadRadarStyle(): RadarStyle {
        val saved = prefs.getString("radar_style", RadarStyle.CIRCUIT_FLASH.name)
        return RadarStyle.values().firstOrNull { it.name == saved } ?: RadarStyle.CIRCUIT_FLASH
    }

    fun saveRadarStyle(style: RadarStyle) {
        prefs.edit().putString("radar_style", style.name).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadCircuitFlashSettings(): CircuitFlashSettings =
        CircuitFlashSettings.deserialize(prefs.getString("circuit_flash_settings", null))

    fun saveCircuitFlashSettings(settings: CircuitFlashSettings) {
        prefs.edit().putString("circuit_flash_settings", settings.serialize()).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadBrandConfig(): LobbyBrandConfig =
        LobbyBrandConfig.deserialize(prefs.getString("brand_config", null))

    fun saveBrandConfig(config: LobbyBrandConfig) {
        prefs.edit().putString("brand_config", config.serialize()).apply()
    }

    fun loadLocalProfile(defaultName: String): LocalProfile = LocalProfile(
        displayName = prefs.getString("profile_display_name", null)?.takeIf { it.isNotBlank() } ?: defaultName,
        avatarId = prefs.getString("profile_avatar_id", null) ?: ProfileAvatarPreset.SIGIL.id,
        avatarColorId = prefs.getString("profile_avatar_color", null) ?: ProfileAvatarColorPreset.ACCENT.id
    )

    fun saveLocalProfile(profile: LocalProfile) {
        prefs.edit()
            .putString("profile_display_name", profile.displayName)
            .putString("profile_avatar_id", profile.avatarId)
            .putString("profile_avatar_color", profile.avatarColorId)
            .apply()
    }

    fun loadProgressBarStyle(): ProgressBarStyle {
        val saved = prefs.getString("progress_bar_style", ProgressBarStyle.WORMY_LINE.name)
        return ProgressBarStyle.values().firstOrNull { it.name == saved } ?: ProgressBarStyle.WORMY_LINE
    }

    fun saveProgressBarStyle(style: ProgressBarStyle) {
        prefs.edit().putString("progress_bar_style", style.name).apply()
    }

    fun loadTransportMode(): DiscoveryTransportMode {
        val saved = prefs.getString("transport_mode", DiscoveryTransportMode.LAN_MDNS.name)
        return DiscoveryTransportMode.values().firstOrNull { it.name == saved } ?: DiscoveryTransportMode.LAN_MDNS
    }

    fun saveTransportMode(mode: DiscoveryTransportMode) {
        prefs.edit().putString("transport_mode", mode.name).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun seenWhatsNewReleaseId(): String? =
        prefs.getString("whats_new_seen_release_id", null)?.takeIf { it.isNotBlank() }

    fun markWhatsNewSeen(releaseId: String) {
        if (releaseId.isBlank()) return
        prefs.edit().putString("whats_new_seen_release_id", releaseId).apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun loadFileViewStyle(): FileViewStyle {
        val saved = prefs.getString("file_selector_view_style", FileViewStyle.DETAIL.name)
        return FileViewStyle.values().firstOrNull { it.name == saved } ?: FileViewStyle.DETAIL
    }

    fun loadFileSortBy(): FileSortBy {
        val saved = prefs.getString("file_selector_sort_by", FileSortBy.NAME.name)
        return FileSortBy.values().firstOrNull { it.name == saved } ?: FileSortBy.NAME
    }

    fun loadInitialAllFilesMode(allFilesGrantedNow: Boolean): Boolean {
        val userPrefersSaf = prefs.getBoolean("user_prefers_saf", false)
        val grantedNow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && allFilesGrantedNow
        val savedMode = if (prefs.contains("all_files_mode")) {
            prefs.getBoolean("all_files_mode", grantedNow)
        } else {
            grantedNow
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (savedMode || (grantedNow && !userPrefersSaf))
    }

    fun loadBrowserFolder(): File {
        val defaultDir = ConfigBackupStore.defaultShareFolder()
        val savedPath = prefs.getString("file_root", null)?.takeIf { it.isNotBlank() }
        val initial = savedPath?.let(::File) ?: defaultDir
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            android.os.Environment.isExternalStorageManager() &&
            initial.absolutePath == defaultDir.absolutePath
        ) {
            ConfigBackupStore.ensureDefaultShareFolder()
        }
        return initial
    }

    fun resetAppearanceAndFeedback() {
        prefs.edit()
            .remove("theme_mode")
            .remove("theme_pack")
            .remove("theme_id")
            .remove("color_palette")
            .remove("dynamic_color")
            .remove("progress_bar_style")
            .remove("animation_mode")
            .remove("match_radar_accent")
            .remove("fx_ambient")
            .remove("fx_droplet")
            .remove("fx_theme_reveal")
            .remove("sound_enabled")
            .remove("sound_volume")
            .remove("haptic_enabled")
            .remove("haptic_intensity")
            .remove("sound_device_found")
            .remove("sound_device_select")
            .remove("sound_connected")
            .remove("sound_send_start")
            .remove("sound_incoming")
            .remove("sound_receive_start")
            .remove("sound_complete")
            .remove("sound_error")
            .remove("sound_touch")
            .remove("haptic_taps")
            .remove("haptic_device_select")
            .remove("haptic_connection")
            .remove("haptic_complete")
            .remove("haptic_errors")
            .apply()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun savedUri(key: String): Uri? = prefs.getString(key, null)?.let(Uri::parse)

    fun savedFile(key: String): File? = prefs.getString(key, null)?.takeIf { it.isNotBlank() }?.let(::File)
}
