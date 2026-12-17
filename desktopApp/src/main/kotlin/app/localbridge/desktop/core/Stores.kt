package app.localbridge.desktop.core

import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.PairBenchmark
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.ThemeMode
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
    val port: Int = LobbyPorts.DEFAULT,
    val autoOffMinutes: Int = 15,
    val transferProfile: TransferProfile = TransferProfile.BALANCED,
    val customMaxParallelFiles: Int = 3,
    val customConnectionsPerFile: Int = 2,
    val customMaxConnections: Int = 6,
    val customChunkSizeMiB: Int = 8,
    val customBufferKiB: Int = 256,
    val automaticBenchmark: Boolean = true,
    val webdavEnabled: Boolean = false,
    val webdavDir: String = AppPaths.defaultDownloadDir.absolutePath,
    val webdavRequireAuth: Boolean = false,
    val webdavUser: String = "",
    val webdavPassword: String = "",
    val webdavHttps: Boolean = false,
    val webdavKeystorePath: String = "",
    val webdavKeystorePassword: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePack: LobbyThemePack = LobbyThemePack.OBSIDIAN
) {
    fun transferTuning(): TransferTuning =
        if (transferProfile == TransferProfile.CUSTOM) {
            TransferTuning(
                maxParallelFiles = customMaxParallelFiles,
                connectionsPerFile = customConnectionsPerFile,
                maxConnections = customMaxConnections,
                chunkSizeMiB = customChunkSizeMiB,
                bufferKiB = customBufferKiB,
                automaticBenchmark = automaticBenchmark
            ).normalized()
        } else {
            TransferTuning.preset(transferProfile).copy(automaticBenchmark = automaticBenchmark)
        }
}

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
                port = json.optInt("port", LobbyPorts.DEFAULT).coerceIn(1024, 65535),
                autoOffMinutes = json.optInt("autoOffMinutes", 15).coerceIn(0, 24 * 60),
                transferProfile = runCatching {
                    TransferProfile.valueOf(json.optString("transferProfile", TransferProfile.BALANCED.name))
                }.getOrDefault(TransferProfile.BALANCED),
                customMaxParallelFiles = json.optInt("customMaxParallelFiles", 3),
                customConnectionsPerFile = json.optInt("customConnectionsPerFile", 2),
                customMaxConnections = json.optInt("customMaxConnections", 6),
                customChunkSizeMiB = json.optInt("customChunkSizeMiB", 8),
                customBufferKiB = json.optInt("customBufferKiB", 256),
                automaticBenchmark = json.optBoolean("automaticBenchmark", true),
                webdavEnabled = json.optBoolean("webdavEnabled", false),
                webdavDir = json.optString("webdavDir", AppPaths.defaultDownloadDir.absolutePath)
                    .ifBlank { AppPaths.defaultDownloadDir.absolutePath },
                webdavRequireAuth = json.optBoolean("webdavRequireAuth", false),
                webdavUser = json.optString("webdavUser", ""),
                webdavPassword = json.optString("webdavPassword", ""),
                webdavHttps = json.optBoolean("webdavHttps", false),
                webdavKeystorePath = json.optString("webdavKeystorePath", ""),
                webdavKeystorePassword = json.optString("webdavKeystorePassword", ""),
                themeMode = runCatching {
                    ThemeMode.valueOf(json.optString("themeMode", ThemeMode.SYSTEM.name))
                }.getOrDefault(ThemeMode.SYSTEM),
                themePack = runCatching {
                    LobbyThemePack.valueOf(json.optString("themePack", LobbyThemePack.OBSIDIAN.name))
                }.getOrDefault(LobbyThemePack.OBSIDIAN)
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
            .put("autoOffMinutes", settings.autoOffMinutes.coerceIn(0, 24 * 60))
            .put("transferProfile", settings.transferProfile.name)
            .put("customMaxParallelFiles", settings.customMaxParallelFiles.coerceIn(1, 8))
            .put("customConnectionsPerFile", settings.customConnectionsPerFile.coerceIn(1, 8))
            .put("customMaxConnections", settings.customMaxConnections.coerceIn(1, 24))
            .put("customChunkSizeMiB", settings.customChunkSizeMiB.coerceIn(1, 32))
            .put("customBufferKiB", settings.customBufferKiB.coerceIn(64, 1024))
            .put("automaticBenchmark", settings.automaticBenchmark)
            .put("webdavEnabled", settings.webdavEnabled)
            .put("webdavDir", settings.webdavDir)
            .put("webdavRequireAuth", settings.webdavRequireAuth)
            .put("webdavUser", settings.webdavUser)
            .put("webdavPassword", settings.webdavPassword)
            .put("webdavHttps", settings.webdavHttps)
            .put("webdavKeystorePath", settings.webdavKeystorePath)
            .put("webdavKeystorePassword", settings.webdavKeystorePassword)
            .put("themeMode", settings.themeMode.name)
            .put("themePack", settings.themePack.name)
        file.writeText(json.toString(), Charsets.UTF_8)
    }
}

class BenchmarkStore(private val dataDir: File) {
    private val file = File(dataDir, "benchmarks.json")
    private val lock = Any()

    fun load(): List<PairBenchmark> = synchronized(lock) {
        if (!file.isFile) return emptyList()
        runCatching {
            val array = JSONArray(file.readText(Charsets.UTF_8))
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val peer = item.optString("peer")
                if (peer.isBlank()) return@mapNotNull null
                PairBenchmark(
                    peerId = peer,
                    direction = item.optString("direction", "send"),
                    bestMedianMBps = item.optDouble("MBps", 0.0),
                    optimalConnections = item.optInt("connections", 1).coerceIn(1, 24),
                    optimalParallelFiles = item.optInt("files", 1).coerceIn(1, 8),
                    chunkSizeMiB = item.optInt("chunk", 8).coerceIn(1, 32),
                    testedAt = item.optLong("tested", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun find(peerId: String, direction: String = "send"): PairBenchmark? =
        load().firstOrNull { it.peerId == peerId && it.direction == direction }

    fun save(result: PairBenchmark) = synchronized(lock) {
        val updated = load().filterNot {
            it.peerId == result.peerId && it.direction == result.direction
        } + result
        val array = JSONArray()
        updated.forEach { item ->
            array.put(
                JSONObject()
                    .put("peer", item.peerId)
                    .put("direction", item.direction)
                    .put("MBps", item.bestMedianMBps)
                    .put("connections", item.optimalConnections)
                    .put("files", item.optimalParallelFiles)
                    .put("chunk", item.chunkSizeMiB)
                    .put("tested", item.testedAt)
            )
        }
        dataDir.mkdirs()
        file.writeText(array.toString(), Charsets.UTF_8)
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
