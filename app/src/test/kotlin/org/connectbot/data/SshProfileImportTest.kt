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

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.util.HostConstants
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SshProfileImportTest {
    private lateinit var database: ConnectBotDatabase
    private lateinit var repository: HostRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ConnectBotDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dispatchers = CoroutineDispatchers(
            default = Dispatchers.Unconfined,
            io = Dispatchers.Unconfined,
            main = Dispatchers.Unconfined,
        )
        repository = HostRepository(
            context = context,
            database = database,
            hostDao = database.hostDao(),
            portForwardDao = database.portForwardDao(),
            knownHostDao = database.knownHostDao(),
            securePasswordStorage = mock(),
            dispatchers = dispatchers,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun importsProfilesAndSkipsExistingOrRepeatedNicknames() {
        runBlocking {
            val document = """
                {
                  "format": "connectbot-ssh-profiles",
                  "version": 1,
                  "profiles": [
                    {"nickname": "alpha", "hostname": "198.51.100.10", "username": "user"},
                    {"nickname": "beta", "hostname": "203.0.113.20", "username": "user"},
                    {"nickname": "alpha", "hostname": "duplicate.example"}
                  ]
                }
            """.trimIndent()

            val first = repository.importSshProfiles(document)
            assertThat(first).isEqualTo(SshProfileImportCounts(imported = 2, skipped = 1, total = 3))

            val hosts = database.hostDao().getAll()
            assertThat(hosts).hasSize(2)
            assertThat(hosts.map { it.nickname }).containsExactlyInAnyOrder("alpha", "beta")
            val alpha = hosts.first { it.nickname == "alpha" }
            assertThat(alpha.hostname).isEqualTo("198.51.100.10")
            assertThat(alpha.username).isEqualTo("user")
            assertThat(alpha.repositoryId).isEqualTo(EntityIds.LOCAL)
            assertThat(alpha.pubkeyId).isEqualTo(HostConstants.PUBKEYID_ANY)

            val second = repository.importSshProfiles(document)
            assertThat(second).isEqualTo(SshProfileImportCounts(imported = 0, skipped = 3, total = 3))
            assertThat(database.hostDao().getAll()).hasSize(2)
        }
    }

    @Test
    fun invalidDocumentImportsNothing() {
        val document = """
            {
              "format": "connectbot-ssh-profiles",
              "profiles": [
                {"hostname": "valid.example"},
                {"nickname": "broken"}
              ]
            }
        """.trimIndent()

        assertThatThrownBy {
            runBlocking { repository.importSshProfiles(document) }
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("profile 2")
            .hasMessageContaining("hostname")

        assertThat(runBlocking { database.hostDao().getAll() }).isEmpty()
    }
}
