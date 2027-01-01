package io.music_assistant.client.ui.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.music_assistant.client.api.Defaults
import io.music_assistant.client.ui.compose.common.TvFocusFlow
import io.music_assistant.client.ui.compose.common.TvFocusFlow.Links
import io.music_assistant.client.ui.compose.common.TvPreferenceRow
import io.music_assistant.client.ui.compose.common.TvTextEditorDialog
import io.music_assistant.client.ui.utils.DisplayString
import io.music_assistant.client.ui.utils.toDisplayString
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.isIpPort
import io.music_assistant.client.utils.isValidBasePath
import io.music_assistant.client.utils.isValidHost
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.delay
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_scan_qr_code
import musicassistantclient.composeapp.generated.resources.connection_error_generic
import musicassistantclient.composeapp.generated.resources.connection_error_lost
import musicassistantclient.composeapp.generated.resources.connection_error_timeout
import musicassistantclient.composeapp.generated.resources.connection_error_tls
import musicassistantclient.composeapp.generated.resources.connection_error_unreachable
import musicassistantclient.composeapp.generated.resources.connection_error_webrtc
import musicassistantclient.composeapp.generated.resources.settings_connect
import musicassistantclient.composeapp.generated.resources.settings_connect_as
import musicassistantclient.composeapp.generated.resources.settings_connect_webrtc
import musicassistantclient.composeapp.generated.resources.settings_connected
import musicassistantclient.composeapp.generated.resources.settings_connecting
import musicassistantclient.composeapp.generated.resources.settings_port
import musicassistantclient.composeapp.generated.resources.settings_remote_id
import musicassistantclient.composeapp.generated.resources.settings_remote_id_invalid
import musicassistantclient.composeapp.generated.resources.settings_server_base_path
import musicassistantclient.composeapp.generated.resources.settings_server_host
import musicassistantclient.composeapp.generated.resources.settings_ssl_tls
import org.jetbrains.compose.resources.stringResource

// A dialog is its own window, so once it closes the platform does not restore D-pad focus to the
// row that opened it. Wait for the window to tear down before re-requesting focus.
private const val DIALOG_CLOSE_FOCUS_DELAY = 150L

/**
 * D-pad links of the connect form, in on-screen order. A link is null, which leaves the move to the
 * geometric focus search, where the neighbour is a list of servers or a disabled button.
 */
fun buildConfigLinks(
    isDirect: Boolean,
    hasKnownServers: Boolean,
    hasDiscoveredServers: Boolean,
    canConnect: Boolean,
    canScanQr: Boolean,
): Map<String, TvFocusFlow.Links> = buildMap {
    val firstField = if (isDirect) "host" else "remoteId"
    val serversBeforeForm = isDirect && hasDiscoveredServers
    val aboveTabs = "exitApp".takeUnless { hasKnownServers }
    val belowTabs = firstField.takeUnless { serversBeforeForm }
    val aboveForm = (if (isDirect) "tabDirect" else "tabWebRTC").takeUnless { serversBeforeForm }
    val connect = "connect".takeIf { canConnect }

    put("exitApp", TvFocusFlow.Links(down = "tabDirect".takeUnless { hasKnownServers }))
    put("tabDirect", TvFocusFlow.Links(up = aboveTabs, right = "tabWebRTC", down = belowTabs))
    put("tabWebRTC", TvFocusFlow.Links(up = aboveTabs, left = "tabDirect", down = belowTabs))
    if (isDirect) {
        put("host", TvFocusFlow.Links(up = aboveForm, down = "basePath"))
        put("basePath", TvFocusFlow.Links(up = "host", down = "port"))
        put("port", TvFocusFlow.Links(up = "basePath", down = "tls"))
        put("tls", TvFocusFlow.Links(up = "port", down = connect))
        put("connect", TvFocusFlow.Links(up = "tls"))
    } else {
        val scanQr = "scanQr".takeIf { canScanQr }
        put("remoteId", TvFocusFlow.Links(up = aboveForm, down = connect ?: scanQr))
        put("connect", TvFocusFlow.Links(up = "remoteId", right = scanQr))
        put("scanQr", TvFocusFlow.Links(up = "remoteId", left = connect))
    }
}

/**
 * TV variant of [DirectConnectionContent]: the host/port fields become "label + value" rows
 * ([TvPreferenceRow]) that open the full-window editor dialog ([TvTextEditorDialog]) when
 * selected, so the form needs no inline text fields and fits any TV screen without scrolling.
 */
