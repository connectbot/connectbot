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

package org.connectbot.fido2.ssh

import org.connectbot.sshlib.sk.SkAlgorithm
import org.mindrot.jbcrypt.BCrypt
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A FIDO2 security key handle read from an OpenSSH `id_ecdsa_sk` or `id_ed25519_sk` file.
 *
 * The private key never leaves the authenticator. The file holds the credential ID
 * ("key handle") that the authenticator needs to sign, plus the options chosen when
 * `ssh-keygen` created the key.
 */
class OpenSshSkKey(
    val algorithm: SkAlgorithm,
    /** Raw Ed25519 public key or uncompressed P-256 point. */
    val rawPublicKey: ByteArray,
    /** FIDO2 relying party ID, `ssh:` unless `ssh-keygen -O application=` was used. */
    val application: String,
    /** OpenSSH `SSH_SK_*` flags byte. */
    val flags: Int,
    /** Credential ID to pass to the authenticator in the allow list. */
    val keyHandle: ByteArray,
    val comment: String,
    /** SSH wire-format public key blob, as it appears in `authorized_keys`. */
    val publicKeyBlob: ByteArray,
) {
    val userPresenceRequired: Boolean get() = flags and FLAG_USER_PRESENCE_REQUIRED != 0
    val userVerificationRequired: Boolean get() = flags and FLAG_USER_VERIFICATION_REQUIRED != 0
    val isResident: Boolean get() = flags and FLAG_RESIDENT_KEY != 0

    companion object {
        /** `SSH_SK_USER_PRESENCE_REQD`: absent when generated with `-O no-touch-required`. */
        const val FLAG_USER_PRESENCE_REQUIRED: Int = 0x01

        /** `SSH_SK_USER_VERIFICATION_REQD`: set by `-O verify-required`; needs the PIN. */
        const val FLAG_USER_VERIFICATION_REQUIRED: Int = 0x04

        /** `SSH_SK_RESIDENT_KEY`: set by `-O resident`. */
        const val FLAG_RESIDENT_KEY: Int = 0x20
    }
}

/** Thrown when an encrypted sk key file is read without its passphrase, or with the wrong one. */
class OpenSshSkPassphraseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Reads OpenSSH `openssh-key-v1` files that hold FIDO2 (`sk-*`) keys. */
object OpenSshSkKeyFile {
    private const val BEGIN = "-----BEGIN OPENSSH PRIVATE KEY-----"
    private const val END = "-----END OPENSSH PRIVATE KEY-----"
    private val MAGIC = "openssh-key-v1\u0000".toByteArray(Charsets.US_ASCII)
    private const val P256_CURVE = "nistp256"
    private const val GCM_TAG_LENGTH = 16

    /**
     * The key algorithm if [text] is an OpenSSH private key file holding a FIDO2 security key
     * handle, or null otherwise. Readable without the passphrase.
     */
    fun skAlgorithm(text: String): SkAlgorithm? = try {
        SkAlgorithm.fromSshName(readHeader(decodeArmor(text)).publicKeyType)
    } catch (_: Exception) {
        null
    }

    /** Whether [text] is an OpenSSH private key file holding a FIDO2 security key handle. */
    fun isSkKey(text: String): Boolean = skAlgorithm(text) != null

    /** Whether the key handle section of [text] is protected by a passphrase. */
    fun isEncrypted(text: String): Boolean = readHeader(decodeArmor(text)).kdfName != "none"

    /**
     * Parse an sk key file.
     *
     * @throws OpenSshSkPassphraseException if the file is encrypted and [passphrase] is
     *   missing or wrong.
     * @throws IllegalArgumentException if the file is malformed or not an sk key.
     */
    fun parse(text: String, passphrase: String? = null): OpenSshSkKey {
        val header = readHeader(decodeArmor(text))
        val algorithm = SkAlgorithm.fromSshName(header.publicKeyType)
            ?: throw IllegalArgumentException("Not a FIDO2 security key: ${header.publicKeyType}")

        val privateSection = when {
            header.cipherName == "none" && header.kdfName == "none" -> header.privateSection

            header.kdfName == "bcrypt" -> {
                if (passphrase == null) throw OpenSshSkPassphraseException("Key file is encrypted")
                decrypt(header, passphrase)
            }

            else -> throw IllegalArgumentException(
                "Unsupported key encryption: cipher=${header.cipherName}, kdf=${header.kdfName}",
            )
        }

        try {
            return readPrivateSection(ByteBuffer.wrap(privateSection), algorithm, header.publicKeyBlob)
        } catch (e: BufferUnderflowException) {
            throw IllegalArgumentException("Truncated sk key file", e)
        }
    }

    private class Header(
        val cipherName: String,
        val kdfName: String,
        val kdfOptions: ByteArray,
        val publicKeyBlob: ByteArray,
        val publicKeyType: String,
        val privateSection: ByteArray,
        val authTag: ByteArray,
    )

    private fun decodeArmor(text: String): ByteArray {
        val start = text.indexOf(BEGIN)
        val end = text.indexOf(END)
        require(start >= 0 && end > start) { "Not an OpenSSH private key" }
        val body = text.substring(start + BEGIN.length, end).filterNot { it.isWhitespace() }
        return Base64.getDecoder().decode(body)
    }

