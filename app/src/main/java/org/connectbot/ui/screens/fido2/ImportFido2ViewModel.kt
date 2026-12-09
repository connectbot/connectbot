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

package org.connectbot.ui.screens.fido2

import android.app.Activity
import android.nfc.Tag
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.connectbot.ctap2.Fido2Algorithm
import org.connectbot.ctap2.Fido2Credential
import org.connectbot.ctap2.Fido2Result
import org.connectbot.ctap2.android.Fido2ConnectionState
import org.connectbot.data.PubkeyRepository
import org.connectbot.data.entity.Fido2Transport
import org.connectbot.data.entity.KeyStorageType
import org.connectbot.data.entity.Pubkey
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.fido2.Fido2Manager
import org.connectbot.sshlib.sk.SkAlgorithm
import org.connectbot.sshlib.sk.SkPublicKeyEncoder
import org.connectbot.util.PubkeyConstants
import timber.log.Timber
import javax.inject.Inject

/**
 * UI state for the Import FIDO2 screen.
 */
data class ImportFido2UiState(
    val connectionState: Fido2ConnectionState = Fido2ConnectionState.Disconnected,
    val credentials: List<Fido2Credential> = emptyList(),
    val selectedCredential: Fido2Credential? = null,
    val nickname: String = "",
    // How the credentials were read; stored as the key's preference, not used to pick one.
    val keyTransport: Fido2Transport = Fido2Transport.USB,
    val isScanning: Boolean = false,
    // Reading credentials needs the PIN, so it is asked first, before the key is connected.
    val needsPin: Boolean = true,
    // PIN entered; listening for a USB key and an NFC tap at the same time.
    val waitingForKey: Boolean = false,
    val pinError: String? = null,
    val error: String? = null,
    val importSuccess: Boolean = false,
)

