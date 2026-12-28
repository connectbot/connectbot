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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnippetTemplateParserTest {
    @Test
    fun extractsUniqueVariablesInOrder() {
        val command = "journalctl -u {{ service }} -n {{lines}} && systemctl status {{service}} --host={{host.name-1}}"
        assertTrue(SnippetTemplateParser.hasVariables(command))
        assertEquals(listOf("service", "lines", "host.name-1"), SnippetTemplateParser.extractVariables(command))
    }

    @Test
    fun ignoresCommandWithoutPlaceholders() {
        val command = "echo \$HOME && ls -la"
        assertFalse(SnippetTemplateParser.hasVariables(command))
        assertEquals(emptyList<String>(), SnippetTemplateParser.extractVariables(command))
        assertEquals(command, SnippetTemplateParser.substitute(command, mapOf("HOME" to "/root")))
    }

    @Test
    fun escapesDollarAndBackslashInReplacementValues() {
        val command = "grep '{{pattern}}' {{path}}"
        val resolved = SnippetTemplateParser.substitute(
            command,
            mapOf(
                "pattern" to "\$1\\d+\$HOME\\n\"quoted\"",
                "path" to "C:\\logs\\app\$0.log",
            ),
        )
        assertEquals("grep '\$1\\d+\$HOME\\n\"quoted\"' C:\\logs\\app\$0.log", resolved)
    }

    @Test
    fun doesNotRecursivelyExpandPlaceholderSyntaxInsideValues() {
        val command = "echo {{first}} {{second}}"
        val resolved = SnippetTemplateParser.substitute(
            command,
            mapOf(
                "first" to "{{second}}",
                "second" to "world",
            ),
        )
        assertEquals("echo {{second}} world", resolved)
    }

    @Test
    fun preservesMultilineAndUtf8Characters() {
        val command = "cd {{dir}}\necho \"Héllo 日本語 {{name}}\"\n"
        val resolved = SnippetTemplateParser.substitute(
            command,
            mapOf(
                "dir" to "/srv/app",
                "name" to "🚀",
            ),
        )
        assertEquals("cd /srv/app\necho \"Héllo 日本語 🚀\"\n", resolved)
    }
}
