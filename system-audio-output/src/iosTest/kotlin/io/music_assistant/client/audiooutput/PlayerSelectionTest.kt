package io.music_assistant.client.audiooutput

import io.music_assistant.client.api.Request
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSelectionTest {
    private val sent = mutableListOf<String>()
    private var refusals = 0
    private var gate: CompletableDeferred<Unit>? = null

    private fun TestScope.selection() = PlayerSelection(
        api = { request ->
            gate?.await()
            sent += describe(request)
            if (refusals > 0) {
                refusals--
                error("not found")
            }
            JsonNull
        },
        scope = backgroundScope,
    )

    private fun describe(request: Request): String {
        val args = request.args.orEmpty()
        fun text(key: String) = (args[key] as? JsonPrimitive)?.content
        fun ids(key: String) = (args[key] as? kotlinx.serialization.json.JsonArray)
            ?.jsonArray?.joinToString(",") { it.jsonPrimitive.content }.orEmpty()
        return when (val name = request.command.substringAfterLast('/')) {
            "play_media" -> "play ${ids("media")} on ${text("queue_id")}"
            "set_members" -> "group ${text(
                "target_player",
            )} +[${ids("player_ids_to_add")}] -[${ids("player_ids_to_remove")}]"
            "select_source" -> "source of ${text("player_id")} = ${text("source")}"
            "volume_set" -> "volume of ${text("player_id")} = ${text("volume_level")?.toDouble()?.toInt()}"
            else -> "$name ${text("player_id")}"
        }
    }

    private fun TestScope.commands(): List<String> {
        advanceTimeBy(60_000) // advanceUntilIdle does not run the work of backgroundScope.
        runCurrent()
        return sent.toList().also { sent.clear() }
    }

    @Test
    fun nothingPlaysBeforeTheServerTakesTheSource() = runTest {
        val selection = selection()
        selection.add("a")
        assertEquals(emptyList(), commands())
        selection.play(URI)
        assertEquals(listOf("play $URI on a"), commands())
    }

    @Test
    fun aSecondPlayerJoinsTheFirstAndLeavesAlone() = runTest {
        val selection = selection()
        selection.add("a")
        selection.play(URI)
        commands()
        selection.add("b")
        assertEquals(listOf("group a +[b] -[]"), commands())
        selection.remove("b")
        assertEquals(listOf("group a +[] -[b]"), commands())
    }

    @Test
    fun theNextPlayerLeadsWhenTheFirstLeaves() = runTest {
        val selection = selection()
        listOf("a", "b", "c").forEach(selection::add)
        selection.play(URI)
        commands()
        selection.remove("a")
        assertEquals(
            listOf("stop a", "source of a = a", "group a +[] -[b,c]", "play $URI on b", "group b +[c] -[]"),
            commands(),
        )
    }

    @Test
    fun aSwitchStopsTheOldPlayerAndStartsTheNewOne() = runTest {
        val selection = selection()
        selection.add("a")
        selection.play(URI)
        commands()
        selection.remove("a")
        selection.add("b")
        assertEquals(listOf("stop a", "source of a = a", "play $URI on b"), commands())
    }

    @Test
    fun aRefusedPlayGoesOutAgain() = runTest {
        refusals = 2
        val selection = selection()
        selection.add("a")
        selection.play(URI)
        assertEquals(List(3) { "play $URI on a" }, commands())
    }

    @Test
    fun onlyTheLastVolumeGoesOutWhileACommandRuns() = runTest {
        val open = CompletableDeferred<Unit>().also { gate = it }
        val selection = selection()
        selection.setMuted("a", true)
        runCurrent()
        (10..50 step 10).forEach { selection.setVolume("a", it) }
        open.complete(Unit)
        assertEquals(listOf("volume_mute a", "volume of a = 50"), commands())
    }

    @Test
    fun finishWaitsForTheLastCommands() = runTest {
        val selection = selection()
        selection.add("a")
        selection.play(URI)
        selection.remove("a")
        selection.finish()
        assertEquals(listOf("play $URI on a", "stop a", "source of a = a"), sent)
    }

    private companion object {
        const val URI = "sendspin://audio_source/phone"
    }
}
