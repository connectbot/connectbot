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

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.connectbot.R
import org.connectbot.data.HostRepository
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.KnownHost
import org.connectbot.logging.LocalTree
import org.connectbot.service.TerminalBridge
import org.connectbot.service.TerminalManager
import org.connectbot.sshlib.KeyFingerprint
import org.connectbot.sshlib.PublicKey
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import timber.log.Timber
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class SSHRekeyOutputTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = mock(HostRepository::class.java)
    private val manager = mock(TerminalManager::class.java)
    private val bridge = mock(TerminalBridge::class.java)
    private val host = Host(id = UUID(0, 7), hostname = "server")
    private val keyBytes = byteArrayOf(1, 2, 3, 4)
    private val key = PublicKey("ssh-ed25519", keyBytes)
    private val localTree = LocalTree()

    @Before
    fun setUp() {
        Timber.plant(localTree)
        synchronized(LocalTree.logBuffer) { LocalTree.logBuffer.clear() }
    }

    @After
    fun tearDown() {
        Timber.uproot(localTree)
        synchronized(LocalTree.logBuffer) { LocalTree.logBuffer.clear() }
    }

    init {
        `when`(manager.res).thenReturn(context.resources)
        `when`(manager.hostRepository).thenReturn(repository)
        `when`(repository.getKnownHostsForHostBlocking(host.id)).thenReturn(
            listOf(
                KnownHost(
                    hostId = host.id,
                    hostname = host.hostname,
                    port = host.port,
                    hostKeyAlgo = key.type,
                    hostKey = keyBytes,
                ),
            ),
        )
    }

    private inner class TestSSH(initiallyConnected: Boolean) : SSH(host, bridge, manager) {
        init {
            connected = initiallyConnected
        }

        fun verifier() = ConnectBotHostKeyVerifier()
    }

    @Test
    fun initialHostKeyVerificationWritesSuccessToTerminal() = runTest {
        val ssh = TestSSH(initiallyConnected = false)

        assertTrue(ssh.verifier().verify(key))

        verify(bridge).outputLine(expectedVerificationMessage())
        synchronized(LocalTree.logBuffer) {
            assertTrue(LocalTree.logBuffer.any { it.contains(expectedVerificationMessage()) })
        }
    }

    @Test
    fun rekeyHostKeyVerificationDoesNotWriteSuccessToTerminal() = runTest {
        val ssh = TestSSH(initiallyConnected = true)

        assertTrue(ssh.verifier().verify(key))

        verify(bridge, never()).outputLine(expectedVerificationMessage())
        synchronized(LocalTree.logBuffer) {
            assertTrue(LocalTree.logBuffer.any { it.contains(expectedVerificationMessage()) })
        }
    }

    private fun expectedVerificationMessage(): String {
        val fingerprint = "\nMD5:" + KeyFingerprint.md5(keyBytes) + "\n" + KeyFingerprint.sha256(keyBytes)
        return context.resources.getString(R.string.terminal_sucess, "Ed25519", fingerprint)
    }
}
