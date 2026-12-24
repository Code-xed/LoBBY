package app.localbridge.shared.updater

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persisted update-channel choice plus the ignored release tag. */
internal class UpdatePreferences(
    versionName: String = AppUpdaterPlatform.currentVersionName,
    private val platform: AppUpdaterPlatformGateway = SystemAppUpdaterPlatform
) {
    private val storedChannel = UpdateChannel.fromStoredValue(platform.getUpdateChannel())
    private val singleChannel = platform.hasSingleUpdateChannel
    private val defaultChannel = if (singleChannel) {
        UpdateChannel.ALL_RELEASES
    } else {
        storedChannel ?: UpdateChannel.defaultForVersion(versionName)
    }
    private val _channel = MutableStateFlow(defaultChannel)
    val channel: StateFlow<UpdateChannel> = _channel.asStateFlow()

    init {
        if (platform.isSupported && (storedChannel == null || storedChannel != defaultChannel)) {
            platform.setUpdateChannel(_channel.value.storedValue)
        }
    }

    fun setChannel(channel: UpdateChannel) {
        val selected = if (singleChannel) UpdateChannel.ALL_RELEASES else channel
        if (_channel.value == selected) return
        platform.setUpdateChannel(selected.storedValue)
        platform.setIgnoredTag(null)
        _channel.value = selected
    }

    companion object {
        val shared by lazy { UpdatePreferences() }
    }
}
