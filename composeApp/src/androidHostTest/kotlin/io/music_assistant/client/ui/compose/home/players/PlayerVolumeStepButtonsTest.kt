package io.music_assistant.client.ui.compose.home.players

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerVolumeStepButtonsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun exposesLocalizedActionsAndDispatchesVolumeSteps() {
        var downCount = 0
        var upCount = 0
        rule.setContent {
            PlayerVolumeStepButtons(
                tint = Color.White,
                muted = false,
                canMute = true,
                onToggleMute = {},
                onVolumeDown = { downCount++ },
                onVolumeUp = { upCount++ },
            )
        }

        // The action descriptions are the only semantics of each target: the glyph is a vector
        // icon with no description, so a screen reader does not read text next to the action.
        rule.onNodeWithContentDescription("Volume down").performClick()
        rule.onNodeWithContentDescription("Volume up").performClick()

        rule.runOnIdle {
            assertEquals(1, downCount)
            assertEquals(1, upCount)
        }
    }
}
