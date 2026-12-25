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

package org.connectbot.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.connectbot.data.dao.SnippetDao
import org.connectbot.data.entity.Snippet
import org.connectbot.data.snippet.SnippetSerializer
import org.connectbot.di.CoroutineDispatchers
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class SnippetImportResult(
    val importedCount: Int,
    val skippedCount: Int,
)

@Singleton
class SnippetRepository @Inject constructor(
    private val snippetDao: SnippetDao,
    private val dispatchers: CoroutineDispatchers,
) {
    val snippets: Flow<List<Snippet>> = snippetDao.observeAll()

    suspend fun getAll(): List<Snippet> = withContext(dispatchers.io) {
        snippetDao.getAll()
    }

    suspend fun add(
        name: String,
        command: String,
        hostPattern: String = "",
        autoExecute: Boolean = true,
    ): UUID = withContext(dispatchers.io) {
        val nextSortOrder = snippetDao.getMaxSortOrder() + 1
        val snippet = Snippet(
            name = name.trim(),
            command = command,
            hostPattern = hostPattern.trim(),
            autoExecute = autoExecute,
            sortOrder = nextSortOrder,
        )
        snippetDao.insert(snippet)
        snippet.id
    }

    suspend fun insert(snippet: Snippet) = withContext(dispatchers.io) {
        snippetDao.insert(snippet)
    }

    suspend fun update(snippet: Snippet) = withContext(dispatchers.io) {
        snippetDao.update(
            snippet.copy(
                name = snippet.name.trim(),
                hostPattern = snippet.hostPattern.trim(),
            ),
        )
    }

    suspend fun delete(snippet: Snippet) = withContext(dispatchers.io) {
        snippetDao.delete(snippet)
    }

    suspend fun exportJson(): String = withContext(dispatchers.io) {
        SnippetSerializer.serialize(snippetDao.getAll())
    }

    /**
     * Imports snippets from JSON while stripping local database IDs.
     *
     * Exact duplicates (same name, command, host pattern, and auto-execute flag) are skipped.
     * Snippets whose name collides with an existing snippet with different content are renamed
     * with a numeric suffix (e.g., `"Deploy (2)"`) so existing snippets are never overwritten.
     */
    suspend fun importJson(json: String): SnippetImportResult = withContext(dispatchers.io) {
        val parsed = SnippetSerializer.deserialize(json)
        val existing = snippetDao.getAll()
        val existingSignatures = existing.mapTo(mutableSetOf()) { it.contentSignature() }
        val existingNamesLower = existing.mapNotNullTo(mutableSetOf()) {
            it.name.lowercase().takeIf { lower -> lower.isNotEmpty() }
        }
        var nextSortOrder = snippetDao.getMaxSortOrder() + 1
        val toInsert = mutableListOf<Snippet>()
        var skipped = 0

        for (candidate in parsed) {
            if (candidate.contentSignature() in existingSignatures) {
                skipped++
                continue
            }
            val uniqueName = if (candidate.name.isBlank()) {
                ""
            } else {
                generateUniqueName(candidate.name, existingNamesLower).also {
                    existingNamesLower += it.lowercase()
                }
            }
            val prepared = candidate.copy(
                id = UUID.randomUUID(),
                name = uniqueName,
                sortOrder = nextSortOrder++,
            )
            existingSignatures += prepared.contentSignature()
            toInsert += prepared
        }

        if (toInsert.isNotEmpty()) {
            snippetDao.insertAll(toInsert)
        }
        SnippetImportResult(importedCount = toInsert.size, skippedCount = skipped)
    }

    private fun Snippet.contentSignature(): String = "${name.lowercase()}\u0000$command\u0000${hostPattern.lowercase()}\u0000$autoExecute"

    private fun generateUniqueName(baseName: String, usedNamesLower: Set<String>): String {
        if (baseName.lowercase() !in usedNamesLower) return baseName
        var suffix = 2
        while ("$baseName ($suffix)".lowercase() in usedNamesLower) {
            suffix++
        }
        return "$baseName ($suffix)"
    }
}
