# B9 通用组件与双主题横切 — 只读代码审查报告

- 日期：2026-12-17
- 审查范围：`app/src/main/java/com/sukisu/ultra/ui/component/**`（排除 B7 负责的 `themeimport/`、`appearance/`、`liquid/`、`miuix/effect/`、`background/`）、`ui/viewmodel/**`（排除 B5 负责的 `KpmViewModel.kt`、`KpmDetailViewModel.kt`）、`profile/**`；`magica/` 下无 `.kt` 文件。
- 审查方式：只读。未修改任何源码/资源/构建文件，未 commit，未装包，未编译。
- 口径说明：本机为 Windows；`ui/component/liquid/**` 由 B7 负责，本卷只在 `FloatingBottomBar.kt` 等根文件引用其内部实现时做记录，不深挖。

## 一、严重度统计

| 等级 | 数量 | 说明 |
|---|---|---|
| P0（越权/泄密/必现崩溃/数据破坏） | 0 | — |
| P1（高优先级安全兜底可绕开/核心功能明显错误） | 0 | — |
| P2（常见场景功能错误/明显规范违背） | 1 | 见 F-1 |
| P3（打磨与边界加固） | 4 | 见 F-2 ~ F-5 |

> 测试覆盖缺口单列于「六、测试覆盖缺口」，不计入 Finding 等级。

## 二、覆盖清单

范围共 148 个 `.kt` 文件（含 `profile/` 2 个、`ui/viewmodel/` 17 个、`ui/component/` 129 个）。按读取深度分三档：

### A. 完整读取（逐行）

**profile/（2）**
- `profile/Capabilities.kt`
- `profile/Groups.kt`

**ui/component 根（18）**
- `ui/component/AppIconImage.kt`
- `ui/component/ConfigStatus.kt`
- `ui/component/ContributionTextCompose.kt`
- `ui/component/KeyEventBlocker.kt`
- `ui/component/KsuValidCheck.kt`
- `ui/component/MenuPositionProvider.kt`
- `ui/component/ObserveAsEvents.kt`
- `ui/component/StorefrontIcon.kt`
- `ui/component/WarningLevel.kt`
- `ui/component/ModuleEcoBadge.kt`
- `ui/component/ProgressFillCapsule.kt`
- `ui/component/RevealAnimatedVisibility.kt`
- `ui/component/ScrollToTop.kt`
- `ui/component/SearchStatus.kt`
- `ui/component/TopBarPill.kt`
- `ui/component/TopBarVeil.kt`
- `ui/component/FullscreenPagerDialog.kt`
- `ui/component/ModuleContributionDialog.kt`

**bottombar/（6）**
- `ui/component/bottombar/BottomBar.kt`
- `ui/component/bottombar/BottomBarIcon.kt`
- `ui/component/bottombar/BottomBarMaterial.kt`
- `ui/component/bottombar/BottomBarMiuix.kt`
- `ui/component/bottombar/NavigationRailMaterial.kt`
- `ui/component/bottombar/NavigationRailMiuix.kt`

**choosekmidialog/（3）**
- `ui/component/choosekmidialog/ChooseKmiDialog.kt`
- `ui/component/choosekmidialog/ChooseKmiDialogMaterial.kt`
- `ui/component/choosekmidialog/ChooseKmiDialogMiuix.kt`

**filter/（2）**
- `ui/component/filter/BaseFieldFilter.kt`
- `ui/component/filter/FilterNumber.kt`

**dialog/（5）**
- `ui/component/dialog/Dialog.kt`
- `ui/component/dialog/DialogMaterial.kt`
- `ui/component/dialog/DialogMiuix.kt`
- `ui/component/dialog/DownloadDialog.kt`
- `ui/component/dialog/DestructiveTextButtonMiuix.kt`

**material/（6）**
- `ui/component/material/ExpressiveDialog.kt`
- `ui/component/material/ExpressiveMenu.kt`
- `ui/component/material/ExpressiveSwitch.kt`
- `ui/component/material/ExpressiveTabRow.kt`
- `ui/component/material/ExpressiveToggleButton.kt`
- `ui/component/material/SnackBar.kt`

