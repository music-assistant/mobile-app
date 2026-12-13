package io.music_assistant.client.ui.compose.item

import io.music_assistant.client.data.model.client.ProviderDetails
import io.music_assistant.client.data.model.client.testAudiobook
import io.music_assistant.client.data.model.server.ProviderMapping
import kotlin.test.Test
import kotlin.test.assertEquals

class ItemSourceNamesTest {
    private fun mapping(account: String, inLibrary: Boolean?, available: Boolean = true) = ProviderMapping(
        itemId = "book",
        providerDomain = "books",
        providerInstance = account,
        available = available,
        inLibrary = inLibrary,
    )

    private fun sources(vararg mappings: ProviderMapping) = testAudiobook()
        .copy(provider = "library", providerMappings = mappings.toList())
        .sourceNames { ProviderDetails(it) }

    @Test
    fun `confirmed sources take priority over unknown and unlinked accounts`() {
        val names = sources(
            mapping("Unknown", null),
            mapping("First", true),
            mapping("Unlinked", false),
            mapping("Second", true),
        )

        assertEquals(listOf("First", "Second"), names)
    }

    @Test
    fun `only unknown sources are used when none are confirmed`() {
        val names = sources(mapping("Unlinked", false), mapping("Unknown", null))

        assertEquals(listOf("Unknown"), names)
    }

    @Test
    fun `available sources remain visible when all accounts have removed the item`() {
        val names = sources(
            mapping("First", false),
            mapping("Offline", false, available = false),
            mapping("Second", false),
        )

        assertEquals(listOf("First", "Second"), names)
    }

    @Test
    fun `unavailable sources are excluded before choosing the fallback`() {
        val names = sources(
            mapping("Offline library", true, available = false),
            mapping("Offline unknown", null, available = false),
            mapping("Online", null),
        )

        assertEquals(listOf("Online"), names)
    }
}
