# B6 刷机与内核相关 — 只读代码审查报告

- 日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查范围：`app/src/main/java/com/sukisu/ultra/ui/screen/flash/**`、`ui/kernelFlash/**`、`ui/screen/install/**`、`ui/screen/susfs/**`、`ui/screen/executemoduleaction/**`（排除 `build/` 产物）
- 审查方式：只读核对源码，未修改任何源码/资源/构建文件，未编译、未装机、未提交。
- 说明：刷机/刷模块/刷 boot 的实际 root shell 拼装在 `ui/util/*`（installBoot / flashModule / downloadBoot / patchKpmBoot / runModuleAction 等），不在本分卷范围内；本分卷只核对范围内的页面编排、参数传递、状态机、命令拼装与错误处理。跨边界的 util 行为在「未验证项」中标注。

## 严重度统计

| 等级 | 数量 | 说明 |
| --- | --- | --- |
| P0 | 0 | 无可直接越权/泄密/必现崩溃/数据破坏的已闭合证据 |
| P1 | 1 | 高优先级安全兜底缺口 |
| P2 | 2 | 常见场景功能错误 / 明显规范违背 / 竞态 |
| P3 | 10 | 打磨、边界加固、规范一致性 |

## 覆盖清单

> 路径均相对 `manager/`。标注「已读」= 本会话内逐行读完；「已读（纯 UI）」= 读完，重点核对文案/主题/间距/图标/未发现逻辑缺陷。

### `ui/screen/flash/`（5 个，全部已读）

| 文件 | 状态 |
| --- | --- |
| `ui/screen/flash/FlashScreen.kt` | 已读 |
| `ui/screen/flash/FlashUiState.kt` | 已读 |
| `ui/screen/flash/FlashUtils.kt` | 已读 |
| `ui/screen/flash/FlashMaterial.kt` | 已读（纯 UI） |
| `ui/screen/flash/FlashMiuix.kt` | 已读（纯 UI，发现图标串味，见 P3-5） |

### `ui/kernelFlash/`（20 个，全部已读）

| 文件 | 状态 |
| --- | --- |
| `ui/kernelFlash/AnyKernel3Flow.kt` | 已读 |
| `ui/kernelFlash/AnyKernel3FlowMaterial.kt` | 已读（纯 UI） |
| `ui/kernelFlash/AnyKernel3FlowMiuix.kt` | 已读（纯 UI） |
| `ui/kernelFlash/AnyKernel3FlowUtils.kt` | 已读 |
| `ui/kernelFlash/KernelFlashUiState.kt` | 已读 |
| `ui/kernelFlash/KernelFlashScreen.kt` | 已读 |
| `ui/kernelFlash/KernelFlashMaterial.kt` | 已读（纯 UI） |
| `ui/kernelFlash/KernelFlashMiuix.kt` | 已读（纯 UI） |
| `ui/kernelFlash/KernelFlashUtils.kt` | 已读 |
| `ui/kernelFlash/ExternalKernelFlasher.kt` | 已读 |
| `ui/kernelFlash/state/KernelFlashState.kt` | 已读（分段读完 1–593 行） |
| `ui/kernelFlash/util/BootBackup.kt` | 已读 |
| `ui/kernelFlash/util/FlashPreflight.kt` | 已读 |
| `ui/kernelFlash/util/KpmTools.kt` | 已读 |
| `ui/kernelFlash/util/KpmPatchCommand.kt` | 已读 |
| `ui/kernelFlash/util/AnyKernelPatcher.kt` | 已读 |
| `ui/kernelFlash/component/SlotSelectionDialog.kt` | 已读 |
| `ui/kernelFlash/component/SlotSelectionDialogUtils.kt` | 已读 |
| `ui/kernelFlash/component/SlotSelectionDialogMaterial.kt` | 已读（纯 UI） |
| `ui/kernelFlash/component/SlotSelectionDialogMiuix.kt` | 已读（纯 UI，发现图标串味，见 P3-5） |

### `ui/screen/install/`（5 个，全部已读）

| 文件 | 状态 |
| --- | --- |
| `ui/screen/install/InstallScreen.kt` | 已读（分段读完） |
| `ui/screen/install/InstallUtils.kt` | 已读 |
| `ui/screen/install/InstallUiState.kt` | 已读 |
| `ui/screen/install/InstallMaterial.kt` | 已读（纯 UI） |
| `ui/screen/install/InstallMiuix.kt` | 已读（纯 UI，发现 LazyColumn 整卡，见 P3-6） |

