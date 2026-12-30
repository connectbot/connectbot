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

package org.connectbot.service

import android.app.Application
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.PortForward
import org.connectbot.data.entity.Profile
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.sshlib.PortForwarder
import org.connectbot.terminal.TerminalDimensions
import org.connectbot.transport.AbsTransport
import org.connectbot.transport.SSH
import org.connectbot.util.HostConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockConstruction
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class TerminalBridgePortForwardTest {
    private val io = StandardTestDispatcher()
    private val main = StandardTestDispatcher()

    @Test
    fun stayConnectedWaitsForManualRetryAfterLegacyMismatch() {
        val bridge = createBridge()
        bridge.host = bridge.host.copy(stayConnected = true)
        val transport = mock(SSH::class.java)
        `when`(transport.legacyMismatch).thenReturn(AbsTransport.LegacyMismatch(bridge.host, null))
        bridge.transport = transport
        bridge.dispatchDisconnect(DisconnectReason.IO_ERROR)
        verify(bridge.manager, never()).requestReconnect(bridge)
        assertTrue(bridge.isDisconnected)
    }

    @Test
    fun stayConnectedStillRetriesOrdinaryNetworkFailures() {
        val bridge = createBridge()
        bridge.host = bridge.host.copy(stayConnected = true)
        bridge.transport = mock(SSH::class.java)
        bridge.dispatchDisconnect(DisconnectReason.IO_ERROR)
        verify(bridge.manager).requestReconnect(bridge)
    }

    @Test
    fun cleanupBeforeCloseStartsReleasesListeningPort() {
        checkPortReleased { bridge, _ ->
            bridge.dispatchDisconnect(DisconnectReason.USER_REQUESTED)
        }
    }

    @Test
    fun cleanupWhileForwarderIsStoppingReleasesListeningPort() {
        checkPortReleased { bridge, forward ->
            bridge.dispatchDisconnect(DisconnectReason.USER_REQUESTED)
            io.scheduler.runCurrent()
            assertFalse(forward.isEnabled())
        }
    }

    @Test
    fun reconnectThenImmediateDisconnectReleasesPreviousListener() {
        checkPortReleased { bridge, _ ->
            val previous = bridge.transport
            bridge.startConnection()
            assertNotSame(previous, bridge.transport)
            // Cancel the queued connection before it opens a network connection.
            bridge.dispatchDisconnect(DisconnectReason.USER_REQUESTED)
        }
    }

    @Test
    fun disconnectBeforeTransportCreationStillNotifiesManager() {
        val bridge = createBridge()
        bridge.dispatchDisconnect(DisconnectReason.USER_REQUESTED)
        main.scheduler.runCurrent()
        io.scheduler.advanceUntilIdle()

        assertTrue(bridge.isDisconnected)
        verify(bridge.manager).onDisconnected(bridge)
    }

    @Test
    fun transportCancellationDoesNotStrandLaterWrites() {
        val bridge = createBridge()
        var writes = 0
        bridge.transport = object : SSH() {
            override suspend fun write(buffer: ByteArray) {
                writes++
                if (writes == 1) throw CancellationException("old writer cancelled")
            }
        }
        bridge.writeToTransport(1)
        io.scheduler.runCurrent()
        repeat(32) { bridge.writeToTransport(it) }
        io.scheduler.runCurrent()
        assertEquals(33, writes)
        bridge.cleanup()
    }

    @Test
    fun failedTransfersReportTheirCauseAndAllowTheNextWrite() = runTest(io) {
        val bridge = createBridge()
        val brokenPipe = IOException("broken pipe")
        val closedSession = IllegalStateException("session closed")
        var writes = 0
        bridge.transport = object : SSH() {
            override suspend fun write(buffer: ByteArray) {
                when (++writes) {
                    1 -> throw brokenPipe
                    2 -> throw closedSession
                }
            }
        }

        withTimeout(500) {
            for (failure in listOf(brokenPipe, closedSession)) {
                val reported = runCatching { bridge.writeTransfer(byteArrayOf(1)) }.exceptionOrNull()
                assertEquals(failure.javaClass, reported?.javaClass)
                assertEquals(failure.message, reported?.message)
            }
            bridge.writeTransfer(byteArrayOf(2))
        }
        bridge.cleanup()
        bridge.writeToTransport(3)
        io.scheduler.runCurrent()
        assertEquals(3, writes)
    }

    @Test
    fun transferAfterCleanupReturnsFailure() {
        val bridge = createBridge()
        bridge.cleanup()
        runTest(io) {
            val result = runCatching {
                withTimeout(500) { bridge.writeTransfer(byteArrayOf(1)) }
            }
            assertTrue("Unexpected result $result", result.exceptionOrNull() is IOException)
        }
    }

    @Test
    fun cleanupFailsBothInFlightAndQueuedTransfers() = runTest(io) {
        val bridge = createBridge()
        var writes = 0
        bridge.transport = object : SSH() {
            override suspend fun write(buffer: ByteArray) {
                writes++
                awaitCancellation()
            }
        }
        val transfers = List(2) {
            async { runCatching { bridge.writeTransfer(byteArrayOf(1)) } }
        }
        io.scheduler.runCurrent()
        assertEquals(1, writes)

        bridge.cleanup()

        for (transfer in transfers) {
            val result = withTimeout(500) { transfer.await() }
            assertTrue("Unexpected result $result", result.exceptionOrNull() is IOException)
        }
        assertEquals(1, writes)
    }

    private fun createBridge(): TerminalBridge {
        val manager = mock(TerminalManager::class.java, RETURNS_DEEP_STUBS)
        val profile = Profile(name = "test")
        `when`(manager.profileRepository.getByIdOrDefaultBlocking(null)).thenReturn(profile)
        `when`(manager.colorRepository.getColorsForSchemeBlocking(profile.colorSchemeId)).thenReturn(IntArray(256))
        `when`(manager.colorRepository.getDefaultColorsForSchemeBlocking(profile.colorSchemeId)).thenReturn(intArrayOf(7, 0))
        val host = Host(nickname = "test", isTemporary = true, profileId = null)
        // Avoid loading the native terminal renderer on the JVM.
        val bridge = mockConstruction(Class.forName("org.connectbot.terminal.TerminalEmulatorImpl")).use {
            TerminalBridge(manager, host, sessionId = 1L, dispatchers = CoroutineDispatchers(io, io, main))
        }
        bridge.setOnDisconnectedListener(manager)
        return bridge
    }

    // Issue #2771. Keep connection work queued while the test controls shutdown order.
    private fun checkPortReleased(disconnect: (TerminalBridge, PortForward) -> Unit) {
        val bridge = createBridge()
        `when`(bridge.terminalEmulator.dimensions).thenReturn(TerminalDimensions(24, 80))
        bridge.startConnection()
        val ssh = bridge.transport as SSH

        val loopback = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, loopback).use { listener ->
            val port = listener.localPort
            val forward = PortForward(
                hostId = bridge.host.id,
                nickname = "local",
                type = HostConstants.PORTFORWARD_LOCAL,
                sourcePort = port,
                destAddr = "localhost",
                destPort = 80,
            )
            forward.setIdentifier(StoppingForwarder(listener))
            forward.setEnabled(true)
            ssh.addPortForward(forward)

            disconnect(bridge, forward)
            assertFalse(listener.isClosed)
            main.scheduler.runCurrent()
            io.scheduler.advanceUntilIdle()

            ServerSocket(port, 1, loopback).use { assertTrue(it.isBound) }
        }
    }

    private class StoppingForwarder(private val listener: ServerSocket) : PortForwarder {
        override val boundHost = requireNotNull(listener.inetAddress.hostAddress)
        override val boundPort = listener.localPort
        override val isActive get() = !listener.isClosed

        override suspend fun stop() {
            // Model sshlib suspending to join the accept loop before closing its socket.
            delay(1)
            listener.close()
        }
    }
}
