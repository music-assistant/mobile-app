# Settings Screens

The app has two screens in the settings area. The **Connect** screen connects the app to a server and signs the
user in. The **Settings** screen holds the server info, sign-in, the local player settings and the app settings.
`TopLevelNavRoot` routes between them: `Nav.Connect` while the session is disconnected, the auth failed or the
user logged out; `Nav.Settings` is reached from the home screen once connected. A manual sign-in while the
local Sendspin player is off opens `Nav.Settings(sendspinOnboarding = true)` on top of `Nav.Main`: the settings
back stack starts at `AppSettingsNav.Sendspin`, so the local player switch is visible right away. Turning the
switch on keeps the screen open; saving the settings or the back arrow pops back to Discover. Save stays
enabled during onboarding because turning the switch on applies at once and leaves no draft to save. The
onboarding is offered once for each server (`SettingsRepository.sendspinOnboardingSeen(serverId)`, written on
the first authenticated session of that server); a later manual sign-in on the same server goes straight to
Discover even while the player is off. A saved auto-login and a sign-in with the player already on also go
straight to Discover.

## Files

App paths are under `composeApp/src/commonMain/kotlin/io/music_assistant/client/`; the last two rows are Gradle modules.

| File | Content |
|------|---------|
| `ui/compose/settings/ConnectScreen.kt` | `ConnectScreen`: logo, exit button, `ConnectionMethodTabs` and the other connection form components, Logs section |
| `ui/compose/settings/SettingsNavRoot.kt` | `SettingsNavRoot`: hosts `SettingsNavDisplay` (from `:settings-ui`) with the `AppSettingsNav` back stack and the entry providers |
| `ui/compose/settings/AppSettingsNav.kt` | `AppSettingsNav`: the nested nav keys (`Root`, `Connection`, `Sendspin`, `Car`, `Interface`, `Tap`, `About`, `Logs`) and `rememberBackStack` |
| `ui/compose/settings/SettingsItem.kt` | `SettingsItem`: a menu card with icon, title and subtitle |
| `ui/compose/settings/screens/SettingsMenuScreen.kt` | `SettingsMenuScreen`: the menu, a grid of `SettingsItem` cards on large screens |
| `ui/compose/settings/screens/` | One screen per sub-page (`AboutSettingsScreen`, `CarSettingsScreen`, `ConnectionSettingsScreen`, `InterfaceSettingsScreen`, `LogsSettingsScreen`, `SendspinSettingsScreen`, `TapSettingsScreen`), each wrapping its section in `SettingsScreen` |
| `ui/compose/settings/SettingsViewModel.kt` | Connection, discovery, history, client certificate, Misc settings |
| `ui/compose/settings/LogsViewModel.kt` | Log and crash log sharing |
| `ui/compose/settings/SendspinSettingsViewModel.kt` | Local player settings, with a draft |
| `ui/compose/settings/sections/ConnectionSettingsSection.kt` | `KnownServers`: the current server, the sign-in form and the other servers |
| `ui/compose/settings/sections/KnownServersSection.kt` | `CurrentServerSection` and `KnownServersSection` |
| `ui/compose/settings/sections/ServerCard.kt` | `ServerCard`: one server, its connection menu and its users |
| `ui/compose/settings/sections/LogsSection.kt` | Share logs and crash logs |
| `ui/compose/settings/TapSettingsViewModel.kt` | The click actions of the user, from `UserPreferences` |
| `ui/compose/settings/sections/DiscoveredServersList.kt` | Servers found with mDNS |
| `:settings-ui` module (`settings.ui`) | `SettingsNav`, `SettingsNavDisplay`, `SettingsScreen`, `SettingsSection`/`SettingsSectionTitle` (the title can hold an enable switch) |
| `:ui-utils` module (`ui.utils`) | `DisplayString`, `clearFocusOnScroll`, `PaddingValues.copy` |
| `ui/compose/settings/ClientCertificateRow.kt` | `ClientCertificateSetting` (expect) and `ClientCertificateRow` |
| `ui/compose/auth/AuthenticationPanel.kt` | Provider tabs and login forms |
| `ui/compose/auth/AuthenticationViewModel.kt` | Provider list and login actions |
| `auth/AuthenticationManager.kt` | Login, token, OAuth and logout logic (`AuthCoordinator`) |

