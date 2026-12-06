# MiUIX 0.9.5-rc05 升级与玻璃/模糊特性利用审计

日期：2026-12-06

范围：`manager/app` 与 `manager/ai` 的 MiUIX 分支（`UiMode.Miuix` / `AiUiMode.Miuix`），重点核查官方 `miuix-glass` 组件与 blur API 的采用情况。

## 结论

- 升级已完成：版本目录中 `miuix` 与 `miuix-icons-symbol` 均从 `0.9.5-rc04` 升到 `0.9.5-rc05`，`:app:compileDebugKotlin`（包含 ai 依赖模块）构建成功。
- 当前 MiUIX 风格已经用到了大部分官方玻璃/模糊基础设施：玻璃顶栏、玻璃底栏、玻璃 FAB、玻璃搜索浮层、玻璃底部弹层、玻璃对话框表面和玻璃描边都已接入；不是“完全没用玻璃”的状态。
- **2026-12-06 后续已完成全量玻璃补齐**：设置页 3 处分段选择、26 处下拉选择、app/AI 玻璃表面内输入框、宽屏玻璃侧栏、动作菜单、对话框按钮等均已接入对应官方组件或项目包装；详见文末「全量玻璃补齐状态（2026-12-06 最终）」。当前 30 个 `miuix-glass` 组件均有归属，团队审查的 P0/P1 为 0。
- 历史审计阶段曾把“下拉选择、AI 弹窗输入框、设置页分段选择”列为三处明显缺口，并认为侧栏未使用 `GlassNavigationRail`；这些已在后续改造中关闭，保留在本报告“重点缺口”一节作为改造前记录。
- `GlassCard` 没有用于页面主卡片是合理取舍，不是缺口：官方文档说明它只是在玻璃表面内部提供半透明填充，不会自行采样或模糊；普通页面继续用 `AppCard` + `edgeStroke` 更符合当前设计。

## 升级结果

```diff
-miuix = "0.9.5-rc04"
+miuix = "0.9.5-rc05"
-miuix-icons-symbol = "0.9.5-rc04"
+miuix-icons-symbol = "0.9.5-rc05"
```

涉及文件：`manager/gradle/libs.versions.toml:20,22`。

验证：`cd manager && ./gradlew :app:compileDebugKotlin --console=plain` → `BUILD SUCCESSFUL in 2m1s`（41 tasks，3 executed；ai 模块随 app 依赖一起编译）。本次没有改业务代码，git diff 只有这两行版本号。

rc05 移除的旧 API（圆形加号图标、`GlassBottomSheet` 的模糊距离参数）在仓库中没有引用；未发现需要迁移的 rc05 破坏性变更。

## 审计口径

- 以 `manager/AGENTS.md` 的 miuix 规范为准，重点看“规范要求使用官方玻璃组件、实际却走了普通组件”的位置；纯 Material 3 分支不在本次范围。
- app 侧直接 `import top.yukonga.miuix.kmp.glass.*` 的文件约 28 个；AI 模块已有 `AiChatMiuix.kt`、`AiSettingsScreen.kt` 使用玻璃组件。
- blur 侧有 62 个文件引用 `top.yukonga.miuix.kmp.blur`，48 个文件使用 `layerBackdrop`；`app/.../ui/util/BlurExt.kt` 已实现 `BarBlurRadius` / `FloatingBarBlurRadius` / `GlassBarBlurRadius` 三档半径与 progressiveTextureBlur 降级链。

## 组件覆盖矩阵

