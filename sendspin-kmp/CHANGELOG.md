# Changelog

All changes to `io.github.music-assistant:sendspin-kmp` are in this file.

## 0.4.0

### Changes that need action

- Constructor change: `LocalPlayerConfig` has the new parameter `player`. It has a default value, so
  the source stays compatible. Compile again the code that was compiled against 0.3.0.
- `SendspinPlayer` has the new function `releaseHoldAtStreamEnd()`. Add it to each class of your own
  that implements the interface, for example a test fake. When the server confirms a pause, call it
  instead of `hold(false)`.

### Fixes

- The PCM source stream keeps the correct time after a pause of the input. Before, the audio that
  waited for a full chunk gave its old time to the audio after the pause, so the server dropped it.

### API

- `SendspinPlayer.releaseHoldAtStreamEnd()` releases the hold when the current stream ends, or at
  once if no stream plays. Music Assistant 2.12 confirms a pause first and streams its fade-out
  after that. With `hold(false)` at the confirmation, the user hears the fade-out after the pause.
- `LocalPlayerConfig` has the new field `player` (default `true`). `false` leaves the player role
  out, so the connection offers the source role only. It needs `source`. A change restarts the
  connection, and the change to `false` ends the playback. The source role is not
  available on `LEGACY_9`, so `false` gives `Failed(IncompatibleProtocol)` there.

## 0.3.0

### Changes that need action

- Constructor changes: `LocalPlayerConfig` has the new parameter `volume`, and `SendspinDeps` has
  `applicationRoles`. Each has a default value, so the source stays compatible. Compile again the
  code that was compiled against 0.2.0.
- `SourceDialect` and `SourceConfig.dialect` are removed. The revision of the source role
  follows the `WireVersion` of the endpoint: `SPEC_1_0` has the rc1 shape, `SPEC_1_0_RC2` the
  current one. Select the wire from the server version instead of a retry on a refusal: a server
  of aiosendspin 11 or newer that does not allow legacy clients rejects the rc1 shape.
- `WarningCode` has the new subtype `StreamFormatRejected`. Add a branch for it to each `when`
  over `WarningCode` that has no `else`.
- Signature change: `Endpoint.WebRtc.openChannel` takes a `ChannelRequest`. Change the function
  that you give to `Endpoint.WebRtc` to accept it. To keep the behavior of 0.2.0, ignore the
  parameter. See [`ChannelRequest`](README.md).

### Fixes

- High-resolution FLAC no longer stops the player on Android. The decoder takes its input size
  from the maximum block size in the codec header. Before, a frame of more than 32 KB, usual from
  88.2 kHz, threw a `BufferOverflowException`.
- A decoder that throws no longer ends the player. The player drops the chunk, and it ends the
  stream after 5 failures in a row, like for a decoder that gives no output.
- A seek and a hold no longer click on Android. The player ramps up the first 10 ms of PCM after a
  discontinuity, and `AudioTrackSink.pause` waits 50 ms for the fade of the mixer, because the
  flush that follows cut it.
- The liveness watchdog declares the server silent only when no frame at all arrived in 3 probe
  bursts. Before, 3 bursts without a `server/time` reply ended the connection, also while audio
  arrived. On a slow link the send-ahead burst of a stream start delays the replies, so each
  reconnect sent the burst again, and the player ran dry and stopped.
- The WebSocket transport sends no Ktor ping any more. Its pong waited behind the same burst, and
  the plugin closed the socket on the late pong. The clock probes are the liveness watchdog.
- A `pair/abort` from the client carries the `pairing_index` on the spec wires. Sendspin spec
  1.0.0-rc3 needs it. A server uses it to discard a late abort of an earlier attempt.

### API

- `ChannelRequest` is the parameter of `Endpoint.WebRtc.openChannel`. Its `stalledAfterMillis`
  gives how long the previous attempt was active when the liveness watchdog ended it. It is null
  after any other end, for the first attempt, and after a restart for a new config. Use it to open
  the next channel on a new peer connection: a channel opened on a peer that stopped carrying data
  can stall again.
- `WireVersion.SPEC_1_0_RC2` for Sendspin spec 1.0.0-rc2 (aiosendspin 11 and newer). It sends the
  messages of `SPEC_1_0`, and it obeys the rc2 rules that an rc1 server breaks: the player ignores
  `stream/start` and audio while the connection has no `playback` activity, and it closes the
  connection on a `group_id` that is not 43 base64url characters, or on a `server/hello` name over
  64 bytes or a `languages` list outside 1 to 8 tags of 35 bytes. `WireVersion.isSpec` is true for
  both spec wires.
