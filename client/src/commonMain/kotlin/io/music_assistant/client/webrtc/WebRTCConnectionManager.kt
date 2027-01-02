// Reconnection delay constants inline-documented at use site.
@file:Suppress("MagicNumber")

package io.music_assistant.client.webrtc

import co.touchlab.kermit.Logger
import io.ktor.client.webrtc.WebRtcClient
import io.ktor.utils.io.ExperimentalKtorApi
import io.music_assistant.client.webrtc.model.PeerConnectionStateValue
import io.music_assistant.client.webrtc.model.RemoteId
import io.music_assistant.client.webrtc.model.SignalingMessage
import io.music_assistant.client.webrtc.model.WebRTCConnectionState
import io.music_assistant.client.webrtc.model.WebRTCError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Manages WebRTC connection lifecycle and orchestrates signaling + peer connection.
 *
 * This is the main entry point for WebRTC connections. It coordinates:
 * - SignalingClient: WebSocket connection to signaling server
 * - PeerConnectionWrapper: Native WebRTC peer connection
 * - Data channel management for MA API communication
 *
 * Connection Flow:
 * 1. connect(remoteId) called
 * 2. Connect to signaling server
 * 3. Send Connect message with Remote ID
 * 4. Receive SessionReady (ICE servers, session ID)
 * 5. Initialize peer connection with ICE servers
 * 6. Create SDP offer
 * 7. Send Offer to signaling server
 * 8. Receive Answer from server
 * 9. Check the certificate in the answer against the Remote ID, then set it in the peer connection
 * 10. Exchange ICE candidates
 * 11. Data channel "ma-api" opened by server
 * 12. Connected!
 *
 * Usage:
 * ```kotlin
 * val manager = WebRTCConnectionManager(signalingClient, scope)
 *
 * // Observe state
 * manager.connectionState.collect { state ->
 *     when (state) {
 *         is WebRTCConnectionState.Connected -> println("Connected!")
 *         is WebRTCConnectionState.Error -> println("Error: ${state.error}")
 *     }
 * }
 *
 * // Connect
 * manager.connect(RemoteId.parse("PGSVXKGZ-JCFA6-MOH4U-PBH5Q9HY")!!)
 *
 * // Send message over data channel
 * manager.send("""{"type":"command","data":{...}}""")
 *
 * // Disconnect
 * manager.disconnect()
 * ```
 */
