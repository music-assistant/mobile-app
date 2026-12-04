package io.music_assistant.client.nav

import android.view.View
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

// A wide window with a visible system navigation bar, such as a 1080x1920 car head unit at 160 dpi:
// the rail layout must keep its content, and the floating player bar with it, above the bar.
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1080dp-h1920dp-mdpi")
class RailLayoutNavigationBarInsetTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var contentPadding: PaddingValues? = null

    private fun setLayout(showNavigation: Boolean) {
        lateinit var view: View
        composeTestRule.setContent {
            view = LocalView.current
            AdaptiveNavigationBarLayout(
                appName = "Music Assistant",
                sections = listOf(
                    Section(
                        title = "Explore",
                        items = listOf(NavigationItem(selected = true, onClick = {}, icon = ICON, label = "Home")),
                    ),
                ),
                showNavigation = showNavigation,
                menuLabel = "Menu",
                moreLabel = "More",
            ) { padding, _ -> contentPadding = padding }
        }
        composeTestRule.runOnIdle {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NAV_BAR_PX))
                .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `rail layout pads its content above the navigation bar`() {
        setLayout(showNavigation = true)

        assertEquals(NAV_BAR_PX.dp, contentPadding?.calculateBottomPadding())
    }

    @Test
    fun `rail layout leaves the expanded player to inset itself`() {
        setLayout(showNavigation = false)

        assertEquals(0.dp, contentPadding?.calculateBottomPadding())
    }

    private companion object {
        // At mdpi one pixel is one dp.
        const val NAV_BAR_PX = 227
        val ICON = ImageVector.Builder("Icon", 24.dp, 24.dp, 24f, 24f).build()
    }
}
