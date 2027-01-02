# Architecture Patterns

## MVVM + Unidirectional Data Flow

```
User Action → ViewModel → Update State → UI Recomposition
                ↓
         Repository/DataSource
                ↓
           Network/Storage
```

- ViewModels expose `StateFlow<T>` for reactive UI state
- UI collects state with `collectAsStateWithLifecycle()`
- User actions invoke ViewModel methods
- Wrap async results in `DataState<T>` (Loading/Data/Error/NoData)

## Dependency Injection (Koin)

```kotlin
// Module definition
val appModule = module {
    singleOf(::Repository)
    viewModelOf(::FeatureViewModel)
}

// Usage in Composable
val viewModel = koinViewModel<FeatureViewModel>()
```

## Navigation (Navigation3)

- Type-safe routes via `@Serializable` data classes/objects
- Sealed interface for destination grouping
- Modal sheets for overlays

```kotlin
@Serializable sealed interface NavScreen {
    @Serializable data object Home : NavScreen
    @Serializable data class Detail(val id: String) : NavScreen
}
```

## Expect/Actual Pattern

Use sparingly. Most code stays in `commonMain`.

```kotlin
// commonMain
expect class PlatformFeature {
    fun doThing()
}

// androidMain
actual class PlatformFeature {
    actual fun doThing() { /* Android impl */ }
}
```

## Data Layer

- **Repository**: Single source of truth, exposes StateFlows
- **DataSource**: Network/local data access
- **Models**: Server DTOs in `model/server/`, domain models in `model/client/`
- **List payloads**: `library_items` and `player_queues/items` answer in one message and the
  server caps a message at about 9 MB. Never send a huge `limit`. Page with `Request.fetchAllPages`
  (`api/Paging.kt`) when a caller needs the whole list. `album_tracks`, `playlist_tracks` and
  `podcast_episodes` depend on the server version. Server 2.10 answers the whole list, and it
  ignores `limit` and `offset`. It streams the last two lists in 500-item `partial` batches that
  `RpcEngine` reassembles. Server 2.11 answers one 500-item page. `MediaItemRepository.fetchAllMediaItems`
  selects the method from the schema (`SERVER_2_11_SCHEMA`), so load these three lists through it,
  also on the car surfaces. `library_items` already
  returns slim summary items by default.
- **Queue items**: no code path loads a whole queue. A queue in radio mode can hold 17 000 items,
  and the whole list is tens of megabytes of objects. `QueueItemsStore` (`data/repository/`) loads
  `player_queues/items` in pages of 50 by absolute index, like the web frontend, and keeps them in
  `QueueItems` (`data/model/client/`): a sparse map from queue index to `QueueTrack`, with the
  length of the queue (`itemCount`). `Queue.items` is this map, joined into every row of the queue
  by `mergePlayerDataList` and into `MainDataSource.localPlayer`. A consumer names the rows it
  shows with a `QueueWindow` (`MainDataSource.setQueueWindow`), and the store loads the pages that
  a window intersects and drops the pages that no window keeps, plus one page on each side. So a
  queue that nobody shows costs nothing. `queue_items_updated`, `queue_added` and the queue
  snapshot call `invalidate`: the wanted pages load again, an answer of the old generation is
  dropped, the rows past the new length go at once, and the other rows stay until their page
  comes back. `CollapsibleQueue` sizes its list by `itemCount` with `QueueRowLayout`, shows a
  placeholder row for an index that is not loaded, reports its visible rows plus an overscan as
  its window, and ends the window when it leaves the composition. The "X of N" label and the
  played shading use `currentIndex` and `itemCount` of `QueueInfo`, and a drag moves the loaded
  rows with `QueueItems.moved` until the server echo. The media session, Android Auto and CarPlay
  get `PlayerData.systemQueueRows`: the loaded rows of `QueueWindow.system`, 20 items before the
  current item and 100 after it, which `MainDataSource` keeps loaded for the local player and
  the now-playing player. The client does not drop a queue row of a deleted library item, because
  the server keeps and plays it. `FakeServiceClient` slices the list by `offset` and `limit`.
- **Collections**: an audiobook series is `MediaType.COLLECTION` (`MediaCollection`, books in `items`). The
  server returns series rows only when `library_items` gets `collapse_collections`. The Audiobooks top bar sets
  it with the `SeriesGrouping` toggle, which is a display setting and not a filter. `music/audiobooks/get_collection`
  loads one series. Audiobook details use `Request.Audiobook.getCollectionByTitle` to build the server's
  `audiobook___<title>` ID and fetch each distinct series directly. Changes to a member book refresh its series.
  Home rows from Audiobookshelf can also contain series. Play the series `uri` and the
  server starts the first book that is not fully played. Series read `metadata.fully_played` and
  `metadata.in_progress` and show the played or in-progress badge in lists and grids. Android Auto
  and CarPlay show the flat book list.
- **Input sources**: a live input from a server plugin is `MediaType.AUDIO_SOURCE` (`AudioSource`). The server
  puts the sources that a client can start at the `music/browse` root, from server 2.9.0. Play the source `uri`
  with `play_media`. A source never ends, so the long-press menu has "Play now" only. A source has no favorite
  state. The sources of a player (`source_list`, `players/cmd/select_source`) are a different feature. See
  "Player sources".
- **Ambient sound overlay**: the server mixes a looping `sound_effect` item into the queue stream, so all
  players on the stream hear it. `QueueOverlayRepository` (`data/repository/`) sends `player_queues/overlay`
  and loads the sounds with `music/sound_effects`. The command goes to the server for every player and is never
  a `PlayerAction`, so the local player does not intercept it. A null `QueueInfo.overlay` means that the server
  has no overlay support. Show the feature only if a provider has the `sound_effects` feature. To turn the overlay
  off, send `enabled=false` only, because the server keeps the last sound and volume.
- **Player delay**: the group sheet (`GroupSettings`) adjusts the playback delay of the Sendspin players
  only. A higher value plays earlier (`PlayerDelay`, `data/model/client/`). The local player keeps its
  delay in `SettingsRepository.sendspinStaticDelayMs`. The other Sendspin players keep it on the server, in
  the player config entry `sendspin_static_delay` (0 to 5000 ms). The server offers the entry only for a
  player that accepts the output delay command, and the app does not. `SendspinDelayRepository`
  (`data/repository/`) loads the entry with `config/players/get` and saves it with `config/players/save`.
  A device with more than one output protocol (an ESPHome device with a Sendspin output) carries the
  entry under `<protocol player id>||protocol||sendspin_static_delay`, and its native output entries
  under the bare key. `ServerPlayerConfig.outputEntry` picks the entry of the preferred output, and the
  save goes to the parent player under that full key. A save applies at once and restarts nothing. The save needs `config.players.write`, so the repository
  loads nothing for a user without it. `SendspinDelayRepository.delays` joins both sources and routes
  an adjust by player id. `HomeScreenViewModel` forwards it, and the sheet shows the delay button for
  a player in the map only.
- **Play requests**: send every `player_queues/play_media` through `PlayDispatcher` (`data/play/`). Do not send it
  from a screen or from a car surface directly. The dispatcher runs each request in an app scope, because the server
  answers only after playback starts, and that can take tens of seconds. It sends one request for each queue at a
  time. It drops a double tap, and a new request that starts playback ("play", "replace" or no option) replaces a
  waiting one (`coalesce`).
  Before a request leaves, the dispatcher calls `LocalPlayerAdapter.prepareQueue` with the queue id. For the local
  player, that lifts the hold and brings the audio link up first (see the link policy in the Sendspin section).
  If the media holds an audiobook or a series (`PlayRequest.playsAudiobook`), the dispatcher first sets the repeat
  mode of the queue to off. With repeat on, the server preloads the current book as its own next item from 0, and
  that clears the seek and the resume position of the book. The player controls hide repeat for an audiobook, so
  the user cannot see or change it. If the repeat command fails, the play request still goes out.
  `busyQueueIds` gives the queues that have a request in progress or waiting. `PlayerData.playRequestPending`
  joins it with the server flag `extra_attributes.play_action_in_progress` (any client), and `PlayerControls`
  shows a ring around the main button while it is true. Read the server flag from the server queues, because the
  local player's queue info comes from `LocalPlayerAdapter`.
- **Play modes**: a menu entry or a tap gives a `PlayMode` (`data/play/`), and the screen makes the `PlayRequest`
  from it. `ItemAction.toPlayMode` is the only map from a menu entry to a mode. The queue options are `play`,
  `replace`, `next`, `add` and `replace_next` (insert after the current item and drop the rest; every server 2.x
  has it). `shuffle=true` ("Play shuffled"), `start_from_beginning` ("Play from beginning") and `start_position`
  (start a podcast episode at a chapter) are optional flags of `play_media`. An older server ignores an unknown
  argument, so `PlayMediaSupport` (`data/model/server/`) gates each flag on its first schema, 52, 40 and 102, and
  `LocalPlayMediaSupport` carries it to the menus. Offer "Play shuffled" for the containers in `canPlayShuffled`
  only. Offer "Play from beginning" for a podcast episode with progress only, because the server resets the
  resume point of an episode and not of an audiobook. Show the chapters tab of a podcast episode only while
  `startPosition` is supported; audiobook chapter taps use `start_item`, which every server 2.x has.
  "Play from here to latest" is `PlayFromHere` in `ClickContext.PODCAST`, the episodes tab of a podcast. The car
  bulk action `PLAY_SHUFFLED` has no schema gate, so a server before the flag plays the container in order.
- **Tap & play**: `TapSettings` (`data/`) decides what a tap on a list item does, like in the web app. Whether a
  tap opens or plays an item is a choice of each user (`ClickActionPreference`): the user preferences
  `click_action_<type>` (`browse` or `play`), which the web app shares, read on every server version through
  `UserPreferences.clickActions`. A missing or unknown value uses the default of the type: tracks, radio stations
  and podcast episodes play, the rest opens. A tap plays only for a user with `queues.control`. Settings → Tap & play sets
  the choices, and only users with that scope see it. How a track tapped on an album or a playlist page plays
  (`PlayActions`) is an admin setting: `MainDataSource` reads it once for each connection with
  `config/core/get_value` (domain `player_queues`), after the scopes, because the command needs
  `config.core.read`. Without the scope, or for a key whose call fails, the default `play_from_here` applies.
  `MainDataSource.tapSettings` combines the two with the scopes. Compose reads `LocalTapSettings`, which `App`
  provides. `tapActionFor` turns an item and its `LocalClickContext` into play or open. A tap that plays, and the
  leading "Play" button of the item page, send `play_media` without `option`, so the server applies its default
  queue option for the type. A track tapped on an album or a playlist page plays the container from that track,
  unless the setting is `play_track`. A browsable item that plays on tap gets "Open" in its long-press menu.
  Android Auto and CarPlay keep their own local actions (`CarActionPrefs`).
- **Play deep link**: `musicassistant://app/play?uri=<uri>` and `https://www.music-assistant.io/app/play?uri=<uri>`
  play a media item. `uri` is a Music Assistant media uri, for example `library://radio/12`. `player` is optional.
  It takes a player id, a player name, or `local` for the built-in player of the device. Without it, the link
  uses the selected player. `option` is optional and takes a queue option (`play`, `replace`, `next`, `add`,
  `replace_next`). The default is `replace` ("Play now"). `DeepLinkBus` ignores a link without a uri or with an
  unknown option. `PlayLinkRunner` (`data/play/`) waits up to 10 s for the player, then selects it and sends
  the request through `PlayDispatcher`. `HomeScreenViewModel.playDeepLink` and the iOS App Intents use it. If the player does not come, the app shows a toast and plays nothing.
  A server error shows the usual error toast. "Copy play link" (`copyPlayLinkMenuOption`) copies the link
  (`DeepLinkBus.playLink`). In the menu of the item page, the link has no player. In the menu of the expanded
  player, the link plays the current item on that player. It names the built-in player as `local`, because its
  id is different on each install, and it names every other player by its id.
- **App and Universal Links**: the app claims `https://www.music-assistant.io/app/*` only. The apex domain
  redirects to `www`, and Android and iOS do not follow a redirect when they get the association file. So do not
  add the apex domain to the manifest or the entitlements, because the check of that host fails. Before
  Android 12, one failed host makes all hosts of the intent filter fail. See `.claude/deep-links.md` for all
  link routes, the flow and the tests.
