package app.localbridge.shared.updater

actual object AppUpdaterPlatform {
    actual val isSupported: Boolean = false
    actual val isDebugBuild: Boolean = false
    actual val hasSingleUpdateChannel: Boolean = false

    actual val releaseSource: AppUpdateReleaseSource = AppUpdateReleaseSource(
        owner = "Code-xed",
        repo = "LoBBY",
        userAgent = "LoBBY-iOS"
    )

    actual val assetSelector: AppUpdateAssetSelector = AppUpdateAssetSelector(
        fileExtensions = emptyList()
    )

    actual val currentVersionName: String = "0.9.0-alpha"

    actual fun getSupportedAbis(): List<String> = emptyList()
    actual fun getIgnoredTag(): String? = null
    actual fun setIgnoredTag(tag: String?) = Unit
    actual fun getUpdateChannel(): String? = null
    actual fun setUpdateChannel(channel: String) = Unit
    actual fun deleteDownloadedUpdate(path: String) = Unit

    actual suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse =
        error("In-app updates are not available on this build.")

    actual suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> = Result.failure(
        IllegalStateException("In-app updates are not available on this build.")
    )

    actual fun canInstallDownloadedUpdate(): Boolean = false
    actual fun openInstallPermissionSettings() = Unit
    actual fun installDownloadedUpdate(path: String): Result<Unit> = Result.failure(
        IllegalStateException("In-app updates are not available on this build.")
    )
}
