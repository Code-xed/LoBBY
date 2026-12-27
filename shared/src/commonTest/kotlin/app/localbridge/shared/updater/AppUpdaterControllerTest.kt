package app.localbridge.shared.updater

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdaterControllerTest {
    private fun withController(
        platform: FakeUpdaterPlatform,
        fetch: suspend (UpdateChannel) -> Result<AppUpdate>,
        block: (
            controller: AppUpdaterController,
            preferences: UpdatePreferences,
            feedback: MutableList<String>,
            platform: FakeUpdaterPlatform
        ) -> Unit
    ) {
        val preferences = UpdatePreferences(platform.currentVersionName, platform)
        val feedback = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = AppUpdaterController(
                scope = scope,
                platform = platform,
                preferences = preferences,
                fetchUpdate = fetch,
                onFeedback = { message -> feedback += message }
            )
            block(controller, preferences, feedback, platform)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun forcedCheckDoesNotOfferEqualOrOlderVersions() {
        listOf("1.0.0", "0.9.0").forEach { tag ->
            withController(
                platform = FakeUpdaterPlatform(),
                fetch = { Result.success(sampleUpdate(tag)) }
            ) { controller, _, _, _ ->
                controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
                val state = controller.uiState.value
                assertFalse(state.isUpdateAvailable)
                assertFalse(state.showDialog)
                assertNull(state.update)
                assertFalse(state.isChecking)
            }
        }
    }

    @Test
    fun manualCheckCanRevealIgnoredNewerRelease() {
        val platform = FakeUpdaterPlatform().apply { ignoredTagValue = "2.0.0" }
        withController(
            platform = platform,
            fetch = { Result.success(sampleUpdate("2.0.0")) }
        ) { controller, _, _, _ ->
            controller.checkForUpdates(force = false, showNoUpdateFeedback = false)
            assertFalse(controller.uiState.value.showDialog)
            assertTrue(controller.uiState.value.isUpdateAvailable)

            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            assertTrue(controller.uiState.value.showDialog)
            assertTrue(controller.uiState.value.isUpdateAvailable)
        }
    }

    @Test
    fun ignoreThisVersionPersistsTagAndDismissesDialog() {
        val platform = FakeUpdaterPlatform()
        withController(
            platform = platform,
            fetch = { Result.success(sampleUpdate("2.0.0")) }
        ) { controller, _, _, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            assertTrue(controller.uiState.value.showDialog)

            controller.ignoreThisVersion()

            assertEquals("2.0.0", platform.ignoredTagValue)
            assertFalse(controller.uiState.value.showDialog)

            controller.checkForUpdates(force = false, showNoUpdateFeedback = false)
            assertFalse(controller.uiState.value.showDialog)
        }
    }

    @Test
    fun dismissDialogClearsErrorAndInstallPromptState() {
        withController(
            platform = FakeUpdaterPlatform(),
            fetch = { Result.failure(IllegalStateException("offline")) }
        ) { controller, _, _, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            assertTrue(controller.uiState.value.showDialog)
            assertEquals("offline", controller.uiState.value.errorMessage)

            controller.dismissDialog()

            assertFalse(controller.uiState.value.showDialog)
            assertFalse(controller.uiState.value.showInstallPermissionDialog)
            assertNull(controller.uiState.value.errorMessage)
        }
    }

    @Test
    fun channelChangeChecksNewChannelAndIgnoresLateResults() {
        val platform = FakeUpdaterPlatform()
        val oldResult = CompletableDeferred<Result<AppUpdate>>()
        val requestedChannels = mutableListOf<UpdateChannel>()
        val controller = controllerWithAsyncFetch(platform) { channel ->
            requestedChannels += channel
            if (channel == UpdateChannel.STABLE) {
                withContext(NonCancellable) { oldResult.await() }
            } else {
                Result.success(sampleUpdate("2.0.0-beta.1"))
            }
        }

        controller.checkForUpdates(force = false, showNoUpdateFeedback = false)
        controller.setUpdateChannel(UpdateChannel.BETA)
        oldResult.complete(Result.success(sampleUpdate("9.9.9")))

        assertEquals(listOf(UpdateChannel.STABLE, UpdateChannel.BETA), requestedChannels)
        val state = controller.uiState.value
        assertEquals(UpdateChannel.BETA, state.updateChannel)
        assertEquals("2.0.0-beta.1", state.update?.tag)
        assertTrue(state.showDialog)
        assertFalse(state.isChecking)
    }

    @Test
    fun changeChannelCancelsDebugPreviewDownloadAndResetsState() {
        val platform = FakeUpdaterPlatform().apply { isDebugBuild = true }
        var fetchCount = 0
        withController(
            platform = platform,
            fetch = {
                fetchCount += 1
                Result.failure(NoChannelReleaseException())
            }
        ) { controller, preferences, _, _ ->
            controller.showDebugTestUpdate()
            assertEquals("9.9.9", controller.uiState.value.update?.tag)
            assertTrue(controller.uiState.value.showDialog)
            assertTrue(controller.uiState.value.isDebugTest)

            controller.downloadUpdate()
            assertTrue(controller.uiState.value.isDownloading)
            assertEquals(0f, controller.uiState.value.downloadProgress ?: -1f)

            platform.ignoredTagValue = "2.0.0"
            preferences.setChannel(UpdateChannel.BETA)

            assertEquals(
                AppUpdaterUiState(updateChannel = UpdateChannel.BETA),
                controller.uiState.value
            )
            assertEquals(0, fetchCount)
            assertNull(platform.ignoredTagValue)
        }
    }

    @Test
    fun channelChangeDeletesDownloadedInstallerAndClearsState() {
        val platform = FakeUpdaterPlatform().apply {
            isDebugBuild = true
            canInstall = false
        }
        var fetchCount = 0
        withController(
            platform = platform,
            fetch = {
                fetchCount += 1
                Result.success(sampleUpdate("2.0.0"))
            }
        ) { controller, preferences, _, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            controller.downloadUpdate()
            val path = "/cache/updates/LoBBY-update.apk"
            assertEquals(path, controller.uiState.value.downloadedUpdatePath)

            preferences.setChannel(UpdateChannel.BETA)

            assertEquals(listOf(path), platform.deletedPaths)
            assertEquals(
                AppUpdaterUiState(updateChannel = UpdateChannel.BETA),
                controller.uiState.value
            )
            assertEquals(1, fetchCount)
        }
    }

    @Test
    fun downloadRequestsUnknownSourcesPermissionThenInstallsAfterGrant() {
        val platform = FakeUpdaterPlatform().apply {
            isDebugBuild = true
            canInstall = false
        }
        withController(
            platform = platform,
            fetch = { Result.success(sampleUpdate("2.0.0")) }
        ) { controller, _, _, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            controller.downloadUpdate()

            var state = controller.uiState.value
            assertFalse(state.isDownloading)
            assertEquals("/cache/updates/LoBBY-update.apk", state.downloadedUpdatePath)
            assertTrue(state.showInstallPermissionDialog)
            assertTrue(state.showDialog)
            assertTrue(platform.installedPaths.isEmpty())

            controller.resumeInstallation()
            assertEquals(1, platform.permissionSettingsOpened)
            assertTrue(platform.installedPaths.isEmpty())

            platform.canInstall = true
            controller.resumeInstallation()

            state = controller.uiState.value
            assertFalse(state.showInstallPermissionDialog)
            assertEquals(listOf("/cache/updates/LoBBY-update.apk"), platform.installedPaths)
        }
    }

    @Test
    fun successfulDownloadAutoInstallsWhenPermissionIsAvailable() {
        val platform = FakeUpdaterPlatform().apply {
            downloadHandler = { _, _, _, onProgress ->
                onProgress(25L, 100L)
                onProgress(100L, 100L)
                Result.success("/cache/updates/LOBBY-2.0.0.apk")
            }
        }
        withController(
            platform = platform,
            fetch = { Result.success(sampleUpdate("2.0.0")) }
        ) { controller, _, _, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            controller.downloadUpdate()

            val state = controller.uiState.value
            assertFalse(state.isDownloading)
            assertEquals(1f, state.downloadProgress)
            assertEquals("/cache/updates/LOBBY-2.0.0.apk", state.downloadedUpdatePath)
            assertEquals(listOf("/cache/updates/LOBBY-2.0.0.apk"), platform.installedPaths)
            assertFalse(state.showInstallPermissionDialog)
        }
    }

    @Test
    fun downloadRejectsUntrustedSourceAndUnexpectedFileTypeBeforeDownloading() {
        val platform = FakeUpdaterPlatform()
        val cases = listOf(
            sampleUpdate("2.0.0").copy(assetUrl = "https://evil.example/LOBBY.apk"),
            sampleUpdate("2.0.0").copy(
                assetUrl = "http://github.com/Code-xed/LoBBY/releases/download/v2.0.0/LOBBY.apk"
            ),
            sampleUpdate("2.0.0").copy(assetName = "LOBBY-2.0.0.exe")
        )
        cases.forEach { candidate ->
            withController(
                platform = platform,
                fetch = { Result.success(candidate) }
            ) { controller, _, _, _ ->
                controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
                controller.downloadUpdate()

                assertEquals(0, platform.downloadCalls)
                assertEquals("Update download source was blocked", controller.uiState.value.errorMessage)
                assertTrue(controller.uiState.value.showDialog)
                assertFalse(controller.uiState.value.isDownloading)
                assertNull(controller.uiState.value.downloadedUpdatePath)
            }
        }
    }

    @Test
    fun downloadAndInstallFailuresShowErrorOnBanner() {
        val platform = FakeUpdaterPlatform().apply {
            downloadResult = Result.failure(IllegalStateException("network down"))
        }
        withController(
            platform = platform,
            fetch = { Result.success(sampleUpdate("2.0.0")) }
        ) { controller, _, _, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            controller.downloadUpdate()

            val state = controller.uiState.value
            assertFalse(state.isDownloading)
            assertNull(state.downloadedUpdatePath)
            assertEquals("network down", state.errorMessage)
            assertTrue(state.showDialog)
        }

        val installPlatform = FakeUpdaterPlatform().apply {
            installResult = Result.failure(IllegalStateException("installer missing"))
        }
        withController(
            platform = installPlatform,
            fetch = { Result.success(sampleUpdate("2.0.0")) }
        ) { controller, _, _, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            controller.downloadUpdate()

            val state = controller.uiState.value
            assertEquals("/cache/updates/LoBBY-update.apk", state.downloadedUpdatePath)
            assertEquals("installer missing", state.errorMessage)
            assertTrue(state.showDialog)
        }
    }

    @Test
    fun noEligibleReleaseDoesNotOpenErrorDialogAndReportsManualFeedback() {
        withController(
            platform = FakeUpdaterPlatform(),
            fetch = { Result.failure(NoChannelReleaseException()) }
        ) { controller, _, feedback, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = false)
            assertFalse(controller.uiState.value.showDialog)
            assertFalse(controller.uiState.value.isChecking)
            assertNull(controller.uiState.value.errorMessage)

            controller.checkForUpdates(force = true, showNoUpdateFeedback = true)
            assertEquals(listOf("You're using the latest version."), feedback)
            assertFalse(controller.uiState.value.showDialog)
        }
    }

    @Test
    fun manualCheckOnStableChannelFromPrereleaseWaitsForStable() {
        val platform = FakeUpdaterPlatform(currentVersionName = "1.0.0-beta.1").apply {
            storedChannel = "stable"
        }
        withController(
            platform = platform,
            fetch = { Result.failure(NoChannelReleaseException()) }
        ) { controller, _, feedback, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = true)

            assertEquals(
                listOf("You'll receive the next stable release when it becomes available"),
                feedback
            )
            assertFalse(controller.uiState.value.showDialog)
        }
    }

    @Test
    fun manualCheckReportsLatestWhenReleaseIsNotNewer() {
        withController(
            platform = FakeUpdaterPlatform(),
            fetch = { Result.success(sampleUpdate("1.0.0")) }
        ) { controller, _, feedback, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = true)

            assertEquals(listOf("You're using the latest version."), feedback)
            assertFalse(controller.uiState.value.showDialog)
            assertNull(controller.uiState.value.update)
        }
    }

    @Test
    fun forcedErrorOpensDialogAndReportsMessage() {
        withController(
            platform = FakeUpdaterPlatform(),
            fetch = { Result.failure(IllegalStateException("rate limited")) }
        ) { controller, _, feedback, _ ->
            controller.checkForUpdates(force = true, showNoUpdateFeedback = true)
            assertTrue(controller.uiState.value.showDialog)
            assertEquals("rate limited", controller.uiState.value.errorMessage)
            assertEquals(listOf("rate limited"), feedback)

            controller.checkForUpdates(force = false, showNoUpdateFeedback = true)
            assertFalse(controller.uiState.value.showDialog)
            assertNull(controller.uiState.value.errorMessage)
            assertEquals(listOf("rate limited", "rate limited"), feedback)
        }
    }

    @Test
    fun unsupportedPlatformReportsFeedbackAndNeverFetches() {
        val platform = FakeUpdaterPlatform(isSupported = false)
        var fetchCount = 0
        withController(
            platform = platform,
            fetch = {
                fetchCount += 1
                Result.success(sampleUpdate("2.0.0"))
            }
        ) { controller, _, feedback, _ ->
            controller.ensureAutoCheckStarted()
            controller.showDebugTestUpdate()
            assertNull(controller.uiState.value.update)

            controller.checkForUpdates(force = true, showNoUpdateFeedback = true)

            assertEquals(listOf("In-app updates are not available on this build."), feedback)
            assertEquals(0, fetchCount)
            assertFalse(controller.uiState.value.showDialog)
        }
    }

    @Test
    fun autoCheckRunsOnceAndSkipsDebugBuilds() {
        var debugFetches = 0
        withController(
            platform = FakeUpdaterPlatform(isDebugBuild = true),
            fetch = {
                debugFetches += 1
                Result.failure(NoChannelReleaseException())
            }
        ) { controller, _, _, _ ->
            controller.ensureAutoCheckStarted()
            controller.ensureAutoCheckStarted()
            assertEquals(0, debugFetches)
        }

        var releaseFetches = 0
        withController(
            platform = FakeUpdaterPlatform(),
            fetch = {
                releaseFetches += 1
                Result.failure(NoChannelReleaseException())
            }
        ) { controller, _, _, _ ->
            controller.ensureAutoCheckStarted()
            controller.ensureAutoCheckStarted()
            assertEquals(1, releaseFetches)
            assertFalse(controller.uiState.value.showDialog)
            assertFalse(controller.uiState.value.isChecking)
        }
    }

    private fun controllerWithAsyncFetch(
        platform: FakeUpdaterPlatform,
        fetch: suspend (UpdateChannel) -> Result<AppUpdate>
    ): AppUpdaterController {
        val preferences = UpdatePreferences(platform.currentVersionName, platform)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        activeScopes += scope
        return AppUpdaterController(
            scope = scope,
            platform = platform,
            preferences = preferences,
            fetchUpdate = fetch
        )
    }

    private val activeScopes = mutableListOf<CoroutineScope>()

    @AfterTest
    fun cancelActiveScopes() {
        activeScopes.forEach { it.cancel() }
        activeScopes.clear()
    }
}
