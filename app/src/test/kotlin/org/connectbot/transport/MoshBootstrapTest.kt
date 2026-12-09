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

import android.content.res.Resources
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.connectbot.R
import org.connectbot.data.entity.Host
import org.connectbot.service.DisconnectReason
import org.connectbot.service.TerminalBridge
import org.connectbot.service.TerminalManager
import org.connectbot.sshlib.SessionExit
import org.connectbot.sshlib.SshClient
import org.connectbot.sshlib.SshSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.io.FileInputStream
import java.io.IOException
import java.net.InetSocketAddress

class MoshBootstrapTest {
    private val host = Host(hostname = "203.0.113.1")
    private val session = mock(SshSession::class.java)
    private val client = mock(SshClient::class.java)
    private val bridge = mock(TerminalBridge::class.java)
    private val mosh = Mosh().apply mosh@{
        setBridge(this@MoshBootstrapTest.bridge)
        SSH::class.java.getDeclaredField("client").apply {
            isAccessible = true
            set(this@mosh, client)
        }
    }

    @Test
    fun mosh_doesNotAdvertiseSshPortForwarding() {
        assertFalse(mosh.canForwardPorts())
    }

    @Test
    fun launcher_waitsForCompleteCredentialsAcrossPackets() = runTest {
        prepareSession(
            "a".repeat(65536) + "\n",
            "MOSH IP 203.0.113.1\nMOSH CONNECT",
            " 60001 abcdef",
            "ghijklmnopqrstuv\n",
        )

        `when`(session.stderr).thenReturn(Channel())
        `when`(session.exitInfo).thenReturn(CompletableDeferred())

        val credentials = mosh.launchMoshServer(host)

        assertEquals(Mosh.MoshCredentials("203.0.113.1", "60001", "abcdefghijklmnopqrstuv"), credentials)
        assertEquals(0L, testScheduler.currentTime)
        verify(session).requestExec(mosh.buildMoshServerCommand(host))
        verify(session, never()).requestShell()
        verify(session).close()
    }

    @Test
    fun launcher_usesSuccessfulSshPeerInsteadOfResolvingAgain() = runTest {
        prepareSession("MOSH SSH_CONNECTION 192.0.2.1 1234 10.0.0.2 22\nMOSH CONNECT 60001 abcdefghijklmnopqrstuv\n")
        `when`(client.remoteAddress).thenReturn(InetSocketAddress("203.0.113.2", 22))
        assertEquals("203.0.113.2", mosh.launchMoshServer(host)?.ip)
    }

    @Test
    fun launcher_jumpChannelUsesServerAddressWithoutLocalDnsOverride() = runTest {
        prepareSession("MOSH SSH_CONNECTION 192.0.2.1 1234 203.0.113.3 22\nMOSH CONNECT 60001 abcdefghijklmnopqrstuv\n")
        assertEquals("203.0.113.3", mosh.launchMoshServer(host)?.ip)
    }

    @Test
    fun launcher_withCrLf_parsesCredentials() = runTest {
        prepareSession("MOSH IP 203.0.113.1\r\nMOSH CONNECT 60001 abcdefghijklmnopqrstuv\r\n")

        assertEquals(
            Mosh.MoshCredentials("203.0.113.1", "60001", "abcdefghijklmnopqrstuv"),
            mosh.launchMoshServer(host),
        )
    }

    @Test
    fun launcher_withIncompleteCredentials_doesNotStartClient() = runTest {
        prepareSession("startup diagnostic\nMOSH IP 203.0.113.1\nMOSH CONNECT 60001 abcdef")

        assertNull(mosh.launchMoshServer(host))
        verify(bridge).outputLine("startup diagnostic")
        verify(session).close()
    }

    @Test
    fun launcher_withRejectedExec_closesChannelWithoutReading() = runTest {
        prepareSession()
        `when`(session.requestExec(mosh.buildMoshServerCommand(host))).thenReturn(false)

        assertNull(mosh.launchMoshServer(host))
        verify(session, never()).read()
        verify(session).close()
    }

