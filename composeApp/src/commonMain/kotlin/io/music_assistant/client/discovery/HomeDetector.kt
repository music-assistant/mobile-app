package io.music_assistant.client.discovery

import co.touchlab.kermit.Logger
import io.music_assistant.client.utils.NetworkLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Home is the network that the server advertises itself on. */
enum class HomePresence { UNKNOWN, HOME, AWAY }

/**
 * Tells whether the device is on the network of the server [watchedServerId] (null watches nothing).
 *
 * It looks for the server only while the app is in the foreground, so [presence] keeps its last
 * value in the background. A found server means home until the network changes, because a missing
 * mDNS answer proves little. Away needs a search without an answer, so a short Wi-Fi drop at home
 * does not count. After that the search goes on, and a late answer still means home. A search that
 * fails or that the system holds back leaves the value as it is. A device in a car ([inCar]) is away at once, also on the Wi-Fi
 * of the driveway, so the app and the car show the same player.
 */
class HomeDetector(
    private val browser: MdnsBrowser,
    network: Flow<NetworkLink?>,
    watchedServerId: Flow<String?>,
    inCar: Flow<Boolean>,
    scope: CoroutineScope,
) {
    private data class Inputs(
        val serverId: String?,
        val link: NetworkLink?,
        val isInCar: Boolean,
        val isForeground: Boolean,
    )

    private val log = Logger.withTag("HomeDetector")
    private val foreground = MutableStateFlow(false)

    private val _presence = MutableStateFlow(HomePresence.UNKNOWN)
    val presence: StateFlow<HomePresence> = _presence.asStateFlow()

    private val _resolved = MutableStateFlow(true)

    /**
     * False from the moment the app comes to the foreground until the search for the current network
     * has ended. [presence] holds the last answer in the background, so wait for this before trusting it.
     */
    val resolved: StateFlow<Boolean> = _resolved.asStateFlow()

    private var lastServerId: String? = null

    /** The network that the server was found on. */
    private var homeLink: NetworkLink? = null

    init {
        scope.launch {
            combine(watchedServerId, network, inCar, foreground, ::Inputs)
                .distinctUntilChanged()
                .collectLatest(::onInputs)
        }
    }

    fun setForeground(isForeground: Boolean) {
        if (isForeground && !foreground.value) _resolved.value = false
        foreground.value = isForeground
    }

    /** A live look for [serverId] on this network while the flow is collected. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun lookFor(serverId: String): Flow<HomePresence> =
        isAdvertised(serverId)
            .catch { e ->
                log.w(e) { "Server search failed" }
                emit(false)
            }
            .onStart { emit(false) } // A browse that does not run gives no value.
            .distinctUntilChanged()
            .transformLatest { found ->
                if (!found) delay(LOOK_TIMEOUT)
                emit(if (found) HomePresence.HOME else HomePresence.AWAY)
            }

    private suspend fun onInputs(inputs: Inputs) {
        if (inputs.isForeground) _resolved.value = false
        val serverId = inputs.serverId
        if (serverId != lastServerId) {
            lastServerId = serverId
            homeLink = null
            _presence.value = HomePresence.UNKNOWN
        }
        if (serverId == null) return resolve()
        if (inputs.isInCar) return settle(HomePresence.AWAY, link = null)
        val link = inputs.link?.takeIf { inputs.isForeground && it != homeLink } ?: return resolve()
        search(serverId, link)
    }

    private suspend fun search(serverId: String, link: NetworkLink) = try {
        coroutineScope {
            fun giveUpAfter(timeout: Duration) = launch {
                delay(timeout)
                settle(HomePresence.AWAY, link = null)
            }
            if (link.isCellular) {
                giveUpAfter(CELLULAR_GRACE)
            } else {
                var giveUp: Job? = null
                isAdvertised(serverId)
                    .onEach { giveUp = giveUp ?: giveUpAfter(SEARCH_TIMEOUT) }
                    .first { it }
                giveUp?.cancelAndJoin()
                settle(HomePresence.HOME, link)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.w(e) { "Server search failed" }
        resolve()
    }

    private fun resolve() {
        _resolved.value = true
    }

    private fun settle(presence: HomePresence, link: NetworkLink?) {
        if (_presence.value != presence) log.i { "Presence: $presence" }
        homeLink = link
        _presence.value = presence
        resolve()
    }

    private fun isAdvertised(serverId: String): Flow<Boolean> =
        browser.browse(MUSIC_ASSISTANT_SERVICE_TYPE)
            .map { services -> services.any { it.txt["server_id"] == serverId } }

    companion object {
        /** Covers a lost first mDNS query and its repeats. */
        val SEARCH_TIMEOUT = 8.seconds

        /** Covers a phone that wakes up on mobile data before it joins the Wi-Fi. */
        val CELLULAR_GRACE = 2.seconds
        private val LOOK_TIMEOUT = 3.seconds
    }
}
