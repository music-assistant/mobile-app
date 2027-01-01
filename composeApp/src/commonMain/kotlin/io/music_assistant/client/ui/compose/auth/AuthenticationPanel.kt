package io.music_assistant.client.ui.compose.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.auth.AuthState
import io.music_assistant.client.data.model.server.AuthProvider
import io.music_assistant.client.ui.compose.common.TvFocusFlow
import io.music_assistant.client.ui.compose.common.TvTextInputGuard
import io.music_assistant.client.ui.compose.common.rememberTvFocusFlow
import io.music_assistant.client.ui.compose.common.tvFocus
import io.music_assistant.client.ui.compose.common.tvFocusRing
import io.music_assistant.client.ui.compose.common.tvSelectToEdit
import io.music_assistant.client.ui.utils.isTelevisionDevice
import kotlinx.coroutines.delay
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_authenticating
import musicassistantclient.composeapp.generated.resources.auth_authorize_ha
import musicassistantclient.composeapp.generated.resources.auth_hide_password
import musicassistantclient.composeapp.generated.resources.auth_hide_token
import musicassistantclient.composeapp.generated.resources.auth_loading_providers
import musicassistantclient.composeapp.generated.resources.auth_login
import musicassistantclient.composeapp.generated.resources.auth_password
import musicassistantclient.composeapp.generated.resources.auth_retry_providers
import musicassistantclient.composeapp.generated.resources.auth_show_password
import musicassistantclient.composeapp.generated.resources.auth_show_token
import musicassistantclient.composeapp.generated.resources.auth_sign_in_with
import musicassistantclient.composeapp.generated.resources.auth_sign_in_with_password_or_token
import musicassistantclient.composeapp.generated.resources.auth_token
import musicassistantclient.composeapp.generated.resources.auth_token_hint
import musicassistantclient.composeapp.generated.resources.auth_use_password
import musicassistantclient.composeapp.generated.resources.auth_use_token
import musicassistantclient.composeapp.generated.resources.auth_username
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AuthenticationPanel(
    viewModel: AuthenticationViewModel = koinViewModel(),
    modifier: Modifier = Modifier,
) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    // Shown while the error is the current state. A new login attempt replaces it. A retry of
    // the provider load and a reconnect replace it too, unless a browser sign-in was refused.
    val loginError = (authState as? AuthState.Error)?.message?.string()
    val (tabs, others) = providers.partition { it.type == "builtin" || it.type == "homeassistant" }

    var selectedTab by remember(key1 = providers) { mutableIntStateOf(0) }
    var useToken by remember { mutableStateOf(false) }

    val tvFlow = rememberTvFocusFlow().takeIf { isTelevisionDevice() }
    val tvLinks = buildAuthLinks(tabs.map { it.type }, tabs.getOrNull(selectedTab)?.type, useToken)
    LaunchedEffect(tvFlow, tabs.isNotEmpty()) {
        if (tabs.isNotEmpty()) {
            tvFlow?.let { flow ->
                flow.focusedTarget = null
                repeat(AUTH_FOCUS_RETRIES) {
                    // The user already moved on: leave the focus where it is.
                    if (flow.focusedTarget !in listOf(null, tabs.first().type)) return@let
                    flow.requestFocus(tabs.first().type)
                    delay(AUTH_FOCUS_RETRY_DELAY)
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (tabs.isNotEmpty()) {
            // Provider tabs
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
            ) {
                tabs.forEachIndexed { index, provider ->
                    when (provider.type) {
                        "builtin" -> Tab(
                            selected = index == selectedTab,
                            onClick = { selectedTab = index },
                            modifier = Modifier.tvFocus(tvFlow, tvLinks, provider.type).tvFocusRing(),
                            text = {
                                Text("Music Assistant")
                            },
                        )

                        "homeassistant" -> Tab(
                            selected = index == selectedTab,
                            onClick = { selectedTab = index },
                            modifier = Modifier.tvFocus(tvFlow, tvLinks, provider.type).tvFocusRing(),
                            text = {
                                Text("Home Assistant")
                            },
                        )

                        else -> Unit
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Show provider-specific UI
            tabs.getOrNull(selectedTab)?.let { provider ->
                when (provider.type) {
                    "builtin" -> BuiltinAuthForm(
                        viewModel,
                        provider,
                        useToken = useToken,
                        onUseTokenChange = { useToken = it },
                        authFlow = tvFlow,
                        authLinks = tvLinks,
                    )
                    "homeassistant" -> Button(
                        modifier = Modifier.tvFocus(tvFlow, tvLinks, "authorize").fillMaxWidth(),
                        onClick = { viewModel.login(provider) },
                        enabled = authState !is AuthState.Loading,
                    ) {
                        Text(stringResource(Res.string.auth_authorize_ha))
                    }

                    else -> Unit
                }
            }
        }

        others.filter { it.requiresRedirect }.forEach { provider ->
            Button(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                onClick = { viewModel.login(provider) },
                enabled = authState !is AuthState.Loading,
            ) {
                Text(stringResource(Res.string.auth_sign_in_with, provider.name ?: provider.id))
            }
        }

        if (providers.hidesPasswordForm()) {
            TextButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = viewModel::showPasswordForm,
            ) {
                Text(stringResource(Res.string.auth_sign_in_with_password_or_token))
            }
        }

        if (providers.isEmpty()) {
            // No providers loaded yet - show loading or retry
            Text(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                text = stringResource(Res.string.auth_loading_providers),
                textAlign = TextAlign.Center,
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.loadProviders() },
            ) {
                Text(stringResource(Res.string.auth_retry_providers))
            }
        }

        // Show loading state
        if (authState is AuthState.Loading) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(Res.string.auth_authenticating),
                textAlign = TextAlign.Center,
            )
        }

        loginError?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = it,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private const val AUTH_FOCUS_RETRIES = 5
private const val AUTH_FOCUS_RETRY_DELAY = 250L

/** Android TV: the D-pad links between the provider tabs and the form of the selected one. */
private fun buildAuthLinks(
    tabs: List<String>,
    selectedTab: String?,
    useToken: Boolean,
): Map<String, TvFocusFlow.Links> = buildMap {
    val firstField = when {
        selectedTab != "builtin" -> "authorize"
        useToken -> "token"
        else -> "username"
    }
    tabs.forEachIndexed { index, tab ->
        put(
            tab,
            TvFocusFlow.Links(
                left = tabs.getOrNull(index - 1),
                right = tabs.getOrNull(index + 1),
                down = firstField,
            ),
        )
    }
    put("authorize", TvFocusFlow.Links(up = selectedTab))
    put("token", TvFocusFlow.Links(up = selectedTab, down = "useToken"))
    put("username", TvFocusFlow.Links(up = selectedTab, down = "password"))
    put("password", TvFocusFlow.Links(up = "username", down = "useToken"))
    put("useToken", TvFocusFlow.Links(up = if (useToken) "token" else "password"))
    put("login", TvFocusFlow.Links(up = "useToken"))
}

/** The Music Assistant provider signs in with a username and a password, or with a long-lived token. */
@Composable
private fun BuiltinAuthForm(
    viewModel: AuthenticationViewModel,
    provider: AuthProvider,
    useToken: Boolean,
    onUseTokenChange: (Boolean) -> Unit,
    authFlow: TvFocusFlow?,
    authLinks: Map<String, TvFocusFlow.Links>,
) {
    val username by viewModel.username.collectAsStateWithLifecycle()
    val password by viewModel.password.collectAsStateWithLifecycle()
    val token by viewModel.token.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val canLogin = if (useToken) token.isNotBlank() else username.isNotEmpty() && password.isNotEmpty()
    val login = {
        if (useToken) viewModel.loginWithToken() else viewModel.login(provider)
    }
    val onDone = {
        focusManager.clearFocus()
        if (canLogin) {
            login()
        }
    }
    val tv = isTelevisionDevice()
    // TV only: the input method stays closed while the D-pad traverses the fields and opens on an
    // explicit CENTER/ENTER press (see TvTextInput.kt). On phones the guard is skipped entirely and
    // tapping a field opens the keyboard as usual.
    val usernameEditing = remember { mutableStateOf(false) }
    val passwordEditing = remember { mutableStateOf(false) }
    val tokenEditing = remember { mutableStateOf(false) }

    TvTextInputGuard(
        enabled = tv,
        editing = usernameEditing.value || passwordEditing.value || tokenEditing.value,
    ) {
        Column {
            if (useToken) {
                SecretTextField(
                    modifier = Modifier
                        .tvFocus(authFlow, authLinks, "token", textField = true)
                        .tvSelectToEdit(tokenEditing),
                    value = token,
                    onValueChange = { viewModel.token.value = it },
                    label = stringResource(Res.string.auth_token),
                    showDescription = stringResource(Res.string.auth_show_token),
                    hideDescription = stringResource(Res.string.auth_hide_token),
                    onDone = onDone,
                )
                Text(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(Res.string.auth_token_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                )
            } else {
                TextField(
                    modifier = Modifier
                        .tvFocus(authFlow, authLinks, "username", textField = true)
                        .tvSelectToEdit(usernameEditing)
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    value = username,
                    onValueChange = { viewModel.username.value = it },
                    label = { Text(stringResource(Res.string.auth_username)) },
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
                SecretTextField(
                    modifier = Modifier
                        .tvFocus(authFlow, authLinks, "password", textField = true)
                        .tvSelectToEdit(passwordEditing),
                    value = password,
                    onValueChange = { viewModel.password.value = it },
                    label = stringResource(Res.string.auth_password),
                    showDescription = stringResource(Res.string.auth_show_password),
                    hideDescription = stringResource(Res.string.auth_hide_password),
                    onDone = onDone,
                )
            }

            TextButton(
                modifier = Modifier
                    .tvFocus(authFlow, authLinks, "useToken")
                    .fillMaxWidth(),
                onClick = { onUseTokenChange(!useToken) },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    stringResource(
                        if (useToken) Res.string.auth_use_password else Res.string.auth_use_token,
                    ),
                )
            }

            Button(
                modifier = Modifier
                    .tvFocus(authFlow, authLinks, "login")
                    .fillMaxWidth(),
                onClick = login,
                enabled = canLogin,
            ) {
                Text(stringResource(Res.string.auth_login))
            }
        }
    }
}

/** A single-line field for a secret. The text is hidden until the user taps the eye icon. */
@Composable
private fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    showDescription: String,
    hideDescription: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isVisible by remember { mutableStateOf(false) }

    TextField(
        modifier = modifier.fillMaxWidth().padding(bottom = 16.dp),
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = if (isVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(onClick = { isVisible = !isVisible }) {
                Icon(
                    imageVector = if (isVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (isVisible) hideDescription else showDescription,
                )
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = TextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onBackground,
            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
        ),
    )
}
