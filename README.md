<div align="center">
  <img src="app/src/assets/logo.png" alt="Circle to Search logo" width="140"/>
  <h1>Circle to Search — HyperOS SystemUI Module</h1>
  <p><b>A root-enabled LSPosed module that adds a native Circle to Search shortcut to the HyperOS navigation bar.</b></p>
  <p><a href="https://github.com/g5-j/CircleToSearch-root/releases">Releases</a> · <a href="https://github.com/g5-j/CircleToSearch-root/actions">Builds</a> · <a href="https://github.com/muhammadhaseebiqbal-dev/CircleToSearch">Original project</a></p>
</div>

---

## Overview

This repository is a modified fork of **CircleToSearch** by **muhammadhaseebiqbal-dev**. The original project provides the Circle to Search invocation logic and Android application foundation. This fork adds an experimental LSPosed implementation for placing a dedicated shortcut directly inside the HyperOS SystemUI navigation bar.

The active navigation-button implementation is the `systemui-hook` module. The original `app` module and its assets remain in the source tree, but its APK is not included in CI build artifacts or GitHub Releases.

## Features

- Adds a dedicated Circle to Search button to the HyperOS 2 three-button navigation bar.
- Hooks the SystemUI navigation-bar view hierarchy through LSPosed.
- Reuses an existing navigation-bar spacer slot where available to minimize changes to the original button layout.
- Invokes the system Voice Interaction service to request Circle to Search.
- Builds and publishes the LSPosed APK through GitHub Actions.

## Requirements

- Android with a compatible navigation-bar implementation.
- Root access.
- LSPosed.
- Circle to Search supported and available on the device.

### Tested device

The current build has been tested on **Xiaomi Redmi 13C (gale) running HyperOS 2 / Android 15**. It works on this tested configuration. Compatibility with other Xiaomi models, Android versions, HyperOS builds, or third-party ROMs is **not guaranteed**; SystemUI internals vary between devices and updates. Install at your own risk and keep a way to disable the LSPosed module if your device behaves unexpectedly.

## Installation

1. Download the tested APK from [`releases/CircleToSearch-debug.apk`](./releases/CircleToSearch-debug.apk). You can also get the build from [GitHub Actions](https://github.com/g5-j/CircleToSearch-root/actions).
2. Install the APK.
3. Open LSPosed and enable **Circle to Search - SystemUI**.
4. Set the module scope to **`com.android.systemui` only**.
5. Restart SystemUI or reboot the device.
6. Tap the new navigation-bar shortcut.

The old Accessibility application APK is not required for this LSPosed navigation-button implementation. Do not enable an Accessibility Service for this module.

If SystemUI becomes unstable, disable the module in LSPosed and reboot.

## Build locally

    ./gradlew --no-daemon :systemui-hook:assembleDebug

Debug APK: `systemui-hook/build/outputs/apk/debug/systemui-hook-debug.apk`

Release APK:

    ./gradlew --no-daemon :systemui-hook:assembleRelease

## Automated builds and releases

- Pushes to `feature/hyperos-systemui-navigation-button` build the LSPosed debug APK and upload it as a workflow artifact.
- The tested build from run `49338632945` is also stored in `releases/CircleToSearch-debug.apk` on this branch.
- Pushing a version tag matching `v*` builds the release variant and publishes a GitHub Release with the APK attached.
- Example version tag: `v1.0.0`.

The release APK currently uses the Gradle debug signing key. For public production distribution, configure a private release keystore through GitHub Actions secrets.

## Original project and attribution

This repository is a fork of:

**CircleToSearch**  
Original author: **muhammadhaseebiqbal-dev**  
Original repository: https://github.com/muhammadhaseebiqbal-dev/CircleToSearch

The original project code, design, and applicable copyright notices remain attributed to their respective authors. This fork contains modifications and additional work by **g5-j**. Those changes do not replace or remove the original author’s rights or notices.

The upstream project is licensed under **GNU General Public License v3.0 (GPL-3.0)**. This fork retains that license. See [LICENSE](./LICENSE).

Additional acknowledgement from the upstream project: [MiCTS](https://github.com/parallelcc/MiCTS).

## Disclaimer

Circle to Search is a Google feature. This project is an independent community modification and is not affiliated with or endorsed by Google, Xiaomi, or LSPosed.

---

<div align="center">
  <sub>Fork maintained by <a href="https://github.com/g5-j">g5-j</a>. Original project by <a href="https://github.com/muhammadhaseebiqbal-dev">muhammadhaseebiqbal-dev</a>.</sub>
</div>
