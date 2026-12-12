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
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.filters.SdkSuppress
import org.connectbot.data.entity.Host
import org.connectbot.ui.screens.hostlist.HostListScreenContent
import org.connectbot.ui.screens.hostlist.HostListTestTags
import org.connectbot.ui.screens.hostlist.HostListUiState
import org.connectbot.ui.theme.ConnectBotTheme
import org.connectbot.util.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class HostListIconContrastTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @SdkSuppress(minSdkVersion = 34)
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun darkThemeUsesContrastGlyphOnlyForExplicitBrightHostColors() {
        val yellowHost = testHost(1, "yellow", "#FFEB3B")
        val darkHost = testHost(2, "dark", "#0D47A1")
        val defaultHost = testHost(3, "default", null)

        setHostListContent(ThemeMode.DARK, listOf(yellowHost, darkHost, defaultHost))
        saveScreenshot("host-list-icon-contrast-dark.png")

        assertGlyphIsDark(yellowHost)
        assertGlyphIsLight(darkHost)
        assertGlyphIsLight(defaultHost)
    }

    @SdkSuppress(minSdkVersion = 34)
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun lightThemeUsesContrastGlyphForExplicitBrightHostColors() {
        val yellowHost = testHost(1, "yellow", "#FFEB3B")

        setHostListContent(ThemeMode.LIGHT, listOf(yellowHost))
        saveScreenshot("host-list-icon-contrast-light.png")

        assertGlyphIsDark(yellowHost)
    }

    private fun setHostListContent(themeMode: ThemeMode, hosts: List<Host>) {
        rule.setContent {
            ConnectBotTheme(themeMode = themeMode, dynamicColor = false) {
                HostListScreenContent(
                    uiState = HostListUiState(hosts = hosts),
                    onNavigateToConsole = {},
                    onNavigateToEditHost = {},
                    onNavigateToSettings = {},
                    onNavigateToPubkeys = {},
                    onNavigateToPortForwards = {},
                    onNavigateToProfiles = {},
                    onNavigateToHelp = {},
                    onToggleSortOrder = {},
                    onDeleteHost = {},
                    onDuplicateHost = {},
                    onForgetHostKeys = {},
                    onDisconnectHost = {},
                    onDisconnectAll = {},
                )
            }
        }
    }

    private fun assertGlyphIsDark(host: Host) {
        val counts = countLightAndDarkGlyphPixels(host)
        assertTrue(
            "expected a dark glyph on ${host.color}, but light=${counts.first} dark=${counts.second}",
            counts.second > counts.first,
        )
    }

    private fun assertGlyphIsLight(host: Host) {
        val counts = countLightAndDarkGlyphPixels(host)
        assertTrue(
            "expected a light glyph on ${host.color}, but light=${counts.first} dark=${counts.second}",
            counts.first > counts.second,
        )
    }

    @SuppressLint("NewApi") // The native screenshot runs under Robolectric SDK 34.
    private fun countLightAndDarkGlyphPixels(host: Host): Pair<Int, Int> {
        val pixels = rule
            .onNodeWithTag(HostListTestTags.itemIcon(host.id), useUnmergedTree = true)
            .captureToImage()
            .toPixelMap()
        var light = 0
        var dark = 0
        for (x in pixels.width / 4 until pixels.width * 3 / 4) {
            for (y in pixels.height / 4 until pixels.height * 3 / 4) {
                val color = pixels[x, y]
                if (color.alpha < 0.5f) continue
                if (color.red > 0.8f && color.green > 0.8f && color.blue > 0.8f) light++
                if (color.red < 0.2f && color.green < 0.2f && color.blue < 0.2f) dark++
            }
        }
        return light to dark
    }

    @SuppressLint("NewApi") // The native screenshot runs under Robolectric SDK 34.
    private fun saveScreenshot(fileName: String) {
        val screenshot = File("build/reports/host-list-contrast/$fileName")
        screenshot.parentFile!!.mkdirs()
        screenshot.outputStream().use { output ->
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }

    private fun testHost(idSuffix: Long, nickname: String, color: String?): Host = Host(
        id = UUID(0, idSuffix),
        nickname = nickname,
        protocol = "ssh",
        username = "synthetic",
        hostname = "$nickname.invalid",
        port = 22,
        color = color,
    )
}