- **App Intents (iOS)**: `iosApp/iosApp/AppIntents/` gives Shortcuts, Siri and Automations the actions Play
  Media, Control Playback and Open Page, and three Siri phrases (`MusicAssistantShortcuts`). Play Media and
  Control Playback are `AudioPlaybackIntent`s, so they run without opening the app. `AppIntentsHelper`
  (`iosMain/di/`) is the Kotlin side. Each call sends `requestCommandRecovery` and waits up to 10 s for `isReadyForCommands`, because the
  app can be in the background or not started. A stale player list stays listed, so without this wait a command
  would report success while the server is out of reach. Then it finds the player with `PlayLinkRunner`, like a
  deep link. Play Media
  takes a media uri or a play link (`DeepLinkBus.parse`). Control Playback sends a `PlayerAction` through
  `MainDataSource.playerAction` and does not change the selected player. Open Page opens the app and sends a
  page link to `DeepLinkBus`, with the player if the user set one. A shortcut keeps the built-in player as `local`. The intent ends when the
  command is sent, because `PlayDispatcher` does not wait for the server. See `.claude/deep-links.md`.
- **Favorites**: from server 2.11 (`sendsFavoriteUpdates`), a favorite belongs to one user. The server
  sends null `favorite` in every `media_item_*` event, and sends the state of the user in `favorite_updated`.
  That event has no item body, so `MediaItemRepository` fetches the item and emits
  `MediaItemChange.FavoriteUpdated` with the state of the event. An `Added` or `Updated` change with
  `carriesFavorite` false must not change the heart of a row. Replace a row with
  `item.withFavorite(change.favoriteAfter(row.favorite))`. `MainDataSource` gets the added and updated
  tracks from `itemChanges` for the same reason.
- **Dislike**: from server 2.11 (`supportsDislike`), a false `favorite` is a dislike and null is no choice.
  On an older server, false is "not a favorite". Get the favorite menu entries from `favoriteActions`.
  Each entry is an `ItemAction.SetFavorite` and holds the state that it sets. The phone, Android Auto and Siri
  send each favorite write through `MainDataSource.setFavorite`. Compose reads `LocalDislikeSupported`,
  which `App` provides.
- **Provider menu actions**: server 2.11 providers declare `menu_actions` in their manifest and the
  server runs one with `providers/invoke_menu_action`. `ProviderRepository.manifests` loads
  `providers/manifests` once per session and reloads it on `providers_updated` and
  `community_catalog_updated`. `ProviderMenu.kt` filters each action by the item's media type, the
  user's scope and the selected player; `ProviderMenuUi.kt` shows one submenu per available provider
  instance in the long-press menu of a single item and runs the chosen action. A success shows the
  provider's message (or the generic completed toast) and opens an http(s) `open_url` once. A server
  refusal reaches the user through `ErrorMessageBus`; a transport failure shows the generic error
  toast. Multi-item selection and unavailable non-external items stay without provider actions,
  like the web frontend.
- **Scopes**: `MainDataSource.grantedScopes` (`GrantedScopes`) holds the scopes of the signed-in user. The
  app reads `auth/scopes` once for each new session and finds the role of the user in the table. Gate a
  write action on a scope. Do not gate it on the role name, because server 2.11 has custom roles.
  The value is `NONE` before the table arrives and after a failed fetch, so the gate fails closed.
  Compose reads `LocalGrantedScopes`, which `App` provides. `canEditLibrary` (`library.write`) gates
  favorites, library membership, playlist edits and the played state. `canConfigurePlayers`
  (`config.players.write`) gates DSP and the car DSP action. Every role has `players.control`, so
  grouping has no gate.
- **Refresh item**: `music/refresh_item` loads an item again from its music services. If no service has the
  item, the server searches for a substitute. The item details menu shows "Refresh item" or "Find on your
  music services" (`RefreshItemAction`). The command needs `library.manage` before server 2.11 and
  `library.write` from 2.11 (`MainDataSource.refreshItemAccess`). Like the web frontend, "Refresh item"
  also needs `library.manage`.

  An item is unavailable if no mapping is available on an available provider instance. The entry stays
  hidden until `ProviderRepository` loads the providers.

  Send the command through `ItemRefresher` (`data/repository/`). For a library item, the server answers
  only after it matches the providers and reloads the metadata. That can take minutes, and the server
  reports no progress. So the refresher runs the command in an app scope and keeps the uri in
  `refreshingUris` until the answer. It ignores a second refresh of that uri. The page shows an
  indeterminate progress indicator while its uri is in the set, also after the user opens the page again.
  The refresher publishes the answer as a local `MediaItemChange.Updated` with `carriesFavorite` false,
  because a refresh does not change the favorite. Then it emits `refreshed`. The page replaces its item
  from `refreshed` by uri, because a substitute has no mapping in common with the unavailable item.
  The command changes the listings of the item, so the sub-items load again.
