package io.music_assistant.client.data.repository

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.events.CommunityCatalogUpdatedEvent
import io.music_assistant.client.data.model.server.events.ProvidersUpdatedEvent
import io.music_assistant.client.ui.compose.common.DataState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProviderRepositoryTest {
    private fun providersJson(vararg ids: String) =
        ids.joinToString(prefix = "[", postfix = "]") {
            """{"instance_id":"$it","name":"$it","domain":"$it","type":"music"}"""
        }

    private val client = FakeAiRadioClient(mutableMapOf(APICommands.PROVIDERS to providersJson("a")))

    private fun TestScope.repository() = ProviderRepository(client, backgroundScope).also { runCurrent() }

    private fun ProviderRepository.ids() = providers.value.dataOrNull?.map { it.instanceId }

    private suspend fun TestScope.providersUpdated() {
        client.eventFlow.subscriptionCount.first { it > 0 }
        client.eventFlow.emit(ProvidersUpdatedEvent(EventType.PROVIDERS_UPDATED))
        runCurrent()
    }

    @Test
    fun aReadySessionLoadsTheListOnce() = runTest {
        val repository = repository()

        assertEquals(listOf("a"), repository.ids())
        assertEquals(listOf(APICommands.PROVIDERS), client.sent.map { it.command })
    }

    @Test
    fun providersUpdatedLoadsTheListAgain() = runTest {
        val repository = repository()
        client.results[APICommands.PROVIDERS] = providersJson("a", "b")

        providersUpdated()

        assertEquals(listOf("a", "b"), repository.ids())
        assertEquals(2, client.sent.size)
    }

    @Test
    fun aFailedRefetchKeepsTheLastList() = runTest {
        val repository = repository()
        client.results[APICommands.PROVIDERS] = null

        providersUpdated()

        assertEquals(listOf("a"), repository.ids())
    }

    @Test
    fun aFailedFirstFetchIsAnError() = runTest {
        client.results[APICommands.PROVIDERS] = null

        assertIs<DataState.Error<*>>(repository().providers.value)
    }

    @Test
    fun noSessionMeansNoDataAndNoRequest() = runTest {
        client.ready.value = false
        val repository = repository()

        assertIs<DataState.NoData<*>>(repository.providers.value)
        assertTrue(client.sent.isEmpty())

        client.ready.value = true
        runCurrent()

        assertEquals(listOf("a"), repository.ids())
    }

    @Test
    fun aNewSessionDropsTheOldListAndLoadsAgain() = runTest {
        val repository = repository()
        client.results[APICommands.PROVIDERS] = providersJson("b")

        client.ready.value = false
        runCurrent()
        assertIs<DataState.NoData<*>>(repository.providers.value)

        client.ready.value = true
        runCurrent()
        assertEquals(listOf("b"), repository.ids())
    }

    private fun manifestJson(
        domain: String = "bbc_sounds",
        name: String = "BBC Sounds",
        actionId: String = "listen_from_start",
        label: String = "Listen from start",
    ) = """[{"domain":"$domain","name":"$name","menu_actions":[{
        "id":"$actionId","label":"$label","media_types":["radio"],
        "scope":"queues.control","icon":"mdi-restart","requires_player":true
    }]}]"""

    private fun TestScope.manifestRepository(
        manifests: String? = manifestJson(),
        schemaVersion: Int? = SERVER_2_11_SCHEMA,
    ): Pair<FakeAiRadioClient, ProviderRepository> {
        val client = FakeAiRadioClient(
            mutableMapOf(
                APICommands.PROVIDERS to "[]",
                APICommands.PROVIDERS_MANIFESTS to manifests,
            ),
            schemaVersion = schemaVersion,
        )
        return client to ProviderRepository(client, backgroundScope).also { runCurrent() }
    }

    private suspend fun TestScope.providersUpdated(client: FakeAiRadioClient, subscriptions: Int) {
        client.eventFlow.subscriptionCount.first { it >= subscriptions }
        client.eventFlow.emit(ProvidersUpdatedEvent(EventType.PROVIDERS_UPDATED))
        runCurrent()
    }

    @Test
    fun server211LoadsProviderManifestsWithTheirMenuActions() = runTest {
        val (manifestsClient, repository) = manifestRepository()

        val manifest = repository.manifests.value.getValue("bbc_sounds")
        assertEquals("BBC Sounds", manifest.name)
        val action = manifest.menuActions.single()
        assertEquals("listen_from_start", action.id)
        assertEquals("Listen from start", action.label)
        assertEquals(listOf("radio"), action.mediaTypes)
        assertEquals("queues.control", action.scope)
        assertEquals("mdi-restart", action.icon)
        assertTrue(action.requiresPlayer)
        assertEquals(
            setOf(APICommands.PROVIDERS, APICommands.PROVIDERS_MANIFESTS),
            manifestsClient.sent.map { it.command }.toSet(),
        )
        assertEquals(2, manifestsClient.sent.size)
    }

    @Test
    fun anOlderServerIsNotAskedForManifests() = runTest {
        val (manifestsClient, repository) = manifestRepository(schemaVersion = 65)

        assertTrue(repository.manifests.value.isEmpty())
        assertEquals(listOf(APICommands.PROVIDERS), manifestsClient.sent.map { it.command })
    }

    @Test
    fun providersUpdatedReloadsTheManifests() = runTest {
        val (manifestsClient, repository) = manifestRepository()
        manifestsClient.results[APICommands.PROVIDERS_MANIFESTS] = manifestJson(label = "Neu")

        providersUpdated(manifestsClient, subscriptions = 2)

        assertEquals(
            "Neu",
            repository.manifests.value.getValue("bbc_sounds").menuActions.single().label,
        )
    }

    @Test
    fun communityCatalogUpdatedReloadsTheManifests() = runTest {
        val (manifestsClient, repository) = manifestRepository()
        manifestsClient.results[APICommands.PROVIDERS_MANIFESTS] = manifestJson(label = "Community")

        manifestsClient.eventFlow.subscriptionCount.first { it >= 2 }
        manifestsClient.eventFlow.emit(CommunityCatalogUpdatedEvent(EventType.COMMUNITY_CATALOG_UPDATED))
        runCurrent()

        assertEquals(
            "Community",
            repository.manifests.value.getValue("bbc_sounds").menuActions.single().label,
        )
    }

    @Test
    fun aFailedManifestRefetchKeepsTheLastManifests() = runTest {
        val (manifestsClient, repository) = manifestRepository()
        manifestsClient.results[APICommands.PROVIDERS_MANIFESTS] = null

        providersUpdated(manifestsClient, subscriptions = 2)

        assertEquals(
            "Listen from start",
            repository.manifests.value.getValue("bbc_sounds").menuActions.single().label,
        )
    }

    @Test
    fun aMalformedManifestIsSkipped() = runTest {
        val valid = manifestJson().removePrefix("[").removeSuffix("]")
        val (_, repository) = manifestRepository(
            manifests = """[123,$valid]""",
        )

        assertEquals(setOf("bbc_sounds"), repository.manifests.value.keys)
    }

    @Test
    fun aNewSessionDropsTheManifestsAndLoadsAgain() = runTest {
        val (manifestsClient, repository) = manifestRepository()

        manifestsClient.ready.value = false
        runCurrent()
        assertTrue(repository.manifests.value.isEmpty())

        manifestsClient.ready.value = true
        runCurrent()
        assertEquals(setOf("bbc_sounds"), repository.manifests.value.keys)
    }

    private fun invokeClient(result: String?) = FakeAiRadioClient(
        mutableMapOf(
            APICommands.PROVIDERS to "[]",
            APICommands.PROVIDERS_INVOKE_MENU_ACTION to result,
        ),
    )

    @Test
    fun invokeMenuActionSendsTheInstanceActionUriAndPlayerAndReadsTheOutcome() = runTest {
        val invokeClient = invokeClient("""{"message":"Started","open_url":"https://example.com/a"}""")
        val repository = ProviderRepository(invokeClient, backgroundScope).also { runCurrent() }

        val outcome = repository.invokeMenuAction(
            instanceId = "inst-1",
            actionId = "listen_from_start",
            uri = "library://radio/1",
            playerId = "player-1",
        ).getOrThrow()

        assertEquals("Started", outcome?.message)
        assertEquals("https://example.com/a", outcome?.openUrl)
        val request = invokeClient.sent.last { it.command == APICommands.PROVIDERS_INVOKE_MENU_ACTION }
        assertEquals(JsonPrimitive("inst-1"), request.args?.get("instance_id"))
        assertEquals(JsonPrimitive("listen_from_start"), request.args?.get("action_id"))
        assertEquals(JsonPrimitive("library://radio/1"), request.args?.get("uri"))
        assertEquals(JsonPrimitive("player-1"), request.args?.get("player_id"))
    }

    @Test
    fun invokeMenuActionOmitsThePlayerWhenNoneIsNeededAndAcceptsNoOutcome() = runTest {
        val invokeClient = invokeClient("null")
        val repository = ProviderRepository(invokeClient, backgroundScope).also { runCurrent() }

        val outcome = repository.invokeMenuAction(
            instanceId = "inst-1",
            actionId = "show_item",
            uri = "library://track/1",
        ).getOrThrow()

        assertNull(outcome)
        val request = invokeClient.sent.last { it.command == APICommands.PROVIDERS_INVOKE_MENU_ACTION }
        assertNull(request.args?.get("player_id"))
    }

    @Test
    fun invokeMenuActionFailureAndRefusalAreFailures() = runTest {
        val failing = invokeClient("null").apply {
            failures += APICommands.PROVIDERS_INVOKE_MENU_ACTION
        }
        val refused = invokeClient("null").apply {
            errorAnswers += APICommands.PROVIDERS_INVOKE_MENU_ACTION
        }

        val transportError = ProviderRepository(failing, backgroundScope)
            .invokeMenuAction("i", "a", "library://track/1")
            .exceptionOrNull()
        val refusal = ProviderRepository(refused, backgroundScope)
            .also { runCurrent() }
            .invokeMenuAction("i", "a", "library://track/1")
            .exceptionOrNull()

        assertTrue(transportError is IllegalStateException)
        assertTrue(refusal is ProviderMenuActionRefusedException)
    }
}
