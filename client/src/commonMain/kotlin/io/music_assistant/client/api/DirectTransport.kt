package io.music_assistant.client.api

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.receiveDeserialized
import io.ktor.client.plugins.websocket.sendSerialized
import io.ktor.client.plugins.websocket.ws
import io.ktor.websocket.close
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.Volatile

class DirectTransport(
    private val clientProvider: () -> HttpClient,
    private val connectionInfoProvider: () -> ConnectionInfo,
    parentScope: CoroutineScope,
    private val networkAvailable: StateFlow<Boolean>? = null,
    /** A resumed session retries a failed first attempt, like a dropped connection. */
    private val retryInitialFailure: Boolean = false,
    /** Runs on each state write, on the writing thread. See [TransportStateFlow]. */
    onStateChange: () -> Unit = {},
) : Transport {
    private val logger = Logger.withTag("Session.DirectTransport")

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        logger.e(throwable) { "Uncaught exception in DirectTransport scope" }
        when (_state.value) {
            TransportState.Connected -> disconnect()
            TransportState.Connecting, is TransportState.Reconnecting ->
                _state.value = TransportState.Failed(
                    Exception("Recovery machinery died: ${throwable.message}", throwable),
                )
            TransportState.Disconnected, is TransportState.Failed -> Unit
        }
    }

    private val scope: CoroutineScope = CoroutineScope(
        parentScope.coroutineContext +
            SupervisorJob(parentScope.coroutineContext[Job]) +
            exceptionHandler,
    )

    private val _state = TransportStateFlow(onStateChange)
    override val state = _state.asStateFlow()

    private val _messages = MutableSharedFlow<JsonObject>(extraBufferCapacity = 10)
    override val messages = _messages.asSharedFlow()

    private var connectionJob: Job? = null

    @Volatile
    private var session: DefaultClientWebSocketSession? = null
    private var wasConnected = false

    override fun connect() {
        connectionJob?.cancel()
        wasConnected = false
        connectionJob = scope.launch {
            _state.value = TransportState.Connecting
            try {
                openWebSocket(connectionInfoProvider())
                // Returned normally = was connected, then connection dropped
                if (wasConnected) startReconnection()
            } catch (e: Exception) {
                // Ktor ends a dead Darwin socket with a CancellationException. Only the
                // cancellation of this job ends it; any other one is a lost connection.
                if (e is kotlinx.coroutines.CancellationException) ensureActive()
                if (wasConnected || retryInitialFailure) {
                    if (!wasConnected) logger.w { "Initial connection failed, retrying: ${e.message}" }
                    startReconnection()
                } else {
                    logger.w { "Initial connection failed: ${e.message}" }
                    _state.value = TransportState.Failed(explained(e))
                }
            }
        }
    }

    /** Names the cause when the address is Home Assistant, whose page fails the WebSocket upgrade. */
    private suspend fun explained(error: Exception): Exception =
        if (servesHomeAssistant(clientProvider, connectionInfoProvider())) {
            HomeAssistantAddressException(error)
        } else {
            error
        }

    private suspend fun openWebSocket(
        info: ConnectionInfo,
        onConnected: () -> Unit = {},
    ) {
        val block: suspend DefaultClientWebSocketSession.() -> Unit = {
            session = this
            wasConnected = true
            _state.value = TransportState.Connected
            onConnected()
            try {
                while (true) {
                    val message: JsonObject = receiveDeserialized()
                    _messages.emit(message)
                }
            } catch (@Suppress("SwallowedException") e: ClosedReceiveChannelException) {
                // Expected on graceful close — the channel-closed exception type IS the signal.
                logger.i { "WebSocket connection closed" }
            } finally {
                session = null
            }
        }
        // Scheme, host, port and any reverse-proxy base path all live in `wsUrl`.
        clientProvider().ws(urlString = "${info.wsUrl}/ws", block = block)
    }

    private suspend fun startReconnection() {
        // Outer loop: each successful-then-dropped connection gets a fresh attempt cycle.
        while (true) {
            val reconnected = runReconnectionLoop(
                maxAttempts = DEFAULT_MAX_RECONNECT_ATTEMPTS,
                networkAvailable = networkAvailable,
                onAttemptStarting = { _state.value = TransportState.Reconnecting(it) },
                tryConnect = { attempt ->
                    var connectedThisAttempt = false
                    try {
                        logger.i { "Reconnect attempt $attempt" }
                        openWebSocket(connectionInfoProvider()) { connectedThisAttempt = true }
                        // Returned normally = was connected, then dropped — signal success for fresh cycle
                        true
                    } catch (e: Exception) {
                        // As in connect(): a cancellation that is not ours is a failed attempt.
                        if (e is kotlinx.coroutines.CancellationException) currentCoroutineContext().ensureActive()
                        logger.w { "Reconnect attempt $attempt failed: ${e.message}" }
                        // If we reached Connected during this attempt, treat the drop as a
                        // fresh-cycle trigger so the next reconnect starts at attempt 0.
                        connectedThisAttempt
                    }
                },
            )
            if (!reconnected) {
                _state.value = TransportState.Failed(Exception("Max reconnect attempts reached"))
                return
            }
            // Was reconnected but connection dropped again — start fresh cycle
        }
    }

    override suspend fun send(message: JsonObject) {
        val s = session ?: error("Not connected")
        s.sendSerialized(message)
    }

    override fun disconnect() {
        connectionJob?.cancel()
        connectionJob = null
        val s = session
        session = null
        if (s != null) {
            scope.launch { s.close() }
        }
        _state.value = TransportState.Disconnected
    }

    override fun close() {
        scope.cancel()
    }
}