**miuix/（6）**
- `ui/component/miuix/AppCard.kt`
- `ui/component/miuix/AppScaffold.kt`
- `ui/component/miuix/GlassDialog.kt`
- `ui/component/miuix/GlassDialogButtonOrFallback.kt`
- `ui/component/miuix/WarningCard.kt`
- `ui/component/miuix/MiuixTextButtonAffected.kt`

**profile（界面层，4）**
- `ui/component/profile/ProfileConfig.kt`
- `ui/component/profile/TemporaryRoot.kt`
- `ui/component/profile/dialogs/SingleSelectDialog.kt`
- `ui/component/profile/dialogs/MultiSelectDialog.kt`

**分发壳（5）**
- `ui/component/rebootlistpopup/RebootListPopup.kt`
- `ui/component/restoremode/RestoreModeDialog.kt`
- `ui/component/statustag/StatusTag.kt`
- `ui/component/uninstalldialog/UninstallDialog.kt`
- `ui/component/splash/SplashScreen.kt`

**ui/viewmodel/（8）**
- `ui/viewmodel/ExtensionsViewModel.kt`
- `ui/viewmodel/SearchViewModelHelper.kt`
- `ui/viewmodel/TemplateViewModel.kt`
- `ui/viewmodel/SettingsViewModelAccess.kt`
- `ui/viewmodel/MainActivityUiState.kt`
- `ui/viewmodel/SulogViewModel.kt`
- `ui/viewmodel/ModuleCommentsViewModel.kt`
- `ui/viewmodel/ModuleMyCommentsViewModel.kt`

### B. 分段 / 抽样读取（未逐行读完）

- `ui/component/ModuleContributionForm.kt`：读了 1–75、240–282 行；其余经正则与调用点核对。
- `ui/component/markdown/DocumentImage.kt`：完整读取（图片加载/解码/SVG 守卫逻辑）。
- `ui/component/markdown/DocumentSyntax.kt`：读 96–115 行（语法取色段）；其余未逐行读。
- `ui/component/markdown/DocumentContent.kt`：读 505–518 行（Alert 取色段）；其余未逐行读。
- `ui/component/markdown/DocumentInline.kt`：读 625–634 行（行内样式段）；其余未逐行读。
- `ui/viewmodel/ColumnWizardViewModel.kt`：读了 1–60、655–724；其余经正则（异常处理、硬编码中文、状态字段）与符号定位核对。

### C. 仅经全局 grep / 导入扫描，未逐行打开

下列文件未逐行阅读，结论仅基于横切扫描（裸颜色、跨主题导入、硬编码中文、异常处理模式、`GlobalScope/runBlocking/Thread.sleep/!!` 等）；若需要逐行正确性结论，应在对应专项复审中覆盖：

- `ui/component/HomeCardSticker.kt`、`ui/component/FloatingBottomBar.kt`（引用 B7 的 liquid 内部实现）
- `ui/component/bottombar/GlassDockMiuix.kt`
- `ui/component/material/`：`CapsuleSlider.kt`、`CompactSheetDragHandle.kt`、`DangerButtonMaterial.kt`、`ExpressiveScaffold.kt`、`ExpressiveSlider.kt`、`HapticSwitch.kt`、`ModuleContributionDialogMaterial.kt`、`NovaTopBars.kt`、`SearchBar.kt`、`SegmentedList.kt`、`SendLogBottomSheet.kt`、`TonalCard.kt`、`TopBarActionIcon.kt`、`TopBarBackButton.kt`
- `ui/component/miuix/`：`animation/DampedDragAnimation.kt`、`animation/InteractiveHighlight.kt`、`CardGlassRim.kt`、`DangerButtonMiuix.kt`、`DropdownItem.kt`、`EditText.kt`、`GlassActionMenuOrFallback.kt`、`GlassBackdrop.kt`、`GlassBarSurface.kt`、`GlassCard.kt`、`GlassDropdownPreferenceOrFallback.kt`、`GlassEffectStatus.kt`、`GlassFab.kt`、`GlassSegmentedTabRow.kt`、`GlassTextFieldOrFallback.kt`、`GlassTopBars.kt`、`LogConsole.kt`、`modifier/DragGestureInspector.kt`、`ModuleContributionDialogMiuix.kt`、`NovaTopBars.kt`、`PressFeedbackModifier.kt`、`ScaleDialog.kt`、`SendLogDialog.kt`、`SuperEditArrow.kt`、`SuperSearchBar.kt`
- `ui/component/markdown/`：`DocumentTable.kt`、`GithubMarkdown.kt`、`MarkdownContent.kt`、`NativeDocument.kt`
- `ui/component/profile/`：`AppProfileConfigMaterial.kt`、`AppProfileConfigMiuix.kt`、`RootProfileConfigMaterial.kt`、`RootProfileConfigMiuix.kt`、`TemplateConfigMaterial.kt`、`TemplateConfigMiuix.kt`、`TemporaryRootMaterial.kt`、`TemporaryRootMiuix.kt`
- `ui/component/rebootlistpopup/`：`RebootListPopupMaterial.kt`、`RebootListPopupMiuix.kt`
- `ui/component/restoremode/`：`RestoreModeDialogMaterial.kt`、`RestoreModeDialogMiuix.kt`
- `ui/component/statustag/`：`StatusTagMaterial.kt`、`StatusTagMiuix.kt`
- `ui/component/uninstalldialog/`：`UninstallDialogMaterial.kt`、`UninstallDialogMiuix.kt`
- `ui/viewmodel/`：`BackupViewModel.kt`、`HomeViewModel.kt`、`MainActivityViewModel.kt`、`ModuleRepoViewModel.kt`、`ModuleViewModel.kt`、`ScriptRunViewModel.kt`、`SettingsViewModel.kt`、`SuperUserViewModel.kt`

