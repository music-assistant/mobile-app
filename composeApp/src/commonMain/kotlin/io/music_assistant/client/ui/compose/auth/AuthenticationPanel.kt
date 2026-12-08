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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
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
import io.music_assistant.client.data.model.server.User
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_authenticating
import musicassistantclient.composeapp.generated.resources.auth_authorize_ha
import musicassistantclient.composeapp.generated.resources.auth_hide_password
import musicassistantclient.composeapp.generated.resources.auth_hide_token
import musicassistantclient.composeapp.generated.resources.auth_join_code
import musicassistantclient.composeapp.generated.resources.auth_join_code_hint
import musicassistantclient.composeapp.generated.resources.auth_loading_providers
import musicassistantclient.composeapp.generated.resources.auth_logged_in_as
import musicassistantclient.composeapp.generated.resources.auth_login
import musicassistantclient.composeapp.generated.resources.auth_logout
import musicassistantclient.composeapp.generated.resources.auth_password
import musicassistantclient.composeapp.generated.resources.auth_retry_providers
import musicassistantclient.composeapp.generated.resources.auth_show_password
import musicassistantclient.composeapp.generated.resources.auth_show_token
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
    user: User?,
) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    // Shown while the error is the current state. A retry of the provider load, a new
    // login attempt and a reconnect all replace it.
    val loginError = (authState as? AuthState.Error)?.message

    Column(modifier = modifier.fillMaxWidth()) {
        user?.let {
            Text(
                text = stringResource(Res.string.auth_logged_in_as, user.description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(bottom = 12.dp),
            )

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.logout() },
            ) {
                Text(stringResource(Res.string.auth_logout))
            }
        } ?: run {
            // Show provider selection and auth UI
            if (providers.isNotEmpty()) {
                val tabs = remember(providers) {
                    buildList {
                        providers.forEach { provider ->
                            if (provider.type == "builtin" || provider.type == "homeassistant") {
                                add(LoginTab.Provider(provider))
                            }
                        }
                        add(LoginTab.JoinCode)
                    }
                }
                var selectedTab by remember(key1 = tabs) { mutableIntStateOf(0) }
                // Provider tabs
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = index == selectedTab,
                            onClick = { selectedTab = index },
                            text = {
                                Text(
                                    when (tab) {
                                        is LoginTab.Provider -> when (tab.provider.type) {
                                            "builtin" -> "Music Assistant"
                                            "homeassistant" -> "Home Assistant"
                                            else -> tab.provider.type
                                        }

                                        LoginTab.JoinCode -> stringResource(Res.string.auth_join_code)
                                    },
                                )
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Show provider-specific UI
                when (val tab = tabs.getOrNull(selectedTab)) {
                    is LoginTab.Provider -> when (tab.provider.type) {
                        "builtin" -> BuiltinAuthForm(viewModel, tab.provider)
                        "homeassistant" -> Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { viewModel.login(tab.provider) },
                            enabled = authState !is AuthState.Loading,
                        ) {
                            Text(stringResource(Res.string.auth_authorize_ha))
                        }

                        else -> Unit
                    }

                    LoginTab.JoinCode -> JoinCodeAuthForm(
                        viewModel = viewModel,
                        isLoading = authState is AuthState.Loading,
                    )

                    null -> Unit
                }
            } else {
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

private sealed interface LoginTab {
    data class Provider(val provider: AuthProvider) : LoginTab

    data object JoinCode : LoginTab
}

/** Exchanges a host-shared join code for an access token. */
@Composable
private fun JoinCodeAuthForm(
    viewModel: AuthenticationViewModel,
    isLoading: Boolean,
) {
    val joinCode by viewModel.joinCode.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val canLogin = joinCode.isNotBlank() && !isLoading
    val onDone = {
        focusManager.clearFocus()
        if (canLogin) {
            viewModel.loginWithJoinCode()
        }
    }

    Column {
        TextField(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            value = joinCode,
            onValueChange = { viewModel.joinCode.value = it },
            label = { Text(stringResource(Res.string.auth_join_code)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            colors = TextFieldDefaults.colors(
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
            ),
        )
        Text(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            text = stringResource(Res.string.auth_join_code_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        )
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                focusManager.clearFocus()
                viewModel.loginWithJoinCode()
            },
            enabled = canLogin,
        ) {
            Text(stringResource(Res.string.auth_login))
        }
    }
}

/** The Music Assistant provider signs in with a username and a password, or with a long-lived token. */
@Composable
private fun BuiltinAuthForm(viewModel: AuthenticationViewModel, provider: AuthProvider) {
    val username by viewModel.username.collectAsStateWithLifecycle()
    val password by viewModel.password.collectAsStateWithLifecycle()
    val token by viewModel.token.collectAsStateWithLifecycle()
    var useToken by remember { mutableStateOf(false) }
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

    Column {
        if (useToken) {
            SecretTextField(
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
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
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
                value = password,
                onValueChange = { viewModel.password.value = it },
                label = stringResource(Res.string.auth_password),
                showDescription = stringResource(Res.string.auth_show_password),
                hideDescription = stringResource(Res.string.auth_hide_password),
                onDone = onDone,
            )
        }

        TextButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = { useToken = !useToken },
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(
                stringResource(
                    if (useToken) Res.string.auth_use_password else Res.string.auth_use_token,
                ),
            )
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = login,
            enabled = canLogin,
        ) {
            Text(stringResource(Res.string.auth_login))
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
) {
    var isVisible by remember { mutableStateOf(false) }

    TextField(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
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
