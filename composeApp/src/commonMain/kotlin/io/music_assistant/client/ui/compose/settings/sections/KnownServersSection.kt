package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.KnownServer
import io.music_assistant.client.settings.KnownUser
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.utils.RelativeTime
import io.music_assistant.client.utils.currentTimeMillis
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.common_delete
import musicassistantclient.composeapp.generated.resources.settings_forget_server
import musicassistantclient.composeapp.generated.resources.settings_forget_server_message
import musicassistantclient.composeapp.generated.resources.settings_forget_user
import musicassistantclient.composeapp.generated.resources.settings_known_server_connected
import musicassistantclient.composeapp.generated.resources.settings_known_servers
import musicassistantclient.composeapp.generated.resources.settings_known_user_sign_in_needed
import musicassistantclient.composeapp.generated.resources.settings_known_user_signed_in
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
 * The servers that the app signed in to, with their users. A tap on a server connects as its
 * most recent user. A tap on a user connects as that user. Nothing shows while the list is empty.
 */
@Composable
fun KnownServersSection(
    servers: List<KnownServer>,
    connectedServerId: String?,
    signedInUserId: String?,
    onConnect: (route: ConnectionHistoryEntry, user: KnownUser?) -> Unit,
    onForgetUser: (KnownServer, KnownUser) -> Unit,
    onForgetServer: (KnownServer) -> Unit,
) {
    if (servers.isEmpty()) return
    val now = remember(servers) { currentTimeMillis() }
    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_known_servers))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            servers.forEach { server ->
                val isConnected = server.serverId == connectedServerId
                KnownServerCard(
                    server = server,
                    now = now,
                    isConnected = isConnected,
                    signedInUserId = signedInUserId.takeIf { isConnected },
                    onConnect = onConnect,
                    onForgetUser = { onForgetUser(server, it) },
                    onForgetServer = { onForgetServer(server) },
                )
            }
        }
    }
}

@Composable
private fun KnownServerCard(
    server: KnownServer,
    now: Long,
    isConnected: Boolean,
    signedInUserId: String?,
    onConnect: (route: ConnectionHistoryEntry, user: KnownUser?) -> Unit,
    onForgetUser: (KnownUser) -> Unit,
    onForgetServer: () -> Unit,
) {
    var route by remember(server.routes) { mutableStateOf(server.route) }
    var confirmForget by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onConnect(route, null) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Text(
                    text = server.name ?: route.displayAddress,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // The address repeats the title when the server has no name and one address.
                if (server.name != null && server.routes.size == 1) {
                    SupportingText(route.displayAddress)
                }
                SupportingText(
                    listOfNotNull(
                        stringResource(Res.string.settings_known_server_connected).takeIf { isConnected },
                        relativeTimeLabel(server.lastUsedAt, now),
                    ).joinToString(SEPARATOR),
                )
            }
            // The connected server cannot be forgotten: every `Authenticated` emission saves it
            // again, with its user and its token.
            if (!isConnected) {
                IconButton(onClick = { confirmForget = true }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.settings_forget_server),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (server.routes.size > 1) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                server.routes.forEach { candidate ->
                    FilterChip(
                        selected = candidate == route,
                        onClick = { route = candidate },
                        label = { Text(candidate.displayAddress, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
        server.users.forEach { user ->
            KnownUserRow(
                user = user,
                now = now,
                hasToken = server.hasToken(user),
                isSignedIn = user.userId == signedInUserId,
                onConnect = { onConnect(route, user) },
                onForget = { onForgetUser(user) },
            )
        }
    }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(Res.string.settings_forget_server)) },
            text = {
                Text(stringResource(Res.string.settings_forget_server_message, server.name ?: route.displayAddress))
            },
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

@Composable
private fun KnownUserRow(
    user: KnownUser,
    now: Long,
    hasToken: Boolean,
    isSignedIn: Boolean,
    onConnect: () -> Unit,
    onForget: () -> Unit,
) {
    val details = listOfNotNull(
        user.role,
        relativeTimeLabel(user.lastUsedAt, now),
        stringResource(Res.string.settings_known_user_sign_in_needed).takeUnless { hasToken },
    ).joinToString(SEPARATOR)
    ListItem(
        modifier = Modifier.clickable(onClick = onConnect),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(user.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(details) },
        trailingContent = {
            if (isSignedIn) {
                Text(
                    text = stringResource(Res.string.settings_known_user_signed_in),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                IconButton(onClick = onForget) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.settings_forget_user),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@Composable
private fun SupportingText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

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
