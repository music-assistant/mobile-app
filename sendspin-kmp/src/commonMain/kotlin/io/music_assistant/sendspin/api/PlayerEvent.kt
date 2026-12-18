package io.music_assistant.sendspin.api

public sealed interface PlayerEvent {
    /** The first PCM of a stream reached the sink. Confirms audible playback. */
    public data class PlaybackStarted(val playerId: String) : PlayerEvent

    public data class PlaybackStopped(val cause: StopCause) : PlayerEvent

    /** The server assigned or changed this player's id; the app should refetch players. */
    public data object ServerRefreshNeeded : PlayerEvent

    /** The interruption behind a [StopCause.FocusLost] stop is over; the app may resume. */
    public data object FocusRegained : PlayerEvent

    /**
     * The server started a stream while the output is held: the server still
     * plays, because the app's pause has not reached it. The app should pause
     * [playerId] again, so the server and the hold agree.
     */
    public data class StreamStartedWhileHeld(val playerId: String) : PlayerEvent

    /** The module recovered or degraded on its own; worth a notice, needs no action. */
    public data class Warning(val code: WarningCode) : PlayerEvent
}

public enum class StopCause {
    /** Buffer ran dry while the connection was down. */
    Starved,
    ServerEnded,
    Cleared,
    FocusLost,
    SinkFailed,
    Disabled,
}

public sealed interface WarningCode {
    public data object ClockUnstable : WarningCode
    public data class DecoderFailed(val codec: AudioCodec) : WarningCode
    public data class UnsupportedFormat(val codec: String) : WarningCode

    /**
     * The server started a stream that spec 1.0.0-rc3 makes the client refuse, so the client closed
     * the connection and connects again. A server that keeps this format repeats it on every attempt.
     */
    public data class StreamFormatRejected(
        val codec: String,
        val sampleRate: Int,
        val channels: Int,
        val bitDepth: Int,
        val reason: FormatRejection,
    ) : WarningCode
}

public enum class FormatRejection {
    /** The format is not in the `supported_formats` of the client. */
    NotListed,

    /** The FLAC `codec_header` is not `fLaC` and one STREAMINFO block that agrees with the format. */
    InvalidCodecHeader,
}
