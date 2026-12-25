package app.localbridge.shared.updater

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.time.Duration
import java.util.Locale
import java.util.Properties
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

enum class DesktopUpdaterOs {
    WINDOWS,
    LINUX,
    MACOS,
    UNKNOWN
}

enum class LinuxInstallMethod {
    RPM,
    DEB,
    UNKNOWN
}

/** Runtime storage and environment helpers for the desktop updater. */
object DesktopUpdaterRuntime {
    private const val preferencesFileName = "updater.properties"
    private const val ignoredTagKey = "ignored_release_tag"
    private const val updateChannelKey = "update_channel"
    private const val fallbackVersionName = "0.9.0-alpha"

    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(60))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()

    @Volatile
    private var dataDirOverride: File? = null

    val currentOs: DesktopUpdaterOs by lazy { detectDesktopUpdaterOs() }

    val installMethod: LinuxInstallMethod by lazy {
        if (currentOs == DesktopUpdaterOs.LINUX) detectLinuxInstallMethod() else LinuxInstallMethod.UNKNOWN
    }

    val versionName: String by lazy { readPackagedVersionName() }

    fun initialize(dataDir: File) {
        dataDirOverride = dataDir
    }

    internal fun dataDir(): File = dataDirOverride ?: defaultDataDir()

    @Synchronized
    internal fun getPreference(key: String): String? =
        loadPreferences().getProperty(key)?.takeIf { it.isNotEmpty() }

    @Synchronized
    internal fun putPreference(key: String, value: String?) {
        val properties = loadPreferences()
        if (value == null) {
            properties.remove(key)
        } else {
            properties.setProperty(key, value)
        }
        savePreferences(properties)
    }

    internal fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse {
        val builder = HttpRequest.newBuilder()
            .uri(URI(url))
            .timeout(Duration.ofSeconds(60))
            .GET()
        headers.forEach { (name, value) -> builder.header(name, value) }
        val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream())
        try {
            val status = response.statusCode()
            if (status in 300..399) {
                return UpdaterHttpResponse(status = status, body = "")
            }
            val declaredLength = response.headers()
                .firstValue("Content-Length")
                .orElse(null)
                ?.toLongOrNull()
            if (declaredLength != null && declaredLength > UpdateDownloadPolicy.MAX_RESPONSE_BYTES) {
                error("Updater response is too large")
            }
            val body = readBoundedUtf8(response.body(), UpdateDownloadPolicy.MAX_RESPONSE_BYTES)
            return UpdaterHttpResponse(status = status, body = body)
        } finally {
            response.body()?.close()
        }
    }

    private fun readBoundedUtf8(stream: InputStream?, maxBytes: Long): String {
        if (stream == null) return ""
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) error("Updater response is too large")
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    internal fun httpClient(): HttpClient = client

    internal fun deleteDownloadedUpdate(path: String) {
        runCatching {
            val directory = updateDirectory(dataDir().toPath()).toAbsolutePath().normalize()
            val target = File(path).toPath().toAbsolutePath().normalize()
            if (target.parent == directory && Files.isRegularFile(target, NOFOLLOW_LINKS)) {
                Files.deleteIfExists(target)
            }
        }
    }

    internal fun isDebugBuild(): Boolean = false

    internal fun getSupportedAbis(): List<String> = emptyList()

    internal fun getIgnoredTag(): String? = getPreference(ignoredTagKey)

    internal fun setIgnoredTag(tag: String?) = putPreference(ignoredTagKey, tag)

    internal fun getUpdateChannel(): String? = getPreference(updateChannelKey)

    internal fun setUpdateChannel(channel: String) = putPreference(updateChannelKey, channel)

    internal fun assetSelector(): AppUpdateAssetSelector = when (currentOs) {
        DesktopUpdaterOs.WINDOWS -> AppUpdateAssetSelector(
            fileExtensions = listOf(".msi"),
            preferredNameFragments = desktopArchitectureFragments() + listOf("windows", "win"),
            fallbackNameFragments = listOf("universal", "all")
        )
        DesktopUpdaterOs.LINUX -> AppUpdateAssetSelector(
            fileExtensions = linuxUpdateFileExtensions(installMethod),
            preferredNameFragments = desktopArchitectureFragments() + listOf("linux"),
            fallbackNameFragments = listOf("universal", "all")
        )
        else -> AppUpdateAssetSelector(fileExtensions = emptyList())
    }

    private fun loadPreferences(): Properties {
        val properties = Properties()
        val file = File(dataDir(), preferencesFileName)
        if (file.isFile) {
            runCatching {
                file.inputStream().use { properties.load(it) }
            }
        }
        return properties
    }

    private fun savePreferences(properties: Properties) {
        runCatching {
            val directory = dataDir().apply { mkdirs() }
            val target = File(directory, preferencesFileName)
            val temp = File.createTempFile("lobby-updater-", ".tmp", directory)
            try {
                temp.outputStream().use { properties.store(it, null) }
                if (!temp.renameTo(target)) {
                    target.delete()
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                    }
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    private fun readPackagedVersionName(): String {
        val properties = Properties()
        runCatching {
            val loader = DesktopUpdaterRuntime::class.java.classLoader
            val stream = loader?.getResourceAsStream("lobby-version.properties")
                ?: Thread.currentThread().contextClassLoader?.getResourceAsStream("lobby-version.properties")
            stream?.use { properties.load(it) }
        }
        return properties.getProperty("versionName")?.takeIf { it.isNotBlank() } ?: fallbackVersionName
    }

    private fun defaultDataDir(): File {
        val home = System.getProperty("user.home").orEmpty()
        val os = currentOs
        val root = when (os) {
            DesktopUpdaterOs.WINDOWS -> {
                val appData = System.getenv("APPDATA")
                if (!appData.isNullOrBlank()) File(appData, "LoBBY") else File(home, ".lobby")
            }
            DesktopUpdaterOs.LINUX -> {
                val xdgData = System.getenv("XDG_DATA_HOME")
                val base = if (!xdgData.isNullOrBlank()) File(xdgData) else File(home, ".local/share")
                File(base, "lobby")
            }
            DesktopUpdaterOs.MACOS -> File(home, "Library/Application Support/LoBBY")
            DesktopUpdaterOs.UNKNOWN -> File(home, ".lobby")
        }
        root.mkdirs()
        return root
    }

    private fun detectDesktopUpdaterOs(): DesktopUpdaterOs {
        val os = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
        return when {
            os.contains("win") -> DesktopUpdaterOs.WINDOWS
            os.contains("mac") || os.contains("darwin") -> DesktopUpdaterOs.MACOS
            os.contains("linux") -> DesktopUpdaterOs.LINUX
            else -> DesktopUpdaterOs.UNKNOWN
        }
    }

    private fun detectLinuxInstallMethod(): LinuxInstallMethod {
        val launcher = linuxLauncherPathFrom(
            jpackageAppPath = System.getProperty("jpackage.app-path"),
            processCommand = ProcessHandle.current().info().command().orElse(null)
        )
        return resolveLinuxInstallMethod(
            launcherPath = launcher,
            isOwnedByRpm = { path -> packageQuerySucceeds(listOf("rpm", "-qf", path)) },
            isOwnedByDpkg = { path -> packageQuerySucceeds(listOf("dpkg", "-S", path)) }
        )
    }

    private fun packageQuerySucceeds(command: List<String>): Boolean = runCatching {
        val process = ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        if (!process.waitFor(3L, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return@runCatching false
        }
        process.exitValue() == 0
    }.getOrDefault(false)
}

fun desktopArchitectureFragments(): List<String> {
    val arch = System.getProperty("os.arch").orEmpty().lowercase(Locale.ROOT)
    return when {
        arch == "aarch64" || arch == "arm64" -> listOf("arm64", "aarch64")
        arch == "x86" || arch == "i386" || arch == "i686" -> listOf("x86", "i386", "i686")
        arch.contains("64") -> listOf("x64", "x86_64", "amd64")
        else -> emptyList()
    }
}

fun updateDirectory(root: Path): Path {
    val directory = root.resolve("updates")
    for (path in listOf(root, directory)) {
        Files.createDirectories(path)
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        check(attributes.isDirectory && !attributes.isOther) { "Update directory is not a regular folder" }
    }
    return directory
}

fun clearOldUpdates(directory: Path, extensions: List<String>, pending: Path) {
    Files.newDirectoryStream(directory).use { files ->
        for (file in files) {
            if (file == pending || !Files.isRegularFile(file, NOFOLLOW_LINKS)) continue
            val name = file.fileName.toString()
            val lowerName = name.lowercase(Locale.ROOT)
            val installerName = if (lowerName.endsWith(".part")) name.dropLast(5) else name
            val matchesExtension = extensions.any { installerName.endsWith(it, ignoreCase = true) }
            val stalePartial = lowerName.endsWith(".part") &&
                lowerName.startsWith("lobby-update-")
            if (matchesExtension || stalePartial) {
                runCatching { Files.deleteIfExists(file) }
            }
        }
    }
}

fun windowsInstallerCommand(updateFile: File): List<String> =
    if (updateFile.extension.equals("msi", ignoreCase = true)) {
        listOf("msiexec", "/i", updateFile.absolutePath)
    } else {
        listOf(updateFile.absolutePath)
    }

fun linuxInstallerCommand(updateFile: File): List<String> =
    listOf("xdg-open", updateFile.absolutePath)

fun linuxUpdateFileExtensions(method: LinuxInstallMethod): List<String> = when (method) {
    LinuxInstallMethod.RPM -> listOf(".rpm")
    LinuxInstallMethod.DEB -> listOf(".deb")
    LinuxInstallMethod.UNKNOWN -> listOf(".deb", ".rpm")
}

fun resolveLinuxInstallMethod(
    launcherPath: String?,
    isOwnedByRpm: (String) -> Boolean,
    isOwnedByDpkg: (String) -> Boolean
): LinuxInstallMethod {
    val path = launcherPath?.takeIf { it.isNotBlank() } ?: return LinuxInstallMethod.UNKNOWN
    if (isOwnedByRpm(path)) return LinuxInstallMethod.RPM
    if (isOwnedByDpkg(path)) return LinuxInstallMethod.DEB
    return LinuxInstallMethod.UNKNOWN
}

fun linuxLauncherPathFrom(
    jpackageAppPath: String?,
    processCommand: String?
): String? {
    jpackageAppPath?.takeIf { it.isNotBlank() }?.let { return it }
    val command = processCommand?.takeIf { it.isNotBlank() } ?: return null
    return command.takeIf { File(it).name != "java" }
}

fun validateUpdateInstallerPath(
    updatePath: String,
    updatesDirectory: Path,
    allowedExtensions: List<String>
): Path {
    val directory = updatesDirectory.toAbsolutePath().normalize()
    val candidate = File(updatePath).toPath().toAbsolutePath().normalize()
    require(candidate.parent == directory) { "Update file is outside the download folder." }
    require(Files.isRegularFile(candidate, NOFOLLOW_LINKS)) {
        "Downloaded update file is missing."
    }
    val name = candidate.fileName?.toString().orEmpty()
    require(UpdateDownloadPolicy.isAllowedFileName(name, allowedExtensions)) {
        "Downloaded update has an unexpected file type."
    }
    require(Files.size(candidate) in 1..UpdateDownloadPolicy.MAX_UPDATE_BYTES) {
        "Downloaded update has an invalid size."
    }
    return candidate
}

actual object AppUpdaterPlatform {
    actual val isSupported: Boolean
        get() = DesktopUpdaterRuntime.currentOs.let {
            it == DesktopUpdaterOs.WINDOWS || it == DesktopUpdaterOs.LINUX
        }
    actual val isDebugBuild: Boolean
        get() = DesktopUpdaterRuntime.isDebugBuild()
    actual val hasSingleUpdateChannel: Boolean = false

    actual val releaseSource: AppUpdateReleaseSource = AppUpdateReleaseSource(
        owner = "Code-xed",
        repo = "LoBBY",
        userAgent = "LoBBY-Desktop"
    )

    actual val assetSelector: AppUpdateAssetSelector
        get() = DesktopUpdaterRuntime.assetSelector()

    actual val currentVersionName: String
        get() = DesktopUpdaterRuntime.versionName

    actual fun getSupportedAbis(): List<String> = DesktopUpdaterRuntime.getSupportedAbis()

    actual fun getIgnoredTag(): String? = DesktopUpdaterRuntime.getIgnoredTag()

    actual fun setIgnoredTag(tag: String?) = DesktopUpdaterRuntime.setIgnoredTag(tag)

    actual fun getUpdateChannel(): String? = DesktopUpdaterRuntime.getUpdateChannel()

    actual fun setUpdateChannel(channel: String) = DesktopUpdaterRuntime.setUpdateChannel(channel)

    actual fun deleteDownloadedUpdate(path: String) = DesktopUpdaterRuntime.deleteDownloadedUpdate(path)

    actual suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse =
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val response = DesktopUpdaterRuntime.httpGet(url, headers)
            currentCoroutineContext().ensureActive()
            response
        }

    actual suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val context = currentCoroutineContext()
            context.ensureActive()
            require(
                UpdateDownloadPolicy.isAllowedReleaseAssetUrl(
                    assetUrl,
                    releaseSource.owner,
                    releaseSource.repo
                )
            ) { "Update download source was blocked" }
            require(UpdateDownloadPolicy.isAllowedAssetName(assetName, assetSelector)) {
                "Invalid update asset name"
            }
            require(UpdateDownloadPolicy.isAllowedExpectedSize(expectedSizeBytes)) {
                "Invalid update size in release metadata"
            }
            val safeName = assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            require(safeName.isNotEmpty() && safeName != "." && safeName != "..") {
                "Invalid update asset name"
            }

            var currentUrl = assetUrl
            var redirects = 0
            var response: HttpResponse<InputStream>? = null
            while (true) {
                context.ensureActive()
                val request = HttpRequest.newBuilder()
                    .uri(URI(currentUrl))
                    .timeout(Duration.ofSeconds(60))
                    .header("User-Agent", "LoBBY-Desktop")
                    .GET()
                    .build()
                val candidate = DesktopUpdaterRuntime.httpClient()
                    .send(request, HttpResponse.BodyHandlers.ofInputStream())
                val status = candidate.statusCode()
                if (status in 300..399) {
                    candidate.body()?.close()
                    if (redirects >= UpdateDownloadPolicy.MAX_REDIRECTS) {
                        error("Too many update download redirects")
                    }
                    val location = candidate.headers().firstValue("location").orElse(null)
                        ?: error("Update download redirect is missing a location")
                    val nextUrl = runCatching {
                        URI(currentUrl).resolve(location).toString()
                    }.getOrElse { error("Update download redirect is invalid") }
                    if (!UpdateDownloadPolicy.isAllowedRedirectUrl(
                            nextUrl,
                            releaseSource.owner,
                            releaseSource.repo
                        )
                    ) {
                        error("Update download redirected to an untrusted host")
                    }
                    currentUrl = nextUrl
                    redirects += 1
                    continue
                }
                if (status !in 200..299) {
                    candidate.body()?.close()
                    error("Download failed with HTTP $status")
                }
                response = candidate
                break
            }
            val finalResponse = response ?: error("Empty download body")
            val body = finalResponse.body() ?: error("Empty download body")
            body.use { input ->
                val declaredLength = finalResponse.headers()
                    .firstValue("Content-Length")
                    .orElse(null)
                    ?.toLongOrNull()
                val contentLength = declaredLength?.takeIf { it > 0L }
                if (contentLength != null && contentLength > UpdateDownloadPolicy.MAX_UPDATE_BYTES) {
                    error("Update file is too large")
                }
                if (expectedSizeBytes != null && contentLength != null && contentLength != expectedSizeBytes) {
                    error("Update size does not match release metadata")
                }
                val totalBytes = expectedSizeBytes ?: contentLength
                val directory = updateDirectory(DesktopUpdaterRuntime.dataDir().toPath())
                val destination = directory.resolve(safeName)
                val temp = Files.createTempFile(directory, "LoBBY-update-", ".part")
                try {
                    var downloaded = 0L
                    Files.newOutputStream(
                        temp,
                        StandardOpenOption.WRITE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        NOFOLLOW_LINKS
                    ).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            context.ensureActive()
                            val read = input.read(buffer)
                            context.ensureActive()
                            if (read <= 0) break
                            downloaded += read.toLong()
                            if (downloaded > UpdateDownloadPolicy.MAX_UPDATE_BYTES) {
                                error("Update file is too large")
                            }
                            if (expectedSizeBytes != null && downloaded > expectedSizeBytes) {
                                error("Update file is larger than release metadata")
                            }
                            output.write(buffer, 0, read)
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    if (expectedSizeBytes != null && downloaded != expectedSizeBytes) {
                        error("Update size does not match release metadata")
                    }
                    if (contentLength != null && downloaded != contentLength) {
                        error("Download was interrupted")
                    }
                    clearOldUpdates(directory, assetSelector.fileExtensions, temp)
                    val moved = Files.move(
                        temp,
                        destination,
                        StandardCopyOption.REPLACE_EXISTING
                    )
                    if (!Files.isRegularFile(moved, NOFOLLOW_LINKS)) {
                        error("Downloaded update could not be saved")
                    }
                    Result.success(moved.toAbsolutePath().toString())
                } finally {
                    Files.deleteIfExists(temp)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    actual fun canInstallDownloadedUpdate(): Boolean = true

    actual fun openInstallPermissionSettings() = Unit

    actual fun installDownloadedUpdate(path: String): Result<Unit> = runCatching {
        val updatesDirectory = updateDirectory(DesktopUpdaterRuntime.dataDir().toPath())
        val updateFile = validateUpdateInstallerPath(
            updatePath = path,
            updatesDirectory = updatesDirectory,
            allowedExtensions = assetSelector.fileExtensions
        ).toFile()
        launchInstaller(updateFile)
        scheduleAppExit()
    }

    private fun launchInstaller(updateFile: File) {
        val command = when (DesktopUpdaterRuntime.currentOs) {
            DesktopUpdaterOs.WINDOWS -> windowsInstallerCommand(updateFile)
            DesktopUpdaterOs.LINUX -> linuxInstallerCommand(updateFile)
            else -> error("Desktop updates are not supported on this operating system.")
        }
        ProcessBuilder(command).start()
    }

    private fun scheduleAppExit() {
        thread(name = "lobby-updater-exit", isDaemon = true) {
            Thread.sleep(500L)
            exitProcess(0)
        }
    }
}
