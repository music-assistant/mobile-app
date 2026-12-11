package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.ConnectionType
import io.music_assistant.client.settings.CurrentServer
import io.music_assistant.client.settings.KnownServer
import io.music_assistant.client.settings.KnownUser
import io.music_assistant.client.ui.compose.common.UnsupportedInstallCard
import io.music_assistant.client.ui.compose.common.menuHeightBound
import io.music_assistant.client.utils.RelativeTime
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.common_delete
import musicassistantclient.composeapp.generated.resources.settings_connect
import musicassistantclient.composeapp.generated.resources.settings_connection
import musicassistantclient.composeapp.generated.resources.settings_connection_direct
import musicassistantclient.composeapp.generated.resources.settings_connection_webrtc
import musicassistantclient.composeapp.generated.resources.settings_forget_server
import musicassistantclient.composeapp.generated.resources.settings_forget_server_message
import musicassistantclient.composeapp.generated.resources.settings_forget_user
import musicassistantclient.composeapp.generated.resources.settings_known_server_connected
import musicassistantclient.composeapp.generated.resources.settings_known_user_sign_in_needed
import musicassistantclient.composeapp.generated.resources.settings_known_user_signed_in
import musicassistantclient.composeapp.generated.resources.settings_other_connections
import musicassistantclient.composeapp.generated.resources.settings_server_options
import musicassistantclient.composeapp.generated.resources.settings_user_options
import musicassistantclient.composeapp.generated.resources.settings_version_info
import musicassistantclient.composeapp.generated.resources.time_ago_days
import musicassistantclient.composeapp.generated.resources.time_ago_hours
import musicassistantclient.composeapp.generated.resources.time_ago_just_now
import musicassistantclient.composeapp.generated.resources.time_ago_minutes
import musicassistantclient.composeapp.generated.resources.time_ago_months
import musicassistantclient.composeapp.generated.resources.time_ago_weeks
import musicassistantclient.composeapp.generated.resources.time_ago_years
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * One server: its name, the connection to use, and its users. A tap on a user connects as that
 * user over the connection of the card. [current] marks the server of the session: it shows its
 * version, a Connected badge and the connection in use, its signed-in user is not a target, and
 * its other connections follow its users, each one a tap target of [onSwitchRoute]. Another
 * server offers its connections in a dropdown. [onForgetServer] is null for a server that cannot
 * be forgotten.
 */
@Composable
internal fun ServerCard(
    server: KnownServer,
    now: Long,
    current: CurrentServer?,
    onConnect: (route: ConnectionHistoryEntry, user: KnownUser?) -> Unit,
    onSwitchRoute: (ConnectionHistoryEntry) -> Unit,
    onForgetUser: (KnownUser) -> Unit,
    onForgetServer: (() -> Unit)?,
    actions: (@Composable RowScope.() -> Unit)?,
) {
    var selectedRoute by remember(server.routes) { mutableStateOf(server.route) }
    val route = current?.route ?: selectedRoute
    val title = server.name ?: route.displayAddress
    val supporting = current?.serverInfo?.let { versionLabel(it.serverVersion, it.schemaVersion) }
        ?: relativeTimeLabel(server.lastUsedAt, now)
    var confirmForget by remember { mutableStateOf(false) }
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Default.Dns, contentDescription = null) },
            headlineContent = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = supporting?.let { { Text(it) } },
            trailingContent = when {
                current != null -> {
                    { StatusBadge(stringResource(Res.string.settings_known_server_connected)) }
                }

                onForgetServer != null -> {
                    {
                        OverflowMenu(
                            description = stringResource(Res.string.settings_server_options),
                            action = stringResource(Res.string.settings_forget_server),
                            onAction = { confirmForget = true },
                        )
                    }
                }

                else -> null
            },
        )
        if (current?.serverInfo?.unsupportedInstall == true) {
            UnsupportedInstallCard(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
        }
        val routeModifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp)
        if (current == null) {
            RouteSelector(
                routes = server.routes,
                selected = route,
                addressInTitle = server.name == null,
                onSelect = { selectedRoute = it },
                modifier = routeModifier,
            )
        } else {
            RouteLine(route, showAddress = server.name != null, modifier = routeModifier)
        }
        server.users.forEach { user ->
            val signedIn = user.userId == current?.signedInUser?.userId
            UserRow(
                user = user,
                now = now,
                hasToken = server.hasToken(user),
                signedIn = signedIn,
                onClick = { onConnect(route, user) }.takeUnless { signedIn },
                onForget = { onForgetUser(user) }.takeUnless { signedIn },
            )
        }
        current?.let {
            OtherRoutes(
                routes = server.routes.filter { other -> other.serverIdentifier != route.serverIdentifier },
                onClick = onSwitchRoute,
            )
        }
        // A server of a version before user rows: it signs in with its saved token, if any.
        if (server.users.isEmpty() && current == null) {
            ListItem(
                modifier = Modifier.clickable { onConnect(route, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null) },
                headlineContent = { Text(stringResource(Res.string.settings_connect)) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            )
        }
        actions?.let {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                content = it,
            )
        }
    }
    if (confirmForget && onForgetServer != null) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(Res.string.settings_forget_server)) },
            text = { Text(stringResource(Res.string.settings_forget_server_message, title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmForget = false
                        onForgetServer()
                    },
                ) { Text(stringResource(Res.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) { Text(stringResource(Res.string.common_cancel)) }
            },
        )
    }
}

