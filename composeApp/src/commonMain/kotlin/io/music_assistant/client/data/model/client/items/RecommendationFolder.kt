package io.music_assistant.client.data.model.client.items

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import io.music_assistant.client.data.model.client.ImageInfo
import io.music_assistant.client.data.model.client.ImageType
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.Metadata
import io.music_assistant.client.data.model.server.ProviderMapping

data class RecommendationFolder(
    override val itemId: String,
    override val provider: String,
    override val name: String,
    override val sortName: String? = null,
    override val uri: String?,
    override val images: Map<ImageType, ImageInfo>,
    val items: List<AppMediaItem>? = null,
    // BrowseFolder path used to descend one level; null for recommendation folders.
    val path: String? = null,
    // The server marks a folder it can enqueue (with every playable item beneath it); off by default.
    override val isPlayable: Boolean = false,
    // An optional line of context that the server gives a recommendation row; null for browse folders.
    override val subtitle: String? = null,
    // False for a recommendation row that Discover hides until the user shows it (`discover.rows`).
    val enabledByDefault: Boolean = true,
) : AppMediaItem() {
    // No favorite state, so the copy is the item itself.
    override fun withFavorite(favorite: Boolean?) = this
    override val providerMappings: List<ProviderMapping>? = null
    override val metadata: Metadata? = null
    override val favorite: Boolean? = null
    override val mediaType: MediaType = MediaType.FOLDER
    override val defaultIcon = Icons.Default.Folder

    // Browse folders can arrive with a blank name; fall back to the path's last (capitalized) segment.
    override val displayName: String
        get() = name.ifBlank {
            path?.trimEnd('/')?.substringAfterLast('/')
                ?.replaceFirstChar { it.uppercase() }
                .orEmpty()
        }

    // The server prepends a ".." entry that points at the parent level. We have our own back
    // navigation, so a tap on it should pop the stack rather than descend into a new level.
    val isParentLink: Boolean get() = name == PARENT_LINK_NAME

    // The id of the row in `discover.rows`: its uri, which the server builds the same way.
    val discoverRowId: String get() = uri ?: "$provider://folder/$itemId"

    private companion object {
        const val PARENT_LINK_NAME = ".."
    }

    override fun equals(other: Any?): Boolean {
        return other is RecommendationFolder &&
                super.equals(other) &&
                items == other.items &&
                path == other.path &&
                subtitle == other.subtitle &&
                enabledByDefault == other.enabledByDefault
    }

    override fun hashCode(): Int {
        return super.hashCode() + items.hashCode() + path.hashCode() + subtitle.hashCode() +
            enabledByDefault.hashCode()
    }
}
