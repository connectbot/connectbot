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

package org.connectbot.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.connectbot.R
import org.connectbot.ui.components.SearchableTopAppBar

internal class SettingsRow(
    @param:StringRes val label: Int,
    @param:StringRes val description: Int?,
    val searchable: Boolean,
    val content: @Composable (String, String) -> Unit,
)

internal fun MutableList<SettingsRow>.row(
    @StringRes label: Int,
    @StringRes description: Int? = null,
    content: @Composable (String, String) -> Unit,
) {
    add(SettingsRow(label, description, searchable = true, content = content))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSearchScaffold(
    rows: List<SettingsRow>,
    highlightItem: String?,
    highlightConnectionAlerts: (Boolean) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedLabel by rememberSaveable { mutableStateOf<Int?>(null) }
    val resources = LocalResources.current
    val expanded = query != null
    val searchTerm = query.orEmpty().trim()
    val matches = if (expanded && searchTerm.isNotEmpty()) {
        rows.filter { row ->
            row.searchable && (
                resources.getString(row.label).contains(searchTerm, ignoreCase = true) ||
                    row.description?.let { resources.getString(it).contains(searchTerm, ignoreCase = true) } == true
                )
        }
    } else {
        emptyList()
    }
    val matchIndex = matches.indexOfFirst { it.label == selectedLabel }.coerceAtLeast(0)
    val activeLabel = matches.getOrNull(matchIndex)?.label
    val activeRowIndex = rows.indexOfFirst { it.label == activeLabel }

    LaunchedEffect(searchTerm, activeLabel, activeRowIndex) {
        if (activeRowIndex >= 0) listState.scrollToItem(activeRowIndex)
    }

    val alertsIndex = rows.indexOfFirst { it.label == R.string.pref_connection_alerts_title }
    var pendingAlertsHighlight by rememberSaveable(highlightItem) {
        mutableStateOf(highlightItem == "conn_persist" || highlightItem == "connection_alerts")
    }
    val setAlertsHighlight by rememberUpdatedState(highlightConnectionAlerts)
    LaunchedEffect(highlightItem, expanded) {
        if (pendingAlertsHighlight && alertsIndex >= 0) {
            pendingAlertsHighlight = false
            if (!expanded) {
                try {
                    listState.animateScrollToItem(alertsIndex)
                    delay(300)
                    setAlertsHighlight(true)
                    delay(1500)
                } finally {
                    setAlertsHighlight(false)
                }
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
        topBar = {
            Column {
                SearchableTopAppBar(
                    title = stringResource(R.string.title_settings),
                    searchLabel = stringResource(R.string.settings_search),
                    query = query,
                    onQueryChange = {
                        if (it == null || searchTerm != it.trim()) selectedLabel = null
                        query = it
                    },
                    onNavigateBack = onNavigateBack,
                )
                if (expanded && searchTerm.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (matches.isEmpty()) {
                                stringResource(R.string.settings_search_no_matches)
                            } else {
                                stringResource(R.string.settings_search_position, matchIndex + 1, matches.size)
                            },
                            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        IconButton(
                            enabled = matches.size > 1,
                            onClick = { selectedLabel = matches[(matchIndex + matches.size - 1) % matches.size].label },
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.settings_search_previous))
                        }
                        IconButton(
                            enabled = matches.size > 1,
                            onClick = { selectedLabel = matches[(matchIndex + 1) % matches.size].label },
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.settings_search_next))
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(state = listState, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            items(rows, key = { it.label }) { row ->
                val outline = if (row.label == activeLabel) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                } else {
                    Modifier
                }
                Column(Modifier.fillMaxWidth().then(outline)) {
                    row.content(stringResource(row.label), row.description?.let { stringResource(it) }.orEmpty())
                }
            }
        }
    }
}
