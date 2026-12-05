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

package org.connectbot.crypto

import android.util.Log
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

/**
 * Installs a JCA provider with ML-DSA-44/Ed25519 composite support.
 *
 * sshlib has no ML-DSA implementation of its own: it looks up ML-DSA services in the JCA
 * registry. Android's built-in "BC" provider predates ML-DSA, so it is replaced with
 * Bouncy Castle 1.87. Bouncy Castle's composite key generator resolves its ML-DSA-44 and
 * Ed25519 base generators through the provider name "BC", so the provider name cannot be
 * changed.
 */
object MldsaProvider {
    const val KEY_ALGORITHM = "MLDSA44-Ed25519-SHA512"
    private const val TAG = "CB.MldsaProvider"
    private const val PROVIDER_NAME = BouncyCastleProvider.PROVIDER_NAME

    @Synchronized
    fun install(): Boolean {
        if (Security.getProvider(PROVIDER_NAME) is BouncyCastleProvider) return true
        return try {
            Security.removeProvider(PROVIDER_NAME)
            val added = Security.addProvider(BouncyCastleProvider()) != -1
            if (!added) Log.e(TAG, "Could not install the Bouncy Castle provider")
            added
        } catch (t: Throwable) {
            Log.e(TAG, "Could not install the Bouncy Castle provider", t)
            false
        }
    }

    fun isAvailable(): Boolean = Security.getProviders("KeyPairGenerator.$KEY_ALGORITHM").isNotEmpty()
}
