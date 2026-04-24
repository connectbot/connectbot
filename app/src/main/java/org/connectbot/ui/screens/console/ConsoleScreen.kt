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

package org.connectbot.ui.screens.console

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.preference.PreferenceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.connectbot.R
import org.connectbot.data.entity.Host
import org.connectbot.data.keyboard.VolumeButton
import org.connectbot.data.keyboard.VolumeKeyAction
import org.connectbot.data.keyboard.volumeKeyAction
import org.connectbot.service.AuthBanner
import org.connectbot.service.DisconnectReason
import org.connectbot.service.KeyboardActions
import org.connectbot.service.PromptRequest
import org.connectbot.service.PromptResponse
import org.connectbot.service.TerminalBridge
import org.connectbot.service.descriptionResource
import org.connectbot.terminal.ComposeController
import org.connectbot.terminal.ImeShortcutInputMode
import org.connectbot.terminal.ProgressState
import org.connectbot.terminal.SelectionController
import org.connectbot.terminal.Terminal
import org.connectbot.terminal.TerminalAccessibilityOptions
import org.connectbot.terminal.TerminalDimensions
import org.connectbot.ui.LoadingScreen
import org.connectbot.ui.LocalTerminalManager
import org.connectbot.ui.components.AuthBannerDialog
import org.connectbot.ui.components.ConnectionInfoDialog
import org.connectbot.ui.components.Fido2NfcTapOverlay
import org.connectbot.ui.components.FloatingTextInputDialog
import org.connectbot.ui.components.InlinePrompt
import org.connectbot.ui.components.ResizeDialog
import org.connectbot.ui.components.TerminalKeyboard
import org.connectbot.ui.components.UrlScanDialog
import org.connectbot.ui.screens.keyboard.ConsoleKeyboardSettings
import org.connectbot.ui.screens.keyboard.KeyboardWorkflowDialog
import org.connectbot.ui.theme.terminal
import org.connectbot.util.PreferenceConstants
import org.connectbot.util.UrlUtils
import org.connectbot.util.rememberTerminalTypefaceResultFromStoredValue
import org.connectbot.util.terminalTypefaceWithWeight
import timber.log.Timber
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Check if a hardware keyboard is currently attached to the device.
 * Detects QWERTY and 12-key hardware keyboards, including Bluetooth keyboards.
 */
@Composable
private fun rememberHasHardwareKeyboard(): Boolean {
    val configuration = LocalConfiguration.current

    return remember(configuration) {
        val keyboardType = configuration.keyboard
        keyboardType == Configuration.KEYBOARD_QWERTY ||
            keyboardType == Configuration.KEYBOARD_12KEY
    }
}

@VisibleForTesting
const val AUTO_HIDE_DELAY_MS = 3000L

internal object ConsoleTestTags {
    const val AUTH_BANNER_MESSAGE = "auth_banner_message"
}

private const val FONT_SIZE_NOTICE_TIMEOUT_MS = 5_000L

private data class FontSizeNoticeState(
    val profile: TerminalBridge.ActiveProfile?,
    val size: Int,
    val revision: Int,
)

@Composable
internal fun FontSizeNotice(
    size: Int,
    dimensions: TerminalDimensions?,
    canSave: Boolean,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detailsDescription = if (dimensions != null) {
        stringResource(R.string.console_font_size_dimensions_description, size, dimensions.columns, dimensions.rows)
    } else {
        stringResource(R.string.console_font_size_current_description, size)
    }
    val saveDescription = stringResource(R.string.console_font_size_save_description)
    Surface(
        modifier = modifier.widthIn(max = 320.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (dimensions != null) {
                        stringResource(R.string.console_font_size_dimensions, size, dimensions.columns, dimensions.rows)
                    } else {
                        stringResource(R.string.console_font_size_current, size)
                    },
                    modifier = Modifier.semantics { contentDescription = detailsDescription },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(if (canSave) R.string.console_font_size_shared_profile else R.string.console_font_size_profile_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(
                onClick = onSave,
                enabled = canSave,
                modifier = Modifier.semantics { contentDescription = saveDescription },
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.console_font_size_save))
            }
        }
    }
}

internal fun handleConsoleShortcut(
    keyEvent: KeyEvent,
    copySelection: () -> Unit,
    pasteClipboardContents: () -> Unit,
    increaseFontSize: () -> Unit,
    decreaseFontSize: () -> Unit,
): Boolean {
    if (keyEvent.type != KeyEventType.KeyDown) return false

    return when {
        // Ctrl+Shift+C: copy selection
        keyEvent.key == Key.C && keyEvent.isCtrlPressed && keyEvent.isShiftPressed -> {
            copySelection()
            true
        }

        // Ctrl+Shift+V: paste clipboard content
        keyEvent.key == Key.V && keyEvent.isCtrlPressed && keyEvent.isShiftPressed -> {
            pasteClipboardContents()
            true
        }

        // Ctrl+Shift+= (Ctrl++): increase font size
        keyEvent.isCtrlPressed && keyEvent.isShiftPressed && keyEvent.key == Key.Equals -> {
            increaseFontSize()
            true
        }

        // Ctrl+Shift+-: decrease font size
        keyEvent.isCtrlPressed && keyEvent.isShiftPressed && keyEvent.key == Key.Minus -> {
            decreaseFontSize()
            true
        }

        else -> false
    }
}

internal fun handleVolumeKey(
    event: KeyEvent,
    actionFor: (VolumeButton) -> VolumeKeyAction,
    performAction: (VolumeKeyAction) -> Unit,
): Boolean {
    val button = when (event.key) {
        Key.VolumeUp -> VolumeButton.UP
        Key.VolumeDown -> VolumeButton.DOWN
        else -> return false
    }
    val action = actionFor(button)
    if (action == VolumeKeyAction.Preset.SYSTEM_VOLUME) return false
    return when (event.type) {
        KeyEventType.KeyDown -> {
            if (event.nativeKeyEvent.repeatCount == 0 || action.repeatsOnHold) performAction(action)
            true
        }

        KeyEventType.KeyUp -> true

        else -> false
    }
}

@VisibleForTesting
internal fun sessionSwipeTarget(
    currentIndex: Int,
    sessionCount: Int,
    dragX: Float,
    dragY: Float,
    viewportWidth: Int,
    touchSlop: Float,
    selectionActive: Boolean = false,
): Int? {
    if (selectionActive || sessionCount < 2 || viewportWidth <= 0) {
        return null
    }

    val minimumSwipeDistance = max(touchSlop * 3f, viewportWidth * 0.18f)
    if (abs(dragX) < minimumSwipeDistance || abs(dragX) < abs(dragY) * 1.5f) {
        return null
    }

    val targetIndex = if (dragX < 0f) {
        (currentIndex + 1).coerceAtMost(sessionCount - 1)
    } else {
        (currentIndex - 1).coerceAtLeast(0)
    }

    return targetIndex.takeIf { it != currentIndex }
}

@VisibleForTesting
internal fun shouldRecordSoftwareKeyboardDismissal(
    hasImeBeenVisible: Boolean,
    systemImeVisible: Boolean,
    showSoftwareKeyboard: Boolean,
    windowFocused: Boolean,
    anyModalActive: Boolean,
    resizeSuspended: Boolean,
): Boolean = hasImeBeenVisible && !systemImeVisible && showSoftwareKeyboard &&
    windowFocused && !anyModalActive && !resizeSuspended

