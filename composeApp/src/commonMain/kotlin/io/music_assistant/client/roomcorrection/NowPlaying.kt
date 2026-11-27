package io.music_assistant.client.roomcorrection

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.imageloader.rememberArtworkRequest
import io.music_assistant.client.ui.compose.common.icons.AlbumIcon
import io.music_assistant.client.ui.compose.common.icons.PauseIcon
import io.music_assistant.client.ui.compose.common.icons.PlayIcon
import io.music_assistant.client.ui.compose.common.painters.rememberPlaceholderPainter
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_pause
import musicassistantclient.composeapp.generated.resources.action_play
import musicassistantclient.composeapp.generated.resources.room_correction_choose_music
import musicassistantclient.composeapp.generated.resources.room_correction_nothing_playing
import musicassistantclient.composeapp.generated.resources.room_correction_playing_on
import org.jetbrains.compose.resources.stringResource

/** The music the player plays, with its artwork as a button that plays or pauses it, and a picker for other music. */
@Composable
internal fun NowPlaying(player: Player?, playerName: String, onPlayOrPause: () -> Unit, onPick: (String) -> Unit) {
    val playing = player?.isPlaying == true
    val media = player?.currentMedia
    var choosingMusic by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val playLabel = stringResource(if (playing) Res.string.action_pause else Res.string.action_play)
        Box(
            Modifier
                .size(ARTWORK_SIZE)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(onClickLabel = playLabel, role = Role.Button, onClick = onPlayOrPause)
                .semantics { contentDescription = playLabel },
            contentAlignment = Alignment.Center,
        ) {
            media?.imageUrl?.let {
                val placeholder = rememberPlaceholderPainter(
                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    icon = AlbumIcon,
                )
                AsyncImage(
                    model = rememberArtworkRequest(it),
                    placeholder = placeholder,
                    fallback = placeholder,
                    error = placeholder,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = ARTWORK_SCRIM)))
            Icon(if (playing) PauseIcon else PlayIcon, contentDescription = null, tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(
                media?.title ?: stringResource(Res.string.room_correction_nothing_playing),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(media?.artist, stringResource(Res.string.room_correction_playing_on, playerName))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OutlinedButton(onClick = { choosingMusic = true }) {
            Text(stringResource(Res.string.room_correction_choose_music), maxLines = 1)
        }
    }
    if (choosingMusic) {
        ChooseMusicSheet(
            onPick = {
                choosingMusic = false
                onPick(it)
            },
            onDismiss = { choosingMusic = false },
        )
    }
}

private val ARTWORK_SIZE = 48.dp
private const val ARTWORK_SCRIM = 0.35f
