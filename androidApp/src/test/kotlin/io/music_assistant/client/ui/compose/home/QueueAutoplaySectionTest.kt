package io.music_assistant.client.ui.compose.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueue
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import io.music_assistant.client.data.model.client.Queue
import io.music_assistant.client.data.model.client.RepeatMode
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.support.get
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.action.QueueAction
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.queue_autoplay_next
import musicassistantclient.composeapp.generated.resources.queue_end_autoplay_off
import musicassistantclient.composeapp.generated.resources.queue_end_autoplay_on
import musicassistantclient.composeapp.generated.resources.queue_end_autoplay_repeat_locked
import musicassistantclient.composeapp.generated.resources.queue_end_endless_mix
import musicassistantclient.composeapp.generated.resources.queue_endless_mix_of
import musicassistantclient.composeapp.generated.resources.queue_move_to_end
import musicassistantclient.composeapp.generated.resources.queue_playing_from
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Autoplay items form their own section, and the queue says what it plays from and what comes after it. */
@RunWith(AndroidJUnit4::class)
class QueueAutoplaySectionTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val album = AppMediaItemFixtures.album(name = "Origin album")
    private val actions = mutableListOf<QueueAction>()
    private val opened = mutableListOf<AppMediaItem>()

    /** "A" plays, "B" is the user's, "C" and "D" are Autoplay's. */
    private val tracks = "ABCD".mapIndexed { index, name ->
        AppMediaItemFixtures.track(name = name.toString()).toQueueTrack()
            .copy(addedByAutoplay = index >= 2, origin = album.takeIf { index < 2 })
    }

    private fun queue(autoplay: Boolean = true, transform: (Queue) -> Queue = { it }): Queue {
        val queue = tracks.toQueue()
        return transform(queue.copy(info = queue.info.copy(autoPlayEnabled = autoplay)))
    }

    private fun show(queue: Queue, repeatLocksAutoplay: Boolean = true) {
        composeTestRule.setContent {
            Queue(
                queue = DataState.Data(queue),
                onGoToLibrary = {},
                isQueueExpanded = true,
                isCurrentPage = true,
                contentPadding = PaddingValues(),
                queueAction = { actions.add(it) },
                repeatLocksAutoplay = repeatLocksAutoplay,
                onOpenItem = { opened.add(it) },
            )
        }
    }

    private fun rowTop(title: String) = composeTestRule.onNodeWithText(title).getBoundsInRoot().top

    @Test
    fun `the Autoplay label sits between the user's items and Autoplay's`() {
        show(queue())

        val label = composeTestRule.onNodeWithText(Res.string.queue_autoplay_next.get())
        label.assertIsDisplayed()
        val labelTop = label.getBoundsInRoot().top
        assertTrue(rowTop("B") < labelTop, "the label comes after the user's item")
        assertTrue(labelTop < rowTop("C"), "the label comes before the first Autoplay item")
        // Queued Autoplay items already say that the queue keeps playing.
        composeTestRule.onNodeWithTag(QueueSectionSemantics.END_NOTE_TAG).assertDoesNotExist()
    }

    @Test
    fun `Autoplay on without queued Autoplay items says that it keeps playing`() {
        show(queue { q -> q.copy(items = q.items.mapTracks { it.copy(addedByAutoplay = false) }) })

        composeTestRule.onNodeWithText(Res.string.queue_autoplay_next.get()).assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.queue_end_autoplay_on.get()).assertExists()
    }

    @Test
    fun `Autoplay off says that playback stops`() {
        show(queue(autoplay = false))

        composeTestRule.onNodeWithText(Res.string.queue_end_autoplay_off.get()).assertExists()
    }

    @Test
    fun `repeat says that it locks Autoplay`() {
        show(queue { it.copy(info = it.info.copy(repeatMode = RepeatMode.ALL)) })

        composeTestRule.onNodeWithText(Res.string.queue_end_autoplay_repeat_locked.get()).assertExists()
    }

    @Test
    fun `the containers open their page`() {
        show(queue())

        composeTestRule.onNodeWithText(Res.string.queue_playing_from.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText("Origin album").performClick()

        assertEquals(listOf<AppMediaItem>(album), opened)
    }

    @Test
    fun `an endless mix names its sources and has no Autoplay section`() {
        val seed = AppMediaItemFixtures.playlist(name = "Seed playlist")
        show(queue { it.copy(info = it.info.copy(isDynamicPlaylist = true, sources = listOf(seed))) })

        composeTestRule.onNodeWithText(Res.string.queue_endless_mix_of.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText("Seed playlist").assertIsDisplayed()
        composeTestRule.onNodeWithText("Origin album").assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.queue_autoplay_next.get()).assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.queue_end_endless_mix.get()).assertExists()
    }

    @Test
    fun `Move to end sends the item to the server`() {
        val queue = queue()
        show(queue)

        composeTestRule.onNodeWithText("C").performTouchInput { longClick() }
        composeTestRule.onNodeWithText(Res.string.queue_move_to_end.get()).performClick()

        assertEquals(listOf<QueueAction>(QueueAction.MoveToEnd(queue.info.id, tracks[2].id)), actions)
    }

    @Test
    fun `an item of the user dropped into the Autoplay section stays there`() {
        val queue = queue()
        show(queue)
        val rowHeight = rowTop("D") - rowTop("C")

        // The handle of "B": "A" is current.
        val handle = composeTestRule
            .onAllNodesWithTag(CollapsibleQueueSemantics.DRAG_HANDLE_TAG, useUnmergedTree = true)[0]
        handle.performTouchInput { down(center) }
        repeat(6) { handle.performTouchInput { moveBy(Offset(0f, rowHeight.value * 0.5f)) } }
        handle.performTouchInput { up() }
        composeTestRule.waitForIdle()

        val move = actions.single() as QueueAction.MoveItem
        assertEquals(queue.info.id to tracks[1].id, move.queueId to move.queueItemId)
        assertEquals(1, move.from)
        assertTrue(move.to in 2..3, "the item lands among the Autoplay items, got ${move.to}")
        assertTrue(
            rowTop("B") > composeTestRule.onNodeWithText(Res.string.queue_autoplay_next.get()).getBoundsInRoot().top,
            "the moved item shows below the label",
        )
    }

    @Test
    fun `an Autoplay item dropped above the section becomes the user's last item`() {
        val queue = queue()
        show(queue)
        val rowHeight = rowTop("D") - rowTop("C")

        // The handle of "D", the last Autoplay item.
        val handle = composeTestRule
            .onAllNodesWithTag(CollapsibleQueueSemantics.DRAG_HANDLE_TAG, useUnmergedTree = true)[2]
        handle.performTouchInput { down(center) }
        // One and a half rows: past "C", short of "B" above the label.
        repeat(3) { handle.performTouchInput { moveBy(Offset(0f, -rowHeight.value * 0.5f)) } }
        handle.performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertEquals(listOf<QueueAction>(QueueAction.MoveItem(queue.info.id, tracks[3].id, from = 3, to = 2)), actions)
        assertTrue(
            rowTop("D") < composeTestRule.onNodeWithText(Res.string.queue_autoplay_next.get()).getBoundsInRoot().top,
            "the moved item shows above the label until the server echo",
        )
    }
}
