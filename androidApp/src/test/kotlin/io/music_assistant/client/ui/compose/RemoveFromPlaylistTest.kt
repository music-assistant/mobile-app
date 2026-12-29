package io.music_assistant.client.ui.compose

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.rules.createKoinTestRule
import io.music_assistant.client.ui.compose.common.viewmodel.ActionsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.koin.core.context.GlobalContext.get as getKoin

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class RemoveFromPlaylistTest {
    @get:Rule
    val koinRule = createKoinTestRule { _, _ -> client }

    private val client = RecordingClient()

    @After
    fun resetDispatcher() = Dispatchers.resetMain()

    @Test
    fun `each position goes with the uri of its item`() {
        val args = remove(
            track(position = 7, uri = "a"),
            track(position = null, uri = "b"),
            track(position = 2, uri = "c"),
        )
        assertEquals("[7,2]", args["positions_to_remove"].toString())
        assertEquals("""["a","c"]""", args["uris"].toString())
    }

    @Test
    fun `an item without a uri leaves the positions on their own`() {
        val args = remove(track(position = 1, uri = "a"), track(position = 2, uri = null))
        assertEquals("[1,2]", args["positions_to_remove"].toString())
        assertNull(args["uris"])
    }

    /** Removes the items and returns the arguments of the one request for it. */
    private fun remove(vararg items: Track): JsonObject {
        client.requests.clear()
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            getKoin().get<ActionsViewModel>().removeFromPlaylist("p1", items.toList(), onSuccess = {})
        }
        val request = client.requests.single { it.command == APICommands.MUSIC_PLAYLISTS_REMOVE_PLAYLIST_TRACKS }
        return checkNotNull(request.args)
    }

    private fun track(position: Int?, uri: String?): Track =
        AppMediaItemFixtures.track().copy(position = position, uri = uri)
}

private class RecordingClient(fake: FakeServiceClient = FakeServiceClient()) : ServiceClient by fake {
    val requests = mutableListOf<Request>()

    override suspend fun sendRequest(request: Request): Result<Answer> {
        requests += request
        return Result.success(Answer(JsonObject(mapOf("result" to JsonNull))))
    }
}
