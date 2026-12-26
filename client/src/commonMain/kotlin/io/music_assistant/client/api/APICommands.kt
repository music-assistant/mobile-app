package io.music_assistant.client.api

object APICommands {
    // Player commands
    const val PLAYERS_ALL = "players/all"
    const val PLAYERS_CMD = "players/cmd"
    const val PLAYERS_CMD_SEEK = "$PLAYERS_CMD/seek"
    const val PLAYERS_CMD_POWER = "$PLAYERS_CMD/power"
    const val PLAYERS_CMD_VOLUME_SET = "$PLAYERS_CMD/volume_set"
    const val PLAYERS_CMD_VOLUME_MUTE = "$PLAYERS_CMD/volume_mute"
    const val PLAYERS_CMD_GROUP_VOLUME = "$PLAYERS_CMD/group_volume"
    const val PLAYERS_CMD_GROUP_VOLUME_MUTE = "$PLAYERS_CMD/group_volume_mute"
    const val PLAYERS_CMD_SET_MEMBERS = "$PLAYERS_CMD/set_members"
    const val PLAYERS_CMD_UNGROUP = "$PLAYERS_CMD/ungroup"
    const val PLAYERS_SLEEP_TIMER_SET = "players/sleep_timer/set"
    const val PLAYERS_SLEEP_TIMER_CLEAR = "players/sleep_timer/clear"
    const val PLAYERS_ADD_CURRENTLY_PLAYING_TO_FAVORITES = "players/add_currently_playing_to_favorites"

    // Announcements. The command answers only after the announcement has finished playing.
    // An empty engine list means the server cannot speak a typed message (schema 46+).
    const val PLAYERS_CMD_PLAY_ANNOUNCEMENT = "$PLAYERS_CMD/play_announcement"
    const val PLAYERS_TTS_ENGINES = "players/tts_engines"
    const val CONFIG_PLAYERS_GET = "config/players/get"
    const val CONFIG_PLAYERS_SAVE = "config/players/save"
    const val CONFIG_CORE_GET = "config/core/get"

    // Player Queue commands
    const val PLAYER_QUEUES_ALL = "player_queues/all"
    const val PLAYER_QUEUES_ITEMS = "player_queues/items"
    const val PLAYER_QUEUES_MOVE_ITEM = "player_queues/move_item"
    const val PLAYER_QUEUES_MOVE_ITEM_END = "player_queues/move_item_end"
    const val PLAYER_QUEUES_DELETE_ITEM = "player_queues/delete_item"
    const val PLAYER_QUEUES_CLEAR = "player_queues/clear"
    const val PLAYER_QUEUES_PLAY_INDEX = "player_queues/play_index"
    const val PLAYER_QUEUES_TRANSFER = "player_queues/transfer"
    const val PLAYER_QUEUES_REPEAT = "player_queues/repeat"
    const val PLAYER_QUEUES_SHUFFLE = "player_queues/shuffle"
    const val PLAYER_QUEUES_PLAY_MEDIA = "player_queues/play_media"
    const val PLAYER_QUEUES_DONT_STOP_THE_MUSIC = "player_queues/dont_stop_the_music"
    const val PLAYER_QUEUES_CROSSFADE = "player_queues/crossfade"
    const val PLAYER_QUEUES_SET_PLAYBACK_SPEED = "player_queues/set_playback_speed"
    const val PLAYER_QUEUES_OVERLAY = "player_queues/overlay"
    const val CONFIG_CORE_GET_VALUE = "config/core/get_value"

    // Playlist commands
    const val MUSIC_PLAYLISTS_LIBRARY_ITEMS = "music/playlists/library_items"
    const val MUSIC_PLAYLISTS_CREATE_PLAYLIST = "music/playlists/create_playlist"
    const val MUSIC_PLAYLISTS_PLAYLIST_TRACKS = "music/playlists/playlist_tracks"
    const val MUSIC_PLAYLISTS_ADD_PLAYLIST_TRACKS = "music/playlists/add_playlist_tracks"
    const val MUSIC_PLAYLISTS_REMOVE_PLAYLIST_TRACKS = "music/playlists/remove_playlist_tracks"
    const val MUSIC_PLAYLISTS_EXPORT_PLAYLIST = "music/playlists/export_playlist"
    const val MUSIC_PLAYLISTS_IMPORT_PLAYLIST = "music/playlists/import_playlist"

