package io.music_assistant.client.settings

import io.music_assistant.client.utils.supportsHiResAudio
import io.music_assistant.client.utils.supportsServerVolume
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.SampleRateRange

/** User-editable local player settings, persisted as one unit by [SettingsRepository]. */
data class SendspinPlayerSettings(
    val name: String = SettingsRepository.DEVICE_NAME,
    val bufferSeconds: Int = SettingsRepository.BUFFER_SECONDS_DEFAULT,
    val codecPreference: AudioCodec = SettingsRepository.DEFAULT_CODEC,
    /** The stored choice, 16 or 24; [effectiveBitDepth] is what the player offers. */
    val bitDepth: Int = SettingsRepository.BIT_DEPTH_DEFAULT,
    /** The stored choice; [effectiveSampleRates] is what the player offers. */
    val sampleRates: SampleRateRange = SampleRateRange.STANDARD,
    val connectionOverride: SendspinConnectionSettings = SendspinConnectionSettings(),
    /** Opt-in: the server may set the device volume and mute. Off keeps the volume with the device. */
    val serverVolume: Boolean = false,
) {
    /** Whether [bitDepth] and [sampleRates] can apply: Opus has one depth and one rate. */
    val isLossless: Boolean get() = codecPreference != AudioCodec.OPUS

    /** Whether [bitDepth] can apply: a lossless codec on a device that plays 24-bit. */
    fun hiResAvailable(hiResSupported: Boolean = supportsHiResAudio): Boolean =
        hiResSupported && isLossless

    /** 24 only while [hiResAvailable]; the stored choice comes back with a lossless codec. */
    fun effectiveBitDepth(hiResSupported: Boolean = supportsHiResAudio): Int =
        bitDepth.takeIf { hiResAvailable(hiResSupported) } ?: SettingsRepository.BIT_DEPTH_DEFAULT

    /** [sampleRates] only with a lossless codec; the stored choice comes back with one. */
    fun effectiveSampleRates(): SampleRateRange = sampleRates.takeIf { isLossless } ?: SampleRateRange.STANDARD

    /** [serverVolume] only where the platform can set the device volume. */
    fun effectiveServerVolume(serverVolumeSupported: Boolean = supportsServerVolume): Boolean =
        serverVolume && serverVolumeSupported

    companion object {
        val defaults = SendspinPlayerSettings()
    }
}

data class SendspinConnectionSettings(
    val enabled: Boolean = false,
    val tls: Boolean = false,
    val host: String = "",
    val port: Int = SettingsRepository.DEFAULT_SENDSPIN_PORT,
    val path: String = SettingsRepository.DEFAULT_SENDSPIN_PATH,
    val auth: SendspinConnectionAuth = SendspinConnectionAuth.MUSIC_ASSISTANT,
)

/**
 * How the custom connection opens. [MUSIC_ASSISTANT] sends the sign-in of the Music Assistant
 * `/sendspin` proxy first. [NONE] speaks plain Sendspin, for a server without that proxy.
 */
enum class SendspinConnectionAuth { MUSIC_ASSISTANT, NONE }
