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

/**
 * Extracts and substitutes `{{variable}}` placeholders in command snippets.
 */
object SnippetTemplateParser {
    val PLACEHOLDER_REGEX = Regex("""\{\{\s*([a-zA-Z0-9_.-]+)\s*\}\}""")

    /** Returns unique placeholder names in order of first appearance. */
    fun extractVariables(command: String): List<String> = PLACEHOLDER_REGEX
        .findAll(command)
        .map { it.groupValues[1] }
        .distinct()
        .toList()

    /** Returns true if [command] contains at least one `{{variable}}` placeholder. */
    fun hasVariables(command: String): Boolean = PLACEHOLDER_REGEX.containsMatchIn(command)

    /**
     * Substitutes `{{variable}}` placeholders using [values].
     *
     * Uses single-pass replacement with [Regex.escapeReplacement] semantics so user input
     * containing `$` or `\` (or another `{{...}}` token) is inserted literally without
     * corrupting the replacement or triggering recursive substitution.
     */
    fun substitute(command: String, values: Map<String, String>): String {
        if (values.isEmpty()) return command
        val matcher = PLACEHOLDER_REGEX.toPattern().matcher(command)
        val result = StringBuffer(command.length)
        while (matcher.find()) {
            val name = matcher.group(1) ?: continue
            val replacement = values[name]
            if (replacement != null) {
                matcher.appendReplacement(result, Regex.escapeReplacement(replacement))
            } else {
                matcher.appendReplacement(result, Regex.escapeReplacement(matcher.group(0) ?: ""))
            }
        }
        matcher.appendTail(result)
        return result.toString()
    }
}