## 三、Finding 列表

### F-1　专栏向导 ViewModel 大量用户可见文案硬编码中文，未走 stringResource（P2，规范违背）

- **路径**：`ui/viewmodel/ColumnWizardViewModel.kt`
- **证据行（代表，非全部）**：
  - 状态/日志文案：`225`、`297`、`346`、`348`、`359`、`360`、`365`、`419`、`427`、`429`、`437`、`439`、`446`、`448`、`449`、`462`、`464`、`467`、`468`、`535`、`541`、`542`、`580`、`586`、`590`、`596`、`602`、`620`、`630`、`649`、`653`、`656`、`661`、`667`、`672`、`679`、`682`、`686`、`687`、`690`、`704`、`738`、`742`、`753`、`756`、`759`、`765`、`794`、`817`、`832`、`858`、`863`、`872`、`889`、`919`、`922`、`937`、`945`、`983`、`998`、`1143`、`1145`、`1199`。
  - 例：`660` `stopReason = "「${step.title}」需要你手动处理后点「我已处理」"`；`682` `appendLog("一键执行：本次自动处理 ${planned.size} 个步骤")`；`700` `"已暂停：等你手动重启设备。回来后打开 App 会自动接着跑剩下的步骤"`；`1031` `"回滚未全部完成，失败项已保留在账本里…"`。
- **触发条件**：进入专栏（Column）向导页，执行/暂停/回滚/自检任一流程；这些字符串经 `appendLog(...)`、`updateStep(...)` 的 `message`、`stopReason` 进入 `ColumnWizardUiState`，由向导界面渲染。
- **直接后果**：非中文环境下向导日志/步骤提示仍显示中文；与工程「用户可见文字一律 stringResource」（AGENTS.md §3）不一致。文件本身已有一部分走 `ksuApp.getString(R.string.mo_col_…)`（如 `142`、`286`、`371`、`388`、`448`、`998`），说明该改法在工程内是成立的，属存量未迁移。
- **最小修复方向**：把上述 UI 文案逐条抽成 `strings_*.xml` 键，ViewModel 内通过 `ksuApp.getString(...)` 或在渲染层用 `stringResource`；占位符走 `%1$s`/`%2$d`。
- **已本地复核**：静态复核字符串确实进入 UI 状态；真机上各文案的实际渲染未验证（见「七、未验证项」）。
- **合理例外（不计入本 Finding）**：`1142`、`1144`、`1279`、`1281` 的正则串（`^模块 (.+?) 已经装了…`）用于解析 root ksud 回显，属协议匹配而非 UI 文案，保留。

### F-2　`BottomBarMiuix.kt` 存在未被调用的私有 Composable（P3，死代码）

