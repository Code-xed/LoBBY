package app.localbridge.shared.updater

import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

internal fun <T> runSuspendBlock(block: suspend () -> T): T {
    var outcome: Result<T>? = null
    block.startCoroutine(object : Continuation<T> {
        override val context: CoroutineContext = EmptyCoroutineContext
        override fun resumeWith(result: Result<T>) {
            outcome = result
        }
    })
    return (outcome ?: error("Suspend block did not complete synchronously")).getOrThrow()
}

internal class FakeUpdaterPlatform(
    override var isSupported: Boolean = true,
    override var isDebugBuild: Boolean = false,
    override var hasSingleUpdateChannel: Boolean = false,
    override var releaseSource: AppUpdateReleaseSource = AppUpdateReleaseSource(
        owner = "Code-xed",
        repo = "LoBBY",
        userAgent = "LoBBY-Test"
    ),
    override var assetSelector: AppUpdateAssetSelector = AppUpdateAssetSelector(
        fileExtensions = listOf(".apk"),
        contentTypes = listOf("application/vnd.android.package-archive"),
        preferredNameFragments = listOf("x86_64"),
        fallbackNameFragments = listOf("universal", "all")
    ),
    override var currentVersionName: String = "1.0.0"
) : AppUpdaterPlatformGateway {
    var abis: List<String> = listOf("x86_64")
    var ignoredTagValue: String? = null
    var storedChannel: String? = null
    val deletedPaths = mutableListOf<String>()
    val installedPaths = mutableListOf<String>()
    var permissionSettingsOpened = 0
    var canInstall = true
    var installResult: Result<Unit> = Result.success(Unit)
    var downloadResult: Result<String> = Result.success("/cache/updates/LoBBY-update.apk")
    var downloadCalls = 0
    var downloadHandler: (suspend (
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ) -> Result<String>)? = null
    val httpRequests = mutableListOf<Pair<String, Map<String, String>>>()
    var httpHandler: (suspend (url: String, headers: Map<String, String>) -> UpdaterHttpResponse)? = null

    override fun getSupportedAbis(): List<String> = abis

    override fun getIgnoredTag(): String? = ignoredTagValue

    override fun setIgnoredTag(tag: String?) {
        ignoredTagValue = tag
    }

    override fun getUpdateChannel(): String? = storedChannel

    override fun setUpdateChannel(channel: String) {
        storedChannel = channel
    }

    override fun deleteDownloadedUpdate(path: String) {
        deletedPaths += path
    }

    override suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse {
        httpRequests += url to headers
        return httpHandler?.invoke(url, headers)
            ?: UpdaterHttpResponse(status = 404, body = "")
    }

    override suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> {
        downloadCalls += 1
        downloadHandler?.let { handler -> return handler(assetUrl, assetName, expectedSizeBytes, onProgress) }
        onProgress(50L, 100L)
        return downloadResult
    }

    override fun canInstallDownloadedUpdate(): Boolean = canInstall

    override fun openInstallPermissionSettings() {
        permissionSettingsOpened += 1
    }

    override fun installDownloadedUpdate(path: String): Result<Unit> {
        installedPaths += path
        return installResult
    }
}

internal fun sampleUpdate(tag: String) = AppUpdate(
    tag = tag,
    title = "LoBBY $tag",
    notes = "Release notes for $tag",
    releaseUrl = "https://github.com/Code-xed/LoBBY/releases/tag/$tag",
    assetName = "LOBBY-$tag.apk",
    assetUrl = "https://github.com/Code-xed/LoBBY/releases/download/v$tag/LOBBY-$tag.apk",
    assetSizeBytes = 12_582_912L
)