### `ui/screen/executemoduleaction/`（5 个，全部已读）

| 文件 | 状态 |
| --- | --- |
| `ui/screen/executemoduleaction/ExecuteModuleActionScreen.kt` | 已读 |
| `ui/screen/executemoduleaction/ExecuteModuleActionUtils.kt` | 已读 |
| `ui/screen/executemoduleaction/ExecuteModuleActionUiState.kt` | 已读 |
| `ui/screen/executemoduleaction/ExecuteModuleActionMaterial.kt` | 已读（纯 UI） |
| `ui/screen/executemoduleaction/ExecuteModuleActionMiuix.kt` | 已读（纯 UI） |

### `ui/screen/susfs/`（62 个，全部已读）

逻辑/状态/命令层：

| 文件 | 状态 |
| --- | --- |
| `ui/screen/susfs/SuSFSScreen.kt` | 已读 |
| `ui/screen/susfs/SuSFSUiState.kt` | 已读 |
| `ui/screen/susfs/SuSFSBindings.kt` | 已读 |
| `ui/screen/susfs/SuSFSMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/SuSFSMiuix.kt` | 已读（纯 UI，发现 LazyColumn 整卡，见 P3-6） |
| `ui/screen/susfs/viewmodel/SuSFSViewModel.kt` | 已读（分段读完） |
| `ui/screen/susfs/repository/SuSFSRepository.kt` | 已读（接口） |
| `ui/screen/susfs/repository/SuSFSRepositoryImpl.kt` | 已读（无 shell 调用） |
| `ui/screen/susfs/util/SuSFSCommands.kt` | 已读 |
| `ui/screen/susfs/util/SuSFSConfig.kt` | 已读 |
| `ui/screen/susfs/util/SuSFSManager.kt` | 已读 |
| `ui/screen/susfs/util/SuSFSPathManager.kt` | 已读（分段读完） |
| `ui/screen/susfs/util/SuSFSBackupManager.kt` | 已读 |
| `ui/screen/susfs/util/SuSFSRepository.kt` | 已读 |
| `ui/screen/susfs/util/SuSFSModels.kt` | 已读 |
| `ui/screen/susfs/util/AppInfoCache.kt` | 已读 |

组件层（分发壳）：

| 文件 | 状态 |
| --- | --- |
| `ui/screen/susfs/component/ActionButtons.kt` | 已读 |
| `ui/screen/susfs/component/AddKstatStaticallyDialog.kt` | 已读 |
| `ui/screen/susfs/component/AddPathDialog.kt` | 已读 |
| `ui/screen/susfs/component/BackupRestore.kt` | 已读 |
| `ui/screen/susfs/component/FeatureStatusCard.kt` | 已读 |
| `ui/screen/susfs/component/ConfirmDialog.kt` | 已读 |
| `ui/screen/susfs/component/AddAppPathDialog.kt` | 已读 |
| `ui/screen/susfs/component/PriorityUidFilterDialog.kt` | 已读 |
| `ui/screen/susfs/component/SlotInfoDialog.kt` | 已读 |
| `ui/screen/susfs/component/SlotInfoSheetMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/material/ActionButtonsMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/material/FeatureStatusCardMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/material/BackupRestoreComponentMaterial.kt` | 已读（纯 UI，异常吞掉见 P3-8） |
| `ui/screen/susfs/component/material/SuSFSConfigDialogsMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/material/UniversalDialogMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/miuix/ActionButtonsMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/miuix/FeatureStatusCardMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/miuix/BackupRestoreComponentMiuix.kt` | 已读（纯 UI，异常吞掉见 P3-8） |
| `ui/screen/susfs/component/miuix/SuSFSConfigDialogsMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/component/miuix/UniversalDialogMiuix.kt` | 已读（纯 UI） |

内容层（分发壳）：

