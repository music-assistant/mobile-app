# iOS Audio Pipeline

The built-in Sendspin player on iOS writes encoded audio to a native `AudioQueue` player in Swift. Swift
decodes FLAC and Opus. The MPV player was removed.

For the player module and the Sendspin rules, see the Sendspin section of `.claude/architecture.md`.

## Chain

```
sendspin-kmp scheduler (jitter buffer, timing, drift)
  → PassThroughDecoder (IosDecoderFactory): the encoded bytes pass through
  → AudioQueueSink (composeApp iosMain, player/local/)
  → PlatformAudioPlayer (Kotlin interface), PlatformPlayerProvider.player
  → NativeAudioController.swift: decoder, PCM queue, AudioQueue
  → AudioDecoders.swift: FLACLibDecoder, OpusLibDecoder, PCMPassthroughDecoder
```

## Kotlin side

- `IosModule` binds `AudioQueueSink` and `IosDecoderFactory` for the Sendspin player.
- `IosDecoderFactory` supports every codec. `PassThroughDecoder` returns its input and reports the bit depth
  of the stream.
- `AudioQueueSink.open` calls `prepareStream` with the codec, the sample rate, the channels, the bit depth and
  the codec header (Base64). If the native player reports an error, the sink emits `SinkEvent.Died`.
- `write` copies the bytes into one `NSData` with `usePinned` and calls `writeRawPcmNSData`.
- The sink gives no position and no latency. So iOS sync is open loop, and the manual delay setting is the
  only correction.
- `pause`, `resume`, `flush` and `close` call `pauseSink`, `resumeSink`, `flush` and `stopRawPcmStream`.
- `iOSApp.swift` makes one `NativeAudioController` and sets it as `PlatformPlayerProvider.player` before
  the Kotlin graph starts.

## NativeAudioController

- `prepareStream` stops the old queue, clears the PCM queue and makes the decoder with
  `AudioDecoderFactory.create`. A codec header (FLAC STREAMINFO) goes to the decoder first.
- The first packet starts the `AudioQueue` and calls `NowPlayingCoordinator.activatePlayback`.
- Each packet is decoded, cut into whole frames of at most 64 KiB (`PCMChunker`) and added to the PCM queue
  under an `NSLock`.
- The `AudioQueue` has 5 buffers of 64 KiB (`kNumberOfBuffers`, `kBufferSize`). The callback fills a buffer
  from the PCM queue, or with silence if the queue is empty.
- A buffer gets as many packets as fit in 100 ms (`kBufferMillis`, `PCMChunker.take`), and at least one. So the
  5 buffers hold about 500 ms for Opus (20 ms packets) and for FLAC (packets of about 100 ms). A buffer is not
  filled to its 64 KiB: that audio must stay in the PCM queue, because an empty PCM queue gives silence.
- `shouldPlay` is the write gate. While it is false (pause, interruption, route loss), the controller drops
  incoming packets, so a late packet cannot start the queue again.
- `pauseSink` tears the queue down instead of `AudioQueuePause`, because a paused queue plays its old buffers
  again on resume. The next packet builds a new queue.
- Sample rate: without a preferred rate, iOS keeps the route at its own rate, usually 48 kHz, and resamples a
  stream above it. Only audiophile mode gets a stream above 48 kHz. So `startAudioQueue` sets
  `setPreferredSampleRate` to the stream rate only if the rate is above 48 kHz. After the first such stream,
  it sets the rate for every stream (`followsStreamRate`), so a later 44.1 kHz or 48 kHz stream does not stay
  at the high rate. iOS clamps the request to the rates of the route. A USB DAC can follow it. The built-in
  speaker and Bluetooth stay at their rate. The log line gives the preferred rate and the hardware rate.
- At 192 kHz, a 64 KiB buffer holds about 42 ms of 32-bit stereo audio, so the 5 buffers hold about 210 ms.

## Bit depth

