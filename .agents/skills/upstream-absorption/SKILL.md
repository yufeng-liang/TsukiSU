---
name: upstream-absorption
description: 为 TsukiSU fork 执行上游吸收工作流，区分直接上游 SukiSU（shirkneko/SukiSU、SukiSU-Nova）与上上游 KernelSU（tiann/KernelSU），覆盖从读取记录点、拉取上游新提交、筛选移植、按主题提交、验证到更新 docs/upstream-absorption.md 的全过程。用户说「吸收上游」「同步上游」「继续吸收上游」「看看上游有什么新功能」「从 SukiSU / KernelSU 移植」时使用。
---

# 上游吸收工作流

## 两条上游线，先分清来源

| 来源 | 远端 / 仓库 | 定位 | 吸收范围与注意点 |
| --- | --- | --- | --- |
| SukiSU（直接上游） | `upstream` → `shirkneko/SukiSU`；`upstream-nova` → `SukiSU-Nova/SukiSU-Nova` | 本 fork 直接继承的上游 | 可吸收 kernel、ksud、manager 功能；SukiSU 通常已经包含 KernelSU 修复的适配版。manager 是本 fork 高度自研的区域，只挑选功能移植，禁止整目录覆盖 |
| KernelSU（上上游） | `kernelsu` → `tiann/KernelSU`（首次直接使用时配置） | SukiSU 的上游，KernelSU 官方仓 | 主要影响 `kernel/`、`uapi/supercall.h`、`userspace/ksud/` 等核心；通常不整包搬 manager |

判定规则：

1. 用户明确说吸收 SukiSU → 只看 SukiSU 两个远端。
2. 用户明确说吸收 KernelSU → 只看 `kernelsu` 远端，但要先检查 SukiSU 是否已有该提交或后续兼容补丁。
3. 用户只说「继续吸收上游」→ 先读 `docs/upstream-absorption.md`，再分别查看两条上游线；优先吸收 SukiSU 已适配的版本，避免 KernelSU 改动被重复移植。
4. 提交说明里带 `tiann/KernelSU#xxxx`、或来自 SukiSU 对 KernelSU 的移植提交 → 记录为「经 SukiSU 吸收」，不要重复登记成两次独立吸收。

## 硬性约束

- 仓库根目录：`H:\sukisu\SukiSU-Ultra`；管理器在 `manager/`。
- 保留本 fork 包名 `com.sukisu.ultra`，不要采用上游的 `com.sukisu.nova` 整包改名。
- 管理器同时有 Miuix 和 Material 两套主题，涉及 UI 的上游改动同样要检查两套主题。
- 保留本 fork 自研功能：AI 助手、应用使用帮助、主题商店多源选择、模块上传/仓库图标、动态救援说明页、Miuix 玻璃等；上游删除这些功能的提交不跟。
- 上游 CI、Codeberg、CNB、Docker、发布流程类提交与本 fork 无关，记录跳过原因即可。
- 不执行会丢弃工作区改动的命令（`git reset --hard`、`git checkout --`、`git stash` 等）；不要在未确认时改用户已有的未提交改动。
- 提交按主题拆分，不合并成一个大杂烩；除非用户要求，不推送远端。本地构建优先 debug/编译检查，release 构建交给 GitHub Actions。

## 工作流

### Step 1 读取记录点与工作区状态

```powershell
Get-Content docs/upstream-absorption.md
git status --short
git remote -v
```

记录每个来源当前登记的提交号（SukiSU、SukiSU-Nova、KernelSU）。如果文档没有对应来源的记录，先记下当前远端最新提交作为基线，不要假装之前已经全部吸收。

### Step 2 拉取上游（只更新远端引用，不改工作区）

```powershell
# GitHub / Forgejo 访问慢或失败时使用项目常规代理
$env:HTTP_PROXY = 'http://127.0.0.1:7890'
$env:HTTPS_PROXY = 'http://127.0.0.1:7890'

git fetch upstream
git fetch upstream-nova
```

- `upstream-nova` 可能是浅克隆快照；先检查：

```powershell
git rev-parse --is-shallow-repository
git fetch --unshallow upstream-nova   # 需要完整历史 diff 时执行
```

- 只有用户要求或确实需要直接核对 KernelSU 时，才配置并拉取：

```powershell
git remote add kernelsu https://github.com/tiann/KernelSU.git
git fetch kernelsu
```

### Step 3 列出候选提交

从 `docs/upstream-absorption.md` 取上次记录点：