- **路径**：`ui/component/bottombar/BottomBarMiuix.kt:192`
- **证据**：`private fun RowScope.MiuixCustomNavigationBarItem(...)`；全文件内调用点仅 `BottomBarIconContent(...)`（`165`、`221`、`230`），该私有函数无任何引用（`grep MiuixCustomNavigationBarItem` 命中定义行本身）。
- **直接后果**：无运行时影响；增加阅读与维护负担，且 `50` 行 `NavigationBarItem` 导入疑似也随之闲置。
- **最小修复方向**：删除该私有函数与未用导入；若原本打算替换当前 item 实现，补回调用点并核对与 `BottomBarIconContent` 的一致性。
- **已本地复核**：是（私有函数，作用域内无调用点）。

### F-3　`ChooseKmiDialogMiuix.kt` 空值兜底用硬编码英文 `"Unknown"`（P3，i18n 边界）

- **路径**：`ui/component/choosekmidialog/ChooseKmiDialogMiuix.kt:52`
- **证据**：`currentKmi.let { it.ifBlank { "Unknown" } }`，再拼进 `R.string.choose_kmi_current` 格式化串。
- **触发条件**：当前 KMI 标识为空/空白时展示兜底标签。
- **直接后果**：兜底标签不随语言变化；量级很小，且为英文而非中文，但与「用户可见文字走资源」规范有出入。
- **最小修复方向**：改用 `android.R.string.unknown` 或工程内既有「未知」资源键；若刻意保留英文品牌名，补注释说明。
- **已本地复核**：是（静态）。

### F-4　启动页首帧动画用无限逐帧循环，退出触发后仍持续刷新状态（P3，性能打磨）

- **路径**：`ui/component/splash/SplashScreen.kt:246–252`
- **证据**：`LaunchedEffect(Unit)` 内 `while (true) { elapsedMs = withFrameMillis { it } - start }`；退出由 `LaunchedEffect(isReady)` 在 `254–262` 置 `exitTriggered`/`splashDismissed`，但前一个帧循环在组合体离开组合前不会停止，期间每帧都写一次 `elapsedMs`。
- **直接后果**：启动页存活期间持续占用帧回调与重组；启动页生命周期短，量级有限，未观察到可复现卡顿证据。
- **最小修复方向**：在退出触发后 `break` 帧循环（例如把 `exitTriggered` 纳入循环条件），或让动画只在 `contentVisible && !exitTriggered` 时推进。
- **已本地复核**：静态复核；真机帧耗时未测量。

### F-5　启动页品牌标语 / 格言未走 stringResource（P3，待确认是否需翻译）

- **路径**：`ui/component/splash/SplashScreen.kt:316`、`336`
- **证据**：`"Kernel-based Root Solution"` 与 `"What you like, you permit; what you permit, you govern."` 直接作为 `Text` 文案，未引用资源键。
- **直接后果**：若这两句定位为随语言翻译的品牌文案，则非英文环境显示英文；若定位为固定品牌标语，则现状可接受。
- **最小修复方向**：确认产品口径——需要翻译就抽资源键；固定标语就在文件头补注释说明「品牌常量、不翻译」，避免后续误改。
- **已本地复核**：静态复核。

## 四、全局横切扫描结果

### 4.1 裸颜色值 `Color(0x…)`

在 `app/src/main` 下正则扫描 `Color(0x`，本卷范围内命中并逐条定性如下：

| 位置 | 用途 | 定性 |
|---|---|---|
| `markdown/DocumentSyntax.kt:104,105` | Prism/GitHub 语法高亮 `pl-ii`/`pl-c2` 底色与前景，`tone(...)` 已给明/暗两套 | 合理例外：语法令牌色固定对齐 GitHub 官方 light/dark 配色，非主题可强调色。 |
| `markdown/DocumentContent.kt:512–516` | markdown-alert note/tip/important/warning/caution 取色，明/暗分支 | 合理例外：同上，Markdown 告警语义色固定。 |
| `markdown/DocumentInline.kt:630` | `mark` 高亮背景，明/暗分支 | 合理例外：同上。 |
| `ModuleEcoBadge.kt:34,41` | 生态徽章固定绿（success 语义），文件内注释说明为主题中性徽章 | 合理例外：与 `ai/api/UiSemanticColors.kt` 的 Success 语义存在重复，列为改进建议而非缺陷。 |
| `splash/SplashScreen.kt:60–62` | 夜空渐变/月牙品牌常量（与 `tools/generate_app_icon.py` 同值） | 合理例外：启动页品牌画稿，不随主题变。 |

