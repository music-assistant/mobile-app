// Compose layout values (sizes, alphas, animation durations) are visual design tokens.
@file:Suppress("MagicNumber")

package io.music_assistant.client.ui.compose.home.players

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Input
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import io.music_assistant.client.data.announcement.AnnouncementRepository
import io.music_assistant.client.data.hasFavoritableStreamTrack
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerDataFixtures
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueue
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import io.music_assistant.client.data.model.client.PlayerSource
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.bookmarkTarget
import io.music_assistant.client.data.model.client.chapterSeekSeconds
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.waveformKey
import io.music_assistant.client.data.play.PlayMode
import io.music_assistant.client.data.play.linkId
import io.music_assistant.client.data.repository.QueueOverlayRepository
import io.music_assistant.client.data.share.DeviceAudioRouter
import io.music_assistant.client.settings.TimelineEndLabel
import io.music_assistant.client.ui.alphaOn
import io.music_assistant.client.ui.compose.common.CenteredThreeSlotRow
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.LocalGrantedScopes
import io.music_assistant.client.ui.compose.common.PlayerColors
import io.music_assistant.client.ui.compose.common.TvFocusFlow
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.ui.compose.common.action.QueueAction
import io.music_assistant.client.ui.compose.common.bufferIndicatorMenuOption
import io.music_assistant.client.ui.compose.common.copyPlayLinkMenuOption
import io.music_assistant.client.ui.compose.common.dynamicColorsMenuOption
import io.music_assistant.client.ui.compose.common.icons.VolumeIcon
import io.music_assistant.client.ui.compose.common.icons.VolumeMutedIcon
import io.music_assistant.client.ui.compose.common.ignoreDragsFromBottomGestureZone
import io.music_assistant.client.ui.compose.common.items.navigationOptions
import io.music_assistant.client.ui.compose.common.items.rememberShareLinkLauncher
import io.music_assistant.client.ui.compose.common.items.shareLinkMenuOption
import io.music_assistant.client.ui.compose.common.rememberAnimatedPlayerColors
import io.music_assistant.client.ui.compose.common.rememberDynamicColorsEnabled
import io.music_assistant.client.ui.compose.common.rememberExtractedColorsSource
import io.music_assistant.client.ui.compose.common.rememberTvFocusFlow
import io.music_assistant.client.ui.compose.common.tvFocus
import io.music_assistant.client.ui.compose.common.viewmodel.ActionsViewModel
import io.music_assistant.client.ui.compose.common.waveformMenuOption
import io.music_assistant.client.ui.compose.home.CollapsibleQueue
import io.music_assistant.client.ui.compose.home.HomeScreenViewModel
import io.music_assistant.client.ui.compose.home.HorizontalPagerIndicator
import io.music_assistant.client.ui.compose.home.OnQueueViewport
import io.music_assistant.client.ui.compose.home.Queue
import io.music_assistant.client.ui.compose.home.QueueBookmarks
import io.music_assistant.client.ui.compose.home.players.share.DeviceAudioIcon
import io.music_assistant.client.ui.compose.home.players.share.SharedDeviceInfo
import io.music_assistant.client.ui.compose.home.players.share.StopDeviceAudioIcon
import io.music_assistant.client.ui.compose.home.players.share.rememberDeviceAudioShareUi
import io.music_assistant.client.ui.compose.provider.ProviderViewModel
import io.music_assistant.client.ui.compose.roomcorrection.roomCorrectionMenuEntry
import io.music_assistant.client.ui.inactive
import io.music_assistant.client.ui.utils.DisplayString
import io.music_assistant.client.ui.utils.FoldRegion
import io.music_assistant.client.ui.utils.KeepScreenOn
import io.music_assistant.client.ui.utils.LocalDeviceChrome
import io.music_assistant.client.ui.utils.OverflowMenu
import io.music_assistant.client.ui.utils.OverflowMenuButton
import io.music_assistant.client.ui.utils.OverflowMenuDivider
import io.music_assistant.client.ui.utils.OverflowMenuEntry
import io.music_assistant.client.ui.utils.OverflowMenuOption
import io.music_assistant.client.ui.utils.ToastState
import io.music_assistant.client.ui.utils.WindowClass
import io.music_assistant.client.ui.utils.isTelevisionDevice
import io.music_assistant.client.utils.conditional
import io.music_assistant.sendspin.api.PlayerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_add_to_playlist
import musicassistantclient.composeapp.generated.resources.add_bookmark
import musicassistantclient.composeapp.generated.resources.ai_radio_dj
import musicassistantclient.composeapp.generated.resources.ai_radio_dj_off
import musicassistantclient.composeapp.generated.resources.ambient_sound_menu_subtitle
import musicassistantclient.composeapp.generated.resources.ambient_sound_title
import musicassistantclient.composeapp.generated.resources.announcement_title
import musicassistantclient.composeapp.generated.resources.bound_player_joined_to
import musicassistantclient.composeapp.generated.resources.bound_player_part_of_group
import musicassistantclient.composeapp.generated.resources.bound_player_playing_with
import musicassistantclient.composeapp.generated.resources.bound_player_playing_with_group
import musicassistantclient.composeapp.generated.resources.cd_more
import musicassistantclient.composeapp.generated.resources.cd_mute
import musicassistantclient.composeapp.generated.resources.cd_unmute
import musicassistantclient.composeapp.generated.resources.device_audio_blocked_local_playing
import musicassistantclient.composeapp.generated.resources.device_audio_play_here
import musicassistantclient.composeapp.generated.resources.device_audio_stop
import musicassistantclient.composeapp.generated.resources.player_power_off
import musicassistantclient.composeapp.generated.resources.player_power_on
import musicassistantclient.composeapp.generated.resources.players_dsp_settings
import musicassistantclient.composeapp.generated.resources.players_loading
import musicassistantclient.composeapp.generated.resources.players_none_available
import musicassistantclient.composeapp.generated.resources.players_select_source
import musicassistantclient.composeapp.generated.resources.queue_clear
import musicassistantclient.composeapp.generated.resources.queue_label
import musicassistantclient.composeapp.generated.resources.queue_no_other_players
import musicassistantclient.composeapp.generated.resources.queue_transfer
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.math.roundToInt

/**
 * On a foldable each pane takes a page instead of a share of the width, with the player under the
 * right thumb. Partially folded the pages meet at the fold; fully open the player takes the extra
 * width. Null when the window is not a book-style foldable.
 *
 * The platform measures the hinge from the left edge of the window. [pagerStart] is the left edge
 * of the pager in the window. The result starts at the left edge of a page.
 */
@Composable
internal fun pageSplitOrNull(lyricsOpen: Boolean, pagerStart: Dp = 0.dp): FoldRegion? {
    val wide = WindowClass.isWide()
    val deviceChrome = LocalDeviceChrome.current
    val hinge = deviceChrome.pageSplit?.takeIf { wide } ?: return null
    // Lyrics need room, so they split at the hinge: each page is then a physical half of the phone.
    val split = deviceChrome.foldRegion ?: hinge.takeIf { lyricsOpen }
        ?: return FoldRegion(start = OPEN_QUEUE_PAGE_WIDTH, end = OPEN_QUEUE_PAGE_WIDTH)
    return FoldRegion(
        start = (split.start - pagerStart).coerceAtLeast(0.dp),
        end = (split.end - pagerStart).coerceAtLeast(0.dp),
    )
}

// Width split between the player pane and the side queue pane when both are shown.
private const val PLAYER_PANE_WEIGHT = 2f
private const val QUEUE_PANE_WEIGHT = 1f

// Width of the queue page on a fully open foldable, measured from the left edge of the page.
private val OPEN_QUEUE_PAGE_WIDTH = 300.dp

