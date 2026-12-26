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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortForwardDestinationTest {
    @Test
    fun splitsHostnameAndIpv4Destinations() {
        assertEquals("localhost" to "80", splitDestination("localhost:80"))
        assertEquals("db.internal" to "3306", splitDestination("db.internal:3306"))
        assertEquals("192.168.1.10" to "22", splitDestination("192.168.1.10:22"))
    }

    @Test
    fun splitsBracketedIpv6Destinations() {
        assertEquals("::1" to "22", splitDestination("[::1]:22"))
        assertEquals("2001:db8::5" to "80", splitDestination("[2001:db8::5]:80"))
        assertEquals("fe80::1%wlan0" to "22", splitDestination("[fe80::1%wlan0]:22"))
    }

    @Test
    fun rejectsDestinationsWithoutAnUnambiguousPort() {
        listOf("", "localhost", "2001:db8::5:80", "::1:22", "[::1]", "[::1]22", "[::1:22", "[[::1]]:22", "[a]b]:22").forEach {
            assertNull(it, splitDestination(it))
        }
    }

    @Test
    fun formatsIpv6DestinationsWithBrackets() {
        assertEquals("[::1]:22", formatDestination("::1", 22))
        assertEquals("[2001:db8::5]:80", formatDestination("2001:db8::5", 80))
        assertEquals("localhost:80", formatDestination("localhost", 80))
        assertEquals("192.168.1.10:22", formatDestination("192.168.1.10", 22))
    }

    @Test
    fun formattedDestinationsSplitBackIntoTheSameHostAndPort() {
        listOf("::1" to 22, "2001:db8::5" to 80, "localhost" to 80, "192.168.1.10" to 22).forEach { (host, port) ->
            assertEquals(host to port.toString(), splitDestination(formatDestination(host, port)))
        }
    }
}
