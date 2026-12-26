package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer

/** Fills the safe drawing area with [content], turned over while [upsideDown] so it reads upright on a turned phone. */
@Composable
internal fun TurnableContent(upsideDown: Boolean, content: @Composable BoxScope.() -> Unit) {
    val rotation by animateFloatAsState(if (upsideDown) HALF_TURN_DEGREES else 0f, label = "turn")
    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .clipToBounds(),
    ) {
        CompositionLocalProvider(LocalTurnedOver provides upsideDown) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation }, content = content)
        }
    }
}

/** True inside [TurnableContent] while it is turned over. */
internal val LocalTurnedOver = compositionLocalOf { false }

/** Turns a dialog over with the page, since a dialog has a window of its own. */
internal fun Modifier.turnedOver(turned: Boolean): Modifier = rotate(if (turned) HALF_TURN_DEGREES else 0f)
