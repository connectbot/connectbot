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

package org.connectbot.fido2.ssh

import org.connectbot.ctap2.Fido2Algorithm
import org.connectbot.ctap2.Fido2Result
import org.connectbot.ctap2.Fido2SignatureResult
import org.connectbot.data.entity.Fido2Transport
import org.connectbot.fido2.Fido2Manager
import timber.log.Timber
import java.io.IOException

/**
 * Signs SSH authentication requests using FIDO2 security keys.
 *
 * This proxy delegates signing operations to a FIDO2 hardware security key.
 * The signing is performed by the security key hardware, with the signature
 * encoded in SK format (including flags and counter).
 *
 * @param credentialId The credential ID on the security key
 * @param rpId The relying party ID (typically "ssh:")
 * @param algorithm The cryptographic algorithm used by this credential
 * @param pin The PIN for the security key, or null to try signing with a touch only
 * @param transport The preferred transport (USB or NFC)
 * @param fido2Manager The FIDO2 manager for device communication
 * @param userPresence Whether the key requires a touch (false for "no-touch-required" keys)
 * @param requestPin Asks the user for the PIN when the security key reports that the
 *   credential needs it; returns null if the user cancels
 */
class Fido2SignatureProxy(
    private val credentialId: ByteArray,
    private val rpId: String,
    private val algorithm: Fido2Algorithm,
    private var pin: String?,
    private val transport: Fido2Transport,
    private val fido2Manager: Fido2Manager,
    private val owner: Any? = null,
    private val userPresence: Boolean = true,
    private val requestPin: (suspend () -> String?)? = null,
) {

    /**
     * Sign the message using the FIDO2 security key.
     *
     * This method suspends while waiting for the FIDO2 device to sign.
     * The signature is returned in SSH SK format (including flags and counter).
     *
     * @param message The message to sign (session ID + auth request)
     * @param hashAlgorithm The hash algorithm (used for FIDO2 client data hash)
     * @return The encoded signature in SSH SK format
     * @throws IOException If signing fails
     */
    @Throws(IOException::class)
    suspend fun sign(message: ByteArray, hashAlgorithm: String): ByteArray {
        Timber.d("FIDO2 SignatureProxy.sign() called, algorithm=$algorithm, hashAlgorithm=$hashAlgorithm")

        // For FIDO2, we need to sign using the hardware device
        // Suspend until the device returns a signature
        var result = performFido2Signing(message)

        // Like OpenSSH, ask for the PIN only once the security key says it needs one.
        if (result is Fido2Result.PinRequired && pin == null && requestPin != null) {
            Timber.d("Security key requires user verification, requesting PIN")
            pin = requestPin.invoke() ?: throw IOException("FIDO2 PIN entry cancelled")
            result = performFido2Signing(message)
        }

        return when (result) {
            is Fido2Result.Success -> {
                val signatureResult = result.value
                Timber.d("FIDO2 signing successful, encoding signature")
                encodeSignature(signatureResult)
            }

            is Fido2Result.PinInvalid -> {
                throw IOException("FIDO2 PIN is invalid. ${result.attemptsRemaining ?: "Unknown"} attempts remaining.")
            }

            is Fido2Result.PinLocked -> {
                throw IOException("FIDO2 ${result.message}")
            }

            is Fido2Result.PinRequired -> {
                throw IOException("FIDO2 security key requires a PIN")
            }

            is Fido2Result.Error -> {
                throw IOException("FIDO2 signing failed: ${result.message}")
            }
        }
    }

    /**
     * Perform the actual FIDO2 signing operation.
     *
     * Uses the configured transport preference (USB or NFC).
     */
    private suspend fun performFido2Signing(challenge: ByteArray): Fido2Result<Fido2SignatureResult> = fido2Manager.signSshChallenge(credentialId, challenge, rpId, pin, transport, owner, userPresence)

    /**
     * Encode the FIDO2 signature result to SSH SK signature format.
     */
    private fun encodeSignature(result: Fido2SignatureResult): ByteArray = when (algorithm) {
        Fido2Algorithm.EDDSA -> SkEd25519Verify.encodeSignature(result)
        Fido2Algorithm.ES256 -> SkEcdsaVerify.encodeSignature(result)
    }
}
