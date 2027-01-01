package io.music_assistant.client.ui.theme

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
actual fun SystemAppearance(theme: ThemeSetting) {
    val isDarkTheme = theme.isDark()
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, isDarkTheme) {
            val window = (view.context as Activity).window
            val decorView = window.decorView as ViewGroup
            // enableEdgeToEdge keeps a child in the decor view that applies the look of the system
            // theme again on each configuration change. Children get the change in order, so this
            // later child always has the last word.
            val listener = object : View(view.context) {
                override fun onConfigurationChanged(newConfig: Configuration) = window.applyBars(isDarkTheme)
            }.apply {
                visibility = View.GONE
                setWillNotDraw(true)
            }
            window.applyBars(isDarkTheme)
            decorView.addView(listener)
            onDispose { decorView.removeView(listener) }
        }
    }
}

private fun Window.applyBars(isDarkTheme: Boolean) {
    // Set status/navigation bar icons to dark on light theme, and light on dark theme
    WindowCompat.getInsetsController(this, decorView).apply {
        isAppearanceLightStatusBars = !isDarkTheme
        isAppearanceLightNavigationBars = !isDarkTheme
    }

    // Let the app draw the navigation-bar background itself (the menu in normal mode,
    // the player gradient when expanded). Without this the system paints its own
    // translucent contrast scrim behind the buttons/handle whenever it deems the
    // content low-contrast, which reads as an off-theme "light" strip over the player.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isNavigationBarContrastEnforced = false
    } else {
        // Android 9 has no contrast scrim. enableEdgeToEdge sets a bar color of the system theme instead.
        @Suppress("DEPRECATION")
        navigationBarColor = Color.TRANSPARENT
    }
}
