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

package org.connectbot.ui.screens.console

import org.connectbot.data.entity.Host
import org.connectbot.sshlib.ConnectionInfo
import org.connectbot.transport.SshPolicyDetails

/** A snapshot of the selected connection for display in the console. */
data class ConnectionDetails(
    val host: Host,
    val status: ConnectionStatus,
    val localAddress: String?,
    val ssh: ConnectionInfo?,
    val portForwards: List<PortForwardDetails> = emptyList(),
    val cryptoPolicies: List<SshPolicyDetails> = emptyList(),
    val hostFingerprints: String? = null,
    val lastRekeyAtEpochMillis: Long? = null,
)

internal enum class AlgorithmKind { PQ_HYBRID, POST_QUANTUM, CLASSICAL }

// sshlib's post-quantum flag covers key exchange only, including non-hybrid ML-KEM.
// Leave unrecognized algorithms unlabelled rather than guessing from their names.
internal val ConnectionInfo.keyExchangeKind: AlgorithmKind?
    get() = when {
        kexAlgorithm == "mlkem768-sha256" || kexAlgorithm == "mlkem1024-sha384" -> AlgorithmKind.POST_QUANTUM

        isPostQuantumSecure -> AlgorithmKind.PQ_HYBRID

        else -> when (kexAlgorithm) {
            "curve25519-sha256", "curve25519-sha256@libssh.org",
            "ecdh-sha2-nistp256", "ecdh-sha2-nistp384", "ecdh-sha2-nistp521",
            "diffie-hellman-group18-sha512", "diffie-hellman-group16-sha512",
            "diffie-hellman-group14-sha256", "diffie-hellman-group14-sha1", "diffie-hellman-group1-sha1",
            "diffie-hellman-group-exchange-sha256", "diffie-hellman-group-exchange-sha1",
            -> AlgorithmKind.CLASSICAL

            else -> null
        }
    }

internal val ConnectionInfo.hostKeyKind: AlgorithmKind?
    get() {
        if (isServerHostKeyPostQuantum) {
            return when (serverHostKeyAlgorithm) {
                "ssh-mldsa-44", "ssh-mldsa-65", "ssh-mldsa-87" -> AlgorithmKind.POST_QUANTUM
                else -> AlgorithmKind.PQ_HYBRID
            }
        }
        return when (serverHostKeyAlgorithm) {
            "ssh-ed448", "sk-ssh-ed25519@openssh.com", "sk-ecdsa-sha2-nistp256@openssh.com", "sk-ecdsa-sha2-nistp384@openssh.com" -> AlgorithmKind.CLASSICAL

            else -> when (serverHostKeyAlgorithm.removeSuffix("-cert-v01@openssh.com")) {
                "ssh-ed25519", "ssh-rsa", "rsa-sha2-256", "rsa-sha2-512",
                "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521",
                "sk-ssh-ed25519", "sk-ecdsa-sha2-nistp256", "sk-ecdsa-sha2-nistp384",
                -> AlgorithmKind.CLASSICAL

                else -> null
            }
        }
    }

enum class ConnectionStatus {
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
}

/** Runtime forwarding details, separate from the saved forwarding configuration. */
data class PortForwardDetails(
    val nickname: String,
    val type: String,
    val sourceAddress: String,
    val configuredPort: Int,
    val destinationAddress: String?,
    val destinationPort: Int,
    val boundPort: Int?,
    val isActive: Boolean,
)
