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

package org.connectbot.util

import android.content.SharedPreferences
import androidx.core.content.edit
import org.connectbot.data.entity.HostCryptoConfig

private const val GLOBAL_CRYPTO_POLICY = "globalCryptoPolicy"
private const val MINIMUM_RSA_BITS = "globalCryptoMinimumRsaBits"
private const val MINIMUM_DH_BITS = "globalCryptoMinimumDhBits"
private const val KEX = "globalCryptoKex"
private const val CIPHER = "globalCryptoCipher"
private const val MAC = "globalCryptoMac"
private const val HOST_KEY = "globalCryptoHostKey"
private const val PUBKEY = "globalCryptoPubkey"

internal fun SharedPreferences.readGlobalCryptoPolicy(): HostCryptoConfig {
    val settings = all.orEmpty()
    return HostCryptoConfig(
        preset = settings[GLOBAL_CRYPTO_POLICY] as? String ?: "DEFAULT",
        kex = settings[KEX] as? String,
        cipher = settings[CIPHER] as? String,
        mac = settings[MAC] as? String,
        hostKey = settings[HOST_KEY] as? String,
        pubkey = settings[PUBKEY] as? String,
        minimumRsaBits = settings[MINIMUM_RSA_BITS] as? Int,
        minimumDhBits = settings[MINIMUM_DH_BITS] as? Int,
    )
}

internal fun SharedPreferences.writeGlobalCryptoPolicy(policy: HostCryptoConfig) = edit {
    putString(GLOBAL_CRYPTO_POLICY, policy.preset)
    putString(KEX, policy.kex)
    putString(CIPHER, policy.cipher)
    putString(MAC, policy.mac)
    putString(HOST_KEY, policy.hostKey)
    putString(PUBKEY, policy.pubkey)
    policy.minimumRsaBits?.let { putInt(MINIMUM_RSA_BITS, it) } ?: remove(MINIMUM_RSA_BITS)
    policy.minimumDhBits?.let { putInt(MINIMUM_DH_BITS, it) } ?: remove(MINIMUM_DH_BITS)
}
