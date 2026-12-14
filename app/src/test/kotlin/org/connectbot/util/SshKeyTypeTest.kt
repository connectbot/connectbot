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

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class SshKeyTypeTest {

    @Test
    fun fromStoredType_mapsCanonicalTypes() {
        assertThat(SshKeyType.fromStoredType("RSA")).isEqualTo(SshKeyType.RSA)
        assertThat(SshKeyType.fromStoredType("DSA")).isEqualTo(SshKeyType.DSA)
        assertThat(SshKeyType.fromStoredType("EC")).isEqualTo(SshKeyType.EC)
        assertThat(SshKeyType.fromStoredType("Ed25519")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromStoredType("ed25519")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromStoredType("EdDSA")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromStoredType("EDDSA")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromStoredType("eddsa")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromStoredType("IMPORTED")).isEqualTo(SshKeyType.LEGACY_IMPORTED)
    }

    @Test
    fun fromStoredType_mapsLegacyOpenSshTypes() {
        assertThat(SshKeyType.fromStoredType("ssh-rsa")).isEqualTo(SshKeyType.RSA)
        assertThat(SshKeyType.fromStoredType("rsa-sha2-256")).isEqualTo(SshKeyType.RSA)
        assertThat(SshKeyType.fromStoredType("rsa-sha2-512")).isEqualTo(SshKeyType.RSA)
        assertThat(SshKeyType.fromStoredType("ECDSA")).isEqualTo(SshKeyType.EC)
        assertThat(SshKeyType.fromStoredType("ssh-dss")).isEqualTo(SshKeyType.DSA)
        assertThat(SshKeyType.fromStoredType("ecdsa-sha2-nistp256")).isEqualTo(SshKeyType.EC)
        assertThat(SshKeyType.fromStoredType("ssh-ed25519")).isEqualTo(SshKeyType.ED25519)
    }

    @Test
    fun fromOpenSshType_isCaseSensitive() {
        assertThat(SshKeyType.fromOpenSshType("ssh-rsa")).isEqualTo(SshKeyType.RSA)
        assertThat(SshKeyType.fromOpenSshType("SSH-RSA")).isNull()
    }

    @Test
    fun fromJavaAlgorithm_mapsProviderAlgorithms() {
        assertThat(SshKeyType.fromJavaAlgorithm("RSA")).isEqualTo(SshKeyType.RSA)
        assertThat(SshKeyType.fromJavaAlgorithm("DSA")).isEqualTo(SshKeyType.DSA)
        assertThat(SshKeyType.fromJavaAlgorithm("EC")).isEqualTo(SshKeyType.EC)
        assertThat(SshKeyType.fromJavaAlgorithm("ECDSA")).isEqualTo(SshKeyType.EC)
        assertThat(SshKeyType.fromJavaAlgorithm("EdDSA")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromJavaAlgorithm("EDDSA")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromJavaAlgorithm("eddsa")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromJavaAlgorithm("Ed25519")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromJavaAlgorithm("ed25519")).isEqualTo(SshKeyType.ED25519)
    }

    @Test
    fun ed25519Oid_mapsToEd25519() {
        assertThat(SshKeyType.fromJavaAlgorithm("1.3.101.112")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromStoredType("1.3.101.112")).isEqualTo(SshKeyType.ED25519)
        assertThat(SshKeyType.fromJavaAlgorithm("1.3.101.110")).isNull()
    }

    @Test
    fun ed25519_usesStandardKeyFactoryAlgorithm() {
        assertThat(SshKeyType.ED25519.keyFactoryAlgorithm).isEqualTo("Ed25519")
    }

    @Test
    fun compositeKeyMapsStoredNamesProviderNamesAndWireType() {
        val hybrid = SshKeyType.MLDSA44_ED25519
        val oid = "1.3.6.1.5.5.7.6.39"
        val wireType = "ssh-mldsa44-ed25519"
        for (name in listOf("ML-DSA-44/Ed25519", "MLDSA44-Ed25519-SHA512", "MLDSA44-Ed25519", wireType, oid)) {
            assertThat(SshKeyType.fromStoredType(name)).isEqualTo(hybrid)
        }
        assertThat(SshKeyType.fromJavaAlgorithm("MLDSA44-Ed25519-SHA512")).isEqualTo(hybrid)
        assertThat(SshKeyType.fromJavaAlgorithm(oid)).isEqualTo(hybrid)
        assertThat(SshKeyType.fromOpenSshType(wireType)).isEqualTo(hybrid)
        assertThat(SshKeyType.fromOpenSshType("SSH-MLDSA44-ED25519")).isNull()
    }

    @Test
    fun p384CompositeMapsStoredNamesProviderNamesAndWireType() {
        val hybrid = SshKeyType.MLDSA87_P384
        val oid = "1.3.6.1.5.5.7.6.49"
        for (name in listOf("ML-DSA-87/P-384", "MLDSA87-ECDSA-P384-SHA512", "MLDSA87-P384", "ssh-mldsa87-p384", oid)) {
            assertThat(SshKeyType.fromStoredType(name)).isEqualTo(hybrid)
        }
        assertThat(SshKeyType.fromJavaAlgorithm("MLDSA87-ECDSA-P384-SHA512")).isEqualTo(hybrid)
        assertThat(SshKeyType.fromJavaAlgorithm(oid)).isEqualTo(hybrid)
        assertThat(SshKeyType.fromOpenSshType("ssh-mldsa87-p384")).isEqualTo(hybrid)
        assertThat(SshKeyType.fromOpenSshType("SSH-MLDSA87-P384")).isNull()
    }

    @Test
    fun unknownType_returnsNull() {
        assertThat(SshKeyType.fromStoredType("sk-ecdsa-sha2-nistp256@openssh.com")).isNull()
    }
}