@HiltViewModel
class ImportFido2ViewModel @Inject constructor(
    private val fido2Manager: Fido2Manager,
    private val repository: PubkeyRepository,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportFido2UiState())
    val uiState: StateFlow<ImportFido2UiState> = _uiState.asStateFlow()

    init {
        observeConnectionState()
    }

    private fun observeConnectionState() {
        viewModelScope.launch {
            fido2Manager.connectionState.collect { state ->
                _uiState.update { it.copy(connectionState = state) }

                when (state) {
                    is Fido2ConnectionState.Connected -> {
                        // A USB key plugged in after the PIN was entered is read right away.
                        // A key plugged in earlier is read when the PIN is submitted.
                        // NFC results arrive through the callback set in submitPin.
                        if (state.transport == "USB" && _uiState.value.waitingForKey) {
                            readUsbCredentials()
                        }
                    }

                    is Fido2ConnectionState.Error -> {
                        // Start over from the PIN: the pending PIN may have been used up.
                        _uiState.update {
                            it.copy(
                                error = state.message,
                                isScanning = false,
                                waitingForKey = false,
                                needsPin = it.credentials.isEmpty() && it.selectedCredential == null,
                            )
                        }
                    }

                    else -> { /* No action needed */ }
                }
            }
        }
    }

    /**
     * Start USB device discovery.
     * YubiKit will automatically connect when a device is detected.
     */
    fun startUsbDiscovery() {
        fido2Manager.startUsbDiscovery()
    }

    /**
     * Stop USB device discovery.
     */
    fun stopUsbDiscovery() {
        fido2Manager.stopUsbDiscovery()
    }

    /**
     * Start NFC device discovery.
     * Call this in Activity.onResume().
     */
    fun startNfcDiscovery(activity: Activity) {
        fido2Manager.startNfcDiscovery(activity)
    }

    /**
     * Stop NFC device discovery.
     * Call this in Activity.onPause().
     */
    fun stopNfcDiscovery(activity: Activity) {
        fido2Manager.stopNfcDiscovery(activity)
    }

    /**
     * Handle an NFC tag discovery.
     * Call this when the Activity receives an NFC tag intent.
     */
    fun onNfcTagDiscovered(tag: Tag) {
        viewModelScope.launch {
            fido2Manager.connectToNfcTag(tag)
        }
    }

    /**
     * Use [pin] with whichever security key arrives first: a USB key, already plugged in or
     * plugged in later, or an NFC tap.
     */
    fun submitPin(pin: String) {
        importCancelled = false
        fido2Manager.setPendingPin(pin)
        fido2Manager.setNfcCredentialCallback { result ->
            viewModelScope.launch { handleCredentialResult(result, Fido2Transport.NFC) }
        }

        val currentState = _uiState.value.connectionState
        if (currentState is Fido2ConnectionState.Connected && currentState.transport == "USB") {
            _uiState.update { it.copy(pinError = null, needsPin = false) }
            readUsbCredentials()
        } else {
            _uiState.update { it.copy(pinError = null, needsPin = false, waitingForKey = true) }
        }
    }

    private fun readUsbCredentials() {
        fido2Manager.setUsbCredentialCallback { result ->
            viewModelScope.launch { handleCredentialResult(result, Fido2Transport.USB) }
        }
        _uiState.update { it.copy(waitingForKey = false, isScanning = true) }
        fido2Manager.retryUsbWithPin()
    }

    private fun handleCredentialResult(result: Fido2Result<List<Fido2Credential>>, transport: Fido2Transport) {
        when (result) {
            is Fido2Result.Success -> {
                val credentials = result.value
                _uiState.update {
                    it.copy(
                        credentials = credentials,
                        keyTransport = transport,
                        isScanning = false,
                        needsPin = false,
                        waitingForKey = false,
                        error = if (credentials.isEmpty()) "No SSH credentials found on security key" else null,
                    )
                }
            }

            is Fido2Result.PinRequired -> {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        needsPin = true,
                        waitingForKey = false,
                    )
                }
            }

            is Fido2Result.PinInvalid -> {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        needsPin = true,
                        waitingForKey = false,
                        pinError = "Invalid PIN. ${result.attemptsRemaining ?: "Unknown"} attempts remaining.",
                    )
                }
            }

            is Fido2Result.PinLocked -> {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        needsPin = false,
                        waitingForKey = false,
                        error = result.message,
                    )
                }
            }

            is Fido2Result.Error -> {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        waitingForKey = false,
                        error = result.message,
                    )
                }
            }
        }
    }

    fun selectCredential(credential: Fido2Credential) {
        // Use the username from the credential as default nickname
        val defaultNickname = credential.userName ?: "FIDO2 Key"

        _uiState.update {
            it.copy(
                selectedCredential = credential,
                nickname = defaultNickname,
            )
        }
    }

    fun updateNickname(nickname: String) {
        _uiState.update { it.copy(nickname = nickname) }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                selectedCredential = null,
                nickname = "",
            )
        }
    }

    fun importSelectedCredential() {
        val state = _uiState.value
        val credential = state.selectedCredential ?: return
        val nickname = state.nickname.ifBlank { "FIDO2 Key" }
        val transport = state.keyTransport

        viewModelScope.launch(dispatchers.io) {
            try {
                // Convert FIDO2 credential to Pubkey entity
                val pubkey = createPubkeyFromCredential(credential, nickname, transport)
                repository.save(pubkey)

                _uiState.update {
                    it.copy(importSuccess = true)
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to import FIDO2 credential")
                _uiState.update {
                    it.copy(error = "Failed to import: ${e.message}")
                }
            }
        }
    }

    private fun createPubkeyFromCredential(credential: Fido2Credential, nickname: String, transport: Fido2Transport): Pubkey {
        // Determine key type and encode public key in SSH format
        val (keyType, algorithm) = when (credential.algorithm) {
            Fido2Algorithm.EDDSA -> PubkeyConstants.KEY_TYPE_SK_ED25519 to SkAlgorithm.ED25519
            Fido2Algorithm.ES256 -> PubkeyConstants.KEY_TYPE_SK_ECDSA to SkAlgorithm.ECDSA_P256
        }
        val publicKeyBytes = SkPublicKeyEncoder.encode(algorithm, credential.publicKeyBytes, credential.rpId)

        return Pubkey(
            nickname = nickname,
            type = keyType,
            encrypted = false,
            startup = false,
            confirmation = false,
            createdDate = System.currentTimeMillis(),
            privateKey = null, // FIDO2 keys don't have extractable private keys
            publicKey = publicKeyBytes,
            storageType = KeyStorageType.FIDO2_RESIDENT_KEY,
            credentialId = credential.credentialId,
            fido2RpId = credential.rpId,
            fido2Transport = transport,
        )
    }

    private var importCancelled = false

    fun cancelImport() {
        if (importCancelled) return
        importCancelled = true
        fido2Manager.cancelImport()
    }

    override fun onCleared() {
        cancelImport()
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