@Composable
fun DirectConnectionContentTv(
    configFlow: TvFocusFlow,
    configLinks: Map<String, TvFocusFlow.Links>,
    ipAddress: String,
    basePath: String,
    port: String,
    isTls: Boolean,
    savedUser: String?,
    onIpAddressChange: (String) -> Unit,
    onBasePathChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onTlsChange: (Boolean) -> Unit,
    onConnect: () -> Unit,
    enabled: Boolean,
) {
    var editing by remember { mutableStateOf<String?>(null) }
    var returnTo by remember { mutableStateOf("host") }
    // Set when a dialog opens; the LaunchedEffect below then knows to re-land focus after it
    // closes, without stealing focus from the tabs on the form's first composition.
    var dialogWasOpen by remember { mutableStateOf(false) }

    if (editing != null) {
        val editor = when (editing) {
            "host" -> TvEditorSpec(
                title = stringResource(Res.string.settings_server_host),
                initialValue = ipAddress,
                keyboardType = KeyboardType.Text,
                validate = { it.isBlank() || it.isValidHost() },
                onSave = onIpAddressChange,
            )

            "basePath" -> TvEditorSpec(
                title = stringResource(Res.string.settings_server_base_path),
                initialValue = basePath,
                keyboardType = KeyboardType.Text,
                validate = String::isValidBasePath,
                onSave = onBasePathChange,
            )

            "port" -> TvEditorSpec(
                title = stringResource(Res.string.settings_port),
                initialValue = port,
                keyboardType = KeyboardType.Number,
                validate = { it.isEmpty() || it.isIpPort() },
                onSave = { onPortChange(it.ifEmpty { Defaults.port(isTls).toString() }) },
            )

            else -> null
        }
        if (editor != null) {
            dialogWasOpen = true
            TvTextEditorDialog(
                title = editor.title,
                initialValue = editor.initialValue,
                keyboardType = editor.keyboardType,
                validate = editor.validate,
                onConfirm = { value ->
                    editor.onSave(value)
                    returnTo = editing ?: "host"
                    editing = null
                },
                onDismiss = {
                    returnTo = editing ?: "host"
                    editing = null
                },
            )
        }
    }

    // The dialog is its own window, so once it closes put D-pad focus back on the row that opened
    // it (the platform does not restore it for us).
    LaunchedEffect(editing) {
        if (editing == null && dialogWasOpen) {
            dialogWasOpen = false
            delay(DIALOG_CLOSE_FOCUS_DELAY)
            configFlow.requestFocus(returnTo)
        }
    }

    TvPreferenceRow(
        label = stringResource(Res.string.settings_server_host),
        value = ipAddress.ifBlank { Defaults.URI },
        onClick = { editing = "host" },
        focusModifier = configFlow.modifierFor("host", configLinks.getValue("host"))
            .testTag("Config-Host"),
    )
    TvPreferenceRow(
        label = stringResource(Res.string.settings_server_base_path),
        value = basePath.ifBlank { null },
        onClick = { editing = "basePath" },
        focusModifier = configFlow.modifierFor("basePath", configLinks.getValue("basePath"))
            .testTag("Config-BasePath"),
    )
    TvPreferenceRow(
        label = stringResource(Res.string.settings_port),
        value = port.ifBlank { Defaults.port(isTls).toString() },
        onClick = { editing = "port" },
        focusModifier = configFlow.modifierFor("port", configLinks.getValue("port"))
            .testTag("Config-Port"),
    )

    // TLS toggle
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = isTls,
            // A port at the default of the other mode follows the toggle; a custom port stays.
            onCheckedChange = { checked ->
                onTlsChange(checked)
                port.takeIf { it.isBlank() || it == Defaults.port(!checked).toString() }
                    ?.let { onPortChange(Defaults.port(checked).toString()) }
            },
            modifier = configFlow.modifierFor("tls", configLinks.getValue("tls"))
                .testTag("Config-Tls"),
        )
        Text(stringResource(Res.string.settings_ssl_tls))
    }

    Button(
        modifier = configFlow.modifierFor("connect", configLinks.getValue("connect"))
            .testTag("Config-Connect")
            .fillMaxWidth(),
        onClick = onConnect,
        enabled = enabled,
    ) {
        Text(
            savedUser?.let { stringResource(Res.string.settings_connect_as, it) }
                ?: stringResource(Res.string.settings_connect),
        )
    }
}

/**
 * TV variant of [WebRTCConnectionContent]: the remote-ID field becomes a [TvPreferenceRow] that
 * opens the full-window editor dialog ([TvTextEditorDialog]) when selected, so the tab needs no
 * inline text field and fits any TV screen without scrolling.
 */