/**
 * The connection that a tap on a user uses. A server with one connection shows it as a line,
 * without the address when the title already is the address. A server with more connections
 * offers them in an exposed dropdown menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RouteSelector(
    routes: List<ConnectionHistoryEntry>,
    selected: ConnectionHistoryEntry,
    addressInTitle: Boolean,
    onSelect: (ConnectionHistoryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (routes.size < 2) {
        RouteLine(selected, showAddress = !addressInTitle, modifier = modifier)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected.type.label(),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(stringResource(Res.string.settings_connection)) },
            leadingIcon = { Icon(selected.type.icon, contentDescription = null) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            supportingText = { Text(selected.displayAddress, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(
            modifier = Modifier.menuHeightBound(),
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            routes.forEach { route ->
                val isSelected = route.serverIdentifier == selected.serverIdentifier
                DropdownMenuItem(
                    text = { RouteLabel(route, showAddress = true) },
                    leadingIcon = { Icon(route.type.icon, contentDescription = null) },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        onSelect(route)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** One connection as a line: not a target. */
@Composable
private fun RouteLine(route: ConnectionHistoryEntry, showAddress: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(route.type.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        RouteLabel(route, showAddress = showAddress)
    }
}

/** The other connections of the current server under a subheader, one tap target each. */
@Composable
private fun OtherRoutes(routes: List<ConnectionHistoryEntry>, onClick: (ConnectionHistoryEntry) -> Unit) {
    if (routes.isEmpty()) return
    Text(
        text = stringResource(Res.string.settings_other_connections),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    routes.forEach { route ->
        ListItem(
            modifier = Modifier.clickable { onClick(route) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(route.type.icon, contentDescription = null) },
            headlineContent = { Text(route.type.label()) },
            supportingContent = { Text(route.displayAddress, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        )
    }
}

@Composable
private fun RouteLabel(route: ConnectionHistoryEntry, showAddress: Boolean) {
    Column {
        Text(route.type.label(), style = MaterialTheme.typography.bodyMedium)
        if (showAddress) {
            Text(
                text = route.displayAddress,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * One user of a server. [onClick] is null for the signed-in user, who has a badge instead of
 * the time. [onForget] is null for the signed-in user too.
 */
@Composable
private fun UserRow(
    user: KnownUser,
    now: Long,
    hasToken: Boolean,
    signedIn: Boolean,
    onClick: (() -> Unit)?,
    onForget: (() -> Unit)?,
) {
    val details = listOfNotNull(
        user.role,
        relativeTimeLabel(user.lastUsedAt, now).takeUnless { signedIn },
        stringResource(Res.string.settings_known_user_sign_in_needed).takeUnless { hasToken || signedIn },
    ).joinToString(SEPARATOR)
    ListItem(
        modifier = onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { UserAvatar(user) },
        headlineContent = { Text(user.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (details.isNotEmpty()) Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (signedIn) StatusBadge(stringResource(Res.string.settings_known_user_signed_in))
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                onForget?.let {
                    OverflowMenu(
                        description = stringResource(Res.string.settings_user_options),
                        action = stringResource(Res.string.settings_forget_user),
                        onAction = it,
                    )
                }
                if (onClick != null) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
        },
    )
}

/** The initial of the user on a container color that the user id picks, so users differ at a glance. */
@Composable
private fun UserAvatar(user: KnownUser) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (user.userId.hashCode().mod(AVATAR_COLORS)) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Box(
        modifier = Modifier.size(40.dp).clip(CircleShape).background(container),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = user.name.firstOrNull()?.uppercase().orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            color = content,
        )
    }
}

/** A state, not an action: a tonal label without a click target. */
@Composable
private fun StatusBadge(text: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
            )
        }
    }
}

/** The ⋮ button with one destructive entry. */
@Composable
private fun OverflowMenu(description: String, action: String, onAction: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = description)
        }
        DropdownMenu(
            modifier = Modifier.menuHeightBound(),
            expanded = open,
            onDismissRequest = { open = false },
        ) {
            DropdownMenuItem(
                text = { Text(action) },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = {
                    open = false
                    onAction()
                },
            )
        }
    }
}

private val ConnectionType.icon: ImageVector
    get() = when (this) {
        ConnectionType.DIRECT -> Icons.Default.Lan
        ConnectionType.WEBRTC -> Icons.Default.Public
    }

@Composable
private fun ConnectionType.label(): String = stringResource(
    when (this) {
        ConnectionType.DIRECT -> Res.string.settings_connection_direct
        ConnectionType.WEBRTC -> Res.string.settings_connection_webrtc
    },
)

@Composable
private fun versionLabel(version: String?, schema: Int?): String? =
    version?.let { stringResource(Res.string.settings_version_info, it, schema?.toString().orEmpty()) }

/** Null for a row of a version before the time was recorded. */
@Composable
private fun relativeTimeLabel(then: Long, now: Long): String? {
    if (then <= 0L) return null
    val time = RelativeTime.between(then, now)
    val plural = when (time.unit) {
        RelativeTime.Unit.JUST_NOW -> return stringResource(Res.string.time_ago_just_now)
        RelativeTime.Unit.MINUTES -> Res.plurals.time_ago_minutes
        RelativeTime.Unit.HOURS -> Res.plurals.time_ago_hours
        RelativeTime.Unit.DAYS -> Res.plurals.time_ago_days
        RelativeTime.Unit.WEEKS -> Res.plurals.time_ago_weeks
        RelativeTime.Unit.MONTHS -> Res.plurals.time_ago_months
        RelativeTime.Unit.YEARS -> Res.plurals.time_ago_years
    }
    return pluralStringResource(plural, time.count, time.count)
}

private const val SEPARATOR = " · "
private const val AVATAR_COLORS = 3
