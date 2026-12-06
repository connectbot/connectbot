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

import org.connectbot.data.entity.Fido2Transport
import org.connectbot.data.entity.KeyStorageType
import org.connectbot.data.entity.Pubkey
import org.connectbot.sshlib.sk.SkAlgorithm
import org.connectbot.util.PubkeyConstants

/** Stored key type for an sk algorithm, matching keys enumerated from a security key. */
val SkAlgorithm.storedKeyType: String
    get() = when (this) {
        SkAlgorithm.ED25519 -> PubkeyConstants.KEY_TYPE_SK_ED25519
        SkAlgorithm.ECDSA_P256 -> PubkeyConstants.KEY_TYPE_SK_ECDSA
    }

/**
 * Build a key entry for a key handle read from an OpenSSH `id_*_sk` file. The entry has no
 * private key material: signing sends the key handle to the security key.
 */
fun OpenSshSkKey.toPubkey(
    nickname: String,
    transport: Fido2Transport = Fido2Transport.USB,
    createdDate: Long = System.currentTimeMillis(),
): Pubkey = Pubkey(
    nickname = nickname,
    type = algorithm.storedKeyType,
    privateKey = null,
    publicKey = publicKeyBlob,
    encrypted = false,
    startup = false,
    confirmation = false,
    createdDate = createdDate,
    storageType = KeyStorageType.FIDO2_RESIDENT_KEY,
    allowBackup = true,
    credentialId = keyHandle,
    fido2RpId = application,
    fido2Transport = transport,
    fido2Flags = flags,
)