## ViewModels

- `SettingsViewModel` gets the service client, the settings repository, the local network permission gate and
  the mDNS browser.
- `LogsViewModel` gets the log sharer and the file sharer. It exposes `hasCrashLog` and `isPreparingShare`,
  and shares or deletes the logs. `LogsSection` injects it with `koinViewModel()`.
- `AuthenticationViewModel` gets the `AuthCoordinator` (`AuthenticationManager`) and the session state flow.
  It loads the provider list again for each new connection. It does not load it while the auth state is
  `Failed`, so the error stays on screen.
- `SendspinSettingsViewModel` gets the settings repository and a check that tells if the local player plays.
  It exposes `enabled`, `draft`, `isSavable`, `isResettable` and `isConfirmationPending`.

## Connect screen

`ConnectScreen` shows while the user is not signed in. From top to bottom:

1. A close (X) button at the top left. It exits the app.
2. The app logo and name.
3. The part that the session state selects:

| Session state | Content |
|---------------|---------|
| `Disconnected` | The local network onboarding card, `KnownServersSection`, `ConnectionMethodTabs`, the connection error |
| `Connecting`, `Reconnecting` | `ConnectingSection` with a Cancel button |
| `Connected` | `ConnectionSettingsSection` (the current server, the sign-in form and the other servers) |

4. `LogsSection`, always.

The known servers come before the connection form, because most connections go to a known server.

### Connection

`ConnectionMethodTabs` has two tabs: "Direct" and "WebRTC" (Remote Access, marked experimental). The tab is the
`preferredConnectionMethod` setting.

#### Direct tab

- `DiscoveredServersList` is above the fields:
  - A Music Assistant server advertises `_mass._tcp`. The TXT record holds the server info of `get_server_info`.
  - `musicAssistantServers` (`discovery/ServerDiscovery.kt`) makes the address from the `base_url` field, with
    the scheme and the base path. If `base_url` is not there, the resolved IPv4 address and port are the fallback.
  - A tap fills the host, port, TLS and base path fields, and connects.
  - The list is empty while no server is found. A network that blocks mDNS gives no rows and no error.
  - The browse runs only while the screen collects `SettingsViewModel.discoveredServers`. It stops 5 s after
    the screen stops (`DISCOVERY_STOP_TIMEOUT_MS`).
  - The browse waits until the local network onboarding card is closed or the app has a connection history.
    On iOS, a browse shows the Local Network prompt.
- Host field. An empty host uses `Defaults.URI`.
- Base path field, for a reverse proxy that serves the server under a sub-path (for example `/ma`).
  `ConnectionInfo.normalizeBasePath` removes the extra slashes. See `ConnectionInfo` for the URL rules.
- TLS checkbox. If the port is empty or has the default of the other mode, the port changes to the default of
  the new mode: 8095 without TLS, 443 with TLS.
- Port field. If the port is 8123, a hint tells the user that 8123 is the Home Assistant port.
- If a first connection fails, `DirectTransport` sends a GET request to the same address, with its base path. If
  the answer is the Home Assistant page (`servesHomeAssistant`), the error is `HomeAssistantAddressException`, and
  the screen tells the user that the address is Home Assistant. The check takes 3 s at most. A retry of a
  session that worked before does no check.
- `ClientCertificateSetting`, shown only when TLS is on. See "Client certificate".
- A preview of the WebSocket URL (`ConnectionInfo.previewWsUrl`).
- Connect button. It shows "Connect as <name>" if a saved sign-in runs for this address
  (`SettingsRepository.savedUserName`). The name is the user that the automatic sign-in uses. After a logout
  the button shows "Connect", because the logout blocks the saved sign-in.

#### WebRTC tab

- Remote ID field, with a QR scanner button. The app converts the ID to uppercase and checks it with
  `RemoteId.isValid`.
- Connect button and history button, as on the Direct tab.
- See `.claude/webrtc-completion-summary.md` for the connection.

#### Automatic retry

The screen retries one time after `Disconnected.Error`. It does not retry for Remote Access.

