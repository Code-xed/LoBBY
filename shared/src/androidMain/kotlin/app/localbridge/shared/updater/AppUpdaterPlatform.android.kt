package app.localbridge.shared.updater

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.LinkOption

/** Holds the Android application context used by the shared updater platform. */
object AndroidUpdaterRuntime {
    private const val preferencesName = "lobby_updater"
    private const val ignoredTagKey = "ignored_release_tag"
    private const val updateChannelKey = "update_channel"
    private const val fallbackVersionName = "0.9.0-alpha"

    @Volatile
    private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    internal fun getSupportedAbis(): List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()

    internal fun isDebugBuild(): Boolean {
        val context = appContext ?: return false
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    internal fun currentVersionName(): String {
        val context = appContext ?: return fallbackVersionName
        val name = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        return name?.takeIf { it.isNotBlank() } ?: fallbackVersionName
    }

    internal fun getIgnoredTag(): String? =
        preferences()?.getString(ignoredTagKey, null)

    internal fun setIgnoredTag(tag: String?) {
        val prefs = preferences() ?: return
        prefs.edit().apply {
            if (tag == null) remove(ignoredTagKey) else putString(ignoredTagKey, tag)
        }.apply()
    }

    internal fun getUpdateChannel(): String? =
        preferences()?.getString(updateChannelKey, null)

    internal fun setUpdateChannel(channel: String) {
        preferences()?.edit()?.putString(updateChannelKey, channel)?.apply()
    }

    internal fun deleteDownloadedUpdate(path: String) {
        val context = appContext ?: return
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").toPath().toAbsolutePath().normalize()
            val target = File(path).toPath().toAbsolutePath().normalize()
            if (target.parent == updatesDir && Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(target)
            }
        }
    }