| 文件 | 状态 |
| --- | --- |
| `ui/screen/susfs/content/BasicSettingsContent.kt` | 已读 |
| `ui/screen/susfs/content/EnabledFeaturesContent.kt` | 已读 |
| `ui/screen/susfs/content/KstatConfigContent.kt` | 已读 |
| `ui/screen/susfs/content/PriorityUidFilterContent.kt` | 已读 |
| `ui/screen/susfs/content/SusLoopPathsContent.kt` | 已读 |
| `ui/screen/susfs/content/SusMapsContent.kt` | 已读 |
| `ui/screen/susfs/content/SusPathsContent.kt` | 已读 |
| `ui/screen/susfs/content/SusPathUidFilterContent.kt` | 已读 |
| `ui/screen/susfs/content/RuntimeInfoContent.kt` | 已读 |
| `ui/screen/susfs/content/FeatureTogglesContent.kt` | 已读 |
| `ui/screen/susfs/content/material/BasicSettingsContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/material/EnabledFeaturesContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/material/KstatConfigContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/material/PriorityUidFilterContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/material/SusLoopPathsContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/material/SusMapsContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/material/SusPathsContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/material/SusPathUidFilterContentMaterial.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/miuix/BasicSettingsContentMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/miuix/EnabledFeaturesContentMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/miuix/KstatConfigContentMiuix.kt` | 已读（纯 UI，发现文案错位，见 P3-2） |
| `ui/screen/susfs/content/miuix/PriorityUidFilterContentMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/miuix/SusLoopPathsContentMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/miuix/SusMapsContentMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/miuix/SusPathsContentMiuix.kt` | 已读（纯 UI） |
| `ui/screen/susfs/content/miuix/SusPathUidFilterContentMiuix.kt` | 已读（纯 UI） |

未读完文件：无。

---

## Finding 列表

### P1

#### P1-1 备份还原的配置键名未做白名单校验且未加引号，恶意 `.susfs_backup` 可注入 root shell

- **path:line**
  - `ui/screen/susfs/util/SuSFSBackupManager.kt:197-208`（`restoreConfigurations` 直接遍历备份 JSON 的键名）
  - `ui/screen/susfs/util/SuSFSConfig.kt:60-62`、`ui/screen/susfs/util/SuSFSConfig.kt:67-70`（`configSet` / `configSetMulti` 把 `$key` 原样拼进 root 命令）
- **触发条件**：导入他人提供的备份文件，其 `configurations` JSON 里某条键名形如 `x; <命令> #`；用户在还原确认后点确认。
- **直接后果**：键名经 `${getKsuDaemonPath()} susfs config set $key <引号包裹的值>` 交给 root shell 解析，分号后的命令以 root 执行；值虽走了 `shellQuote`，但键名既没有白名单过滤也没有引号包裹，注入面没有被封住。
- **最小证据**：
  - `SuSFSBackupManager.kt:198`：`configurations.forEach { (key, value) ->`
  - `SuSFSBackupManager.kt:200`：`SuSFSConfig.set(key, value)`；`:205`：`SuSFSConfig.setMulti(key, set, sep)`
  - `SuSFSConfig.kt:62`：`"${getKsuDaemonPath()} susfs config set $key ${shellQuote(value)}"`
  - `SuSFSConfig.kt:70`：`"${getKsuDaemonPath()} susfs config set $key ${shellQuote(raw)}"`
- **最小修复方向**：
  1. 还原前把键名限定在 `SuSFSConfig.KEY_*` 已知白名单集合内，未知键跳过并记录；
  2. 命令拼装对 `key` 同样走 `shellQuote`，或改用 `Shell.newJob().add(token, token, …)` 按 token 传参（不经过 shell 拆词）。
- **复核状态**：只读核对源码，命令注入未真机/构建验证。

### P2

#### P2-1 susfs 路径/映射/kstat 命令手工包单引号、未转义单引号，存在 root shell 注入与命令破坏面

- **path:line**：`ui/screen/susfs/util/SuSFSPathManager.kt:174`、`:221`、`:312`、`:345`、`:348`
- **触发条件**：在「添加循环路径 / 映射 / kstat 路径 / 刷新 kstat / 全量克隆」等自由文本对话框中输入含单引号或 `;`、反引号、`$()` 的路径/映射名。
- **直接后果**：命令字符串形如 `add-sus-path-loop '$path'`，嵌入的 `'` 会提前闭合引号，元字符被 root shell 解析；即使不刻意注入，路径里出现撇号也会让命令拼接失败。同文件 `:112`、`:271-272` 已正确使用 `SuSFSConfig.shellQuote(...)`，写法不一致。
- **最小证据**：
  - `:174`：`"add-sus-path-loop '$path'"`
  - `:221`：`"add-sus-map '$map'"`
  - `:312`：`"add-sus-kstat '$path'"`
  - `:345`：`"update-sus-kstat '$path'"`
  - `:348`：`"update-sus-kstat-full-clone '$path'"`
  - 对照 `:112`：`"add-sus-path ${SuSFSConfig.shellQuote(path)}"`（正确写法）
