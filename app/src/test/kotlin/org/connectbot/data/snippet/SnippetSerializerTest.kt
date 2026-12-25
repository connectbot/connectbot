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

package org.connectbot.data.snippet

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.connectbot.data.RoomTestDatabase
import org.connectbot.data.SnippetRepository
import org.connectbot.data.entity.Snippet
import org.connectbot.di.CoroutineDispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class SnippetSerializerTest {
    @Test
    fun roundTripPreservesQuotesNewlinesBackslashesAndStripsIds() {
        val originalId = UUID.randomUUID()
        val original = listOf(
            Snippet(
                id = originalId,
                name = "Complex \"Quoted\" Script",
                command = "echo \"line 1\"\ngrep -E 'foo\\bar' /var/log/app.log",
                hostPattern = "*.prod.example.com, 10.0.1.*",
                autoExecute = false,
                sortOrder = 7,
            ),
        )

        val json = SnippetSerializer.serialize(original)
        val parsed = SnippetSerializer.deserialize(json)

        assertEquals(1, parsed.size)
        assertNotEquals(originalId, parsed[0].id)
        assertEquals(original[0].name, parsed[0].name)
        assertEquals(original[0].command, parsed[0].command)
        assertEquals(original[0].hostPattern, parsed[0].hostPattern)
        assertEquals(original[0].autoExecute, parsed[0].autoExecute)
        assertEquals(original[0].sortOrder, parsed[0].sortOrder)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMalformedJson() {
        SnippetSerializer.deserialize("{not-valid-json")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingCommand() {
        SnippetSerializer.deserialize("""[{"name":"Only Name"}]""")
    }

    @Test
    fun repositoryImportSkipsExactDuplicatesAndRenamesConflictingNames() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatchers = CoroutineDispatchers(
            default = Dispatchers.Unconfined,
            io = Dispatchers.Unconfined,
            main = Dispatchers.Unconfined,
        )
        RoomTestDatabase(context).use { fixture ->
            val repo = SnippetRepository(fixture.database.snippetDao(), dispatchers)
            repo.add(name = "Deploy", command = "./deploy.sh", hostPattern = "*.prod.com", autoExecute = true)

            val importPayload = SnippetSerializer.serialize(
                listOf(
                    // Exact duplicate -> skipped
                    Snippet(name = "Deploy", command = "./deploy.sh", hostPattern = "*.prod.com", autoExecute = true),
                    // Same name, different command -> renamed to "Deploy (2)"
                    Snippet(name = "Deploy", command = "./deploy-v2.sh", hostPattern = "*.prod.com", autoExecute = false),
                    // Brand new snippet -> imported as-is
                    Snippet(name = "Uptime", command = "uptime", hostPattern = "", autoExecute = true),
                ),
            )

            val result = repo.importJson(importPayload)
            assertEquals(2, result.importedCount)
            assertEquals(1, result.skippedCount)

            val stored = repo.getAll()
            assertEquals(listOf("Deploy", "Deploy (2)", "Uptime"), stored.map { it.name })
            assertEquals("./deploy-v2.sh", stored[1].command)
            assertEquals(false, stored[1].autoExecute)
        }
    }

    @Test
    fun unnamedSnippetsRoundTripAndPreserveBlankNickname() {
        val original = listOf(
            Snippet(name = "", command = "df -h", hostPattern = "", autoExecute = true, sortOrder = 0),
        )
        val parsed = SnippetSerializer.deserialize(SnippetSerializer.serialize(original))
        assertEquals(1, parsed.size)
        assertEquals("", parsed[0].name)
        assertEquals("df -h", parsed[0].command)
        assertEquals("df -h", parsed[0].displayLabel())
    }
}
