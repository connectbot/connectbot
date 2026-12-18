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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.connectbot.data.entity.PortForward
import org.connectbot.sshlib.PortForwarder
import org.connectbot.sshlib.SshClient
import org.connectbot.sshlib.SshSession
import org.connectbot.util.HostConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume

class SSHCloseTest {
    private class ForwardingSSH(owner: SshClient?) : SSH() {
        init {
            client = owner
            authenticated = true
        }

        fun loseAuthentication() {
            authenticated = false
        }
    }

    private fun localForward() = PortForward(
        hostId = UUID.randomUUID(),
        nickname = "local",
        type = HostConstants.PORTFORWARD_LOCAL,
        sourcePort = 8022,
        destAddr = "localhost",
        destPort = 22,
    )

    @Test
    fun localForwardRequiresRegistrationAndReusesTheActiveListener() = runTest {
        val client = mock(SshClient::class.java)
        val listener = mock(PortForwarder::class.java)
        val ssh = ForwardingSSH(client)
        val forward = localForward()
        `when`(client.localPortForward(8022, "localhost", 22)).thenReturn(listener)

        assertFalse(ssh.enablePortForward(forward))
        assertFalse(ssh.disablePortForward(forward))
        ssh.addPortForward(forward)
        assertTrue(ssh.enablePortForward(forward))
        assertTrue(ssh.enablePortForward(forward))
        assertSame(listener, forward.getIdentifier())
        verify(client).localPortForward(8022, "localhost", 22)

        assertTrue(ssh.disablePortForward(forward))
        assertFalse(ssh.disablePortForward(forward))
        verify(listener).stop()
    }

    @Test
    fun enabledFlagWithoutAListenerCannotMakeForwardingSucceed() = runTest {
        val ssh = ForwardingSSH(null)
        val forward = localForward()
        ssh.addPortForward(forward)
        forward.setEnabled(true)

        assertFalse(ssh.enablePortForward(forward))
        assertFalse(ssh.disablePortForward(forward))
        forward.setIdentifier("invalid handler")
        assertFalse(ssh.disablePortForward(forward))
    }

    @Test
    fun cancelledLocalOpenPropagatesAndAllowsRetry() = runTest {
        val client = mock(SshClient::class.java)
        val listener = mock(PortForwarder::class.java)
        val ssh = ForwardingSSH(client)
        val forward = localForward()
        ssh.addPortForward(forward)
        val cancelled = CancellationException("open cancelled")
        `when`(client.localPortForward(8022, "localhost", 22)).thenThrow(cancelled).thenReturn(listener)

        assertSame(cancelled, runCatching { ssh.enablePortForward(forward) }.exceptionOrNull())
        assertFalse(forward.isEnabled())
        assertNull(forward.getIdentifier())
        assertTrue(ssh.enablePortForward(forward))
        ssh.close()
        verify(listener).stop()
    }

    @Test
    fun staleListenerStopFailureDoesNotPublishTheForward() = runTest {
        val client = mock(SshClient::class.java)
        val listener = mock(PortForwarder::class.java)
        val ssh = ForwardingSSH(client)
        val forward = localForward()
        ssh.addPortForward(forward)
        doAnswer {
            ssh.loseAuthentication()
            listener
        }.`when`(client).localPortForward(8022, "localhost", 22)
        doAnswer { throw IllegalStateException("listener closed") }.`when`(listener).stop()

        assertFalse(ssh.enablePortForward(forward))
        assertFalse(forward.isEnabled())
        assertNull(forward.getIdentifier())
        ssh.close()
        verify(listener).stop()
        verify(client).disconnect()
    }

    @Test
    fun cancellingCloseDuringClientDisconnectStillReleasesJumpHost() = runTest {
        val client = mock(SshClient::class.java)
        val ssh = ForwardingSSH(client)
        val session = mock(SshSession::class.java)
        val jump = mock(SshClient::class.java)
        jumps(ssh).add(jump)
        SSH::class.java.getDeclaredField("session").apply { isAccessible = true }.set(ssh, session)
        lateinit var closing: Continuation<Unit>
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            closing = invocation.rawArguments.last() as Continuation<Unit>
            COROUTINE_SUSPENDED
        }.`when`(client).disconnect()

        val shutdown = async(start = CoroutineStart.UNDISPATCHED) { ssh.close() }
        shutdown.cancel()
        closing.resume(Unit)
        withTimeout(1_000) { shutdown.join() }

