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

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.connectbot.BuildConfig
import org.connectbot.R
import org.connectbot.data.EntityIds
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.data.keyboard.VolumeButton
import org.connectbot.data.keyboard.VolumeKeyAction
import org.connectbot.sshlib.AlgorithmCategory
import org.connectbot.sshlib.SshAlgorithm
import org.connectbot.sshlib.SshCryptoPolicy
import org.connectbot.terminal.ImeShortcutInputMode
import org.connectbot.ui.ObservePermissionOnResume
import org.connectbot.ui.PreviewScreen
import org.connectbot.ui.components.FontDownloadProgressDialog
import org.connectbot.ui.components.TextInputAlertDialog
import org.connectbot.ui.screens.hosteditor.CryptoPolicyEditor
import org.connectbot.ui.screens.hosteditor.policyLabel
import org.connectbot.ui.theme.ConnectBotTheme
import org.connectbot.util.LanguageDownloadState
import org.connectbot.util.PreferenceConstants
import org.connectbot.util.ThemeMode
import org.connectbot.util.isNotificationPermissionGranted
import org.xmlpull.v1.XmlPullParser
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    highlightItem: String? = null,
    onNavigateToKeyboard: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    var showCryptoEditor by rememberSaveable { mutableStateOf(highlightItem == "crypto_policy") }
    if (showCryptoEditor) {
        GlobalCryptoEditorDialog(
            initial = uiState.globalCrypto,
            loadOptions = viewModel::loadCryptoOptions,
            resolvePolicy = viewModel::resolveCrypto,
            savePolicy = viewModel::saveGlobalCrypto,
            onDismiss = { showCryptoEditor = false },
        )
    }
    val context = LocalContext.current

    // Permission launcher for notification permission
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Check the actual permission status instead of relying on the launcher result.
        // If user went to settings and granted permission, the result will be false but
        // the actual permission may be granted.
        val actuallyGranted = isNotificationPermissionGranted(context)
        viewModel.onNotificationPermissionResult(actuallyGranted)
    }

    // Listen for permission request events
    LaunchedEffect(Unit) {
        viewModel.requestNotificationPermission.collect {
            if (isNotificationPermissionGranted(context)) {
                // Permission already granted
                viewModel.onNotificationPermissionResult(true)
            } else {
                // Request permission
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    // No permission needed on older versions
                    viewModel.onNotificationPermissionResult(true)
                }
            }
        }
    }

    // State for showing permission denied dialog
    var showPermissionDeniedDialog by remember { mutableStateOf(false) }

    // Listen for permission denied dialog events
    LaunchedEffect(Unit) {
        viewModel.showPermissionDeniedDialog.collect {
            showPermissionDeniedDialog = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.openNotificationChannelSettings.collect { intent ->
            context.startActivity(intent)
        }
    }

    // Re-check permission status when screen resumes (e.g., user grants/revokes in Settings)
    ObservePermissionOnResume { isGranted ->
        viewModel.onNotificationPermissionChanged(isGranted)
    }

    // Show permission denied dialog if needed
    if (showPermissionDeniedDialog) {
        NotificationPermissionDeniedDialog(
            onDismiss = {
                showPermissionDeniedDialog = false
            },
            onOpenSettings = {
                showPermissionDeniedDialog = false
                // Open app settings so user can grant notification permission
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            },
        )
    }

    SettingsScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        highlightItem = highlightItem,
        onNavigateToKeyboard = onNavigateToKeyboard,
        onAuthOnLaunchChange = viewModel::updateAuthOnLaunch,
        onMemkeysChange = viewModel::updateMemkeys,
        onPivSessionIdleChange = viewModel::updatePivSessionIdle,
        onEditGlobalCrypto = { showCryptoEditor = true },
        onConnectionAlertsChange = viewModel::updateConnectionAlerts,
        onWifilockChange = viewModel::updateWifilock,
        onBackupkeysChange = viewModel::updateBackupkeys,
        onScrollbackChange = viewModel::updateScrollback,
        onAddCustomTerminalType = viewModel::addCustomTerminalType,
        onRemoveCustomTerminalType = viewModel::removeCustomTerminalType,
        onAddCustomFont = viewModel::addCustomFont,
        onRemoveCustomFont = viewModel::removeCustomFont,
        onClearFontError = viewModel::clearFontValidationError,
        onImportLocalFont = viewModel::importLocalFont,
        suggestLocalFontName = viewModel::suggestLocalFontName,
        onDeleteLocalFont = viewModel::deleteLocalFont,
        onClearImportError = viewModel::clearFontImportError,
        onDefaultProfileChange = viewModel::updateDefaultProfile,
        onLanguageChange = viewModel::requestLanguage,
        onThemeModeChange = viewModel::updateThemeMode,
        onRotationChange = viewModel::updateRotation,
        onFullscreenChange = viewModel::updateFullscreen,
        onTitleBarHideChange = viewModel::updateTitleBarHide,
        onTerminalAccessibilityControlsChange = viewModel::updateTerminalAccessibilityControls,
        onPgUpDnGestureChange = viewModel::updatePgUpDnGesture,
        onSwipeSessionsChange = viewModel::updateSwipeSessions,
        onVolumeKeyActionChange = viewModel::updateVolumeKeyAction,
        onKeepAliveChange = viewModel::updateKeepAlive,
        onZmodemChange = viewModel::updateZmodem,
        onAlwaysVisibleChange = viewModel::updateAlwaysVisible,
        onImeToggleKeyChange = viewModel::updateImeToggleKey,
        onImeShortcutInputModeChange = viewModel::updateImeShortcutInputMode,
        onShiftFkeysChange = viewModel::updateShiftFkeys,
        onCtrlFkeysChange = viewModel::updateCtrlFkeys,
        onStickyModifiersChange = viewModel::updateStickyModifiers,
        onKeyModeChange = viewModel::updateKeyMode,
        onCameraChange = viewModel::updateCamera,
        onBumpyArrowsChange = viewModel::updateBumpyArrows,
        onBellChange = viewModel::updateBell,
        onBellVolumeChange = viewModel::updateBellVolume,
        onBellVibrateChange = viewModel::updateBellVibrate,
        onBellNotificationChange = viewModel::updateBellNotification,
        onConnectionLostNotificationChange = viewModel::updateConnectionLostNotification,
        onNotificationSettingsClick = viewModel::openNotificationSettings,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenContent(
    uiState: SettingsUiState,
    onNavigateBack: () -> Unit,
    onAuthOnLaunchChange: (Boolean) -> Unit,
    onMemkeysChange: (Boolean) -> Unit,
    onConnectionAlertsChange: (Boolean) -> Unit,
    onWifilockChange: (Boolean) -> Unit,
    onBackupkeysChange: (Boolean) -> Unit,
    onScrollbackChange: (String) -> Unit,
    onAddCustomTerminalType: (String) -> Unit,
    onRemoveCustomTerminalType: (String) -> Unit,
    onAddCustomFont: (String) -> Unit,
    onRemoveCustomFont: (String) -> Unit,
    onClearFontError: () -> Unit,
    onImportLocalFont: (Uri, String) -> Unit,
    suggestLocalFontName: suspend (Uri) -> String,
    onDeleteLocalFont: (String) -> Unit,
    onClearImportError: () -> Unit,
    onDefaultProfileChange: (UUID) -> Unit,
    onLanguageChange: (String) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onRotationChange: (String) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onTitleBarHideChange: (Boolean) -> Unit,
    onTerminalAccessibilityControlsChange: (Boolean) -> Unit,
    onPgUpDnGestureChange: (Boolean) -> Unit,
    onSwipeSessionsChange: (Boolean) -> Unit,
    onVolumeKeyActionChange: (VolumeButton, VolumeKeyAction) -> Unit,
    onKeepAliveChange: (Boolean) -> Unit,
    onAlwaysVisibleChange: (Boolean) -> Unit,
    onImeToggleKeyChange: (Boolean) -> Unit,
    onImeShortcutInputModeChange: (ImeShortcutInputMode) -> Unit,
    onShiftFkeysChange: (Boolean) -> Unit,
    onCtrlFkeysChange: (Boolean) -> Unit,
    onStickyModifiersChange: (String) -> Unit,
    onKeyModeChange: (String) -> Unit,
    onCameraChange: (String) -> Unit,
    onBumpyArrowsChange: (Boolean) -> Unit,
    onBellChange: (Boolean) -> Unit,
    onBellVolumeChange: (Float) -> Unit,
    onBellVibrateChange: (Boolean) -> Unit,
    onBellNotificationChange: (Boolean) -> Unit,
    onConnectionLostNotificationChange: (Boolean) -> Unit,
    onNotificationSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlightItem: String? = null,
    onZmodemChange: (Boolean) -> Unit = {},
    onNavigateToKeyboard: () -> Unit = {},
    onPivSessionIdleChange: (String) -> Unit = {},
    onEditGlobalCrypto: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_settings)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.button_navigate_up))
                    }
                },
            )
        },
        modifier = modifier,
    ) { padding ->
        val listState = rememberLazyListState()
        var highlightConnectionAlerts by remember { mutableStateOf(false) }
        val connectionAlertsHighlightColor by animateColorAsState(
            targetValue = if (highlightConnectionAlerts) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                Color.Transparent
            },
            animationSpec = tween(durationMillis = 500),
            label = "connectionAlertsHighlight",
        )

        LaunchedEffect(highlightItem) {
            if (highlightItem == "conn_persist" || highlightItem == "connection_alerts") {
                // Security header, optional unlock row, key cache, PIV timeout, then SSH policy.
                val connectionAlertsIndex = if (uiState.canAuthenticate) 5 else 4
                listState.animateScrollToItem(connectionAlertsIndex)
                delay(300)
                highlightConnectionAlerts = true
                delay(1500)
                highlightConnectionAlerts = false
            }
        }

        LazyColumn(state = listState, modifier = Modifier.padding(padding)) {
            item {
                PreferenceCategory(title = stringResource(R.string.pref_security_category))
            }

            if (uiState.canAuthenticate) {
                item {
                    SwitchPreference(
                        title = stringResource(R.string.pref_auth_on_launch_title),
                        summary = stringResource(R.string.pref_auth_on_launch_summary),
                        checked = uiState.authOnLaunch,
                        onCheckedChange = onAuthOnLaunchChange,
                    )
                }
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_memkeys_title),
                    summary = stringResource(R.string.pref_memkeys_summary),
                    checked = uiState.memkeys,
                    onCheckedChange = onMemkeysChange,
                )
            }

            item {
                val pivIdleEntries = listOf(
                    stringResource(R.string.pref_piv_session_idle_never) to "0",
                    stringResource(R.string.pref_piv_session_idle_1_minute) to "60",
                    stringResource(R.string.pref_piv_session_idle_5_minutes) to "300",
                    stringResource(R.string.pref_piv_session_idle_15_minutes) to "900",
                    stringResource(R.string.pref_piv_session_idle_1_hour) to "3600",
                )
                ListPreference(
                    title = stringResource(R.string.pref_piv_session_idle_title),
                    summary = pivIdleEntries.firstOrNull { it.second == uiState.pivSessionIdleSeconds }?.first
                        ?: stringResource(R.string.pref_piv_session_idle_5_minutes),
                    value = uiState.pivSessionIdleSeconds,
                    entries = pivIdleEntries,
                    onValueChange = onPivSessionIdleChange,
                )
            }

            item {
                ListItem(
                    modifier = Modifier.clickable(onClick = onEditGlobalCrypto),
                    supportingContent = { Text(policyLabel(uiState.globalCrypto.preset)) },
                ) { Text(stringResource(R.string.pref_ssh_crypto_policy_title)) }
                HorizontalDivider()
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_connection_alerts_title),
                    summary = stringResource(
                        if (uiState.connectionAlerts) R.string.pref_connection_alerts_summary else R.string.pref_connection_alerts_disabled_summary,
                    ),
                    checked = uiState.connectionAlerts,
                    onCheckedChange = onConnectionAlertsChange,
                    highlightColor = connectionAlertsHighlightColor,
                )
            }

            item {
                ListItem {
                    Text(stringResource(R.string.pref_service_notification_visibility))
                }
            }
            if (!uiState.notificationsAvailable) {
                item {
                    ListItem(
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = onNotificationSettingsClick),
                    ) {
                        Text(stringResource(R.string.pref_notifications_blocked))
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                item {
                    NotificationChannelsPreference(onClick = onNotificationSettingsClick)
                }
            } else if (uiState.connectionAlerts) {
                item {
                    SwitchPreference(
                        title = stringResource(R.string.pref_bell_notification_title),
                        summary = stringResource(R.string.pref_bell_notification_summary),
                        checked = uiState.bellNotification,
                        onCheckedChange = onBellNotificationChange,
                    )
                }
                item {
                    SwitchPreference(
                        title = stringResource(R.string.pref_connection_lost_notification_title),
                        summary = stringResource(R.string.pref_connection_lost_notification_summary),
                        checked = uiState.connectionLostNotification,
                        onCheckedChange = onConnectionLostNotificationChange,
                    )
                }
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_wifilock_title),
                    summary = stringResource(R.string.pref_wifilock_summary),
                    checked = uiState.wifilock,
                    onCheckedChange = onWifilockChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_backupkeys_title),
                    summary = stringResource(R.string.pref_backupkeys_summary),
                    checked = uiState.backupkeys,
                    onCheckedChange = onBackupkeysChange,
                )
            }

            item {
                PreferenceCategory(title = stringResource(R.string.pref_emulation_category))
            }

            item {
                TextPreference(
                    title = stringResource(R.string.pref_scrollback_title),
                    summary = stringResource(R.string.pref_scrollback_summary),
                    value = uiState.scrollback,
                    onValueChange = onScrollbackChange,
                )
            }

            item {
                AddCustomTerminalTypePreference(
                    customTerminalTypes = uiState.customTerminalTypes,
                    onAddTerminalType = onAddCustomTerminalType,
                    onRemoveTerminalType = onRemoveCustomTerminalType,
                )
            }

            item {
                PreferenceCategory(title = stringResource(R.string.pref_fonts_category))
            }

            item {
                ListItem { Text(stringResource(R.string.pref_fonts_profile_guidance)) }
            }

            // Only show downloadable fonts UI if Google Play Services is available
            if (BuildConfig.HAS_DOWNLOADABLE_FONTS) {
                item {
                    AddCustomFontPreference(
                        customFonts = uiState.customFonts,
                        validationInProgress = uiState.fontValidationInProgress,
                        validationError = uiState.fontValidationError,
                        onAddFont = onAddCustomFont,
                        onRemoveFont = onRemoveCustomFont,
                        onClearError = onClearFontError,
                    )
                }
            }

            item {
                LocalFontPreference(
                    localFonts = uiState.localFonts,
                    importInProgress = uiState.fontImportInProgress,
                    importError = uiState.fontImportError,
                    onImportFont = onImportLocalFont,
                    suggestLocalFontName = suggestLocalFontName,
                    onDeleteFont = onDeleteLocalFont,
                    onClearError = onClearImportError,
                )
            }

            item {
                PreferenceCategory(title = stringResource(R.string.pref_profiles_category))
            }

            item {
                val selectedProfile = if (uiState.defaultProfileId == EntityIds.NONE) {
                    null
                } else {
                    uiState.availableProfiles.find { it.id == uiState.defaultProfileId }
                }
                val noneLabel = stringResource(R.string.pref_default_profile_none)
                val profileEntries = listOf(noneLabel to EntityIds.NONE.toString()) +
                    uiState.availableProfiles.map { it.name to it.id.toString() }
                ListPreference(
                    title = stringResource(R.string.pref_default_profile_title),
                    summary = selectedProfile?.name ?: noneLabel,
                    value = uiState.defaultProfileId.toString(),
                    entries = profileEntries,
                    onValueChange = { onDefaultProfileChange(EntityIds.parse(it)) },
                )
            }

            item {
                PreferenceCategory(title = stringResource(R.string.pref_ui_category))
            }

            item {
                val context = LocalContext.current
                val systemDefaultLabel = stringResource(R.string.pref_language_system_default)
                val languageEntries = remember {
                    listOf("" to systemDefaultLabel) + buildAvailableLanguageList(context)
                }
                val currentLabel = if (uiState.language.isEmpty()) {
                    systemDefaultLabel
                } else {
                    languageEntries.find { it.first == uiState.language }?.second
                        ?: uiState.language
                }
                LanguageListPreference(
                    title = stringResource(R.string.pref_language_title),
                    summary = currentLabel,
                    value = uiState.language,
                    entries = languageEntries.map { (tag, label) -> label to tag },
                    downloadStates = uiState.languageDownloadStates,
                    installedLanguages = uiState.installedLanguages,
                    onEntryClick = onLanguageChange,
                )
            }

            item {
                ListPreference(
                    title = stringResource(R.string.pref_theme_title),
                    summary = when (uiState.themeMode) {
                        ThemeMode.SYSTEM -> stringResource(R.string.pref_theme_system)
                        ThemeMode.LIGHT -> stringResource(R.string.pref_theme_light)
                        ThemeMode.DARK -> stringResource(R.string.pref_theme_dark)
                    },
                    value = uiState.themeMode.name,
                    entries = listOf(
                        stringResource(R.string.pref_theme_system) to ThemeMode.SYSTEM.name,
                        stringResource(R.string.pref_theme_light) to ThemeMode.LIGHT.name,
                        stringResource(R.string.pref_theme_dark) to ThemeMode.DARK.name,
                    ),
                    onValueChange = { onThemeModeChange(ThemeMode.fromString(it)) },
                )
            }

