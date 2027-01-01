package io.music_assistant.client.ui.compose.common.items

import io.music_assistant.client.data.model.client.testRadio
import io.music_assistant.client.data.model.client.testTrack
import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.data.model.server.ProviderMenuAction
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.ServerProviderManifest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProviderMenuTest {
    private val track = testTrack().copy(
        uri = "library://track/1",
        providerMappings = listOf(
            ProviderMapping("1", "bbc_sounds", "bbc_sounds--1"),
        ),
    )

    private fun provider(
        instanceId: String = "bbc_sounds--1",
        name: String = "BBC Sounds",
        domain: String = "bbc_sounds",
        available: Boolean = true,
    ) = ServerProviderInstance(
        instanceId = instanceId,
        name = name,
        domain = domain,
        type = "music",
        available = available,
    )

    private fun action(
        id: String = "listen_from_start",
        label: String = "Listen from start",
        mediaTypes: List<String> = listOf("track"),
        scope: String = "library.read",
        icon: String? = "mdi-restart",
        requiresPlayer: Boolean = false,
    ) = ProviderMenuAction(
        id = id,
        label = label,
        mediaTypes = mediaTypes,
        scope = scope,
        icon = icon,
        requiresPlayer = requiresPlayer,
    )

    private fun manifest(
        domain: String = "bbc_sounds",
        name: String = "BBC Sounds",
        vararg actions: ProviderMenuAction = arrayOf(action()),
    ) = ServerProviderManifest(
        domain = domain,
        name = name,
        menuActions = actions.toList(),
    )

    private fun resolve(
        providers: List<ServerProviderInstance> = listOf(provider()),
        manifests: Map<String, ServerProviderManifest> = mapOf("bbc_sounds" to manifest()),
        hasPlayer: Boolean = true,
        hasScope: (String) -> Boolean = { true },
        item: io.music_assistant.client.data.model.client.items.AppMediaItem = track,
    ) = resolveProviderSubmenus(item, providers, manifests, hasPlayer, hasScope)

    @Test
    fun `offers an available provider's action for the item's media type and held scope`() {
        val submenu = resolve().single()

        assertEquals("bbc_sounds--1", submenu.instanceId)
        assertEquals("BBC Sounds", submenu.title)
        assertEquals("bbc_sounds", submenu.providerDomain)
        val action = submenu.actions.single()
        assertEquals("Listen from start", action.label)
        assertEquals("mdi-restart", action.icon)
        assertTrue(action.enabled)
        assertEquals(ProviderMenuChoice("bbc_sounds--1", "listen_from_start", false), action.choice)
    }

    @Test
    fun `drops actions for another media type or without the scope or with an empty label or id`() {
        val manifest = manifest(
            "bbc_sounds",
            "BBC Sounds",
            action(mediaTypes = listOf("radio")),
            action(id = "no_scope", scope = "config.providers.read"),
            action(id = "blank_scope", scope = " "),
            action(id = "blank_label", label = " "),
            action(id = "empty_label", label = ""),
            action(id = ""),
            action(id = "kept", label = "Kept"),
        )

        val actions = resolve(
            manifests = mapOf("bbc_sounds" to manifest),
            hasScope = { it == "library.read" },
        ).single().actions

        assertEquals(listOf("Kept"), actions.map { it.label })
    }

    @Test
    fun `radio items get radio actions that tracks do not get`() {
        val manifest = manifest(
            "bbc_sounds",
            "BBC Sounds",
            action(id = "track_only", mediaTypes = listOf("track"), label = "Track only"),
            action(
                id = "radio_only",
                mediaTypes = listOf("radio"),
                label = "Radio only",
                requiresPlayer = true,
            ),
        )
        val radio = testRadio().copy(
            uri = "library://radio/1",
            providerMappings = listOf(ProviderMapping("1", "bbc_sounds", "bbc_sounds--1")),
        )

        assertEquals(
            listOf("Track only"),
            resolve(manifests = mapOf("bbc_sounds" to manifest)).single().actions.map { it.label },
        )
        val radioActions = resolve(
            manifests = mapOf("bbc_sounds" to manifest),
            item = radio,
        ).single().actions
        assertEquals(listOf("Radio only"), radioActions.map { it.label })
        assertTrue(radioActions.single().choice.requiresPlayer)
    }

    @Test
    fun `omits unavailable providers and unknown manifests and providers without matching actions`() {
        assertTrue(resolve(providers = listOf(provider(available = false))).isEmpty())
        assertTrue(resolve(manifests = emptyMap()).isEmpty())
        assertTrue(
            resolve(
                manifests = mapOf(
                    "bbc_sounds" to manifest("bbc_sounds", "BBC Sounds", action(mediaTypes = listOf("artist"))),
                ),
            ).isEmpty(),
        )
    }

    @Test
    fun `an item without a uri offers no submenu`() {
        assertTrue(resolve(item = testTrack()).isEmpty())
    }

    @Test
    fun `one submenu per instance sorted by title with the provider name fallbacks`() {
        val providers = listOf(
            provider("z", "Zeta", "zeta"),
            provider("a", "  ", "alpha"),
            provider("g", "", "gamma"),
            provider("b", "Beta", "beta"),
        )
        val manifests = mapOf(
            "zeta" to manifest("zeta", "Zeta manifest"),
            "alpha" to manifest("alpha", " Alpha manifest "),
            "gamma" to manifest("gamma", "  "),
            "beta" to manifest("beta", "Beta manifest", action(id = "first", label = "First"), action(id = "second", label = "Second")),
        )

        val submenus = resolve(
            providers = providers,
            manifests = manifests,
            item = track.copy(
                providerMappings = listOf(ProviderMapping("1", "zeta", "z")),
            ),
        )

        assertEquals(
            listOf("Alpha manifest", "Beta", "gamma", "Zeta"),
            submenus.map { it.title },
        )
        assertEquals(listOf("First", "Second"), submenus[1].actions.map { it.label })
    }

    @Test
    fun `two instances of the same provider get their own submenu`() {
        val providers = listOf(
            provider("bbc--2", "BBC Bedroom", "bbc_sounds"),
            provider("bbc--1", "BBC Living room", "bbc_sounds"),
        )
        val manifests = mapOf("bbc_sounds" to manifest("bbc_sounds", "BBC Sounds"))

        val submenus = resolve(
            providers = providers,
            manifests = manifests,
            item = track.copy(
                providerMappings = listOf(ProviderMapping("1", "bbc_sounds", "bbc--1")),
            ),
        )

        assertEquals(
            listOf("BBC Bedroom", "BBC Living room"),
            submenus.map { it.title },
        )
        assertEquals(listOf("bbc--2", "bbc--1"), submenus.map { it.instanceId })
        assertEquals("bbc_sounds", submenus.first().providerDomain)
    }

    @Test
    fun `an unavailable item offers no submenu while an external item still does`() {
        assertTrue(
            resolve(item = testTrack().copy(uri = "library://track/1")).isEmpty(),
        )
        val unavailableMapping = track.copy(
            providerMappings = listOf(
                ProviderMapping("1", "bbc_sounds", "bbc_sounds--1", available = false),
            ),
        )
        assertTrue(resolve(item = unavailableMapping).isEmpty())
        assertTrue(
            resolve(
                providers = listOf(provider()),
                item = track.copy(
                    providerMappings = listOf(ProviderMapping("1", "bbc_sounds", "other--1")),
                ),
            ).isEmpty(),
        )
        val external = testTrack().copy(uri = "external://track/1", provider = "external")
        assertEquals(1, resolve(item = external).size)
    }

    @Test
    fun `an action requiring a player is disabled without a selected player`() {
        val manifest = manifest(
            "bbc_sounds",
            "BBC Sounds",
            action(requiresPlayer = true),
        )

        val withoutPlayer = resolve(manifests = mapOf("bbc_sounds" to manifest), hasPlayer = false)
            .single().actions.single()
        val withPlayer = resolve(manifests = mapOf("bbc_sounds" to manifest), hasPlayer = true)
            .single().actions.single()

        assertFalse(withoutPlayer.enabled)
        assertTrue(withoutPlayer.choice.requiresPlayer)
        assertTrue(withPlayer.enabled)
    }

    @Test
    fun `only plain material design icon names are kept`() {
        val manifest = manifest(
            "bbc_sounds",
            "BBC Sounds",
            action(id = "valid", icon = "mdi-restart"),
            action(id = "invalid", icon = "https://example.com/icon.png"),
            action(id = "none", icon = null),
        )

        val actions = resolve(manifests = mapOf("bbc_sounds" to manifest)).single().actions

        assertEquals("mdi-restart", actions[0].icon)
        assertNull(actions[1].icon)
        assertNull(actions[2].icon)
        assertTrue(isPlainProviderMenuIcon("mdi-information-outline"))
        assertFalse(isPlainProviderMenuIcon("mdi-"))
        assertFalse(isPlainProviderMenuIcon("mdi-Upper"))
        assertFalse(isPlainProviderMenuIcon("mdi-${"a".repeat(61)}"))
        assertFalse(isPlainProviderMenuIcon(null))
    }

    @Test
    fun `only http and https urls may be opened`() {
        assertTrue(isWebUrl("https://example.com/page"))
        assertTrue(isWebUrl("http://ma.local:8095/page"))
        assertFalse(isWebUrl("javascript:alert(1)"))
        assertFalse(isWebUrl("file:///etc/passwd"))
        assertFalse(isWebUrl("htps://example.com"))
        assertFalse(isWebUrl(null))
        assertFalse(isWebUrl(""))
    }
}