- If a saved connection exists and the fields match it, the screen connects again with the saved values.
- If no saved connection exists and the error looks like a blocked local network, the screen retries with the
  fields. The first attempt on a new install can fail because of the permission prompt.
- The flag stays set while the screen is open.

#### Client certificate (mTLS)

- `ClientCertificateSetting` is an expect composable. Both platforms use `ClientCertificateRow`, which shows
  the alias with **Choose** and **Clear**.
- Android: **Choose** opens the system KeyChain chooser (`KeyChain.choosePrivateKeyAlias`). The chooser lists the
  certificates that the user installed in Android settings.
- iOS: **Choose** opens the document picker for a `.p12` file. A dialog asks for the file password. The app
  imports the identity into the Keychain. **Clear** also deletes the Keychain identity.
- If a backup brings back the alias without the Keychain item, the iOS row clears the alias.
- The app keeps one certificate (`SettingsRepository.clientCertificateAlias`) for all servers.
- See the HTTP Clients section of `.claude/architecture.md` for the TLS clients.

## Settings screen

`SettingsNavRoot` hosts `SettingsNavDisplay` (from the `:settings-ui` module) with its own back stack
(`AppSettingsNav`). `AppSettingsNav.Root` shows `SettingsMenuScreen`: a grid of `SettingsItem` cards (a single
column below 600 dp, adaptive columns on larger screens) — Connection, Local player, Car (only if the local
player is on), Interface, Tap & play (only with `queues.control`), About, Logs. Tapping a card pushes the matching `AppSettingsNav` entry, whose screen
wraps the section in `SettingsScreen`. With `startAtSendspin` the initial entry is `AppSettingsNav.Sendspin`
instead of `Root`; `onSendspinOnboardingDone` returns to Discover after Save, and the back arrow pops the
settings entry:

- `AppSettingsNav.Connection`: `ConnectionSettingsScreen` with `ConnectionSettingsSection`. See "Known
  servers".
- `AppSettingsNav.Sendspin`: `SendspinSettingsScreen` with `SendspinSettingsSection`.
- `AppSettingsNav.Car`: `CarSettingsScreen`, if the local player is on.
- `AppSettingsNav.Interface`: `InterfaceSettingsScreen` with the theme choice, the accent color picker and `MiscSettingsSection`.
- `AppSettingsNav.Tap`: `TapSettingsScreen` (open or play on a tap, per media type), if the user has
  `queues.control`.
- `AppSettingsNav.About`: `AboutSettingsScreen`: the app description, the app version and a link to the app
  documentation.
- `AppSettingsNav.Logs`: `LogsSettingsScreen` with `LogsSection` with `showTitle = false` (the top bar already
  shows the title).

The top bar title follows the current `AppSettingsNav` entry. The back button and the back gesture pop the inner
back stack; from `AppSettingsNav.Root` they call `onBack`, which pops `Nav.Settings` in `TopLevelNavRoot` and
returns to the home screen.

## Sign-in

While nobody is signed in, `KnownServers` shows `AuthenticationPanel` under the current server card, with the
title "Authentication". The card shows the signed-in user and the Logout button.

- The panel shows one tab for each provider of type `builtin` ("Music Assistant") and `homeassistant`
  ("Home Assistant"). Under the tabs, it shows a "Sign in with {name}" button for each other provider with
  `requires_redirect`, in the order of the server. A method that is not available has no button.
  While the provider list is empty, the panel shows a Retry button.
- `AuthenticationManager.getProviders` loads the list from `auth/signin_methods` if the server schema is
  `SIGN_IN_POLICY_MIN_SCHEMA` (145) or higher, and from `auth/providers` on an older server.
- `auth/signin_methods` also gives the sign-in policy. If `password_enabled` is false, only administrators
  can sign in with a password, and the panel does not show the Music Assistant tab. The tab stays if no other
  method has a button on this connection. An older server has no policy, so the tab always shows.
- While the tab is hidden, "Sign in with a password or token" shows under the sign-in buttons. A tap adds the
  tab to the list (`AuthenticationViewModel.showPasswordForm`), for administrators and for a long-lived token.
  The tab stays when the app loads the list again, for as long as the screen is open.
