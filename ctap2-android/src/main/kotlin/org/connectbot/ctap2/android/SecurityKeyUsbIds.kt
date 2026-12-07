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

package org.connectbot.ctap2.android

/**
 * USB IDs of FIDO security keys that ConnectBot recognizes when they are already plugged in.
 * IDs follow libfido2's udev rules.
 */
internal object SecurityKeyUsbIds {
    /** Yubico: YubiKeys and Security Key by Yubico. */
    private const val YUBICO_VENDOR_ID = 0x1050

    /** pid.codes open hardware, including SoloKeys. */
    private const val PID_CODES_VENDOR_ID = 0x1209

    /**
     * Google. Only the FIDO2 Titan Security Key product is matched: Google's vendor ID is shared
     * with Pixel phones and other devices that are not security keys.
     */
    private const val GOOGLE_VENDOR_ID = 0x18D1
    private const val GOOGLE_TITAN_PRODUCT_ID = 0x5026

    private val ALL_PRODUCTS = setOf(YUBICO_VENDOR_ID, PID_CODES_VENDOR_ID)

    fun isSecurityKey(vendorId: Int, productId: Int): Boolean = vendorId in ALL_PRODUCTS ||
        (vendorId == GOOGLE_VENDOR_ID && productId == GOOGLE_TITAN_PRODUCT_ID)
}
