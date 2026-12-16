package io.music_assistant.client.ui.compose.home.players

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.model.client.Lyrics
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.byId
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.sleepTimerEndMode
import io.music_assistant.client.data.model.client.sleepTimerEndModes
import io.music_assistant.client.data.repository.QueueOverlayRepository
import io.music_assistant.client.ui.compose.common.BookmarkEditDialogs
import io.music_assistant.client.ui.compose.common.BookmarkNameDialog
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.ui.compose.common.bookmarkPosition
import io.music_assistant.client.ui.compose.common.items.AddToPlaylistDialog
import io.music_assistant.client.ui.compose.common.items.ChooseArtistDialog
import io.music_assistant.client.ui.compose.common.items.PlaylistActions
import io.music_assistant.client.ui.compose.home.HomeScreenViewModel
import io.music_assistant.client.ui.compose.home.players.announcement.AnnouncementDialog
import io.music_assistant.client.ui.compose.home.players.share.DeviceAudioShareDialog
import io.music_assistant.client.ui.compose.provider.ProviderViewModel
import io.music_assistant.client.ui.utils.DeviceChrome
import kotlinx.coroutines.flow.Flow
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.add_bookmark
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Renders the one open player dialog, outside the pager.
 *
 * Every dialog on the players screen lives here so that removing or reordering a pager page
 * can never tear down an open dialog. The host resolves [request] against the newest
 * [players] on each composition: when the player or the track the request names is gone, it
 * clears the request instead of leaving a stale id behind that a returning player would
 * revive.
 *
 * [homeScreenViewModel] is passed whole rather than as one callback per action: this is a
 * feature composable for a single screen, and the narrow form needs eleven parameters.
 */
@Composable
fun PlayerDialogHost(
    request: PlayerDialogRequest?,
    players: List<PlayerData>,
    homeScreenViewModel: HomeScreenViewModel,
    dspSettingsViewModel: DspSettingsViewModel,
    providerViewModel: ProviderViewModel,
    playlistActions: PlaylistActions?,
    onNavigateToItem: (AppMediaItem) -> Unit,
    onRequestChange: (PlayerDialogRequest) -> Unit,
    onDismiss: () -> Unit,
    // The user confirmed the keep-screen-on warning; the pager owns the flag.
    onKeepScreenOn: () -> Unit,
) {
    request ?: return
    val player = players.byId(request.playerId)?.takeIf { request.hasAnchor(it) }
        ?: return DismissEffect(request, onDismiss)

    when (request) {
        is PlayerDialogRequest.Dsp -> DspSettingsDialog(
            playerId = request.playerId,
            dspSettingsViewModel = dspSettingsViewModel,
            onDismissRequest = onDismiss,
        )

        is PlayerDialogRequest.SleepTimer -> SleepTimerDialog(
            expiresAtSec = player.player.sleepTimerExpiresAt,
            endMode = player.player.sleepTimerEndMode,
            endModes = if (homeScreenViewModel.sleepTimerModesSupported.collectAsStateWithLifecycle().value) {
                player.sleepTimerEndModes()
            } else {
                emptyList()
            },
            currentItem = player.queueInfo?.currentItem?.track,
            onSelect = { homeScreenViewModel.setSleepTimer(request.playerId, it) },
            onSelectEnd = { homeScreenViewModel.setSleepTimer(request.playerId, it) },
            onClear = { homeScreenViewModel.clearSleepTimer(request.playerId) },
            onDismissRequest = onDismiss,
        )

        is PlayerDialogRequest.Lyrics -> if (pageSplitOrNull(lyricsOpen = true) == null) {
            ResolvedLyrics(player, homeScreenViewModel, request, onDismiss) { content ->
                LyricsSheet(
                    lyrics = content.lyrics,
                    livePositionFlow = content.livePositionFlow,
                    onDismiss = onDismiss,
                    kind = content.kind,
                    loading = content.loading,
                    pinned = request.pinned,
                    onPinnedChange = { onRequestChange(content.pinnedRequest(it)) },
                )
            }
        }

        is PlayerDialogRequest.ChooseArtist -> (player.queueInfo?.currentItem?.track as? Track)?.let {
            ChooseArtistDialog(
                artists = it.artists,
                onSelect = { artist ->
                    onDismiss()
                    onNavigateToItem(artist)
                },
                onDismiss = onDismiss,
            )
        }

        is PlayerDialogRequest.AudioChain -> player.queueInfo?.currentItem?.let { queueTrack ->
            AudioChainDialog(
                queueTrack = queueTrack,
                player = player,
                providerDetails = providerViewModel::getProviderDetails,
                onOpenOrigin = { origin ->
                    onDismiss()
                    onNavigateToItem(origin)
                },
                onDismissRequest = onDismiss,
            )
        }

        is PlayerDialogRequest.PlaybackSpeed -> player.queueInfo?.playbackSpeed?.let { speed ->
            PlaybackSpeedDialog(
                currentSpeed = speed,
                onConfirm = {
                    homeScreenViewModel.playerAction(player, PlayerAction.SetPlaybackSpeed(it))
                },
                onDismissRequest = onDismiss,
            )
        }

        is PlayerDialogRequest.Announcement -> AnnouncementDialog(
            player = player,
            onDismissRequest = onDismiss,
        )

        is PlayerDialogRequest.DeviceAudio -> DeviceAudioShareDialog(
            player = player,
            onDismissRequest = onDismiss,
        )

        is PlayerDialogRequest.KeepScreenOn -> KeepScreenOnDialog(
            onConfirm = onKeepScreenOn,
            onDismissRequest = onDismiss,
        )

        is PlayerDialogRequest.AmbientSound -> player.queueInfo?.let { queueInfo ->
            queueInfo.overlay?.let { overlay ->
                val repository = koinInject<QueueOverlayRepository>()
                AmbientSoundDialog(
                    overlay = overlay,
                    playerName = player.player.nameAndSuffix,
                    loadSounds = repository::soundEffects,
                    onApply = { uri, volume -> repository.apply(queueInfo.id, uri, volume) },
                    onDismissRequest = onDismiss,
                )
            }
        }

        is PlayerDialogRequest.AddToPlaylist -> playlistActions?.let { actions ->
            AddToPlaylistDialog(
                item = request.item,
                playlistActions = actions,
                onDismiss = onDismiss,
            )
        }

        is PlayerDialogRequest.AddBookmark -> BookmarkNameDialog(
            title = stringResource(Res.string.add_bookmark),
            initialName = bookmarkPosition(request.start),
            onSave = { homeScreenViewModel.addBookmark(request, it) },
            onDismiss = onDismiss,
        )

        is PlayerDialogRequest.EditBookmark -> BookmarkEditDialogs(
            renaming = request.bookmark.takeIf { request.edit == BookmarkEdit.RENAME },
            deleting = request.bookmark.takeIf { request.edit == BookmarkEdit.DELETE },
            onRename = homeScreenViewModel::renameBookmark,
            onDelete = homeScreenViewModel::deleteBookmark,
            onDismiss = onDismiss,
        )
    }
}

