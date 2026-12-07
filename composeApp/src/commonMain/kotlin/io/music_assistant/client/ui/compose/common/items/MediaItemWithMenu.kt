package io.music_assistant.client.ui.compose.common.items

import androidx.compose.runtime.Composable
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.AudioSource
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Podcast
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.RadioStation
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.data.model.client.items.SoundEffect
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.ui.compose.common.providers.ProviderIconFetcher

/** One item of a list of mixed media types, with the menu of its type. */
@Composable
fun MediaItemWithMenu(
    item: AppMediaItem,
    viewMode: ViewMode,
    onNavigateClick: (AppMediaItem) -> Unit,
    onPlayClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    providerIconFetcher: ProviderIconFetcher? = null,
    albumSubtitle: AlbumSubtitle = AlbumSubtitle.ARTISTS,
) {
    when (item) {
        is Artist -> ArtistWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )

        is Album -> AlbumWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            navigateToItem = onNavigateClick,
            onPlayOption = onPlayClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
            subtitle = albumSubtitle,
        )

        is Playlist -> PlaylistWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )

        is Podcast -> PodcastWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )

        is Track -> TrackWithMenu(
            item = item,
            viewMode = viewMode,
            navigateToItem = onNavigateClick,
            onPlayOption = onPlayClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )

        is PodcastEpisode -> PodcastEpisodeWithMenu(
            item = item,
            viewMode = viewMode,
            navigateToItem = onNavigateClick,
            onPlayOption = onPlayClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            progressActions = progressActions,
            providerIconFetcher = providerIconFetcher,
        )

        is Audiobook -> AudiobookWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            progressActions = progressActions,
            providerIconFetcher = providerIconFetcher,
        )

        is Genre -> GenreWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )

        is RadioStation -> RadioWithMenu(
            item = item,
            viewMode = viewMode,
            navigateToItem = onNavigateClick,
            onPlayOption = onPlayClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )

        is MediaCollection -> MediaCollectionWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
        )

        is RecommendationFolder -> FolderWithMenu(
            item = item,
            viewMode = viewMode,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
        )

        is AudioSource -> LiveStreamWithMenu(
            item = item,
            viewMode = viewMode,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )

        is SoundEffect -> LiveStreamWithMenu(
            item = item,
            viewMode = viewMode,
            onPlayOption = onPlayClick,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
        )
    }
}
