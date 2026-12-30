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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.connectbot.R
import org.connectbot.data.HostRepository
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.data.entity.KnownHost
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.service.DisconnectReason
import org.connectbot.service.TerminalBridge
import org.connectbot.service.TerminalManager
import org.connectbot.sshlib.AlgorithmCategory
import org.connectbot.sshlib.AuthHandler
import org.connectbot.sshlib.AuthResult
import org.connectbot.sshlib.ConnectResult
import org.connectbot.sshlib.KeyFingerprint
import org.connectbot.sshlib.LegacyOffer
import org.connectbot.sshlib.PublicKey
import org.connectbot.sshlib.SshClient
import org.connectbot.sshlib.SshClientConfig
import org.connectbot.sshlib.transport.KtorTcpTransport
import org.connectbot.sshlib.transport.TransportFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockConstruction
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID

class SSHJumpHostTest {
    private val fallbackHandler = mock(AuthHandler::class.java)
    private val manager = mock(TerminalManager::class.java)
    private val bridge = mock(TerminalBridge::class.java)
    private val repository = mock(HostRepository::class.java)

    private fun legacyFailure(
        additions: Map<AlgorithmCategory, List<String>>,
        minimumDhBits: Int? = null,
    ): ConnectResult.AlgorithmMismatch {
        val offer = mock(LegacyOffer::class.java)
        `when`(offer.additions).thenReturn(additions)
        `when`(offer.minimumDhBits).thenReturn(minimumDhBits)
        val mismatch = mock(ConnectResult.AlgorithmMismatch::class.java)
        `when`(mismatch.message).thenReturn("No matching algorithm")
        `when`(mismatch.legacyOffer()).thenReturn(offer)
        return mismatch
    }

    @Test
    fun legacySuggestionTargetsFailingJumpHostAndPreservesDefaultAlgorithms() = runTest {
        val jump = Host(hostname = "gateway.example")
        val target = Host(hostname = "destination.example", jumpHostId = jump.id, crypto = HostCryptoConfig(preset = "FUTURE"))
        stubHosts(jump)
        val failure = legacyFailure(
            mapOf(
                AlgorithmCategory.KEX to listOf("diffie-hellman-group1-sha1"),
                AlgorithmCategory.CIPHER to listOf("aes128-cbc", "aes256-cbc"),
            ),
            minimumDhBits = 1024,
        )
        val ssh = SSH(target, bridge, manager)
        mockConstruction(SshClient::class.java) { client, _ ->
            runBlocking { `when`(client.connect()).thenReturn(failure) }
        }.use { clients ->
            ssh.connect(this, dispatchers(), "UTF-8")
            assertEquals(1, clients.constructed().size)
            verify(clients.constructed().single()).disconnect()
        }
        val expected = HostCryptoConfig(
            preset = "CUSTOM",
            kex = "+diffie-hellman-group1-sha1",
            cipher = "+aes128-cbc,+aes256-cbc",
            minimumDhBits = 1024,
        )
        assertEquals(AbsTransport.LegacyMismatch(jump, expected), ssh.legacyMismatch)
        verify(bridge).dispatchDisconnect(DisconnectReason.IO_ERROR)
    }

    @Test
    fun reconnectReadsSavedPolicyAndClearsPreviousSuggestion() = runTest {
        val host = Host(hostname = "server.example")
        stubHosts(host)
        val custom = HostCryptoConfig(preset = "CUSTOM", hostKey = "+ssh-rsa")
        val failure = legacyFailure(mapOf(AlgorithmCategory.HOST_KEY to listOf("ssh-rsa")))
        val ssh = SSH(host, bridge, manager)
        mockConstruction(SshClient::class.java) { client, context ->
            val result = if (context.count == 1) failure else ConnectResult.AlgorithmMismatch("Unsupported cipher")
            runBlocking { `when`(client.connect()).thenReturn(result) }
        }.use {
            ssh.connect(this, dispatchers(), "UTF-8")
            assertEquals(AbsTransport.LegacyMismatch(host, custom), ssh.legacyMismatch)
            `when`(repository.findHostById(host.id)).thenReturn(host.copy(crypto = custom))
            ssh.connect(this, dispatchers(), "UTF-8")
            assertEquals("CUSTOM", ssh.getSshPolicyDetails().single().preset)
            assertNull(ssh.legacyMismatch)
        }
    }

