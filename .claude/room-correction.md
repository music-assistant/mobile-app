# Room Correction

A player can have saved room corrections on the server. One of them plays, or room correction is off. The
feature is in the `:room-correction` module.

## Module

- The commands, the events and the data classes are in `:client`, in `Request.RoomCorrection` and
  `data/model/server/roomcorrection/`. The pages, the view models and the texts are in `:room-correction`.
- The module knows the server only through `ServiceClient`. It does not know `composeApp`. For everything
  else it has ports, and the app binds their implementations in `SharedModule.kt`:

| Port | App implementation | Use |
|---|---|---|
| `RoomCorrectionPlayers` | `AppRoomCorrectionPlayers` | Name and group state of the listed players |
| `RoomCorrectionLinks` | `AppRoomCorrectionLinks` | The room correction links that arrive while the app runs |
| `CaptureSocket` | `AppCaptureSocket` | WebSocket that takes the microphone, on the client of the announcements |

- The public API is `roomCorrectionModule` (Koin), the ports, `RoomCorrection`, `RoomCorrectionDestination`,
  `roomCorrectionMenuEntry` and `FieldLabel`, which the player controls of the app use on the result page. All other
  declarations are `internal`.
- `RoomCorrection` is a page of the top level back stack (`Nav.RoomCorrection`). Its `RoomCorrectionDestination` is a
  player or a link. Each opening is an entry of its own, and its view models live with that entry.

## Older servers

`supportsRoomCorrection` (`:client`) is the only gate. The menu entry shows from schema
`ROOM_CORRECTION_MIN_SCHEMA` on, and only for a user with `config.players.write`. The app sends no
`room_correction/` command to an older server.

A server with that schema can still be without the commands. It answers with an "invalid command" error, and
`commandError` maps this to `CommandError.UNSUPPORTED`. The menu entry and the page then tell the user to
update the server. A link on an older server tells the same before it sends a command. For the links, see
`deep-links.md`.

## Saved Corrections

- `RoomCorrectionProfilesViewModel` loads the list (`room_correction/profiles/list`) and the setting
  (`room_correction/get`). It loads and follows the server only while the page or the open player menu
  collects its state.
- The setting can name a different player as the owner of the profiles. So follow the events of the player and
  of the owner.
- `State.loaded` is false until the list and the setting load. Until then, the menu entry and the page show no
  profile and not "Off", because a correction can be active.
- The answer of `room_correction/set` can be older than an event that arrives before it. The event wins.

## Measurement

A measurement is a session on the server (`room_correction/session/*`). `RoomCorrectionViewModel` shows it and
sends the commands.

- The state comes from the `room_correction_session_updated` events, and from `session/get` after a reconnect.
  Do not use the answer of a command, because it can be older than an event. The exception is the answer of
  `session/design`, which holds the new design (`ResultPreview`).
- The view model follows the events before it sends `session/start`. An update that arrives before the answer
  waits until the answer gives the session id.
- `pageOf` maps the session to a `Page`. A state that the app does not know gives the "update the app" page.
- The page looks up the measurement or the unsaved result that is still open on the server
  (`session/list`), and offers to continue it or to stop it. Nothing resumes without a tap.
- Measuring needs a direct connection, because the remote connection cannot carry the microphone. An
  open measurement continues on a remote connection only once the server computes its result.
- The advanced settings of the setup, such as mono, count for the next measurement only. The start resets them.
  The page offers "Keep the recordings" only from `KEEP_RECORDINGS_MIN_SCHEMA` on, because an older server
  ignores the choice.
- The user holds the phone upside down, because its measuring microphone is at the bottom. `TurnableContent`
  turns the steps with the phone, and `Modifier.turnedOver` turns the dialogs.
- When the user leaves the page, the measurement ends. An unsaved result stays on the server, but unsaved
  changes of a saved correction are discarded. The server answers the commands of leaving after the page clears its
  view models. So the view model runs its work in a scope of its own, which ends after the answers.

## Result

- `ResultPreview` plays the result with its correction or without it (`session/preview`). It sends one preview at
  a time, and a newer choice replaces one that waits. Until the server answers its own previews, it ignores the
  older ones that the events report.
- When the user leaves a result, its preview ends. A phone that joined through a link ends it only if it chose a
  preview itself, because the other device can still listen. When the user continues a result, the selected version
  plays again, but not on a grouped player.
- The `virtual_bass` design option is a switch of the sound card, not an advanced setting. It shows only while the result
  offers the option, does not count as an advanced change, and `resetAdvanced` leaves it alone.
- The music and the volume on the result page come from the app, through the `playerControls` slot of
  `RoomCorrection` (`RoomCorrectionPlayerControls`).

## Capture

`RoomCorrectionCapture` is the only owner of the microphone. The view model opens it only for a page that records
(`Page.microphone`) and only while the app is in front (`State.recordingFor`). One capture closes fully before
the next one starts. When the app comes back to the front, the microphone opens only after `session/get` shows that
no other phone records. If the server does not tell, the microphone stays closed until the user reconnects it.

`runCapture` (`CaptureSession.kt`) streams the microphone to the `/room_correction/capture` socket of the server
over a `CaptureLink`. It sends the token, a hello, and then 24-bit PCM with the timestamps of the recorder. The
audio starts at the `ready` message, because the server starts its timeline there. A close with code 1000 and no
reason after `ready` means that a different phone took the recording over.

The microphone is the `MeasurementMicrophone` Koin binding of the platform, with all voice processing off. A
change of the input during a recording ends the capture (`mic_route_changed`), because the server measures one
microphone only.

A calibrated microphone, connected to the phone, gets a step of its own (`Page.CALIBRATION`). Its calibration files
are stored on the server (`room_correction/calibration/*`), and the session uses one through
`session/set_calibration`. While a session has one, each recording refuses the microphone of the phone
(`Recording.calibrated`), and waits a moment when Android does not know its input yet. The calibration step keeps a refused recording open until a microphone is connected.
