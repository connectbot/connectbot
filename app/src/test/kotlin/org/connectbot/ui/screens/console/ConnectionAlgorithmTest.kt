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

import org.connectbot.sshlib.ConnectionInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionAlgorithmTest {
    private val ssh = ConnectionInfo("curve25519-sha256", "ssh-ed25519", "aes256-ctr", "aes256-ctr", "hmac-sha2-256", "hmac-sha2-256")

    private fun assertExchange(expected: AlgorithmKind?, vararg names: String) {
        names.forEach { name ->
            assertEquals(name, expected, ssh.copy(kexAlgorithm = name).keyExchangeKind)
        }
    }

    private fun assertHostKey(expected: AlgorithmKind?, vararg names: String) {
        names.forEach { name ->
            assertEquals(name, expected, ssh.copy(serverHostKeyAlgorithm = name).hostKeyKind)
        }
    }

    @Test
    fun hybridsIncludeBothSntrupNamesAndAllMlKemCurvePairs() {
        assertExchange(
            AlgorithmKind.PQ_HYBRID,
            "sntrup761x25519-sha512",
            "sntrup761x25519-sha512@openssh.com",
            "mlkem768x25519-sha256",
            "mlkem768nistp256-sha256",
            "mlkem1024nistp384-sha384",
        )
        assertHostKey(AlgorithmKind.PQ_HYBRID, "ssh-mldsa44-ed25519", "ssh-mldsa87-p384")
    }

    @Test
    fun standaloneAlgorithmsHaveNoClassicalComponent() {
        assertExchange(AlgorithmKind.POST_QUANTUM, "mlkem768-sha256", "mlkem1024-sha384")
        assertHostKey(AlgorithmKind.POST_QUANTUM, "ssh-mldsa-44", "ssh-mldsa-65", "ssh-mldsa-87")
    }

    @Test
    fun classicalExchangesIncludeLegacyAndGroupExchangeVariants() {
        assertExchange(
            AlgorithmKind.CLASSICAL,
            "curve25519-sha256",
            "curve25519-sha256@libssh.org",
            "ecdh-sha2-nistp256",
            "ecdh-sha2-nistp384",
            "ecdh-sha2-nistp521",
            "diffie-hellman-group1-sha1",
            "diffie-hellman-group14-sha1",
            "diffie-hellman-group14-sha256",
            "diffie-hellman-group16-sha512",
            "diffie-hellman-group18-sha512",
            "diffie-hellman-group-exchange-sha1",
            "diffie-hellman-group-exchange-sha256",
        )
    }

    @Test
    fun openSshCertificatesRetainTheUnderlyingClassicalKeyKind() {
        val names = listOf(
            "ssh-ed25519",
            "ssh-rsa",
            "rsa-sha2-256",
            "rsa-sha2-512",
            "ecdsa-sha2-nistp256",
            "ecdsa-sha2-nistp384",
            "ecdsa-sha2-nistp521",
            "sk-ssh-ed25519@openssh.com",
            "sk-ecdsa-sha2-nistp256@openssh.com",
        )
        for (name in names) {
            val certificate = name.removeSuffix("@openssh.com") + "-cert-v01@openssh.com"
            assertHostKey(AlgorithmKind.CLASSICAL, name, certificate)
        }
        assertHostKey(AlgorithmKind.CLASSICAL, "ssh-ed448")
    }

    @Test
    fun unknownNamesAndLookalikesStayUnlabelled() {
        assertExchange(null, "", "mlkem768x25519-sha256@example.com", "curve25519-sha512")
        assertHostKey(null, "", "ssh-mldsa44-ed25519@example.com", "unknown-cert-v01@openssh.com")
    }
}