**结论**：本卷未发现需要修复的裸颜色违规；上述均为有明确语义/品牌依据的固定色。

### 4.2 `UiMode.` 分发遗漏 / 跨主题串味

- **成对分发核对**：`Dialog`、`ChooseKmiDialog`、`RebootListPopup`、`RestoreModeDialog`、`StatusTag`、`UninstallDialog`、`BottomBar`、`NavigationRail*`、`ProfileConfig`（AppProfile/RootProfile/Template）、`TemporaryRoot*` 等壳层均在 `when (LocalUiMode.current)` 下同时给出 `UiMode.Miuix` 与 `UiMode.Material` 两个分支，未发现只实现单主题的页面壳。
- **跨主题导入扫描**：对 `ui/component/**` 按文件名做交叉导入检测（`*Miuix.kt` 不应引 material3；`*Material.kt` 不应引 miuix）。
  - `bottombar/BottomBarMaterial.kt`：含 3 处 miuix 导入。已读文件核实：Liquid 变体复用 miuix `FloatingBottomBar`，但颜色/文案由 Material 侧提供（`156–157` 行注释明确这是桥接复用，非 miuix 主题套用）。**判为可接受的桥接**，建议在后续重构中把该复用边界写进组件 KDoc。
  - `miuix/MiuixTextButtonAffected.kt`：1 处 material3 导入，核实为 `minimumInteractiveComponentSize`（交互尺寸修饰符工具，非视觉组件）。**不构成串味**。
- **静态未发现**：Miuix 分支内嵌 material3 视觉组件、或 Material 分支内嵌 miuix 视觉组件的证据。
- **待验证项**：`profile/dialogs/SingleSelectDialog.kt`、`MultiSelectDialog.kt` 是仅用 material3 的选择弹窗（无对应 Miuix 变体）。静态上需确认 Miuix 侧 profile 编辑分支没有调用这两个 Material 弹窗（见「七、未验证项」）。

### 4.3 多语言 strings 缺键

- 基线 `values/strings.xml` 共 3112 个键（含 `<string>`/`<plurals>`/`<string-array>`）。
- 与 `values-zh-rCN/strings.xml` 对比：基线有、简体中文缺的键仅 `module_update_progress_percent`；该键在基线内标注 `translatable="false"`（`values/strings.xml` 对应条目），按规则不参与翻译，**缺键属预期，不是缺陷**。反向（中文有、基线无）：无多余键。
- 其他 locale 为渐进翻译状态（如 `ar` 缺约 2965 键、`de`/`es`/`fr`/`ja`/`ko`/`ru`/`pt` 等各有部分缺译），属翻译进度问题，不是代码缺陷；本卷不逐条展开。
- **测试钉住情况**：`app/src/test` 下未发现对 `R.string` 键集合、locale  parity 做断言的单测（检索 `R.string`/`resources.getString`/`Configuration` 无命中）。即当前没有自动化护栏防止新增键漏译。

### 4.4 硬编码中文文案（Kotlin 字符串字面量直出 UI）

- 先剔除块注释 `/** … */` 与行注释 `// …` 后再匹配中文字面量，避免把 KDoc 误报为 UI 文案。
- 唯一进入 UI 状态的中文硬编码集中在 `ColumnWizardViewModel.kt`，即 F-1。
- `ModuleContributionForm.kt:54` 的 `"口令已经用过"`/`"口令已用过"`：核实为服务端失败文案的**兜底匹配**（线上旧 Worker/网关吃掉 body 时按文案识别），不是界面展示文案；属合理例外，保留。
- 其余扫描命中的中文均位于注释/正则/解析串中，不计入缺陷。

### 4.5 AI 能力登记静态核对

