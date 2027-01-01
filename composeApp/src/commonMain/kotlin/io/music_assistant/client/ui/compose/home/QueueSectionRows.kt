// Compose layout values (sizes, alphas) are visual design tokens.
@file:Suppress("MagicNumber")

package io.music_assistant.client.ui.compose.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.ui.compose.item.opensItemDetails
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.queue_autoplay_next
import musicassistantclient.composeapp.generated.resources.queue_end_autoplay_off
import musicassistantclient.composeapp.generated.resources.queue_end_autoplay_on
import musicassistantclient.composeapp.generated.resources.queue_end_autoplay_repeat_locked
import musicassistantclient.composeapp.generated.resources.queue_end_endless_mix
import musicassistantclient.composeapp.generated.resources.queue_endless_mix_of
import musicassistantclient.composeapp.generated.resources.queue_playing_from
import org.jetbrains.compose.resources.stringResource

/** The label row above the first item that Autoplay added. */
@Composable
internal fun QueueAutoplayLabelRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp)
            .testTag(QueueSectionSemantics.AUTOPLAY_LABEL_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            modifier = Modifier.size(14.dp),
            imageVector = Icons.Default.AllInclusive,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(Res.string.queue_autoplay_next),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
        )
    }
}

/** The line after the last item: what happens when the queue runs out. */
@Composable
internal fun QueueEndNoteRow(note: QueueEndNote) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(QueueSectionSemantics.END_NOTE_TAG),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f))
        Text(
            modifier = Modifier.padding(top = 8.dp),
            text = stringResource(
                when (note) {
                    QueueEndNote.ENDLESS_MIX -> Res.string.queue_end_endless_mix
                    QueueEndNote.AUTOPLAY_ON -> Res.string.queue_end_autoplay_on
                    QueueEndNote.AUTOPLAY_OFF -> Res.string.queue_end_autoplay_off
                    QueueEndNote.AUTOPLAY_REPEAT_LOCKED -> Res.string.queue_end_autoplay_repeat_locked
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f),
        )
    }
}

/**
 * What the queue plays from: the sources of an endless mix, otherwise the containers of the
 * current item and of the user's upcoming items. A chip opens its item where a page exists.
 */
@Composable
internal fun QueuePlayingFromBar(
    isEndlessMix: Boolean,
    items: List<AppMediaItem>,
    onOpen: (AppMediaItem) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp)
            .testTag(QueueSectionSemantics.PLAYING_FROM_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isEndlessMix) {
            Icon(
                modifier = Modifier.size(14.dp),
                imageVector = Icons.Default.AllInclusive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = stringResource(if (isEndlessMix) Res.string.queue_endless_mix_of else Res.string.queue_playing_from),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
        )
        items.forEach { item ->
            AssistChip(
                onClick = { onOpen(item) },
                enabled = item.opensItemDetails,
                label = {
                    Text(
                        modifier = Modifier.widthIn(max = 180.dp),
                        text = item.displayName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                        imageVector = item.defaultIcon,
                        contentDescription = null,
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    labelColor = MaterialTheme.colorScheme.secondary,
                    leadingIconContentColor = MaterialTheme.colorScheme.secondary,
                    // A container without a page is still named; only the tap is off.
                    disabledLabelColor = MaterialTheme.colorScheme.secondary,
                    disabledLeadingIconContentColor = MaterialTheme.colorScheme.secondary,
                ),
            )
        }
    }
}

object QueueSectionSemantics {
    const val AUTOPLAY_LABEL_TAG: String = "QueueAutoplayLabel"
    const val END_NOTE_TAG: String = "QueueEndNote"
    const val PLAYING_FROM_TAG: String = "QueuePlayingFrom"
}
