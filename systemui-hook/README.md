# SystemUI Probe (first implementation stage)

This is deliberately a read-only LSPosed module. It targets the SystemUI processes and records the runtime view hierarchy when Android attaches a window through `ViewRootImpl.setView`.

It does **not** add a navigation button yet. The purpose of this first stage is to identify the real HyperOS 2 navigation-bar container and its child views on the device before writing a mutating hook.

## Build

```bash
./gradlew :systemui-hook:assembleDebug
```

APK:

`systemui-hook/build/outputs/apk/debug/systemui-hook-debug.apk`

## Install and inspect

1. Install the probe APK.
2. Enable **Circle to Search - SystemUI Probe** in LSPosed.
3. Keep its scope limited to SystemUI (the module recommends `com.android.systemui` and `com.miui.systemui`).
4. Reboot or restart SystemUI using the normal device UI.
5. Open the navigation bar / switch navigation mode once so its window is recreated.
6. Collect log entries containing `[CTS-SystemUI-Probe]`.

The probe only logs view class names, resource IDs, dimensions, visibility, clickability, and content descriptions. It does not read displayed text or change SystemUI views.

## Safety

If SystemUI becomes unstable, disable this module in LSPosed and reboot. This probe does not write to SystemUI APKs, overlays, or framework files.
