package io.music_assistant.client.api

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.webrtc.WebRtcClient
import io.ktor.client.webrtc.WebRtcConfig
import io.ktor.client.webrtc.WebRtcConnectionConfig
import io.ktor.client.webrtc.WebRtcEngine
import io.ktor.client.webrtc.WebRtcMedia
import io.ktor.utils.io.ExperimentalKtorApi
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.utils.HttpClientFactory
import io.music_assistant.client.utils.WebSocketPing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The login screen loads before anybody is signed in, so its requests do not wait for a sign-in. */
@OptIn(ExperimentalKtorApi::class)
class SignedOutRequestTest {
    @Test
    fun `the sign-in methods are requested without a signed-in user`() = runTest {
        val client = KtorServiceClient(
            settings = NoSettings,
            errorBus = ErrorMessageBus(),
            httpClientFactory = MockHttpClientFactory,
            webrtcHttpClient = MockHttpClientFactory.create(),
            networkAvailable = MutableStateFlow(false),
            webRtcClient = WebRtcClient(NoWebRtcEngine),
        )
        try {
            listOf(Request.Auth.providers(), Request.Auth.signInMethods()).forEach { request ->
                assertEquals(
                    "Not connected",
                    client.sendRequest(request).exceptionOrNull()?.message,
                    "${request.command} must go to the transport at once",
                )
            }
        } finally {
            client.close()
        }
    }

    private object NoSettings : SessionSettings {
        override val connectionInfo = MutableStateFlow<ConnectionInfo?>(null)
        override val connectionHistory = MutableStateFlow(emptyList<ConnectionHistoryEntry>())
        override val clientCertificateAlias = MutableStateFlow<String?>(null)
        override val deviceName = MutableStateFlow("Example device")
        override fun savedTokenForServer(serverId: String): String? = null
        override fun setLastConnectionMode(mode: String) = Unit
        override fun addOrUpdateHistoryEntry(entry: ConnectionHistoryEntry) = Unit
    }

    private object MockHttpClientFactory : HttpClientFactory {
        override fun create(ping: WebSocketPing, block: HttpClientConfig<*>.() -> Unit) =
            HttpClient(MockEngine { error("no request expected") }) { block() }
    }

    private object NoWebRtcEngine : WebRtcEngine {
        override val config = WebRtcConfig()
        override suspend fun createPeerConnection(config: WebRtcConnectionConfig) = error("no connection expected")
        override suspend fun createAudioTrack(constraints: WebRtcMedia.AudioTrackConstraints) =
            error("no track expected")
        override suspend fun createVideoTrack(constraints: WebRtcMedia.VideoTrackConstraints) =
            error("no track expected")
        override fun close() = Unit
    }
}