    // Podcast commands
    const val MUSIC_PODCASTS_LIBRARY_ITEMS = "music/podcasts/library_items"
    const val MUSIC_PODCASTS_PODCAST_EPISODES = "music/podcasts/podcast_episodes"
    const val MUSIC_PODCASTS_PODCAST_EPISODE = "music/podcasts/podcast_episode"
    const val MUSIC_PODCASTS_PODCAST_EPISODE_TRANSCRIPT = "music/podcasts/podcast_episode_transcript"

    // Radio Station commands
    const val MUSIC_RADIOS_LIBRARY_ITEMS = "music/radios/library_items"
    const val MUSIC_RADIOS_RADIO_TRACKS = "music/radios/radio_tracks"
    const val MUSIC_RADIOS_RADIO_VERSIONS = "music/radios/radio_versions"

    // Audiobook commands
    const val MUSIC_AUDIOBOOKS_LIBRARY_ITEMS = "music/audiobooks/library_items"
    const val MUSIC_AUDIOBOOKS_GET_COLLECTION = "music/audiobooks/get_collection"

    // Bookmark commands (audiobooks and podcast episodes)
    const val MUSIC_BOOKMARKS = "music/bookmarks"
    const val MUSIC_SET_BOOKMARK = "music/set_bookmark"
    const val MUSIC_REMOVE_BOOKMARK = "music/remove_bookmark"

    // Genre commands
    const val MUSIC_GENRES_LIBRARY_ITEMS = "music/genres/library_items"
    const val MUSIC_GENRES_OVERVIEW = "music/genres/overview"
    const val MUSIC_GENRES_FOR_MEDIA_ITEM = "music/genres/genres_for_media_item"

    // Artist commands
    const val MUSIC_ARTISTS_LIBRARY_ITEMS = "music/artists/library_items"
    const val MUSIC_ARTISTS_ARTIST_ALBUMS = "music/artists/artist_albums"
    const val MUSIC_ARTISTS_ARTIST_TRACKS = "music/artists/artist_tracks"
    const val MUSIC_ARTISTS_TOP_ALBUMS = "music/artists/top_albums"
    const val MUSIC_ARTISTS_TOP_TRACKS = "music/artists/top_tracks"
    const val MUSIC_ARTISTS_SIMILAR_ARTISTS = "music/artists/similar_artists"
    const val MUSIC_ARTISTS_LIBRARY_ARTIST_TYPES = "music/artists/library_artist_types"
    const val MUSIC_ARTISTS_ARTIST_AUDIOBOOKS = "music/artists/artist_audiobooks"
    const val MUSIC_ARTISTS_ARTIST_APPEARS_ON = "music/artists/artist_appears_on"
    const val MUSIC_ARTISTS_DISCOGRAPHY = "music/artists/discography"

    // Album commands
    const val MUSIC_ALBUMS_LIBRARY_ITEMS = "music/albums/library_items"
    const val MUSIC_ALBUMS_ALBUM_TRACKS = "music/albums/album_tracks"

    // Track commands
    const val MUSIC_TRACKS_LIBRARY_ITEMS = "music/tracks/library_items"
    const val MUSIC_TRACKS_TRACK_ALBUMS = "music/tracks/track_albums"
    const val MUSIC_TRACKS_TRACK_VERSIONS = "music/tracks/track_versions"
    const val MUSIC_TRACKS_SIMILAR_TRACKS = "music/tracks/similar_tracks"