@Composable
fun PlayersPager(
    playerPagerState: PagerState,
    state: HomeScreenViewModel.PlayersState,
    homeScreenViewModel: HomeScreenViewModel,
    actionsViewModel: ActionsViewModel,
    dspSettingsViewModel: DspSettingsViewModel,
    providerViewModel: ProviderViewModel,
    queueDjViewModel: QueueDjViewModel,
    expanded: Boolean,
    onClose: () -> Unit,
    contentPadding: PaddingValues,
    toastState: ToastState,
    navigateToItem: (AppMediaItem) -> Unit,
    isQueueExpanded: Boolean,
    onExpandQueue: (Boolean) -> Unit,
    onSelectPlayer: () -> Unit,
    onGroupPlayer: (String) -> Unit,
    onOpenRoomCorrection: (playerId: String, playerName: String) -> Unit,
    // Android TV: an external caller (e.g. "DOWN from the sidebar reaches the player") attaches its
    // own requester here; the current page hands it to its own first real control.
    entryFocusRequester: FocusRequester? = null,
) {
    LaunchedEffect(actionsViewModel, toastState) {
        actionsViewModel.toasts.collect { toastState.showToast(it) }
    }
    if (state is HomeScreenViewModel.PlayersState.Data && state.playerData.isNotEmpty()) {
        val moveToPlayer: (String) -> Unit = { id: String ->
            state.playerData.find { it.player.id == id }
                ?.let { homeScreenViewModel.selectPlayer(it.player) }
        }

        val colorsSource = rememberExtractedColorsSource()
        val dynamicColorsEnabled = rememberDynamicColorsEnabled()
        // Server-synced audiobook_chapter_progress preference; gates the
        // chapter-relative timeline in FullPlayerItem.
        val chapterProgressEnabled by homeScreenViewModel.chapterProgressEnabled
            .collectAsStateWithLifecycle()
        val streamFavoriteSupported by actionsViewModel.streamFavoriteSupported
            .collectAsStateWithLifecycle()
        // Sleep timers are a server-side feature from schema 35 on; below that the
        // menu entry and the badge stay hidden entirely.
        val sleepTimerSupported by homeScreenViewModel.sleepTimerSupported
            .collectAsStateWithLifecycle()
        val repeatLocksAutoplay by homeScreenViewModel.repeatLocksAutoplay
            .collectAsStateWithLifecycle()
        val showWaveform by homeScreenViewModel.showWaveform.collectAsStateWithLifecycle()
        val timelineEndLabel by homeScreenViewModel.timelineEndLabel.collectAsStateWithLifecycle()
        val waveformSupported by homeScreenViewModel.waveformSupported.collectAsStateWithLifecycle()
        val announcementAvailability by koinInject<AnnouncementRepository>().availability
            .collectAsStateWithLifecycle()
        // Null while the AI Radio DJ gate is closed, which hides the menu row.
        val queueDjState by queueDjViewModel.state.collectAsStateWithLifecycle()
        val overlayAvailable by koinInject<QueueOverlayRepository>().available
            .collectAsStateWithLifecycle()
        val roomCorrectionSupported by homeScreenViewModel.roomCorrectionSupported.collectAsStateWithLifecycle()
        val swipeHintShown by homeScreenViewModel.playerSwipeHintShown
            .collectAsStateWithLifecycle()
        // Write actions the user's role cannot run stay hidden.
        val grantedScopes = LocalGrantedScopes.current
        val deviceAudioRouter = koinInject<DeviceAudioRouter>()
        val deviceAudio = rememberDeviceAudioShareUi(state.playerData, deviceAudioRouter)

        val playerAction1 =
            { data: PlayerData, action: PlayerAction ->
                homeScreenViewModel.playerAction(
                    data,
                    action,
                )
            }
        // Lyrics go beside the player only where the layout has pages; otherwise in a sheet.
        val lyricsOnPage = pageSplitOrNull(lyricsOpen = true) != null
        // Extract playerData list to ensure proper recomposition
        val playerDataList = state.playerData
        // Every player dialog lives outside the pager, so removing or reordering a page cannot
        // tear down an open dialog while UIKit is cancelling its hover recognizers. The host
        // resolves the request against the newest player data and clears it once the player or
        // the track it names is gone.
        var dialogRequest by remember { mutableStateOf<PlayerDialogRequest?>(null) }
        // Keeps the screen on with the expanded player. One flag for the pager, so a swipe to
        // another player keeps it. The collapse resets it, and the `expanded` guard below drops
        // the lock in the same frame, so the lock can never outlive the expanded player.
        var keepScreenOn by remember { mutableStateOf(false) }
        // Only the expanded player has the lyrics button. Lyrics beside the player close with it, so a
        // later fold or rotation cannot show them in a sheet over the collapsed player.
        LaunchedEffect(expanded) {
            if (!expanded) {
                keepScreenOn = false
                if (dialogRequest is PlayerDialogRequest.Lyrics) dialogRequest = null
            }
        }
        KeepScreenOn(enabled = expanded && keepScreenOn)
        PlayerDialogHost(
            request = dialogRequest,
            players = playerDataList,
            homeScreenViewModel = homeScreenViewModel,
            dspSettingsViewModel = dspSettingsViewModel,
            providerViewModel = providerViewModel,
            playlistActions = actionsViewModel,
            onKeepScreenOn = { keepScreenOn = true },
            onNavigateToItem = {
                navigateToItem(it)
                onClose()
            },
            onRequestChange = { dialogRequest = it },
            onDismiss = { dialogRequest = null },
        )

        val playerColors = playerDataList.associateWith {
            val media = it.player.currentMedia
            rememberAnimatedPlayerColors(
                imageUrl = media?.imageUrl,
                fallback = MaterialTheme.colorScheme.primaryContainer,
                source = colorsSource,
                enabled = dynamicColorsEnabled,
            )
        }
        val isWideScreen = WindowClass.isWide()
        val deviceChrome = LocalDeviceChrome.current
        val density = LocalDensity.current
        // The left edge of the pager in the window, for the page split. The pager stays in place while
        // its pages scroll, so a swipe between players does not change it. Measured only where the
        // window has a page split.
        var pagerStart by remember { mutableStateOf(0.dp) }
        val modifier = if (!expanded) {
            Modifier
        } else {
            Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top),
            )
        }.conditional(deviceChrome.pageSplit != null) {
            onGloballyPositioned { pagerStart = with(density) { it.positionInWindow().x.toDp() } }
        }
        val showsPagerIndicator = playerDataList.size > 1
        Column(modifier = modifier) {
            if (showsPagerIndicator) {
                // Over the player's own page, not over the queue beside it.
                val split = pageSplitOrNull(
                    lyricsOpen = dialogRequest is PlayerDialogRequest.Lyrics,
                    pagerStart = pagerStart,
                ).takeIf { expanded }
                HorizontalPagerIndicator(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .padding(
                            start = split?.end ?: 0.dp,
                            end = if (expanded) deviceChrome.verticalBarArea?.trailingInset ?: 0.dp else 0.dp,
                        ),
                    pagerState = playerPagerState,
                )
            }

            HorizontalPager(
                modifier = Modifier
                    .ignoreDragsFromBottomGestureZone()
                    .playerSwipeHint(
                        enabled = expanded && showsPagerIndicator && !swipeHintShown,
                        pagerState = playerPagerState,
                        toastState = toastState,
                        onShown = homeScreenViewModel::onPlayerSwipeHintShown,
                    ),
                state = playerPagerState,
                key = { page -> playerDataList.getOrNull(page)?.player?.id ?: page },
            ) { page ->
                val player = playerDataList.getOrNull(page) ?: return@HorizontalPager
                // Openers are memoized on the ids they capture: PlayerData is not stable, so an
                // un-remembered lambda would be a new instance every pass and the page below
                // would never skip recomposition.
                val playerId = player.playerId
                val currentQueueItem = player.queueInfo?.currentItem
                val currentTrack = currentQueueItem?.track as? Track
                val isCurrentPage = page == playerPagerState.currentPage
                val trackLyrics = currentTrack?.let { track ->
                    // Recreate collection on identity/metadata changes: never retain another track's value.
                    key(track.provider, track.itemId, track.lyrics) {
                        if (expanded && isCurrentPage) {
                            LaunchedEffect(Unit) { homeScreenViewModel.loadTrackLyrics(track) }
                        }
                        remember { homeScreenViewModel.trackLyrics(track) }
                            .collectAsStateWithLifecycle().value.dataOrNull
                    }
                }
                // The transcript of an episode loads once its page is expanded, like the web fullscreen player.
                val transcript = (currentQueueItem?.track as? PodcastEpisode)?.takeIf { expanded }?.let { episode ->
                    LaunchedEffect(episode.provider, episode.itemId) { homeScreenViewModel.loadTranscript(episode) }
                    remember(episode.provider, episode.itemId) { homeScreenViewModel.transcript(episode) }
                        .collectAsStateWithLifecycle().value.dataOrNull
                }
                val lyrics = trackLyrics ?: transcript
                // The waveform of a track loads once its page is expanded and the user turned it on.
                val waveform = player.queueId?.takeIf { expanded && showWaveform }?.let { queueId ->
                    currentQueueItem?.waveformKey?.let { key ->
                        LaunchedEffect(queueId, key) { homeScreenViewModel.loadWaveform(queueId, key) }
                        remember(queueId, key) { homeScreenViewModel.waveform(queueId, key) }
                            .collectAsStateWithLifecycle().value.dataOrNull
                    }
                }
                val trackId = currentTrack?.itemId
                val lyricsItemId = currentQueueItem?.track?.itemId
                val queueItemId = currentQueueItem?.id
                val onDspButton: () -> Unit = remember(playerId) {
                    {
                        dialogRequest = PlayerDialogRequest.Dsp(playerId)
                    }
                }
                val playerName = player.player.nameAndSuffix
                val onRoomCorrectionButton: () -> Unit = remember(playerId, playerName) {
                    {
                        onOpenRoomCorrection(playerId, playerName)
                    }
                }
                val onSleepTimerButton: () -> Unit = remember(playerId) {
                    {
                        dialogRequest = PlayerDialogRequest.SleepTimer(playerId)
                    }
                }
                // Turning on goes through the warning dialog; turning off is immediate.
                val onToggleKeepScreenOn: (Boolean) -> Unit = remember(playerId) {
                    {
                        if (it) {
                            keepScreenOn = false
                        } else {
                            dialogRequest = PlayerDialogRequest.KeepScreenOn(playerId)
                        }
                    }
                }
                val onAnnounceButton: () -> Unit = remember(playerId) {
                    {
                        dialogRequest = PlayerDialogRequest.Announcement(playerId)
                    }
                }
                val onAmbientSoundButton: () -> Unit = remember(playerId) {
                    {
                        dialogRequest = PlayerDialogRequest.AmbientSound(playerId)
                    }
                }
                val deviceAudioOption = when {
                    deviceAudio.sharing -> OverflowMenuOption(
                        title = stringResource(Res.string.device_audio_stop),
                        icon = StopDeviceAudioIcon,
                        onClick = deviceAudioRouter::stop,
                    )

                    deviceAudio.canStartOn(player) -> OverflowMenuOption(
                        title = stringResource(Res.string.device_audio_play_here),
                        // The share restarts the audio link of the device, which would break its playback.
                        subtitle = stringResource(Res.string.device_audio_blocked_local_playing)
                            .takeIf { deviceAudio.blockedByLocalPlayback },
                        icon = DeviceAudioIcon,
                        enabled = !deviceAudio.blockedByLocalPlayback,
                        onClick = { dialogRequest = PlayerDialogRequest.DeviceAudio(playerId) },
                    )

                    else -> null
                }
                val onLyricsClick: () -> Unit = remember(playerId, lyricsItemId) {
                    {
                        lyricsItemId?.let {
                            dialogRequest = if (dialogRequest is PlayerDialogRequest.Lyrics) {
                                null
                            } else {
                                PlayerDialogRequest.Lyrics(playerId, it)
                            }
                        }
                    }
                }
                val onChooseArtist: () -> Unit = remember(playerId, trackId) {
                    {
                        trackId?.let { dialogRequest = PlayerDialogRequest.ChooseArtist(playerId, it) }
                    }
                }
                val onAudioChainClick: () -> Unit = remember(playerId, queueItemId) {
                    {
                        queueItemId?.let {
                            dialogRequest = PlayerDialogRequest.AudioChain(playerId, it)
                        }
                    }
                }
                val onPlaybackSpeedClick: () -> Unit = remember(playerId, queueItemId) {
                    {
                        queueItemId?.let {
                            dialogRequest = PlayerDialogRequest.PlaybackSpeed(playerId, it)
                        }
                    }
                }
                val onAddToPlaylist: (AppMediaItem) -> Unit = remember(playerId) {
                    {
                        dialogRequest = PlayerDialogRequest.AddToPlaylist(playerId, it)
                    }
                }
                // Targets this page's queue, not the selected player: the pager shows every player.
                val queueOrPlayerId = player.queueOrPlayerId
                val onStartEndlessMix: (AppMediaItem) -> Unit = remember(queueOrPlayerId) {
                    {
                        homeScreenViewModel.playOnQueue(
                            queueOrPlayerId,
                            it,
                            PlayMode(QueueOption.REPLACE, endlessMix = true),
                        )
                    }
                }

                // The bookmarks of the copy that plays load while the page is expanded, like the web
                // fullscreen player: a position fits that copy only.
                val bookmarkTarget = (currentQueueItem?.track as? AppMediaItem)?.takeIf { expanded }?.bookmarkTarget()
                val playingBookmarks = bookmarkTarget?.let { target ->
                    remember(target) { homeScreenViewModel.bookmarks(target) }
                        .collectAsStateWithLifecycle(emptyList()).value
                        .filter {
                            it.providerInstance == currentQueueItem.provider && it.itemId == currentQueueItem.streamItemId
                        }
                }.orEmpty()
                val queueBookmarks = currentQueueItem?.id?.takeIf { bookmarkTarget != null }?.let { queueItemId ->
                    QueueBookmarks(
                        bookmarks = playingBookmarks,
                        onClick = {
                            homeScreenViewModel.playerAction(player, PlayerAction.SeekTo(chapterSeekSeconds(it.start)))
                        },
                        onRename = {
                            dialogRequest = PlayerDialogRequest.EditBookmark(playerId, queueItemId, it, BookmarkEdit.RENAME)
                        },
                        onDelete = {
                            dialogRequest = PlayerDialogRequest.EditBookmark(playerId, queueItemId, it, BookmarkEdit.DELETE)
                        },
                    )
                }
                val canAddBookmark by homeScreenViewModel.canAddBookmark.collectAsStateWithLifecycle()
                // A new bookmark takes the copy that streams and the position at the tap.
                val onAddBookmark: (() -> Unit)? = currentQueueItem
                    ?.takeIf { canAddBookmark && bookmarkTarget != null }
                    ?.let { item ->
                        val providerInstance = item.provider
                        val streamItemId = item.streamItemId
                        val positionKey = player.positionKey
                        if (providerInstance == null || streamItemId == null || positionKey == null) return@let null
                        val open: () -> Unit = {
                            homeScreenViewModel.bookmarkStart(positionKey)?.let { start ->
                                dialogRequest = PlayerDialogRequest.AddBookmark(
                                    playerId = playerId,
                                    queueItemId = item.id,
                                    mediaType = item.track.mediaType,
                                    providerInstance = providerInstance,
                                    itemId = streamItemId,
                                    start = start,
                                )
                            }
                        }
                        open
                    }

                val colors by playerColors.getValue(player)

                Box(modifier = Modifier.wrapContentHeight()) {
                    Column(
                        Modifier
                            .background(
                                brush = Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceContainerHigh,
                                        colors.dominant.inactive(),
                                    ),
                                ),
                            ),
                    ) {
                        // Memoized per queue id so the same Flow instance survives
                        // recomposition — otherwise collectAsStateWithLifecycle would
                        // tear down and restart the position collector on every pass.
                        val queueId = player.queueInfo?.id
                        // An external source has a position too, under its own key.
                        val positionKey = player.positionKey
                        val livePositionFlow = remember(positionKey) {
                            positionKey?.let { homeScreenViewModel.observePosition(it) }
                        }
                        // Buffered-ahead seconds — local player only, and only when the user has the
                        // buffer indicator enabled; remote players / disabled → null (no segment).
                        val showBufferViz by homeScreenViewModel.showBufferVisualization
                            .collectAsStateWithLifecycle()
                        val bufferedAheadSecFlow = remember(queueId, player.isLocal, showBufferViz) {
                            if (player.isLocal && showBufferViz) {
                                homeScreenViewModel.observeLocalBufferedSeconds()
                            } else {
                                null
                            }
                        }
                        if (!expanded) {
                            CollapsedPlayerPage(
                                isWideScreen = isWideScreen,
                                belowPagerIndicator = showsPagerIndicator,
                                player = player,
                                colors = colors,
                                sendspinState = state.sendspinState,
                                onSelectPlayer = onSelectPlayer,
                                onGroup = { onGroupPlayer(player.playerId) },
                                playerAction = playerAction1,
                                chapterProgressEnabled = chapterProgressEnabled,
                                livePositionFlow = livePositionFlow,
                                entryFocusRequester = entryFocusRequester.takeIf { isCurrentPage },
                                playsDeviceAudio = deviceAudio.target?.playerId == playerId,
                            )
                        } else {
                            ExpandedPlayerPage(
                                player = player,
                                colors = colors,
                                onSelectPlayer = onSelectPlayer,
                                onGroup = { onGroupPlayer(player.playerId) },
                                onDspButton = onDspButton.takeIf {
                                    !player.player.isGroup && grantedScopes.canConfigurePlayers
                                },
                                onRoomCorrectionButton = onRoomCorrectionButton.takeIf {
                                    roomCorrectionSupported && !player.player.isGroup && grantedScopes.canConfigurePlayers
                                },
                                onSleepTimerButton = onSleepTimerButton.takeIf { sleepTimerSupported },
                                keepScreenOn = keepScreenOn,
                                onToggleKeepScreenOn = onToggleKeepScreenOn,
                                repeatLocksAutoplay = repeatLocksAutoplay,
                                // Voice is never offered for the phone's own player, so it alone can't show the entry.
                                onAnnounceButton = onAnnounceButton.takeIf {
                                    announcementAvailability.text || (announcementAvailability.voice && !player.isLocal)
                                },
                                // Null overlay: the server has no overlay support for this queue.
                                onAmbientSoundButton = onAmbientSoundButton.takeIf {
                                    overlayAvailable && player.queueInfo?.overlay != null
                                },
                                deviceAudioOption = deviceAudioOption,
                                playsDeviceAudio = deviceAudio.target?.playerId == playerId,
                                playerAction = playerAction1,
                                onAddToPlaylist = onAddToPlaylist.takeIf { grantedScopes.canEditLibrary },
                                onAddBookmark = onAddBookmark,
                                queueBookmarks = queueBookmarks,
                                onStartEndlessMix = onStartEndlessMix,
                                onFavoriteChange = actionsViewModel::onFavoriteChange
                                    .takeIf { grantedScopes.canEditLibrary },
                                onFavoriteStreamClick = {
                                    actionsViewModel.onFavoriteStreamClick(it)
                                },
                                canFavoriteStream = grantedScopes.canEditLibrary &&
                                    streamFavoriteSupported && player.hasFavoritableStreamTrack(),
                                onClose = onClose,
                                queueAction = { homeScreenViewModel.queueAction(it) },
                                onQueueViewport = homeScreenViewModel::onQueueViewport,
                                allPlayers = playerDataList,
                                moveToPlayer = moveToPlayer,
                                isWideScreen = isWideScreen,
                                sendspinState = state.sendspinState,
                                isQueueExpanded = isQueueExpanded,
                                onExpandQueue = onExpandQueue,
                                contentPadding = contentPadding,
                                isCurrentPage = isCurrentPage,
                                navigateToItem = navigateToItem,
                                livePositionFlow = livePositionFlow,
                                bufferedAheadSecFlow = bufferedAheadSecFlow,
                                lyricsAvailable = isCurrentPage && lyrics != null,
                                onLyricsClick = onLyricsClick,
                                pagerStart = pagerStart,
                                leftPageOverride = (dialogRequest as? PlayerDialogRequest.Lyrics)
                                    ?.takeIf { it.playerId == playerId && lyricsOnPage }
                                    ?.let { request ->
                                        {
                                            pageModifier ->
                                            LyricsPage(
                                                request = request,
                                                players = playerDataList,
                                                homeScreenViewModel = homeScreenViewModel,
                                                onRequestChange = { dialogRequest = it },
                                                onDismiss = { dialogRequest = null },
                                                modifier = pageModifier,
                                            )
                                        }
                                    },
                                onAudioChainClick = onAudioChainClick,
                                onPlaybackSpeedClick = onPlaybackSpeedClick,
                                onChooseArtist = onChooseArtist,
                                chapterProgressEnabled = chapterProgressEnabled,
                                onChapterProgressChange = homeScreenViewModel::setChapterProgress,
                                timelineEndLabel = timelineEndLabel,
                                onTimelineEndLabelChange = homeScreenViewModel::setTimelineEndLabel,
                                waveform = waveform,
                                waveformToggleAvailable = waveformSupported && currentTrack != null,
                                queueDjMenu = player.queueId?.let { queueDjState?.menuFor(it) },
                                onQueueDjSelected = queueDjViewModel::select,
                                showToast = { toastState.showToast(it) },
                            )
                        }
                    }
                    player.parentBind?.let {
                        BoundPlayerInfo(
                            modifier = Modifier.matchParentSize(),
                            playerName = player.player.name,
                            parent = it,
                            moveToPlayer = moveToPlayer,
                        )
                    }
                    // The device does not play while its audio is shared.
                    if (player.isLocal && deviceAudio.sharing) {
                        SharedDeviceInfo(
                            modifier = Modifier.matchParentSize(),
                            targetName = deviceAudio.target?.player?.name,
                            onOpenTarget = { deviceAudio.target?.let { moveToPlayer(it.playerId) } },
                        )
                    }
                }
            }
        }
    } else {
        Box(Modifier.fillMaxWidth().height(84.dp)) {
            val text = stringResource(
                when (state) {
                    is HomeScreenViewModel.PlayersState.Loading -> Res.string.players_loading
                    else -> Res.string.players_none_available
                },
            )

            Text(
                modifier = Modifier.align(Alignment.Center),
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BoundPlayerInfo(
    modifier: Modifier,
    playerName: String,
    parent: PlayerData.ParentBind,
    moveToPlayer: (String) -> Unit,
) {
    val template = when {
        parent.isPlaying && parent.isGroup -> Res.string.bound_player_playing_with_group
        parent.isPlaying -> Res.string.bound_player_playing_with
        parent.isGroup -> Res.string.bound_player_part_of_group
        else -> Res.string.bound_player_joined_to
    }
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f))
            .clickable { moveToPlayer(parent.id) },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(template, playerName, parent.name),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun ExpandedPlayerPage(
    player: PlayerData,
    colors: PlayerColors,
    onSelectPlayer: () -> Unit,
    onGroup: () -> Unit,
    onDspButton: (() -> Unit)?,
    onRoomCorrectionButton: (() -> Unit)? = null,
    onSleepTimerButton: (() -> Unit)?,
    keepScreenOn: Boolean = false,
    onToggleKeepScreenOn: (current: Boolean) -> Unit = {},
    repeatLocksAutoplay: Boolean,
    onAnnounceButton: (() -> Unit)?,
    onAmbientSoundButton: (() -> Unit)?,
    // Starts or stops the share of the device audio; null where neither applies.
    deviceAudioOption: OverflowMenuOption? = null,
    playsDeviceAudio: Boolean = false,
    playerAction: (PlayerData, PlayerAction) -> Unit,
    onAddToPlaylist: ((AppMediaItem) -> Unit)? = null,
    // Null hides "Add bookmark": the item has no bookmarks or the user cannot add one.
    onAddBookmark: (() -> Unit)? = null,
    queueBookmarks: QueueBookmarks? = null,
    onStartEndlessMix: ((AppMediaItem) -> Unit)? = null,
    // Null hides the heart: the user cannot edit the library.
    onFavoriteChange: ((AppMediaItem, Boolean?) -> Unit)?,
    onFavoriteStreamClick: (PlayerData) -> Unit = {},
    canFavoriteStream: Boolean = false,
    onClose: () -> Unit,
    queueAction: (QueueAction) -> Unit,
    onQueueViewport: OnQueueViewport = { _, _ -> },
    allPlayers: List<PlayerData>,
    moveToPlayer: (String) -> Unit,
    isWideScreen: Boolean,
    sendspinState: PlayerState?,
    isQueueExpanded: Boolean,
    onExpandQueue: (Boolean) -> Unit,
    contentPadding: PaddingValues,
    isCurrentPage: Boolean,
    navigateToItem: (AppMediaItem) -> Unit = {},
    onChooseArtist: () -> Unit = {},
    livePositionFlow: Flow<Double>?,
    bufferedAheadSecFlow: Flow<Double>? = null,
    lyricsAvailable: Boolean = false,
    onLyricsClick: () -> Unit = {},
    onAudioChainClick: () -> Unit = {},
    onPlaybackSpeedClick: () -> Unit = {},
    chapterProgressEnabled: Boolean = true,
    onChapterProgressChange: (Boolean) -> Unit = {},
    timelineEndLabel: TimelineEndLabel = TimelineEndLabel.DURATION,
    onTimelineEndLabelChange: (TimelineEndLabel) -> Unit = {},
    waveform: List<Float>? = null,
    // Whether the overflow menu offers the waveform toggle: a track on a server with waveforms.
    waveformToggleAvailable: Boolean = false,
    queueDjMenu: QueueDjMenu? = null,
    onQueueDjSelected: (queueId: String, hostId: String?) -> Unit = { _, _ -> },
    // The left edge of the pager in the window. See [pageSplitOrNull].
    pagerStart: Dp = 0.dp,
    leftPageOverride: (@Composable (Modifier) -> Unit)? = null,
    showToast: (DisplayString) -> Unit,
) {
    // The queue sits beside the player whenever the window is wide (see
    // [WindowClass.isWide]); otherwise it collapses underneath it. The two panes
    // then split the width 2:1, so the layout degrades smoothly from a large
    // tablet down to a phone in landscape.
    val showSideQueue = WindowClass.isWide()
    val pageSplit = pageSplitOrNull(lyricsOpen = leftPageOverride != null, pagerStart = pagerStart)
    // Navigating away from the player collapses it, so the target screen is visible.
    val navigateAndClose: (AppMediaItem) -> Unit = remember(navigateToItem, onClose) {
        {
            navigateToItem(it)
            onClose()
        }
    }
    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    // Minimum gesture speed (px/s) to count as a fling rather than a slow drag.
    val minFlingVelocityPx = with(LocalDensity.current) { 1000.dp.toPx() }
    // TV: expanding the FloatingBar replaces the collapsed (focused) Surface with this layout,
    // which grants no focus on its own — the remote would go dead. Land initial focus on the
    // main play/pause control so transport is immediately reachable, re-requesting whenever this
    // player becomes the current pager page.
    val playerTvFocusFlow = rememberTvFocusFlow()
    // With the queue open the full control cluster (FullPlayerItem) is hidden and replaced by
    // CompactPlayerItem, whose transport row renders against its own flow so the "play" target
    // always exists in the current layout. Without this the initial focus request no-ops and the
    // remote goes dead.
    val compactTvFocusFlow = rememberTvFocusFlow()
    // The switcher header (collapse / player pill / group icon / overflow) sits above both the
    // full control cluster (queue collapsed) and the compact row (queue expanded), so its D-pad
    // chain must live in whichever flow owns the visible transport below it. DOWN lands on the
    // seek slider in the full layout and on the play/pause button in the compact layout; UP from
    // the transport (slider -> pill, or compact play -> pill) returns to the switcher.
    val headerTvFocusFlow = if (isQueueExpanded) compactTvFocusFlow else playerTvFocusFlow
    val sliderFocusable = player.hasSeekableTimeline
    val headerGroupShown = onGroup != null && player.offersGrouping
    // The main control below the header. The compact row names its power button "powerOn". Null while
    // play is disabled, so DOWN falls back to the geometric search instead of a dead link.
    val mainTarget = when {
        player.player.isPoweredOff -> if (isQueueExpanded) "powerOn" else "play"
        player.mainTransport().enabled -> "play"
        else -> null
    }
    val headerFocusLinks = remember(isQueueExpanded, sliderFocusable, headerGroupShown, mainTarget) {
        val downTarget = if (isQueueExpanded || !sliderFocusable) mainTarget else "slider"
        mapOf(
            // left/right self-links on the two ends: this header sits inside a HorizontalPager
            // page, so an unset edge would fall back to geometric search and can land on the
            // next/previous player's page instead of staying put.
            "collapse" to TvFocusFlow.Links(left = "collapse", right = "playerSelect", down = downTarget),
            "playerSelect" to TvFocusFlow.Links(
                left = "collapse",
                right = if (headerGroupShown) "group" else "more",
                down = downTarget,
            ),
            "group" to TvFocusFlow.Links(left = "playerSelect", right = "more", down = downTarget),
            "more" to TvFocusFlow.Links(left = if (headerGroupShown) "group" else "playerSelect", right = "more", down = downTarget),
        )
    }
    val isTv = isTelevisionDevice()
    val currentMainTarget by rememberUpdatedState(mainTarget)
    LaunchedEffect(isCurrentPage, isQueueExpanded) {
        if (isTv && isCurrentPage) {
            val flow = if (isQueueExpanded) compactTvFocusFlow else playerTvFocusFlow
            // The visible control cluster swaps with the queue toggle, so the previous layout's
            // "play" node is gone. On a cold start the window may also not hold focus when this
            // first runs, and a single requestFocus can no-op and leave the remote dead. Retry
            // until focus actually lands on the play/pause control.
            flow.focusedTarget = null
            var attempts = 0
            while (attempts++ < 30 && flow.focusedTarget == null) {
                flow.requestFocus(currentMainTarget ?: "play")
                delay(100)
            }
            // Nothing to play leaves the button disabled, so land on the header instead.
            if (flow.focusedTarget == null) flow.requestFocus("collapse")
        }
    }
    // Stable handlers, because they key the gesture detectors below.
    val closeQueue = remember(onExpandQueue) { { onExpandQueue(false) } }
    val openQueue: (() -> Unit)? = remember(onExpandQueue, showSideQueue) {
        if (showSideQueue) null else fun() { onExpandQueue(true) }
    }
    val queueCollapseNestedScroll = remember(closeQueue, minFlingVelocityPx) {
        object : NestedScrollConnection {
            // Whether the queue list moved in the running gesture. A fling that rolls the list
            // to its top keeps velocity, and that gesture belongs to the scroll, not to the close.
            private var listScrolled = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f) listScrolled = true
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                // The list ends every drag with a fling, so this is the end of the gesture.
                // available.y is the downward velocity the list could not use. The queue closes
                // only when the list could not scroll at all: it was at the top, or too short.
                // The fling scroll also passes onPostScroll, so the flag covers it. The consumed
                // velocity does not tell: a fling on a list at its top still reports some.
                val scrolled = listScrolled
                listScrolled = false
                if (!scrolled && available.y > minFlingVelocityPx) closeQueue()
                return Velocity.Zero
            }
        }
    }
    // Inside the page, so that the page background still runs under the vertical bar.
    Box(modifier = Modifier.padding(end = LocalDeviceChrome.current.verticalBarArea?.trailingInset ?: 0.dp)) {
        if (pageSplit != null) {
            val pageModifier = Modifier.width(pageSplit.start).fillMaxHeight()
            when {
                leftPageOverride != null -> leftPageOverride(pageModifier)

                player.queue is DataState.Data -> Column(modifier = pageModifier) {
                    Text(
                        modifier = Modifier.padding(start = 20.dp, top = 40.dp, bottom = 16.dp),
                        text = stringResource(Res.string.queue_label),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Queue(
                        modifier = Modifier.weight(1f),
                        queue = player.queue,
                        onGoToLibrary = onClose,
                        isQueueExpanded = true,
                        isCurrentPage = isCurrentPage,
                        contentPadding = contentPadding,
                        queueAction = queueAction,
                        onViewport = onQueueViewport,
                        onAddToPlaylist = onAddToPlaylist,
                        livePositionFlow = livePositionFlow,
                        repeatLocksAutoplay = repeatLocksAutoplay,
                        onOpenItem = navigateAndClose,
                        bookmarks = queueBookmarks,
                        onChapterClick = { chapter ->
                            playerAction(player, PlayerAction.SeekTo(chapterSeekSeconds(chapter.start)))
                        },
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .padding(vertical = 4.dp)
                .padding(start = pageSplit?.end ?: 0.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CenteredThreeSlotRow(
                modifier = Modifier.fillMaxWidth(),
                start = {
                    IconButton(
                        modifier = Modifier.tvFocus(headerTvFocusFlow, headerFocusLinks, "collapse"),
                        onClick = onClose,
                    ) {
                        Icon(
                            Icons.Default.ExpandMore,
                            "Collapse",
                            modifier = Modifier.size(32.dp),
                        )
                    }
                },
                center = {
                    PlayerSelectionButton(
                        player = player,
                        controlTint = colors.controlTint,
                        sendSpinState = sendspinState,
                        onSelectPlayer = onSelectPlayer,
                        onGroup = onGroup,
                        tvFocusFlow = headerTvFocusFlow,
                        tvFocusLinks = headerFocusLinks,
                    )
                },
                end = {
                    PlayerOverflowMenu(
                        currentPlayer = player,
                        allPlayers = allPlayers,
                        playerAction = { playerAction(player, it) },
                        queueAction = queueAction,
                        navigateToItem = navigateAndClose,
                        onPlayerSelected = { moveToPlayer(it) },
                        onOpenDsp = onDspButton,
                        onOpenRoomCorrection = onRoomCorrectionButton,
                        onAnnounce = onAnnounceButton,
                        onAmbientSound = onAmbientSoundButton,
                        deviceAudioOption = deviceAudioOption,
                        // The device audio share owns the source of its target.
                        sourceChoices = player.player.sourceChoices
                            .takeUnless { player.isLocal || playsDeviceAudio }
                            .orEmpty(),
                        onAddToPlaylist = onAddToPlaylist,
                        // In the menu only while lyrics or a transcript take the slot.
                        onAddBookmark = onAddBookmark.takeIf { lyricsAvailable },
                        showWaveformToggle = waveformToggleAvailable,
                        queueDjMenu = queueDjMenu,
                        onQueueDjSelected = onQueueDjSelected,
                        tvFocusFlow = headerTvFocusFlow,
                        tvFocusLinks = headerFocusLinks,
                    )
                },
            )

            // Status badges live on their own fixed-height row so appearing/disappearing
            // badges never reflow the player below, and so they never compete with the
            // player name for width.
            PlayerBadgesRow(
                player = player,
                tint = colors.controlTint,
                onSleepTimerClick = onSleepTimerButton,
                repeatLocksAutoplay = repeatLocksAutoplay,
                onToggleAutoplay = { current ->
                    playerAction(player, PlayerAction.ToggleDontStopTheMusic(current = current))
                },
                onToggleCrossfade = { current ->
                    playerAction(player, PlayerAction.ToggleCrossfade(current = current))
                },
                keepScreenOn = keepScreenOn,
                onToggleKeepScreenOn = onToggleKeepScreenOn,
                showToast = showToast,
            )

            AnimatedVisibility(
                visible = isQueueExpanded,
                enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                exit = fadeOut(tween(200)) + shrinkVertically(tween(300)),
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .fillMaxWidth()
                        .wrapContentSize()
                        .clickable { onExpandQueue(false) }
                        .verticalFling(dismissThresholdPx, minFlingVelocityPx, onDown = closeQueue),
                ) {
                    CompactPlayerItem(
                        modifier = Modifier,
                        item = player,
                        artworkIcon = DeviceAudioIcon.takeIf { playsDeviceAudio },
                        colors = colors,
                        playerAction = playerAction,
                        onSelectPlayer = if (isWideScreen && !isQueueExpanded) onSelectPlayer else null,
                        showAdditionalControls = isWideScreen,
                        sendSpinState = sendspinState,
                        tvFocusFlow = compactTvFocusFlow,
                        chapterProgressEnabled = chapterProgressEnabled,
                        livePositionFlow = livePositionFlow,
                    )
                }
            }

            Row {
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .conditional(showSideQueue && pageSplit == null) {
                            weight(PLAYER_PANE_WEIGHT)
                                .widthIn(max = WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND.dp)
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .conditional(
                                condition = !isQueueExpanded,
                                ifTrue = { weight(1f) },
                                ifFalse = { wrapContentHeight() },
                            ),
                    ) {
                        AnimatedVisibility(
                            visible = !isQueueExpanded,
                            enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                            exit = fadeOut(tween(200)) + shrinkVertically(tween(300)),
                        ) {
                                FullPlayerItem(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalFling(
                                            dismissThresholdPx,
                                            minFlingVelocityPx,
                                            onDown = onClose,
                                            onUp = openQueue,
                                        ),
                                item = player,
                                artworkIcon = DeviceAudioIcon.takeIf { playsDeviceAudio },
                                colors = colors,
                                playerAction = playerAction,
                                onFavoriteChange = onFavoriteChange,
                                onFavoriteStreamClick = onFavoriteStreamClick,
                                canFavoriteStream = canFavoriteStream,
                                lyricsAvailable = lyricsAvailable,
                                onLyricsClick = onLyricsClick,
                                onAddBookmark = onAddBookmark,
                                onAudioChainClick = onAudioChainClick,
                                onPlaybackSpeedClick = onPlaybackSpeedClick,
                                onAmbientSoundClick = onAmbientSoundButton,
                                livePositionFlow = livePositionFlow,
                                tvFocusFlow = playerTvFocusFlow,
                                bufferedAheadSecFlow = bufferedAheadSecFlow,
                                chapterProgressEnabled = chapterProgressEnabled,
                                onChapterProgressChange = onChapterProgressChange,
                                timelineEndLabel = timelineEndLabel,
                                onTimelineEndLabelChange = onTimelineEndLabelChange,
                                waveform = waveform,
                                navigateToItem = navigateAndClose,
                                onChooseArtist = onChooseArtist,
                            )
                        }
                    }

                    // Fixed-height shell keeps album art space consistent whether
                    // the volume control is shown for this player.
                    Box(modifier = Modifier.fillMaxWidth().height(36.dp)) {
                        if (player.player.isVolumeSliderAccessible && player.player.currentVolume != null) {
                            var currentVolume by remember(player.player.currentVolume) {
                                mutableStateOf(player.player.currentVolume)
                            }
                            // Android TV: enlarge the thumb while the slider holds D-pad focus so
                            // adjusting volume is visibly armed (Material3 shows no focus change on a
                            // slider, so a focused slider reads as inert).
                            var volumeSliderFocused by remember { mutableStateOf(false) }
                            val controlTint = colors.controlTint
                            val volumeSliderColors = SliderDefaults.colors().copy(
                                thumbColor = controlTint,
                                activeTrackColor = controlTint,
                                inactiveTrackColor = controlTint.inactive(),
                            )
                            val isGroupBound = player.usesGroupVolume
                            val isGroupForGesture by rememberUpdatedState(isGroupBound)
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .alphaOn(player.player.canMute)
                                        .clickable(enabled = player.player.canMute) {
                                            playerAction(
                                                player,
                                                if (!player.usesGroupVolume) {
                                                    PlayerAction.ToggleMute(player.player.currentMuteState)
                                                } else {
                                                    PlayerAction.GroupToggleMute(player.player.currentMuteState)
                                                },
                                            )
                                        },
                                    imageVector = if (player.player.currentMuteState) {
                                        VolumeMutedIcon
                                    } else {
                                        VolumeIcon
                                    },
                                    contentDescription = if (player.player.currentMuteState) {
                                        stringResource(
                                            Res.string.cd_unmute,
                                        )
                                    } else {
                                        stringResource(Res.string.cd_mute)
                                    },
                                    tint = controlTint,
                                )
                                VolumeSliderBox(
                                    modifier = Modifier.weight(1f),
                                    hintColor = controlTint,
                                    hintIconColor = MaterialTheme.colorScheme.background,
                                    volume = { currentVolume },
                                    onStepDown = {
                                        playerAction(
                                            player,
                                            if (isGroupForGesture) {
                                                PlayerAction.GroupVolumeDown
                                            } else {
                                                PlayerAction.VolumeDown
                                            },
                                        )
                                    },
                                    onStepUp = {
                                        playerAction(
                                            player,
                                            if (isGroupForGesture) {
                                                PlayerAction.GroupVolumeUp
                                            } else {
                                                PlayerAction.VolumeUp
                                            },
                                        )
                                    },
                                ) {
                                    Slider(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onFocusChanged { state ->
                                                volumeSliderFocused = state.isFocused
                                            },
                                        value = currentVolume,
                                        valueRange = 0f..100f,
                                        onValueChange = {
                                            currentVolume = it
                                        },
                                        onValueChangeFinished = {
                                            playerAction(
                                                player,
                                                if (!player.usesGroupVolume) {
                                                    PlayerAction.VolumeSet(currentVolume.toDouble())
                                                } else {
                                                    PlayerAction.GroupVolumeSet(currentVolume.toDouble())
                                                },
                                            )
                                        },
                                        thumb = {
                                            SliderDefaults.Thumb(
                                                interactionSource = remember { MutableInteractionSource() },
                                                thumbSize = if (volumeSliderFocused) {
                                                    DpSize(26.dp, 26.dp)
                                                } else {
                                                    DpSize(16.dp, 16.dp)
                                                },
                                                colors = volumeSliderColors,
                                            )
                                        },
                                        track = { sliderState ->
                                            SliderDefaults.Track(
                                                sliderState = sliderState,
                                                colors = volumeSliderColors,
                                                thumbTrackGapSize = 0.dp,
                                                trackInsideCornerSize = 0.dp,
                                                drawStopIndicator = null,
                                                // Square inside corners leave 0 % and 100 % with a square end.
                                                modifier = Modifier.height(4.dp).clip(CircleShape),
                                            )
                                        },
                                    )
                                }
                                VolumeValue(
                                    volume = currentVolume.roundToInt(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = controlTint,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.fillMaxWidth().height(8.dp))

                    if (!showSideQueue) {
                        CollapsibleQueue(
                            onAddToPlaylist = onAddToPlaylist,
                            onStartEndlessMix = onStartEndlessMix,
                            modifier = Modifier
                                .conditional(
                                    condition = isQueueExpanded,
                                    ifTrue = {
                                        weight(1f).nestedScroll(queueCollapseNestedScroll)
                                    },
                                    ifFalse = { wrapContentHeight() },
                                ),
                            queue = player.queue,
                            isQueueExpanded = isQueueExpanded,
                            onQueueExpandedSwitch = { onExpandQueue(!isQueueExpanded) },
                            onGoToLibrary = onClose,
                            queueAction = queueAction,
                            onViewport = onQueueViewport,
                            tint = colors.controlTint,
                            repeatLocksAutoplay = repeatLocksAutoplay,
                            onOpenItem = navigateAndClose,
                            isCurrentPage = isCurrentPage,
                            contentPadding = contentPadding,
                            livePositionFlow = livePositionFlow,
                            bookmarks = queueBookmarks,
                            onChapterClick = { chapter ->
                                playerAction(player, PlayerAction.SeekTo(chapterSeekSeconds(chapter.start)))
                            },
                        )
                    } else {
                        Spacer(
                            modifier = Modifier.fillMaxWidth()
                                .height(contentPadding.calculateBottomPadding()),
                        )
                    }
                }

                if (showSideQueue && pageSplit == null && player.queue is DataState.Data) {
                    Queue(
                        modifier = Modifier.weight(QUEUE_PANE_WEIGHT),
                        queue = player.queue,
                        onGoToLibrary = onClose,
                        isQueueExpanded = true,
                        isCurrentPage = isCurrentPage,
                        contentPadding = contentPadding,
                        queueAction = queueAction,
                        onViewport = onQueueViewport,
                        onAddToPlaylist = onAddToPlaylist,
                        livePositionFlow = livePositionFlow,
                        repeatLocksAutoplay = repeatLocksAutoplay,
                        onOpenItem = navigateAndClose,
                        bookmarks = queueBookmarks,
                        onChapterClick = { chapter ->
                            playerAction(player, PlayerAction.SeekTo(chapterSeekSeconds(chapter.start)))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerOverflowMenu(
    currentPlayer: PlayerData,
    allPlayers: List<PlayerData>,
    playerAction: (PlayerAction) -> Unit,
    queueAction: (QueueAction) -> Unit,
    navigateToItem: (AppMediaItem) -> Unit,
    onPlayerSelected: (String) -> Unit,
    onOpenDsp: (() -> Unit)?,
    onOpenRoomCorrection: (() -> Unit)?,
    onAnnounce: (() -> Unit)?,
    onAmbientSound: (() -> Unit)?,
    deviceAudioOption: OverflowMenuOption? = null,
    // The sources that the user can select; empty hides the entry.
    sourceChoices: List<PlayerSource> = emptyList(),
    onAddToPlaylist: ((AppMediaItem) -> Unit)? = null,
    onAddBookmark: (() -> Unit)? = null,
    showWaveformToggle: Boolean = false,
    queueDjMenu: QueueDjMenu? = null,
    onQueueDjSelected: (queueId: String, hostId: String?) -> Unit = { _, _ -> },
    tvFocusFlow: TvFocusFlow? = null,
    tvFocusLinks: Map<String, TvFocusFlow.Links> = emptyMap(),
) {
    var transferMenuExpanded by remember { mutableStateOf(false) }
    var sourceMenuExpanded by remember { mutableStateOf(false) }
    var queueDjMenuExpanded by remember { mutableStateOf(false) }
    val currentTrack = currentPlayer.queueInfo?.currentItem?.track as? Track

    val queueData = currentPlayer.queue as? DataState.Data
    val queueInfo = queueData?.data?.info
    val queueId = queueInfo?.id
    val queueHasItems = queueData?.data?.items?.isEmpty == false
    val queueOptions = if (queueId != null && queueHasItems) {
        buildList {
            add(
                OverflowMenuOption(
                    title = stringResource(Res.string.queue_transfer),
                    icon = Icons.Default.SwapHoriz,
                    trailingIcon = Icons.AutoMirrored.Default.ArrowRight,
                    onClick = { transferMenuExpanded = true },
                ),
            )
            add(
                OverflowMenuOption(
                    title = stringResource(Res.string.queue_clear),
                    icon = Icons.Default.DeleteSweep,
                    onClick = { queueAction(QueueAction.ClearQueue(queueId)) },
                ),
            )
        }
    } else {
        emptyList()
    }

    if (queueId != null) {
        Box(modifier = Modifier.wrapContentSize(Alignment.TopStart)) {
            OverflowMenu(
                expanded = transferMenuExpanded,
                onClose = { transferMenuExpanded = false },
                options = allPlayers.filter { p -> p.player.id != queueId }.map { playerData ->
                    OverflowMenuOption(
                        title = playerData.player.nameAndSuffix,
                        leadingContent = {
                            Icon(
                                painter = painterResource(playerData.iconRes()),
                                modifier = Modifier.size(24.dp),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            queueAction(
                                QueueAction.Transfer(
                                    queueId,
                                    playerData.player.id,
                                    currentPlayer.player.isPlaying,
                                ),
                            )
                            onPlayerSelected.invoke(playerData.player.id)
                        },
                    )
                }.ifEmpty {
                    listOf(
                        OverflowMenuOption(
                            title = stringResource(Res.string.queue_no_other_players),
                            onClick = { /* No-op */ },
                        ),
                    )
                },
            )
        }
    }

    // AI Radio DJ: needs a queue but not its items, since a DJ can wait for the queue to fill.
    val queueDjOptions = queueId?.let { id ->
        queueDjMenu?.let { menu ->
            Box(modifier = Modifier.wrapContentSize(Alignment.TopStart)) {
                OverflowMenu(
                    expanded = queueDjMenuExpanded,
                    onClose = { queueDjMenuExpanded = false },
                    options = menu.hosts.map { host ->
                        OverflowMenuOption(
                            title = host.name,
                            trailingIcon = Icons.Default.Check
                                .takeIf { host.id == menu.selectedHostId },
                            onClick = { onQueueDjSelected(id, host.id) },
                        )
                    } + OverflowMenuOption(
                        title = stringResource(Res.string.ai_radio_dj_off),
                        trailingIcon = Icons.Default.Check
                            .takeIf { menu.selectedHostId == null },
                        onClick = { onQueueDjSelected(id, null) },
                    ),
                )
            }
            listOf(
                OverflowMenuOption(
                    title = stringResource(Res.string.ai_radio_dj),
                    icon = Icons.Default.AutoAwesome,
                    trailingIcon = Icons.AutoMirrored.Default.ArrowRight,
                    onClick = { queueDjMenuExpanded = true },
                ),
            )
        }
    }.orEmpty()

    val sourceOptions = sourceChoices.takeIf { it.isNotEmpty() }?.let { choices ->
        Box(modifier = Modifier.wrapContentSize(Alignment.TopStart)) {
            OverflowMenu(
                expanded = sourceMenuExpanded,
                onClose = { sourceMenuExpanded = false },
                options = choices.map { source ->
                    val active = currentPlayer.player.isActive(source)
                    OverflowMenuOption(
                        title = source.name,
                        trailingIcon = Icons.Default.Check.takeIf { active },
                        enabled = !active,
                        onClick = { playerAction(PlayerAction.SelectSource(source.id)) },
                    )
                },
            )
        }
        listOf(
            OverflowMenuOption(
                title = stringResource(Res.string.players_select_source),
                icon = Icons.Default.Input,
                trailingIcon = Icons.AutoMirrored.Default.ArrowRight,
                onClick = { sourceMenuExpanded = true },
            ),
        )
    }.orEmpty()

    // Power sits at the very top of the menu, ahead of queue/player/navigation options.
    val powerOption = if (currentPlayer.player.canPower) {
        // Reads the dormant state, not the raw flag: an unreachable player reports itself
        // powered, and offering "Power off" for a sleeping speaker reads as nonsense.
        val isPowered = !currentPlayer.player.isPoweredOff
        listOf(
            OverflowMenuOption(
                title = stringResource(
                    if (isPowered) Res.string.player_power_off else Res.string.player_power_on,
                ),
                icon = Icons.Default.PowerSettingsNew,
                onClick = { playerAction(PlayerAction.SetPower(!isPowered)) },
            ),
        )
    } else {
        emptyList()
    }

    // Player actions (top group): power, queue ops, announcement, DSP, then the display toggles —
    // dynamic colors and buffer indicator sit right after DSP, consistently for every player.
    val displayOptions = buildList {
        onAnnounce?.let {
            add(
                OverflowMenuOption(
                    title = stringResource(Res.string.announcement_title),
                    icon = Icons.Default.Campaign,
                    onClick = it,
                ),
            )
        }
        deviceAudioOption?.let(::add)
        onAmbientSound?.let {
            val overlay = currentPlayer.queueInfo?.overlay
            add(
                OverflowMenuOption(
                    title = stringResource(Res.string.ambient_sound_title),
                    subtitle = overlay?.takeIf { it.enabled }?.let { active ->
                        active.sourceName?.let {
                            stringResource(Res.string.ambient_sound_menu_subtitle, it, active.volume)
                        }
                    },
                    icon = Icons.Default.Waves,
                    onClick = it,
                ),
            )
        }
        if (onOpenDsp != null) {
            add(
                OverflowMenuOption(
                    title = stringResource(Res.string.players_dsp_settings),
                    icon = Icons.Default.Tune,
                    onClick = onOpenDsp,
                ),
            )
        }
        onOpenRoomCorrection?.let { add(roomCorrectionMenuEntry(currentPlayer.playerId, it)) }
        add(dynamicColorsMenuOption())
        // Buffer indicator toggle — local player only (the segment it controls is local-only).
        if (currentPlayer.isLocal) {
            add(bufferIndicatorMenuOption())
        }
        if (showWaveformToggle) {
            add(waveformMenuOption())
        }
    }
    val playerActions = powerOption + sourceOptions + queueOptions + queueDjOptions + displayOptions

    // Track actions (bottom group): add-to-playlist, play link + navigation (go to artist/album).
    val currentMedia = currentPlayer.queueInfo?.currentItem?.track as? AppMediaItem
    val navigationOptions = currentMedia?.navigationOptions(navigateToItem) ?: emptyList()
    val copyPlayLink = currentMedia?.takeIf { it.isPlayable }?.mediaUri?.let { uri ->
        copyPlayLinkMenuOption(mediaUri = uri, player = currentPlayer.linkId)
    }
    val shareLink = rememberShareLinkLauncher()?.let { shareLinkMenuOption(currentTrack, it) }
    val trackActions = buildList {
        onAddBookmark?.let {
            add(
                OverflowMenuOption(
                    title = stringResource(Res.string.add_bookmark),
                    icon = Icons.Default.BookmarkAdd,
                    onClick = it,
                ),
            )
        }
        currentTrack?.takeIf { onAddToPlaylist != null }?.let { track ->
            add(
                OverflowMenuOption(
                    title = stringResource(Res.string.action_add_to_playlist),
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    onClick = { onAddToPlaylist?.invoke(track) },
                ),
            )
        }
        shareLink?.let(::add)
        copyPlayLink?.let(::add)
        addAll(navigationOptions)
    }

    // Divider only when both groups are present.
    val menuOptions: List<OverflowMenuEntry> = buildList {
        addAll(playerActions)
        if (trackActions.isNotEmpty()) {
            add(OverflowMenuDivider)
            addAll(trackActions)
        }
    }
    if (menuOptions.isNotEmpty()) {
        OverflowMenuButton(
            modifier = Modifier,
            options = menuOptions,
        ) { onClick ->
            IconButton(
                modifier = Modifier.tvFocus(tvFocusFlow, tvFocusLinks, "more"),
                onClick = onClick,
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(Res.string.cd_more),
                )
            }
        }
    }
}

@Composable
private fun CollapsedPlayerPage(
    isWideScreen: Boolean,
    // The page indicator fills the space above the row. Without it, the row gets the same space
    // above as below, so it stays centered in the bar.
    belowPagerIndicator: Boolean,
    player: PlayerData,
    colors: PlayerColors,
    sendspinState: PlayerState?,
    onSelectPlayer: () -> Unit,
    onGroup: () -> Unit,
    playerAction: (PlayerData, PlayerAction) -> Unit,
    // Server preference gate for chapter-based Next enablement and the chapter subtitle.
    chapterProgressEnabled: Boolean = true,
    livePositionFlow: Flow<Double>? = null,
    playsDeviceAudio: Boolean = false,
    entryFocusRequester: FocusRequester? = null,
) {
    val verticalBarArea = LocalDeviceChrome.current.verticalBarArea
    // Android TV: without a flow, every button in this row falls back to Compose's geometric
    // focus search, which can land on the next/previous HorizontalPager page instead of a
    // sibling in this row — the collapsed bar is the default-focused surface on Home, so this is
    // the most exposed case of that leak (see CompactPlayerItem's own focus-link comment).
    val tvFocusFlow = rememberTvFocusFlow()
    CompactPlayerItem(
        modifier = Modifier.padding(top = if (belowPagerIndicator) 8.dp else 16.dp, bottom = 16.dp),
        item = player,
        artworkIcon = DeviceAudioIcon.takeIf { playsDeviceAudio },
        colors = colors,
        playerAction = playerAction,
        // The vertical bar already carries the player selection.
        onSelectPlayer = if (isWideScreen && verticalBarArea == null) onSelectPlayer else null,
        sendSpinState = sendspinState,
        tvFocusFlow = tvFocusFlow,
        chapterProgressEnabled = chapterProgressEnabled,
        livePositionFlow = livePositionFlow,
        transportOnBar = verticalBarArea != null,
        // The wide row has grouping in its player chip; the vertical bar keeps Play and Next.
        onGroup = onGroup.takeIf { verticalBarArea == null },
        entryFocusRequester = entryFocusRequester,
    )
}

@Preview
@Composable
fun ExpandedPlayerPagePreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val track = AppMediaItemFixtures.track()
        val playerData = PlayerDataFixtures.playerData(
            listOf(track.toQueueTrack()).toQueue(true),
        )

        ExpandedPlayerPage(
            player = playerData,
            colors = PlayerColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.onSurface,
            ),
            onSelectPlayer = {},
            onGroup = {},
            onDspButton = null,
            onSleepTimerButton = null,
            repeatLocksAutoplay = false,
            onAnnounceButton = null,
            onAmbientSoundButton = null,
            playerAction = { _, _ -> },
            onFavoriteChange = null,
            onClose = {},
            queueAction = {},
            allPlayers = listOf(playerData),
            moveToPlayer = {},
            isWideScreen = false,
            sendspinState = null,
            isQueueExpanded = false,
            onExpandQueue = {},
            contentPadding = PaddingValues(),
            isCurrentPage = true,
            livePositionFlow = null,
            showToast = {},
        )
    }
}

@Preview(
    widthDp = WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
    heightDp = WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND,
)
@Composable
fun ExpandedPlayerPageMediumScreenPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val track = AppMediaItemFixtures.track()
        val playerData = PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue())

        ExpandedPlayerPage(
            player = playerData,
            colors = PlayerColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.onSurface,
            ),
            onSelectPlayer = {},
            onGroup = {},
            onDspButton = null,
            onSleepTimerButton = null,
            repeatLocksAutoplay = false,
            onAnnounceButton = null,
            onAmbientSoundButton = null,
            playerAction = { _, _ -> },
            onFavoriteChange = null,
            onClose = {},
            queueAction = {},
            allPlayers = listOf(playerData),
            moveToPlayer = {},
            isWideScreen = false,
            sendspinState = null,
            isQueueExpanded = false,
            onExpandQueue = {},
            contentPadding = PaddingValues(),
            isCurrentPage = true,
            livePositionFlow = null,
            showToast = {},
        )
    }
}

@Preview(
    widthDp = WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND,
    heightDp = WindowSizeClass.HEIGHT_DP_EXPANDED_LOWER_BOUND,
)
@Composable
fun ExpandedPlayerPageExpandedScreenPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val track = AppMediaItemFixtures.track()
        val playerData = PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue())

        ExpandedPlayerPage(
            player = playerData,
            colors = PlayerColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.onSurface,
            ),
            onSelectPlayer = {},
            onGroup = {},
            onDspButton = null,
            onSleepTimerButton = null,
            repeatLocksAutoplay = false,
            onAnnounceButton = null,
            onAmbientSoundButton = null,
            playerAction = { _, _ -> },
            onFavoriteChange = null,
            onClose = {},
            queueAction = {},
            allPlayers = listOf(playerData),
            moveToPlayer = {},
            isWideScreen = true,
            sendspinState = null,
            isQueueExpanded = false,
            onExpandQueue = {},
            contentPadding = PaddingValues(),
            isCurrentPage = true,
            livePositionFlow = null,
            showToast = {},
        )
    }
}

/**
 * Some screens (like an iPad) are in between the expanded and large size classes - this simulates
 * that case
 */
@Preview(
    widthDp = WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND - 1,
    heightDp = WindowSizeClass.HEIGHT_DP_EXPANDED_LOWER_BOUND,
)
@Composable
fun ExpandedPlayerPageExpandedScreenPlusPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val track = AppMediaItemFixtures.track()
        val playerData = PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue())

        ExpandedPlayerPage(
            player = playerData,
            colors = PlayerColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.onSurface,
            ),
            onSelectPlayer = {},
            onGroup = {},
            onDspButton = null,
            onSleepTimerButton = null,
            repeatLocksAutoplay = false,
            onAnnounceButton = null,
            onAmbientSoundButton = null,
            playerAction = { _, _ -> },
            onFavoriteChange = null,
            onClose = {},
            queueAction = {},
            allPlayers = listOf(playerData),
            moveToPlayer = {},
            isWideScreen = false,
            sendspinState = null,
            isQueueExpanded = false,
            onExpandQueue = {},
            contentPadding = PaddingValues(),
            isCurrentPage = true,
            livePositionFlow = null,
            showToast = {},
        )
    }
}

