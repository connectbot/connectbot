/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2007-2026 Kenny Root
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

package org.connectbot.util

/**
 * @author Kenny Root
 */
object PreferenceConstants {
    const val MEMKEYS: String = "memkeys"

    /** How long, in seconds, the connection to a YubiKey stays open after use; 0 closes it right away. */
    const val PIV_SESSION_IDLE_SECONDS: String = "pivSessionIdleSeconds"
    const val PIV_SESSION_IDLE_SECONDS_DEFAULT: String = "300"

    const val SCROLLBACK: String = "scrollback"

    const val ROTATION: String = "rotation"

    const val BACKUP_KEYS: String = "backupkeys"
    const val BACKUP_KEYS_DEFAULT: Boolean = false

    const val ROTATION_DEFAULT: String = "Default"
    const val ROTATION_LANDSCAPE: String = "Force landscape"
    const val ROTATION_PORTRAIT: String = "Force portrait"
    const val ROTATION_AUTO: String = "Automatic"

    const val FULLSCREEN: String = "fullscreen"
    const val TITLEBARHIDE: String = "titlebarhide"
    const val SHOW_TERMINAL_ACCESSIBILITY_CONTROLS = "show_terminal_accessibility_controls"
    const val PG_UPDN_GESTURE: String = "pgupdngesture"
    const val SWIPE_SESSIONS: String = "swipeSessions"

    const val KEYMODE: String = "keymode"
    const val KEY_ALWAYS_VISIBLE: String = "alwaysvisible"
    const val IME_TOGGLE_KEY: String = "imetogglekey"
    const val IME_SHORTCUT_INPUT_MODE: String = "imeShortcutInputMode"

    const val KEYMODE_RIGHT: String = "Use right-side keys"
    const val KEYMODE_LEFT: String = "Use left-side keys"
    const val KEYMODE_NONE: String = "none"

    const val CAMERA: String = "camera"

    const val CAMERA_CTRLA_SPACE: String = "Ctrl+A then Space"
    const val CAMERA_CTRLA: String = "Ctrl+A"
    const val CAMERA_ESC: String = "Esc"
    const val CAMERA_ESC_A: String = "Esc+A"

    const val KEEP_ALIVE: String = "keepalive"

    const val WIFI_LOCK: String = "wifilock"

    const val BUMPY_ARROWS: String = "bumpyarrows"

    const val SORT_BY_COLOR: String = "sortByColor"

    const val BELL: String = "bell"
    const val BELL_VOLUME: String = "bellVolume"
    const val BELL_VIBRATE: String = "bellVibrate"
    const val BELL_NOTIFICATION: String = "bellNotification"
    const val CONNECTION_LOST_NOTIFICATION: String = "connectionLostNotification"
    const val DEFAULT_BELL_VOLUME: Float = 0.25f

    // Retain the historical key so saved notification opt-outs remain alert opt-outs.
    const val CONNECTION_ALERTS: String = "connPersist"
    const val NOTIFICATION_PERMISSION_REQUESTED: String = "notificationPermissionRequested"
    const val NOTIFICATION_PERMISSION_DENIED: String = "notificationPermissionDenied"

    const val ZMODEM = "zmodem"

    const val MOSH_RELEASE_TAG: String = "moshReleaseTag"

    const val SHIFT_FKEYS: String = "shiftfkeys"
    const val CTRL_FKEYS: String = "ctrlfkeys"
    const val VOLUME_FONT: String = "volumefont"
    const val STICKY_MODIFIERS: String = "stickymodifiers"
    const val YES: String = "yes"
    const val NO: String = "no"
    const val ALT: String = "alt"

    /* Backup identifiers */
    const val BACKUP_PREF_KEY: String = "prefs"

    /* Security */
    const val AUTH_ON_LAUNCH: String = "authOnLaunch"

    /* Font settings */
    const val FONT_FAMILY: String = "fontFamily"
    const val FONT_FAMILY_DEFAULT: String = "SYSTEM_DEFAULT"
    const val CUSTOM_FONTS: String = "customFonts"

    /* Theme */
    const val THEME_MODE: String = "themeMode"
}