//            item {
//                ListPreference(
//                    title = stringResource(R.string.pref_rotation_title),
//                    summary = when (uiState.rotation) {
//                        PreferenceConstants.ROTATION_DEFAULT -> stringResource(R.string.list_rotation_default)
//                        PreferenceConstants.ROTATION_LANDSCAPE -> stringResource(R.string.list_rotation_land)
//                        PreferenceConstants.ROTATION_PORTRAIT -> stringResource(R.string.list_rotation_port)
//                        PreferenceConstants.ROTATION_AUTO -> stringResource(R.string.list_rotation_auto)
//                        else -> uiState.rotation
//                    },
//                    value = uiState.rotation,
//                    entries = listOf(
//                        stringResource(R.string.list_rotation_default) to PreferenceConstants.ROTATION_DEFAULT,
//                        stringResource(R.string.list_rotation_land) to PreferenceConstants.ROTATION_LANDSCAPE,
//                        stringResource(R.string.list_rotation_port) to PreferenceConstants.ROTATION_PORTRAIT,
//                        stringResource(R.string.list_rotation_auto) to PreferenceConstants.ROTATION_AUTO,
//                    ),
//                    onValueChange = onRotationChange,
//                )
//            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_zmodem_title),
                    summary = stringResource(R.string.pref_zmodem_summary),
                    checked = uiState.zmodem,
                    onCheckedChange = onZmodemChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_fullscreen_title),
                    summary = stringResource(R.string.pref_fullscreen_summary),
                    checked = uiState.fullscreen,
                    onCheckedChange = onFullscreenChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_titlebarhide_title),
                    summary = stringResource(R.string.pref_titlebarhide_summary),
                    checked = uiState.titlebarhide,
                    onCheckedChange = onTitleBarHideChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_terminal_accessibility_controls_title),
                    summary = stringResource(R.string.pref_terminal_accessibility_controls_summary),
                    checked = uiState.showTerminalAccessibilityControls,
                    onCheckedChange = onTerminalAccessibilityControlsChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_pg_updn_gesture_title),
                    summary = stringResource(R.string.pref_pg_updn_gesture_summary),
                    checked = uiState.pgupdngesture,
                    onCheckedChange = onPgUpDnGestureChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_swipe_sessions_title),
                    summary = stringResource(R.string.pref_swipe_sessions_summary),
                    checked = uiState.swipeSessions,
                    onCheckedChange = onSwipeSessionsChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_keepalive_title),
                    summary = stringResource(R.string.pref_keepalive_summary),
                    checked = uiState.keepalive,
                    onCheckedChange = onKeepAliveChange,
                )
            }

            item {
                PreferenceCategory(title = stringResource(R.string.pref_keyboard_category))
                ListItem(
                    supportingContent = { Text(stringResource(R.string.keyboard_navigation_summary)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onNavigateToKeyboard),
                ) { Text(stringResource(R.string.keyboard_settings_title)) }
                HorizontalDivider()
            }

            item {
                VolumeKeyPreference(stringResource(R.string.pref_volume_up_action), uiState.volumeUpAction) {
                    onVolumeKeyActionChange(VolumeButton.UP, it)
                }
            }

            item {
                VolumeKeyPreference(stringResource(R.string.pref_volume_down_action), uiState.volumeDownAction) {
                    onVolumeKeyActionChange(VolumeButton.DOWN, it)
                }
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_alwaysvisible_title),
                    summary = stringResource(R.string.pref_alwaysvisible_summary),
                    checked = uiState.alwaysvisible,
                    onCheckedChange = onAlwaysVisibleChange,
                )
            }

            item {
            }

            item {
                val shortcutModeLabels = mapOf(
                    ImeShortcutInputMode.DISABLED to stringResource(R.string.pref_ime_shortcut_mode_disabled),
                    ImeShortcutInputMode.TYPE_NULL to stringResource(R.string.pref_ime_shortcut_mode_type_null),
                    ImeShortcutInputMode.FORCE_ASCII to stringResource(R.string.pref_ime_shortcut_mode_force_ascii),
                )
                ListPreference(
                    title = stringResource(R.string.pref_ime_shortcut_mode_title),
                    summary = shortcutModeLabels.getValue(uiState.imeShortcutInputMode),
                    value = uiState.imeShortcutInputMode.name,
                    entries = ImeShortcutInputMode.entries.map { mode ->
                        shortcutModeLabels.getValue(mode) to mode.name
                    },
                    onValueChange = { value ->
                        ImeShortcutInputMode.entries
                            .firstOrNull { it.name == value }
                            ?.let(onImeShortcutInputModeChange)
                    },
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_shiftfkeys_title),
                    summary = stringResource(R.string.pref_shiftfkeys_summary),
                    checked = uiState.shiftfkeys,
                    onCheckedChange = onShiftFkeysChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_ctrlfkeys_title),
                    summary = stringResource(R.string.pref_ctrlfkeys_summary),
                    checked = uiState.ctrlfkeys,
                    onCheckedChange = onCtrlFkeysChange,
                )
            }

            item {
                ListPreference(
                    title = stringResource(R.string.pref_stickymodifiers_title),
                    summary = when (uiState.stickymodifiers) {
                        "no" -> stringResource(R.string.no)
                        "alt" -> stringResource(R.string.only_alt)
                        "yes" -> stringResource(R.string.yes)
                        else -> uiState.stickymodifiers
                    },
                    value = uiState.stickymodifiers,
                    entries = listOf(
                        stringResource(R.string.no) to "no",
                        stringResource(R.string.only_alt) to "alt",
                        stringResource(R.string.yes) to "yes",
                    ),
                    onValueChange = onStickyModifiersChange,
                )
            }

            item {
                ListPreference(
                    title = stringResource(R.string.pref_keymode_title),
                    summary = when (uiState.keymode) {
                        "Use right-side keys" -> stringResource(R.string.list_keymode_right)
                        "Use left-side keys" -> stringResource(R.string.list_keymode_left)
                        "none" -> stringResource(R.string.list_keymode_none)
                        else -> uiState.keymode
                    },
                    value = uiState.keymode,
                    entries = listOf(
                        stringResource(R.string.list_keymode_right) to "Use right-side keys",
                        stringResource(R.string.list_keymode_left) to "Use left-side keys",
                        stringResource(R.string.list_keymode_none) to "none",
                    ),
                    onValueChange = onKeyModeChange,
                )
            }

            item {
                val cameraSummary = when (uiState.camera) {
                    "Ctrl+A then Space" -> stringResource(R.string.list_camera_ctrlaspace_description)
                    "Ctrl+A" -> stringResource(R.string.list_camera_ctrla_description)
                    "Esc" -> stringResource(R.string.list_camera_esc_description)
                    "Esc+A" -> stringResource(R.string.list_camera_esc_a_description)
                    "None" -> stringResource(R.string.list_camera_none_description)
                    "text_input" -> stringResource(R.string.list_camera_text_input_description)
                    else -> uiState.camera
                }
                ListPreference(
                    title = stringResource(R.string.pref_camera_title),
                    summary = cameraSummary,
                    value = uiState.camera,
                    entries = listOf(
                        stringResource(R.string.list_camera_ctrlaspace) to "Ctrl+A then Space",
                        stringResource(R.string.list_camera_ctrla) to "Ctrl+A",
                        stringResource(R.string.list_camera_esc) to "Esc",
                        stringResource(R.string.list_camera_esc_a) to "Esc+A",
                        stringResource(R.string.list_camera_none) to "None",
                        stringResource(R.string.list_camera_text_input) to "text_input",
                    ),
                    onValueChange = onCameraChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_bumpyarrows_title),
                    summary = stringResource(R.string.pref_bumpyarrows_summary),
                    checked = uiState.bumpyarrows,
                    onCheckedChange = onBumpyArrowsChange,
                )
            }

            item {
                PreferenceCategory(title = stringResource(R.string.pref_bell_category))
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_bell_title),
                    summary = stringResource(R.string.pref_bell_summary),
                    checked = uiState.bell,
                    onCheckedChange = onBellChange,
                )
            }

            item {
                SliderPreference(
                    title = stringResource(R.string.pref_bell_volume_title),
                    value = uiState.bellVolume,
                    onValueChange = onBellVolumeChange,
                )
            }

            item {
                SwitchPreference(
                    title = stringResource(R.string.pref_bell_vibrate_title),
                    summary = stringResource(R.string.pref_bell_vibrate_summary),
                    checked = uiState.bellVibrate,
                    onCheckedChange = onBellVibrateChange,
                )
            }
        }
    }

    if (uiState.fontDownloadInProgress) {
        FontDownloadProgressDialog()
    }
}

