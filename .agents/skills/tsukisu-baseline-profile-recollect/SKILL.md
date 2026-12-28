---
name: tsukisu-baseline-profile-recollect
description: 为 TsukiSU 管理器（H:\sukisu\SukiSU-Ultra\manager，包名 com.yufeng.tsukisu）在真机上重新采集 Android Baseline Profile（app/src/release/generated/baselineProfiles 下的 baseline-prof.txt 与 startup-prof.txt，Miuix 与 Material 两套主题各采一轮取并集）。当用户说「重新生成 baseline profile」「复采 baseline profile」「大改动后更新 baseline profile / 启动 profile」时使用；覆盖采集器更新、动态管理器登记、双主题切换、Gradle 采集、失败排查、profile 合并与设备数据恢复。
---

# TsukiSU 管理器 Baseline Profile 复采

## 适用范围与原理

- 产物：`app/src/release/generated/baselineProfiles/baseline-prof.txt` 和 `startup-prof.txt`，由真机运行 App 真实交互路径后由 ART 生成的规则组成，用于让安装包首帧/常用路径 AOT 编译、减少卡顿。
- 采集模块 `:baselineprofile` 里的 `BaselineProfileGenerator.kt` 用 UiAutomator 走一遍主要页面（冷启动、四个 tab、二级页进入/滚动/返回）。每个主题各采一轮，因为 Material 与 Miuix 的 Composable 实现不同，热点规则也不同；最后取并集。
- 测试变体是 `nonMinifiedRelease`（不混淆、debug 签名），任务链：
  `:baselineprofile:connectedNonMinifiedReleaseAndroidTest` → `:baselineprofile:collectNonMinifiedReleaseBaselineProfile` → `:app:mergeReleaseBaselineProfile` → `:app:copyReleaseBaselineProfileIntoSrc` → `:app:generateBaselineProfile`。

## 硬性规则

1. **用户玩游戏或手机被占用时必须暂停一切真机操作**（adb 安装/卸载、清数据、采集、UI 自动化），等用户说可以再继续；每次动设备前先只读看一眼前台。
2. `:app:generateBaselineProfile` 会卸载当前 `com.yufeng.tsukisu` 并覆盖采集目录；**失败时 `copyReleaseBaselineProfileIntoSrc` 会把生成目录清空**。开工前必须备份旧 profile、用户数据、原安装包和动态管理器登记信息。
3. 数据目录里除了 `com.yufeng.tsukisu`，设备上的 `com.sukisu.nova`、`com.yufeng.tsukisu.oneshot` 不要动。
4. 采集器只做「读」操作；仅允许处理首次进入的免责声明（AI 助手「同意并继续」、模块商店读完免责声明并「我已知晓」）。不要点卸载、改业务开关、触发重启。
5. Windows PowerShell 里 `-Pandroid.testInstrumentationRunnerArguments.useConnectedDevices=true` 必须带双引号，否则会被拆成额外任务名而报错。
6. 采集期间（测试运行中）不要并发 `uiautomator dump` 或点屏幕，会和测试的 UiAutomator 会话冲突。

## 关键路径与参数

