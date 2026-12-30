# SchedSwitch（调度切换）

[English](README.en.md) | 简体中文

轻量级 Android 调度 / VM 调优切换工具：四档自适应方案、按应用自动切换、定时回切、桌面卡片、常驻通知与液态玻璃界面。

## 下载与安装

GitHub Releases 提供两个成品附件，无需自己编译：

| 附件 | 说明 |
|---|---|
| `SchedSwitch-Beta1.2.apk` | 已签名的安装包（包名 `com.schedswitch.app`，版本 Beta1.2） |
| `vm_tune-v3.2.zip` | `vm_tune` Magisk 模块（含自适应调度引擎） |

**有 Root（推荐，全功能生效）**

1. 用 Magisk 刷入 `vm_tune-v3.2.zip`（Magisk → 模块 → 从本地安装），重启手机。
2. 安装 `SchedSwitch-Beta1.2.apk`。
3. 打开软件 → 右上角设置齿轮 → 权限：授予 Root 与无障碍。

**无 Root（仅 Shizuku）**

1. 安装 `SchedSwitch-Beta1.2.apk`，安装并启动 Shizuku。
2. 打开软件 → 设置 → 权限 → 在「Shizuku / ADB 授权」行点「去授权」，在 Shizuku 弹窗点允许。

> 注意：调优需要写内核节点（`scaling_max_freq`、`swappiness`、LMK `minfree`、IO 调度器等），普通手机的 shell 身份（uid 2000）没有写权限。无 Root 时软件可以打开并使用界面、通知、桌面卡片、定时与按应用自动切换；软件会在切换、授权后和点「重新检测」时分别探测 CPU、内存、IO 三类节点是否可写：
> - 只有部分可写（例如仅 CPU）：可写项照常生效，并提示「CPU 调优已生效，内存、IO 不可调（需 Root 写权限）」；
> - 三类都不可写（多数无 Root 机型）：不改档位，提示「调优未生效：需要 Root 写权限，档位未改变」，并在设置 → 权限 的 Shizuku 行显示副标题「调优能力：CPU / 内存 / IO 均不可调（需 Root 写权限），当前仅界面与监测可用」；
> - 三类都可写（Root，或由 Root 启动的 Shizuku）：与 Root 模式一样全量生效。

## 权限模型（二选一）

Root 与 Shizuku 互斥，在软件权限弹窗中选择其一：

- **Root**：只使用 `su`，不调用 Shizuku；调优由 `vm_tune` Magisk 模块（`/data/adb/modules/vm_tune`）完成。
- **Shizuku / ADB**：使用 Shizuku（`ShizukuProvider` + `UserService`）与 shell 级引擎（`app/assets/shell_tune.sh`）。引擎对 CPU、内存、IO 三类能力分别做「读原值 → 原样写回」探测，只应用可写项，并把结果写入 `/data/local/tmp/sched_caps`（如 `cpu=1 mem=0 io=0`）；三类都不可写时不改档位并提示需要 Root。主界面底部与设置 → 权限 的 Shizuku 行会显示当前调优能力摘要。

## 四档自适应方案

CPU 上限按每个 cluster 的 `cpuinfo_max_freq` 百分比计算，并吸附到 `scaling_available_frequencies`；内存阈值按 `MemTotal` 百分比换算。

| 档位 | 内部键 | 动态上限 | 下限 | 决策 |
|---|---|---|---|---|
| 性能微调 | `performance` | 80%～90% | 最低可用档 | 轻载 / 高温 / 低电取下限；持续负载取上限 |
| 均衡日常 | `balance` | 65%～80% | 最低可用档 | 同上 |
| 狂暴游戏 | `berserk` | 85%～100% | 约 45% 上限 | 同上 |
| 省电待机 | `power` | 40%～50% | 最低可用档 | 同上 |

决策基于 CPU 负载、温度、电量并带 2 次采样滞回，写入后回读校验；定时切换到期自动回均衡日常；开机恢复与看门狗由 `module/service.sh` 负责。

> 旧版键值迁移：`conservative` 自动映射为 `performance`，`performance` 自动映射为 `berserk`，应用偏好与模块状态文件都会在首次启动时自动迁移。

## 语言

跟随系统（系统为简体中文时用简体，其余一律 English）、简体中文、English。

软件内切换语言后，界面、通知栏常驻通知标题与按钮、桌面卡片文字都会跟随；桌面图标名称通过双入口（activity-alias）在「调度切换」与 SchedSwitch 之间切换，MIUI 桌面刷新图标名可能有几秒延迟。

## 从源码构建

需要 Android SDK（platform + build-tools）与 JDK：

```bash
export ANDROID_HOME=/path/to/Android/Sdk
bash build.sh
```

产物：`build/app.apk`。签名口令通过环境变量传入，不写在脚本里：`export SS_KS_PASS='<keystore 口令>'`；本地没有 `build/release.keystore` 时会自动生成测试用 keystore 并把随机口令存到 `build/release.keystore.pass`（仅本地，勿提交）。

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

### 4. 直接用 ADB 控制档位（不经过界面）

**有 Root：**

```bash
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh performance'      # 性能微调
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh balance'          # 均衡日常
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh berserk'          # 狂暴游戏
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh power'            # 省电待机
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh berserk 1800'     # 切狂暴，30 分钟后自动回均衡
adb shell su -c 'sh /data/adb/modules/vm_tune/switch.sh status'           # 动态上限 / 负载 / 温度 / 电量
```

**无 Root、仅 ADB shell：**

```bash
adb push app/assets/shell_tune.sh /data/local/tmp/schedswitch/shell_tune.sh
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh performance
adb shell sh /data/local/tmp/schedswitch/shell_tune.sh tick
```

能否生效取决于系统是否允许 shell 身份写 `scaling_max_freq`；若节点属 `system:system 0660` 等受限权限，会返回 `ERR:sysfs-not-writable` 且不改变状态，此时需要 Root 或由 Root 启动的 Shizuku。

**查看当前状态：**

```bash
adb shell cat /data/local/tmp/sched_state
adb shell cat /data/local/tmp/sched_cap
```

### 5. 常见排查

- `adb devices` 列表为空：检查数据线、USB 调试开关、手机上的授权弹窗。
- Shizuku 行显示「未授权」：确认 Shizuku 应用已启动服务，并在弹窗中允许本应用。
- 切换档位提示「调优未生效：需要 Root 写权限，档位未改变」：当前身份写不了 `scaling_max_freq`，请刷入 Magisk 模块并使用 Root，或由 Root 启动 Shizuku。
- Root 模式切换失败：检查 Magisk 模块是否已刷入并位于 `/data/adb/modules/vm_tune`。
- 权限模式二选一：在权限弹窗点另一行的「切换」即可在 Root 与 Shizuku 之间切换。

## 许可

源码采用 **CC BY-NC-SA 4.0**（署名-非商业性使用-相同方式共享）：允许个人、学习与非商业用途，禁止商用、销售或内置进商业产品。详见 `LICENSE`。

作者：SCP1783（GitHub：[SCP1783](https://github.com/SCP1783)）

参与贡献（分支流程、构建、密钥与发版约定）见 `CONTRIBUTING.md`。

第三方组件：Shizuku API / Provider / AIDL / Shared 13.1.5（Apache-2.0），详见 `NOTICE`，许可全文见 `LICENSE-APACHE-2.0.txt`。

## 免责声明

修改 CPU 频率与内核 VM 参数可能导致不稳定、发热或续航下降，使用风险自负。本项目不修改 `persist` 分区，也不修改任何 bootloader / ROM / Magisk 文件。