private fun buildAvailableLanguageList(context: Context): List<Pair<String, String>> {
    val localeTags = mutableListOf<String>()
    val parser = context.resources.getXml(R.xml._generated_res_locale_config)
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
            val tag = parser.getAttributeValue(
                "http://schemas.android.com/apk/res/android",
                "name",
            )
            if (tag != null) {
                localeTags.add(tag)
            }
        }
    }
    parser.close()
    return localeTags
        .map { tag ->
            val locale = Locale.forLanguageTag(tag)
            val canonicalTag = locale.toLanguageTag()
            val nativeName = locale.getDisplayName(locale)
                .replaceFirstChar { it.titlecase(locale) }
            canonicalTag to nativeName
        }
        .distinctBy { it.first }
        .sortedBy { it.second.lowercase() }
}

@Composable
private fun PreferenceCategory(
    title: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun SwitchPreference(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    highlightColor: Color = Color.Transparent,
) {
    Column(modifier = modifier) {
        ListItem(
            supportingContent = { Text(summary) },
            trailingContent = {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                )
            },
            colors = ListItemDefaults.colors(
                containerColor = highlightColor,
            ),
            modifier = Modifier.clickable { onCheckedChange(!checked) },
        ) { Text(title) }
        HorizontalDivider()
    }
}