- **最小修复方向**：这五处参数统一改用 `SuSFSConfig.shellQuote(...)` 包裹，与 `:112` / `:271-272` 对齐。
- **复核状态**：只读核对源码；实际注入与命令失败未真机验证。

#### P2-2 伪装内核名/版本输入每个按键都触发一次 root shell 写配置，无防抖、并发写存在竞态

- **path:line**：`ui/screen/install/InstallScreen.kt:614-633`
- **触发条件**：伪装（spoof）开启后，用户在 release / version 输入框快速连续打字。
- **直接后果**：每次 `onChange` 都 `scope.launch { SuSFSManager.saveUnameValue(...) / saveBuildTimeValue(...) }`，多个协程并发拉起 root `susfs config set`，没有顺序保证；快速输入后配置可能停留在中间态/陈旧值，同时反复拉起 root shell，代价偏高。
- **最小证据**：
  - `:617-622`：`onSpoofReleaseChange` 内每次回调都 `scope.launch { runCatching { SuSFSManager.saveUnameValue(...) } }`
  - `:627-632`：`onSpoofVersionChange` 同样每次回调都写
- **最小修复方向**：输入停止后防抖（约 300–500ms）再落盘，或失焦/提交时一次性保存；写操作串行化（单协程或互斥锁）。
- **复核状态**：只读核对源码；并发竞态与陈旧值未真机压测。

### P3

#### P3-1 模块动作脚本的「取消」回调未接线，运行中取消入口为死代码

- **path:line**：
  - `ui/screen/executemoduleaction/ExecuteModuleActionUiState.kt:26`（`onCancel: (() -> Unit)? = null`）
  - `ui/screen/executemoduleaction/ExecuteModuleActionMaterial.kt:108-112`、`ui/screen/executemoduleaction/ExecuteModuleActionMiuix.kt:123`、`:223-227`（UI 已预留取消按钮位）
  - `ui/screen/executemoduleaction/ExecuteModuleActionScreen.kt`（构造 `actions` 时未赋值 `onCancel`）
- **触发条件**：模块动作脚本执行期间。两套主题都判断 `actions.onCancel?.let { … }`，但 Screen 从不给它赋值，取消按钮不可见/不可达；脚本一旦开始只能等结束或退出页面。
- **直接后果**：预留的取消能力实际不可用；`runModuleAction` 也没有可取消入口。属于未接线的死代码，易被误读为「已支持取消」。
- **最小修复方向**：要么给 `ExecuteModuleActionEffect` / `runModuleAction` 增加可取消入口并接上 `onCancel`；要么删除 UI 里的死分支，避免误导。
- **复核状态**：只读核对源码。

#### P3-2 miuix 主题 kstat 次级按钮文案误用「添加」，与 Material 不一致

- **path:line**：`ui/screen/susfs/content/miuix/KstatConfigContentMiuix.kt:92-95`（对照 `ui/screen/susfs/content/material/KstatConfigContentMaterial.kt:85`）
- **触发条件**：miuix 主题进入 kstat 配置页，次级按钮文案显示为「添加」，应为「静态添加」。
- **直接后果**：两套主题同一按钮文案不一致，miuix 下语义丢失。
- **最小证据**：Material 版用 `R.string.add_kstat_statically_title`，miuix 版次级按钮用了 `R.string.add`。
- **最小修复方向**：miuix 次级按钮改用 `R.string.add_kstat_statically_title`。
- **复核状态**：只读核对源码。

#### P3-3 SuSFSConfig 配置键名未加引号（当前为内部常量调用，属加固项）

- **path:line**：`ui/screen/susfs/util/SuSFSConfig.kt:42`、`:62`、`:70`、`:78`
- **触发条件**：当前调用方传入的键名全部是内部 `KEY_*` 常量，不可达；一旦上游把外部来源键名（如备份还原的键名）传入，即与 P1-1 同类问题。
- **直接后果**：键名未做 shell 转义，是同一处命令拼装隐患的内部调用侧。
- **最小修复方向**：`key` 统一走 `shellQuote` 或按 token 传参。
- **复核状态**：只读核对源码。

#### P3-4 cmdline 路径被二次包引号，引号被拆成相邻空引号

- **path:line**：`ui/screen/susfs/util/SuSFSRepository.kt:226`
- **触发条件**：`set-cmdline-or-bootconfig '${SuSFSConfig.shellQuote(targetPath)}'`。`shellQuote` 返回值本身已带单引号，外层又手工套了一对单引号。
- **直接后果**：`targetPath` 为常量、无空格时恰好可用；路径含空格/引号时引号语义被破坏。
- **最小证据**：`:226`：`"set-cmdline-or-bootconfig '${SuSFSConfig.shellQuote(targetPath)}'"`
- **最小修复方向**：去掉外层手工单引号，直接拼 `shellQuote(targetPath)`。
- **复核状态**：只读核对源码。

