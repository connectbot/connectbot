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

import androidx.annotation.StringRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.connectbot.R
import org.connectbot.data.entity.Host
import org.connectbot.util.HostConstants
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.channels.SocketChannel
import java.util.UUID

internal const val MAX_JUMP_HOSTS = 32

internal class JumpHostChainException(@StringRes val messageResId: Int) : IOException("Invalid jump host chain")

/** Resolve the whole chain before opening sockets, ordered from nearest to outermost hop. */
internal fun resolveJumpHostChain(target: Host, findHost: (UUID) -> Host?): List<Host> {
    val chain = mutableListOf<Host>()
    val visited = mutableSetOf(target.id)
    var nextId = target.jumpHostId
    while (nextId != null) {
        if (!visited.add(nextId)) throw JumpHostChainException(R.string.terminal_jump_cycle)
        if (chain.size >= MAX_JUMP_HOSTS) throw JumpHostChainException(R.string.terminal_jump_too_deep)
        val nextHost = findHost(nextId) ?: throw JumpHostChainException(R.string.terminal_jump_not_found)
        chain.add(nextHost)
        nextId = nextHost.jumpHostId
    }
    return chain
}

/**
 * Whether the host accepts a direct TCP connection, honoring its IP version preference.
 * The lookup and all connection attempts share the host's fallback timeout, and any
 * failure counts as unreachable. [lookup] and [connect] are replaceable for tests.
 */
internal suspend fun isDirectlyReachable(
    host: Host,
    dispatcher: CoroutineDispatcher,
    lookup: suspend (String) -> List<InetAddress> = { detachedLookup(it, dispatcher) },
    connect: suspend (InetAddress, Int) -> Boolean = { address, port -> canConnect(address, port, dispatcher) },
): Boolean {
    val timeoutMs = host.jumpHostFallbackTimeout
        .coerceIn(HostConstants.MIN_JUMP_HOST_FALLBACK_TIMEOUT, HostConstants.MAX_JUMP_HOST_FALLBACK_TIMEOUT) * 1000L
    val hostname = host.hostname.trim().trim('[', ']')
    if (hostname.isEmpty()) return false
    return withTimeoutOrNull(timeoutMs) {
        val all = attempt { lookup(hostname) } ?: return@withTimeoutOrNull false
        val addresses = if (HostConstants.isIpAddress(hostname)) {
            all
        } else {
            when (host.ipVersion) {
                HostConstants.IPVERSION_IPV4_ONLY -> all.filterIsInstance<Inet4Address>()
                HostConstants.IPVERSION_IPV6_ONLY -> all.filterIsInstance<Inet6Address>()
                else -> all
            }
        }
        // Race all addresses; the first success wins and cancels the rest.
        channelFlow {
            addresses.forEach { address -> launch { send(attempt { connect(address, host.port) } == true) } }
        }.firstOrNull { it } != null
    } == true
}

/** Runs [block], turning any failure other than cancellation into null. */
private suspend fun <T> attempt(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    currentCoroutineContext().ensureActive()
    null
}

// Android's resolver ignores thread interrupts, so the lookup runs detached:
// the caller stops waiting once the timeout expires or the connect is cancelled,
// and the lookup finishes on its own in the background.
private suspend fun detachedLookup(hostname: String, dispatcher: CoroutineDispatcher): List<InetAddress> = CoroutineScope(dispatcher).async { InetAddress.getAllByName(hostname).toList() }.await()

// A blocking SocketChannel is closed when its thread is interrupted, so
// cancellation and the shared timeout stop the attempt immediately.
private suspend fun canConnect(address: InetAddress, port: Int, dispatcher: CoroutineDispatcher): Boolean = runInterruptible(dispatcher) {
    SocketChannel.open().use { it.connect(InetSocketAddress(address, port)) }
}
