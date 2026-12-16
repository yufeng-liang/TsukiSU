# 分卷5 双主题 UI/UX 与规范合规审查

> 审查日期：2026-12-16
> 审查方式：只读静态审查（未编译、未装机、未运行）。结论标注「已确认」（代码路径已逐行核对）或「未验证」（依赖真机/运行环境，静态无法证实）。
> 审查对象：`H:\sukisu\SukiSU-Ultra\manager\app\src\main\java\com\sukisu\ultra\ai\` 下 AI 助手界面分区（聊天页、首页卡与入口、输入/附件/弹层、消息渲染、设置页、酷安本地 UI、通用组件），以及 `res/values/strings_ai.xml`、`res/values-zh-rCN/strings_ai.xml`。
> 对照规范：`manager/AGENTS.md`（第 0、2、3、4、6 节）、`docs/miuix/README.md`、`docs/miuix/ui-guidelines.md`、miuix 官方示例 `test-artifacts/tmp/miuix-main/example/`。
> 说明：任务说明里的 `app/src/main/java/com/sukisu/ultra/ai/` 路径与实际一致；`AiChatScreen.kt` 等分发壳在 `ai/` 根目录，数据层/host 逻辑归其它分卷复核。

## 审查范围

### 1. 聊天页
- `AiChatScreen.kt`（主题分发壳）、`AiChatMaterial.kt`、`AiChatMiuix.kt`、`AiChatTimeline.kt`、`AiChatScrollAnchor.kt`、`AiChatActivity.kt`。

### 2. 首页卡与入口
- `AiHomeCardMaterial.kt`、`AiHomeCardMiuix.kt`（同时承载设置页编辑器 `AiConfigEditorMaterial/Miuix`）。

### 3. 输入 / 附件 / 弹层
- `AiComposerQuickBarMaterial.kt`、`AiComposerQuickBarMiuix.kt`、`AiAttachmentRowsMaterial.kt`、`AiAttachmentRowsMiuix.kt`、`AiPlusSheet.kt`、`AiPlusAddMcpMaterial.kt`、`AiPlusAddMcpMiuix.kt`、`AiGlass*.kt`、`AiDialogBackHandler.kt`、`AiFullscreenPagerDialog.kt`、`AiImagePreview.kt`、`AiQuestionPanelMaterial.kt`、`AiQuestionPanelMiuix.kt`。

### 4. 消息渲染
- `AiMarkdownMaterial.kt`、`AiMarkdownMiuix.kt`、`AiTurnBlockMaterial.kt`、`AiTurnBlockMiuix.kt`、`AiLoadingIndicator.kt`、`AiStreamingText.kt`、`AiModuleFlashCardMaterial.kt`、`AiModuleFlashCardMiuix.kt`、`AiModuleFlashDialogMaterial.kt`、`AiModuleFlashDialogMiuix.kt`、`AiShareDialog.kt`、`AiShareImage.kt`。

### 5. 设置页
- `AiSettingsScreen.kt`、`AiSettingsSectionsMiuix.kt`、`AiSettingsFocus.kt`、`AiSearchSettingsSection.kt`、`AiToolsSettingsSection.kt`、`AiProviderEditDialog.kt`、`AiProviderEditDialogMiuix.kt`、`AiMcpServerDetail.kt`（UI 部分）、`AiMcpSettings.kt`（UI 部分）。

### 6. 酷安本地 UI 与通用组件
- `local/ui/CoolapkAuthCard.kt`、`CoolapkAuthCardMiuix.kt`、`CoolapkCaptchaDialog.kt`、`CoolapkReadyAction.kt`、`CoolapkReasonText.kt`、`CoolapkThemeTokens.kt`；
- `AiUiKit.kt`、`AiUiCommon.kt`、`AiTopBarMode.kt`、`AiCardGlassRim.kt`、`AiHaptics.kt`、`AiKeepScreenOn.kt`、`AiFocusGesture.kt`、`AiQuickControls.kt`、`AiDisclaimer.kt`、`AiSuggestions.kt` 等。

### 扫描方法（举一反三）
- 全目录 Grep 交叉导入：`*Miuix*.kt` 内是否引 `androidx.compose.material3`；`*Material*.kt` 内是否引 `top.yukonga.miuix`。
- 全目录 Grep：`Color(0x`、`collectAsState(`、`collectAsStateWithLifecycle`、`RoundedCornerShape`、`squircle*`、`spacedBy`、`contentPadding`、`userScrollEnabled`、`imePadding`、`navigationBarsPadding`、`Icons.`。
- 成对函数清单比对：逐文件抽取 `fun xxx` 签名，按角色（卡片/弹层/分组行/编辑器）映射 Material ↔ Miuix。
- 字符串脚本比对：解析两份 `strings_ai.xml` 与 `strings_ai_api.xml`，按 key 集合差集、占位符（`%s/%d`）一致性核对。

## 总体结论

双主题主体实现是成对的：聊天、欢迎、能力卡、思考卡、消息气泡、附件行、快捷条、提问面板、MCP 新增/编辑、搜索分组、刷入卡片、供应商弹窗、分享弹窗均有一一对应的 Material / Miuix 实现，交互角色（拒绝/允许/始终允许/授权、选项 chips/自定义回答、复制/分享/重试/重生成、待发图/文件）两侧齐备；字符串资源 828 键中英完全对齐，无缺键/多键/占位符不一致；状态订阅统一走 `collectAsStateWithLifecycle`，未发现裸 `collectAsState`；硬编码颜色只集中在语义色表文件，未在界面散落；生命周期与 IME/inset 处理两侧基本一致。

未发现 P0（崩溃/明显不可用）或已确认的 P1（功能缺失/硬性规范违背）。主要问题集中在规范一致性层面：一是 Miuix 分支普遍沿用 Material Icons，与 AGENTS.md 铁律 1「Miuix 分支用 MiuixIcons.Symbol」不一致；二是聊天空欢迎页滚动开关、MCP 传输方式选择行、圆角形状体系三处双主题不对称；三是若干 P3 级打磨项（硬编码占位文案、死导入/死参数、离屏动画、无障碍描述、长列表回收粒度）。图标集问题需先与项目既有约定（app 既有 miuix 页面也用 Material Icons）定调，再决定是否批量替换。

本次为静态审查，未在真机上验证图标观感、滚动/键盘/折叠屏/大字体表现；标注「未验证」的项需运行期复核。

## 发现清单（按严重度降序）

### P2-1 图标集双主题混用：Miuix 分支普遍使用 Material Icons，未按铁律使用 MiuixIcons.Symbol（已确认）

- **严重度**：P2
- **标题**：多个 `*Miuix*.kt` 在 Miuix 主题里渲染 `androidx.compose.material.icons` 图标，与 AGENTS.md 铁律 1/4 冲突
- **file:line**（命中清单，按文件聚合）：
  - `ai/AiChatMiuix.kt`：导入 `:91-102`（OpenInNew/Send/Close/DeleteOutline/Edit/History/KeyboardArrowDown/KeyboardArrowUp/Refresh/Stop/Terminal/Tune）；使用点如 `:706`、`:713`、`:761`、`:772`（顶栏会话/设置按钮）、`:1159`/`:1171`（消息编辑/删除）、`:2636`（关闭）、`:2807`（停止）、`:2825`（发送）等共 24 处。
  - `ai/AiComposerQuickBarMiuix.kt`：`:17-20` 导入；`:103`、`:117`、`:131`、`:181` 使用（下拉箭头/强度/语言/勾选）。
  - `ai/AiHomeCardMiuix.kt`：`:27-35` 导入（Chat/CheckCircle/ChevronRight/DeleteOutline/ExpandMore/ErrorOutline/Visibility/VisibilityOff）。
  - `ai/AiModuleFlashCardMiuix.kt`：`:25-27` 导入；`:274`、`:426`、`:433` 使用（Close/ErrorOutline）。
  - `ai/AiModuleFlashDialogMiuix.kt`：`:5-6` 导入；`:118`、`:288` 使用。
  - `ai/AiProviderEditDialogMiuix.kt`：`:12-13` 导入；`:135`、`:137` 使用（Visibility/VisibilityOff）。
  - `ai/AiQuestionPanelMiuix.kt`：`:25-26` 导入；`:77`、`:96` 使用（HelpOutline/Close）。
  - `ai/AiSettingsSectionsMiuix.kt`：`:24-30` 导入；`:328`（DragHandle）、`:475`（Search）、`:714`（ChevronRight）、`:775`（Visibility/VisibilityOff）使用。
  - `ai/AiTurnBlockMiuix.kt`：`:33-37` 导入；`:202`（Refresh）、`:670`（Terminal）、`:712`（KeyboardArrowDown）等使用。
  - `ai/local/ui/CoolapkAuthCardMiuix.kt`：`:61` 导入；`:741` 使用（Check）。
  - `ai/AiMcpServerDetail.kt`（内部 Miuix 分支）：`:1374` 在 `MiuixIcon` 内使用 `Icons.Rounded.DeleteOutline`。
- **问题**：AGENTS.md 铁律 1 要求「Miuix 分支图标用 MiuixIcons.Glass.*」，铁律 4 要求「M3 分支用 Material Icons，不要塞 MiuixIcons」。当前 Miuix 侧大量直接用 `Icons.Rounded.* / Icons.AutoMirrored.*`，而同一文件内又有部分按钮用 `MiuixIcons.Symbol.*`（如 `AiModuleFlashCardMiuix.kt:131/235/242/297/317/403/410/417`、`AiSettingsSectionsMiuix.kt:670` 附近），两套图标在同一主题内混用。
- **证据 / 调用链**：以 `AiHomeCardMiuix.kt:143-148` 为例，Miuix 入口卡右侧箭头 `Icon(imageVector = Icons.Rounded.ChevronRight, …)`；同项目 `AiModuleFlashCardMiuix.kt:131` 对应语义的前向按钮用 `rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward)`。两侧描边粗细、内边距、原生观感不一致。
- **影响**：Miuix 主题下图标描边/尺寸与系统原生 miuix 图标不统一，跨主题切换时视觉割裂；与书面铁律不一致。
- **修复建议（双主题）**：
  - Miuix 侧：把上述 `Icons.Rounded.* / Icons.AutoMirrored.*` 逐个换成 `MiuixIcons.Symbol.*`（`rememberSymbolPainter`），缺图标的语义再回落到项目既有资源；M3 侧保持 Material Icons 不动。
  - 先定调：app 既有 miuix 页面（如 `BottomBarMiuix.kt`）同样使用 Material Icons，说明项目既有约定与铁律文本存在分歧；建议在评审里确认是「补齐 MiuixIcons」还是「放宽铁律文本」，再按结论批量替换，避免返工。
- **同类排查结果**：已扫全部 `*Miuix*.kt`；反向扫描 `*Material*.kt` 未发现 miuix 基础组件引用（仅 `AiChatMaterial.kt` 引用 miuix 模糊引擎，见 P3-6）。
- **验证状态**：混用事实已确认；替换后观感需真机复核。

### P2-2 聊天空欢迎页滚动开关双主题不对称：Miuix 侧未限制空态滚动（已确认）

- **严重度**：P2
- **标题**：Material 欢迎空态禁用列表滚动，Miuix 侧 `LazyColumn` 未补 `userScrollEnabled`
- **file:line**：
  - `ai/AiChatMaterial.kt:394`：`userScrollEnabled = state.messages.isNotEmpty(),`
  - `ai/AiChatMiuix.kt:445-468`：`LazyColumn(state = listState, modifier = …)`，无 `userScrollEnabled` 限制。
- **问题**：Material 侧在没有消息时（欢迎页）把列表滚动禁用，避免空列表被拉出回弹；Miuix 侧同等条件下仍可拖拽空列表 overscroll，两侧行为不一致。
- **影响**：空欢迎页 Miuix 主题可拉出空白回弹/惯性滚动，Material 主题不可；交互手感不对称。
- **修复建议（双主题）**：
  - Miuix 侧 `LazyColumn` 补 `userScrollEnabled = state.messages.isNotEmpty()`，与 Material 对齐；若欢迎页内容需要自身滚动（长欢迎卡），则两侧都改为保留滚动并把禁用范围收敛到「内容未超出视口」。
- **同类排查结果**：已核对两个聊天页 `LazyColumn` 全部参数；其余滚动约束（`overScrollVertical`、`scrollEndHaptic`、`clearFocusOnPress`）两侧一致。
- **验证状态**：代码差异已确认；实际回弹手感需真机复核。

### P2-3 MCP 新增表单「传输方式」选择行双主题不对称（已确认，行为中性）

- **严重度**：P2
- **标题**：Material 侧有传输方式分段选择器（单选项死控件），Miuix 侧整行缺失
- **file:line**：
  - `ai/AiToolsSettingsSection.kt:474`（`var transport`）、`:508-529`（`ai_mcp_transport` 标签 + `SingleChoiceSegmentedButtonRow`，`transportOptions = listOf("STREAMABLE_HTTP" to "Streamable HTTP")`）、`:566`（保存时 `transport = transport`）。
  - `ai/AiSettingsSectionsMiuix.kt:1081-1098`（`McpServerAddDialogMiuix` 名称/地址字段，无传输方式行）。
- **问题**：M3 表单里有一行传输方式选择 UI，但当前只提供 `Streamable HTTP` 一个可选项（SSE 客户端未实现，注释见 `:511`）；Miuix 表单直接没有这一行。两侧 UI 不对齐。
- **影响**：行为中性——`AiMcpServer` 模型默认值就是 `STREAMABLE_HTTP`（`AiMcpSettings.kt:40`），Miuix 省略选择器不改变落库结果；但双主题表单字段不一致，后续若放开 SSE 选择，Miuix 侧会缺入口。
- **修复建议（双主题）**：
  - 二选一：① 两侧都删掉这个单选项死选择器，等真正支持第二种传输时再加；② 两侧都补同构的传输方式选择行（Miuix 用 `SingleChoiceSegmentedButtonRow` 或 chip 组），与 M3 字段一一对应。
- **同类排查结果**：MCP 表单其余字段（启用开关、名称、地址、认证方式/密钥/额外头、取消/保存按钮、校验禁用态）两侧已核对一致；`ai_mcp_transport`、`ai_mcp_custom_hint` 资源键在 XML 中存在。
- **验证状态**：差异已确认；不影响当前落库行为。

### P2-4 Miuix 分支圆角形状混用 RoundedCornerShape，可点击卡片/气泡未走 squircle 修饰符（已确认）

- **严重度**：P2
- **标题**：多处 Miuix 卡片/气泡/标签用 `RoundedCornerShape` + `clip`，未按 miuix 规范使用 squircle 修饰符
- **file:line**（RoundedCornerShape 出现次数，按文件）：
  - `ai/AiChatMiuix.kt`：16 处，如 `:1135`、`:1340`、`:1455`、`:1777`（`cardShape`）、`:1922`、`:2172`、`:2314`、`:2670`（`inputShape`）、`:2711`、`:2728`、`:2864`、`:2891`、`:2896`。
  - `ai/AiTurnBlockMiuix.kt`：5 处；`ai/AiSettingsSectionsMiuix.kt`：5 处；`ai/AiHomeCardMiuix.kt`：9 处；`ai/AiAttachmentRowsMiuix.kt`：4 处；`ai/AiPlusAddMcpMiuix.kt`：1 处；`ai/AiMarkdownMiuix.kt`：6 处；`ai/local/ui/CoolapkAuthCardMiuix.kt`：5 处。
  - 对照（已用 squircle 的同模块文件）：`ai/AiModuleFlashCardMiuix.kt`：6 处 `squircleBackground/squircleBorder`；`ai/AiModuleFlashDialogMiuix.kt`：5 处。
- **问题**：miuix 手册规则 1 要求卡片/按钮/标签使用官方 `squircleClip / squircleBackground / squircleBorder`，禁止自定义 shape 套可点击组件。当前 Miuix 分支在思考卡、消息气泡、输入框、按钮、chip 等可点击/容器表面上仍用 `RoundedCornerShape(dp)` + `clip`，圆角曲线与官方 squircle 不一致；同模块刷入卡片已改用 squircle，说明体系尚未统一。
- **影响**：Miuix 主题圆角/描边观感与原生 miuix 组件不统一；部分自绘圆角在深色/玻璃档下描边高光与官方 `GlassEdgeStrokes` 不匹配。
- **修复建议（双主题）**：
  - Miuix 侧：可点击表面（卡片、按钮、chip、输入框、气泡）逐个替换为 `squircleBackground/squircleBorder/squircleClip`；图片缩略图内部裁切、纯装饰容器可保留 `RoundedCornerShape`。
  - M3 侧：保持 `RoundedCornerShape` / Material `Shape` 不动。
- **同类排查结果**：已统计全部 `*Miuix*.kt` 的 `RoundedCornerShape` 与 `squircle*` 命中数；`AiQuestionPanelMiuix.kt` 选项 chip 已用 `squircleBackground/squircleBorder`（`:119-135`），可作为模板。
- **验证状态**：形状使用事实已确认；视觉一致性需真机对比 miuix 官方示例复核。

### P3-1 硬编码可见文案 / 占位符未走资源（已确认）

- **严重度**：P3
- **标题**：示例 URL、英文传输名、中文兜底名直接写在 UI 代码里
- **file:line**：
  - `ai/AiPlusAddMcpMaterial.kt:208`：`placeholder = { Text("https://example.com/mcp") }`。
  - `ai/AiToolsSettingsSection.kt:534`：同一占位 URL；`:512`：`"Streamable HTTP"` 英文标签硬编码在 `transportOptions`。
  - `ai/AiSettings.kt:820`、`:843`：`hostOf(config.endpoint).ifBlank { "默认" }`，供应商名兜底为中文「默认」。
  - `ai/AiQuickControls.kt:55-56`：模型分组名 `("标准" to "QwenWork 标准")`、`("高级" to "QwenWork 高级")`，结果串含中文，直接作为展示标签。
- **问题**：AGENTS.md 第 3 节要求界面可见文案走 strings 资源。示例 URL 作为技术占位可酌情豁免，但「Streamable HTTP」产品名、「默认」兜底名、模型分组展示串属于可见文案，英文环境下会显示中文/未本地化文本。
- **影响**：非中文语言下展示不一致；占位 URL 对无障碍/国际化不友好。
- **修复建议（双主题）**：新增 `ai_mcp_url_placeholder`、`ai_mcp_transport_streamable_http`、`ai_provider_default`、模型分组名等资源键；两侧表单统一 `stringResource` 引用；`AiQuickControls` 的分组映射结果串应在显示层按语言取资源。
- **同类排查结果**：已扫两份 `strings_ai.xml`，上述文案无对应键；其余 UI 文案（标题/按钮/状态/错误/空态）均已走 `stringResource`。模型提示词、工具描述、日志/异常文本属模型侧或非 UI 展示，按规则豁免。
- **验证状态**：硬编码位置已确认。

### P3-2 死导入 / 死参数（已确认）

- **严重度**：P3
- **标题**：未使用的导入与未消费的函数参数
- **file:line**：
  - `ai/AiQuestionPanelMiuix.kt:45`：`import top.yukonga.miuix.kmp.basic.TextField`，文件内实际使用 `BasicTextField`（`:175`），该导入未使用。
  - `ai/AiChatMaterial.kt:2188-2189`：`AiWelcomeMaterial(suggestions: List<String>, …)` 形参 `suggestions` 在函数体（`:2196-2249`）内未被读取；调用方 `AiChatMaterial.kt:411-412` 仍传入 `state.suggestions`。
- **问题**：死导入增加编译噪音；死参数容易让后续维护者误以为欢迎页消费了模型建议列表（实际建议由能力卡承载）。
- **修复建议（双主题）**：删除未使用导入；`AiWelcomeMaterial` 移除 `suggestions` 形参并清理调用点（Miuix 侧 `AiWelcomeMiuix` 签名本就无此参数，已对齐）。
- **同类排查结果**：已核对该文件其余导入与参数；未发现其它死代码块。

### P3-3 长 turn 整条打包进单个 LazyColumn item，回收/重组粒度偏粗（已确认结构）

- **严重度**：P3
- **标题**：思考卡 + 多步工具链 + 正文 + 刷入卡同属一个列表 item，长消息滚动回收粒度粗
- **file:line**：
  - `ai/AiChatMiuix.kt:505-525`：`itemsIndexed(timeline, …)` 内整条 `AiTurnBlockMiuix(turn, …)`。
  - `ai/AiChatMaterial.kt:495-520`：同构的 `AiTurnBlockMaterial(turn, …)`。
- **问题**：规则 9 建议长列表按可回收粒度拆 item；当前一个 turn 内部含推理卡、工具链步骤、正文、刷入卡、图片行等多个子块，整条作为一个 item。长回复滚出视口时整组不回收，流式期间整组随消息重组。
- **影响**：长会话滚动内存占用偏高，单条长消息重组面偏大；当前体量下不是性能瓶颈，属预防性打磨。
- **修复建议（双主题）**：后续可按 reasoning / 工具步骤 / 正文 / 刷入卡 / 图片行拆为独立 item 与 `contentType`；两侧同步拆分。
- **同类排查结果**：item 已设置 `key` 与 `contentType`（`"turn"/"single"`）；欢迎卡、设置卡、底部占位均为独立 item。

### P3-4 加载指示器滚出视口后仍在无限播放动画（已确认）

- **严重度**：P3
- **标题**：`AiLoadingIndicator` 内 `LaunchedEffect` 无限循环动画，未按可见性暂停
- **file:line**：`ai/AiLoadingIndicator.kt:88-114`（`spring` morph 循环 + 全局旋转 `infiniteRepeatable`）。
- **问题**：规则 10 要求不可见时停止动画。指示器所在 item 滚出 LazyColumn 视口后，协程循环仍在跑（morph 动画与旋转不会被 Compose 自动暂停）。
- **影响**：后台/长列表下额外的 CPU/GPU 占用；当前指示器仅在生成中短暂出现，影响有限。
- **修复建议（双主题）**：基于视口可见性（`LazyListState` 可见 item 集合）或 `LaunchedEffect(visible)` 暂停/恢复动画循环；双主题共用这一份引擎即可。
- **同类排查结果**：已核对 AI 目录其余动画（reveal/expand/淡入）均为一次性进入动画，无离屏常驻循环。

### P3-5 无障碍：部分图片/功能图标 contentDescription 缺失（已确认）

- **严重度**：P3
- **标题**：图片与若干图标 `contentDescription = null`，未区分装饰性与功能性
- **file:line**：
  - `ai/AiImagePreview.kt:46`（缩略图 AsyncImage）、`:79`（全屏预览）、`:131`（待发预览）：`contentDescription = null`。
  - `ai/AiAttachmentRowsMiuix.kt:147`：文件图标 `contentDescription = file.name`（用文件名作描述，未走资源）。
  - `ai/AiChatMiuix.kt:2145`：欢迎页刷新按钮图标 `contentDescription = null`（对应文案资源 `ai_suggestions_refresh` 已存在）。
- **问题**：装饰性元素标 null 合理；但可点击/可预览的图片、功能图标应提供可读描述，读屏用户无法获知用途。
- **影响**：屏幕阅读器可用性不足。
- **修复建议（双主题）**：装饰性图标明确 `null`；可预览图片给 `ai_image_preview` 类描述，刷新/删除/发送/关闭按钮补对应 `stringResource` 描述；文件图标描述用资源串拼接文件名。
- **同类排查结果**：附件行移除/预览按钮、对话框关闭/确认按钮、顶栏返回/会话/设置按钮两侧已核对，多数已带 `contentDescription`。

### P3-6 Material 聊天页直接依赖 miuix 模糊引擎（跨主题边界观察项）

- **严重度**：P3
- **标题**：M3 分支引用 `top.yukonga.miuix.kmp.blur` 包做顶栏背景采样
- **file:line**：`ai/AiChatMaterial.kt:168-173`（模糊引擎导入）、`:318`（`rememberLayerBackdrop`）、`:348`（`layerBackdrop`）、`:526`（`progressiveTextureBlur`）、`:700`（`drawBackdrop`）。
- **问题**：AGENTS.md 铁律 2 要求 material 分支不出现 miuix 组件；这里引用的是模糊引擎修饰符/采样器（非 UI 组件），用于双主题共用的玻璃顶栏采样。若严格执行主题隔离，应把模糊采样抽象到共享工具层，M3 主题不直接反向依赖 miuix 包。
- **影响**：耦合边界偏软；当前功能正常，风险低。
- **修复建议（双主题）**：中期把 `layerBackdrop / progressiveTextureBlur / drawBackdrop` 等封装到 `ai` 内部共享 util，主题分支只调共享入口；短期可保留并在注释标明「引擎复用、非组件混用」。
- **同类排查结果**：反向扫描 `*Material*.kt`，除该模糊引擎外未发现 miuix 基础组件（Card/TopAppBar/TextButton/Icon 等）引用。

### P3-7 设置页 Miuix 分支使用 Column + verticalScroll，未用 LazyColumn（规范对齐观察项）

- **严重度**：P3
- **标题**：设置分组列表未按 miuix 手册使用 Scaffold + TopAppBar + LazyColumn
- **file:line**：
  - `ai/AiSettingsScreen.kt:552-563`（Miuix 分支 `Column` + `verticalScroll(pageScroll)`）；`:381-388`（M3 分支同构 `Column + verticalScroll`）。
- **问题**：miuix 手册规则 3 建议页面用 `Scaffold + TopAppBar + LazyColumn`；当前设置页分组数量固定、内容不长，两侧都用 `Column + verticalScroll`。与 app 既有设置页实现一致，属低优先对齐项。
- **影响**：分组条目增多后回收粒度不如 LazyColumn；当前无实际问题。
- **修复建议（双主题）**：若后续设置项继续增长，两侧统一迁移到 LazyColumn + 分组 item；短期维持现状即可。
- **同类排查结果**：设置页嵌套滚动已接 `nestedScroll(scroll.nestedScrollConnection)`（`:557`），顶栏折叠联动正常；聊天长列表两侧均为 LazyColumn。

## 已核对无问题项

- **双主题成对关系**：快捷条（模型/思考/搜索三弹窗）、附件行（待发图/文件/已发图）、提问面板、MCP 新增表单、搜索分组、MCP 分组、思考卡、能力卡、欢迎卡、设置卡、消息气泡、TurnBlock、刷入卡、刷入弹窗、供应商编辑弹窗、分享弹窗、审批弹窗、顶栏（返回/会话/设置）两侧均有对应实现，函数角色一一映射；未发现「一边有、一边漏」的功能入口。
- **字符串资源**：`strings_ai.xml` 828 键 ↔ `values-zh-rCN` 828 键，脚本比对无缺键/多键；占位符 `%s/%d` 两侧一致；`strings_ai_api.xml` 键集合同样对齐。
- **数据流与订阅**：状态订阅统一 `collectAsStateWithLifecycle`（`AiChatScreen.kt`、`AiHomeCardMaterial.kt`、`AiHomeCardMiuix.kt`、`AiSettingsScreen.kt` 各 2 处）；未发现裸 `collectAsState`；滚动锚点与流式显示状态机（`AiChatScrollAnchor.kt`、`AiStreamingText.kt`）双主题共用一份。
- **颜色规范**：界面代码未散落 `Color(0xFF…)`；硬编码色值仅集中在 `AiUiKit.kt`、`api/UiSemanticColors.kt`、`local/ui/CoolapkThemeTokens.kt` 语义色表层。
- **交互齐备性**：审批流（拒绝/允许/始终允许/临时 root 授权）、提问（选项 chips/自定义回答/关闭）、附件（待发预览/移除/已发图预览）、消息操作（复制/分享/重试/重生成/编辑重发/删除）、刷入卡（打开/重启/卸载/询问/取消/清理态）两侧均有对应入口与禁用态。
- **生命周期**：`AiKeepScreenOn`、`AiPageBackdropRegistration`、分享图 Bitmap 回收均用 `DisposableEffect` 正确清理；`AiDialogBackHandler` 对预览浮层/弹层返回链路做了旁路接管。
- **IME / inset**：双主题输入区均挂 `imePadding` 与 `navigationBarsPadding`；顶栏按 `safeDrawing` / `statusBarsPadding` 处理。
- **组件选型**：M3 分支未引 miuix 基础组件；Miuix 分支未引 `androidx.compose.material3` 组件（脚本扫描零命中）。
- **对话框/弹层**：Miuix 侧普通弹窗优先 `OverlayDialog + aiGlassDialogSurface/aiGlassDialogMotion`，无采样源时回退普通 `TextButton`/`TextField`；玻璃输入框走 `AiGlassTextFieldOrFallback` 回退链，选型符合手册。
- **快捷键/触感**：`rememberAiHaptics` 统一 tap/select/longPress 语义；滑杆跨档 `performSliderTick` 两侧共用。

## 未覆盖 / 残留风险

- **未逐行通读**：`AiShareImage.kt`（分享图 Canvas 绘制与排版）、`AiMarkdownMaterial/Miuix.kt` 内部渲染细节、`AiModuleFlashDialogMaterial/Miuix.kt` 内部、`CoolapkReadyAction.kt`、`CoolapkReasonText.kt`、`AiMcpServerDetail.kt` M3 页面内部交互、`AiPlusSheet.kt` 分页转场内部、`AiSearchSettings.kt`/`AiSettings.kt` 数据层逻辑；这些分区的深层缺陷可能漏报。
- **未编译/未装机**：本卷为静态审查，图标观感、圆角形状、滚动回弹、键盘遮挡、横屏/折叠屏/大字体/深色与玻璃档表现均未真机验证；P2/P3 项的实际影响需运行期复核。
- **资源映射完整性**：能力登记表 `promptLabel`、`AiFeatureCatalog` 标题等英文常量经 `host/AiFeatureTitles.kt` 映射到资源串；映射覆盖是否完整由 host 侧分卷复核。
- **本地 UI 数据层**：酷安设备码手动保存、凭据/Blob 提取的双主题数据层差异未做比对（归逻辑/安全分卷）；本卷只核对了 UI 入口与字段成对性。
- **设置页分组行**：M3 与 Miuix 编辑器的能力开关/分组标题已按资源键抽样核对一致；逐条行级语义（开关默认态、禁用条件、风险确认文案）的最终一致性建议结合设置分卷与真机走查。