| 组件族 | 官方能力 | 当前实现 | 评价 |
| --- | --- | --- | --- |
| 顶栏 | `GlassTopAppBar` / `GlassTopAppBarDefaults.buttonStroke()` | `GlassTopBars.kt:110` 调 `GlassTopAppBar`，`GlassTopBarIconSurface` 用 `glassPanel` + `puredThinGlass` 包住导航/动作槽；仅 `TopBarStyle.FLOATING_GLASS` + 模糊/渐进模糊/RuntimeShader 均满足时启用，其余走 `BlurredBar` 的多级模糊降级 | ✅ 已充分接入 |
| 底部导航 | `GlassNavigationBar` / `GlassNavigationItem` | `BottomBarMiuix.kt:130-146` 在“悬浮底栏 + 关闭底栏模糊”时使用；开启底栏模糊时走自研 `FloatingBottomBar`（渐进模糊/色差/重力高光） | ✅ 两条路线均合理 |
| FAB | `GlassFloatingActionButton` | `ui/component/miuix/GlassFab.kt:34` 封装为项目 `FloatingActionButton` | ✅ 已接入 |
| 搜索 | `GlassSearchOverlay` | `ui/component/miuix/SuperSearchBar.kt:87` | ✅ 已接入 |
| 页面卡片 | `edgeStroke` / `GlassCard` | `AppCard.kt` 默认 `glassRim=true`，`CardGlassRim.kt` 用官方 `edgeStroke(GlassEdgeStrokes.forTheme)`；没有整块 `glassPanel` | ✅ 符合官方语义，不是缺口 |
| 对话框 | `GlassDialog` / `GlassDialogSurface` / `GlassDialogButton` | 40+ 个 `OverlayDialog` 通过 `miuixGlassDialogSurface()`/`aiGlassDialogSurface()` 取玻璃表面；`ConfirmDialogMiuix`、AI 通用确认框及 11 个专用对话框组件按钮改用 `GlassDialogButtonOrFallback` | ✅ 表面与按钮已覆盖；官方 `GlassDialog` 的 `DialogMotion.Glass` 动效属 P2 可选 |
| 底部弹层 | `GlassBottomSheet` | `ai/.../AiChatMiuix.kt:906` 使用；app 侧没有其他底部弹层场景 | ✅ AI 已接入，无遗漏场景 |
| 选项卡 | `GlassTabRow` / `GlassSegmentedTabRow` | `ModuleRepoMiuix.kt:2071`、`BackupScreenMiuix.kt:212` 使用 `GlassTabRow`；设置页 3 处改用 `GlassSegmentedTabRowOrFallback`（`AppearanceOverlayScreenMiuix.kt:178-183`、`ColorPaletteScreenMiuix.kt:545-552`、`:1114-1126`）；rc05 无 `GlassScrollableTabRow`，项目无 `ScrollableTabRow` 场景 | ✅ 已覆盖 |
| 下拉选择 | `GlassDropdownPreference` | 16 个文件约 26 处通过 `GlassDropdownPreferenceOrFallback` 接入（14 个别名导入文件 + `SulogMiuix.kt` + `UniversalDialogMiuix.kt`）；无采样源/非玻璃档自动回退 `OverlayDropdownPreference` | ✅ 已覆盖 |
| 输入框 | `GlassTextField` | app 用 `GlassTextFieldOrFallback`（含 SELinux `borderColor` 校验色）；AI 用 `AiGlassTextFieldOrFallback`（String / TextFieldValue / TextFieldState 重载）；页面普通表单保留 `TextField` | ✅ 玻璃表面内已覆盖，普通页面按需保留 |
| 侧栏 | `GlassNavigationRail` | `NavigationRailMiuix.kt:113` 接 `GlassNavigationRailMiuix`；`MainActivity.kt:1257-1270` 用 `Box` overlay + 独立 `railBackdrop` + `glassRailPageInset` 按 `state.progress` 避让；非玻璃档保留 basic rail | ✅ 已覆盖 |
| 弹出菜单 | `GlassIconDropdownMenu` / `GlassTransformPopup` / `GlassSecondaryPopup` / `GlassPopup` | 新增 `GlassActionMenuOrFallback`，迁移 Reboot/AppProfile/Template/Module/Sulog/SuperUser/ModuleUploadList 等 8 处动作菜单；官方内部由 `GlassIconDropdownMenu` 使用 | ✅ 已覆盖；低层 `GlassPopup` 属官方内部实现 |
| 浮动工具条 | `GlassFloatingToolbar` | 未使用 | ➖ 没有明确业务场景，不算缺陷 |
| 玻璃图标按钮 | `GlassIconButton` | AI 模块直接使用；app 的顶栏图标由 `GlassTopBarIconSurface` 统一包玻璃底板（70+ 调用点），属等价覆盖 | ✅ 已有等价覆盖 |

## 重点缺口与改造建议

> 以下是**审计阶段（改造前）**的记录，用于说明为什么这样改；当前状态以文末「全量玻璃补齐状态（2026-12-06 最终）」为准。