@Composable
private fun NotificationChannelsPreference(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        ListItem(
            trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
            modifier = Modifier.clickable(onClick = onClick),
        ) { Text(stringResource(R.string.pref_notification_channels_title)) }
        HorizontalDivider()
    }
}

@Composable
private fun TextPreference(
    title: String,
    summary: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        ListItem(
            supportingContent = { Text(summary) },
            modifier = Modifier.clickable { showDialog = true },
        ) { Text(title) }
        HorizontalDivider()

        if (showDialog) {
            TextPreferenceDialog(
                title = title,
                value = value,
                onDismiss = { showDialog = false },
                onConfirm = { newValue ->
                    onValueChange(newValue)
                    showDialog = false
                },
            )
        }
    }
}

@Composable
private fun TextPreferenceDialog(
    title: String,
    value: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var textValue by remember { mutableStateOf(value) }

    TextInputAlertDialog(
        onDismissRequest = onDismiss,
        onConfirm = { onConfirm(textValue) },
        value = textValue,
        onValueChange = { textValue = it },
        dismissButtonText = stringResource(R.string.delete_neg),
        title = { Text(title) },
    )
}

@Composable
private fun ListPreference(
    title: String,
    summary: String,
    value: String,
    entries: List<Pair<String, String>>,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        ListItem(
            supportingContent = { Text(summary) },
            modifier = Modifier.clickable { showDialog = true },
        ) { Text(title) }
        HorizontalDivider()

        if (showDialog) {
            ListPreferenceDialog(
                title = title,
                value = value,
                entries = entries,
                onDismiss = { showDialog = false },
                onConfirm = { newValue ->
                    onValueChange(newValue)
                    showDialog = false
                },
            )
        }
    }
}

