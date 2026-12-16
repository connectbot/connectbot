/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2007-2026 Kenny Root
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
import android.net.Uri
import org.connectbot.data.EntityIds
import org.connectbot.data.HostRepository
import org.connectbot.data.entity.Host
import timber.log.Timber

/**
 * Factory for creating and managing transport instances.
 *
 * @author Kenny Root
 */
object TransportFactory {
    private const val TAG = "CB.TransportFactory"

    /**
     * Get a transport instance by protocol name.
     * @param protocol The protocol name (e.g., "ssh", "telnet", "local")
     * @return Transport instance or null if protocol is not recognized
     */
    fun getTransport(protocol: String?): AbsTransport? = Transport.fromProtocol(protocol)?.createInstance()

    /**
     * Parse a URI string for a given scheme.
     * @param scheme The URI scheme (protocol)
     * @param input The input string to parse
     * @return Parsed URI or null if parsing fails
     */
    fun getUri(scheme: String, input: String): Uri? {
        Timber.d("Attempting to discover URI for scheme=$scheme on input=$input")
        val transport = Transport.fromProtocol(scheme)
        if (transport is Transport.Local) {
            Timber.d("Got to the local parsing area")
        }
        return transport?.parseUri(input)
    }

    /**
     * Get all available transport protocol names.
     * @return Array of protocol names
     */
    fun getTransportNames(): Array<String> = Transport.allTransports().map { it.protocolName }.toTypedArray()

    /**
     * Check if two transports are of the same type.
     * @param a First transport
     * @param b Second transport
     * @return true if both transports are of the same class
     */
    fun isSameTransportType(a: AbsTransport?, b: AbsTransport?): Boolean {
        if (a == null || b == null) return false
        return a::class == b::class
    }

    /**
     * Check if a protocol supports port forwarding.
     * @param protocol The protocol name
     * @return true if the protocol supports port forwarding
     */
    fun canForwardPorts(protocol: String): Boolean {
        val transport = Transport.fromProtocol(protocol)
        // Only SSH supports port forwarding
        return transport is Transport.Ssh
    }

    /**
     * Get the format hint for a given protocol.
     * @param protocol The protocol name
     * @param context Android context for accessing resources
     * @return Format hint string
     */
    fun getFormatHint(protocol: String, context: Context): String = Transport.fromProtocol(protocol)?.getFormatHint(context) ?: "???"

    /** Resolve a saved connection or build a host from the same connection details. */
    suspend fun findOrCreateHost(hostRepository: HostRepository, uri: Uri): Host {
        uri.getQueryParameter("hostId")?.let { value ->
            val id = EntityIds.parse(value)
            hostRepository.findHostById(id)?.let { return it }
        }
        val transport = getTransport(uri.scheme) ?: run {
            Timber.e("Unknown transport scheme: ${uri.scheme}")
            throw IllegalStateException("Unknown transport scheme: ${uri.scheme}")
        }

        val connectionUri = uri.normalizeShortcutAuthority()
        val selection = mutableMapOf<String, String>()
        transport.getSelectionArgs(connectionUri, selection)

        if (selection.isEmpty()) {
            Timber.e("Transport ${uri.scheme} failed to do something useful with URI=$uri")
            throw IllegalStateException("Failed to get needed selection arguments")
        }

        return hostRepository.findHost(selection) ?: transport.createHost(connectionUri)
    }

    // Host.getUri() used Uri.Builder.authority(), escaping the separators along with
    // the values. Android then sees the entire authority as a hostname.
    private fun Uri.normalizeShortcutAuthority(): Uri {
        val encoded = encodedAuthority ?: return this
        if (fragment == null || '@' in encoded || ':' in encoded) return this

        val address = authority ?: return this
        val port = address.substringAfterLast(':', "").toIntOrNull() ?: return this
        if (port !in 1..65535) return this

        val userHost = address.substringBeforeLast(':')
        val separator = userHost.lastIndexOf('@')
        val normalized = buildString {
            if (separator >= 0) {
                append(Uri.encode(userHost.substring(0, separator)))
                append('@')
            }
            append(Uri.encode(userHost.substring(separator + 1)))
            append(':')
            append(port)
        }
        return buildUpon().encodedAuthority(normalized).build()
    }
}
