package app.localbridge.shared.feedback

import androidx.compose.runtime.compositionLocalOf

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
    DEVICE_SELECT,
    DROP_FORM,
    DROP_IMPACT,
    TRANSFER_COMPLETE,
    RECEIVE_START,
    ERROR,
    VOLUME_ADJUST
}

data class FeedbackSettings(
    val soundEnabled: Boolean = true,
    val soundVolume: Float = 0.8f,
    val hapticEnabled: Boolean = true
)

/**
 * Multiplatform feedback port for semantic haptics and sound cues.
 */
interface FeedbackPort {
    fun playHaptic(event: HapticEvent)
    fun playSound(event: SoundEvent, preview: Boolean = false)
    fun updateSettings(settings: FeedbackSettings)

    fun selection() {
        playHaptic(HapticEvent.SELECTION)
        playSound(SoundEvent.CLICK)
    }
}

object NoOpFeedbackPort : FeedbackPort {
    override fun playHaptic(event: HapticEvent) = Unit
    override fun playSound(event: SoundEvent, preview: Boolean) = Unit
    override fun updateSettings(settings: FeedbackSettings) = Unit
}

val LocalFeedback = compositionLocalOf<FeedbackPort> { NoOpFeedbackPort }
