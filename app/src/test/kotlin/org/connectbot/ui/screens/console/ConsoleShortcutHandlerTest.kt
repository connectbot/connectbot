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

package org.connectbot.ui.screens.console

import android.content.Context
import androidx.compose.ui.input.key.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.connectbot.data.keyboard.VolumeButton
import org.connectbot.data.keyboard.VolumeKeyAction
import org.connectbot.data.keyboard.volumeKeyAction
import org.connectbot.util.PreferenceConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import android.view.KeyEvent as AndroidKeyEvent

@RunWith(AndroidJUnit4::class)
class ConsoleShortcutHandlerTest {
    @Test
    fun handleConsoleShortcut_invokesCtrlShiftActions() {
        val callbacks = ShortcutCallbacks()

        assertTrue(callbacks.handle(keyDown(AndroidKeyEvent.KEYCODE_C, CTRL_SHIFT_META_STATE)))
        assertEquals(1, callbacks.copyCount)

        assertTrue(callbacks.handle(keyDown(AndroidKeyEvent.KEYCODE_V, CTRL_SHIFT_META_STATE)))
        assertEquals(1, callbacks.pasteCount)

        assertTrue(callbacks.handle(keyDown(AndroidKeyEvent.KEYCODE_EQUALS, CTRL_SHIFT_META_STATE)))
        assertEquals(1, callbacks.increaseCount)

        assertTrue(callbacks.handle(keyDown(AndroidKeyEvent.KEYCODE_MINUS, CTRL_SHIFT_META_STATE)))
        assertEquals(1, callbacks.decreaseCount)
    }

