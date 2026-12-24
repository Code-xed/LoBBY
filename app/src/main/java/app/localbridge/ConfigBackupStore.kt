package app.localbridge

import android.content.Context
import android.os.Environment
import org.json.JSONObject
import java.io.File

/**
 * Durable JSON mirror in `filesDir` (unaffected by cache clears and preserved across
 * app updates) that backs up core LoBBY preferences and restores missing keys without
 * overwriting existing values.
 */
object ConfigBackupStore {
    private const val FILE_NAME = "lobby_config_snapshot.json"
    private const val PREFS_MAIN = "localbridge"
    private const val PREFS_SECURITY = "lobby_security"
    private const val PREFS_PERF = "lobby_performance"

    fun defaultShareFolder(): File {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(downloads, "LobbyShare")
    }

    fun ensureDefaultShareFolder(): File {
        val dir = defaultShareFolder()
        if (!dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        return dir
    }

    @Synchronized
    fun saveSnapshot(context: Context) {
        val appCtx = context.applicationContext
        val main = appCtx.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE)
        val security = appCtx.getSharedPreferences(PREFS_SECURITY, Context.MODE_PRIVATE)
        val perf = appCtx.getSharedPreferences(PREFS_PERF, Context.MODE_PRIVATE)

        val root = JSONObject()
            .put("version", 1)
            .put("theme_mode", main.getString("theme_mode", null))
            .put("dynamic_color", main.getBoolean("dynamic_color", false))
            .put("animation_mode", main.getString("animation_mode", null))
            .put("sound_enabled", main.getBoolean("sound_enabled", true))
            .put("sound_volume", main.getFloat("sound_volume", 0.8f).toDouble())
            .put("haptic_enabled", main.getBoolean("haptic_enabled", true))
            .put("progress_bar_style", main.getString("progress_bar_style", null))
            .put("theme_pack", main.getString("theme_pack", null))
            .put("theme_id", main.getString("theme_id", null))
            .put("color_palette", main.getString("color_palette", null))
            .put("custom_themes", main.getString("custom_themes", null))
            .put("radar_style", main.getString("radar_style", null))
            .put("circuit_flash_settings", main.getString("circuit_flash_settings", null))
            .put("match_radar_accent", main.getBoolean("match_radar_accent", true))
            .put("brand_config", main.getString("brand_config", null))
            .put("share_path", main.getString("share_path", "/files"))
            .put("all_files_mode", main.getBoolean("all_files_mode", false))
            .put("user_prefers_saf", main.getBoolean("user_prefers_saf", false))
            .put("file_root", main.getString("file_root", null))
            .put("shared_uri", main.getString("shared_uri", null))
            .put("webdav_file_root", main.getString("webdav_file_root", null))
            .put("webdav_uri", main.getString("webdav_uri", null))
            .put("website_uri", main.getString("website_uri", null))
            .put("auto_stop_minutes", main.getInt("auto_stop_minutes", LobbyServerService.DEFAULT_AUTO_STOP_MINUTES))
            .put("storage_onboarding_shown", main.getBoolean("storage_onboarding_shown", false))
            .put("whats_new_seen_release_id", main.getString("whats_new_seen_release_id", null))
            .put("auto_accept_trusted", security.getBoolean("auto_accept_trusted", false))
            .put("receive_without_confirmation", security.getBoolean("receive_without_confirmation", false))
            .put("remote_p2p_peer_meta", security.getString("remote_p2p_peer_meta", null))
            .put("profile", perf.getString("profile", null))

        runCatching {
            val target = File(appCtx.filesDir, FILE_NAME)
            val tmp = File(appCtx.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString())
                tmp.delete()
            }
        }
    }

    @Synchronized
    fun restoreIfNeeded(context: Context) {
        val appCtx = context.applicationContext
        val file = File(appCtx.filesDir, FILE_NAME)
        if (!file.exists()) return
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return

        val main = appCtx.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE)
        val mainEd = main.edit()
        var mainChanged = false

        fun restoreString(key: String) {
            if (!main.contains(key) && !json.isNull(key)) {
                json.optString(key).takeIf { it.isNotBlank() }?.let {
                    mainEd.putString(key, it)
                    mainChanged = true
                }
            }
        }
        fun restoreBool(key: String) {
            if (!main.contains(key) && json.has(key)) {
                mainEd.putBoolean(key, json.optBoolean(key))
                mainChanged = true
            }
        }

        restoreString("theme_mode")
        restoreBool("dynamic_color")
        restoreString("animation_mode")
        restoreBool("sound_enabled")
        if (!main.contains("sound_volume") && json.has("sound_volume")) {
            mainEd.putFloat("sound_volume", json.optDouble("sound_volume", 0.8).toFloat())
            mainChanged = true
        }
        restoreBool("haptic_enabled")
        restoreString("progress_bar_style")
        restoreString("theme_pack")
        restoreString("theme_id")
        restoreString("color_palette")
        restoreString("custom_themes")
        restoreString("radar_style")
        restoreString("circuit_flash_settings")
        restoreBool("match_radar_accent")
        restoreString("brand_config")
        restoreString("share_path")
        restoreBool("all_files_mode")
        restoreBool("user_prefers_saf")
        restoreString("file_root")
        restoreString("shared_uri")
        restoreString("webdav_file_root")
        restoreString("webdav_uri")
        restoreString("website_uri")
        if (!main.contains("auto_stop_minutes") && json.has("auto_stop_minutes")) {
            mainEd.putInt("auto_stop_minutes", json.optInt("auto_stop_minutes", LobbyServerService.DEFAULT_AUTO_STOP_MINUTES))
            mainChanged = true
        }
        restoreBool("storage_onboarding_shown")
        restoreString("whats_new_seen_release_id")
        if (mainChanged) mainEd.apply()

        val sec = appCtx.getSharedPreferences(PREFS_SECURITY, Context.MODE_PRIVATE)
        val secEd = sec.edit()
        var secChanged = false
        if (!sec.contains("auto_accept_trusted") && json.has("auto_accept_trusted")) {
            secEd.putBoolean("auto_accept_trusted", json.optBoolean("auto_accept_trusted"))
            secChanged = true
        }
        if (!sec.contains("receive_without_confirmation") && json.has("receive_without_confirmation")) {
            secEd.putBoolean("receive_without_confirmation", json.optBoolean("receive_without_confirmation"))
            secChanged = true
        }
        if (!sec.contains("remote_p2p_peer_meta") && !json.isNull("remote_p2p_peer_meta")) {
            json.optString("remote_p2p_peer_meta").takeIf { it.isNotBlank() }?.let {
                secEd.putString("remote_p2p_peer_meta", it)
                secChanged = true
            }
        }
        if (secChanged) secEd.apply()

        val perf = appCtx.getSharedPreferences(PREFS_PERF, Context.MODE_PRIVATE)
        if (!perf.contains("profile") && !json.isNull("profile")) {
            json.optString("profile").takeIf { it.isNotBlank() }?.let {
                perf.edit().putString("profile", it).apply()
            }
        }
    }
}