/**
 * A phone in landscape: wide, but very short. This is the tightest window that still
 * gets the side queue, so it is the one to check when the split changes.
 */
@Preview(widthDp = 880, heightDp = 412)
@Composable
fun ExpandedPlayerPagePhoneLandscapePreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val track = AppMediaItemFixtures.track()
        val playerData = PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue(hasRadio = true))

        ExpandedPlayerPage(
            player = playerData,
            colors = PlayerColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.onSurface,
            ),
            onSelectPlayer = {},
            onGroup = {},
            onDspButton = null,
            onSleepTimerButton = null,
            repeatLocksAutoplay = false,
            onAnnounceButton = null,
            onAmbientSoundButton = null,
            playerAction = { _, _ -> },
            onFavoriteChange = null,
            onClose = {},
            queueAction = {},
            allPlayers = listOf(playerData),
            moveToPlayer = {},
            isWideScreen = true,
            sendspinState = null,
            isQueueExpanded = false,
            onExpandQueue = {},
            contentPadding = PaddingValues(),
            isCurrentPage = true,
            livePositionFlow = null,
            showToast = {},
        )
    }
}

@Preview(
    widthDp = WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND,
    heightDp = WindowSizeClass.HEIGHT_DP_EXPANDED_LOWER_BOUND,
)
@Composable
fun ExpandedPlayerPageLargeScreenPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val track = AppMediaItemFixtures.track()
        val playerData = PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue(hasRadio = true))

        ExpandedPlayerPage(
            player = playerData,
            colors = PlayerColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.onSurface,
            ),
            onSelectPlayer = {},
            onGroup = {},
            onDspButton = null,
            onSleepTimerButton = null,
            repeatLocksAutoplay = false,
            onAnnounceButton = null,
            onAmbientSoundButton = null,
            playerAction = { _, _ -> },
            onFavoriteChange = null,
            onClose = {},
            queueAction = {},
            allPlayers = listOf(playerData),
            moveToPlayer = {},
            isWideScreen = true,
            sendspinState = null,
            isQueueExpanded = false,
            onExpandQueue = {},
            contentPadding = PaddingValues(),
            isCurrentPage = true,
            livePositionFlow = null,
            showToast = {},
        )
    }
}

