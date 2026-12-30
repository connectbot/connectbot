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

import android.annotation.SuppressLint
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavType
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.connectbot.data.EntityIds
import org.connectbot.data.HostRepository
import org.connectbot.data.entity.Host
import org.connectbot.ui.screens.hosteditor.HostEditorScreen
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
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HostEditorScreenTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltComponentActivity>()

    @Inject
    lateinit var repository: HostRepository

    private lateinit var navController: TestNavHostController
    private var knownHostsHostId: UUID? = null

    @Before
    fun setUp() {
        hiltRule.inject()
        composeTestRule.setContent {
            val context = LocalContext.current
            navController = TestNavHostController(context)
            navController.navigatorProvider.addNavigator(ComposeNavigator())
            ConnectBotTheme {
                NavHost(navController = navController, startDestination = "start") {
                    composable("start") {}
                    composable(
                        route = "hostEditor/{hostId}",
                        arguments = listOf(navArgument("hostId") { type = NavType.StringType }),
                    ) {
                        HostEditorScreen(
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToProfile = {},
                            onNavigateToKnownHosts = { knownHostsHostId = it },
                        )
                    }
                }
            }
        }
    }

    private fun navigateToHostEditorScreen(hostId: UUID) {
        composeTestRule.runOnUiThread {
            navController.navigate("hostEditor/$hostId")
        }
    }

    @Test
    fun automationRowAlignsWithPreferences() {
        navigateToHostEditorScreen(EntityIds.NONE)
        val automationTitle = composeTestRule.activity.getString(R.string.hostpref_postlogin_title)
        val precedingTitle = composeTestRule.activity.getString(R.string.hostpref_quickdisconnect_title)
        composeTestRule.onNodeWithText(automationTitle).performScrollTo().assertIsEnabled()
        val automation = composeTestRule.onNodeWithText(automationTitle, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val preceding = composeTestRule.onNodeWithText(precedingTitle, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(preceding.left.value, automation.left.value, 0.5f)
    }

    @Test
    fun terminalSectionOpensKeyboardLayoutPicker() {
        navigateToHostEditorScreen(EntityIds.NONE)
        val activity = composeTestRule.activity
        val layoutMatcher = hasText(activity.getString(R.string.keyboard_original_layout)) and hasClickAction()
        composeTestRule.waitUntil(5_000) { composeTestRule.onAllNodes(layoutMatcher).fetchSemanticsNodes().size == 1 }
        val layout = composeTestRule.onNode(layoutMatcher)
        layout.performScrollTo().assertIsDisplayed()
        val terminal = composeTestRule.onNodeWithText(activity.getString(R.string.profile_editor_section_terminal)).getUnclippedBoundsInRoot()
        val keyboard = composeTestRule.onNodeWithText(activity.getString(R.string.keyboard_settings_title)).getUnclippedBoundsInRoot()
        assertTrue(terminal.bottom < keyboard.top)
        composeTestRule.onNodeWithText(activity.getString(R.string.keyboard_change)).assertDoesNotExist()

        layout.performClick()
        composeTestRule.onNodeWithContentDescription(activity.getString(R.string.keyboard_add_layout)).assertIsDisplayed()
    }

    @Test
    fun hostEditorScreen_newHost_addButtonHasContentDescription() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule
            .onNodeWithText("Nickname")
            .performClick()
            .performTextInput("test@example.com")

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("Add host")
            .assertIsDisplayed()
    }

    @Test
    fun hostEditorScreen_newHost_saveButtonIsHiddenByDefault() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule
            .onNodeWithTag("add_host_button")
            .assertIsNotDisplayed()
    }

    @Test
    fun hostEditorScreen_newHost_saveButtonEnabledAfterInput() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule
            .onNodeWithText("Nickname")
            .performClick()
            .performTextInput("test@example.com")

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag("add_host_button")
            .assertIsDisplayed()
    }

    @Test
    fun hostEditorScreen_newHost_callsNavigateBackOnSave() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule
            .onNodeWithText("Nickname")
            .performClick()
            .performTextInput("test@example.com")

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag("add_host_button")
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            navController.currentBackStackEntry?.destination?.route == "start"
        }

        composeTestRule.runOnIdle {
            assertTrue(navController.currentBackStackEntry?.destination?.route == "start")
        }
    }

    @Test
    fun hostEditorScreen_hasBackButton() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule
            .onNodeWithContentDescription("Navigate up")
            .performClick()

        composeTestRule.runOnIdle {
            assertTrue(navController.currentBackStackEntry?.destination?.route == "start")
        }
    }

    @Test
    fun hostEditorScreen_connectionDetailsVisibleAndAdvancedFieldsHiddenByDefault() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule.onNodeWithText("Nickname").assertIsDisplayed()
        composeTestRule.onNodeWithText("Quick connect").assertDoesNotExist()
        composeTestRule.onNodeWithText("ssh").assertIsDisplayed()
        composeTestRule.onNodeWithText("Username").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Host").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Port").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_ipversion_title)).assertDoesNotExist()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_password_title)).assertDoesNotExist()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_jumphost_title)).assertDoesNotExist()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_postlogin_title)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hostEditorScreen_firstNicknameEntryPopulatesFieldsThroughIncompleteInput() {
        navigateToHostEditorScreen(EntityIds.NONE)
        composeTestRule.onNodeWithText("Nickname").performClick().performTextInput("admin@")
        composeTestRule.onNodeWithTag("add_host_button").assertIsNotDisplayed()
        composeTestRule.onNodeWithText("Nickname").performTextInput("example.com:2222")

        composeTestRule.onNodeWithText("Username").performScrollTo().assert(hasText("admin"))
        composeTestRule.onNodeWithText("Host").performScrollTo().assert(hasText("example.com"))
        composeTestRule.onNodeWithText("Port").performScrollTo().assert(hasText("2222"))
        composeTestRule.onNodeWithTag("add_host_button").assertIsDisplayed()
    }

    @Test
    fun hostEditorScreen_nicknameAndConnectionFieldsAreIndependentAfterFirstEntry() {
        navigateToHostEditorScreen(EntityIds.NONE)
        composeTestRule.onNodeWithText("Nickname").performTextInput("admin@example.com:2222")
        composeTestRule.onNodeWithText("Host").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Nickname").performScrollTo().performTextReplacement("root@other.example:8022")

        composeTestRule.onNodeWithText("Username").performScrollTo().assert(hasText("admin"))
        composeTestRule.onNodeWithText("Host").performScrollTo().assert(hasText("example.com"))
        composeTestRule.onNodeWithText("Port").performScrollTo().assert(hasText("2222"))
        composeTestRule.onNodeWithText("Host").performTextReplacement("third.example")
        composeTestRule.onNodeWithText("Nickname").performScrollTo().assert(hasText("root@other.example:8022"))
    }

    @Test
    fun hostEditorScreen_advancedOptionsRetainValuesAndCollapseWithCustomNickname() {
        navigateToHostEditorScreen(EntityIds.NONE)
        composeTestRule.onNodeWithText("Nickname").performTextInput("user@example.com")
        composeTestRule.onNodeWithText("Host").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Nickname").performScrollTo().performTextReplacement("My Server")
        composeTestRule.onNodeWithText("Show advanced options").performScrollTo().performClick()

        val passwordLabel = composeTestRule.activity.getString(R.string.hostpref_password_title)
        val ipVersionLabel = composeTestRule.activity.getString(R.string.hostpref_ipversion_title)
        val jumpHostLabel = composeTestRule.activity.getString(R.string.hostpref_jumphost_title)
        composeTestRule.onNodeWithText(jumpHostLabel).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(ipVersionLabel).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(passwordLabel).performScrollTo().performTextInput("secret")
        composeTestRule.onNodeWithText("Hide advanced options").performScrollTo().performClick()

        composeTestRule.onNodeWithText(ipVersionLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText(passwordLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText(jumpHostLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText("My Server").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("example.com").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_host_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Show advanced options").performScrollTo().performClick()
        composeTestRule.onNodeWithText(passwordLabel).performScrollTo().assert(hasText("secret"))
    }

    @Test
    fun hostEditorScreen_moshOptionsAreAdvancedAndRetainValues() {
        val host = runBlocking {
            repository.saveHost(
                Host(
                    nickname = "Mosh Server",
                    protocol = "mosh",
                    username = "user",
                    hostname = "example.com",
                    port = 22,
                    moshPort = 60001,
                    moshNetworkTimeout = 86400,
                    moshServer = "custom-mosh-server",
                    locale = "de_DE.UTF-8",
                ),
            )
        }
        navigateToHostEditorScreen(host.id)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Mosh Server").fetchSemanticsNodes().isNotEmpty()
        }

        val commandLabel = composeTestRule.activity.getString(R.string.hostpref_mosh_server_title)
        val moshPortLabel = composeTestRule.activity.getString(R.string.hostpref_mosh_port_title)
        val timeoutLabel = composeTestRule.activity.getString(R.string.hostpref_mosh_network_timeout_title)
        val localeLabel = composeTestRule.activity.getString(R.string.hostpref_locale_title)
        composeTestRule.onNodeWithText("Username").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_pubkeyid_title)).assertExists()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_authagent_title)).assertExists()
        composeTestRule.onNodeWithText(commandLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText(moshPortLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText(localeLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText(timeoutLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText("Show advanced options").performScrollTo().performClick()

        composeTestRule.onNodeWithText(commandLabel).performScrollTo().assert(hasText("custom-mosh-server"))
        composeTestRule.onNodeWithText(moshPortLabel).performScrollTo().assert(hasText("60001"))
        composeTestRule.onNodeWithText(timeoutLabel).performScrollTo().assert(hasText("86400"))
        composeTestRule.onNodeWithText(timeoutLabel).performTextReplacement("-1")
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_mosh_network_timeout_error))
            .performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(timeoutLabel).performTextReplacement("0")
        composeTestRule.onNodeWithText(localeLabel).performScrollTo().assert(hasText("de_DE.UTF-8"))
        composeTestRule.onNodeWithText("Hide advanced options").performScrollTo().performClick()
        composeTestRule.onNodeWithText(commandLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText("Show advanced options").performScrollTo().performClick()
        composeTestRule.onNodeWithText(commandLabel).performScrollTo().assert(hasText("custom-mosh-server"))
        composeTestRule.onNodeWithText(timeoutLabel).performScrollTo().assert(hasText("0"))
    }

    @Test
    fun hostEditorScreen_keyAuthenticationHiddenForTelnetAndLocal() {
        fun pubkey() = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_pubkeyid_title))
        fun agent() = composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_authagent_title))

        navigateToHostEditorScreen(EntityIds.NONE)
        val confirmation = composeTestRule.activity.getString(R.string.hostpref_authagent_with_confirmation)
        pubkey().assertExists()
        composeTestRule.onNodeWithText(confirmation).assertDoesNotExist()
        agent().performScrollTo().performClick()
        composeTestRule.onNodeWithText(confirmation).performScrollTo().performClick()
        composeTestRule.onNodeWithText(confirmation).onChild().assertIsOn()

        composeTestRule.onNodeWithText("ssh").performScrollTo().performClick()
        composeTestRule.onNodeWithText("telnet").performClick()
        pubkey().assertDoesNotExist()
        agent().assertDoesNotExist()
        composeTestRule.onNodeWithText(confirmation).assertDoesNotExist()
        composeTestRule.onNodeWithText("telnet").performClick()
        composeTestRule.onNodeWithText("local").performClick()
        pubkey().assertDoesNotExist()
        agent().assertDoesNotExist()
        composeTestRule.onNodeWithText(confirmation).assertDoesNotExist()
        composeTestRule.onNodeWithText("local").performClick()
        composeTestRule.onNodeWithText("ssh").performClick()
        pubkey().assertExists()
        composeTestRule.onNodeWithText(confirmation).onChild().assertIsOn()
        composeTestRule.onNodeWithText(confirmation).performScrollTo().performClick()
        composeTestRule.onNodeWithText(confirmation).onChild().assertIsOff()
        agent().performScrollTo().performClick()
        composeTestRule.onNodeWithText(confirmation).assertDoesNotExist()
    }

    @Test
    fun hostEditorScreen_jumpHostFallbackShowsValidatesAndSavesTimeout() {
        val (jumpHost, host) = runBlocking {
            val jump = repository.saveHost(Host(nickname = "Jump", username = "user", hostname = "jump.example"))
            jump to repository.saveHost(
                Host(nickname = "Fallback Target", username = "user", hostname = "192.168.1.10", jumpHostId = jump.id),
            )
        }
        navigateToHostEditorScreen(host.id)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Fallback Target").fetchSemanticsNodes().isNotEmpty()
        }
        val fallbackLabel = composeTestRule.activity.getString(R.string.hostpref_jumphost_fallback_title)
        val timeoutLabel = composeTestRule.activity.getString(R.string.hostpref_jumphost_fallback_timeout_title)
        val timeoutSummary = composeTestRule.activity.getString(R.string.hostpref_jumphost_fallback_timeout_summary)
        val timeoutError = composeTestRule.activity.getString(R.string.hostpref_jumphost_fallback_timeout_error)
        composeTestRule.onNodeWithText("Show advanced options").performScrollTo().performClick()

        composeTestRule.onNodeWithText(timeoutLabel).assertDoesNotExist()
        composeTestRule.onNodeWithText(fallbackLabel).performScrollTo().performClick()
        composeTestRule.onNodeWithText(timeoutLabel).performScrollTo()
            .assert(hasText(HostConstants.DEFAULT_JUMP_HOST_FALLBACK_TIMEOUT.toString()))
        composeTestRule.onNodeWithText(timeoutSummary).assertIsDisplayed()

        composeTestRule.onNodeWithText(timeoutLabel).performTextReplacement("0")
        composeTestRule.onNodeWithText(timeoutError).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_host_button").assertIsNotDisplayed()

        composeTestRule.onNodeWithText(timeoutLabel).performTextReplacement("10")
        composeTestRule.onNodeWithText(timeoutSummary).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_host_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repository.findHostById(host.id) }?.jumpHostFallback == true
        }
        val saved = runBlocking { repository.findHostById(host.id) }!!
        assertEquals(10, saved.jumpHostFallbackTimeout)
        assertEquals(jumpHost.id, saved.jumpHostId)
    }

    @Test
    fun hostEditorScreen_telnetProtocolShowsHostAndPortWithoutUsernameOrPassword() {
        navigateToHostEditorScreen(EntityIds.NONE)
        composeTestRule.onNodeWithText("ssh").performClick()
        composeTestRule.onNodeWithText("telnet").performClick()

        composeTestRule.onNodeWithText("Nickname").assertIsDisplayed()
        composeTestRule.onNodeWithText("Username").assertDoesNotExist()
        composeTestRule.onNodeWithText("Host").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Port").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Show advanced options").performScrollTo().performClick()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_ipversion_title)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.hostpref_password_title)).assertDoesNotExist()
    }

    @Test
    fun hostEditorScreen_existingSshHost_opensKnownHostKeys() {
        val host = runBlocking {
            repository.saveHost(Host(id = UUID(0, 42), nickname = "SSH Server", username = "user", hostname = "example.com"))
        }
        navigateToHostEditorScreen(host.id)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("SSH Server").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithText("Show advanced options").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("known_host_keys_preference").performScrollTo().performClick()

        composeTestRule.runOnIdle {
            assertTrue(knownHostsHostId == UUID(0, 42))
        }
    }

    @Test
    fun hostEditorScreen_localProtocol_hidesUserHostPortFields() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule
            .onNodeWithText("Username")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Host")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Port")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText("ssh")
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("local")
            .performClick()

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("Username")
            .assertIsNotDisplayed()
        composeTestRule
            .onNodeWithText("Host")
            .assertIsNotDisplayed()
        composeTestRule
            .onNodeWithText("Port")
            .assertIsNotDisplayed()
    }

    @Test
    fun hostEditorScreen_localProtocol_saveButtonEnabled() {
        navigateToHostEditorScreen(EntityIds.NONE)

        composeTestRule
            .onNodeWithTag("add_host_button")
            .assertIsNotDisplayed()

        composeTestRule
            .onNodeWithText("ssh")
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("local")
            .performClick()

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag("add_host_button")
            .assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @SuppressLint("NewApi") // The native screenshot runs under Robolectric SDK 34.
    fun telnetAdvancedOptionsAreSelectableAndHiddenForSsh() {
        navigateToHostEditorScreen(EntityIds.NONE)
        composeTestRule.onNodeWithText("ssh").performClick()
        composeTestRule.onNodeWithText("telnet").performClick()
        val advanced = composeTestRule.activity.getString(R.string.host_editor_show_advanced)
        composeTestRule.onNodeWithText(advanced).performScrollTo().performClick()
        val echoTitle = composeTestRule.activity.getString(R.string.telnet_echo_title)
        composeTestRule.onNodeWithText(echoTitle).performScrollTo().performClick()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.telnet_echo_off)).performClick()
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.telnet_echo_off)).assertExists()
        for (title in listOf(R.string.telnet_negotiation_title, R.string.telnet_nonbinary_title, R.string.telnet_newline_title)) {
            composeTestRule.onNodeWithText(composeTestRule.activity.getString(title)).performScrollTo().assertIsDisplayed()
        }
        val screenshot = File("build/reports/telnet-settings.png")
        screenshot.parentFile!!.mkdirs()
        screenshot.outputStream().use { output ->
            composeTestRule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        composeTestRule.onNodeWithText("telnet").performScrollTo().performClick()
        composeTestRule.onNodeWithText("ssh").performClick()
        composeTestRule.onNodeWithText(echoTitle).assertDoesNotExist()
    }
}