@OptIn(ExperimentalKtorApi::class)
class WebRTCConnectionManager(
    private val webRtcClient: WebRtcClient,
    private val signalingClient: SignalingClient,
    private val scope: CoroutineScope,
) {
    val diagnostics: WebRTCDiagnostics = signalingClient.diagnostics
    private val logger = Logger.withTag("Session.WebRTCConnectionManager")
    private val mutex = Mutex()

    private var peerConnection: PeerConnectionWrapper? = null
    private var dataChannel: DataChannelWrapper? = null
    private var sendspinDataChannelInternal: DataChannelWrapper? = null
    private var httpProxyDataChannelInternal: DataChannelWrapper? = null
    private var signalingMessageListenerJob: Job? = null
    private var iceCandidateJob: Job? = null
    private var dataChannelListenerJob: Job? = null
    private var connectionStateJob: Job? = null
    private var messageListenerJob: Job? = null
    private var dataChannelStateJob: Job? = null
    private var connectionTimeoutJob: Job? = null
    private var iceDisconnectGraceJob: Job? = null
    private var currentSessionId: String? = null
    private var currentRemoteId: RemoteId? = null

    private val _connectionState =
        MutableStateFlow<WebRTCConnectionState>(WebRTCConnectionState.Idle)
    val connectionState: StateFlow<WebRTCConnectionState> = _connectionState.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<String>(extraBufferCapacity = 100)
    val incomingMessages: SharedFlow<String> = _incomingMessages.asSharedFlow()

    /**
     * Sendspin data channel for audio streaming, created with the offer.
     * A later one opens in-band through [openDataChannel]. Null when not connected via WebRTC.
     */
    val sendspinDataChannel: DataChannelWrapper?
        get() = sendspinDataChannelInternal

    /**
     * Opens the dedicated image channel, on which the server answers proxied HTTP requests
     * (album art, previews) so they stop queueing ahead of API traffic on `ma-api`.
     *
     * Opened on demand rather than before the offer, because a server older than schema 49
     * mistakes an unknown channel label for the API channel and drops the whole remote
     * session. Callers must therefore gate on the schema version first. No SDP
     * renegotiation is involved: `m=application` already exists from `ma-api`, so the new
     * channel is signalled in-band.
     *
     * Idempotent — returns the live channel if one is already open, null if it cannot be
     * opened (the `ma-api` proxy path remains a working fallback).
     */
    suspend fun openHttpProxyChannel(): DataChannelWrapper? {
        httpProxyDataChannelInternal?.let { return it }
        val pc = peerConnection ?: return null
        val channel = pc.createDataChannel(label = HTTP_PROXY_CHANNEL_LABEL, ordered = true)
        httpProxyDataChannelInternal = channel
        val opened = withTimeoutOrNull(CHANNEL_OPEN_TIMEOUT_MS) {
            channel.state.first { it == DataChannelState.Open }
        }
        if (opened == null) {
            logger.w { "http_proxy channel did not open within ${CHANNEL_OPEN_TIMEOUT_MS}ms" }
            channel.close()
            httpProxyDataChannelInternal = null
            return null
        }
        logger.i { "http_proxy data channel ready for use" }
        return channel
    }

    /**
     * Opens a channel for [label] on the live peer connection, signalled in-band like
     * [openHttpProxyChannel]. The server must know the label, so callers gate on the schema
     * version first. The caller owns the channel and closes it. Null when there is no peer
     * connection or the channel does not open in time.
     */
    suspend fun openDataChannel(label: String): DataChannelWrapper? {
        val pc = peerConnection ?: return null
        // A reopen follows a lost channel, so record the path at that moment.
        scope.launch { pc.logStats("channel-open label=${safeChannelLabel(label)}") }
        val channel = pc.createDataChannel(label = label, ordered = true)
        val opened = withTimeoutOrNull(CHANNEL_OPEN_TIMEOUT_MS) {
            channel.state.first { it == DataChannelState.Open }
        }
        if (opened == null) {
            logger.w { "$label channel did not open within ${CHANNEL_OPEN_TIMEOUT_MS}ms" }
            channel.close()
            return null
        }
        return channel
    }

    /**
     * Connect to Music Assistant server via WebRTC.
     *
     * @param remoteId Remote ID of the Music Assistant server
     */
    suspend fun connect(remoteId: RemoteId) = mutex.withLock {
        if (_connectionState.value !is WebRTCConnectionState.Idle &&
            _connectionState.value !is WebRTCConnectionState.Error
        ) {
            logger.w { "Already connecting or connected" }
            return@withLock
        }

        diagnostics.event("manager connect started")
        currentRemoteId = remoteId
        _connectionState.value = WebRTCConnectionState.ConnectingToSignaling

        try {
            // Step 1: Connect to signaling server
            signalingClient.connect()

            // Step 2: Listen for signaling messages
            startListeningToSignaling()

            // Step 3: Send ConnectRequest message
            logger.d { "Sending ConnectRequest message" }
            signalingClient.sendMessage(SignalingMessage.ConnectRequest(remoteId = remoteId.rawId))
            diagnostics.event("connect request sent; waiting for signaling Connected")

            // Step 4: Start timeout timer (30s like web client)
            startConnectionTimeout()

            // Subsequent steps handled in signaling message handlers
        } catch (e: Exception) {
            diagnostics.failure("manager signaling setup failed", e)
            _connectionState.value = WebRTCConnectionState.Error(
                WebRTCError.SignalingError("Failed to connect to signaling server", e),
            )
            cleanup()
        }
    }

    /**
     * Disconnect from WebRTC connection and cleanup resources.
     */
    suspend fun disconnect() = mutex.withLock {
        logger.i { "Disconnecting WebRTC connection" }
        _connectionState.value = WebRTCConnectionState.Disconnecting
        cleanup()
        _connectionState.value = WebRTCConnectionState.Idle
    }

    /**
     * Send message over WebRTC data channel.
     * Channel must be open (state is Connected).
     *
     * @param message JSON string to send
     */
    fun send(message: String) {
        dataChannel?.send(message)
    }

    /**
     * Listen for incoming signaling messages and handle WebRTC setup.
     */
    private fun startListeningToSignaling() {
        signalingMessageListenerJob = scope.launch {
            signalingClient.incomingMessages.collect { message ->
                handleSignalingMessage(message)
            }
        }
    }

    /**
     * Handle incoming signaling messages.
     */
    private suspend fun handleSignalingMessage(message: SignalingMessage) {
        // Local class name, not message.type — the wire type string is remote text.
        diagnostics.event("signaling message dispatched type=${message::class.simpleName}")

        when (message) {
            is SignalingMessage.Connected -> handleConnected(message)
            is SignalingMessage.Answer -> handleAnswer(message)
            is SignalingMessage.IceCandidate -> handleIceCandidate(message)
            is SignalingMessage.Error -> handleSignalingError(message)
            is SignalingMessage.PeerDisconnected -> handlePeerDisconnected()
            is SignalingMessage.Unknown -> logger.w { "Received unknown message type: ${message.type}" }
            else -> logger.d { "Ignoring message type: ${message.type}" }
        }
    }

    /**
     * Start timeout timer for connection. If not connected within 30s, fail.
     */
    private fun startConnectionTimeout() {
        connectionTimeoutJob = scope.launch {
            delay(30_000) // 30 seconds
            if (_connectionState.value !is WebRTCConnectionState.Connected) {
                diagnostics.event("setup timeout fired after 30000ms managerState=${_connectionState.value::class.simpleName}")
                _connectionState.value = WebRTCConnectionState.Error(
                    WebRTCError.ConnectionError("Connection timeout"),
                )
                cleanup()
            }
        }
    }

    /**
     * Handle Connected: Initialize peer connection and create offer.
     */
    private suspend fun handleConnected(message: SignalingMessage.Connected) {
        diagnostics.event("signaling Connected received iceServers=${message.iceServers.size}; setup timeout cancelled")
        val remoteId = checkNotNull(currentRemoteId) {
            "Missing remote ID for WebRTC connection"
        }
        currentSessionId = message.sessionId
        _connectionState.value =
            WebRTCConnectionState.NegotiatingPeerConnection(message.sessionId.orEmpty())

        // Cancel timeout - we got the connected message
        connectionTimeoutJob?.cancel()
        connectionTimeoutJob = null

        try {
            // Create peer connection (no callbacks needed with flow-based API)
            val pc = PeerConnectionWrapper(webRtcClient, diagnostics)
            peerConnection = pc

            // Initialize with ICE servers
            pc.initialize(message.iceServers)

            // Set up flow collectors for peer connection events
            // Collect ICE candidates and send to signaling server
            iceCandidateJob = scope.launch {
                try {
                    pc.iceCandidates.collect { candidate ->
                        logger.d { "ICE candidate gathered, sending to signaling server" }
                        signalingClient.sendMessage(
                            SignalingMessage.IceCandidate(
                                remoteId = remoteId.rawId,
                                sessionId = message.sessionId.orEmpty(),
                                data = candidate,
                            ),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.e(e) { "Error collecting ICE candidates" }
                }
            }

            // Monitor data channels from remote peer
            dataChannelListenerJob = scope.launch {
                try {
                    pc.dataChannels.collect { channel ->
                        diagnostics.event("manager received remote channel label=${safeChannelLabel(channel.label)}")
                        // If server creates "ma-api" channel, use it (replaces client-created one)
                        if (channel.label == "ma-api") {
                            logger.i { "Server created ma-api channel - using it for communication" }
                            setupDataChannel(channel, message.sessionId.orEmpty(), remoteId)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.e(e) { "Error collecting data channels" }
                }
            }

            // Monitor connection state for failures
            connectionStateJob = scope.launch {
                try {
                    pc.connectionState.collect { state ->
                        logger.d { "Peer connection state: $state" }
                        when (state) {
                            PeerConnectionStateValue.FAILED -> {
                                // Terminal: cancel any pending grace timer and fail immediately.
                                iceDisconnectGraceJob?.cancel()
                                iceDisconnectGraceJob = null
                                logger.e { "ICE connection failed" }
                                _connectionState.value = WebRTCConnectionState.Error(
                                    WebRTCError.ConnectionError("ICE connection failed"),
                                )
                                cleanup()
                            }

                            PeerConnectionStateValue.DISCONNECTED -> {
                                // libwebrtc routinely flips connected ↔ disconnected during brief
                                // network noise. Give it a grace window to recover instead of
                                // tearing down on every blip — a full SDP renegotiation + re-auth
                                // is far more disruptive than ~4 s of un-noticed downtime.
                                if (iceDisconnectGraceJob?.isActive == true) return@collect
                                logger.w { "ICE connection disconnected — waiting ${ICE_DISCONNECT_GRACE_MS}ms for recovery" }
                                iceDisconnectGraceJob = scope.launch {
                                    delay(ICE_DISCONNECT_GRACE_MS)
                                    // Re-check the live state on the wrapper, not on a captured value —
                                    // the collector may not have re-emitted CONNECTED yet at the cancel
                                    // edge, but the wrapper's flow value is authoritative.
                                    val current = pc.connectionState.value
                                    if (current == PeerConnectionStateValue.CONNECTED) {
                                        logger.i { "ICE recovered during grace window" }
                                    } else {
                                        logger.e { "ICE still $current after grace window — failing" }
                                        _connectionState.value = WebRTCConnectionState.Error(
                                            WebRTCError.ConnectionError("ICE connection disconnected"),
                                        )
                                        cleanup()
                                    }
                                }
                            }

                            PeerConnectionStateValue.CONNECTED -> {
                                // Recovered (or initial reach). Cancel pending grace timer.
                                if (iceDisconnectGraceJob?.isActive == true) {
                                    diagnostics.event("peer recovered; disconnect grace cancelled")
                                }
                                iceDisconnectGraceJob?.cancel()
                                iceDisconnectGraceJob = null
                            }

                            PeerConnectionStateValue.CLOSED -> {
                                iceDisconnectGraceJob?.cancel()
                                iceDisconnectGraceJob = null
                                logger.i { "ICE connection closed" }
                                if (_connectionState.value !is WebRTCConnectionState.Idle) {
                                    _connectionState.value = WebRTCConnectionState.Error(
                                        WebRTCError.ConnectionError("ICE connection closed"),
                                    )
                                    cleanup()
                                }
                            }

                            else -> {
                                // Normal transient states (NEW, CONNECTING)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.e(e) { "Error collecting connection state" }
                }
            }

            // Create data channels BEFORE offer (required: adds m=application to SDP)
            logger.d { "Creating ma-api data channel" }
            // ma-api: reliable ordered delivery for JSON commands
            val channel = pc.createDataChannel(
                label = "ma-api",
                ordered = true,
                maxRetransmits = -1,  // unlimited retransmits for reliability
            )
            setupDataChannel(channel, message.sessionId.orEmpty(), remoteId)

            logger.d { "Creating sendspin data channel" }
            // sendspin: fully reliable + ordered (same as ma-api). `maxRetransmits=0`
            // (unreliable) was previously tried and caused ~15% packet loss with audible
            // distortion; reliable delivery is mandatory for the Opus framing.
            val sendspinChannel = pc.createDataChannel(
                label = SENDSPIN_CHANNEL_LABEL,
                ordered = true,
            )
            setupSendspinDataChannel(sendspinChannel)

            // Create SDP offer (now includes m=application section)
            diagnostics.event("SDP offer creation started")
            val offer = pc.createOffer()

            // Send offer to signaling server
            logger.d { "Sending SDP offer" }
            signalingClient.sendMessage(
                SignalingMessage.Offer(
                    remoteId = remoteId.rawId,
                    sessionId = message.sessionId.orEmpty(),
                    data = offer,
                ),
            )

            diagnostics.event("SDP offer sent; waiting for answer/ICE")
            _connectionState.value =
                WebRTCConnectionState.GatheringIceCandidates(message.sessionId.orEmpty())
        } catch (e: Exception) {
            diagnostics.failure("manager peer setup failed", e)
            _connectionState.value = WebRTCConnectionState.Error(
                WebRTCError.PeerConnectionError("Failed to initialize peer connection", e),
            )
            cleanup()
        }
    }

    /**
     * Handle Answer: Set remote description, if the server certificate belongs to the Remote ID.
     */
    private suspend fun handleAnswer(message: SignalingMessage.Answer) {
        diagnostics.event("SDP answer received; applying remote description")
        val pc = peerConnection

        if (pc == null) {
            logger.e { "Received answer but no peer connection exists" }
            return
        }

        try {
            val remoteId = checkNotNull(currentRemoteId) {
                "Missing remote ID for WebRTC connection"
            }
            val sdp = checkAnswerCertificate(message.data.sdp, remoteId)
            pc.setRemoteAnswer(message.data.copy(sdp = sdp))
            diagnostics.event("SDP remote description applied")
        } catch (e: Exception) {
            diagnostics.failure("remote description failed", e)
            _connectionState.value = WebRTCConnectionState.Error(
                WebRTCError.PeerConnectionError("Failed to set remote answer", e),
            )
            cleanup()
        }
    }

    /**
     * Handle ICE candidate from remote peer.
     */
    private suspend fun handleIceCandidate(message: SignalingMessage.IceCandidate) {
        logger.d { "Received ICE candidate" }
        peerConnection?.let {
            try {
                it.addIceCandidate(message.data)
            } catch (e: Exception) {
                logger.e(e) { "Failed to add ICE candidate" }
            }
        } ?: run {
            logger.e { "Received ICE candidate but no peer connection exists" }
        }
    }

    /**
     * Handle signaling error.
     */
    private fun handleSignalingError(message: SignalingMessage.Error) {
        diagnostics.event("signaling error notification reason=omitted")
        _connectionState.value = WebRTCConnectionState.Error(
            WebRTCError.SignalingError(message.error),
        )
        scope.launch {
            try {
                cleanup()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                logger.w(e) { "cleanup() after signaling error failed" }
            }
        }
    }

    /**
     * Handle peer disconnected notification.
     */
    private fun handlePeerDisconnected() {
        diagnostics.event("remote peer disconnected notification")
        _connectionState.value = WebRTCConnectionState.Error(
            WebRTCError.ConnectionError("Remote peer disconnected"),
        )
        scope.launch {
            try {
                cleanup()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                logger.w(e) { "cleanup() after peer disconnect failed" }
            }
        }
    }

    /**
     * Set up the ma-api data channel: message listener and state monitoring.
     */
    private fun setupDataChannel(channel: DataChannelWrapper, sessionId: String, remoteId: RemoteId) {
        // Cleanup previous channel if exists (reconnection edge case)
        messageListenerJob?.cancel()
        dataChannelStateJob?.cancel()
        val oldChannel = dataChannel
        if (oldChannel != null) {
            scope.launch { oldChannel.close() }
        }

        dataChannel = channel

        // Collect incoming messages from the flow
        messageListenerJob = scope.launch {
            try {
                // Sole collector of the ma-api channel's ordered inbound
                // stream; this channel carries text RPC frames only.
                channel.inbound
                    .filterIsInstance<DataChannelInbound.Text>()
                    .collect { _incomingMessages.emit(it.text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Error receiving messages from data channel" }
            }
        }

        // Monitor state changes
        dataChannelStateJob = scope.launch {
            try {
                channel.state.collect { state ->
                    when (state) {
                        DataChannelState.Open -> {
                            diagnostics.event("ma-api ready; manager connected")
                            _connectionState.value = WebRTCConnectionState.Connected(
                                sessionId = sessionId,
                                remoteId = remoteId,
                            )
                        }

                        // The peer can stay up without the API channel. Sends to a closed channel
                        // fail silently, so nothing else would notice.
                        DataChannelState.Closing, DataChannelState.Closed ->
                            if (_connectionState.value is WebRTCConnectionState.Connected) {
                                logger.e { "ma-api channel $state on a connected peer" }
                                _connectionState.value = WebRTCConnectionState.Error(
                                    WebRTCError.ConnectionError("ma-api channel closed"),
                                )
                                cleanup()
                            }

                        DataChannelState.Connecting -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Error monitoring data channel state" }
            }
        }
    }

    /**
     * Set up the sendspin data channel.
     *
     * This manager only holds the channel and logs its state. Every message on it belongs to
     * the local player: `LocalPlayerEndpoints` wraps the open channel in a `SendspinTransport`
     * and the `:sendspin-kmp` module owns the protocol on top of it.
     */
    private fun setupSendspinDataChannel(channel: DataChannelWrapper) {
        // Close previous sendspin channel if exists (reconnection edge case)
        val oldChannel = sendspinDataChannelInternal
        if (oldChannel != null) {
            scope.launch { oldChannel.close() }
        }

        sendspinDataChannelInternal = channel

        // Monitor state changes for logging
        scope.launch {
            try {
                channel.state.collect { state ->
                    logger.d { "Sendspin data channel state: $state" }
                    if (state == DataChannelState.Open) {
                        logger.i { "Sendspin data channel ready for use" }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Error monitoring sendspin data channel state" }
            }
        }
    }

    /**
     * Cleanup resources.
     */
    private suspend fun cleanup() {
        // Uncancellable: a handler that fails the connection calls this from inside a job that
        // it cancels, and a cancelled teardown leaves the peer, the channels and signaling open.
        withContext(NonCancellable) {
            diagnostics.event("cleanup started managerState=${_connectionState.value::class.simpleName}")
            peerConnection?.logStats("teardown")
            signalingMessageListenerJob?.cancel()
            signalingMessageListenerJob = null

            iceCandidateJob?.cancel()
            iceCandidateJob = null

            dataChannelListenerJob?.cancel()
            dataChannelListenerJob = null

            connectionStateJob?.cancel()
            connectionStateJob = null

            messageListenerJob?.cancel()
            messageListenerJob = null

            dataChannelStateJob?.cancel()
            dataChannelStateJob = null

            connectionTimeoutJob?.cancel()
            connectionTimeoutJob = null

            iceDisconnectGraceJob?.cancel()
            iceDisconnectGraceJob = null

            dataChannel?.close()
            dataChannel = null

            sendspinDataChannelInternal?.close()
            sendspinDataChannelInternal = null

            httpProxyDataChannelInternal?.close()
            httpProxyDataChannelInternal = null

            peerConnection?.close()
            peerConnection = null

            signalingClient.disconnect()

            currentSessionId = null
            diagnostics.event("cleanup completed")
        }
    }

    companion object {
        // Long enough to absorb typical WiFi roaming and cell-tower handoffs, short enough
        // that genuinely-dead links don't feel sticky. See the DISCONNECTED branch in the
        // connection-state collector for rationale.
        private const val ICE_DISCONNECT_GRACE_MS = 4_000L

        // Label the server routes proxied HTTP requests on (schema 49+).
        private const val HTTP_PROXY_CHANNEL_LABEL = "http_proxy"

        // Matches the web frontend's own wait for a late-opened data channel.
        private const val CHANNEL_OPEN_TIMEOUT_MS = 10_000L

        /** Label the server bridges to its Sendspin server. */
        const val SENDSPIN_CHANNEL_LABEL = "sendspin"
    }
}
