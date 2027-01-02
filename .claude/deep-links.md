# Deep Links, App Links and Universal Links

This document is the developer reference for the links that open the app. The URL contract for users is in
`docs/app-documentation/deep-links.md`. Update both documents when the contract changes.

## Link Types

| Link | Handler | Purpose |
|---|---|---|
| `musicassistant://auth/callback?code=…&state=…` or `?error=…&error_description=…&state=…` | `AuthManager.handleOAuthCallbackUrl` | OAuth sign-in callback, for a sign-in that the app started. Without `state`, `code` is the access token. A passkey sign-in over Remote Access also has `remote_id`. Refer to `.claude/settings-screen.md`. |
| `musicassistant://app/<route>` | `DeepLinkBus.handle` | Page and play links (custom scheme). |
| `https://www.music-assistant.io/app/<route>` | `DeepLinkBus.handle` | Page and play links (Android App Link, iOS Universal Link). |
| Google App Actions `actions.intent.PLAY_MEDIA` | `VoicePlayDispatchActivity` | Voice playback on Android. Refer to `docs/ANDROID-AUTO.md`, section 4. |
| iOS App Intents (Shortcuts, Siri, Automations) | `AppIntentsHelper` | Play, transport commands and page links on iOS. Refer to [App Intents](#app-intents). |

## Flow

1. The platform gives the URL to one entry point:
   - Android: `MainActivity.handleIncomingUri` (`androidApp/`), for a new intent and a cold start.
   - iOS: `handleIncomingURL` (`iosApp/iosApp/iOSApp.swift`). `.onOpenURL` gets the custom scheme.
     `.onContinueUserActivity(NSUserActivityTypeBrowsingWeb)` gets a Universal Link. Before `KmpState.isReady`,
     the URL waits in `PendingURL`.
2. The entry point gives the URL to `handleOAuthCallbackUrl` first. If that function does not take the URL, the
   entry point gives it to `DeepLinkBus.handle`. On Android, the log shows an incoming link without its query
   and fragment.
3. `DeepLinkBus` (`composeApp/.../api/DeepLinkBus.kt`) parses the URL into a `DeepLinkDestination`. It ignores a
   URL that it does not know. It does not check the host, because the OS filters the domain.
4. `MainNavRoot` applies the destination only while the session is `Authenticated`. Then it calls
   `DeepLinkBus.consume`.

`DeepLinkBus` keeps the last destination in a `StateFlow`, not in a one-shot channel. During a cold start,
`MainNavigationRoot` is composed, removed and composed again while the session state resolves. A channel gives
the link to the first instance, and that instance is removed. The retained value survives, and the instance that
stays on screen applies it once.

## Routes

| Route | `DeepLinkDestination` | Action in `MainNavRoot` |
|---|---|---|
| none, `home` | `Home` | Collapses the players pager, selects back stack 0 (`MainNav.Landing`) and resets it. |
| `library` | `Library(null)` | Selects and resets back stack 0, collapses the players pager, and opens the drawer. The wide layout has no drawer, because its rail shows the sidebar. |
| `library/<category>` | `Library(mediaType)` | Collapses the players pager, selects and resets back stack 0, and pushes `MainNav.LibraryList(mediaType)`. It does not open the drawer. |
| `search` | `Search` | Collapses the players pager, selects back stack 1 (`MainNav.Search`) and resets it. |
| `players` | `Players` | Expands the players pager. |
| `play?uri=[&player=][&option=]` | `Play` | `HomeScreenViewModel.playDeepLink`. Does not expand the pager. |
| `room-correction?session_id=` or `?player_id=` | `RoomCorrection` | Opens the link page on top of the main page. Refer to [Room Correction Links](#room-correction-links). |

`MainNavRoot` has two back stacks only, `Landing` and `Search`. The library has no page of its own, because the
sidebar holds the library categories. `MainNavRoot` gives its `DrawerState` to `AdaptiveNavigationBarLayout`.

Each page route takes an optional `player`. `HomeScreenViewModel.selectDeepLinkPlayer` selects that player. A
link without `player` keeps the selected player, and it cancels the lookup of an earlier link.

`LIBRARY_ROUTES` in `DeepLinkBus` maps the category names. It is an explicit table, so a change to a UI enum does
not change a public URL. A known route with an invalid argument (an unknown category, a play link without a media
URI, an unknown `option`) is ignored, and the app does not go to a different page.

## Room Correction Links

The web app shows a QR code with a `musicassistant://app/room-correction` link. `DeepLinkBus` parses the
`room-correction` route into `DeepLinkDestination.RoomCorrection`, which holds a
`RoomCorrectionLink.Session` or a `RoomCorrectionLink.Player` of the `:room-correction` module.
`session_id` wins over `player_id`, and a link with neither is ignored.

- `MainNavRoot` hands the link to `TopLevelNavRoot`, which pushes `Nav.RoomCorrection` with a
  `RoomCorrectionDestination.Link`. Room correction needs the full window, so its page is a top level destination and
  not a `MainNav` entry.
- `RoomCorrectionLinkScreen` shows what the link opens. `RoomCorrectionLinkViewModel` checks the schema, the
  connection, the user's scopes (`auth/scopes`) and the player or session. It waits for the player list without a
  timeout and tells the user when loading is slow.
- The confirm step replaces the link entry with a `RoomCorrectionDestination.Player`, whose `opening` opens the setup
  or joins the session. A session that needs no microphone (a result, or a measurement that computes its result)
  opens the player's page at once, which offers it to continue.
- While a room correction page or the link screen is on top, `MainNavRoot` is not composed. Those screens take the
  room correction links themselves with `FollowRoomCorrectionLinks`, and ask first when the link would stop a
  running measurement. The other links wait until the room correction page closes.

## Player Lookup

- `findByIdOrName` uses the selectable players only. It compares without case, and an id match wins over a name
  match.
- `findPlayTarget` also takes `local` (`DeepLinkBus.LOCAL_PLAYER`) for the built-in player, and null for the
  selected player. The play link and the page links (`selectDeepLinkPlayer`) both use it.
- The lookup waits up to `PlayLinkRunner.PLAYER_TIMEOUT` (10 s) for the player list. A failed link goes to
  `deepLinkPlayerFailures`, and `MainNavRoot` shows a toast: `deep_link_player_not_selected` for a page link,
  and `deep_link_no_player_selected` or `deep_link_player_not_found` for a play link.
- `PlayLinkRunner` (`data/play/`) holds the lookup and the play step. The deep links and the App Intents use it.
  `PlayerData.linkId` is the reverse of the lookup: "Copy play link" and the App Intents name a player with it.
- A play request goes through `PlayDispatcher`, like every other `play_media`.

## App Intents

The iOS App Intents are in `iosApp/iosApp/AppIntents/`. The user reference is `docs/app-documentation/shortcuts.md`.

| Intent | Kotlin entry | Action |
|---|---|---|
| `PlayMediaIntent` | `AppIntentsHelper.play` | Parses the media value with `DeepLinkBus.parse`, then runs `PlayLinkRunner.play`. |
| `ControlPlaybackIntent` | `AppIntentsHelper.control` | Finds the player with `PlayLinkRunner.awaitTarget`, then calls `MainDataSource.playerAction`. |
| `OpenPageIntent` | `KmpHelper.handleDeepLink` | Opens the app and sends `musicassistant://app/<page>[?player=<id>]` to `DeepLinkBus`. |

- `PlayerEntity` holds the player id, or `local` for the built-in player. `PlayerQuery.suggestedEntities` waits
  for the session. `entities(for:)` does not wait, so it keeps an unknown id as the name.
- Before the lookup, `AppIntentsHelper` calls `ServiceClient.requestCommandRecovery` and waits up to 10 s for
  `isReadyForCommands`, because the app can be in the background or not started. A stale player list stays
  listed, so the lookup alone does not show that the server is reachable.
- `IntentOutcome` gives the failure: not connected, no selected player, player not found, invalid media, or a command that the server rejected. Control Playback waits for the answer of the server for a server player (`sendRemotePlayerAction`). The local player queues the command, like its buttons.
  `AppIntentsBridge.check` turns it into the error that Shortcuts shows.

To add an intent, add the Swift type in `AppIntents/`, add the Kotlin entry to `AppIntentsHelper`, and add the
file to the `iosApp` target in `project.pbxproj`.

## Copy Play Link

`DeepLinkBus.playLink` makes the shareable `https` link. `copyPlayLinkMenuOption` (`CopyPlayLinkMenu.kt`) puts it on
the clipboard. The item page menu gives a link without a player. The expanded player menu (`PlayersPager`) gives
the current item and the player id, or `local` for the built-in player.

## Domain Association

The app claims `https://www.music-assistant.io/app` and `/app/*` only.

- Android: the `autoVerify` intent filter in `androidApp/src/main/AndroidManifest.xml`. The path scope keeps the
  rest of the site in the browser. `assetlinks.json` cannot set paths.
- iOS: `applinks:www.music-assistant.io` in `CarPlay.entitlements` and `NoCarPlay.entitlements`. The
  `apple-app-site-association` file limits the paths to `/app/*`.
- The staging copies of the two association files are in `.well-known/`. Refer to `.well-known/README.md` for the
  hosting rules.

Do not add the apex domain `music-assistant.io`. The apex redirects to `www`, and Android and iOS do not follow a
redirect when they get the association file. Before Android 12, one host that fails makes all hosts of the
intent filter fail.

## Add a Route

1. Add a `DeepLinkDestination` subtype and its parse branch in `DeepLinkBus.handle`.
2. Add the action in the `when` block of `MainNavRoot`.
3. Add test cases to `DeepLinkBusTest`.
4. Update the comment on the `musicassistant://app` intent filter in the manifest.
5. Update this document and `docs/app-documentation/deep-links.md`.

## Test

Do these steps on a device that is signed in to a server.

```bash
adb shell am start -a android.intent.action.VIEW -d "musicassistant://app/library/albums"
```

```bash
xcrun simctl openurl booted "musicassistant://app/library/albums"
```

To check the Android App Link verification:

```bash
adb shell pm get-app-links io.music_assistant.client
```

The unit tests are `DeepLinkBusTest`, `FindPlayTargetTest` and `FindByIdOrNameTest` in `composeApp/src/commonTest`.
