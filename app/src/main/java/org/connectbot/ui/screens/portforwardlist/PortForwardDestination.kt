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

package org.connectbot.ui.screens.portforwardlist

private val bracketedDestination = Regex("""\[([^\[\]]*)]:(.*)""")

/**
 * Splits a port forward destination into its host and port text.
 *
 * Accepts `host:port` and, as OpenSSH does, `[address]:port` so an IPv6
 * address can keep its colons. An unbracketed IPv6 address such as
 * `2001:db8::5:80` is rejected because its last colon may belong to the
 * address. Returns null when the destination has no unambiguous port.
 */
internal fun splitDestination(destination: String): Pair<String, String>? {
    if (destination.startsWith("[")) {
        val (host, port) = bracketedDestination.matchEntire(destination)?.destructured ?: return null
        return host to port
    }
    val parts = destination.split(":")
    return if (parts.size == 2) parts[0] to parts[1] else null
}

/** Formats a destination as [splitDestination] reads it, bracketing IPv6 addresses. */
internal fun formatDestination(host: String?, port: Int): String = if (host?.contains(':') == true) "[$host]:$port" else "$host:$port"