    internal suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse =
        withContext(Dispatchers.IO) {
            val connection = openConnection(url, headers)
            val disconnectOnCancel = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { connection.disconnect() }
            }
            try {
                val status = connection.responseCode
                if (status in 300..399) {
                    // API calls target a fixed endpoint; never follow redirects.
                    return@withContext UpdaterHttpResponse(status = status, body = "")
                }
                val declaredLength = connection.contentLengthLong
                if (declaredLength > UpdateDownloadPolicy.MAX_RESPONSE_BYTES) {
                    error("Updater response is too large")
                }
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = readBoundedUtf8(stream, UpdateDownloadPolicy.MAX_RESPONSE_BYTES)
                currentCoroutineContext().ensureActive()
                UpdaterHttpResponse(status = status, body = body)
            } finally {
                disconnectOnCancel?.dispose()
                connection.disconnect()
            }
        }

    internal suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        owner: String,
        repo: String,
        allowedExtensions: List<String>,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            currentCoroutineContext().ensureActive()
            val context = requireContext()
            require(UpdateDownloadPolicy.isAllowedReleaseAssetUrl(assetUrl, owner, repo)) {
                "Update download source was blocked"
            }
            require(
                UpdateDownloadPolicy.isAllowedAssetName(
                    assetName,
                    AppUpdateAssetSelector(fileExtensions = allowedExtensions)
                )
            ) { "Invalid update asset name" }
            require(UpdateDownloadPolicy.isAllowedExpectedSize(expectedSizeBytes)) {
                "Invalid update size in release metadata"
            }
            val safeName = assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            require(safeName.isNotEmpty() && safeName != "." && safeName != "..")
            val updatesDir = File(context.cacheDir, "updates")
            if (!updatesDir.exists() && !updatesDir.mkdirs()) {
                error("Could not create the update download folder")
            }
            if (!Files.isDirectory(updatesDir.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                error("Update download folder is not a regular folder")
            }
            val destination = File(updatesDir, safeName)
            val temp = File.createTempFile("LOBBY-update-", ".part", updatesDir)
            var activeConnection: HttpURLConnection? = null
            val disconnectOnCancel = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { activeConnection?.disconnect() }
            }
            try {
                val contextJob = currentCoroutineContext()
                var currentUrl = assetUrl
                var redirects = 0
                while (true) {
                    contextJob.ensureActive()
                    val connection = openConnection(
                        currentUrl,
                        mapOf("User-Agent" to "LOBBY-Android")
                    )
                    activeConnection = connection
                    val status = connection.responseCode
                    if (status in 300..399) {
                        if (redirects >= UpdateDownloadPolicy.MAX_REDIRECTS) {
                            error("Too many update download redirects")
                        }
                        val location = connection.getHeaderField("Location")
                            ?: error("Update download redirect is missing a location")
                        val nextUrl = runCatching {
                            URL(URL(currentUrl), location).toString()
                        }.getOrElse { error("Update download redirect is invalid") }
                        if (!UpdateDownloadPolicy.isAllowedRedirectUrl(nextUrl, owner, repo)) {
                            error("Update download redirected to an untrusted host")
                        }
                        connection.disconnect()
                        activeConnection = null
                        currentUrl = nextUrl
                        redirects += 1
                        continue
                    }
                    if (status !in 200..299) error("Download failed with HTTP $status")
                    val contentLength = connection.contentLengthLong.takeIf { it > 0L }
                    if (contentLength != null && contentLength > UpdateDownloadPolicy.MAX_UPDATE_BYTES) {
                        error("Update file is too large")
                    }
                    if (expectedSizeBytes != null && contentLength != null && contentLength != expectedSizeBytes) {
                        error("Update size does not match release metadata")
                    }
                    val progressTotal = expectedSizeBytes ?: contentLength
                    val input = connection.inputStream ?: error("Empty download body")
                    input.use { source ->
                        FileOutputStream(temp).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var downloaded = 0L
                            while (true) {
                                contextJob.ensureActive()
                                val read = source.read(buffer)
                                contextJob.ensureActive()
                                if (read <= 0) break
                                downloaded += read
                                if (downloaded > UpdateDownloadPolicy.MAX_UPDATE_BYTES) {
                                    error("Update file is too large")
                                }
                                if (expectedSizeBytes != null && downloaded > expectedSizeBytes) {
                                    error("Update file is larger than release metadata")
                                }
                                output.write(buffer, 0, read)
                                onProgress(downloaded, progressTotal)
                            }
                            output.flush()
                            if (expectedSizeBytes != null && downloaded != expectedSizeBytes) {
                                error("Update size does not match release metadata")
                            }
                            if (contentLength != null && downloaded != contentLength) {
                                error("Download was interrupted")
                            }
                        }
                    }
                    break
                }
                clearOldUpdates(updatesDir, destination.name, temp)
                if (destination.exists()) destination.delete()
                if (!temp.renameTo(destination)) {
                    temp.copyTo(destination, overwrite = true)
                    temp.delete()
                }
                if (!Files.isRegularFile(destination.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    error("Downloaded update could not be saved")
                }
                Result.success(destination.absolutePath)
            } catch (error: Throwable) {
                temp.delete()
                throw error
            } finally {
                disconnectOnCancel?.dispose()
                activeConnection?.disconnect()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    internal fun canRequestPackageInstalls(): Boolean {
        val context = appContext ?: return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return try {
            context.packageManager.canRequestPackageInstalls()
        } catch (_: SecurityException) {
            true
        }
    }

    internal fun openUnknownSourcesSettings() {
        val context = appContext ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    internal fun installDownloadedUpdate(path: String): Result<Unit> = runCatching {
        val context = requireContext()
        val apkFile = validateDownloadedApk(context, path)

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(apkUri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    internal fun validateDownloadedApk(context: Context, path: String): File {
        val updatesDir = File(context.cacheDir, "updates").toPath().toAbsolutePath().normalize()
        val candidate = File(path).toPath().toAbsolutePath().normalize()
        check(candidate.parent == updatesDir) { "Update file is outside the download folder." }
        check(Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) {
            "Downloaded update file is missing."
        }
        val apkFile = candidate.toFile()
        check(
            UpdateDownloadPolicy.isAllowedAssetName(
                apkFile.name,
                AppUpdateAssetSelector(fileExtensions = listOf(".apk"))
            )
        ) { "Downloaded update has an unexpected file type." }
        check(apkFile.length() in 1..UpdateDownloadPolicy.MAX_UPDATE_BYTES) {
            "Downloaded update has an invalid size."
        }
        val archiveInfo = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        check(archiveInfo?.packageName == context.packageName) {
            "Downloaded update does not match this app."
        }
        return apkFile
    }

    private fun preferences() =
        appContext?.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    private fun requireContext(): Context =
        requireNotNull(appContext) { "AndroidUpdaterRuntime.initialize must be called before use." }

    private fun openConnection(
        url: String,
        headers: Map<String, String>
    ): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 60_000
        readTimeout = 60_000
        instanceFollowRedirects = false
        headers.forEach { (name, value) -> setRequestProperty(name, value) }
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

    private fun clearOldUpdates(directory: File, newFileName: String, pending: File) {
        val extension = newFileName.substringAfterLast('.', missingDelimiterValue = "")
        val pendingPath = runCatching { pending.canonicalPath }.getOrDefault(pending.absolutePath)
        directory.listFiles()?.forEach { file ->
            val isRegular = runCatching { file.isFile && file.canonicalPath != pendingPath }.getOrDefault(false)
            if (!isRegular) return@forEach
            val sameExtension = extension.isNotEmpty() &&
                file.name.endsWith(".$extension", ignoreCase = true)
            val stalePartial = file.name.endsWith(".part", ignoreCase = true)
            if (sameExtension || stalePartial) runCatching { file.delete() }
        }
    }
}

actual object AppUpdaterPlatform {
    actual val isSupported: Boolean = true
    actual val isDebugBuild: Boolean
        get() = AndroidUpdaterRuntime.isDebugBuild()
    actual val hasSingleUpdateChannel: Boolean = false

    actual val releaseSource: AppUpdateReleaseSource = AppUpdateReleaseSource(
        owner = "Code-xed",
        repo = "LoBBY",
        userAgent = "LoBBY-Android"
    )

    actual val assetSelector: AppUpdateAssetSelector
        get() = AppUpdateAssetSelector(
            fileExtensions = listOf(".apk"),
            contentTypes = listOf("application/vnd.android.package-archive"),
            preferredNameFragments = AndroidUpdaterRuntime.getSupportedAbis(),
            fallbackNameFragments = listOf("universal", "all")
        )

    actual val currentVersionName: String
        get() = AndroidUpdaterRuntime.currentVersionName()

    actual fun getSupportedAbis(): List<String> = AndroidUpdaterRuntime.getSupportedAbis()
    actual fun getIgnoredTag(): String? = AndroidUpdaterRuntime.getIgnoredTag()
    actual fun setIgnoredTag(tag: String?) = AndroidUpdaterRuntime.setIgnoredTag(tag)
    actual fun getUpdateChannel(): String? = AndroidUpdaterRuntime.getUpdateChannel()
    actual fun setUpdateChannel(channel: String) = AndroidUpdaterRuntime.setUpdateChannel(channel)
    actual fun deleteDownloadedUpdate(path: String) =
        AndroidUpdaterRuntime.deleteDownloadedUpdate(path)

    actual suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse =
        AndroidUpdaterRuntime.httpGet(url, headers)

    actual suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> = AndroidUpdaterRuntime.downloadUpdateAsset(
        assetUrl = assetUrl,
        assetName = assetName,
        expectedSizeBytes = expectedSizeBytes,
        owner = releaseSource.owner,
        repo = releaseSource.repo,
        allowedExtensions = assetSelector.fileExtensions,
        onProgress = onProgress
    )

    actual fun canInstallDownloadedUpdate(): Boolean =
        AndroidUpdaterRuntime.canRequestPackageInstalls()

    actual fun openInstallPermissionSettings() =
        AndroidUpdaterRuntime.openUnknownSourcesSettings()

    actual fun installDownloadedUpdate(path: String): Result<Unit> =
        AndroidUpdaterRuntime.installDownloadedUpdate(path)
}
