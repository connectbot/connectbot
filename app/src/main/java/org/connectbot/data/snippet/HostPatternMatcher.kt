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

import org.connectbot.data.entity.Host
import org.connectbot.data.entity.Snippet

/**
 * Result of partitioning snippets for an active host.
 */
data class PartitionedSnippets(
    val hostSpecific: List<Snippet> = emptyList(),
    val global: List<Snippet> = emptyList(),
)

/**
 * Safely evaluates comma-separated glob host patterns (`*` and `?`) against a [Host].
 */
object HostPatternMatcher {
    /**
     * Converts a single glob token into a case-insensitive regex by escaping every
     * literal segment before expanding `*` -> `.*` and `?` -> `.`.
     */
    fun globToRegex(glob: String): Regex {
        val pattern = buildString {
            append('^')
            val literal = StringBuilder()
            for (ch in glob) {
                when (ch) {
                    '*' -> {
                        if (literal.isNotEmpty()) {
                            append(Regex.escape(literal.toString()))
                            literal.setLength(0)
                        }
                        append(".*")
                    }

                    '?' -> {
                        if (literal.isNotEmpty()) {
                            append(Regex.escape(literal.toString()))
                            literal.setLength(0)
                        }
                        append('.')
                    }

                    else -> literal.append(ch)
                }
            }
            if (literal.isNotEmpty()) {
                append(Regex.escape(literal.toString()))
            }
            append('$')
        }
        return Regex(pattern, RegexOption.IGNORE_CASE)
    }

    /** Splits a comma-separated pattern string into trimmed non-empty tokens. */
    fun parseTokens(hostPattern: String): List<String> = hostPattern
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    /** Returns true if [hostPattern] represents a global snippet (blank or bare `*`). */
    fun isGlobalPattern(hostPattern: String): Boolean {
        val tokens = parseTokens(hostPattern)
        return tokens.isEmpty() || tokens.any { it == "*" }
    }

    /** Returns true if any non-`*` token in [hostPattern] matches [host]. */
    fun matchesSpecificHost(hostPattern: String, host: Host): Boolean {
        val specificTokens = parseTokens(hostPattern).filter { it != "*" }
        if (specificTokens.isEmpty()) return false
        val candidates = candidateStrings(host)
        if (candidates.isEmpty()) return false
        return specificTokens.any { token ->
            val regex = globToRegex(token)
            candidates.any { candidate -> regex.matches(candidate) }
        }
    }

    /** Returns true if [hostPattern] applies to [host] either specifically or globally. */
    fun matchesHost(hostPattern: String, host: Host): Boolean = isGlobalPattern(hostPattern) || matchesSpecificHost(hostPattern, host)

    /**
     * Partitions [snippets] into:
     * 1. `hostSpecific`: non-empty host patterns (excluding bare `*`) matching [host].
     * 2. `global`: blank host patterns or patterns containing bare `*` (not already in `hostSpecific`).
     */
    fun partitionForHost(snippets: List<Snippet>, host: Host?): PartitionedSnippets {
        val hostSpecific = mutableListOf<Snippet>()
        val global = mutableListOf<Snippet>()
        for (snippet in snippets) {
            if (host != null && matchesSpecificHost(snippet.hostPattern, host)) {
                hostSpecific += snippet
            } else if (isGlobalPattern(snippet.hostPattern)) {
                global += snippet
            }
        }
        return PartitionedSnippets(hostSpecific = hostSpecific, global = global)
    }

    private fun candidateStrings(host: Host): List<String> = buildList {
        if (host.hostname.isNotBlank()) add(host.hostname)
        if (host.nickname.isNotBlank()) add(host.nickname)
        if (host.username.isNotBlank() && host.hostname.isNotBlank()) {
            add("${host.username}@${host.hostname}")
        }
    }
}
