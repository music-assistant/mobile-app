package io.music_assistant.client.ui.compose.home.players

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerDataFixtures
import io.music_assistant.client.data.model.client.QualityTier
import io.music_assistant.client.data.model.client.ResolvedChapter
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.items.canBeFavorited
import io.music_assistant.client.data.model.client.presentationChapter
import io.music_assistant.client.data.model.client.progressChapters
import io.music_assistant.client.data.model.client.qualityTier
import io.music_assistant.client.data.model.client.toAbsoluteSeekSeconds
import io.music_assistant.client.imageloader.rememberArtworkRequest
import io.music_assistant.client.settings.TimelineEndLabel
import io.music_assistant.client.ui.alphaOn
import io.music_assistant.client.ui.compose.common.CenteredThreeSlotRow
import io.music_assistant.client.ui.compose.common.PlayerColors
import io.music_assistant.client.ui.compose.common.TvFocusFlow
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.ui.compose.common.icons.AlbumIcon
import io.music_assistant.client.ui.compose.common.icons.TrackIcon
import io.music_assistant.client.ui.compose.common.items.artistNavigation
import io.music_assistant.client.ui.compose.common.painters.rememberPlaceholderPainter
import io.music_assistant.client.ui.compose.common.rememberTvFocusFlow
import io.music_assistant.client.ui.compose.common.tvFocus
import io.music_assistant.client.ui.compose.common.tvFocusRing
import io.music_assistant.client.ui.inactive
import io.music_assistant.client.ui.utils.LocalDeviceChrome
import io.music_assistant.client.ui.utils.fadingEdges
import io.music_assistant.client.ui.utils.formatDecimal
import io.music_assistant.client.ui.utils.isTelevisionDevice
import io.music_assistant.client.utils.conditional
import io.music_assistant.client.utils.formatDuration
import io.music_assistant.sendspin.api.PlayerState
import kotlinx.coroutines.flow.Flow
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_go_to_artist
import musicassistantclient.composeapp.generated.resources.action_go_to_track
import musicassistantclient.composeapp.generated.resources.add_bookmark
import musicassistantclient.composeapp.generated.resources.cd_ambient_sound_on
import musicassistantclient.composeapp.generated.resources.cd_chapter_progress
import musicassistantclient.composeapp.generated.resources.cd_favorite
import musicassistantclient.composeapp.generated.resources.cd_lyrics
import musicassistantclient.composeapp.generated.resources.cd_playing
import musicassistantclient.composeapp.generated.resources.cd_transcript
import musicassistantclient.composeapp.generated.resources.chapter_progress
import musicassistantclient.composeapp.generated.resources.player_needs_setup
import musicassistantclient.composeapp.generated.resources.player_power_on
import musicassistantclient.composeapp.generated.resources.player_powered_off
import musicassistantclient.composeapp.generated.resources.player_standby
import musicassistantclient.composeapp.generated.resources.players_nothing
import musicassistantclient.composeapp.generated.resources.queue_cannot_play
import musicassistantclient.composeapp.generated.resources.timeline_show_duration
import musicassistantclient.composeapp.generated.resources.timeline_show_time_left
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlin.time.DurationUnit

private const val SEEK_STICK_EPSILON_SECONDS = 0.5f

// The timeline uses one hue, the control tint. The played part is opaque, the buffered part is
// lighter, and the unbuffered rest is the lightest.
private const val REST_TRACK_ALPHA = 0.4f
private const val BUFFER_TRACK_ALPHA = 0.65f

// The plain track draws the buffered band over the rest color. This alpha makes the two layers
// blend to BUFFER_TRACK_ALPHA, so the band looks the same as on the waveform.
private const val BUFFER_OVERLAY_ALPHA =
    (BUFFER_TRACK_ALPHA - REST_TRACK_ALPHA) / (1f - REST_TRACK_ALPHA)

