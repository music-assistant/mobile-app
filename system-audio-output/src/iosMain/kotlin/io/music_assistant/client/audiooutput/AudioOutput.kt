package io.music_assistant.client.audiooutput

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.server.ServerPlayer
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.sendspinSourceInstanceId
import io.music_assistant.client.data.model.server.sendspinSourceUri
import io.music_assistant.client.utils.myJson
import io.music_assistant.sendspin.api.CapturedAudio
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * The system audio output, for the Swift extension. Call it on the main thread, except [push].
 * The callbacks come on the main thread.
 */
class AudioOutput private constructor(
    private val store: AudioOutputStore,
    private val server: AudioOutputServer,
) {
    private val log = Logger.withTag("AudioOutput")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http = HttpClient(Darwin)
    private val api = HttpMusicAssistantApi(http, server)
    private val selection = PlayerSelection(api, scope)
    private var source: AudioOutputSource? = null

    /** The server, which iOS must reach before it shows the players. */
    val host: String = server.host
    val port: Int = server.port
    val allowsGrouping: Boolean = store.allowsGrouping

    /** The players from the last time. */
    fun knownPlayers(): List<OutputPlayer> = store.players

    /** Gives the players that the server has now, or null if it does not answer. */
    fun loadPlayers(done: (List<OutputPlayer>?) -> Unit) {
        scope.launch {
            val players = attempt("players") {
                outputPlayers(api.send(Request.Player.all()).decodeEach<ServerPlayer>(), server.ownPlayerId)
            }
            players?.let { store.players = it }
            done(players)
        }
    }

    /** Plays the system audio on [playerId] too. The first call connects to the server. */
    fun select(playerId: String) {
        selection.add(playerId)
        if (source != null) return
        source = AudioOutputSource(
            server = server,
            pair = ::pair,
            scope = scope,
        ) { config, approvePairing ->
            AudioOutputSource.sendspinClient(config, approvePairing, store.sendspinKeys, http, server.appVersion, scope)
        }.also { it.start(::play) }
    }

    /** The server refuses the request until it has the new player in its list. */
    private suspend fun pair(token: String) {
        repeat(PAIR_ATTEMPTS) {
            attempt("pairing") { api.send(pairRequest(token)) }?.let { return }
            delay(PAIR_RETRY_MILLIS)
        }
        error("The server does not pair this device")
    }

    fun deselect(playerId: String) = selection.remove(playerId)

    private fun play(clientId: String) {
        scope.launch {
            val providers = attempt("providers") {
                api.send(Request.Provider.all()).decodeEach<ServerProviderInstance>()
            }
            providers?.let(::sendspinSourceInstanceId)
                ?.let { selection.play(sendspinSourceUri(it, clientId)) }
                ?: log.e { "The server has no Sendspin sources" }
        }
    }

    /** [volume] is 0 to 100. */
    fun setVolume(playerId: String, volume: Int) = selection.setVolume(playerId, volume)

    fun setMuted(playerId: String, muted: Boolean) = selection.setMuted(playerId, muted)

    /**
     * Interleaved 24-bit stereo at 48 kHz. [hostMicros] is the `mach_absolute_time` of the first
     * frame, and [silent] tells that every sample is zero. Call it from one thread, but not from the
     * realtime thread: it allocates.
     */
    @OptIn(ExperimentalForeignApi::class)
    fun push(bytes: COpaquePointer, count: Int, hostMicros: Long, silent: Boolean) {
        source?.push(CapturedAudio(bytes.readBytes(count), hostMicros), silent)
    }

    /** Sends the last commands and the goodbye. Nothing works after it. */
    fun stop(done: () -> Unit) {
        scope.launch {
            selection.finish()
            source?.stop()
            done()
        }
    }

    /** Ends an output that has no selected player. Nothing works after it. */
    fun close() {
        scope.cancel()
        http.close()
    }

    private suspend fun <T> attempt(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.w { "$what: ${e.message}" }
        null
    }

    companion object {
        private const val PAIR_ATTEMPTS = 5
        private const val PAIR_RETRY_MILLIS = 500L
        private const val PAIR_WEB_PLAYER_COMMAND = "sendspin/pair_web_player"

        /** Null while the app has the feature off, or has no server that the extension can use. */
        fun create(accessGroup: String): AudioOutput? {
            val store = AudioOutputStore.keychain(accessGroup)
            return store.server?.let { AudioOutput(store, it) }
        }

        /** Sends the log lines to [write]. The default writer makes each line private in the system log. */
        fun logTo(write: (String) -> Unit) = Logger.setLogWriters(
            object : LogWriter() {
                override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) =
                    write(listOfNotNull("$severity $tag: $message", throwable?.toString()).joinToString(" - "))
            },
        )

        private fun pairRequest(token: String) = Request(
            command = PAIR_WEB_PLAYER_COMMAND,
            args = buildJsonObject { put("pairing_token", JsonPrimitive(token)) },
        )
    }
}

/** An entry with an unexpected shape must not hide the others. */
internal inline fun <reified T> JsonElement.decodeEach(): List<T> = (this as? JsonArray).orEmpty()
    .mapNotNull { runCatching { myJson.decodeFromJsonElement<T>(it) }.getOrNull() }
