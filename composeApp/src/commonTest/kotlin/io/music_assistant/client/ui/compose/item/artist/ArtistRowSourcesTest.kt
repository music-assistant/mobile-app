package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.ui.compose.item.ItemList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// The expected values follow the web frontend's components/details/rowRegistry.ts.
class ArtistRowSourcesTest {
    private fun albums(instance: String, domain: String = instance) =
        ItemList.ArtistAlbums(ProviderMapping("1", domain, instance))

    private fun provider(instance: String, domain: String, streaming: Boolean) =
        ServerProviderInstance(instanceId = instance, name = instance, domain = domain, isStreamingProvider = streaming)

    @Test
    fun `each list maps to the source value that the web stores`() {
        assertEquals("all", ItemList.ArtistLibraryTopTracks("1").rowSource)
        assertEquals("lastfm", ItemList.ArtistLibraryTopTracks("1", "lastfm").rowSource)
        assertEquals("library", ItemList.ArtistLibrary("1").rowSource)
        assertEquals("spotify--a", albums("spotify--a", "spotify").rowSource)
        assertNull(ItemList.ArtistTracks("1").rowSource)
    }

    @Test
    fun `a saved source picks its own option without the provider list`() = runTest {
        val options = listOf(ItemList.ArtistLibrary("1"), albums("spotify--a", "spotify"))
        val noProviders: suspend () -> List<ServerProviderInstance> = { error("not needed") }
        assertEquals(options[1], savedSourceOption(options, "spotify--a", noProviders))
        assertEquals(options[0], savedSourceOption(options, "library", noProviders))
    }

    @Test
    fun `a saved streaming account picks another account of the same service`() = runTest {
        val options = listOf(ItemList.ArtistLibrary("1"), albums("spotify--b", "spotify"))
        val providers = listOf(provider("spotify--a", "spotify", true), provider("spotify--b", "spotify", true))
        assertEquals(options[1], savedSourceOption(options, "spotify--a") { providers })
    }

    @Test
    fun `a saved source that no option has keeps the default`() = runTest {
        val options = listOf(ItemList.ArtistLibrary("1"), albums("filesystem--b", "filesystem"))
        val providers = listOf(
            provider("filesystem--a", "filesystem", false),
            provider("filesystem--b", "filesystem", false),
        )
        assertNull(savedSourceOption(options, "filesystem--a") { providers })
        assertNull(savedSourceOption(options, "auto") { providers })
    }
}
