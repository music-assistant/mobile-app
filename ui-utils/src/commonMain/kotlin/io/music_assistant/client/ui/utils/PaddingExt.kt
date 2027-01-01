package io.music_assistant.client.ui.utils

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp

/**
 * This will hopefully be replaced in the future by a standard function, but for now, there's no way
 * to "copy and modify" a [PaddingValues] instance.
 *
 * @see <a href="https://stackoverflow.com/questions/74442251/paddingvalues-except-bottompadding-in-jetpack-compose">StackOverflow: PaddingValues except bottomPadding in Jetpack Compose</a>
 */
@Composable
fun PaddingValues.copy(
    start: Dp = calculateStartPadding(LocalLayoutDirection.current),
    top: Dp = calculateTopPadding(),
    end: Dp = calculateEndPadding(LocalLayoutDirection.current),
    bottom: Dp = calculateBottomPadding(),
): PaddingValues {
    return PaddingValues(
        start = start,
        top = top,
        end = end,
        bottom = bottom,
    )
}
