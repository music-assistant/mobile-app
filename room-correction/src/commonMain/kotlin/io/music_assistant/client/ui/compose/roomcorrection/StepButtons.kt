package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun StepButtons(primary: StepAction?, secondary: StepAction? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        secondary?.let { StepButton(it, filled = false, Modifier.weight(1f)) }
        primary?.let { StepButton(it, filled = true, Modifier.weight(1f)) }
    }
}

@Composable
internal fun StepButton(action: StepAction, filled: Boolean, modifier: Modifier = Modifier) {
    val label = @Composable { Text(action.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    if (filled) {
        Button(onClick = action.onClick, enabled = action.enabled, modifier = modifier) { label() }
    } else {
        OutlinedButton(onClick = action.onClick, enabled = action.enabled, modifier = modifier) { label() }
    }
}

internal class StepAction(val label: String, val enabled: Boolean = true, val onClick: () -> Unit)
