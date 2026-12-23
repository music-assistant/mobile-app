package io.music_assistant.client.support.pages

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.support.get
import io.music_assistant.client.support.withinTag
import io.music_assistant.client.ui.compose.home.CollapsibleQueueSemantics
import io.music_assistant.client.ui.compose.home.FloatingBarSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_go_to_album
import musicassistantclient.composeapp.generated.resources.action_go_to_artist
import musicassistantclient.composeapp.generated.resources.action_go_to_track
import musicassistantclient.composeapp.generated.resources.action_start_endless_mix
import musicassistantclient.composeapp.generated.resources.cd_chapter_progress
import musicassistantclient.composeapp.generated.resources.cd_keep_screen_on_disable
import musicassistantclient.composeapp.generated.resources.cd_keep_screen_on_enable
import musicassistantclient.composeapp.generated.resources.cd_more
import musicassistantclient.composeapp.generated.resources.cd_sleep_timer
import musicassistantclient.composeapp.generated.resources.cd_sleep_timer_off
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.common_continue
import musicassistantclient.composeapp.generated.resources.keep_screen_on_title
import musicassistantclient.composeapp.generated.resources.players_dsp_settings
import musicassistantclient.composeapp.generated.resources.queue_clear
import musicassistantclient.composeapp.generated.resources.queue_label_with_position
import musicassistantclient.composeapp.generated.resources.queue_transfer

private val TIME_LEFT = Regex("-(\\d{2}):(\\d{2})")

