package io.music_assistant.sendspin.api

/**
 * The Sendspin wire dialect spoken on one connection. The app selects it from
 * what it knows about the server, because a 1.0.0-rc1 client cannot
 * connect to an aiosendspin 9.x server and a 9.x client is only tolerated by
 * a 10.x server while its `allow_legacy_clients` setting stays on.
 */
public enum class WireVersion {
    /** The pre-1.0 wire of aiosendspin 9.x. */
    LEGACY_9,

    /** Sendspin spec 1.0.0-rc1, aiosendspin 10.x. */
    SPEC_1_0,

    /**
     * Sendspin spec 1.0.0-rc2, aiosendspin 11 and newer. The messages are those of [SPEC_1_0].
     * The server declares the `playback` activity before it streams, sends 43-character group
     * ids, and has the rc2 shape of the source role. So the player ignores a stream without the
     * activity, closes on a value outside a spec range, and offers the source without a support
     * object in `client/hello`. It also obeys the receiver rules of spec 1.0.0-rc3, because an
     * rc2 server already sends what they need: it closes on a `stream/start` format that it did
     * not list or a malformed FLAC `codec_header`, and on an activated role that it did not list.
     */
    SPEC_1_0_RC2,
    ;

    /** True for the spec 1.0.0 wires, whose messages are the same; false for the 9.x wire. */
    public val isSpec: Boolean get() = this != LEGACY_9
}