    @Test
    fun launcher_withStderr_reportsServerDiagnostics() = runTest {
        prepareSession()
        val stderr = Channel<ByteArray>(Channel.UNLIMITED)
        val exit = CompletableDeferred<SessionExit?>()
        val resources = mock(Resources::class.java)
        `when`(resources.getString(R.string.terminal_mosh_server_exit_code, 1L)).thenReturn("Mosh server exit code 1")
        val manager = mock(TerminalManager::class.java)
        `when`(manager.res).thenReturn(resources)
        mosh.setManager(manager)
        `when`(session.stderr).thenReturn(stderr)
        `when`(session.exitInfo).thenReturn(exit)
        launch {
            val diagnostic = "Ungültige Locale\u001b[2J".encodeToByteArray()
            stderr.send(diagnostic.copyOfRange(0, 4))
            stderr.send(diagnostic.copyOfRange(4, diagnostic.size))
            stderr.close()
            exit.complete(SessionExit.Status(1))
        }

        assertNull(mosh.launchMoshServer(host))
        verify(bridge).outputLine("Ungültige Locale\uFFFD[2J")
        verify(bridge).outputLine("Mosh server exit code 1")
    }

    @Test
    fun launcher_limitsBothDiagnosticStreams() = runTest {
        val stdout = "a".repeat(65536)
        prepareSession(stdout)
        val stderr = Channel<ByteArray>(1)
        stderr.trySend("b".repeat(65536).encodeToByteArray())
        stderr.close()
        `when`(session.stderr).thenReturn(stderr)

        assertNull(mosh.launchMoshServer(host))
        verify(bridge).outputLine("a".repeat(8192))
        verify(bridge).outputLine("b".repeat(8192))
    }

    @Test
    fun launcher_atTimeout_reportsPartialStdoutWithoutProtocolRecords() = runTest {
        prepareSession("MOSH SSH_CONNECTION 192.0.2.1 1234 203.0.113.1 22\nstartup output")
        `when`(session.stderr).thenReturn(Channel())
        `when`(session.exitInfo).thenReturn(CompletableDeferred())

        assertNull(mosh.launchMoshServer(host))
        verify(bridge).outputLine("startup output")
        verify(session).close()
    }

    @Test
    fun sshDisconnect_afterHandoff_doesNotDisconnectMosh() = runTest {
        Mosh::class.java.getDeclaredField("initialSshDetached").apply {
            isAccessible = true
            setBoolean(mosh, true)
        }

        mosh.handleConnectionLost(null)

        verify(bridge, never()).dispatchDisconnect(DisconnectReason.REMOTE_EOF)
    }

    @Test
    fun clientEof_dispatchesDisconnectWhileTransportCanStillBeClosed() = runTest {
        prepareClientInput().apply {
            `when`(read(any(ByteArray::class.java), anyInt(), anyInt())).thenReturn(-1)
        }

        assertThrows(IOException::class.java) {
            runBlocking { mosh.read(ByteArray(32), 0, 32) }
        }

        verify(bridge).dispatchDisconnect(DisconnectReason.REMOTE_EOF)
        assertTrue(mosh.isConnected())
    }

    @Test
    fun clientReadFailure_dispatchesIoError() = runTest {
        prepareClientInput().apply {
            `when`(read(any(ByteArray::class.java), anyInt(), anyInt())).thenThrow(IOException("PTY closed"))
        }

        assertThrows(IOException::class.java) {
            runBlocking { mosh.read(ByteArray(32), 0, 32) }
        }

        verify(bridge).dispatchDisconnect(DisconnectReason.IO_ERROR)
        assertTrue(mosh.isConnected())
    }

    private fun prepareClientInput(): FileInputStream = mock(FileInputStream::class.java).also { input ->
        Mosh::class.java.getDeclaredField("moshInputStream").apply {
            isAccessible = true
            set(mosh, input)
        }
        Mosh::class.java.getDeclaredField("moshConnected").apply {
            isAccessible = true
            setBoolean(mosh, true)
        }
    }

    private suspend fun prepareSession(vararg chunks: String) {
        `when`(client.openSession()).thenReturn(session)
        `when`(session.requestExec(mosh.buildMoshServerCommand(host))).thenReturn(true)
        `when`(session.stderr).thenReturn(Channel<ByteArray>().apply { close() })
        `when`(session.exitInfo).thenReturn(CompletableDeferred<SessionExit?>(null))
        val output = ArrayDeque(chunks.map { it.toByteArray() })
        `when`(session.read()).thenAnswer { output.removeFirstOrNull() }
    }
}
