# SchedSwitch

English | [简体中文](README.md)

A lightweight Android scheduler / VM tuning switcher with four adaptive profiles, per-app auto switch, timed revert, home-screen widgets, a persistent notification, and liquid-glass UI.

## Download and install

GitHub Releases ships two ready-made assets — no need to build:

| Asset | Description |
|---|---|
| `SchedSwitch-Beta1.2.apk` | Signed install package (application ID `com.schedswitch.app`, version Beta1.2) |
| `vm_tune-v3.2.zip` | `vm_tune` Magisk module (adaptive tuning engine) |

**With Root (recommended, full tuning works)**

1. Flash `vm_tune-v3.2.zip` in Magisk (Modules → Install from storage), then reboot.
2. Install `SchedSwitch-Beta1.2.apk`.
3. Open the app → gear icon → Permissions: grant Root and Accessibility.

**Without Root (Shizuku only)**

1. Install `SchedSwitch-Beta1.2.apk`, install and start Shizuku.
2. Open the app → Settings → Permissions → tap **Grant** on the **Shizuku / ADB access** row and allow in the Shizuku dialog.

> Note: tuning writes kernel nodes (`scaling_max_freq`, `swappiness`, LMK `minfree`, IO scheduler, etc.), which the plain shell identity (uid 2000) cannot write on most phones. Without Root the app still opens and provides the UI, notification, home widgets, timers and per-app auto switch. On switch, after granting permission and on "Recheck", the engine probes CPU, memory and IO writability separately:
> - Partially writable (e.g. CPU only): writable groups are applied as usual and the app shows "CPU tuning applied; memory, IO unavailable (root write permission required)";
> - All three unavailable (most non-root phones): the profile is left unchanged with "Tuning not applied: root write permission required; profile unchanged", and the Shizuku row in Settings → Permissions shows "Tuning capability: CPU / memory / IO all unavailable (root write permission required); UI and monitoring only";
> - All three writable (Root, or Shizuku started with Root): everything applies as in Root mode.

## Privilege model (choose one of two)

Root and Shizuku are mutually exclusive; select one in the app's permission dialog:

- **Root**: uses `su` exclusively; Shizuku is not used. Tuning is delivered by the `vm_tune` Magisk module (`/data/adb/modules/vm_tune`).
- **Shizuku / ADB**: uses Shizuku (`ShizukuProvider` + `UserService`) and the shell-level engine (`app/assets/shell_tune.sh`). The engine probes CPU, memory and IO independently (write the current value back) and applies only what is writable, publishing the result to `/data/local/tmp/sched_caps` (e.g. `cpu=1 mem=0 io=0`). When none of the three is writable the profile is left unchanged and the app reports that Root is required. The capability summary is shown at the bottom of the main screen and in the Shizuku row of Settings → Permissions.

## Four adaptive profiles

CPU limits are percentages of each cluster's `cpuinfo_max_freq`, snapped to `scaling_available_frequencies`; memory thresholds scale with `MemTotal`.

| Profile | Key | Dynamic cap | Floor | Decision |
|---|---|---|---|---|
| Performance | `performance` | 80%–90% | lowest available | lower bound on light load / high temperature / low battery; upper bound on sustained load |
| Balanced | `balance` | 65%–80% | lowest available | same |
| Berserk | `berserk` | 85%–100% | ~45% of max | same |
| Power save | `power` | 40%–50% | lowest available | same |

Decisions use 2-sample hysteresis on CPU load, temperature and battery level, with readback verification. Timed switch reverts to Balanced; boot restore and watchdog are handled by `module/service.sh`.

> Legacy key migration: `conservative` maps to `performance`, and `performance` maps to `berserk`; app preferences and the module state file are migrated automatically on first start.

## Languages

Follow system (Simplified Chinese when the system is Simplified Chinese, otherwise English), Simplified Chinese, English.

After changing the in-app language, the UI, the persistent notification title and buttons, and home-widget text all follow it; the launcher icon label switches between "调度切换" and "SchedSwitch" via two launcher aliases (activity-alias). MIUI may take a few seconds to refresh the icon label.

## Build from source

Requires Android SDK (platform + build-tools) and a JDK:

```bash
export ANDROID_HOME=/path/to/Android/Sdk
bash build.sh
```

Output: `build/app.apk`. The keystore password is supplied via the `SS_KS_PASS` environment variable and is never stored in the script; if no `build/release.keystore` exists, a local test keystore is generated and its random password is saved to `build/release.keystore.pass` (local only, never commit).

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

### 4. Control profiles directly with ADB (without opening the UI)

**With Root:**

```bash
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh performance'      # Performance
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh balance'          # Balanced
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh berserk'          # Berserk
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh power'            # Power save
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh berserk 1800'     # switch to Berserk, revert to Balanced after 30 min
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh status'           # dynamic cap / load / temperature / battery
```

**Without Root (ADB shell only):**

```bash
adb push app/assets/shell_tune.sh /data/local/tmp/schedswitch/shell_tune.sh
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh performance
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh tick
```

Whether this takes effect depends on whether the system lets the shell identity write `scaling_max_freq`. If the node is restricted (for example `system:system 0660`), the script returns `ERR:sysfs-not-writable` and leaves the profile unchanged; in that case Root or a root-started Shizuku is required.

**Inspect current state:**

```bash
adb shell cat /data/local/tmp/sched_state
adb shell cat /data/local/tmp/sched_cap
```

### 5. Troubleshooting

- `adb devices` is empty: check the USB cable, the USB debugging toggle, and the authorization dialog on the phone.
- Shizuku row shows "Not granted": make sure the Shizuku app service is running and allow this app in the Shizuku dialog.
- Switching shows "Tuning not applied: root write permission required; profile unchanged": the current identity cannot write `scaling_max_freq`; flash the Magisk module and use Root, or start Shizuku with Root.
- Root mode switch fails: check that the Magisk module is installed at `/data/adb/modules/vm_tune`.
- Switching between Root and Shizuku: tap **Switch** on the other row in the permission dialog.

## License

Source code: **CC BY-NC-SA 4.0** (Attribution-NonCommercial-ShareAlike) — personal, educational and non-commercial use is allowed; commercial use, selling, or bundling into commercial products is prohibited. See `LICENSE`.

Author: SCP1783 (GitHub: [SCP1783](https://github.com/SCP1783))

See `CONTRIBUTING.md` for the contribution workflow, build steps, and signing-key / release rules.

Third-party components: Shizuku API / Provider / AIDL / Shared 13.1.5 (Apache-2.0), see `NOTICE`; the full license text is in `LICENSE-APACHE-2.0.txt`.

## Disclaimer

Modifying CPU frequencies and kernel VM parameters may cause instability, heat or reduced battery life. Use at your own risk. This project does not modify the `persist` partition or any bootloader / ROM / Magisk files.