    @Test
    fun nonDefaultPoliciesAndIncompleteOffersRequireManualReview() = runTest {
        val failure = legacyFailure(mapOf(AlgorithmCategory.HOST_KEY to listOf("ssh-rsa")))
        val incomplete = legacyFailure(emptyMap())
        mockConstruction(SshClient::class.java) { client, context ->
            runBlocking { `when`(client.connect()).thenReturn(if (context.count == 1) incomplete else failure) }
        }.use {
            for (preset in listOf("DEFAULT", "CUSTOM", "FUTURE", "FIPS")) {
                val host = Host(hostname = "server.example", isTemporary = true, crypto = HostCryptoConfig(preset = preset))
                val ssh = SSH(host, bridge, manager)
                ssh.connect(this, dispatchers(), "UTF-8")
                assertEquals(preset, AbsTransport.LegacyMismatch(host, null), ssh.legacyMismatch)
            }
        }
    }

    @Test
    fun selfReferencingJumpHostDisconnectsWithoutOverflow() = runTest {
        connectInvalidChain(Host(id = UUID(0, 2), nickname = "jump", jumpHostId = UUID(0, 2)))
    }

    @Test
    fun cyclicJumpHostsDisconnectWithoutOverflow() = runTest {
        connectInvalidChain(
            Host(id = UUID(0, 2), nickname = "first", jumpHostId = UUID(0, 3)),
            Host(id = UUID(0, 3), nickname = "second", jumpHostId = UUID(0, 2)),
        )
    }

    @Test
    fun jumpChainReturningToTargetDisconnectsWithoutOverflow() = runTest {
        connectInvalidChain(Host(id = UUID(0, 2), nickname = "jump", jumpHostId = UUID(0, 1)))
    }

