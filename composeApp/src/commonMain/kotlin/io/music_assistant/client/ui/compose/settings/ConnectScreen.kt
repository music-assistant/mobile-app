package io.music_assistant.client.ui.compose.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.Defaults
import io.music_assistant.client.api.HomeAssistantAddressException
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.ui.compose.ScreenSemantics
import io.music_assistant.client.ui.compose.common.QrScanner
import io.music_assistant.client.ui.compose.common.TvFocusFlow
import io.music_assistant.client.ui.compose.common.rememberTvFocusFlow
import io.music_assistant.client.ui.compose.common.tvFocus
import io.music_assistant.client.ui.compose.common.tvFocusRing
import io.music_assistant.client.ui.compose.settings.sections.ConnectionSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.DiscoveredServersList
import io.music_assistant.client.ui.compose.settings.sections.KnownServers
import io.music_assistant.client.ui.compose.settings.sections.LogsSection
import io.music_assistant.client.ui.utils.ExperimentalPill
import io.music_assistant.client.ui.utils.isTelevisionDevice
import io.music_assistant.client.ui.utils.toDisplayString
import io.music_assistant.client.utils.LocalNetworkOnboardingResources
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.hasCamera
import io.music_assistant.client.utils.isIpPort
import io.music_assistant.client.utils.isValidBasePath
import io.music_assistant.client.utils.isValidHost
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.delay
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.app_name
import musicassistantclient.composeapp.generated.resources.cd_scan_qr_code
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.common_done
import musicassistantclient.composeapp.generated.resources.mass
import musicassistantclient.composeapp.generated.resources.settings_connect
import musicassistantclient.composeapp.generated.resources.settings_connect_as
import musicassistantclient.composeapp.generated.resources.settings_connect_webrtc
import musicassistantclient.composeapp.generated.resources.settings_connected
import musicassistantclient.composeapp.generated.resources.settings_connecting
import musicassistantclient.composeapp.generated.resources.settings_connecting_remote
import musicassistantclient.composeapp.generated.resources.settings_connecting_to
import musicassistantclient.composeapp.generated.resources.settings_connection_direct
import musicassistantclient.composeapp.generated.resources.settings_connection_experimental
import musicassistantclient.composeapp.generated.resources.settings_connection_method
import musicassistantclient.composeapp.generated.resources.settings_connection_webrtc
import musicassistantclient.composeapp.generated.resources.settings_error_home_assistant_address
import musicassistantclient.composeapp.generated.resources.settings_exit_app
import musicassistantclient.composeapp.generated.resources.settings_port
import musicassistantclient.composeapp.generated.resources.settings_port_home_assistant_hint
import musicassistantclient.composeapp.generated.resources.settings_port_invalid
import musicassistantclient.composeapp.generated.resources.settings_remote_id
import musicassistantclient.composeapp.generated.resources.settings_remote_id_hint
import musicassistantclient.composeapp.generated.resources.settings_remote_id_invalid
import musicassistantclient.composeapp.generated.resources.settings_scan_qr
import musicassistantclient.composeapp.generated.resources.settings_server_base_path
import musicassistantclient.composeapp.generated.resources.settings_server_base_path_hint
import musicassistantclient.composeapp.generated.resources.settings_server_host
import musicassistantclient.composeapp.generated.resources.settings_server_host_invalid
import musicassistantclient.composeapp.generated.resources.settings_ssl_tls
import musicassistantclient.composeapp.generated.resources.settings_webrtc_description
import musicassistantclient.composeapp.generated.resources.settings_webrtc_disclaimer
import musicassistantclient.composeapp.generated.resources.settings_webrtc_info
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.currentKoinScope
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ConnectScreen(onExitApp: () -> Unit) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val savedConnectionInfo by viewModel.savedConnectionInfo.collectAsStateWithLifecycle()
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val connectionHistory by viewModel.connectionHistory.collectAsStateWithLifecycle()
    val localNetworkOnboardingShown by viewModel.localNetworkOnboardingShown
        .collectAsStateWithLifecycle()
    val localNetworkBlocked by viewModel.localNetworkBlocked.collectAsStateWithLifecycle()
    val probeGranted by viewModel.lastLocalNetworkProbeGranted.collectAsStateWithLifecycle()
    val connectAttemptInFlight by viewModel.connectAttemptInFlight
        .collectAsStateWithLifecycle()

    var ipAddress by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(Defaults.PORT.toString()) }
    var isTls by remember { mutableStateOf(false) }
    var basePath by remember { mutableStateOf("") }

    LaunchedEffect(savedConnectionInfo) {
        savedConnectionInfo?.let {
            ipAddress = it.host
            port = it.port.toString()
            isTls = it.isTls
            basePath = it.basePath
        }
    }

    // Track if we've already attempted auto-reconnect
    // Sticky for the screen's lifetime: once the iOS permission is determined,
    // retries no longer wait on the prompt, so suppressing repeats is intended.
    var autoReconnectAttempted by remember { mutableStateOf(false) }

    // Auto-reconnect on error ONLY if user hasn't changed the connection info
    // This prevents auto-reconnect to old server when user is trying to connect to new server
    // Does NOT auto-reconnect when user is using WebRTC (different failure mode)
    val preferredMethod by viewModel.preferredConnectionMethod.collectAsStateWithLifecycle()
    LaunchedEffect(sessionState) {
        val errorState = sessionState as? SessionState.Disconnected.Error
        val connInfo = savedConnectionInfo
        if (errorState != null &&
            !autoReconnectAttempted &&
            preferredMethod != "webrtc"
        ) {
            if (connInfo != null) {
                // Only auto-reconnect if text fields match saved connection info
                // (i.e., user hasn't changed anything)
                val userChangedConnectionInfo =
                    ipAddress != connInfo.host ||
                            port != connInfo.port.toString() ||
                            isTls != connInfo.isTls ||
                            basePath != connInfo.basePath

                if (!userChangedConnectionInfo) {
                    // User is trying to reconnect to same server - auto-retry
                    autoReconnectAttempted = true
                    viewModel.attemptConnection(
                        connInfo.host,
                        connInfo.port.toString(),
                        connInfo.isTls,
                        connInfo.basePath,
                    )
                }
                // If user changed connection info, don't auto-retry - let them manually retry
            } else if (errorState.reason?.let(viewModel::isLikelyLocalNetworkBlocked) == true) {
                // Fresh install (no saved connection): retry once — the first
                // attempt is consumed by the platform permission prompt.
                autoReconnectAttempted = true
                viewModel.attemptConnection(ipAddress, port, isTls, basePath)
            }
        }
    }

    val tvFlow = rememberTvFocusFlow().takeIf { isTelevisionDevice() }
    val isDisconnected = sessionState is SessionState.Disconnected
    // Android TV: land D-pad focus on a control that is not a text field. The cold start of Google
    // TV can clear the first grant, so ask again for a short time.
    LaunchedEffect(tvFlow, isDisconnected) {
        if (isDisconnected) {
            tvFlow?.let { flow ->
                flow.focusedTarget = null
                repeat(CONFIG_FOCUS_RETRIES) {
                    // The user already moved on: leave the focus where it is.
                    if (flow.focusedTarget !in listOf(null, "tabDirect")) return@let
                    flow.requestFocus("tabDirect")
                    delay(CONFIG_FOCUS_RETRY_DELAY)
                }
            }
        }
    }
    val knownServers by viewModel.knownServers.collectAsStateWithLifecycle()
    val exitLinks = mapOf(
        "exitApp" to TvFocusFlow.Links(down = "tabDirect".takeIf { isDisconnected && knownServers.isEmpty() }),
    )

    Scaffold { contentPadding ->
        Column(
            modifier = Modifier.padding(contentPadding).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            IconButton(
                modifier = Modifier.align(Alignment.Start).tvFocus(tvFlow, exitLinks, "exitApp"),
                onClick = onExitApp,
            ) {
                Icon(
                    Icons.Default.Close,
                    stringResource(Res.string.settings_exit_app),
                )
            }

            Column(
                modifier = Modifier.align(Alignment.CenterHorizontally),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(painter = painterResource(Res.drawable.mass), contentDescription = null)
                Text(
                    stringResource(Res.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.testTag(ScreenSemantics.TITLE_TAG),
                )
            }

            when (sessionState) {
                is SessionState.Disconnected -> {
                    LocalNetworkOnboardingCard(
                        resources = viewModel.localNetworkOnboardingResources,
                        visible = viewModel.isLocalNetworkOnboardingVisible(
                            connectionHistory,
                            localNetworkOnboardingShown,
                        ),
                        onGotIt = viewModel::dismissLocalNetworkOnboarding,
                    )
                    KnownServers(viewModel, sessionState)
                    ConnectionMethodTabs(
                        viewModel = viewModel,
                        tvFlow = tvFlow,
                        hasKnownServers = knownServers.isNotEmpty(),
                        ipAddress = ipAddress,
                        port = port,
                        isTls = isTls,
                        onIpAddressChange = { ipAddress = it },
                        onPortChange = { port = it },
                        onTlsChange = { isTls = it },
                        basePath = basePath,
                        onBasePathChange = { basePath = it },
                        onServerSelected = { connection ->
                            ipAddress = connection.host
                            port = connection.port.toString()
                            isTls = connection.isTls
                            basePath = connection.basePath
                            viewModel.attemptConnection(
                                connection.host,
                                connection.port.toString(),
                                connection.isTls,
                                connection.basePath,
                            )
                        },
                        onDirectConnect = {
                            viewModel.attemptConnection(
                                ipAddress.ifBlank { Defaults.URI },
                                port,
                                isTls,
                                basePath,
                            )
                        },
                        directConnectEnabled = ipAddress.ifBlank { Defaults.URI }.isValidHost() &&
                                port.isIpPort() &&
                                basePath.isValidBasePath() &&
                                !connectAttemptInFlight,
                        sessionState = sessionState,
                        localNetworkBlocked = localNetworkBlocked,
                        probeGranted = probeGranted,
                    )
                }

                SessionState.Connecting -> {
                    ConnectingSection(
                        ipAddress = ipAddress.ifBlank { Defaults.URI },
                        port = port,
                        preferredMethod = preferredMethod,
                        onCancel = { viewModel.disconnect() },
                    )
                }

                is SessionState.Reconnecting -> {
                    ConnectingSection(
                        ipAddress = ipAddress.ifBlank { Defaults.URI },
                        port = port,
                        preferredMethod = preferredMethod,
                        onCancel = { viewModel.disconnect() },
                    )
                }

                is SessionState.Connected -> {
                    ConnectionSettingsSection(viewModel)
                }
            }

            LogsSection(showTitle = true)
        }
    }
}

