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

package org.connectbot.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import org.connectbot.R
import org.connectbot.data.keyboard.VolumeKeyAction
import org.connectbot.service.KeyboardActions
import org.connectbot.terminal.TerminalKeyCatalog
import org.connectbot.ui.components.TerminalKeyPicker
import org.connectbot.ui.components.defaultKeyLabel

@Composable
internal fun VolumeKeyPreference(title: String, action: VolumeKeyAction, onChange: (VolumeKeyAction) -> Unit) {
    var showEditor by rememberSaveable { mutableStateOf(false) }
    Column {
        ListItem(
            supportingContent = { Text(action.label()) },
            modifier = Modifier.clickable { showEditor = true },
        ) { Text(title) }
        HorizontalDivider()
        if (showEditor) {
            val initialKey = action as? VolumeKeyAction.Key
            var preset by rememberSaveable { mutableStateOf(action as? VolumeKeyAction.Preset) }
            var target by rememberSaveable { mutableStateOf(initialKey?.target ?: "tab") }
            var modifiers by rememberSaveable { mutableIntStateOf(KeyboardActions.terminalModifiers(initialKey?.modifiers.orEmpty())) }

            AlertDialog(
                onDismissRequest = { showEditor = false },
                title = { Text(title) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Column(Modifier.selectableGroup()) {
                            (VolumeKeyAction.Preset.entries + listOf(null)).forEach { option ->
                                val selected = preset == option
                                ListItem(
                                    leadingContent = { RadioButton(selected = selected, onClick = null) },
                                    modifier = Modifier.selectable(selected, role = Role.RadioButton) { preset = option },
                                ) { Text(option?.label() ?: stringResource(R.string.keyboard_key_type)) }
                            }
                        }
                        if (preset == null) {
                            TerminalKeyPicker(target, modifiers, onKeyChange = { target = it.target }, onModifiersChange = { modifiers = it })
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onChange(preset ?: VolumeKeyAction.Key(target, KeyboardActions.modifierNames(modifiers)))
                        showEditor = false
                    }) { Text(stringResource(R.string.keyboard_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { showEditor = false }) { Text(stringResource(R.string.keyboard_cancel)) }
                },
            )
        }
    }
}

@Composable
private fun VolumeKeyAction.label(): String = when (this) {
    VolumeKeyAction.Preset.SYSTEM_VOLUME -> stringResource(R.string.pref_volume_system_action)
    VolumeKeyAction.Preset.INCREASE_FONT_SIZE -> stringResource(R.string.increase_font_size)
    VolumeKeyAction.Preset.DECREASE_FONT_SIZE -> stringResource(R.string.decrease_font_size)
    VolumeKeyAction.Preset.CTRL -> stringResource(R.string.button_key_ctrl)
    VolumeKeyAction.Preset.ALT -> stringResource(R.string.button_key_alt)
    VolumeKeyAction.Preset.SHIFT -> stringResource(R.string.automation_key_shift)
    is VolumeKeyAction.Key -> defaultKeyLabel(requireNotNull(TerminalKeyCatalog.byTarget(target)), KeyboardActions.terminalModifiers(modifiers))
}
