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

package org.connectbot.ui.screens.hosteditor

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.connectbot.data.EntityIds
import org.connectbot.data.HostRepository
import org.connectbot.data.ProfileRepository
import org.connectbot.data.PubkeyRepository
import org.connectbot.data.entity.AutomationAction
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.data.entity.Profile
import org.connectbot.data.entity.Pubkey
import org.connectbot.data.entity.TelnetEchoMode
import org.connectbot.data.entity.TelnetNegotiationMode
import org.connectbot.data.entity.TelnetNewlinePolicy
import org.connectbot.data.entity.TelnetNonBinaryPolicy
import org.connectbot.data.keyboard.KeyboardDraft
import org.connectbot.data.keyboard.KeyboardMacro
import org.connectbot.data.keyboard.KeyboardRepository
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.sshlib.AlgorithmCategory
import org.connectbot.sshlib.SshAlgorithm
import org.connectbot.sshlib.SshCryptoPolicy
import org.connectbot.transport.Transport
import org.connectbot.ui.screens.automation.AutomationDraftCodec
import org.connectbot.util.CryptoProviderState
import org.connectbot.util.HostConstants
import org.connectbot.util.InstallMosh
import org.connectbot.util.SecurePasswordStorage
import org.connectbot.util.readDefaultProfileId
import org.connectbot.util.readGlobalCryptoPolicy
import java.util.UUID
import javax.inject.Inject

data class HostEditorUiState(
    val crypto: HostCryptoConfig = HostCryptoConfig(),
    val globalCrypto: HostCryptoConfig = HostCryptoConfig(),
    val algorithmCatalog: Map<AlgorithmCategory, List<SshAlgorithm>> = emptyMap(),
    val algorithmDefaults: Map<AlgorithmCategory, List<String>> = emptyMap(),
    val defaultMinimumRsaBits: Int? = null,
    val defaultMinimumDhBits: Int? = null,
    val hostId: UUID = EntityIds.NONE,
    val nickname: String = "",
    val protocol: String = "ssh",
    val username: String = "",
    val hostname: String = "",
    val port: String = "22",
    val color: String = "gray",
    val pubkeyId: UUID = HostConstants.PUBKEYID_ANY,
    val availablePubkeys: List<Pubkey> = emptyList(),
    val profileId: UUID? = EntityIds.DEFAULT_PROFILE,
    val keyboardLayoutId: UUID? = null,
    val availableProfiles: List<Profile> = emptyList(),
    val useAuthAgent: String = "no",
    val compression: Boolean = false,
    val wantSession: Boolean = true,
    val stayConnected: Boolean = false,
    val quickDisconnect: Boolean = false,
    val automationCount: Int = 0,
    val jumpHostId: UUID? = null,
    val jumpHostFallback: Boolean = false,
    val jumpHostFallbackTimeout: String = HostConstants.DEFAULT_JUMP_HOST_FALLBACK_TIMEOUT.toString(),
    val availableJumpHosts: List<Host> = emptyList(),
    val ipVersion: String = "IPV4_AND_IPV6",
    val telnetEchoMode: TelnetEchoMode = TelnetEchoMode.AUTO,
    val telnetNegotiationMode: TelnetNegotiationMode = TelnetNegotiationMode.INTERACTIVE,
    val telnetNonBinaryPolicy: TelnetNonBinaryPolicy = TelnetNonBinaryPolicy.EIGHT_BIT_COMPATIBILITY,
    val telnetNewlinePolicy: TelnetNewlinePolicy = TelnetNewlinePolicy.LF_TO_CRLF,
    val password: String = "",
    val hasExistingPassword: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false,
    // Mosh-specific fields
    val moshPort: String = "0",
    val moshServer: String = "",
    val moshNetworkTimeout: String = "",
    val locale: String = "",
    val isMoshInstalling: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
) : java.io.Serializable {
    val isJumpHostFallbackTimeoutValid: Boolean
        get() = jumpHostFallbackTimeout.all { it in '0'..'9' } &&
            jumpHostFallbackTimeout.toIntOrNull()?.let {
                it in HostConstants.MIN_JUMP_HOST_FALLBACK_TIMEOUT..HostConstants.MAX_JUMP_HOST_FALLBACK_TIMEOUT
            } == true

    /** Only validate the timeout while it can take effect. */
    val needsJumpHostFallbackTimeout: Boolean
        get() = (protocol == "ssh" || protocol == "mosh") && jumpHostId != null && jumpHostFallback

    val isMoshNetworkTimeoutValid: Boolean
        get() = moshNetworkTimeout.isBlank() ||
            (moshNetworkTimeout.all { it in '0'..'9' } && moshNetworkTimeout.toIntOrNull() != null)
}

