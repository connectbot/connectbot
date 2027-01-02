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

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.connectbot.util.HostConstants
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SshProfileJsonTest {
    @Test
    fun parsesDocumentWithFormatAndVersion() {
        val json = """
            {
              "format": "connectbot-ssh-profiles",
              "version": 1,
              "profiles": [
                {"nickname": "alpha", "hostname": "198.51.100.10", "username": "user", "port": 22},
                {"hostname": "203.0.113.20", "username": "user"}
              ]
            }
        """.trimIndent()

        assertThat(SshProfileJson.isProfileDocument(json)).isTrue()
        val profiles = SshProfileJson.parse(json)
        assertThat(profiles).hasSize(2)
        assertThat(profiles[0].nickname).isEqualTo("alpha")
        assertThat(profiles[0].hostname).isEqualTo("198.51.100.10")
        assertThat(profiles[0].username).isEqualTo("user")
        assertThat(profiles[0].protocol).isEqualTo("ssh")
        assertThat(profiles[0].port).isEqualTo(22)
        // Derived nickname: username@hostname
        assertThat(profiles[1].nickname).isEqualTo("user@203.0.113.20")
    }

    @Test
    fun parsesBareArrayAndNonDefaultPortNickname() {
        val json = """
            [{"hostname": "example.org", "port": 2222}]
        """.trimIndent()

        assertThat(SshProfileJson.isProfileDocument(json)).isTrue()
        val profiles = SshProfileJson.parse(json)
        assertThat(profiles).hasSize(1)
        assertThat(profiles[0].nickname).isEqualTo("example.org:2222")
    }

    @Test
    fun acceptsUseKeysAliasAndStringBooleans() {
        val json = """
            {"format": "connectbot-ssh-profiles", "profiles": [
              {"hostname": "h", "use_keys": "no", "compression": "yes"}
            ]}
        """.trimIndent()

        val profile = SshProfileJson.parse(json).single()
        assertThat(profile.useKeys).isFalse()
        assertThat(profile.compression).isTrue()
    }

    @Test
    fun acceptsNumericStringsForPort() {
        val json = """
            {"format": "connectbot-ssh-profiles", "profiles": [
              {"hostname": "h", "port": "2200"}
            ]}
        """.trimIndent()

        assertThat(SshProfileJson.parse(json).single().port).isEqualTo(2200)
    }

    @Test
    fun rejectsInvalidPort() {
        assertThatThrownBy {
            SshProfileJson.parse("""{"format":"connectbot-ssh-profiles","profiles":[{"hostname":"h","port":0}]}""")
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("port")
    }

    @Test
    fun rejectsUnsupportedProtocol() {
        assertThatThrownBy {
            SshProfileJson.parse("""{"format":"connectbot-ssh-profiles","profiles":[{"hostname":"h","protocol":"ftp"}]}""")
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("protocol")
    }

    @Test
    fun rejectsInvalidColor() {
        assertThatThrownBy {
            SshProfileJson.parse("""{"format":"connectbot-ssh-profiles","profiles":[{"hostname":"h","color":"red"}]}""")
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("color")
    }

    @Test
    fun rejectsMissingHostname() {
        assertThatThrownBy {
            SshProfileJson.parse("""{"format":"connectbot-ssh-profiles","profiles":[{"nickname":"x"}]}""")
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("hostname")
    }

    @Test
    fun rejectsUnsupportedVersionAndWrongFormat() {
        assertThatThrownBy {
            SshProfileJson.parse("""{"format":"connectbot-ssh-profiles","version":2,"profiles":[{"hostname":"h"}]}""")
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("version")

        assertThatThrownBy {
            SshProfileJson.parse("""{"format":"something-else","profiles":[{"hostname":"h"}]}""")
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("format")
    }

    @Test
    fun rejectsEmptyProfileList() {
        assertThatThrownBy {
            SshProfileJson.parse("""{"format":"connectbot-ssh-profiles","profiles":[]}""")
        }.isInstanceOf(SshProfileException::class.java)
            .hasMessageContaining("no profiles")
    }

    @Test
    fun doesNotMistakeDatabaseExportForProfiles() {
        assertThat(SshProfileJson.isProfileDocument("""{"version":1,"hosts":[]}""")).isFalse()
        assertThat(SshProfileJson.isProfileDocument("not json")).isFalse()
    }

    @Test
    fun mapsToHostWithApplicationDefaults() {
        val profile = SshProfileJson.parse(
            """{"format":"connectbot-ssh-profiles","profiles":[
                 {"hostname":"198.51.100.10","username":"user","color":"#123ABC","postLogin":"tmux"}
               ]}""",
        ).single()

        val host = SshProfileJson.toHost(profile)
        assertThat(host.repositoryId).isEqualTo(EntityIds.LOCAL)
        assertThat(host.profileId).isEqualTo(EntityIds.DEFAULT_PROFILE)
        assertThat(host.pubkeyId).isEqualTo(HostConstants.PUBKEYID_ANY)
        assertThat(host.isTemporary).isFalse()
        assertThat(host.protocol).isEqualTo("ssh")
        assertThat(host.nickname).isEqualTo("user@198.51.100.10")
        assertThat(host.color).isEqualTo("#123ABC")
        assertThat(host.postLogin).isEqualTo("tmux")
        assertThat(host.useKeys).isTrue()
    }
}
