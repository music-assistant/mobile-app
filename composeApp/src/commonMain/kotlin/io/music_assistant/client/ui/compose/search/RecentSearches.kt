package io.music_assistant.client.ui.compose.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_remove_recent_search
import musicassistantclient.composeapp.generated.resources.search_recent
import musicassistantclient.composeapp.generated.resources.search_start
import org.jetbrains.compose.resources.stringResource

/**
 * The idle search screen: the recent searches that contain [query], like the web frontend,
 * or the start hint when none match. The × of a row, or a swipe to its start side, calls [onRemove].
 */
@Composable
fun RecentSearches(
    recentSearches: List<String>,
    query: String,
    onClick: (String) -> Unit,
    onRemove: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    // Another client writes the list too, so an exact duplicate must not become a duplicate key.
    val matching = remember(recentSearches, query) {
        query.trim().let { term -> recentSearches.distinct().filter { it.contains(term, ignoreCase = true) } }
    }
    if (matching.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.search_start))
        }
    } else {
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item(contentType = "header") {
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(Res.string.search_recent),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    },
                )
            }
            items(matching, key = { it }, contentType = { "recent" }) { term ->
                RecentSearchRow(
                    term = term,
                    onClick = { onClick(term) },
                    onRemove = { onRemove(term) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** One recent search, removed with its × or by a swipe to the start side. */
@Composable
private fun RecentSearchRow(
    term: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    // Not saveable: a search that the server kept would come back swiped away and be removed again.
    val swipeState = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold) }
    SwipeToDismissBox(
        state = swipeState,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.error)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onError)
            }
        },
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        onDismiss = {
            onRemove()
            // A removal that fails at once leaves the row on the screen, so it must slide back.
            scope.launch { swipeState.reset() }
        },
    ) {
        ListItem(
            headlineContent = { Text(term, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingContent = { Icon(Icons.Default.History, contentDescription = null) },
            trailingContent = {
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(Res.string.cd_remove_recent_search, term),
                    )
                }
            },
            modifier = Modifier.clickable(onClick = onClick),
        )
    }
}
