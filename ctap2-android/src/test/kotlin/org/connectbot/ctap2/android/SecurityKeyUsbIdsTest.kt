/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2025-2026 Kenny Root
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

package org.connectbot.ctap2.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityKeyUsbIdsTest {
    @Test
    fun recognizesGoogleTitanSecurityKeys() {
        // Titan Security Key (FIDO2, USB-A/NFC and USB-C/NFC).
        assertTrue(SecurityKeyUsbIds.isSecurityKey(0x18D1, 0x5026))
    }

    @Test
    fun keepsRecognizingYubicoAndSoloKeys() {
        assertTrue(SecurityKeyUsbIds.isSecurityKey(0x1050, 0x0407))
        assertTrue(SecurityKeyUsbIds.isSecurityKey(0x1209, 0xBEEE))
    }

    @Test
    fun ignoresOtherGoogleDevices() {
        // Pixel phone in file transfer mode shares Google's vendor ID.
        assertFalse(SecurityKeyUsbIds.isSecurityKey(0x18D1, 0x4EE1))
        assertFalse(SecurityKeyUsbIds.isSecurityKey(0x046D, 0xC52B))
    }
}