class ExpandedPlayerPage(
    val name: String,
    val boolean: Boolean,
    val item: String?,
    composeTestRule: ComposeTestRule,
) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule.onNodeWithTag(FloatingBarSemantics.TAG).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Collapse").assertIsDisplayed()
        assertPlayer(
            name = name,
            playing = boolean,
            item = item,
        )
    }

    fun goToArtist(artist: String, navigationItem: String): ItemPage {
        clickMore()
        composeTestRule.onNodeWithText(Res.string.action_go_to_artist.get()).performClick()
        return ItemPage(
            artist,
            MediaType.ARTIST,
            navigationItem,
            composeTestRule,
        ).assertOnPage()
    }

    fun goToAlbum(album: String, navigationItem: String): ItemPage {
        clickMore()
        composeTestRule.onNodeWithText(Res.string.action_go_to_album.get()).performClick()
        return ItemPage(
            album,
            MediaType.ALBUM,
            navigationItem,
            composeTestRule,
        ).assertOnPage()
    }

    /** The title opens the track; the test drives it through its accessibility action. */
    @OptIn(ExperimentalTestApi::class)
    fun goToTrack(track: String, navigationItem: String): ItemPage {
        composeTestRule.onNode(
            hasContentDescription(track, substring = true)
                .and(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)),
        ).performCustomAccessibilityActionWithLabel(Res.string.action_go_to_track.get())
        return ItemPage(
            track,
            MediaType.TRACK,
            navigationItem,
            composeTestRule,
        ).assertOnPage()
    }

    fun clearQueue(): ExpandedPlayerPage {
        clickMore()
        composeTestRule.onNodeWithText(Res.string.queue_clear.get()).performClick()
        return ExpandedPlayerPage(name, false, null, composeTestRule).assertOnPage()
    }

    fun openSleepTimerFromBadge(active: Boolean): SleepTimerPage {
        assertSleepTimerBadge(active)

        val description = getSleepTimerBadgeContentDescription(active)
        composeTestRule
            .onNodeWithContentDescription(description)
            .performClick()
        return SleepTimerPage(name, boolean, item, composeTestRule).assertOnPage()
    }

    /**
     * The badge is always present while the server supports sleep timers; [active] is about
     * its state, which the content description carries.
     *
     * waitUntil — the state only flips once `PlayerUpdatedEvent` has travelled through the
     * debounced `playersData` rebuild, which lags the click that set the timer.
     */
    fun assertSleepTimerBadge(active: Boolean): ExpandedPlayerPage {
        val description = getSleepTimerBadgeContentDescription(active)
        composeTestRule.waitUntil("sleep timer badge '$description' is displayed") {
            composeTestRule.onNodeWithContentDescription(description).isDisplayed()
        }
        return this
    }

    private fun clickMore() {
        composeTestRule
            .onNode(withinTag(FloatingBarSemantics.TAG).and(hasContentDescription(Res.string.cd_more.get())))
            .performClick()
    }

    fun openRoomCorrection(): RoomCorrectionPage {
        clickMore()
        composeTestRule.onNodeWithText("Room correction").performScrollTo().performClick()
        return RoomCorrectionPage(composeTestRule).assertOnPage()
    }

    /** The room correction entry shows [subtitle] and nothing else under its title. */
    fun assertRoomCorrection(subtitle: String?): ExpandedPlayerPage {
        clickMore()
        val entry = hasTextExactly(*listOfNotNull("Room correction", subtitle).toTypedArray())
        composeTestRule.waitUntil("${entry.description} is in the menu") {
            composeTestRule.onAllNodes(entry).fetchSemanticsNodes().isNotEmpty()
        }
        return this
    }

    fun assertNoRoomCorrection(): ExpandedPlayerPage {
        clickMore()
        composeTestRule.onNodeWithText(Res.string.players_dsp_settings.get()).assertExists()
        composeTestRule.onNodeWithText("Room correction").assertDoesNotExist()
        return this
    }

    fun transferQueue(
        player: String,
        awaitTransfer: () -> Unit = {},
    ): ExpandedPlayerPage {
        clickMore()
        composeTestRule.onNodeWithText(Res.string.queue_transfer.get()).performClick()
        composeTestRule.onNodeWithText(player).performClick()
        awaitTransfer()
        return ExpandedPlayerPage(player, true, item, composeTestRule).assertOnPage()
    }

    fun openQueue(currentPosition: Int, size: Int): ExpandedPlayerPage {
        composeTestRule
            .onNodeWithText(Res.string.queue_label_with_position.get(currentPosition, size))
            .performClick()
        return this
    }

    /** Long-presses the queue row [title] and picks "Start endless mix". */
    fun startEndlessMixFromQueue(title: String): ExpandedPlayerPage {
        composeTestRule
            .onNode(withinTag(CollapsibleQueueSemantics.QUEUE_TAG).and(hasText(title)))
            .performTouchInput { longClick() }
        composeTestRule.onNodeWithText(Res.string.action_start_endless_mix.get()).performClick()
        return this
    }

    /** waitUntil — the rows follow a queue event through the debounced player rebuild. */
    fun assertNotInQueue(title: String): ExpandedPlayerPage {
        composeTestRule.waitUntil("queue hides '$title'") {
            composeTestRule
                .onAllNodes(withinTag(CollapsibleQueueSemantics.QUEUE_TAG).and(hasText(title)))
                .fetchSemanticsNodes()
                .isEmpty()
        }
        return this
    }

    /** waitUntil — the rows come from a refetch after the queue event, which lags the event. */
    fun assertQueue(vararg titles: String): ExpandedPlayerPage {
        titles.forEach {
            composeTestRule.waitUntil("queue shows '$it'") {
                composeTestRule
                    .onNode(withinTag(CollapsibleQueueSemantics.QUEUE_TAG).and(hasText(it)))
                    .isDisplayed()
            }
        }

        return this
    }

    fun clickQualityTier(tier: String): AudioChainPage {
        composeTestRule.onNodeWithText(tier).performClick()
        return AudioChainPage(composeTestRule).assertOnPage()
    }

    fun toggleChapterProgress(): ExpandedPlayerPage {
        composeTestRule.onNodeWithContentDescription(Res.string.cd_chapter_progress.get()).performClick()
        return this
    }

    fun assertChapterProgress(on: Boolean): ExpandedPlayerPage {
        composeTestRule.waitUntil("chapter progress pill is ${if (on) "on" else "off"}") {
            composeTestRule.onAllNodes(
                hasContentDescription(Res.string.cd_chapter_progress.get())
                    .and(if (on) isOn() else isOff()),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        return this
    }

    fun assertTimeShown(time: String): ExpandedPlayerPage {
        composeTestRule.waitUntil("time '$time' is displayed") {
            composeTestRule.onAllNodesWithText(time).fetchSemanticsNodes().isNotEmpty()
        }
        return this
    }

    fun clickTime(time: String): ExpandedPlayerPage {
        composeTestRule.onNodeWithText(time).performClick()
        return this
    }

    /** The end label shows the time left: at most [totalSec] and a few seconds less while it plays. */
    fun assertTimeLeft(totalSec: Int): ExpandedPlayerPage {
        composeTestRule.waitUntil("time left of at most $totalSec s is displayed") {
            composeTestRule.onAllNodes(hasText("-", substring = true)).fetchSemanticsNodes()
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .mapNotNull { TIME_LEFT.matchEntire(it.text) }
                .any { match ->
                    val (minutes, seconds) = match.destructured
                    minutes.toInt() * 60 + seconds.toInt() in (totalSec - 5)..totalSec
                }
        }
        return this
    }

    /** Taps the keep-screen-on badge in its [on] state. Turning on opens the warning dialog. */
    fun clickKeepScreenOnBadge(on: Boolean): ExpandedPlayerPage {
        assertKeepScreenOnBadge(on)
        composeTestRule.onNodeWithContentDescription(keepScreenOnBadgeContentDescription(on)).performClick()
        return this
    }

    fun confirmKeepScreenOn(): ExpandedPlayerPage = answerKeepScreenOnDialog(Res.string.common_continue.get())

    fun cancelKeepScreenOn(): ExpandedPlayerPage = answerKeepScreenOnDialog(Res.string.common_cancel.get())

    private fun answerKeepScreenOnDialog(button: String): ExpandedPlayerPage {
        composeTestRule.onNodeWithText(Res.string.keep_screen_on_title.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText(button).performClick()
        return this
    }

    /** waitUntil — the badge flips after the dialog closes, which lags the button click. */
    fun assertKeepScreenOnBadge(on: Boolean): ExpandedPlayerPage {
        val description = keepScreenOnBadgeContentDescription(on)
        composeTestRule.waitUntil("keep screen on badge '$description' is displayed") {
            composeTestRule.onNodeWithContentDescription(description).isDisplayed()
        }
        return this
    }

    fun collapse() {
        composeTestRule.onNodeWithContentDescription("Collapse").performClick()
    }

    private fun keepScreenOnBadgeContentDescription(on: Boolean): String = if (on) {
        Res.string.cd_keep_screen_on_disable.get()
    } else {
        Res.string.cd_keep_screen_on_enable.get()
    }

    private fun getSleepTimerBadgeContentDescription(active: Boolean): String {
        val description = if (active) {
            Res.string.cd_sleep_timer.get()
        } else {
            Res.string.cd_sleep_timer_off.get()
        }
        return description
    }
}
