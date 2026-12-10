package app.localbridge.shared.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.components.SettingsSelectable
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
import com.adamglin.phosphoricons.bold.Vibrate
import com.adamglin.phosphoricons.bold.Waveform

@Composable
internal fun SettingsSoundsPage(
    feedbackSettings: FeedbackSettings,
    onUpdateFeedbackSettings: (FeedbackSettings) -> Unit,
    onBack: () -> Unit
) {
    val feedback = LocalFeedback.current
    SettingsCategoryPage(
        title = "Sounds",
        subtitle = "Master volume, sample previews, and per-event audio cues.",
        eyebrow = "AUDIO",
        icon = PhosphorIcons.Bold.SpeakerHigh,
        accent = Color(0xFF4CD4A9),
        onBack = onBack
    ) {
        if (feedback.isSystemSoundMuted) {
            SettingsInfoCard(
                title = "System sound is muted",
                body = "Sounds follow your phone's system sound settings.",
                icon = PhosphorIcons.Bold.SpeakerHigh,
                accent = Color(0xFFFFB74D)
            )
        }
        LobbySection(title = "Sound effects", accent = Color(0xFF4CD4A9)) {
            LobbyGroupItem(index = 0, count = 2) {
                SettingsToggle(
                    title = "Sound effects",
                    subtitle = "Play subtle audio cues for discovery, droplet impact, and completion.",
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
        LobbySection(title = "Per-event cues", accent = Color(0xFF4CD4A9)) {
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
    }
}

@Composable
internal fun SettingsHapticsPage(
    feedbackSettings: FeedbackSettings,
    onUpdateFeedbackSettings: (FeedbackSettings) -> Unit,
    onBack: () -> Unit
) {
    val feedback = LocalFeedback.current
    val capability = feedback.hapticCapability
    SettingsCategoryPage(
        title = "Haptics",
        subtitle = "Explicit-amplitude vibration waveforms and category controls.",
        eyebrow = "TACTILE",
        icon = PhosphorIcons.Bold.Vibrate,
        accent = Color(0xFFFFB74D),
        onBack = onBack
    ) {
        if (capability == HapticCapability.NONE) {
            SettingsInfoCard(
                title = "Unsupported hardware",
                body = "This device doesn't support haptic feedback.",
                icon = PhosphorIcons.Bold.Waveform,
                accent = Color(0xFFFFB74D)
            )
        } else {
            LobbySection(title = "Haptic feedback", accent = Color(0xFFFFB74D)) {
                LobbyGroupItem(index = 0, count = 1) {
                    SettingsToggle(
                        title = "Haptic feedback",
                        subtitle = "Tactile waveforms for selections, droplet impact, and completion.",
                        checked = feedbackSettings.hapticEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateFeedbackSettings(feedbackSettings.copy(hapticEnabled = enabled))
                            if (enabled) feedback.playHaptic(HapticEvent.SUCCESS, preview = true)
                        }
                    )
                }
            }
            if (capability == HapticCapability.AMPLITUDE_CONTROL) {
                LobbySection(title = "Intensity", accent = Color(0xFFFFB74D)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HapticIntensity.values().forEach { intensity ->
                            SettingsSelectable(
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
            val hMasterOn = feedbackSettings.hapticEnabled
            val hMod = Modifier.graphicsLayer { alpha = if (hMasterOn) 1f else 0.5f }
            LobbySection(title = "Categories", accent = Color(0xFFFFB74D)) {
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
    SettingsCategoryPage(
        title = "Motion",
        subtitle = "Spring physics level and optional visual effects.",
        eyebrow = "ANIMATIONS",
        icon = PhosphorIcons.Bold.Sparkle,
        accent = Color(0xFF9C7CF4),
        onBack = onBack
    ) {
        LobbySection(title = "Animations", accent = Color(0xFF9C7CF4)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimationMode.values().forEach { mode ->
                    SettingsSelectable(
                        title = mode.title,
                        subtitle = mode.subtitle,
                        selected = animationMode == mode,
                        onClick = { onSelectAnimationMode(mode) }
                    )
                }
            }
        }
        val optMod = Modifier.graphicsLayer { alpha = if (fullEnabled) 1f else 0.5f }
        LobbySection(title = "Optional effects", accent = Color(0xFF9C7CF4)) {
            LobbyGroupItem(index = 0, count = 3, modifier = optMod) {
                SettingsToggle(
                    title = "Ambient ripples",
                    subtitle = "Expanding discovery rings on Home radar.",
                    checked = motionOptions.fxAmbient,
                    onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxAmbient = it)) }
                )
            }
            LobbyGroupItem(index = 1, count = 3, modifier = optMod) {
                SettingsToggle(
                    title = "Full droplet animation",
                    subtitle = "Play the travel arc and surface impact ripples on send.",
                    checked = motionOptions.fxDroplet,
                    onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxDroplet = it)) }
                )
            }
            LobbyGroupItem(index = 2, count = 3, modifier = optMod) {
                SettingsToggle(
                    title = "Theme change reveal",
                    subtitle = "Circular reveal sweep when switching Light/Dark theme.",
                    checked = motionOptions.fxThemeReveal,
                    onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxThemeReveal = it)) }
                )
            }
        }
    }
}
