package io.music_assistant.client.ui.compose.item.artist

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.artist_reset_rows
import musicassistantclient.composeapp.generated.resources.cd_close
import musicassistantclient.composeapp.generated.resources.discover_save_rows
import musicassistantclient.composeapp.generated.resources.home_edit_rows
import org.jetbrains.compose.resources.stringResource

/** The top bar of the artist page in edit mode: close drops the edit, Done saves it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistRowsEditBar(onCancel: () -> Unit, onReset: () -> Unit, onDone: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onCancel) {
                Icon(Icons.Default.Close, stringResource(Res.string.cd_close))
            }
        },
        title = { Text(stringResource(Res.string.home_edit_rows)) },
        actions = {
            IconButton(onClick = onReset) {
                Icon(Icons.Default.RestartAlt, stringResource(Res.string.artist_reset_rows))
            }
            IconButton(onClick = onDone) {
                Icon(Icons.Default.Done, stringResource(Res.string.discover_save_rows))
            }
        },
    )
}