    @Test
    fun volumeActionsConsumePressesAndReleasesAndOnlyRepeatWhereSupported() {
        val actions = mutableListOf<VolumeKeyAction>()
        val tab = VolumeKeyAction.Key("tab", emptyList())
        fun handle(event: KeyEvent) = handleVolumeKey(
            event,
            { if (it == VolumeButton.UP) VolumeKeyAction.Preset.INCREASE_FONT_SIZE else tab },
            actions::add,
        )

        assertTrue(handle(keyDown(AndroidKeyEvent.KEYCODE_VOLUME_UP)))
        assertTrue(handle(composeKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_VOLUME_UP, 0, repeatCount = 1)))
        assertTrue(handle(keyUp(AndroidKeyEvent.KEYCODE_VOLUME_UP)))
        assertTrue(handle(keyDown(AndroidKeyEvent.KEYCODE_VOLUME_DOWN)))
        assertTrue(handle(composeKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_VOLUME_DOWN, 0, repeatCount = 1)))
        assertTrue(handle(keyUp(AndroidKeyEvent.KEYCODE_VOLUME_DOWN)))
        assertEquals(listOf(VolumeKeyAction.Preset.INCREASE_FONT_SIZE, VolumeKeyAction.Preset.INCREASE_FONT_SIZE, tab), actions)
    }

    @Test
    fun stickyCtrlRunsOnceAndSystemVolumePassesThrough() {
        val actions = mutableListOf<VolumeKeyAction>()
        fun handle(event: KeyEvent) = handleVolumeKey(
            event,
            { if (it == VolumeButton.UP) VolumeKeyAction.Preset.CTRL else VolumeKeyAction.Preset.SYSTEM_VOLUME },
            actions::add,
        )

        assertTrue(handle(keyDown(AndroidKeyEvent.KEYCODE_VOLUME_UP)))
        assertTrue(handle(composeKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_VOLUME_UP, 0, repeatCount = 1)))
        assertTrue(handle(keyUp(AndroidKeyEvent.KEYCODE_VOLUME_UP)))
        assertFalse(handle(keyDown(AndroidKeyEvent.KEYCODE_VOLUME_DOWN)))
        assertFalse(handle(keyUp(AndroidKeyEvent.KEYCODE_VOLUME_DOWN)))
        assertFalse(handle(keyDown(AndroidKeyEvent.KEYCODE_A)))
        assertEquals(listOf(VolumeKeyAction.Preset.CTRL), actions)
    }

    @Test
    fun unsetBindingsUseLegacyPreferenceAndEachButtonCanBeSavedIndependently() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("volume-key-actions-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        assertEquals(VolumeKeyAction.Preset.INCREASE_FONT_SIZE, prefs.volumeKeyAction(VolumeButton.UP))
        assertEquals(VolumeKeyAction.Preset.DECREASE_FONT_SIZE, prefs.volumeKeyAction(VolumeButton.DOWN))

        prefs.edit().putBoolean(PreferenceConstants.VOLUME_FONT, false).commit()
        assertEquals(VolumeKeyAction.Preset.SYSTEM_VOLUME, prefs.volumeKeyAction(VolumeButton.UP))
        assertEquals(VolumeKeyAction.Preset.SYSTEM_VOLUME, prefs.volumeKeyAction(VolumeButton.DOWN))

        val shiftTab = VolumeKeyAction.Key("tab", listOf("shift"))
        prefs.edit().putString(VolumeButton.DOWN.preferenceKey, shiftTab.encode()).commit()
        assertEquals(VolumeKeyAction.Preset.SYSTEM_VOLUME, prefs.volumeKeyAction(VolumeButton.UP))
        assertEquals(shiftTab, prefs.volumeKeyAction(VolumeButton.DOWN))
        prefs.edit().putString(VolumeButton.UP.preferenceKey, VolumeKeyAction.Preset.CTRL.encode()).commit()
        assertEquals(VolumeKeyAction.Preset.CTRL, prefs.volumeKeyAction(VolumeButton.UP))
        assertEquals(shiftTab, prefs.volumeKeyAction(VolumeButton.DOWN))
    }

    @Test
    fun invalidBindingsFallBackAndArrowsRepeat() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("invalid-volume-key-actions-test", Context.MODE_PRIVATE)
        prefs.edit().putString(VolumeButton.UP.preferenceKey, "unsupported action").commit()
        assertEquals(VolumeKeyAction.Preset.INCREASE_FONT_SIZE, prefs.volumeKeyAction(VolumeButton.UP))

        val arrow = VolumeKeyAction.Key("arrow_left", emptyList())
        val actions = mutableListOf<VolumeKeyAction>()
        assertTrue(handleVolumeKey(composeKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_VOLUME_UP, 0, repeatCount = 1), { arrow }, actions::add))
        assertEquals(listOf(arrow), actions)
    }

    @Test
    fun handleConsoleShortcut_ignoresKeyUpEvents() {
        val callbacks = ShortcutCallbacks()

        assertFalse(callbacks.handle(keyUp(AndroidKeyEvent.KEYCODE_C, CTRL_SHIFT_META_STATE)))
        callbacks.assertNoActions()
    }

    @Test
    fun handleConsoleShortcut_ignoresIncompleteModifiersAndUnrelatedKeys() {
        val callbacks = ShortcutCallbacks()

        assertFalse(callbacks.handle(keyDown(AndroidKeyEvent.KEYCODE_C, AndroidKeyEvent.META_CTRL_ON)))
        assertFalse(callbacks.handle(keyDown(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_SHIFT_ON)))
        assertFalse(callbacks.handle(keyDown(AndroidKeyEvent.KEYCODE_A, CTRL_SHIFT_META_STATE)))
        callbacks.assertNoActions()
    }

    private class ShortcutCallbacks {
        var copyCount = 0
        var pasteCount = 0
        var increaseCount = 0
        var decreaseCount = 0

        fun handle(keyEvent: KeyEvent): Boolean = handleConsoleShortcut(
            keyEvent = keyEvent,
            copySelection = { copyCount++ },
            pasteClipboardContents = { pasteCount++ },
            increaseFontSize = { increaseCount++ },
            decreaseFontSize = { decreaseCount++ },
        )

        fun assertNoActions() {
            assertEquals(0, copyCount)
            assertEquals(0, pasteCount)
            assertEquals(0, increaseCount)
            assertEquals(0, decreaseCount)
        }
    }

    private companion object {
        const val CTRL_SHIFT_META_STATE = AndroidKeyEvent.META_CTRL_ON or AndroidKeyEvent.META_SHIFT_ON

        fun keyDown(keyCode: Int, metaState: Int = 0): KeyEvent = composeKeyEvent(AndroidKeyEvent.ACTION_DOWN, keyCode, metaState)

        fun keyUp(keyCode: Int, metaState: Int = 0): KeyEvent = composeKeyEvent(AndroidKeyEvent.ACTION_UP, keyCode, metaState)

        fun composeKeyEvent(action: Int, keyCode: Int, metaState: Int, repeatCount: Int = 0): KeyEvent = KeyEvent(AndroidKeyEvent(0L, 0L, action, keyCode, repeatCount, metaState))
    }
}