| 项目 | 值 |
| --- | --- |
| 仓库 / 模块 | `H:\sukisu\SukiSU-Ultra`，管理器在 `manager\`（git 根是上一级） |
| 包名 / namespace | `com.yufeng.tsukisu` / `com.sukisu.ultra` |
| 采集器 | `manager\baselineprofile\src\main\java\com\sukisu\baselineprofile\BaselineProfileGenerator.kt` |
| 生成产物 | `manager\app\src\release\generated\baselineProfiles\{baseline-prof.txt,startup-prof.txt}`（git 跟踪，合并后为全行字典序排序、同一规则只保留一条） |
| 被测 APK | `manager\app\build\outputs\apk\nonMinifiedRelease\TsukiSU_mod_*-nonMinifiedRelease.apk`（debug 签名） |
| 测试 APK | `manager\baselineprofile\build\outputs\apk\nonMinifiedRelease\baselineprofile-nonMinifiedRelease.apk` |
| 测试结果 | `manager\baselineprofile\build\outputs\androidTest-results\connected\nonMinifiedRelease\TEST-*.xml` |
| 主题偏好 | `/data/user/0/com.yufeng.tsukisu/shared_prefs/settings.xml`，键 `ui_mode`，值 `miuix`（默认）或 `material` |
| 动态管理器 | `su -c 'ksud manager list / remove <pkg> / add <pkg> <cert_size> <sha256>'`；debug 证书为 `745` / `2a7ec59cb1cccf96ab2b8686d632356e5f4ac66e9188dbd5b0c24e7cc203e23f`（若 `list` 里已有就以现场记录为准） |
| 主界面入口 | `com.yufeng.tsukisu/com.sukisu.ultra.ui.MainActivityAliasDefaultStatic` |

环境：JDK 21（`C:\Users\15778\.jdks\jdk-21.0.12.1+1`），`GRADLE_USER_HOME=F:\.gradle`，代理 `127.0.0.1:7890`；设备为 Xiaomi 14 Pro（`23116PN5BC`，HyperOS，zh-CN），serial 用 `adb devices` 查，后续命令统一 `adb -s <serial>` 或设 `$env:ANDROID_SERIAL`。一次主题完整一轮约 14–16 分钟（测试本身约 11 分钟：2 个用例 × 3 轮重复）。

## 工作流

### Step 0 预检

```powershell
adb devices                       # 只留一台 USB 设备；多台时先 disconnect 无线 transport
adb -s $serial shell "dumpsys activity activities | grep -E 'ResumedActivity' | head -1"
```

前台若是游戏（如 `com.tencent.tmgp.sgame`）立即停手等用户发话。确认屏幕已唤醒解锁（必要时 `input keyevent KEYCODE_WAKEUP`、`wm dismiss-keyguard`），充电并保持常亮（如 `settings put global stay_on_while_plugged_in 15`、`settings put system screen_off_timeout 60000`）。

### Step 1 备份（必做）

在工作区建 `backup\` 目录，依次备份：

```powershell
# 1) 动态管理器登记（记下 com.yufeng.tsukisu 的 cert_size 和 hash）
adb -s $serial shell "su -c 'ksud manager list'"

# 2) 用户数据打包（tar 顶层是 com.yufeng.tsukisu/）
adb -s $serial shell "su -c 'tar -cf /data/local/tmp/tsukisu-data-backup.tar -C /data/data com.yufeng.tsukisu'"
adb -s $serial pull /data/local/tmp/tsukisu-data-backup.tar backup\tsukisu-data-backup.tar

# 3) 当前安装包（若手头没有同版本 debug APK）
adb -s $serial shell "su -c 'cp \$(pm path com.yufeng.tsukisu | cut -d: -f2) /data/local/tmp/original.apk'"
adb -s $serial pull /data/local/tmp/original.apk backup\original.apk

# 4) 旧 profile（生成目录随时可能被清空）
Copy-Item app\src\release\generated\baselineProfiles\*.txt backup\ -Force
```

同时记录设备上原主题偏好（`grep ui_mode /data/data/com.yufeng.tsukisu/shared_prefs/settings.xml`）。

### Step 2 按 UI 改动更新采集器

大规模改 UI 后先核对 `BaselineProfileGenerator.kt` 里所有按文案查找的入口是否还存在：

- 文案来源：`app/src/main/res/values-zh-rCN/strings.xml`（如设置项、页面标题、按钮、空态），以及 `ui/screen/...` 对应 Composable。
- 修改点：`runInteractionPath()` 主路径、`SECONDARY_SETTINGS`（独立二级页）、`DIALOG_SETTINGS`（弹窗/下拉），以及首次进入的新手引导/免责声明（参考 `acceptStoreDisclaimerIfShown()` 的写法：等标题→滚动到底→勾选→确认）。
- **底栏 tab 不要按比例坐标找**：Material 下是悬浮底栏、未选中 tab 只显示图标、坐标容易点在边缘点空。优先按图标的 `contentDescription`（与 tab 文案相同）取 bounds 中心点击，兜底才用比例坐标（约 `0.19 / 0.45 / 0.655 / 0.865` 宽、`0.929h` 高）。
- UiAutomator 节点在重组/转场后可能抛 `StaleObjectException`：查找、读 bounds、点击都包 `runCatching`，失败返回 `false`/空列表走下一级兜底。
- 改动后至少跑通 `:baselineprofile:compileNonMinifiedReleaseKotlin`。
- 首页降级校验 `assertFullUiOrFail()` 会点设置 tab 找「主题设置」；若改了这个设置项标题，需同步更新探针。

### Step 3 预装 APK、切主题、登记动态管理器（每轮都要做）

`:app:generateBaselineProfile` 只在测试启动前安装 APK；如果 App 没提前装好并登记动态管理器，首页会进入降级态（无底栏），采集器会报「首页是降级态」直接失败。**每轮开始前先装好并登记，且不要中途卸载**（AGP 以相同签名覆盖安装会保留 uid 和数据，这与已登记状态兼容）。

```powershell
cd H:\sukisu\SukiSU-Ultra\manager
$env:ANDROID_SERIAL = "<serial>"

