package io.music_assistant.client.ui.compose.common.items

import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import io.music_assistant.client.data.model.client.ClickContext
import io.music_assistant.client.ui.compose.common.OverflowMenuOption
import org.jetbrains.compose.resources.stringResource

/**
 * Renders [actions] as [DropdownMenuItem]s, inserting a single [HorizontalDivider]
 * between the trailing [ItemAction.Kind.PLAYBACK] entry and the first
 * [ItemAction.Kind.OTHER] entry. No divider if either group is empty.
 *
 * Must be called inside a Material 3 menu container (e.g. `DropdownMenu { ... }`).
 */
@Composable
fun ItemActionMenuItems(
    clickContext: ClickContext?,
    actions: List<ItemAction>,
    onAction: (ItemAction) -> Unit,
) {
    val lastPlayback = actions.indexOfLast { it.kind == ItemAction.Kind.PLAYBACK }
    val firstOther = actions.indexOfFirst { it.kind == ItemAction.Kind.OTHER }
    val dividerAfter = if (lastPlayback in 0 until firstOther) lastPlayback else -1

    actions.forEachIndexed { index, action ->
        val title = stringResource(action.title(clickContext))
        DropdownMenuItem(
            text = { Text(title) },
            onClick = { onAction(action) },
            leadingIcon = {
                Icon(imageVector = action.icon(clickContext), contentDescription = title)
            },
        )
        if (index == dividerAfter) HorizontalDivider()
    }
}

@Composable
fun ItemAction.toOverflowOption(onAction: (ItemAction) -> Unit): OverflowMenuOption {
    val action = this
    return OverflowMenuOption(
        title = stringResource(title()),
        icon = icon(null),
        onClick = { onAction(action) },
    )
}
