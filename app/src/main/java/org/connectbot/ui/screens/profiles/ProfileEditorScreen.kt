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

package org.connectbot.ui.screens.profiles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import org.connectbot.BuildConfig
import org.connectbot.R
import org.connectbot.data.EntityIds
import org.connectbot.data.entity.ColorScheme
import org.connectbot.ui.common.getIconColors
import org.connectbot.ui.common.getLocalizedColorSchemeDescription
import org.connectbot.ui.common.getLocalizedFontDisplayName
import org.connectbot.ui.common.getLocalizedFontWeightName
import org.connectbot.ui.components.EditorScaffold
import org.connectbot.ui.components.FontDownloadProgressDialog
import org.connectbot.ui.screens.keyboard.KeyboardLayoutSelector
import org.connectbot.util.LocalFontProvider
import org.connectbot.util.TerminalFont
import org.connectbot.util.TerminalFontWeight
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditorScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToColors: () -> Unit = {},
    viewModel: ProfileEditorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val keyboardDraft by viewModel.keyboardDraft.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.saveError) {
        uiState.saveError?.let {
            snackbarHostState.showSnackbar(it)
        }
    }

    if (uiState.fontDownloadInProgress) {
        FontDownloadProgressDialog()
    }

    EditorScaffold(
        modifier = modifier,
        title = stringResource(if (uiState.profileId == EntityIds.NONE) R.string.profile_editor_title_new else R.string.profile_editor_title_edit),
        saveContentDescription = stringResource(R.string.profile_editor_save),
        saveVisible = !uiState.isLoading && uiState.hasUnsavedChanges && uiState.name.isNotBlank(),
        confirmDiscard = uiState.hasUnsavedChanges,
        isSaving = uiState.isSaving,
        onNavigateBack = onNavigateBack,
        onSave = { viewModel.save(onNavigateBack) },
        snackbarHostState = snackbarHostState,
    ) { paddingValues ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            ) {
                // Profile Name
                OutlinedTextField(
                    value = uiState.name,
                    onValueChange = { viewModel.updateName(it) },
                    label = { Text(stringResource(R.string.profile_editor_name_label)) },
                    singleLine = true,
                    isError = uiState.saveError != null,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Icon Color Section
                Text(
                    text = stringResource(R.string.profile_editor_section_icon_color),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                IconColorSelector(
                    selectedColor = uiState.iconColor,
                    onSelectColor = { viewModel.updateIconColor(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Color Scheme Section
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.profile_editor_section_color_scheme),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onNavigateToColors) {
                        Icon(
                            Icons.Default.Palette,
                            contentDescription = stringResource(R.string.menu_manage_colors),
                        )
                    }
                }

                ColorSchemeSelector(
                    colorSchemeId = uiState.colorSchemeId,
                    availableSchemes = uiState.availableColorSchemes,
                    onSelectColorScheme = { viewModel.updateColorSchemeId(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = uiState.boldAsBright,
                            role = Role.Switch,
                            onValueChange = viewModel::updateBoldAsBright,
                        )
                        .padding(vertical = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(
                            text = stringResource(R.string.profile_bold_as_bright),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.profile_bold_as_bright_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = uiState.boldAsBright, onCheckedChange = null)
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Font Section
                Text(
                    text = stringResource(R.string.profile_editor_section_font),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                FontFamilySelector(
                    fontFamily = uiState.fontFamily,
                    customFonts = uiState.customFonts,
                    localFonts = uiState.localFonts,
                    onSelectFontFamily = { viewModel.updateFontFamily(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(16.dp))

                FontWeightSelector(
                    fontWeight = uiState.fontWeight,
                    onSelectFontWeight = viewModel::updateFontWeight,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(16.dp))

                FontSizeSelector(
                    fontSize = uiState.fontSize,
                    onFontSizeChange = { viewModel.updateFontSize(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Terminal Section
                Text(
                    text = stringResource(R.string.profile_editor_section_terminal),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                EmulationSelector(
                    emulation = uiState.emulation,
                    customTerminalTypes = uiState.customTerminalTypes,
                    onSelectEmulation = { viewModel.updateEmulation(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(16.dp))

                DelKeySelector(
                    delKey = uiState.delKey,
                    onSelectDelKey = { viewModel.updateDelKey(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(16.dp))

                KeyboardLayoutSelector(
                    selected = uiState.keyboardLayoutId,
                    onSelect = viewModel::updateKeyboardLayoutId,
                    ownerName = uiState.name,
                    pendingDraft = keyboardDraft,
                    onDraft = viewModel::updateKeyboardDraft,
                    showInCard = false,
                )

                Spacer(modifier = Modifier.height(16.dp))

                InlineImagesSelector(
                    inlineImages = uiState.inlineImages,
                    onSelectInlineImages = viewModel::updateInlineImages,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(16.dp))

                EncodingSelector(
                    encoding = uiState.encoding,
                    commonEncodings = viewModel.commonEncodings,
                    allEncodings = viewModel.allEncodings,
                    onSelectEncoding = { viewModel.updateEncoding(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(16.dp))

                ForceSizeSelector(
                    enabled = uiState.forceSizeEnabled,
                    rows = uiState.forceSizeRows,
                    columns = uiState.forceSizeColumns,
                    onEnabledChange = { viewModel.updateForceSizeEnabled(it) },
                    onRowsChange = { viewModel.updateForceSizeRows(it) },
                    onColumnsChange = { viewModel.updateForceSizeColumns(it) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FontFamilySelector(
    fontFamily: String?,
    customFonts: List<String>,
    localFonts: List<Pair<String, String>>,
    onSelectFontFamily: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    // Build options: System Default + preset fonts (if available) + custom fonts + local fonts
    val presetOptions = if (BuildConfig.HAS_DOWNLOADABLE_FONTS) {
        TerminalFont.entries.map { font ->
            val displayName = getLocalizedFontDisplayName(font.name)
            displayName to font.name
        }
    } else {
        listOf(getLocalizedFontDisplayName(TerminalFont.SYSTEM_DEFAULT.name) to TerminalFont.SYSTEM_DEFAULT.name)
    }
    val customOptions = if (BuildConfig.HAS_DOWNLOADABLE_FONTS) {
        customFonts.map { it to TerminalFont.createCustomFontValue(it) }
    } else {
        emptyList()
    }
    val localOptions = localFonts.map { (displayName, fileName) ->
        displayName to LocalFontProvider.createLocalFontValue(fileName)
    }
    val allOptions = presetOptions + customOptions + localOptions

    Column(modifier = modifier) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = getLocalizedFontDisplayName(fontFamily),
                onValueChange = {},
                label = { Text(stringResource(R.string.profile_editor_font_family_title)) },
                readOnly = true,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                allOptions.forEach { (displayName, value) ->
                    DropdownMenuItem(
                        text = { Text(displayName) },
                        onClick = {
                            onSelectFontFamily(value)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FontWeightSelector(
    fontWeight: Int,
    onSelectFontWeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = TerminalFontWeight.availableWeights().map { weight ->
        weight to getLocalizedFontWeightName(weight)
    }
    val effectiveWeight = TerminalFontWeight.effectiveWeight(fontWeight)
    Column(modifier = modifier) {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = options.firstOrNull { it.first == effectiveWeight }?.second ?: options.first().second,
                onValueChange = {},
                label = { Text(stringResource(R.string.profile_font_weight)) },
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (weight, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            onSelectFontWeight(weight)
                            expanded = false
                        },
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.profile_font_weight_summary),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun FontSizeSelector(
    fontSize: Int,
    onFontSizeChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sliderState = rememberSliderState(value = fontSize.toFloat(), trackRange = 6f..30f, steps = 23)
    sliderState.value = fontSize.toFloat()

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.profile_editor_font_size_title, fontSize),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        Slider(
            state = sliderState,
            onValueChange = { onFontSizeChange(it.toInt()) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmulationSelector(
    emulation: String,
    customTerminalTypes: List<String>,
    onSelectEmulation: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val presetOptions = listOf(
        "xterm-256color",
        "xterm",
        "vt100",
        "vt102",
        "vt220",
        "ansi",
        "screen",
        "screen-256color",
        "linux",
        "dumb",
    )

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.pref_emulation_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = emulation,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                presetOptions.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelectEmulation(option)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
                if (customTerminalTypes.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    customTerminalTypes.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            },
                            onClick = {
                                onSelectEmulation(option)
                                expanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DelKeySelector(
    delKey: String,
    onSelectDelKey: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf("del", "backspace")

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.hostpref_delkey_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = delKey,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelectDelKey(option)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InlineImagesSelector(
    inlineImages: String,
    onSelectInlineImages: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = mapOf(
        "off" to stringResource(R.string.inline_images_off),
        "ask" to stringResource(R.string.inline_images_ask),
        "on" to stringResource(R.string.inline_images_on),
    )

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.profile_inline_images),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = options[inlineImages] ?: options.getValue("ask"),
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { (option, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            onSelectInlineImages(option)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EncodingSelector(
    encoding: String,
    commonEncodings: List<String>,
    allEncodings: List<String>,
    onSelectEncoding: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var filterText by remember { mutableStateOf("") }

    val filteredCommon = commonEncodings.filter { it.contains(filterText, ignoreCase = true) }
    val filteredAll = allEncodings.filter { it.contains(filterText, ignoreCase = true) }
    val showDivider = filteredCommon.isNotEmpty() && filteredAll.isNotEmpty()

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.hostpref_encoding_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = {
                if (!it) {
                    filterText = ""
                }
                expanded = it
            },
        ) {
            OutlinedTextField(
                value = if (expanded) filterText else encoding,
                onValueChange = { filterText = it },
                readOnly = !expanded,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    .fillMaxWidth(),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = {
                    filterText = ""
                    expanded = false
                },
            ) {
                filteredCommon.forEach { enc ->
                    DropdownMenuItem(
                        text = { Text(enc) },
                        onClick = {
                            onSelectEncoding(enc)
                            filterText = ""
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
                if (showDivider) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                filteredAll.forEach { enc ->
                    DropdownMenuItem(
                        text = { Text(enc) },
                        onClick = {
                            onSelectEncoding(enc)
                            filterText = ""
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorSchemeSelector(
    colorSchemeId: UUID,
    availableSchemes: List<ColorScheme>,
    onSelectColorScheme: (UUID) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = availableSchemes.find { it.id == colorSchemeId }?.name ?: stringResource(R.string.colorscheme_default),
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                availableSchemes.forEach { scheme ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(scheme.name)
                                val localizedDescription = getLocalizedColorSchemeDescription(scheme)
                                if (localizedDescription.isNotBlank()) {
                                    Text(
                                        text = localizedDescription,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        onClick = {
                            onSelectColorScheme(scheme.id)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconColorSelector(
    selectedColor: String?,
    onSelectColor: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val iconColors = getIconColors()

    // Find the display name for the selected color
    // Check by hex value first (current format), then by English name (legacy format)
    val selectedDisplayName = if (selectedColor == null) {
        stringResource(R.string.profile_icon_color_none)
    } else {
        iconColors.find { it.hexValue.equals(selectedColor, ignoreCase = true) }?.localizedName
            ?: iconColors.find { it.englishName.equals(selectedColor, ignoreCase = true) }?.localizedName
            ?: selectedColor
    }

    Column(modifier = modifier) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = selectedDisplayName,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                // None option
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.profile_icon_color_none)) },
                    onClick = {
                        onSelectColor(null)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
                // Color options
                iconColors.forEach { color ->
                    DropdownMenuItem(
                        text = { Text(color.localizedName) },
                        onClick = {
                            // Always store hex value in database (language-independent)
                            onSelectColor(color.hexValue)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }
}

@Composable
private fun ForceSizeSelector(
    enabled: Boolean,
    rows: Int,
    columns: Int,
    onEnabledChange: (Boolean) -> Unit,
    onRowsChange: (Int) -> Unit,
    onColumnsChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.profile_editor_force_size_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Text(
            text = stringResource(R.string.profile_editor_force_size_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.profile_editor_force_size_enable),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
            )
        }

        if (enabled) {
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = columns.toString(),
                    onValueChange = { value ->
                        value.toIntOrNull()?.let { onColumnsChange(it) }
                    },
                    label = { Text(stringResource(R.string.profile_editor_force_size_columns)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )

                Spacer(modifier = Modifier.width(16.dp))

                OutlinedTextField(
                    value = rows.toString(),
                    onValueChange = { value ->
                        value.toIntOrNull()?.let { onRowsChange(it) }
                    },
                    label = { Text(stringResource(R.string.profile_editor_force_size_rows)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
