package io.music_assistant.client.ui.compose.item

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults.LeadingButton
import androidx.compose.material3.SplitButtonDefaults.TrailingButton
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.play.PlayMode
import io.music_assistant.client.ui.compose.common.LocalPlayMediaSupport
import io.music_assistant.client.ui.compose.common.icons.PlayIcon
import io.music_assistant.client.ui.compose.common.items.ItemAction
import io.music_assistant.client.ui.compose.common.items.resolvePlayButtonActions
import io.music_assistant.client.ui.compose.common.items.toOverflowOption
import io.music_assistant.client.ui.compose.common.items.toPlayMode
import io.music_assistant.client.ui.contentColorByLuminance
import io.music_assistant.client.ui.utils.OverflowMenuButton
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_play
import musicassistantclient.composeapp.generated.resources.action_resume
import musicassistantclient.composeapp.generated.resources.cd_play_now
import musicassistantclient.composeapp.generated.resources.cd_play_options
import musicassistantclient.composeapp.generated.resources.cd_resume_now
import org.jetbrains.compose.resources.stringResource

/**
 * Split play button of an item page. The leading "Play" leaves the queue option to the server,
 * which applies its default; the trailing button lists the other play actions.
 */
@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun ItemPlayButton(
    item: AppMediaItem,
    onPlayClick: (PlayMode) -> Unit,
    tint: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    // Android TV: the detail screen lands initial focus on this button when the page loads; the
    // requester is attached to the leading "play" part of the split button only, and [focused]
    // reports whether that part actually holds focus (so the landing can detect success).
    focusRequester: FocusRequester? = null,
    focused: MutableState<Boolean>? = null,
) {
    if (!item.isPlayable) return

    // Art-derived control tint as the button fill; black/white content per its luminance.
    val onTint = tint.contentColorByLuminance()
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = tint,
        contentColor = onTint,
    )

    val canResume = item.canResume
    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            val description = stringResource(
                if (canResume) Res.string.cd_resume_now else Res.string.cd_play_now,
            )
            LeadingButton(
                modifier = Modifier
                    .then(
                        if (focusRequester != null) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .onFocusChanged { state -> focused?.value = state.isFocused }
                    .semantics { contentDescription = description },
                onClick = { onPlayClick(PlayMode(option = null)) },
                colors = buttonColors,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = PlayIcon, contentDescription = null)
                    Text(
                        modifier = Modifier.padding(start = 8.dp),
                        text = stringResource(
                            if (canResume) Res.string.action_resume else Res.string.action_play,
                        ),
                    )
                }
            }
        },
        trailingButton = {
            PlayOverflow(
                item = item,
                onPlayAction = { action -> action.toPlayMode()?.let(onPlayClick) },
            ) { onClick ->
                TrailingButton(onClick = onClick, colors = buttonColors) {
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = stringResource(Res.string.cd_play_options),
                    )
                }
            }
        },
    )
}

/** Whether starting the item continues saved progress instead of starting over. */
private val AppMediaItem.canResume: Boolean
    get() = when (this) {
        is Audiobook -> fullyPlayed != true && (resumePositionMs ?: 0L) > 0L
        is PodcastEpisode -> fullyPlayed != true && (resumePositionMs ?: 0L) > 0L
        is MediaCollection -> fullyPlayed != true && inProgress == true
        else -> false
    }

@Composable
private fun PlayOverflow(
    item: AppMediaItem,
    onPlayAction: (ItemAction) -> Unit,
    button: @Composable (() -> Unit) -> Unit,
) {
    val actions = resolvePlayButtonActions(item, LocalPlayMediaSupport.current)
    val options = actions.map { action -> action.toOverflowOption(onPlayAction) }
    OverflowMenuButton(
        options = options,
        buttonContent = button,
    )
}