- The app does not open a method by itself. It ignores `auto_launch_provider_id`.
- The panel shows an `AuthState.Error` message under the form while the error is the current state. A retry,
  a new login attempt or a reconnect replaces the state. A refused browser sign-in stays after a retry and a
  reconnect (`signInRefusal`), because a return to the app reconnects.

### Password and token

- The Music Assistant tab has a user name and a password field.
- "Use a token instead" replaces the password form with a token field. "Use a password instead" goes back.
- The user pastes a long-lived token that the web frontend makes on the profile page. The app trims the token
  and sends it with `auth`.
- The app saves the token of a server under its `server_id` (`SettingsRepository.setTokenForServer`). The next
  connection signs in with it.

### Browser sign-in (Home Assistant and other redirect providers)

1. The user taps "Authorize with Home Assistant" or "Sign in with {name}".
2. The provider page opens. Android uses a Custom Tab (`CustomTabsOAuthHandler`). iOS uses an
   `ASWebAuthenticationSession` (`iosApp/OAuthWebSession.swift`), which shares the cookies of Safari, so iOS
   asks for consent first. The passkey page of the hosted web app opens in a private session without that alert.
3. The browser opens `musicassistant://auth/callback`, and the app gets the deep link.
4. `AuthenticationManager` keeps the grant until the session can use it, then it authorizes.
5. If the app does not use the grant in 20 s (`OAUTH_TOKEN_WAIT_MS = 20_000L`), the panel shows
   "Connection timeout. Please try again."

The callback has two forms:

- Without `state`: the server callback page completed the sign-in. The `code` parameter is the access token.
- With `state`: the app sends the `code` parameter to `auth/exchange` with its PKCE verifier, and the server
  returns the access token. If the sign-in failed, the callback has `error` and `error_description` instead of
  `code`.

The app uses the second form (`AuthenticationManager.appRedirectTarget`) in these cases:

- Direct connection: the server schema is `DIRECT_APP_SIGN_IN_MIN_SCHEMA` (142) or higher.
- Remote Access: the server schema is `SERVER_2_11_SCHEMA` or higher (`supportsAppSignIn`), and
  the server sets `supports_remote_app` for the provider.
- Remote Access with a passkey: the server schema is `REMOTE_PASSKEY_SIGN_IN_MIN_SCHEMA` (149) or higher. Refer
  to "Passkey over Remote Access".

Over Remote Access, the app hides a redirect provider if the browser cannot come back. The browser can come back
if the app uses the second form. For Home Assistant, an External URL of the server is sufficient too.
`AuthenticationManager.getProviders` removes the provider, as the web frontend does.

The app keeps a pending sign-in (`SettingsRepository.pendingSignIn`) in the `secrets` store for each browser
sign-in that it starts: the server, the provider and the start time, and for the second form also the state and
the PKCE verifier. So a sign-in completes after an app restart. It expires after 10 minutes, as on the server.

A callback completes only a pending sign-in of the same form, and it uses the pending sign-in up. The app
ignores an access token without one: it shows no error and does not change the session. The app sends the code
or the token only to the server that the sign-in was started on.

The server accepts a code one time, so the token replaces the code after the exchange. A retry after a reconnect
sends the token, and it does not send the exchange again.

#### Passkey over Remote Access

Over Remote Access, the server lists the method `passkey` with `requires_redirect` false. From schema 149, the
app shows it as a redirect method. `https://app.music-assistant.io/auth/passkey/` asks for the passkey and
returns the answer to the app as `code`, with the Remote ID that the passkey signed as `remote_id`.

- The app opens only that page: the same scheme, host and path, without a port or a query, and the values in the
  fragment. It refuses any other address from `auth/authorization_url`.
- The page needs no cookies, so `AuthenticationManager.startOAuthFlow` opens it with `sharesBrowserSession` false.
  On iOS, it then opens in a private session. Android ignores the value.
- The pending sign-in keeps the Remote ID of the connection (`PendingSignIn.passkeyRemoteId`). Immediately before
  `auth/exchange`, the callback must have exactly one `remote_id`, and the callback, the pending sign-in and the
  WebRTC connection must have the same Remote ID. Otherwise the app refuses the sign-in.
- On a direct connection, the page of the server asks for the passkey, and these rules do not apply.

