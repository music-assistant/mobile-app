package io.music_assistant.client.feature

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * The keep-screen-on badge of the expanded player: a warning comes first, Cancel changes
 * nothing, Continue sets the window flag, and collapsing the player clears it. The last step
 * is the one that matters: a flag that outlives the player would leave the device unlocked.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class KeepScreenOnTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `keeps the screen on after the warning and releases it when the player collapses`() {
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        val expandedPlayer = launchLoggedInApp(composeTestRule, serviceClient)
            .expandPlayer(player.displayName, playing = false, item = null)
            .clickKeepScreenOnBadge(on = false)
            .cancelKeepScreenOn()
            .assertKeepScreenOnBadge(on = false)
        assertScreenKeptOn(false)

        expandedPlayer
            .clickKeepScreenOnBadge(on = false)
            .confirmKeepScreenOn()
            .assertKeepScreenOnBadge(on = true)
        assertScreenKeptOn(true)

        expandedPlayer.collapse()
        assertScreenKeptOn(false)
    }

    private fun assertScreenKeptOn(expected: Boolean) {
        composeTestRule.waitForIdle()
        composeTestRule.activityRule.scenario.onActivity { activity ->
            val flags = activity.window.attributes.flags
            assertEquals(expected, flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        }
    }
}