- **Playlist create**: like the web frontend, `CreatePlaylistDialog` lets the user select the provider of a new
  playlist. `PlaylistTarget` (`data/model/client/`) makes the choices from the `playlist_create*` features of the
  available providers, with `builtin` first. Get them with `PlaylistActions.getPlaylistTargets`. The request sends
  `provider_instance_or_domain` and `media_types` (`NewPlaylist`). A mixed provider gets all its types. Otherwise
  the items decide the type, and for an empty playlist the user selects it. "Add to playlist" offers only a
  provider that `accepts` the items: it needs `playlist_tracks_edit`, the item types, and a mapping of each item
  on the provider. `builtin` and a streaming service need no mapping. Without targets, the request sends the
  name only, and the server uses `builtin`. A default provider for a client that names no provider is a server
  feature (issue #1449).
- **Playlist import and export**: `PlaylistTransfer` (`data/repository/`) sends `music/playlists/export_playlist`
  and `music/playlists/import_playlist`, like the web frontend. The server parses and writes the M3U text.
  "Export playlist" is in the menu of a library playlist page, because the server exports a library playlist
  only. The app writes the text to a `.m3u8` cache file and gives it to the share sheet (`FileSharer`, one
  implementation for each platform). The Import button in the Playlists list needs `library.write`. It opens the
  platform file picker (`rememberTextFilePicker`). On iOS the picker offers the `.m3u` and `.m3u8` types.
  Android filters by MIME type only, so its picker also offers text and binary files, because some providers
  report an M3U file with these types. The app checks for the `#EXTM3U` header. The buttons show in every list
  state, also when the list is empty. The app reads 3 MiB at most, because the server reads a WebSocket message of 4 MiB at
  most. `ImportPlaylistDialog` offers the searchable music sources and, from server 2.11
  (`supportsPlaylistMatchPolicy`), the match policy. If the user keeps all sources, the request sends no
  source list, so the server searches all sources. The server matches the tracks in a background task after
  the answer, and the list gets the new playlist from the `media_item_added` event.
- **Item metadata**: the item details page shows the long text of the item under the header, like the
  web frontend: the biography of an artist (`metadata.description`), the review of an album
  (`metadata.review`, or its description), and the description of a playlist, a podcast or an
  audiobook. `AppMediaItem.itemDescription()` (`model/client/ItemDescription.kt`) selects the text
  and `toItemText` makes plain text from the Markdown and HTML that a provider sends. It keeps the
  links (`ItemLink`): an HTML anchor, a Markdown link and a bare URL. It keeps only the http, https
  and mailto schemes, because the text comes from a provider. The page clamps it to 3 lines, and
  "More" opens a sheet. A link works in the clamped text and in the sheet, because a short text
  has no sheet. The platform `UriHandler` opens a link in the system browser. The facts line shows the album type, the track
  count and the total time (`PlayableSummary`, a client sum of the loaded tracks, none for a dynamic
  playlist) and the publisher of an audiobook. A separate source line lists available accounts
  that hold the item in their library. If none are confirmed, it shows accounts with unknown
  membership, or all available accounts if every account removed the item. Tap the first name
  and count to expand or collapse the list. An audiobook's playing time and time left appear
  below the sources. The time left
  (`listeningProgress`) comes from its stored
  `resume_position_ms`, or the line says "Finished". The server sends no event when the resume position
  changes, so the value does not change while the page is open. The genre chips
  come from `music/genres/genres_for_media_item`, which maps genres to library items only, so an
  item of a music service gets none. A chip opens the genre page. Chapter lists of audiobooks and
  podcast episodes (`ItemDetailsTab.CHAPTERS`) mark the chapter playing on the selected player, or
  the stored resume chapter when nothing plays, and the queue dims chapters before the playing one.
  A playlist shows its `owner` name.
  From server 2.11 (`supportsPlaylistAccess`) a Music Assistant playlist shows its access record
  instead (`PlaylistAccess`, `ownerLine`): "Personal" or the owner, who sees it, and "Collaborative".
  The name of another owner comes from `config/providers/share_candidates`, which needs
  `library.write`. The car surfaces show none of this.
- **Library sort**: get the sort choices of a library list from `LibrarySortRepository.menu(mediaType)`, on the
  phone and in Android Auto. From server 2.11 (`sortWireFor`), the menu holds the fields of `music/sort_options`
  and the request sends `sort_field` and `sort_direction`. An older server gets the static `SortConfig` table and
  `order_by`. The `SortConfig` default stays the list default while the server offers its field, so podcasts
  stay newest first. If the server does not offer it, the first server option is the default. A 2.11 server
  rejects a field that the list does not offer, so resolve the stored choice with
  `LibrarySortMenu.resolve` before the request. Send a sort only as a `ListSort`. The sub-item lists (episodes,
  artist lists) keep `SortConfig` and sort on the client.
- **Album and playlist track sort**: from server 2.11, the server sorts the track listing of an album or a
  playlist. `LibrarySortRepository.trackListingMenu` gives the fields of `music/sort_options`, the server default
  first. `ItemDetailsViewModel` sends the sort with `album_tracks` or `playlist_tracks` and keeps the order of the
  answer. A sort change loads the list again. A play request of the page item sends the same sort to
  `play_media` (`PlayRequest.sort`, schema 95), so the queue plays the order that the page shows. Without the
  sort, the server plays the default order, and that order is different from the page. This also applies to
  "play from here" on a track of the page. A play request of one track, a multi-select request and the requests
  of the other surfaces send no sort, like the web frontend. The choice has its own settings key
  (`getListingSort`), so a stored choice of an older app version does not come back. An older server, or a
  failed load of the fields, gets the fixed `SortConfig` order and no chip. The disc headers of an album show
  in the "Original" and "Track number" orders only.
- **Library filters**: `LibraryFilters` (`data/model/client/`) is the filter set of one library list. The
  settings store one instance for each media type, and the list ViewModel reads it from the settings flow.
  Each field is one `library_items` argument that the server applies. Do not add a field for an argument
  that the server drops into `**kwargs`. `audiobookArtistType` makes the Audiobooks list show the library
  authors or narrators through `music/artists/library_items` with `artist_type`, and the ViewModel then
  uses the Artists sort menu and the `ARTIST` row type (`State.listedMediaType`). The sheet offers the
  row only for the types that `music/artists/library_artist_types` returns. An author or narrator row
  opens the artist page. `Artist.isAudiobookArtist` (from `artist_type`) makes `ArtistDetailsViewModel`
  load `music/artists/artist_audiobooks` into the "In library" row (`in_library_only`) and the "All
  audiobooks" row, one option for each provider instance, and it leaves the top tracks row empty. The
  request sends `artist_type`, because the server needs it for a provider artist. `genreContentType` is the
  `content_type` taxonomy of the Genres list. `genreMediaType` refines the music taxonomy only: the sheet
  shows it under the music content type, and `genreMediaTypeFilter` gives null for every other content
  type, so a stored choice does not narrow the podcast or audiobook genres. The episodes tab of a podcast has its own played filter
  (`PlayedFilter`, one setting for all podcasts). The app sends `fully_played=false` and filters the
  answer as well, because a 2.10 server ignores the argument.
- **Artist rows**: `ArtistDetailsViewModel` gives a singer the rows Top tracks, Albums, Singles & EPs,
  Appears on and two Discography rows, like the web frontend. Albums and Singles & EPs list the same sources: the
  library first, then each provider instance. For a library artist, a provider instance must be in
  the `providers` list of the user and have the `artist_albums` feature, like the web. The server
  keeps the mappings of a music source that the user cannot see, and it refuses a listing on that
  source. The All audiobooks row uses the same `providers` check without the feature. `FetchArtistItemsUseCase` fetches each source once, and
  `ArtistReleases` splits the answer on the client by `album_type`, so the split works on server 2.10.
  An `ItemList` keeps its `releases`, and `ItemList.select` applies them to "View all" too. When no
  top-tracks source answers for a library artist, Top tracks falls back to the artist's own tracks
  (`music/artists/artist_tracks` through `ItemList.ArtistTracks`; `ItemList.select` orders them
  newest first by album year, so a reload keeps it) — a local files library has no top-tracks listing. A provider artist gets no fallback: on server 2.10
  a provider without an artist-tracks endpoint would fetch every release's tracks. Appears on
  (`music/artists/artist_appears_on`) and Discography (`music/artists/discography`) need server 2.11
  (`supportsArtistAppearsOnAndDiscography`) and a library artist. Each discography row shows the
  release types of the `artist.discographyTypes` user preference: albums and live releases by
  default. The request sends them as `album_types`, and `ItemList.select` also filters on the
  client, because an older server ignores the argument. A release that no music provider has is an
  external `Album` (see External items). It is not playable. The row shows its artwork gray at 55% opacity (`MediaArtwork` `muted`), and the labels stay readable, like the web. Its menu offers
  "Add to library" only. A tap opens the item page. An author or a narrator keeps the rows In
  library and All audiobooks.

  The `artist.rows` user preference (a `RowsConfig`, shared with the web) hides and orders the rows.
  `ArtistRow` (`ui/compose/item/artist/ArtistRows.kt`) holds the web row ids in the web default
  order. `ArtistRow.available` gives the rows that an artist can have, and `visibleArtistRows`
  applies the layout. The second discography row is hidden while the first is hidden, until the
  user shows or hides it. The web rows that the app does not render (`bio`, `similar_artists`,
  `provider_mappings`, `artwork`) keep their saved state. Similar artists stay in a sheet of the
  ⋮ menu for every artist, because a similar-artist lookup can take long. Only the visible rows load, and a row
  loads when it shows the first time. A change from the web shows on the next app foreground.

  A library artist keeps the source of Top tracks, Albums and Singles & EPs in the
  `artist.rowSources` user preference, like the web: `all` (the merged top tracks), `library`, or
  a provider instance id (`ItemList.rowSource`). The picker lists the sources that have items, and
  a pick saves it. For a library artist with a provider, Albums and Singles & EPs also offer
  "Automatic" (`RowSourceChoice.Automatic`),
  which removes the saved source, so the row shows the first source with items: the library
  first. A saved source applies when the row loads (`savedSourceOption`). An account that is gone
  falls back to another account of the same streaming service, else to the default. A provider
  artist saves nothing.

  The pencil button left of the ⋮ menu starts the edit mode of the rows, like on Discover. The
  button is not in the menu, because the layout applies to every artist page. `EditableRow`
  (`ui/compose/common/`) is the edit overlay of both pages: a switch and a drag handle on each
  row. In edit mode the page shows every row of `ArtistRow.available`. A row that did not load,
  or that has no items, shows its title only, so edit mode loads nothing. The ViewModel edits a
  local `RowsConfig` (`editedRows`), so the second discography row follows the first one like on
  the web. Done sends one write (`withArtistRowsEdit`), which applies the edit to the server value.
  The close button and Back drop the edit. "Reset to default" clears `artist.rows`,
  `artist.rowSources` and `artist.discographyTypes` in one write, like the web. The artist page
  can hide every row, like the web. Discover keeps one row visible. Edit mode hides the floating
  player bar (`ItemDetailsScreen` `onEditingRowsChanged`), because the bar covers the switches.

  A discography row has a release type chip (`DiscographyTypePicker`), like the web. A tick saves
  `artist.discographyTypes` at once, and the last ticked type stays. The row stays on screen with
  no releases, so the user can change the types.
- **External items**: from server 2.11, the server lists an item that it knows only by an external
  id, such as a MusicBrainz id. The item has provider `external`, the `item_id`
  `<id type>:<id>` and no provider mappings (`AppMediaItem.isExternalItem`). A discography album
  and a top track of an artist can be external, and so can the album of an external track. The
  server looks an external item up when it is opened or played. From server 2.11
  (`supportsExternalItems`), `ItemDetailsViewModel` loads every external item with `music/item`,
  which answers the item that the server found. An external album is not playable. An external
  track keeps the `is_playable` of the server, and a play request sends its uri. Until the server
  finds it, an external item has no favorite (`canBeFavorited`), no playlist entry
  (`supportsAddToPlaylist`) and no refresh entry. It is not in the library, so the menu offers
  "Add to library", which sends the uri.
- **Share Links**: item details, expanded player and queue menus use the optional Share Links
  plugin on schema 122 or newer, with `library.read`. Load provider destinations with
  `share/item` through `ShareRepository`. Call `share/generate` when the user chooses the Music
  Assistant destination.
- **Providers**: `ProviderRepository` (`data/repository/`) owns the `providers` list. Read
  `providers` from it. Do not send `Request.Provider.all()` from a screen. It loads the list once
  for each session and again on each `providers_updated`. It does not use the event payload,
  because server 2.10 sends the list without the provider filter of the user.
- **User preferences**: `UserPreferences` (`data/`) owns the server preferences of the signed-in user.
  The web frontend uses the same object. `auth/user/update` replaces the whole object, and the server
  sends no change event. So write one key with `UserPreferences.update`. It gets the latest object from
  `auth/me`, changes the key, and sends the whole object. One mutex orders the reads and the writes. If
  the read fails, nothing is written. A change from another client between the read and the write is
  lost. Recent searches (`search.recent`, 5 terms), search sources (`search.sources`), the click actions
  (`click_action_<type>`), the Discover layout (`discover.rows`) and the grouped players option
  (`playerSelect.showGroupedPlayers`) use this path.
- **Discover rows**: the server stores the Discover layout of each user in the `discover.rows` preference,
  and the web frontend uses the same value. `RowsConfig` (`data/model/client/`) is a copy of the rules
  in the frontend file `helpers/rowsConfig.ts`. `UserPreferences.rowsConfig` reads a layout by its key, and
  `editRowsConfig` writes it. The value has three lists: `hidden`, `shown` and `order`.
  A row id is the folder uri (`RecommendationFolder.discoverRowId`). The Shortcuts row has the id
  `shortcuts`, and the web rows have ids such as `players`. Keep every id that the app does not know.
  A row is visible if it is not in `hidden`. A row with `enabled_by_default` false is hidden if it is
  not in `shown`. A new row goes after the row that comes before it in the default order. The default
  order puts Shortcuts first, so Shortcuts is on top until the user moves it.

  `arrangeRows` (`RowsConfig.kt`) puts the visible rows first, because the
  edit mode moves only the visible block. "Done" sends one write (`withRowsEdit`). The write
  changes `hidden` and `shown` only for the rows that the user turned on or off. It moves only the
  visible rows, so a web row, a hidden row and a row of an offline provider keep their slots. The
  write applies the edit to the value that it reads from the server, so a change from the web stays.
  The server sends no change event, so a change from the web shows on the next app foreground.
  Older app versions kept the layout in a local setting (`home_rows_config`, keyed by folder
  `itemId`). If the server has no `discover.rows`, `HomeScreenViewModel` moves the local layout
  to the server once (`migratedDiscoverRows`). After the server holds a layout, the local setting
  is deleted. The app does not read the older web keys (`discoverRowSettings`).
- **Player list**: `MainDataSource.playersData` holds every listed player. `List<PlayerData>.pageable`
  (`model/client/PlayerData.kt`) gives the players that have a page in the pager: the players that the app can
  act on (`Player.isSelectable`). A player that plays along with a leader in that list (`Player.leaderId`) is left
  out, so a group shows as its leader. The local player always stays, and so does a member whose leader has no
  page. `List<PlayerData>.listable` gives the rows of the Players sheet (`PlayersState.Data.playerListData`):
  the same players, and also the players that the app cannot act on. The sheet shows those disabled, and its
  "Hide unavailable" option (a local setting) hides them. The user preference `playerSelect.showGroupedPlayers`
  (`UserPreferences.showGroupedPlayers`, off by default, shared with the web frontend) lists the grouped players
  again, and the ⋮ menu of the Players sheet sets it. The `player_filter` of the user (`UserPreferences.playerFilter`,
  read from `auth/me`) also applies (`PlayerFilter`). The server filters the players for a user without full access.
  It sends every player to an admin, so the app filters them like the web frontend. A filter id can name a player
  id or one of its `legacy_ids`. The local player always stays. If the filter admits no player that the app can act
  on, `listable` ignores the filter. Without that, the pager is empty, and the Players sheet with the option below
  needs a selected player. The local setting "Show filtered players"
  (`SettingsRepository.showFilteredPlayers`) turns the filter off. The ⋮ menu shows it only for a user with a filter
  and full access (`GrantedScopes.hasFullAccess`), because the server sends no other user a player outside the filter. `MainDataSource.playerListOptions` holds the grouped option and the filter. `MainDataSource.displayedPlayers`,
  the selection and `HomeScreenViewModel` all use `pageable` with these options. The media session players
  (`sessionPlayers`) come from `displayedPlayers` too, because the "switch player" action of the notification
  selects a player, and a player without a page sends the selection back to the first page. Do not filter `playersData`: deep links, the media session and the
  group dialog need every player. If the choice of the user has no page, `resolveSelectedPlayerId` selects its
  leader, and the first player only if the leader has no page either. The saved choice does not change, so the
  selection goes back to the player when it leaves the group. A drag in the Players sheet saves the order of
  every player (`mergeReorderedPlayers`), also of the players that the sheet leaves out. A light, a screen, a
  controller or an audio input does not play audio (`PlayerType.playsAudio`). `mergePlayerDataList` leaves it out
  of `playersData` like a hidden player, so it is no playback target anywhere. The group dialog still offers it as
  a member when the leader can group with it.
- **Only this device when away**: an opt-in setting, one for each server
  (`SettingsRepository.localOnlyAwayServers`). Away from home, the lists hold the local player only
  (`PlayerListOptions.localOnly`), and `MainDataSource` selects it with `selectPlayer`. So the choice is saved,
  and the local player stays selected when the user comes home. `playersData` keeps every player, so the deep
  links and the App Intents still find them. The setting has no effect while the local player is off.

  `HomeDetector` (`discovery/`) decides. Home is a network on which mDNS shows the `server_id` of the connected
  server. It needs no location permission. It searches in the foreground only, so a change in the background
  shows on the next foreground. `HomeDetector.resolved` is false from the move to the foreground until the search
  for the current network has ended. A found server means home until the network changes. Away needs 8 s without an
  answer, or 2 s on mobile data, so a short Wi-Fi drop at home does not change the selection. The 8 s start when
  the browse runs. A browse that fails, or that iOS holds back because the local network permission is off, does
  not change the state. On Android, `NetworkMonitor.link` leaves out a VPN, because an always-on VPN stays the
  same network while the Wi-Fi changes. `NsdMdnsBrowser` runs one address lookup at a time for all searches,
  because Android 13 and older refuse a second one. The local player stays listed while the server cannot reach
  it, so `PlaybackSignals` ignores an unreachable player. The Shortcuts player list (`shortcutPlayers`) ignores the setting. A car
  (`CarConnectionMonitor`) means away at once, also on the home Wi-Fi. The media session keeps its own rule
  for the car (`autoHostActive`), because that rule applies with the setting off too.

  The user can turn the option on anywhere, also while away. A hosted server, or a network that blocks mDNS,
  leaves the user away everywhere. So the settings show a warning while the network does not show the server.
  "Show all players" in the menu of the Players
  sheet lists every player until the user comes home (`AwayPlayers`). It is not stored.
- **Search sources**: from schema 63 (`supportsSearchSources`, server 2.10.0), `music/search` takes
  `providers`, and the filter sheet shows a source picker instead of the "In library only" switch.
  `SearchSources` (`ui/compose/search/`) makes the choices like the web frontend: "library", one
  target for each streaming service (its domain), and one target for each other provider instance.
  An empty choice searches everything. A genre-only search sends `library` only. The choice is saved
  before the search starts, and the search reads the sources when it starts, not from the screen state.
- **Party**: the Party plugin (`party`, checked on server 2.10.9 and 2.11) lets guests add songs to one queue from
  the web frontend. The app has the host side only. The sidebar category `LibraryCategory.PARTY` sits in
  System while an available `party` provider is in the `providers` list (`PartyRepository.available`). It
  opens `PartyInviteSheet`, which loads `party/url` and `party/config`. A null URL means that guest access
  is off. `QrCode` (`ui/compose/common/`) draws the join URL.

  A user with `config.providers.write` also gets the host settings. The plugin is not a music source that
  a member owns, so `config.providers.own` is not enough. The guest access switch is the party on/off
  switch, and it saves at once. The core fields are mode, player, party name, QR text, link duration and
  karaoke. While the party is off, the host sets it up, and turning the switch on saves the edits in the same
  save. An invalid edit blocks the switch. While the party is on, the QR comes first and the fields fold away
  with their own Save button, because turning the party off revokes every guest token and join code. `PartyRepository` reads them with `config/providers/get` and saves only the changed keys
  with `config/providers/save`. The server sends the labels in the language of the connection. A field
  follows the `depends_on` of its entry, so the player shows in venue mode only.

  A save reloads the plugin. The server sends `providers_updated` when the plugin unloads, and again
  when it is loaded and has its commands. So the open sheet loads again on each `providers_updated`, and
  a failed load keeps the last answer. The plugin reads the new config before the reload, so the sheet
  loads the invite again right after a save. The guest side stays in the web frontend, because the server
  lets a guest control every player. See `.claude/party-guest-investigation.md`.
- **Volume keys**: on Android, an opt-in setting gives the hardware volume keys to the selected remote player
  while the app is on screen. `MainActivity.onKeyDown` asks `VolumeButtonService.onVolumeKey`, which
  decides and gives the reason when it does not take a key, and sends the slider step commands through `RemoteVolumeTarget` (`MainDataSource`). The media session does not
  change. See `.claude/volume-control.md`.
- **Play history**: the server sends `playlog_updated` to all users. Ignore an event with the
  `userid` of a different user. A null `userid` applies to all users. The home screen loads its
  rows again 1.5 s after the last event, like the web app.
- **Episode numbers**: an episode subtitle starts with "S2 E5", or with "E5" if the episode has no
  season. `EpisodeNumberFormat` (`model/client/items/`) holds the templates, and `subtitleWith` makes
  the subtitle. The phone gets the templates in `localizedSubtitle`. Android Auto and CarPlay load
  them once (`AutoLibrary`, `MediaSessionStrings`, `CarPlayStrings`), because their item builders are
  synchronous. Do not format the label in a different place.
- **Genre page**: `ItemDetailsScreen` loads `music/genres/overview` for a `Genre`. The server sends one row for each
  media type: artists, albums, tracks, playlists, radio, podcasts and audiobooks. Each row gets its own tab
  (`GENRE_TABS`), in the order of the server. The page shows only the tabs that have items. If no row has items,
  the page shows the Artists and Albums tabs with the empty or error text. Each row holds 25 items at most, and
  the page has no "View all".
- **Episode page**: `ItemDetailsScreen` opens a `PodcastEpisode` (`music/podcasts/podcast_episode`, every server 2.x).
  The header shows the podcast name, which opens the podcast, the played state, and the playing time. The
  "Other episodes" tab (`ItemDetailsTab.OTHER_EPISODES`) lists the podcast episodes without the open one, with
  the sort of the podcast page. The menus reach the page with "Go to episode" (`navigationOptions`). The page
  shows the `description` as "About this episode". From schema 81 (`supportsEpisodeTranscript`, server 2.11),
  `LyricsRepository` (`data/repository/`) loads `music/podcasts/podcast_episode_transcript` once for each
  episode in an app scope and keeps the last answers, because the page and the player ask for the same
  episode. The answer is a `[text, cues]` tuple, and `transcriptOf` (`model/client/Transcript.kt`) makes a
  `Lyrics` from it, so `LyricsSheet` shows a transcript with the lyrics timing and offset. The page keeps it
  in `State.lyrics` and offers "Transcript" in the menu once it is loaded. The expanded player loads the
  transcript of the current episode and shows it behind the lyrics button. An episode whose provider reports
  `has_transcript` false is not asked. The page has no steppers and no hide-fully-played filter.
- **Bookmarks**: from schema 102 (`supportsBookmarks`, server 2.11), a user can bookmark a position in an
  audiobook or a podcast episode. A bookmark belongs to one user and one copy of the item. Its position fits
  that copy only, so a bookmark plays and seeks on its own copy. `BookmarkRepository` (`data/repository/`)
  loads `music/bookmarks` and sends `music/set_bookmark` and `music/remove_bookmark`. A set to the same start
  renames the bookmark. The server sends `bookmarks_updated` with the uri of the copy after each change, from
  any client. `observe` loads the list again on that event and on each new session, so a write needs no local
  update. A server error goes to the error bus, which shows it.

  The user can rename and delete a bookmark (`Bookmark.editable`) only with `library.write`, and only if Music
  Assistant (`stored_by_music_assistant`) or a provider with the `*_bookmarks_edit` feature keeps it.
  `chapterListRows` puts each bookmark under the last chapter that starts at or before it, like the web
  frontend. An item with more than one copy (`chaptersFitBookmarks` false) puts all bookmarks after the
  chapters, because another copy can have chapters of its own. On the item page, the chapters tab lists the
  rows. An episode without chapters gets the tab for its bookmarks. `ChapterFilter` gives the chips All,
  Chapters and Bookmarks when the item has both kinds. All shows only while the chapters fit the bookmarks.
  A tap plays the copy of the bookmark with `start_position`.

  The expanded player loads the bookmarks of the copy that streams (`QueueTrack.provider` and
  `streamItemId`). The queue shows them among the chapter rows of the current item (`QueueRowLayout` nested
  rows), and a tap seeks. "Add bookmark" takes the position at the tap, in whole seconds, and the name dialog
  suggests that position. The button uses the lyrics slot right of the transport controls. If the lyrics or
  the transcript use the slot, "Add bookmark" is in the player menu instead. The add, rename and delete dialogs go through
  `PlayerDialogRequest`. The car surfaces and the seek bar show no bookmarks.
- **Track lyrics**: `LyricsRepository` (`data/repository/`) provides track lyrics and episode transcripts.
  Item Details and Now Playing use the same results and pending requests.
  Use lyrics from track metadata when available. Otherwise, request lyrics from the server.
  The server selects the lyrics provider. The expanded player shows the Lyrics button when lyrics are available.
  A delayed response cannot replace lyrics for a different track.
  Requests continue when the user changes screens. A failed request can be tried again.
  The lyrics sheet of the player closes when the current item changes (`PlayerDialogRequest.Lyrics.itemId`).
  A `pinned` request keeps it open from item to item, and an item without lyrics shows "No lyrics".
  Unpinning anchors the request on the current item again. The sheet has no player controls.
- **Seek bar waveform**: `audio_analysis/wave_form` gives 1800 RMS bins (0.0 to 1.0) for the whole track,
  or null if the server has no analysis. The command needs schema 36 (`supportsWaveform`). The request
  uses the stream ids (`StreamDetails.item_id` and `provider`), because the server stores the analysis
  under them. `QueueTrack.waveformKey` gives the key, and it is null for an item that is not a track,
  like in the web frontend. `WaveformRepository` (`data/repository/`) keeps one waveform for each queue: the
  waveform of its current track. A load for a different track replaces it, and the repository drops an
  answer that comes after the queue changed its track. So the waveform of a playing track always stays.
  The load runs in an app scope. The expanded player loads it only while the local setting
  `SettingsRepository.showWaveform` is on. The setting is off by default and the player menu has the
  toggle. The setting is not the `show_waveform` preference of the web, because a user can want the
  waveform on one surface only. `WaveformTrack` draws the bars in the slider track. A disabled timeline
  keeps the plain track.
- **Timeline labels**: in the expanded player, an audiobook with chapters shows a chapter pill beside the
  speed badge. The pill sets the server preference `audiobook_chapter_progress` with
  `UserPreferences.setChapterProgress`. The web frontend uses the same preference. The preference also
  controls the chapter jumps of Next and Previous, like in the web frontend. The server sends no event
  for a preference change. So `MainDataSource` reads `auth/me` again on each app foreground, and a change
  from the web shows then. A tap on the end label shows the time left instead of the duration
  (`TimelineEndLabel`, a local setting for all players). A stream without an end has no time left, so
  its label does not change.
- **Keep screen on**: the badge row of the expanded player has a "Screen on" pill. `PlayersPager` owns
  the flag, one for all pages, and it is never stored. A tap on the off pill opens
  `PlayerDialogRequest.KeepScreenOn`, and `KeepScreenOnDialog` warns that the device stays unlocked and
  that the lock ends with the expanded player. Only Continue sets the flag. A tap on the on pill clears
  it at once. The collapse clears the flag, and the pager composes `KeepScreenOn` (`ui-utils`) with
  `expanded && keepScreenOn`, so the lock cannot outlive the expanded player. The composable holds the
  window flag on Android and the idle timer on iOS, and releases it when it leaves the composition.
  `KeepScreenOnTest` checks the window flag through the dialog and the collapse.
- **Queue origin**: `QueueTrack.origin` is the container that the item was played from, from server
  2.11. It is null on an older server, for a single track and for a live stream. The stream details
  dialog shows it. It opens the container only if `opensItemDetails` is true. Add a type to
  `opensItemDetails` when `ItemDetailsViewModel.getItemById` loads it.
- **Player sources**: a player can play a source that is not its queue: a live input (Spotify Connect, AirPlay,
  the device audio source) or an input of the device (a TV input). `Player.sources` holds the `source_list` of
  the server, and `Player.activeSource` holds the id of the active source. The queue of the player is the entry
  with the player id. `Player.externalSource` is the active entry if it is not the queue. `Player.activeSourceEntry`
  is the listed entry of the active source, or of the queue if no source is active. A sync child names the queue of
  its leader, which is not in its own list, so it has no external source. A uri that the server does not list
  becomes a passive entry with no controls, so the player offers Stop only.

  `PlayerData.canPauseContent` reads the flags of that entry too: a queue whose source reports
  `can_play_pause = false` (a Web Broadcast station) offers Stop like the web app. A radio stream stays Stop
  even when its queue reports that it can pause.

  A player on an external source has no queue. `mergePlayerDataList` gives it no queue, also not the queue of
  before the source. The controls follow the flags of the source, like the web frontend. `transportState` and
  `mainTransport` (`PlayerControls.kt`) are the one place for the buttons: `canPlayPause` gives Pause or Stop,
  and `canNextPrevious` gives the skip buttons. A stopped source that is not passive accepts Play, because the
  server selects it again. `PlayerData.canSeekContent` gives the seek rule to the timeline and to the Android
  media session. The page shows the source name as the title if the media has no title. The position of an
  external source comes from `current_media` of the player (`PlayerMedia.timing`), because the source has no
  queue. `externalSourceTimings` gives it to `PlayerPositionTracker.setSource` under `Player.sourcePositionKey`,
  which is not a queue id. Read the position of a player with `PlayerData.positionKey`, which covers the queue
  and the external source. The timeline and the Android media session read it. The position uses the server
  time of the report, so a wrong device clock moves it. The iOS lock screen shows no position for a source.

  The menu of the expanded player has "Select source" (`Player.sourceChoices`): the entries that are not
  passive and the active entry, sorted by name. The entry shows only if the list has more than one choice and
  the player is not a sync child. The local player and the target of a device audio share get no entry. A
  choice sends `PlayerAction.SelectSource`, which is `players/cmd/select_source`. The player id selects the
  queue again. The car surfaces have no picker. An older server makes a live input the current queue item
  (`AudioSource`), and that path does not change.
- **Queue end**: when a queue plays to its end, the server keeps `current_index` and `current_item` on
  the last item and sets `ended` (every server 2.x that the app supports). `QueueInfo.activeItemId` gives
  null for an ended queue. The queue list marks every row as played and shows "Playback finished". Use
  `activeItemId`, not `currentItem`, to find the row that plays now.
- **Queue sections**: from schema 133, the server marks each item that Autoplay adds
  (`QueueTrack.addedByAutoplay`). The server adds the items of the user before the Autoplay items, so the
  Autoplay items are the tail of the queue. `autoplaySectionStart` (`QueueSections.kt`, `ui/compose/home/`)
  finds the first Autoplay item after the current item. It counts an item only if the item before it is
  loaded, because the queue loads in pages. The queue list shows the "Next: Autoplay" label row before
  that item and dims each upcoming Autoplay item. An endless mix (`isDynamicPlaylist`) has no section,
  because the server does not mark its items. A move makes an item the user's, on the server and in
  `QueueItems.moved`. Like the web frontend, a drop has no section limit. An item of the user that the
  user drops among the Autoplay items plays there, and it stays when Autoplay goes off, because the
  server removes only the marked items. "Move to end" sends `player_queues/move_item_end`,
  which puts the item before the Autoplay items. The last row says what happens when the queue ends
  (`queueEndNote`). It reads `QueueInfo.autoplayState`, which the Autoplay badge also reads. The bar above
  the list names the containers of the current item and of the upcoming items of the user (`origin`).
  For an endless mix, the bar names its seeds (`QueueInfo.sources`). The car surfaces show no sections.
- **In-list filter**: `List.clientFiltered(query)` (`model/client/QueryFilter.kt`) filters loaded
  items on the client. Derive the visible list as raw → filter → sort in one place.
- **Announcements**: `AnnouncementRepository` (`data/announcement/`) runs both kinds in an app scope,
  because the server answers only after playback. Text uses `players/cmd/play_announcement` with
  `message`. Voice has no upload endpoint: raw s16le PCM streams live over `/live_announcement`
  (WebSocket) or the `live_announcement` data channel (WebRTC). Closing the link ends the clip, so
  never cancel a session early. The platform microphone is the `MicrophoneCapture` Koin binding.
  Both platforms record with no voice processing. Android uses `VOICE_RECOGNITION`, because
  `VOICE_COMMUNICATION` cuts the speech band. Phones record speech at different levels, so the
  Speak tab has a microphone boost from 0 to +24 dB (default +12). `applyMicGain` applies it to each
  frame, with a soft limiter above about −2 dBFS. The boost and the last tab of the dialog are local
  settings (`SettingsRepository`). The chime switch is also a local setting for all players. Until
  the user changes the switch, the dialog shows the `tts_pre_announce` value of the player.
  The dialog loads the player config once (`PlayerAnnouncementConfig`). The server clamps a custom
  volume into `announce_volume_min` and `announce_volume_max` (15 and 75 by default), so the slider
  shows that range only. Before server 2.11 (`SERVER_2_11_SCHEMA`), the server ignores a custom
  volume when `announce_volume_strategy` is `none`, so the dialog disables "Custom volume" and
  tells the user why. From 2.11, the server applies a custom volume under `none` too.
- **Device audio source**: on Android 10 and newer, the app sends the audio of other apps to the server, and the
  server plays it on a player. The device is then a live input: the local player offers the Sendspin `source@v1` role
  on its own connection, only while a share runs. `DeviceAudioShare` (`data/share/`) is the platform capture, and
  `DeviceAudioSource` gives its `SourceConfig` to `LocalPlayerAdapter`. iOS has no playback capture.

  `DeviceAudioRouter` owns a share. Only the server starts the stream. So the router waits until the server accepts the
  source, then sends a `PlayRequest` for the source uri (`sendspinSourceUri`) through `PlayDispatcher`. The server
  lists a client as a source only after the first `client/state` of the client. Before that, the server cannot find
  the source uri and rejects the play request. So `SourceStatus.Ready` comes only after the module sent that report.
  The report and the play request use different connections, so the router also asks the server with
  `music/verify_item_uri`. It sends the play request only after the answer is true. If the answer stays false for
  5 s, the share ends.
  The revision of the role follows the wire of the endpoint: `WireVersion.SPEC_1_0` (server 2.10.7 to 2.10.13) has
  the rc1 shape, with the `source@v1_support` object in `client/hello` and a `start` without the `playback`
  activity, and `SPEC_1_0_RC2` has the current shape. A refusal ends the share, because no other shape can change
  the answer of the server. A share ends when the user stops it, when the
  system ends the capture, when the server stops the stream, or when the audio link drops. Under both dialects the
  module reports a silent input as `absent` (`PlayerState.Connected.sourceSignal`), and the server stops the source after
  a minute of it. The router then ends the share with `DeviceAudioShareEnd.Silence`. The roles go in
  `client/hello`, so the start and the end of a share restart the audio link.

  The server keeps the device as the active source of the target after a stop. So the end of a share sends
  `players/cmd/select_source` with the id of the target, and the target gets its queue again. While a share runs,
  `LocalPlayerAdapter.wantsSession` is true, because the user is then in the app that plays, and the share needs
  the MA session.

  Find the feature from the provider list (`sendspinSourceInstanceId`), not from the schema: the `sendspin_source`
  plugin, or a `sendspin` provider with the `audio_source` feature. The role needs a spec wire (`WireVersion.isSpec`).

  On Android, `DeviceAudioShareService` (type `mediaProjection`) holds the projection, and `PlaybackCapture` records
  with `excludeUid` of the app, so the local player never feeds the source. The service mutes the media stream for the
  share, because the device plays the audio about 2 seconds before the player. It unmutes the stream at the end. The
  start needs the record permission and the capture consent for each share (`rememberDeviceAudioShareLauncher`).
  `DeviceAudioShareDialog` tells the user first. A refusal starts nothing.

  `DeviceAudioShareUi` gives the UI rules. The menu of the expanded player has "Play device audio here". The device
  and a group that has it are not a target. The entry is disabled while the local player plays. While a share runs,
  the menu has "Stop device audio", and `SharedDeviceInfo` covers the local player page. The artwork of the
  target shows `DeviceAudioIcon` instead of the type icon. The target comes from the server:
  the player whose
  active source is the source uri, or the queue whose current item is the `AudioSource` with that uri.
- **Room correction**: the feature is in the `:room-correction` module. See `.claude/room-correction.md` for the
  session, the microphone and the ports that the app implements. `Request.showsOwnError` keeps the error of a
  `room_correction/` command off the shared `ErrorMessageBus`, because the page shows it.
- **AI Radio**: The client supports server schema 88 and higher only (`supportsAiRadio`). Both gates,
  `MainDataSource.aiRadioAvailable` and `aiRadioQueueDjAvailable`, need it. A station is a finite
  Radio item (`ai_radio://radio/<station_id>`, `ServerAiRadioStation.uri`). Play it through
  `PlayDispatcher` like any radio. There is no start, stop or status command. A station with
  `is_endless` false and `is_dynamic` false has a fixed tracklist
  (`RadioStation.hasFiniteTracklist`). The radio page loads it with
  `music/radios/radio_tracks` into the Tracks tab.
  An endless or dynamic station gets no Tracks tab. A missing `is_endless` means
  true. The Versions tab loads `music/radios/radio_versions`. The server also
  mirrors each show into the library as a Radio row. The Radio lists hide these
  rows (`isAiRadioShow`), because the AI Radio section lists them. The `ai_radio` plugin
  sends `provider_event` refetch hints (`object_id` `ai_radio`). The hints have no state, so re-read
  the endpoint that the hint names. `AiRadioRepository.changes` maps the hints to `AiRadioChange`.
  It also sends `RESYNC` when the command session comes back, because the server does not send
  again the hints that the client lost. The queue DJ menu (`QueueDjViewModel`) and the stations
  screen show their cache and use only these changes. A show on a queue does not lock the queue DJ.
- **Watch link**: the watches cannot sign in or speak WebRTC, so the phone hands its watch app the
  address and the token of its own direct session. `WatchConfigPublisher` (`watchlink/`, shared)
  maps the session to a `WatchLinkState` (`watch-contract` module, the wire format both watches read):
  `Configured` (host, port, tls, basePath, token, serverId) for a signed-in direct session,
  `RemoteOnly` for a WebRTC session, and `SignedOut` on a sign-out. It sends only when the session
  says something new (`distinctUntilChanged`): a reconnect, a background teardown, an error or a
  failed auto-login that keeps the token (`SavedToken.KEEP_AND_RETRY`) say nothing, so the watch
  keeps the last state. The platform `WatchLink` keeps the last state too, so a watch that was off
  gets it when it comes back. On Android, `WearDataLayerLink` (the `play` flavor of `androidApp`) puts the state in a Wearable Data Layer
  item (`WatchLinkContract.DATA_PATH`). The Data Layer delivers it only to an app with the same
  application id and the same signing key, and encrypts the phone-to-watch link. The token-bearing
  `Configured` goes out only while a reachable node declares `WatchLinkContract.WEAR_CAPABILITY`
  (`CapabilityClient`), that is, has the watch app installed; the link keeps the last state and
  publishes it again from an `OnCapabilityChangedListener` when the watch app appears. The token-free
  `RemoteOnly` and `SignedOut` always replace the item, so a sign-out clears the token whether or not
  a watch is reachable. iOS binds no `WatchLink` (a no-op fallback); the watchOS `WatchConnectivityLink`
  ships with the watchOS companion app.

## Session Lifecycle

- `api/SessionMachine.kt` holds the connection lifecycle of the MA session. `transition` is a pure
  function: it takes the `Lifecycle`, the `SessionState` and one `SessionEvent`, and it gives the next
  `Lifecycle` and a list of `Effect`. Add or change a lifecycle rule there, and add a test to
  `SessionMachineTest`.
- `KtorServiceClient.dispatch` runs the transition and the effects under one lock, on the thread of
  the caller. So a caller sees the new state before it continues. Many callers need this, for example
  Android Auto, CarPlay, the local player queue and `LocalPlayerEndpoints`. Do not move the lifecycle
  to a separate coroutine. An effect must not suspend or block.
- `Publish` comes before `FailAll` in each transition. A request that fails must find the session
  not ready, or the command queue sends the request again on the dead socket.
- Each transport has a generation number (`Lifecycle.gen`). The machine ignores a transport event
  or a watchdog event with an old number.
- The auth fields of `ConnectionData` are not part of the machine. The client changes them in place.
- **Session origin**: `SessionOrigin` (`utils/ConnectionData.kt`) is the `server_id` and the `user_id`
  of a signed-in session. A re-connection has the same origin, so the cached data stays. Another
  origin is a switch of the server or of the user, and the cache of the old session goes.
  `MainDataSource` reuses `Stale` players only for the origin of the data (`cachedOrigin`), and
  calls `clearAllData` for another one. A repository that keys a map by an item id, a queue id or
  a player id empties it on `sessionState.originChanges()` (lyrics, waveforms, Sendspin delays),
  because an id is unique on its server only. The screen ViewModels live with their top-level
  navigation entry (`rememberViewModelStoreNavEntryDecorator` in `TopLevelNavRoot`), so a new
  session gets new ViewModels. The Main entry serves one origin (`Nav.Main.origin`): a reconnect
  that lands on another origin replaces the entry, because the same address can answer as another
  server. A seamless reconnect keeps the screen and the ViewModels. The first manual sign-in of
  a server while the Sendspin player is off pushes `Nav.Settings(sendspinOnboarding = true)` above
  `Nav.Main`, so the local player settings open first; the server is then marked as seen, so this
  happens only once per server (see `.claude/settings-screen.md`).
- **Known servers**: the app keeps one token for each server and user (`SettingsRepository.getToken`),
  and the users of each server (`knownUsers`). A logout keeps the token, so the user can sign in
  again from the Known servers list with one tap. `ServerSwitcher` (`connection/`) ends the session,
  connects the route and lets the saved sign-in run. See the "Known servers" section of
  `.claude/settings-screen.md`.

## HTTP Clients

- Get every `HttpClient` from the Koin `HttpClientFactory`. Do not call `HttpClient(engine)` directly.
- Android (`AndroidHttpClientFactory`): OkHttp with the KeyChain client certificate that the user selected
  (`SettingsRepository.clientCertificateAlias`), for mTLS. Trust stays the platform default, so the network
  security config applies. All clients share one connection pool. A certificate change evicts that pool.
- iOS (`IosHttpClientFactory`): Darwin. `handleChallenge` answers a client-certificate challenge with the identity
  in `KeychainClientIdentity`, only while `clientCertificateAlias` is set. The Darwin engine owns its session pool,
  so `KtorServiceClient` makes a new client when the certificate changes.
- `create(WebSocketPing.OFF)` gives a client whose engine sends no WebSocket ping. On Android, OkHttp fails a
  socket whose pong comes later than the 10 s ping interval. The MA session keeps the ping, so a half-open socket
  fails within about 20 s. The Sendspin audio link (`SendspinLocalPlayerFactory`) takes none: the send-ahead burst
  of a stream start delays its pong past 10 s on a slow link, and the clock probes of the module watch that link.
  The module installs its WebSockets plugin without a ping for the same reason, so the Darwin link has none either.

## Artwork Loading

- **`ArtworkRepository`**: Single owner of artwork fetching, disk caching, freshness, and concurrent-request deduplication. Shared by all platforms.
- **Compose and Android media**: Use the singleton Coil loader. Its artwork adapter resolves through the repository; Coil owns decoding and decoded-memory caching, not a second disk cache.
- **CarPlay and iOS Now Playing**: Use `KmpHelper.loadArtwork` through the shared `NativeArtworkLoader` adapter. Kotlin owns one cancellable coroutine covering fresh-token lookup and body loading; it accepts a synchronous Swift cache probe after token resolution, so a versioned native decoded-image hit skips the body entirely. Swift owns the bounded shared `NSCache` (including decode and presentation); only reusable repository results are inserted under the token identity-plus-digest key.
- **WebRTC**: Uses the same repository through the existing HTTP proxy. Cache identities include the server ID so synthetic URLs cannot collide across servers.
- **Cache identity**: Decoded-image keys include the content version. Decode-failure eviction targets only that version, never a newer replacement.

**Key rule**: Route new artwork consumers through the shared loader or bridge. Do not add independent downloads, disk caches, or URL-only caches that bypass repository freshness.

## Compose Guidelines

- Material3 components
- Extract reusable composables to `ui/compose/common/`
- Use `remember`/`derivedStateOf` for computed values
- Split large composables into smaller files by meaning
- Previews only when explicitly requested
- **Theme**: `ThemeSetting` (`ui/theme/`) is the System, Light or Dark choice, a local setting (key `theme`). Get the
  darkness from `ThemeSetting.isDark()`. Do not call `isSystemInDarkTheme()` in a screen, because it ignores the choice.
  `SystemAppearance` gives the choice to the platform. On iOS it sets the style of the windows. With System, the style
  must stay unspecified, because Compose reads the system theme from the window. On Android it sets the system bars.
  `enableEdgeToEdge` applies the system theme to the bars again on each configuration change, so `SystemAppearance`
  adds a later child to the decor view that applies the choice after it. The Android launch window is always light.
- **Accent color**: `AppTheme` takes an `AccentColor` (`ui/theme/AccentColor.kt`). `DEFAULT` keeps the hand-made schemes in
  `Theme.kt`, so a user who does not touch the setting sees no change. A seeded entry makes a Material 3 tonal spot scheme
  with MaterialKolor, and `WALLPAPER` reads the Material You scheme (`wallpaperColorScheme`, Android 12 and newer, null on
  iOS). `withPrimaryGroupOf` copies only the primary roles and the surface tint into the default scheme. The secondary,
  tertiary and neutral roles never change, so the favorite heart (`favoriteTint`, tertiary) and the surfaces keep their
  colors. The settings picker (`AccentColorSection`) shows one
  swatch for each accent that `accentColorScheme` can give on the platform. CarPlay tints its browse icons with
  `accentPrimary` through `KmpHelper.carPlayAccent`, read on each connect.
- **Sidebar sections**: the sidebar has three sections: Explore (Discover, Search, Browse), Library and System.
  `LibraryCategoriesViewModel` stores one config for all categories, which includes Browse. Browse can be hidden
  but it does not move, like in the web frontend. In edit mode, a `Section` with `reorderable` gets drag handles,
  and an item moves only inside its section. Only the Library section is reorderable. The editor sends a
  `SidebarEdit`, and `applySidebarEdit` saves it. A category that the server hides (AI Radio, Party) keeps its slot.
  Party sits in System and can be hidden like Browse. The car tabs never hold it.
- **Device chrome**: `DeviceChrome` (`ui-utils`) is the window geometry that the platform reports. It holds the area
  of the system vertical bar, the hinge of a book-style foldable and the fold. Read it from `LocalDeviceChrome`, which
  `App` provides. Only iOS gives a value, from iOS 27.1 (iPhone Duo). The probe in `ContentView.swift` reads it from
  UIKit and writes it through `DeviceChromeBridge`, and `MainViewController` gives it to `App`. UIKit sends no
  notification when the reserved regions change. So the probe reads them after a layout pass, a safe area change, a
  hinge update or a scene change. It also reads them when the vertical bar edge trait changes. After a signal it reads
  them 4 times a second for 2 s, and each new signal makes this time longer. After the app starts and after a return
  to the foreground, it reads them for up to 10 s. A read while the scene still reports the background state can end
  this time early. Then the 2 s after the scene activation apply. A signal can be missed. So a window that had a hinge
  region or a vertical bar also gets a backup read. Its nominal interval is 2 s. The real delay also depends on the
  timer tolerance (0.5 s) and on the main thread. A later read without a hinge or a bar does not stop the backup read.
  The probe reads only while the scene is in the foreground, and once when the scene starts to enter the foreground.
  In one test series on iPhone Duo (iOS 27.1), the hinge sent updates during each movement. The series did not show
  if the hinge can miss an update. On other devices each value is null and the layouts do not change. A test gives a
  value with `App(deviceChrome = …)` or `LocalDeviceChrome`.
- **Item artwork**: `MediaArtwork` (`ui/compose/common/items/`) draws the artwork of every item but an artist:
  a square with 8 dp corners and the type icon as the placeholder. `AppMediaItem.defaultIcon` gives the icon
  of each type. An artist is a circle (`ArtistImage`), and its grid labels are centered. Do not add a custom
  shape or an overlay for a type. A grid tile puts the badges 2 dp inside the artwork, one for each corner:
  the type at the top start (not on an artist), the explicit mark at the top end, the provider icon or the
  favorite heart at the bottom end, and the played state at the bottom start. The item page header has the
  same corners without the type. A row image has no badge, because it is too small. A row shows the badges
  in a line under the labels (`RowBadges`, the `badges` slot of `RowItem`): type, provider or favorite,
  explicit, played state. The AI Radio station row shows the category icon in that line.
  An artist has no type badge, because its round image tells the type, and its provider icon or favorite
  heart sits at the bottom center of the circle, in the grid and in the item page header.
  The type chip of an item that plays on tap (`AppMediaItem.playsOnTap`) is filled, and the chip of an item
  that opens its page is translucent.
- **Stacked rows**: `CategoryRow` (`ui/compose/common/items/`) shows a row of tap-to-play items as list items, two
  in each column. The other rows show one row of grid tiles. A tap-to-play item is a track, a podcast episode or a
  radio station (`playsOnTap`). An audiobook is not a tap-to-play item, because its tile opens the item page. The
  stacked items are the `ViewMode.LIST` items (`RowItem`). A row title has one line, so both items of a
  column have the same height. A column is 70% of the row width, and 360 dp at most. Each stacked item has a card
  background: `surfaceVariant` at 30% alpha, with the shape of the `RowItem` ripple.

  The placeholders that show while a row loads are always grid tiles. So a stacked row gets shorter when its items
  load, and the rows below it move up. This is a known limit.

- **Multi-select**: a screen that gives an `ItemSelection` through `LocalItemSelection` gets
  "Select multiple" at the top of the menu of a track row and of a podcast episode row
  (`PlayableItemWithMenu`). These screens give one: the album, artist, playlist, podcast and episode
  pages, and the artist "View all" list of tracks. A track and an episode can be in one selection,
  because the bulk actions apply to both in the same way. Other rows (a radio station, an audiobook)
  are not selectable. While the mode is on, a tap selects or deselects an item, and a long press does
  nothing. A row that is not selectable ignores taps and long presses. An item without a uri, or that
  does not play, cannot be selected.

  `SelectionBar` replaces the top bar of the screen. It shows the count, "Select all", the actions
  menu and a cancel button. Back ends the mode. "Select all" selects the items that the screen shows,
  in list order. Each screen gives them once with `SelectableItems`, at a level that stays in the
  composition when the list scrolls. The button shows only while a shown item is not selected.

  The menu has the five queue options and "Add to playlist" (`resolveSelectionActions`,
  `library.write`). A queue option sends all items in one `play_media` request, and "Add to playlist"
  sends one `add_playlist_tracks` request. Both keep the order of selection. There is no bulk "Mark
  played", because the server has no bulk command for it. An action ends the mode. The mode also ends
  when the last item is deselected.

  `SelectionKey` says which rows are the same item. A playlist can hold one item more than once, so
  its selection keys on the server `position`, and the other lists key on the uri. On an editable
  playlist, the menu also has "Remove from playlist". It asks for a confirmation, then it sends all
  positions, each with the uri of its item, in one `remove_playlist_tracks` request. The server removes
  them from the highest position down, so each position stays correct. The uris let server 2.12 queue a
  removal while another one is in progress. Without them it refuses the second removal. Server 2.11
  refuses a removal if a position does not hold its uri. Spotify removes by uri, so it removes every
  copy of a track.

  The server removes the tracks in a background task, after the answer. When the task ends, and when it
  refuses a removal, it sends `media_item_updated` for the playlist. `ItemDetailsViewModel` then loads the
  tracks again (`reloadPlaylistTracks`). The list stays on screen during the load and after a failed load.
  A dynamic playlist does not load again, because each load gives a new sample. If the new list does not
  hold a selected item at its position, the selection of that item ends (`ItemSelection.retainListed`). The
  check uses the list without the text filter, so an item that the filter hides stays selected.

## State Management

```kotlin
// ViewModel
class FeatureViewModel : ViewModel() {
    private val _state = MutableStateFlow(FeatureState())
    val state: StateFlow<FeatureState> = _state.asStateFlow()
    
    fun onAction(action: Action) {
        // Update state
    }
}

// Composable
@Composable
fun FeatureScreen(viewModel: FeatureViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Render UI
}
```

## Error Handling

- Use sealed class/interface for result types
- Display errors via Toast or inline error states
- Log with context: `Logger.withTag("Component").e { "message" }`

## UI Architecture

- `HomeScreen` and `HomeScreenViewModel` (`ui/compose/home/`) are the main screen and its ViewModel. Use them as
  the reference for architecture patterns.
- Add dependencies of `HomeScreenViewModel` in `SharedModule.kt`.

### Sendspin Integration

The built-in player is the `:sendspin-kmp` Gradle module (`io.music_assistant.sendspin`), published as `io.github.music-assistant:sendspin-kmp` (see `sendspin-kmp/README.md`). The module is pure Kotlin Multiplatform. It has no Compose and no Koin dependency, and it is fully unit-tested with fakes.

**Public surface** (package `api`):
- `SendspinPlayer(config: StateFlow<LocalPlayerConfig?>, deps, scope)` creates the player. A `null` config disables it. There is no start or stop call.
- `state: StateFlow<PlayerState>` is `Disabled`, `Connecting`, `Connected`, `Reconnecting`, or `Failed`. `Connected` carries the player id, the server name, the clock quality, and the audio status.
- `events: Flow<PlayerEvent>` carries `PlaybackStarted`, `PlaybackStopped(cause)`, `ServerRefreshNeeded`, `FocusRegained`, and `Warning(code)`.
- `hold(held)` is the local pause. While held, the player is silent and discards the audio that it gets, with no server round trip. `LocalPlayerAdapter` holds on every local Pause. It releases on every play intent: a local Play, Next, Previous or seek, a `PlayDispatcher` request or a queue-item tap for the local player. When the server reports that the player is not playing, the adapter calls `releaseHoldAtStreamEnd()`. The player then stays silent until that stream ends, because server 2.12 reports the pause first and streams a fade-out of the pause for up to about 3 s after that. A stream on a new connection also releases the hold. A play intent in that time does not release it, because the server runs the command after the fade-out. A server report that the player plays releases it at once. A `stream/start` while held gives `StreamStartedWhileHeld`, and the adapter sends the pause again. A Play that releases a hold sends a pause before the play, so the server starts a new stream. `LocalCommandQueue.sendOrDrop` sends Play, Next, Previous and seeks. It waits up to 10 s for the session and for the queued commands, then it sends the command or drops it. It never queues them. A Play (`DropWait.WHILE_RECONNECTING`) waits longer while the session and the player are on their way back, up to 30 s, because a network that wakes up can need more than 10 s and a late resume is better than a dropped one. It stops at once when the session or the player stops. A late skip or seek would move playback that the user no longer expects, so these keep 10 s. The Play stays pending (`PlayerData.pendingPlay`, the spinner) for its whole wait, so a second tap resolves to a Pause, which drops it. The command queue counts Pause and Stop, and the adapter takes the count when the Play is given (`pauseMark`), so a Pause before the launch runs still drops it. The 10 s confirmation timeout of the spinner starts when the Play is sent, and a dropped Play clears the spinner. The waiting Play is one field, `LocalState.waitingResume`, changed in atomic updates only. While it is set, `localPlayerData` shows a pending Play and `wantsSession` is true, whatever the server reports, so no server update can hide it. The pause that answers `StreamStartedWhileHeld` keeps it. A user's Pause replaces it at once, so a Play after that Pause waits on its own. A second Play while one waits is ignored: the media session shows "paused" during the wait, so an earbud, the notification or a car sends Play again, and two Plays would restart the stream twice. For the same reason an earbud cannot cancel a waiting Play; the in-app button can. A focus loss (a call) cancels a waiting Play like a pause, and the focus regain plays again. A `Starved` stop (the buffer ran dry while the audio link was down) is the same local pause, and the player never resumes on its own. The adapter reports `wantsSession` while the player plays, while a Play waits, or while a hold waits for the server, so `MainDataSource` keeps the MA session alive: it stays `Reconnecting` instead of `Disconnected.Backgrounded` until the server confirms the pause.
- `checkConnection()` asks for a connection check. `LocalPlayerAdapter` calls it on each app foreground (`ServiceClient.foregroundEvents`) and when a new underlying network link becomes available. A long background can leave the player in a 30 s backoff, or on a dead link that the clock probe finds only after about 20 s. After a check, a waiting reconnect starts at once from attempt 0. A connected player sends a probe burst at once. While the bursts after a check stay silent, the next burst starts with no wait, so a dead link ends after 3 silent bursts (6.6 s). A burst always has 8 probes, as the spec needs. After a probe gets no reply in 1.5 s, the next probes wait 100 ms for a reply, so a silent burst lasts 2.2 s. A burst is silent only if no frame from the server arrived in it: audio is life, so a slow link that delays the replies behind a send-ahead burst stays up. Without a check, the stall tolerance does not change. A check during a connect attempt ends the backoff that follows the attempt.
- Server-started playback: the audio link lives with the process, so the server can start a stream on the phone while the MA session is torn down in the background. `wantsSession` then calls `onPlaybackActive`, which reconnects a `Backgrounded` session like a car host does, so the events arrive and the app shows the playback. Android starts the media service on the next foreground, because Android 12 forbids a foreground-service start from the background, and the OS may kill the process before that. Local commands need the MA session and a `Connected` player, because the server drops a command for a player it cannot reach: the command queue waits for both. `prepareQueue(queueId)` is the one entry for a play intent that is not a `PlayerAction` (`PlayDispatcher`, a queue-item tap): for an owned queue it lifts the hold and waits for the connection.
- The server hides the phone by default (`hide_in_ui`), so `MainDataSource` looks the local player up in the full `players/all` list and forwards its server state to the adapter whether or not the server lists it (`forwardLocalPlayer`). `LocalPlayerAdapter.ownsQueue` names the local player by its id, its own queue id, or the queue it is synced to, and every queue event for one of these goes to the adapter. `mergePlayerDataList` builds the local entry from the adapter only, with its sync parent from its own server state. Only a listed player is a child candidate or offers children. So a server user who un-hides the phone can group it from the web, and the app then offers the phone in every group dialog and lets it lead a group (`SelectPlayerSheet` shows its group button). A hidden player (`hide_in_ui`) is in no list, but `MainDataSource` keeps it (`Player.isEnabled`): the group dialog of its leader shows it while it is a member, so that it can leave the group.
- Ports the app implements: `AudioSink`, `DecoderFactory`, `SendspinKeyStore`, and `Endpoint.WebRtc.openChannel`. The optional `VolumeControl` (`LocalPlayerConfig.volume`) lets the server set the device volume; the app offers it only with the opt-in setting (see `.claude/volume-control.md`). On Android the module has the sink, the decoders, the audio dispatcher (`sendspinAudioDispatcher`), the clock (`ElapsedRealtimeClock`) and the online flow (`connectivityOnline`), in package `io.music_assistant.sendspin.android`. That package uses `api` only. The app keeps `SettingsSendspinKeyStore`, because a different store would lose the existing player identity.
- The app depends on `sendspin.api` and the root factory only. Every other declaration in the module is `internal`, so the compiler rejects a new leak. The module compiles in explicit API mode. `sendspin-kmp/api/sendspin-kmp.klib.api` is the committed public API, checked by `checkKotlinAbi`; after an intended API change run `./gradlew :sendspin-kmp:updateKotlinAbi` (macOS). The Noise primitives are a private default of the composition root, not an app port.

**Internal layout**: `wire` (one parse per message), `transport` (one connection, no reconnect), `session` (Noise session on the caller's coroutine), `connection` (the single reconnect policy and the liveness watchdog), `clock` (the spec time filter over probe bursts), `audio` (byte-capped jitter buffer, scheduler, drift corrector), `player` (composition root). The packages `noise`, `identity`, `pairing`, and `management` are unchanged from the previous implementation.

**App side** (`composeApp`):
- `data/LocalPlayerAdapter` owns the player and everything about the MA player model: optimistic UI, the offline command queue, and server event reconciliation. `LocalPlayerFactory` builds the player from the platform ports (sink, decoders, key store), so a test gives the adapter a fake player (`LocalPlayerAdapterTest`).
- `data/LocalPlayerEndpoints` derives the endpoint from the MA session. A WebRTC session gets the data channel. A direct session gets the proxied WebSocket at `<wsUrl>/sendspin`, or the custom Sendspin server from settings. The proxy needs the `auth` message before `client/init`, so the endpoint carries the MA token. The custom connection sends the token only while "Sign in through Music Assistant" is on (`SendspinConnectionAuth`). Turn it off for a plain Sendspin server, because the spec does not let a client send a message before `client/init`. A reconnecting or backgrounded MA session keeps the last endpoint. Each Sendspin connection attempt needs a new data channel. From server schema 49 (`LABEL_ROUTED_CHANNELS_SCHEMA`), the app opens it in-band on the live peer, so the MA session continues. On an older server, or if the new channel does not open, the app renegotiates the peer connection. Two cases renegotiate at once instead of reopening, because a peer can stay connected while it carries no data, and every channel reopened on it then fails: a link that stalled after it was active for 60 s or more (`ChannelRequest.stalledAfterMillis`, which the module sets only after its liveness watchdog ended an active attempt), and a reopened channel on which the player never connected. A reopen still helps a young peer whose ICE settles, so a stall after less than 60 s reopens. A stall proves only that Sendspin went silent: if only the Sendspin side of the server stalls, the rebuild also interrupts a working MA session. This is accepted, because in the logs of issue #1584 the API channel stalled with it. A peer rebuild happens once until the player connects again. A restart for a new config (a settings change, a device audio share) starts a new run whose request carries no stall, so it reopens.
- Sinks and decoders: Android uses `AudioTrackSink` and `AndroidDecoderFactory` from the module. On iOS, `player/local/` holds `AudioQueueSink` and pass-through `IosDecoderFactory` (the native player decodes).
- The control plane stays on the MA REST API. Sendspin carries audio only: role `player@v1`, and role `source@v1` while the device audio is shared.
- Spec 1.0.0-rc1 says that every client offers the Pairing PSK method. On `SPEC_1_0`, `NoiseSession` offers and accepts the pairing PSK always. The stored `pairing_psk_enabled` flag of a 9.x `management/set-pairing-config` applies to `LEGACY_9` only.
- Only the Noise-encrypted protocol is supported. `supportsEncryptedSendspin(schemaVersion)` requires MA schema 45 or newer. A known lower schema produces `Endpoint.Unsupported`, and the player fails without opening a transport. A missing schema is inconclusive: endpoint selection permits a handshake rather than rejecting the server. An explicit unsupported wire version, and a `server/error` for an unsupported version or suite, fail terminally; network failures and handshake timeouts still retry.
- The module speaks three wire levels, `WireVersion` (`api`). `LEGACY_9` is aiosendspin 9.x (server 2.10.6 and older). `SPEC_1_0` is Sendspin spec 1.0.0-rc1, aiosendspin 10.x (server 2.10.7 to 2.10.13, and the 2.11 betas up to b11). `SPEC_1_0_RC2` is spec 1.0.0-rc2, aiosendspin 11 and newer (server 2.10.14 and newer, 2.11.0b12 and newer). The two spec levels send the same messages (`WireVersion.isSpec`); rc2 only adds rules, listed below. `sendspinWireFor(schemaVersion, serverVersion)` selects a spec level from `SERVER_2_11_SCHEMA` or from a 2.10 `server_version` with patch 7 or higher, because 2.10.7 keeps the 2.10 schema, and the rc2 level from patch 14 or from a 2.11 version that is not a beta up to b11. All other servers get `LEGACY_9`, which includes an unknown server and a source build (`0.0.0`). The handshake does not give the server version: `server/init` has `version` 1 on both wires. `LocalPlayerEndpoints` puts the wire on the `Endpoint`, so a wire change restarts the connection. A 10.x server accepts the 9.x wire only while its setting `allow_legacy_clients` is on, and it logs a "non-compliant client" warning for it. Server 2.11 shows the setting as "Allow legacy clients", on by default and marked temporary; with it off, a 13.x server drops a client that breaks a spec rule. The differences on the spec wires: Noise message 1 carries `psk_category`, and the client matches the PSK by id and category. On a miss in the initial handshake, the client completes with the Sentinel PSK, so the server can offer re-pairing. `client/hello` has no `trust_level`, no `supported_commands`, and `supported_pair_methods` is an object keyed by method. `client/state` carries `output_delay_ms`, `required_lead_time_ms`, `min_buffer_ms` and `supported_commands`. The player sends it after the clock converges and again when the delay changes, never periodically. An audio chunk header has 4 more bytes, `send_ahead`, which the client skips. Fragments use type 1 with a flags byte. A re-handshake has no hello exchange, and an activate without `active_roles` keeps the roles. The Pairing PSK flow sends `client/pair-init` with the pairing index before `client/pair-finalize`, and a `pair/abort` from the client carries the same index. `SendspinJson` omits null fields on both wires. `SendspinDeps.deviceInfo` (`DeviceInfo`) gives the product name, the manufacturer and the app version that the server names in its logs.
- Spec 1.0.0-rc1 rules that the module obeys on both wires: the `client/hello` name and each `device_info` string are cut to 64 bytes of UTF-8 (`truncateUtf8`). `advertisedFormats` (`api/AudioFormatSpec.kt`) makes the supported formats, all stereo: the preferred codec at `LocalPlayerConfig.bitDepth` (24-bit, then 16-bit, for FLAC and PCM) at 48 kHz, then FLAC or PCM again at 44.1 kHz, then 16-bit PCM at 48 kHz, because every server must produce 16-bit PCM. Opus is always 16-bit at 48 kHz. 48 kHz stays first, because a server that does not match the source rate sends the first format. From server 2.10.6, the server selects the rate of the first track of a playback session from the formats of the top codec (`follow_session_sample_rate`). So 44.1 kHz audio comes without a resample, with about 8% less data than 48 kHz. The server player config "preferred Sendspin format" sets one fixed format. The client has no rate setting. A rate change gives a `stream/start` with a new format, and the player builds a new sink.
- Buffer: `LocalPlayerConfig.bufferSeconds` sets the buffer in seconds. `buffer_capacity` and the local byte cap are that many seconds of the heaviest advertised format (`estimatedBytesPerSecond`), so a fallback format gets the same time. The estimate counts FLAC as raw PCM, its worst case, and Opus as 16 kB/s. The settings screen shows the same estimate for the preferred codec. The server reads `buffer_capacity` only from `client/hello`, so a buffer change restarts the connection, and the local cap changes when a connection starts. A local cap below the advertised capacity evicts the future chunks that the server sends, and each evicted chunk is a gap in the audio. The `Stream stats` line counts these evictions.
- 24-bit audio: the user sets it in the settings, and it applies to FLAC and PCM only (`SendspinPlayerSettings.effectiveBitDepth`). `supportsHiResAudio` gates it: Android 12 (API 31) or newer, and all iOS versions. The default is 16-bit. The client advertises 16-bit and 24-bit only, and `AudioFormatSpec` accepts no other depth. 24-bit audio already exceeds real DACs, and the Android mixer drops more bits. `DriftCorrector` resamples 16-bit and 24-bit packed PCM. On Android, `FlacDecoder` asks MediaCodec for float output on a 24-bit stream and converts it to 24-bit packed (`floatToPcm24`). The stock decoder makes only 16-bit or float, and the framework pads 16-bit output for a 24-bit request.
- Audiophile mode: the user sets it in the settings (`SendspinPlayerSettings.sampleRates`), and it applies to FLAC and PCM only (`effectiveSampleRates`). It does not depend on the bit depth. `LocalPlayerConfig.sampleRates` is `SampleRateRange.HIGH`, and `advertisedFormats` then adds 88.2, 96, 176.4 and 192 kHz after the 48 kHz and 44.1 kHz formats. The server matches the session rate exactly against these formats, and it falls back to the first format, so 48 kHz stays first. The buffer estimate and `buffer_capacity` use the highest advertised rate, so the buffer grows up to 4 times. A change restarts the connection and, while playing, the stream. On Android, the mode does not set the output rate, and the mixer can resample to the hardware rate. On iOS, `NativeAudioController` sets the preferred hardware rate to the stream rate for a stream above 48 kHz (see `.claude/ios_audio_pipeline.md`), and iOS clamps it to the rates of the route. So the mode helps only on an output that runs at the stream rate, for example a USB DAC. The settings switch shows a warning dialog before it turns the mode on. The output is not bit-perfect, because `DriftCorrector` changes the speed of the PCM.
- In-place stream start: a `stream/start` while a stream is active continues the same timeline (`StreamAction.Continue`). The player keeps the buffered chunks. `JitterBuffer` tags each chunk with the format that applied when the chunk arrived, and the scheduler decodes each chunk in its own format. If the decoded output keeps the sink format, the scheduler changes the decoder only, and there is no gap. If the sink format changes (sample rate, channels or bit depth), the scheduler waits until the old audio was heard, then it builds a new sink. The gap is the build time of the sink. The track continues, so the player does not send a second `PlaybackStarted`. Music Assistant uses this method in enqueue mode (Sendspin backlog#82).
- Fades: a seek is a `stream/clear`, which cuts the old audio and starts the new audio in the middle of a wave. Both steps click, so the player ramps both. `FadeIn` ramps the first 10 ms of PCM after a sink open, a flush or an inserted silence. `SinkHandle.pause` fades the audio that still plays before it stops: the Android mixer fades a paused track, but a flush right after the pause cuts that fade, so `AudioTrackSink` waits 50 ms. A `close` does not fade, because a format switch closes the sink when the old audio was heard, and a wait there makes the gap longer. iOS has neither fade, because its native player decodes and the scheduler gets no PCM.
- Partial clear: a `stream/clear` with `from_timestamp` removes only the buffered chunks at or after that time (`StreamAction.ClearFrom`). Playback continues, and the player does not flush the sink or report a stop. The de-dup memory stays, so a resent chunk that is already in the sink is dropped. A `stream/clear` or a `stream/end` with a `roles` list that does not contain `player` does not touch the player.
- Format change: the server builds the audio chain and the quality badge when a stream starts, and a reconnect starts no stream. So after a codec or bit-depth change, a playing local player pauses and plays when the new connection is active (`LocalPlayerAdapter.restartStreamOnFormatChange`). A seek is not used, because a seek fails on radio.
- Codec default: a new install gets FLAC. `SettingsRepository` stores the default on the first read. An install that has a server or used the local player gets Opus, because Opus was the default before.
- Spec 1.0.0-rc1 rules that apply on the spec wires only: a JSON message that is not UTF-8, or that has no `type` string or no `payload` object, closes the connection (`ServerMessage.BadEnvelope`). An audio message shorter than its 13-byte header also closes it. A payload that does not decode into the client model (`ServerMessage.Malformed`) is not a protocol error, so the client ignores it. The 9.x wire ignores all of these.
- Spec 1.0.0-rc2 rules that apply on `SPEC_1_0_RC2` only, because an rc1 server breaks them: the player ignores `stream/start` and audio while the connection has no `playback` activity (aiosendspin 10.x never declares it). A `group_id` that is not 43 base64url characters (10.x sends a UUID), a `server/hello` name over 64 bytes, or a `languages` list outside 1 to 8 tags of 35 bytes closes the connection (`NoiseSession.checkRc2Rule`). The rc2 level also obeys three receiver rules of spec 1.0.0-rc3, because an rc2 server already obeys them as a sender: a `stream/start` format that is not in `supported_formats` or a FLAC `codec_header` that is not 42 bytes of `fLaC` and a matching STREAMINFO closes the connection (`StreamFormatRules.kt`, checked by the player). The player reports it as `WarningCode.StreamFormatRejected`, and `LocalPlayerAdapter` shows a toast once for each format until a stream plays, because the server sends the same format on every reconnect. A `server/activate` role that is not in `supported_roles` closes it with `unauthorized` (`ActivationPolicy`). The source role has its rc2 shape: no `source@v1_support` in `client/hello`, a `start` needs the `playback` activity, and an input that gives nothing declines the start.
- Clock: `ClockFilter` is the spec time filter with the spec parameter values. A test compares it with a literal copy of the spec steps. The one addition is a re-seed: 3 samples in a row that each exclude the prediction from before the streak by more than their `max_error` plus 20 ms, on the same side, mean that the clock moved. `ClockProbe` sends each probe after the reply to the previous probe, 8 probes for each burst. Bursts start 9 s apart (2 s for the first 30 s), under the 10 s limit of the spec. A probe without a reply in 1.5 s makes its burst invalid, and only a valid burst feeds the filter, as spec 1.0.0-rc2 says (`ClockSync.endBurst`). The player sends `available` after the first accepted sample (the spec needs a filter count of at least 1), because a strict server drops a client whose first `client/state` takes over 5 s. The transport stamps each inbound binary frame with the player clock when the connection delivers it (`Frame.Binary.receivedAtMicros`), before any queue. The WebSocket pump and `DataChannelWrapper` take the stamp. The receive time of a `server/time` reply is the stamp of its last frame. A frame without a stamp gets the time when the session reads it.

### Android Services Integration

Android foreground services integrate with Sendspin through MainDataSource:

**MainMediaPlaybackService**:
- Handles notifications and lock screen controls
- Shows all active players
- Accesses player state via `MainDataSource.playersData`
- Uses `SharedMediaSessionManager` for MediaSession management and volume control (see `.claude/volume-control.md`)

**AndroidAutoPlaybackService**:
- Provides Android Auto support via `MediaBrowserServiceCompat`
- Shows first player with active playback (`queueInfo?.currentItem != null`)
- Uses `playerData.queue` for queue access
- When Sendspin is playing locally, it appears in Android Auto
- Supports library browsing via `AutoLibrary`
- Shows a Home tab that copies the app home page. The tab has one browsable item for each
  recommendation row. `visibleHomeFolders` (`ui/compose/home/HomeRowsConfig.kt`) filters and
  orders the rows. It uses the same rules and the same `discover.rows` layout as the app. The Shortcuts
  row is not in the tab. The user turns the tab on or off in Settings → Car → Tabs.
- All actions go through `MainDataSource.playerAction()` and `queueAction()`
- Publishes browse-row and queue-row artwork as opaque, read-only `content://` URIs through
  `AndroidAutoArtworkProvider`. A media host fetches icon URIs in its own process and its own UID,
  so a raw server URL fails whenever the app has routing the host lacks (split-tunnel VPN) and
  always fails for `mawebrtc://` URLs. The provider decodes an authenticated token, fetches under
  the Music Assistant UID, and streams a bounded JPEG. `onGetRoot` hands a prefix read grant to a
  caller whose package really owns its UID and that `MediaSessionManager` trusts for media control.
  Now-playing artwork is unaffected: it is already an in-process bitmap in the session metadata.

**Key Pattern**: Services do NOT create or manage Sendspin directly. They access player data through MainDataSource's playersData StateFlow, maintaining a single source of truth.

See `sendspin-kmp/README.md` for the player module.

### Home Screen Widgets (Android)

The code is in `androidApp/.../client/widget/`. A widget is a remote control for the app. It has no player
choice of its own: it shows and controls the player of the media session (`SharedMediaSessionManager.sessionPlayer`),
which is the local player while a car host is active.

- There are two widgets: `NowPlayingWidgetProvider` (4x2) and `NowPlayingSmallWidgetProvider` (2x2). They use
  `RemoteViews`.
- `NowPlayingWidgetUpdater` draws `sessionPlayer` and the session state. `widgetState()` is
  the pure mapping.
- The updater sends only complete updates. A launcher can drop an update that it has not applied yet.
- `displayedPlayers` keeps the players of the old server while another server loads. The updater counts the
  players as loaded only while `playersData` holds loaded data.
- A button starts `MainMediaPlaybackService` with a `WidgetCommand`. `WidgetPress` asks the app to reconnect,
  waits for the connection, and then uses the transport controls of the media session, or switches the session
  player. With "Only this device when away" on, it first waits until `HomeDetector.resolved` says that the search for
  the current network has ended, because the detector keeps its last answer while the app is in the background,
  and then until the session player is the local one when the lists hold the local player only. The widget
  remembers the network on which it found the phone away (`AwayCheck`), so the next press there does not wait for
  another search. A car does not count, because it means away on any network. The connection,
  the away check and the player each have their own time limit. The
  service does not stop while a press waits. `PressEnvironment` is what `WidgetPress` needs from the app.
- A killed process cannot draw. Thus the widget shows "Disconnected" when the app has no task and no media
  service. `AppExitWatcherService` reports a swipe from recents and the stop of an idle app.
- `HomeDetector` looks for the server only when the app is in the foreground. `WidgetPress` sets this for the
  time of a press.
- `WidgetStore` keeps the last track and cover for the disconnected state. It clears them on a logout or a
  server change.

## Misc rules

- Don't ever use non-null assertions in live code (!!). Always handle nulls safely.
- If code reads the `value` of a derived `StateFlow` after it writes the source, derive it with `mapState`
  (`utils/StateFlowExt.kt`). Do not use `map { }.stateIn(scope)` for it, because that value updates on
  another coroutine and the read can get the old value.
- A ViewModel that needs the events in order with its requests reads `ServiceClient.events` through `followEvents`
  (`client` module). The coroutine that emits the events also reads the answers, so a collector on a stalled main
  thread holds up every request.
- Use Kotlin-like idioms (e.g., prefer `let`, `also`, `apply` for scoping).
- Instead of `if-else` chains, prefer `when` expressions for better readability.
- Instead of `if-else` for nullable variable, use safe calls and the Elvis operator, or `?.let{} ?: run {}` expression.
