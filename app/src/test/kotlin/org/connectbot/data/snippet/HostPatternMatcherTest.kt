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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostPatternMatcherTest {
    private val prodHost = Host.createSshHost(
        nickname = "Prod Web 1",
        hostname = "web-1.prod.com",
        port = 22,
        username = "deploy",
    )

    private val ipHost = Host.createSshHost(
        nickname = "Internal DB",
        hostname = "10.0.5.1",
        port = 22,
        username = "admin",
    )

    @Test
    fun wildcardStarMatchesSubdomain() {
        assertTrue(HostPatternMatcher.matchesSpecificHost("*.prod.com", prodHost))
        assertFalse(HostPatternMatcher.matchesSpecificHost("*.prod.com", ipHost))
    }

    @Test
    fun wildcardQuestionMarkMatchesSingleCharacterAndEscapesDots() {
        assertTrue(HostPatternMatcher.matchesSpecificHost("10.0.?.1", ipHost))
        // Dot must be escaped so it does not match arbitrary characters.
        val fakeHost = ipHost.copy(hostname = "10x0x5x1")
        assertFalse(HostPatternMatcher.matchesSpecificHost("10.0.?.1", fakeHost))
    }

    @Test
    fun commaSeparatedPatternsMatchAnyToken() {
        val pattern = " *.staging.com , 10.0.?.1 ,  web-? "
        assertTrue(HostPatternMatcher.matchesSpecificHost(pattern, ipHost))
        assertFalse(HostPatternMatcher.matchesSpecificHost(pattern, prodHost))
    }

    @Test
    fun matchingIsCaseInsensitive() {
        assertTrue(HostPatternMatcher.matchesSpecificHost("*.PROD.COM", prodHost))
        assertTrue(HostPatternMatcher.matchesSpecificHost("DEPLOY@WEB-?.PROD.COM", prodHost))
        assertTrue(HostPatternMatcher.matchesSpecificHost("prod web ?", prodHost))
    }

    @Test
    fun matchesUsernameAtHostnameAndNickname() {
        assertTrue(HostPatternMatcher.matchesSpecificHost("deploy@*.prod.com", prodHost))
        assertFalse(HostPatternMatcher.matchesSpecificHost("root@*.prod.com", prodHost))
        assertTrue(HostPatternMatcher.matchesSpecificHost("Prod Web *", prodHost))
    }

    @Test
    fun regexMetacharactersAreEscapedSafely() {
        val weirdHost = Host.createSshHost(
            nickname = "box[1]+(a)$\\test",
            hostname = "host[1]+(a)$\\test.local",
            port = 22,
            username = "user",
        )
        assertTrue(HostPatternMatcher.matchesSpecificHost("host[1]+(a)$\\test.*", weirdHost))
        assertTrue(HostPatternMatcher.matchesSpecificHost("box[1]+(a)$\\*", weirdHost))
        assertFalse(
            HostPatternMatcher.matchesSpecificHost(
                "host[1]+(a)$\\test.*",
                weirdHost.copy(hostname = "host1(a)test.local"),
            ),
        )
    }

    @Test
    fun partitionsIntoThisHostAndGlobal() {
        val specific = Snippet(name = "Prod Nginx", command = "tail -f /var/log/nginx/error.log", hostPattern = "*.prod.com")
        val otherHost = Snippet(name = "DB Backup", command = "pg_dump", hostPattern = "10.0.?.1")
        val blankGlobal = Snippet(name = "Disk Free", command = "df -h", hostPattern = "")
        val starGlobal = Snippet(name = "Uptime", command = "uptime", hostPattern = " * ")

        val partitioned = HostPatternMatcher.partitionForHost(
            listOf(specific, otherHost, blankGlobal, starGlobal),
            prodHost,
        )

        assertEquals(listOf(specific), partitioned.hostSpecific)
        assertEquals(listOf(blankGlobal, starGlobal), partitioned.global)
    }

    @Test
    fun partitionWithNullHostReturnsOnlyGlobalSnippets() {
        val specific = Snippet(name = "Prod Nginx", command = "tail -f /var/log/nginx/error.log", hostPattern = "*.prod.com")
        val global = Snippet(name = "Uptime", command = "uptime", hostPattern = "")

        val partitioned = HostPatternMatcher.partitionForHost(listOf(specific, global), null)

        assertTrue(partitioned.hostSpecific.isEmpty())
        assertEquals(listOf(global), partitioned.global)
    }
}
