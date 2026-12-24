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
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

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
        runCatching { File(path).delete() }
    }

    internal suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse =
        withContext(Dispatchers.IO) {
            val connection = openConnection(url, headers)
            val disconnectOnCancel = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { connection.disconnect() }
            }
            try {
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { reader -> reader.readText() }
                    .orEmpty()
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
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            currentCoroutineContext().ensureActive()
            val context = requireContext()
            val safeName = assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            require(safeName.isNotEmpty() && safeName != "." && safeName != "..")
            val updatesDir = File(context.cacheDir, "updates")
            if (!updatesDir.exists() && !updatesDir.mkdirs()) {
                error("Could not create the update download folder")
            }
            val destination = File(updatesDir, safeName)
            val connection = openConnection(
                assetUrl,
                mapOf("User-Agent" to "LoBBY-Android")
            )
            val temp = File.createTempFile("LoBBY-update-", ".part", updatesDir)
            val disconnectOnCancel = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { connection.disconnect() }
            }
            try {
                val status = connection.responseCode
                if (status !in 200..299) error("Download failed with HTTP $status")
                val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                val input = connection.inputStream ?: error("Empty download body")
                input.use { source ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var downloaded = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = source.read(buffer)
                            currentCoroutineContext().ensureActive()
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalBytes)
                        }
                        output.flush()
                    }
                }
                clearOldUpdates(updatesDir, destination.name, temp)
                if (destination.exists()) destination.delete()
                if (!temp.renameTo(destination)) {
                    temp.copyTo(destination, overwrite = true)
                    temp.delete()
                }
                Result.success(destination.absolutePath)
            } catch (error: Throwable) {
                temp.delete()
                throw error
            } finally {
                disconnectOnCancel?.dispose()
                connection.disconnect()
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
        val apkFile = File(path)
        check(apkFile.exists()) { "Downloaded update file is missing." }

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
        instanceFollowRedirects = true
        headers.forEach { (name, value) -> setRequestProperty(name, value) }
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
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> = AndroidUpdaterRuntime.downloadUpdateAsset(assetUrl, assetName, onProgress)

    actual fun canInstallDownloadedUpdate(): Boolean =
        AndroidUpdaterRuntime.canRequestPackageInstalls()

    actual fun openInstallPermissionSettings() =
        AndroidUpdaterRuntime.openUnknownSourcesSettings()

    actual fun installDownloadedUpdate(path: String): Result<Unit> =
        AndroidUpdaterRuntime.installDownloadedUpdate(path)
}