@Composable
fun WebRTCConnectionContentTv(
    configFlow: TvFocusFlow,
    configLinks: Map<String, TvFocusFlow.Links>,
    remoteId: String,
    onRemoteIdChange: (String) -> Unit,
    onConnect: () -> Unit,
    sessionState: SessionState,
    savedUser: String?,
) {
    val isInvalidRemoteId = remoteId.isNotBlank() && !RemoteId.isValid(remoteId)
    val isConnected = sessionState is SessionState.Connected.WebRTC
    val isConnecting = sessionState is SessionState.Connecting
    var showQrDialog by remember { mutableStateOf(false) }
    val qrScanner = rememberQrScanner()

    var editing by remember { mutableStateOf<String?>(null) }
    var dialogWasOpen by remember { mutableStateOf(false) }

    if (editing != null) {
        dialogWasOpen = true
        TvTextEditorDialog(
            title = stringResource(Res.string.settings_remote_id),
            initialValue = remoteId,
            keyboardType = KeyboardType.Text,
            validate = { true },
            onConfirm = { value ->
                onRemoteIdChange(value)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }

    LaunchedEffect(editing) {
        if (editing == null && dialogWasOpen) {
            dialogWasOpen = false
            delay(DIALOG_CLOSE_FOCUS_DELAY)
            configFlow.requestFocus("remoteId")
        }
    }

    TvPreferenceRow(
        label = stringResource(Res.string.settings_remote_id),
        value = remoteId.ifBlank { "XXXXXXXX-XXXXX-XXXXX-XXXXXXXX" },
        onClick = { editing = "remoteId" },
        focusModifier = configFlow.modifierFor("remoteId", configLinks.getValue("remoteId"))
            .testTag("Config-RemoteId"),
    )
    if (isInvalidRemoteId) {
        Text(
            text = stringResource(Res.string.settings_remote_id_invalid),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            modifier = configFlow.modifierFor("connect", configLinks.getValue("connect"))
                .testTag("Config-Connect")
                .weight(1f),
            onClick = onConnect,
            enabled = remoteId.isNotBlank() && !isInvalidRemoteId && !isConnected && !isConnecting,
        ) {
            Text(
                when {
                    isConnected -> stringResource(Res.string.settings_connected)
                    isConnecting -> stringResource(Res.string.settings_connecting)
                    savedUser != null -> stringResource(Res.string.settings_connect_as, savedUser)
                    else -> stringResource(Res.string.settings_connect_webrtc)
                },
            )
        }
        qrScanner?.let {
            IconButton(
                onClick = { showQrDialog = true },
                modifier = configFlow.modifierFor("scanQr", configLinks.getValue("scanQr")),
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = stringResource(Res.string.cd_scan_qr_code),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    qrScanner?.takeIf { showQrDialog }?.let { scanner ->
        QrScanDialog(
            scanner = scanner,
            onDismiss = { showQrDialog = false },
            onScanned = { scannedText ->
                onRemoteIdChange(
                    (scannedText.indexOf(WEB_RTC_URL_PREFIX) + WEB_RTC_URL_PREFIX.length)
                        .takeIf { it < scannedText.length }
                        ?.let { scannedText.substring(it) }
                        ?: scannedText,
                )
                showQrDialog = false
            },
        )
    }
}

/**
 * Map a raw connect failure to wording a user can act on. Transport and watchdog
 * errors surface technical strings ("Connect timed out after 30000ms", Ktor's
 * "Connection refused" / TLS / DNS exceptions), so the settings screen shows a
 * friendly line instead. Matching is on message content only to stay
 * platform-agnostic; unknown failures fall back to a generic message.
 */
internal fun friendlyConnectionError(error: Throwable): DisplayString {
    val message = error.message?.lowercase() ?: ""
    return when {
        message.contains("timed out") || message.contains("timeout") ->
            Res.string.connection_error_timeout.toDisplayString()
        message.contains("refused") || message.contains("failed to connect") ||
            message.contains("unable to connect") || message.contains("resolve host") ||
            message.contains("unknown host") || message.contains("no route to host") ->
            Res.string.connection_error_unreachable.toDisplayString()
        message.contains("ssl") || message.contains("tls") || message.contains("certificate") ||
            message.contains("trust anchor") || message.contains("cleartext") ->
            Res.string.connection_error_tls.toDisplayString()
        message.contains("webrtc") || message.contains("signaling") ||
            message.contains("remote id") || message.contains("ice") ->
            Res.string.connection_error_webrtc.toDisplayString()
        message.contains("reconnect") || message.contains("recovery machinery") ||
            message.contains("connection lost") ->
            Res.string.connection_error_lost.toDisplayString()
        else -> Res.string.connection_error_generic.toDisplayString()
    }
}

private data class TvEditorSpec(
    val title: String,
    val initialValue: String,
    val keyboardType: KeyboardType,
    val validate: (String) -> Boolean,
    val onSave: (String) -> Unit,
)
