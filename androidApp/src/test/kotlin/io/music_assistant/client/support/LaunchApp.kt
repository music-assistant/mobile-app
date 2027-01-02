package io.music_assistant.client.support

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import io.music_assistant.client.support.pages.ConnectPage
import io.music_assistant.client.support.pages.DiscoverPage
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.ui.compose.App
import io.music_assistant.client.ui.utils.DeviceChrome

/** [deviceChrome] stands in for the window geometry that iOS reports. It can read state. */
fun launchApp(
    composeTestRule: ComposeContentTestRule,
    deviceChrome: () -> DeviceChrome = { DeviceChrome.None },
    wrapContent: @Composable (content: @Composable () -> Unit) -> Unit = { it() },
): ConnectPage {
    composeTestRule.setContent {
        wrapContent { App(deviceChrome = deviceChrome()) }
    }

    return ConnectPage(composeTestRule).assertOnPage()
}

fun launchLoggedInApp(
    composeTestRule: ComposeContentTestRule,
    fakeServiceClient: FakeServiceClient,
    wrapContent: @Composable (content: @Composable () -> Unit) -> Unit = { it() },
    deviceChrome: () -> DeviceChrome = { DeviceChrome.None },
): DiscoverPage {
    return launchApp(composeTestRule, deviceChrome, wrapContent)
        .connect()
        .login(fakeServiceClient.username, fakeServiceClient.password)
}
