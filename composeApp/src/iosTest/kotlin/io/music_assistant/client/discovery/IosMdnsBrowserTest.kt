package io.music_assistant.client.discovery

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IosMdnsBrowserTest {
    @Test
    fun `a failure of the native browser ends the flow with an error`() = runTest {
        var cancelled = false
        val browser = IosMdnsBrowser()
        browser.setFactory {
            object : NativeServiceBrowser {
                override fun start(
                    serviceType: String,
                    onChange: (List<Map<String, String>>) -> Unit,
                    onFailure: (String) -> Unit,
                ) = onFailure("blocked")

                override fun cancel() {
                    cancelled = true
                }
            }
        }

        assertFailsWith<IllegalStateException> { browser.browse(MUSIC_ASSISTANT_SERVICE_TYPE).toList() }
        assertTrue(cancelled)
    }
}
