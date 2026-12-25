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

package org.connectbot.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Saved command snippet that can be pasted or executed in an active terminal session.
 */
@Entity(tableName = "snippets")
data class Snippet(
    @PrimaryKey
    val id: UUID = UUID.randomUUID(),
    val name: String,
    val command: String,
    @ColumnInfo(name = "host_pattern")
    val hostPattern: String = "",
    @ColumnInfo(name = "auto_execute")
    val autoExecute: Boolean = true,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
) {
    /** Display label for UI dialogs and snackbars, falling back to the first line of [command]. */
    fun displayLabel(): String = name.ifBlank { command.lineSequence().firstOrNull()?.trim().orEmpty() }
}