@Composable
fun CompactPlayerItem(
    modifier: Modifier,
    item: PlayerData,
    // Replaces the type icon where the artwork has no image; the mark of a device audio share.
    artworkIcon: ImageVector? = null,
    colors: PlayerColors,
    playerAction: (PlayerData, PlayerAction) -> Unit = { _, _ -> },
    onSelectPlayer: (() -> Unit)? = null,
    showAdditionalControls: Boolean = false,
    sendSpinState: PlayerState?,
    tvFocusFlow: TvFocusFlow? = null,
    // Server preference gate for chapter-based Next enablement and the chapter subtitle.
    chapterProgressEnabled: Boolean = true,
    livePositionFlow: Flow<Double>? = null,
    // True where the vertical bar carries Play and Next, as beside the collapsed player.
    transportOnBar: Boolean = false,
    // Grouping goes into the player chip if there is one ([onSelectPlayer]), else before Play, in place of Next.
    // A player without grouping shows neither.
    onGroup: (() -> Unit)? = null,
    // Android TV: a caller that redirects external D-pad focus here (e.g. "DOWN from the sidebar
    // reaches the player") attaches its own requester, and this item hands it to whichever of its
    // own controls actually renders first (group, power, transport row, or the player chip) so
    // focus lands on a real, visibly-indicated button instead of a non-focusable container.
    entryFocusRequester: FocusRequester? = null,
) {
    val currentMedia = item.player.currentMedia
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    // Derived so the position tick recomposes this item only at chapter boundaries.
    val positionState = livePositionFlow
        ?.collectAsStateWithLifecycle(initialValue = item.queueInfo?.elapsedTime ?: 0.0)
    val chapterName by remember(item, chapterProgressEnabled, positionState) {
        derivedStateOf {
            item.takeIf { chapterProgressEnabled && !it.player.isPoweredOff }
                ?.presentationChapter(positionState?.value ?: item.queueInfo?.elapsedTime)
                ?.displayName
        }
    }

    // Android TV: this row sits inside PlayersPager's HorizontalPager, so every outward-facing
    // left/right edge must resolve to something in this row (or itself) — left unset, Compose's
    // geometric fallback can jump straight into the next/previous page, which both moves focus
    // AND switches the current player on a single D-pad press. The group button and the player-
    // select chip are mutually exclusive (see their render conditions below), so each is always
    // directly adjacent to whichever control area (power button or transport row) is present.
    val groupShown = onGroup != null && onSelectPlayer == null && item.offersGrouping
    val selectionShown = onSelectPlayer != null
    val poweredOff = item.player.isPoweredOff
    val controlsShown = !poweredOff && !transportOnBar
    val controlsSequence = if (controlsShown) {
        item.focusableControls(
            playerControlsSequence(
                showAdditionalButtons = showAdditionalControls,
                showSkip = onGroup == null || onSelectPlayer != null,
                showSkipBack = onSelectPlayer != null,
            ),
            chapterProgressEnabled,
        )
    } else {
        emptyList()
    }
    // When the player chip is shown, it folds grouping into its own trailing button instead of the
    // standalone one above (groupShown/selectionShown are mutually exclusive — see the comment
    // above) — same id ("group"), a different button.
    val chipGroupShown = selectionShown && onGroup != null && item.offersGrouping
    // The left-to-right entry point of this item's own controls, for an external caller that
    // redirects D-pad focus here (see entryFocusRequester above). With no enabled transport button
    // ("Nothing playing"), prefer the chip's trailing group button, which playback never disables, to
    // the chip's own leading button, whose external focus attachment isn't reliable (see
    // PlayerSelectionButton's groupEntryFocusRequester).
    val entryTarget = when {
        groupShown -> "group"
        poweredOff -> "powerOn"
        controlsSequence.isNotEmpty() -> controlsSequence.first()
        chipGroupShown -> "group"
        selectionShown -> "playerSelect"
        else -> null
    }
    val compactFocusLinks = remember(
        tvFocusFlow,
        groupShown,
        selectionShown,
        chipGroupShown,
        poweredOff,
        controlsSequence,
    ) {
        buildMap {
            if (groupShown) {
                put(
                    "group",
                    TvFocusFlow.Links(
                        left = "group",
                        right = when {
                            poweredOff -> "powerOn"
                            else -> controlsSequence.firstOrNull() ?: "group"
                        },
                    ),
                )
            }
            if (poweredOff) {
                put(
                    "powerOn",
                    TvFocusFlow.Links(
                        left = if (groupShown) "group" else "powerOn",
                        right = if (selectionShown) "playerSelect" else "powerOn",
                    ),
                )
            }
            if (selectionShown) {
                put(
                    "playerSelect",
                    TvFocusFlow.Links(
                        left = when {
                            poweredOff -> "powerOn"
                            else -> controlsSequence.lastOrNull() ?: "playerSelect"
                        },
                        right = if (chipGroupShown) "group" else "playerSelect",
                    ),
                )
                if (chipGroupShown) {
                    put("group", TvFocusFlow.Links(left = "playerSelect", right = "group"))
                }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            // Album cover on the far left
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.dominant.alphaOn(currentMedia != null)),
                contentAlignment = Alignment.Center,
            ) {
                if (currentMedia != null) {
                    val placeholder = rememberPlaceholderPainter(
                        backgroundColor = colors.dominant,
                        iconColor = onPrimaryContainer,
                        icon = artworkIcon ?: TrackIcon,
                    )
                    AsyncImage(
                        placeholder = placeholder,
                        fallback = placeholder,
                        error = placeholder,
                        model = rememberArtworkRequest(currentMedia.imageUrl),
                        contentDescription = currentMedia.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = artworkIcon ?: AlbumIcon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = onPrimaryContainer.inactive(),
                    )
                }
            }

            // Track info
            val (trackName, trackContentDescription) = item.player.dormantLabel()
                ?.let { it to it }
                ?: trackNameAndContentDescription(currentMedia?.title)
            // Leading inset == fade width: at rest the left gradient covers only this empty pad
            // (first glyph crisp); the marquee scrolls the [pad][text] unit so text dissolves
            // toward the artwork when it overflows.
            val marqueeFade = 16.dp
            Column(
                modifier = Modifier
                    .clearAndSetSemantics {
                        contentDescription = trackContentDescription
                    },
            ) {
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fadingEdges(marqueeFade)
                        .basicMarquee()
                        .padding(start = marqueeFade)
                        .alphaOn(poweredOff || currentMedia?.title != null),
                    text = trackName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Powered off: no subtitle line.
                if (!poweredOff) {
                    (chapterName ?: currentMedia?.subtitle)?.let {
                        Text(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fadingEdges(marqueeFade)
                                .basicMarquee()
                                .padding(start = marqueeFade),
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } ?: run {
                        if (item.queueInfo?.currentItem?.isPlayable == showAdditionalControls) {
                            Text(
                                modifier = Modifier.padding(horizontal = marqueeFade),
                                text = stringResource(Res.string.queue_cannot_play),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.inactive(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (groupShown) {
            GroupButton(
                player = item,
                onClick = onGroup,
                tint = colors.controlTint,
                modifier = Modifier.tvFocus(tvFocusFlow, compactFocusLinks, "group")
                    .let {
                        if (entryTarget == "group" && entryFocusRequester != null) {
                            it.focusRequester(entryFocusRequester)
                        } else {
                            it
                        }
                    }
                    .tvFocusRing(shape = CircleShape),
            )
        }

        if (poweredOff) {
            IconButton(
                modifier = Modifier
                    .size(48.dp)
                    .tvFocus(tvFocusFlow, compactFocusLinks, "powerOn")
                    .tvFocusRing(shape = CircleShape)
                    .let {
                        if (entryTarget == "powerOn" && entryFocusRequester != null) {
                            it.focusRequester(entryFocusRequester)
                        } else {
                            it
                        }
                    },
                onClick = { playerAction(item, PlayerAction.SetPower(true)) },
            ) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = stringResource(Res.string.player_power_on),
                    tint = colors.controlTint,
                )
            }
        } else {
            if (!transportOnBar) {
                PlayerControls(
                    playerData = item,
                    playerAction = playerAction,
                    showAdditionalButtons = showAdditionalControls,
                    mainButtonSize = 48.dp,
                    showSkip = onGroup == null || onSelectPlayer != null,
                    showSkipBack = onSelectPlayer != null,
                    tint = colors.controlTint,
                    tvFocusFlow = tvFocusFlow,
                    playUpTarget = "playerSelect",
                    leftBoundaryTarget = "group".takeIf { groupShown },
                    rightBoundaryTarget = "playerSelect".takeIf { selectionShown },
                    entryFocusRequester = entryFocusRequester.takeIf { entryTarget == controlsSequence.firstOrNull() },
                    chapterProgressEnabled = chapterProgressEnabled,
                )
            }
        }

        if (selectionShown) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                PlayerSelectionButton(
                    player = item,
                    controlTint = colors.controlTint,
                    sendSpinState = sendSpinState,
                    onSelectPlayer = onSelectPlayer,
                    onGroup = onGroup,
                    tvFocusFlow = tvFocusFlow,
                    tvFocusLinks = compactFocusLinks,
                    entryFocusRequester = entryFocusRequester.takeIf { entryTarget == "playerSelect" },
                    groupEntryFocusRequester = entryFocusRequester.takeIf { entryTarget == "group" && chipGroupShown },
                )
            }
        }
    }
}

@Composable
private fun trackNameAndContentDescription(title: String?): Pair<String, String> {
    val playingContentDescription = if (title != null) {
        stringResource(Res.string.cd_playing, title)
    } else {
        stringResource(Res.string.players_nothing)
    }

    return Pair(title ?: stringResource(Res.string.players_nothing), playingContentDescription)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerItem(
    modifier: Modifier,
    item: PlayerData,
    // Replaces the type icon where the artwork has no image; the mark of a device audio share.
    artworkIcon: ImageVector? = null,
    colors: PlayerColors,
    playerAction: (PlayerData, PlayerAction) -> Unit,
    // Null hides the heart: the user cannot edit the library.
    onFavoriteChange: ((AppMediaItem, Boolean?) -> Unit)?,
    onFavoriteStreamClick: (PlayerData) -> Unit = {},
    // See MainDataSource.canFavoriteCurrentlyPlaying: on-air song AND server support.
    canFavoriteStream: Boolean = false,
    livePositionFlow: Flow<Double>?,
    bufferedAheadSecFlow: Flow<Double>? = null,
    lyricsAvailable: Boolean = false,
    onLyricsClick: () -> Unit = {},
    // Takes the lyrics slot while the item has no lyrics or transcript; null leaves it empty.
    onAddBookmark: (() -> Unit)? = null,
    tvFocusFlow: TvFocusFlow? = null,
    // The quality pill and the speed pill only ask for their dialog; the dialogs themselves
    // live outside the pager so a page change cannot tear them down mid-gesture.
    onAudioChainClick: () -> Unit = {},
    onPlaybackSpeedClick: () -> Unit = {},
    // Null hides the ambient sound pill: the feature is unavailable for this queue.
    onAmbientSoundClick: (() -> Unit)? = null,
    // Server preference gate for the chapter-relative timeline.
    chapterProgressEnabled: Boolean = true,
    // Writes the server preference; the chapter pill offers it for an audiobook with chapters.
    onChapterProgressChange: (Boolean) -> Unit = {},
    timelineEndLabel: TimelineEndLabel = TimelineEndLabel.DURATION,
    onTimelineEndLabelChange: (TimelineEndLabel) -> Unit = {},
    // The waveform bins of the current track; null draws the plain track.
    waveform: List<Float>? = null,
    navigateToItem: (AppMediaItem) -> Unit = {},
    // The chooser for a multi-artist track lives in the dialog host, outside the pager.
    onChooseArtist: () -> Unit = {},
) {
    val currentMedia = item.player.currentMedia
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val controlTint = colors.controlTint

    // Android TV: explicit D-pad chain for the control cluster (seek slider, transport row,
    // favorite/lyrics). The transport row declares its own left/right links inside PlayerControls
    // against the same flow; the slider and side buttons link vertically to the main play/pause.
    val playerTvFocusFlow = tvFocusFlow ?: rememberTvFocusFlow()
    val focusableControls = item.focusableControls(
        playerControlsSequence(showAdditionalButtons = true, showSkip = true, showSkipBack = true),
        chapterProgressEnabled,
    )
    val trailingTarget = when {
        lyricsAvailable -> "lyrics"
        onAddBookmark != null -> "bookmark"
        else -> null
    }
    val playUpTarget = if (item.hasSeekableTimeline) "slider" else "playerSelect"
    // A disabled play button takes no focus: leave DOWN to the geometric search then.
    val playTarget = "play".takeIf { it in focusableControls }
    val playerFocusLinks = remember(focusableControls, trailingTarget, playUpTarget) {
        buildMap {
            put("slider", TvFocusFlow.Links(up = "playerSelect", down = playTarget))
            // left/right self-links on the two true edges of this row: it sits inside a
            // HorizontalPager page, so an unset edge falls back to geometric search and can land
            // on the next/previous player's page instead of staying put.
            put(
                "favorite",
                TvFocusFlow.Links(
                    left = "favorite",
                    right = focusableControls.firstOrNull() ?: trailingTarget ?: "favorite",
                    down = playTarget,
                ),
            )
            trailingTarget?.let {
                val left = focusableControls.lastOrNull() ?: "favorite"
                put(it, TvFocusFlow.Links(left = left, right = it, down = playTarget))
            }
            // The power-on button, which stands in for the transport row of a player that is off.
            put("play", TvFocusFlow.Links(up = "playerSelect", left = "play", right = "play"))
        }
    }
    // Across a horizontal fold the artwork ends above the crease, which leaves the controls, pushed
    // down by SpaceBetween, on the lower half. Without a fold the position is not measured, so a drag
    // or an animation that moves the player does not recompose it.
    val density = LocalDensity.current
    val horizontalFold = LocalDeviceChrome.current.horizontalFoldRegion
    var topInWindow by remember { mutableStateOf(0.dp) }
    val artworkMaxHeight = horizontalFold?.let { (it.start - topInWindow).coerceAtLeast(0.dp) }

    // Do not add padding here - title/subtitle should be full width.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .conditional(horizontalFold != null) {
                onGloballyPositioned { topInWindow = with(density) { it.positionInWindow().y.toDp() } }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = FULL_PLAYER_HORIZONTAL_PADDING)
                .testTag(FullPlayerSemantics.ARTWORK_TAG)
                .weight(1f, fill = false)
                .then(artworkMaxHeight?.let { Modifier.heightIn(max = it) } ?: Modifier)
                .aspectRatio(1f)
                .heightIn(max = 500.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.dominant.alphaOn(currentMedia != null)),
            contentAlignment = Alignment.Center,
        ) {
            currentMedia?.imageUrl?.let {
                val placeholder =
                    rememberPlaceholderPainter(
                        backgroundColor = colors.dominant,
                        iconColor = onPrimaryContainer,
                        icon = artworkIcon ?: currentMedia.defaultIcon,
                    )
                AsyncImage(
                    placeholder = placeholder,
                    fallback = placeholder,
                    error = placeholder,
                    model = rememberArtworkRequest(it),
                    contentDescription = currentMedia.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } ?: Icon(
                imageVector = artworkIcon ?: currentMedia?.defaultIcon ?: AlbumIcon,
                contentDescription = null,
                modifier = Modifier.size(120.dp),
                tint = onPrimaryContainer,
            )
        }

        // Track info
        val poweredOff = item.player.isPoweredOff
        val (trackName, trackContentDescription) = item.player.dormantLabel()
            ?.let { it to it }
            // An input of the device, such as a TV input, can report no title: name the source.
            ?: trackNameAndContentDescription(
                currentMedia?.title ?: item.externalSource?.name?.takeIf { it.isNotBlank() },
            )

        // Powered off: present the "no media" state — disabled slider, empty time labels.
        val duration = if (poweredOff) null else currentMedia?.duration?.takeIf { it > 0 }?.toFloat()

        // Live position from PlayerPositionTracker — single source of truth shared
        // with notification + Android Auto. Recomposition scope is limited to this
        // slider; the marquee/art/controls only recompose on real state changes.
        val displayPosition = livePositionFlow
            ?.collectAsStateWithLifecycle(initialValue = item.queueInfo?.elapsedTime ?: 0.0)
            ?.value?.toFloat()
            ?: item.queueInfo?.elapsedTime?.toFloat()
            ?: 0f

        // Chapter presentation maps the slider/subtitle to the active chapter.
        // Domain positions, seeks, and tracker values remain absolute.
        val currentChapter = if (chapterProgressEnabled && !poweredOff) {
            item.presentationChapter(displayPosition.toDouble())
        } else {
            null
        }
        val timelineDuration = currentChapter?.duration?.toFloat() ?: duration
        val timelinePosition =
            currentChapter?.relativeSec(displayPosition.toDouble())?.toFloat() ?: displayPosition
        // A radio stream cannot seek, not even in a song whose length it reports.
        val seekable = timelineDuration != null && item.canSeekContent

        val titleTrack = (item.queueInfo?.currentItem?.track as? Track)?.takeIf { !poweredOff }
        // The title does the overflow's "Go to track".
        // Remembered: the position tick recomposes this item several times a second.
        val onTitleClick = remember(titleTrack, navigateToItem) {
            titleTrack?.let { track -> { navigateToItem(track) } }
        }
        val goToTrackLabel = stringResource(Res.string.action_go_to_track)
        // The artist line does the overflow's "Go to artist"; a chapter name in that line has no artist.
        val artists = titleTrack?.takeIf { currentChapter == null }?.artists.orEmpty()
        val onSubtitleClick = remember(artists, navigateToItem, onChooseArtist) {
            artistNavigation(artists, navigateToItem) { onChooseArtist() }
        }
        val goToArtistLabel = stringResource(Res.string.action_go_to_artist)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {
                    contentDescription = trackContentDescription
                    // The cleared subtree hides the lines' own clicks, so expose them here.
                    onTitleClick?.let {
                        customActions = listOf(
                            CustomAccessibilityAction(goToTrackLabel) {
                                it()
                                true
                            },
                        )
                    }
                    onSubtitleClick?.let {
                        onClick(goToArtistLabel) {
                        it()
                    true
                    }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(onTitleClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)
                    .fadingEdges()
                    .basicMarquee()
                    .padding(horizontal = FULL_PLAYER_HORIZONTAL_PADDING)
                    .alphaOn(poweredOff || currentMedia?.title != null),
                text = trackName,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when {
                // Powered off: no subtitle line.
                poweredOff -> Unit
                item.queueInfo?.currentItem?.isPlayable == false -> {
                    Text(
                        text = stringResource(Res.string.queue_cannot_play),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.inactive(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                else -> {
                    // Always render the subtitle line so every player item keeps the same height,
                    // even when blank. But attach `basicMarquee()` ONLY when there's real text:
                    // marquee on a blank string builds a degenerate layer tree that overflows the
                    // RenderThread's native stack (SIGSEGV in HWUI prepareTree) — no-subtitle radios
                    // hit this. The empty Text still reserves one line; it just doesn't scroll.
                    // Chapter mode uses the active chapter name as the subtitle.
                    val subtitle = currentChapter?.displayName ?: item.subtitleWithYear
                    Text(
                        modifier = Modifier.fillMaxWidth()
                            .then(onSubtitleClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)
                            .then(
                                if (subtitle.isNullOrBlank()) {
                                    Modifier
                                } else {
                                    Modifier
                                        .fadingEdges()
                                        .basicMarquee()
                                        .padding(horizontal = FULL_PLAYER_HORIZONTAL_PADDING)
                                },
                            )
                            .alphaOn(currentMedia?.title != null),
                        text = subtitle.orEmpty(), // TODO take from currentItem?
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Buffered-ahead seconds (local player only; null → 0 for remote/preview).
        val bufferedAheadSec = bufferedAheadSecFlow
            ?.collectAsStateWithLifecycle(initialValue = 0.0)?.value?.toFloat() ?: 0f

        // Hold the released absolute seek until the tracker publishes its frozen anchor.
        // Drag values are timeline-relative; convert the latch for display so it reconciles
        // even when the seek lands in another chapter.
        var userDragPosition by remember { mutableStateOf<Float?>(null) }
        var releasedSeekPosition by remember { mutableStateOf<Float?>(null) }
        // Latch the chapter at drag start so boundary crossings cannot shift the thumb.
        // It outlives the gesture: the released latch is an absolute position in THIS
        // chapter, and [currentChapter] may already have moved on to the next one.
        var dragChapter by remember { mutableStateOf<ResolvedChapter?>(null) }

        // A queue-item change mid-drag (track end, Next from another controller)
        // invalidates the gesture: a release would seek the NEW item to the OLD
        // item's coordinates. Cancel the drag and drop the released-seek latch
        // (mirrors the web frontend clearing its pending seek on item change).
        LaunchedEffect(item.queueInfo?.currentItem?.id) {
            userDragPosition = null
            releasedSeekPosition = null
            dragChapter = null
        }

        LaunchedEffect(displayPosition, releasedSeekPosition) {
            val released = releasedSeekPosition ?: return@LaunchedEffect
            if (kotlin.math.abs(displayPosition - released) < SEEK_STICK_EPSILON_SECONDS) {
                releasedSeekPosition = null
                dragChapter = null
            }
        }

        val sliderPosition = when {
            poweredOff -> 0f
            else ->
                userDragPosition
                ?: releasedSeekPosition?.let { released ->
                    dragChapter?.relativeSec(released.toDouble())?.toFloat() ?: released
                }
                ?: timelinePosition
        }

        // Android TV: enlarge the thumb while the slider holds D-pad focus so seeking is visibly
        // armed (Material3 shows no focus change on a slider, so a focused slider reads as inert).
        var sliderFocused by remember { mutableStateOf(false) }

        val trackEnabled = currentMedia != null && !item.player.isAnnouncing && !poweredOff
        // A disabled timeline keeps the plain track and its disabled colors.
        val shownWaveform = waveform?.takeIf { trackEnabled }
        val progressSliderColors = SliderDefaults.colors().copy(
            thumbColor = controlTint,
            activeTrackColor = controlTint,
            inactiveTrackColor = controlTint.copy(alpha = REST_TRACK_ALPHA),
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = FULL_PLAYER_HORIZONTAL_PADDING),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().onFocusChanged { state ->
                    // The Slider applies its own focusable() outside the passed modifier chain, so a
                    // focusRequest routed through tvFocus lands on the slider's internal focus node
                    // rather than on our modifiers — onFocusChanged attached to the Slider never
                    // fires. Observe the wrapping Box instead: hasFocus is true whenever the focused
                    // slider is a descendant of this Box.
                    sliderFocused = state.hasFocus
                },
            ) {
                Slider(
                    value = sliderPosition,
                    valueRange = timelineDuration?.let { 0f..it } ?: 0f..1f,
                    enabled = seekable,
                    onValueChange = {
                        if (userDragPosition == null) dragChapter = currentChapter
                        userDragPosition = it  // Track drag position locally
                    },
                    onValueChangeFinished = {
                        userDragPosition?.let { seekPos ->
                            // Convert the latched chapter-relative value to an absolute,
                            // whole-second target to match server/tracker state.
                            val seekSeconds = dragChapter.toAbsoluteSeekSeconds(seekPos.toDouble())
                            releasedSeekPosition = seekSeconds.toFloat()
                            playerAction(item, PlayerAction.SeekTo(seekSeconds))
                            userDragPosition = null  // Clear drag state
                        }
                    },
                modifier = Modifier.fillMaxWidth()
                    // Room for the enlarged thumb of a focused slider.
                    .conditional(isTelevisionDevice() && shownWaveform == null) { height(26.dp) }
                    .tvFocus(playerTvFocusFlow, playerFocusLinks, "slider"),
                    thumb = {
                        sliderPosition.takeIf { seekable }?.let {
                        SliderDefaults.Thumb(
                            interactionSource = remember { MutableInteractionSource() },
                            thumbSize = when {
                                // Over a waveform the thumb is a playhead line that covers no bar.
                                shownWaveform != null -> DpSize(4.dp, WAVEFORM_HEIGHT + 8.dp)
                                // Android TV: enlarge the thumb while the slider holds D-pad focus
                                // so seeking is visibly armed (Material3 shows no focus change on a
                                // slider, so a focused slider reads as inert).
                                sliderFocused -> DpSize(26.dp, 26.dp)
                                else -> DpSize(16.dp, 16.dp)
                            },
                            colors = progressSliderColors,
                        )
                    }
                },
                track = track@{ sliderState ->
                    // A waveform is shown for a track only, so it has no chapter ticks.
                    shownWaveform?.let { bins ->
                        val bufferedFraction = timelineDuration
                            ?.takeIf { item.isLocal && it > 0f && bufferedAheadSec > 0f }
                            ?.let { (timelinePosition + bufferedAheadSec) / it }
                            ?: 0f
                        WaveformTrack(
                            bins = bins,
                            playedFraction = {
                                val range = sliderState.valueRange
                                val span = range.endInclusive - range.start
                                if (span > 0f) (sliderState.value - range.start) / span else 0f
                            },
                            bufferedFraction = bufferedFraction,
                            playedColor = controlTint,
                            bufferedColor = controlTint.copy(alpha = BUFFER_TRACK_ALPHA),
                            restColor = progressSliderColors.inactiveTrackColor,
                        )
                        return@track
                    }
                    val audiobook = item.queueInfo?.currentItem?.track as? Audiobook
                    val chapters = audiobook?.chapters
                    // Square inside corners leave a full or empty track, and the buffered band,
                    // with a square outer end; the clip keeps both ends round.
                    Box(modifier = Modifier.clip(CircleShape)) {
                        SliderDefaults.Track(
                            sliderState = sliderState,
                            colors = progressSliderColors,
                            thumbTrackGapSize = 0.dp,
                            trackInsideCornerSize = 0.dp,
                            drawStopIndicator = null,
                            enabled = trackEnabled,
                            modifier = Modifier.height(8.dp),
                        )
                        // Buffered-ahead highlight — the region between the real playhead and
                        // the buffered point. Local player with audio buffered ahead; shown while paused
                        // too (pause keeps the buffer — only a genuine stop zeroes bufferedAhead).
                        if (item.isLocal &&
                            timelineDuration != null && timelineDuration > 0f && bufferedAheadSec > 0f
                        ) {
                            val playheadFraction =
                                (timelinePosition / timelineDuration).coerceIn(0f, 1f)
                            val bufferedFraction =
                                ((timelinePosition + bufferedAheadSec) / timelineDuration)
                                    .coerceIn(0f, 1f)
                            val bufferedColor = controlTint.copy(alpha = BUFFER_OVERLAY_ALPHA)
                            Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                                val startX = playheadFraction * size.width
                                val endX = bufferedFraction * size.width
                                if (endX > startX) {
                                    drawRect(
                                        color = bufferedColor,
                                        topLeft = Offset(startX, 0f),
                                        size = Size(endX - startX, size.height),
                                    )
                                }
                            }
                        }
                        // Chapter ticks use absolute starts, so show them only on the full-book timeline.
                        if (currentChapter == null &&
                            !chapters.isNullOrEmpty() && duration != null && duration > 0f
                        ) {
                            val tickColor =
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                                chapters.drop(1).forEach { chapter ->
                                    val fraction =
                                        (chapter.start.toFloat() / duration).coerceIn(0f, 1f)
                                    val x = fraction * size.width
                                    drawLine(
                                        color = tickColor,
                                        start = Offset(x, 0f),
                                        end = Offset(x, size.height),
                                        strokeWidth = 2.dp.toPx(),
                                    )
                                }
                            }
                        }
                    }
                },
            )
            }

            // Duration labels
            val currentQueueItem = item.queueInfo?.currentItem
            val tier = currentQueueItem?.qualityTier
            val isLq = tier == QualityTier.LQ

            // Variable speed: server-supported only for audiobooks/podcasts, and only
            // when the queue payload carries `playback_speed` (feature-detect gate).
            val playbackSpeed = item.queueInfo?.playbackSpeed
            val isSpokenContent = currentQueueItem?.track is Audiobook ||
                    currentQueueItem?.track is PodcastEpisode
            val showSpeed = isSpokenContent && playbackSpeed != null && !poweredOff
            val showChapterToggle = !poweredOff && currentQueueItem?.track.progressChapters() != null
            // A live stream has no end, so it has no time left either.
            val timeLeft = timelineDuration
                ?.takeIf { currentMedia != null && !poweredOff }
                ?.let { (it - sliderPosition).coerceAtLeast(0f) }
            val onAmbientSound = onAmbientSoundClick
                ?.takeIf { item.queueInfo?.overlay?.enabled == true && !poweredOff }

            CenteredThreeSlotRow(
                modifier = Modifier.fillMaxWidth(),
                start = {
                    Text(
                        text = sliderPosition.takeIf { currentMedia != null }
                            .formatDuration(DurationUnit.SECONDS)
                            .takeIf { timelineDuration != null } ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                center = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showSpeed) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.controlTint)
                                    .clickable(onClick = onPlaybackSpeedClick)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "${formatDecimal(snapSpeed(playbackSpeed), 2)}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (colors.controlTint.luminance() > 0.5f) {
                                        Color.Black
                                    } else {
                                        Color.White
                                    },
                                )
                            }
                        } else if ((tier != null && !poweredOff) || onAmbientSound == null) {
                            // A hidden badge stays as an invisible placeholder that keeps the
                            // slot height, unless the ambient pill holds the slot by itself.
                            Box(
                                modifier = Modifier
                                    .alpha(if (tier != null && !poweredOff) 1f else 0f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isLq) {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        } else {
                                            colors.controlTint
                                        },
                                    )
                                    .clickable(enabled = tier != null, onClick = onAudioChainClick)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = (tier ?: QualityTier.LQ).name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLq) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        if (colors.controlTint.luminance() > 0.5f) {
                                            Color.Black
                                        } else {
                                            Color.White
                                        }
                                    },
                                )
                            }
                        }
                        if (showChapterToggle) {
                            ChapterProgressPill(
                                enabled = chapterProgressEnabled,
                                tint = colors.controlTint,
                                onChange = onChapterProgressChange,
                            )
                        }
                        onAmbientSound?.let {
                            IconPill(
                                icon = Icons.Default.Waves,
                                contentDescription = stringResource(Res.string.cd_ambient_sound_on),
                                background = colors.controlTint,
                                action = Modifier.clickable(onClick = it),
                            )
                        }
                    }
                },
                end = {
                    val showsTimeLeft = timelineEndLabel == TimelineEndLabel.REMAINING && timeLeft != null
                    val nextLabel = when (timelineEndLabel) {
                        TimelineEndLabel.DURATION -> TimelineEndLabel.REMAINING
                        TimelineEndLabel.REMAINING -> TimelineEndLabel.DURATION
                    }
                    Text(
                        text = when {
                            showsTimeLeft -> "-${timeLeft.formatDuration(DurationUnit.SECONDS)}"
                            else -> currentMedia.takeUnless { poweredOff }
                                ?.let { timelineDuration?.formatDuration(DurationUnit.SECONDS) ?: "\u221E" }
                                ?: ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(
                            enabled = timeLeft != null,
                            onClickLabel = stringResource(
                                when (nextLabel) {
                                    TimelineEndLabel.REMAINING -> Res.string.timeline_show_time_left
                                    TimelineEndLabel.DURATION -> Res.string.timeline_show_duration
                                },
                            ),
                            onClick = { onTimelineEndLabelChange(nextLabel) },
                        ),
                    )
                },
            )
        }

        // Powered off: favorite + transport controls give way to a single power-on button,
        // sized to match the play/pause control.
        if (poweredOff) {
            IconButton(
                modifier = Modifier
                    .tvFocus(playerTvFocusFlow, playerFocusLinks, "play")
                    .tvFocusRing(shape = CircleShape)
                    .size(60.dp),
                onClick = { playerAction(item, PlayerAction.SetPower(true)) },
            ) {
                Icon(
                    modifier = Modifier.size(48.dp),
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = stringResource(Res.string.player_power_on),
                    tint = controlTint,
                )
            }
            return@Column
        }

        // Favorite flag lives on the queue's current Track, not on the lightweight
        // `currentMedia`, so the heart reads from there.
        val currentTrack = item.queueInfo?.currentItem?.track as? AppMediaItem
        val favoriteShown = canFavoriteStream || (currentTrack?.canBeFavorited == true && onFavoriteChange != null)
        val favoriteSlot = 48.dp // Material IconButton size; mirrored by the trailing spacer.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = FULL_PLAYER_HORIZONTAL_PADDING),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canFavoriteStream) {
                // Radio favourite adds the on-air song to the library; the queue's `favorite`
                // flag is the station's, not the song's, so there is no "already favourited"
                // state and the heart always renders un-filled.
                IconButton(
                    modifier = Modifier
                        .size(favoriteSlot)
                        .tvFocus(playerTvFocusFlow, playerFocusLinks, "favorite"),
                    onClick = { onFavoriteStreamClick(item) },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(Res.string.cd_favorite),
                        tint = colors.controlTint,
                    )
                }
            } else if (currentTrack?.canBeFavorited == true && onFavoriteChange != null) {
                PlayerFavoriteButton(
                    item = currentTrack,
                    tint = colors.controlTint,
                    onFavoriteChange = onFavoriteChange,
                    modifier = Modifier
                        .size(favoriteSlot)
                        .tvFocus(playerTvFocusFlow, playerFocusLinks, "favorite"),
                )
            } else {
                Spacer(Modifier.size(favoriteSlot)) // keep controls centered when heart is hidden
            }
            PlayerControls(
                playerData = item,
                playerAction = playerAction,
                mainButtonSize = 60.dp,
                tint = controlTint,
                tvFocusFlow = playerTvFocusFlow,
                leftBoundaryTarget = "favorite".takeIf { favoriteShown },
                rightBoundaryTarget = trailingTarget,
                playUpTarget = playUpTarget,
                chapterProgressEnabled = chapterProgressEnabled,
            )
            // Mirrors the heart slot: lyrics button when available, else "Add bookmark", else a
            // spacer so the transport controls stay centered.
            if (lyricsAvailable) {
                IconButton(
                    modifier = Modifier
                        .size(favoriteSlot)
                        .tvFocus(playerTvFocusFlow, playerFocusLinks, "lyrics"),
                    onClick = onLyricsClick,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lyrics,
                        contentDescription = stringResource(
                            if (item.queueInfo?.currentItem?.track is PodcastEpisode) {
                                Res.string.cd_transcript
                            } else {
                                Res.string.cd_lyrics
                            },
                        ),
                        tint = colors.controlTint,
                    )
                }
            } else if (onAddBookmark != null) {
                IconButton(
                    modifier = Modifier
                        .size(favoriteSlot)
                        .tvFocus(playerTvFocusFlow, playerFocusLinks, "bookmark"),
                    onClick = onAddBookmark,
                ) {
                    Icon(
                        imageVector = Icons.Default.BookmarkAdd,
                        contentDescription = stringResource(Res.string.add_bookmark),
                        tint = colors.controlTint,
                    )
                }
            } else {
                Spacer(Modifier.size(favoriteSlot))
            }
        }
    }
}