/** Clears a request whose anchor is gone, once per request. */
@Composable
private fun DismissEffect(request: PlayerDialogRequest, onDismiss: () -> Unit) {
    LaunchedEffect(request) { onDismiss() }
}

/** Lyrics on the page beside the player, for windows with a [DeviceChrome.pageSplit]. */
@Composable
fun LyricsPage(
    request: PlayerDialogRequest.Lyrics,
    players: List<PlayerData>,
    homeScreenViewModel: HomeScreenViewModel,
    onRequestChange: (PlayerDialogRequest) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val player = players.byId(request.playerId) ?: return
    ResolvedLyrics(player, homeScreenViewModel, request, onDismiss) { content ->
        LyricsPanel(
            lyrics = content.lyrics,
            livePositionFlow = content.livePositionFlow,
            onDismiss = onDismiss,
            kind = content.kind,
            modifier = modifier,
            closeIcon = Icons.Default.Close,
            loading = content.loading,
            pinned = request.pinned,
            onPinnedChange = { onRequestChange(content.pinnedRequest(it)) },
        )
    }
}

/** What [ResolvedLyrics] gives its content; [lyrics] is null only for a pinned request. */
private class ResolvedLyricsContent(
    val lyrics: Lyrics?,
    val loading: Boolean,
    val livePositionFlow: Flow<Double>?,
    val kind: LyricsSheetKind,
    private val request: PlayerDialogRequest.Lyrics,
    private val currentItemId: String?,
) {
    /**
     * [request] re-anchored on the current item, so unpinning keeps the sheet on this track. With no
     * current item the old anchor stays, and the host closes the unpinned request.
     */
    fun pinnedRequest(pinned: Boolean) =
        request.copy(itemId = currentItemId ?: request.itemId, pinned = pinned)
}

@Composable
private fun ResolvedLyrics(
    player: PlayerData,
    homeScreenViewModel: HomeScreenViewModel,
    request: PlayerDialogRequest.Lyrics,
    onDismiss: () -> Unit,
    content: @Composable (ResolvedLyricsContent) -> Unit,
) {
    val item = player.queueInfo?.currentItem?.track
    val state = when (item) {
        is Track -> key(item.provider, item.itemId, item.lyrics) {
            remember { homeScreenViewModel.trackLyrics(item) }
                .collectAsStateWithLifecycle().value
        }

        is PodcastEpisode -> remember(item.provider, item.itemId) { homeScreenViewModel.transcript(item) }
            .collectAsStateWithLifecycle().value

        else -> null
    }
    // A pinned sheet stays open over an item without lyrics, because the next item can have them.
    val lyrics = state?.dataOrNull
    if (lyrics == null && !request.pinned) return DismissEffect(request, onDismiss)
    val queueId = player.queueId
    val livePositionFlow = remember(queueId) {
        queueId?.let { homeScreenViewModel.observePosition(it) }
    }
    content(
        ResolvedLyricsContent(
            lyrics = lyrics,
            loading = state is DataState.Loading,
            livePositionFlow = livePositionFlow,
            kind = if (item is PodcastEpisode) LyricsSheetKind.TRANSCRIPT else LyricsSheetKind.LYRICS,
            request = request,
            currentItemId = item?.itemId,
        ),
    )
}
