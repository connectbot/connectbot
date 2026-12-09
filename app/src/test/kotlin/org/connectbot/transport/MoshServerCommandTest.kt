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

package org.connectbot.transport

import org.connectbot.data.entity.Host
import org.junit.Assert.assertEquals
import org.junit.Test

class MoshServerCommandTest {
    @Test
    fun defaultServerAdvertises256Colors() {
        assertEquals(
            "sh -c '[ -n \"\$SSH_CONNECTION\" ] && printf \"\\nMOSH SSH_CONNECTION %s\\n\" \"\$SSH_CONNECTION\"; " +
                "exec env MOSH_SERVER_NETWORK_TMOUT=\"\${MOSH_SERVER_NETWORK_TMOUT:-604800}\" mosh-server new -c 256 -l LANG=en_US.UTF-8'",
            Mosh().buildMoshServerCommand(Host()),
        )
    }

    @Test
    fun blankLocaleUsesSameFallbackAsDefault() {
        val mosh = Mosh()
        assertEquals(mosh.buildMoshServerCommand(Host()), mosh.buildMoshServerCommand(Host(locale = " ")))
    }

    @Test
    fun explicitUsEnglishOverridesRemoteLocale() {
        val command = Mosh().buildMoshServerCommand(Host(locale = "en_US.UTF-8"))
        assertEquals(false, command.contains(" -l "))
        org.junit.Assert.assertTrue(command.contains("LC_ALL="))
    }

    @Test
    fun configuredPortFollowsNewSubcommand() {
        val command = Mosh().buildMoshServerCommand(
            Host(moshServer = "/usr/local/bin/mosh-server", moshPort = 60042, locale = "de_DE.UTF-8"),
        )
        assertEquals(
            "exec env LANG='\\''de_DE.UTF-8'\\'' LC_ALL='\\''de_DE.UTF-8'\\'' MOSH_SERVER_NETWORK_TMOUT=\"\${MOSH_SERVER_NETWORK_TMOUT:-604800}\" /usr/local/bin/mosh-server new -c 256 -p 60042'",
            command.substringAfter("; "),
        )
    }

    @Test
    fun customLocaleIsPassedAsOneShellWord() {
        val locale = "de_DE.UTF-8' with spaces"
        val command = Mosh().buildMoshServerCommand(
            Host(locale = locale, moshServer = "sh -c 'printf %s \"\$LC_ALL\"' --"),
        )
        val builder = ProcessBuilder("sh", "-c", command)
        builder.environment().remove("SSH_CONNECTION")
        val process = builder.start()
        assertEquals(locale, process.inputStream.bufferedReader().readText())
        assertEquals(0, process.waitFor())
    }

    @Test
    fun hostTimeoutOverridesServerSettingIncludingZero() {
        for (timeout in listOf(0, 86400, Int.MAX_VALUE)) {
            val command = Mosh().buildMoshServerCommand(Host(moshNetworkTimeout = timeout))
            org.junit.Assert.assertTrue(command.contains("MOSH_SERVER_NETWORK_TMOUT=$timeout "))
        }
    }

    @Test
    fun defaultTimeoutPreservesRemoteSetting() {
        val command = Mosh().buildMoshServerCommand(Host(moshServer = "sh -c 'printf %s \"\$MOSH_SERVER_NETWORK_TMOUT\"' --"))
        for (remote in listOf(null, "", "0", "86400", "two words *")) {
            val expected = remote.orEmpty().ifEmpty { "604800" }
            val builder = ProcessBuilder("sh", "-c", command)
            if (remote == null) builder.environment().remove("MOSH_SERVER_NETWORK_TMOUT") else builder.environment()["MOSH_SERVER_NETWORK_TMOUT"] = remote
            builder.environment().remove("SSH_CONNECTION")
            val process = builder.start()
            assertEquals(expected, process.inputStream.bufferedReader().readText())
            assertEquals(0, process.waitFor())
        }
    }
}