@VisibleForTesting
internal fun shouldShowSoftwareKeyboardForSessionOpen(
    previousBridgeId: UUID?,
    previousSessionOpen: Boolean,
    currentBridgeId: UUID?,
    sessionOpen: Boolean,
    hasHardwareKeyboard: Boolean,
): Boolean = currentBridgeId != null &&
    currentBridgeId == previousBridgeId &&
    sessionOpen &&
    !previousSessionOpen &&
    !hasHardwareKeyboard

@VisibleForTesting
internal fun shouldPreserveSoftwareKeyboardForBridgeChange(
    previousBridgeId: UUID?,
    currentBridgeId: UUID?,
    showSoftwareKeyboard: Boolean,
    hasHardwareKeyboard: Boolean,
): Boolean = previousBridgeId != null &&
    currentBridgeId != null &&
    previousBridgeId != currentBridgeId &&
    showSoftwareKeyboard &&
    !hasHardwareKeyboard

private fun Modifier.sessionSwipeNavigation(
    currentIndex: Int,
    sessionCount: Int,
    selectionActive: Boolean,
    onSwipeToSession: (Int) -> Unit,
    onInteraction: () -> Unit,
): Modifier = pointerInput(currentIndex, sessionCount, selectionActive) {
    if (selectionActive) {
        return@pointerInput
    }

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val pointerId = down.id
        var dragX = 0f
        var dragY = 0f
        var horizontalSwipeLocked = false
        var verticalGestureLocked = false

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
            if (!change.pressed) {
                break
            }

            val delta = change.positionChange()
            dragX += delta.x
            dragY += delta.y

            if (!horizontalSwipeLocked && !verticalGestureLocked) {
                val absX = abs(dragX)
                val absY = abs(dragY)
                if (absX > viewConfiguration.touchSlop && absX > absY * 1.5f) {
                    horizontalSwipeLocked = true
                } else if (absY > viewConfiguration.touchSlop && absY > absX) {
                    verticalGestureLocked = true
                }
            }

            if (horizontalSwipeLocked) {
                change.consume()
            }
        }

        if (horizontalSwipeLocked) {
            sessionSwipeTarget(
                currentIndex = currentIndex,
                sessionCount = sessionCount,
                dragX = dragX,
                dragY = dragY,
                viewportWidth = size.width,
                touchSlop = viewConfiguration.touchSlop,
                selectionActive = selectionActive,
            )?.let { target ->
                onInteraction()
                onSwipeToSession(target)
            }
        }
    }
}

@Composable
private fun ConsoleTerminalPage(
    bridge: TerminalBridge,
    disconnected: Boolean,
    connecting: Boolean,
    isActive: Boolean,
    keyboardAlwaysVisible: Boolean,
    showTerminalAccessibilityControls: Boolean,
    pgUpDnGestureEnabled: Boolean,
    showSoftwareKeyboard: Boolean,
    resizeSuspended: Boolean,
    forceSize: Pair<Int, Int>?,
    termFocusRequester: FocusRequester,
    showExtraKeyboard: Boolean,
    hasPlayedKeyboardAnimation: Boolean,
    imeVisible: Boolean,
    handleTerminalInteraction: () -> Unit,
    onTerminalTap: () -> Unit,
    onShowSoftwareKeyboardChange: (Boolean) -> Unit,
    onImeVisibilityChange: (Boolean) -> Unit,
    onTextInputRequest: () -> Unit,
    onDisconnectRequest: () -> Unit,
    onKeyboardScrollInProgressChange: (Boolean) -> Unit,
    onSelectionControllerChange: (SelectionController) -> Unit,
    onComposeControllerChange: (ComposeController) -> Unit,
    onOpenUrl: (String) -> Unit,
    onPasteRequest: () -> Unit,
    onInterceptKey: (KeyEvent) -> Boolean,
    onReconnect: () -> Unit,
    onReviewCryptoPolicy: (UUID, String) -> Unit,
    snackbarHostState: SnackbarHostState,
    showImeToggleKey: Boolean,
    isComposeModeActive: Boolean,
    onToggleComposeMode: () -> Unit,
    onShortcutModifierChange: () -> Unit,
    modifier: Modifier = Modifier,
    terminalModifier: Modifier = Modifier,
) {
    val keyboardDensity = LocalDensity.current
    var keyboardHeight by remember { mutableStateOf(0.dp) }
    var consoleHeight by remember { mutableStateOf(480.dp) }
    Box(modifier = modifier.onSizeChanged { consoleHeight = with(keyboardDensity) { it.height.toDp() } }) {
        val fontResult = rememberTerminalTypefaceResultFromStoredValue(bridge.fontFamily)
        val coroutineScope = rememberCoroutineScope()
        val fontSize by bridge.fontSizeFlow.collectAsState()
        val fontWeight by bridge.fontWeightFlow.collectAsState()
        val terminalTypeface = remember(fontResult.typeface, fontWeight) {
            terminalTypefaceWithWeight(fontResult.typeface, fontWeight)
        }
        val delKeyMode by bridge.delKeyModeFlow.collectAsState()

        LaunchedEffect(bridge, isActive) {
            if (isActive) bridge.transportMessages.collect { snackbarHostState.showSnackbar(it) }
        }

        LaunchedEffect(fontResult.loadFailed, fontResult.isLoading) {
            if (fontResult.loadFailed && !fontResult.isLoading) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        message = "Failed to load font '${fontResult.requestedFontName}'. Using system default.",
                    )
                }
            }
        }

        Terminal(
            terminalEmulator = bridge.terminalEmulator,
            accessibilityOptions = TerminalAccessibilityOptions(showControls = showTerminalAccessibilityControls),
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    bottom = if (keyboardAlwaysVisible) keyboardHeight else 0.dp,
                )
                .then(terminalModifier)
                .testTag("terminal"),
            typeface = terminalTypeface,
            initialFontSize = fontSize.sp,
            keyboardEnabled = true,
            showSoftKeyboard = showSoftwareKeyboard && isActive,
            resizeSuspended = resizeSuspended,
            focusRequester = termFocusRequester,
            forcedSize = forceSize,
            modifierManager = bridge.keyHandler,
            onSelectionControllerAvailable = { controller ->
                if (isActive) {
                    onSelectionControllerChange(controller)
                }
            },
            onComposeControllerAvailable = { controller ->
                if (isActive) {
                    onComposeControllerChange(controller)
                }
            },
            onTerminalTap = onTerminalTap,
            onImeVisibilityChanged = { visible ->
                if (isActive) {
                    onImeVisibilityChange(visible)
                }
            },
            onHyperlinkClick = onOpenUrl,
            delKeyMode = delKeyMode,
            onPasteRequest = onPasteRequest,
            onInterceptKey = onInterceptKey,
            onPageGesture = if (pgUpDnGestureEnabled) {
                { key ->
                    bridge.keyHandler.sendPressedKey(key)
                    bridge.tryKeyVibrate()
                }
            } else {
                null
            },
        )

        SideEffect {
            bridge.onTextInputRequest = onTextInputRequest
        }

        if (isActive) {
            AnimatedVisibility(
                visible = showExtraKeyboard,
                enter = fadeIn(animationSpec = tween(durationMillis = 100)),
                exit = fadeOut(animationSpec = tween(durationMillis = 100)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .testTag("terminal_keyboard"),
            ) {
                TerminalKeyboard(
                    modifier = Modifier.heightIn(max = consoleHeight / 2).onSizeChanged { keyboardHeight = with(keyboardDensity) { it.height.toDp() } },
                    bridge = bridge,
                    onInteraction = { handleTerminalInteraction() },
                    onHideIme = {
                        onShowSoftwareKeyboardChange(false)
                    },
                    onShowIme = {
                        onShowSoftwareKeyboardChange(true)
                    },
                    onOpenTextInput = onTextInputRequest,
                    onPasteRequest = onPasteRequest,
                    onScrollInProgressChange = onKeyboardScrollInProgressChange,
                    imeVisible = imeVisible,
                    playAnimation = !hasPlayedKeyboardAnimation,
                    showImeToggleKey = showImeToggleKey,
                    isComposeModeActive = isComposeModeActive,
                    onToggleComposeMode = onToggleComposeMode,
                    onShortcutModifierChange = onShortcutModifierChange,
                )
            }

            ConsoleAuthenticationOverlay(bridge, disconnected, connecting, termFocusRequester, onDisconnectRequest, onReconnect, onReviewCryptoPolicy)
        }
    }
}

