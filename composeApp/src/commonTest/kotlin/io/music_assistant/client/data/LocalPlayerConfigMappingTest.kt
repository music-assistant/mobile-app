package io.music_assistant.client.data

import io.music_assistant.client.data.LocalPlayerAdapter.Companion.localPlayerConfig
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.WireVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalPlayerConfigMappingTest {
    private val endpoint = Endpoint.WebSocket("wss://ma/sendspin", WireVersion.LEGACY_9, authToken = "token")

    private fun config(staticDelayMs: Int, enabled: Boolean = true, endpoint: Endpoint? = this.endpoint) =
        localPlayerConfig(enabled, endpoint, "Phone", AudioCodec.FLAC, 24, SampleRateRange.HIGH, 15, staticDelayMs)

    @Test
    fun persistedPositiveCompensationPlaysEarlierAndNegativePlaysLater() {
        // The setting predates the module: positive has always meant "play earlier".
        assertEquals(-250, config(staticDelayMs = 250)?.userDelayMs)
        assertEquals(300, config(staticDelayMs = -300)?.userDelayMs)
        assertEquals(0, config(staticDelayMs = 0)?.userDelayMs)
    }

    @Test
    fun disabledOrEndpointlessMeansNoConfig() {
        assertNull(config(staticDelayMs = 0, enabled = false))
        assertNull(config(staticDelayMs = 0, endpoint = null))
    }

    @Test
    fun bitDepthSampleRatesAndBufferSecondsPassThrough() {
        assertEquals(24, config(staticDelayMs = 0)?.bitDepth)
        assertEquals(SampleRateRange.HIGH, config(staticDelayMs = 0)?.sampleRates)
        assertEquals(15, config(staticDelayMs = 0)?.bufferSeconds)
    }
}