#### Refused sign-in

`signInErrorText` (`auth/SignInErrors.kt`) gives the reason of a refused sign-in. It has the texts of the web
frontend (`login.sign_in_errors`) for the `translation_key` of `auth/authorization_url` and `auth/exchange`,
and for the `error` of the callback. For an unknown key, the app shows the reason that the server sends. The
app shows the reason of a callback with a `state` only for its own pending sign-in. If a refusal comes while the
launch screen shows, `TopLevelNavRoot` closes the launch screen and opens the Connect screen, which shows the
reason.

### Logout

1. The user taps Logout. `AuthenticationViewModel.logout` calls `AuthenticationManager.logout`.
2. The manager sets the stored block `SettingsRepository.autoLoginBlocked` and calls `ServiceClient.logout`.
   The block is a setting, so a restart does not sign the user in again.
3. The client sets `AuthProcessState.LoggedOut` and removes the user. It does not send `auth/logout`,
   because the server deletes the token with it. The token stays, and the user stays in the Known servers
   list.
4. `TopLevelNavRoot` routes back to the Connect screen, which shows the login form and the Known servers
   list. A tap on a known user lifts the block and signs in again. Any other sign-in lifts it only
   when it completes, so a refused sign-in keeps it.

The app does not disconnect on logout. The session stays connected, so the login form can sign in as another
user at once.

### Disconnect

`SettingsViewModel.disconnect` cancels a connection attempt and calls `ServiceClient.disconnectByUser`. The
token stays in the settings, so the next connection signs in with it.

## Known servers

`ConnectionSettingsSection` and the Connect screen show the servers that the app signed in to, with
`KnownServers`. `SettingsViewModel.knownServers` makes the list with `knownServers` (`settings/KnownServer.kt`)
from three settings flows: the connection history, the known users and the token revision. So a token that
the server refuses changes the row at once. A section shows nothing while its list is empty.

While a session is connected, the screen has three parts:

1. "Current server" (`CurrentServerSection`). `currentServer` makes its card from the session and the list. The
   route of the session and the signed-in user go first if the list does not have them yet. Before the first
   sign-in the server is not in the list, so the card comes from the session only.
2. "Authentication", the sign-in form, while nobody is signed in.
3. "Other servers" (`KnownServersSection`), the other known servers, most recently used first.

While the session is disconnected, the Connect screen shows all servers under "Known servers".

Each server has one `ServerCard`:

- The title is the server name, or the address if the server sends no name. The current server shows its
  version and a "Connected" badge. Another server shows the time of its last use, like "2 hours ago"
  (`RelativeTime`, `utils/`), and a ⋮ menu with "Forget server".
- The connection. The current card shows the route of the session as a line with the route type
  ("Direct" or "WebRTC") and the address. The line is not a tap target. The line has no address if the
  title already shows it. Another server with one route shows the same line. Another server with more
  routes shows an exposed dropdown menu with the label "Connection". Each entry shows the type icon, the
  type and the address. The selected route is the route of the next tap.
- One row for each user that signed in: an avatar with the initial, the display name, the role, the time of
  the last sign-in, and "Sign-in needed" if the server refused the token. A row is a tap target with a
  chevron. The ⋮ menu of a row forgets the user and its token.
- The signed-in user shows a "Signed in" badge instead of the time. Its row is not a tap target and has no
  ⋮ menu. A tap on another user of the current card switches to that user over the route of the session.
- The current card lists the other routes of the server after the users, under "Other connections". Each
  route is a tap target with the type icon, the type, the address and a chevron.
  `SettingsViewModel.switchRoute` reconnects over the route as the signed-in user. While nobody is signed
  in, it calls `ServerSwitcher.switchRoute`, which does not change the logout block, so the login form
  shows again after a logout.
- A server from a version before user rows has no users. Its card shows a "Connect" row, which signs in with
  the saved token of the server.
- The current card has Logout and Disconnect buttons. Logout calls `AuthenticationManager.logout`, which
  blocks the next automatic sign-in. Disconnect calls `ServiceClient.disconnectByUser`.
