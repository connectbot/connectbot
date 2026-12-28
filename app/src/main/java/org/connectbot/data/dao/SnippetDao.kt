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

package org.connectbot.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import org.connectbot.data.entity.Snippet
import java.util.UUID

@Dao
interface SnippetDao {
    @Query("SELECT * FROM snippets ORDER BY sort_order ASC, name COLLATE NOCASE ASC, id ASC")
    fun observeAll(): Flow<List<Snippet>>

    @Query("SELECT * FROM snippets ORDER BY sort_order ASC, name COLLATE NOCASE ASC, id ASC")
    suspend fun getAll(): List<Snippet>

    @Query("SELECT * FROM snippets WHERE id = :id")
    suspend fun getById(id: UUID): Snippet?

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM snippets")
    suspend fun getMaxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snippet: Snippet)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(snippets: List<Snippet>)

    @Update
    suspend fun update(snippet: Snippet)

    @Delete
    suspend fun delete(snippet: Snippet)
}