#### P3-5 miuix 分支混入 Material 图标（跨主题串味）

- **path:line**：
  - `ui/screen/flash/FlashMiuix.kt:131`：`Icons.Rounded.Refresh / Icons.Rounded.Close` 出现在 miuix FAB 上（同文件 `:204`、`:215` 顶栏已正确用 `MiuixIcons.Symbol.*`）
  - `ui/kernelFlash/component/SlotSelectionDialogMiuix.kt:12`、`:174`、`:179`：miuix 弹窗使用 `androidx.compose.material.icons.rounded.SdStorage`
- **触发条件**：miuix 主题下渲染上述组件。
- **直接后果**：违反 AGENTS.md 铁律 1（miuix 分支图标应用 `MiuixIcons.Glass.*`，不引 Material 图标），视觉与原生 miuix 不一致。
- **最小修复方向**：替换为 miuix 语义图标；若 miuix 无等价图标，再走项目图标库补充。
- **复核状态**：只读核对源码。

#### P3-6 miuix 分支 LazyColumn 整卡一次组合（违反滚动性能规范）

- **path:line**：
  - `ui/screen/susfs/SuSFSMiuix.kt:102-112`：整页内容包在单个 `item { … }` 内
  - `ui/screen/install/InstallMiuix.kt:156-167`：整列卡片包在单个 `item { … }` 内
- **触发条件**：miuix 主题下列表较长、滚动时。
- **直接后果**：违反 AGENTS.md 铁律 9（`LazyColumn` 禁止 `item { Card { 多行 } }` 整卡组合），整页内容一次性组合，存在卡顿风险。
- **最小修复方向**：把每行/每张卡片拆成独立 `item`，再用分角背景拼回卡片。
- **复核状态**：只读核对源码；滚动性能未真机测量。

#### P3-7 `.ko` 文件仅按扩展名判断，无内容/魔数校验；kpmBootUri 未做类型校验

- **path:line**：
  - `ui/screen/install/InstallUtils.kt:76-77`：`isKoFile` 仅 `displayNameOf(...).endsWith(".ko")`
  - `ui/screen/install/InstallScreen.kt:459-460`：`kpmBootUri = uri` 直接落盘，无类型/扩展名校验
- **触发条件**：用户选择改名文件，或在 KPM boot 镜像入口选择任意文件。
- **直接后果**：扩展名可被改名绕过；非 `.ko` / 非 boot 镜像进入下游 `installKpmKernelModule` / `patchKpmBoot`（下游 util 在范围外，是否拦截未核对）。
- **最小修复方向**：选择后在范围侧做最小类型校验（扩展名 + 文件头魔数/大小），下游 util 再做内容校验。
- **复核状态**：只读核对源码；下游 util 校验行为见「未验证项」。

#### P3-8 susfs 路径编辑/删除异常被静默吞掉，用户无感知

- **path:line**：`ui/screen/susfs/util/SuSFSPathManager.kt:308`、`:341`（`editKstatConfig` / `editAddKstat` 的 `catch (_: Exception) { false }`）；同文件 `:43`、`:67`、`:75` 亦有静默吞异常。
- **触发条件**：命令执行抛异常（shell 不可用、命令被拒等）。
- **直接后果**：编辑失败只返回 `false`，界面列表与实际配置可能不一致，用户看不到失败原因。
- **最小修复方向**：把异常信息带到结果/Toast（可复用 `SuSFSCommands.executeSusfsCommand` 的失败提示路径）。
- **复核状态**：只读核对源码。

#### P3-9 刷写失败无自动回滚；缺少跨会话的全局互斥，理论上可发起第二次并发刷写

- **path:line**：
  - `ui/kernelFlash/state/KernelFlashState.kt:89-93`：`tryStartFlashing` 只在单个 `HorizonKernelState` 内 CAS
  - `ui/kernelFlash/KernelFlashUtils.kt:7-21`：`KernelFlashStateHolder` 静态持有当前状态/参数
