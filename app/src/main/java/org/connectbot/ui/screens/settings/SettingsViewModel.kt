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

package org.connectbot.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.connectbot.BuildConfig
import org.connectbot.R
import org.connectbot.data.EntityIds
import org.connectbot.data.ProfileRepository
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.data.entity.Profile
import org.connectbot.data.keyboard.VolumeButton
import org.connectbot.data.keyboard.VolumeKeyAction
import org.connectbot.data.keyboard.volumeKeyAction
import org.connectbot.di.CoroutineDispatchers
import org.connectbot.service.ConnectionNotifier
import org.connectbot.sshlib.SshCryptoPolicy
import org.connectbot.terminal.ImeShortcutInputMode
import org.connectbot.util.CryptoProviderState
import org.connectbot.util.LanguageDownloadState
import org.connectbot.util.LanguagePackManager
import org.connectbot.util.LocalFontProvider
import org.connectbot.util.PreferenceConstants
import org.connectbot.util.TerminalFontProvider
import org.connectbot.util.ThemeMode
import org.connectbot.util.isNotificationPermissionGranted
import org.connectbot.util.readDefaultProfileId
import org.connectbot.util.readGlobalCryptoPolicy
import org.connectbot.util.titleRes
import org.connectbot.util.writeGlobalCryptoPolicy
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject

