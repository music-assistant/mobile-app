// Compose layout values (sizes, line counts) are visual design tokens.
@file:Suppress("MagicNumber")

package io.music_assistant.client.ui.compose.item

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.AudiobookProgress
import io.music_assistant.client.data.model.client.ItemDescription
import io.music_assistant.client.data.model.client.ItemDescriptionKind
import io.music_assistant.client.data.model.client.ItemText
import io.music_assistant.client.data.model.client.ProviderDetails
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.PlaylistAccessPart
import io.music_assistant.client.data.model.client.items.PlaylistOwnerLine
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.listeningProgress
import io.music_assistant.client.data.model.client.stringResource
import io.music_assistant.client.ui.compose.common.boundedModalSheet
import io.music_assistant.client.utils.TotalDuration
import io.music_assistant.client.utils.toTotalDuration
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.item_description_more
import musicassistantclient.composeapp.generated.resources.item_duration_hours
import musicassistantclient.composeapp.generated.resources.item_duration_hours_minutes
import musicassistantclient.composeapp.generated.resources.item_duration_minutes
import musicassistantclient.composeapp.generated.resources.item_finished
import musicassistantclient.composeapp.generated.resources.item_publisher
import musicassistantclient.composeapp.generated.resources.item_section_about_episode
import musicassistantclient.composeapp.generated.resources.item_section_biography
import musicassistantclient.composeapp.generated.resources.item_section_description
import musicassistantclient.composeapp.generated.resources.item_section_review
import musicassistantclient.composeapp.generated.resources.item_source
import musicassistantclient.composeapp.generated.resources.item_sources
import musicassistantclient.composeapp.generated.resources.item_sources_collapse
import musicassistantclient.composeapp.generated.resources.item_sources_expand
import musicassistantclient.composeapp.generated.resources.item_sources_more
import musicassistantclient.composeapp.generated.resources.item_time_left
import musicassistantclient.composeapp.generated.resources.item_track_count
import musicassistantclient.composeapp.generated.resources.playlist_access_collaborative
import musicassistantclient.composeapp.generated.resources.playlist_access_personal
import musicassistantclient.composeapp.generated.resources.playlist_access_shared
import musicassistantclient.composeapp.generated.resources.playlist_sharing_everyone
import musicassistantclient.composeapp.generated.resources.playlist_sharing_members
import musicassistantclient.composeapp.generated.resources.playlist_sharing_not_shared
import musicassistantclient.composeapp.generated.resources.playlist_sharing_private
import musicassistantclient.composeapp.generated.resources.playlist_sharing_selected
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Between the parts of a facts line, like the web frontend. */
private const val PART_SEPARATOR = " · "
private const val MAX_GENRE_CHIPS = 15
private const val CLAMPED_LINES = 3

/**
 * The facts under the subtitle: the album type, the track count and the total playing time, the
 * playing time of a podcast episode, the publisher of an audiobook and the owner of a playlist.
 * A separate line shows the library accounts selected by [sourceNames]. Tap to see more accounts.
 * The playing time and the time left of an audiobook have their own line. The stored resume
 * position does not change while the page is open.
 * Nothing renders when the item has none.
 */
@Composable
fun ItemFacts(
    item: AppMediaItem,
    playableSummary: PlayableSummary?,
    ownerLine: PlaylistOwnerLine?,
    providerDetails: (String) -> ProviderDetails?,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
) {
    val facts = listOfNotNull(
        (item as? Album)?.albumType?.let { stringResource(it.stringResource()) },
        (item as? Album)?.year?.toString(),
        playableSummary?.let { pluralStringResource(Res.plurals.item_track_count, it.count, it.count) },
        playableSummary?.totalSeconds?.toTotalDuration()?.localized(),
        (item as? PodcastEpisode)?.duration?.takeIf { it > 0 }?.toTotalDuration()?.localized(),
        (item as? Audiobook)?.publisher?.takeIf { it.isNotBlank() }
            ?.let { stringResource(Res.string.item_publisher, it) },
    )
    val sources = item.sourceNames(providerDetails)
    // The time of an audiobook gets its own line after the music services, so it never wraps between them.
    val bookTime = (item as? Audiobook)?.let { book ->
        listOfNotNull(
            book.duration?.takeIf { it > 0 }?.toTotalDuration()?.localized(),
            book.listeningProgress()?.let { progress ->
                when (progress) {
                    AudiobookProgress.Finished -> stringResource(Res.string.item_finished)
                    is AudiobookProgress.Left ->
                        stringResource(Res.string.item_time_left, progress.seconds.toTotalDuration().localized())
                }
            },
        ).takeIf { it.isNotEmpty() }
    }
    val owner = ownerLine?.localized()
    if (facts.isEmpty() && sources.isEmpty() && bookTime == null && owner == null) return

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        facts.takeIf { it.isNotEmpty() }?.let { FactText(it.joinToString(PART_SEPARATOR), textAlign) }
        if (sources.isNotEmpty()) SourceLine(sources, textAlign, item.uri)
        bookTime?.let { FactText(it.joinToString(PART_SEPARATOR), textAlign) }
        owner?.let { FactText(it, textAlign) }
    }
}

