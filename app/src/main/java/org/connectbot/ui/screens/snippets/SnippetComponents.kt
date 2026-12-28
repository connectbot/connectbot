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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import org.connectbot.R
import org.connectbot.data.entity.Snippet
import org.connectbot.data.snippet.HostPatternMatcher
import org.connectbot.data.snippet.SnippetTemplateParser

@Composable
fun SnippetEditorDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, command: String, hostPattern: String, autoExecute: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    initialSnippet: Snippet? = null,
    initialCommand: String = "",
    currentHostname: String? = null,
) {
    var name by remember(initialSnippet) { mutableStateOf(initialSnippet?.name ?: "") }
    var command by remember(initialSnippet, initialCommand) { mutableStateOf(initialSnippet?.command ?: initialCommand) }
    var hostPattern by remember(initialSnippet) { mutableStateOf(initialSnippet?.hostPattern ?: "") }
    var autoExecute by remember(initialSnippet) { mutableStateOf(initialSnippet?.autoExecute ?: true) }

    val canSave = command.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = {
            Text(
                stringResource(
                    if (initialSnippet == null) R.string.snippets_add else R.string.snippets_edit,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.snippets_field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text(stringResource(R.string.snippets_field_command)) },
                    supportingText = { Text(stringResource(R.string.snippets_field_command_help)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = hostPattern,
                    onValueChange = { hostPattern = it },
                    label = { Text(stringResource(R.string.snippets_field_host_pattern)) },
                    supportingText = { Text(stringResource(R.string.snippets_field_host_pattern_help)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (!currentHostname.isNullOrBlank()) {
                    AssistChip(
                        onClick = {
                            hostPattern = if (hostPattern.isBlank() || hostPattern.trim() == "*") {
                                currentHostname
                            } else {
                                val existing = HostPatternMatcher.parseTokens(hostPattern)
                                if (existing.any { it.equals(currentHostname, ignoreCase = true) }) {
                                    hostPattern
                                } else {
                                    "$hostPattern, $currentHostname"
                                }
                            }
                        },
                        label = { Text(stringResource(R.string.snippets_use_current_host, currentHostname)) },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.snippets_field_auto_execute),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.snippets_field_auto_execute_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = autoExecute,
                        onCheckedChange = { autoExecute = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim(), command, hostPattern.trim(), autoExecute) },
                enabled = canSave,
            ) {
                Text(stringResource(R.string.snippets_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.button_cancel))
            }
        },
    )
}

@Composable
fun VariablePromptDialog(
    snippet: Snippet,
    onDismiss: () -> Unit,
    onPaste: (resolvedCommand: String) -> Unit,
    onExecute: (resolvedCommand: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val variables = remember(snippet.command) {
        SnippetTemplateParser.extractVariables(snippet.command)
    }
    val values = remember(snippet.id, snippet.command) {
        mutableStateMapOf<String, String>().apply {
            variables.forEach { put(it, "") }
        }
    }
    val resolvedCommand = SnippetTemplateParser.substitute(snippet.command, values)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(snippet.displayLabel()) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                variables.forEach { variable ->
                    OutlinedTextField(
                        value = values[variable].orEmpty(),
                        onValueChange = { values[variable] = it },
                        label = { Text(variable) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.snippets_preview_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = resolvedCommand,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onPaste(resolvedCommand) }) {
                    Text(stringResource(R.string.snippets_action_paste))
                }
                TextButton(onClick = { onExecute(resolvedCommand) }) {
                    Text(stringResource(R.string.snippets_action_execute))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.button_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SnippetListItem(
    snippet: Snippet,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onPaste: (() -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }
    val hasScopedPattern = snippet.hostPattern.isNotBlank() && snippet.hostPattern.trim() != "*"

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (snippet.name.isNotBlank()) {
                    Text(
                        text = snippet.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = snippet.command,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasScopedPattern || !snippet.autoExecute) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (hasScopedPattern) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = snippet.hostPattern,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (!snippet.autoExecute) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.snippets_paste_only_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (snippet.autoExecute && onPaste != null) {
                IconButton(onClick = onPaste) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = stringResource(R.string.snippets_action_paste),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.button_more_options),
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.snippets_action_edit)) },
                        onClick = {
                            showMenu = false
                            onEdit()
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Edit, contentDescription = null)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.snippets_action_delete)) },
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Delete, contentDescription = null)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun QuickCreateSnippetDialog(
    initialCommand: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    currentHostname: String? = null,
    viewModel: SnippetsViewModel = hiltViewModel(),
) {
    SnippetEditorDialog(
        initialCommand = initialCommand,
        currentHostname = currentHostname,
        onDismiss = onDismiss,
        onSave = { name, command, hostPattern, autoExecute ->
            viewModel.add(
                name = name,
                command = command,
                hostPattern = hostPattern,
                autoExecute = autoExecute,
            )
            onSave()
        },
        modifier = modifier,
    )
}

@Composable
fun DeleteSnippetConfirmationDialog(
    snippet: Snippet,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(stringResource(R.string.snippets_delete_confirm_title)) },
        text = { Text(stringResource(R.string.snippets_delete_confirm_message, snippet.displayLabel())) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.snippets_action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.button_cancel))
            }
        },
    )
}
