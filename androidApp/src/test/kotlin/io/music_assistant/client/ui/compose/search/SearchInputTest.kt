package io.music_assistant.client.ui.compose.search

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchInputTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `requests focus`() {
        composeTestRule.setContent {
            SearchInput(
                query = "",
                placeholder = "Search",
            )
        }

        composeTestRule.onNodeWithText("Search").assertIsFocused()
    }

    @Test
    fun `does not request focus when query is not empty`() {
        val restorationTester = StateRestorationTester(composeTestRule)

        restorationTester.setContent {
            SearchInput(
                query = "blah",
                placeholder = "",
            )
        }

        composeTestRule.onNodeWithText("blah").assertIsNotFocused()
    }

    @Test
    fun `does not take focus again when a layout swap composes it again`() {
        var wide by mutableStateOf(false)
        var autoFocus by mutableStateOf(true)
        // Takes the focus away. Robolectric runs in non-touch mode, where a cleared focus comes back.
        val otherFocus = FocusRequester()

        composeTestRule.setContent {
            val input = @Composable {
                SearchInput(
                    query = "",
                    placeholder = "Search",
                    autoFocus = autoFocus,
                    onAutoFocusHandled = { autoFocus = false },
                )
            }
            // Two call sites, like the rail and the bar of AdaptiveNavigationBarLayout.
            Column {
                Box(Modifier.size(10.dp).focusRequester(otherFocus).focusable())
                if (wide) Box { input() } else Column { input() }
            }
        }
        composeTestRule.onNodeWithText("Search").assertIsFocused()

        composeTestRule.runOnIdle { otherFocus.requestFocus() }
        composeTestRule.onNodeWithText("Search").assertIsNotFocused()

        composeTestRule.runOnIdle { wide = true }
        composeTestRule.onNodeWithText("Search").assertIsNotFocused()
    }
}
