/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2026 Kenny Root
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.connectbot.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.connectbot.R

@Composable
internal fun <T> SearchableListScaffold(
    title: String,
    searchLabel: String,
    emptyMessage: String,
    isLoading: Boolean,
    items: List<T>,
    key: (T) -> Any,
    matches: (T, String) -> Boolean,
    snackbarHostState: SnackbarHostState,
    floatingActionButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    onSearchChange: () -> Unit = {},
    actions: @Composable () -> Unit = {},
    emptyAction: @Composable () -> Unit = {},
    itemContent: @Composable (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    val term = query.orEmpty().trim()
    val visibleItems = remember(items, term, matches) {
        if (term.isEmpty()) {
            items
        } else {
            items.filter { matches(it, term) }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SearchableTopAppBar(
                title = title,
                searchLabel = searchLabel,
                query = query,
                onQueryChange = {
                    query = it
                    onSearchChange()
                },
                onNavigateBack = onNavigateBack,
                actions = actions,
            )
        },
        floatingActionButton = floatingActionButton,
    ) { padding ->
        Box(
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                items.isEmpty() -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = emptyMessage,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        emptyAction()
                    }
                }

                visibleItems.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.settings_search_no_matches),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        // Leave room for the floating action button and its menu.
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(visibleItems, key = key) { itemContent(it) }
                    }
                }
            }
        }
    }
}