### 1. 设置页分段选择：`TabRowWithContour` → `GlassSegmentedTabRow`

现状：

- `app/src/main/java/com/sukisu/ultra/ui/screen/appearanceoverlay/AppearanceOverlayScreenMiuix.kt:180-189`：颜色模式 3 段选择，位于 `AppCard` 内。
- `app/src/main/java/com/sukisu/ultra/ui/screen/colorpalette/ColorPaletteScreenMiuix.kt:546-562`：主题模式 3 段选择，位于 `AppCard` 内。
- `.../ColorPaletteScreenMiuix.kt:1124-1136`：另一处同类分段选择。

建议：新增项目内包装（例如 `GlassSegmentedTabRowOrFallback`）：当 `LocalTopBarStyle.current.isGlass && LocalGlassBackdrop != null` 时用官方 `GlassSegmentedTabRow(backdrop = LocalGlassBackdrop, ...)`，否则保留现有 `TabRowWithContour`。`GlassSegmentedTabRow` 要求非空 `Backdrop`，必须保留普通档回退。

收益：设置页的 3 处选择器会从“实色轨道 + 选中块”变成真正的玻璃轨道 + 滑动 indicator，和顶栏玻璃风格一致。风险低，属于优先项。

### 2. 下拉选择：`OverlayDropdownPreference` → `GlassDropdownPreference`

现状：

- 16 个文件使用 `OverlayDropdownPreference`，典型位置：`SettingsMiuix.kt:76,218,239`、`RootSecurityMiuix.kt:64,148`。
- 官方 `GlassDropdownPreference` 依赖 `Scaffold` 提供的 `MiuixPopupHost`；`AppScaffold.kt:37-99` 默认 `popupHost = { MiuixPopupHost() }`，但个别页面会传 `popupHost = {}` 关闭宿主（例如 `BackupScreenMiuix.kt:226`）。迁移前要先确认目标页面保留 popup host。
- `GlassDropdownPreference` 的 `backdrop` 必须排除 popup host 自身，通常传页面级 `LocalGlassBackdrop`；为 null 时官方组件自动用不透明 popup 填充。

建议：先做一个小型适配层 `GlassAwareDropdownPreference`，把项目现有的 `selectedIndex` / `items` 接口桥接到官方组件；优先迁移设置页中 2-3 个高频下拉，验证 popup 位置、阴影、返回键和外点关闭，再逐步铺开。不要一次性全量替换 16 个文件。

### 3. AI 弹窗输入框：`TextField` → `GlassTextField`

现状：

- `ai/src/main/java/com/sukisu/ultra/ai/AiChatMiuix.kt:1349`：消息编辑对话框内的多行 `TextField`。
- `.../AiChatMiuix.kt:2718`：风险确认短语输入框。
- 官方 `GlassTextField` 是 `TextField` 的玻璃配色封装（`GlassTextFieldDefaults.textFieldColors()`），但它使用 `TextFieldState` 而不是 `value/onValueChange`；直接替换需要把 `remember { mutableStateOf(...) }` 改为 `rememberTextFieldState` 并从 `state.text` 读取，属于小范围状态迁移，不是单纯换 import。

建议：先迁移消息编辑框，验证 IME、滚动、空状态占位和发送按钮的启用条件，再迁移风险确认短语框。两个框都在 `OverlayDialog(aiGlassDialogSurface())` 内，和玻璃表面配合收益明显。

### 4. 对话框：`OverlayDialog(surface=...)` → `GlassDialog` / `GlassDialogButton`

现状：

- `app/src/main/java/com/sukisu/ultra/ui/component/miuix/GlassDialog.kt:14-18` 的 `miuixGlassDialogSurface()` 只提供了官方 `glassDialogSurface`，没有使用官方 `GlassDialog` 的 `DialogMotion.Glass` 动画与 `GlassDialogButton`。
- 18 个文件通过该函数接入玻璃对话框表面；玻璃视觉已存在，但缺少官方弹层动效和按钮色调分层。