# 首次或 APK 不存在时先构建被测包（每次 generate 也会重建，但预装需要先有文件）
.\gradlew.bat :app:assembleNonMinifiedRelease --console=plain

$apk = (Get-ChildItem app\build\outputs\apk\nonMinifiedRelease\*-nonMinifiedRelease.apk | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
adb -s $serial install -r $apk
$uid = ((adb -s $serial shell "dumpsys package com.yufeng.tsukisu | grep -oE 'appId=[0-9]+'" | Out-String).Trim() -replace 'appId=','')

# 启动一次让 App 创建 shared_prefs，然后停掉
adb -s $serial shell "am start -n com.yufeng.tsukisu/com.sukisu.ultra.ui.MainActivityAliasDefaultStatic"
Start-Sleep -Seconds 4
adb -s $serial shell "am force-stop com.yufeng.tsukisu"
```

切主题：

- Miuix（第一轮）：首次启动生成的 `settings.xml` 默认 `ui_mode=miuix`，无需改；若文件已有其他值则按下面方式改回 `miuix`。
- Material（第二轮）：覆盖写入偏好文件后修正 owner 与 SELinux 上下文。PowerShell 单引号/双引号嵌套容易出错，**先在本地生成 XML 再 push**：

```powershell
$w = "<你的工作区>"
@'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="app_language"></string>
    <string name="ui_mode">material</string>
</map>
'@ | Set-Content "$w\settings-material.xml" -Encoding utf8NoBOM
adb -s $serial push "$w\settings-material.xml" /data/local/tmp/settings-material.xml
adb -s $serial shell 'su -c "cp /data/local/tmp/settings-material.xml /data/user/0/com.yufeng.tsukisu/shared_prefs/settings.xml && chown <uid>:<uid> /data/user/0/com.yufeng.tsukisu/shared_prefs/settings.xml && restorecon /data/user/0/com.yufeng.tsukisu/shared_prefs/settings.xml"'
```

登记动态管理器（`ksud manager add` 会自己按当前装的包查 uid，所以每次装完/uid 变了都要 remove + add 一次）：

```powershell
adb -s $serial shell "su -c 'ksud manager remove com.yufeng.tsukisu; ksud manager add com.yufeng.tsukisu 745 2a7ec59cb1cccf96ab2b8686d632356e5f4ac66e9188dbd5b0c24e7cc203e23f; ksud manager list'" 2>$null
```

核对 `list` 最后一列 uid 等于 `$uid`，且 `shared_prefs/settings.xml` 里的 `ui_mode` 是目标主题。随后短启动一次并 `uiautomator dump` 抽查非降级（能看到 `管理器版本`、`content-desc="设置"` 等），再 `am force-stop`。

### Step 4 跑采集

```powershell
cd H:\sukisu\SukiSU-Ultra\manager
$env:ANDROID_SERIAL = "<serial>"
$log = "<工作区>\bp-gen-<theme>.log"
.\gradlew.bat :app:generateBaselineProfile "-Pandroid.testInstrumentationRunnerArguments.useConnectedDevices=true" --console=plain *> $log
```

用后台任务跑并轮询日志（`Wait` + 查日志末尾/设备进程）。成功判据：

- 日志出现 `BUILD SUCCESSFUL`，且出现 `A baseline profile was generated ... baseline-prof.txt` 与 `A startup profile was generated ... startup-prof.txt`；
- `TEST-*.xml` 中 `tests="2" failures="0"`（用例为 `startup` 和 `interactions`）；
- 生成目录两个文件都存在且行数为几万级。

成功后立刻把生成的两个文件复制到备份目录，命名如 `miuix-baseline-prof.txt` / `miuix-startup-prof.txt`，再进行下一主题（Step 3 重新预装、切主题、登记，然后 Step 4）。

### Step 5 合并两轮结果

把两轮文件按「同一规则合并 flags」取并集，并用本技能自带脚本校验排序与去重：

```powershell
python "<skill目录>\scripts\merge_profiles.py" `
  --out-dir H:\sukisu\SukiSU-Ultra\manager\app\src\release\generated\baselineProfiles `
  --baseline <backup>\miuix-baseline-prof.txt <backup>\material-baseline-prof.txt `
  --startup <backup>\miuix-startup-prof.txt <backup>\material-startup-prof.txt
```

规则（脚本已实现）：每行格式为 `[flags]L类描述;->方法签名`；`flags` 是 `H/S/P` 的子集，同一条规则在不同主题/文件里出现时取并集（按 `H→S→P` 顺序输出）；`baseline-prof.txt` 保留全部规则，`startup-prof.txt` 只保留带 `S` 标记的规则与纯类规则（形如 `L...;`）；最终按整行字典序列排序、去重。

### Step 6 恢复设备用户环境

采集结束后 AGP 会卸载 App 和测试包，必须恢复：

```powershell
# 1) 装回原包（如果是低版本覆盖，先 adb uninstall com.yufeng.tsukisu 再装）
adb -s $serial install -r <备份>\original.apk    # 本次为 app\build\outputs\apk\debug\TsukiSU_mod_42019-debug.apk
$uid = ((adb -s $serial shell "dumpsys package com.yufeng.tsukisu | grep -oE 'appId=[0-9]+'" | Out-String).Trim() -replace 'appId=','')

# 2) 恢复用户数据；tar 顶层是 com.yufeng.tsukisu/
adb -s $serial push backup\tsukisu-data-backup.tar /data/local/tmp/tsukisu-data-backup.tar
adb -s $serial shell 'su -c "cd /data/data && tar -xf /data/local/tmp/tsukisu-data-backup.tar && chown -R <uid>:<uid> /data/data/com.yufeng.tsukisu && restorecon -R /data/data/com.yufeng.tsukisu"'

# 3) 按新 uid 重新登记动态管理器
adb -s $serial shell "su -c 'ksud manager remove com.yufeng.tsukisu; ksud manager add com.yufeng.tsukisu 745 2a7ec59cb1cccf96ab2b8686d632356e5f4ac66e9188dbd5b0c24e7cc203e23f; ksud manager list'" 2>$null
```

核对：`ksud manager list` 的 uid 正确；恢复出的 `shared_prefs/settings.xml` 里 `ui_mode` 是用户原来的值；`pm list packages` 里没有 `com.sukisu.baselineprofile` 残留。用户正在用手机（比如在听歌）时不要抢前台启动 App 验收，做文件级检查即可。

### Step 7 提交（用户要求时）

```powershell
cd H:\sukisu\SukiSU-Ultra\manager
git status --short
git add app/src/release/generated/baselineProfiles/baseline-prof.txt app/src/release/generated/baselineProfiles/startup-prof.txt baselineprofile/src/main/java/com/sukisu/baselineprofile/BaselineProfileGenerator.kt
git commit -m "chore(baselineprofile): 重新采集双主题 Baseline Profile 并适配新版 UI"
```

## 常见故障排查

| 现象 | 原因与处理 |
| --- | --- |
| 日志 `INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`、`TEST-*.xml` 的 `tests="0"`、随后生成目录被清空 | HyperOS/MIUI 拒绝了 adb 安装（锁屏、安装确认弹窗或上一轮清理不彻底）。唤醒解锁后从 Step 3 重来；生成目录先用备份恢复或等下次成功覆盖。 |
| 用例报 `首页是降级态：没检测到 KernelSU` | ① 测试启动前 App 未登记动态管理器，或重装后 uid 变了没重新 `ksud manager remove/add`；② Material 底栏 tab 没点到（见 Step 2 按 `contentDescription` 点击）。先查 `ksud manager list` 与 `dumpsys package ... appId` 是否一致。 |
| `StaleObjectException` | UiAutomator 节点在重组中失效，包 `runCatching` 后走兜底，不要中断整轮。 |
| 测试失败但旧 profile 不见了 | `copyReleaseBaselineProfileIntoSrc` 在没有新规则时会清掉生成目录，这是必然行为；从 `backup\` 拷回旧文件。 |
| 采集出了规则但明显偏少 / 某页面完全没覆盖 | 检查采集器里对应文案（zh-CN `strings.xml`）和页面入口是否又改名/移位；补完重新跑该主题。 |
| `BUILD SUCCESSFUL` 但 `tests=0` | 看日志中 `Failed to install APK ... baselineprofile-*.apk`：测试 APK 安装失败，后面的 collect 只是空成功；重试前确保屏幕解锁、无 MIUI 安装拦截。 |
| `ksud` 提示 `unrecognized subcommand 'debug'` | 设备上的 ksud 没有 `debug` 子命令；签名参数用开工前备份的 `ksud manager list` 记录（或同 debug keystore 的固定值 `745` + hash）。 |

## 预期参考值（2026-12-28 复采）

- Miuix 原始单轮：baseline 约 4.37 万行，startup 约 4.35 万行；
- Material 原始单轮：baseline 约 4.52 万行，startup 约 4.49 万行；
- 两轮合并后：baseline 约 5.44 万行（54351），startup 约 4.14 万行（41366）。
- 行数显著偏少时先怀疑路径点空或页面入口失效。