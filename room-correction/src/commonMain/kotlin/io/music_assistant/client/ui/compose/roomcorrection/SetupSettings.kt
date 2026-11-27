package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_keep_recordings
import musicassistantclient.room_correction.generated.resources.room_correction_keep_recordings_hint
import musicassistantclient.room_correction.generated.resources.room_correction_mono
import musicassistantclient.room_correction.generated.resources.room_correction_mono_hint
import org.jetbrains.compose.resources.stringResource

/** What the next measurement does differently, behind a link. A null [onKeepRecordings] leaves its switch out. */
@Composable
internal fun SetupSettings(
    mono: Boolean,
    onMono: (Boolean) -> Unit,
    keepRecordings: Boolean,
    onKeepRecordings: ((Boolean) -> Unit)?,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AdvancedLink(expanded, Modifier.align(Alignment.CenterHorizontally)) { expanded = !expanded }
        AnimatedVisibility(visible = expanded) {
            StepCard {
                SwitchSetting(
                    title = stringResource(Res.string.room_correction_mono),
                    hint = stringResource(Res.string.room_correction_mono_hint),
                    checked = mono,
                    onCheckedChange = onMono,
                )
                onKeepRecordings?.let {
                    SwitchSetting(
                        title = stringResource(Res.string.room_correction_keep_recordings),
                        hint = stringResource(Res.string.room_correction_keep_recordings_hint),
                        checked = keepRecordings,
                        onCheckedChange = it,
                    )
                }
            }
        }
    }
}
