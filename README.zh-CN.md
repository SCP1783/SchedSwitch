# SchedSwitch（调度切换）

[English](README.md) | 简体中文

轻量级 Android 调度 / VM 调优切换工具：四档自适应方案、按应用自动切换、定时回切、桌面卡片与液态玻璃界面。

## 权限模型（二选一）

Root 与 Shizuku 互斥，在软件权限弹窗中选择其一：

- **Root**：只使用 `su`，不调用 Shizuku；调优由随附的 `vm_tune` Magisk 模块（`/data/adb/modules/vm_tune`）完成。
- **Shizuku / ADB**：使用 Shizuku（`ShizukuProvider` + `UserService`）与 shell 级引擎（`app/assets/shell_tune.sh`），只写入 shell 身份有权限写的节点；若系统禁止写 cpufreq/VM 节点，软件会明确提示。

## 四档自适应方案

CPU 上限按每个 cluster 的 `cpuinfo_max_freq` 百分比计算，并吸附到 `scaling_available_frequencies`；内存阈值按 `MemTotal` 百分比换算。

| 档位 | 动态上限 | 下限 | 决策 |
|---|---|---|---|
| A 保守 | 80%～90% | 最低可用档 | 轻载 / 高温 / 低电取下限；持续负载取上限 |
| B 均衡 | 65%～80% | 最低可用档 | 同上 |
| C 性能 | 85%～100% | 约 45% 上限 | 同上 |
| D 省电 | 40%～50% | 最低可用档 | 同上 |

决策基于 CPU 负载、温度、电量并带 2 次采样滞回，写入后回读校验；定时切换到期自动回 B；开机恢复与看门狗由 `module/service.sh` 负责。

## 语言

跟随系统（系统为简体中文时用简体，其余一律 English）、简体中文、English。

## 构建

需要 Android SDK（platform + build-tools）与 JDK：

```bash
export ANDROID_HOME=/path/to/Android/Sdk
bash build.sh
```

产物：`build/app.apk`。

## 安装

1. 有 Root：将 `module/` 刷入 Magisk 模块，安装 `build/app.apk`，在权限页授予 Root 与无障碍。
2. 无 Root：安装 `build/app.apk`，安装并启动 Shizuku，在权限页授予 Shizuku 权限。

```bash
adb install -r build/app.apk
# Magisk 模块：以 root 将 module/ 复制到 /data/adb/modules/vm_tune/ 后重启
```

## ADB 连接与命令行控制

### 1. 电脑 USB 连接手机

1. 手机：设置 → 关于手机 → 连点版本号开启开发者选项 → 开启「USB 调试」，用数据线连接电脑。
2. 电脑执行：

```bash
adb devices
# 首次会在手机上弹出「允许 USB 调试吗」，勾选始终允许并确定
```

设备列表出现序列号即连接成功。

### 2. 无 Root 手机用 ADB 启动 Shizuku

Android 10 及更早版本没有无线调试，需要 USB 连着电脑执行一次（每次重启后需重新执行）：

```bash
adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
# 若路径不存在，用 adb shell pm path moe.shizuku.privileged.api 确认
adb shell ps -A | grep shizuku    # 应看到 shizuku_server
```

Android 11+ 可使用无线调试：

```bash
adb pair 手机IP:配对端口
adb connect 手机IP:端口
adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
```

### 3. 让软件使用 Shizuku 权限

1. 启动 Shizuku 后打开本应用 → 右上角设置齿轮 → 权限。
2. 在「Shizuku / ADB 授权」行点「去授权」，在 Shizuku 弹窗点允许。
3. 软件自动切到 Shizuku 模式（Root 行显示「未开启 · 切换」），之后切档、定时回切都走 Shizuku 通道。

验证命令：

```bash
adb shell dumpsys package com.schedswitch.app | grep -i -E "shizuku|V3_SUPPORT"
adb shell logcat -d | grep -i shizuku | tail
```

> 开发版可能使用不同的应用 ID，上述命令按实际包名替换 `com.schedswitch.app` 即可。

### 4. 直接用 ADB 控制档位（不经过界面）

**有 Root：**

```bash
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh conservative'     # A 保守
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh balance'          # B 均衡
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh performance'      # C 性能
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh power'            # D 省电
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh performance 1800' # 切 C，30 分钟后自动回 B
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh status'           # 动态上限 / 负载 / 温度 / 电量
```

**无 Root、仅 ADB shell：**

```bash
adb push app/assets/shell_tune.sh /data/local/tmp/schedswitch/shell_tune.sh
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh conservative
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh tick
```

能否生效取决于系统是否允许 shell 身份写 `scaling_max_freq`；若节点属 `system:system 0660` 等受限权限，会返回 `ERR:sysfs-not-writable`，此时需要 Root 或由 Root 启动的 Shizuku。

**查看当前状态：**

```bash
adb shell cat /data/local/tmp/sched_state
adb shell cat /data/local/tmp/sched_cap
```

### 5. 常见排查

- `adb devices` 列表为空：检查数据线、USB 调试开关、手机上的授权弹窗。
- Shizuku 行显示「未授权」：确认 Shizuku 应用已启动服务，并在弹窗中允许本应用。
- 切换档位提示失败：无 Root 时先看 `shell_tune.sh` 是否返回 `ERR:sysfs-not-writable`；Root 模式检查 Magisk 模块是否已部署到 `/data/adb/modules/vm_tune`。
- 权限模式二选一：在权限弹窗点另一行的「切换」即可在 Root 与 Shizuku 之间切换。

## 许可

源码采用 **CC BY-NC-SA 4.0**（署名-非商业性使用-相同方式共享）：允许个人、学习与非商业用途，禁止商用、销售或内置进商业产品。详见 `LICENSE`。

第三方组件：Shizuku API / Provider / AIDL / Shared 13.1.5（Apache-2.0），详见 `NOTICE`。

## 免责声明

修改 CPU 频率与内核 VM 参数可能导致不稳定、发热或续航下降，使用风险自负。本项目不修改 `persist` 分区，也不修改任何 bootloader / ROM / Magisk 文件。

本仓库不包含壁纸、日志、IMEI、设备临时文件及 ROM / Magisk 专有二进制。