- `SPEC_1_0_RC2` also obeys three receiver rules of Sendspin spec 1.0.0-rc3. The player closes the
  connection on a `stream/start` format that is not in its `supported_formats`. It closes the
  connection on a FLAC `codec_header` that is not 42 bytes, or whose STREAMINFO does not agree with
  the format. It closes with `unauthorized` on a `server/activate` role that is not in its
  `supported_roles`. The other wires do not change.
- `WarningCode.StreamFormatRejected` reports a refused stream with its format and a
  `FormatRejection` reason: `NotListed` or `InvalidCodecHeader`. The player connects again after
  the refusal. A server that keeps the format gets the same refusal on each attempt.

- `LocalPlayerConfig` has the new field `sampleRates` (`SampleRateRange`, default
  `STANDARD`). `SampleRateRange.HIGH` also advertises 88.2, 96, 176.4 and 192 kHz for FLAC and
  PCM, and sizes `buffer_capacity` for 192 kHz. A change restarts the connection.
- `estimatedBytesPerSecond` has the new optional parameter `rates`.
- `SendspinDeps.applicationRoles` adds application-specific role ids, such as
  `_myapp_display@v1`, to the `supported_roles` of `client/hello`, after the roles of the
  library. The library sends no support object and no message for them. An id that does not
  start with `_` or has no version after `@` throws `IllegalArgumentException`.

### Volume control

- The `volume` and `mute` player commands. Set `LocalPlayerConfig.volume` to a `VolumeControl` to
  offer them. A null value offers no player command, as before. The player reports the level in
  every `client/state` (`volume` and `muted`), and it sends the state again when the level changes,
  also for a change made on the device. On spec 1.0 the commands are in the `client/state`
  `supported_commands`; on the 9.x wire they are in the `client/hello` `player@v1_support`.
- New port `VolumeControl` with the value `VolumeLevel`. A volume command outside 0 to 100 is
  clamped, and a command that the player did not offer is ignored.
- Android: `AudioManagerVolumeControl(context)` sets the media stream volume of the device, without
  the system volume panel. A volume set while the server has muted the stream applies on the
  unmute. The lowest step of the stream, which Android mutes, reports a volume of 0, not a mute.

### Player

- A clock probe burst always sends 8 probes, as Sendspin spec 1.0.0-rc2 needs. Before, the
  first probe without a reply ended the burst. After a probe gets no reply in 1.5 s, the next
  probes of the burst wait 100 ms for a reply. A silent burst now lasts 2.2 s, so a dead link
  ends 6.6 s after a connection check, not 4.5 s. A burst with a probe without a reply feeds
  the time filter nothing, as the spec says; before, it fed its best reply.
- The player reports `available` after the first accepted clock sample, not after the second.
  The spec needs a filter count of at least 1, and a server that does not allow legacy clients
  drops a client whose first `client/state` takes over 5 s, which two bursts can take on a slow
  remote link.
- A `stop` of the source with `unsupported_format` is logged as such.

- Android: `AudioTrackSink` keeps one audio focus request for all its tracks. A new track asks
  again as the same focus client, so the focus stack does not change. Before, each track had
  its own request, and a new track released the focus first. Android Auto then gave the focus
  back to the car, and the new track lost it.
- Android: when the last track closes, `AudioTrackSink` releases the focus after 1 second. If
  a new track opens in that time, the sink keeps the focus.

## 0.2.0

### Changes that need action

- `SendspinPlayer` has the new abstract function `checkConnection()`. Add it to each
  `SendspinPlayer` implementation outside the library, for example a test fake.
- Constructor changes: `SendspinDeps` has the new parameter `encoders`, `LocalPlayerConfig` has
  `source`, and `PlayerState.Connected` has `source` and `sourceSignal`. Each parameter has a
  default value, so the source stays compatible. Compile again the code that was compiled
  against 0.1.0.
- `SourceStatus` and `SourceSignal` are new enums. A `when` over them without an `else` branch
  needs a case for each entry.

### Source role

- Sendspin `source@v1` role: the client can send audio to the server. Set
  `LocalPlayerConfig.source` to a `SourceConfig` to offer the role. A null value offers the
  `player@v1` role only. `PlayerState.Connected.source` gives the `SourceStatus`.
