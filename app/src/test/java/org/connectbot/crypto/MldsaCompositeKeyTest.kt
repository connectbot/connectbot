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

import org.connectbot.sshlib.SshKeys
import org.connectbot.sshlib.SshSigning
import org.connectbot.util.PubkeyUtils
import org.connectbot.util.SshKeyType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.AlgorithmParameterSpec

class MldsaCompositeKeyTest {
    @Before
    fun installProvider() {
        assertTrue(MldsaProvider.install())
        assertTrue(MldsaProvider.isAvailable())
    }

    @Test
    fun `composite key encodes, loads, and signs`() {
        val generator = KeyPairGenerator.getInstance(MldsaProvider.KEY_ALGORITHM)
        generator.initialize(null as AlgorithmParameterSpec?, SecureRandom())
        val pair = generator.generateKeyPair()

        assertEquals(SshKeyType.MLDSA44_ED25519, SshKeyType.fromJavaAlgorithm(pair.private.algorithm))
        assertEquals(SshKeyType.MLDSA44_ED25519, SshKeyType.fromOpenSshType("ssh-mldsa44-ed25519"))

        val publicBlob = SshSigning.encodePublicKey(pair).publicKeyBlob
        assertArrayEquals(publicBlob, SshSigning.encodePublicKeyBlob(pair.public))
        val openSsh = SshKeys.encodeOpenSshPrivateKey(pair)
        val decoded = SshKeys.decodePemPrivateKey(openSsh)
        assertArrayEquals(publicBlob, SshSigning.encodePublicKey(decoded).publicKeyBlob)
        val pem = SshKeys.encodePemPrivateKey(pair)
        assertArrayEquals(publicBlob, SshSigning.encodePublicKey(SshKeys.decodePemPrivateKey(pem)).publicKeyBlob)

        val stored = PubkeyUtils.getEncodedPrivate(pair.private, null)
        assertTrue(stored.isNotEmpty())
        assertNotEquals(0, stored.size)
        val loadedPrivate = PubkeyUtils.decodePrivate(stored, SshKeyType.MLDSA44_ED25519.storedName)
        val loadedPublic = PubkeyUtils.decodePublic(pair.public.encoded, SshKeyType.MLDSA44_ED25519.storedName)
        val loadedPair = KeyPair(loadedPublic, loadedPrivate)
        assertArrayEquals(publicBlob, SshSigning.encodePublicKey(loadedPair).publicKeyBlob)

        val signature = SshSigning.signWithKeyPair("ssh-mldsa44-ed25519", loadedPair, "test".toByteArray())
        assertTrue(signature.isNotEmpty())
    }
}
