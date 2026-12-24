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

import org.connectbot.data.entity.Snippet
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Serializes and deserializes command snippets to/from properly escaped JSON.
 */
object SnippetSerializer {
    private const val KEY_SNIPPETS = "snippets"
    private const val KEY_NAME = "name"
    private const val KEY_COMMAND = "command"
    private const val KEY_HOST_PATTERN = "hostPattern"
    private const val KEY_AUTO_EXECUTE = "autoExecute"
    private const val KEY_SORT_ORDER = "sortOrder"

    fun serialize(snippets: List<Snippet>): String {
        val array = JSONArray()
        for (snippet in snippets) {
            val obj = JSONObject()
            obj.put(KEY_NAME, snippet.name)
            obj.put(KEY_COMMAND, snippet.command)
            obj.put(KEY_HOST_PATTERN, snippet.hostPattern)
            obj.put(KEY_AUTO_EXECUTE, snippet.autoExecute)
            obj.put(KEY_SORT_ORDER, snippet.sortOrder)
            array.put(obj)
        }
        return array.toString(2)
    }

    /**
     * Parses a JSON array (or `{"snippets": [...]}` object) into [Snippet] instances
     * with fresh UUID primary keys (never importing local database IDs).
     *
     * @throws IllegalArgumentException if the JSON is malformed or missing required fields.
     */
    fun deserialize(json: String): List<Snippet> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Empty JSON input")
        }

        val array = try {
            when (val parsed = JSONTokener(trimmed).nextValue()) {
                is JSONArray -> parsed

                is JSONObject -> parsed.optJSONArray(KEY_SNIPPETS)
                    ?: throw IllegalArgumentException("JSON object must contain a '$KEY_SNIPPETS' array")

                else -> throw IllegalArgumentException("Expected a JSON array of snippets")
            }
        } catch (e: JSONException) {
            throw IllegalArgumentException("Invalid JSON format: ${e.message}", e)
        }

        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i)
                    ?: throw IllegalArgumentException("Entry at index $i is not a JSON object")
                val name = obj.optString(KEY_NAME, "").trim()
                val command = obj.optString(KEY_COMMAND, "")
                if (name.isEmpty()) {
                    throw IllegalArgumentException("Snippet at index $i is missing a non-empty '$KEY_NAME'")
                }
                if (command.isBlank()) {
                    throw IllegalArgumentException("Snippet at index $i is missing a non-empty '$KEY_COMMAND'")
                }
                add(
                    Snippet(
                        name = name,
                        command = command,
                        hostPattern = obj.optString(KEY_HOST_PATTERN, "").trim(),
                        autoExecute = obj.optBoolean(KEY_AUTO_EXECUTE, true),
                        sortOrder = obj.optInt(KEY_SORT_ORDER, i),
                    ),
                )
            }
        }
    }
}