- `SourceDialect.SPEC` is the current spec shape. `SourceDialect.RC1` is the shape that
  aiosendspin 10.3.0 and older need. `RC1` also advertises `line_sense` in `client/hello`,
  which the current spec removed.
- `SourceStatus.Unpaired`: the server activated an unpaired session, which never gets the
  source role. `SourceStatus.Off` means that the server did not answer.
- Source signal: under both dialects, the source reports `client/state.source.signal =
  "absent"` after 5 seconds of silence in a stream (every sample at or below about -70 dBFS).
  It reports `"present"` on the first block above that level. The server can then stop a silent
  source. Music Assistant stops it after 60 seconds. `PlayerState.Connected.sourceSignal`
  (`SourceSignal.Present` or `SourceSignal.Absent`) gives the signal that the source last
  reported.
- New ports: `AudioCapture` (with `CaptureFormat` and `CapturedAudio`), and `EncoderFactory`
  with `AudioEncoder` and `EncodedAudio`. Without an `EncoderFactory`, the source sends PCM.
- The source send queue holds 26 chunks at most, which is 500 ms of 20 ms PCM. The sender drops
  a chunk that is older than 500 ms. A FLAC chunk is longer, so for FLAC the age check alone
  bounds the queue.
- Android: `AndroidEncoderFactory` in `io.music_assistant.sendspin.android`, which has a FLAC
  encoder. The encoder keeps the capture time of each chunk after a capture stall, so the
  sender does not drop the later chunks as too old.

### Player

- `SendspinPlayer.checkConnection()` asks for a connection check, for example when the app
  comes to the foreground. A waiting reconnect starts at once from attempt 0. A connected player
  sends a clock probe burst at once, and repeats a silent burst with no wait. So a dead link
  ends after 3 probe timeouts. Without a check, the stall tolerance does not change.
- FLAC and PCM also advertise 44.1 kHz, after the 48 kHz formats. From Music Assistant server
  2.10.6, the server selects the rate of the source, so 44.1 kHz audio comes without a resample.
  An older server sends the first format (48 kHz). Opus stays at 48 kHz.
- A `stream/start` during an active stream continues the same timeline, as the spec says. The
  player keeps the buffered chunks, and each chunk keeps the format that it came with. The
  scheduler changes the decoder at the first chunk of a new format. It builds a new sink only
  when the output format changes, after the old audio was heard.
- A `stream/clear` with `from_timestamp` removes only the buffered chunks at or after that time.
  Playback continues, and the player does not flush the sink or report a stop.
- The player ignores a `stream/clear` or a `stream/end` with a `roles` list that does not
  contain `player`.
- `WireVersion.SPEC_1_0` always offers and accepts the Pairing PSK, as spec 1.0.0-rc1 says. The
  stored `pairing_psk_enabled` flag applies to `WireVersion.LEGACY_9` only.
- Clock: the receive time of a `server/time` reply is the time when the transport delivers the
  frame, before the inbound queue and the decryption. Before, a reply behind an audio burst got
  a later time, and that made `max_error` larger. `Frame.Binary.receivedAtMicros` carries the
  time. A `SendspinTransport` from `Endpoint.WebRtc.openChannel` must set it with the player
  clock. A frame without it gets the time when the session reads it.
- Android: BouncyCastle gives X25519 and ChaCha20-Poly1305 on all Android levels. Android 9
  does not have the `ChaCha20-Poly1305` cipher name, so the session failed there.
- Android: `connectivityOnline` ignores a late `onLost` of the previous default network. Before,
  that event made the player offline after a network change.
- Logs: a drift summary once a minute under the tag `Sendspin.Drift`, and a line when a connect
  attempt becomes active and when a reconnect continues a stream.

## 0.1.0

The first published version.

- Sendspin `player@v1` client with an encrypted (Noise) session, pairing, clock synchronization,
  and scheduled audio output.
- Two wire versions: `WireVersion.LEGACY_9` (aiosendspin 9.x) and `WireVersion.SPEC_1_0`
  (Sendspin spec 1.0.0-rc1, aiosendspin 10.x).
- Android ports in `io.music_assistant.sendspin.android`: `AudioTrackSink`,
  `AndroidDecoderFactory`, `SharedPreferencesSendspinKeyStore`, `connectivityOnline`,
  `sendspinAudioDispatcher`, and `ElapsedRealtimeClock`.
- Targets: Android (minSdk 28), iosArm64, and iosSimulatorArm64.
