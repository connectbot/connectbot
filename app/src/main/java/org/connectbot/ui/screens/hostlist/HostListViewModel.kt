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

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.connectbot.R
import org.connectbot.data.EntityIds
import org.connectbot.data.HostRepository
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.data.entity.Pubkey
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.service.DisconnectReason
import org.connectbot.service.ServiceError
import org.connectbot.service.SessionAttentionState
import org.connectbot.service.TerminalManager
import org.connectbot.sshlib.AlgorithmCategory
import org.connectbot.sshlib.SshCryptoPolicy
import org.connectbot.sshlib.SshException
import org.connectbot.util.CryptoProviderState
import org.connectbot.util.PreferenceConstants
import org.connectbot.util.readGlobalCryptoPolicy
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject

enum class ConnectionState {
    UNKNOWN,
    CONNECTED,
    DISCONNECTED,
    UNREAD_OUTPUT,
    ERROR,
}

data class HostListUiState(
    val hosts: List<Host> = emptyList(),
    val connectionStates: Map<UUID, ConnectionState> = emptyMap(),
    val disconnectReasons: Map<UUID, DisconnectReason> = emptyMap(),
    val sessionCounts: Map<UUID, Int> = emptyMap(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val sortedByColor: Boolean = false,
    val exportedJson: String? = null,
    val exportResult: ExportResult? = null,
    val importResult: ImportResult? = null,
    val startupKeyPrompt: Pubkey? = null,
    val startupKeyWrongPassword: Boolean = false,
)

data class ImportResult(
    val hostsImported: Int,
    val hostsSkipped: Int,
    val profilesImported: Int,
    val profilesSkipped: Int,
)

data class ExportResult(
    val hostCount: Int,
    val profileCount: Int,
)

@HiltViewModel
class HostListViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: HostRepository,
    private val dispatchers: CoroutineDispatchers,
    private val sharedPreferences: SharedPreferences,
) : ViewModel() {

    private val _cryptoPolicyNotice = MutableStateFlow<CryptoPolicyNotice?>(null)
    internal val cryptoPolicyNotice = _cryptoPolicyNotice.asStateFlow()

    internal suspend fun checkCryptoPolicyNotice() {
        try {
            CryptoProviderState.ensureLoaded(context, dispatchers)
            withContext(dispatchers.default) {
                updateCryptoPolicyNotice(SshCryptoPolicy.resolve().algorithms)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Could not check for SSH algorithm additions")
        }
    }

    internal suspend fun updateCryptoPolicyNotice(defaults: Map<AlgorithmCategory, List<String>>) {
        val current = defaultAlgorithmIds(defaults)
        val saved = sharedPreferences.getStringSet(CRYPTO_DEFAULTS_PREF, null)
        val seen = saved ?: current.intersect(originalDefaultAlgorithms)
        val added = current - seen
        val exclusions = if (added.isEmpty()) {
            emptyList()
        } else {
            val hosts = withContext(dispatchers.io) { repository.getHosts() }
            val global = sharedPreferences.readGlobalCryptoPolicy()
            buildList<CryptoPolicyExclusions> {
                fun checkCustom(host: Host?, config: HostCryptoConfig) {
                    if (config.preset != "CUSTOM") return
                    val custom = try {
                        config.resolve()
                    } catch (e: SshException) {
                        Timber.w(e, "Could not resolve saved Custom policy for upgrade notice")
                        return
                    }
                    val excluded = newlyExcludedAlgorithms(added, defaults, custom.algorithms)
                    if (excluded.isNotEmpty()) add(CryptoPolicyExclusions(host, excluded))
                }
                checkCustom(null, global)
                hosts.filter { !it.isTemporary && (it.protocol == "ssh" || it.protocol == "mosh") }
                    .forEach { checkCustom(it, it.crypto) }
            }
        }
        val notice = if (exclusions.isEmpty()) null else CryptoPolicyNotice(exclusions, seen + current)
        val acknowledged = if (notice == null) seen + current else seen
        if (acknowledged != saved) {
            sharedPreferences.edit {
                putStringSet(CRYPTO_DEFAULTS_PREF, acknowledged)
                // The old catalog included opt-in and unavailable algorithms.
                remove("acknowledgedSshAlgorithmCatalog")
            }
        }
        _cryptoPolicyNotice.value = notice
    }

    internal fun reviewCryptoPolicy() {
        _cryptoPolicyNotice.value = null
    }

    internal fun dismissCryptoPolicyNotice() {
        val notice = _cryptoPolicyNotice.value ?: return
        sharedPreferences.edit { putStringSet(CRYPTO_DEFAULTS_PREF, notice.defaultsToAcknowledge) }
        _cryptoPolicyNotice.value = null
    }

    private var terminalManager: TerminalManager? = null
    private val _uiState = MutableStateFlow(
        HostListUiState(
            isLoading = true,
            sortedByColor = sharedPreferences.getBoolean(PreferenceConstants.SORT_BY_COLOR, false),
        ),
    )
    val uiState: StateFlow<HostListUiState> = _uiState.asStateFlow()

    init {
        observeHosts()
    }

    fun setTerminalManager(manager: TerminalManager) {
        if (terminalManager != manager) {
            terminalManager = manager
            // Observe host status changes from Flow
            observeHostStatusChanges()
            // Collect service errors from TerminalManager
            collectServiceErrors()
            // Surface any encrypted keys that are waiting for a passphrase to be entered
            observePendingStartupKeyPrompts()
            // Update initial connection states
            updateConnectionStates(_uiState.value.hosts)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun observeHosts() {
        viewModelScope.launch {
            _uiState
                .map { it.sortedByColor }
                .distinctUntilChanged()
                .flatMapLatest { sortedByColor ->
                    if (sortedByColor) {
                        repository.observeHostsSortedByColor()
                    } else {
                        repository.observeHosts()
                    }
                }
                .collect { hosts ->
                    updateConnectionStates(hosts)
                    _uiState.update {
                        it.copy(hosts = hosts, isLoading = false, error = null)
                    }
                }
        }
    }

    private fun observeHostStatusChanges() {
        val manager = terminalManager ?: return
        viewModelScope.launch {
            manager.hostStatusChangedFlow.collect {
                // Update connection states when terminal manager notifies us of changes
                updateConnectionStates(_uiState.value.hosts)
            }
        }
    }

    private fun collectServiceErrors() {
        val manager = terminalManager ?: return
        viewModelScope.launch {
            manager.serviceErrors.collect { error ->
                val errorMessage = formatServiceError(error)
                _uiState.update { it.copy(error = errorMessage) }
            }
        }
    }

    private fun formatServiceError(error: ServiceError): String = when (error) {
        is ServiceError.KeyLoadFailed -> {
            context.getString(R.string.error_key_load_failed, error.keyName, error.reason)
        }

        is ServiceError.ConnectionFailed -> {
            context.getString(
                R.string.error_connection_failed,
                error.hostNickname,
                error.hostname,
                error.reason,
            )
        }

        is ServiceError.PortForwardLoadFailed -> {
            context.getString(
                R.string.error_port_forward_load_failed,
                error.hostNickname,
                error.reason,
            )
        }

        is ServiceError.HostSaveFailed -> {
            context.getString(R.string.error_host_save_failed, error.hostNickname, error.reason)
        }

        is ServiceError.ColorSchemeLoadFailed -> {
            context.getString(R.string.error_color_scheme_load_failed, error.reason)
        }
    }

    private fun updateConnectionStates(hosts: List<Host>) {
        val states = hosts.associate { host ->
            host.id to getConnectionState(host)
        }
        val reasons = hosts.mapNotNull { host ->
            val bridge = terminalManager?.bridgesFlow?.value?.find { it.host.id == host.id }
            val reason = if (bridge?.isInGracePeriod() == true) {
                DisconnectReason.NETWORK_LOST
            } else {
                terminalManager?.getSessionAttention(host.id)?.reason
            }
            reason?.let { host.id to it }
        }.toMap()
        val counts = hosts.associate { host ->
            host.id to (terminalManager?.getSessionCount(host.id) ?: 0)
        }
        _uiState.update { it.copy(connectionStates = states, sessionCounts = counts, disconnectReasons = reasons) }
    }

    private fun getConnectionState(host: Host): ConnectionState {
        val manager = terminalManager ?: return ConnectionState.UNKNOWN

        val bridge = manager.bridgesFlow.value.find { it.host.id == host.id }
        val attention = manager.getSessionAttention(host.id)
        if (manager.isHostConnected(host.id)) return ConnectionState.CONNECTED
        if (bridge != null) {
            if (bridge.isInGracePeriod()) return ConnectionState.DISCONNECTED
            if (!bridge.disconnected) return ConnectionState.CONNECTED
            return attention?.connectionState() ?: ConnectionState.DISCONNECTED
        }
        if (attention != null) return attention.connectionState()
        if (manager.disconnectedFlow.value.any { it.id == host.id }) {
            return ConnectionState.DISCONNECTED
        }
        return ConnectionState.UNKNOWN
    }

    fun toggleSortOrder() {
        val newSortedByColor = !_uiState.value.sortedByColor
        sharedPreferences.edit { putBoolean(PreferenceConstants.SORT_BY_COLOR, newSortedByColor) }
        _uiState.update { it.copy(sortedByColor = newSortedByColor) }
    }

    /**
     * Open a new session to a host.
     * This always creates a new session, even if sessions already exist.
     */
    fun connectToHost(host: Host) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // Build URI from host
                    val uri = android.net.Uri.Builder()
                        .scheme(host.protocol)
                        .encodedAuthority("${host.username}@${host.hostname}:${host.port}")
                        .build()
                    terminalManager?.openConnection(uri)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = e.message ?: "Failed to connect")
                }
            }
        }
    }

    /**
     * Get the session ID of the last-used session for a host.
     * Returns null if no sessions exist.
     */
    fun getLastUsedSessionId(hostId: Long): Long? {
        return terminalManager?.getLastUsedBridge(hostId)?.sessionId
    }

    /**
     * Check if a host has any connected sessions.
     */
    fun isHostConnected(hostId: Long): Boolean {
        return terminalManager?.isHostConnected(hostId) ?: false
    }

    /**
     * Get the number of sessions for a host.
     */
    fun getSessionCount(hostId: Long): Int {
        return terminalManager?.getSessionCount(hostId) ?: 0
    }

    fun deleteHost(host: Host) {
        viewModelScope.launch {
            try {
                terminalManager?.disconnectHost(host.id)
                repository.deleteHost(host)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = e.message ?: "Failed to delete host")
                }
            }
        }
    }

    fun duplicateHost(host: Host) {
        viewModelScope.launch {
            try {
                // Create new host with reset fields
                val newHost = host.copy(
                    id = UUID.randomUUID(),
                    nickname = context.getString(R.string.host_duplicate_nickname, host.nickname),
                    lastConnect = 0,
                    hostKeyAlgo = null,
                )
                repository.duplicateHostSettings(host.id, newHost)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = e.message ?: "Failed to duplicate host")
                }
            }
        }
    }

    fun forgetHostKeys(host: Host) {
        viewModelScope.launch {
            try {
                repository.deleteKnownHostsForHost(host.id)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = e.message ?: "Failed to forget host keys")
                }
            }
        }
    }

    fun disconnectAll() {
        terminalManager?.disconnectAll(excludeLocal = false)
    }

    fun disconnectHost(host: Host) {
        terminalManager?.disconnectHost(host.id)
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun exportHosts() {
        viewModelScope.launch {
            try {
                val (json, exportCounts) = withContext(dispatchers.io) {
                    repository.exportHostsToJson()
                }
                val exportResult = ExportResult(
                    hostCount = exportCounts.hostCount,
                    profileCount = exportCounts.profileCount,
                )
                _uiState.update { it.copy(exportedJson = json, exportResult = exportResult) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = e.message ?: "Failed to export hosts")
                }
            }
        }
    }

    fun clearExportedJson() {
        _uiState.update { it.copy(exportedJson = null, exportResult = null) }
    }

    fun importHosts(jsonString: String) {
        viewModelScope.launch {
            try {
                val importCounts = withContext(dispatchers.io) {
                    repository.importHostsFromJson(jsonString)
                }
                val importResult = ImportResult(
                    hostsImported = importCounts.hostsImported,
                    hostsSkipped = importCounts.hostsSkipped,
                    profilesImported = importCounts.profilesImported,
                    profilesSkipped = importCounts.profilesSkipped,
                )
                _uiState.update { it.copy(importResult = importResult) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = e.message ?: "Failed to import hosts")
                }
            }
        }
    }

    fun clearImportResult() {
        _uiState.update { it.copy(importResult = null) }
    }

    private fun observePendingStartupKeyPrompts() {
        val manager = terminalManager ?: return
        viewModelScope.launch {
            manager.pendingStartupKeyPrompts.collect { queue ->
                val head = queue.firstOrNull()
                _uiState.update { state ->
                    state.copy(
                        startupKeyPrompt = head,
                        // Reset wrong-password flag whenever the head of the queue changes
                        startupKeyWrongPassword = if (head?.id != state.startupKeyPrompt?.id) {
                            false
                        } else {
                            state.startupKeyWrongPassword
                        },
                    )
                }
            }
        }
    }

    fun submitStartupKeyPassword(password: String) {
        val manager = terminalManager ?: return
        val pubkey = _uiState.value.startupKeyPrompt ?: return
        viewModelScope.launch {
            val unlocked = withContext(dispatchers.default) {
                manager.unlockPendingStartupKey(pubkey, password)
            }
            if (!unlocked) {
                _uiState.update { it.copy(startupKeyWrongPassword = true) }
            }
        }
    }

    fun dismissStartupKeyPrompt() {
        val manager = terminalManager ?: return
        val pubkey = _uiState.value.startupKeyPrompt ?: return
        manager.dismissPendingStartupKey(pubkey)
    }
}

private const val CRYPTO_DEFAULTS_PREF = "acknowledgedSshDefaultAlgorithms"

internal fun SessionAttentionState.connectionState(): ConnectionState = when {
    reason == DisconnectReason.AUTH_FAIL -> ConnectionState.ERROR
    reason == null -> ConnectionState.UNKNOWN
    reason == DisconnectReason.USER_REQUESTED -> ConnectionState.DISCONNECTED
    unreadOutput -> ConnectionState.UNREAD_OUTPUT
    acknowledged -> ConnectionState.UNKNOWN
    else -> ConnectionState.DISCONNECTED
}
