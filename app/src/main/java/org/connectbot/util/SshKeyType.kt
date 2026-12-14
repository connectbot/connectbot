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

enum class SshKeyType(
    val storedName: String,
    val keyFactoryAlgorithm: String?,
) {
    RSA("RSA", "RSA"),
    DSA("DSA", "DSA"),
    EC("EC", "EC"),
    ED25519("Ed25519", "Ed25519"),
    MLDSA44_ED25519("ML-DSA-44/Ed25519", "MLDSA44-Ed25519-SHA512"),
    MLDSA87_P384("ML-DSA-87/P-384", "MLDSA87-ECDSA-P384-SHA512"),
    LEGACY_IMPORTED("IMPORTED", null),
    ;

    companion object {
        const val MLDSA44_ED25519_SSH_NAME = "ssh-mldsa44-ed25519"
        private const val MLDSA44_ED25519_OID = "1.3.6.1.5.5.7.6.39"
        const val MLDSA87_P384_SSH_NAME = "ssh-mldsa87-p384"
        private const val MLDSA87_P384_OID = "1.3.6.1.5.5.7.6.49"
        private const val ED25519_OID = "1.3.101.112"

        fun fromStoredType(value: String?): SshKeyType? = when (val normalizedValue = value?.lowercase()) {
            RSA.storedName.lowercase(), "ssh-rsa", "rsa-sha2-256", "rsa-sha2-512" -> RSA

            DSA.storedName.lowercase(), "ssh-dss" -> DSA

            EC.storedName.lowercase(), "ecdsa" -> EC

            // Keys imported before the OID was mapped were stored under it.
            ED25519.storedName.lowercase(), "eddsa", "ssh-ed25519", ED25519_OID -> ED25519

            MLDSA44_ED25519.storedName.lowercase(),
            MLDSA44_ED25519.keyFactoryAlgorithm?.lowercase(),
            "mldsa44-ed25519",
            MLDSA44_ED25519_SSH_NAME,
            MLDSA44_ED25519_OID,
            -> MLDSA44_ED25519

            MLDSA87_P384.storedName.lowercase(),
            MLDSA87_P384.keyFactoryAlgorithm?.lowercase(),
            "mldsa87-p384",
            MLDSA87_P384_SSH_NAME,
            MLDSA87_P384_OID,
            -> MLDSA87_P384

            LEGACY_IMPORTED.storedName.lowercase() -> LEGACY_IMPORTED

            else -> if (normalizedValue?.startsWith("ecdsa-sha2-") == true) EC else null
        }

        fun fromOpenSshType(value: String): SshKeyType? = when (value) {
            "ssh-rsa", "rsa-sha2-256", "rsa-sha2-512" -> RSA
            "ssh-dss" -> DSA
            "ssh-ed25519" -> ED25519
            MLDSA44_ED25519_SSH_NAME -> MLDSA44_ED25519
            MLDSA87_P384_SSH_NAME -> MLDSA87_P384
            else -> if (value.startsWith("ecdsa-sha2-")) EC else null
        }

        fun fromJavaAlgorithm(value: String): SshKeyType? = when (value.lowercase()) {
            RSA.keyFactoryAlgorithm?.lowercase() -> RSA

            DSA.keyFactoryAlgorithm?.lowercase() -> DSA

            EC.keyFactoryAlgorithm?.lowercase(), "ecdsa" -> EC

            // Some providers name Ed25519 keys by their OID.
            ED25519.keyFactoryAlgorithm?.lowercase(), "eddsa", ED25519_OID -> ED25519

            MLDSA44_ED25519.keyFactoryAlgorithm?.lowercase(), MLDSA44_ED25519_OID -> MLDSA44_ED25519

            MLDSA87_P384.keyFactoryAlgorithm?.lowercase(), MLDSA87_P384_OID -> MLDSA87_P384

            else -> null
        }
    }
}
