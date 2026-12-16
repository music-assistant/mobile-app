package io.music_assistant.client.ui.compose.common.items

import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.server.ProviderMenuAction
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.ServerProviderManifest

/** What choosing an entry of a provider submenu asks the server to run. */
data class ProviderMenuChoice(
    val instanceId: String,
    val actionId: String,
    val requiresPlayer: Boolean,
)

/** One entry of a provider submenu, already filtered and enabled for a media item. */
data class ProviderMenuActionItem(
    val label: String,
    val icon: String?,
    val enabled: Boolean,
    val choice: ProviderMenuChoice,
)

/** The submenu of one provider instance, named like the instance. */
data class ProviderSubmenu(
    val instanceId: String,
    val providerDomain: String,
    val title: String,
    val actions: List<ProviderMenuActionItem>,
)

private val PLAIN_ICON_PATTERN = Regex("^mdi-[a-z0-9]+(?:-[a-z0-9]+)*$")
private const val MAX_ICON_LENGTH = 64
private val WEB_URL_PATTERN = Regex("^https?://", RegexOption.IGNORE_CASE)

/**
 * The provider submenus a media item's menu offers: one per available instance whose manifest
 * declares at least one action for the item that the user may run, sorted by title. Within an
 * instance the manifest order is kept. An action that requires a player is disabled without one.
 * The item needs a uri to be passed with the action, and an unavailable item gets no submenus.
 */
fun resolveProviderSubmenus(
    item: AppMediaItem,
    providers: List<ServerProviderInstance>,
    manifests: Map<String, ServerProviderManifest>,
    hasPlayer: Boolean,
    hasScope: (String) -> Boolean,
): List<ProviderSubmenu> {
    // The action runs for the item's uri; without one it cannot name the item.
    if (item.uri.isNullOrBlank()) return emptyList()
    if (!item.isOfferedToProviderMenu(providers)) return emptyList()
    return providers
        .filter { it.available }
        .mapNotNull { provider ->
            val manifest = manifests[provider.domain] ?: return@mapNotNull null
            val actions = manifest.menuActions
                .filter { action -> action.offersFor(item, hasScope) }
                .map { action -> action.toItem(provider, hasPlayer) }
            if (actions.isEmpty()) return@mapNotNull null
            ProviderSubmenu(
                instanceId = provider.instanceId,
                providerDomain = provider.domain,
                title = provider.name.trim()
                    .ifEmpty { manifest.name.trim() }
                    .ifEmpty { provider.domain },
                actions = actions,
            )
        }
        .sortedWith(compareBy({ it.title.lowercase() }, { it.instanceId }))
}

/**
 * Whether the item is available for the provider menu, like the web frontend's item check:
 * folders, library collections and genres are always there, external items are looked up by the
 * server, and any other item needs an available provider mapping on an available instance.
 */
private fun AppMediaItem.isOfferedToProviderMenu(providers: List<ServerProviderInstance>): Boolean {
    if (isExternalItem) return true
    return when {
        mediaType == MediaType.FOLDER -> true
        (mediaType == MediaType.COLLECTION || mediaType == MediaType.GENRE) && isLibraryItem -> true
        else -> providerMappings.orEmpty().any { mapping ->
            mapping.available && providers.any { it.instanceId == mapping.providerInstance && it.available }
        }
    }
}

private fun ProviderMenuAction.offersFor(
    item: AppMediaItem,
    hasScope: (String) -> Boolean,
): Boolean {
    if (id.isBlank() || label.isBlank() || scope.isBlank()) return false
    val mediaType = item.mediaType.serverValue
    return mediaTypes.contains(mediaType) && hasScope(scope)
}

private fun ProviderMenuAction.toItem(
    provider: ServerProviderInstance,
    hasPlayer: Boolean,
): ProviderMenuActionItem = ProviderMenuActionItem(
    label = label,
    icon = icon.takeIf(::isPlainProviderMenuIcon),
    enabled = !requiresPlayer || hasPlayer,
    choice = ProviderMenuChoice(
        instanceId = provider.instanceId,
        actionId = id,
        requiresPlayer = requiresPlayer,
    ),
)

/**
 * Whether an icon a manifest declares is a plain material design icon name, which is all the app
 * draws from a manifest.
 */
fun isPlainProviderMenuIcon(icon: String?): Boolean =
    icon != null && icon.length <= MAX_ICON_LENGTH && PLAIN_ICON_PATTERN.matches(icon)

/** Whether a url an action answered may be opened: an http(s) web address, like the web app. */
fun isWebUrl(url: String?): Boolean = url != null && WEB_URL_PATTERN.containsMatchIn(url)