@Composable
private fun BoxScope.ConsoleAuthenticationOverlay(
    bridge: TerminalBridge,
    disconnected: Boolean,
    connecting: Boolean,
    termFocusRequester: FocusRequester,
    onDisconnectRequest: () -> Unit,
    onReconnect: () -> Unit,
    onReviewCryptoPolicy: (UUID, String) -> Unit,
) {
    val promptState by bridge.promptManager.promptState.collectAsState()

    // Handle FIDO2 connect prompt based on transport preference
    LaunchedEffect(promptState) {
        val fido2Prompt = promptState as? PromptRequest.Fido2ConnectPrompt
        if (fido2Prompt != null) {
            val fido2Manager = bridge.fido2Manager

            // NFC tap happens during the signing phase, so no USB discovery is needed.
            if (fido2Prompt.transport == org.connectbot.data.entity.Fido2Transport.NFC) {
                bridge.promptManager.respond(PromptResponse.Fido2Response(true))
                return@LaunchedEffect
            }

            val connected = fido2Manager.awaitFreshUsbConnection()
            // Keep discovery active because signing still needs the device.
            bridge.promptManager.respond(PromptResponse.Fido2Response(connected))
        }
    }

    val waitingForNfc by bridge.fido2Manager.waitingForNfcSigning.collectAsState()
    val nfcTagLost by bridge.fido2Manager.nfcSigningTagLost.collectAsState()
    val signingRequest by bridge.fido2Manager.signingRequest.collectAsState()
    val request = signingRequest
    if (waitingForNfc && request?.owner === bridge) {
        Fido2NfcTapOverlay(
            tagLost = nfcTagLost,
            onCancel = { bridge.fido2Manager.cancelNfcSigning(request) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    InlinePrompt(
        promptRequest = promptState,
        onResponse = { response ->
            bridge.promptManager.respond(response)
        },
        onCancel = {
            bridge.promptManager.cancelPrompt()
        },
        onDismiss = {
            termFocusRequester.requestFocus()
        },
        modifier = Modifier.align(Alignment.BottomCenter),
    )

    AnimatedVisibility(
        visible = disconnected && !connecting && promptState == null,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it }),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        val terminalColors = MaterialTheme.colorScheme.terminal
        val authenticationFailure = bridge.authenticationFailure
        val authenticationFailed = bridge.disconnectReason == DisconnectReason.AUTH_FAIL || authenticationFailure != null
        val background = if (authenticationFailed) MaterialTheme.colorScheme.errorContainer else terminalColors.overlayBackground
        val foreground = if (authenticationFailed) MaterialTheme.colorScheme.onErrorContainer else terminalColors.overlayText
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(background)
                .semantics { liveRegion = LiveRegionMode.Assertive }
                .padding(16.dp),
        ) {
            if (authenticationFailed) {
                Text(
                    text = stringResource(R.string.console_authentication_failed_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = foreground,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            val target = bridge.transport?.legacyMismatch?.target
            if (target != null) {
                Text(
                    text = stringResource(R.string.crypto_legacy_failed, target.nickname.ifBlank { target.hostname }),
                    color = foreground,
                )
                if (!target.isTemporary) {
                    TextButton(onClick = { onReviewCryptoPolicy(target.id, bridge.notificationSessionId) }) {
                        Text(stringResource(R.string.crypto_review_host), color = foreground)
                    }
                }
            } else {
                Text(
                    text = authenticationFailure ?: stringResource(bridge.disconnectReason.descriptionResource()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = foreground,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDisconnectRequest) {
                    Text(
                        stringResource(R.string.console_menu_close),
                        color = foreground,
                    )
                }
                Button(
                    onClick = onReconnect,
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(R.string.console_menu_reconnect))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConsoleScreen(
    onNavigateBack: () -> Unit,
    onNavigateToPortForwards: (UUID) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {},
    onReviewCryptoPolicy: (UUID, String) -> Unit = { _, _ -> },
    viewModel: ConsoleViewModel = hiltViewModel(),
) {
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    val currentOnNavigateToSettings by rememberUpdatedState(onNavigateToSettings)
    val context = LocalContext.current
    val terminalManager = LocalTerminalManager.current
    val uiState by viewModel.uiState.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    // Capture latest callback for use in effects
    val currentOnNavigateToSettings by rememberUpdatedState(onNavigateToSettings)

    LaunchedEffect(terminalManager) {
        terminalManager?.let { viewModel.setTerminalManager(it) }
    }

    // Read preferences
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    val controlsKey = PreferenceConstants.SHOW_TERMINAL_ACCESSIBILITY_CONTROLS
    var showTerminalAccessibilityControls by remember(prefs) { mutableStateOf(prefs.getBoolean(controlsKey, false)) }
    var volumeUpAction by remember(prefs) { mutableStateOf(prefs.volumeKeyAction(VolumeButton.UP)) }
    var volumeDownAction by remember(prefs) { mutableStateOf(prefs.volumeKeyAction(VolumeButton.DOWN)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { preferences, key ->
            if (key == controlsKey || key == null) showTerminalAccessibilityControls = preferences.getBoolean(controlsKey, false)
            if (key == VolumeButton.UP.preferenceKey || key == null) {
                volumeUpAction = preferences.volumeKeyAction(VolumeButton.UP)
            }
            if (key == VolumeButton.DOWN.preferenceKey || key == null) {
                volumeDownAction = preferences.volumeKeyAction(VolumeButton.DOWN)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val keyboardAlwaysVisible = remember { prefs.getBoolean(PreferenceConstants.KEY_ALWAYS_VISIBLE, true) }
    val swipeSessionsEnabled = remember {
        prefs.getBoolean(PreferenceConstants.SWIPE_SESSIONS, false)
    }
    val showImeToggleKey = remember { prefs.getBoolean(PreferenceConstants.IME_TOGGLE_KEY, true) }
    val imeShortcutInputMode = remember {
        val storedMode = prefs.getString(
            PreferenceConstants.IME_SHORTCUT_INPUT_MODE,
            ImeShortcutInputMode.FORCE_ASCII.name,
        )
        ImeShortcutInputMode.entries.firstOrNull { it.name == storedMode }
            ?: ImeShortcutInputMode.FORCE_ASCII
    }
    val pgUpDnGestureEnabled = remember {
        prefs.getBoolean(PreferenceConstants.PG_UPDN_GESTURE, false)
    }
    var fullscreen by remember { mutableStateOf(prefs.getBoolean(PreferenceConstants.FULLSCREEN, false)) }
    var titleBarHide by remember { mutableStateOf(prefs.getBoolean(PreferenceConstants.TITLEBARHIDE, false)) }
    val keepScreenAwake = remember { prefs.getBoolean(PreferenceConstants.KEEP_ALIVE, true) }

    // Keyboard state
    val hasHardwareKeyboard = rememberHasHardwareKeyboard()
    var showSoftwareKeyboard by remember { mutableStateOf(!hasHardwareKeyboard) }

    val keyboardController = LocalSoftwareKeyboardController.current
    val navigateBack: () -> Unit = {
        // Hide while the console still owns input; disposal may run after focus
        // has moved, when the terminal's guarded IME cleanup cannot hide it.
        showSoftwareKeyboard = false
        keyboardController?.hide()
        onNavigateBack()
    }
    val currentOnNavigateBack by rememberUpdatedState(navigateBack)

    var rotation by remember(hasHardwareKeyboard) {
        val prefValue = prefs.getString(PreferenceConstants.ROTATION, PreferenceConstants.ROTATION_DEFAULT)
        mutableStateOf(
            if (prefValue == PreferenceConstants.ROTATION_DEFAULT) {
                if (hasHardwareKeyboard) {
                    PreferenceConstants.ROTATION_LANDSCAPE
                } else {
                    PreferenceConstants.ROTATION_PORTRAIT
                }
            } else {
                prefValue
            },
        )
    }

    val termFocusRequester = remember { FocusRequester() }

    var forceSize: Pair<Int, Int>? by remember { mutableStateOf(null) }

    var showMenu by remember { mutableStateOf(false) }
    var resizeSuspended by remember { mutableStateOf(false) }
    var menuImeWasVisible by remember { mutableStateOf(false) }
    var showUrlScanDialog by remember { mutableStateOf(false) }
    var showResizeDialog by remember { mutableStateOf(false) }
    var showDisconnectDialog by remember { mutableStateOf(false) }
    var showSessionPickerDialog by remember { mutableStateOf(false) }
    var showTextInputDialog by remember { mutableStateOf(false) }
    var showExtraKeyboard by remember { mutableStateOf(true) } // Start visible to show animation
    var hasPlayedKeyboardAnimation by remember { mutableStateOf(false) }
    var showTitleBar by remember { mutableStateOf(!titleBarHide) }
    // Non-state holders for auto-hide jobs to avoid unnecessary recompositions
    val autoHideJobRef = remember {
        object {
            var keyboardJob: Job? = null
            var titleBarJob: Job? = null
        }
    }
    var scannedUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectionController by remember { mutableStateOf<SelectionController?>(null) }
    var composeController by remember { mutableStateOf<ComposeController?>(null) }
    var imeVisible by remember { mutableStateOf(false) }
    var keyboardScrollInProgress by remember { mutableStateOf(false) }
    var previousBridgeIdForImeState by remember { mutableStateOf<UUID?>(null) }
    var ignoreImeHiddenForBridgeId by remember { mutableStateOf<UUID?>(null) }
    var previousBridgeIdForSessionOpen by remember { mutableStateOf<UUID?>(null) }
    var previousSessionOpen by remember { mutableStateOf(false) }

    val currentBridge = uiState.bridges
        .getOrNull(uiState.currentBridgeIndex)
    currentBridge?.takeIf { it.transport?.supportsZmodem == true }?.let { key(it) { ZmodemTransferDialog(it) } }
    val currentBridgeId = currentBridge?.host?.id
    var fontSizeNotice by remember(currentBridge) { mutableStateOf<FontSizeNoticeState?>(null) }
    val activeProfile by currentBridge?.activeProfile?.collectAsState() ?: remember { mutableStateOf(null) }
    val accessibilityManager = LocalAccessibilityManager.current
    LaunchedEffect(fontSizeNotice?.revision, activeProfile) {
        val notice = fontSizeNotice ?: return@LaunchedEffect
        if (notice.profile != activeProfile) {
            fontSizeNotice = null
            return@LaunchedEffect
        }
        val timeout = accessibilityManager?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = FONT_SIZE_NOTICE_TIMEOUT_MS,
            containsIcons = false,
            containsText = true,
            containsControls = true,
        ) ?: FONT_SIZE_NOTICE_TIMEOUT_MS
        delay(timeout)
        fontSizeNotice = null
    }
    var showKeyboardSettings by rememberSaveable(currentBridgeId) { mutableStateOf(false) }
    var showConnectionInfoDialog by remember(currentBridgeId) { mutableStateOf(false) }
    val automationState by currentBridge?.automationState?.collectAsState()
        ?: remember { mutableStateOf(org.connectbot.service.automation.AutomationState()) }

    val consoleOwner = remember(terminalManager, currentBridge) { Any() }
    LifecycleResumeEffect(terminalManager, currentBridge) {
        terminalManager?.setVisibleConsole(consoleOwner, currentBridge)
        onPauseOrDispose {
            terminalManager?.clearVisibleConsole(consoleOwner)
        }
    }

    DisposableEffect(terminalManager, currentBridge) {
        onDispose {
            currentBridge?.let { terminalManager?.onConsoleClosed(consoleOwner, it) }
        }
    }

    // Get current prompt state to check if a hardware key dialog is active
    val promptState by currentBridge?.promptManager?.promptState?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val authBanners by currentBridge?.authBanners?.collectAsState()
        ?: remember { mutableStateOf(emptyList()) }
    val currentAuthBanner = authBanners.firstOrNull()
    var wasHardwareKeyPromptActive by remember { mutableStateOf(false) }
    val isHardwareKeyPromptActive = promptState is PromptRequest.BiometricPrompt || promptState is PromptRequest.YubiKeyPivPrompt

    // Check if any modal (menu or dialog) is currently active
    val anyModalActive = showKeyboardSettings || showMenu || showUrlScanDialog || showResizeDialog ||
        showDisconnectDialog || showSessionPickerDialog || showTextInputDialog || showConnectionInfoDialog ||
        isHardwareKeyPromptActive || currentAuthBanner != null

    fun restartTitleBarTimer() {
        autoHideJobRef.titleBarJob?.cancel()
        if (titleBarHide && !showMenu) {
            autoHideJobRef.titleBarJob = coroutineScope.launch {
                delay(AUTO_HIDE_DELAY_MS)
                showTitleBar = false
            }
        }
    }

    /**
     * Manages visibility of the extra keyboard and title bar based on preferences.
     * Terminal taps reveal both; keyboard interactions reset only the keyboard timer.
     *
     * @param isTerminalTap Whether this call was triggered by a terminal tap or title bar action.
     * @param isInteraction Whether this call was triggered by a user interaction (tap, key press, scroll).
     *                      If false, only the timer is managed without forcing visibility to true.
     * @param resetTitleBarTimer Whether this interaction should extend title bar visibility.
     */
    fun handleTerminalInteraction(
        isTerminalTap: Boolean = false,
        isInteraction: Boolean = true,
        resetTitleBarTimer: Boolean = true,
    ) {
        autoHideJobRef.keyboardJob?.cancel()
        if (resetTitleBarTimer) restartTitleBarTimer()

        if (isInteraction || keyboardScrollInProgress) {
            // Show emulated keyboard on any interaction or while scrolling (unless always visible)
            if (!keyboardAlwaysVisible) {
                showExtraKeyboard = true
            }
            // Show title bar temporarily ONLY when terminal is tapped (if auto-hide enabled)
            if (titleBarHide && isTerminalTap) {
                showTitleBar = true
            }
        }

        // Ensure they are shown if they should be permanent
        if (keyboardAlwaysVisible) showExtraKeyboard = true
        if (!titleBarHide) showTitleBar = true

        if (!keyboardScrollInProgress && !keyboardAlwaysVisible) {
            autoHideJobRef.keyboardJob = coroutineScope.launch {
                delay(AUTO_HIDE_DELAY_MS)
                showExtraKeyboard = false
                hasPlayedKeyboardAnimation = true
            }
        }
    }

    fun selectBridgePreservingKeyboard(index: Int) {
        val targetBridgeId = uiState.bridges.getOrNull(index)?.host?.id
        if (
            shouldPreserveSoftwareKeyboardForBridgeChange(
                previousBridgeId = currentBridgeId,
                currentBridgeId = targetBridgeId,
                showSoftwareKeyboard = showSoftwareKeyboard,
                hasHardwareKeyboard = hasHardwareKeyboard,
            )
        ) {
            ignoreImeHiddenForBridgeId = targetBridgeId
        }
        viewModel.selectBridge(index)
    }

    // Resume title bar auto-hide when the overflow menu closes.
    LaunchedEffect(showMenu) {
        if (!showMenu) {
            restartTitleBarTimer()
        }
    }

    // Apply fullscreen mode and display cutout settings
    LaunchedEffect(fullscreen) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val window = activity.window

        try {
            if (fullscreen) {
                // Enable fullscreen mode - hide system bars
                val controller = WindowInsetsControllerCompat(window, window.decorView)
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                // Disable fullscreen mode - show system bars
                val controller = WindowInsetsControllerCompat(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        } catch (e: IllegalArgumentException) {
            // Handle foldable device state issues
            Timber.e(e, "Error setting fullscreen mode (foldable device?)")
        }
    }

    // Defer navigation until after lifecycle dispatch has finished. Popping from
    // ON_RESUME synchronously can re-enter Navigation while it is updating entries.
    // Observing lifecycle state also retries a background disconnect on resume.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    LaunchedEffect(uiState.bridges.isEmpty(), uiState.isLoading, lifecycleState) {
        if (uiState.bridges.isEmpty() && !uiState.isLoading &&
            lifecycle.currentState == Lifecycle.State.RESUMED
        ) {
            currentOnNavigateBack()
        }
    }

    // Request focus on terminal when screen appears (e.g., returning from navigation)
    LaunchedEffect(Unit) {
        termFocusRequester.requestFocus()
        // Initial auto-hide timer start (without forcing show)
        handleTerminalInteraction(isInteraction = false)
    }

    // Track actual IME visibility using WindowInsets to detect user dismissing with back button
    val imeInsets = WindowInsets.ime
    val density = LocalDensity.current
    val imeHeight = with(density) { imeInsets.getBottom(density).toDp() }
    val systemImeVisible = imeHeight > 0.dp
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val imeAnimating = WindowInsets.imeAnimationSource.getBottom(density) !=
        WindowInsets.imeAnimationTarget.getBottom(density)

    // Popup dismissal precedes window focus restoration and the IME animation.
    // Retain the PTY size through that transition, including menus opening dialogs.
    LaunchedEffect(anyModalActive, windowFocused, imeAnimating, systemImeVisible, showSoftwareKeyboard) {
        if (resizeSuspended && !anyModalActive && windowFocused && !imeAnimating) {
            if (menuImeWasVisible && showSoftwareKeyboard && !systemImeVisible) {
                // Focus can return before Android even starts restoring the IME.
                // A visibility/animation change cancels this wait. If Android
                // declines the request, eventually accept the keyboard-free size.
                delay(1000)
            }
            withFrameNanos { }
            resizeSuspended = false
        }
    }
    var hasImeBeenVisible by remember { mutableStateOf(false) }
    val latestCurrentBridgeId by rememberUpdatedState(currentBridgeId)

    // Sync our state when user dismisses IME externally (back button)
    LaunchedEffect(systemImeVisible) {
        if (systemImeVisible) {
            hasImeBeenVisible = true
            ignoreImeHiddenForBridgeId = null
        }
        // Only sync to hidden state after IME has been visible at least once.
        // This prevents canceling the keyboard before it has a chance to show.
        // A focusable popup may temporarily hide the IME. Keep the user's request
        // intact so termlib can restore it when the terminal window regains focus.
        // Observe visibility transitions only: ending resize suspension must not
        // reinterpret the same temporary hidden state as a Back-button dismissal.
        if (
            shouldRecordSoftwareKeyboardDismissal(
                hasImeBeenVisible = hasImeBeenVisible,
                systemImeVisible = systemImeVisible,
                showSoftwareKeyboard = showSoftwareKeyboard,
                windowFocused = windowFocused,
                anyModalActive = anyModalActive,
                resizeSuspended = resizeSuspended,
            )
        ) {
            if (ignoreImeHiddenForBridgeId == latestCurrentBridgeId) {
                termFocusRequester.requestFocus()
            } else {
                showSoftwareKeyboard = false
            }
        }
        imeVisible = systemImeVisible
    }

    // Show the software keyboard after a hardware key dialog closes, unless a physical keyboard is connected
    LaunchedEffect(isHardwareKeyPromptActive) {
        if (wasHardwareKeyPromptActive && !isHardwareKeyPromptActive && !hasHardwareKeyboard) {
            showSoftwareKeyboard = true
        }
        wasHardwareKeyPromptActive = isHardwareKeyPromptActive
    }

    val hasMultipleSessions = uiState.bridges.size > 1 && !uiState.isLoading
    val swipeBetweenSessions = swipeSessionsEnabled && hasMultipleSessions
    val terminalSelectionActive = selectionController?.isSelectionActive == true
    // These values are computed from bridge state and will recompute when uiState.revision changes
    val sessionOpen = currentBridge?.isSessionOpen == true
    val disconnected = currentBridge?.isDisconnected == true
    val connecting = currentBridge?.isConnecting == true
    val canForwardPorts = currentBridge?.canFowardPorts() == true
    val snackbarHostState = remember { SnackbarHostState() }

    val isConnectionActive = currentBridge != null && !disconnected
    val keepScreenOn = keepScreenAwake && isConnectionActive

    LaunchedEffect(currentBridgeId) {
        if (
            shouldPreserveSoftwareKeyboardForBridgeChange(
                previousBridgeId = previousBridgeIdForImeState,
                currentBridgeId = currentBridgeId,
                showSoftwareKeyboard = showSoftwareKeyboard,
                hasHardwareKeyboard = hasHardwareKeyboard,
            )
        ) {
            ignoreImeHiddenForBridgeId = currentBridgeId
        }
        previousBridgeIdForImeState = currentBridgeId
    }

    // Show software keyboard when the current session transitions to open,
    // while preserving the user's current keyboard state across bridge switches.
    LaunchedEffect(currentBridgeId, sessionOpen, hasHardwareKeyboard) {
        if (
            shouldShowSoftwareKeyboardForSessionOpen(
                previousBridgeId = previousBridgeIdForSessionOpen,
                previousSessionOpen = previousSessionOpen,
                currentBridgeId = currentBridgeId,
                sessionOpen = sessionOpen,
                hasHardwareKeyboard = hasHardwareKeyboard,
            )
        ) {
            showSoftwareKeyboard = true
        }
        previousBridgeIdForSessionOpen = currentBridgeId
        previousSessionOpen = sessionOpen
    }

    // Reset selection and compose controllers when bridge changes
    LaunchedEffect(currentBridge) {
        selectionController = null
        composeController = null
        if (currentBridge != null) {
            termFocusRequester.requestFocus()
        }
    }

    // Initialize forceSize from profile when bridge changes
    LaunchedEffect(currentBridge) {
        currentBridge?.let { bridge ->
            val rows = bridge.profileForceSizeRows
            val cols = bridge.profileForceSizeColumns
            if (rows != null && cols != null) {
                forceSize = Pair(rows, cols)
            } else {
                forceSize = null
            }
        }
    }

    // Show snackbar for network status messages
    LaunchedEffect(Unit) {
        viewModel.networkStatusMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Show snackbar when there's an error
    LaunchedEffect(uiState.error) {
        uiState.error?.let { error ->
            snackbarHostState.showSnackbar(
                message = error,
                withDismissAction = true,
            )
        }
    }

    val noUrlHandlerMessage = stringResource(R.string.console_url_no_handler)

    val urlNotSupportedMessage = stringResource(R.string.console_url_not_supported)

    fun openUrl(url: String) {
        UrlUtils.openUrl(context, url).onFailure { e ->
            coroutineScope.launch {
                val message = if (e is ActivityNotFoundException) {
                    noUrlHandlerMessage
                } else {
                    urlNotSupportedMessage
                }
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    var titleBarHeight by remember { mutableStateOf(0.dp) }

    fun pasteClipboardContents() {
        currentBridge?.let { bridge ->
            val clipboard =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboard.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()

            if (!clip.isNullOrBlank()) {
                bridge.injectString(clip)
            }
        }
    }

    fun adjustFontSize(increase: Boolean) {
        val bridge = currentBridge ?: return
        val before = bridge.fontSizeFlow.value
        if (increase) bridge.increaseFontSize() else bridge.decreaseFontSize()
        val after = bridge.fontSizeFlow.value
        if (after != before && after > 0) {
            fontSizeNotice = FontSizeNoticeState(
                profile = bridge.activeProfile.value,
                size = after.roundToInt(),
                revision = (fontSizeNotice?.revision ?: 0) + 1,
            )
        }
    }

    val handleShortcut: (KeyEvent) -> Boolean = shortcut@{ event ->
        val bridge = currentBridge ?: return@shortcut false
        if (anyModalActive || promptState != null) return@shortcut false
        handleVolumeKey(
            event = event,
            actionFor = { button ->
                val action = if (button == VolumeButton.UP) volumeUpAction else volumeDownAction
                if (sessionOpen || action == VolumeKeyAction.Preset.INCREASE_FONT_SIZE || action == VolumeKeyAction.Preset.DECREASE_FONT_SIZE) {
                    action
                } else {
                    VolumeKeyAction.Preset.SYSTEM_VOLUME
                }
            },
            performAction = { action ->
                when (action) {
                    VolumeKeyAction.Preset.SYSTEM_VOLUME -> Unit

                    VolumeKeyAction.Preset.INCREASE_FONT_SIZE -> adjustFontSize(increase = true)

                    VolumeKeyAction.Preset.DECREASE_FONT_SIZE -> adjustFontSize(increase = false)

                    is VolumeKeyAction.Preset -> {
                        bridge.keyHandler.metaPress(KeyboardActions.modifier(action.id), forceSticky = true)
                        composeController?.syncImeShortcutInputMode(imeShortcutInputMode)
                    }

                    is VolumeKeyAction.Key -> {
                        bridge.sendConfiguredKey(action.target, action.encode())
                        composeController?.syncImeShortcutInputMode(imeShortcutInputMode)
                    }
                }
            },
        ) || handleConsoleShortcut(
            keyEvent = event,
            copySelection = { selectionController?.copySelection() },
            pasteClipboardContents = ::pasteClipboardContents,
            increaseFontSize = { adjustFontSize(increase = true) },
            decreaseFontSize = { adjustFontSize(increase = false) },
        )
    }

    val fontSizeSaveError = stringResource(R.string.console_font_size_save_error)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent(handleShortcut)
            .then(if (keepScreenOn) Modifier.keepScreenOn() else Modifier),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets
            .union(WindowInsets.imeAnimationTarget),
    ) { innerPadding ->
        // Terminal content with keyboard overlay
        val layoutDirection = LocalLayoutDirection.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding)
                .padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    top = if (!titleBarHide) titleBarHeight else innerPadding.calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding(),
                )
                .windowInsetsPadding(WindowInsets.imeAnimationTarget),
        ) {
            if (automationState.running || automationState.error != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        if (automationState.running) {
                            Text(stringResource(R.string.automation_progress, automationState.step, automationState.total))
                        }
                        automationState.error?.let { error ->
                            Text(
                                stringResource(R.string.automation_failure_step, automationState.failedStep ?: automationState.step, stringResource(error)),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (automationState.running) {
                        TextButton(onClick = { currentBridge?.cancelAutomation() }) {
                            Text(stringResource(R.string.automation_cancel_run))
                        }
                    }
                }
            }
            
            if (hasMultipleSessions) {
                PrimaryTabRow(
                    selectedTabIndex = uiState.currentBridgeIndex,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    uiState.bridges.forEachIndexed { index, bridge ->
                        val hostId = bridge.host.id
                        val sessionCount = uiState.sessionCounts[hostId] ?: 1
                        val sessionNumber = if (sessionCount > 1) {
                            val bridgesForHost = uiState.bridges.filter { it.host.id == hostId }
                            bridgesForHost.indexOfFirst { it.sessionId == bridge.sessionId } + 1
                        } else {
                            0
                        }
                        val tabTitle = if (sessionNumber > 0) {
                            "${bridge.host.nickname} #$sessionNumber"
                        } else {
                            bridge.host.nickname
                        }

                        Tab(
                            selected = index == uiState.currentBridgeIndex,
                            onClick = { selectBridgePreservingKeyboard(index) },
                            text = {
                                Text(
                                    tabTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            when {
                uiState.isLoading -> {
                    LoadingScreen(modifier = Modifier.fillMaxSize())
                }

                uiState.bridges.isNotEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        val bridge = uiState.bridges[uiState.currentBridgeIndex]
                        val terminalModifier = if (swipeBetweenSessions) {
                            Modifier.sessionSwipeNavigation(
                                currentIndex = uiState.currentBridgeIndex,
                                sessionCount = uiState.bridges.size,
                                selectionActive = terminalSelectionActive,
                                onSwipeToSession = { index -> selectBridgePreservingKeyboard(index) },
                                onInteraction = { handleTerminalInteraction(isInteraction = false) },
                            )
                        } else {
                            Modifier
                        }

                        key(bridge.sessionId) {
                            ConsoleTerminalPage(
                                bridge = bridge,
                                disconnected = disconnected,
                                connecting = connecting,
                                isActive = true,
                                keyboardAlwaysVisible = keyboardAlwaysVisible,
                                showTerminalAccessibilityControls = showTerminalAccessibilityControls,
                                pgUpDnGestureEnabled = pgUpDnGestureEnabled,
                                showSoftwareKeyboard = showSoftwareKeyboard,
                                resizeSuspended = resizeSuspended,
                                forceSize = forceSize,
                                termFocusRequester = termFocusRequester,
                                showExtraKeyboard = showExtraKeyboard,
                                hasPlayedKeyboardAnimation = hasPlayedKeyboardAnimation,
                                imeVisible = imeVisible,
                                handleTerminalInteraction = {
                                    handleTerminalInteraction(resetTitleBarTimer = false)
                                },
                                onTerminalTap = {
                                    showSoftwareKeyboard = true
                                    handleTerminalInteraction(isTerminalTap = true)
                                },
                                onShowSoftwareKeyboardChange = { showSoftwareKeyboard = it },
                                onImeVisibilityChange = { imeVisible = it },
                                onTextInputRequest = { showTextInputDialog = true },
                                onDisconnectRequest = {
                                    bridge.dispatchDisconnect(DisconnectReason.USER_REQUESTED)
                                },
                                onKeyboardScrollInProgressChange = { inProgress ->
                                    keyboardScrollInProgress = inProgress
                                    handleTerminalInteraction(isInteraction = inProgress, resetTitleBarTimer = false)
                                },
                                onSelectionControllerChange = { selectionController = it },
                                onComposeControllerChange = { composeController = it },
                                onOpenUrl = ::openUrl,
                                onPasteRequest = ::pasteClipboardContents,
                                onInterceptKey = handleShortcut,
                                onReconnect = { viewModel.reconnect(bridge) },
                                onReviewCryptoPolicy = onReviewCryptoPolicy,
                                snackbarHostState = snackbarHostState,
                                showImeToggleKey = showImeToggleKey,
                                isComposeModeActive = composeController?.isComposeModeActive == true,
                                onToggleComposeMode = {
                                    composeController?.toggleComposeMode()
                                },
                                onShortcutModifierChange = {
                                    composeController?.syncImeShortcutInputMode(imeShortcutInputMode)
                                },
                                modifier = Modifier.fillMaxSize(),
                                terminalModifier = terminalModifier,
                            )
                        }
                        fontSizeNotice?.let { notice ->
                            val dimensions by bridge.terminalDimensions.collectAsState()
                            FontSizeNotice(
                                size = notice.size,
                                dimensions = dimensions,
                                canSave = notice.profile != null,
                                onSave = {
                                    val profile = notice.profile ?: return@FontSizeNotice
                                    fontSizeNotice = null
                                    coroutineScope.launch {
                                        val saved = try {
                                            viewModel.saveFontSize(bridge, profile, notice.size)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            Timber.e(e, "Failed to save terminal font size")
                                            false
                                        }
                                        if (!saved) snackbarHostState.showSnackbar(fontSizeSaveError)
                                    }
                                },
                                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showKeyboardSettings && currentBridge != null) {
            KeyboardWorkflowDialog(onDismiss = { showKeyboardSettings = false }) {
                ConsoleKeyboardSettings(currentBridge, onNavigateBack = { showKeyboardSettings = false })
            }
        }
        if (showConnectionInfoDialog) {
            var details by remember(currentBridgeId) { mutableStateOf(viewModel.connectionDetails()) }
            LaunchedEffect(currentBridgeId, viewModel) {
                while (true) {
                    details = viewModel.connectionDetails()
                    delay(1_000)
                }
            }
            details?.let { details ->
                ConnectionInfoDialog(details = details, onDismiss = { showConnectionInfoDialog = false })
            }
        }

        // Dialogs
        if (showUrlScanDialog) {
            UrlScanDialog(
                urls = scannedUrls,
                onDismiss = { showUrlScanDialog = false },
                onUrlClick = { url ->
                    openUrl(url)
                },
            )
        }

        currentAuthBanner?.let { banner ->
            AuthBannerDialog(
                banner = banner,
                onDismiss = {
                    currentBridge?.dismissAuthBanner(banner.id)
                },
            )
        }

        if (showResizeDialog && currentBridge != null) {
            ResizeDialog(
                currentBridge = currentBridge,
                isForced = forceSize != null,
                onDismiss = { showResizeDialog = false },
                onResize = { width, height ->
                    // Resize the terminal emulator
                    forceSize = Pair(height, width)
                },
                onDisableForceSize = {
                    // Disable force size for this session
                    forceSize = null
                },
            )
        }

        if (showDisconnectDialog && currentBridge != null) {
            SessionDisconnectDialog(
                onDismiss = { showDisconnectDialog = false },
                onConfirm = {
                    showDisconnectDialog = false
                    viewModel.disconnectCurrentSession()
                },
            )
        }

        if (showSessionPickerDialog && hasMultipleSessions) {
            SessionPickerDialog(
                bridges = uiState.bridges,
                currentBridgeIndex = uiState.currentBridgeIndex,
                onDismiss = { showSessionPickerDialog = false },
                onSelectBridge = { index ->
                    showSessionPickerDialog = false
                    selectBridgePreservingKeyboard(index)
                },
            )
        }

        if (showTextInputDialog && promptState == null && currentBridge != null) {
            // TODO: Get selected text from TerminalEmulator when selection is implemented
            val selectedText = ""

            FloatingTextInputDialog(
                bridge = currentBridge,
                initialText = selectedText,
                onDismiss = {
                    showTextInputDialog = false
                    termFocusRequester.requestFocus()
                },
            )
        }

        // Overlay TopAppBar - always visible when titleBarHide is false,
        // or temporarily visible when titleBarHide is true and showTitleBar is true
        if (!titleBarHide || showTitleBar) {
            val density = LocalDensity.current
            TopAppBar(
                title = {
                    val sessionNumber = currentBridge?.let { bridge ->
                        val bridgesForHost = uiState.bridges.filter { it.host.id == bridge.host.id }
                        bridgesForHost.indexOfFirst { it.sessionId == bridge.sessionId } + 1
                    } ?: 0

                    val titleText = if (currentBridge != null && sessionNumber > 0) {
                        "${currentBridge.host.nickname} #$sessionNumber"
                    } else {
                        currentBridge?.host?.nickname
                            ?: stringResource(R.string.console_default_title)
                    }
                    Text(
                        titleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier
                    .testTag("top_app_bar")
                    .onSizeChanged {
                        titleBarHeight = with(density) { it.height.toDp() }
                    },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(R.string.button_back),
                        )
                    }
                },
                colors = if (titleBarHide) {
                    // Translucent overlay when auto-hide is enabled
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    )
                } else {
                    // Solid color when permanently visible
                    TopAppBarDefaults.topAppBarColors()
                },
                actions = {
                    if (hasMultipleSessions) {
                        IconButton(onClick = { showSessionPickerDialog = true }) {
                            Icon(
                                Icons.Default.SwapHoriz,
                                contentDescription = stringResource(R.string.console_switch_session),
                            )
                        }
                    }

                    // Text Input button
                    IconButton(
                        onClick = { showTextInputDialog = true },
                        enabled = currentBridge != null,
                        modifier = Modifier.testTag("title_bar_text_input"),
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = stringResource(R.string.console_menu_text_input),
                        )
                    }

                    // Paste button - always visible
                    IconButton(
                        onClick = {
                            pasteClipboardContents()
                        },
                        enabled = currentBridge != null,
                    ) {
                        Icon(
                            Icons.Default.ContentPaste,
                            contentDescription = stringResource(R.string.console_menu_paste),
                        )
                    }

                    // More menu
                    Box {
                        IconButton(
                            onClick = {
                                // Refresh menu state to update enabled/disabled items
                                viewModel.refreshMenuState()
                                menuImeWasVisible = imeVisible
                                resizeSuspended = true
                                autoHideJobRef.titleBarJob?.cancel()
                                showMenu = true
                            },
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.button_more_options),
                            )
                        }
                        // Get sessions for the current host (for switch session menu)
                        val sessionsForCurrentHost = currentBridge?.let { bridge ->
                            uiState.bridges.filter { it.host.id == bridge.host.id }
                        } ?: emptyList()
                        val hasMultipleSessionsForCurrentHost = sessionsForCurrentHost.size > 1
                        var showSwitchSessionMenu by remember { mutableStateOf(false) }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = {
                                showMenu = false
                                showSwitchSessionMenu = false
                                termFocusRequester.requestFocus()
                            },
                        ) {
                            // Reconnect (shown only when disconnected)
                            if (disconnected) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.console_menu_reconnect)) },
                                    onClick = {
                                        showMenu = false
                                        viewModel.reconnect(currentBridge)
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Refresh, contentDescription = null)
                                    },
                                )
                            }

                            if (hasMultipleSessions) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.console_previous_session)) },
                                    onClick = {
                                        showMenu = false
                                        selectBridgePreservingKeyboard(uiState.currentBridgeIndex - 1)
                                    },
                                    enabled = uiState.currentBridgeIndex > 0,
                                )

                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.console_next_session)) },
                                    onClick = {
                                        showMenu = false
                                        selectBridgePreservingKeyboard(uiState.currentBridgeIndex + 1)
                                    },
                                    enabled = uiState.currentBridgeIndex < uiState.bridges.lastIndex,
                                )
                            }

                            // Open new session
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.list_host_new_session)) },
                                onClick = {
                                    showMenu = false
                                    viewModel.openNewSession()
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null)
                                },
                                enabled = currentBridge != null,
                            )

                            // Switch session (if multiple sessions exist for current host)
                            if (hasMultipleSessionsForCurrentHost) {
                                Box {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.console_menu_switch_session)) },
                                        onClick = {
                                            showSwitchSessionMenu = !showSwitchSessionMenu
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Default.SwapHoriz, contentDescription = null)
                                        },
                                    )

                                    // Switch session submenu
                                    DropdownMenu(
                                        expanded = showSwitchSessionMenu,
                                        onDismissRequest = { showSwitchSessionMenu = false },
                                    ) {
                                        sessionsForCurrentHost.forEachIndexed { index, bridge ->
                                            val isCurrentSession = bridge.sessionId == currentBridge?.sessionId
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(R.string.console_menu_session_number, index + 1),
                                                        fontWeight = if (isCurrentSession) FontWeight.Bold else null,
                                                    )
                                                },
                                                onClick = {
                                                    showSwitchSessionMenu = false
                                                    showMenu = false
                                                    val bridgeIndex = uiState.bridges.indexOfFirst {
                                                        it.sessionId == bridge.sessionId
                                                    }
                                                    if (bridgeIndex >= 0) {
                                                        selectBridgePreservingKeyboard(bridgeIndex)
                                                    }
                                                    termFocusRequester.requestFocus()
                                                },
                                                enabled = !isCurrentSession,
                                            )
                                        }
                                    }
                                }
                            }

                            // Disconnect/Close
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (!sessionOpen && disconnected) {
                                            stringResource(R.string.console_menu_close)
                                        } else {
                                            stringResource(R.string.list_host_disconnect)
                                        },
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showDisconnectDialog = true
                                },
                                enabled = currentBridge != null,
                                leadingIcon = {
                                    Icon(Icons.Default.LinkOff, null)
                                },
                            )

                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.console_menu_connection_info)) },
                                onClick = {
                                    showMenu = false
                                    showConnectionInfoDialog = true
                                },
                                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                enabled = currentBridge != null,
                            )

                            // URL Scan
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.console_menu_urlscan)) },
                                onClick = {
                                    showMenu = false
                                    currentBridge?.let { bridge ->
                                        scannedUrls = bridge.scanForURLs()
                                        showUrlScanDialog = true
                                    }
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Link, contentDescription = null)
                                },
                                enabled = currentBridge != null,
                            )

                            // Resize
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.console_menu_resize)) },
                                onClick = {
                                    showMenu = false
                                    showResizeDialog = true
                                },
                                enabled = sessionOpen,
                            )

                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.keyboard_settings_title)) },
                                onClick = {
                                    showMenu = false
                                    showKeyboardSettings = true
                                },
                                enabled = currentBridge != null,
                            )

                            // Compose mode (IME) toggle — persistent entry so users can always
                            // enable multi-byte IME composition (Japanese, Chinese, Korean, etc.)
                            // even when the optional IME key on the special-keys row is hidden.
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.console_menu_compose_mode)) },
                                onClick = {
                                    showMenu = false
                                    composeController?.toggleComposeMode()
                                },
                                enabled = composeController != null,
                                leadingIcon = {
                                    Icon(Icons.Default.Language, contentDescription = null)
                                },
                                trailingIcon = {
                                    Checkbox(
                                        checked = composeController?.isComposeModeActive == true,
                                        onCheckedChange = null,
                                    )
                                },
                            )

                            // Port Forwards (if available)
                            if (canForwardPorts) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.console_menu_portforwards)) },
                                    onClick = {
                                        showMenu = false
                                        currentBridge.host.id.let {
                                            onNavigateToPortForwards(
                                                it,
                                            )
                                        }
                                    },
                                    enabled = sessionOpen,
                                )
                            }

                            // Fullscreen toggle
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pref_fullscreen_title)) },
                                onClick = {
                                    fullscreen = !fullscreen
                                    prefs.edit { putBoolean("fullscreen", fullscreen) }
                                },
                                trailingIcon = {
                                    Checkbox(
                                        checked = fullscreen,
                                        onCheckedChange = null,
                                    )
                                },
                            )

                            // Title bar auto-hide toggle
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pref_titlebarhide_title)) },
                                onClick = {
                                    titleBarHide = !titleBarHide
                                    prefs.edit { putBoolean("titlebarhide", titleBarHide) }
                                    handleTerminalInteraction(isTerminalTap = true)
                                },
                                trailingIcon = {
                                    Checkbox(
                                        checked = titleBarHide,
                                        onCheckedChange = null,
                                    )
                                },
                            )
                        }
                    }
                },
            )

            // Progress indicator for OSC 9;4 progress reporting
            val progressState = uiState.progressState
            if (progressState != null && progressState != ProgressState.HIDDEN) {
                val progressColor = when (progressState) {
                    ProgressState.ERROR -> MaterialTheme.colorScheme.error
                    ProgressState.WARNING -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                }

                if (progressState == ProgressState.INDETERMINATE) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = titleBarHeight),
                        color = progressColor,
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { uiState.progressValue / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = titleBarHeight),
                        color = progressColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionDisconnectDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Text(stringResource(R.string.disconnect_session_alert))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
            ) {
                Text(stringResource(R.string.button_yes))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.button_no))
            }
        },
    )
}

@Composable
internal fun SessionPickerDialog(
    bridges: List<TerminalBridge>,
    currentBridgeIndex: Int,
    onDismiss: () -> Unit,
    onSelectBridge: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.console_switch_session))
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
            ) {
                items(
                    count = bridges.size,
                ) { index ->
                    val bridge = bridges[index]
                    TextButton(
                        onClick = { onSelectBridge(index) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (index == currentBridgeIndex) {
                                "\u2022 ${bridge.host.nickname}"
                            } else {
                                bridge.host.nickname
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.button_cancel))
            }
        },
    )
}