@HiltViewModel
class HostEditorViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val repository: HostRepository,
    private val pubkeyRepository: PubkeyRepository,
    private val profileRepository: ProfileRepository,
    private val prefs: android.content.SharedPreferences,
    private val securePasswordStorage: SecurePasswordStorage,
    @ApplicationContext private val context: Context,
    private val dispatchers: CoroutineDispatchers,
    private val keyboardRepository: KeyboardRepository,
) : ViewModel() {

    private val hostId: UUID = EntityIds.parse(savedStateHandle.get<String>("hostId"))
    private val restoredForm = savedStateHandle.get<HostEditorUiState>("formDraft")
    private val _uiState = MutableStateFlow(restoredForm ?: HostEditorUiState(hostId = hostId, isLoading = hostId != EntityIds.NONE))
    val uiState: StateFlow<HostEditorUiState> = _uiState.asStateFlow()
    val keyboardDraft = savedStateHandle.getStateFlow<KeyboardDraft?>("pendingKeyboard", null)

    fun updateKeyboardDraft(value: KeyboardDraft?) {
        savedStateHandle["pendingKeyboard"] = value
        _uiState.update { it.copy(hasUnsavedChanges = true) }
    }

    val draftHostId: UUID = savedStateHandle.get<String>("newHostId")?.let(UUID::fromString) ?: UUID.randomUUID().also { savedStateHandle["newHostId"] = it.toString() }
    val automationDraft = savedStateHandle.getStateFlow<String?>("pendingAutomation", null)
    val automationMacros = savedStateHandle.getStateFlow("pendingAutomationMacros", arrayListOf<KeyboardMacro>())

    fun updateKeyboardLayoutId(value: UUID?) {
        _uiState.update { it.copy(keyboardLayoutId = value, hasUnsavedChanges = true) }
    }

    fun updateAutomationDraft(actions: List<AutomationAction>, macros: List<KeyboardMacro>) {
        savedStateHandle["pendingAutomation"] = AutomationDraftCodec.encode(actions)
        savedStateHandle["pendingAutomationMacros"] = ArrayList(macros)
        _uiState.update { it.copy(automationCount = actions.size, hasUnsavedChanges = true) }
    }

    private var moshInstallJob: Job? = null
    private var preMoshProtocol: String = "ssh"
    private var applyDefaultProfile = hostId == EntityIds.NONE && restoredForm == null
    private var nicknameAutofillEnabled = hostId == EntityIds.NONE
    private var hasEnteredNickname = false

    init {
        viewModelScope.launch {
            uiState.collect { state ->
                if (!state.isLoading) savedStateHandle["formDraft"] = state.copy(password = "", availablePubkeys = emptyList(), availableProfiles = emptyList(), availableJumpHosts = emptyList(), algorithmCatalog = emptyMap(), algorithmDefaults = emptyMap(), isLoading = false, isSaving = false, isMoshInstalling = false)
            }
        }
        observePubkeys()
        observeJumpHosts()
        observeProfiles()
        if (hostId != EntityIds.NONE) {
            if (restoredForm == null || !restoredForm.hasUnsavedChanges) loadHost()
            viewModelScope.launch {
                repository.observeAutomation(hostId)
                    .catch { emit(emptyList()) }
                    .collect { actions -> _uiState.update { it.copy(automationCount = actions.size) } }
            }
        }
    }

    private fun observePubkeys() {
        viewModelScope.launch {
            pubkeyRepository.observeAll()
                .catch { _uiState.update { it.copy(availablePubkeys = emptyList()) } }
                .collect { pubkeys ->
                    _uiState.update { it.copy(availablePubkeys = pubkeys) }
                }
        }
    }

    private fun observeJumpHosts() {
        viewModelScope.launch {
            repository.observeSshHosts()
                .catch { _uiState.update { it.copy(availableJumpHosts = emptyList()) } }
                .collect { sshHosts ->
                    val owner = repository.findHostById(hostId)?.repositoryId ?: EntityIds.LOCAL
                    val filteredHosts = sshHosts.filter { it.id != hostId && (owner == EntityIds.LOCAL || it.repositoryId == owner) }
                    _uiState.update { it.copy(availableJumpHosts = filteredHosts) }
                }
        }
    }

    private fun observeProfiles() {
        viewModelScope.launch {
            profileRepository.observeAll()
                .catch { _uiState.update { it.copy(availableProfiles = emptyList()) } }
                .collect { profiles ->
                    val owner = repository.findHostById(hostId)?.repositoryId ?: EntityIds.LOCAL
                    // The first profile query opens Room and completes legacy ID migration.
                    val defaultId = if (applyDefaultProfile) prefs.readDefaultProfileId() else EntityIds.NONE
                    applyDefaultProfile = false
                    val available = profiles.filter { owner == EntityIds.LOCAL || it.repositoryId == owner }
                    _uiState.update {
                        it.copy(
                            availableProfiles = available,
                            profileId = if (defaultId == EntityIds.NONE) it.profileId else defaultId,
                        )
                    }
                }
        }
    }

    private fun getDefaultPort(protocol: String): String = (Transport.fromProtocol(protocol)?.defaultPort ?: 0).toString()

    private fun loadHost() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val host = repository.findHostById(hostId)
                if (host != null) {
                    val hasPassword = securePasswordStorage.hasPassword(hostId)
                    _uiState.update {
                        it.copy(
                            crypto = host.crypto,
                            nickname = host.nickname,
                            protocol = host.protocol,
                            username = host.username,
                            hostname = host.hostname,
                            port = host.port.toString(),
                            color = host.color ?: "gray",
                            pubkeyId = host.pubkeyId,
                            profileId = host.profileId,
                            keyboardLayoutId = host.keyboardLayoutId,
                            useAuthAgent = host.useAuthAgent ?: "no",
                            compression = host.compression,
                            wantSession = host.wantSession,
                            stayConnected = host.stayConnected,
                            quickDisconnect = host.quickDisconnect,
                            jumpHostId = host.jumpHostId,
                            jumpHostFallback = host.jumpHostFallback,
                            jumpHostFallbackTimeout = host.jumpHostFallbackTimeout.toString(),
                            ipVersion = host.ipVersion,
                            telnetEchoMode = host.telnetEchoMode,
                            telnetNegotiationMode = host.telnetNegotiationMode,
                            telnetNonBinaryPolicy = host.telnetNonBinaryPolicy,
                            telnetNewlinePolicy = host.telnetNewlinePolicy,
                            hasExistingPassword = hasPassword,
                            hasUnsavedChanges = false,
                            // Mosh-specific fields
                            moshPort = host.moshPort.toString(),
                            moshServer = host.moshServer ?: "",
                            moshNetworkTimeout = host.moshNetworkTimeout?.toString() ?: "",
                            locale = host.locale,
                            isLoading = false,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(isLoading = false, error = "Host not found")
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.message ?: "Failed to load host")
                }
            }
        }
    }

    private fun parseConnectionNickname(value: String): Triple<String, String, String>? {
        val regex = Regex("^(?:([^@]+)@)?((?:[0-9a-zA-Z._-]+)|(?:\\[[a-fA-F:0-9]+(?:%[-_.a-zA-Z0-9]+)?\\]))(?::(\\d+))?$")
        val match = regex.find(value) ?: return null
        val (username, hostname, port) = match.destructured
        val isValid = hostname.isNotBlank() && (
            (hostname.startsWith("[") && hostname.endsWith("]")) ||
                hostname.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
            )
        return if (isValid) {
            Triple(username.ifBlank { "" }, hostname, port)
        } else {
            null
        }
    }

    fun onNicknameFocusChanged(isFocused: Boolean) {
        // Only the first nickname entry for a new host can populate connection fields.
        if (!isFocused && hasEnteredNickname) {
            nicknameAutofillEnabled = false
        }
    }

    fun updateCrypto(value: HostCryptoConfig) {
        _uiState.update { it.copy(crypto = value, hasUnsavedChanges = true) }
    }

    suspend fun resolveCrypto(value: HostCryptoConfig): SshCryptoPolicy {
        CryptoProviderState.ensureLoaded(context, dispatchers)
        return withContext(dispatchers.default) { value.resolve() }
    }

    fun refreshAlgorithms() {
        _uiState.update { it.copy(globalCrypto = prefs.readGlobalCryptoPolicy()) }
        viewModelScope.launch {
            try {
                CryptoProviderState.ensureLoaded(context, dispatchers)
                val (catalog, defaults) = withContext(dispatchers.default) {
                    SshCryptoPolicy.catalog() to SshCryptoPolicy.resolve()
                }
                _uiState.update { it.copy(algorithmCatalog = catalog, algorithmDefaults = defaults.algorithms, defaultMinimumRsaBits = defaults.minimumRsaBits, defaultMinimumDhBits = defaults.minimumDhBits) }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }

    fun updateNickname(value: String) {
        if (value.isNotEmpty()) hasEnteredNickname = true
        _uiState.update { state ->
            val updated = state.copy(nickname = value, hasUnsavedChanges = true)
            if (state.protocol == "local" || !nicknameAutofillEnabled) {
                return@update updated
            }

            val parsed = parseConnectionNickname(value) ?: return@update updated
            val (username, hostname, port) = parsed
            updated.copy(
                username = username,
                hostname = hostname,
                port = port.ifBlank { getDefaultPort(state.protocol) },
            )
        }
    }

    fun updateProtocol(value: String) {
        val oldProtocol = _uiState.value.protocol
        _uiState.update { it.copy(protocol = value, hasUnsavedChanges = true) }

        if (value == "mosh" && !InstallMosh.isInstalled(context)) {
            preMoshProtocol = oldProtocol
            installMosh(oldProtocol)
        }
    }

    fun cancelMoshInstall() {
        moshInstallJob?.cancel()
        moshInstallJob = null
        _uiState.update { old ->
            old.copy(
                protocol = preMoshProtocol,
                isMoshInstalling = false,
            )
        }
    }

    private fun installMosh(fallbackProtocol: String) {
        moshInstallJob?.cancel()
        moshInstallJob = viewModelScope.launch {
            _uiState.update { it.copy(isMoshInstalling = true) }
            val result = withContext(dispatchers.io) {
                InstallMosh.installClient(context)
            }
            if (result.success) {
                _uiState.update { it.copy(isMoshInstalling = false) }
            } else {
                _uiState.update { old ->
                    old.copy(
                        protocol = fallbackProtocol,
                        isMoshInstalling = false,
                        error = result.errorMessage,
                    )
                }
            }
        }
    }

    fun updateUsername(value: String) {
        nicknameAutofillEnabled = false
        _uiState.update { it.copy(username = value, hasUnsavedChanges = true) }
    }

    fun updateHostname(value: String) {
        nicknameAutofillEnabled = false
        _uiState.update { it.copy(hostname = value, hasUnsavedChanges = true) }
    }

    fun updatePort(value: String) {
        // Only allow numeric input
        if (value.isEmpty() || value.all { it.isDigit() }) {
            nicknameAutofillEnabled = false
            _uiState.update { it.copy(port = value, hasUnsavedChanges = true) }
        }
    }

    fun updateColor(value: String) {
        _uiState.update { it.copy(color = value, hasUnsavedChanges = true) }
    }

    fun updatePubkeyId(value: UUID) {
        _uiState.update { it.copy(pubkeyId = value, hasUnsavedChanges = true) }
    }

    fun updateProfileId(value: UUID?) {
        applyDefaultProfile = false
        _uiState.update { it.copy(profileId = value, hasUnsavedChanges = true) }
    }

    fun updateUseAuthAgent(value: String) {
        _uiState.update { it.copy(useAuthAgent = value, hasUnsavedChanges = true) }
    }

    fun updateCompression(value: Boolean) {
        _uiState.update { it.copy(compression = value, hasUnsavedChanges = true) }
    }

    fun updateWantSession(value: Boolean) {
        _uiState.update { it.copy(wantSession = value, hasUnsavedChanges = true) }
    }

    fun updateStayConnected(value: Boolean) {
        _uiState.update { it.copy(stayConnected = value, hasUnsavedChanges = true) }
    }

    fun updateQuickDisconnect(value: Boolean) {
        _uiState.update { it.copy(quickDisconnect = value, hasUnsavedChanges = true) }
    }

    fun updateJumpHostId(value: UUID?) {
        _uiState.update { it.copy(jumpHostId = value, hasUnsavedChanges = true) }
    }

    fun updateJumpHostFallback(value: Boolean) {
        _uiState.update { it.copy(jumpHostFallback = value, hasUnsavedChanges = true) }
    }

    fun updateJumpHostFallbackTimeout(value: String) {
        _uiState.update { it.copy(jumpHostFallbackTimeout = value, hasUnsavedChanges = true) }
    }

    fun updateTelnetEchoMode(value: TelnetEchoMode) {
        _uiState.update { it.copy(telnetEchoMode = value, hasUnsavedChanges = true) }
    }

    fun updateTelnetNegotiationMode(value: TelnetNegotiationMode) {
        _uiState.update { it.copy(telnetNegotiationMode = value, hasUnsavedChanges = true) }
    }

    fun updateTelnetNonBinaryPolicy(value: TelnetNonBinaryPolicy) {
        _uiState.update { it.copy(telnetNonBinaryPolicy = value, hasUnsavedChanges = true) }
    }

    fun updateTelnetNewlinePolicy(value: TelnetNewlinePolicy) {
        _uiState.update { it.copy(telnetNewlinePolicy = value, hasUnsavedChanges = true) }
    }

    fun updateIpVersion(value: String) {
        _uiState.update { it.copy(ipVersion = value, hasUnsavedChanges = true) }
    }

    fun updatePassword(value: String) {
        _uiState.update { it.copy(password = value, hasUnsavedChanges = true) }
    }

    fun clearSavedPassword() {
        _uiState.update { it.copy(password = "", hasExistingPassword = false, hasUnsavedChanges = true) }
    }

    fun updateMoshPort(value: String) {
        if (value.isEmpty() || value.all { it.isDigit() }) {
            _uiState.update { it.copy(moshPort = value, hasUnsavedChanges = true) }
        }
    }

    fun updateMoshNetworkTimeout(value: String) {
        _uiState.update { it.copy(moshNetworkTimeout = value, hasUnsavedChanges = true) }
    }

    fun updateMoshServer(value: String) {
        _uiState.update { it.copy(moshServer = value, hasUnsavedChanges = true) }
    }

    fun updateLocale(value: String) {
        _uiState.update { it.copy(locale = value, hasUnsavedChanges = true) }
    }

    suspend fun saveHost(): Boolean {
        if (_uiState.value.isSaving) return false
        if (_uiState.value.protocol == "mosh" && !_uiState.value.isMoshNetworkTimeoutValid) return false
        if (_uiState.value.needsJumpHostFallbackTimeout && !_uiState.value.isJumpHostFallbackTimeoutValid) return false
        _uiState.update { it.copy(isSaving = true, error = null) }
        try {
            val state = _uiState.value
            val pendingKeyboard = keyboardDraft.value
            val pendingAutomation = automationDraft.value?.let(AutomationDraftCodec::decode)
            val pendingMacros = automationMacros.value.filter { macro -> pendingAutomation.orEmpty().any { it.macroId == macro.id } }
            if (state.protocol == "ssh" || state.protocol == "mosh") {
                withContext(dispatchers.default) { state.crypto.resolve() }
            }
            val existingHost = if (hostId != EntityIds.NONE) {
                repository.findHostById(hostId)
            } else {
                null
            }

            // Only SSH and Mosh hosts can have a jump host
            val jumpHostId = if (state.protocol == "ssh" || state.protocol == "mosh") state.jumpHostId else null

            val host = Host(
                id = existingHost?.id ?: draftHostId,
                repositoryId = existingHost?.repositoryId ?: EntityIds.LOCAL,
                crypto = state.crypto,
                nickname = state.nickname,
                protocol = state.protocol,
                username = state.username,
                hostname = state.hostname,
                port = state.port.toIntOrNull() ?: getDefaultPort(state.protocol).toIntOrNull() ?: 22,
                color = state.color.takeIf { it != "gray" },
                pubkeyId = state.pubkeyId,
                profileId = state.profileId,
                keyboardLayoutId = state.keyboardLayoutId,
                useAuthAgent = state.useAuthAgent.takeIf { it != "no" },
                compression = state.compression,
                wantSession = state.wantSession,
                stayConnected = state.stayConnected,
                quickDisconnect = state.quickDisconnect,
                postLogin = null,
                lastConnect = existingHost?.lastConnect ?: System.currentTimeMillis(),
                hostKeyAlgo = existingHost?.hostKeyAlgo,
                useKeys = existingHost?.useKeys ?: true,
                scrollbackLines = existingHost?.scrollbackLines ?: 140,
                useCtrlAltAsMetaKey = existingHost?.useCtrlAltAsMetaKey ?: false,
                jumpHostId = jumpHostId,
                jumpHostFallback = jumpHostId != null && state.jumpHostFallback,
                jumpHostFallbackTimeout = state.jumpHostFallbackTimeout.toIntOrNull()
                    ?.takeIf { state.isJumpHostFallbackTimeoutValid }
                    ?: existingHost?.jumpHostFallbackTimeout
                    ?: HostConstants.DEFAULT_JUMP_HOST_FALLBACK_TIMEOUT,
                ipVersion = state.ipVersion,
                telnetEchoMode = state.telnetEchoMode,
                telnetNegotiationMode = state.telnetNegotiationMode,
                telnetNonBinaryPolicy = state.telnetNonBinaryPolicy,
                telnetNewlinePolicy = state.telnetNewlinePolicy,
                moshPort = state.moshPort.toIntOrNull() ?: 0,
                moshServer = state.moshServer.ifBlank { null },
                moshNetworkTimeout = state.moshNetworkTimeout.toIntOrNull(),
                locale = state.locale.ifBlank { "" },
            )

            val savedHost = withContext(dispatchers.io) {
                if (pendingKeyboard == null && pendingAutomation == null && pendingMacros.isEmpty()) {
                    repository.saveHost(host)
                } else {
                    keyboardRepository.commitDrafts(listOfNotNull(pendingKeyboard), pendingMacros) {
                        val saved = repository.saveHost(host)
                        pendingAutomation?.let { actions -> repository.saveAutomation(saved.id, actions.map { it.copy(hostId = saved.id) }) }
                        saved
                    }
                }
            }

            // Handle password storage for SSH and Mosh
            if (state.protocol == "ssh" || state.protocol == "mosh") {
                if (state.password.isNotEmpty()) {
                    // Save or update the password
                    securePasswordStorage.savePassword(savedHost.id, state.password)
                } else if (!state.hasExistingPassword) {
                    // No password entered and no existing password - ensure it's cleared
                    securePasswordStorage.deletePassword(savedHost.id)
                }
                // If password is empty but hasExistingPassword is true, keep existing
            }
            return true
        } catch (e: Exception) {
            _uiState.update {
                it.copy(error = e.message ?: "Failed to save host")
            }
            return false
        } finally {
            _uiState.update { it.copy(isSaving = false) }
        }
    }
}
