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

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.connectbot.data.PubkeyRepository
import org.connectbot.data.entity.KeyStorageType
import org.connectbot.data.entity.Pubkey
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.util.BiometricAvailability
import org.connectbot.util.BiometricKeyManager
import org.connectbot.util.CryptoProviderState
import org.connectbot.util.PubkeyUtils
import org.connectbot.util.SshKeyType
import timber.log.Timber
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.spec.AlgorithmParameterSpec
import java.util.UUID
import javax.inject.Inject

enum class KeyType(
    val sshKeyType: SshKeyType,
    val minBits: Int,
    val maxBits: Int,
    val defaultBits: Int,
) {
    RSA(SshKeyType.RSA, 1024, 16384, 2048),
    DSA(SshKeyType.DSA, 1024, 1024, 1024),
    EC(SshKeyType.EC, 256, 521, 384),
    ED25519(SshKeyType.ED25519, 255, 255, 255),
    MLDSA44_ED25519(SshKeyType.MLDSA44_ED25519, 0, 0, 0),
    MLDSA87_P384(SshKeyType.MLDSA87_P384, 0, 0, 0),
    ;

    val isHybrid: Boolean
        get() = this == MLDSA44_ED25519 || this == MLDSA87_P384

    internal val jcaAlgorithm: String
        get() = checkNotNull(sshKeyType.keyFactoryAlgorithm)
}

private val hybridServices = listOf("KeyPairGenerator", "KeyFactory", "Signature")

internal fun findHybridProviders(providers: Array<Provider>): Map<KeyType, Provider> = KeyType.entries
    .filter { it.isHybrid }
    .mapNotNull { type ->
        val missing = mutableListOf<String>()
        val provider = providers.firstOrNull { candidate ->
            val unavailable = hybridServices.filter { candidate.getService(it, type.jcaAlgorithm) == null }
            if (unavailable.isNotEmpty()) {
                missing.add("${candidate.name} missing ${unavailable.joinToString()}")
            }
            unavailable.isEmpty()
        }
        if (provider == null) {
            Timber.w(
                "ML-DSA key generation unavailable for %s: %s",
                type.jcaAlgorithm,
                missing.joinToString("; ").ifEmpty { "no installed providers" },
            )
        }
        provider?.let { type to it }
    }.toMap()

data class GeneratePubkeyUiState(
    val nickname: String = "",
    val keyType: KeyType = KeyType.RSA,
    val bits: Int = KeyType.RSA.defaultBits,
    val minBits: Int = KeyType.RSA.minBits,
    val maxBits: Int = KeyType.RSA.maxBits,
    val allowBitStrengthChange: Boolean = true,
    val password1: String = "",
    val password2: String = "",
    val unlockAtStartup: Boolean = false,
    val confirmUse: Boolean = false,
    val showEntropyDialog: Boolean = false,
    val isGenerating: Boolean = false,
    val ecdsaAvailable: Boolean = true,
    val checkingKeySupport: Boolean = false,
    val availableHybrids: Set<KeyType> = emptySet(),
    val generationFailed: Boolean = false,
    val nicknameExists: Boolean = false,
    // Biometric authentication options
    val useBiometric: Boolean = false,
    val biometricAvailable: Boolean = false,
    val biometricNotEnrolled: Boolean = false,
) {
    val passwordMismatch: Boolean
        get() = password1 != password2 && password2.isNotEmpty()

    val canGenerate: Boolean
        get() = !checkingKeySupport && nickname.isNotEmpty() &&
            !nicknameExists &&
            (useBiometric || !passwordMismatch)

    /** Whether the current key type supports biometric protection */
    val keyTypeSupportsBiometric: Boolean
        get() = BiometricKeyManager.supportsBiometric(keyType)
}

