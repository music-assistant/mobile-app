package io.music_assistant.client.ui.compose.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import compose.icons.TablerIcons
import compose.icons.tablericons.GripVertical
import sh.calvin.reorderable.ReorderableCollectionItemScope

/**
 * A row of a page in edit mode: [content] under a scrim that takes the taps, with the
 * visibility switch and the drag handle at the end. Only a [visible] row can be dragged.
 * [switchEnabled] false keeps the switch as it is.
 */
@Composable
fun ReorderableCollectionItemScope.EditableRow(
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    switchTag: String,
    switchEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scrimAlpha = if (visible) VISIBLE_SCRIM_ALPHA else HIDDEN_SCRIM_ALPHA
    val scrim = MaterialTheme.colorScheme.background.copy(alpha = scrimAlpha)
    Box(modifier = Modifier.fillMaxWidth()) {
        content()
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(scrim)
                .pointerInput(Unit) {
                    // Takes taps and long presses on the row; vertical drags pass through, so
                    // the list still scrolls.
                    detectTapGestures(onTap = {}, onLongPress = {})
                },
        )
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Switch(
                modifier = Modifier.testTag(switchTag),
                checked = visible,
                enabled = switchEnabled,
                onCheckedChange = onVisibleChange,
            )
            Icon(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .then(if (visible) Modifier.draggableHandle() else Modifier)
                    .alpha(if (visible) 1f else DISABLED_HANDLE_ALPHA)
                    .size(24.dp),
                imageVector = TablerIcons.GripVertical,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

private const val VISIBLE_SCRIM_ALPHA = 0.60f
private const val HIDDEN_SCRIM_ALPHA = 0.80f
private const val DISABLED_HANDLE_ALPHA = 0.3f