@Composable
private fun ListPreferenceDialog(
    title: String,
    value: String,
    entries: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                entries.forEach { (label, entryValue) ->
                    ListItem(
                        modifier = Modifier.clickable { onConfirm(entryValue) },
                    ) { Text(label) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.delete_neg))
            }
        },
    )
}

@Composable
private fun LanguageListPreference(
    title: String,
    summary: String,
    value: String,
    entries: List<Pair<String, String>>,
    downloadStates: Map<String, LanguageDownloadState>,
    installedLanguages: Set<String>,
    onEntryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDialog by remember { mutableStateOf(false) }
    var pendingDownloadTag by remember { mutableStateOf<String?>(null) }

    // Close dialog once a pending download completes successfully (download state cleared + language installed)
    LaunchedEffect(downloadStates, installedLanguages) {
        val pendingTag = pendingDownloadTag
        if (pendingTag != null && downloadStates[pendingTag] == null && installedLanguages.contains(pendingTag)) {
            showDialog = false
            pendingDownloadTag = null
        }
    }

    Column(modifier = modifier) {
        ListItem(
            supportingContent = { Text(summary) },
            modifier = Modifier.clickable { showDialog = true },
        ) { Text(title) }
        HorizontalDivider()

        if (showDialog) {
            LanguageListPreferenceDialog(
                title = title,
                value = value,
                entries = entries,
                downloadStates = downloadStates,
                installedLanguages = installedLanguages,
                onDismiss = {
                    showDialog = false
                    pendingDownloadTag = null
                },
                onEntryClick = { tag ->
                    val needsDownload = tag.isNotEmpty() && !installedLanguages.contains(tag)
                    onEntryClick(tag)
                    if (needsDownload) {
                        pendingDownloadTag = tag
                    } else {
                        showDialog = false
                    }
                },
            )
        }
    }
}

