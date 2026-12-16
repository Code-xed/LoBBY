package app.localbridge.desktop.core

import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.core.LobbyPorts
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object AppPaths {
    val dataDir: File by lazy {
        val home = System.getProperty("user.home")
        val root = when (DesktopPlatform.current) {
            DevicePlatform.WINDOWS -> {
                val appData = System.getenv("APPDATA")
                if (!appData.isNullOrBlank()) File(appData, "LoBBY") else File(home, ".lobby")
            }
            DevicePlatform.LINUX -> {
                val xdgData = System.getenv("XDG_DATA_HOME")
                val base = if (!xdgData.isNullOrBlank()) File(xdgData) else File(home, ".local/share")
                File(base, "lobby")
            }
            DevicePlatform.MACOS -> File(home, "Library/Application Support/LoBBY")
            else -> File(home, ".lobby")
        }
        root.apply { mkdirs() }
    }

    val defaultDownloadDir: File by lazy {
        val home = System.getProperty("user.home")
        val downloads = File(home, "Downloads")
        val target = if (downloads.isDirectory) File(downloads, "LoBBY") else File(home, "LoBBY Downloads")
        target.apply { mkdirs() }
    }

    val defaultDeviceName: String by lazy {
        val host = System.getenv("COMPUTERNAME")
            ?: System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
            ?: System.getProperty("user.name")
            ?: "Desktop"
        "LoBBY-${host.take(32)}"
    }
}

data class DesktopSettings(
    val deviceName: String = AppPaths.defaultDeviceName,
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
    val downloadDir: String = AppPaths.defaultDownloadDir.absolutePath,
    val autoAcceptTrusted: Boolean = false,
    val autoAcceptAll: Boolean = false,
    val port: Int = LobbyPorts.DEFAULT
)

class SettingsStore(private val dataDir: File) {
    private val file = File(dataDir, "settings.json")

    fun load(): DesktopSettings {
        if (!file.isFile) return DesktopSettings()
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            DesktopSettings(
                deviceName = json.optString("deviceName", AppPaths.defaultDeviceName)
                    .trim().ifBlank { AppPaths.defaultDeviceName },
                avatarId = ProfileAvatarPreset.fromId(json.optString("avatarId", "")).id,
                avatarColorId = ProfileAvatarColorPreset.fromId(json.optString("avatarColorId", "")).id,
                downloadDir = json.optString("downloadDir", AppPaths.defaultDownloadDir.absolutePath)
                    .ifBlank { AppPaths.defaultDownloadDir.absolutePath },
                autoAcceptTrusted = json.optBoolean("autoAcceptTrusted", false),
                autoAcceptAll = json.optBoolean("autoAcceptAll", false),
                port = json.optInt("port", LobbyPorts.DEFAULT).coerceIn(1024, 65535)
            )
        }.getOrDefault(DesktopSettings())
    }

    fun save(settings: DesktopSettings) {
        val json = JSONObject()
            .put("deviceName", settings.deviceName)
            .put("avatarId", ProfileAvatarPreset.fromId(settings.avatarId).id)
            .put("avatarColorId", ProfileAvatarColorPreset.fromId(settings.avatarColorId).id)
            .put("downloadDir", settings.downloadDir)
            .put("autoAcceptTrusted", settings.autoAcceptTrusted)
            .put("autoAcceptAll", settings.autoAcceptAll)
            .put("port", settings.port)
        file.writeText(json.toString(), Charsets.UTF_8)
    }
}

class HistoryStore(private val dataDir: File) {
    private val file = File(dataDir, "history.json")
    private val lock = Any()
    private var lastSeenAt: Long = 0L

    fun load(): List<TransferHistoryEntry> = synchronized(lock) {
        if (!file.isFile) return emptyList()
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            lastSeenAt = root.optLong("lastSeenAt", 0L)
            val array = root.optJSONArray("entries") ?: JSONArray()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                TransferHistoryEntry(
                    id = item.optString("id"),
                    name = item.optString("name"),
                    sender = item.optString("sender"),
                    size = item.optLong("size", 0L),
                    mimeType = item.optString("mime", "application/octet-stream"),
                    timestamp = item.optLong("time", 0L),
                    status = item.optString("status", "completed"),
                    uri = item.optString("uri", ""),
                    direction = item.optString("dir", "in")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun add(entry: TransferHistoryEntry) = synchronized(lock) {
        val current = load().filterNot { it.id == entry.id && it.name == entry.name }
        val updated = (listOf(entry) + current).take(200)
        val array = JSONArray()
        updated.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("sender", it.sender)
                    .put("size", it.size)
                    .put("mime", it.mimeType)
                    .put("time", it.timestamp)
                    .put("status", it.status)
                    .put("uri", it.uri)
                    .put("dir", it.direction)
            )
        }
        file.writeText(JSONObject().put("lastSeenAt", lastSeenAt).put("entries", array).toString(), Charsets.UTF_8)
    }

    fun remove(id: String, name: String) = synchronized(lock) {
        val updated = load().filterNot { it.id == id && it.name == name }
        write(updated)
    }

    fun clear() = synchronized(lock) {
        lastSeenAt = System.currentTimeMillis()
        write(emptyList())
    }

    fun markAllSeen() = synchronized(lock) {
        val entries = load()
        lastSeenAt = System.currentTimeMillis()
        write(entries)
    }

    fun hasUnseen(entries: List<TransferHistoryEntry> = load()): Boolean =
        entries.any { it.timestamp > lastSeenAt }

    private fun write(entries: List<TransferHistoryEntry>) {
        val array = JSONArray()
        entries.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("sender", it.sender)
                    .put("size", it.size)
                    .put("mime", it.mimeType)
                    .put("time", it.timestamp)
                    .put("status", it.status)
                    .put("uri", it.uri)
                    .put("dir", it.direction)
            )
        }
        file.writeText(JSONObject().put("lastSeenAt", lastSeenAt).put("entries", array).toString(), Charsets.UTF_8)
    }
}
