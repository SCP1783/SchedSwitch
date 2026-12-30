# 贡献指南（Contributing）

感谢愿意改进 SchedSwitch（调度切换）！提交前请先看下面几条约定。

## 签名密钥与发版（重要）

- **签名密钥不入库**：`*.keystore`、`*.apk` 与 `build/` 均已被 `.gitignore` 忽略，请勿用 `git add -f` 强制提交 `release.keystore`、任何 keystore 文件或构建产物。仓库公开，密钥一旦入库即等于公开，任何人都能签出同签名包。
- **发版由维护者签名**：正式安装包只由维护者（SCP1783）使用私有 `release.keystore` 构建并上传到 GitHub Releases。贡献者不需要、也无法提供可覆盖安装的正式包。
- 本地自测时 `build.sh` 会自动生成你自己的 `build/release.keystore`，它只用于你的测试机，**不要提交**。若测试机上已装正式版，因签名不同需先卸载正式版，或装到另一台测试机。
- 不要修改 `build.sh` 中的签名流程（`release.keystore` 复用逻辑、`apksigner` 参数），除非 PR 明确讨论过。
- `build.sh` 不保存任何口令：维护者通过环境变量 `SS_KS_PASS` 传入 keystore 口令（`export SS_KS_PASS='<口令>' && bash build.sh`）；贡献者本地没有 `release.keystore` 时，脚本会自动生成测试用 keystore 并把随机口令写入 `build/release.keystore.pass`（仅本地、勿提交）。

## 开发环境与构建

需要 JDK（17+ 或 Android Studio 自带 JBR）与 Android SDK（platform + build-tools）：

```bash
export ANDROID_HOME=/path/to/Android/Sdk
bash build.sh
# 产物：build/app.apk（com.schedswitch.app）
adb install -r build/app.apk
```

## 提交代码流程

1. Fork 仓库并克隆到本地，新建分支（不要直接改 `main`）：
   ```bash
   git clone https://github.com/<你的用户名>/SchedSwitch.git
   cd SchedSwitch
   git remote add upstream https://github.com/SCP1783/SchedSwitch.git
   git checkout -b fix-xxx
   ```
2. 修改并在真机或模拟器自测，说明测试环境（Android 版本、Root 还是 Shizuku 模式）。
3. 提交前同步上游并推送到自己的 fork：
   ```bash
   git fetch upstream
   git rebase upstream/main
   git push origin fix-xxx
   ```
4. 在 GitHub 发起 Pull Request 到 `SCP1783/SchedSwitch: main`，写清改动内容与验证情况。

## 代码约定

- 换行：`.gitattributes` 已强制 `.sh/.xml/.java/.md/.prop` 使用 LF，请保持。
- 档位键值：内部键为 `performance`（性能微调）/ `balance`（均衡日常）/ `berserk`（狂暴游戏）/ `power`（省电待机）。如需改动，必须同时保留旧键迁移（应用 `Prefs.migrate`、模块 `migrate_keys`、`shell_tune.sh` 的 `migrate`）并同步修改 `module/profiles/`、`module/switch.sh`、`module/service.sh`、`app/assets/shell_tune.sh` 与 README。
- 双语文案：新增文案需同时更新 `app/res/values/strings.xml`（简体中文）与 `app/res/values-en/strings.xml`（English），界面跟随系统规则为「系统简体中文用简体，否则 English」。
- 无 Root 路径：`shell_tune.sh` 只做 shell 身份有权限的操作，CPU / 内存 / IO 三类能力分开探测、分开生效；不可写时不得修改档位状态。
- Root 路径：`module/` 脚本由 Magisk 在 `/data/adb/modules/vm_tune` 执行，不要引入对 `persist` 分区或 boot/ROM 文件的修改。
- 提交信息简洁说明改动目的；一个 PR 只做一件事，避免夹带无关格式化。

## 许可

提交贡献即表示同意以 **CC BY-NC-SA 4.0**（见 `LICENSE`）发布你的代码；第三方组件（Shizuku，Apache-2.0）的许可与署名见 `NOTICE` 与 `LICENSE-APACHE-2.0.txt`，请勿删除或修改这些文件。

---

# Contributing (English)

Thanks for improving SchedSwitch!

## Signing key and releases (important)

- **Never commit signing keys**: `*.keystore`, `*.apk` and `build/` are git-ignored. Do not use `git add -f` to commit `release.keystore`, any keystore, or build outputs — this repository is public, and a committed key lets anyone sign APKs with the official signature.
- **Releases are signed by the maintainer**: official APKs are built and published to GitHub Releases only by the maintainer (SCP1783) with the private `release.keystore`. Contributors do not need to (and cannot) produce an installable-over-official build.
- For local testing `build.sh` generates your own `build/release.keystore`; keep it local and never commit it. If the official app is already installed on your test phone, uninstall it first (different signature) or use another test device.
- Do not change the signing steps in `build.sh` unless the PR explicitly discusses it.
- `build.sh` stores no password: the maintainer passes the keystore password via the `SS_KS_PASS` environment variable (`export SS_KS_PASS='<password>' && bash build.sh`). Contributors without a `release.keystore` get an auto-generated test keystore whose random password is written to `build/release.keystore.pass` (local only, never commit).

## Build

```bash
export ANDROID_HOME=/path/to/Android/Sdk
bash build.sh    # outputs build/app.apk (com.schedswitch.app)
adb install -r build/app.apk
```

## Pull request flow

1. Fork, clone, create a branch (do not edit `main` directly), add `upstream` as above.
2. Test on a device/emulator and describe your setup (Android version, Root or Shizuku mode).
3. Rebase on `upstream/main`, push to your fork, then open a Pull Request against `SCP1783/SchedSwitch: main`.

## Conventions

- Keep LF line endings (enforced by `.gitattributes`).
- Profile keys are `performance` / `balance` / `berserk` / `power`; any change must keep legacy-key migration working in `Prefs.migrate`, `module/profiles/common.sh` (`migrate_keys`) and `app/assets/shell_tune.sh` (`migrate`), and stay in sync across `module/`, `app/assets/shell_tune.sh` and both READMEs.
- Add new UI strings to both `values/strings.xml` and `values-en/strings.xml`.
- Non-root path (`shell_tune.sh`) must probe CPU / memory / IO separately and never change the profile when nothing is writable.
- Never modify the `persist` partition or boot / ROM files.

## License

Contributions are licensed under **CC BY-NC-SA 4.0** (see `LICENSE`). Third-party Shizuku components are Apache-2.0 (see `NOTICE` and `LICENSE-APACHE-2.0.txt`); keep those files intact.