@Composable
private fun LanguageListPreferenceDialog(
    title: String,
    value: String,
    entries: List<Pair<String, String>>,
    downloadStates: Map<String, LanguageDownloadState>,
    installedLanguages: Set<String>,
    onDismiss: () -> Unit,
    onEntryClick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                entries.forEach { (label, tag) ->
                    val state = downloadStates[tag]
                    val isDownloading = state is LanguageDownloadState.Downloading
                    val needsDownload = tag.isNotEmpty() && !installedLanguages.contains(tag)
                    ListItem(
                        trailingContent = when {
                            isDownloading -> {
                                {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.dp,
                                    )
                                }
                            }

                            state is LanguageDownloadState.Failed -> {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Error,
                                        contentDescription = stringResource(R.string.pref_language_download_failed),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }

                            needsDownload -> {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = stringResource(R.string.pref_language_download),
                                    )
                                }
                            }

                            else -> null
                        },
                        modifier = if (isDownloading) Modifier else Modifier.clickable { onEntryClick(tag) },
                    ) { Text(label) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.delete_neg))
            }
        },
    )
}

@Composable
private fun ListPreferenceWithCustom(
    title: String,
    summary: String,
    value: String,
    entries: List<Pair<String, String>>,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    customLabel: String = "Custom...",
) {
    var showDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        ListItem(
            supportingContent = { Text(summary) },
            modifier = Modifier.clickable { showDialog = true },
        ) { Text(title) }
        HorizontalDivider()

        if (showDialog) {
            ListPreferenceWithCustomDialog(
                title = title,
                value = value,
                entries = entries,
                customLabel = customLabel,
                onDismiss = { showDialog = false },
                onConfirm = { newValue ->
                    onValueChange(newValue)
                    showDialog = false
                },
            )
        }
    }
}

@Composable
private fun ListPreferenceWithCustomDialog(
    title: String,
    value: String,
    entries: List<Pair<String, String>>,
    customLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var showCustomInput by remember { mutableStateOf(false) }
    var customValue by remember { mutableStateOf(value) }

    if (showCustomInput) {
        TextInputAlertDialog(
            onDismissRequest = {
                showCustomInput = false
                onDismiss()
            },
            onConfirm = {
                showCustomInput = false
                onConfirm(customValue)
            },
            value = customValue,
            onValueChange = { customValue = it },
            confirmEnabled = customValue.isNotBlank(),
            title = { Text(title) },
            label = { Text(stringResource(R.string.dialog_custom_value_label)) },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column {
                    entries.forEach { (label, entryValue) ->
                        ListItem(
                            modifier = Modifier.clickable { onConfirm(entryValue) },
                        ) { Text(label) }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    ListItem(
                        modifier = Modifier.clickable {
                            customValue = value
                            showCustomInput = true
                        },
                    ) {
                        Text(
                            text = customLabel,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.delete_neg))
                }
            },
        )
    }
}

