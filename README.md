# SchedSwitch

English | [简体中文](README.zh-CN.md)

A lightweight Android scheduler / VM tuning switcher with four adaptive profiles, per-app auto switch, timed revert, home-screen widgets, and liquid-glass UI.

## Privilege model (choose one of two)

Root and Shizuku are mutually exclusive; select one in the app's permission dialog:

- **Root**: uses `su` exclusively; Shizuku is not used. Tuning is delivered by the included `vm_tune` Magisk module (`/data/adb/modules/vm_tune`).
- **Shizuku / ADB**: uses Shizuku (`ShizukuProvider` + `UserService`) and the shell-level engine (`app/assets/shell_tune.sh`), which only writes nodes permitted by the shell identity. If the system denies cpufreq/VM writes, the app reports it.

## Four adaptive profiles

CPU limits are percentages of each cluster's `cpuinfo_max_freq`, snapped to `scaling_available_frequencies`; memory thresholds scale with `MemTotal`.

| Profile | Dynamic cap | Floor | Decision |
|---|---|---|---|
| A Conservative | 80%–90% | lowest available | lower bound on light load / high temperature / low battery; upper bound on sustained load |
| B Balanced | 65%–80% | lowest available | same |
| C Performance | 85%–100% | ~45% of max | same |
| D Power save | 40%–50% | lowest available | same |

Decisions use 2-sample hysteresis on CPU load, temperature and battery level, with readback verification. Timed switch reverts to B; boot restore and watchdog are handled by `module/service.sh`.

## Languages

Follow system (Simplified Chinese when the system is Simplified Chinese, otherwise English), Simplified Chinese, English.

## Build

Requires Android SDK (platform + build-tools) and a JDK:

```bash
export ANDROID_HOME=/path/to/Android/Sdk
bash build.sh
```

Output: `build/app.apk`.

## Install

1. Root devices: flash `module/` as a Magisk module, install `build/app.apk`, grant Root and Accessibility in the app's permission page.
2. Non-root devices: install `build/app.apk`, install and start Shizuku, then grant Shizuku permission in the app's permission page.

```bash
adb install -r build/app.apk
# Magisk module: copy module/ to /data/adb/modules/vm_tune/ with root and reboot
```

## ADB connection and command-line control

### 1. Connect the phone to a PC over USB

1. On the phone: Settings → About phone → tap the build number repeatedly to enable Developer options → enable **USB debugging**, then connect via USB.
2. On the PC:

```bash
adb devices
# The phone shows "Allow USB debugging?" on first connection; tick "Always allow" and confirm.
```

A serial number in the device list means the connection is ready.

### 2. Start Shizuku via ADB on non-root devices

Android 10 and older have no wireless debugging, so run this once over USB (repeat after each reboot):

```bash
adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
# If the path does not exist, check with: adb shell pm path moe.shizuku.privileged.api
adb shell ps -A | grep shizuku    # should show shizuku_server
```

Android 11+ can use wireless debugging:

```bash
adb pair <phone-ip>:<pair-port>
adb connect <phone-ip>:<port>
adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
```

### 3. Let the app use Shizuku permission

1. After starting Shizuku, open this app → gear icon at top right → Permissions.
2. Tap **Grant** on the **Shizuku / ADB access** row, then tap Allow in the Shizuku dialog.
3. The app switches to Shizuku mode automatically (the Root row shows "Off · Switch"); profile switching and timed revert then run through Shizuku.

Verification commands:

```bash
adb shell dumpsys package com.schedswitch.app | grep -i -E "shizuku|V3_SUPPORT"
adb shell logcat -d | grep -i shizuku | tail
```

> Development builds may use a different application ID; replace `com.schedswitch.app` in the commands above accordingly.

### 4. Control profiles directly with ADB (without opening the UI)

**With Root:**

```bash
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh conservative'     # A Conservative
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh balance'          # B Balanced
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh performance'      # C Performance
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh power'            # D Power save
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh performance 1800' # switch to C, revert to B after 30 min
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh status'           # dynamic cap / load / temperature / battery
```

**Without Root (ADB shell only):**

```bash
adb push app/assets/shell_tune.sh /data/local/tmp/schedswitch/shell_tune.sh
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh conservative
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh tick
```

Whether this takes effect depends on whether the system lets the shell identity write `scaling_max_freq`. If the node is restricted (for example `system:system 0660`), the script returns `ERR:sysfs-not-writable`; in that case Root or a root-started Shizuku is required.

**Inspect current state:**

```bash
adb shell cat /data/local/tmp/sched_state
adb shell cat /data/local/tmp/sched_cap
```

### 5. Troubleshooting

- `adb devices` is empty: check the USB cable, the USB debugging toggle, and the authorization dialog on the phone.
- Shizuku row shows "Not granted": make sure the Shizuku app service is running and allow this app in the Shizuku dialog.
- Profile switch fails: without Root, check whether `shell_tune.sh` returns `ERR:sysfs-not-writable`; with Root, check that the Magisk module is deployed at `/data/adb/modules/vm_tune`.
- Switching between Root and Shizuku: tap **Switch** on the other row in the permission dialog.

## License

Source code: **CC BY-NC-SA 4.0** (Attribution-NonCommercial-ShareAlike) — personal, educational and non-commercial use is allowed; commercial use, selling, or bundling into commercial products is prohibited. See `LICENSE`.

Third-party components: Shizuku API / Provider / AIDL / Shared 13.1.5 (Apache-2.0), see `NOTICE`.

## Disclaimer

Modifying CPU frequencies and kernel VM parameters may cause instability, heat or reduced battery life. Use at your own risk. This project does not modify the `persist` partition or any bootloader / ROM / Magisk files.

This repository contains no wallpapers, logs, IMEI, device temporary files or proprietary ROM / Magisk binaries.
