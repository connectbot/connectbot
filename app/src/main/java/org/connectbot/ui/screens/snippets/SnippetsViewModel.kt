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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.connectbot.data.SnippetImportResult
import org.connectbot.data.SnippetRepository
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.Snippet
import org.connectbot.data.snippet.HostPatternMatcher
import org.connectbot.data.snippet.PartitionedSnippets
import javax.inject.Inject

@HiltViewModel
class SnippetsViewModel @Inject constructor(
    private val repository: SnippetRepository,
) : ViewModel() {
    val snippets: StateFlow<List<Snippet>> = repository.snippets.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val filteredSnippets: StateFlow<List<Snippet>> = combine(snippets, searchQuery) { all, query ->
        filterSnippets(all, query)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun filteredSnippetsForHost(host: Host?): Flow<PartitionedSnippets> = combine(snippets, searchQuery) { all, query ->
        HostPatternMatcher.partitionForHost(filterSnippets(all, query), host)
    }

    fun add(
        name: String,
        command: String,
        hostPattern: String = "",
        autoExecute: Boolean = true,
    ) {
        if (name.isBlank() || command.isBlank()) return
        viewModelScope.launch {
            repository.add(
                name = name,
                command = command,
                hostPattern = hostPattern,
                autoExecute = autoExecute,
            )
        }
    }

    fun update(snippet: Snippet) {
        if (snippet.name.isBlank() || snippet.command.isBlank()) return
        viewModelScope.launch {
            repository.update(snippet)
        }
    }

    fun delete(snippet: Snippet) {
        viewModelScope.launch {
            repository.delete(snippet)
        }
    }

    fun restore(snippet: Snippet) {
        viewModelScope.launch {
            repository.insert(snippet)
        }
    }

    suspend fun exportJson(): String = repository.exportJson()

    suspend fun importJson(json: String): Result<SnippetImportResult> = runCatching {
        repository.importJson(json)
    }

    companion object {
        fun filterSnippets(snippets: List<Snippet>, query: String): List<Snippet> {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return snippets
            return snippets.filter { snippet ->
                snippet.name.contains(trimmed, ignoreCase = true) ||
                    snippet.command.contains(trimmed, ignoreCase = true) ||
                    snippet.hostPattern.contains(trimmed, ignoreCase = true)
            }
        }
    }
}
