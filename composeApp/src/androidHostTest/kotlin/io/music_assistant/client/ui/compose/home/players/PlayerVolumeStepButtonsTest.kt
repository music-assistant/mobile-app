package io.music_assistant.client.ui.compose.home.players

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import io.music_assistant.client.ui.compose.common.providers.MdiCodepoints
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerVolumeStepButtonsTest {
    @get:Rule
    val rule = createComposeRule()

    @Before
    fun startDependencies() {
        startKoin {
            modules(module { single { MdiCodepoints() } })
        }
    }

    @After
    fun stopDependencies() {
        stopKoin()
    }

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

        rule.onNodeWithContentDescription("Volume down").performClick()
        rule.onNodeWithContentDescription("Volume up").performClick()

        rule.runOnIdle {
            assertEquals(1, downCount)
            assertEquals(1, upCount)
        }
    }
}
