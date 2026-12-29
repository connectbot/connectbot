[![Build Status](https://github.com/connectbot/connectbot/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/connectbot/connectbot/actions/workflows/ci.yml)

# ConnectBot

ConnectBot is a [Secure Shell](https://en.wikipedia.org/wiki/Secure_Shell)
client for Android that lets you connect to remote servers over a
cryptographically secure link.

### Security key support

Sign in to SSH servers with a FIDO2 security key or YubiKey PIV over USB or
NFC. Your private key stays on the security key.

### Post-quantum support

ConnectBot supports hybrid ML-KEM-768/X25519 or SNTRUP761/X25519 key exchange.
ML-DSA-44/Ed25519 and ML-DSA-87/P-384 are available for host and client
authentication with a compatible provider and server. These exportable software
keys support optional passphrase encryption. Open **Connection info** to check
the negotiated key exchange and server host key separately. [Learn about
post-quantum SSH](https://connectbot.org/guides/post-quantum-ssh/).

## How to install

For details on signing key rotation and how to check APK signatures for
Google Play and GitHub releases, see [Verify your ConnectBot installation](https://connectbot.org/guides/verify-installation/).

### Google Play

[![Get it on Google Play][2]][1]

  [1]: https://play.google.com/store/apps/details?id=org.connectbot
  [2]: https://developer.android.com/images/brand/en_generic_rgb_wo_60.png

The easiest way to get ConnectBot is to [install it from Google Play][1].

### Download a release

ConnectBot can be downloaded from [releases](
https://github.com/connectbot/connectbot/releases) on GitHub. There are
two versions:

-  `google` &mdash; for a version that uses Google Play Services
   to handle upgrading the cryptography provider
-  `oss` &mdash; includes the cryptography provider in the APK which
   increases its size by a few megabytes.

## Architecture

### Major dependencies

The ConnectBot app uses these libraries to provide its functionality:
* [ConnectBot Terminal](https://github.com/connectbot/termlib) &mdash; the
  terminal emulator used by the app is also created and maintained by the
  ConnectBot author, Kenny Root.
* [ConnectBot SSH (cbssh)](https://github.com/connectbot/cbssh) &mdash; a
  Kotlin SSH client library for authentication, interactive shells, SFTP,
  and port forwarding.
* [ConnectBot Telnet (cbtelnet)](https://github.com/connectbot/cbtelnet)
  &mdash; a Kotlin Telnet client library with coroutine-based sessions.

## Compiling

### Android Studio

ConnectBot is most easily developed in [Android Studio](
https://developer.android.com/studio/). You can import this project
directly from its project creation screen by importing from the GitHub URL.

### Command line

To compile ConnectBot using `gradlew`, you must first specify where your
Android SDK is via the `ANDROID_SDK_HOME` environment variable. Then
you can invoke the Gradle wrapper to build:

```sh
./gradlew build
```

### Continuous integration

ConnectBot uses [GitHub Actions](https://github.com/connectbot/connectbot/actions)
for continuous integration. The workflow is defined in
`.github/workflows/ci.yml`.

#### Running workflows locally with `act`

In general, simply running `./gradlew build` should cover all the
checks run in the GitHub Actions continuous integration workflow, but you can
run GitHub Actions workflows locally using [`nektos/act`](https://github.com/nektos/act).
This requires Docker to be installed and running.

To run the main CI workflow (`ci.yml`):

```sh
act -W .github/workflows/ci.yml
```

## Sponsors

<a href="https://blacksmith.sh/"><img src=".github/blacksmith-powered-wob.png" alt="CI powered by Blacksmith" width="400"></a>
