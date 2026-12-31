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

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.connectbot.data.entity.PortForward
import org.connectbot.ui.screens.portforwardlist.PortForwardListScreen
import org.connectbot.ui.screens.portforwardlist.PortForwardListScreenContent
import org.connectbot.ui.screens.portforwardlist.PortForwardListUiState
import org.connectbot.ui.theme.ConnectBotTheme
import org.connectbot.util.HostConstants
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PortForwardListScreenTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltComponentActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun portForwardListScreen_displaysTitle() {
        composeTestRule.setContent {
            ConnectBotTheme {
                PortForwardListScreen(onNavigateBack = {})
            }
        }

        composeTestRule
            .onNodeWithText("Port forwards")
            .assertIsDisplayed()
    }

    @Test
    fun portForwardListScreen_hasBackButton() {
        var backCalled = false

        composeTestRule.setContent {
            ConnectBotTheme {
                PortForwardListScreen(onNavigateBack = { backCalled = true })
            }
        }

        composeTestRule
            .onNodeWithContentDescription("Navigate up")
            .performClick()

        assertTrue(backCalled)
    }

    @Test
    fun portForwardListScreen_hasAddButton() {
        composeTestRule.setContent {
            ConnectBotTheme {
                PortForwardListScreen(onNavigateBack = {})
            }
        }

        composeTestRule
            .onNodeWithContentDescription("Create port forward")
            .assertIsDisplayed()
    }

    @Test
    fun portForwardListScreen_showsIpv6DestinationInBrackets() {
        val forward = PortForward(
            hostId = UUID(0, 1),
            nickname = "SSH over IPv6",
            type = HostConstants.PORTFORWARD_LOCAL,
            sourcePort = 2222,
            destAddr = "::1",
            destPort = 22,
        )
        composeTestRule.setContent {
            ConnectBotTheme {
                PortForwardListScreenContent(
                    uiState = PortForwardListUiState(portForwards = listOf(forward)),
                    onNavigateBack = {},
                    onDeletePortForward = {},
                    onEnablePortForward = {},
                    onDisablePortForward = {},
                )
            }
        }

        composeTestRule
            .onNodeWithText("2222 → [::1]:22")
            .assertIsDisplayed()
    }

    @Test
    fun portForwardListScreen_emptyState_displaysMessage() {
        composeTestRule.setContent {
            ConnectBotTheme {
                PortForwardListScreen(onNavigateBack = {})
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithText("No port forwards configured.", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule
            .onNodeWithText("No port forwards configured.", useUnmergedTree = true)
            .assertExists()
    }
}
