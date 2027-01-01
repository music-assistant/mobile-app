package io.music_assistant.client.utils

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * OkHttp clients that present the KeyChain certificate [clientCertificateAlias] names
 * when a server asks for one (mTLS). Trust stays the platform default, so the network
 * security config still applies.
 */
class AndroidHttpClientFactory(
    context: Context,
    clientCertificateAlias: StateFlow<String?>,
) : HttpClientFactory {
    private val trustManager: X509TrustManager =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers
            .filterIsInstance<X509TrustManager>()
            .first()

    private val socketFactory =
        KeyChainSocketFactory(context.applicationContext, clientCertificateAlias, trustManager)

    // Shared by every client, so a certificate change can drop idle connections
    // that completed their handshake with the previous certificate (or none).
    private val connectionPool = ConnectionPool()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            clientCertificateAlias.drop(1).collect { connectionPool.evictAll() }
        }
    }

    override fun create(ping: WebSocketPing, block: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp) {
        engine {
            config {
                sslSocketFactory(socketFactory, trustManager)
                connectionPool(connectionPool)
                // The WebSockets plugin `pingInterval` does not reach OkHttp: its session is
                // already a DefaultWebSocketSession, so Ktor adds no pinger. Without this, a
                // half-open socket stays "connected" until the OS drops it. OkHttp fails the
                // socket when the pong is later than the interval, so the Sendspin audio link
                // takes no ping: the send-ahead burst of a stream start delays its pong past
                // 10 s on a slow link, and the module's clock probes watch that link instead.
                if (ping == WebSocketPing.ON) pingInterval(WEBSOCKET_PING_SECONDS, TimeUnit.SECONDS)
            }
        }
        block()
    }

    private companion object {
        const val WEBSOCKET_PING_SECONDS = 10L
    }
}
