package io.music_assistant.client.webrtc

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import kotlinx.coroutines.CancellationException
import platform.Foundation.NSError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebRTCDiagnosticsIosTest {
    private val lost = DarwinHttpRequestException(NSError(domain = "NSURLErrorDomain", code = -1005, userInfo = null))

    @Test
    fun darwinErrorGivesDomainAndCode() {
        assertEquals("NSURLErrorDomain:-1005", platformErrorCode(lost))
    }

    @Test
    fun wrappedDarwinErrorIsFound() {
        assertEquals("NSURLErrorDomain:-1005", platformErrorCode(CancellationException("receive ended", lost)))
    }

    @Test
    fun otherErrorGivesNothing() {
        assertNull(platformErrorCode(IllegalStateException("x")))
    }
}
