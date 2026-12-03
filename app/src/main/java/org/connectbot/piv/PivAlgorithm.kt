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

package org.connectbot.piv

import com.yubico.yubikit.piv.KeyType
import org.connectbot.sshlib.SshSigning
import org.connectbot.util.SshKeyType
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey

internal enum class PivSignatureAlgorithm(
    val sshName: String,
    val jcaSignatureName: String,
    val digestName: String? = null,
    val digestInfoPrefix: ByteArray? = null,
) {
    ECDSA_SHA256("ecdsa-sha2-nistp256", "SHA256withECDSA", "SHA-256"),
    ECDSA_SHA384("ecdsa-sha2-nistp384", "SHA384withECDSA", "SHA-384"),
    ED25519("ssh-ed25519", "Ed25519"),
    RSA_SHA512("rsa-sha2-512", "SHA512withRSA", "SHA-512", PivSignature.SHA512_DIGEST_INFO),
    RSA_SHA256("rsa-sha2-256", "SHA256withRSA", "SHA-256", PivSignature.SHA256_DIGEST_INFO),
}

// SHA-1 ("ssh-rsa") is deliberately not offered: current servers reject it by default.
private val RSA_SHA2 = listOf(PivSignatureAlgorithm.RSA_SHA512, PivSignatureAlgorithm.RSA_SHA256)

/** Key types ConnectBot can use from a PIV slot for SSH. */
internal enum class PivAlgorithm(
    val keyType: KeyType,
    val label: String,
    val signatureAlgorithms: List<PivSignatureAlgorithm>,
) {
    EC_P256(KeyType.ECCP256, "EC P-256", listOf(PivSignatureAlgorithm.ECDSA_SHA256)),
    EC_P384(KeyType.ECCP384, "EC P-384", listOf(PivSignatureAlgorithm.ECDSA_SHA384)),
    ED25519(KeyType.ED25519, "Ed25519", listOf(PivSignatureAlgorithm.ED25519)),
    RSA_2048(KeyType.RSA2048, "RSA 2048", RSA_SHA2),
    RSA_3072(KeyType.RSA3072, "RSA 3072", RSA_SHA2),
    RSA_4096(KeyType.RSA4096, "RSA 4096", RSA_SHA2),
    ;

    val bitSize: Int = keyType.params.bitLength
    val sshNames: List<String> = signatureAlgorithms.map { it.sshName }

    /** The key type name saved with the key, as [org.connectbot.util.SshKeyType.storedName]. */
    val storedType: String get() = when (this) {
        EC_P256, EC_P384 -> SshKeyType.EC.storedName
        ED25519 -> SshKeyType.ED25519.storedName
        RSA_2048, RSA_3072, RSA_4096 -> SshKeyType.RSA.storedName
    }

    /** The name to sign with when the server did not pick one. */
    val defaultSshName: String get() = sshNames.first()

    companion object {
        fun fromKeyType(keyType: KeyType): PivAlgorithm? = entries.firstOrNull { it.keyType == keyType }

        fun fromPublicKey(publicKey: PublicKey): PivAlgorithm? = when (publicKey) {
            is ECPublicKey -> when (publicKey.params.order.bitLength()) {
                256 -> EC_P256
                384 -> EC_P384
                else -> null
            }

            is RSAPublicKey -> when (publicKey.modulus.bitLength()) {
                2048 -> RSA_2048
                3072 -> RSA_3072
                4096 -> RSA_4096
                else -> null
            }

            else -> if (isEd25519(publicKey)) ED25519 else null
        }

        // Providers disagree on what getAlgorithm() returns for Ed25519 ("Ed25519", "EdDSA" or the OID),
        // so look at the encoding: a fixed X.509 header (OID 1.3.101.112) followed by the 32-byte key.
        private val ED25519_X509_PREFIX = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00)

        private fun isEd25519(publicKey: PublicKey): Boolean {
            val encoded = publicKey.encoded ?: return false
            return publicKey.format == "X.509" &&
                encoded.size == ED25519_X509_PREFIX.size + 32 &&
                encoded.copyOfRange(0, ED25519_X509_PREFIX.size).contentEquals(ED25519_X509_PREFIX)
        }

        /** Human-readable name of a key, also for the ones that are not supported. */
        fun describe(publicKey: PublicKey): String = fromPublicKey(publicKey)?.label ?: when (publicKey) {
            is ECPublicKey -> "EC P-${publicKey.params.curve.field.fieldSize}"
            is RSAPublicKey -> "RSA ${publicKey.modulus.bitLength()}"
            else -> publicKey.algorithm
        }

        /** Human-readable name of a key type, also for the ones that are not supported. */
        fun describe(keyType: KeyType): String = fromKeyType(keyType)?.label ?: when (keyType) {
            KeyType.RSA1024 -> "RSA 1024"
            else -> keyType.name
        }
    }
}

