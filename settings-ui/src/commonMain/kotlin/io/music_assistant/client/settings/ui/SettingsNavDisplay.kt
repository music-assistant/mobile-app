package io.music_assistant.client.settings.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay

@Composable
fun <T : SettingsNav> SettingsNavDisplay(
    backStack: NavBackStack<T>,
    onBack: () -> Unit,
    backContentDescription: String,
    title: @Composable (title: String) -> Unit,
    entryProvider: EntryProviderScope<T>.(contentPadding: PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { title(backStack.last().title.string()) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, backContentDescription)
                    }
                },
            )
        },
    ) { contentPadding ->
        NavDisplay(
            backStack = backStack,
            entryProvider = entryProvider { entryProvider(contentPadding) },
        )
    }
}
