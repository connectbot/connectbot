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
import org.connectbot.service.PromptManager
import org.connectbot.service.TerminalBridge
import org.connectbot.service.TerminalManager
import org.connectbot.sshlib.KeyFingerprint
import org.connectbot.sshlib.PublicKey
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoMoreInteractions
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

    @Test
    fun initialHostKeyVerificationWritesSuccessToTerminal() = runTest {
        val verifier = SSH(host, bridge, manager).ConnectBotHostKeyVerifier()

        assertTrue(verifier.verify(key))

        verify(bridge).outputLine(expectedVerificationMessage())
        assertLogContains("${host.hostname}: ${expectedVerificationMessage()}")
    }

    @Test
    fun rekeyHostKeyVerificationDoesNotWriteSuccessToTerminal() = runTest {
        val verifier = SSH(host, bridge, manager).ConnectBotHostKeyVerifier()
        assertTrue(verifier.verify(key))
        clearInvocations(bridge)
        synchronized(LocalTree.logBuffer) { LocalTree.logBuffer.clear() }

        assertTrue(verifier.verify(key))

        verifyNoMoreInteractions(bridge)
        assertLogContains("${host.hostname}: ${expectedVerificationMessage()}")
    }

    @Test
    fun bastionRekeyLogsTheVerifiedHost() = runTest {
        val destination = Host(id = UUID(0, 8), hostname = "destination", jumpHostId = host.id)
        val verifier = SSH(destination, bridge, manager).ConnectBotHostKeyVerifier(host)
        assertTrue(verifier.verify(key))
        clearInvocations(bridge)
        synchronized(LocalTree.logBuffer) { LocalTree.logBuffer.clear() }

        assertTrue(verifier.verify(key))

        verifyNoMoreInteractions(bridge)
        assertLogContains("${host.hostname}: ${expectedVerificationMessage()}")
    }

    @Test
    fun firstUseShowsFingerprintAndSavesApprovedKey() = runTest {
        `when`(repository.getKnownHostsForHostBlocking(host.id)).thenReturn(emptyList())
        answerFingerprintPrompt(true)

        assertTrue(SSH(host, bridge, manager).ConnectBotHostKeyVerifier().verify(key))

        verify(bridge).outputLine(context.getString(R.string.host_authenticity_warning, host.hostname))
        verify(bridge).outputLine(expectedFingerprintMessage())
        verify(repository).saveKnownHostBlocking(host, host.hostname, host.port, key.type, keyBytes)
        assertLogContains(expectedNewKeyWarningMessage())
    }

    @Test
    fun removingKnownKeyDuringSessionPromptsAgainAndLogsWarning() = runTest {
        val verifier = SSH(host, bridge, manager).ConnectBotHostKeyVerifier()
        assertTrue(verifier.verify(key))
        `when`(repository.getKnownHostsForHostBlocking(host.id)).thenReturn(emptyList())
        val prompts = answerFingerprintPrompt(false)
        clearInvocations(bridge)

        assertFalse(verifier.verify(key))

        verify(bridge).promptManager
        verifyNoMoreInteractions(bridge)
        verify(prompts).requestHostKeyFingerprintPrompt(
            host.hostname,
            "Ed25519",
            256,
            keyBytes,
            KeyFingerprint.randomArt(keyBytes, "Ed25519", 256),
            KeyFingerprint.bubblebabble(keyBytes),
            KeyFingerprint.sha256(keyBytes),
            KeyFingerprint.md5(keyBytes),
        )
        verify(repository, never()).saveKnownHostBlocking(host, host.hostname, host.port, key.type, keyBytes)
        synchronized(LocalTree.logBuffer) {
            assertTrue(LocalTree.logBuffer.any { it.contains(expectedFingerprintMessage()) })
        }
    }

    @Test
    fun changedKeyAtLoginShowsWarningAndRequiresApproval() = runTest {
        val oldKey = KnownHost(hostId = host.id, hostname = host.hostname, port = host.port, hostKeyAlgo = key.type, hostKey = byteArrayOf(9))
        `when`(repository.getKnownHostsForHostBlocking(host.id)).thenReturn(listOf(oldKey))
        val prompts = mock(PromptManager::class.java)
        `when`(bridge.promptManager).thenReturn(prompts)
        val question = context.getString(R.string.prompt_continue_connecting)
        `when`(prompts.requestBooleanPrompt(null, question)).thenReturn(true)

        assertTrue(SSH(host, bridge, manager).ConnectBotHostKeyVerifier().verify(key))

        verify(bridge).outputLine(context.getString(R.string.host_verification_failure_warning))
        verify(bridge).outputLine(expectedFingerprintMessage())
        verify(prompts).requestBooleanPrompt(null, question)
        verify(repository).saveKnownHostBlocking(host, host.hostname, host.port, key.type, keyBytes)
        assertLogContains(expectedChangedKeyWarningMessage())
    }

    @Test
    fun changedKeyDuringSessionLogsWarningWithoutTerminalOutput() = runTest {
        val verifier = SSH(host, bridge, manager).ConnectBotHostKeyVerifier()
        assertTrue(verifier.verify(key))
        val oldKey = KnownHost(hostId = host.id, hostname = host.hostname, port = host.port, hostKeyAlgo = key.type, hostKey = byteArrayOf(9))
        `when`(repository.getKnownHostsForHostBlocking(host.id)).thenReturn(listOf(oldKey))
        val prompts = mock(PromptManager::class.java)
        `when`(bridge.promptManager).thenReturn(prompts)
        val question = context.getString(R.string.prompt_continue_connecting)
        `when`(prompts.requestBooleanPrompt(expectedChangedKeyWarningMessage(), question)).thenReturn(true)
        clearInvocations(bridge)
        synchronized(LocalTree.logBuffer) { LocalTree.logBuffer.clear() }

        assertTrue(verifier.verify(key))

        verify(bridge).promptManager
        verifyNoMoreInteractions(bridge)
        verify(prompts).requestBooleanPrompt(expectedChangedKeyWarningMessage(), question)
        assertLogContains(expectedChangedKeyWarningMessage())
    }

    @Test
    fun unavailablePromptCannotApproveUnknownOrChangedKey() = runTest {
        val oldKey = KnownHost(hostId = host.id, hostname = host.hostname, port = host.port, hostKeyAlgo = key.type, hostKey = byteArrayOf(9))
        `when`(repository.getKnownHostsForHostBlocking(host.id)).thenReturn(emptyList(), listOf(oldKey))
        val verifier = SSH(host, null, manager).ConnectBotHostKeyVerifier()

        assertFalse(verifier.verify(key))
        assertFalse(verifier.verify(key))
        verify(repository, never()).saveKnownHostBlocking(host, host.hostname, host.port, key.type, keyBytes)
    }

    private suspend fun answerFingerprintPrompt(approved: Boolean): PromptManager {
        val prompts = mock(PromptManager::class.java)
        `when`(bridge.promptManager).thenReturn(prompts)
        `when`(
            prompts.requestHostKeyFingerprintPrompt(
                host.hostname,
                "Ed25519",
                256,
                keyBytes,
                KeyFingerprint.randomArt(keyBytes, "Ed25519", 256),
                KeyFingerprint.bubblebabble(keyBytes),
                KeyFingerprint.sha256(keyBytes),
                KeyFingerprint.md5(keyBytes),
            ),
        ).thenReturn(approved)
        return prompts
    }

    private fun expectedNewKeyWarningMessage(): String = context.getString(R.string.host_authenticity_warning, host.hostname) + "\n" + expectedFingerprintMessage()

    private fun expectedChangedKeyWarningMessage(): String {
        val header = String.format(
            "@   %s   @",
            context.getString(R.string.host_verification_failure_warning_header),
        )
        return listOf(
            header,
            host.hostname,
            context.getString(R.string.host_verification_failure_warning),
            expectedFingerprintMessage(),
        ).joinToString("\n")
    }

    private fun assertLogContains(message: String) {
        synchronized(LocalTree.logBuffer) {
            assertTrue(LocalTree.logBuffer.any { it.contains(message) })
        }
    }

    private fun expectedFingerprintMessage(): String {
        val fingerprint = "\nMD5:" + KeyFingerprint.md5(keyBytes) + "\n" + KeyFingerprint.sha256(keyBytes)
        return context.getString(R.string.host_fingerprint, "Ed25519", fingerprint)
    }

    private fun expectedVerificationMessage(): String {
        val fingerprint = "\nMD5:" + KeyFingerprint.md5(keyBytes) + "\n" + KeyFingerprint.sha256(keyBytes)
        return context.resources.getString(R.string.terminal_sucess, "Ed25519", fingerprint)
    }
}
