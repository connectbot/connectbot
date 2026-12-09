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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** In-memory Room fixture for tests that cancel database collectors during teardown. */
internal class RoomTestDatabase(context: Context) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor()
    val database: ConnectBotDatabase = Room.inMemoryDatabaseBuilder(context, ConnectBotDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor(executor)
        .setTransactionExecutor(executor)
        .build()

    // Call after cancelling collectors. Closing on the same executor lets in-flight queries finish.
    override fun close() {
        try {
            executor.submit { database.close() }.get(5, TimeUnit.SECONDS)
        } finally {
            executor.shutdown()
        }
    }
}
