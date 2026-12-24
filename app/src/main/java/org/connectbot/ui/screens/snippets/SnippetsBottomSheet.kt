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

package org.connectbot.ui.screens.snippets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.launch
import org.connectbot.R
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.Snippet
import org.connectbot.data.snippet.PartitionedSnippets
import org.connectbot.data.snippet.SnippetTemplateParser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnippetsBottomSheet(
    currentHost: Host?,
    onDispatchCommand: (command: String, execute: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SnippetsViewModel = hiltViewModel(),
) {
    val searchQuery by viewModel.searchQuery.collectAsState()
    val partitionedFlow = remember(viewModel, currentHost) {
        viewModel.filteredSnippetsForHost(currentHost)
    }
    val partitioned by partitionedFlow.collectAsState(initial = PartitionedSnippets())

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val resources = LocalResources.current

    var showAddDialog by remember { mutableStateOf(false) }
    var editingSnippet by remember { mutableStateOf<Snippet?>(null) }
    var deletingSnippet by remember { mutableStateOf<Snippet?>(null) }
    var promptingSnippet by remember { mutableStateOf<Snippet?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.updateSearchQuery("")
        }
    }

    fun handleSelectSnippet(snippet: Snippet, execute: Boolean) {
        if (SnippetTemplateParser.hasVariables(snippet.command)) {
            promptingSnippet = snippet
        } else {
            onDispatchCommand(snippet.command, execute)
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.snippets_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.snippets_add),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = { Text(stringResource(R.string.snippets_search)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.snippets_search_clear),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(12.dp))

                val isEmpty = partitioned.hostSpecific.isEmpty() && partitioned.global.isEmpty()
                if (isEmpty) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(
                                if (searchQuery.isBlank()) R.string.snippets_empty else R.string.snippets_empty_search,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (partitioned.hostSpecific.isNotEmpty()) {
                            item(key = "header_this_host") {
                                Text(
                                    text = stringResource(R.string.snippets_section_this_host),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                                )
                            }
                            items(partitioned.hostSpecific, key = { "host_${it.id}" }) { snippet ->
                                SnippetListItem(
                                    snippet = snippet,
                                    onClick = { handleSelectSnippet(snippet, snippet.autoExecute) },
                                    onPaste = { handleSelectSnippet(snippet, false) },
                                    onEdit = { editingSnippet = snippet },
                                    onDelete = { deletingSnippet = snippet },
                                )
                            }
                        }

                        if (partitioned.global.isNotEmpty()) {
                            item(key = "header_global") {
                                Text(
                                    text = stringResource(R.string.snippets_section_global),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(
                                        top = if (partitioned.hostSpecific.isNotEmpty()) 12.dp else 4.dp,
                                        bottom = 2.dp,
                                    ),
                                )
                            }
                            items(partitioned.global, key = { "global_${it.id}" }) { snippet ->
                                SnippetListItem(
                                    snippet = snippet,
                                    onClick = { handleSelectSnippet(snippet, snippet.autoExecute) },
                                    onPaste = { handleSelectSnippet(snippet, false) },
                                    onEdit = { editingSnippet = snippet },
                                    onDelete = { deletingSnippet = snippet },
                                )
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (showAddDialog) {
        SnippetEditorDialog(
            onDismiss = { showAddDialog = false },
            onSave = { name, command, hostPattern, autoExecute ->
                viewModel.add(
                    name = name,
                    command = command,
                    hostPattern = hostPattern,
                    autoExecute = autoExecute,
                )
                showAddDialog = false
            },
            currentHostname = currentHost?.hostname,
        )
    }

    editingSnippet?.let { snippet ->
        SnippetEditorDialog(
            initialSnippet = snippet,
            onDismiss = { editingSnippet = null },
            onSave = { name, command, hostPattern, autoExecute ->
                viewModel.update(
                    snippet.copy(
                        name = name,
                        command = command,
                        hostPattern = hostPattern,
                        autoExecute = autoExecute,
                    ),
                )
                editingSnippet = null
            },
            currentHostname = currentHost?.hostname,
        )
    }

    deletingSnippet?.let { snippet ->
        DeleteSnippetConfirmationDialog(
            snippet = snippet,
            onDismiss = { deletingSnippet = null },
            onConfirm = {
                deletingSnippet = null
                viewModel.delete(snippet)
                coroutineScope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.snippets_deleted_snackbar, snippet.displayLabel()),
                        actionLabel = resources.getString(R.string.snippets_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.restore(snippet)
                    }
                }
            },
        )
    }

    promptingSnippet?.let { snippet ->
        VariablePromptDialog(
            snippet = snippet,
            onDismiss = { promptingSnippet = null },
            onPaste = { resolved ->
                promptingSnippet = null
                onDispatchCommand(resolved, false)
                onDismiss()
            },
            onExecute = { resolved ->
                promptingSnippet = null
                onDispatchCommand(resolved, true)
                onDismiss()
            },
        )
    }
}