@Composable
private fun LocalNetworkOnboardingCard(
    resources: LocalNetworkOnboardingResources?,
    visible: Boolean,
    onGotIt: () -> Unit,
) {
    if (!visible || resources == null) return
    SettingsSection {
        SettingsSectionTitle(stringResource(resources.title))
        Text(
            text = stringResource(resources.body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.size(12.dp))
        OutlinedButton(onClick = onGotIt, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.common_done))
        }
    }
}

@Composable
private fun ConnectionMethodTabs(
    viewModel: SettingsViewModel,
    tvFlow: TvFocusFlow?,
    hasKnownServers: Boolean,
    ipAddress: String,
    port: String,
    isTls: Boolean,
    onIpAddressChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onTlsChange: (Boolean) -> Unit,
    basePath: String,
    onBasePathChange: (String) -> Unit,
    onServerSelected: (ConnectionInfo) -> Unit,
    onDirectConnect: () -> Unit,
    directConnectEnabled: Boolean,
    sessionState: SessionState,
    localNetworkBlocked: Boolean,
    probeGranted: Boolean?,
) {
    val preferredMethod by viewModel.preferredConnectionMethod.collectAsStateWithLifecycle()
    val selectedTab = if (preferredMethod == "webrtc") 1 else 0
    val webrtcRemoteId by viewModel.webrtcRemoteId.collectAsStateWithLifecycle()
    val clientCertificateAlias by viewModel.clientCertificateAlias.collectAsStateWithLifecycle()

    val directSavedUser = port.toIntOrNull()
        ?.let {
            viewModel.savedUserForDirect(
                ipAddress.ifBlank { Defaults.URI },
                it,
                isTls,
                basePath,
            )
        }
    val discoveredServers by viewModel.discoveredServers.collectAsStateWithLifecycle()
    val tvLinks = buildConfigLinks(
        isDirect = selectedTab == 0,
        hasKnownServers = hasKnownServers,
        hasDiscoveredServers = discoveredServers.isNotEmpty(),
        canConnect = if (selectedTab == 0) directConnectEnabled else RemoteId.isValid(webrtcRemoteId),
        canScanQr = rememberQrScanner() != null,
    )
    val webrtcSavedUser = webrtcRemoteId.takeIf { it.isNotBlank() }?.let(viewModel::savedUserForWebRTC)

    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_connection_method))

        // Tabs
        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { viewModel.setPreferredConnectionMethod("direct") },
                modifier = Modifier.tvFocus(tvFlow, tvLinks, "tabDirect").tvFocusRing(),
                text = { Text(stringResource(Res.string.settings_connection_direct)) },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { viewModel.setPreferredConnectionMethod("webrtc") },
                modifier = Modifier.tvFocus(tvFlow, tvLinks, "tabWebRTC").tvFocusRing(),
                text = {
                    FlowRow(
                        horizontalArrangement = Arrangement.Center,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                        maxItemsInEachRow = 1,
                    ) {
                        Text(stringResource(Res.string.settings_connection_webrtc))
                        ExperimentalPill(stringResource(Res.string.settings_connection_experimental))
                    }
                },
            )
        }

        Spacer(modifier = Modifier.size(16.dp))

        // Tab content
        when (selectedTab) {
            0 -> {
                // Direct connection tab
                val connectAttemptInFlight by viewModel.connectAttemptInFlight.collectAsStateWithLifecycle()
                DiscoveredServersList(
                    servers = discoveredServers,
                    enabled = !connectAttemptInFlight,
                    onSelect = { onServerSelected(it.connection) },
                )
                tvFlow?.let { flow ->
                    DirectConnectionContentTv(
                        configFlow = flow,
                        configLinks = tvLinks,
                        ipAddress = ipAddress,
                        basePath = basePath,
                        port = port,
                        isTls = isTls,
                        savedUser = directSavedUser,
                        onIpAddressChange = onIpAddressChange,
                        onBasePathChange = onBasePathChange,
                        onPortChange = onPortChange,
                        onTlsChange = onTlsChange,
                        onConnect = onDirectConnect,
                        enabled = directConnectEnabled,
                    )
                } ?: DirectConnectionContent(
                    ipAddress = ipAddress,
                    port = port,
                    isTls = isTls,
                    savedUser = directSavedUser,
                    onIpAddressChange = onIpAddressChange,
                    onPortChange = onPortChange,
                    onTlsChange = onTlsChange,
                    basePath = basePath,
                    onBasePathChange = onBasePathChange,
                    onConnect = onDirectConnect,
                    enabled = directConnectEnabled,
                    clientCertificateAlias = clientCertificateAlias,
                    onClientCertificateAliasChange = viewModel::setClientCertificateAlias,
                )
            }

            1 -> {
                // WebRTC connection tab
                tvFlow?.let { flow ->
                    WebRTCConnectionContentTv(
                        configFlow = flow,
                        configLinks = tvLinks,
                        remoteId = webrtcRemoteId,
                        onRemoteIdChange = { viewModel.setWebrtcRemoteId(it.uppercase()) },
                        onConnect = { viewModel.attemptWebRTCConnection(webrtcRemoteId) },
                        sessionState = sessionState,
                        savedUser = webrtcSavedUser,
                    )
                } ?: WebRTCConnectionContent(
                    remoteId = webrtcRemoteId,
                    onRemoteIdChange = { viewModel.setWebrtcRemoteId(it.uppercase()) },
                    onConnect = { viewModel.attemptWebRTCConnection(webrtcRemoteId) },
                    sessionState = sessionState,
                    savedUser = webrtcSavedUser,
                )
            }
        }

        val error = (sessionState as? SessionState.Disconnected.Error)?.reason
        val errorMessage = viewModel.localNetworkErrorGuidance(
            error = error,
            probeGranted = probeGranted,
            locallyBlocked = localNetworkBlocked,
        )?.toDisplayString()
            ?: (error as? HomeAssistantAddressException)
                ?.let { Res.string.settings_error_home_assistant_address.toDisplayString() }
            ?: when {
                error == null -> null
                tvFlow != null -> friendlyConnectionError(error)
                else -> error.message?.toDisplayString()
            }

        if (errorMessage != null) {
            Text(
                errorMessage.string(),
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun DirectConnectionContent(
    ipAddress: String,
    port: String,
    isTls: Boolean,
    savedUser: String?,
    onIpAddressChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onTlsChange: (Boolean) -> Unit,
    basePath: String,
    onBasePathChange: (String) -> Unit,
    onConnect: () -> Unit,
    enabled: Boolean,
    clientCertificateAlias: String?,
    onClientCertificateAliasChange: (String?) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val isHostInvalid = !ipAddress.ifBlank { Defaults.URI }.isValidHost()
    val isPortInvalid = !port.isIpPort()

    // Host input
    TextField(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        value = ipAddress,
        onValueChange = onIpAddressChange,
        label = { Text(stringResource(Res.string.settings_server_host)) },
        placeholder = { Text(Defaults.URI) },
        supportingText = if (isHostInvalid) {
            { Text(stringResource(Res.string.settings_server_host_invalid)) }
        } else {
            null
        },
        isError = isHostInvalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
        ),
        colors = TextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onBackground,
            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
        ),
    )

    // Base path input — for a reverse proxy that serves the server under a sub-path.
    TextField(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        value = basePath,
        onValueChange = onBasePathChange,
        label = { Text(stringResource(Res.string.settings_server_base_path)) },
        placeholder = { Text("/ma") },
        supportingText = { Text(stringResource(Res.string.settings_server_base_path_hint)) },
        isError = !basePath.isValidBasePath(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
        ),
        colors = TextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onBackground,
            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
        ),
    )

    // TLS toggle. A port at the default of the other mode follows the toggle; a custom port stays.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = isTls,
            onCheckedChange = { checked ->
                onTlsChange(checked)
                port.takeIf { it.isBlank() || it == Defaults.port(!checked).toString() }
                    ?.let { onPortChange(Defaults.port(checked).toString()) }
            },
        )
        Text(stringResource(Res.string.settings_ssl_tls))
    }

    // Port input
    TextField(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        value = port,
        onValueChange = onPortChange,
        label = { Text(stringResource(Res.string.settings_port)) },
        placeholder = { Text(Defaults.port(isTls).toString()) },
        supportingText = when {
            isPortInvalid -> {
                { Text(stringResource(Res.string.settings_port_invalid)) }
            }

            port.trim() == Defaults.HOME_ASSISTANT_PORT.toString() -> {
                { Text(stringResource(Res.string.settings_port_home_assistant_hint)) }
            }

            else -> null
        },
        isError = isPortInvalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onBackground,
            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
        ),
    )

    if (isTls) {
        ClientCertificateSetting(
            host = ipAddress.ifBlank { Defaults.URI },
            port = port.toIntOrNull() ?: -1,
            alias = clientCertificateAlias,
            onAliasChange = onClientCertificateAliasChange,
        )
    }

    // Live preview of the address the app will actually contact.
    Text(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        text = ConnectionInfo.previewWsUrl(
            ipAddress.ifBlank { Defaults.URI },
            port,
            isTls,
            basePath,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = onConnect,
        enabled = enabled,
    ) {
        Text(
            savedUser?.let { stringResource(Res.string.settings_connect_as, it) }
                ?: stringResource(Res.string.settings_connect),
        )
    }
}

