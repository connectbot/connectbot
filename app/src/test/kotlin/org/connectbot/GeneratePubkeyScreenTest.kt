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

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.connectbot.ui.screens.generatepubkey.GeneratePubkeyScreen
import org.connectbot.ui.screens.generatepubkey.GeneratePubkeyScreenContent
import org.connectbot.ui.screens.generatepubkey.GeneratePubkeyUiState
import org.connectbot.ui.screens.generatepubkey.KeyType
import org.connectbot.ui.theme.ConnectBotTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class GeneratePubkeyScreenTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltComponentActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun generatePubkeyScreen_displaysTitle() {
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = {})
            }
        }

        composeTestRule
            .onAllNodesWithText("Generate")[0]
            .assertIsDisplayed()
    }

    @Test
    fun generatePubkeyScreen_hasBackButton() {
        var backCalled = false

        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = { backCalled = true })
            }
        }

        composeTestRule
            .onNodeWithContentDescription("Navigate up")
            .performClick()

        assertTrue(backCalled)
    }

    @Test
    fun generatePubkeyScreen_displaysNicknameField() {
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = {})
            }
        }

        composeTestRule
            .onNodeWithText("Nickname:")
            .assertIsDisplayed()
    }

    @Test
    fun generatePubkeyScreen_displaysKeyTypeOptions() {
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = {})
            }
        }

        composeTestRule
            .onNodeWithText("Key type")
            .assertIsDisplayed()

        val resources = composeTestRule.activity.resources
        composeTestRule.onAllNodesWithText(resources.getString(R.string.pubkey_badge_pq_hybrid))[0].assertIsDisplayed()
        composeTestRule.onNodeWithText(resources.getString(R.string.pubkey_badge_deprecated)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun providerStatusAndP384OptionFollowHybridAvailability() {
        val state = mutableStateOf(GeneratePubkeyUiState(checkingKeySupport = true))
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreenContent(
                    uiState = state.value,
                    onNavigateBack = {},
                    onNicknameChange = {},
                    onKeyTypeChange = {},
                    onBitsChange = {},
                    onPassword1Change = {},
                    onPassword2Change = {},
                    onUnlockAtStartupChange = {},
                    onConfirmUseChange = {},
                    onUseBiometricChange = {},
                    onGenerateKey = {},
                    onGatherEntropy = {},
                    onCancelGeneration = {},
                )
            }
        }

        val resources = composeTestRule.activity.resources
        val p384 = composeTestRule.onNodeWithText(resources.getString(R.string.pubkey_type_mldsa87_p384))
        val checking = composeTestRule.onNodeWithText(resources.getString(R.string.pubkey_checking_key_support))
        val unavailable = composeTestRule.onNodeWithText(resources.getString(R.string.pubkey_hybrid_unavailable))
        val recommendation = composeTestRule.onNodeWithText(resources.getString(R.string.pubkey_recommend_hybrid))
        checking.assertIsDisplayed()
        unavailable.assertDoesNotExist()
        recommendation.assertDoesNotExist()
        composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertDoesNotExist()

        composeTestRule.runOnIdle {
            state.value = GeneratePubkeyUiState(keyType = KeyType.EC, bits = 384, minBits = 256, maxBits = 521)
        }

        checking.assertDoesNotExist()
        unavailable.assertIsDisplayed()
        p384.assertDoesNotExist()
        recommendation.performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("NIST P-384").performScrollTo().assertIsDisplayed()

        composeTestRule.runOnIdle {
            state.value = GeneratePubkeyUiState(
                keyType = KeyType.MLDSA87_P384,
                availableHybrids = setOf(KeyType.MLDSA44_ED25519, KeyType.MLDSA87_P384),
                allowBitStrengthChange = false,
            )
        }
        p384.performScrollTo().assertIsDisplayed()
        unavailable.assertDoesNotExist()
        recommendation.assertDoesNotExist()
        composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertDoesNotExist()
    }

    private fun waitForKeySupport() {
        val checking = composeTestRule.activity.getString(R.string.pubkey_checking_key_support)
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText(checking).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun ecdsaShowsHybridAdviceAndWarnsOnlyAtP256() {
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = {})
            }
        }

        waitForKeySupport()
        composeTestRule.onNodeWithText("RSA").performScrollTo().performClick()
        composeTestRule.onNodeWithText("ECDSA").performScrollTo().performClick()
        val resources = composeTestRule.activity.resources
        val warning = resources.getString(R.string.pubkey_warn_ecdsa_p256)
        composeTestRule.onNodeWithText("NIST P-384").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(resources.getString(R.string.pubkey_recommend_hybrid)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(warning).assertDoesNotExist()

        val slider = composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(256f) }
        composeTestRule.onNodeWithText("NIST P-256").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(warning).performScrollTo().assertIsDisplayed()

        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(521f) }
        composeTestRule.onNodeWithText("NIST P-521").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(warning).assertDoesNotExist()
    }

    @Test
    fun rsaWarnsBelow2048Bits() {
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = {})
            }
        }

        waitForKeySupport()
        composeTestRule.onNodeWithText("RSA").performScrollTo().performClick()
        val warning = composeTestRule.activity.getString(R.string.pubkey_warn_rsa_size, 2048)
        composeTestRule.onNodeWithText(warning).assertDoesNotExist()

        val slider = composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(1024f) }
        composeTestRule.onNodeWithText(warning).performScrollTo().assertIsDisplayed()

        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(2048f) }
        composeTestRule.onNodeWithText(warning).assertDoesNotExist()
    }

    @Test
    fun generatePubkeyScreen_rsaSliderSnapsTo1024BitSteps() {
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = {})
            }
        }

        val bitsLabel = composeTestRule.activity.getString(R.string.prompt_bits)
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pubkey_type_rsa))
            .performScrollTo().performClick()
        val slider = composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        composeTestRule.onNodeWithText("$bitsLabel 2048").assertIsDisplayed()

        listOf(
            4104 to 4096,
            3072 to 3072,
            4096 to 4096,
            8192 to 8192,
            1024 to 1024,
            16384 to 16384,
            1032 to 1024,
            16376 to 16384,
        ).forEach { (requested, expected) ->
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(requested.toFloat()) }
            composeTestRule.onNodeWithText("$bitsLabel $expected").assertIsDisplayed()
            slider.assertRangeInfoEquals(ProgressBarRangeInfo(expected.toFloat(), 1024f..16384f, 14))
        }
    }

    @Test
    fun generatePubkeyScreen_sliderUsesSelectedKeyTypeConfiguration() {
        composeTestRule.setContent {
            ConnectBotTheme {
                GeneratePubkeyScreen(onNavigateBack = {})
            }
        }

        val bitsLabel = composeTestRule.activity.getString(R.string.prompt_bits)
        val slider = composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pubkey_type_ecdsa))
            .performScrollTo().performClick()
        val ecRange = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(256f..521f, ecRange.range)
        assertEquals(32, ecRange.steps)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(384f) }
        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pubkey_curve_nist, 384))
            .performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pubkey_type_rsa))
            .performScrollTo().performClick()
        slider.assertRangeInfoEquals(ProgressBarRangeInfo(2048f, 1024f..16384f, 14))
        composeTestRule.onNodeWithText("$bitsLabel 2048").assertIsDisplayed()

        listOf(R.string.pubkey_type_dsa, R.string.pubkey_type_ed25519).forEach { keyTypeLabel ->
            composeTestRule.onNodeWithText(composeTestRule.activity.getString(keyTypeLabel))
                .performScrollTo().performClick()
            slider.assertDoesNotExist()
        }

        composeTestRule.onNodeWithText(composeTestRule.activity.getString(R.string.pubkey_type_rsa))
            .performScrollTo().performClick()
        slider.assertRangeInfoEquals(ProgressBarRangeInfo(2048f, 1024f..16384f, 14))
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(4104f) }
        composeTestRule.onNodeWithText("$bitsLabel 4096").assertIsDisplayed()
        slider.assertRangeInfoEquals(ProgressBarRangeInfo(4096f, 1024f..16384f, 14))
    }
}
