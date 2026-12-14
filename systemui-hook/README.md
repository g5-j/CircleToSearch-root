# SystemUI Probe (first implementation stage)

This is a read-only LSPosed module. It targets the SystemUI processes and records the runtime view hierarchy only for navigation-bar window types when Android attaches a window through `ViewRootImpl.setView`.

It does **not** add a navigation button yet. The purpose of this stage is to identify the real HyperOS 2 navigation-bar container and its child views on the device before writing a mutating hook.

The probe logs view class names, resource IDs, dimensions, visibility, clickability, and child counts. It does not read displayed text, notification contents, or change SystemUI views.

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
4. Restart SystemUI using the normal device UI, or reboot.
5. Switch navigation mode once so the navigation window is recreated.
6. Collect log entries containing `[CTS-SystemUI-Probe]`.

## Safety

This probe does not write to SystemUI APKs, overlays, or framework files. If SystemUI becomes unstable, disable the module in LSPosed and reboot.