private val FULL_PLAYER_HORIZONTAL_PADDING = 16.dp

object FullPlayerSemantics {
    const val ARTWORK_TAG = "FullPlayerArtwork"
}

private val previewPoweredOffColors = PlayerColors(dominant = Color.DarkGray, controlTint = Color.White)

/**
 * The line that replaces the track title while the player renders nothing, or null while it
 * plays. [Player.isPoweredOff] covers both a switched-off device and one the server cannot
 * reach any more, so the two are told apart here to word the label correctly.
 */
@Composable
private fun Player.dormantLabel(): String? = when {
    needsSetup -> stringResource(Res.string.player_needs_setup)
    !isAvailable -> stringResource(Res.string.player_standby)
    isPoweredOff -> stringResource(Res.string.player_powered_off)
    else -> null
}

@Preview
@Composable
private fun CompactPlayerItemPoweredOffPreview() {
    MaterialTheme {
        CompactPlayerItem(
            modifier = Modifier,
            item = PlayerDataFixtures.playerData(canPower = true, isPowered = false),
            colors = previewPoweredOffColors,
            onSelectPlayer = {},
            sendSpinState = null,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun FullPlayerItemPoweredOffPreview() {
    MaterialTheme {
        FullPlayerItem(
            modifier = Modifier,
            item = PlayerDataFixtures.playerData(canPower = true, isPowered = false),
            colors = previewPoweredOffColors,
            playerAction = { _, _ -> },
            onFavoriteChange = null,
            livePositionFlow = null,
        )
    }
}

/** Switches the timeline between the current chapter and the whole audiobook. */
@Composable
private fun ChapterProgressPill(enabled: Boolean, tint: Color, onChange: (Boolean) -> Unit) {
    // Like the quality badge, the pill is filled when on and plain when off.
    val background = if (enabled) tint else MaterialTheme.colorScheme.surfaceVariant
    IconPill(
        icon = vectorResource(Res.drawable.chapter_progress),
        // The switch role reads the on and off state.
        contentDescription = stringResource(Res.string.cd_chapter_progress),
        background = background,
        iconTint = if (enabled) background.contrastingContent() else MaterialTheme.colorScheme.onSurfaceVariant,
        action = Modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

/** An icon badge beside the text badges of the timeline row, with the same height. */
@Composable
private fun IconPill(
    icon: ImageVector,
    contentDescription: String,
    background: Color,
    // The click or toggle; it goes inside the clip, so its ripple keeps the pill shape.
    action: Modifier,
    iconTint: Color = background.contrastingContent(),
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .then(action)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            // As tall as one line of the text badges, at every font scale.
            modifier = Modifier.size(
                with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() },
            ),
            tint = iconTint,
        )
    }
}

private fun Color.contrastingContent(): Color =
    if (luminance() > LIGHT_BACKGROUND_LUMINANCE) Color.Black else Color.White

private const val LIGHT_BACKGROUND_LUMINANCE = 0.5f
