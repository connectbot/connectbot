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

package org.connectbot.data.keyboard

import android.content.SharedPreferences
import org.connectbot.util.PreferenceConstants

enum class VolumeButton(val preferenceKey: String, val fontSizeAction: VolumeKeyAction.Preset) {
    UP("volume_up_action", VolumeKeyAction.Preset.INCREASE_FONT_SIZE),
    DOWN("volume_down_action", VolumeKeyAction.Preset.DECREASE_FONT_SIZE),
}

sealed interface VolumeKeyAction {
    enum class Preset(val id: String) : VolumeKeyAction {
        SYSTEM_VOLUME("system_volume"),
        INCREASE_FONT_SIZE("increase_font_size"),
        DECREASE_FONT_SIZE("decrease_font_size"),
        CTRL("ctrl"),
        ALT("alt"),
        SHIFT("shift"),
    }

    data class Key(val target: String, val modifiers: List<String>) : VolumeKeyAction

    val repeatsOnHold: Boolean
        get() = when (this) {
            Preset.INCREASE_FONT_SIZE, Preset.DECREASE_FONT_SIZE -> true
            is Key -> target.startsWith("arrow_")
            else -> false
        }

    fun encode(): String = when (this) {
        is Preset -> id
        is Key -> MacroFormat.encode(listOf(MacroAction.Key(key = target, modifiers = modifiers)))
    }
}

fun SharedPreferences.volumeKeyAction(button: VolumeButton): VolumeKeyAction {
    getString(button.preferenceKey, null)?.let { stored ->
        VolumeKeyAction.Preset.entries.firstOrNull { it.id == stored }?.let { return it }
        val action = runCatching { MacroFormat.decode(stored).singleOrNull() as? MacroAction.Key }.getOrNull()
        action?.key?.let { return VolumeKeyAction.Key(it, action.modifiers) }
    }
    return if (getBoolean(PreferenceConstants.VOLUME_FONT, true)) button.fontSizeAction else VolumeKeyAction.Preset.SYSTEM_VOLUME
}