data class SettingsUiState(
    val globalCrypto: HostCryptoConfig = HostCryptoConfig(),
    val zmodem: Boolean = true,
    val authOnLaunch: Boolean = false,
    val canAuthenticate: Boolean = false,
    val memkeys: Boolean = true,
    val pivSessionIdleSeconds: String = PreferenceConstants.PIV_SESSION_IDLE_SECONDS_DEFAULT,
    val connectionAlerts: Boolean = true,
    val notificationsAvailable: Boolean = true,
    val wifilock: Boolean = true,
    val backupkeys: Boolean = false,
    val scrollback: String = "140",
    val rotation: String = "Default",
    val titlebarhide: Boolean = false,
    val fullscreen: Boolean = false,
    val showTerminalAccessibilityControls: Boolean = false,
    val pgupdngesture: Boolean = false,
    val swipeSessions: Boolean = false,
    val volumeUpAction: VolumeKeyAction = VolumeButton.UP.fontSizeAction,
    val volumeDownAction: VolumeKeyAction = VolumeButton.DOWN.fontSizeAction,
    val keepalive: Boolean = true,
    val alwaysvisible: Boolean = true,
    val imeTogglekey: Boolean = true,
    val imeShortcutInputMode: ImeShortcutInputMode = ImeShortcutInputMode.FORCE_ASCII,
    val shiftfkeys: Boolean = false,
    val ctrlfkeys: Boolean = false,
    val stickymodifiers: String = "no",
    val keymode: String = "none",
    val camera: String = "Ctrl+A then Space",
    val bumpyarrows: Boolean = true,
    val bell: Boolean = true,
    val bellVolume: Float = 0.5f,
    val bellVibrate: Boolean = true,
    val bellNotification: Boolean = true,
    val connectionLostNotification: Boolean = true,
    val fontFamily: String = "SYSTEM_DEFAULT",
    val customFonts: List<String> = emptyList(),
    val customTerminalTypes: List<String> = emptyList(),
    val localFonts: List<Pair<String, String>> = emptyList(),
    val fontValidationInProgress: Boolean = false,
    val fontValidationError: String? = null,
    val fontImportInProgress: Boolean = false,
    val fontImportError: String? = null,
    val fontDownloadInProgress: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: String = "",
    val languageDownloadStates: Map<String, LanguageDownloadState> = emptyMap(),
    val installedLanguages: Set<String> = emptySet(),
    val defaultProfileId: UUID = EntityIds.NONE,
    val availableProfiles: List<Profile> = emptyList(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: SharedPreferences,
    private val profileRepository: ProfileRepository,
    @ApplicationContext private val context: Context,
    private val dispatchers: CoroutineDispatchers,
    private val languagePackManager: LanguagePackManager,
) : ViewModel() {
    private val fontProvider = TerminalFontProvider(context, dispatchers.io)
    private val localFontProvider = LocalFontProvider(context)
    private val _uiState = MutableStateFlow(loadSettings())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _requestNotificationPermission = Channel<Unit>(Channel.CONFLATED)
    val requestNotificationPermission = _requestNotificationPermission.receiveAsFlow()

    private val _showPermissionDeniedDialog = Channel<Unit>(Channel.CONFLATED)
    val showPermissionDeniedDialog = _showPermissionDeniedDialog.receiveAsFlow()

    private val _openNotificationChannelSettings = Channel<Intent>(Channel.CONFLATED)
    val openNotificationChannelSettings = _openNotificationChannelSettings.receiveAsFlow()

    // Persist permission denial state in SharedPreferences
    private var wasPermissionDenied: Boolean
        get() = prefs.getBoolean(PreferenceConstants.NOTIFICATION_PERMISSION_DENIED, false)
        set(value) {
            prefs.edit { putBoolean(PreferenceConstants.NOTIFICATION_PERMISSION_DENIED, value) }
        }

    init {
        loadProfiles()
        refreshInstalledLanguages()
        refreshNotificationAvailability()
    }

    private fun loadProfiles() {
        viewModelScope.launch {
            val profiles = profileRepository.getAll()
            val defaultId = prefs.readDefaultProfileId()
            _uiState.update { it.copy(availableProfiles = profiles, defaultProfileId = defaultId) }
        }
    }

    private fun refreshInstalledLanguages() {
        viewModelScope.launch {
            val languages = withContext(dispatchers.io) {
                languagePackManager.getInstalledLanguages()
            }
            _uiState.update { it.copy(installedLanguages = it.installedLanguages + languages) }
        }
    }

    fun requestLanguage(languageTag: String) {
        val state = _uiState.value
        if (languageTag.isEmpty() || state.installedLanguages.contains(languageTag)) {
            updateLanguage(languageTag)
            return
        }
        if (state.languageDownloadStates[languageTag] is LanguageDownloadState.Downloading) return
        _uiState.update { it.copy(languageDownloadStates = it.languageDownloadStates + (languageTag to LanguageDownloadState.Downloading)) }
        languagePackManager.requestLanguagePack(languageTag) { success ->
            viewModelScope.launch {
                if (success) {
                    updateLanguage(languageTag)
                    _uiState.update {
                        it.copy(
                            languageDownloadStates = it.languageDownloadStates - languageTag,
                            installedLanguages = it.installedLanguages + languageTag,
                        )
                    }
                    refreshInstalledLanguages()
                } else {
                    _uiState.update { it.copy(languageDownloadStates = it.languageDownloadStates + (languageTag to LanguageDownloadState.Failed)) }
                }
            }
        }
    }

    private fun loadSettings(): SettingsUiState {
        val customFontsString = prefs.getString(PreferenceConstants.CUSTOM_FONTS, "") ?: ""
        val customFonts = if (customFontsString.isBlank()) {
            emptyList()
        } else {
            customFontsString.split(",").filter { it.isNotBlank() }
        }
        val customTerminalTypesString = prefs.getString("customTerminalTypes", "") ?: ""
        val customTerminalTypes = if (customTerminalTypesString.isBlank()) {
            emptyList()
        } else {
            customTerminalTypesString.split(",").filter { it.isNotBlank() }
        }
        val localFonts = localFontProvider.getImportedFonts()

        val appLocales = AppCompatDelegate.getApplicationLocales()
        val currentLanguage = if (appLocales.isEmpty) "" else appLocales.toLanguageTags()

        val canAuthenticate = BiometricManager.from(context)
            .canAuthenticate(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL) ==
            BiometricManager.BIOMETRIC_SUCCESS

        return SettingsUiState(
            globalCrypto = prefs.readGlobalCryptoPolicy(),
            zmodem = prefs.getBoolean(PreferenceConstants.ZMODEM, true),
            authOnLaunch = prefs.getBoolean(PreferenceConstants.AUTH_ON_LAUNCH, false),
            canAuthenticate = canAuthenticate,
            memkeys = prefs.getBoolean(PreferenceConstants.MEMKEYS, true),
            pivSessionIdleSeconds = prefs.getString(PreferenceConstants.PIV_SESSION_IDLE_SECONDS, null)
                ?: PreferenceConstants.PIV_SESSION_IDLE_SECONDS_DEFAULT,
            connectionAlerts = prefs.getBoolean(PreferenceConstants.CONNECTION_ALERTS, true),
            wifilock = prefs.getBoolean(PreferenceConstants.WIFI_LOCK, true),
            backupkeys = prefs.getBoolean(PreferenceConstants.BACKUP_KEYS, false),
            scrollback = prefs.getString(PreferenceConstants.SCROLLBACK, "140") ?: "140",
            rotation = prefs.getString(PreferenceConstants.ROTATION, "Default") ?: "Default",
            titlebarhide = prefs.getBoolean(PreferenceConstants.TITLEBARHIDE, false),
            fullscreen = prefs.getBoolean(PreferenceConstants.FULLSCREEN, false),
            showTerminalAccessibilityControls = prefs.getBoolean(PreferenceConstants.SHOW_TERMINAL_ACCESSIBILITY_CONTROLS, false),
            pgupdngesture = prefs.getBoolean(PreferenceConstants.PG_UPDN_GESTURE, false),
            swipeSessions = prefs.getBoolean(PreferenceConstants.SWIPE_SESSIONS, false),
            volumeUpAction = prefs.volumeKeyAction(VolumeButton.UP),
            volumeDownAction = prefs.volumeKeyAction(VolumeButton.DOWN),
            keepalive = prefs.getBoolean(PreferenceConstants.KEEP_ALIVE, true),
            alwaysvisible = prefs.getBoolean(PreferenceConstants.KEY_ALWAYS_VISIBLE, true),
            imeTogglekey = prefs.getBoolean(PreferenceConstants.IME_TOGGLE_KEY, true),
            imeShortcutInputMode = prefs.getImeShortcutInputMode(),
            shiftfkeys = prefs.getBoolean(PreferenceConstants.SHIFT_FKEYS, false),
            ctrlfkeys = prefs.getBoolean(PreferenceConstants.CTRL_FKEYS, false),
            stickymodifiers = prefs.getString(PreferenceConstants.STICKY_MODIFIERS, "no") ?: "no",
            keymode = prefs.getString(PreferenceConstants.KEYMODE, "none") ?: "none",
            camera = prefs.getString(PreferenceConstants.CAMERA, "Ctrl+A then Space") ?: "Ctrl+A then Space",
            bumpyarrows = prefs.getBoolean(PreferenceConstants.BUMPY_ARROWS, true),
            bell = prefs.getBoolean(PreferenceConstants.BELL, true),
            bellVolume = prefs.getFloat(PreferenceConstants.BELL_VOLUME, 0.5f),
            bellVibrate = prefs.getBoolean(PreferenceConstants.BELL_VIBRATE, true),
            bellNotification = prefs.getBoolean(PreferenceConstants.BELL_NOTIFICATION, true),
            connectionLostNotification = prefs.getBoolean(PreferenceConstants.CONNECTION_LOST_NOTIFICATION, true),
            fontFamily = prefs.getString(PreferenceConstants.FONT_FAMILY, "SYSTEM_DEFAULT") ?: "SYSTEM_DEFAULT",
            customFonts = customFonts,
            customTerminalTypes = customTerminalTypes,
            localFonts = localFonts,
            themeMode = ThemeMode.fromString(prefs.getString(PreferenceConstants.THEME_MODE, null)),
            language = currentLanguage,
        )
    }

    internal suspend fun loadCryptoOptions() = withContext(dispatchers.default) {
        CryptoProviderState.ensureLoaded(context, dispatchers)
        SshCryptoPolicy.catalog() to SshCryptoPolicy.resolve()
    }

    internal suspend fun resolveCrypto(policy: HostCryptoConfig) = withContext(dispatchers.default) {
        CryptoProviderState.ensureLoaded(context, dispatchers)
        policy.resolve()
    }

    internal suspend fun saveGlobalCrypto(policy: HostCryptoConfig): String? {
        val resolved = resolveCrypto(policy)
        val empty = resolved.algorithms.entries.firstOrNull { it.value.isEmpty() }
        if (empty != null) return context.getString(R.string.crypto_no_algorithms, context.getString(empty.key.titleRes()))
        prefs.writeGlobalCryptoPolicy(policy)
        _uiState.update { it.copy(globalCrypto = policy) }
        return null
    }

    fun updateAuthOnLaunch(value: Boolean) {
        if (value) {
            val canAuth = BiometricManager.from(context)
                .canAuthenticate(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                Timber.d("Cannot enable auth on launch: canAuthenticate=$canAuth")
                return
            }
        }
        updateBooleanPref(PreferenceConstants.AUTH_ON_LAUNCH, value) { copy(authOnLaunch = value) }
    }

    fun updateMemkeys(value: Boolean) {
        updateBooleanPref("memkeys", value) { copy(memkeys = value) }
    }

    fun updatePivSessionIdle(seconds: String) {
        updateStringPref(PreferenceConstants.PIV_SESSION_IDLE_SECONDS, seconds) { copy(pivSessionIdleSeconds = seconds) }
    }

    fun updateConnectionAlerts(value: Boolean) {
        val wasEnabled = _uiState.value.connectionAlerts
        updateBooleanPref(PreferenceConstants.CONNECTION_ALERTS, value) { copy(connectionAlerts = value) }
        if (!wasEnabled && value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            viewModelScope.launch {
                val granted = withContext(dispatchers.io) { isNotificationPermissionGranted(context) }
                if (!granted) {
                    if (wasPermissionDenied) {
                        _showPermissionDeniedDialog.send(Unit)
                    } else {
                        prefs.edit { putBoolean(PreferenceConstants.NOTIFICATION_PERMISSION_REQUESTED, true) }
                        _requestNotificationPermission.send(Unit)
                    }
                }
            }
        }
    }

    /** Permission affects notification visibility, never the user's alert preference. */
    fun onNotificationPermissionResult(isGranted: Boolean) {
        prefs.edit { putBoolean(PreferenceConstants.NOTIFICATION_PERMISSION_REQUESTED, true) }
        wasPermissionDenied = !isGranted
        refreshNotificationAvailability()
    }

    fun onNotificationPermissionChanged(isGranted: Boolean) {
        // Observing permission on resume is not a permission request or an alert opt-in.
        refreshNotificationAvailability(isGranted)
    }

    private fun refreshNotificationAvailability(isGranted: Boolean? = null) {
        viewModelScope.launch {
            val available = withContext(dispatchers.io) {
                (isGranted ?: isNotificationPermissionGranted(context)) &&
                    NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
            _uiState.update { it.copy(notificationsAvailable = available) }
        }
    }

    fun updateWifilock(value: Boolean) {
        updateBooleanPref(PreferenceConstants.WIFI_LOCK, value) { copy(wifilock = value) }
    }

    fun updateBackupkeys(value: Boolean) {
        updateBooleanPref(PreferenceConstants.BACKUP_KEYS, value) { copy(backupkeys = value) }
    }

    fun updateFullscreen(value: Boolean) {
        updateBooleanPref(PreferenceConstants.FULLSCREEN, value) { copy(fullscreen = value) }
    }

    fun updateZmodem(value: Boolean) {
        updateBooleanPref(PreferenceConstants.ZMODEM, value) { copy(zmodem = value) }
    }

    fun updateKeepAlive(value: Boolean) {
        updateBooleanPref(PreferenceConstants.KEEP_ALIVE, value) { copy(keepalive = value) }
    }

    fun updateBell(value: Boolean) {
        updateBooleanPref(PreferenceConstants.BELL, value) { copy(bell = value) }
    }

    fun updateBellVibrate(value: Boolean) {
        updateBooleanPref(PreferenceConstants.BELL_VIBRATE, value) { copy(bellVibrate = value) }
    }

    fun updateBellNotification(value: Boolean) {
        updateBooleanPref(PreferenceConstants.BELL_NOTIFICATION, value) { copy(bellNotification = value) }
    }

    fun openNotificationSettings() {
        viewModelScope.launch {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                withContext(dispatchers.io) { ConnectionNotifier.createNotificationChannels(context) }
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            }
            _openNotificationChannelSettings.send(intent)
        }
    }

    fun updateConnectionLostNotification(value: Boolean) {
        updateBooleanPref(PreferenceConstants.CONNECTION_LOST_NOTIFICATION, value) { copy(connectionLostNotification = value) }
    }

    fun updateTitleBarHide(value: Boolean) {
        updateBooleanPref(PreferenceConstants.TITLEBARHIDE, value) { copy(titlebarhide = value) }
    }

    fun updateTerminalAccessibilityControls(value: Boolean) {
        updateBooleanPref(PreferenceConstants.SHOW_TERMINAL_ACCESSIBILITY_CONTROLS, value) { copy(showTerminalAccessibilityControls = value) }
    }

    fun updatePgUpDnGesture(value: Boolean) {
        updateBooleanPref(PreferenceConstants.PG_UPDN_GESTURE, value) { copy(pgupdngesture = value) }
    }

    fun updateSwipeSessions(value: Boolean) {
        updateBooleanPref(PreferenceConstants.SWIPE_SESSIONS, value) { copy(swipeSessions = value) }
    }

    fun updateVolumeKeyAction(button: VolumeButton, action: VolumeKeyAction) {
        updateStringPref(button.preferenceKey, action.encode()) {
            when (button) {
                VolumeButton.UP -> copy(volumeUpAction = action)
                VolumeButton.DOWN -> copy(volumeDownAction = action)
            }
        }
    }

    fun updateAlwaysVisible(value: Boolean) {
        updateBooleanPref(PreferenceConstants.KEY_ALWAYS_VISIBLE, value) { copy(alwaysvisible = value) }
    }

    fun updateImeToggleKey(value: Boolean) {
        updateBooleanPref(PreferenceConstants.IME_TOGGLE_KEY, value) { copy(imeTogglekey = value) }
    }

    fun updateImeShortcutInputMode(value: ImeShortcutInputMode) {
        updateStringPref(PreferenceConstants.IME_SHORTCUT_INPUT_MODE, value.name) {
            copy(imeShortcutInputMode = value)
        }
    }

    fun updateShiftFkeys(value: Boolean) {
        updateBooleanPref(PreferenceConstants.SHIFT_FKEYS, value) { copy(shiftfkeys = value) }
    }

    fun updateCtrlFkeys(value: Boolean) {
        updateBooleanPref(PreferenceConstants.CTRL_FKEYS, value) { copy(ctrlfkeys = value) }
    }

    fun updateBumpyArrows(value: Boolean) {
        updateBooleanPref(PreferenceConstants.BUMPY_ARROWS, value) { copy(bumpyarrows = value) }
    }

    fun updateScrollback(value: String) {
        updateStringPref(PreferenceConstants.SCROLLBACK, value) { copy(scrollback = value) }
    }

    fun updateStickyModifiers(value: String) {
        updateStringPref(PreferenceConstants.STICKY_MODIFIERS, value) { copy(stickymodifiers = value) }
    }

    fun updateKeyMode(value: String) {
        updateStringPref(PreferenceConstants.KEYMODE, value) { copy(keymode = value) }
    }

    fun updateCamera(value: String) {
        updateStringPref(PreferenceConstants.CAMERA, value) { copy(camera = value) }
    }

    fun updateRotation(value: String) {
        updateStringPref(PreferenceConstants.ROTATION, value) { copy(rotation = value) }
    }

    fun updateThemeMode(mode: ThemeMode) {
        updateStringPref(PreferenceConstants.THEME_MODE, mode.name) { copy(themeMode = mode) }
    }

    fun updateLanguage(languageTag: String) {
        val localeList = if (languageTag.isEmpty()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageTag)
        }
        AppCompatDelegate.setApplicationLocales(localeList)
        _uiState.update { it.copy(language = languageTag) }
    }

    fun updateBellVolume(value: Float) {
        updateFloatPref(PreferenceConstants.BELL_VOLUME, value) { copy(bellVolume = value) }
    }

    fun updateFontFamily(value: String) {
        updateStringPref(PreferenceConstants.FONT_FAMILY, value) { copy(fontFamily = value) }
        // Preload the font so it's cached when the Terminal opens
        preloadFont(value)
    }

    fun updateDefaultProfile(profileId: UUID) {
        viewModelScope.launch {
            prefs.edit { putString("defaultProfileId", profileId.toString()) }
            _uiState.update { it.copy(defaultProfileId = profileId) }
        }
    }

    fun addCustomTerminalType(terminalType: String) {
        if (terminalType.isBlank()) return
        val currentTypes = _uiState.value.customTerminalTypes
        if (currentTypes.contains(terminalType)) return

        viewModelScope.launch {
            val updatedTypes = currentTypes + terminalType
            val typesString = updatedTypes.joinToString(",")
            prefs.edit { putString("customTerminalTypes", typesString) }
            _uiState.update { it.copy(customTerminalTypes = updatedTypes) }
        }
    }

    fun removeCustomTerminalType(terminalType: String) {
        viewModelScope.launch {
            val currentTypes = _uiState.value.customTerminalTypes.toMutableList()
            if (currentTypes.remove(terminalType)) {
                val typesString = currentTypes.joinToString(",")
                prefs.edit { putString("customTerminalTypes", typesString) }
                _uiState.update { it.copy(customTerminalTypes = currentTypes) }
            }
        }
    }

    private fun preloadFont(storedValue: String) {
        if (LocalFontProvider.isLocalFont(storedValue)) return
        val googleFontName = org.connectbot.util.TerminalFont.getGoogleFontName(storedValue)
        if (googleFontName.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(fontDownloadInProgress = true) }
            fontProvider.loadFontByNameSuspend(googleFontName)
            _uiState.update { it.copy(fontDownloadInProgress = false) }
        }
    }

    fun addCustomFont(fontName: String) {
        if (fontName.isBlank()) return
        val currentFonts = _uiState.value.customFonts
        if (currentFonts.contains(fontName)) {
            _uiState.update { it.copy(fontValidationError = "Font already added") }
            return
        }

        // Validate font by attempting to load it
        _uiState.update { it.copy(fontValidationInProgress = true, fontValidationError = null) }

        fontProvider.loadFontByName(fontName) { typeface ->
            viewModelScope.launch {
                if (typeface != Typeface.MONOSPACE) {
                    // Font loaded successfully, add it to the list
                    val updatedFonts = currentFonts + fontName
                    val fontsString = updatedFonts.joinToString(",")
                    prefs.edit { putString("customFonts", fontsString) }
                    _uiState.update {
                        it.copy(
                            customFonts = updatedFonts,
                            fontValidationInProgress = false,
                            fontValidationError = null,
                        )
                    }
                } else {
                    // Font failed to load
                    _uiState.update {
                        it.copy(
                            fontValidationInProgress = false,
                            fontValidationError = "Font not found in Google Fonts",
                        )
                    }
                }
            }
        }
    }

    fun clearFontValidationError() {
        _uiState.update { it.copy(fontValidationError = null) }
    }

    fun removeCustomFont(fontName: String) {
        viewModelScope.launch {
            val currentFonts = _uiState.value.customFonts.toMutableList()
            if (currentFonts.remove(fontName)) {
                val fontsString = currentFonts.joinToString(",")
                prefs.edit { putString("customFonts", fontsString) }
                _uiState.update { it.copy(customFonts = currentFonts) }

                // If the removed font was the selected font, reset to system default
                if (_uiState.value.fontFamily == "custom:$fontName") {
                    updateFontFamily("SYSTEM_DEFAULT")
                }
            }
        }
    }

    internal suspend fun suggestLocalFontName(uri: Uri): String = withContext(dispatchers.io) {
        val fileName = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) cursor.getString(nameIndex) else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            Timber.d(e, "Could not read local font filename")
            null
        }.orEmpty().trim()

        when (fileName.substringAfterLast('.', "").lowercase()) {
            "ttf", "otf", "ttc" -> fileName.substringBeforeLast('.').trimEnd()
            else -> fileName
        }
    }

    fun importLocalFont(uri: Uri, displayName: String) {
        if (displayName.isBlank()) return

        _uiState.update { it.copy(fontImportInProgress = true, fontImportError = null) }

        viewModelScope.launch {
            val fileName = withContext(dispatchers.io) {
                localFontProvider.importFont(uri, displayName)
            }

            if (fileName != null) {
                val updatedLocalFonts = localFontProvider.getImportedFonts()
                _uiState.update {
                    it.copy(
                        localFonts = updatedLocalFonts,
                        fontImportInProgress = false,
                        fontImportError = null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        fontImportInProgress = false,
                        fontImportError = "Failed to import font",
                    )
                }
            }
        }
    }

    fun deleteLocalFont(fileName: String) {
        viewModelScope.launch {
            val deleted = withContext(dispatchers.io) {
                localFontProvider.deleteFont(fileName)
            }

            if (deleted) {
                val updatedLocalFonts = localFontProvider.getImportedFonts()
                _uiState.update { it.copy(localFonts = updatedLocalFonts) }

                // If the removed font was the selected font, reset to system default
                if (_uiState.value.fontFamily == "${LocalFontProvider.LOCAL_PREFIX}$fileName") {
                    updateFontFamily("SYSTEM_DEFAULT")
                }
            }
        }
    }

    fun clearFontImportError() {
        _uiState.update { it.copy(fontImportError = null) }
    }

    private fun updateBooleanPref(key: String, value: Boolean, updateState: SettingsUiState.() -> SettingsUiState) {
        viewModelScope.launch {
            prefs.edit { putBoolean(key, value) }
            _uiState.update { it.updateState() }
        }
    }

    private fun updateStringPref(key: String, value: String, updateState: SettingsUiState.() -> SettingsUiState) {
        viewModelScope.launch {
            prefs.edit { putString(key, value) }
            _uiState.update { it.updateState() }
        }
    }

    private fun updateFloatPref(key: String, value: Float, updateState: SettingsUiState.() -> SettingsUiState) {
        viewModelScope.launch {
            prefs.edit { putFloat(key, value) }
            _uiState.update { it.updateState() }
        }
    }
}

private fun SharedPreferences.getImeShortcutInputMode(): ImeShortcutInputMode {
    val storedMode = getString(
        PreferenceConstants.IME_SHORTCUT_INPUT_MODE,
        ImeShortcutInputMode.FORCE_ASCII.name,
    )
    return ImeShortcutInputMode.entries.firstOrNull { it.name == storedMode }
        ?: ImeShortcutInputMode.FORCE_ASCII
}