@Composable
private fun SliderPreference(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sliderState = rememberSliderState(value = value, trackRange = 0f..1f)
    sliderState.value = value

    Column(modifier = modifier) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
            Slider(
                state = sliderState,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
            Text(
                text = "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
    }
}

@Composable
private fun AddCustomTerminalTypePreference(
    customTerminalTypes: List<String>,
    onAddTerminalType: (String) -> Unit,
    onRemoveTerminalType: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var newTerminalType by remember { mutableStateOf("") }

    Column(modifier = modifier) {
        ListItem(
            supportingContent = { Text(stringResource(R.string.pref_customterminal_summary)) },
            modifier = Modifier.clickable { showAddDialog = true },
        ) { Text(stringResource(R.string.pref_customterminal_title)) }

        // Show existing custom terminal types with remove option
        customTerminalTypes.forEach { terminalType ->
            ListItem(
                leadingContent = {
                    Icon(
                        imageVector = Icons.Default.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onRemoveTerminalType(terminalType) }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.button_remove),
                        )
                    }
                },
                modifier = Modifier.padding(start = 16.dp),
            ) { Text(terminalType) }
        }

        HorizontalDivider()
    }

    if (showAddDialog) {
        TextInputAlertDialog(
            onDismissRequest = {
                showAddDialog = false
                newTerminalType = ""
            },
            onConfirm = {
                if (newTerminalType.isNotBlank()) {
                    onAddTerminalType(newTerminalType.trim())
                    showAddDialog = false
                    newTerminalType = ""
                }
            },
            value = newTerminalType,
            onValueChange = { newTerminalType = it },
            confirmEnabled = newTerminalType.isNotBlank(),
            confirmButtonText = stringResource(R.string.button_add),
            dismissButtonText = stringResource(R.string.delete_neg),
            title = { Text(stringResource(R.string.dialog_customterminal_title)) },
            label = { Text(stringResource(R.string.dialog_customterminal_hint)) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCustomFontPreference(
    customFonts: List<String>,
    validationInProgress: Boolean,
    validationError: String?,
    onAddFont: (String) -> Unit,
    onRemoveFont: (String) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var newFontName by remember { mutableStateOf("") }

    // Show error snackbar if there's an error
    LaunchedEffect(validationError) {
        if (validationError != null) {
            // Error is shown in dialog, will be cleared when dialog closes
        }
    }

    Column(modifier = modifier) {
        ListItem(
            supportingContent = { Text(stringResource(R.string.pref_customfont_summary)) },
            modifier = Modifier.clickable { showAddDialog = true },
        ) { Text(stringResource(R.string.pref_customfont_title)) }

        // Show existing custom fonts with remove option
        customFonts.forEach { fontName ->
            ListItem(
                leadingContent = {
                    Icon(
                        imageVector = Icons.Default.FontDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onRemoveFont(fontName) }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.button_remove),
                        )
                    }
                },
                modifier = Modifier.padding(start = 16.dp),
            ) { Text(fontName) }
        }

        HorizontalDivider()
    }

    if (showAddDialog) {
        TextInputAlertDialog(
            onDismissRequest = {
                if (!validationInProgress) {
                    showAddDialog = false
                    newFontName = ""
                    onClearError()
                }
            },
            onConfirm = {
                if (newFontName.isNotBlank() && !validationInProgress) {
                    onAddFont(newFontName.trim())
                }
            },
            value = newFontName,
            onValueChange = {
                newFontName = it
                onClearError()
            },
            confirmEnabled = newFontName.isNotBlank() && !validationInProgress,
            dismissEnabled = !validationInProgress,
            confirmButtonText = stringResource(R.string.button_add),
            enabled = !validationInProgress,
            title = { Text(stringResource(R.string.dialog_customfont_title)) },
            label = { Text(stringResource(R.string.dialog_customfont_hint)) },
            supportingText = if (validationError != null) {
                { Text(validationError, color = MaterialTheme.colorScheme.error) }
            } else if (validationInProgress) {
                { Text(stringResource(R.string.font_validating)) }
            } else {
                null
            },
            isError = validationError != null,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
        )
    }

    // Close dialog when font is successfully added
    LaunchedEffect(customFonts.size) {
        if (showAddDialog && !validationInProgress && validationError == null && newFontName.isNotBlank()) {
            // Font was added successfully
            showAddDialog = false
            newFontName = ""
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalFontPreference(
    localFonts: List<Pair<String, String>>,
    importInProgress: Boolean,
    importError: String?,
    onImportFont: (Uri, String) -> Unit,
    suggestLocalFontName: suspend (Uri) -> String,
    onDeleteFont: (String) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var showNameDialog by remember { mutableStateOf(false) }
    var fontDisplayName by remember { mutableStateOf("") }
    var lookingUpName by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            lookingUpName = true
            scope.launch {
                try {
                    fontDisplayName = suggestLocalFontName(uri)
                    pendingUri = uri
                    showNameDialog = true
                } finally {
                    lookingUpName = false
                }
            }
        }
    }

    Column(modifier = modifier) {
        ListItem(
            supportingContent = {
                Text(
                    if (importInProgress) {
                        stringResource(R.string.font_importing)
                    } else {
                        stringResource(R.string.pref_localfont_summary)
                    },
                )
            },
            modifier = Modifier.clickable(enabled = !importInProgress && !lookingUpName) {
                fontPickerLauncher.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf"))
            },
        ) { Text(stringResource(R.string.pref_localfont_title)) }

        // Show existing local fonts with delete option
        localFonts.forEach { (displayName, fileName) ->
            ListItem(
                leadingContent = {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onDeleteFont(fileName) }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.button_remove),
                        )
                    }
                },
                modifier = Modifier.padding(start = 16.dp),
            ) { Text(displayName) }
        }

        HorizontalDivider()
    }

    // Dialog to get display name for imported font
    if (showNameDialog) {
        TextInputAlertDialog(
            onDismissRequest = {
                if (!importInProgress) {
                    showNameDialog = false
                    pendingUri = null
                    fontDisplayName = ""
                    onClearError()
                }
            },
            onConfirm = {
                pendingUri?.let { uri ->
                    if (fontDisplayName.isNotBlank() && !importInProgress) {
                        onImportFont(uri, fontDisplayName.trim())
                    }
                }
            },
            value = fontDisplayName,
            onValueChange = {
                fontDisplayName = it
                onClearError()
            },
            confirmEnabled = fontDisplayName.isNotBlank() && !importInProgress,
            dismissEnabled = !importInProgress,
            confirmButtonText = stringResource(R.string.button_import),
            enabled = !importInProgress,
            title = { Text(stringResource(R.string.dialog_localfont_title)) },
            label = { Text(stringResource(R.string.dialog_localfont_hint)) },
            supportingText = if (importError != null) {
                { Text(importError, color = MaterialTheme.colorScheme.error) }
            } else if (importInProgress) {
                { Text(stringResource(R.string.font_importing)) }
            } else {
                null
            },
            isError = importError != null,
        )
    }

    // Close dialog when font is successfully imported
    LaunchedEffect(localFonts.size) {
        if (showNameDialog && !importInProgress && importError == null && fontDisplayName.isNotBlank()) {
            showNameDialog = false
            pendingUri = null
            fontDisplayName = ""
        }
    }
}