- "Forget server" asks for a confirmation, then it forgets the server: its addresses, its users and their
  tokens. The current server has no ⋮ menu, and the signed-in user cannot be forgotten, because each
  `Authenticated` emission saves the server, its user and its token again.

A tap calls `SettingsViewModel.connectTo`, which gives the route and the user to `ServerSwitcher`
(`connection/`). The switcher makes the user the most recent one of the server, lifts the logout block,
ends the session if it is not disconnected, fills the connection settings with the route, and connects. The
saved sign-in then runs as on every connection. For a user without a token, the switcher sets the logout
block instead, so the login form shows and the saved sign-in of another user does not run in their place.
The client's retry of an automatic login that got no reply reads the same saved sign-in
(`KtorServiceClient.savedTokenForState`). While the switch runs, `TopLevelNavRoot` shows
`ServerSwitchDialog`, a progress dialog with a Cancel button, over the screens. The dialog closes when the
session is signed in, when the login form shows, or when the connection fails, and the Connect screen then
shows the error under the fields of the route. A switch waits 30 s at most.

The app does not send `auth/logout` for a forgotten user, because that command revokes only the token of
the current session. A login token of the server expires after 30 days without use.

### Storage

- The `secrets` store (`provideSecretSettings`) is the iOS Keychain, service `AppSecrets`, with
  `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`: a reconnect with the screen locked can read it, and a
  backup or a device transfer does not carry it. On Android it is `EncryptedSettings` over the preferences
  file `AppVault.xml`: each value is sealed with AES-GCM under a key of the Android Keystore
  (`KeystoreSecretCipher`), and the backup rules exclude the file. A value that another key sealed, or that
  changed, fails its tag check and reads as absent, so a restored vault is empty and the user signs in
  again. The vault opens every value once when it starts, and the reads come from that cache, so a read
  never calls the Keystore. Another Keystore failure at that point is not a missing value: the cipher tries
  once more and then throws. If the Keystore refuses the key or cannot open the vault, the run uses the
  plain file `AppSecrets.xml`, and the next start moves what it wrote. The cipher never replaces a stored
  key, because a new key makes every other sealed value unreadable. A write that the Keystore refuses is
  dropped and logged, and the store keeps its old value, so a Keystore failure never reaches a caller. The
  keys of the store stay plain, so a key must not hold a secret.
  `moveSecrets` (`settings/SecretsMove.kt`) moves the secrets of the
  plain store into the new store on each start: it knows the type of each key, and the plain value replaces
  the value of the new store. After the first move, a plain value comes only from a run whose Keystore
  failed or from an older version, so it is the newer value. Such a run starts from an empty plain store, so
  its connection history and its known users hold only what it added. The move merges these two lists: the
  plain entries first, then the entries of the new store that the plain list does not have. A list that
  does not decode is replaced. A run whose Keystore failed cannot delete an entry of the vault, so an entry
  that such a run forgot comes back. The move reads each value back, and it leaves a key that it cannot
  read or that the new store dropped. Add every new secret key to its key sets.
  The Robolectric suite replaces the store with a plain test file, because Robolectric has no Keystore.
  `KeychainSettings` adds the accessibility attribute to every Keychain query. A launch on the simulator
  (iOS 18.6) checked that the queries and the move work; the bare iOS test runner has no Keychain.
- `SettingsRepository.getToken` and `setToken` keep one token for each server and user, under
  `token_<server_id>_<user_id>` in the `secrets` store. `savedLogin(serverId)` gives the sign-in that an
  automatic login tries: the most recent user with a token, or the token under `token_<server_id>` that a
  version before user rows saved. The first sign-in with such a token moves it under the user.
- `knownUsers` keeps the users of each server under `known_users` in the `secrets` store (`KnownUser`:
  id, user name, display name, role, time of the last sign-in). `rememberUser` writes a row on each
  authenticated session. The `connection_history` entries carry the time of the last sign-in too.
- `AuthenticationManager` keeps the automatic sign-in that it tried (`attemptedLogin`). A refused automatic
  login clears that token only. A refused manual login clears no token. Every failure ends the attempt,
  and a manual or OAuth sign-in ends it too. The retry of an attempt that got no reply names it again.
