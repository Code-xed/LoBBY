package app.localbridge

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import app.localbridge.shared.feedback.FeedbackPort
import app.localbridge.shared.feedback.FeedbackSettings
import app.localbridge.shared.feedback.HapticCapability
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.SoundEvent
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Android feedback engine backed by [SoundPool] and explicit-amplitude [VibrationEffect] waveforms.
 */
class AndroidFeedbackManager(context: Context) : FeedbackPort {
    private val appContext = context.applicationContext
    @Volatile
    private var settings = FeedbackSettings()

    private val loaderExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "LoBBY-SoundLoader").apply { isDaemon = true }
    }
    private val playExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "LoBBY-SoundPlayer").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
        }
    }
    private val hapticExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "LoBBY-Haptics").apply { isDaemon = true }
    }

    private val soundIds = IntArray(SoundEvent.values().size)
    private val lastPlayedMs = AtomicLongArray(SoundEvent.values().size)
    @Volatile
    private var lastNonClickSoundMs = 0L
    @Volatile
    private var activeClickStreamId = 0
    @Volatile
    private var lastSelectionHapticMs = 0L

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private val audioManager: AudioManager? by lazy {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    override val hapticCapability: HapticCapability
        get() {
            val vib = vibrator ?: return HapticCapability.NONE
            if (!vib.hasVibrator()) return HapticCapability.NONE
            return if (vib.hasAmplitudeControl()) {
                HapticCapability.AMPLITUDE_CONTROL
            } else {
                HapticCapability.BASIC
            }
        }

    override val isSystemSoundMuted: Boolean
        get() = runCatching {
            val am = audioManager ?: return false
            am.getStreamVolume(AudioManager.STREAM_SYSTEM) == 0 ||
                am.ringerMode == AudioManager.RINGER_MODE_SILENT
        }.getOrDefault(false)

    init {
        loaderExecutor.execute {
            val mapping = mapOf(
                SoundEvent.CLICK to R.raw.lobby_click,
                SoundEvent.DEVICE_FOUND to R.raw.lobby_device_select,
                SoundEvent.DEVICE_SELECT to R.raw.lobby_device_select,
                SoundEvent.CONNECTED to R.raw.lobby_drop_impact,
                SoundEvent.DROP_FORM to R.raw.lobby_drop_form,
                SoundEvent.DROP_IMPACT to R.raw.lobby_drop_impact,
                SoundEvent.SEND_START to R.raw.lobby_drop_form,
                SoundEvent.INCOMING_REQUEST to R.raw.lobby_receive_start,
                SoundEvent.RECEIVE_START to R.raw.lobby_receive_start,
                SoundEvent.TRANSFER_COMPLETE to R.raw.lobby_transfer_complete,
                SoundEvent.DECLINED to R.raw.lobby_error,
                SoundEvent.ERROR to R.raw.lobby_error,
                SoundEvent.VOLUME_ADJUST to R.raw.lobby_volume_adjust
            )
            mapping.forEach { (event, resId) ->
                runCatching {
                    soundIds[event.ordinal] = soundPool.load(appContext, resId, 1)
                }
            }
        }
    }

    override fun updateSettings(settings: FeedbackSettings) {
        this.settings = settings
    }

    override fun playSound(event: SoundEvent, preview: Boolean) {
        val cfg = settings
        if (!preview) {
            if (!cfg.soundEnabled) return
            if (!cfg.isSoundEventEnabled(event)) return
        }
        val volume = cfg.soundVolume.coerceIn(0f, 1f)
        if (volume <= 0.01f) return

        val now = System.currentTimeMillis()
        if (event == SoundEvent.CLICK && !preview && now - lastNonClickSoundMs < 150L) {
            return
        }
        val debounceMs = when (event) {
            SoundEvent.CLICK -> 95L
            SoundEvent.VOLUME_ADJUST -> 65L
            SoundEvent.DEVICE_FOUND -> 400L
            else -> 160L
        }
        val idx = event.ordinal
        val prev = lastPlayedMs.get(idx)
        if (!preview && now - prev < debounceMs) return
        if (!lastPlayedMs.compareAndSet(idx, prev, now) && !preview) return

        val soundId = soundIds[idx]
        if (soundId <= 0) return

        if (event != SoundEvent.CLICK && event != SoundEvent.VOLUME_ADJUST) {
            lastNonClickSoundMs = now
        }

        val gain = volume.pow(1.4f)
        val isUiTick = event == SoundEvent.CLICK || event == SoundEvent.VOLUME_ADJUST
        playExecutor.execute {
            val prevClick = activeClickStreamId
            if (prevClick != 0) {
                runCatching { soundPool.stop(prevClick) }
            }
            val streamId = soundPool.play(soundId, gain, gain, if (isUiTick) 1 else 2, 0, 1f)
            if (isUiTick) {
                activeClickStreamId = streamId
            }
        }
    }

    override fun playHaptic(event: HapticEvent, preview: Boolean) {
        val cfg = settings
        if (!preview) {
            if (!cfg.hapticEnabled) return
            if (!cfg.isHapticEventEnabled(event)) return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val systemHapticsOn = runCatching {
                @Suppress("DEPRECATION")
                Settings.System.getInt(appContext.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
            }.getOrDefault(true)
            if (!systemHapticsOn && !preview) return
        }
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        val now = System.currentTimeMillis()
        if ((event == HapticEvent.SELECTION || event == HapticEvent.LIGHT) && !preview && now - lastSelectionHapticMs < 40L) {
            return
        }
        if (event == HapticEvent.SELECTION || event == HapticEvent.LIGHT) {
            lastSelectionHapticMs = now
        }

        val intensityScale = cfg.hapticIntensity.scale
        hapticExecutor.execute {
            runCatching {
                val (timings, baseAmps) = when (event) {
                    HapticEvent.LIGHT -> longArrayOf(0, 26) to intArrayOf(0, 110)
                    HapticEvent.SELECTION -> longArrayOf(0, 30) to intArrayOf(0, 130)
                    HapticEvent.MEDIUM -> longArrayOf(0, 42) to intArrayOf(0, 180)
                    HapticEvent.HEAVY -> longArrayOf(0, 56) to intArrayOf(0, 240)
                    HapticEvent.SUCCESS -> longArrayOf(0, 36, 55, 44) to intArrayOf(0, 220, 0, 150)
                    HapticEvent.WARNING -> longArrayOf(0, 44, 65, 44) to intArrayOf(0, 230, 0, 230)
                    HapticEvent.ERROR -> longArrayOf(0, 32, 48, 56) to intArrayOf(0, 130, 0, 255)
                }
                val scaledAmps = if (vib.hasAmplitudeControl()) {
                    IntArray(baseAmps.size) { i ->
                        if (baseAmps[i] == 0) 0 else (baseAmps[i] * intensityScale).roundToInt().coerceIn(20, 255)
                    }
                } else {
                    IntArray(baseAmps.size) { i ->
                        if (baseAmps[i] == 0) 0 else VibrationEffect.DEFAULT_AMPLITUDE
                    }
                }
                val effect = VibrationEffect.createWaveform(timings, scaledAmps, -1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_TOUCH)
                        .build()
                    vib.vibrate(effect, attrs)
                } else {
                    vib.vibrate(effect)
                }
            }
        }
    }

    fun release() {
        runCatching { soundPool.release() }
        loaderExecutor.shutdownNow()
        playExecutor.shutdownNow()
        hapticExecutor.shutdownNow()
    }
}