```powershell
git log --oneline --date=short --format='%h %ad %s' <上次SukiSU提交>..upstream/main
git log --oneline --date=short --format='%h %ad %s' <上次Nova提交>..upstream-nova/main
git log --oneline --date=short --format='%h %ad %s' <上次KernelSU提交>..kernelsu/main
```

同时查本地是否已有等价实现，避免重复移植：

```powershell
git log --all --oneline --grep='<上游提交号或关键词>'
git log --all --oneline --grep='tiann/KernelSU#<编号>'
git log --all --oneline -- <相关文件路径>
```

### Step 4 逐条筛选

对每个候选提交给出明确分类：

- **直接移植**：功能独立、路径兼容；记录上游提交 → 本地提交。
- **本地已有等价实现**：说明哪个本地提交或文件已覆盖，不重复改。
- **需要适配**：包名、两套主题、本 fork 页面结构或本地已有定制导致不能原样应用；只搬功能逻辑并适配。
- **不适用 / 跳过**：写明原因，例如 CI/发布流程、删除本 fork 功能、上游整包改名。

额外核对：

1. KernelSU 提交先查 `git log upstream/main --grep='<KernelSU提交号或PR编号>'` 和 SukiSU 对应文件历史；若 SukiSU 已带适配版，优先用它。
2. 若 SukiSU 在 KernelSU 提交之后又改过同一文件，必须先看后续兼容补丁，再决定如何落到本地。
3. 涉及 `kernel/`、`uapi/supercall.h`、`userspace/ksud/` 的提交，检查本地已有改动和 ABI，不盲用整提交 patch。
4. 涉及 manager UI 的提交，检查 `UiMode.Miuix` 与 `UiMode.Material` 两条实现路径；不要只搬一套主题。
5. 上游删除本 fork 已有功能、只保留精简实现的提交，保留本 fork 功能，必要时只取其中的 bugfix。

### Step 5 移植并提交

- 用 `git show --stat <上游提交>` 和 `git show <上游提交> -- <路径>` 查看内容，再在本地修改。
- 一个上游功能可以对应多个本地提交（核心实现 + 本 fork 补充 UI/帮助）；保持修改最小、可回退。
- 同一文件混有多个主题时，用精确路径或分 hunk 暂存，避免把其他主题一起提交。
- 提交信息写清来源，例如：

```text
feat(ksud): 吸收上游 fastbootd 救援触发

上游：<上游仓库> <提交号> <标题>
本地适配：<说明本 fork 额外改动>
```

### Step 6 验证并按影响范围报告

```powershell
# ksud（如改 userspace/ksud）
cargo check -p ksud --target aarch64-linux-android

# manager（如改 Android 代码）
cd manager
.\gradlew.bat :app:compileDebugKotlin --offline --console=plain

# 有单元测试变更时追加对应测试；只有需要真机视觉/交互验证时才装 debug 包
```

- 内核 C 改动通常无法在本机直接编译时，要明确写「未在本机编译，需 DDK / CI 验证」，不要声称已验证。
- 真机验证前若设备正在玩游戏或用户说明要用手机，按项目规则暂停所有 adb/UI 操作。
- 报告要包含：来源与范围、吸收清单、跳过清单及原因、本地提交号、验证结果。

### Step 7 更新记录点再提交文档

修改 `docs/upstream-absorption.md`：

1. 更新「当前上游记录点」表中对应来源的提交号、日期和说明。
2. 在对应日期的吸收记录中登记：上游来源与提交号、内容、本地提交号、是否本 fork 补充适配。
3. 把跳过的提交或类别写入「已知不直接合入的内容」。
4. 新登记的提交号必须是本次实际 fetch/核对到的提交，不凭记忆填写。

文档单独按主题提交，例如：

```text
docs: 更新上游吸收记录（<SukiSU / KernelSU> <范围>）
```

## 常见坑

- 不要把 `upstream-nova` 的浅快照当成完整历史，拿它直接算 `a..b` 会漏提交；先 unshallow 或按文件比对。
- 不要把「已经 fetch 到最新上游」写成「已经吸收完最新上游」；记录点要区分已核对、已吸收、已跳过。
- 不要用上游提交号代替本地提交号；本地通常做过适配和重写，两者都要记。
- 不要因为上游管理器改了包名、主题实现或删了功能就整目录覆盖，本 fork 的自研功能优先保留。
- 不要把「经 SukiSU 吸收的 KernelSU 修复」再次从 KernelSU 重复移植。