- 注册点均存在：`ai/AiCapabilityRegistry.kt:72`（`object AiCapabilityRegistry`）、`ai/AiToolGroup.kt:108`（`internal object AiToolGroups`，`110` 起 `groups` 列表）、`ai/host/AiFeatureCatalog.kt:86`（`object AiFeatureCatalog : AiFeatureService`），由 `host/ManagerAiHost.kt:115` 挂接。
- 合同测试（测试目录内）：`AiCapabilityContractTest.kt`、`AiFeatureCatalogCapabilityTest.kt`、`AiFeatureCatalogRoutingCompletenessTest.kt`、`AiFeatureCatalogSettingsAnchorCoverageTest.kt`，覆盖能力登记/路由/设置锚点完整性。
- 本卷按任务要求只做静态核对、不深挖 `ai/` 实现：未发现明显「新入口未登记」的静态证据；是否每个最近新增的页面/动作都在能力目录内，需要在 AI 专项复审里逐条比对。

## 五、AI 助手 2026-12-16 审查 P1 现状核对

逐条读取当前源码确认状态。结论：**1 条已修复、3 条部分修复、0 条仍存在（原始形态）**。

### P1-1　AiTools.kt 中 14 处写/危险工具 confirm 未传 `force=true` —— **已修复**

- **源码证据**：
  - `ai/AiTools.kt:2433`：confirm 帮助函数签名 `private suspend fun confirm(…, force: Boolean)`，**无默认值**；注释明确「force 必须显式传入、不再给默认值」。
  - 调用点全部显式传 `force = true`：`370`、`404`、`432`、`586`、`618`、`641`、`666`、`684`、`698`、`716`、`751`、`767`、`798`、`816`、`838`、`871`、`932`、`966`、`1016`、`1052`、`1079`、`1139`、`1178`、`1210`、`1233`、`1251`、`1273`、`1314`、`1422`、`1553`。
- **核对结论**：因 `force` 无默认值，漏传会直接编译失败；静态复核全部写/危险分支均带 `force = true`。原始「14 处未传」问题已消除。

### P1-2　advancedOptionsJson 明文存 ai_assistant.xml，且备份/换机规则未排除 —— **部分修复**

- **已修复部分**：
  - 备份规则排除：`res/xml/backup_rules.xml:72`、`res/xml/data_extraction_rules.xml:39` 与 `:92`（cloud-backup 与 device-transfer 两段）均已把 `ai_assistant.xml` 加入排除。
  - 主路径加密：`ai/AiSettings.kt:750` 经 `AiSecureStore.putString(secretPrefs(), KEY_ADVANCED_OPTIONS, config.advancedOptionsJson)` 写入加密的 `ai_secrets`；旧明文键被清理（`785` 段）。
- **残留**：`ai/AiSettings.kt:815` 仍存在 Keystore 不可用时的明文降级路径（`prefs().edit { putString(KEY_ADVANCED_OPTIONS, …) }`）。该文件已不参与备份/换机传输，但在降级设备上密钥请求头仍明文落本地。
- **核对结论**：备份外泄面已封堵；本地明文降级是残余加固点，定级维持 P2 量级（非原始 P1 必现）。

### P1-3　AI 备份恢复缺外联目标校验、确认页未展示端点/提示词 —— **部分修复**

- **已修复部分**：
  - 目标校验：`ai/host/AiBackupCodec.kt:185–208` 对主 endpoint、provider 端点、MCP 服务器 URL 做合法 http/https 校验；不合法项进入 `skips` 而非写回。
  - 确认页展示：`ai/host/AiBackupController.kt:440–469` 在确认清单里列出主端点、provider 端点、MCP URL、system prompt 预览，以及被跳过的条目。
- **残留**：
  - 合法 URL 的 MCP 自定义头仍原样随服务器写回（`AiBackupCodec.kt:212` 段保留 `headers`）。
  - `systemPrompt` 仍会覆盖本机提示词（`AiBackupCodec.kt:220` 段 `archive.config` 整体回填），虽已在确认页预览，但覆盖动作本身未加二次拦截。
- **核对结论**：外联目标校验与确认页展示已补齐；上述两点为残余加固项。

### P1-4　核心编排/持久化代码零单测 —— **部分修复**

- **现状**：测试目录新增了旁路纯逻辑策略测试：
  - `ai/AiSessionPoliciesTest.kt`（会话/服务器选择、命名、id 安全化、轮次裁剪等）
  - `ai/host/AiBackupControllerPoliciesTest.kt`（mode/origin/kind 解析、分区槽位归一、文案裁剪等）
  - `ai/host/ModuleFlashPoliciesTest.kt`（shell 引号转义、文件名清洗、缓存键等）
