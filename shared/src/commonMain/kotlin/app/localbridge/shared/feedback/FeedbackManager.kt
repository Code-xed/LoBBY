package app.localbridge.shared.feedback

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

enum class HapticCapability {
    NONE,
    BASIC,
    AMPLITUDE_CONTROL
}

enum class HapticIntensity(val title: String, val scale: Float) {
    LIGHT("Light", 0.50f),
    MEDIUM("Medium", 0.75f),
    STRONG("Strong", 1.0f)
}

enum class HapticEvent {
    LIGHT,
    MEDIUM,
    HEAVY,
    SELECTION,
    SUCCESS,
    WARNING,
    ERROR
}

enum class SoundEvent {
    CLICK,
    DEVICE_FOUND,
    DEVICE_SELECT,
    CONNECTED,
    DROP_FORM,
    DROP_IMPACT,
    SEND_START,
    INCOMING_REQUEST,
    RECEIVE_START,
    TRANSFER_COMPLETE,
    DECLINED,
    ERROR,
    VOLUME_ADJUST
}

@Immutable
data class FeedbackSettings(
    val soundEnabled: Boolean = true,
    val soundVolume: Float = 0.7f,
    val hapticEnabled: Boolean = true,
    val hapticIntensity: HapticIntensity = HapticIntensity.MEDIUM,
    val soundDeviceFound: Boolean = true,
    val soundDeviceSelect: Boolean = true,
    val soundConnected: Boolean = true,
    val soundSendStart: Boolean = true,
    val soundIncoming: Boolean = true,
    val soundReceiveStart: Boolean = true,
    val soundComplete: Boolean = true,
    val soundError: Boolean = true,
    val soundTouch: Boolean = false,
    val hapticTaps: Boolean = true,
    val hapticDeviceSelect: Boolean = true,
    val hapticConnection: Boolean = true,
    val hapticComplete: Boolean = true,
    val hapticErrors: Boolean = true
) {
    fun isSoundEventEnabled(event: SoundEvent): Boolean = when (event) {
        SoundEvent.CLICK -> soundTouch
        SoundEvent.DEVICE_FOUND -> soundDeviceFound
        SoundEvent.DEVICE_SELECT -> soundDeviceSelect
        SoundEvent.CONNECTED -> soundConnected
        SoundEvent.DROP_FORM, SoundEvent.DROP_IMPACT, SoundEvent.SEND_START -> soundSendStart
        SoundEvent.INCOMING_REQUEST -> soundIncoming
        SoundEvent.RECEIVE_START -> soundReceiveStart
        SoundEvent.TRANSFER_COMPLETE -> soundComplete
        SoundEvent.DECLINED, SoundEvent.ERROR -> soundError
        SoundEvent.VOLUME_ADJUST -> true
    }

    fun isHapticEventEnabled(event: HapticEvent): Boolean = when (event) {
        HapticEvent.SELECTION -> hapticTaps || hapticDeviceSelect
        HapticEvent.LIGHT, HapticEvent.MEDIUM, HapticEvent.HEAVY -> hapticConnection
        HapticEvent.SUCCESS -> hapticComplete
        HapticEvent.WARNING, HapticEvent.ERROR -> hapticErrors
    }
}

/**
 * Multiplatform feedback port for semantic haptics and sound cues.
 */
interface FeedbackPort {
    val hapticCapability: HapticCapability get() = HapticCapability.NONE
    val isSystemSoundMuted: Boolean get() = false

    fun playHaptic(event: HapticEvent) = playHaptic(event, preview = false)
    fun playHaptic(event: HapticEvent, preview: Boolean) = Unit
    fun playSound(event: SoundEvent, preview: Boolean = false)
    fun updateSettings(settings: FeedbackSettings)

    fun selection() {
        playHaptic(HapticEvent.SELECTION)
        playSound(SoundEvent.CLICK)
    }
}

object NoOpFeedbackPort : FeedbackPort {
    override fun playHaptic(event: HapticEvent, preview: Boolean) = Unit
    override fun playSound(event: SoundEvent, preview: Boolean) = Unit
    override fun updateSettings(settings: FeedbackSettings) = Unit
}

val LocalFeedback = compositionLocalOf<FeedbackPort> { NoOpFeedbackPort }
