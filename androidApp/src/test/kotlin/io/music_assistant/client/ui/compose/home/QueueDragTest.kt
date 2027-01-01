package io.music_assistant.client.ui.compose.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueue
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import io.music_assistant.client.data.model.client.Queue
import io.music_assistant.client.data.model.client.QueueItems
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.action.QueueAction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A drag keeps its order while a page of the queue loads under it. */
@RunWith(AndroidJUnit4::class)
class QueueDragTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tracks = "ABCDEF".map { AppMediaItemFixtures.track(name = it.toString()).toQueueTrack() }
    private val fullQueue = tracks.toQueue()
    private val queueState = mutableStateOf(fullQueue.copy(items = QueueItems(tracks.size).withPage(0, tracks.take(3))))
    private val actions = mutableListOf<QueueAction>()

    private fun show() {
        composeTestRule.setContent {
            val queue by queueState
            Queue(
                queue = DataState.Data(queue),
                onGoToLibrary = {},
                isQueueExpanded = true,
                isCurrentPage = true,
                contentPadding = PaddingValues(),
                queueAction = { actions.add(it) },
            )
        }
    }

    private fun rowTop(title: String) = composeTestRule.onNodeWithText(title).getBoundsInRoot().top

    /** The dragged row follows the finger, so the row that gave way tells the order. */
    private fun assertCMovedUp(reason: String) {
        val rowHeight = rowTop("B") - rowTop("A")
        assertTrue(rowTop("C") < rowTop("A") + rowHeight * 1.5f, reason)
        assertTrue(rowTop("B") > rowTop("C"), reason)
    }

    @Test
    fun `a page that loads during a drag does not snap the dragged row back`() {
        show()
        val rowHeight = rowTop("B") - rowTop("A")

        // The handle of "B": "A" is current, and the rows from "D" on are not loaded.
        val handle = composeTestRule
            .onAllNodesWithTag(CollapsibleQueueSemantics.DRAG_HANDLE_TAG, useUnmergedTree = true)[0]
        handle.performTouchInput { down(center) }
        repeat(3) { handle.performTouchInput { moveBy(Offset(0f, rowHeight.value * 0.5f)) } }
        composeTestRule.waitForIdle()
        assertCMovedUp("the drag moved B below C")

        queueState.value = fullQueue
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("F").assertExists()
        assertCMovedUp("B stays below C after the page loads")

        handle.performTouchInput { up() }
        composeTestRule.waitForIdle()
        val expected = QueueAction.MoveItem(fullQueue.info.id, tracks[1].id, from = 1, to = 2)
        assertEquals(listOf<QueueAction>(expected), actions)
        assertTrue(rowTop("B") > rowTop("C"), "B stays below C until the server echo")
    }
}