| Codec | Decoder output | AudioQueue format |
|-------|----------------|-------------------|
| FLAC (`libFLAC`) | Int32, shifted to full range | 32-bit signed integer |
| PCM 24-bit | Int32, unpacked from 3 bytes and shifted left by 8 | 32-bit signed integer |
| PCM 16-bit | Unchanged | 16-bit signed integer |
| Opus (`swift-opus`) | Int16, interleaved | 16-bit signed integer |

- `startAudioQueue` selects 32-bit if the codec is FLAC or the bit depth is 24.
- `PCMPassthroughDecoder` accepts 16-bit and 24-bit only. Another depth throws an error.
- `supportsHiResAudio` is true on iOS (`utils/HiResAudio.kt`), because the player widens 24-bit audio to 32-bit.
- `OpusLibDecoder` expects one complete Opus packet in each call.
- `FLACLibDecoder` resets its input buffer if it gets larger than 1 MiB.

## Audio session and Now Playing

- `NowPlayingCoordinator.swift` owns `MPNowPlayingInfoCenter` and `MPRemoteCommandCenter`. It renders the
  Kotlin Now Playing channels (track, transport, modes) from `KmpHelper`.
- It sets the `.playback` category at start, with no mix option, so the app can be the Now Playing app.
  `activatePlayback` activates the session when playback starts.
- A Control Center or CarPlay command goes to the handler of the open sink with source `remote`, and
  `AudioQueueSink` gives it to `LocalPlayerAdapter.onRemoteCommand`. After `close`, the handler is null and
  the command is dropped.

## Interruptions and route changes

`NativeAudioController` observes `AVAudioSession.interruptionNotification` and `routeChangeNotification`.

- Interruption `.began`: if the queue plays, the controller sends `pause` with source `interruption`.
  `AudioQueueSink` makes it `SinkEvent.FocusLost`.
- Interruption `.ended`: if the controller paused for the interruption, it sends `play`
  (`SinkEvent.FocusRegained`) only if all of these are true: iOS set `.shouldResume`,
  `secondaryAudioShouldBeSilencedHint` is false, and `activatePlayback` activates the session. Otherwise
  the controller stays paused, and the user starts playback again. iOS omits `.shouldResume` if another
  app became the Now Playing app, or if Automatic Switching moved the headphones to another device. That
  handoff can show as a short interruption with no route change event. The activation runs before the
  `play`, so a refusal (`!int` from the background) starts no server stream.
- Route change `.oldDeviceUnavailable` (headphones, Bluetooth, CarPlay): the controller stops the queue, clears
  the PCM queue and sends `pause` with source `route_loss`. iOS sends no matching end event, so the user
  starts playback again.

## Files

| File | Purpose |
|------|---------|
| `composeApp/src/iosMain/.../player/local/AudioQueueSink.kt` | `AudioSink` over the native player, `IosDecoderFactory`, `PassThroughDecoder` |
| `composeApp/src/iosMain/.../player/PlatformAudioPlayer.kt` | `PlatformAudioPlayer`, `RemoteCommandHandler`, `PlatformPlayerProvider` |
| `composeApp/src/iosMain/.../di/IosModule.kt` | Koin bindings of the sink and the decoder factory |
| `iosApp/NativeAudioController.swift` | AudioQueue, PCM queue, interruption and route observers |
| `iosApp/AudioDecoders.swift` | `AudioDecoderFactory`, `FLACLibDecoder`, `OpusLibDecoder`, `PCMPassthroughDecoder` |
| `iosApp/PCMChunker.swift` | Cuts PCM into whole frames that fit one AudioQueue buffer, joins short packets for one buffer |
| `iosApp/NowPlayingCoordinator.swift` | Audio session category and activation, Now Playing info, remote commands |
| `iosApp/NowPlayingInfoStore.swift` | The one writer of `nowPlayingInfo` |
| `iosApp/iosApp/iOSApp.swift` | Makes the controller and registers it with `PlatformPlayerProvider` |
