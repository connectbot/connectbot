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

package org.connectbot.ui.screens.hostlist

import org.connectbot.data.entity.Host
import org.connectbot.sshlib.AlgorithmCategory

internal data class CryptoPolicyExclusions(
    val host: Host?,
    val algorithms: Map<AlgorithmCategory, List<String>>,
)

internal data class CryptoPolicyNotice(
    val exclusions: List<CryptoPolicyExclusions>,
    val defaultsToAcknowledge: Set<String>,
)

private fun algorithmId(category: AlgorithmCategory, name: String) = "${category.name}:$name"

internal fun defaultAlgorithmIds(defaults: Map<AlgorithmCategory, List<String>>): Set<String> = buildSet {
    defaults.forEach { (category, names) -> names.forEach { add(algorithmId(category, it)) } }
}

// sshlib 0.6.2 shipped the first per-host Custom policies. Keep this historical snapshot
// fixed so users who skip releases can still review defaults introduced since then.
internal val originalDefaultAlgorithms: Set<String> = run {
    val keysWithCertificates = listOf("ssh-ed25519", "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521", "rsa-sha2-256", "rsa-sha2-512")
    val hostKeys = keysWithCertificates + listOf("ssh-ed448", "ssh-mldsa44-ed25519", "ssh-mldsa87-p384")
    defaultAlgorithmIds(
        mapOf(
            AlgorithmCategory.KEX to listOf(
                "mlkem768x25519-sha256", "mlkem768nistp256-sha256", "mlkem1024nistp384-sha384",
                "sntrup761x25519-sha512", "sntrup761x25519-sha512@openssh.com", "curve25519-sha256",
                "ecdh-sha2-nistp256", "ecdh-sha2-nistp384", "ecdh-sha2-nistp521", "diffie-hellman-group18-sha512",
                "diffie-hellman-group16-sha512", "diffie-hellman-group-exchange-sha256", "diffie-hellman-group14-sha256",
            ),
            AlgorithmCategory.CIPHER to listOf("chacha20-poly1305@openssh.com", "aes128-gcm@openssh.com", "aes256-gcm@openssh.com", "aes128-ctr", "aes256-ctr"),
            AlgorithmCategory.MAC to listOf("hmac-sha2-256-etm@openssh.com", "hmac-sha2-512-etm@openssh.com"),
            AlgorithmCategory.HOST_KEY to hostKeys,
            AlgorithmCategory.PUBKEY to hostKeys + keysWithCertificates.map { "$it-cert-v01@openssh.com" } + listOf(
                "sk-ssh-ed25519@openssh.com",
                "sk-ecdsa-sha2-nistp256@openssh.com",
                "sk-ssh-ed25519-cert-v01@openssh.com",
                "sk-ecdsa-sha2-nistp256-cert-v01@openssh.com",
            ),
        ),
    )
}

internal fun newlyExcludedAlgorithms(
    added: Set<String>,
    defaults: Map<AlgorithmCategory, List<String>>,
    custom: Map<AlgorithmCategory, List<String>>,
): Map<AlgorithmCategory, List<String>> = buildMap {
    defaults.forEach { (category, algorithms) ->
        val allowed = custom[category].orEmpty().toSet()
        val excluded = algorithms.filter { algorithmId(category, it) in added && it !in allowed }
        if (excluded.isNotEmpty()) put(category, excluded)
    }
}