/**
 * Runs [onDown] or [onUp] on a vertical fling: a drag past [thresholdPx] that ends faster than
 * [minVelocityPx] (px/s), so a slow crawl past the threshold does nothing. A null handler
 * ignores that direction.
 */
private fun Modifier.verticalFling(
    thresholdPx: Float,
    minVelocityPx: Float,
    onDown: (() -> Unit)?,
    onUp: (() -> Unit)? = null,
): Modifier = pointerInput(thresholdPx, minVelocityPx, onDown, onUp) {
    var totalDrag = 0f
    val velocityTracker = VelocityTracker()
    detectVerticalDragGestures(
        onDragStart = {
            totalDrag = 0f
            velocityTracker.resetTracking()
        },
        onDragCancel = {
            totalDrag = 0f
            velocityTracker.resetTracking()
        },
        onVerticalDrag = { change, dragAmount ->
            totalDrag += dragAmount
            velocityTracker.addPointerInputChange(change)
        },
        onDragEnd = {
            val velocity = velocityTracker.calculateVelocity().y
            when {
                totalDrag > thresholdPx && velocity > minVelocityPx -> onDown?.invoke()
                totalDrag < -thresholdPx && velocity < -minVelocityPx -> onUp?.invoke()
            }
            totalDrag = 0f
        },
    )
}