@HiltViewModel
class GeneratePubkeyViewModel @Inject constructor(
    private val repository: PubkeyRepository,
    private val biometricKeyManager: BiometricKeyManager,
    private val dispatchers: CoroutineDispatchers,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    companion object {
        private val ECDSA_SIZES = intArrayOf(256, 384, 521)
    }

    private val _uiState = MutableStateFlow(
        GeneratePubkeyUiState(
            checkingKeySupport = true,
            biometricAvailable = biometricKeyManager.isBiometricAvailable() == BiometricAvailability.AVAILABLE,
            biometricNotEnrolled = biometricKeyManager.isBiometricAvailable() == BiometricAvailability.NOT_ENROLLED,
        ),
    )
    val uiState: StateFlow<GeneratePubkeyUiState> = _uiState.asStateFlow()

    private var pendingEntropy: ByteArray? = null
    private var hybridProviders: Map<KeyType, Provider> = emptyMap()

    init {
        viewModelScope.launch {
            CryptoProviderState.ensureLoaded(context, dispatchers)
            hybridProviders = withContext(dispatchers.default) {
                findHybridProviders(Security.getProviders())
            }
            val ecdsaAvailable = Security.getProviders("KeyPairGenerator.${KeyType.EC.jcaAlgorithm}") != null
            val defaultKeyType = when {
                KeyType.MLDSA44_ED25519 in hybridProviders -> KeyType.MLDSA44_ED25519
                ecdsaAvailable -> KeyType.EC
                else -> KeyType.RSA
            }
            _uiState.update {
                it.withKeyType(defaultKeyType).copy(
                    checkingKeySupport = false,
                    availableHybrids = hybridProviders.keys,
                    ecdsaAvailable = ecdsaAvailable,
                )
            }
        }
    }

    fun updateNickname(nickname: String) {
        _uiState.update { it.copy(nickname = nickname) }
        checkNicknameExists(nickname)
    }

    private fun checkNicknameExists(nickname: String) {
        if (nickname.isEmpty()) {
            _uiState.update { it.copy(nicknameExists = false) }
            return
        }

        viewModelScope.launch {
            try {
                val exists = withContext(dispatchers.io) {
                    repository.getByNickname(nickname) != null
                }
                _uiState.update { it.copy(nicknameExists = exists) }
            } catch (e: Exception) {
                Timber.e(e, "Failed to check if nickname exists")
            }
        }
    }

    fun updateKeyType(keyType: KeyType) {
        _uiState.update { state ->
            when {
                state.checkingKeySupport -> state
                keyType.isHybrid && keyType !in state.availableHybrids -> state
                keyType == KeyType.EC && !state.ecdsaAvailable -> state
                else -> state.withKeyType(keyType)
            }
        }
    }

    private fun GeneratePubkeyUiState.withKeyType(type: KeyType): GeneratePubkeyUiState = copy(
        keyType = type,
        bits = type.defaultBits,
        minBits = type.minBits,
        maxBits = type.maxBits,
        allowBitStrengthChange = type == KeyType.RSA || type == KeyType.EC,
        useBiometric = useBiometric && BiometricKeyManager.supportsBiometric(type),
        generationFailed = false,
    )

    fun updateUseBiometric(useBiometric: Boolean) {
        val currentState = _uiState.value
        // Only allow biometric for RSA and EC keys
        if (useBiometric && !currentState.keyTypeSupportsBiometric) {
            return
        }
        _uiState.update {
            it.copy(
                useBiometric = useBiometric,
                // Clear passwords when switching to biometric
                password1 = if (useBiometric) "" else it.password1,
                password2 = if (useBiometric) "" else it.password2,
                // Biometric keys can't be auto-loaded at startup
                unlockAtStartup = if (useBiometric) false else it.unlockAtStartup,
            )
        }
    }

    fun updateBits(bits: Int) {
        val currentState = _uiState.value
        val clampedBits = bits.coerceIn(currentState.minBits, currentState.maxBits)

        val finalBits = when (currentState.keyType) {
            KeyType.EC -> getClosestEcdsaSize(clampedBits)
            KeyType.ED25519, KeyType.MLDSA44_ED25519, KeyType.MLDSA87_P384 -> clampedBits
            else -> clampedBits - (clampedBits % 8) // Keep divisible by 8
        }

        _uiState.update { it.copy(bits = finalBits) }
    }

    private fun getClosestEcdsaSize(bits: Int): Int = ECDSA_SIZES.minByOrNull { kotlin.math.abs(it - bits) } ?: ECDSA_SIZES[0]

    fun updatePassword1(password: String) {
        _uiState.update { it.copy(password1 = password) }
    }

    fun updatePassword2(password: String) {
        _uiState.update { it.copy(password2 = password) }
    }

    fun updateUnlockAtStartup(checked: Boolean) {
        _uiState.update { it.copy(unlockAtStartup = checked) }
    }

    fun updateConfirmUse(checked: Boolean) {
        _uiState.update { it.copy(confirmUse = checked) }
    }

    private var onSuccessCallback: (() -> Unit)? = null

    fun generateKey(onSuccess: () -> Unit) {
        val currentState = _uiState.value
        if (!currentState.canGenerate || currentState.isGenerating) return
        onSuccessCallback = onSuccess
        _uiState.update { it.copy(generationFailed = false) }

        if (currentState.useBiometric) {
            // Biometric keys don't need entropy gathering - go straight to generation
            startBiometricKeyGeneration()
        } else {
            // Traditional key generation needs entropy
            _uiState.update { it.copy(showEntropyDialog = true) }
        }
    }

    fun onEntropyGathered(entropy: ByteArray?) {
        _uiState.update { it.copy(showEntropyDialog = false) }

        if (entropy == null) {
            // User cancelled entropy gathering
            return
        }

        pendingEntropy = entropy
        startKeyGeneration()
    }

    fun cancelGeneration() {
        _uiState.update {
            it.copy(
                showEntropyDialog = false,
                isGenerating = false,
            )
        }
        pendingEntropy = null
    }

    private fun startKeyGeneration() {
        val entropy = pendingEntropy ?: return
        val currentState = _uiState.value
        val callback = onSuccessCallback

        _uiState.update { it.copy(isGenerating = true) }

        viewModelScope.launch {
            try {
                val keyPair = withContext(dispatchers.io) {
                    generateKeyPair(
                        currentState.keyType,
                        currentState.bits,
                        entropy,
                    )
                }

                saveKeyPair(keyPair, currentState, callback)
            } catch (e: Exception) {
                Timber.e(e, "Failed to generate %s key pair", currentState.keyType.jcaAlgorithm)
                _uiState.update { it.copy(isGenerating = false, generationFailed = true) }
            }
        }
    }

    private fun startBiometricKeyGeneration() {
        val currentState = _uiState.value
        val callback = onSuccessCallback

        _uiState.update { it.copy(isGenerating = true) }

        viewModelScope.launch {
            try {
                val (publicKey, alias) = withContext(dispatchers.io) {
                    val alias = biometricKeyManager.generateKeyAlias()
                    val publicKey = biometricKeyManager.generateKey(
                        alias = alias,
                        keyType = currentState.keyType.sshKeyType.storedName,
                        keySize = currentState.bits,
                    )
                    Pair(publicKey, alias)
                }

                saveBiometricKey(publicKey, alias, currentState, callback)
            } catch (e: Exception) {
                Timber.e(e, "Failed to generate biometric key")
                _uiState.update { it.copy(isGenerating = false) }
            }
        }
    }

    private fun generateKeyPair(keyType: KeyType, bits: Int, entropy: ByteArray): KeyPair {
        val random = SecureRandom()
        // Work around JVM bug
        random.nextInt()
        random.setSeed(entropy)

        Timber.d("Starting generation of $keyType of strength $bits")

        val keyPairGen = if (keyType.isHybrid) {
            KeyPairGenerator.getInstance(keyType.jcaAlgorithm, hybridProviders.getValue(keyType)).apply {
                initialize(null as AlgorithmParameterSpec?, random)
            }
        } else {
            KeyPairGenerator.getInstance(keyType.jcaAlgorithm).apply { initialize(bits, random) }
        }
        return keyPairGen.generateKeyPair()
    }

    private suspend fun saveKeyPair(
        keyPair: KeyPair,
        state: GeneratePubkeyUiState,
        onSuccess: (() -> Unit)?,
    ) {
        withContext(dispatchers.io) {
            try {
                val encrypted = state.password1.isNotEmpty()

                val pubkey = Pubkey(
                    id = UUID.randomUUID(),
                    nickname = state.nickname,
                    type = state.keyType.sshKeyType.storedName,
                    privateKey = PubkeyUtils.getEncodedPrivate(keyPair.private, state.password1),
                    publicKey = keyPair.public.encoded,
                    encrypted = encrypted,
                    startup = state.unlockAtStartup,
                    confirmation = state.confirmUse,
                    createdDate = System.currentTimeMillis(),
                )

                repository.save(pubkey)

                Timber.d("Key pair saved successfully")

                withContext(dispatchers.main) {
                    _uiState.update { it.copy(isGenerating = false) }
                    onSuccess?.invoke()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to save key pair")
                withContext(dispatchers.main) {
                    _uiState.update { it.copy(isGenerating = false, generationFailed = true) }
                }
            }
        }
    }

    private suspend fun saveBiometricKey(
        publicKey: java.security.PublicKey,
        keystoreAlias: String,
        state: GeneratePubkeyUiState,
        onSuccess: (() -> Unit)?,
    ) {
        withContext(dispatchers.io) {
            try {
                val pubkey = Pubkey(
                    id = UUID.randomUUID(),
                    nickname = state.nickname,
                    type = state.keyType.sshKeyType.storedName,
                    privateKey = null, // Private key stays in Android Keystore
                    publicKey = publicKey.encoded,
                    encrypted = false, // Not applicable for biometric keys
                    startup = false, // Biometric keys can't auto-load
                    confirmation = state.confirmUse,
                    createdDate = System.currentTimeMillis(),
                    storageType = KeyStorageType.ANDROID_KEYSTORE,
                    allowBackup = false, // Keystore keys can't be backed up
                    keystoreAlias = keystoreAlias,
                )

                repository.save(pubkey)

                Timber.d("Biometric key saved successfully with alias: $keystoreAlias")

                withContext(dispatchers.main) {
                    _uiState.update { it.copy(isGenerating = false) }
                    onSuccess?.invoke()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to save biometric key")
                // Clean up the Keystore key if database save failed
                try {
                    biometricKeyManager.deleteKey(keystoreAlias)
                } catch (deleteError: Exception) {
                    Timber.e(deleteError, "Failed to clean up Keystore key after save failure")
                }
                withContext(dispatchers.main) {
                    _uiState.update { it.copy(isGenerating = false) }
                }
            }
        }
    }
}
