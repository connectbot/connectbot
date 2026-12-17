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

package org.connectbot.ui.screens.generatepubkey

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.connectbot.data.LogRepository
import org.connectbot.data.PubkeyRepository
import org.connectbot.data.entity.KeyStorageType
import org.connectbot.data.entity.Pubkey
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.logging.LocalTree
import org.connectbot.sshlib.SshKeys
import org.connectbot.sshlib.SshSigning
import org.connectbot.util.BiometricAvailability
import org.connectbot.util.BiometricKeyManager
import org.connectbot.util.PubkeyUtils
import org.conscrypt.Conscrypt
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import timber.log.Timber
import java.security.PublicKey
import java.security.Security

/**
 * Regression tests for issue #2081 extended to the key-generation path: toggling
 * "unlock at startup" together with a passphrase at key generation must persist
 * startup=true on the newly saved key.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GeneratePubkeyViewModelTest {

    private val logMessages = mutableListOf<String>()
    private val testDispatcher = UnconfinedTestDispatcher()
    private val dispatchers = CoroutineDispatchers(
        default = testDispatcher,
        io = testDispatcher,
        main = testDispatcher,
    )
    private lateinit var repository: PubkeyRepository
    private lateinit var biometricKeyManager: BiometricKeyManager

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        Timber.plant(object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                logMessages.add(message)
            }
        })
        repository = mock()
        biometricKeyManager = mock()
        whenever(biometricKeyManager.isBiometricAvailable())
            .thenReturn(BiometricAvailability.NO_HARDWARE)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        Timber.uprootAll()
    }

    private fun createViewModel(): GeneratePubkeyViewModel = GeneratePubkeyViewModel(repository, biometricKeyManager, dispatchers, mock())

    @Test
    fun generateEncryptedKey_preservesUnlockAtStartup() = runTest {
        val viewModel = createViewModel()
        viewModel.updateNickname("my-encrypted-key")
        viewModel.updateKeyType(KeyType.RSA)
        viewModel.updateBits(KeyType.RSA.minBits) // fastest RSA for tests (1024)
        viewModel.updatePassword1("pw")
        viewModel.updatePassword2("pw")
        viewModel.updateUnlockAtStartup(true)
        advanceUntilIdle()

        var succeeded = false
        viewModel.generateKey { succeeded = true }
        viewModel.onEntropyGathered(ByteArray(32) { it.toByte() })
        advanceUntilIdle()

        assertTrue("generateKey onSuccess callback should fire", succeeded)

        val captor = argumentCaptor<Pubkey>()
        verify(repository).save(captor.capture())
        val saved = captor.firstValue
        assertTrue(
            "Passphrase-protected generated key must remain encrypted=true",
            saved.encrypted,
        )
        assertTrue(
            "Generated encrypted key must persist unlockAtStartup=true when user enables it",
            saved.startup,
        )
    }

    @Test
    fun generateUnencryptedKey_preservesUnlockAtStartup() = runTest {
        val viewModel = createViewModel()
        viewModel.updateNickname("my-plain-key")
        viewModel.updateKeyType(KeyType.RSA)
        viewModel.updateBits(KeyType.RSA.minBits)
        viewModel.updateUnlockAtStartup(true)
        advanceUntilIdle()

        viewModel.generateKey { }
        viewModel.onEntropyGathered(ByteArray(32) { it.toByte() })
        advanceUntilIdle()

        val captor = argumentCaptor<Pubkey>()
        verify(repository).save(captor.capture())
        assertTrue(captor.firstValue.startup)
    }

    @Test
    fun selectingEcdsaDefaultsToP384() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.updateKeyType(KeyType.EC)
        assertEquals(KeyType.EC, viewModel.uiState.value.keyType)
        assertEquals(384, viewModel.uiState.value.bits)
        viewModel.updateBits(256)
        assertEquals(256, viewModel.uiState.value.bits)
        viewModel.updateKeyType(KeyType.ED25519)
        viewModel.updateKeyType(KeyType.EC)
        assertEquals(384, viewModel.uiState.value.bits)
    }

    @Test
    fun noInstalledProvidersExplainsBothUnavailableHybridKeys() {
        Timber.plant(LocalTree())
        val logs = LogRepository()
        val before = logs.getLogs()

        assertTrue(findHybridProviders(emptyArray()).isEmpty())

        val warning = logs.getLogs().removePrefix(before)
        assertTrue(warning.contains("MLDSA44-Ed25519-SHA512: no installed providers"))
        assertTrue(warning.contains("MLDSA87-ECDSA-P384-SHA512: no installed providers"))
    }

    @Test
    fun hybridAvailabilityIsCheckedIndependently() {
        Timber.plant(LocalTree())
        val logs = LogRepository()
        val before = logs.getLogs()
        val partial = Conscrypt.newProviderBuilder().setName("PartialConscrypt").build()
        partial.remove("Signature.MLDSA87-ECDSA-P384-SHA512")
        assertEquals(setOf(KeyType.MLDSA44_ED25519), findHybridProviders(arrayOf(partial)).keys)

        val after = logs.getLogs()
        val warning = after.removePrefix(before)
        assertTrue(warning.contains("MLDSA87-ECDSA-P384-SHA512"))
        assertTrue(warning.contains("PartialConscrypt missing Signature"))
        assertFalse(warning.contains("MLDSA44"))

        val complete = Conscrypt.newProvider()
        val providers = findHybridProviders(arrayOf(partial, complete))
        assertTrue(providers[KeyType.MLDSA44_ED25519] === partial)
        assertTrue(providers[KeyType.MLDSA87_P384] === complete)
        assertEquals(after, logs.getLogs())
    }

    @Test
    fun hybridGeneratorFailureLogsSelectedAlgorithm() = runTest {
        val provider = Conscrypt.newProviderBuilder().setName("FailingTestConscrypt").build()
        Security.insertProviderAt(provider, 1)
        try {
            val viewModel = createViewModel()
            advanceUntilIdle()
            assertEquals(KeyType.MLDSA44_ED25519, viewModel.uiState.value.keyType)
            viewModel.updateNickname("unavailable")

            // Simulate a generator that disappears after the capability check.
            provider.remove("KeyPairGenerator.MLDSA44-Ed25519-SHA512")
            viewModel.generateKey { throw AssertionError("Unexpected key generation") }
            viewModel.onEntropyGathered(ByteArray(32))
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.generationFailed)
            assertFalse(viewModel.uiState.value.isGenerating)
            assertTrue(logMessages.any { it.contains("Failed to generate MLDSA44-Ed25519-SHA512 key pair") })
        } finally {
            Security.removeProvider(provider.name)
        }
    }

    @Test
    fun hybridIsDefaultAndGeneratedKeyRoundTripsThroughOpenSsh() = checkHybridRoundTrip(KeyType.MLDSA44_ED25519, "ssh-mldsa44-ed25519", null)

    @Test
    fun encryptedP384CompositeRoundTripsThroughStorageAndOpenSsh() = checkHybridRoundTrip(KeyType.MLDSA87_P384, "ssh-mldsa87-p384", "test-passphrase")

    private fun checkHybridRoundTrip(type: KeyType, sshName: String, passphrase: String?) = runTest {
        val provider = Conscrypt.newProviderBuilder().setName("ConnectBotTestConscrypt").build()
        Security.insertProviderAt(provider, 1)
        try {
            val viewModel = createViewModel()
            advanceUntilIdle()
            assertTrue(type in viewModel.uiState.value.availableHybrids)
            assertEquals(KeyType.MLDSA44_ED25519, viewModel.uiState.value.keyType)
            viewModel.updateKeyType(type)
            assertEquals(type, viewModel.uiState.value.keyType)
            if (passphrase != null) {
                viewModel.updatePassword1(passphrase)
                viewModel.updatePassword2(passphrase)
            }
            assertFalse(viewModel.uiState.value.allowBitStrengthChange)
            assertFalse(viewModel.uiState.value.keyTypeSupportsBiometric)

            viewModel.updateNickname("hybrid")
            viewModel.generateKey { }
            viewModel.onEntropyGathered(ByteArray(32) { it.toByte() })
            advanceUntilIdle()

            val captor = argumentCaptor<Pubkey>()
            verify(repository).save(captor.capture())
            val saved = captor.firstValue
            assertEquals(type.sshKeyType.storedName, saved.type)
            assertEquals(KeyStorageType.EXPORTABLE, saved.storageType)
            assertEquals(passphrase != null, saved.encrypted)
            val pair = checkNotNull(PubkeyUtils.convertToKeyPair(saved, passphrase))
            val restored = SshKeys.decodePemPrivateKey(SshKeys.encodeOpenSshPrivateKey(pair, passphrase), passphrase)
            assertEquals(sshName, SshSigning.encodePublicKey(restored).algorithmName)
            assertTrue(SshSigning.signWithKeyPair(sshName, restored, byteArrayOf(1)).isNotEmpty())
            assertArrayEquals(
                SshSigning.encodePublicKeyBlob(pair.public),
                SshSigning.encodePublicKeyBlob(restored.public),
            )
        } finally {
            Security.removeProvider(provider.name)
        }
    }

    @Test
    fun generationWithBiometricProtectionStoresCanonicalCurveAndKeystoreAlias() = runTest {
        val publicKey = mock<PublicKey>()
        whenever(publicKey.encoded).thenReturn(byteArrayOf(1, 2, 3))
        whenever(biometricKeyManager.generateKeyAlias()).thenReturn("biometric-key")
        whenever(biometricKeyManager.generateKey("biometric-key", "EC", 384)).thenReturn(publicKey)

        val viewModel = createViewModel()
        viewModel.updateKeyType(KeyType.EC)
        viewModel.updateNickname("Biometric EC")
        viewModel.updateUseBiometric(true)
        var succeeded = false
        viewModel.generateKey { succeeded = true }
        advanceUntilIdle()

        val captor = argumentCaptor<Pubkey>()
        verify(repository).save(captor.capture())
        assertEquals("EC", captor.firstValue.type)
        assertEquals("biometric-key", captor.firstValue.keystoreAlias)
        assertEquals(KeyStorageType.ANDROID_KEYSTORE, captor.firstValue.storageType)
        assertTrue(succeeded)
        assertFalse(viewModel.uiState.value.showEntropyDialog)
    }

    @Test
    fun biometricSwitch_resetsUnlockAtStartup() {
        val viewModel = createViewModel()
        viewModel.updateKeyType(KeyType.RSA)
        viewModel.updateUnlockAtStartup(true)
        viewModel.updateUseBiometric(true)

        assertTrue(
            "Switching to biometric must clear unlockAtStartup since Keystore keys cannot auto-load",
            !viewModel.uiState.value.unlockAtStartup,
        )
    }
}