/**
 * Turns the card's raw private-key operation into an SSH signature blob. The card does the
 * cryptography; this only picks the hash, applies the PKCS#1 padding that RSA needs, and frames the
 * result. Every signature is checked against the public key before it is returned.
 */
internal object PivSignature {
    // DER DigestInfo prefixes from RFC 8017, section 9.2 (notes).
    internal val SHA256_DIGEST_INFO = hex("3031300d060960864801650304020105000420")
    internal val SHA512_DIGEST_INFO = hex("3051300d060960864801650304020305000440")

    private fun hex(value: String): ByteArray = ByteArray(value.length / 2) { value.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /**
     * @param rawSign performs the card's private-key operation on its argument: the digest for ECDSA, the
     * padded block for RSA, and the unhashed message for Ed25519.
     */
    fun sign(
        algorithm: PivAlgorithm,
        sshName: String,
        publicKey: PublicKey,
        data: ByteArray,
        rawSign: (ByteArray) -> ByteArray,
    ): ByteArray {
        val signatureAlgorithm = requireNotNull(algorithm.signatureAlgorithms.firstOrNull { it.sshName == sshName }) {
            "$sshName cannot be signed with ${algorithm.label}"
        }
        val digestOrMessage = signatureAlgorithm.digestName?.let { MessageDigest.getInstance(it).digest(data) } ?: data
        val input = signatureAlgorithm.digestInfoPrefix?.let { pkcs1Block(it, digestOrMessage, algorithm.bitSize / 8) }
            ?: digestOrMessage
        val signature = rawSign(input)

        try {
            verify(signatureAlgorithm.jcaSignatureName, publicKey, data, signature)
        } catch (e: NoSuchAlgorithmException) {
            // Some devices lack an Ed25519 verifier. The server still verifies the signature.
            if (signatureAlgorithm != PivSignatureAlgorithm.ED25519) throw e
        }

        return when (signatureAlgorithm) {
            PivSignatureAlgorithm.ECDSA_SHA256, PivSignatureAlgorithm.ECDSA_SHA384 ->
                SshSigning.encodeEcdsaSignature(sshName, signature)

            else -> sshSignatureBlob(sshName, signature)
        }
    }

    /** EMSA-PKCS1-v1_5 encoding: 0x00 0x01 FF..FF 0x00 DigestInfo digest, as long as the RSA modulus. */
    internal fun pkcs1Block(digestInfoPrefix: ByteArray, digest: ByteArray, length: Int): ByteArray {
        val tLength = digestInfoPrefix.size + digest.size
        require(length >= tLength + 11) { "RSA modulus too short for this digest" }
        return ByteArray(length).also {
            it[1] = 1
            it.fill(0xFF.toByte(), 2, length - tLength - 1)
            digestInfoPrefix.copyInto(it, length - tLength)
            digest.copyInto(it, length - digest.size)
        }
    }

    internal fun sshSignatureBlob(algorithmName: String, signature: ByteArray): ByteArray {
        val name = algorithmName.toByteArray(Charsets.US_ASCII)
        return ByteArrayOutputStream().also {
            DataOutputStream(it).apply {
                writeInt(name.size)
                write(name)
                writeInt(signature.size)
                write(signature)
            }
        }.toByteArray()
    }

    private fun verify(jcaAlgorithm: String, publicKey: PublicKey, data: ByteArray, signature: ByteArray) {
        val verifier = Signature.getInstance(jcaAlgorithm)
        verifier.initVerify(publicKey)
        verifier.update(data)
        if (!verifier.verify(signature)) throw YubiKeyPiv.WrongKey()
    }
}
