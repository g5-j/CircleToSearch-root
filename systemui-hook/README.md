# Circle to Search — SystemUI LSPosed Module

This module hooks the Android SystemUI navigation-bar view hierarchy and adds a Circle to Search shortcut to the HyperOS navigation bar.

## Requirements

- Root access.
- LSPosed enabled.
- Android/ROM with a compatible navigation-bar implementation.
- Circle to Search available on the device.

The current implementation is developed against HyperOS 2 / Android 15 and is experimental.

## Install and enable

1. Build or install `systemui-hook-debug.apk`.
2. Enable **Circle to Search - SystemUI** in LSPosed.
3. Set the module scope to **`com.android.systemui` only**.
4. Restart SystemUI or reboot.
5. Tap the new navigation-bar shortcut.

No Accessibility Service is required. The separate legacy application APK is not required for this module.

If SystemUI becomes unstable, disable this module in LSPosed and reboot.

## Build

Debug:

    ./gradlew --no-daemon :systemui-hook:assembleDebug

Release:

    ./gradlew --no-daemon :systemui-hook:assembleRelease

APK outputs:

- `systemui-hook/build/outputs/apk/debug/systemui-hook-debug.apk`
- `systemui-hook/build/outputs/apk/release/systemui-hook-release.apk`

## Attribution and license

This repository is a modified fork of [CircleToSearch](https://github.com/muhammadhaseebiqbal-dev/CircleToSearch) by **muhammadhaseebiqbal-dev**. The upstream project is licensed under **GNU GPL v3.0**. Original copyright notices and license terms remain in effect; this fork’s changes are maintained by **g5-j**.

See the repository [LICENSE](../LICENSE).
