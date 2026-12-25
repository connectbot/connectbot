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

package org.connectbot.data.migration

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.connectbot.data.ConnectBotDatabase
import org.connectbot.data.entity.Snippet
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class SnippetMigrationTest {
    @Test
    fun version22MigratesToVersion23PreservingHostsAndPubkeys() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "snippet-migration-test"
        context.deleteDatabase(name)

        val schema = JSONObject(File("schemas/org.connectbot.data.ConnectBotDatabase/22.json").readText())
            .getJSONObject("database")
        val pubkeyId = UUID.randomUUID()
        val hostId = UUID.randomUUID()

        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            db.execSQL(
                "INSERT INTO pubkeys (id, nickname, type, private_key, public_key, encrypted, startup, confirmation, " +
                    "created_date, storage_type, allow_backup) VALUES (?, 'Prod Key', 'ED25519', X'01', X'02', 0, 1, 0, 100, 'EXPORTABLE', 1)",
                arrayOf(pubkeyId.toString()),
            )
            db.execSQL(
                "INSERT INTO hosts (id, nickname, protocol, hostname, username, port, last_connect, use_keys, " +
                    "pubkey_id, want_session, compression, stay_connected, quick_disconnect, scrollback_lines, " +
                    "use_ctrl_alt_as_meta_key) VALUES (?, 'Prod Web', 'ssh', 'web-1.prod.example.com', 'deploy', " +
                    "22, 100, 1, ?, 1, 0, 0, 0, 140, 0)",
                arrayOf(hostId.toString(), pubkeyId.toString()),
            )
            db.version = 22
        }

        val database = Room.databaseBuilder(context, ConnectBotDatabase::class.java, name)
            .addMigrations(ConnectBotDatabase.MIGRATION_22_23)
            .build()
        try {
            val db = database.openHelper.writableDatabase
            assertEquals(23, db.version)
            db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            db.query("PRAGMA integrity_check").use {
                assertTrue(it.moveToFirst())
                assertEquals("ok", it.getString(0))
            }

            // Existing host and pubkey survived migration intact
            val preservedHost = requireNotNull(database.hostDao().getById(hostId))
            assertEquals("Prod Web", preservedHost.nickname)
            assertEquals("web-1.prod.example.com", preservedHost.hostname)
            val preservedKey = requireNotNull(database.pubkeyDao().getById(pubkeyId))
            assertEquals("Prod Key", preservedKey.nickname)

            // New snippets table supports full CRUD
            val snippetDao = database.snippetDao()
            assertTrue(snippetDao.getAll().isEmpty())

            val snippet = Snippet(
                name = "Tail Nginx logs",
                command = "tail -f /var/log/nginx/{{log}}",
                hostPattern = "*.prod.example.com",
                autoExecute = true,
                sortOrder = 0,
            )
            snippetDao.insert(snippet)
            val loaded = requireNotNull(snippetDao.getById(snippet.id))
            assertEquals("Tail Nginx logs", loaded.name)
            assertEquals("tail -f /var/log/nginx/{{log}}", loaded.command)
            assertEquals("*.prod.example.com", loaded.hostPattern)
            assertTrue(loaded.autoExecute)

            snippetDao.update(loaded.copy(autoExecute = false))
            assertFalse(requireNotNull(snippetDao.getById(snippet.id)).autoExecute)

            snippetDao.delete(loaded)
            assertTrue(snippetDao.getAll().isEmpty())
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
