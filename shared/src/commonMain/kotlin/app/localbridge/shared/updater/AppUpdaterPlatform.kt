package app.localbridge.shared.updater

data class AppUpdateReleaseSource(
    val owner: String,
    val repo: String,
    val userAgent: String
)

data class AppUpdateAssetSelector(
    val fileExtensions: List<String>,
    val contentTypes: List<String> = emptyList(),
    val preferredNameFragments: List<String> = emptyList(),
    val fallbackNameFragments: List<String> = emptyList()
)

data class UpdaterHttpResponse(
    val status: Int,
    val body: String
)

/** Platform hooks used by the shared updater repository and controller. */
expect object AppUpdaterPlatform {
    val isSupported: Boolean
    val isDebugBuild: Boolean
    val hasSingleUpdateChannel: Boolean
    val releaseSource: AppUpdateReleaseSource
    val assetSelector: AppUpdateAssetSelector
    val currentVersionName: String

    fun getSupportedAbis(): List<String>
    fun getIgnoredTag(): String?
    fun setIgnoredTag(tag: String?)
    fun getUpdateChannel(): String?
    fun setUpdateChannel(channel: String)
    fun deleteDownloadedUpdate(path: String)

    suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse

    suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String>

    fun canInstallDownloadedUpdate(): Boolean
    fun openInstallPermissionSettings()
    fun installDownloadedUpdate(path: String): Result<Unit>
}

/** Injectable seam over [AppUpdaterPlatform] so shared logic can be unit tested. */
internal interface AppUpdaterPlatformGateway {
    val isSupported: Boolean
    val isDebugBuild: Boolean
    val hasSingleUpdateChannel: Boolean
    val releaseSource: AppUpdateReleaseSource
    val assetSelector: AppUpdateAssetSelector
    val currentVersionName: String

    fun getSupportedAbis(): List<String>
    fun getIgnoredTag(): String?
    fun setIgnoredTag(tag: String?)
    fun getUpdateChannel(): String?
    fun setUpdateChannel(channel: String)
    fun deleteDownloadedUpdate(path: String)
    suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse
    suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String>
    fun canInstallDownloadedUpdate(): Boolean
    fun openInstallPermissionSettings()
    fun installDownloadedUpdate(path: String): Result<Unit>
}

internal object SystemAppUpdaterPlatform : AppUpdaterPlatformGateway {
    override val isSupported: Boolean get() = AppUpdaterPlatform.isSupported
    override val isDebugBuild: Boolean get() = AppUpdaterPlatform.isDebugBuild
    override val hasSingleUpdateChannel: Boolean get() = AppUpdaterPlatform.hasSingleUpdateChannel
    override val releaseSource: AppUpdateReleaseSource get() = AppUpdaterPlatform.releaseSource
    override val assetSelector: AppUpdateAssetSelector get() = AppUpdaterPlatform.assetSelector
    override val currentVersionName: String get() = AppUpdaterPlatform.currentVersionName

    override fun getSupportedAbis(): List<String> = AppUpdaterPlatform.getSupportedAbis()
    override fun getIgnoredTag(): String? = AppUpdaterPlatform.getIgnoredTag()
    override fun setIgnoredTag(tag: String?) = AppUpdaterPlatform.setIgnoredTag(tag)
    override fun getUpdateChannel(): String? = AppUpdaterPlatform.getUpdateChannel()
    override fun setUpdateChannel(channel: String) = AppUpdaterPlatform.setUpdateChannel(channel)
    override fun deleteDownloadedUpdate(path: String) = AppUpdaterPlatform.deleteDownloadedUpdate(path)

    override suspend fun httpGet(url: String, headers: Map<String, String>): UpdaterHttpResponse =
        AppUpdaterPlatform.httpGet(url, headers)

    override suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        expectedSizeBytes: Long?,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<String> = AppUpdaterPlatform.downloadUpdateAsset(
        assetUrl,
        assetName,
        expectedSizeBytes,
        onProgress
    )

    override fun canInstallDownloadedUpdate(): Boolean = AppUpdaterPlatform.canInstallDownloadedUpdate()
    override fun openInstallPermissionSettings() = AppUpdaterPlatform.openInstallPermissionSettings()
    override fun installDownloadedUpdate(path: String): Result<Unit> =
        AppUpdaterPlatform.installDownloadedUpdate(path)
}
