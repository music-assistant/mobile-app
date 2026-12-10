# Known Servers: Design Proposal

Status: implemented. Section 2 is the proposal, and section 5 lists where the build differs from
it. The reference of the shipped behaviour is the "Known servers" section of `settings-screen.md`.
Written to ASD-STE100 rules.

Issue: [music-assistant/mobile-app#1493](https://github.com/music-assistant/mobile-app/issues/1493).
The reporter has one server in each of two homes. They want to control both from one phone
without a sign-out and a sign-in.

## 1. What the app has today

### Storage

- `SettingsRepository` keeps one token for each server under `token_<server_id>` in the
  `secrets` store (`getTokenForServer`, `setTokenForServer`). One server has one token.
- The `secrets` store is a plain preferences file. On Android it is `AppSecrets.xml`, and the
  backup rules exclude it. On iOS it is the `NSUserDefaults` suite `AppSecrets`, and an iCloud
  backup includes it. The comment in `provideSettings.ios.kt` names the Keychain as the fix.
- `ConnectionHistoryEntry` holds one address and one server id. Ten entries at most. The same
  server over a local address and over Remote Access is two entries.
- `AuthenticationManager` signs in with the token of the `server_id` that the server reports.
  It writes the token and the history entry only after the session is authenticated.
- `ConnectionManager` connects to the first history entry when the app starts.
- `logout` removes the token and sends `auth/logout`. The server then deletes that token
  (`controllers/webserver/auth.py`, `logout`). A sign-out ends the token for good.
- A login token expires after 30 days without use, and after 90 days in all. A long-lived token
  expires after 1 year. So a saved token can stop to work, and the design must handle that.

### Flow to change the server today

1. Settings → Connection → Disconnect.
2. Connect screen → history icon → Saved connections dialog → tap a row.
3. Connect with saved credentials.

Three screens, and only one user for each server. This is the gap that the issue reports.

## 2. Proposal

### 2.1 Data model

```
KnownServer(
    serverId: String,
    name: String?,
    routes: List<Route>,       // most recent first
    users: List<KnownUser>,    // most recent first
)
Route.Direct(host, port, isTls, basePath, lastUsedAt)
Route.Remote(remoteId, lastUsedAt)
KnownUser(userId: String, username: String?, displayName: String?, lastUsedAt: Long)
```

- The list replaces `ConnectionHistoryEntry`. It groups by `server_id`, so one server with a
  local route and a remote route is one row.
- A token is keyed by `token_<server_id>_<user_id>`. A server has one token for each user.
- The list holds no token. It stays in the `secrets` store, because it names the servers and
  the users of the owner. It stays out of the backups, as today.
- Ten servers at most, as the history has today. A server has no user limit.
- Recency: the app writes `lastUsedAt` of the user and of the route at each authenticated
  session. The server order is the newest `lastUsedAt` of its users and routes.

### 2.2 Secure storage for the tokens

- iOS: `KeychainSettings` of `multiplatform-settings` (the artifact is already in the build; the
  class is an experimental API of the library). Set `kSecAttrAccessible` to
  `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, like `KeychainClientIdentity`. The item
  stays out of every backup, and a reconnect during background playback can read it.
- Android: keep `AppSecrets.xml`. The app sandbox and the backup exclusion protect it.
  `EncryptedSharedPreferences` is deprecated, and Google names app-private storage as the
  replacement. A Keystore-wrapped AES-GCM store is possible, but it adds a key that a
  system update can invalidate. Decision needed: see the open questions.
- Only the tokens move. The known server list stays where the history is today.

### 2.3 Migration

- Each `token_<server_id>` becomes a token of an unknown user of that server. The app knows the
  user only after a sign-in. So the migration keeps the key, and the list shows the server with
  one user row "Saved sign-in". The first authenticated session with that token writes
  `token_<server_id>_<user_id>` and removes the old key.
- Each history entry with a server id becomes a route of its `KnownServer`. An entry without a
  server id has no token, so the migration drops it.
- The migration runs once in the `init` block of `SettingsRepository`, like the other moves.

### 2.4 The switch flow

One entry point, `switchTo(serverId, route, userId)`, in `SettingsViewModel` or a small
`ServerSwitcher`:

1. Set `lastUsedAt` of the user and of the route to now.
2. If the session is connected, call `disconnectByUser()` and wait for `Disconnected`.
   `SessionEvent.Connect` is ignored while the state is `Connecting` or `Connected`.
   Do not call `logout`: it deletes the token on the server.
3. Call `connect(route)`.

`AuthenticationManager` then signs in with the token of the most recent user of the server that
answers. The flow adds no auth state. If a different server answers on that address, the server
id does not match, no token applies, and the login form shows. The known list does not change.

The top-level navigation goes to the Connect screen on `Disconnected.ByUser` and to Main when
the session is authenticated. So the user sees the Connect screen with the progress section for
the time of the connection. This is the same screen as a manual connect, so it needs no new UI.

### 2.5 UX

Settings → Connection gets a third section, "Known servers", under Server and Sign-in. The
Connect screen shows the same component in the dialog of the history icon, in place of the
Saved connections list.

One card for each server:

- Line 1: the server name, or the address if the server sends no name. The connected server
  shows a "Connected" label.
- Line 2: the routes. One route shows its address. Two routes show two chips, "Local" and
  "Remote", and the last used chip is selected. The chip selects the route of the next tap.
- Users: one row for each user, with the display name and the user name. The signed-in user
  shows a "Signed in" label. A tap on another user connects as that user. A user without a
  token shows "Sign-in needed", and a tap opens the login form with the user name filled in.
- Overflow menu of a user row: "Forget". It removes the user and its token.
- Overflow menu of the server card: "Forget server". It asks for a confirmation and removes the
  server, its routes, its users and their tokens.
- Under the list: "Connect to another server". It disconnects and shows the Connect screen with
  empty fields. "Sign in as another user" sits in the Sign-in section of the connected server.
  It reconnects to the same server with the auto-login off for one connection, so the login
  form shows and the old token stays.

Rules:

- "Log out" keeps its meaning: it sends `auth/logout`, and it removes the user row. The token is
  dead after it, so a kept row would mislead.
- An auth failure that clears the token (`SavedToken.CLEAR`) keeps the user row and removes the
  token. The row shows "Sign-in needed".
- A tap on a user needs no confirmation. The switch is reversible with one tap.
- The car surfaces, Siri and the watch link do not change. The watch gets the new session from
  `WatchConfigPublisher`, as it does after every sign-in.
- `lastSelectedPlayerId` becomes a setting for each server id. Today the setting is global, and
  a switch would select a player id of the other server.

### 2.6 Phases

1. The stale cache fix (section 3). Its own PR.
2. The model, the migration, the token keys with the user id, the iOS Keychain store, and the
   most recent user in `AuthenticationManager`. No UI change. The old history dialog reads the
   routes from the new model.
3. The Known servers section, the switch flow, the Connect screen component, the per-server
   player choice.
4. "Sign in as another user".

Tests: the migration in `SettingsRepositoryTest`, the switch flow in the Robolectric suite with
the fake client, and the user choice in `AuthenticationManagerTest`.

## 3. The stale cache after a server change

### Cause

1. The `NavDisplay` of `TopLevelNavRoot` has `rememberSaveableStateHolderNavEntryDecorator`
   only. It has no `rememberViewModelStoreNavEntryDecorator`. So `HomeScreenViewModel` (the
   default parameter of `MainNavigationRoot`) lives in the root ViewModel store for the life of
   the process. The `EntryViewModel` that owns the per-entry stores of `MainNavRoot` lives there
   too, so the list, browse and search ViewModels of the nested entries survive the Connect
   screen as well. `HomeScreenViewModel` loads the rows only while `recommendations` is not
   `Data`. A new server gets the rows of the old one. The nested ViewModels keep their items in
   the same way.
2. `MainDataSource` keeps the players as `Stale(PERSISTENT_ERROR)` after `Disconnected.Error`.
   The next authenticated session shows them as `Data` before the fetch, whichever server
   answered.
3. Smaller maps keyed by an item id or a queue id outlive the session: `LyricsRepository.states`,
   `WaveformRepository.slots`, `SendspinDelayRepository._entries`. An id can repeat on another
   server. The local player id is the same on every server.

### Fix (done)

- Re-connection means the same `server_id` and the same `user_id`. `SessionOrigin`
  (`utils/ConnectionData.kt`) names this pair. `SessionState.origin()` reads it from a
  signed-in session. `Flow<SessionState>.originChanges()` emits each origin that differs from
  the last one. A disconnection emits nothing, so a cache survives a re-connection.
- `TopLevelNavRoot` has `rememberViewModelStoreNavEntryDecorator()`. The ViewModels of Main
  end when the app leaves Main: on every `Disconnected` state but `Backgrounded`, and on every
  auth loss. `Reconnecting` keeps the screen, so a seamless reconnect keeps the ViewModels. The
  nested stores end with the Main entry, because their `EntryViewModel` then lives in the store
  of that entry. The ViewModels of Connect and Settings are scoped the same way.
- `MainDataSource` keeps `cachedOrigin`, the origin of the data it holds. An authenticated
  session of another origin gets `clearAllData()` first. `clearAllData` sets the origin to null.
- `LyricsRepository`, `WaveformRepository` and `SendspinDelayRepository` collect
  `originChanges()` and empty their maps. `LibrarySortRepository` already keys its cache by
  server id and schema. A request of the old session cannot complete after the switch, because
  the old socket is closed before the new session opens, so an in-flight load fails and leaves
  no entry.
- `ConnectionErrorTest` ("shows the data of the other server...") covers the user-visible bug.
  `SessionOriginTest` covers the origin rule.
- The artwork cache keys a direct URL by the URL. Two homes can use the same local address, so
  the same URL can name two servers. The image proxy URL carries the item and provider
  parameters, so a collision needs the same item id on both servers. This stays as a known
  limit.

## 4. Decisions (2026-12-09)

1. The Known servers feature ships on the plain stores. The encrypted store follows in its own
   change, with one migration for all secrets: the iOS Keychain, and on Android a preferences file
   whose values a Keystore key seals (`EncryptedSettings`, `KeystoreSecretCipher`). The Keystore
   store won over keeping the plain file, because the key never leaves the device and a lost key
   costs one sign-in only. See the Storage part of the Known servers section of
   `settings-screen.md`.
2. The Known servers list sits under the connection form of the Connect screen. A tap fills the
   form, connects and signs in. An error shows under the form, with the fields of the route.
3. "Log out" keeps the token. The server and the user stay in the Known servers list, and the user
   can forget them there. The logout block is a stored setting, so a restart does not sign the user
   in again.
4. A switch shows a modal progress dialog. The screens change under it.
5. A server card shows the full connection string, and each user row shows the user name, the role
   and the time of the last sign-in, like "2 hours ago".

## 5. As built

- The model keeps `ConnectionHistoryEntry` as the route record, with the time of the last sign-in.
  `KnownUser` rows live in the `known_users` map, keyed by server id. `KnownServer`
  (`settings/KnownServer.kt`) is a view that `knownServers` makes from both, for the UI only.
- A token is keyed by `token_<server_id>_<user_id>`. The old `token_<server_id>` key stays until the
  user signs in once more, then the sign-in moves it under the user. There is no migration step.
- `ServiceClient.logout` no longer sends `auth/logout`. "Forget" is local too.
- "Sign in as another user" needs no entry: after a logout, the login form shows under the current
  server card, and the other servers follow it.
- The screen layout is different from section 2.5. While connected, the current server has its own
  card with the version, a "Connected" badge, and the Logout and Disconnect buttons. The separate
  Server and Authentication sections are gone. The current card shows the route of the session as
  a line, and its other routes as tap targets under "Other connections". Another server selects
  the route with an exposed dropdown menu instead of chips. Each route names its type, "Direct" or
  "WebRTC". A user row is a tap target with a
  chevron, and "Forget" is in a ⋮ menu. The signed-in user has a "Signed in" badge instead of the
  time. The Connect screen shows the known servers before the connection form.
- The history dialog and its icon are gone. The Known servers list replaces them.
- `ServerSwitcher` (`connection/`) runs the switch in an app scope. `ServerSwitchDialog` shows
  while it runs. A route without a server id cannot be switched to.
- The selected player is a setting for each server.
- The tests: `KnownServersTest`, `CurrentServerTest` and `RelativeTimeTest` (settings and utils, common),
  `ServerSwitcherTest` (common), three cases in `AuthenticationManagerTest`, and the Robolectric
  `KnownServersTest` (the sign-in after a logout, and the switch from the settings).
