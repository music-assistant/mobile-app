# Sendspin local player

The `:sendspin-kmp` module is a Sendspin client for the `player@v1` role. It connects to a Sendspin
server, keeps an encrypted session, and follows the server clock. It plays the audio stream in
time with the other players in a group. The connection is always encrypted: there is no
plaintext session. The same connection can also offer the `source@v1` role, which sends an audio
input of the device to the server. See [Source role](#source-role).

The module is a pure Kotlin Multiplatform leaf. It depends on no other Gradle project. It
contains no Compose code and no Koin code. Each platform difference is an interface that the
application implements, with one exception. The X25519 and ChaCha20-Poly1305 backends are one
`expect`/`actual` declaration (`platformCrypto`). The Android platform JCA has X25519 only from
API 33. It has the `ChaCha20-Poly1305` cipher name only from API 29. So Android gets both
primitives from the lightweight BouncyCastle API, on every API level.

This file documents the module from the outside, as a client of it sees it. Each package
documents its own rules in KDoc next to the code. The cryptography, the specification mapping,
and the test vectors are in
[`noise/README.md`](src/commonMain/kotlin/io/music_assistant/sendspin/noise/README.md).

## Scope

The module does this work:

- Transport, Noise encryption, and the session state machine.
- Client identity, trust records, and pairing.
- Server clock synchronization.
- Audio buffering, decode dispatch, and output scheduling.

The module does not do this work:

- **No control plane.** Play, pause, seek, and queue commands go over the control API of the
  server, in the application. The module sends `player@v1` and `source@v1` messages only.
- **No WebRTC.** For a data-channel connection the application supplies
  `Endpoint.WebRtc(openChannel)`, and the module calls it once per attempt. The call gets a
  `ChannelRequest`. Its `stalledAfterMillis` gives how long the previous attempt was active
  when the server stopped answering, so the application can open the next channel on a new
  peer. It is null after any other end and after a restart for a new config.
- **No iOS audio.** `AudioSink` and `DecoderFactory` are ports. The module includes Android
  implementations of them, see [Android ports](#android-ports). An iOS application implements
  them itself.
- **No settings and no text.** The module never writes application settings and holds no
  user-facing string. It reports codes, and the application maps them to resources.

## Design goals

1. One owner per piece of state.
2. One reconnect policy, in one pure object.
3. Bounded queues everywhere. Nothing on the audio path grows without a limit.
4. Structured concurrency. Cancellation is the only teardown.
5. The audio pipeline outlives the connection, so buffered audio drains through a reconnect.
6. A small public surface, enforced by `internal` and checked by the compiler.

## Consume the library

The library is in the GitHub Packages Maven registry of the `music-assistant/mobile-app`
repository. The coordinate is `io.github.music-assistant:sendspin-kmp`. GitHub Packages needs a
token for each download, also for a public repository.

1. Make a GitHub personal access token (classic) with the `read:packages` scope.
2. Put your GitHub user name and the token in `~/.gradle/gradle.properties`:

   ```properties
   gpr.user=<github-user>
   gpr.key=<token>
   ```

3. Add the repository to `settings.gradle.kts`:

   ```kotlin
   dependencyResolutionManagement {
       repositories {
           maven("https://maven.pkg.github.com/music-assistant/mobile-app") {
               credentials {
                   username = providers.gradleProperty("gpr.user").orNull
                   password = providers.gradleProperty("gpr.key").orNull
               }
               content { includeGroup("io.github.music-assistant") }
           }
       }
   }
   ```

4. Add the dependency. In a Kotlin Multiplatform project, add it to `commonMain`. In an Android
   project, add it to `dependencies`. Gradle selects the Android variant, an AAR.

   ```kotlin
   implementation("io.github.music-assistant:sendspin-kmp:0.3.0")
   ```

### Android quick start

This code builds a player from the [Android ports](#android-ports). It needs a Ktor engine, for
example `io.ktor:ktor-client-okhttp`.

```kotlin
val scope = MainScope()
val config = MutableStateFlow<LocalPlayerConfig?>(
    LocalPlayerConfig(
        endpoint = Endpoint.WebSocket("ws://192.168.1.10:8927/sendspin", WireVersion.SPEC_1_0),
        deviceName = "Kitchen phone",
        codecPreference = listOf(AudioCodec.FLAC, AudioCodec.OPUS),
        bufferSeconds = 5,
        userDelayMs = 0,
    ),
)
val deps = SendspinDeps(
    sink = AudioTrackSink(context, ElapsedRealtimeClock),
    decoders = AndroidDecoderFactory(),
    keyStore = SharedPreferencesSendspinKeyStore(context),
    httpClient = HttpClient(OkHttp),
    online = connectivityOnline(context, scope),
    approvePairing = {},
    audioDispatcher = sendspinAudioDispatcher(),
    deviceInfo = DeviceInfo(productName = "My Player", manufacturer = "Example", softwareVersion = "1.0"),
    clock = ElapsedRealtimeClock,
)
val player = SendspinPlayer(config, deps, scope)
```

Set the config to `null` to stop the player.

### Versions

- **Kotlin.** The library compiles with Kotlin 2.4 at language and API version 2.3. An Android
  consumer needs Kotlin 2.3 or newer. An iOS consumer must use the same Kotlin version as the
  library, because klib compatibility across Kotlin versions is not checked.
- **Dependencies.** The library brings Ktor 3.5.2, kotlinx-coroutines 1.11.0, and Kermit 2.1.0.
  It brings no Ktor engine.
- **Changes.** [`CHANGELOG.md`](CHANGELOG.md) lists the changes of each version.

### Public API changes

The file `api/sendspin-kmp.klib.api` holds the public API of the library. The
`checkKotlinAbi` task compares the code with this file, and the iOS pull request check runs it.
The file comes from the iOS klibs, so it covers `commonMain` only. It does not cover the
[Android ports](#android-ports).

To change the public API on purpose:

1. Run `./gradlew :sendspin-kmp:updateKotlinAbi` on macOS.
2. Commit the changed `api/sendspin-kmp.klib.api` file with the code.
3. Add the change to `CHANGELOG.md`.

A new `SendspinDeps` parameter with a default value keeps the source compatible. But it changes
the constructor, so code that compiled against the old version breaks. Increase the minor
version for this change, and write it in the changelog.

### Publish a version

The `sendspin-release.yml` workflow runs the module tests and the public API check. Then it
runs the consumer check. Then it publishes the version, pushes the tag `sendspin-v<version>`, and
creates the GitHub Release. At the end, it opens a draft PR that increases the minor version.

The consumer check is the standalone Gradle project in [`consumer-check/`](consumer-check). It is
an Android application with Kotlin 2.3, the oldest Kotlin that an Android consumer can use. The
workflow publishes the library to `mavenLocal`, and then the application compiles the
[Android quick start](#android-quick-start) against it. R8 shrinks the release build. The check
stops if the library code that the application uses refers to a missing class. The check also
stops if the merged manifest has no `INTERNET` or `ACCESS_NETWORK_STATE` permission. If you
change the quick start, make the same change in `ConsumerCheckApplication.kt`. The Android pull
request check also runs the consumer check, so a pull request shows a break before the release.

To run the consumer check on your computer, run these commands from the repository root:

```bash
./gradlew :sendspin-kmp:publishToMavenLocal
./gradlew -p sendspin-kmp/consumer-check :app:compileDebugKotlin :app:minifyReleaseWithR8 :app:checkReleasePermissions -PsendspinVersion=<version>
```

1. Make sure that `sendspinVersion` in the root `gradle.properties` is the version to publish.
2. Write the changes in the `## <version>` section of `CHANGELOG.md`. The workflow stops if
   this section is empty.
3. Start the workflow. Add the `sendspin_release` label to a PR and merge the PR into `main`,
   or start the workflow manually.
4. Merge the version bump PR. It also adds an empty section for the next version to
   `CHANGELOG.md`, and it sets the dependency line in this README to the released version.

The workflow stops if the tag exists, because GitHub Packages refuses a second upload of a
version. For a patch release, change the version in the bump PR before you merge it.

If a run fails after the upload, start the workflow again before you merge other changes into
`main`. The new run continues the release:

- It skips the upload when GitHub Packages already has all publications of the version.
- It keeps the tag if the tag is on the same commit, and it updates the GitHub Release.
- It keeps the version bump branch if the branch exists.

If GitHub Packages has only some publications of the version, the workflow stops. Then delete
that version of each `sendspin-kmp` package in the package settings, and start the workflow
again. If the tag is on a different commit, the workflow stops, because `main` changed after the
first run.

## Use the module

### Entry point

One function creates the player. It is the only public function outside the `api` package.

```kotlin
fun SendspinPlayer(
    config: StateFlow<LocalPlayerConfig?>,
    deps: SendspinDeps,
    scope: CoroutineScope,
): SendspinPlayer
```

The player runs for the life of `scope`. It has no `start` and no `stop`: a `null` config
disables it, and that is the only stop.

The package `io.music_assistant.sendspin.api` plus this factory are the whole public surface.
Every other declaration in the module is `internal`, so the compiler rejects a leak into the
application. The module compiles in explicit API mode, so each public declaration has an
explicit `public` modifier.

### Configuration

`LocalPlayerConfig` has two classes of field: ones that cause a reconnection when they change,
and ones that do not.

| Field | Causes reconnect? | Effect of a change |
| --- | --- | --- |
| `endpoint` | Yes | Restarts the connection. The audio pipeline is untouched. |
| `deviceName` | Yes | Restarts the connection. |
| `codecPreference` | Yes | Restarts the connection. |
| `bitDepth` | Yes | Restarts the connection. |
| `sampleRates` | Yes | Restarts the connection. |
| `bufferSeconds` | Yes | Restarts the connection, because the server reads `buffer_capacity` only from the hello. |
| `source` | Yes | Restarts the connection. See [Source role](#source-role). |
| `volume` | Yes | Restarts the connection. See [Volume control](#volume-control). |
| `player` | Yes | Restarts the connection. `false` offers the source role only. See [Source role](#source-role). |
| `userDelayMs` | No | Applies to the next scheduled chunk. |

Clients should keep the same `Endpoint` instance while the endpoint did not change.
`Endpoint.WebRtc` compares by identity, so a new instance restarts the connection.

### Ports the application implements

| Port | Purpose |
| --- | --- |
| `AudioSink` | Platform audio output. `open` builds a new device stream each time. |
| `DecoderFactory` | Creates one `AudioDecoder` for a codec. |
| `SendspinKeyStore` | Byte-blob storage for identity and trust. Reads never throw. |
| `SendspinTransport` | Frames over one WebRTC data channel. |
| `VolumeControl` | Optional, in `LocalPlayerConfig.volume`. The output level that the server may set. |

`SendspinDeps` also takes the application's `HttpClient`, an `online` flow, an `approvePairing`
call, the audio dispatcher, the `DeviceInfo` for `client/hello`, and an optional clock. Its
optional `applicationRoles` adds application-specific role ids (`_name@version`) to the
`supported_roles` of `client/hello`. The library only advertises them.

A decoder can be a **pass-through**: it returns `outputCodec != PCM`, and the sink decodes the
bytes itself. iOS works this way. The scheduler then treats the bytes as opaque. It cannot trim,
pad, or resample them, so it schedules open loop. See the KDoc on `Scheduler`.

### Android ports

On Android, the package `io.music_assistant.sendspin.android` has an implementation for most
fields of `SendspinDeps`.

| `SendspinDeps` field | Android implementation |
| --- | --- |
| `sink` | `AudioTrackSink(context, clock)` |
| `decoders` | `AndroidDecoderFactory()`: MediaCodec for FLAC, Concentus for Opus, and PCM. |
| `keyStore` | `SharedPreferencesSendspinKeyStore(context)` |
| `online` | `connectivityOnline(context, scope)` |
| `audioDispatcher` | `sendspinAudioDispatcher()` |
| `clock` | `ElapsedRealtimeClock` |
| `encoders` | `AndroidEncoderFactory()`: MediaCodec for FLAC. Optional, for the source role only. |
| `LocalPlayerConfig.volume` | `AudioManagerVolumeControl(context)`: the media stream volume. Optional. |

Give the same clock to `AudioTrackSink` and to `SendspinDeps.clock`. The application supplies
`httpClient`, `approvePairing`, and `deviceInfo`. The module depends on `ktor-client-core` only,
so add a Ktor engine to the application, for example `ktor-client-okhttp`.

The module manifest declares `INTERNET` and `ACCESS_NETWORK_STATE`, and Gradle merges them into
the application manifest. The AAR also contains the R8 rules of the module. The application owns
the foreground service and the media session.

The Android implementations use the `api` package only. No code in `commonMain` uses them.

### Authentication and pairing

The module holds no credential of its own. It can need two things from the application.

**`Endpoint.WebSocket` can carry a token for an authenticating proxy.** A server can put the
Sendspin server behind the same authenticated reverse proxy as its control socket. Then a client
needs one open port and one credential. With a token, the module sends `auth` and waits for
`auth_ok` before the Sendspin protocol starts. This exchange belongs to the proxy, not to
Sendspin. Without a token, the Sendspin protocol starts at once. A WebRTC data channel never
sends `auth`, because the channel is already proven.

**`approvePairing` pairs the player without a person.** A Sendspin server does not accept an
unknown player on its own. It shows a pairing code, and a person approves the code. A Sendspin
server also accepts a pairing token that arrives over a channel it already trusts. That second
route needs no person.

The module mints the token, but it cannot deliver it. It speaks one protocol on one socket, and
it holds no control plane. So it gives the token to the application, and the application gets
the token approved. The module asks when a session comes up unpaired. The module asks again
after a server-side unpair, so the player returns on the next reconnect.

An application that pairs by the code supplies an `approvePairing` that does nothing.

### State and events

`state` is a `StateFlow<PlayerState>`.

| State | Meaning |
| --- | --- |
| `Disabled` | The config is `null`. |
| `Connecting(attempt)` | An attempt is in progress. |
| `Connected(...)` | The session is up. Carries the player id, the server name, the clock quality, the audio status, and the source status. |
| `Reconnecting(...)` | The connection dropped and a retry is scheduled. `nextRetryAtMs` is `null` while the module waits for the network. |
| `Failed(cause)` | The module gave up. It leaves this state only on a config change. |

`events` is a buffered `Flow<PlayerEvent>`. A slow collector loses the oldest event.

| Event | The application must |
| --- | --- |
| `PlaybackStarted` | Nothing. The first audio reached the sink. |
| `PlaybackStopped(cause)` | Nothing. Show the cause if it helps the user. |
| `ServerRefreshNeeded` | Refetch the player list. The server assigned or changed the player id. |
| `FocusRegained` | Resume playback if the user wants it. |
| `Warning(code)` | Show a notice. The module already recovered or degraded. |

## Source role

The source role sends an audio input of the device to the server, and the server plays it on
its players. The module does not record audio. The application supplies the input as an
`AudioCapture` port.

Set `LocalPlayerConfig.source` to a `SourceConfig` to offer the role. Set it to `null` to remove
the role. The roles go to the server in `client/hello`, so each change restarts the connection.
The role is available on the spec wires only (`WireVersion.isSpec`).

Set `LocalPlayerConfig.player` to `false` to offer the source role without the player role, for a
process that only sends audio. The server then sends no audio, and the player opens no sink. The
change to `false` ends the playback with `PlaybackStopped(Disabled)`. A configuration without the
two roles is not valid. The source role is not available on `WireVersion.LEGACY_9`, so the player
goes to `Failed(IncompatibleProtocol)` there.

| Type | Purpose |
| --- | --- |
| `AudioCapture` | The input. `frames()` is a cold flow of PCM blocks. The player collects it only while the server wants the stream. |
| `CapturedAudio` | One PCM block and the time of its first sample, on `SendspinDeps.clock`. |
| `EncoderFactory` | Optional, in `SendspinDeps.encoders`. It gives the FLAC encoder. |
| `SourceStatus` | `Off`, `Refused`, `Unpaired`, `Ready`, or `Streaming`, in `PlayerState.Connected.source`. |
| `SourceSignal` | `Present` or `Absent`, the signal that the source last reported, in `PlayerState.Connected.sourceSignal`. |

Only the server starts a stream. The application starts playback of the source through the
control plane of the server. The server then sends a `start` command, and the player starts
the capture. A `stop` command, the loss of the role, or the end of the input stops the capture.

The server accepts the source only on a paired session. `Refused` means that a paired server
activated the connection without the role. `Unpaired` means that the server activated an
unpaired session, which never gets the role: pair the device first. A pairing activation leaves
the status at `Off`, because the session can still become paired.

**Revisions.** The revision of the role follows the `WireVersion` of the endpoint.
`WireVersion.SPEC_1_0_RC2` has the current specification: `client/hello` has no source object,
a `start` needs the `playback` activity, and an input that gives nothing declines the start.
`WireVersion.SPEC_1_0` has specification 1.0.0-rc1, which aiosendspin 10.x has: `client/hello`
has the `source@v1_support` object, and a `start` needs no activity. A server of one revision
does not activate the role for the other shape, and a server of aiosendspin 11 or newer rejects
the rc1 shape when it does not allow legacy clients. So the application must select the wire
from the server version (see Music Assistant below).

**Signal.** Under both revisions, the player senses the captured PCM before it encodes it, and
reports it in the `signal` field of the source state (rc1 also advertises `line_sense` in
`client/hello`). After 5 seconds of a stream in which every sample stays at or
below 10 in 16-bit terms (about -70 dBFS, the top 16 bits of a 24 or 32-bit sample), the player
sends `client/state` with the signal `absent`. The first block above that sends `present`. Each
connection and each stream starts `present`. The signal keeps its value after a stream ends, so
a server that stops a silent source does not get a `present` that would start it again. Other
bit depths are always `present`.

**Codec.** The stream is FLAC if the `EncoderFactory` gives an encoder. The stream is PCM if
there is no factory, if the encoder fails, or if the encoder gives no codec header in 2 seconds
of audio. After a failure, the player uses PCM until the application disables it. A PCM chunk
is 20 ms. `AndroidEncoderFactory` gives a `MediaCodec` FLAC encoder for 16-bit input.

**Time.** Each chunk has the server time of its first sample. The player converts the capture
time with the clock filter. If the link stalls, the player drops the audio that is older than
500 ms when its turn to send comes. The queue to the link holds 500 ms of 20 ms PCM chunks and
drops the oldest chunk when it is full; FLAC chunks are longer, so for FLAC the age check alone
bounds it. The chunk that was in transit when the link stalled still goes out late, because a
sent frame cannot be called back.

## Volume control

By default the player accepts no player command, so the output level stays with the device and
the application. Set `LocalPlayerConfig.volume` to a `VolumeControl` to let the server set it with
the `volume` and `mute` commands. The commands go to the server in `client/hello` on the 9.x wire
and in `client/state` on spec 1.0, so a change of the field restarts the connection.

| Type | Purpose |
| --- | --- |
| `VolumeControl` | The output. `levels()` is a cold flow: the current level at once, then each change. `setVolume` and `setMuted` apply a command and must not block. |
| `VolumeLevel` | `volume` (0 to 100, perceived loudness) and `muted`, which are independent. |

The player collects `levels()` for the life of each connection. Each level goes to the server in
`client/state`, at once on the 9.x wire and in the periodic report, and on spec 1.0 in the next
state report (the first one waits for the clock, as always). So a change made on the device, for
example with the hardware keys, reaches the server too. A command has no reply: the new level
comes back through `levels()`. The player clamps a volume to 0 to 100, ignores a command with no
value, and ignores every player command when `volume` is null.

The spec keeps the mute through a volume change. `AudioManagerVolumeControl` (Android) does so:
a volume set while the server has muted the media stream applies on the unmute. Android mutes the
stream on its lowest step, and the public SDK cannot tell that from a real mute, so only a server
mute reports `muted=true`. The lowest step, and a mute made on the device, report a volume of 0,
and a later volume applies at once. A volume key that unmutes the stream ends the server mute.
The media stream has fewer
steps than 100, so it reports the requested volume while the stream stays on the step of the
request, and the volume of the step after any other change.

## Connection lifecycle

```mermaid
stateDiagram-v2
  [*] --> Idle
  Idle --> Connecting: online
  Idle --> WaitingForNetwork: offline
  WaitingForNetwork --> Connecting: online
  Connecting --> Active: hello done
  Connecting --> Backoff: attempt failed
  Active --> Backoff: dropped
  Active --> Failed: repeated rejection
  Backoff --> Connecting: delay elapsed
  Backoff --> WaitingForNetwork: offline
  Failed --> [*]: config change restarts the supervisor
```

`ConnectionSupervisor` runs one attempt at a time. Every attempt ends with a `DropReason`, and
`ReconnectPolicy` turns it into one of three decisions: retry after a delay, wait for the
network, or fail. Only repeated rejections can fail, because the first rejections are expected
while the pairing call is still in flight. The backoff is exponential with jitter and a cap, and
it is unlimited while the device is online.

Offline is not a timer. The supervisor waits on the `online` flow and attempts again at once when
the network returns.

A reconnect does not stop the audio. The pipeline outlives the connection, so audio that is
already buffered keeps playing, and a stream that resumes in the same format is not rebuilt.

## Known limitations

- **No volume or mute commands.** The player sends an empty `supported_commands` list. It
  ignores each `server/command` message. Control the volume through the control plane of the
  application.
- **Silent pairing is the only pairing route.** If the server waits for a person to approve a
  pairing code, the server rejects each attempt with `pairing_required`. After 5 rejections in a
  row, the player goes to `Failed(Unauthorized)`. To try again, set the config to `null` and then
  set it again.
- **Stereo only.** The player advertises stereo at 48 kHz first. FLAC and PCM also get
  44.1 kHz, so the server can send 44.1 kHz audio without a resample. With
  `SampleRateRange.HIGH`, FLAC and PCM also get 88.2, 96, 176.4 and 192 kHz. The server selects
  the rate. FLAC and PCM can be 16-bit or 24-bit. Opus is always 16-bit and 48 kHz.
- **Not bit-perfect.** The drift corrector changes the speed of the PCM by a small amount to keep
  the player in sync, at every rate. The platform mixer can also resample the output.
- **A source stream does not continue after a reconnect.** A `start` command applies to one
  connection. After a reconnect, the server must send it again.
- **No server discovery.** The module does not find servers on the network. The application
  supplies the endpoint.
- **Kotlin API only.** The public API uses coroutines, `StateFlow`, and sealed types. The module
  has no Swift API and no XCFramework. An iOS application calls the module from Kotlin code.

## Logging

The module writes its logs through the global Kermit `Logger`, with one tag for each component.
It does not take a logger as a dependency. To filter or redirect the logs, configure Kermit in
the application:

```kotlin
Logger.setMinSeverity(Severity.Warn)
Logger.setLogWriters(listOf(myLogWriter))
```

This configuration also applies to all other Kermit logs of the application.

## Integration with Music Assistant

Music Assistant hosts a Sendspin server. The Music Assistant application uses the module in this
way:

- **Endpoint.** The default URL is the Music Assistant socket at `<server>/sendspin`. The token
  in `Endpoint.WebSocket` is the Music Assistant access token. Over Remote Access, the
  application opens a data channel on its WebRTC peer connection.
- **Device info.** The application reports the product name "Mobile Application", the
  manufacturer "Music Assistant", and the application version. It also advertises the
  application role `_ma_builtin_client@v1`, by which the server recognizes it as one of Music
  Assistant's own players.
- **Pairing.** `approvePairing` sends the token in the `sendspin/pair_web_player` command over
  the API connection of the application.
- **Encryption.** The encrypted protocol needs Music Assistant schema 45 or newer. For a server
  with a lower schema, the application gives `Endpoint.Unsupported`.
- **Wire version.** `sendspinWireFor` in the application selects the `WireVersion` from the
  schema and the server version:

| Music Assistant server | aiosendspin | Sendspin spec | `WireVersion` |
| --- | --- | --- | --- |
| 2.10.6 and older | 9.x | pre-1.0 | `LEGACY_9` |
| 2.10.7 to 2.10.13, 2.11.0b4 to b11 | 10.x | 1.0.0-rc1 | `SPEC_1_0` |
| 2.10.14 and newer, 2.11.0b12 and newer | 11.x and newer | 1.0.0-rc2 | `SPEC_1_0_RC2` |

An unknown server and a source build get `LEGACY_9`. The handshake does not give the server
version, so the application reads it from the Music Assistant API. The two spec wires send the
same messages. On `SPEC_1_0_RC2` the player also obeys the rc2 rules that an rc1 server breaks:
it plays only while the connection declares the `playback` activity, and it closes the
connection on a `group_id` that is not 43 base64url characters or on a `server/hello` outside
its caps. It also obeys three receiver rules of spec 1.0.0-rc3, because an rc2 server already
obeys them as a sender. It closes the connection on a `stream/start` format that is not in its
`supported_formats`. Formats match on codec, channels and sample rate, and on bit depth for PCM
and FLAC. It closes the connection on a FLAC `codec_header` that is not 42 bytes, or whose
STREAMINFO does not agree with the format. For both stream cases, the player emits
`PlayerEvent.Warning` with `WarningCode.StreamFormatRejected`. It closes with `unauthorized` on a `server/activate`
role that is not in its `supported_roles`.
