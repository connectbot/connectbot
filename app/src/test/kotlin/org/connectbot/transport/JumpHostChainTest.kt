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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.connectbot.R
import org.connectbot.data.entity.Host
import org.connectbot.util.HostConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID

class JumpHostChainTest {
    private val target = Host(id = UUID(0, 1), jumpHostId = UUID(0, 2))

    @Test
    fun resolvesNearestToOutermost() {
        val outer = Host(id = UUID(0, 3))
        val inner = Host(id = UUID(0, 2), jumpHostId = UUID(0, 3))
        val hosts = listOf(inner, outer).associateBy { it.id }
        assertEquals(listOf(inner, outer), resolveJumpHostChain(target, hosts::get))
    }

    @Test
    fun missingNestedHostReportsMissingHost() {
        val error = assertThrows(JumpHostChainException::class.java) {
            resolveJumpHostChain(target) { if (it == UUID(0, 2)) Host(id = UUID(0, 2), jumpHostId = UUID(0, 3)) else null }
        }
        assertEquals(R.string.terminal_jump_not_found, error.messageResId)
    }

    @Test
    fun acceptsChainAtLimit() {
        val hosts = (2..MAX_JUMP_HOSTS + 1).map { id ->
            Host(id = UUID(0, id.toLong()), jumpHostId = if (id <= MAX_JUMP_HOSTS) UUID(0, id.toLong() + 1) else null)
        }.associateBy { it.id }
        assertEquals(MAX_JUMP_HOSTS, resolveJumpHostChain(target, hosts::get).size)
    }

    @Test
    fun rejectsChainOverLimit() {
        val error = assertThrows(JumpHostChainException::class.java) {
            resolveJumpHostChain(target) { Host(id = it, jumpHostId = UUID(0, it.leastSignificantBits + 1)) }
        }
        assertEquals(R.string.terminal_jump_too_deep, error.messageResId)
    }

    @Test
    fun directConnectionDoesNotLookUpHosts() {
        assertEquals(emptyList<Host>(), resolveJumpHostChain(Host()) { error("Unexpected lookup") })
    }

    // Real sockets need a real IO dispatcher.
    @Test
    fun listeningPortIsDirectlyReachable() = runBlocking {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            assertTrue(isDirectlyReachable(Host(hostname = "127.0.0.1", port = server.localPort, jumpHostFallbackTimeout = 1), Dispatchers.IO))
        }
    }

    @Test
    fun closedPortIsNotDirectlyReachable() = runBlocking {
        val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        assertFalse(isDirectlyReachable(Host(hostname = "127.0.0.1", port = port, jumpHostFallbackTimeout = 1), Dispatchers.IO))
    }

    @Test
    fun blankHostnameIsNotDirectlyReachable() = runBlocking {
        assertFalse(isDirectlyReachable(Host(hostname = " "), Dispatchers.IO))
    }

    @Test
    fun outOfRangePortIsNotDirectlyReachable() = runBlocking {
        assertFalse(isDirectlyReachable(Host(hostname = "127.0.0.1", port = 70_000, jumpHostFallbackTimeout = 1), Dispatchers.IO))
    }

    // The tests below replace lookup and connect, so they run on virtual time without a network.
    private val v4 = InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1))
    private val v6 = InetAddress.getByAddress(ByteArray(16).also { it[15] = 1 })
    private val fallbackHost = Host(hostname = "example.com", port = 22, jumpHostFallbackTimeout = 1)

    @Test
    fun slowLookupCountsTowardsTimeout() = runTest {
        assertFalse(isDirectlyReachable(fallbackHost, dispatcher(), lookup = { awaitCancellation() }, connect = { _, _ -> true }))
        assertEquals(1000L, currentTime)
    }

    @Test
    fun unansweredAddressesShareOneTimeout() = runTest {
        assertFalse(isDirectlyReachable(fallbackHost, dispatcher(), lookup = { listOf(v4, v6, v4) }, connect = { _, _ -> awaitCancellation() }))
        assertEquals(1000L, currentTime)
    }

    @Test
    fun reachableAddressWinsWithoutWaitingForOthers() = runTest {
        val reachable = isDirectlyReachable(fallbackHost, dispatcher(), lookup = { listOf(v6, v4) }) { address, _ ->
            if (address == v6) awaitCancellation()
            delay(10)
            true
        }
        assertTrue(reachable)
        assertEquals(10L, currentTime)
    }

    @Test
    fun cancellationStopsPendingProbe() = runTest {
        val probe = launch { isDirectlyReachable(fallbackHost.copy(jumpHostFallbackTimeout = 60), dispatcher(), lookup = { listOf(v4) }, connect = { _, _ -> awaitCancellation() }) }
        advanceTimeBy(100)
        probe.cancelAndJoin()
        assertTrue(probe.isCancelled)
        assertEquals(100L, currentTime)
    }

    @Test
    fun failuresCountAsUnreachable() = runTest {
        assertFalse(isDirectlyReachable(fallbackHost, dispatcher(), lookup = { throw IllegalStateException("resolver") }, connect = { _, _ -> true }))
        assertFalse(isDirectlyReachable(fallbackHost, dispatcher(), lookup = { listOf(v4) }, connect = { _, _ -> throw IllegalArgumentException("port") }))
    }

    @Test
    fun ipVersionPreferenceFiltersAddresses() = runTest {
        val tried = mutableListOf<InetAddress>()
        val probe: suspend (InetAddress, Int) -> Boolean = { address, _ ->
            tried.add(address)
            false
        }
        isDirectlyReachable(fallbackHost.copy(ipVersion = HostConstants.IPVERSION_IPV4_ONLY), dispatcher(), lookup = { listOf(v4, v6) }, connect = probe)
        assertEquals(listOf(v4), tried)
        tried.clear()
        isDirectlyReachable(fallbackHost.copy(ipVersion = HostConstants.IPVERSION_IPV6_ONLY), dispatcher(), lookup = { listOf(v4, v6) }, connect = probe)
        assertEquals(listOf(v6), tried)
    }

    private fun TestScope.dispatcher() = StandardTestDispatcher(testScheduler)
}