    @Test
    fun directConnectionReportsLocalIpAddress() = runTest {
        val endpoint = InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 54321)
        assertEquals("127.0.0.1", connectDirectly(endpoint))
    }

    @Test
    fun directConnectionFallsBackToUnresolvedLocalHost() = runTest {
        val endpoint = InetSocketAddress.createUnresolved("local.example", 54321)
        assertEquals("local.example", connectDirectly(endpoint))
    }

    @Test
    fun directConnectionCanOmitLocalAddress() = runTest {
        assertNull(connectDirectly(null))
    }

    @Test
    fun validChainConnectsAndAuthenticatesOutermostFirst() = runTest {
        val outer = Host(id = UUID(0, 3), nickname = "outer", hostname = "outer.example", username = "alice")
        val inner = Host(id = UUID(0, 2), nickname = "inner", hostname = "inner.example", username = "alice", jumpHostId = UUID(0, 3))
        val target = Host(id = UUID(0, 1), nickname = "target", hostname = "target.example", username = "alice", jumpHostId = UUID(0, 2), wantSession = false)
        stubHosts(inner, outer)
        `when`(repository.getHostKeyAlgorithmsForHostBlocking(outer.id)).thenReturn(listOf("rsa-sha2-512"))
        `when`(repository.getHostKeyAlgorithmsForHostBlocking(inner.id)).thenReturn(listOf("ecdsa-sha2-nistp256"))
        `when`(repository.getHostKeyAlgorithmsForHostBlocking(target.id)).thenReturn(listOf("ssh-ed25519"))
        val configs = mutableListOf<SshClientConfig>()
        val tunnels = mutableListOf<TransportFactory>()
        val key = PublicKey("ssh-ed25519", ByteArray(32) { 1 })
        val resources = mock(Resources::class.java)
        val ssh = SSH(target, bridge, manager)
        val fingerprint = "\nMD5:${KeyFingerprint.md5(key.encoded)}\n${KeyFingerprint.sha256(key.encoded)}"
        `when`(manager.res).thenReturn(resources)
        `when`(resources.getString(R.string.terminal_sucess, ssh.getKeyType(key.type), fingerprint))
            .thenReturn("Verified host key")
        listOf(outer, inner, target).forEach { host ->
            val known = KnownHost(hostId = host.id, hostname = host.hostname, port = host.port, hostKeyAlgo = key.type, hostKey = key.encoded)
            `when`(repository.getKnownHostsForHostBlocking(host.id)).thenReturn(listOf(known))
        }
        mockConstruction(SshClient::class.java) { client, context ->
            val config = context.arguments()[0] as SshClientConfig
            configs.add(config)
            runBlocking {
                `when`(client.connect()).thenAnswer {
                    if (context.count == 1) runBlocking { config.transportFactory.create() }
                    runBlocking {
                        assertTrue(config.hostKeyVerifier.verify(key))
                        assertTrue(config.hostKeyVerifier.verify(key))
                    }
                    ConnectResult.Success
                }
                `when`(client.authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler))
                    .thenReturn(AuthResult.Success)
                val tunnel = mock(TransportFactory::class.java)
                tunnels.add(tunnel)
                `when`(client.openDirectTcpipTransport(anyString() ?: "", org.mockito.ArgumentMatchers.anyInt(), anyString() ?: "", org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn(tunnel)
                `when`(client.disconnectedFlow).thenReturn(MutableSharedFlow())
            }
        }.use { clients ->
            val endpoint = InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 54321)
            mockConstruction(KtorTcpTransport::class.java) { transport, _ ->
                `when`(transport.getLocalAddress()).thenReturn(endpoint)
            }.use { transports ->
                ssh.connect(this, dispatchers(), "UTF-8")
                assertEquals(1, transports.constructed().size)
                assertEquals("127.0.0.1", ssh.getLocalIpAddress())
            }
            val opened = clients.constructed()
            assertEquals(3, opened.size)
            assertEquals(listOf(0L, 0L, 0L), configs.map { it.handshakeTimeoutMs })
            assertEquals(
                listOf("rsa-sha2-512", "ecdsa-sha2-nistp256", "ssh-ed25519"),
                configs.map { it.hostKeyAlgorithms.substringBefore(',') },
            )
            val order = inOrder(*opened.toTypedArray())
            order.verify(opened[0]).connect()
            order.verify(opened[0]).authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler)
            order.verify(opened[0]).openDirectTcpipTransport(inner.hostname, inner.port)
            order.verify(opened[1]).connect()
            order.verify(opened[1]).authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler)
            order.verify(opened[1]).openDirectTcpipTransport(target.hostname, target.port)
            order.verify(opened[2]).connect()
            order.verify(opened[2]).authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler)
            verify(bridge).onConnected()
            verify(bridge, times(3)).outputLine("Verified host key")
            clearInvocations(bridge)
            configs.forEach { assertTrue(it.hostKeyVerifier.verify(key)) }
            verify(bridge, never()).outputLine(any())
            ssh.close()
            opened.forEach { verify(it).disconnect() }
        }
    }

    @Test
    fun failedInnerHopClosesPreviouslyConnectedOuterHop() = runTest {
        stubHosts(
            Host(id = UUID(0, 2), nickname = "inner", hostname = "inner.example", username = "alice", jumpHostId = UUID(0, 3)),
            Host(id = UUID(0, 3), nickname = "outer", hostname = "outer.example", username = "alice"),
        )
        mockConstruction(SshClient::class.java) { client, context ->
            val tunnel = mock(TransportFactory::class.java)
            runBlocking {
                `when`(client.connect()).thenReturn(
                    if (context.count == 2) ConnectResult.TransportError(IOException("Cannot reach inner hop")) else ConnectResult.Success,
                )
                `when`(client.authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler))
                    .thenReturn(AuthResult.Success)
                `when`(client.openDirectTcpipTransport(anyString() ?: "", org.mockito.ArgumentMatchers.anyInt(), anyString() ?: "", org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn(tunnel)
            }
        }.use { clients ->
            SSH(Host(id = UUID(0, 1), jumpHostId = UUID(0, 2)), bridge, manager).connect(this, dispatchers(), "UTF-8")
            assertEquals(2, clients.constructed().size)
            clients.constructed().forEach { verify(it).disconnect() }
            verify(bridge).dispatchDisconnect(DisconnectReason.IO_ERROR)
        }
    }

    private suspend fun TestScope.connectDirectly(endpoint: InetSocketAddress?): String? {
        val target = Host(hostname = "target.example", username = "alice", wantSession = false)
        val ssh = SSH(target, bridge, manager)
        mockConstruction(KtorTcpTransport::class.java) { transport, _ ->
            `when`(transport.getLocalAddress()).thenReturn(endpoint)
        }.use {
            mockConstruction(SshClient::class.java) { client, context ->
                val config = context.arguments()[0] as SshClientConfig
                runBlocking {
                    `when`(client.connect()).thenAnswer {
                        runBlocking { config.transportFactory.create() }
                        ConnectResult.Success
                    }
                    `when`(client.authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler))
                        .thenReturn(AuthResult.Success)
                    `when`(client.disconnectedFlow).thenReturn(MutableSharedFlow())
                }
            }.use {
                ssh.connect(this, dispatchers(), "UTF-8")
                verify(bridge).onConnected()
                return ssh.getLocalIpAddress().also { ssh.close() }
            }
        }
    }

    @Test
    fun destinationRekeyTimeSurvivesCloseAndResetsOnReconnect() = runTest {
        val host = Host(id = UUID(0, 1), hostname = "server.example", username = "alice", wantSession = false)
        stubHosts(host)
        val ssh = SSH(host, bridge, manager)
        mockConstruction(SshClient::class.java) { client, _ ->
            runBlocking {
                `when`(client.connect()).thenReturn(ConnectResult.Success)
                `when`(client.authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler))
                    .thenReturn(AuthResult.Success)
                `when`(client.disconnectedFlow).thenReturn(MutableSharedFlow())
                `when`(client.lastRekeyAtEpochMillis).thenReturn(null)
            }
        }.use { clients ->
            ssh.connect(this, dispatchers(), "UTF-8")
            assertNull(ssh.getSshLastRekeyAtEpochMillis())
            `when`(clients.constructed().single().lastRekeyAtEpochMillis).thenReturn(1234L)
            assertEquals(1234L, ssh.getSshLastRekeyAtEpochMillis())
            ssh.close()
            assertEquals(1234L, ssh.getSshLastRekeyAtEpochMillis())
            ssh.connect(this, dispatchers(), "UTF-8")
            assertEquals(2, clients.constructed().size)
            assertNull(ssh.getSshLastRekeyAtEpochMillis())
            ssh.close()
        }
    }

    @Test
    fun fallbackJumpHostIsSkippedWhenTargetIsDirectlyReachable() = runTest {
        val jump = Host(id = UUID(0, 2), nickname = "jump", hostname = "jump.example", username = "alice")
        val target = Host(id = UUID(0, 1), hostname = "target.example", username = "alice", jumpHostId = jump.id, jumpHostFallback = true, wantSession = false)
        stubHosts(jump)
        mockConstruction(SshClient::class.java) { client, _ ->
            stubSuccessfulClient(client)
        }.use { clients ->
            val res = mock(Resources::class.java)
            `when`(manager.res).thenReturn(res)
            `when`(res.getString(R.string.terminal_jump_checking_direct)).thenReturn("checking")
            val ssh = SSH(target, bridge, manager)
            val dispatchers = dispatchers()
            val probed = mutableListOf<Pair<Host, CoroutineDispatcher>>()
            ssh.directReachabilityProbe = { host, dispatcher ->
                // The status line must already be visible while the probe waits.
                verify(bridge).outputLine("checking")
                probed.add(host to dispatcher)
                true
            }
            ssh.connect(this, dispatchers, "UTF-8")
            assertEquals(listOf(target to dispatchers.io), probed)
            val direct = clients.constructed().single()
            verify(direct, never()).openDirectTcpipTransport(anyString() ?: "", org.mockito.ArgumentMatchers.anyInt(), anyString() ?: "", org.mockito.ArgumentMatchers.anyInt())
            verify(bridge).onConnected()
            ssh.close()
        }
    }

    @Test
    fun fallbackJumpHostIsUsedWhenTargetIsNotDirectlyReachable() = runTest {
        val jump = Host(id = UUID(0, 2), nickname = "jump", hostname = "jump.example", username = "alice")
        val target = Host(id = UUID(0, 1), hostname = "target.example", username = "alice", jumpHostId = jump.id, jumpHostFallback = true, wantSession = false)
        stubHosts(jump)
        mockConstruction(SshClient::class.java) { client, _ ->
            stubSuccessfulClient(client)
        }.use { clients ->
            val ssh = SSH(target, bridge, manager)
            ssh.directReachabilityProbe = { _, _ -> false }
            ssh.connect(this, dispatchers(), "UTF-8")
            val opened = clients.constructed()
            assertEquals(2, opened.size)
            verify(opened[0]).openDirectTcpipTransport(target.hostname, target.port)
            verify(bridge).onConnected()
            ssh.close()
        }
    }

    @Test
    fun jumpHostWithoutFallbackDoesNotProbeTarget() = runTest {
        val jump = Host(id = UUID(0, 2), nickname = "jump", hostname = "jump.example", username = "alice")
        val target = Host(id = UUID(0, 1), hostname = "target.example", username = "alice", jumpHostId = jump.id, wantSession = false)
        stubHosts(jump)
        mockConstruction(SshClient::class.java) { client, _ ->
            stubSuccessfulClient(client)
        }.use { clients ->
            val ssh = SSH(target, bridge, manager)
            ssh.directReachabilityProbe = { _, _ -> throw AssertionError("Probe must not run without fallback") }
            ssh.connect(this, dispatchers(), "UTF-8")
            assertEquals(2, clients.constructed().size)
            ssh.close()
        }
    }

    private fun stubSuccessfulClient(client: SshClient) = runBlocking {
        `when`(client.connect()).thenReturn(ConnectResult.Success)
        `when`(client.authenticate(anyString() ?: "", any(AuthHandler::class.java) ?: fallbackHandler))
            .thenReturn(AuthResult.Success)
        `when`(client.openDirectTcpipTransport(anyString() ?: "", org.mockito.ArgumentMatchers.anyInt(), anyString() ?: "", org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(mock(TransportFactory::class.java))
        `when`(client.disconnectedFlow).thenReturn(MutableSharedFlow())
    }

    private fun TestScope.dispatchers(): CoroutineDispatchers = StandardTestDispatcher(testScheduler).let {
        CoroutineDispatchers(it, it, it)
    }

    private fun stubHosts(vararg hosts: Host) {
        `when`(manager.hostRepository).thenReturn(repository)
        hosts.forEach { `when`(repository.findHostByIdBlocking(it.id)).thenReturn(it) }
    }

    private suspend fun TestScope.connectInvalidChain(vararg jumps: Host) {
        val target = Host(id = UUID(0, 1), nickname = "target", jumpHostId = UUID(0, 2))
        stubHosts(*(jumps.toList() + target).toTypedArray())
        mockConstruction(SshClient::class.java).use { connections ->
            SSH(target, bridge, manager).connect(this, dispatchers(), "UTF-8")
            assertTrue(connections.constructed().isEmpty())
        }
        verify(bridge).dispatchDisconnect(DisconnectReason.IO_ERROR)
    }
}
