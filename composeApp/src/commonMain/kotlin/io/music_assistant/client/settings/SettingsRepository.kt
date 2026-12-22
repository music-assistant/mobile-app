package io.music_assistant.client.settings

import com.russhwolf.settings.Settings
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.SessionSettings
import io.music_assistant.client.data.model.client.GenreEmptyFilter
import io.music_assistant.client.data.model.client.ItemKind
import io.music_assistant.client.data.model.client.LibraryFilters
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.SortConfig
import io.music_assistant.client.data.model.client.SortField
import io.music_assistant.client.data.model.client.SortOption
import io.music_assistant.client.data.model.client.SubItemContext
import io.music_assistant.client.ui.theme.AccentColor
import io.music_assistant.client.utils.myJson
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.SampleRateRange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class SettingsRepository(
    private val settings: Settings,
    private val secrets: Settings,
) : SessionSettings {
    /**
     * Move secrets out of the general store into [secrets].
     *
     * This block is declared first on purpose. Kotlin runs initialisers in
     * declaration order, and the property initialisers below read these keys.
     *
     * The block is idempotent, so it is safe on every start. It also catches a
     * secret that a platform backup restored from a version before the split.
     */
    init {
        purgeLegacyAddressKeyedSecrets()
        settings.keys
            .filter { it.startsWith(TOKEN_PREFIX) }
            .forEach { moveString(it) }
        SECRET_STRING_KEYS.forEach { moveString(it) }
        moveInt("port")
        moveBoolean("isTls")
    }

    /**
     * Drop credentials that earlier versions keyed by address.
     *
     * A legacy token cannot be re-keyed, because nothing records which server issued it.
     * So delete it: the user logs in once more. The rule matches only the old key shapes,
     * so it is idempotent and it never touches a server-id key.
     */
    private fun purgeLegacyAddressKeyedSecrets() {
        val isLegacy = { key: String ->
            key.startsWith(SERVER_ID_PREFIX) ||
                key.removePrefix(TOKEN_PREFIX).let { rest ->
                    rest != key && (rest.startsWith("direct:") || rest.startsWith("webrtc:"))
                }
        }
        (settings.keys + secrets.keys).filter(isLegacy).forEach { key ->
            settings.remove(key)
            secrets.remove(key)
        }
    }

    private fun moveString(key: String) {
        settings.getStringOrNull(key)
            ?.takeIf { !secrets.hasKey(key) }
            ?.let { secrets.putString(key, it) }
        removeIfMoved(key)
    }

    private fun moveInt(key: String) {
        settings.getIntOrNull(key)
            ?.takeIf { !secrets.hasKey(key) }
            ?.let { secrets.putInt(key, it) }
        removeIfMoved(key)
    }

    private fun moveBoolean(key: String) {
        settings.getBooleanOrNull(key)
            ?.takeIf { !secrets.hasKey(key) }
            ?.let { secrets.putBoolean(key, it) }
        removeIfMoved(key)
    }

    /** A write that the secrets store dropped leaves the value here, and the next start tries again. */
    private fun removeIfMoved(key: String) {
        if (secrets.hasKey(key)) settings.remove(key)
    }

    private val _accentColor = MutableStateFlow(
        settings.getStringOrNull("accent_color").let { stored ->
            AccentColor.entries.firstOrNull { it.name == stored } ?: AccentColor.DEFAULT
        },
    )
    val accentColor = _accentColor.asStateFlow()

    fun setAccentColor(accent: AccentColor) {
        settings.putString("accent_color", accent.name)
        _accentColor.update { accent }
    }

    private val _connectionInfo = MutableStateFlow(
        secrets.getStringOrNull("host")?.takeIf { it.isNotBlank() }?.let { host ->
            secrets.getIntOrNull("port")?.takeIf { it > 0 }?.let { port ->
                ConnectionInfo(
                    host = host,
                    port = port,
                    isTls = secrets.getBoolean("isTls", false),
                    // Absent for every pre-existing install, which is exactly the root-path case.
                    basePath = secrets.getString("basePath", ""),
                )
            }
        },
    )
    override val connectionInfo = _connectionInfo.asStateFlow()

    fun updateConnectionInfo(connectionInfo: ConnectionInfo?) {
        if (connectionInfo != this._connectionInfo.value) {
            secrets.putString("host", connectionInfo?.host.orEmpty())
            secrets.putInt("port", connectionInfo?.port ?: 0)
            secrets.putBoolean("isTls", connectionInfo?.isTls == true)
            secrets.putString("basePath", connectionInfo?.basePath.orEmpty())
            _connectionInfo.update { connectionInfo }
        }
    }

    /**
     * The token of one user on one server. The key is the server's own `server_id`, not its
     * address. One address can host different servers over time, so an address key can hand
     * a token to the wrong server.
     */
    fun getToken(serverId: String, userId: String): String? =
        secrets.getStringOrNull(tokenKey(serverId, userId))?.takeIf { it.isNotBlank() }

    /** Saves the token of one user on one server. A null [token] removes it. */
    fun setToken(serverId: String, userId: String, token: String?) =
        writeSecret(tokenKey(serverId, userId), token)

    /**
     * The token that a version before user rows saved for a server. It has no user until it
     * signs in once more; the sign-in then moves it under the user. Tests use the setter to
     * stand in for such an install.
     */
    fun getTokenForServer(serverId: String): String? =
        secrets.getStringOrNull("$TOKEN_PREFIX$serverId")?.takeIf { it.isNotBlank() }

    fun setTokenForServer(serverId: String, token: String?) = writeSecret("$TOKEN_PREFIX$serverId", token)

    /** The sign-in to try on a server: its most recent user with a token, or the token without a user. */
    fun savedLogin(serverId: String): SavedLogin? =
        _knownUsers.value[serverId].orEmpty()
            .firstNotNullOfOrNull { user -> getToken(serverId, user.userId)?.let { SavedLogin(user.userId, it) } }
            ?: getTokenForServer(serverId)?.let { SavedLogin(null, it) }

    override fun savedTokenForServer(serverId: String): String? = savedLogin(serverId)?.token

    private fun writeSecret(key: String, value: String?) {
        if (value.isNullOrBlank()) secrets.remove(key) else secrets.putString(key, value)
        _tokenRevision.update { it + 1 }
    }

    private fun tokenKey(serverId: String, userId: String) = "$TOKEN_PREFIX${serverId}_$userId"

    /** Counts the token writes, so a list that shows who has a token can follow them. */
    private val _tokenRevision = MutableStateFlow(0)
    val tokenRevision = _tokenRevision.asStateFlow()

    /**
     * The name of the user that a connection to [serverIdentifier] signs in as. Null when no
     * saved sign-in runs: none is saved, a logout blocks it, or the token predates user rows.
     */
    fun savedUserName(serverIdentifier: String): String? {
        if (autoLoginBlocked) return null
        return _connectionHistory.value
            .filter { it.serverIdentifier == serverIdentifier }
            .firstNotNullOfOrNull { entry -> entry.serverId?.let { id -> savedLogin(id)?.let { id to it } } }
            ?.let { (serverId, login) -> _knownUsers.value[serverId]?.firstOrNull { it.userId == login.userId }?.name }
    }

    /**
     * Is there a usable token for any server last seen at this address?
     *
     * The address alone cannot identify a server, so this asks the history: it is true only
     * if some entry for this address names a server whose token is still saved.
     *
     * @param serverIdentifier `ConnectionHistoryEntry.serverIdentifier` of the address.
     */
    fun hasCredentialsForAddress(serverIdentifier: String): Boolean {
        return _connectionHistory.value.any { entry ->
            entry.serverIdentifier == serverIdentifier &&
                entry.serverId?.let { savedLogin(it) } != null
        }
    }

    // The users that signed in on each server, most recent first. The list names the servers
    // and the users of the owner, so it stays in the secrets store, out of the backups.
    private val _knownUsers = MutableStateFlow(
        secrets.getStringOrNull(KNOWN_USERS_KEY)
            ?.let { runCatching { myJson.decodeFromString<Map<String, List<KnownUser>>>(it) }.getOrNull() }
            .orEmpty(),
    )
    val knownUsers = _knownUsers.asStateFlow()

    /** Puts [user] first in the list of [serverId], with its sign-in time. */
    fun rememberUser(serverId: String, user: KnownUser) = updateKnownUsers(serverId) { users ->
        listOf(user) + users.filter { it.userId != user.userId }
    }

    /** Makes the user the most recent one of the server, so the next sign-in tries its token. */
    fun touchUser(serverId: String, userId: String, now: Long) = updateKnownUsers(serverId) { users ->
        users.firstOrNull { it.userId == userId }?.let { listOf(it.copy(lastUsedAt = now)) + (users - it) } ?: users
    }

    /** Removes the user row and its token. */
    fun forgetUser(serverId: String, userId: String) {
        setToken(serverId, userId, null)
        updateKnownUsers(serverId) { users -> users.filter { it.userId != userId } }
    }

    /** Removes the addresses, the users and the tokens of the server. */
    fun forgetServer(serverId: String) {
        _knownUsers.value[serverId].orEmpty().forEach { setToken(serverId, it.userId, null) }
        setTokenForServer(serverId, null)
        updateKnownUsers(serverId) { emptyList() }
        val updated = _connectionHistory.value.filter { it.serverId != serverId }
        secrets.putString("connection_history", myJson.encodeToString(updated))
        _connectionHistory.update { updated }
        settings.remove("${SENDSPIN_ONBOARDING_SEEN_KEY}_$serverId")
        setLocalOnlyAway(serverId, enabled = false)
    }

    private fun updateKnownUsers(serverId: String, change: (List<KnownUser>) -> List<KnownUser>) {
        val updated = _knownUsers.value.toMutableMap().apply {
            change(this[serverId].orEmpty()).let { if (it.isEmpty()) remove(serverId) else put(serverId, it) }
        }
        secrets.putString(KNOWN_USERS_KEY, myJson.encodeToString(updated))
        _knownUsers.update { updated }
    }

    /** The sign-in that waits for the browser, or null. It survives an app restart. */
    var pendingSignIn: PendingSignIn?
        get() = secrets.getStringOrNull(PENDING_SIGN_IN_KEY)
            ?.let { runCatching { myJson.decodeFromString<PendingSignIn>(it) }.getOrNull() }
        set(value) = value?.let { secrets.putString(PENDING_SIGN_IN_KEY, myJson.encodeToString(it)) }
            ?: secrets.remove(PENDING_SIGN_IN_KEY)

    @OptIn(ExperimentalUuidApi::class)
    override val deviceName = MutableStateFlow(
        settings.getStringOrNull("deviceName")
            ?: run {
                val name = "KMP app ${Uuid.random()}"
                settings.putString("deviceName", name)
                name
            },
    ).asStateFlow()

    private val _playersSorting = MutableStateFlow(
        settings.getStringOrNull("players_sort")?.split(","),
    )
    val playersSorting = _playersSorting.asStateFlow()

    fun updatePlayersSorting(newValue: List<String>) {
        settings.putString("players_sort", newValue.joinToString(","))
        _playersSorting.update { newValue }
    }

    /**
     * True after a logout, and after a tap on a known user without a token, until a sign-in
     * completes. The saved sign-in waits while it is true, also after a restart.
     */
    var autoLoginBlocked: Boolean
        get() = settings.getBoolean("auto_login_blocked", false)
        set(value) = settings.putBoolean("auto_login_blocked", value)

    private val _hideUnavailablePlayers = MutableStateFlow(
        settings.getBoolean("hide_unavailable_players", false),
    )
    val hideUnavailablePlayers = _hideUnavailablePlayers.asStateFlow()

    fun setHideUnavailablePlayers(hide: Boolean) {
        settings.putBoolean("hide_unavailable_players", hide)
        _hideUnavailablePlayers.update { hide }
    }

    private val _showFilteredPlayers = MutableStateFlow(
        settings.getBoolean("show_filtered_players", false),
    )

    /** List the players that the `player_filter` of the user leaves out; off by default. */
    val showFilteredPlayers = _showFilteredPlayers.asStateFlow()

    fun setShowFilteredPlayers(show: Boolean) {
        settings.putBoolean("show_filtered_players", show)
        _showFilteredPlayers.update { show }
    }

    private val _localOnlyAwayServers = MutableStateFlow(
        settings.getStringOrNull(LOCAL_ONLY_AWAY_SERVERS_KEY)
            ?.let { runCatching { myJson.decodeFromString<Set<String>>(it) }.getOrNull() }
            .orEmpty(),
    )

    /**
     * The servers whose player lists hold the local player only while the user is away from home.
     * One choice for each server, because not every server shows itself on its network.
     */
    val localOnlyAwayServers = _localOnlyAwayServers.asStateFlow()

    fun setLocalOnlyAway(serverId: String, enabled: Boolean) {
        val updated = _localOnlyAwayServers.value.let { if (enabled) it + serverId else it - serverId }
        settings.putString(LOCAL_ONLY_AWAY_SERVERS_KEY, myJson.encodeToString(updated))
        _localOnlyAwayServers.update { updated }
    }

    // The home layout of app versions before the server stored it (`discover.rows`), in the
    // display order, `enabled = false` for a hidden row. Read once to move it to the server.
    @Serializable
    data class LocalHomeRow(val id: String, val enabled: Boolean)

    fun localHomeRows(): List<LocalHomeRow> =
        settings.getStringOrNull(LOCAL_HOME_ROWS_KEY)
            ?.let { raw -> runCatching { myJson.decodeFromString<List<LocalHomeRow>>(raw) }.getOrNull() }
            ?: settings.getStringOrNull(LEGACY_HIDDEN_FOLDERS_KEY)
                ?.split(",")
                ?.filter { it.isNotBlank() }
                ?.map { LocalHomeRow(id = it, enabled = false) }
            ?: emptyList()

    fun clearLocalHomeRows() {
        settings.remove(LOCAL_HOME_ROWS_KEY)
        settings.remove(LEGACY_HIDDEN_FOLDERS_KEY)
    }

    // Library tabs visibility + ordering. Stored as comma-separated "NAME:0|1"
    // pairs. Reconciliation against the live tab universe happens at the
    // ViewModel boundary — repo deals with raw name/enabled pairs only.
    data class LibraryCategoryPref(val name: String, val enabled: Boolean)

    private val _libraryCategoryConfig = MutableStateFlow(loadLibraryCategoryConfig())
    val libraryCategoryConfig = _libraryCategoryConfig.asStateFlow()

    private fun loadLibraryCategoryConfig(): List<LibraryCategoryPref>? {
        val raw = settings.getStringOrNull("library_tabs_config") ?: return null
        return raw.split(",").mapNotNull { entry ->
            val parts = entry.split(":")
            parts.takeIf { it.size == 2 }?.let {
                LibraryCategoryPref(name = it[0], enabled = it[1] == "1")
            }
        }.takeIf { it.isNotEmpty() }
    }

    fun setLibraryCategoryConfig(config: List<LibraryCategoryPref>) {
        val encoded = config.joinToString(",") { "${it.name}:${if (it.enabled) "1" else "0"}" }
        settings.putString("library_tabs_config", encoded)
        _libraryCategoryConfig.update { config }
    }

    // Android Auto / CarPlay root tabs: visibility + order, independent of the phone library tabs.
    // Same name/enabled encoding as library_tabs_config; reconciliation against the AA-supported
    // tab universe happens at the ViewModel boundary. Null = never customized → AA falls back to
    // its default tab set.
    private val _carTabsConfig = MutableStateFlow(loadCarTabsConfig())
    val carTabsConfig = _carTabsConfig.asStateFlow()

    private fun loadCarTabsConfig(): List<LibraryCategoryPref>? {
        val raw = settings.getStringOrNull("car_tabs_config") ?: return null
        return raw.split(",").mapNotNull { entry ->
            val parts = entry.split(":")
            parts.takeIf { it.size == 2 }?.let {
                LibraryCategoryPref(name = it[0], enabled = it[1] == "1")
            }
        }.takeIf { it.isNotEmpty() }
    }

    fun setCarTabsConfig(config: List<LibraryCategoryPref>) {
        val encoded = config.joinToString(",") { "${it.name}:${if (it.enabled) "1" else "0"}" }
        settings.putString("car_tabs_config", encoded)
        _carTabsConfig.update { config }
    }

    // Car (Android Auto / CarPlay) per-kind tap action. JSON map ItemKind.name ->
    // DefaultClickAction.name. Absent keys resolve to PLAY_NOW at the call site (= today's
    // hard-coded REPLACE-on-tap), so there's nothing to migrate.
    private val _carPlayableClickActions = MutableStateFlow(loadCarPlayableClickActions())
    val carPlayableClickActions = _carPlayableClickActions.asStateFlow()

    private fun loadCarPlayableClickActions(): Map<ItemKind, DefaultClickOption> {
        val raw = settings.getStringOrNull("car_playable_click_actions") ?: return emptyMap()
        return runCatching {
            myJson.decodeFromString<Map<String, String>>(raw).mapNotNull { (k, v) ->
                val kind = runCatching { ItemKind.valueOf(k) }.getOrNull() ?: return@mapNotNull null
                val action = runCatching { DefaultClickOption.valueOf(v) }.getOrNull() ?: return@mapNotNull null
                kind to action
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    fun setCarPlayableClickAction(kind: ItemKind, action: DefaultClickOption) {
        val updated = _carPlayableClickActions.value.toMutableMap().apply { put(kind, action) }
        settings.putString(
            "car_playable_click_actions",
            myJson.encodeToString(updated.entries.associate { it.key.name to it.value.name }),
        )
        _carPlayableClickActions.update { updated }
    }

    // Car browsable bulk actions: the ordered, enabled buttons prepended to a browsable
    // drill-down. JSON map ItemKind.name -> [DefaultClickAction.name]. Absent keys resolve to
    // [PLAY_NOW, ADD_TO_QUEUE] (= today's two buttons) at the call site.
    private val _carBrowsableBulkActions = MutableStateFlow(loadCarBrowsableBulkActions())
    val carBrowsableBulkActions = _carBrowsableBulkActions.asStateFlow()

    private fun loadCarBrowsableBulkActions(): Map<ItemKind, List<DefaultClickOption>> {
        val raw = settings.getStringOrNull("car_browsable_bulk_actions") ?: return emptyMap()
        return runCatching {
            myJson.decodeFromString<Map<String, List<String>>>(raw).mapNotNull { (k, list) ->
                val kind = runCatching { ItemKind.valueOf(k) }.getOrNull() ?: return@mapNotNull null
                kind to list.mapNotNull { v -> runCatching { DefaultClickOption.valueOf(v) }.getOrNull() }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    /** Replaces the bulk-action list for a single [kind]; other kinds are preserved. */
    fun setCarBrowsableBulkActions(kind: ItemKind, actions: List<DefaultClickOption>) {
        val updated = _carBrowsableBulkActions.value.toMutableMap().apply { put(kind, actions) }
        settings.putString(
            "car_browsable_bulk_actions",
            myJson.encodeToString(updated.entries.associate { (k, v) -> k.name to v.map { it.name } }),
        )
        _carBrowsableBulkActions.update { updated }
    }

    // Car DSP: what to do to the local player's DSP on connect / disconnect from the car.
    // Stored as the polymorphic JSON of [CarDspAction] per direction; absent -> Nothing.
    private val _carDspConnectAction = MutableStateFlow(loadCarDspAction(CAR_DSP_CONNECT_KEY))
    val carDspConnectAction = _carDspConnectAction.asStateFlow()

    private val _carDspDisconnectAction = MutableStateFlow(loadCarDspAction(CAR_DSP_DISCONNECT_KEY))
    val carDspDisconnectAction = _carDspDisconnectAction.asStateFlow()

    private fun loadCarDspAction(key: String): CarDspAction {
        val raw = settings.getStringOrNull(key) ?: return CarDspAction.Nothing
        return runCatching { myJson.decodeFromString<CarDspAction>(raw) }
            .getOrDefault(CarDspAction.Nothing)
    }

    fun setCarDspConnectAction(action: CarDspAction) =
        persistCarDspAction(CAR_DSP_CONNECT_KEY, action, _carDspConnectAction)

    fun setCarDspDisconnectAction(action: CarDspAction) =
        persistCarDspAction(CAR_DSP_DISCONNECT_KEY, action, _carDspDisconnectAction)

    private fun persistCarDspAction(
        key: String,
        action: CarDspAction,
        flow: MutableStateFlow<CarDspAction>,
    ) {
        settings.putString(key, myJson.encodeToString<CarDspAction>(action))
        flow.update { action }
    }

    // Whether player surfaces derive their background from the current track's artwork.
    private val _dynamicColors = MutableStateFlow(
        settings.getBoolean("dynamic_colors", true),
    )
    val dynamicColors = _dynamicColors.asStateFlow()

    fun setDynamicColors(enabled: Boolean) {
        settings.putBoolean("dynamic_colors", enabled)
        _dynamicColors.update { enabled }
    }

    // Opt-in escape hatch from the compact-device portrait lock: when set, the
    // platform layer stops constraining orientation on any device.
    private val _allowLandscapeOnAllDevices = MutableStateFlow(
        settings.getBoolean("allow_landscape_all_devices", false),
    )
    val allowLandscapeOnAllDevices = _allowLandscapeOnAllDevices.asStateFlow()

    fun setAllowLandscapeOnAllDevices(enabled: Boolean) {
        settings.putBoolean("allow_landscape_all_devices", enabled)
        _allowLandscapeOnAllDevices.update { enabled }
    }

    // Opt-in, iOS 27 only: the AirPlay menu lists the players for the audio of all apps.
    private val _systemAudioOutput = MutableStateFlow(settings.getBoolean("system_audio_output", false))
    val systemAudioOutput = _systemAudioOutput.asStateFlow()

    fun setSystemAudioOutput(enabled: Boolean) {
        settings.putBoolean("system_audio_output", enabled)
        _systemAudioOutput.update { enabled }
    }

    // With it, a tap on a second player in the AirPlay menu adds the player. Without it, a tap
    // switches to the player. iOS cannot offer both.
    private val _systemAudioOutputGrouping = MutableStateFlow(
        settings.getBoolean("system_audio_output_grouping", false),
    )
    val systemAudioOutputGrouping = _systemAudioOutputGrouping.asStateFlow()

    fun setSystemAudioOutputGrouping(enabled: Boolean) {
        settings.putBoolean("system_audio_output_grouping", enabled)
        _systemAudioOutputGrouping.update { enabled }
    }

    // Opt-in, Android only: while the app has window focus, the hardware volume keys change the
    // volume of the selected remote player instead of the phone volume.
    private val _volumeKeysControlSelectedPlayer = MutableStateFlow(
        settings.getBoolean("volume_keys_control_selected_player", false),
    )
    val volumeKeysControlSelectedPlayer = _volumeKeysControlSelectedPlayer.asStateFlow()

    fun setVolumeKeysControlSelectedPlayer(enabled: Boolean) {
        settings.putBoolean("volume_keys_control_selected_player", enabled)
        _volumeKeysControlSelectedPlayer.update { enabled }
    }

    // One-time Local Network onboarding; dismissed, not "first run", so a user who
    // clears it without connecting is not re-prompted on every launch.
    private val _localNetworkOnboardingShown = MutableStateFlow(
        settings.getBoolean("local_network_onboarding_shown", false),
    )
    val localNetworkOnboardingShown = _localNetworkOnboardingShown.asStateFlow()

    fun setLocalNetworkOnboardingShown() {
        settings.putBoolean("local_network_onboarding_shown", true)
        _localNetworkOnboardingShown.update { true }
    }

    // One-time hint that the player pager swipes between players.
    private val _playerSwipeHintShown = MutableStateFlow(
        settings.getBoolean("player_swipe_hint_shown", false),
    )
    val playerSwipeHintShown = _playerSwipeHintShown.asStateFlow()

    fun setPlayerSwipeHintShown() {
        settings.putBoolean("player_swipe_hint_shown", true)
        _playerSwipeHintShown.update { true }
    }

    // Sendspin settings
    private val _sendspinEnabled = MutableStateFlow(
        settings.getBoolean("sendspin_enabled", false),
    )
    val sendspinEnabled = _sendspinEnabled.asStateFlow()

    fun setSendspinEnabled(enabled: Boolean) {
        settings.putBoolean("sendspin_enabled", enabled)
        _sendspinEnabled.update { enabled }
    }

    // Persisted dismissal of the "background usage disabled" warning (Android). Set only by an
    // explicit dialog dismissal; never auto-reset.
    private val _bgWarningDismissed = MutableStateFlow(
        settings.getBoolean("sendspin_bg_warning_dismissed", false),
    )
    val bgWarningDismissed = _bgWarningDismissed.asStateFlow()

    fun setBgWarningDismissed(dismissed: Boolean) {
        settings.putBoolean("sendspin_bg_warning_dismissed", dismissed)
        _bgWarningDismissed.update { dismissed }
    }

    // The player id the app addresses the local player by: the Sendspin identity
    // (the device's X25519 public key), written by LocalPlayerAdapter once the
    // module reports it. Persisted so consumers address the right player from
    // process start, before the first connection.
    private val _sendspinEffectivePlayerId = MutableStateFlow(
        settings.getStringOrNull("sendspin_effective_player_id") ?: "",
    )
    val sendspinEffectivePlayerId = _sendspinEffectivePlayerId.asStateFlow()

    fun setSendspinEffectivePlayerId(id: String) {
        settings.putString("sendspin_effective_player_id", id)
        _sendspinEffectivePlayerId.update { id }
    }

    // Local player settings are saved as one unit: a save publishes one value, not one per field.
    private val _sendspinPlayerSettings = MutableStateFlow(
        SendspinPlayerSettings(
            name = settings.getStringOrNull("sendspin_device_name") ?: DEVICE_NAME,
            bufferSeconds = settings.getInt("sendspin_buffer_seconds", BUFFER_SECONDS_DEFAULT)
                .coerceIn(BUFFER_SECONDS_MIN, BUFFER_SECONDS_MAX),
            codecPreference = storedCodecOrPinnedDefault(),
            bitDepth = settings.getInt("sendspin_bit_depth", BIT_DEPTH_DEFAULT)
                .takeIf { it == BIT_DEPTH_HI_RES } ?: BIT_DEPTH_DEFAULT,
            sampleRates = settings.getStringOrNull("sendspin_sample_rates")
                ?.let { name -> SampleRateRange.entries.firstOrNull { it.name == name } }
                ?: SampleRateRange.STANDARD,
            connectionOverride = SendspinConnectionSettings(
                // Migration logic: if user has custom host or non-default port, they're using custom connection
                enabled = settings.getBooleanOrNull("sendspin_use_custom_connection") ?: run {
                    val hasCustomHost = secrets.getString("sendspin_host", "").isNotEmpty()
                    val hasCustomPort =
                        settings.getInt("sendspin_port", DEFAULT_SENDSPIN_PORT) != DEFAULT_SENDSPIN_PORT
                    val useCustom = hasCustomHost || hasCustomPort
                    settings.putBoolean("sendspin_use_custom_connection", useCustom)
                    useCustom
                },
                tls = settings.getBoolean("sendspin_use_tls", false),
                host = secrets.getString("sendspin_host", ""),
                port = settings.getInt("sendspin_port", DEFAULT_SENDSPIN_PORT),
                path = settings.getString("sendspin_path", DEFAULT_SENDSPIN_PATH),
                auth = settings.getStringOrNull("sendspin_connection_auth")
                    ?.let { name -> SendspinConnectionAuth.entries.firstOrNull { it.name == name } }
                    ?: SendspinConnectionAuth.MUSIC_ASSISTANT,
            ),
            serverVolume = settings.getBoolean("sendspin_server_volume", false),
        ),
    )
    val sendspinPlayerSettings = _sendspinPlayerSettings.asStateFlow()

    /**
     * The stored codec, or the default pinned on first read. A new install gets
     * [DEFAULT_CODEC]. An install that has a server or used the local player had
     * Opus as the default, so it keeps Opus: a silent switch would raise its
     * remote-access bandwidth about tenfold.
     */
    private fun storedCodecOrPinnedDefault(): AudioCodec {
        val stored = settings.getStringOrNull("sendspin_codec_preference")
            ?.let { name -> AudioCodec.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
        return stored ?: run {
            val existingInstall = secrets.hasKey("host") || settings.hasKey("sendspin_enabled")
            (if (existingInstall) AudioCodec.OPUS else DEFAULT_CODEC)
                .also { settings.putString("sendspin_codec_preference", it.name) }
        }
    }

    fun setSendspinPlayerSettings(value: SendspinPlayerSettings) {
        settings.putString("sendspin_device_name", value.name)
        settings.putInt("sendspin_buffer_seconds", value.bufferSeconds)
        settings.remove("sendspin_buffer_capacity_mb") // Replaced by the seconds above.
        settings.putString("sendspin_codec_preference", value.codecPreference.name)
        settings.putInt("sendspin_bit_depth", value.bitDepth)
        settings.putString("sendspin_sample_rates", value.sampleRates.name)
        settings.putBoolean("sendspin_server_volume", value.serverVolume)
        with(value.connectionOverride) {
            settings.putBoolean("sendspin_use_custom_connection", enabled)
            settings.putBoolean("sendspin_use_tls", tls)
            secrets.putString("sendspin_host", host)
            settings.putInt("sendspin_port", port)
            settings.putString("sendspin_path", path)
            settings.putString("sendspin_connection_auth", auth.name)
        }
        _sendspinPlayerSettings.update { value }
    }

    // Whether the local player's now-playing slider draws the buffered-ahead segment.
    private val _showBufferVisualization = MutableStateFlow(
        settings.getBoolean("show_buffer_visualization", true),
    )
    val showBufferVisualization = _showBufferVisualization.asStateFlow()

    fun setShowBufferVisualization(show: Boolean) {
        settings.putBoolean("show_buffer_visualization", show)
        _showBufferVisualization.update { show }
    }

    // Whether the expanded player draws the track waveform on the seek bar. Off by default, and
    // apart from the `show_waveform` preference of the web frontend: a user can want it in one only.
    private val _showWaveform = MutableStateFlow(
        settings.getBoolean("show_waveform", false),
    )
    val showWaveform = _showWaveform.asStateFlow()

    fun setShowWaveform(show: Boolean) {
        settings.putBoolean("show_waveform", show)
        _showWaveform.update { show }
    }

    // The end label of the player timeline, for all players. A tap on the label switches it.
    private val _timelineEndLabel = MutableStateFlow(
        settings.getStringOrNull("timeline_end_label")
            ?.let { name -> TimelineEndLabel.entries.firstOrNull { it.name == name } }
            ?: TimelineEndLabel.DURATION,
    )
    val timelineEndLabel = _timelineEndLabel.asStateFlow()

    fun setTimelineEndLabel(label: TimelineEndLabel) {
        settings.putString("timeline_end_label", label.name)
        _timelineEndLabel.update { label }
    }

    // The last tab of the announcement dialog, so a user who always speaks opens on Speak.
    private val _announcementMode = MutableStateFlow(
        settings.getStringOrNull("announcement_mode")
            ?.let { name -> AnnouncementMode.entries.firstOrNull { it.name == name } }
            ?: AnnouncementMode.TYPE,
    )
    val announcementMode = _announcementMode.asStateFlow()

    fun setAnnouncementMode(mode: AnnouncementMode) {
        settings.putString("announcement_mode", mode.name)
        _announcementMode.update { mode }
    }

    // The chime before an announcement, for all players. Null until the user flips the switch
    // for the first time: the player's own setting applies until then.
    private val _announcementChime = MutableStateFlow(settings.getBooleanOrNull("announcement_chime"))
    val announcementChime = _announcementChime.asStateFlow()

    fun setAnnouncementChime(chime: Boolean) {
        settings.putBoolean("announcement_chime", chime)
        _announcementChime.update { chime }
    }

    // Microphone boost of a spoken announcement, in dB. Phones record speech at very different
    // levels, so this is a one-time adjustment for each device.
    private val _announcementMicGainDb = MutableStateFlow(
        settings.getInt("announcement_mic_gain_db", ANNOUNCEMENT_MIC_GAIN_DEFAULT_DB)
            .coerceIn(ANNOUNCEMENT_MIC_GAIN_RANGE_DB),
    )
    val announcementMicGainDb = _announcementMicGainDb.asStateFlow()

    fun setAnnouncementMicGainDb(db: Int) {
        val clamped = db.coerceIn(ANNOUNCEMENT_MIC_GAIN_RANGE_DB)
        settings.putInt("announcement_mic_gain_db", clamped)
        _announcementMicGainDb.update { clamped }
    }

    // User-tuned client-side playback delay (ms). LocalPlayerAdapter negates it
    // into LocalPlayerConfig.userDelayMs, so each chunk's local target time is
    //   target = serverTimeToLocal(ts) - userDelay*1000
    // Positive → play earlier, to compensate output latency the module cannot
    // see (HAL, Bluetooth). The sink's own queue needs no compensation here:
    // the scheduler's position feedback already handles it. Keep the default at
    // 0, because the server leads a stream by only 250 ms and any positive
    // default spends that lead and cuts the head of the track. Negative → play
    // later (escape hatch if this device somehow leads the group). Not reported
    // to the server. Range ±2000 ms.
    private val _sendspinStaticDelayMs = MutableStateFlow(
        settings.getInt("sendspin_static_delay_ms", 0).coerceIn(SENDSPIN_STATIC_DELAY_RANGE),
    )
    val sendspinStaticDelayMs = _sendspinStaticDelayMs.asStateFlow()

    fun setSendspinStaticDelayMs(ms: Int) {
        val clamped = ms.coerceIn(SENDSPIN_STATIC_DELAY_RANGE)
        settings.putInt("sendspin_static_delay_ms", clamped)
        _sendspinStaticDelayMs.update { clamped }
    }

    // Connection method preference
    private val _preferredConnectionMethod = MutableStateFlow(
        settings.getString("preferred_connection_method", "direct"),
    )
    val preferredConnectionMethod = _preferredConnectionMethod.asStateFlow()

    fun setPreferredConnectionMethod(method: String) {
        settings.putString("preferred_connection_method", method)
        _preferredConnectionMethod.update { method }
    }

    /**
     * Platform reference to the client certificate sent when a server asks for one (mTLS),
     * for example the Android KeyChain alias. One for all servers: the server is unknown
     * until the connection succeeds, and a certificate goes only to a server that asks.
     */
    private val _clientCertificateAlias = MutableStateFlow(
        secrets.getStringOrNull(CLIENT_CERTIFICATE_ALIAS_KEY),
    )
    override val clientCertificateAlias = _clientCertificateAlias.asStateFlow()

    fun setClientCertificateAlias(alias: String?) {
        alias?.let { secrets.putString(CLIENT_CERTIFICATE_ALIAS_KEY, it) }
            ?: secrets.remove(CLIENT_CERTIFICATE_ALIAS_KEY)
        _clientCertificateAlias.update { alias }
    }

    // WebRTC Remote Access settings
    private val _webrtcRemoteId = MutableStateFlow(
        secrets.getString("webrtc_remote_id", ""),
    )
    val webrtcRemoteId = _webrtcRemoteId.asStateFlow()

    fun setWebrtcRemoteId(remoteId: String) {
        secrets.putString("webrtc_remote_id", remoteId)
        _webrtcRemoteId.update { remoteId }
    }

    // Last successful connection mode ("direct" or "webrtc")
    // Used for auto-connect - reconnects using the last mode that worked
    private val _lastConnectionMode = MutableStateFlow(
        secrets.getStringOrNull("last_connection_mode"),
    )

    override fun setLastConnectionMode(mode: String) {
        secrets.putString("last_connection_mode", mode)
        _lastConnectionMode.update { mode }
    }

    // The player that the user picked, one for each server, because a player id is unique on
    // its server only. Null means "no explicit choice yet": the resolver in
    // `MainDataSource.resolveSelectedPlayerId` then falls back to the first visible player.
    // Written by `MainDataSource.selectPlayer` (driven by the in-app player picker). The key
    // without a server id is the choice of a version with one global choice.
    fun getLastSelectedPlayerId(serverId: String): String? =
        settings.getStringOrNull("${LAST_SELECTED_PLAYER_KEY}_$serverId")
            ?: settings.getStringOrNull(LAST_SELECTED_PLAYER_KEY)

    fun setLastSelectedPlayerId(serverId: String, id: String) {
        settings.putString("${LAST_SELECTED_PLAYER_KEY}_$serverId", id)
    }

    /**
     * Whether the first sign-in on this server already offered the Sendspin player settings.
     * Kept per server, because the local player is off by default on a new device and only
     * the first setup of a server should point at it. A logout and another manual sign-in
     * must not show it again while the player stays off.
     */
    fun sendspinOnboardingSeen(serverId: String): Boolean =
        settings.getBoolean("${SENDSPIN_ONBOARDING_SEEN_KEY}_$serverId", false)

    fun markSendspinOnboardingSeen(serverId: String) {
        settings.putBoolean("${SENDSPIN_ONBOARDING_SEEN_KEY}_$serverId", true)
    }

    // Connection history (most-recent-first, max 10 entries)
    private val _connectionHistory = MutableStateFlow(loadConnectionHistory())
    override val connectionHistory = _connectionHistory.asStateFlow()

    private fun loadConnectionHistory(): List<ConnectionHistoryEntry> {
        val json = secrets.getStringOrNull("connection_history")
        if (json != null) {
            return try { myJson.decodeFromString(json) } catch (_: Exception) { emptyList() }
        }
        // Migration: build history from legacy single-server keys (runs once on first upgrade)
        return when (secrets.getStringOrNull("last_connection_mode")) {
            "webrtc" -> {
                val id = secrets.getString("webrtc_remote_id", "").takeIf { it.isNotBlank() }
                    ?: return emptyList()
                listOf(ConnectionHistoryEntry(type = ConnectionType.WEBRTC, remoteId = id))
            }
            else -> {
                val host = secrets.getStringOrNull("host")?.takeIf { it.isNotBlank() } ?: return emptyList()
                val port = secrets.getIntOrNull("port")?.takeIf { it > 0 } ?: return emptyList()
                listOf(
                    ConnectionHistoryEntry(
                    type = ConnectionType.DIRECT,
                    host = host,
                    port = port,
                    isTls = secrets.getBoolean("isTls", false),
                ),
                )
            }
        }
    }

    override fun addOrUpdateHistoryEntry(entry: ConnectionHistoryEntry) {
        val updated = _connectionHistory.value
            .filter {
                // Replace the same server at the same address, and absorb any entry that
                // predates server ids. Keep a different server on the same address.
                it.historyKey != entry.historyKey &&
                    !(it.serverIdentifier == entry.serverIdentifier && it.serverId == null)
            }
            .let { listOf(entry) + it }
            .take(ConnectionHistoryEntry.MAX_ENTRIES)
        secrets.putString("connection_history", myJson.encodeToString(updated))
        _connectionHistory.update { updated }
    }

    fun removeHistoryEntry(historyKey: String) {
        val updated = _connectionHistory.value.filter { it.historyKey != historyKey }
        secrets.putString("connection_history", myJson.encodeToString(updated))
        _connectionHistory.update { updated }
    }

    // UI preferences
    init {
        // Migrate legacy global "items_row_mode" boolean to per-MediaType "view_mode_*" enum.
        val legacyKey = "items_row_mode"
        if (settings.hasKey(legacyKey)) {
            val legacy = if (settings.getBoolean(legacyKey, false)) ViewMode.LIST else ViewMode.GRID
            MediaType.entries.forEach { mediaType ->
                val key = viewModeKey(mediaType)
                if (!settings.hasKey(key)) settings.putString(key, legacy.name)
            }
            settings.remove(legacyKey)
        }
        // A tap follows the user's click actions on the server, so the local tap table is unused.
        settings.remove("default_click_actions")
    }

    private val viewModeFlows = mutableMapOf<MediaType, MutableStateFlow<ViewMode>>()

    private fun viewModeKey(mediaType: MediaType) = "view_mode_${mediaType.name}"

    private fun viewModeFlow(mediaType: MediaType) = viewModeFlows.getOrPut(mediaType) {
        val stored = settings.getStringOrNull(viewModeKey(mediaType))
        val initial = stored?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() } ?: ViewMode.GRID
        MutableStateFlow(initial)
    }

    // One read-only view per type: Compose restarts a collector when the flow instance changes.
    private val viewModeViews = mutableMapOf<MediaType, StateFlow<ViewMode>>()

    fun viewMode(mediaType: MediaType): StateFlow<ViewMode> =
        viewModeViews.getOrPut(mediaType) { viewModeFlow(mediaType).asStateFlow() }

    fun setViewMode(mediaType: MediaType, mode: ViewMode) {
        settings.putString(viewModeKey(mediaType), mode.name)
        viewModeFlow(mediaType).update { mode }
    }

    // Per-MediaType library filters, persisted like view mode (settings are the
    // source of truth; the VM folds emissions back into state).
    private val libraryFilterFlows = mutableMapOf<MediaType, MutableStateFlow<LibraryFilters>>()

    private fun libraryFiltersKey(mediaType: MediaType) = "library_filters_${mediaType.name}"

    private fun libraryFiltersFlow(mediaType: MediaType) = libraryFilterFlows.getOrPut(mediaType) {
        MutableStateFlow(loadLibraryFilters(mediaType))
    }

    fun libraryFilters(mediaType: MediaType) = libraryFiltersFlow(mediaType).asStateFlow()

    fun setLibraryFilters(mediaType: MediaType, filters: LibraryFilters) {
        settings.putString(libraryFiltersKey(mediaType), myJson.encodeToString(filters))
        libraryFiltersFlow(mediaType).update { filters }
    }

    private fun loadLibraryFilters(mediaType: MediaType): LibraryFilters {
        settings.getStringOrNull(libraryFiltersKey(mediaType))?.let { raw ->
            // coerceInputValues shields top-level nullable enums, but NOT unknown
            // elements inside albumTypes; a full runCatching fallback is required.
            return runCatching {
                myJson.decodeFromString<LibraryFilters>(raw)
            }.getOrDefault(LibraryFilters())
        }
        // Legacy migration: fold the old genres-only single-key filters into the
        // new per-type object, then drop the legacy keys.
        if (mediaType == MediaType.GENRE) {
            val legacyEmpty = settings.getStringOrNull("genre_empty_filter")
                ?.let { runCatching { GenreEmptyFilter.valueOf(it) }.getOrNull() }
            val legacyType = MediaType.fromServer(settings.getStringOrNull("genre_media_type_filter"))
            if (legacyEmpty != null || legacyType != null) {
                val migrated = LibraryFilters(
                    hideEmpty = legacyEmpty ?: GenreEmptyFilter.DEFAULT,
                    genreMediaType = legacyType,
                )
                settings.putString(libraryFiltersKey(mediaType), myJson.encodeToString(migrated))
                settings.remove("genre_empty_filter")
                settings.remove("genre_media_type_filter")
                return migrated
            }
        }
        return LibraryFilters()
    }

    // Per-MediaType library-list sort, persisted like view mode and filters. The
    // ViewModel is the only writer, so a plain get/set is enough — no flow. The fields depend on
    // the server, so `LibrarySortMenu.resolve` checks the value, not this repository.
    fun getSortOption(mediaType: MediaType): SortOption? =
        settings.getStringOrNull(librarySortKey(mediaType))?.let { parseSortOption(it) }

    fun setSortOption(mediaType: MediaType, option: SortOption) {
        settings.putString(librarySortKey(mediaType), serializeSortOption(option))
    }

    private fun librarySortKey(mediaType: MediaType) = "library_sort_${mediaType.name}"

    // Audiobook-library display choice; the library ViewModel is the only writer, like sort.
    fun getSeriesGrouping(): SeriesGrouping =
        settings.getStringOrNull(SERIES_GROUPING_KEY)
            ?.let { runCatching { SeriesGrouping.valueOf(it) }.getOrNull() }
            ?: SeriesGrouping.FLAT

    fun setSeriesGrouping(grouping: SeriesGrouping) {
        settings.putString(SERIES_GROUPING_KEY, grouping.name)
    }

    // Podcast-episodes display choice, shared by every podcast; the item ViewModel is the only writer.
    fun getPodcastEpisodesPlayedFilter(): PlayedFilter =
        settings.getStringOrNull(PODCAST_EPISODES_PLAYED_FILTER_KEY)
            ?.let { runCatching { PlayedFilter.valueOf(it) }.getOrNull() }
            ?: PlayedFilter.ALL

    fun setPodcastEpisodesPlayedFilter(filter: PlayedFilter) {
        settings.putString(PODCAST_EPISODES_PLAYED_FILTER_KEY, filter.name)
    }

    fun getSortOption(context: SubItemContext): SortOption {
        // A fixed-order context has no chip, so a value persisted by an older app version could
        // never be changed back — including a stale descending flag on ORIGINAL. Ignore it outright.
        if (!SortConfig.isUserSortable(context)) return SortConfig.defaultFor(context)
        val stored = settings.getStringOrNull("sort_sub_${context.name}")?.let { parseSortOption(it) }
        return stored?.takeIf { it.field in SortConfig.fieldsFor(context) }
            ?: SortConfig.defaultFor(context)
    }

    fun setSortOption(context: SubItemContext, option: SortOption) {
        settings.putString("sort_sub_${context.name}", serializeSortOption(option))
    }

    /**
     * The server sort of an album or playlist track listing (server 2.11). A key of its own, so a
     * client-side choice that an older app version stored for the context does not come back.
     * Resolve it against the server offers before use.
     */
    fun getListingSort(context: SubItemContext): SortOption? =
        settings.getStringOrNull("sort_listing_${context.name}")?.let { parseSortOption(it) }

    fun setListingSort(context: SubItemContext, option: SortOption) {
        settings.putString("sort_listing_${context.name}", serializeSortOption(option))
    }

    private fun serializeSortOption(option: SortOption) = "${option.field.name}:${option.descending}"

    private fun parseSortOption(raw: String): SortOption? {
        val parts = raw.split(":")
        if (parts.size != 2) return null
        val field = runCatching { SortField.valueOf(parts[0]) }.getOrNull() ?: return null
        val desc = parts[1].toBooleanStrictOrNull() ?: return null
        return SortOption(field, desc)
    }

    companion object {
        /** The range of the local player's static delay, in ms. Positive plays earlier. */
        val SENDSPIN_STATIC_DELAY_RANGE = -2000..2000

        /** The microphone boost of a spoken announcement, in dB. The default sits in the middle. */
        val ANNOUNCEMENT_MIC_GAIN_RANGE_DB = 0..24
        const val ANNOUNCEMENT_MIC_GAIN_DEFAULT_DB = 12

        private const val CAR_DSP_CONNECT_KEY = "car_dsp_action_connect"
        private const val CAR_DSP_DISCONNECT_KEY = "car_dsp_action_disconnect"

        // Keys below live in `secrets`, not in `settings`. Add a new key here
        // when it authenticates to the user's server or identifies it.
        private const val LOCAL_HOME_ROWS_KEY = "home_rows_config"
        private const val LEGACY_HIDDEN_FOLDERS_KEY = "hidden_recommendation_folders"
        private const val TOKEN_PREFIX = "token_"
        private const val SERVER_ID_PREFIX = "id_"
        private const val KNOWN_USERS_KEY = "known_users"
        private const val PENDING_SIGN_IN_KEY = "pending_sign_in"
        private const val LAST_SELECTED_PLAYER_KEY = "last_selected_player_id"
        private const val LOCAL_ONLY_AWAY_SERVERS_KEY = "local_only_away_servers"
        private const val SENDSPIN_ONBOARDING_SEEN_KEY = "sendspin_onboarding_seen"
        private const val CLIENT_CERTIFICATE_ALIAS_KEY = "client_certificate_alias"
        private const val SERIES_GROUPING_KEY = "library_series_grouping"
        private const val PODCAST_EPISODES_PLAYED_FILTER_KEY = "podcast_episodes_played_filter"
        private val SECRET_STRING_KEYS = listOf(
            "host",
            "webrtc_remote_id",
            "last_connection_mode",
            "connection_history",
            KNOWN_USERS_KEY,
            "sendspin_host",
        )

        val CODECS: List<AudioCodec> = listOf(AudioCodec.OPUS, AudioCodec.FLAC, AudioCodec.PCM)
        val DEFAULT_CODEC: AudioCodec = AudioCodec.FLAC
        const val DEVICE_NAME: String = "My Phone"
        const val DEFAULT_SENDSPIN_PORT: Int = 8095
        const val DEFAULT_SENDSPIN_PATH: String = "/sendspin"

        // Seconds of audio the local player buffers; the module turns them into the
        // `buffer_capacity` bytes. The server sends at most 30 s ahead.
        const val BUFFER_SECONDS_MIN: Int = 5
        const val BUFFER_SECONDS_MAX: Int = 30
        const val BUFFER_SECONDS_STEP: Int = 5
        const val BUFFER_SECONDS_DEFAULT: Int = 10
        const val BYTES_PER_MB: Int = 1_000_000
        const val BIT_DEPTH_DEFAULT: Int = 16
        const val BIT_DEPTH_HI_RES: Int = 24
    }
}
