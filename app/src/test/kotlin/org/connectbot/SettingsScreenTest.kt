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

package org.connectbot

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.app.ActivityOptionsCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.CompletableDeferred
import org.connectbot.data.EntityIds
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.data.entity.Profile
import org.connectbot.data.keyboard.VolumeKeyAction
import org.connectbot.sshlib.SshCryptoPolicy
import org.connectbot.terminal.ImeShortcutInputMode
import org.connectbot.ui.screens.settings.GlobalCryptoEditorDialog
import org.connectbot.ui.screens.settings.LocalFontPreference
import org.connectbot.ui.screens.settings.SettingsScreen
import org.connectbot.ui.screens.settings.SettingsScreenContent
import org.connectbot.ui.screens.settings.SettingsUiState
import org.connectbot.ui.screens.settings.SettingsViewModel
import org.connectbot.ui.screens.settings.VolumeKeyPreference
import org.connectbot.ui.theme.ConnectBotTheme
import org.connectbot.util.HostConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.util.UUID

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltComponentActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun globalCryptoFieldsStayDisabledUntilSaveFinishes() {
        val result = CompletableDeferred<String?>()
        val defaults = SshCryptoPolicy.resolve()
        val activity = composeTestRule.activity
        composeTestRule.setContent {
            ConnectBotTheme {
                GlobalCryptoEditorDialog(
                    initial = HostCryptoConfig(preset = "CUSTOM"),
                    loadOptions = { SshCryptoPolicy.catalog() to defaults },
                    resolvePolicy = { defaults },
                    savePolicy = { result.await() },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithText(activity.getString(R.string.editor_save)).performClick()
        val rsa = composeTestRule.onNodeWithText(activity.getString(R.string.crypto_minimum_rsa))
        val dh = composeTestRule.onNodeWithText(activity.getString(R.string.crypto_minimum_dh))
        val preset = composeTestRule.onNodeWithText(activity.getString(R.string.crypto_policy_title))
        val algorithms = composeTestRule.onNodeWithText(activity.getString(R.string.crypto_category_kex))
        rsa.assertIsNotEnabled()
        dh.assertIsNotEnabled()
        preset.assertIsNotEnabled()
        algorithms.assertIsNotEnabled()

        composeTestRule.runOnIdle { result.complete("Try again") }
        rsa.assertIsEnabled()
        preset.assertIsEnabled()
        algorithms.assertIsEnabled()
    }

    @Test
    fun unavailablePolicyOptionsShowAnErrorAndAllowCancel() {
        var dismissed = false
        val activity = composeTestRule.activity
        composeTestRule.setContent {
            ConnectBotTheme {
                GlobalCryptoEditorDialog(
                    initial = HostCryptoConfig(),
                    loadOptions = { error("Provider unavailable") },
                    resolvePolicy = { error("No options to preview") },
                    savePolicy = { error("No options to save") },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeTestRule.onNodeWithText(activity.getString(R.string.crypto_policy_save_failed)).assertIsDisplayed()
        composeTestRule.onNodeWithText(activity.getString(R.string.editor_save)).assertIsNotEnabled()
        composeTestRule.onNodeWithText(activity.getString(R.string.button_cancel)).performClick()
        composeTestRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @SdkSuppress(minSdkVersion = 26)
    fun captureTerminalKeyboardSettingsRow() {
        setSettingsContent()
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText(composeTestRule.activity.getString(R.string.pref_keyboard_category)))
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.keyboard_settings_title)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNode(hasScrollAction()).performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.4f, durationMillis = 1000) }
        val screenshot = File("build/reports/keyboard-redesign/settings-keyboard-row.png")
        screenshot.parentFile!!.mkdirs()
        screenshot.outputStream().use { output ->
            composeTestRule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }

    @Test
    fun fontManagementExplainsThatFontSelectionIsInProfiles() {
        setSettingsContent()
        val guidance = composeTestRule.activity.getString(R.string.pref_fonts_profile_guidance)
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText(guidance))
        composeTestRule.onNodeWithText(guidance).assertIsDisplayed()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_fontfamily_title)).assertDoesNotExist()
    }

    @Test
    fun localFontImportSuggestsFileNameAndUsesTheEditedName() {
        verifyLocalFontImport("Iosevka.Term", "Iosevka Custom") { fontMetadata("Iosevka.Term.OTF") }
    }

    @Test
    fun localFontImportSuggestsNameForTrueTypeFont() {
        verifyLocalFontImport("Iosevka") { fontMetadata("  Iosevka.ttf  ") }
    }

    @Test
    fun localFontImportSuggestsNameForTrueTypeCollection() {
        verifyLocalFontImport("Iosevka Collection") { fontMetadata("Iosevka Collection.ttc") }
    }

    @Test
    fun localFontImportAllowsManualNamingWhenDisplayNameIsMissing() {
        verifyLocalFontImport("", "My Font") { fontMetadata(null) }
    }

    @Test
    fun localFontImportAllowsManualNamingWhenMetadataQueryReturnsNoCursor() {
        verifyLocalFontImport("", "My Font") { null }
    }

    @Test
    fun localFontImportAllowsManualNamingWhenDisplayNameColumnIsMissing() {
        verifyLocalFontImport("", "My Font") {
            MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf(1024)) }
        }
    }

    @Test
    fun localFontImportAllowsManualNamingWhenMetadataIsUnreadable() {
        verifyLocalFontImport("", "My Font") { throw SecurityException("Metadata unavailable") }
    }

    private fun fontMetadata(fileName: String?): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply {
        fileName?.let { addRow(arrayOf(it)) }
    }

    private fun verifyLocalFontImport(expectedName: String, editedName: String? = null, queryFontMetadata: () -> Cursor?) {
        val activity = composeTestRule.activity
        val authority = "org.connectbot.test.fonts"
        val uri = Uri.parse("content://$authority/document/42")
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri) = "font/otf"
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?) = queryFontMetadata()
            override fun insert(uri: Uri, values: ContentValues?) = error("Unexpected insert")
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = error("Unexpected update")
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = error("Unexpected delete")
        }
        provider.attachInfo(activity, ProviderInfo().apply { this.authority = authority })
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri))
                }
            }
        }
        var imported: Pair<Uri, String>? = null
        composeTestRule.setContent {
            val viewModel: SettingsViewModel = hiltViewModel()
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                ConnectBotTheme {
                    LocalFontPreference(
                        localFonts = emptyList(),
                        importInProgress = false,
                        importError = null,
                        onImportFont = { selectedUri, name -> imported = selectedUri to name },
                        suggestLocalFontName = viewModel::suggestLocalFontName,
                        onDeleteFont = {},
                        onClearError = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithText(activity.getString(R.string.pref_localfont_title)).performClick()
        val nameField = hasSetTextAction()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodes(nameField).fetchSemanticsNodes().isNotEmpty()
        }
        val confirm = composeTestRule.onNodeWithText(activity.getString(R.string.button_import))
        if (expectedName.isEmpty()) {
            confirm.assertIsNotEnabled()
        } else {
            composeTestRule.onNode(nameField and hasText(expectedName)).assertIsDisplayed()
            confirm.assertIsEnabled()
        }
        editedName?.let { composeTestRule.onNode(nameField).performTextReplacement(it) }
        confirm.performClick()
        composeTestRule.runOnIdle { assertEquals(uri to (editedName ?: expectedName), imported) }
    }

    @Test
    fun notificationSettingsLinkAppearsBelowMainSettingAndOpensSettings() {
        var settingsOpened = false
        setSettingsContent(onNotificationSettingsClick = { settingsOpened = true })

        val main = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_connection_alerts_title))
        val channels = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_notification_channels_title))
        val wifi = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_wifilock_title))
        assertTrue(main.fetchSemanticsNode().boundsInRoot.bottom <= channels.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(channels.fetchSemanticsNode().boundsInRoot.bottom <= wifi.fetchSemanticsNode().boundsInRoot.top)

        channels.performClick()
        assertTrue(settingsOpened)
    }

    @Test
    fun notificationSettingsLinkRemainsAvailableWhenMainSettingIsOff() {
        setSettingsContent(uiState = SettingsUiState(connectionAlerts = false))

        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_connection_alerts_disabled_summary)).assertIsDisplayed()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_notification_channels_title)).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @SdkSuppress(minSdkVersion = 26)
    fun blockedNotificationsExplainBackgroundSupportAndOpenSettings() {
        var settingsOpened = false
        setSettingsContent(
            uiState = SettingsUiState(connectionAlerts = false, notificationsAvailable = false),
            onNotificationSettingsClick = { settingsOpened = true },
        )
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_connection_alerts_disabled_summary)).assertIsDisplayed()
        val notice = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_notifications_blocked))
        notice.performScrollTo().assertIsDisplayed().performClick()
        assertTrue(settingsOpened)
        val screenshot = File("build/reports/connection-alerts-settings.png")
        screenshot.parentFile!!.mkdirs()
        screenshot.outputStream().use { output ->
            composeTestRule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }

    @Test
    @Config(sdk = [24])
    fun legacyAlertTogglesAppearBelowMainSettingAndDefaultToOn() {
        var bellEnabled: Boolean? = null
        var lossEnabled: Boolean? = null
        setSettingsContent(
            onBellNotificationChange = { bellEnabled = it },
            onConnectionLostNotificationChange = { lossEnabled = it },
        )

        val main = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_connection_alerts_title))
        val bells = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_bell_notification_title))
        val losses = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_connection_lost_notification_title))
        val wifi = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_wifilock_title))
        assertTrue(main.fetchSemanticsNode().boundsInRoot.bottom <= bells.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(bells.fetchSemanticsNode().boundsInRoot.bottom <= losses.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(losses.fetchSemanticsNode().boundsInRoot.bottom <= wifi.fetchSemanticsNode().boundsInRoot.top)

        bells.performClick()
        losses.performClick()
        assertEquals(false, bellEnabled)
        assertEquals(false, lossEnabled)
    }

    @Test
    @Config(sdk = [24])
    fun legacyAlertTogglesAreHiddenWhenMainSettingIsOff() {
        setSettingsContent(uiState = SettingsUiState(connectionAlerts = false))

        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_connection_alerts_disabled_summary)).assertIsDisplayed()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_bell_notification_title)).assertDoesNotExist()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_connection_lost_notification_title)).assertDoesNotExist()
    }

    @Test
    fun settingsScreen_displaysTitle() {
        val title = composeTestRule.activity.getString(R.string.title_settings)

        composeTestRule.setContent {
            ConnectBotTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }

        composeTestRule
            .onNodeWithText(title)
            .assertIsDisplayed()
    }

    @Test
    fun settingsScreen_hasBackButton() {
        var backCalled = false
        val navigateUp = composeTestRule.activity.getString(R.string.button_navigate_up)

        composeTestRule.setContent {
            ConnectBotTheme {
                SettingsScreen(onNavigateBack = { backCalled = true })
            }
        }

        composeTestRule
            .onNodeWithContentDescription(navigateUp)
            .performClick()

        assertTrue(backCalled)
    }

    @Test
    fun settingsScreen_displaysConnectionAlertsPreference() {
        val connectionAlertsTitle = composeTestRule.activity.getString(R.string.pref_connection_alerts_title)

        composeTestRule.setContent {
            ConnectBotTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }

        composeTestRule
            .onNodeWithText(connectionAlertsTitle)
            .assertIsDisplayed()
    }

    @Test
    fun settingsScreen_withHighlightConnectionAlerts_scrollsToAndDisplaysConnectionAlerts() {
        val connectionAlertsTitle = composeTestRule.activity.getString(R.string.pref_connection_alerts_title)

        composeTestRule.setContent {
            ConnectBotTheme {
                SettingsScreen(
                    onNavigateBack = {},
                    highlightItem = "conn_persist",
                )
            }
        }

        composeTestRule
            .onNodeWithText(connectionAlertsTitle)
            .assertIsDisplayed()
    }

    @Test
    fun settingsScreen_profilesRowOpensProfiles() {
        var profilesOpened = false
        val profilesRow = hasText(composeTestRule.activity.getString(R.string.profile_list_title)) and hasClickAction()
        composeTestRule.setContent {
            ConnectBotTheme {
                SettingsScreen(
                    onNavigateBack = {},
                    onNavigateToProfiles = { profilesOpened = true },
                )
            }
        }

        composeTestRule.onNode(hasScrollAction()).performScrollToNode(profilesRow)
        composeTestRule.onNode(profilesRow).performClick()
        composeTestRule.runOnIdle { assertTrue(profilesOpened) }
    }

    @Test
    fun settingsScreenContent_whenCanAuthenticate_displaysSecurityPreference() {
        val security = composeTestRule.activity.getString(R.string.pref_security_category)
        val authOnLaunch = composeTestRule.activity.getString(R.string.pref_auth_on_launch_title)

        setSettingsContent(
            uiState = SettingsUiState(canAuthenticate = true),
        )

        composeTestRule
            .onNodeWithText(security)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText(authOnLaunch)
            .assertIsDisplayed()
    }

    @Test
    fun settingsScreenContent_clickingMemkeysRowCallsCallback() {
        var memkeysValue: Boolean? = null
        val memkeys = composeTestRule.activity.getString(R.string.pref_memkeys_title)

        setSettingsContent(
            uiState = SettingsUiState(memkeys = true),
            onMemkeysChange = { memkeysValue = it },
        )

        composeTestRule
            .onNodeWithText(memkeys)
            .performClick()

        assertTrue(memkeysValue == false)
    }

    @Test
    fun sshCryptoPolicyShowsTheCurrentPresetAndOpensTheEditor() {
        var opened = false
        val title = composeTestRule.activity.getString(R.string.pref_ssh_crypto_policy_title)
        val current = composeTestRule.activity.getString(R.string.crypto_policy_future)
        setSettingsContent(
            uiState = SettingsUiState(globalCrypto = HostCryptoConfig(preset = "FUTURE")),
            onEditGlobalCrypto = { opened = true },
        )

        composeTestRule.onNodeWithText(current).assertIsDisplayed()
        composeTestRule.onNodeWithText(title).performClick()
        assertTrue(opened)
    }

    @Test
    fun settingsScreenContent_pivSessionIdleShowsCurrentChoiceAndReturnsSelectedValue() {
        var selected: String? = null
        val title = composeTestRule.activity.getString(R.string.pref_piv_session_idle_title)
        val current = composeTestRule.activity.getString(R.string.pref_piv_session_idle_15_minutes)
        val never = composeTestRule.activity.getString(R.string.pref_piv_session_idle_never)

        setSettingsContent(
            uiState = SettingsUiState(pivSessionIdleSeconds = "900"),
            onPivSessionIdleChange = { selected = it },
        )

        composeTestRule
            .onNodeWithText(current)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText(title)
            .performClick()
        composeTestRule
            .onNodeWithText(never)
            .performClick()

        assertTrue(selected == "0")
    }

    @Test
    fun settingsScreenContent_imeShortcutModeReturnsSelectedValue() {
        var selectedMode: ImeShortcutInputMode? = null
        val title = composeTestRule.activity.getString(R.string.pref_ime_shortcut_mode_title)
        val rawKeyEvents = composeTestRule.activity.getString(R.string.pref_ime_shortcut_mode_type_null)

        setSettingsContent(
            onImeShortcutInputModeChange = { selectedMode = it },
        )

        composeTestRule
            .onNode(hasScrollAction())
            .performScrollToNode(hasText(title))
        composeTestRule
            .onNodeWithText(title)
            .performClick()
        composeTestRule
            .onNodeWithText(rawKeyEvents)
            .performClick()

        assertTrue(selectedMode == ImeShortcutInputMode.TYPE_NULL)
    }

    @Test
    fun settingsScreenContent_scrollbackDialogConfirmsUpdatedValue() {
        var scrollbackValue: String? = null
        val scrollback = composeTestRule.activity.getString(R.string.pref_scrollback_title)

        setSettingsContent(
            uiState = SettingsUiState(scrollback = "140"),
            onScrollbackChange = { scrollbackValue = it },
        )

        composeTestRule
            .onNode(hasScrollAction())
            .performScrollToNode(hasText(scrollback))
        composeTestRule
            .onNodeWithText(scrollback)
            .performClick()
        composeTestRule
            .onNodeWithText("140")
            .performTextReplacement("200")
        composeTestRule
            .onNodeWithText(composeTestRule.activity.getString(android.R.string.ok))
            .performClick()

        assertTrue(scrollbackValue == "200")
    }

    @Test
    fun settingsScreenContent_customTerminalTypeCanBeAddedAndRemoved() {
        var addedTerminalType: String? = null
        var removedTerminalType: String? = null
        val customTerminal = composeTestRule.activity.getString(R.string.pref_customterminal_title)
        val add = composeTestRule.activity.getString(R.string.button_add)

        setSettingsContent(
            uiState = SettingsUiState(customTerminalTypes = listOf("tmux-256color")),
            onAddCustomTerminalType = { addedTerminalType = it },
            onRemoveCustomTerminalType = { removedTerminalType = it },
        )

        composeTestRule
            .onNode(hasScrollAction())
            .performScrollToNode(hasText(customTerminal))
        composeTestRule
            .onNodeWithText("tmux-256color")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithContentDescription(composeTestRule.activity.getString(R.string.button_remove))
            .performClick()
        assertTrue(removedTerminalType == "tmux-256color")

        composeTestRule
            .onNodeWithText(customTerminal)
            .performClick()
        composeTestRule
            .onNodeWithText(composeTestRule.activity.getString(R.string.dialog_customterminal_hint))
            .performTextInput("vt100")
        composeTestRule
            .onNodeWithText(add)
            .performClick()

        assertTrue(addedTerminalType == "vt100")
    }

    @Test
    fun settingsScreenContent_defaultProfileDialogReturnsSelectedProfile() {
        var selectedProfileId: UUID? = null
        val defaultProfile = composeTestRule.activity.getString(R.string.pref_default_profile_title)

        setSettingsContent(
            uiState = SettingsUiState(
                defaultProfileId = UUID(0, 2),
                availableProfiles = listOf(
                    Profile(id = UUID(0, 1), name = "Work"),
                    Profile(id = UUID(0, 2), name = "Home"),
                ),
            ),
            onDefaultProfileChange = { selectedProfileId = it },
        )

        composeTestRule
            .onNode(hasScrollAction())
            .performScrollToNode(hasText(defaultProfile))
        composeTestRule
            .onNodeWithText("Home")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText(defaultProfile)
            .performClick()
        composeTestRule
            .onNodeWithText("Work")
            .performClick()

        assertTrue(selectedProfileId == UUID(0, 1))
    }

    @Test
    fun volumeKeyEditorSavesTerminalKeyAndDiscardsCanceledChanges() {
        val activity = composeTestRule.activity
        val title = activity.getString(R.string.pref_volume_down_action)
        var saved: VolumeKeyAction? = null
        composeTestRule.setContent {
            ConnectBotTheme {
                var action by remember { mutableStateOf<VolumeKeyAction>(VolumeKeyAction.Preset.DECREASE_FONT_SIZE) }
                VolumeKeyPreference(title, action) {
                    action = it
                    saved = it
                }
            }
        }

        composeTestRule.onNodeWithText(title).performClick()
        composeTestRule.onNodeWithText(activity.getString(R.string.keyboard_key_type)).performScrollTo().performClick()
        composeTestRule.onAllNodesWithText(activity.getString(R.string.automation_key_shift)).onLast().performScrollTo().performClick()
        composeTestRule.onNodeWithText(activity.getString(R.string.keyboard_save)).performClick()
        assertEquals(VolumeKeyAction.Key("tab", listOf("shift")), saved)
        composeTestRule.onNodeWithText("Shift+Tab").assertIsDisplayed()

        composeTestRule.onNodeWithText(title).performClick()
        composeTestRule.onNodeWithText(activity.getString(R.string.pref_volume_system_action)).performScrollTo().performClick()
        composeTestRule.onNodeWithText(activity.getString(R.string.keyboard_cancel)).performClick()
        composeTestRule.onNodeWithText("Shift+Tab").assertIsDisplayed()
        assertEquals(VolumeKeyAction.Key("tab", listOf("shift")), saved)
    }

    @Test
    fun settingsSearchFindsDescriptionsAndLeavesSettingsUsable() {
        var bellEnabled: Boolean? = null
        setSettingsContent(uiState = SettingsUiState(bell = false), onBellChange = { bellEnabled = it })

        openSettingsSearch()
        val field = composeTestRule.onNode(hasSetTextAction())
        field.performTextInput("  PLAY SOUND ON TERMINAL ALERT  ")
        assertSearchPosition(1, 1)
        searchButton(R.string.settings_search_previous).assertIsNotEnabled()
        searchButton(R.string.settings_search_next).assertIsNotEnabled()
        val bell = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pref_bell_title))
        bell.assertIsDisplayed().performClick()
        assertEquals(true, bellEnabled)

        field.performTextReplacement("no such setting")
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.settings_search_no_matches)).assertIsDisplayed()
        searchButton(R.string.settings_search_next).assertIsNotEnabled()
        searchButton(R.string.settings_search_clear).performClick()
        searchButton(R.string.settings_search_next).assertDoesNotExist()
        bell.assertIsDisplayed()

        composeTestRule.runOnIdle { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
        searchButton(R.string.settings_search).assertIsDisplayed()
        bell.assertIsDisplayed()
    }

    @Test
    fun settingsSearchWrapsInListOrderAndRestoresTheSelectedMatch() {
        val restoration = StateRestorationTester(composeTestRule)
        setSettingsContent(restoration = restoration)

        openSettingsSearch()
        composeTestRule.onNode(hasSetTextAction()).performTextInput("volume")
        assertSearchPosition(1, 3)
        assertSettingIsDisplayed(R.string.pref_volume_up_action)

        searchButton(R.string.settings_search_previous).performClick()
        assertSearchPosition(3, 3)
        assertSettingIsDisplayed(R.string.pref_bell_volume_title)
        searchButton(R.string.settings_search_next).performClick()
        assertSearchPosition(1, 3)

        searchButton(R.string.settings_search_next).performClick()
        restoration.emulateSavedInstanceStateRestore()
        assertSearchPosition(2, 3)
        assertSettingIsDisplayed(R.string.pref_volume_down_action)
    }

    @Test
    fun settingsSearchOnlyFindsDownloadableFontsWhenAvailable() {
        setSettingsContent()
        openSettingsSearch()
        composeTestRule.onNode(hasSetTextAction())
            .performTextInput(composeTestRule.activity.getString(R.string.pref_customfont_summary))

        if (BuildConfig.HAS_DOWNLOADABLE_FONTS) {
            assertSearchPosition(1, 1)
            assertSettingIsDisplayed(R.string.pref_customfont_title)
        } else {
            composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.settings_search_no_matches)).assertIsDisplayed()
        }
    }

    @Test
    @Config(sdk = [24])
    fun settingsSearchOmitsLegacyNotificationRowsWhenAlertsAreDisabled() {
        setSettingsContent(uiState = SettingsUiState(connectionAlerts = false))
        openSettingsSearch()
        composeTestRule.onNode(hasSetTextAction())
            .performTextInput(composeTestRule.activity.getString(R.string.pref_bell_notification_title))
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.settings_search_no_matches)).assertIsDisplayed()
    }

    private fun searchButton(description: Int) = composeTestRule.onNodeWithContentDescription(composeTestRule.activity.getString(description))

    private fun openSettingsSearch() {
        searchButton(R.string.settings_search).performClick()
    }

    private fun assertSearchPosition(position: Int, count: Int) {
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.settings_search_position, position, count))
            .assertIsDisplayed()
    }

    private fun assertSettingIsDisplayed(title: Int) {
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(title)).assertIsDisplayed()
    }

    private fun setSettingsContent(
        onEditGlobalCrypto: () -> Unit = {},
        uiState: SettingsUiState = SettingsUiState(),
        onAuthOnLaunchChange: (Boolean) -> Unit = {},
        onMemkeysChange: (Boolean) -> Unit = {},
        onPivSessionIdleChange: (String) -> Unit = {},
        onConnectionAlertsChange: (Boolean) -> Unit = {},
        onWifilockChange: (Boolean) -> Unit = {},
        onBackupkeysChange: (Boolean) -> Unit = {},
        onScrollbackChange: (String) -> Unit = {},
        onAddCustomTerminalType: (String) -> Unit = {},
        onRemoveCustomTerminalType: (String) -> Unit = {},
        onDefaultProfileChange: (UUID) -> Unit = {},
        onImeShortcutInputModeChange: (ImeShortcutInputMode) -> Unit = {},
        onBellChange: (Boolean) -> Unit = {},
        restoration: StateRestorationTester? = null,
        onBellNotificationChange: (Boolean) -> Unit = {},
        onConnectionLostNotificationChange: (Boolean) -> Unit = {},
        onNotificationSettingsClick: () -> Unit = {},
    ) {
        val content: @Composable () -> Unit = {
            ConnectBotTheme {
                SettingsScreenContent(
                    uiState = uiState,
                    onNavigateBack = {},
                    onEditGlobalCrypto = onEditGlobalCrypto,
                    onAuthOnLaunchChange = onAuthOnLaunchChange,
                    onMemkeysChange = onMemkeysChange,
                    onPivSessionIdleChange = onPivSessionIdleChange,
                    onConnectionAlertsChange = onConnectionAlertsChange,
                    onWifilockChange = onWifilockChange,
                    onBackupkeysChange = onBackupkeysChange,
                    onScrollbackChange = onScrollbackChange,
                    onAddCustomTerminalType = onAddCustomTerminalType,
                    onRemoveCustomTerminalType = onRemoveCustomTerminalType,
                    onAddCustomFont = {},
                    onRemoveCustomFont = {},
                    onClearFontError = {},
                    onImportLocalFont = { _, _ -> },
                    suggestLocalFontName = { "" },
                    onDeleteLocalFont = {},
                    onClearImportError = {},
                    onDefaultProfileChange = onDefaultProfileChange,
                    onLanguageChange = {},
                    onThemeModeChange = {},
                    onRotationChange = {},
                    onFullscreenChange = {},
                    onTitleBarHideChange = {},
                    onTerminalAccessibilityControlsChange = {},
                    onPgUpDnGestureChange = {},
                    onVolumeKeyActionChange = { _, _ -> },
                    onKeepAliveChange = {},
                    onAlwaysVisibleChange = {},
                    onSwipeSessionsChange = {},
                    onImeToggleKeyChange = {},
                    onImeShortcutInputModeChange = onImeShortcutInputModeChange,
                    onShiftFkeysChange = {},
                    onCtrlFkeysChange = {},
                    onStickyModifiersChange = {},
                    onKeyModeChange = {},
                    onCameraChange = {},
                    onBumpyArrowsChange = {},
                    onBellChange = onBellChange,
                    onBellVolumeChange = {},
                    onBellVibrateChange = {},
                    onBellNotificationChange = onBellNotificationChange,
                    onConnectionLostNotificationChange = onConnectionLostNotificationChange,
                    onNotificationSettingsClick = onNotificationSettingsClick,
                )
            }
        }
        if (restoration == null) composeTestRule.setContent(content) else restoration.setContent(content)
    }
}