建议：先在一个设置对话框试点 `GlassDialog(backdrop = if (LocalTopBarStyle.current.isGlass) LocalGlassBackdrop else null, ...)`，确认和现有 `OverlayDialog` 的参数/关闭行为一致后再批量替换。若担心 18 个文件一次性风险过大，可以保留 `miuixGlassDialogSurface()` 作为兜底，仅替换高频对话框。

### 5. 平板侧栏：`NavigationRail` → `GlassNavigationRail`

现状：

- `NavigationRailMiuix.kt:14-63` 仍是 basic 侧栏，item 由 `BottomBarDestination.entries` 生成，`selected = mainState.selectedPage == index`，`onClick = mainState.animateToPage(index)`。
- `MainActivity.kt:1202-1236` 把侧栏和页面内容放在同一个 `Row` 里；侧栏不接收 `backdrop`。`MainActivity.kt:1147-1154` 其实已经创建了页面级 backdrop，但只供页面顶栏/浮层使用。
- 官方 `GlassNavigationRail` 是 overlay：必须放在页面之上、在录制 backdrop 的子树之外；展开时是起始边面板，收起时移动到顶部中央变成导航栏；页面需要根据 `GlassNavigationRailState.progress` 让开面板；收起胶囊盖住顶栏时还要隐藏顶栏标题。

建议：作为单独改造项，不要和本次升级一起做。先把 `SideRail` 从 `Row` 中拆成 `Box` overlay，接入 `rememberGlassNavigationRailState(initialExpanded=...)` 和 `LocalGlassBackdrop`，再用 `progress` 做页面偏移；保留现有 basic 侧栏作为非玻璃档/非宽屏回退。

## 不是问题的现状

- `GlassCard` 不用于普通页面主卡片：官方 KDoc 明确它只是在 `GlassDialog` / `GlassBottomSheet` 等玻璃表面内部提供半透明填充；在普通不透明页面上不会产生磨砂效果。`AppCard` 的 `edgeStroke` 方案是正确的。
- `GlassNavigationBar` 只在“悬浮底栏 + 关闭底栏模糊”时启用：开启底栏模糊时项目有意走自研 `FloatingBottomBar`，保留渐进模糊、色差和重力高光；这是两条并行路线，不是漏用官方组件。
- `GlassBottomSheet` 只在 AI 聊天使用：app 主模块没有其他 bottom sheet 场景；AI 聊天底部弹层已经使用官方组件。
- `GlassTopAppBar` 的启用条件包含 RuntimeShader 支持；设备不支持或用户关闭模糊/渐进模糊时，`BlurExt.kt` 有 `progressiveTextureBlur` → `textureBlur` → 实底的多级降级，不会出现“玻璃组件不可用导致白屏/透明”的问题。

## 建议优先级

| 优先级 | 内容 | 预估工作量 | 说明 |
| --- | --- | --- | --- |
| P0 | 3 处设置页分段选择换 `GlassSegmentedTabRow` | 0.5-1 小时 | 风险最低，视觉收益直接 |
| P0 | 2 处 AI 弹窗输入框换 `GlassTextField` | 1-2 小时 | 需要 `TextFieldState` 迁移，先做消息编辑框 |
| P1 | 2-3 个高频设置下拉换 `GlassDropdownPreference` | 2-4 小时 | 需验证 `MiuixPopupHost`、popup 位置与返回行为 |
| P1 | 1 个对话框试点 `GlassDialog` + `GlassDialogButton` | 1-2 小时 | 验证动效/关闭行为后再批量 |
| P2 | 平板侧栏 `GlassNavigationRail` | 1-2 天 | 需要调整 `MainActivity` overlay 布局与页面避让 |

## P0 实施状态（2026-12-06 补充）