        assertTrue(shutdown.isCancelled)
        ssh.close()
        val order = inOrder(session, client, jump)
        order.verify(session).close()
        order.verify(client).disconnect()
        order.verify(jump).disconnect()
    }

    @Test
    fun reentrantCloseDrainsJumpHostsOnlyOnce() = runTest {
        val ssh = SSH()
        val first = mock(SshClient::class.java)
        val second = mock(SshClient::class.java)
        val reenter = AtomicBoolean(true)
        doAnswer {
            if (reenter.getAndSet(false)) runBlocking { ssh.close() }
            null
        }.`when`(second).disconnect()
        jumps(ssh).addAll(listOf(first, second))

        ssh.close()

        verify(first, times(1)).disconnect()
        verify(second, times(1)).disconnect()
        assertEquals(0, jumps(ssh).size)
    }

    @Test
    fun reentrantTargetCloseDoesNotCloseTargetTwice() = runTest {
        val ssh = SSH()
        val target = mock(SshClient::class.java)
        val reenter = AtomicBoolean(true)
        doAnswer {
            if (reenter.getAndSet(false)) runBlocking { ssh.close() }
            null
        }.`when`(target).disconnect()
        SSH::class.java.getDeclaredField("client").apply { isAccessible = true }.set(ssh, target)

        ssh.close()

        verify(target, times(1)).disconnect()
    }

    @Test
    fun shutdownDoesNotWaitForRemoteForwardAndDiscardsLateReply() = runTest {
        val ssh = object : SSH() {
            init {
                authenticated = true
            }
        }
        val client = mock(SshClient::class.java)
        val late = mock(PortForwarder::class.java)
        val forward = PortForward(
            hostId = UUID.randomUUID(),
            nickname = "remote",
            type = HostConstants.PORTFORWARD_REMOTE,
            sourcePort = 8022,
            destAddr = "localhost",
            destPort = 22,
        )
        SSH::class.java.getDeclaredField("client").apply { isAccessible = true }.set(ssh, client)
        ssh.addPortForward(forward)
        lateinit var reply: Continuation<PortForwarder?>
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            reply = invocation.rawArguments.last() as Continuation<PortForwarder?>
            COROUTINE_SUSPENDED
        }.`when`(client).remotePortForward(forward.sourceAddr, 8022, "localhost", 22)

        val opening = async(start = CoroutineStart.UNDISPATCHED) { ssh.enablePortForward(forward) }
        try {
            withTimeout(1_000) { ssh.close() }
            verify(client).disconnect()
        } finally {
            reply.resume(late)
        }
        assertFalse(opening.await())
        verify(late).stop()
        assertFalse(forward.isEnabled())
        assertNull(forward.getIdentifier())
    }

    @Test
    fun closingStopsSocksListenerBeforeDisconnectingAndClearsState() = runTest {
        val ssh = object : SSH() {
            fun markAuthenticated() {
                authenticated = true
            }
        }
        val client = mock(SshClient::class.java)
        val forwarder = mock(PortForwarder::class.java)
        val forward = PortForward(
            hostId = UUID.randomUUID(),
            nickname = "socks",
            type = HostConstants.PORTFORWARD_DYNAMIC5,
            sourcePort = 1080,
            destAddr = null,
            destPort = 0,
        )
        SSH::class.java.getDeclaredField("client").apply { isAccessible = true }.set(ssh, client)
        `when`(client.dynamicPortForward(1080)).thenReturn(forwarder)
        ssh.addPortForward(forward)
        ssh.markAuthenticated()
        assertTrue(ssh.enablePortForward(forward))

        ssh.close()

        val order = inOrder(forwarder, client)
        order.verify(forwarder).stop()
        order.verify(client).disconnect()
        assertFalse(forward.isEnabled())
        assertNull(forward.getIdentifier())
        assertFalse(ssh.enablePortForward(forward))
    }

    @Test
    fun disableForwardClearsStateAndRejectsInvalidRequests() = runTest {
        val ssh = object : SSH() {
            fun markAuthenticated() {
                authenticated = true
            }
        }
        val forward = PortForward(hostId = UUID.randomUUID(), nickname = "socks", type = HostConstants.PORTFORWARD_DYNAMIC5, sourcePort = 1080, destAddr = null, destPort = 0)
        val client = mock(SshClient::class.java)
        val forwarder = mock(PortForwarder::class.java)
        SSH::class.java.getDeclaredField("client").apply { isAccessible = true }.set(ssh, client)
        `when`(client.dynamicPortForward(1080)).thenReturn(forwarder)

        assertFalse(ssh.enablePortForward(forward))
        assertFalse(ssh.disablePortForward(forward))
        ssh.addPortForward(forward)
        assertFalse(ssh.disablePortForward(forward))
        ssh.markAuthenticated()
        assertFalse(ssh.disablePortForward(forward))
        assertTrue(ssh.enablePortForward(forward))
        assertTrue(ssh.disablePortForward(forward))
        verify(forwarder).stop()
        assertFalse(forward.isEnabled())
        assertNull(forward.getIdentifier())
    }

    @Test
    fun closeReleasesJumpHostsAfterSessionCancellationAndClientFailure() = runTest {
        val ssh = SSH()
        val session = mock(SshSession::class.java)
        val client = mock(SshClient::class.java)
        val jump = mock(SshClient::class.java)
        SSH::class.java.getDeclaredField("session").apply { isAccessible = true }.set(ssh, session)
        SSH::class.java.getDeclaredField("client").apply { isAccessible = true }.set(ssh, client)
        jumps(ssh).add(jump)
        doAnswer { throw CancellationException("writer stopped") }.`when`(session).close()
        doAnswer { throw IllegalStateException("already disconnected") }.`when`(client).disconnect()

        ssh.close()
        ssh.close()

        verify(session).close()
        verify(client).disconnect()
        verify(jump).disconnect()
        assertTrue(jumps(ssh).isEmpty())
    }

    @Test
    fun closeContinuesWhenForwarderStopFails() = runTest {
        val ssh = SSH()
        val client = mock(SshClient::class.java)
        val forwarder = mock(PortForwarder::class.java)
        val forward = PortForward(hostId = UUID.randomUUID(), nickname = "socks", type = HostConstants.PORTFORWARD_DYNAMIC5, sourcePort = 1080, destAddr = null, destPort = 0)
        forward.setIdentifier(forwarder)
        forward.setEnabled(true)
        ssh.addPortForward(forward)
        SSH::class.java.getDeclaredField("client").apply { isAccessible = true }.set(ssh, client)
        doAnswer { throw IllegalStateException("stop failed") }.`when`(forwarder).stop()

        ssh.close()

        verify(client).disconnect()
        assertFalse(forward.isEnabled())
        assertNull(forward.getIdentifier())
    }

    @Suppress("UNCHECKED_CAST")
    private fun jumps(ssh: SSH): MutableList<SshClient> = SSH::class.java.getDeclaredField("jumpClients").apply {
        isAccessible = true
    }.get(ssh) as MutableList<SshClient>
}