- `auto_login_blocked` (general store) is the logout block. A logout and a tap on a known user without a
  token set it. A completed sign-in and a tap on a known user with a token clear it.
  `willAutoLoginOnLaunch` is false while it is set.
- The selected player is a setting for each server (`getLastSelectedPlayerId`), because a player id is
  unique on its server only.

## Local player

`SendspinSettingsSection` controls the built-in Sendspin player. Like the other sections it is a `SettingsSection`
whose `SettingsSectionTitle` holds the switch.

- The switch in the title turns the local player on or off (`sendspinEnabled`). It applies at once.
- `LocalOnlyAwaySection`: "Only this device when away" (`localOnlyAwayServers`), with its own `LocalOnlyAwayViewModel`.
  It applies at once. The user can turn it on anywhere. A warning shows while the network does not show the server. See `architecture.md`.
- `DeviceNameSection`: the player name. The clear button restores "My Phone".
- `CodecPreferenceSection`: Opus, FLAC or PCM.
- `HiResAudioSection`: 24-bit audio. It is off where `supportsHiResAudio` is false, and for Opus.
- `AudiophileModeSection`: audiophile mode (`SendspinPlayerSettings.sampleRates`, `SampleRateRange.HIGH`).
  It is off for Opus, and it does not depend on 24-bit audio. Turning it on shows a dialog first: the mode
  helps only with a USB DAC or another output above 48 kHz, and the data and the buffer grow up to 4 times.
- "Advanced Configuration" opens:
  - `CustomConnectionSection` with `ConnectionFieldsSection`: a custom Sendspin server (`ws://` or `wss://`,
    host, port 8095 by default, path `/sendspin` by default), and "Sign in through Music Assistant".
    It applies to a direct session only.
  - `BufferSizeSection`: 5 s to 30 s in steps of 5 s, 10 s by default, with a size estimate for the codec.
  - `ServerVolumeSection`: "Volume control from the server", off by default, shown only where
    `supportsServerVolume` is true (Android). See `.claude/volume-control.md`.
- `ActionButtonsSection`: "Reset to defaults" and "Save changes".

The edits stay in the draft until Save or Reset. A change restarts a running player. So if the player plays,
Save and Reset show the "Interrupting playback" dialog first. Cancel keeps the draft.

The ViewModel only writes the settings. `LocalPlayerAdapter` owns the player and makes its config from the
settings and the endpoint. `LocalPlayerEndpoints` makes the endpoint from the MA session. A direct session needs
a token, so the player connects only after sign-in. See the Sendspin section of `.claude/architecture.md`.

## Car

`CarSettingsScreen` shows only while the local player is on. It has the car tabs, the car
item actions and, with `canConfigurePlayers`, the car DSP actions.

## Interface

`InterfaceSettingsScreen` holds the theme choice and the accent color picker:

- The theme choice is a segmented button: System, Light or Dark (`ThemeSetting`, key `theme`). See the Theme item of
  `.claude/architecture.md`.
- One swatch for each `AccentColor` that the platform can give, in the primary color of that accent in the
  current theme. The line under the swatches names the current choice.
- `ThemeViewModel.accentColor` and `setAccentColor` read and write the setting (key `accent_color`).
- See the Accent color item of `.claude/architecture.md`.

## Misc

`MiscSettingsSection` holds:

- "Allow landscape on all devices".
- "Volume buttons control the selected player", only where `supportsVolumeKeyRouting` is true (Android). See
  `.claude/volume-control.md`.

## Tap

`TapSettingsScreen` sets what a tap on a list item does, for each `ClickActionPreference` (artist, album,
playlist, genre, track, radio station, podcast episode): "Open it" or "Play it", as a segmented button under the
label. It shows the current choice, or the default of the type. `TapSettingsViewModel` reads
`UserPreferences.clickActions` and writes with `UserPreferences.setClickAction`, so the choice is a server
preference of the user that the web app shares. Each row has the preference key as its test tag. See the
Tap & play item of `.claude/architecture.md`.

## Logs

`LogsSection` is its own section on both the Connect screen and the Settings screen. It gets a `LogsViewModel`
with `koinViewModel()` and collects `hasCrashLog` and `isPreparingShare` from it:

- "Share logs". If a crash log exists, "Share crash logs" and a delete button.