@Composable
private fun WebRTCConnectionContent(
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
    val focusManager = LocalFocusManager.current

    Text(
        text = stringResource(Res.string.settings_webrtc_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp),
    )

    Text(
        text = stringResource(Res.string.settings_webrtc_disclaimer),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 12.dp),
    )

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Remote ID input field
        TextField(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 8.dp),
            value = remoteId,
            onValueChange = onRemoteIdChange,
            label = { Text(stringResource(Res.string.settings_remote_id)) },
            placeholder = { Text("XXXXXXXX-XXXXX-XXXXX-XXXXXXXX") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    focusManager.clearFocus()
                    if (remoteId.isNotBlank() && !isInvalidRemoteId &&
                        !isConnected && !isConnecting
                    ) {
                        onConnect()
                    }
                },
            ),
            colors = TextFieldDefaults.colors(
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
            ),
            supportingText = {
                Text(
                    text = stringResource(Res.string.settings_remote_id_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            isError = isInvalidRemoteId,
        )

        qrScanner?.let {
            IconButton(onClick = { showQrDialog = true }) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = stringResource(Res.string.cd_scan_qr_code),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    // Validation message
    if (isInvalidRemoteId) {
        Text(
            text = stringResource(Res.string.settings_remote_id_invalid),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }

    // Info text about WebRTC
    Text(
        text = stringResource(Res.string.settings_webrtc_info),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.padding(bottom = 12.dp),
    )

    Button(
        modifier = Modifier.fillMaxWidth(),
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

/** Null on a build without a scanner and on a device without a camera, such as a TV. */
@Composable
internal fun rememberQrScanner(): QrScanner? {
    val koinScope = currentKoinScope()
    return remember(koinScope) { koinScope.getOrNull<QrScanner>() }.takeIf { hasCamera() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QrScanDialog(
    scanner: QrScanner,
    onDismiss: () -> Unit,
    onScanned: (String) -> Unit,
) {
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth().wrapContentHeight()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainer,
                        RoundedCornerShape(corner = CornerSize(12.dp)),
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    style = MaterialTheme.typography.bodyLarge,
                    text = stringResource(Res.string.settings_scan_qr),
                )
                scanner.Preview(
                    modifier = Modifier.heightIn(120.dp, 360.dp),
                    onScanned = onScanned,
                )
                OutlinedButton(
                    modifier = Modifier.align(Alignment.End),
                    onClick = onDismiss,
                ) {
                    Text(stringResource(Res.string.common_cancel))
                }
            }
        },
    )
}

@Composable
private fun ConnectingSection(
    ipAddress: String,
    port: String,
    preferredMethod: String?,
    onCancel: () -> Unit,
) {
    val text = if (preferredMethod == "webrtc") {
        stringResource(Res.string.settings_connecting_remote)
    } else {
        stringResource(Res.string.settings_connecting_to, ipAddress, port)
    }
    SettingsSection {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Res.string.common_cancel))
            }
        }
    }
}

private const val CONFIG_FOCUS_RETRIES = 5
private const val CONFIG_FOCUS_RETRY_DELAY = 250L

internal const val WEB_RTC_URL_PREFIX = "https://app.music-assistant.io/?remote_id="