- 设置页 3 处分段选择已接入项目包装 `GlassSegmentedTabRowOrFallback`：`manager/app/src/main/java/com/sukisu/ultra/ui/screen/appearanceoverlay/AppearanceOverlayScreenMiuix.kt:178-183`、`manager/app/src/main/java/com/sukisu/ultra/ui/screen/colorpalette/ColorPaletteScreenMiuix.kt:545-552` 与 `:1114-1126`。玻璃档只在 `LocalTopBarStyle.isGlass && LocalEnableBlur && isRenderEffectSupported() && isRuntimeShaderSupported()` 时启用；采样源使用 `LocalDynamicWallpaperFrameBackdrop` / `LocalAppBackgroundBackdrop`，两者都为 null 时回退实色轨道，避免未挂载纯色 layer 的透明伪影。
- AI 弹窗 2 处输入框已改用 `GlassTextField`：消息编辑（`AiChatMiuix.kt:1349-1360`）和风险确认短语（`AiChatMiuix.kt:2706-2731`）；后者的 32 字符上限用 `InputTransformation.maxLengthTrim(32)` 对齐原 `take(32)` 的截断语义。
- 验证：`./gradlew :app:compileDebugKotlin :ai:compileDebugKotlin --console=plain` → `BUILD SUCCESSFUL in 44s`；`./gradlew :app:testDebugUnitTest :ai:test --console=plain` → `BUILD SUCCESSFUL in 1m26s`。
- 团队审查：review-correctness / review-regression 初检均 PASS；review-regression 对“模糊关闭仍启用玻璃”的 P1 及最终版本复检 PASS；review-correctness 对 RuntimeShader 门槛与纯色 backdrop 兜底的两条 P1 复检 PASS，最终 P0/P1 均为 0。
- 未做：P1 下拉/对话框试点、P2 玻璃侧栏；AI 聊天原有两处 `BasicTextField` 仍未迁移；无安卓设备，未做双主题真机截图。

## 全量玻璃补齐状态（2026-12-06 最终）

### 结论

- 用户要求“全部补齐，不遗漏”，本轮已在 MiUIX 分支完成全量玻璃/模糊组件接入；Material 3 分支未改动。
- 30 个 rc05 `miuix-glass` 组件全部有归属：直接使用 16 个、间接使用 4 个、不适用/官方内部 10 个；P2 清零，无 P0/P1 缺口。
- 团队审查：review-completeness 最终 `VERDICT: COMPLETE`；review-ai-glass 复审 `VERDICT: PASS`（P0/P1 0）；review-app-glass 复审 `VERDICT: PASS`（P0/P1 0）。
- P2 收尾：GlassDialog 动效、GlassCard、下拉 containerColor、GlassTextField 作用域已全部完成，验证见下方「P2 收尾（2026-12-07）」。

### 公共包装（新增）

- `app/src/main/java/com/sukisu/ultra/ui/component/miuix/GlassEffectStatus.kt`：`rememberAppGlassBackdrop()` 优先取页面级 `LocalGlassBackdrop`，没有时才回退 `LocalDynamicWallpaperFrameBackdrop` → `LocalAppBackgroundBackdrop`；`isAppGlassEffectAvailable()` 同时检查 `TopBarStyle.isGlass`、模糊开关、RenderEffect/RuntimeShader 支持与采样源；`isAppGlassDialogActive()` 供对话框内控件判定，`miuixGlassDialogSurface()` 使用同一口径。
- `GlassTextFieldOrFallback.kt`（app）与 `ai/.../AiGlassTextFieldOrFallback.kt`：保留普通 `TextField` 全部参数，玻璃档使用官方 `GlassTextField`，标准档回退普通 `TextField`；app 版支持 `borderColor` 校验色（SELinux 输入框），AI 版支持 String / TextFieldValue / TextFieldState 三个重载，state 版含 `InputTransformation`、`TextFieldLineLimits`、`OutputTransformation`。
- `GlassDropdownPreferenceOrFallback.kt`：兼容 `OverlayDropdownPreference` 接口，玻璃档映射 `maxHeight` → `GlassPopupSizing(maxHeight)`，否则回退 basic 组件；迁移使用别名导入，避免改动 26 处调用点。
- `GlassActionMenuOrFallback.kt`：玻璃档使用官方 `GlassIconDropdownMenu`（内部含 `GlassTransformPopup` / `GlassSecondaryPopup`），标准档回退 `OverlayListPopup` + `ListPopupColumn`。
- `GlassDialogButtonOrFallback.kt`（app）与 `ai/.../AiGlassDialogButtonOrFallback.kt`：玻璃档使用官方 `GlassDialogButton`，标准档回退 `TextButton`，并按 Normal / Primary / Destructive 映射回退配色，避免危险按钮在非玻璃档丢红色语义。
- `GlassSegmentedTabRow.kt`：设置页分段选择包装，默认不传页面 backdrop（避免 `layerBackdrop` 子树内自采样），优先使用动态壁纸/应用背景采样源，均没有时回退 `TabRowWithContour`。