@Composable
private fun FactText(text: String, textAlign: TextAlign, modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.fillMaxWidth(),
        text = text,
        textAlign = textAlign,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SourceLine(sources: List<String>, textAlign: TextAlign, uri: String?) {
    if (sources.size == 1) {
        FactText(stringResource(Res.string.item_source, sources.first()), textAlign)
        return
    }

    var expanded by remember(uri, sources) { mutableStateOf(false) }
    val remaining = sources.size - 1
    val names = if (expanded) {
        sources.joinToString(", ")
    } else {
        pluralStringResource(Res.plurals.item_sources_more, remaining, sources.first(), remaining)
    }
    val action = if (expanded) Res.string.item_sources_collapse else Res.string.item_sources_expand
    FactText(
        stringResource(Res.string.item_sources, names),
        textAlign,
        Modifier.clickable(role = Role.Button, onClickLabel = stringResource(action)) { expanded = !expanded }
            .animateContentSize(),
    )
}

/**
 * Prefer available accounts that hold the item in their library, then those with unknown membership.
 * If all deny membership, keep the available sources of the item retained in the Music Assistant library.
 */
internal fun AppMediaItem.sourceNames(providerDetails: (String) -> ProviderDetails?): List<String> {
    val available = takeIf { isLibraryItem }?.providerMappings.orEmpty().filter { it.available }
    return available.filter { it.inLibrary == true }
        .ifEmpty { available.filter { it.inLibrary == null } }
        .ifEmpty { available }
        .mapNotNull { (providerDetails(it.providerInstance) ?: providerDetails(it.providerDomain))?.name }
        .distinct()
}

@Composable
private fun TotalDuration.localized(): String = when {
    hours == 0L -> stringResource(Res.string.item_duration_minutes, minutes)
    minutes == 0L -> stringResource(Res.string.item_duration_hours, hours)
    else -> stringResource(Res.string.item_duration_hours_minutes, hours, minutes)
}

@Composable
private fun PlaylistOwnerLine.localized(): String = when (this) {
    is PlaylistOwnerLine.Owner -> name
    is PlaylistOwnerLine.Access -> parts.map { it.localized() }.joinToString(PART_SEPARATOR)
}

@Composable
private fun PlaylistAccessPart.localized(): String = when (this) {
    PlaylistAccessPart.Personal -> stringResource(Res.string.playlist_access_personal)
    PlaylistAccessPart.Shared -> stringResource(Res.string.playlist_access_shared)
    is PlaylistAccessPart.Owner -> name
    PlaylistAccessPart.OnlyMe -> stringResource(Res.string.playlist_sharing_private)
    PlaylistAccessPart.NotShared -> stringResource(Res.string.playlist_sharing_not_shared)
    is PlaylistAccessPart.SharedWith -> pluralStringResource(Res.plurals.playlist_sharing_selected, count, count)
    PlaylistAccessPart.Members -> stringResource(Res.string.playlist_sharing_members)
    PlaylistAccessPart.Everyone -> stringResource(Res.string.playlist_sharing_everyone)
    PlaylistAccessPart.Collaborative -> stringResource(Res.string.playlist_access_collaborative)
}

/** The genre chips of a library artist or album; a tap opens the genre page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreChips(
    genres: List<Genre>,
    onGenreClick: (Genre) -> Unit,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
) {
    if (genres.isEmpty()) return
    val alignment = if (textAlign == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, alignment),
    ) {
        genres.take(MAX_GENRE_CHIPS).forEach { genre ->
            SuggestionChip(
                onClick = { onGenreClick(genre) },
                label = { Text(genre.name) },
            )
        }
    }
}

private fun ItemDescriptionKind.stringResource(): StringResource = when (this) {
    ItemDescriptionKind.BIOGRAPHY -> Res.string.item_section_biography
    ItemDescriptionKind.REVIEW -> Res.string.item_section_review
    ItemDescriptionKind.DESCRIPTION -> Res.string.item_section_description
    ItemDescriptionKind.ABOUT_EPISODE -> Res.string.item_section_about_episode
}

/**
 * The long text, clamped to a few lines. A text that does not fit shows a "More" label, and a tap
 * calls [onOpen] for the full text ([ItemDescriptionSheet]). A tap on a link opens it in the system
 * browser instead. [accentColor] tints the links and the label.
 */
@Composable
fun ItemDescriptionBlock(
    description: ItemDescription,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    var clamped by remember(description) { mutableStateOf(false) }
    val more = stringResource(Res.string.item_description_more)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = clamped, onClickLabel = more, role = Role.Button, onClick = onOpen)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(description.kind.stringResource()),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = description.text.annotated(accentColor),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = CLAMPED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { clamped = it.hasVisualOverflow },
        )
        if (clamped) {
            Text(
                text = more,
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
            )
        }
    }
}

/**
 * The full text of [description], in a sheet the user can scroll and select from. A tap on a link
 * opens it in the system browser.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDescriptionSheet(
    description: ItemDescription,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        modifier = Modifier.boundedModalSheet(),
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(description.kind.stringResource()),
                style = MaterialTheme.typography.titleLarge,
            )
            SelectionContainer {
                Text(
                    text = description.text.annotated(MaterialTheme.colorScheme.primary),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

/** The text with its links. A link has no listener, so the platform `UriHandler` opens it. */
@Composable
private fun ItemText.annotated(linkColor: Color): AnnotatedString = remember(this, linkColor) {
    val styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    buildAnnotatedString {
        append(text)
        links.forEach { addLink(LinkAnnotation.Url(it.url, styles), it.start, it.end) }
    }
}
