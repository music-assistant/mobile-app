package io.music_assistant.client.feature

import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.clickSettings
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.ui.theme.ThemeSetting
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The system bars follow the theme choice, also when it differs from the (light) system theme. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class ThemeTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `the system bars follow the chosen theme and keep it after a configuration change`() = checkBars()

    /** Android 9 has no contrast scrim, so enableEdgeToEdge gives the navigation bar a color of the system theme. */
    @Test
    @Config(sdk = [Build.VERSION_CODES.P])
    fun `the system bars follow the chosen theme on Android 9`() = checkBars()

    private fun checkBars() {
        composeTestRule.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        val settings = launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickInterface()
        assertBars(dark = false)

        settings.chooseTheme(ThemeSetting.Dark)
        assertBars(dark = true)
        changeConfiguration()
        assertBars(dark = true)

        settings.chooseTheme(ThemeSetting.FollowSystem)
        assertBars(dark = false)
        changeConfiguration()
        assertBars(dark = false)
    }

    private fun changeConfiguration() {
        composeTestRule.activityRule.scenario.onActivity { activity ->
            activity.window.decorView.dispatchConfigurationChanged(activity.resources.configuration)
        }
    }

    private fun assertBars(dark: Boolean) {
        composeTestRule.waitForIdle()
        composeTestRule.activityRule.scenario.onActivity { activity ->
            val window = activity.window
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            assertEquals(!dark, bars.isAppearanceLightStatusBars, "light status bar")
            assertEquals(!dark, bars.isAppearanceLightNavigationBars, "light navigation bar")
            @Suppress("DEPRECATION")
            assertEquals(Color.TRANSPARENT, window.navigationBarColor, "navigation bar color")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(window.isNavigationBarContrastEnforced, "navigation bar contrast")
            }
        }
    }
}
