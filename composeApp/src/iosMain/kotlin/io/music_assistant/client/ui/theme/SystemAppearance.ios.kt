package io.music_assistant.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/** Compose reads the system theme from the window, so FollowSystem must leave the style unspecified. */
@Composable
actual fun SystemAppearance(theme: ThemeSetting) {
    LaunchedEffect(theme) {
        val style = when (theme) {
            ThemeSetting.FollowSystem -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            ThemeSetting.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            ThemeSetting.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
        UIApplication.sharedApplication.connectedScenes.forEach { scene ->
            (scene as? UIWindowScene)?.windows?.forEach { window ->
                (window as? UIWindow)?.overrideUserInterfaceStyle = style
            }
        }
    }
}