### 主要改造

- **选项卡**：设置页 3 处由 `TabRowWithContour` 改为 `GlassSegmentedTabRowOrFallback`；`ModuleRepoMiuix.kt:2071`、`BackupScreenMiuix.kt:212` 保持 `GlassTabRow`。
- **下拉选择**：16 个文件约 26 处接入 `GlassDropdownPreferenceOrFallback`；覆盖 Settings、RootSecurity、Backup、ColorPalette、Template、Install、KernelModuleInstaller、Sulog、UniversalDialog 等，全部保留非玻璃档回退。
- **输入框**：app 迁移 RootProfile SELinux、TemporaryRoot、KpmControl、ModuleContribution、ScaleDialog、SuperEditArrow、Module、ManageSources、ColorPalette、SuSFS、UniversalDialog、WebUI、AddAppPath、PriorityUidFilter、CustomText、DownloadDialog、AppearanceColorPicker、UmountManager、KernelModuleInstaller 编辑弹窗等玻璃表面输入框；AI 迁移 AiChat 消息编辑/风险确认、AiHomeCard、AiMessageQueue、AiProviderEditDialog、AiSettingsSections、AiPlusAddMcp 等，页面普通表单保留普通 `TextField`。
- **侧栏**：`NavigationRailMiuix.kt` 新增 `GlassNavigationRailMiuix`，`MainActivity.kt` 在 miuix 宽屏玻璃档改用 `Box` overlay + 独立 `railBackdrop`，用 `glassRailPageInset` 按 `state.progress` 做页面避让；非玻璃档/非宽屏保留原 basic `NavigationRail`。
- **动作菜单**：`GlassActionMenuOrFallback` 已用于 RebootListPopup、AppProfile、Template、ModuleMiuix 排序菜单、Sulog 过滤菜单、SuperUser 排序/显示菜单、ModuleUploadList More 菜单等 8 处；玻璃档省略部分前置图标/分隔线，功能与选中态保持一致。
- **对话框按钮**：`DialogMiuix.ConfirmDialogMiuix`、AI 通用确认框及 11 个专用对话框组件改用 `GlassDialogButtonOrFallback`；玻璃表面仍复用 `miuixGlassDialogSurface()` / `aiGlassDialogSurface()` 的官方 `glassDialogSurface`，并统一接入官方 `DialogMotion.Glass` 动效。
- **AI 采样源**：`AiGlassBackdrop.kt` 注册从 `SideEffect` 改为 `DisposableEffect(token, backdrop)` 内添加、`onDispose` 移除，避免页面重组时重复登记/抢占采样源。

### 验证

- 编译：`cd manager && ./gradlew :app:compileDebugKotlin :ai:compileDebugKotlin --console=plain` → `BUILD SUCCESSFUL in 48s`（41 actionable tasks）。
- 单测：`./gradlew :app:testDebugUnitTest :ai:test --console=plain` → `BUILD SUCCESSFUL in 1m 50s`（78 tasks，10 executed）。
- 团队审查：review-completeness `VERDICT: COMPLETE`；review-ai-glass 复审 `VERDICT: PASS`（P0/P1 0）；review-app-glass 复审 `VERDICT: PASS`（P0/P1 0；P1-1 经源码证据撤回，P1-2/P1-3/P1-4 修复后通过）。

### P2 收尾（2026-12-07）