- **触发条件**：旧 worker 尚未结束（或进程被回收、状态残留）时退出页面重进，理论上可再发起一个刷写会话；boot 分区写入并发风险较高。
- **直接后果**：当前代码每个会话一个 worker，`tryStartFlashing` 防的是同状态重复点击；跨会话/跨状态的并发没有全局锁兜底。失败时也不会自动回滚 boot，仅在错误信息里提示手动恢复备份（`KernelFlashState.kt:304-309`）。
- **最小修复方向**：增加进程级/全局刷写互斥（标志位或单飞锁）；失败回滚策略在产品上明确（自动恢复备份 vs 仅提示手动恢复）。
- **复核状态**：只读核对源码；并发与进程回收路径未真机/构建验证。

#### P3-10 备份/还原组件在 `catch` 内仅 `printStackTrace()`，未向上提示

- **path:line**：
  - `ui/screen/susfs/component/material/BackupRestoreComponentMaterial.kt:83-84`、`:126-127`、`:251-252`
  - `ui/screen/susfs/component/miuix/BackupRestoreComponentMiuix.kt:86-87`、`:128-129`、`:195-196`
- **触发条件**：文件选择/校验/还原流程抛异常。
- **直接后果**：异常只打到日志，界面不一定给用户可见反馈；`SuSFSBackupManager.restoreFromBackup` 自身在失败时有 Toast，组件层额外的 catch 把启动器/校验阶段的异常吞掉了。
- **最小修复方向**：组件层 catch 把异常转成可见提示（SnackBar/Toast），避免静默失败。
- **复核状态**：只读核对源码。

---

## 改进建议（不计入缺陷）

1. **命令拼装统一口径**：susfs 域内已有 `SuSFSConfig.shellQuote`，建议把所有 `'$var'` / `"$var"` 手工拼接统一替换为该工具函数，消除「有的转义、有的不转义」的不一致。
2. **防抖落盘**：spoof 输入、susfs 文本输入类配置建议统一走「失焦/停止输入后一次性保存」，减少 root shell 频次与并发写。
3. **AppInfoCache 缓存上限**（`ui/screen/susfs/util/AppInfoCache.kt`）：静态 map 长期持有 `PackageInfo` / `Drawable`，建议加 LRU/过期清理，避免列表频繁切换时内存只增不减。
4. **结果标签国际化**：`ui/screen/susfs/viewmodel/SuSFSViewModel.kt:439` 的 `report(context, "post-fs-data", …)` 是进入 `operationResults` 展示给用户的标签，建议改走 `stringResource`；ViewModel 内部纯错误文本按规范保持英文即可。
5. **归档校验加固**：`FlashPreflight.checkArchive` 只检查条目是否存在，未校验解压条目是否含 `../` 穿越；后续若改为 Java 解压，建议补 Zip Slip 校验（当前解压走 shell `unzip`，行为依赖 toybox/busybox）。
6. **取消入口一致性**：`executemoduleaction` 要么补齐取消能力，要么删除死分支；同类「预留未接线」建议在 UI 层保持一致。

## 测试覆盖缺口（仅列缺口，不算缺陷）

- 未发现范围内针对以下逻辑的单元测试：shell 命令拼装与转义、备份还原键名白名单、kstat/路径增删改的失败路径、刷写状态机（取消/失败/中断残留）、文件类型校验。
- 双主题（Miuix / Material）在本范围无截图/布局测试证据；P3-5、P3-6、P3-2 类一致性问题目前只能靠静态核对。
- 命令注入类问题（P1-1、P2-1）缺少可执行的恶意输入用例。

## 未验证项

1. **跨边界 util 的真实行为**：`installBoot`、`flashModule`、`downloadBoot`、`patchKpmBoot`、`installKpmKernelModule`、`runModuleAction`、`spoofKernelUname` 等在 `ui/util/*`，不在本分卷；其内部是否做参数校验/注入防护/资源关闭，本次未核对。
2. **命令注入未实测**：P1-1、P2-1 的注入链只做了源码级闭合，未在真机/root shell 实测命令是否按预期被解析执行。
3. **并发与进程回收**：P2-2 竞态、P3-9 跨会话并发刷写、`KernelFlashSessionStore` 中断残留提示，均未真机/构建验证。
4. **文件内容校验**：`.ko` / boot 镜像 / AK3 包在下游 util 是否做魔数/结构校验，本次未核对。
5. **主线程 IO**：范围内 `produceState` / `LaunchedEffect` 内调用的 `isAbDevice()`、`getLoadedBlockableModules()`、`getKernelVersion()` 经核对分别为内部切 IO 的 suspend 函数 / `Os.uname()` 系统调用，未见主线程阻塞；其余 repo/util 内部 IO 调度未逐行追溯。