    // Library commands
    const val MUSIC_LIBRARY_ADD_ITEM = "music/library/add_item"
    const val MUSIC_LIBRARY_REMOVE_ITEM = "music/library/remove_item"
    const val MUSIC_LIBRARY_GET = "music"

    // Favorites commands
    const val MUSIC_FAVORITES_ADD_ITEM = "music/favorites/add_item"
    const val MUSIC_FAVORITES_REMOVE_ITEM = "music/favorites/remove_item"
    const val MUSIC_FAVORITES_SET_ITEM = "music/favorites/set_item"

    // Mark commands
    const val MUSIC_MARK_PLAYED = "music/mark_played"
    const val MUSIC_MARK_UNPLAYED = "music/mark_unplayed"

    // Audio analysis commands
    const val AUDIO_ANALYSIS_WAVE_FORM = "audio_analysis/wave_form"

    // Metadata commands
    const val METADATA_GET_TRACK_LYRICS = "metadata/get_track_lyrics"

    // Browse
    const val MUSIC_BROWSE = "music/browse"
    const val MUSIC_SOUND_EFFECTS = "music/sound_effects"
    const val MUSIC_SORT_OPTIONS = "music/sort_options"

    // Search and recommendations
    const val MUSIC_SEARCH = "music/search"
    const val MUSIC_RECOMMENDATIONS = "music/recommendations"

    // Contents of a single recommendation row. Exists on servers (2.10+) whose
    // MUSIC_RECOMMENDATIONS response returns rows without embedded items
    const val MUSIC_RECOMMENDATIONS_ITEMS = "music/recommendations/items"
    const val PROVIDERS = "providers"
    const val PROVIDERS_MANIFESTS = "providers/manifests"
    const val PROVIDERS_INVOKE_MENU_ACTION = "providers/invoke_menu_action"
    const val PROVIDERS_ICON = "providers/icon"
    const val CONFIG_PROVIDERS_SHARE_CANDIDATES = "config/providers/share_candidates"
    const val CONFIG_PROVIDERS_GET = "config/providers/get"
    const val CONFIG_PROVIDERS_SAVE = "config/providers/save"

    // Items
    const val MUSIC_ITEM = "music/item"
    const val MUSIC_ITEM_BY_URI = "music/item_by_uri"
    const val MUSIC_GET_LIBRARY_ITEM = "music/get_library_item"
    const val MUSIC_VERIFY_ITEM_URI = "music/verify_item_uri"
    const val MUSIC_REFRESH_ITEM = "music/refresh_item"

    // Auth commands
    const val AUTH_PROVIDERS = "auth/providers"
    const val AUTH_SIGNIN_METHODS = "auth/signin_methods"
    const val AUTH_AUTHORIZATION_URL = "auth/authorization_url"
    const val AUTH_EXCHANGE = "auth/exchange"
    const val AUTH_LOGIN = "auth/login"
    const val AUTH_LOGOUT = "auth/logout"
    const val AUTH_ME = "auth/me"

    // Updates the signed-in user. `preferences` replaces the whole preference object.
    const val AUTH_USER_UPDATE = "auth/user/update"

    // Scopes granted to each user role, as a role-id -> scope-list map. Used to gate UI
    // on what the signed-in user may actually do. Available since 2.10.
    const val AUTH_SCOPES = "auth/scopes"
    const val AUTH = "auth"

    // AI Radio plugin (optional provider, domain "ai_radio"). Only present when the
    // plugin is installed, so every call site must go through the availability gate.
    const val AI_RADIO_STATIONS_LIST = "ai_radio/stations/list"
    const val AI_RADIO_HOSTS_LIST = "ai_radio/hosts/list"
    const val AI_RADIO_QUEUE_DJ_STATUS = "ai_radio/queue_dj/status"
    const val AI_RADIO_QUEUE_DJ_SET = "ai_radio/queue_dj/set"

    // Optional Share Links plugin.
    const val SHARE_ITEM = "share/item"
    const val SHARE_GENERATE = "share/generate"

