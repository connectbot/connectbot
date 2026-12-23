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

package org.connectbot.ui.screens.generatepubkey

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import org.connectbot.R
import org.connectbot.ui.PreviewScreen
import org.connectbot.ui.theme.ConnectBotTheme

private const val MIN_RECOMMENDED_RSA_BITS = 2048
private const val ADVICE_ANIMATION_DURATION_MILLIS = 180

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeneratePubkeyScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GeneratePubkeyViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    GeneratePubkeyScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onNicknameChange = viewModel::updateNickname,
        onKeyTypeChange = viewModel::updateKeyType,
        onBitsChange = viewModel::updateBits,
        onPassword1Change = viewModel::updatePassword1,
        onPassword2Change = viewModel::updatePassword2,
        onUnlockAtStartupChange = viewModel::updateUnlockAtStartup,
        onConfirmUseChange = viewModel::updateConfirmUse,
        onUseBiometricChange = viewModel::updateUseBiometric,
        onGenerateKey = { viewModel.generateKey(onSuccess = onNavigateBack) },
        onGatherEntropy = viewModel::onEntropyGathered,
        onCancelGeneration = {
            viewModel.cancelGeneration()
            onNavigateBack()
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeneratePubkeyScreenContent(
    uiState: GeneratePubkeyUiState,
    onNavigateBack: () -> Unit,
    onNicknameChange: (String) -> Unit,
    onKeyTypeChange: (KeyType) -> Unit,
    onBitsChange: (Int) -> Unit,
    onPassword1Change: (String) -> Unit,
    onPassword2Change: (String) -> Unit,
    onUnlockAtStartupChange: (Boolean) -> Unit,
    onConfirmUseChange: (Boolean) -> Unit,
    onUseBiometricChange: (Boolean) -> Unit,
    onGenerateKey: () -> Unit,
    onGatherEntropy: (ByteArray?) -> Unit,
    onCancelGeneration: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_pubkey_generate)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.button_navigate_up))
                    }
                },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .imePadding(),
        ) {
            // Nickname
            OutlinedTextField(
                value = uiState.nickname,
                onValueChange = onNicknameChange,
                label = { Text(stringResource(R.string.prompt_nickname)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = uiState.nicknameExists,
                supportingText = if (uiState.nicknameExists) {
                    { Text(stringResource(R.string.pubkey_nickname_exists)) }
                } else {
                    null
                },
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Key Type Selection
            Text(
                text = stringResource(R.string.pubkey_editor_key_type_label),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))

            KeyTypeOption(
                label = stringResource(R.string.pubkey_type_mldsa44_ed25519),
                selected = uiState.keyType == KeyType.MLDSA44_ED25519,
                onClick = { onKeyTypeChange(KeyType.MLDSA44_ED25519) },
                enabled = KeyType.MLDSA44_ED25519 in uiState.availableHybrids,
                badge = stringResource(R.string.pubkey_badge_pq_hybrid),
            )
            if (KeyType.MLDSA87_P384 in uiState.availableHybrids) {
                KeyTypeOption(
                    label = stringResource(R.string.pubkey_type_mldsa87_p384),
                    selected = uiState.keyType == KeyType.MLDSA87_P384,
                    onClick = { onKeyTypeChange(KeyType.MLDSA87_P384) },
                    badge = stringResource(R.string.pubkey_badge_pq_hybrid),
                )
            }
            if (uiState.checkingKeySupport || uiState.availableHybrids.isEmpty()) {
                val status = if (uiState.checkingKeySupport) {
                    R.string.pubkey_checking_key_support
                } else {
                    R.string.pubkey_hybrid_unavailable
                }
                Text(
                    text = stringResource(status),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            KeyTypeOption(
                label = stringResource(R.string.pubkey_type_ecdsa),
                selected = !uiState.checkingKeySupport && uiState.keyType == KeyType.EC,
                onClick = { onKeyTypeChange(KeyType.EC) },
                enabled = !uiState.checkingKeySupport && uiState.ecdsaAvailable,
            )
            KeyTypeOption(
                label = stringResource(R.string.pubkey_type_ed25519),
                selected = !uiState.checkingKeySupport && uiState.keyType == KeyType.ED25519,
                onClick = { onKeyTypeChange(KeyType.ED25519) },
                enabled = !uiState.checkingKeySupport,
            )
            KeyTypeOption(
                label = stringResource(R.string.pubkey_type_rsa),
                selected = !uiState.checkingKeySupport && uiState.keyType == KeyType.RSA,
                onClick = { onKeyTypeChange(KeyType.RSA) },
                enabled = !uiState.checkingKeySupport,
            )
            KeyTypeOption(
                label = stringResource(R.string.pubkey_type_dsa),
                selected = !uiState.checkingKeySupport && uiState.keyType == KeyType.DSA,
                onClick = { onKeyTypeChange(KeyType.DSA) },
                enabled = !uiState.checkingKeySupport,
                badge = stringResource(R.string.pubkey_badge_deprecated),
            )

            KeyGenerationAdvice(
                visible = !uiState.checkingKeySupport && !uiState.keyType.isHybrid,
                message = stringResource(R.string.pubkey_recommend_hybrid),
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Bit Strength
            if (!uiState.checkingKeySupport && uiState.allowBitStrengthChange) {
                val stepSize = if (uiState.keyType == KeyType.RSA) 1024 else 8
                val steps = ((uiState.maxBits - uiState.minBits) / stepSize) - 1
                val sliderState = key(uiState.keyType, uiState.minBits, uiState.maxBits, steps) {
                    rememberSliderState(
                        value = uiState.bits.toFloat(),
                        trackRange = uiState.minBits.toFloat()..uiState.maxBits.toFloat(),
                        steps = steps,
                    )
                }
                sliderState.value = uiState.bits.toFloat()
                val sizeLabel = if (uiState.keyType == KeyType.EC) {
                    stringResource(R.string.pubkey_curve_nist, uiState.bits)
                } else {
                    "${stringResource(R.string.prompt_bits)} ${uiState.bits}"
                }
                Text(text = sizeLabel, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Slider(
                    state = sliderState,
                    onValueChange = { onBitsChange(it.toInt()) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            KeyGenerationAdvice(
                visible = !uiState.checkingKeySupport && uiState.keyType == KeyType.EC && uiState.bits == 256,
                message = stringResource(R.string.pubkey_warn_ecdsa_p256),
                modifier = Modifier.padding(bottom = 16.dp),
            )
            KeyGenerationAdvice(
                visible = !uiState.checkingKeySupport && uiState.keyType == KeyType.RSA && uiState.bits < MIN_RECOMMENDED_RSA_BITS,
                message = stringResource(R.string.pubkey_warn_rsa_size, MIN_RECOMMENDED_RSA_BITS),
                modifier = Modifier.padding(bottom = 16.dp),
            )

            // Biometric Protection Option
            if (uiState.biometricAvailable && uiState.keyTypeSupportsBiometric) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUseBiometricChange(!uiState.useBiometric) }
                        .padding(vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = null,
                        tint = if (uiState.useBiometric) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pubkey_biometric_protection),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.pubkey_biometric_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiState.useBiometric,
                        onCheckedChange = onUseBiometricChange,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Show biometric not enrolled warning
            if (uiState.biometricNotEnrolled && uiState.keyTypeSupportsBiometric) {
                Text(
                    text = stringResource(R.string.pubkey_biometric_not_enrolled),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }

            // Show key type warning for biometric
            if (!uiState.keyTypeSupportsBiometric && uiState.biometricAvailable) {
                Text(
                    text = stringResource(R.string.pubkey_biometric_key_type_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }

            // Password (only shown when not using biometric)
            if (!uiState.useBiometric) {
                OutlinedTextField(
                    value = uiState.password1,
                    onValueChange = onPassword1Change,
                    label = { Text(stringResource(R.string.prompt_password)) },
                    supportingText = { Text(stringResource(R.string.prompt_password_can_be_blank)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = uiState.password2,
                    onValueChange = onPassword2Change,
                    label = { Text("${stringResource(R.string.prompt_password)} ${stringResource(R.string.prompt_again)}") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = uiState.passwordMismatch,
                )
                if (uiState.passwordMismatch) {
                    Text(
                        text = stringResource(R.string.alert_passwords_do_not_match_msg),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }

            // Options
            // Load on start is disabled for biometric keys
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !uiState.useBiometric) {
                        onUnlockAtStartupChange(!uiState.unlockAtStartup)
                    },
            ) {
                Checkbox(
                    checked = uiState.unlockAtStartup,
                    onCheckedChange = onUnlockAtStartupChange,
                    enabled = !uiState.useBiometric,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.pubkey_load_on_start),
                    color = if (uiState.useBiometric) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onConfirmUseChange(!uiState.confirmUse)
                    },
            ) {
                Checkbox(
                    checked = uiState.confirmUse,
                    onCheckedChange = onConfirmUseChange,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.pubkey_confirm_use))
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (uiState.generationFailed) {
                Text(
                    text = stringResource(R.string.pubkey_generation_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // Generate Button
            Button(
                onClick = onGenerateKey,
                enabled = uiState.canGenerate,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.pubkey_generate))
            }
        }
    }

    // Show entropy dialog when needed
    if (uiState.showEntropyDialog) {
        EntropyGatherDialog(
            onGatherEntropy = onGatherEntropy,
            onDismiss = onCancelGeneration,
        )
    }

    // Show progress dialog when generating
    if (uiState.isGenerating) {
        GeneratingKeyDialog()
    }
}

@Composable
private fun KeyTypeOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    badge: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 4.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
        )
        Spacer(modifier = Modifier.width(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
            if (badge != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyGenerationAdvice(visible: Boolean, message: String, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(ADVICE_ANIMATION_DURATION_MILLIS), expandFrom = Alignment.Top) +
            fadeIn(tween(ADVICE_ANIMATION_DURATION_MILLIS)),
        exit = shrinkVertically(tween(ADVICE_ANIMATION_DURATION_MILLIS), shrinkTowards = Alignment.Top) +
            fadeOut(tween(ADVICE_ANIMATION_DURATION_MILLIS)),
    ) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(text = message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@PreviewScreen
@Composable
private fun GeneratePubkeyScreenEmptyPreview() {
    ConnectBotTheme {
        GeneratePubkeyScreenContent(
            uiState = GeneratePubkeyUiState(),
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

@PreviewScreen
@Composable
private fun GeneratePubkeyScreenFilledPreview() {
    ConnectBotTheme {
        GeneratePubkeyScreenContent(
            uiState = GeneratePubkeyUiState(
                nickname = "work-laptop",
                keyType = KeyType.RSA,
                bits = 4096,
                password1 = "password123",
                password2 = "password123",
                unlockAtStartup = true,
                confirmUse = false,
            ),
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

@PreviewScreen
@Composable
private fun GeneratePubkeyScreenPasswordMismatchPreview() {
    ConnectBotTheme {
        GeneratePubkeyScreenContent(
            uiState = GeneratePubkeyUiState(
                nickname = "home-server",
                keyType = KeyType.ED25519,
                password1 = "password123",
                password2 = "password456",
                unlockAtStartup = false,
                confirmUse = true,
            ),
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

@PreviewScreen
@Composable
private fun GeneratePubkeyScreenBiometricPreview() {
    ConnectBotTheme {
        GeneratePubkeyScreenContent(
            uiState = GeneratePubkeyUiState(
                nickname = "biometric-key",
                keyType = KeyType.RSA,
                bits = 4096,
                useBiometric = true,
                biometricAvailable = true,
                confirmUse = true,
            ),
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