- `GlassDialog`：新增 `miuixGlassDialogMotion()`（app）与 `aiGlassDialogMotion()`（AI），玻璃档返回 `DialogMotion.Glass`、非玻璃档返回 `DialogMotion.Default`；app 56 处、AI 22 处 `OverlayDialog(surface = ...GlassDialogSurface())` 已全部接入，官方动效落地。
- `GlassCard`：`AiPlusSheet.kt` 新增 `AiPlusCard` 包装，玻璃 BottomSheet 内 4 个卡片构建点（MCP 入口、MCP 添加卡、服务器卡、`AiPlusMiuixTile`）改用官方 `GlassCard`，普通档仍回退 `Card`。
- `GlassDropdownPreference`：`GlassDropdownPreferenceOrFallback.kt:57` 已通过 `GlassPopupDefaults.visuals(containerColor = dropdownColors.containerColor)` 映射容器色；官方 `GlassPopupVisuals` 不暴露 item 内容色，item 色仍由 `GlassPopupItem` 默认值控制，这是官方 API 限制。
- `GlassTextField`：app/AI wrapper 均新增 `glass: Boolean = false` 默认值，页面级输入框默认回退普通 `TextField`；app 29 处弹窗输入框显式 `glass = true`，AI 16 个直接调用点显式 `glass = true`，`McpAuthFieldsMiuix` 3 个认证字段在弹窗/Sheet 内透传 `glass = true`、详情页保持普通输入框。
- 复审 P1 修复：`AiGlassBackdrop.kt:39-44` 新增 `isAiGlassEffectAvailable()`（模糊总开关 + `isRenderEffectSupported()` + `isRuntimeShaderSupported()`）；`AiGlassDialog.kt:16`、`AiGlassTextFieldOrFallback.kt:25`、`AiSettingsScreen.kt:439-442`、`AiChatMiuix.kt:338` 统一使用该门控，API<33 或不支持 RuntimeShader 时不再登记玻璃采样源。
- 验证（P1 复审前）：`./gradlew :app:assembleDebug --console=plain` → `BUILD SUCCESSFUL in 4m 53s`；`./gradlew :ai:compileDebugKotlin --rerun-tasks --console=plain` → `BUILD SUCCESSFUL in 1m 31s`；`./gradlew :app:testDebugUnitTest :ai:test --console=plain` → `BUILD SUCCESSFUL in 2m 40s`（78 tasks，14 executed）。
- P1 复审修复后：`./gradlew :ai:compileDebugKotlin :app:compileDebugKotlin --console=plain` → `BUILD SUCCESSFUL in 1m 34s`（41 tasks，7 executed）；`./gradlew :app:testDebugUnitTest :ai:test --console=plain` → `BUILD SUCCESSFUL in 2m 10s`（78 tasks，15 executed）；p2-reviewer 复审 `VERDICT: PASS`（P0: 0 / P1: 0）。
- 遗留限制：当前 `adb devices` 为空，没有连接安卓设备，未做 miuix / Material 双主题真机截图；按 `manager/AGENTS.md` 第 6 节，真机视觉回归仍需补做。
- `GlassFloatingToolbar` / 低层 `GlassPopup` / `GlassSurface` / `GlassPress` 等为官方内部或无适用场景，不强行接入。


## 附：rc05 `miuix-glass` 组件清单（30 个）

`GlassBottomSheet`、`GlassBottomSheetSurface`、`GlassCard`、`GlassDialog`、`GlassDialogButton`、`GlassDialogSurface`、`GlassDropdownPopup`、`GlassDropdownPreference`、`GlassFloatingActionButton`、`GlassFloatingToolbar`、`GlassIconButton`、`GlassIconDropdownMenu`、`GlassMotion`、`GlassNavigationBar`、`GlassNavigationBarLayout`、`GlassNavigationIndicator`、`GlassNavigationRail`、`GlassPanel`、`GlassPopup`、`GlassPopupBackProgress`、`GlassPopupColumn`、`GlassPopupSurface`、`GlassPress`、`GlassSearchOverlay`、`GlassSecondaryPopup`、`GlassSurface`、`GlassTabRow`、`GlassTextField`、`GlassTopAppBar`、`GlassTransformPopup`。

## 验证与限制

- 全量玻璃补齐后的最终编译、单测与团队审查结果见上方「全量玻璃补齐状态（2026-12-06 最终）」；本轮没有安卓设备，未做双主题真机回归。按 `manager/AGENTS.md` 第 6 节，真正改 UI 后应在真机分别切 miuix / Material 各跑一遍并留截图。
- 报告的组件计数是源码 import 级别，不包含通过封装间接使用的情况（例如 `GlassTopBars` 封装了 `GlassTopAppBar`）。
- 当前工作树还有既有的未跟踪文档/工具文件（`manager/docs/reports/2026-12-04-rikkahub-ref-path-memory-handoff.md`、`manager/docs/superpowers/`、`manager/tools/`），不是本次升级产生的。
