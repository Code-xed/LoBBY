package app.localbridge.shared.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import app.localbridge.shared.components.AppearanceOptionRow
import app.localbridge.shared.components.AppearanceSummaryRow
import app.localbridge.shared.components.LobbyExpressiveShape
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.components.SettingsPickerSheet
import app.localbridge.shared.components.SettingsSlider
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.MotionOptions
import app.localbridge.shared.feedback.FeedbackSettings
import app.localbridge.shared.feedback.HapticCapability
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.HapticIntensity
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Sparkle
import com.adamglin.phosphoricons.bold.SpeakerHigh
import com.adamglin.phosphoricons.bold.Waveform

@Composable
internal fun SettingsFeedbackPage(
    feedbackSettings: FeedbackSettings,
    onUpdateFeedbackSettings: (FeedbackSettings) -> Unit,
    onBack: () -> Unit
) {
    val feedback = LocalFeedback.current
    val capability = feedback.hapticCapability
    var showPulsePicker by remember { mutableStateOf(false) }
    SettingsCategoryPage(
        title = "Sounds & haptics",
        subtitle = "",
        eyebrow = "FEEDBACK",
        icon = PhosphorIcons.Bold.SpeakerHigh,
        accent = Color(0xFFD946EF),
        tileShape = LobbyExpressiveShape.BURST_10,
        onBack = onBack
    ) {
        if (feedback.isSystemSoundMuted) {
            SettingsInfoCard(
                title = "System sound is muted",
                body = "Sounds follow your device audio settings.",
                icon = PhosphorIcons.Bold.SpeakerHigh,
                accent = Color(0xFFFFB74D)
            )
        }

        LobbySection(title = "Sound effects", accent = Color(0xFF4CD4A9)) {
            LobbyGroupItem(index = 0, count = 2) {
                SettingsToggle(
                    title = "Sound effects",
                    subtitle = "Audio cues for discovery and transfers",
                    checked = feedbackSettings.soundEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateFeedbackSettings(feedbackSettings.copy(soundEnabled = enabled))
                        if (enabled) feedback.playSound(SoundEvent.TRANSFER_COMPLETE, preview = true)
                    }
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsSlider(
                    title = "Volume",
                    valueLabel = "${(feedbackSettings.soundVolume * 100).toInt()}%",
                    value = feedbackSettings.soundVolume,
                    valueRange = 0f..1f,
                    steps = 19,
                    onValueChange = { vol ->
                        onUpdateFeedbackSettings(feedbackSettings.copy(soundVolume = vol))
                        feedback.playSound(SoundEvent.VOLUME_ADJUST, preview = true)
                    },
                    onValueChangeFinished = {
                        feedback.playSound(SoundEvent.TRANSFER_COMPLETE, preview = true)
                    }
                )
            }
        }

        val masterOn = feedbackSettings.soundEnabled
        val eventModifier = Modifier.graphicsLayer { alpha = if (masterOn) 1f else 0.5f }
        LobbySection(title = "Audio cues", accent = Color(0xFF4CD4A9)) {
            val items: List<Triple<String, Boolean, Pair<SoundEvent, (Boolean) -> FeedbackSettings>>> = listOf(
                Triple("Device found", feedbackSettings.soundDeviceFound, SoundEvent.DEVICE_FOUND to { v -> feedbackSettings.copy(soundDeviceFound = v) }),
                Triple("Device selected", feedbackSettings.soundDeviceSelect, SoundEvent.DEVICE_SELECT to { v -> feedbackSettings.copy(soundDeviceSelect = v) }),
                Triple("Connected", feedbackSettings.soundConnected, SoundEvent.CONNECTED to { v -> feedbackSettings.copy(soundConnected = v) }),
                Triple("Sending started", feedbackSettings.soundSendStart, SoundEvent.SEND_START to { v -> feedbackSettings.copy(soundSendStart = v) }),
                Triple("Incoming request", feedbackSettings.soundIncoming, SoundEvent.INCOMING_REQUEST to { v -> feedbackSettings.copy(soundIncoming = v) }),
                Triple("Receiving started", feedbackSettings.soundReceiveStart, SoundEvent.RECEIVE_START to { v -> feedbackSettings.copy(soundReceiveStart = v) }),
                Triple("Transfer complete", feedbackSettings.soundComplete, SoundEvent.TRANSFER_COMPLETE to { v -> feedbackSettings.copy(soundComplete = v) }),
                Triple("Error or declined", feedbackSettings.soundError, SoundEvent.ERROR to { v -> feedbackSettings.copy(soundError = v) }),
                Triple("Touch sounds", feedbackSettings.soundTouch, SoundEvent.CLICK to { v -> feedbackSettings.copy(soundTouch = v) })
            )
            items.forEachIndexed { idx, (label, checked, pair) ->
                val (clip, updater) = pair
                LobbyGroupItem(index = idx, count = items.size, modifier = eventModifier) {
                    SettingsToggle(
                        title = label,
                        checked = checked,
                        onCheckedChange = { v ->
                            if (!masterOn) return@SettingsToggle
                            onUpdateFeedbackSettings(updater(v))
                            if (v) feedback.playSound(clip, preview = true)
                        }
                    )
                }
            }
        }

        if (capability == HapticCapability.NONE) {
            SettingsInfoCard(
                title = "Haptics unavailable",
                body = "This device doesn't support haptic feedback.",
                icon = PhosphorIcons.Bold.Waveform,
                accent = Color(0xFFFFB74D)
            )
        } else {
            val hapticsCount = if (capability == HapticCapability.AMPLITUDE_CONTROL) 2 else 1
            LobbySection(title = "Haptics", accent = Color(0xFFFFB74D)) {
                LobbyGroupItem(index = 0, count = hapticsCount) {
                    SettingsToggle(
                        title = "Haptic feedback",
                        subtitle = "Vibrate on selections and completed transfers",
                        checked = feedbackSettings.hapticEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateFeedbackSettings(feedbackSettings.copy(hapticEnabled = enabled))
                            if (enabled) feedback.playHaptic(HapticEvent.SUCCESS, preview = true)
                        }
                    )
                }
                if (capability == HapticCapability.AMPLITUDE_CONTROL) {
                    LobbyGroupItem(index = 1, count = hapticsCount) {
                        AppearanceSummaryRow(
                            label = "Pulse strength",
                            value = feedbackSettings.hapticIntensity.title,
                            subtitle = "${(feedbackSettings.hapticIntensity.scale * 100).toInt()}% waveform amplitude",
                            enabled = feedbackSettings.hapticEnabled,
                            onClick = { showPulsePicker = true }
                        )
                    }
                }
            }
            val hMasterOn = feedbackSettings.hapticEnabled
            val hMod = Modifier.graphicsLayer { alpha = if (hMasterOn) 1f else 0.5f }
            LobbySection(title = "Tactile cues", accent = Color(0xFFFFB74D)) {
                val cats: List<Triple<String, Boolean, Pair<HapticEvent, (Boolean) -> FeedbackSettings>>> = listOf(
                    Triple("Taps and selection", feedbackSettings.hapticTaps, HapticEvent.SELECTION to { v -> feedbackSettings.copy(hapticTaps = v) }),
                    Triple("Device selection", feedbackSettings.hapticDeviceSelect, HapticEvent.SELECTION to { v -> feedbackSettings.copy(hapticDeviceSelect = v) }),
                    Triple("Connection", feedbackSettings.hapticConnection, HapticEvent.MEDIUM to { v -> feedbackSettings.copy(hapticConnection = v) }),
                    Triple("Transfer complete", feedbackSettings.hapticComplete, HapticEvent.SUCCESS to { v -> feedbackSettings.copy(hapticComplete = v) }),
                    Triple("Errors", feedbackSettings.hapticErrors, HapticEvent.ERROR to { v -> feedbackSettings.copy(hapticErrors = v) })
                )
                cats.forEachIndexed { idx, (label, checked, pair) ->
                    val (evt, updater) = pair
                    LobbyGroupItem(index = idx, count = cats.size, modifier = hMod) {
                        SettingsToggle(
                            title = label,
                            checked = checked,
                            onCheckedChange = { v ->
                                if (!hMasterOn) return@SettingsToggle
                                onUpdateFeedbackSettings(updater(v))
                                if (v) feedback.playHaptic(evt, preview = true)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showPulsePicker) {
        SettingsPickerSheet(
            title = "Pulse strength",
            icon = PhosphorIcons.Bold.Waveform,
            subtitle = "Adjust waveform amplitude and feel each pulse live.",
            accent = Color(0xFFFFB74D),
            onDismissRequest = { showPulsePicker = false }
        ) {
            HapticIntensity.values().forEach { intensity ->
                AppearanceOptionRow(
                    title = intensity.title,
                    subtitle = "${(intensity.scale * 100).toInt()}% waveform amplitude",
                    selected = feedbackSettings.hapticIntensity == intensity,
                    onClick = {
                        val updated = feedbackSettings.copy(hapticIntensity = intensity)
                        onUpdateFeedbackSettings(updated)
                        feedback.updateSettings(updated)
                        feedback.playHaptic(HapticEvent.MEDIUM, preview = true)
                    }
                )
            }
        }
    }
}

@Composable
internal fun SettingsMotionPage(
    animationMode: AnimationMode,
    motionOptions: MotionOptions,
    onSelectAnimationMode: (AnimationMode) -> Unit,
    onUpdateMotionOptions: (MotionOptions) -> Unit,
    onBack: () -> Unit
) {
    val fullEnabled = animationMode == AnimationMode.FULL
    var showAnimationPicker by remember { mutableStateOf(false) }

    SettingsCategoryPage(
        title = "Motion",
        subtitle = "",
        eyebrow = "ANIMATIONS",
        icon = PhosphorIcons.Bold.Sparkle,
        accent = Color(0xFF06B6D4),
        tileShape = LobbyExpressiveShape.CLOVER_4,
        onBack = onBack
    ) {
        LobbySection(title = "Animations", accent = Color(0xFF9C7CF4)) {
            LobbyGroupItem(index = 0, count = 1) {
                AppearanceSummaryRow(
                    label = "Animation level",
                    value = animationMode.title,
                    subtitle = animationMode.subtitle,
                    onClick = { showAnimationPicker = true }
                )
            }
        }
        val optMod = Modifier.graphicsLayer { alpha = if (fullEnabled) 1f else 0.5f }
        LobbySection(title = "Optional effects", accent = Color(0xFF9C7CF4)) {
            LobbyGroupItem(index = 0, count = 3, modifier = optMod) {
                SettingsToggle(
                    title = "Ambient ripples",
                    subtitle = "Expanding rings on Home radar",
                    checked = motionOptions.fxAmbient,
                    onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxAmbient = it)) }
                )
            }
            LobbyGroupItem(index = 1, count = 3, modifier = optMod) {
                SettingsToggle(
                    title = "Send droplet effect",
                    subtitle = "Launch arc and impact ripples on send",
                    checked = motionOptions.fxDroplet,
                    onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxDroplet = it)) }
                )
            }
            LobbyGroupItem(index = 2, count = 3, modifier = optMod) {
                SettingsToggle(
                    title = "Theme reveal sweep",
                    subtitle = "Circular reveal when switching Light/Dark",
                    checked = motionOptions.fxThemeReveal,
                    onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxThemeReveal = it)) }
                )
            }
        }
    }

    if (showAnimationPicker) {
        SettingsPickerSheet(
            title = "Animation level",
            icon = PhosphorIcons.Bold.Sparkle,
            subtitle = "Controls spring transitions and ambient visual motion.",
            accent = Color(0xFF06B6D4),
            onDismissRequest = { showAnimationPicker = false }
        ) {
            AnimationMode.values().forEach { mode ->
                AppearanceOptionRow(
                    title = mode.title,
                    subtitle = mode.subtitle,
                    selected = animationMode == mode,
                    onClick = { onSelectAnimationMode(mode) }
                )
            }
        }
    }
}
