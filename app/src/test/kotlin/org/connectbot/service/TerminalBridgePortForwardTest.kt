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
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.PortForward
import org.connectbot.data.entity.Profile
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.sshlib.PortForwarder
import org.connectbot.transport.SSH
import org.connectbot.util.HostConstants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockConstruction
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class TerminalBridgePortForwardTest {
    private val io = StandardTestDispatcher()
    private val main = StandardTestDispatcher()

    @Test
    fun cleanupBeforeCloseStartsReleasesListeningPort() {
        checkPortReleased(startCloseBeforeCleanup = false)
    }

    @Test
    fun cleanupWhileForwarderIsStoppingReleasesListeningPort() {
        checkPortReleased(startCloseBeforeCleanup = true)
    }

    // Issue #2771. Run the disconnect listener and transport shutdown in either order.
    private fun checkPortReleased(startCloseBeforeCleanup: Boolean) {
        val manager = mock(TerminalManager::class.java, RETURNS_DEEP_STUBS)
        val profile = Profile(name = "test")
        `when`(manager.profileRepository.getByIdOrDefaultBlocking(null)).thenReturn(profile)
        `when`(manager.colorRepository.getColorsForSchemeBlocking(profile.colorSchemeId)).thenReturn(IntArray(256))
        `when`(manager.colorRepository.getDefaultColorsForSchemeBlocking(profile.colorSchemeId)).thenReturn(intArrayOf(7, 0))
        val host = Host(nickname = "test", isTemporary = true, profileId = null)
        // Avoid loading the native terminal renderer on the JVM.
        val bridge = mockConstruction(Class.forName("org.connectbot.terminal.TerminalEmulatorImpl")).use {
            TerminalBridge(manager, host, CoroutineDispatchers(io, io, main))
        }
        bridge.setOnDisconnectedListener(manager)
        val ssh = SSH()
        bridge.transport = ssh

        val loopback = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, loopback).use { listener ->
            val port = listener.localPort
            val forward = PortForward(
                hostId = host.id,
                nickname = "local",
                type = HostConstants.PORTFORWARD_LOCAL,
                sourcePort = port,
                destAddr = "localhost",
                destPort = 80,
            )
            forward.setIdentifier(StoppingForwarder(listener))
            forward.setEnabled(true)
            ssh.addPortForward(forward)

            bridge.dispatchDisconnect(DisconnectReason.USER_REQUESTED)
            if (startCloseBeforeCleanup) {
                io.scheduler.runCurrent()
                assertFalse(forward.isEnabled())
            }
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
