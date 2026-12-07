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

import android.content.SharedPreferences
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.edit
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.connectbot.data.HostRepository
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.HostCryptoConfig
import org.connectbot.service.TerminalBridge
import org.connectbot.service.TerminalManager
import org.connectbot.transport.AbsTransport
import org.connectbot.ui.LocalTerminalManager
import org.connectbot.ui.navigation.ConnectBotNavHost
import org.connectbot.ui.theme.ConnectBotTheme
import org.connectbot.util.readGlobalCryptoPolicy
import org.connectbot.util.writeGlobalCryptoPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class CryptoPolicyNavigationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<HiltComponentActivity>()

    @Inject lateinit var preferences: SharedPreferences

    @Inject lateinit var hosts: HostRepository

    @Before
    fun inject() {
        hiltRule.inject()
    }

    private fun openSuggestion(target: Host, custom: HostCryptoConfig): TerminalBridge {
        val transport = mock(AbsTransport::class.java)
        `when`(transport.legacyMismatch).thenReturn(AbsTransport.LegacyMismatch(target, custom))
        val bridge = mock(TerminalBridge::class.java)
        `when`(bridge.notificationSessionId).thenReturn("session")
        `when`(bridge.transport).thenReturn(transport)
        val manager = mock(TerminalManager::class.java)
        `when`(bridge.host).thenReturn(Host(hostname = "destination.example"))
        `when`(manager.serviceErrors).thenReturn(MutableSharedFlow())
        `when`(manager.hostStatusChangedFlow).thenReturn(MutableSharedFlow())
        `when`(manager.pendingStartupKeyPrompts).thenReturn(MutableStateFlow(emptyList()))
        `when`(manager.disconnectedFlow).thenReturn(MutableStateFlow(emptyList()))
        `when`(manager.bridgesFlow).thenReturn(MutableStateFlow(listOf(bridge)))
        lateinit var navigation: NavHostController
        rule.setContent {
            ConnectBotTheme {
                navigation = rememberNavController()
                CompositionLocalProvider(LocalTerminalManager provides manager) {
                    ConnectBotNavHost(navigation, onNavigateToConsole = {})
                }
            }
        }
        rule.runOnIdle { navigation.navigate("host_editor?hostId=${target.id}&reviewCryptoPolicy=true&attempt=session") }
        return bridge
    }

    @Test
    fun reconnectWhileReviewingInvalidatesTheSuggestion() {
        val target = runBlocking { hosts.saveHost(Host(nickname = "jump", hostname = "jump.example")) }
        openSuggestion(target, HostCryptoConfig(preset = "CUSTOM", hostKey = "+ssh-rsa")).let { bridge ->
            val apply = text(R.string.crypto_apply_suggestion)
            awaitText(apply)
            rule.runOnIdle { `when`(bridge.notificationSessionId).thenReturn("new-session") }
            rule.onNodeWithText(apply).performScrollTo().performClick()
            rule.onNodeWithText(apply).assertDoesNotExist()
            rule.onNodeWithText(text(R.string.crypto_policy_custom_summary)).assertDoesNotExist()
            rule.onNodeWithContentDescription(text(R.string.hostpref_save_host)).assertDoesNotExist()
        }
    }

    @Test
    fun suggestionDoesNotReplaceANewlySelectedGlobalPolicy() {
        val target = runBlocking { hosts.saveHost(Host(nickname = "jump", hostname = "jump.example")) }
        preferences.writeGlobalCryptoPolicy(HostCryptoConfig(preset = "FUTURE"))
        openSuggestion(target, HostCryptoConfig(preset = "CUSTOM", hostKey = "+ssh-rsa"))
        awaitText(text(R.string.crypto_policy_inherited_summary, text(R.string.crypto_policy_future)))
        rule.onNodeWithText(text(R.string.crypto_apply_suggestion)).assertDoesNotExist()
    }

    @Test
    fun suggestionForJumpHostRequiresApplyAndSave() {
        val target = runBlocking { hosts.saveHost(Host(nickname = "jump", hostname = "jump.example")) }
        val custom = HostCryptoConfig(preset = "CUSTOM", kex = "+diffie-hellman-group1-sha1", minimumDhBits = 1024)
        openSuggestion(target, custom)
        val apply = text(R.string.crypto_apply_suggestion)
        awaitText(apply)
        rule.onNodeWithText(text(R.string.crypto_suggestion_dh, 2048, 1024)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(apply).performScrollTo().performClick()
        awaitText(text(R.string.crypto_policy_custom_summary))
        assertEquals(target.crypto, runBlocking { hosts.findHostById(target.id)?.crypto })
        rule.onNodeWithContentDescription(text(R.string.hostpref_save_host)).performClick()
        rule.waitUntil(10_000) { runBlocking { hosts.findHostById(target.id)?.crypto == custom } }
        assertEquals(HostCryptoConfig(), preferences.readGlobalCryptoPolicy())
    }

    @Test
    fun reviewOpensGlobalSettingsAndThenTheAffectedHostEditor() {
        val host = runBlocking {
            hosts.saveHost(
                Host(nickname = "", hostname = "router.example", crypto = HostCryptoConfig(preset = "CUSTOM", kex = "curve25519-sha256")),
            )
        }
        preferences.writeGlobalCryptoPolicy(HostCryptoConfig(preset = "CUSTOM", kex = "unknown-test-kex"))
        // Simulate a client that has only seen curve25519 in the Default KEX policy.
        preferences.edit {
            putStringSet("acknowledgedSshDefaultAlgorithms", setOf("KEX:curve25519-sha256"))
        }
        lateinit var navigation: NavHostController
        rule.setContent {
            ConnectBotTheme {
                navigation = rememberNavController()
                ConnectBotNavHost(navigation, onNavigateToConsole = {})
            }
        }

        val globalReview = text(R.string.crypto_policy_notice_review, text(R.string.pref_ssh_crypto_policy_title))
        awaitText(globalReview)
        rule.onNodeWithText(globalReview).performScrollTo().performClick()

        val save = text(R.string.editor_save)
        val picker = text(R.string.crypto_policy_title)
        awaitText(picker)
        rule.onNodeWithText(save, substring = false).performClick()
        awaitText(text(R.string.crypto_no_algorithms, text(R.string.crypto_category_kex)))
        assertEquals("CUSTOM", preferences.readGlobalCryptoPolicy().preset)

        rule.onNodeWithText(picker).performClick()
        rule.onNodeWithText(text(R.string.crypto_policy_future), substring = false).performClick()
        rule.onNodeWithText(save, substring = false).performClick()
        // The picker already shows Future while the asynchronous save is in progress.
        rule.waitUntil(10_000) { preferences.readGlobalCryptoPolicy().preset == "FUTURE" }
        awaitText(text(R.string.crypto_policy_future))
        rule.runOnIdle { navigation.popBackStack() }

        val hostReview = text(R.string.crypto_policy_notice_review, host.hostname)
        awaitText(hostReview)
        rule.onNodeWithText(hostReview).performScrollTo().performClick()
        awaitText(picker)
        rule.onNodeWithText(picker).performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.crypto_policy_default_subtitle), substring = false).performClick()
        rule.onNodeWithText(text(R.string.crypto_policy_default_summary), substring = false).assertIsDisplayed()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText(text(R.string.crypto_policy_default_subtitle), substring = false).fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText(picker).performScrollTo().performClick()
        awaitText(text(R.string.crypto_policy_use_global))
        rule.onNodeWithText(text(R.string.crypto_policy_use_global), substring = false).performClick()
        rule.onNodeWithText(text(R.string.crypto_policy_inherited_summary, text(R.string.crypto_policy_future))).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.hostpref_save_host)).performClick()
        rule.waitUntil(10_000) { runBlocking { hosts.findHostById(host.id)?.crypto?.usesGlobalPolicy == true } }
    }

    @Test
    fun dismissingTheNoticeAcknowledgesTheAlgorithmsWithoutChangingPolicy() {
        val policy = HostCryptoConfig(preset = "CUSTOM", kex = "curve25519-sha256")
        preferences.writeGlobalCryptoPolicy(policy)
        preferences.edit {
            putStringSet("acknowledgedSshDefaultAlgorithms", setOf("KEX:curve25519-sha256"))
        }
        rule.setContent {
            ConnectBotTheme {
                ConnectBotNavHost(rememberNavController(), onNavigateToConsole = {})
            }
        }

        val title = text(R.string.crypto_policy_notice_title)
        awaitText(title)
        rule.onNodeWithText(text(R.string.button_ok), substring = false).performClick()
        rule.onNodeWithText(title).assertDoesNotExist()
        assertEquals(policy, preferences.readGlobalCryptoPolicy())
        assertTrue(preferences.getStringSet("acknowledgedSshDefaultAlgorithms", null)!!.size > 1)
    }

    @Test
    fun globalPreferencesRoundTripAllCustomFieldsAndClearOptionalValues() {
        val custom = HostCryptoConfig(
            preset = "CUSTOM",
            kex = "curve25519-sha256",
            cipher = "aes256-ctr",
            mac = "hmac-sha2-256-etm@openssh.com",
            hostKey = "ssh-ed25519",
            pubkey = "rsa-sha2-512",
            minimumRsaBits = 3072,
            minimumDhBits = 4096,
        )
        assertEquals(HostCryptoConfig(), preferences.readGlobalCryptoPolicy())
        preferences.writeGlobalCryptoPolicy(custom)
        assertEquals(custom, preferences.readGlobalCryptoPolicy())
        preferences.writeGlobalCryptoPolicy(HostCryptoConfig(preset = "FIPS"))
        assertEquals(HostCryptoConfig(preset = "FIPS"), preferences.readGlobalCryptoPolicy())
    }

    private fun text(resource: Int, vararg arguments: Any) = rule.activity.getString(resource, *arguments)

    private fun awaitText(label: String) {
        rule.waitUntil(10_000) { rule.onAllNodesWithText(label, substring = false).fetchSemanticsNodes().isNotEmpty() }
    }
}
