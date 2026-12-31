# Change Log
All notable changes to this project will be documented in this file.
This project adheres to [Semantic Versioning](https://semver.org/).

## [1.12.3][1.12.3]

### Added
- Review suggested SSH compatibility exceptions for an older server after a failed connection. Changes apply only to that host after you approve and save them.
- Import and use resident P-384 (ES384) keys from compatible FIDO2 security keys.

### Changed
- Improve host icon contrast on light backgrounds.
- Translate SSH compatibility guidance and update Dutch translations.

### Fixed
- Prevent a crash when adding a host or opening Settings after upgrading from a version that stored numeric profile IDs.
- Keep USB security keys connected during PIN entry and retry failed USB report descriptor reads.
- Restore Gboard voice typing in compose mode and keep keyboard input and accessibility focused on the active terminal when switching sessions.
- Preserve terminal hyperlink targets across lines and panes.
- Fix bounds checks for terminal scrolling, cursor movement and image placement.
- Improve RSA authentication with older OpenSSH servers and handle SSH agent requests split across packets.

## [1.12.2][1.12.2]

### Changed
- Log provider errors in Help → View Logs to help diagnose unavailable hybrid SSH keys.
- Update translations.

### Fixed
- Open older SSH and Telnet shortcuts with the correct username and port.
- Restore password login when an SSH server rejects keyboard-interactive authentication before prompting.
- Keep volume button, clipboard and font shortcuts working when the console title bar has focus.
- Hide SSH key and agent settings for Telnet and local connections.
- Prevent pending port forwards from blocking SSH disconnection and close unfinished tunnels.
- Report SOCKS connection success only after the SSH server opens the connection.
- Keep the terminal responsive after a cancelled write and report interrupted file transfers.
- Prevent a crash during ECDH key exchange on Android versions before 8.0.

## [1.12.1][1.12.1]

### Added
- Search hosts by nickname, hostname, username or port and public keys by nickname or key type.
- Generate, import and use hybrid ML-DSA-87/P-384 keys for SSH authentication on compatible devices and servers.

### Fixed
- Restore Ed25519 key loading and generation and fix key export on older Android versions.
- Distinguish unreadable unencrypted keys from incorrect passwords.
- Release forwarded ports when disconnecting or reconnecting.
- Handle attempts to open an SSH session while the connection is closing.
- Scroll expanded SSH algorithm controls into view.

## [1.12.0][1.12.0]

### Added
- Verify hybrid ML-DSA-44/Ed25519 SSH host keys and generate hybrid login keys on compatible devices and servers.
- Check negotiated algorithms in Connection info, including whether the SSH session uses post-quantum key exchange such as ML-KEM-768/X25519 or SNTRUP761/X25519.
- Configure SSH cryptographic policies globally or per host, including a Future preset requiring hybrid key exchange.
- Build custom terminal keyboards with layers, shortcuts and reusable macros.
- Authenticate with FIDO2 security keys and YubiKey PIV over USB or NFC.
- Send and receive files with Z-Modem over SSH and Telnet.
- Search Settings, adjust terminal font weight and customize volume buttons.

### Changed
- Migrate SSH connections to ConnectBot's Kotlin SSH library (sshlib 0.6.13).
- Suggest names for imported fonts and display the font size while resizing terminal text.

## [1.11.3][1.11.3]

### Fixed
- Offer the hybrid ML-KEM-768 and X25519 SSH key exchange when the bundled ML-KEM implementation is available and the Android provider cannot supply it.

## [1.11.2][1.11.2]

### Fixed
- Skip Android cryptographic providers that advertise X25519 but fail when used, and fall back to Tink if needed.

## [1.11.1][1.11.1]

### Added
- Add a known hosts management screen to view, import, and remove trusted keys from the host editor
- Show recent app exit reasons in View Logs and allow saving the most recent available native crash report
- Add a profile setting to choose whether bold text uses bright ANSI colors
- Support ECDSA keys when forwarding the SSH authentication agent

### Fixed
- Fix a session picker crash when multiple connections use the same saved host
- Apply the terminal keyboard vibration preference to all keys and immediately reflect preference changes
- Prevent crashes and duplicate closes during SSH connection teardown
- Reject cyclic, missing, or excessively long SSH jump host chains and clean up connections when a hop fails
- Handle blank host shortcut labels and report shortcut creation failures
- Keep imported keys available for retry when saving fails and prevent duplicate saves
- Handle Android rejecting background service startup while keeping service binding usable
- Report local shell native library loading failures as connection errors
- Ignore back events from detached inputs
- Handle terminal clipboard service failures without ending the session and move clipboard operations off the UI thread
- Disconnect gracefully when character decoding fails
- Prevent duplicate terminal relay readers and buffer corruption during connection startup
- Fix dropdown positioning crashes in short windows
- Apply language changes using the correct localized context
- Report Curve25519 and ML-KEM hybrid key generation or agreement failures as connection errors instead of crashing
- Prevent terminal accessibility crashes from stale or overlapping semantic ranges and correctly handle wide and combining characters
- Fix bidirectional text rendering crashes when Unicode paragraph separators occur within a terminal row

### Changed
- Probe whether SSH public keys are accepted before attempting authentication to reduce rejected login attempts, and report when no authentication methods remain
- Speed up rendering of shaded block characters by batching stipple drawing

### Translations
- Correct Arabic and Portuguese string formats that could cause crashes

### Dependencies
- Update ConnectBot sshlib (trilead-ssh2) from 2.2.48 to 2.2.50
- Update ConnectBot termlib from 0.3.11 to 0.3.13

## [1.11.0][1.11.0]

### Added
- Restore in-console session switching with preserved keyboard state and an optional swipe gesture
- Add controls for full IME mode and for choosing whether Ctrl and Alt shortcuts use direct terminal input or the IME
- Add profile-level support for iTerm2 and Kitty inline images, with off, per-session consent, and always-on policies
- Add font shaping and fallback for Arabic and other complex scripts
- Add improved rendering for combining characters, emoji sequences, box-drawing characters, and block characters
- Add Mosh transport support with configurable per-host server network timeouts
- Add action-based post-login automation to run sequence of prompts, inputs, delays, and port forward triggers
- Add direct navigation to edit a host's profile from the host editor screen
- Restore the optional Page Up and Page Down gesture in the console
- Add host list indicators for unread output and connections needing attention, including disconnect reasons
- Add richer session notifications, connection loss alerts, and per-session terminal bell muting

### Fixed
- Show bell notifications only while ConnectBot is not visible, and route bells through the currently visible console
- Keep the console visible when the network drops and correctly detect VPN connectivity while reconnecting
- Correctly copy terminal selections, including selections that cross the scrollback boundary
- Improve IME input handling for Hangul, backspaces, wide characters, cursor context, and paste actions
- Require bare domains detected as URLs to end at a token boundary
- Handle malformed terminal OSC input without exposing its payload in logs
- Close SSH sessions immediately on clean exit (such as Ctrl-D or exit command) instead of prompting to reconnect
- Fix SSH teardown race condition when receiving remote EOF
- Fix biometric RSA key authentication with Android Keystore by preferring RSA-SHA2 when servers omit signature algorithm advertisements
- Accept any MIME type when importing JSON configurations to support various document providers, and enforce a safe file size limit
- Reopen the software keyboard reliably when tapping the terminal
- Preserve terminal dimensions when reconnecting SSH sessions
- Keep background connection support enabled when notification permission is denied or connection alerts are disabled
- Hide the software keyboard before navigating away from the console
- Keep the title bar visible while the overflow menu is open without extending its timer when using terminal keys
- Limit nickname autofill to initial host creation so editing connection details does not overwrite existing nicknames

### Changed
- Improve terminal rendering performance with frame-aware updates and less work on the UI thread
- Unify editor screens (hosts, port forwards, pubkeys, profiles, palettes) with a floating save button, unsaved change tracking, discard confirmation, and improved keyboard handling
- Convert the port forward editor from a dialog to a full-screen editor
- Send terminal pixel dimensions in addition to rows and columns on resize
- Reduce network queries during startup by querying only the active network
- Show terminal keys by default and remove their text input button; text input remains available from the title bar
- Keep protocol selection and connection details visible in the host editor, with advanced options limited to IP version, password, and Mosh settings

### Translations
- Update translations
- Correct Indonesian SSH terminology and other machine and human translation errors

### Dependencies
- Update ConnectBot termlib from 0.1.0 to 0.3.11

## [1.10.9][1.10.9]

### Fixed
- Match stored SSH key types and Java provider algorithm names case-insensitively, while preserving case-sensitive SSH wire algorithm matching

### Translations
- Update translations

## [1.10.8][1.10.8]

### Added
- Make JSON import permissive, ignoring newer schema versions and unknown fields instead of failing
- Hook up keep screen on preference in console screen (fixing a regression in Compose migration)
- Restore URL scanning in console screen using termlib API
- Display server authentication banners, including safely linkified URLs, during "none" authentication
- Apply app-specific terminal shortcuts to input from software keyboards

### Fixed
- Expand known RSA host keys to also support SHA-2 algorithms (`rsa-sha2-512`, `rsa-sha2-256`) so servers that no longer support the older `ssh-rsa` algorithm can still negotiate successfully
- Fix punctuation matching for machine-translated strings and clean up translations (thanks @segfault-bilibili)
- Fix copying and exporting Ed25519 private keys in OpenSSH and PEM formats (thanks @Moret84)
- Avoid showing a duplicate `SHA256:` prefix in host key fingerprints
- Improve authentication banner layout so longer content has enough space

### Changed
- Clarify nickname behavior in host editor: expand host/port fields and only synchronize nickname with host/user details if they match "quick connect", avoiding synchronization when advanced options are expanded
- Update target SDK to 36 and compile SDK to 37

### Dependencies
- Bump dependencies (termlib to 0.1.0, sshlib to 2.2.48, Compose BOM, Gradle wrapper to 9.5.1, KSP, Spotless, Kotlin compiler plugin, actionlint, and other libraries)

## [1.10.7][1.10.7]
### Added
- Downloadable language packs to reduce install size; users can also download languages from Settings
- Source address field for port forwards
- Import private key from clipboard via text dialog
- Edit key nickname at import time
- Context menu paste in console screen

### Fixed
- Double press on special keys
- Disconnect host when deleting it
- Telnet connections no longer crash the app when violating internal contracts
- Warning shown when notification permission is denied, explaining background connection loss
- Scroll position no longer drifts when new output arrives while scrolled up in history
- Enter key now works correctly when typed as a newline character from some IMEs
- Clear scrollback (ESC[3J) now works correctly

### Changed
- Terminal rendering performance improved by only redrawing changed rows and aligning updates with vsync

## [1.10.6][1.10.6]
### Fixed
- Better network connection tracking for reconnects
- Japanese translation corrections
- More efficient terminal updates
- Support IMEs that use ACTION_MULTIPLE
- Respect Delete/Backspace key preference

## [1.10.5][1.10.5]
### Fixed
- Fixed the top bar appearing when touching terminal keys
- Added back some haptic feedback to arrow terminal keys
- Disconnect dialog now has a policy to only show when needed
- Only open URLs for destinations safe to open
- Console screen does not interpret touches as copy
- Dead key handling for hardware keyboards

### Added
- Double-click on console screen to select by word
- Context menu for copy button on console screen

### Changed
- Updated French translations (thanks @grenagt)

## [1.10.4][1.10.4]
### Fixed
- Console insets for API 29 were too large
- Encrypted keys now have password prompts
- Long pastes no longer drop characters
- Gaps in background at certain sizes
- External keyboards now work with non-US keymaps

### Added
- More character encodings in Profiles

## [1.10.3][1.10.3]
### Fixed
- More input fixes; all soft keyboards seem fixed
- Home key mapping corrected
- Legacy migration more tolerant of NULLs in database
- System bar color fixed in older API versions
- Color schemes update in profile editor after adding new scheme
- No crash when no https:// handler on device (e.g., Zebra devices)

### Changed
- Auto-correct disabled on custom font field

## [1.10.2][1.10.2]
### Fixed
- Control and other meta modifiers from IMEs are now working again

### Changed
- URL highlight from bare text disabled until fixed
- Bold-as-bright enabled by default (by nindanaoto)

## [1.10.1][1.10.1]
### Added
- Ability to select light/dark theme in settings
- More clickable URLs

### Fixed
- Non-ASCII characters (e.g., üé) can be typed again
- SSH host key rotation for RSA keys no longer crashes
- URLs with no handlers no longer crash

## [1.10.0][1.10.0]
### Added
- Complete rewrite the of the UI using Jetpack Compose
- Support for Biometric authentication for SSH keys (by nindanaoto)
- Support for ProxyJump (jump hosts) and chained jump hosts (by nindanaoto)
- Support for OSC 52 clipboard operations (by nindanaoto)
- Support for OSC 9;4 progress reporting (by nindanaoto)
- Downloadable fonts and local font support (by nindanaoto)
- Profile system for bundling terminal settings (by nindanaoto)
- Host configuration export/import via JSON (by nindanaoto)
- Support importing Ed25519 keys from PKCS#8/PEM format (by nindanaoto)
- Customization for shortcuts
- Dynamic colors support in theme
- IPv4/IPv6 setting for Hosts (by ppb2020)
- Optional biometric/PIN authentication on app launch
- OSC 8 hyperlink support
- In-app language switching in Settings
- Save login password per host
- Duplicate host option in host list context menu

### Changed
- Migrated database to Room
- Converted build system and codebase to Kotlin
- Updated terminal library; now using ConnectBot's termlib (w/ libvterm)
- Updated to new SSH library; now supports Post-Quantum Cryptography ML-KEM
- Public Key list now uses a FAB menu
- Allow multiple known keys per host to support key migration
- Color scheme settings moved under Profiles
- Network status messages shown as top banner (Snackbar) instead of terminal output
- Resizable floating text input dialog with various improvements
- ProxyJump now uses the jump host's own profile for host key verification

### Translations
- Update translations
- Localize color schemes, fonts, profiles, and more
- Support system per-app language settings

### Dependencies
- Update dependencies

## [1.9.13][1.9.13]
### Added
- Add database foreign key constraints with cascade deletes (by Steffen Heil | secforge)
- Add support for ChaCha20 cipher

### Changed
- Update targetSdkVersion to 35
- Convert the build system to Kotlin
- Opt out of edge-to-edge display for now

### Fixed
- Make PromptHelper more reliable

### Translations
- Update translations

### Dependencies
- Update dependencies

## [1.9.12][1.9.12]
### Changed
- Updated to API 34
- Set foreground service type to "remote messaging"

## [1.9.11][1.9.11]
### Fixed
- Fix Persistent notification no longer working (#1352) (by rcheze)

### Added
- Allow connecting to IPv6 Link-local addresses (by Antonis Kanouras)

### Changed
- Update to a newer sshlib with fixes for EdDSA providers in Google Play Services
- Configure Ed25519 key generation to use 255 bits
- Add reference to monochrome icon (by Niklas Höher)
- Improve Proguard rules by ignoring `@Nullable` annotations
- Upload native debug symbols during build
- Pin GitHub Actions to use macOS 13 to avoid emulator issues
- Pin all used GitHub Actions for improved security and reproducibility
- Improve and update CI/CD workflows

### Translations
- Add Turkmen translations
- Automated translation imports from Launchpad
- Fix translations export tool

### Dependencies
- Update dependencies

## [1.9.10][1.9.10]
### Fixed
- Allow underscores in the hostmask (by Brian J. Murrell)
- Fix click failure for emulated keys on Android > 12 when scrolling to max position (by Andreas Richter)
- Fix accidental size bloat in Play Store release build
- Fix issues with the remote signing workflow in CI/CD

### Changed
- Update sshlib to 2.2.22 for mitigation against the Terrapin attack
- Update sshlib to 2.2.23 to fix transitive dependencies from Tink
- Update the Android SDK to the newest version (targetSdkVersion 33)
- Update Android Gradle Plugin to 7.2.2
- Improve build configuration
- Improve CI/CD workflows
- Update translations installation workflow

### Added
- Monochrome app icon support (by JFronny)

### Translations
- Automated translation imports from Launchpad

### Dependencies
- Update dependencies

## [1.9.9][1.9.9]
### Fixed
- Fix text selection for certain font sizes (by Pavel Roskin)
- Fix lint warnings (by Hannes Achleitner)

### Changed
- Simplified code (by Hannes Achleitner)
- Update to Gradle 7.2
- Set compileSdkVersion to 31
- Simplify NDK (by Hannes Achleitner)
- Move to upstream android-emulator-runner
- Exclude accessibility testing (related to Espresso dependency update)

### Translations
- Updated some Finnish translations (by Perry Thompson)
- Automated translation imports from Launchpad
- Translation infrastructure updates (export with new CLDR, use new plurals from CLDR)

### Dependencies
- Update dependencies

## [1.9.8][1.9.8]
### Fixed
- Issue on some MediaTek phones where arithmetic errors show up
  when connecting using Ed25519.

## [1.9.7][1.9.7]
### Fixed
- Added support for rsa-sha2-512 by updating sshlib

## [1.9.6][1.9.6]
### Fixed
- Fixed crash when using tmux

## [1.9.5][1.9.5]
### Fixed
- This fixes an incompatibility with OpenSSH 7.8

## [1.9.0-alpha1][1.9.0-alpha1]
### Changed
- Major Material Design overhaul of UI.
- Improved cut-and-paste interface.

### Added
- Tabs are now used on large screens.
- Keyboard shortcuts and EULA in help menu.
- Terminal mouse support including mouse wheel.
- Full IPv6 host support.

### Removed
- No more intro wizard on first start.
- No more outdated physical or virtual keyboard instructions.

## [1.8.6][1.8.6] - 2015-08-24
### Fixed
- Crash due to no grantpt symbol in newer NDK was fixed.

## [1.8.5][1.8.5] - 2015-08-11
### Added
- Mouse support for right click and selection and mouse wheel
  (third button) to paste.
- Hot keys for keyboard including Ctrl - and Ctrl + for decreasing
  and increasing font resolution and Ctrl Shift V for pasting.
- Running notification now has a "disconnect all" button to
  quickly close all connections.
- Support for all ABIs including x86, MIPS, aarch64.

### Changed
- Default RSA key size is now 2048 bits.
- New soft keypad including directional arrows.
- Moved from ViewFlipper to ViewPager for better swipe handling in
  the console.

### Fixed
- Pubkeys now have the correct strength listed in the pubkey list.
- EC key operations would fail on some devices.
- Connecting to a host from the host list no longer asks which
  app you want to use.
- The text in the entropy gathering dialog is now scaled correctly.
- Touch slop was not correctly scaled when determining dragging.

## [1.8.4][1.8.4] - 2015-04-19
### Fixed
- Key exchange and host key algorithm preference order was not being
  respected.
- ECDH would sometimes fail because the shared secret would be encoded
  as a negative integer.
- DSA host key support was broken from the beginning of the v1.8 series.
- Connections would sometimes close when leaving ConnectBot.
- Telnet port range too high will no longer cause crashes.

### Added
- More context is given for failures to connect via SSH which should
  reveal why a host might be incompatible with ConnectBot.
- SSH key exchange algorithm will now be printed upon connection.
- All addresses for a particular host will be tried when connecting
  (including IPv6).

## [1.8.3][1.8.3] - 2015-04-02
### Fixed
- Only enable EC support when the device supports it.
- Default font size scales with the device display density.
- Color picker scales correctly depending on device density.
- Color picker color numbers are now localized


[1.12.3]: https://github.com/connectbot/connectbot/compare/v1.12.2...v1.12.3
[1.12.2]: https://github.com/connectbot/connectbot/compare/v1.12.1...v1.12.2
[1.12.1]: https://github.com/connectbot/connectbot/compare/v1.12.0...v1.12.1
[1.12.0]: https://github.com/connectbot/connectbot/compare/v1.11.3...v1.12.0
[1.11.3]: https://github.com/connectbot/connectbot/compare/v1.11.2...v1.11.3
[1.11.2]: https://github.com/connectbot/connectbot/compare/v1.11.1...v1.11.2
[1.11.1]: https://github.com/connectbot/connectbot/compare/v1.11.0...v1.11.1
[1.11.0]: https://github.com/connectbot/connectbot/compare/v1.10.9...v1.11.0
[1.10.9]: https://github.com/connectbot/connectbot/compare/v1.10.8...v1.10.9
[1.10.8]: https://github.com/connectbot/connectbot/compare/v1.10.7...v1.10.8
[1.10.7]: https://github.com/connectbot/connectbot/compare/v1.10.6...v1.10.7
[1.10.6]: https://github.com/connectbot/connectbot/compare/v1.10.5...v1.10.6
[1.10.5]: https://github.com/connectbot/connectbot/compare/v1.10.4...v1.10.5
[1.10.4]: https://github.com/connectbot/connectbot/compare/v1.10.3...v1.10.4
[1.10.3]: https://github.com/connectbot/connectbot/compare/v1.10.2...v1.10.3
[1.10.2]: https://github.com/connectbot/connectbot/compare/v1.10.1...v1.10.2
[1.10.1]: https://github.com/connectbot/connectbot/compare/v1.10.0...v1.10.1
[1.10.0]: https://github.com/connectbot/connectbot/compare/v1.9.13...v1.10.0
[1.9.13]: https://github.com/connectbot/connectbot/compare/v1.9.12...v1.9.13
[1.9.12]: https://github.com/connectbot/connectbot/compare/v1.9.11...v1.9.12
[1.9.11]: https://github.com/connectbot/connectbot/compare/v1.9.10...v1.9.11
[1.9.10]: https://github.com/connectbot/connectbot/compare/v1.9.9...v1.9.10
[1.9.9]: https://github.com/connectbot/connectbot/compare/v1.9.8...v1.9.9
[1.9.8]: https://github.com/connectbot/connectbot/compare/v1.9.7...v1.9.8
[1.9.7]: https://github.com/connectbot/connectbot/compare/v1.9.6...v1.9.7
[1.9.6]: https://github.com/connectbot/connectbot/compare/v1.9.5...v1.9.6
[1.9.5]: https://github.com/connectbot/connectbot/compare/v1.9.4...v1.9.5
[1.9.0-alpha1]: https://github.com/connectbot/connectbot/compare/v1.8.6...v1.9.0-alpha1
[1.8.6]: https://github.com/connectbot/connectbot/compare/v1.8.5...v1.8.6
[1.8.5]: https://github.com/connectbot/connectbot/compare/v1.8.4...v1.8.5
[1.8.4]: https://github.com/connectbot/connectbot/compare/v1.8.3...v1.8.4
[1.8.3]: https://github.com/connectbot/connectbot/compare/v1.8.2...v1.8.3
