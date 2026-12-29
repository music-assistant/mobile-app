package io.music_assistant.sendspin.api

import kotlinx.coroutines.channels.ReceiveChannel

/**
 * Everything the player needs from the app. Supplied as `StateFlow<LocalPlayerConfig?>`;
 * `null` disables the player and is the only "stop".
 *
 * A change to [endpoint], [deviceName], [codecPreference], [bitDepth], [sampleRates], [bufferSeconds],
 * [source], or [volume] restarts the connection. The audio pipeline is untouched. [userDelayMs]
 * applies live.
 */
public data class LocalPlayerConfig(
    val endpoint: Endpoint,
    val deviceName: String,
    /** Ordered preference; formats are advertised only for codecs the [DecoderFactory] supports. */
    val codecPreference: List<AudioCodec>,
    /** 16 or 24: the depth offered for FLAC and PCM. Opus and the PCM fallback are always 16-bit. */
    val bitDepth: Int = 16,
    /**
     * Seconds of audio to buffer. `buffer_capacity` and the local byte cap are this
     * many seconds of the heaviest advertised format ([estimatedBytesPerSecond]).
     */
    val bufferSeconds: Int,
    /** Manual playback lag, added to every chunk's presentation time. */
    val userDelayMs: Int,
    /** Offers the `source@v1` role next to the player role. Only a spec wire ([WireVersion.isSpec]) has it. */
    val source: SourceConfig? = null,
    /** The rates offered for FLAC and PCM. Opus and the PCM fallback are always 48 kHz. */
    val sampleRates: SampleRateRange = SampleRateRange.STANDARD,
    /**
     * Lets the server set the output level with the `volume` and `mute` player commands. Null
     * accepts no player command. Keep the same instance while it does not change: it compares
     * by identity, so a new instance restarts the connection.
     */
    val volume: VolumeControl? = null,
    /**
     * False leaves the player role out, so the connection offers only [source]. The server then
     * never sends audio, and the sink stays closed. A change restarts the connection, and the change
     * to false ends the playback. The source role is not available on [WireVersion.LEGACY_9], so
     * false fails there with [FailureCause.IncompatibleProtocol].
     */
    val player: Boolean = true,
) {
    init {
        require(player || source != null) { "a connection needs the player or the source role" }
    }
}

public sealed interface Endpoint {
    /** The app has established that its server cannot provide this player's protocol. */
    public data class Unsupported(val reason: String) : Endpoint

    /**
     * Dedicated WebSocket. With an [authToken], the server is behind an authenticating
     * proxy: the player sends `auth` with the token and waits for `auth_ok` before
     * `client/init`. Without one, the Sendspin protocol starts at once.
     */
    public data class WebSocket(val url: String, val wire: WireVersion, val authToken: String? = null) : Endpoint

    /**
     * WebRTC data channel. Every connection attempt calls [openChannel]; the app
     * renegotiates inside it when needed. A channel is single-use. The [ChannelRequest]
     * says how the previous attempt of the connection ended.
     */
    public class WebRtc(
        public val wire: WireVersion,
        public val openChannel: suspend (ChannelRequest) -> SendspinTransport,
    ) : Endpoint
}

/**
 * What the player knows when it asks [Endpoint.WebRtc.openChannel] for a channel.
 *
 * [stalledAfterMillis] is set when the previous attempt of this connection reached the
 * server and then stopped hearing it (the liveness watchdog ended it). It gives how long
 * that attempt was active. It is null for the first attempt, for the first attempt after a
 * restart for a new config, and after an attempt that ended in any other way.
 */
public data class ChannelRequest(val stalledAfterMillis: Long? = null)

/**
 * Frames in and out over ONE connection. No reconnect, no epochs: when the
 * connection ends, [inbound] closes (with a cause on failure) and the transport
 * is discarded.
 */
public interface SendspinTransport {
    public val inbound: ReceiveChannel<Frame>

    /** Throws when the connection is gone. */
    public suspend fun send(frame: Frame)

    public suspend fun close()
}

public sealed interface Frame {
    public data class Text(val text: String) : Frame

    /**
     * [receivedAtMicros] is the [SendspinDeps.clock] time at which the connection delivered the
     * message, taken as close to its arrival as the transport can. The clock filter reads it as
     * the receive time of a `server/time` reply. Null makes the session take the time when it
     * reads the frame, which is later by the queue in between.
     */
    public class Binary(public val bytes: ByteArray, public val receivedAtMicros: Long?) : Frame {
        public constructor(bytes: ByteArray) : this(bytes, null)
    }
}
