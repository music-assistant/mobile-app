package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_action
import musicassistantclient.room_correction.generated.resources.room_correction_comparing_elsewhere
import musicassistantclient.room_correction.generated.resources.room_correction_switched
import musicassistantclient.room_correction.generated.resources.room_correction_switching
import musicassistantclient.room_correction.generated.resources.room_correction_updating
import org.jetbrains.compose.resources.stringResource

/**
 * An Off and On switch between no correction and the selected one, with a line that tells what the player plays.
 * [compact] leaves out the label and makes the switch a little less tall.
 */
@Composable
internal fun CorrectionSwitch(preview: ResultPreview.State, onSelect: (Boolean) -> Unit, compact: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!compact) FieldLabel(stringResource(Res.string.room_correction_action))
        CurveSwitch(
            preview.on,
            busy = preview.switching || preview.updating,
            onSelect = onSelect,
            compact = compact,
            enabled = !preview.comparingElsewhere,
        )
        val line = when {
            preview.comparingElsewhere -> 3
            preview.updating -> 4
            preview.on == null -> 0
            preview.switching -> 1
            else -> 2
        }
        ReservedHeight(
            shown = line,
            variants = listOf(
                {},
                { StatusLine(stringResource(Res.string.room_correction_switching), busy = true) },
                { StatusLine(stringResource(Res.string.room_correction_switched), busy = false) },
                { StatusLine(stringResource(Res.string.room_correction_comparing_elsewhere), busy = true) },
                { StatusLine(stringResource(Res.string.room_correction_updating), busy = true) },
            ),
        )
    }
}

@Composable
private fun StatusLine(text: String, busy: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (busy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}
