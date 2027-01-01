package io.music_assistant.client.ui.compose.common.items

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.ServerProviderManifest
import io.music_assistant.client.data.repository.ProviderMenuActionRefusedException
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.LocalGrantedScopes
import io.music_assistant.client.ui.compose.common.providers.MdiIcon
import io.music_assistant.client.ui.compose.common.providers.ProviderIcon
import io.music_assistant.client.ui.compose.provider.ProviderViewModel
import io.music_assistant.client.ui.utils.ToastState
import io.music_assistant.client.ui.utils.menuHeightBound
import kotlinx.coroutines.launch
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.toast_error_provider_action
import musicassistantclient.composeapp.generated.resources.toast_provider_action_completed
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Runs a provider menu action chosen for [item]. */
interface ProviderMenuActions {
    fun onProviderMenuAction(item: AppMediaItem, choice: ProviderMenuChoice)
}

/** What the long-press menus need to resolve the provider submenus of an item. */
data class ProviderMenuUiState(
    val providers: List<ServerProviderInstance> = emptyList(),
    val manifests: Map<String, ServerProviderManifest> = emptyMap(),
    val hasPlayer: Boolean = false,
)

val LocalProviderMenuState = compositionLocalOf { ProviderMenuUiState() }
val LocalProviderMenuActions = compositionLocalOf<ProviderMenuActions?> { null }

/**
 * Runs a chosen provider action through [ProviderRepository] and shows its outcome: the provider's
 * message (or the generic completed toast), opens an http(s) `open_url` once, and shows a readable
 * error toast for transport failures. A server refusal is already reported by [ErrorMessageBus].
 */
@Composable
fun rememberProviderMenuActions(toastState: ToastState): ProviderMenuActions {
    val providerRepository = koinInject<ProviderRepository>()
    val mainDataSource = koinInject<MainDataSource>()
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val completedText = stringResource(Res.string.toast_provider_action_completed)
    val failedText = stringResource(Res.string.toast_error_provider_action)
    return remember(
        providerRepository,
        mainDataSource,
        uriHandler,
        toastState,
        scope,
        completedText,
        failedText,
    ) {
        object : ProviderMenuActions {
            override fun onProviderMenuAction(item: AppMediaItem, choice: ProviderMenuChoice) {
                val uri = item.uri?.takeIf { it.isNotBlank() } ?: return
                val playerId = if (choice.requiresPlayer) mainDataSource.selectedPlayer?.playerId else null
                if (choice.requiresPlayer && playerId == null) return
                scope.launch {
                    providerRepository.invokeMenuAction(
                        instanceId = choice.instanceId,
                        actionId = choice.actionId,
                        uri = uri,
                        playerId = playerId,
                    ).onSuccess { result ->
                        val message = result?.message?.takeIf { it.isNotBlank() }
                        toastState.showToast(message ?: completedText)
                        val openUrl = result?.openUrl
                        if (openUrl != null && isWebUrl(openUrl)) {
                            runCatching { uriHandler.openUri(openUrl) }
                        }
                    }.onFailure { error ->
                        if (error !is ProviderMenuActionRefusedException) {
                            toastState.showToast(failedText)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Exposes the provider list, their manifests and whether a player is selected via
 * [LocalProviderMenuState]. Provide near the app root, beside the other menu support locals.
 */
@Composable
fun ProvideProviderMenu(content: @Composable () -> Unit) {
    val providerRepository = koinInject<ProviderRepository>()
    val mainDataSource = koinInject<MainDataSource>()
    val providers by providerRepository.providers.collectAsStateWithLifecycle()
    val manifests by providerRepository.manifests.collectAsStateWithLifecycle()
    val selectedPlayerId by mainDataSource.selectedPlayerId.collectAsStateWithLifecycle()
    val players by mainDataSource.playersData.collectAsStateWithLifecycle()
    val hasPlayer = selectedPlayerId != null &&
        (players as? DataState.Data)?.data?.any { it.playerId == selectedPlayerId } == true
    val state = ProviderMenuUiState(
        providers = providers.dataOrNull.orEmpty(),
        manifests = manifests,
        hasPlayer = hasPlayer,
    )
    CompositionLocalProvider(LocalProviderMenuState provides state, content)
}

/**
 * The provider submenus of an item's long-press menu: one entry per provider instance, which
 * opens the entries of that instance. Renders nothing without a provider action or handler.
 * Must be called inside a Material 3 menu container.
 */
@Composable
fun ProviderMenuItems(
    item: AppMediaItem,
    onActionChosen: () -> Unit = {},
) {
    val state = LocalProviderMenuState.current
    val actionsHandler = LocalProviderMenuActions.current ?: return
    val scopes = LocalGrantedScopes.current
    val submenus = remember(item, state, scopes) {
        resolveProviderSubmenus(
            item = item,
            providers = state.providers,
            manifests = state.manifests,
            hasPlayer = state.hasPlayer,
            hasScope = scopes::has,
        )
    }
    if (submenus.isEmpty()) return
    HorizontalDivider()
    submenus.forEach { submenu ->
        ProviderSubmenuItem(submenu, item, actionsHandler, onActionChosen)
    }
}

@Composable
private fun ProviderSubmenuItem(
    submenu: ProviderSubmenu,
    item: AppMediaItem,
    actionsHandler: ProviderMenuActions,
    onActionChosen: () -> Unit,
) {
    var expanded by remember(submenu.instanceId) { mutableStateOf(false) }
    Box {
        DropdownMenuItem(
            text = { Text(submenu.title) },
            onClick = { expanded = true },
            leadingIcon = { ProviderSubmenuIcon(submenu.providerDomain) },
            trailingIcon = {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            },
        )
        DropdownMenu(
            modifier = Modifier.menuHeightBound(),
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            submenu.actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    enabled = action.enabled,
                    onClick = {
                        expanded = false
                        actionsHandler.onProviderMenuAction(item, action.choice)
                        onActionChosen()
                    },
                    leadingIcon = { ProviderActionIcon(action.icon) },
                )
            }
        }
    }
}

@Composable
private fun ProviderSubmenuIcon(domain: String) {
    val providers = koinViewModel<ProviderViewModel>()
    val variant = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) "dark" else "light"
    val icon by remember(providers, domain, variant) {
        providers.getProviderIcon(domain, variant)
    }.collectAsStateWithLifecycle()
    val modifier = Modifier.size(24.dp)
    icon?.let { ProviderIcon(modifier, it, contentDescription = null) }
        ?: Icon(Icons.Default.Extension, contentDescription = null, modifier = modifier)
}

@Composable
private fun ProviderActionIcon(icon: String?) {
    val modifier = Modifier.size(24.dp)
    val fallback = @Composable {
        Icon(Icons.Default.Extension, contentDescription = null, modifier = modifier)
    }
    if (icon != null) {
        MdiIcon(
            name = icon,
            modifier = modifier,
            tint = LocalContentColor.current,
            fallback = fallback,
        )
    } else {
        fallback()
    }
}