    // Party plugin (optional provider, domain "party"): the host side of guest access.
    const val PARTY_URL = "party/url"
    const val PARTY_CONFIG = "party/config"

    // Builtin provider commands
    const val BUILTIN_ADD_RADIO = "builtin/add_radio"
    const val BUILTIN_ADD_TRACK = "builtin/add_track"

    // DSP commands
    const val CONFIG_PLAYERS_DSP_GET = "config/players/dsp/get"
    const val CONFIG_PLAYERS_DSP_SAVE = "config/players/dsp/save"
    const val CONFIG_PLAYERS_DSP_APPLY_PRESET = "config/players/dsp/apply_preset"
    const val CONFIG_DSP_PRESETS_GET = "config/dsp_presets/get"

    // Room correction commands
    const val ROOM_CORRECTION_SESSION_START = "room_correction/session/start"
    const val ROOM_CORRECTION_SESSION_GET = "room_correction/session/get"
    const val ROOM_CORRECTION_SESSION_CANCEL = "room_correction/session/cancel"
    const val ROOM_CORRECTION_SESSION_LEVEL_START = "room_correction/session/level/start"
    const val ROOM_CORRECTION_SESSION_LEVEL_STOP = "room_correction/session/level/stop"
    const val ROOM_CORRECTION_SESSION_SET_VOLUME = "room_correction/session/set_volume"
    const val ROOM_CORRECTION_SESSION_MEASURE = "room_correction/session/measure"
    const val ROOM_CORRECTION_SESSION_CONTINUE_ANYWAY = "room_correction/session/continue_anyway"
    const val ROOM_CORRECTION_SESSION_LIST = "room_correction/session/list"
    const val ROOM_CORRECTION_SESSION_SET_CALIBRATION = "room_correction/session/set_calibration"
    const val ROOM_CORRECTION_CALIBRATION_ADD = "room_correction/calibration/add"
    const val ROOM_CORRECTION_CALIBRATION_LIST = "room_correction/calibration/list"
    const val ROOM_CORRECTION_CALIBRATION_REMOVE = "room_correction/calibration/remove"
    const val ROOM_CORRECTION_SESSION_MEASURE_AGAIN = "room_correction/session/measure_again"
    const val ROOM_CORRECTION_SESSION_SKIP_SPOT = "room_correction/session/skip_spot"
    const val ROOM_CORRECTION_SESSION_FINISH = "room_correction/session/finish"
    const val ROOM_CORRECTION_SESSION_DISCARD = "room_correction/session/discard"
    const val ROOM_CORRECTION_SESSION_PREVIEW = "room_correction/session/preview"
    const val ROOM_CORRECTION_SESSION_DESIGN = "room_correction/session/design"
    const val ROOM_CORRECTION_PROFILES_SAVE = "room_correction/profiles/save"
    const val ROOM_CORRECTION_PROFILES_EDIT = "room_correction/profiles/edit"
    const val ROOM_CORRECTION_PROFILES_LIST = "room_correction/profiles/list"
    const val ROOM_CORRECTION_PROFILES_RENAME = "room_correction/profiles/rename"
    const val ROOM_CORRECTION_PROFILES_DELETE = "room_correction/profiles/delete"
    const val ROOM_CORRECTION_GET = "room_correction/get"
    const val ROOM_CORRECTION_SET = "room_correction/set"

    // Media type kinds
    const val KIND_TRACKS = "tracks"
    const val KIND_ALBUMS = "albums"
    const val KIND_ARTISTS = "artists"
    const val KIND_PLAYLISTS = "playlists"
    const val KIND_PODCASTS = "podcasts"
    const val KIND_RADIOS = "radios"
    const val KIND_AUDIOBOOKS = "audiobooks"
    const val KIND_GENRES = "genres"

    fun musicGet(kind: String) = "$MUSIC_LIBRARY_GET/$kind/get"

    fun playersCmd(command: String) = "$PLAYERS_CMD/$command"
}