- **缺口**：核心编排/持久化类本身仍无直接单测：`AiChatViewModel`（消息队列/编排）、`AiSessionStore`（文件落盘、淘汰、超时、并发）、`ModuleFlashManager`（状态机、取消、半刷保护）、`AiBackupController`（步骤编排）。现有测试只覆盖抽出的纯函数，未驱动这些类的状态流转。
- **核对结论**：纯策略层已补测试；核心类直测覆盖仍是缺口，定级维持 P1 量级的测试债（不影响运行时安全）。

### P1-5　文档仍引用已删除的 ai/、ai-api/ 模块与 `:ai` Gradle 任务 —— **已修复**

- **源码/配置证据**：`settings.gradle.kts` 仅 `include(":app")`、`include(":baselineprofile")`，无 `:ai`/`ai-api` 模块。
- **文档核对**：
  - `AGENTS.md` §5 自检命令已改为 `./gradlew :app:testDebugUnitTest --tests "com.sukisu.ultra.ai.*"`，无 `:ai:test`。
  - `docs/ai-integration.md:78` 已含 `module_flash_status`；`79` 工具清单用 `mcp_list`。
  - `docs/ai-shell-sync.md:51` 已用 `mcp_list`/`mcp_call`（旧 `mcp_list_tools`/`mcp_call_tool` 已更正）。
  - `docs/AI_MODULE_FLASH_PLAN.md:5` 文首已加「合并前路径/行号快照」声明，说明残留历史锚点以当前 `app/src` 为准。
- **残留**：`docs/reports/2026-12-02…2026-12-10` 之间的历史审查快照里仍有 `ai/src`、`:ai:test` 字样；这些是历史记录而非可执行指引，不构成「照着跑会 task not found」的问题。
- **核对结论**：存活文档与工程配置已对齐，原始问题已消除。

## 六、测试覆盖缺口（不计 Finding 等级）

- **本卷 ViewModel 基本无 VM 级单测**：`ExtensionsViewModel`、`SulogViewModel`、`ModuleCommentsViewModel`、`ModuleMyCommentsViewModel`、`ColumnWizardViewModel`、`HomeViewModel`、`ModuleViewModel`、`ModuleRepoViewModel`、`BackupViewModel`、`SettingsViewModel`、`SuperUserViewModel`、`ScriptRunViewModel`、`MainActivityViewModel` 在测试目录内未见对应测试类；现有覆盖集中在 `data/`、`ai/` 策略/守卫纯函数与 `util/` 工具。
- **组件层无 Compose 界面测试**：本卷通用组件（dialog/bottombar/profile/markdown 等）未见 ui-test 断言；双主题分支一致性目前靠人工审查与既有合同测试兜底。
- **Markdown/图片解码**：`DocumentImage.kt` 内有 URL 白名单、跳转跳数、尺寸/像素上限、SVG 实体/膨胀守卫等防护；对应单测覆盖情况本次未逐一清点，建议专项确认。
- **strings parity 无自动化护栏**：见 4.3，建议补一条键集合对比测试，防止新增资源键漏译。

## 七、未验证项（需真机 / 后续专项）

1. **Material 选择弹窗是否被 Miuix 分支调用**：`SingleSelectDialog.kt`、`MultiSelectDialog.kt` 仅 material3 实现；未逐行确认 `AppProfileConfigMiuix`/`RootProfileConfigMiuix`/`TemplateConfigMiuix` 等 Miuix 侧分支是否会进入这两个弹窗。若会进入，属双主题串味，需补 Miuix 变体。
2. **F-1 文案实际渲染**：静态确认中文进入 UI 状态；各流程（暂停/回滚/自检/续跑）在真机界面上的具体展示位置与可读性未验证。
3. **性能项实测**：F-4 帧循环、`DocumentImage` 并发信号量（3）与缓存策略，未在真机测量帧耗时/内存。
4. **未编译/未装机**：按只读审查要求，本次未跑 `assembleDebug`/单测，结论以静态证据为准；符号与行号可能随后续改动漂移。
5. **C 档文件**：第二节 C 类清单未逐行阅读，不排除其中存在未在本报告暴露的正确性/安全问题；如需全量覆盖应安排专项复审。
