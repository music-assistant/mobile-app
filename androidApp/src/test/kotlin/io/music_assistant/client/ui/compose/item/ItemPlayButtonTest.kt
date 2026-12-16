package io.music_assistant.client.ui.compose.item

import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.play.PlayMode
import io.music_assistant.client.support.get
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_add_to_queue
import musicassistantclient.composeapp.generated.resources.action_insert_next
import musicassistantclient.composeapp.generated.resources.action_insert_next_and_play
import musicassistantclient.composeapp.generated.resources.action_play
import musicassistantclient.composeapp.generated.resources.action_play_now
import musicassistantclient.composeapp.generated.resources.action_resume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class ItemPlayButtonTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `clicking 'Play' leaves the queue option to the server`() {
        val item = AppMediaItemFixtures.artist()
        var mode: PlayMode? = null
        val onPlayClick: (PlayMode) -> Unit = { mode = it }

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = onPlayClick)
        }

        composeTestRule.onNodeWithText(Res.string.action_play.get()).performClick()
        assertEquals(PlayMode(option = null), mode)
    }

    @Test
    fun `an audiobook with saved progress offers 'Resume'`() {
        val item = AppMediaItemFixtures.audiobook()
            .copy(fullyPlayed = false, resumePositionMs = 60_000)
        var mode: PlayMode? = null

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = { mode = it })
        }

        composeTestRule.onNodeWithText(Res.string.action_play.get()).assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.action_resume.get()).performClick()
        assertEquals(PlayMode(option = null), mode)
    }

    @Test
    fun `a finished audiobook offers 'Play'`() {
        val item = AppMediaItemFixtures.audiobook()
            .copy(fullyPlayed = true, resumePositionMs = 60_000)

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = {})
        }

        composeTestRule.onNodeWithText(Res.string.action_play.get()).assertExists()
        composeTestRule.onNodeWithText(Res.string.action_resume.get()).assertDoesNotExist()
    }

    @Test
    fun `an unplayed audiobook offers 'Play'`() {
        val item = AppMediaItemFixtures.audiobook()

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = {})
        }

        composeTestRule.onNodeWithText(Res.string.action_play.get()).assertExists()
        composeTestRule.onNodeWithText(Res.string.action_resume.get()).assertDoesNotExist()
    }

    @Test
    fun `a podcast episode with saved progress offers 'Resume'`() {
        val item = AppMediaItemFixtures.episode()
            .copy(fullyPlayed = false, resumePositionMs = 60_000)
        var mode: PlayMode? = null

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = { mode = it })
        }

        composeTestRule.onNodeWithText(Res.string.action_play.get()).assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.action_resume.get()).performClick()
        assertEquals(PlayMode(option = null), mode)
    }

    @Test
    fun `a finished podcast episode offers 'Play'`() {
        val item = AppMediaItemFixtures.episode()
            .copy(fullyPlayed = true, resumePositionMs = 60_000)

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = {})
        }

        composeTestRule.onNodeWithText(Res.string.action_play.get()).assertExists()
        composeTestRule.onNodeWithText(Res.string.action_resume.get()).assertDoesNotExist()
    }

    @Test
    fun `the play options offer 'Play now' to replace the queue`() {
        val item = AppMediaItemFixtures.artist()
        var mode: PlayMode? = null
        val onPlayClick: (PlayMode) -> Unit = { mode = it }

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = onPlayClick)
        }

        composeTestRule.onNodeWithContentDescription("Play options").performClick()
        composeTestRule.onNodeWithText(Res.string.action_play_now.get()).performClick()
        assertEquals(PlayMode(QueueOption.REPLACE), mode)
    }

    @Test
    fun `clicking 'Start endless mix' triggers endless mix`() {
        val item = AppMediaItemFixtures.artist()
        var mode: PlayMode? = null
        val onPlayClick: (PlayMode) -> Unit = { mode = it }

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = onPlayClick)
        }

        composeTestRule.onNodeWithContentDescription("Play options").performClick()
        composeTestRule.onNodeWithText("Start endless mix").performClick()
        assertEquals(PlayMode(QueueOption.REPLACE, endlessMix = true), mode)
    }

    @Test
    fun `does not show 'Start endless mix' for item that doesn't support it`() {
        val item = AppMediaItemFixtures.podcast()

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = {})
        }

        composeTestRule.onNodeWithContentDescription("Play options").performClick()
        composeTestRule.onNodeWithText("Start endless mix").assertIsNotDisplayed()
    }

    @Test
    fun `clicking 'Play now' triggers PLAY in queue`() {
        val item = AppMediaItemFixtures.artist()
        var mode: PlayMode? = null
        val onPlayClick: (PlayMode) -> Unit = { mode = it }

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = onPlayClick)
        }

        composeTestRule.onNodeWithContentDescription("Play options").performClick()
        composeTestRule.onNodeWithText(Res.string.action_insert_next_and_play.get()).performClick()
        assertEquals(PlayMode(QueueOption.PLAY), mode)
    }

    @Test
    fun `clicking 'Play next' triggers NEXT in queue`() {
        val item = AppMediaItemFixtures.artist()
        var mode: PlayMode? = null
        val onPlayClick: (PlayMode) -> Unit = { mode = it }

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = onPlayClick)
        }

        composeTestRule.onNodeWithContentDescription("Play options").performClick()
        composeTestRule.onNodeWithText(Res.string.action_insert_next.get()).performClick()
        assertEquals(PlayMode(QueueOption.NEXT), mode)
    }

    @Test
    fun `clicking 'Add to queue' triggers ADD in queue`() {
        val item = AppMediaItemFixtures.artist()
        var mode: PlayMode? = null
        val onPlayClick: (PlayMode) -> Unit = { mode = it }

        composeTestRule.setContent {
            ItemPlayButton(item = item, onPlayClick = onPlayClick)
        }

        composeTestRule.onNodeWithContentDescription("Play options").performClick()
        composeTestRule.onNodeWithText(Res.string.action_add_to_queue.get()).performClick()
        assertEquals(PlayMode(QueueOption.ADD), mode)
    }
}
