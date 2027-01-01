package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.ServerMediaItemChapter
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.serialization.json.JsonPrimitive
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

/**
 * The timeline of the expanded player: the chapter pill writes the server preference that the
 * web frontend shares, the end label switches to the time left, and a preference change from
 * another client arrives when the app comes back to the foreground.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class TimelineTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `switches an audiobook between chapter and whole book progress`() {
        val audiobook = ServerMediaItemFixtures.audiobook(
            duration = 600.0,
            chapters = listOf(
                ServerMediaItemChapter(position = 1, name = "One", start = 0.0, end = 300.0),
                ServerMediaItemChapter(position = 2, name = "Two", start = 300.0, end = 600.0),
            ),
        )
        serviceClient.addItems(audiobook)
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)
        serviceClient.playOnServer(player, audiobook)

        val page = launchLoggedInApp(composeTestRule, serviceClient)
            .expandPlayer(player.displayName, playing = true, item = audiobook.name)
            .assertChapterProgress(on = true)
            .assertTimeShown("05:00")
            .toggleChapterProgress()
            .assertChapterProgress(on = false)
            .assertTimeShown("10:00")
        assertThat(serviceClient.preferences[CHAPTER_PROGRESS], equalTo(JsonPrimitive(false)))

        page.clickTime("10:00").assertTimeLeft(600)

        // The web frontend turns chapter progress on again.
        serviceClient.setPreference(CHAPTER_PROGRESS, JsonPrimitive(true))
        serviceClient.returnToForeground()

        page.assertChapterProgress(on = true).assertTimeLeft(300)
    }

    private companion object {
        const val CHAPTER_PROGRESS = "audiobook_chapter_progress"
    }
}
