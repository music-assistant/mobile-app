package io.music_assistant.client.ui.utils

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun OverflowMenuButton(
    modifier: Modifier = Modifier,
    options: List<OverflowMenuEntry>,
    buttonContent: @Composable (onClick: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.wrapContentSize(Alignment.TopStart),
    ) {
        buttonContent { expanded = true }
        OverflowMenu(
            expanded = expanded,
            onClose = { expanded = false },
            options = options,
        )
    }
}

@Composable
fun OverflowMenu(expanded: Boolean, onClose: () -> Unit = {}, options: List<OverflowMenuEntry>) {
    DropdownMenu(
        modifier = Modifier.menuHeightBound(),
        expanded = expanded,
        onDismissRequest = { onClose() },
    ) {
        options.forEach { entry ->
            when (entry) {
                is OverflowMenuOption -> entry.MenuItem(onClose)
                is OverflowMenuContent -> entry.content(onClose)
                OverflowMenuDivider -> HorizontalDivider()
            }
        }
    }
}

/**
 * An entry in an overflow menu: either a clickable [OverflowMenuOption], an [OverflowMenuContent] or an
 * [OverflowMenuDivider].
 */
sealed interface OverflowMenuEntry

/** An entry that composes its own row, only while the menu is open. */
data class OverflowMenuContent(val content: @Composable (onClose: () -> Unit) -> Unit) : OverflowMenuEntry

/** Visual separator between option groups (e.g. player actions vs track actions). */
data object OverflowMenuDivider : OverflowMenuEntry

data class OverflowMenuOption(
    val title: String,
    // Optional second line under [title], e.g. the current value of a setting.
    val subtitle: String? = null,
    val icon: ImageVector? = null,
    val trailingIcon: ImageVector? = null,
    // Optional composable leading icon; takes precedence over [icon] for non-vector
    // glyphs (e.g. an MDI font icon via PlayerIcon/MdiIcon).
    val leadingContent: (@Composable () -> Unit)? = null,
    // Optional composable after the title, such as a switch. Takes precedence over [trailingIcon].
    val trailingContent: (@Composable () -> Unit)? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
) : OverflowMenuEntry

/** Renders this option as a menu row. Must be called inside a Material 3 menu container. */
@Composable
fun OverflowMenuOption.MenuItem(onClose: () -> Unit) {
    DropdownMenuItem(
        onClick = {
            onClick()
            onClose()
        },
        enabled = enabled,
        leadingIcon = leadingContent ?: icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = title,
                )
            }
        },
        trailingIcon = trailingContent ?: trailingIcon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    modifier = Modifier.testTag(OverflowMenuSemantics.TRAILING_ICON_TAG),
                )
            }
        },
        text = {
            Column(modifier = Modifier.padding(all = 4.dp)) {
                Text(text = title)
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

object OverflowMenuSemantics {
    const val TRAILING_ICON_TAG = "OverflowMenuTrailingIcon"
}
