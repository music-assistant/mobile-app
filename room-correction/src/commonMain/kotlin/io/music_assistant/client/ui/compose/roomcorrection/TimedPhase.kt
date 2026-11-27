package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_progress_minutes_left
import musicassistantclient.room_correction.generated.resources.room_correction_progress_seconds_left
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** The part of a recording that runs now. The line for [secondsLeft] keeps its place while the time is unknown. */
@Composable
internal fun TimedPhase(text: String, secondsLeft: Int?, bar: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
        bar()
        if (secondsLeft == null) Text("", style = MaterialTheme.typography.bodyMedium) else SecondsLeft(secondsLeft)
    }
}

@Composable
private fun SecondsLeft(seconds: Int) {
    Text(
        if (seconds < SECONDS_PER_MINUTE) {
            stringResource(Res.string.room_correction_progress_seconds_left, seconds.coerceAtLeast(1))
        } else {
            stringResource(
                Res.string.room_correction_progress_minutes_left,
                (seconds.toDouble() / SECONDS_PER_MINUTE).roundToInt(),
            )
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val SECONDS_PER_MINUTE = 60
