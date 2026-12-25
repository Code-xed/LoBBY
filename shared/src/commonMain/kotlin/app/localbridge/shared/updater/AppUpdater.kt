package app.localbridge.shared.updater

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUpdate(
    val tag: String,
    val title: String,
    val notes: String,
    val releaseUrl: String?,
    val assetName: String,
    val assetUrl: String,
    val assetSizeBytes: Long?
)

data class AppUpdaterUiState(
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val isChecking: Boolean = false,
    val update: AppUpdate? = null,
    val isUpdateAvailable: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadedUpdatePath: String? = null,
    val showDialog: Boolean = false,
    val showInstallPermissionDialog: Boolean = false,
    val errorMessage: String? = null,
    val isDebugTest: Boolean = false
)

class AppUpdaterController internal constructor(
    private val scope: CoroutineScope,
    private val platform: AppUpdaterPlatformGateway = SystemAppUpdaterPlatform,
    private val preferences: UpdatePreferences = UpdatePreferences.shared,
    private val fetchUpdate: suspend (UpdateChannel) -> Result<AppUpdate> = { channel ->
        AppUpdaterRepository.getLatestChannelUpdate(channel, platform)
    },
    private val onFeedback: (String) -> Unit = {}
) {
    private val _uiState = MutableStateFlow(AppUpdaterUiState(updateChannel = preferences.channel.value))
    val uiState: StateFlow<AppUpdaterUiState> = _uiState.asStateFlow()

    private var autoCheckStarted = false
    private var updateCheckJob: Job? = null
    private var downloadJob: Job? = null

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            preferences.channel.collect { channel ->
                if (channel != _uiState.value.updateChannel) {
                    updateCheckJob?.cancel()
                    downloadJob?.cancel()
                    _uiState.value.downloadedUpdatePath?.let(platform::deleteDownloadedUpdate)
                    _uiState.value = AppUpdaterUiState(updateChannel = channel)
                    if (!platform.isDebugBuild) {
                        checkForUpdates(force = true, showNoUpdateFeedback = false)
                    }
                }
            }
        }
    }

    fun setUpdateChannel(channel: UpdateChannel) {
        preferences.setChannel(channel)
    }

    fun ensureAutoCheckStarted() {
        if (autoCheckStarted || !platform.isSupported || platform.isDebugBuild) return
        autoCheckStarted = true
        checkForUpdates(force = false, showNoUpdateFeedback = false)
    }

    fun checkForUpdates(force: Boolean, showNoUpdateFeedback: Boolean) {
        if (!platform.isSupported) {
            if (showNoUpdateFeedback) onFeedback("In-app updates are not available on this build.")
            return
        }
        if (_uiState.value.isDownloading) return
        updateCheckJob?.cancel()
        val channel = preferences.channel.value
        updateCheckJob = scope.launch {
            _uiState.update { state ->
                state.copy(
                    isChecking = true,
                    errorMessage = null,
                    showInstallPermissionDialog = false,
                    isDebugTest = false
                )
            }

            val ignoredTag = platform.getIgnoredTag()
            val result = fetchUpdate(channel)
            currentCoroutineContext().ensureActive()
            if (channel != preferences.channel.value) return@launch

            result.onSuccess { update ->
                val remoteNewer = if (channel == UpdateChannel.ALL_RELEASES) {
                    VersionUtils.isRemoteNewerLegacy(update.tag, platform.currentVersionName)
                } else {
                    VersionUtils.isRemoteNewer(update.tag, platform.currentVersionName)
                }
                val ignored = ignoredTag != null && ignoredTag == update.tag
                val shouldShowDialog = remoteNewer && (force || !ignored)

                _uiState.update { state ->
                    state.copy(
                        isChecking = false,
                        update = update.takeIf { remoteNewer },
                        isUpdateAvailable = remoteNewer,
                        isDownloading = false,
                        downloadProgress = null,
                        downloadedUpdatePath = state.downloadedUpdatePath.takeIf {
                            remoteNewer && state.update?.tag == update.tag
                        },
                        showDialog = shouldShowDialog,
                        showInstallPermissionDialog = false,
                        errorMessage = null
                    )
                }

                if (showNoUpdateFeedback && !remoteNewer) {
                    onFeedback(noUpdateMessage(channel))
                }
            }.onFailure { error ->
                _uiState.update { state ->
                    val showError = force && error !is NoChannelReleaseException
                    state.copy(
                        isChecking = false,
                        isDownloading = false,
                        downloadProgress = null,
                        downloadedUpdatePath = null,
                        update = null,
                        isUpdateAvailable = false,
                        showDialog = showError,
                        showInstallPermissionDialog = false,
                        errorMessage = if (showError) error.message ?: "Update check failed" else null
                    )
                }

                if (showNoUpdateFeedback) {
                    onFeedback(
                        if (error is NoChannelReleaseException) {
                            noUpdateMessage(channel)
                        } else {
                            error.message ?: "Update check failed"
                        }
                    )
                }
            }
        }
    }

    private fun noUpdateMessage(channel: UpdateChannel): String =
        if (channel == UpdateChannel.STABLE && VersionUtils.isPrerelease(platform.currentVersionName)) {
            "You'll receive the next stable release when it becomes available"
        } else {
            "You're using the latest version."
        }

    fun dismissDialog() {
        _uiState.update { state ->
            state.copy(
                showDialog = false,
                showInstallPermissionDialog = false,
                errorMessage = null
            )
        }
    }

    fun ignoreThisVersion() {
        val tag = _uiState.value.update?.tag ?: return
        platform.setIgnoredTag(tag)
        dismissDialog()
    }

    fun downloadUpdate() {
        if (_uiState.value.isDownloading) return
        val update = _uiState.value.update ?: return
        if (_uiState.value.isDebugTest) {
            runDebugDownloadTest()
            return
        }

        if (!UpdateDownloadPolicy.isAllowedReleaseAssetUrl(
                update.assetUrl,
                platform.releaseSource.owner,
                platform.releaseSource.repo
            ) ||
            !UpdateDownloadPolicy.isAllowedAssetName(update.assetName, platform.assetSelector)
        ) {
            _uiState.update { state ->
                state.copy(
                    isDownloading = false,
                    downloadProgress = null,
                    errorMessage = "Update download source was blocked",
                    showDialog = true
                )
            }
            return
        }

        val previousDownload = downloadJob
        previousDownload?.cancel()
        val channel = preferences.channel.value
        downloadJob = scope.launch {
            previousDownload?.join()
            val downloadContext = currentCoroutineContext()
            _uiState.update { state ->
                state.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    errorMessage = null
                )
            }

            val result = platform.downloadUpdateAsset(
                assetUrl = update.assetUrl,
                assetName = update.assetName,
                expectedSizeBytes = update.assetSizeBytes
            ) { downloadedBytes, totalBytes ->
                downloadContext.ensureActive()
                val progress = if (totalBytes != null && totalBytes > 0L) {
                    (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
                _uiState.update { state ->
                    if (state.updateChannel == channel) state.copy(downloadProgress = progress) else state
                }
            }
            currentCoroutineContext().ensureActive()
            if (channel != preferences.channel.value) return@launch
            result.onSuccess { path ->
                _uiState.update { state ->
                    state.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        downloadedUpdatePath = path,
                        errorMessage = null
                    )
                }
                installDownloadedUpdate()
            }.onFailure { error ->
                _uiState.update { state ->
                    state.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        downloadedUpdatePath = null,
                        errorMessage = error.message ?: "Download failed",
                        showDialog = true
                    )
                }
            }
        }
    }

    fun installDownloadedUpdate() {
        val updatePath = _uiState.value.downloadedUpdatePath ?: return
        if (!platform.canInstallDownloadedUpdate()) {
            _uiState.update { state ->
                state.copy(showInstallPermissionDialog = true, showDialog = true)
            }
            return
        }
        platform.installDownloadedUpdate(updatePath)
            .onSuccess {
                _uiState.update { state -> state.copy(showInstallPermissionDialog = false) }
            }
            .onFailure { error ->
                _uiState.update { state ->
                    state.copy(
                        errorMessage = error.message ?: "Unable to start installation",
                        showDialog = true
                    )
                }
            }
    }

    fun resumeInstallation() {
        if (platform.canInstallDownloadedUpdate()) {
            installDownloadedUpdate()
        } else {
            platform.openInstallPermissionSettings()
        }
    }

    fun showDebugTestUpdate() {
        if (!platform.isDebugBuild || !platform.isSupported) return

        updateCheckJob?.cancel()
        downloadJob?.cancel()
        val previewExtension = platform.assetSelector.fileExtensions.firstOrNull() ?: ".apk"
        _uiState.value = AppUpdaterUiState(
            updateChannel = preferences.channel.value,
            update = AppUpdate(
                tag = "9.9.9",
                title = "LoBBY 9.9.9",
                notes = """
                    A local preview of the LoBBY update experience.

                    - The update banner pushes the app content down.
                    - Download progress fills the banner with the accent color.
                    - Release notes open from the info button.
                """.trimIndent(),
                releaseUrl = null,
                assetName = "LoBBY-debug-preview$previewExtension",
                assetUrl = "debug://update-preview",
                assetSizeBytes = 42L * 1024L * 1024L
            ),
            isUpdateAvailable = true,
            showDialog = true,
            isDebugTest = true
        )
    }

    private fun runDebugDownloadTest() {
        downloadJob = scope.launch {
            _uiState.update { state ->
                state.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    errorMessage = null
                )
            }
            for (step in 1..100) {
                delay(35)
                _uiState.update { state -> state.copy(downloadProgress = step / 100f) }
            }
            _uiState.update { state ->
                state.copy(
                    isDownloading = false,
                    isUpdateAvailable = false,
                    downloadProgress = 1f
                )
            }
        }
    }
}

@Composable
fun rememberAppUpdaterController(
    onFeedback: (String) -> Unit = {}
): AppUpdaterController {
    val scope = rememberCoroutineScope()
    val latestFeedback by rememberUpdatedState(onFeedback)
    return remember(scope) {
        AppUpdaterController(
            scope = scope,
            onFeedback = { message -> latestFeedback(message) }
        )
    }
}

internal fun formatUpdateSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var value = sizeBytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex += 1
    }
    val display = if (value >= 10.0 || unitIndex == 0) {
        value.toLong().toString()
    } else {
        ((value * 10.0).toLong() / 10.0).toString()
    }
    return "$display ${units[unitIndex]}"
}
