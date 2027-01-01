package io.music_assistant.client.ui.utils

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

// The cap while the window reports no size: the height of a tall dialog.
private val UNSIZED_WINDOW_MENU_HEIGHT = 400.dp

/**
 * Bounds the height of a [androidx.compose.material3.DropdownMenu] or an exposed dropdown menu.
 * On iOS the popup layer can measure its content before its view has a size, so the menu gets no
 * height bound, and its scroll column throws on an unbounded height. The window height of the
 * anchor bounds it, or [UNSIZED_WINDOW_MENU_HEIGHT] while the window reports no size.
 */
@Composable
fun Modifier.menuHeightBound(): Modifier {
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return heightIn(max = windowHeight.takeIf { it > 0.dp } ?: UNSIZED_WINDOW_MENU_HEIGHT)
}
