package io.music_assistant.client.api

import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A page reachable via a `musicassistant://app/<page>` deep link. */
sealed interface DeepLinkDestination {
    /** The player that the link selects (`?player=<id|name|local>`), null = keep the selected player. */
    val playerIdOrName: String?

    data class Home(override val playerIdOrName: String? = null) : DeepLinkDestination

    /** Library tab. [mediaType] null = tab root; set = a category list (`/library/<category>`). */
    data class Library(
        val mediaType: MediaType? = null,
        override val playerIdOrName: String? = null,
    ) : DeepLinkDestination

    // Future: data class Search(query: String?) — wire query through the
    // existing pendingSearch hoist in MainNavRoot when needed.
    data class Search(override val playerIdOrName: String? = null) : DeepLinkDestination

    /** Expand the players (now-playing) layout over the current tab. */
    data class Players(override val playerIdOrName: String? = null) : DeepLinkDestination

    /**
     * Play the media item [uri] (`/play?uri=<uri>`) on [playerIdOrName]. [option] (`&option=<queue option>`) defaults
     * to "Play now".
     */
    data class Play(
        val uri: String,
        override val playerIdOrName: String? = null,
        val option: QueueOption = QueueOption.REPLACE,
    ) : DeepLinkDestination

    /** Room correction from the QR code the web app shows (`/room-correction?player_id=<id>` or `?session_id=<id>`). */
    data class RoomCorrection(val link: RoomCorrectionLink) : DeepLinkDestination {
        // The link page names its own player, so the selected one stays.
        override val playerIdOrName: String? get() = null
    }
}

/**
 * App-wide carrier for in-app navigation deep links arriving from outside the
 * Compose tree (Android Intents, iOS `onOpenURL` / Universal Links).
 *
 * Holds the *latest pending* destination in a retained [StateFlow] rather than a
 * one-shot channel. This is deliberate: the consumer
 * ([io.music_assistant.client.ui.compose.home.MainNavigationRoot]) can be
 * composed, torn down, and re-composed during the cold-launch auth churn
 * (Main → Settings → Main as `sessionState` resolves). A one-shot channel gets
 * drained by the first, doomed instance and the rebuilt instance sees nothing.
 * A retained value survives that churn: the consumer applies it only once it is
 * authenticated and then calls [consume] to clear it, so it is honored exactly
 * once by the instance that actually stays on screen.
 */
class DeepLinkBus {
    private val _pending = MutableStateFlow<DeepLinkDestination?>(null)
    val pending: StateFlow<DeepLinkDestination?> = _pending.asStateFlow()

    /**
     * Parses a page deep link and stores it as the pending destination. Accepts
     * both forms:
     *  - custom scheme:    `musicassistant://app/<page>`         (host == "app")
     *  - App/Universal Link: `https://<domain>/app/<page>`       (first path segment == "app")
     *
     * The owning domain is enforced by the OS (Android intent-filter / iOS
     * associated-domains), so we key only on the `app` marker and the page
     * segment — keeping this layer domain-agnostic. Silently ignores anything
     * that isn't a recognized page link (OAuth callbacks, unknown paths,
     * unrelated URLs). Non-suspending; safe to call from any context.
     */
    fun handle(urlString: String) {
        parse(urlString)?.let { _pending.value = it }
    }

    /** Clear [dest] once applied. No-op if a newer link superseded it meanwhile. */
    fun consume(dest: DeepLinkDestination) {
        _pending.compareAndSet(dest, null)
    }

    companion object {
        /** `player` value that names this device's built-in (local) player. */
        const val LOCAL_PLAYER = "local"

        /** The destination of a page link (see [handle]), or null for any other URL. */
        fun parse(urlString: String): DeepLinkDestination? {
            val url = runCatching { Url(urlString) }.getOrNull() ?: return null
            val route = url.appRoute() ?: return null
            val player = url.parameters.nonBlank("player")
            return when (route.firstOrNull() ?: "home") {  // bare ".../app" → home
                "home" -> DeepLinkDestination.Home(player)
                "library" -> {
                    // /library → tab root; /library/<category> → that category list.
                    // A present-but-unknown category is rejected (whole link ignored)
                    // rather than silently landing on the tab root.
                    val sub = route.getOrNull(1)
                    DeepLinkDestination.Library(
                        mediaType = if (sub == null) null else LIBRARY_ROUTES[sub] ?: return null,
                        playerIdOrName = player,
                    )
                }
                "search" -> DeepLinkDestination.Search(player)
                "players" -> DeepLinkDestination.Players(player)
                "play" -> DeepLinkDestination.Play(
                    // Only a Music Assistant media uri (`<provider>://<type>/<id>`) is playable.
                    uri = url.parameters.nonBlank("uri")?.takeIf { "://" in it } ?: return null,
                    playerIdOrName = player,
                    // A present-but-unknown option rejects the link rather than guessing.
                    option = url.parameters.nonBlank("option")
                        ?.let { value -> QueueOption.entries.find { it.serverValue == value } ?: return null }
                        ?: QueueOption.REPLACE,
                )
                "room-correction" -> roomCorrection(url.parameters)
                else -> return null
            }
        }

        /** True for any app link (see [handle]), also one that [parse] rejects. */
        fun isAppLink(urlString: String): Boolean =
            runCatching { Url(urlString) }.getOrNull()?.appRoute() != null

        /** The route segments after the `app` marker, or null if this is not an app link. */
        private fun Url.appRoute(): List<String>? {
            val segments = encodedPath.split('/').filter { it.isNotEmpty() }
            return when {
                host == "app" -> segments                              // musicassistant://app/<route...>
                segments.firstOrNull() == "app" -> segments.drop(1)   // https://<domain>/app/<route...>
                else -> null
            }
        }

        private fun Parameters.nonBlank(name: String) =
            get(name)?.trim()?.takeIf { it.isNotEmpty() }

        private fun roomCorrection(parameters: Parameters): DeepLinkDestination.RoomCorrection? =
            (
                parameters.nonBlank("session_id")?.let(RoomCorrectionLink::Session)
                    ?: parameters.nonBlank("player_id")?.let(RoomCorrectionLink::Player)
                )?.let(DeepLinkDestination::RoomCorrection)

        /**
         * The shareable App/Universal Link that plays [mediaUri] on [player] (an id, a name or
         * [LOCAL_PLAYER]), or on the player selected when it opens if null.
         * The app claims the `www` host only.
         */
        fun playLink(mediaUri: String, player: String? = null): String =
            URLBuilder("https://www.music-assistant.io").apply {
                appendPathSegments("app", "play")
                parameters.append("uri", mediaUri)
                player?.let { parameters.append("player", it) }
            }.buildString()

        /**
         * Deep-link contract for `/library/<category>` segments. Intentionally
         * an explicit table (not derived from a UI enum) so this layer stays
         * UI-independent and the public URL names are stable. Plural by
         * convention, matching the in-app category labels.
         */
        private val LIBRARY_ROUTES = mapOf(
            "artists" to MediaType.ARTIST,
            "albums" to MediaType.ALBUM,
            "tracks" to MediaType.TRACK,
            "playlists" to MediaType.PLAYLIST,
            "audiobooks" to MediaType.AUDIOBOOK,
            "podcasts" to MediaType.PODCAST,
            "radios" to MediaType.RADIO,
            "genres" to MediaType.GENRE,
        )
    }
}