@PreviewScreen
@Composable
private fun SettingsScreenPreview() {
    ConnectBotTheme {
        SettingsScreenContent(
            uiState = SettingsUiState(
                authOnLaunch = false,
                canAuthenticate = true,
                memkeys = true,
                connectionAlerts = true,
                wifilock = false,
                backupkeys = true,
                scrollback = "500",
                rotation = "Default",
                titlebarhide = false,
                fullscreen = true,
                pgupdngesture = true,
                swipeSessions = false,
                keepalive = true,
                alwaysvisible = true,
                imeTogglekey = true,
                imeShortcutInputMode = ImeShortcutInputMode.FORCE_ASCII,
                shiftfkeys = false,
                ctrlfkeys = false,
                stickymodifiers = "yes",
                keymode = "Use right-side keys",
                camera = "Ctrl+A then Space",
                bumpyarrows = true,
                bell = true,
                bellVolume = 0.75f,
                bellVibrate = true,
                bellNotification = false,
                fontFamily = "JETBRAINS_MONO",
                customFonts = listOf("Cascadia Code", "Hack"),
                customTerminalTypes = listOf("rxvt-unicode", "tmux-256color"),
                localFonts = listOf("My Custom Font" to "my_custom_font.ttf"),
                fontValidationInProgress = false,
                fontValidationError = null,
                fontImportInProgress = false,
                fontImportError = null,
            ),
            onNavigateBack = {},
            onAuthOnLaunchChange = {},
            onMemkeysChange = {},
            onConnectionAlertsChange = {},
            onWifilockChange = {},
            onBackupkeysChange = {},
            onScrollbackChange = {},
            onAddCustomTerminalType = {},
            onRemoveCustomTerminalType = {},
            onAddCustomFont = {},
            onRemoveCustomFont = {},
            onClearFontError = {},
            onImportLocalFont = { _, _ -> },
            suggestLocalFontName = { "" },
            onDeleteLocalFont = {},
            onClearImportError = {},
            onDefaultProfileChange = {},
            onLanguageChange = {},
            onThemeModeChange = {},
            onRotationChange = {},
            onFullscreenChange = {},
            onTitleBarHideChange = {},
            onTerminalAccessibilityControlsChange = {},
            onPgUpDnGestureChange = {},
            onSwipeSessionsChange = {},
            onVolumeKeyActionChange = { _, _ -> },
            onKeepAliveChange = {},
            onAlwaysVisibleChange = {},
            onImeToggleKeyChange = {},
            onImeShortcutInputModeChange = {},
            onShiftFkeysChange = {},
            onCtrlFkeysChange = {},
            onStickyModifiersChange = {},
            onKeyModeChange = {},
            onCameraChange = {},
            onBumpyArrowsChange = {},
            onBellChange = {},
            onBellVolumeChange = {},
            onBellVibrateChange = {},
            onBellNotificationChange = {},
            onConnectionLostNotificationChange = {},
            onNotificationSettingsClick = {},
        )
    }
}

@Composable
private fun NotificationPermissionDeniedDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.connection_alert_permission_denied_title)) },
        text = { Text(stringResource(R.string.connection_alert_permission_denied_message)) },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
internal fun GlobalCryptoEditorDialog(
    initial: HostCryptoConfig,
    loadOptions: suspend () -> Pair<Map<AlgorithmCategory, List<SshAlgorithm>>, SshCryptoPolicy>,
    resolvePolicy: suspend (HostCryptoConfig) -> SshCryptoPolicy,
    savePolicy: suspend (HostCryptoConfig) -> String?,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(initial) }
    var options by remember { mutableStateOf<Pair<Map<AlgorithmCategory, List<SshAlgorithm>>, SshCryptoPolicy>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val failure = stringResource(R.string.crypto_policy_save_failed)
    val currentLoadOptions by rememberUpdatedState(loadOptions)
    LaunchedEffect(Unit) {
        try {
            options = currentLoadOptions()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = failure
        }
    }
    val loaded = options
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.pref_ssh_crypto_policy_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (loaded != null) {
                    val (catalog, defaults) = loaded
                    CryptoPolicyEditor(
                        draft,
                        catalog,
                        defaults.algorithms,
                        onChange = {
                            draft = it
                            error = null
                        },
                        enabled = !saving,
                        onResolve = resolvePolicy,
                        defaultMinimumRsaBits = defaults.minimumRsaBits,
                        defaultMinimumDhBits = defaults.minimumDhBits,
                    )
                } else if (error == null) {
                    CircularProgressIndicator()
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = loaded != null && !saving, onClick = {
                val policy = draft
                saving = true
                scope.launch {
                    try {
                        error = savePolicy(policy)
                        if (error == null) onDismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = failure
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(R.string.editor_save)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.button_cancel)) }
        },
    )
}