    private fun readHeader(data: ByteArray): Header {
        val buf = ByteBuffer.wrap(data)
        try {
            require(data.size >= MAGIC.size && data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
                "Not an openssh-key-v1 file"
            }
            buf.position(MAGIC.size)
            val cipherName = buf.readString()
            val kdfName = buf.readString()
            val kdfOptions = buf.readBytes()
            val count = buf.int
            require(count == 1) { "Expected one key, found $count" }
            val publicKeyBlob = buf.readBytes()
            val publicKeyType = ByteBuffer.wrap(publicKeyBlob).readString()
            val privateSection = buf.readBytes()
            val tagLength = if (cipherName.endsWith("-gcm@openssh.com")) GCM_TAG_LENGTH else 0
            val authTag = ByteArray(tagLength).also { buf.get(it) }
            return Header(cipherName, kdfName, kdfOptions, publicKeyBlob, publicKeyType, privateSection, authTag)
        } catch (e: BufferUnderflowException) {
            throw IllegalArgumentException("Truncated OpenSSH key file", e)
        }
    }

    private fun decrypt(header: Header, passphrase: String): ByteArray {
        val (transformation, keySize, ivSize) = when (header.cipherName) {
            "aes128-ctr" -> Triple("AES/CTR/NoPadding", 16, 16)
            "aes192-ctr" -> Triple("AES/CTR/NoPadding", 24, 16)
            "aes256-ctr" -> Triple("AES/CTR/NoPadding", 32, 16)
            "aes128-cbc" -> Triple("AES/CBC/NoPadding", 16, 16)
            "aes192-cbc" -> Triple("AES/CBC/NoPadding", 24, 16)
            "aes256-cbc" -> Triple("AES/CBC/NoPadding", 32, 16)
            "aes128-gcm@openssh.com" -> Triple("AES/GCM/NoPadding", 16, 12)
            "aes256-gcm@openssh.com" -> Triple("AES/GCM/NoPadding", 32, 12)
            else -> throw IllegalArgumentException("Unsupported key cipher: ${header.cipherName}")
        }
        val options = ByteBuffer.wrap(header.kdfOptions)
        val salt = options.readBytes()
        val rounds = options.int

        val keyAndIv = ByteArray(keySize + ivSize)
        BCrypt().pbkdf(passphrase.toByteArray(Charsets.UTF_8), salt, rounds, keyAndIv)
        val key = SecretKeySpec(keyAndIv.copyOfRange(0, keySize), "AES")
        val iv = keyAndIv.copyOfRange(keySize, keySize + ivSize)

        val cipher = Cipher.getInstance(transformation)
        return try {
            if (header.authTag.isNotEmpty()) {
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH * 8, iv))
                cipher.doFinal(header.privateSection + header.authTag)
            } else {
                cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(iv))
                cipher.doFinal(header.privateSection)
            }
        } catch (e: GeneralSecurityException) {
            throw OpenSshSkPassphraseException("Wrong passphrase", e)
        }
    }

    private fun readPrivateSection(buf: ByteBuffer, algorithm: SkAlgorithm, outerBlob: ByteArray): OpenSshSkKey {
        val check1 = buf.int
        val check2 = buf.int
        // Mismatched check integers are how OpenSSH detects a wrong passphrase for CTR/CBC.
        if (check1 != check2) throw OpenSshSkPassphraseException("Wrong passphrase")

        val keyType = buf.readString()
        require(keyType == algorithm.sshName) { "Private key type $keyType does not match public key" }

        val blobStart = buf.position() - 4 - keyType.length
        val rawPublicKey = when (algorithm) {
            SkAlgorithm.ED25519 -> buf.readBytes().also {
                require(it.size == 32) { "Ed25519 public key must be 32 bytes" }
            }

            SkAlgorithm.ECDSA_P256 -> {
                val curve = buf.readString()
                require(curve == P256_CURVE) { "Unsupported curve: $curve" }
                buf.readBytes().also {
                    require(it.size == 65 && it[0] == 0x04.toByte()) { "Invalid P-256 point" }
                }
            }
        }
        val application = buf.readString()
        val blobEnd = buf.position()
        val innerBlob = buf.array().copyOfRange(blobStart, blobEnd)
        require(innerBlob.contentEquals(outerBlob)) { "Public key does not match private section" }

        val flags = buf.get().toInt() and 0xff
        val keyHandle = buf.readBytes()
        require(keyHandle.isNotEmpty()) { "Key file has no key handle" }
        buf.readBytes() // reserved
        val comment = buf.readString()

        var expected = 1
        while (buf.hasRemaining()) {
            require(buf.get().toInt() and 0xff == expected++) { "Invalid key file padding" }
        }

        return OpenSshSkKey(algorithm, rawPublicKey, application, flags, keyHandle, comment, outerBlob)
    }

    private fun ByteBuffer.readBytes(): ByteArray {
        val length = int
        require(length in 0..remaining()) { "Invalid field length $length" }
        return ByteArray(length).also { get(it) }
    }

    private fun ByteBuffer.readString(): String = String(readBytes(), Charsets.UTF_8)
}
