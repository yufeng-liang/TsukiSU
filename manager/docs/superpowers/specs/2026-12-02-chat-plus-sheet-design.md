# AI 助手聊天页「加号」弹层设计（2026-12-02）

## 1. 目标与范围

- 目标：在 `manager` 的 AI 助手聊天页，把底部输入框左侧的「+」改成入口；点击先弹出 modal sheet，sheet 第一行放图片、文件两个大方块，第二行放 MCP。
- 参考实现：本地 clone `manager/ref/rikkahub` 的 `加号 → FilesPicker ModalBottomSheet → AttachmentGrid → MCP 子页` 结构。
- 范围只覆盖 manager AI 助手聊天页；设置页 MCP 管理保持现状。
- 当前工作区有既有未提交改动；本设计只新增/修改本功能相关文件，不处理别人的改动。

## 2. 已确认共识

### 第一轮

1. Material 和 Miuix 两套主题都改，行为一致。
2. Material 用 Material3 `ModalBottomSheet`；Miuix 用 `GlassBottomSheet`（用户 m00257 更正，覆盖早先「两套都用 Material sheet」的选择）。
3. 第一行严格只放「图片」「文件」两个方块大图标。
4. 图片走系统选图，选中后作为图片附件显示，并关闭 sheet。
5. 补齐文件附件链路：选文件 → 输入框上方 chip → 随消息一起发送。
6. MCP 是 sheet 内子页，列出服务并可勾选，带返回和已启用数量角标。
7. MCP 选择是「当前会话级」，类似 rikkahub。
8. 图片/文件选择成功就关闭 sheet。
9. 追求 rikkahub 同款图标风格，但不新增图标依赖。

### 第二轮

1. 会话 MCP 选择存进 `AiSession`。
2. 新会话默认全选当前全局 enabled 的 MCP 服务。
3. 全局 enabled 是硬上限；会话选择只能是它的子集。
4. 执行层按会话过滤 `mcp_list` / `mcp_call`；`mcp_servers` 仍保持全局清单语义。
5. MCP 勾选即存；点完成/关闭关 sheet；返回箭头只回 sheet 首页。
6. 文件支持任意文件 base64 附件。
7. 最多 5 个文件，每个文件 2 MB。
8. 新增 `PendingFilesRow`，与图片 chip 并列，可移除。
9. 只复制需要的矢量图标，不引入 HugeIcons 依赖。
10. 没有可用 MCP 服务时，MCP 行禁用并提示去设置开启。

### 第三轮补充默认值

第三轮补充卡片未收到选择；下面按推荐默认值写入。它们只影响实现细节，不推翻前两轮主共识：

- R3Q1：Anthropic 用原生 `document` base64 block；OpenAI/Ollama 降级为文本 data URI。
- R3Q2：文件 base64 不进 `AiTurn` / `AiSession` 历史；发送后历史只留文件名提示文本。
- R3Q3：全部 MIME 都允许，只卡 2 MB、数量 5 和读取失败。
- R3Q4：复制 `Image02`、`Files02`、`McpServer` 三个矢量图标；返回/关闭继续用现有图标。
- R3Q5：同步更新 `assistant-guide.json` 中 `mcp_servers`、`mcp_list`、`mcp_call` 三条说明。

## 3. UI 结构

### 3.1 状态

在 `AiChatScreen.kt` 增加 sheet 状态：

- `var showPlusSheet by remember { mutableStateOf(false) }`
- `var plusPage by remember { mutableStateOf(PlusSheetPage.MAIN) }`
- `enum class PlusSheetPage { MAIN, MCP }`

两个主题入口都从当前 `onAttachImage` 的加号改到 `onPlusClick`：

- `AiChatMaterial.kt:2049` 的 `IconButton(onClick = onAttachImage)`。
- `AiChatMiuix.kt:2151` 的 `IconButton(onClick = onAttachImage) { Text(text = "+") }`。

### 3.2 Sheet 容器

- Material 用 `ModalBottomSheet(onDismissRequest = { ... })`；Miuix 用 `GlassBottomSheet(show, onDismissRequest, backdrop, ...)`，两套共用同一份 MAIN/MCP 内容 composable。
- 关闭时统一 `showPlusSheet = false; plusPage = MAIN`。
- 容器内部由 `plusPage` 切 MAIN 和 MCP；不嵌套第二个 sheet。
- Miuix 必须遵守 miuix 手册：`GlassBottomSheet` 放在 `Scaffold` 内，页面背景记录 `rememberLayerBackdrop()` 并 `.layerBackdrop(backdrop)`，弹层和 scrim 不进 backdrop；不要把组件包在 `if (show)` 里；body 自己补 `navigationBarsPadding()` / bottom padding。

### 3.3 MAIN 页

- 第一行：`Row` / `Grid` 两个方块 tile，复用 rikkahub `AttachmentGrid` / `AttachmentTile` 视觉：最小高度 88.dp，图标 28.dp，圆角 extraLarge，标签 11-14sp。
- 图片 tile：`HugeIcons.Image02` 对应的复制矢量图，文案 stringResource `ai_plus_pick_image`。
- 文件 tile：`HugeIcons.Files02` 对应的复制矢量图，文案 stringResource `ai_plus_pick_file`。
- 第二行：MCP 分段列表项，复制的 `McpServer` 图标，标题 stringResource `ai_plus_mcp`，副标题显示 `已启用 X / Y` 或英文等价；右侧 chevron。
- 没有全局 enabled 服务时，MCP 行视觉禁用；点击弹 `Snackbar` / `Toast` 提示 `ai_mcp_enable_in_settings`，不跳子页。
- 所有文案进 `strings.xml` 及项目已有语言目录；tile 的 `contentDescription` 也用 stringResource。

### 3.4 MCP 子页

- 顶部：`SheetHeader` 风格标题 + 返回箭头；返回只把 `plusPage` 设回 `MAIN`，不关闭 sheet。
- 右上角关闭按钮：直接 dismiss 整个 sheet。
- 列表只列全局 enabled 服务；每项显示名称、工具数、勾选状态。
- 勾选/取消后立即写回当前 `AiSession` 的 `mcpServerIds` 并 `persistHistory()`。
- 已启用数量角标取 `effectiveMcpServerIds(session).size`。
- 子页高度 `fillMaxHeight(0.7f)` 左右，跟 rikkahub 的 `McpPickerPage` 观感一致。

## 4. 会话级 MCP 数据模型

### 4.1 AiSession

在 `AiSessionStore.kt:14-19` 的 `AiSession` 增加：

```kotlin
val mcpServerIds: Set<String>? = null
```

- `null` = 未显式选择，等于「跟随当前所有全局 enabled 服务」。
- 非 null = 用户显式勾选过的子集；新会话默认 null。
- 切会话 / 新会话时，UI 从目标 session 读该字段。
- `AiSessionStore` 持久化 JSON 保持向后兼容；读取旧 JSON 时该字段默认 null。
- 每次 load/persist 时清理不存在的服务 ID：`ids ∩ AiMcpSettings.list().map { it.id }`；全局 disabled 的服务保留 ID 但不参与 effective 计算，避免用户重新 enable 后丢失选择。

### 4.2 effective 选择

```kotlin
fun effectiveMcpServerIds(session: AiSession?): Set<String> {
    val enabled = AiMcpSettings.list().filter { it.enabled }.map { it.id }.toSet()
    val chosen = session?.mcpServerIds ?: return enabled
    return chosen intersect enabled
}
```

- UI 副标题和执行层都调用同一函数，避免显示与执行不一致。

### 4.3 执行层过滤

- `AiTools.kt` 的 `MCP_LIST_TOOL` 当前在 `AiTools.kt:1222-1249` 用 `AiMcpSettings.list().filter { it.enabled }`；改成 `AiMcpSettings.list().filter { it.enabled && it.id in effectiveIds }`。
- `AiTools.kt` 的 `MCP_CALL_TOOL` 当前在 `AiTools.kt:1251-1267` 只检查全局 enabled；增加 `server.id !in effectiveIds` 时返回 `MCP server '...' is not selected in this chat`。
- `McpToolGroup.kt` 的 `mcp_servers` 保持全局只读清单，不按会话过滤。
- 给 `AiToolContext` 增加 `sessionMcpServerIds: Set<String>?`；`AiTools.execute` 增加同名参数并传给 context。
- `AiChatViewModel.kt:1249` 的 `AiTools.execute(...)` 调用点传入当前 session 的 `mcpServerIds`。
- `AssistantGuideTest` 约束：`assistant-guide.json` 里 `mcp_servers`、`mcp_list`、`mcp_call` 三个工具的 `covers.tools` 和 `body.en/body.zh` 都必须出现对应工具名；中文 200-400 字。

## 5. 文件附件链路

### 5.1 数据模型

在 `AiApi.kt:43-58` 增加：

```kotlin
data class AiAttachment(
    val name: String,
    val mimeType: String,
    val base64: String,
    val sizeBytes: Long,
)
```

`AiApiMessage` 增加 `attachments: List<AiAttachment> = emptyList()`。普通图片继续走 `images`，不混进 `attachments`。

### 5.2 ViewModel 状态与选取

- `AiChatUiState`（`AiChatViewModel.kt:138-158`）增加 `pendingFiles: List<AiAttachment>`。
- `AiQueuedMessage` 增加 `files: List<AiAttachment>`。
- 新增 `attachFile(uri: Uri)`：在 `Dispatchers.IO` 读 `contentResolver.openInputStream(uri)`，记录显示名、MIME、字节数，base64 编码后加入 `pendingFiles`。
- 限制：`MAX_PENDING_FILES = 5`，`MAX_FILE_BYTES = 2 * 1024 * 1024`。超限用 stringResource 错误提示，不加入列表。
- `removePendingFile(index)` 删除 chip。
- `send()`（`AiChatViewModel.kt:840-851`）判空条件改为 `text.isEmpty() && images.isEmpty() && files.isEmpty()`，并把 files 传给 `startSend`。
- `enqueue()`（`AiChatViewModel.kt:853-868`）把 files 塞进 `AiQueuedMessage`，发送后清空 `pendingFiles`。
- `startSend` / `runChat` / `buildInitialMessages` 把 files 一路传到 `AiApiMessage.attachments`。

### 5.3 UI

- 在 `AiUiCommon.kt:159-168` 的 `PendingImagesRow` 旁边新增 `PendingFilesRow`。
- chip 显示文件名、大小，右侧移除按钮；不显示缩略图。
- 图片 chip 和文件 chip 同时在输入框上方分行显示：先图片行，再文件行。

### 5.4 API 序列化

- 新增 `MAX_FILES_PER_MESSAGE = 5`、`MAX_FILE_BASE64_BYTES = 2 * 1024 * 1024`，与 ViewModel 限制保持一致。
- Anthropic（`/v1/messages`）：在 user message 的 `content` 数组追加 `{"type":"document","source":{"type":"base64","media_type":"<mime>","data":"<base64>"}}`，可带 `title = name`。
- OpenAI / Ollama：在文本 content 末尾追加 `\n[File: <name> (<mime>, <size> bytes)]\ndata:<mime>;base64,<base64>`，作为纯文本发送。
- 历史/持久化：文件 base64 只存在当前请求；发送后 `AiTurn` 里只保留类似 `[附件: name]` 的短提示，不持久化 base64。
- 注意 data URI 文本会显著增加 token；UI 不拦截，但错误提示要说明读取失败/超限。

## 6. 图标与文案

- 不新增 `hugeicons-compose` 依赖。
- 从 rikkahub 使用的 HugeIcons 资源中复制三个矢量图到 `ai/src/main/res/drawable/`，命名：
  - `ai_ic_plus_image_02.xml`（Image02）
  - `ai_ic_plus_files_02.xml`（Files02）
  - `ai_ic_plus_mcp_server.xml`（McpServer）
- 返回箭头、关闭按钮、chevron 用项目现有 Material/Miuix 图标。
- 新增 stringResource 至少包括：图片、文件、MCP、已启用数量、无 MCP 提示、文件超限、文件读取失败、MCP 未选中提示。
- 写入项目已有语言目录；不得硬编码用户可见中文/英文。

## 7. 实施顺序

1. 搭 UI 骨架：`AiChatScreen` sheet 状态 + MAIN/MCP 页 + 两个主题入口改 `onPlusClick`。
2. 接系统选图：复用现有 `attachImage` 和 `PendingImagesRow`。
3. 加 `AiAttachment` / `pendingFiles` / `PendingFilesRow` / send+enqueue+API 序列化。
4. 加 `AiSession.mcpServerIds` + effective 过滤 + MCP 子页勾选持久化。
5. `AiTools.execute` 传会话 MCP ID；`mcp_list` / `mcp_call` 按会话过滤；`mcp_servers` 保持全局。
6. 更新 `assistant-guide.json` 三条 MCP 工具说明。
7. 补单测与手动 QA；跑 `./gradlew :app:testDebugUnitTest --tests '*AssistantGuideTest*'` 和编译。

## 8. 验证清单

- Material 主题：点加号弹 sheet；点图片选图后 chip 出现且 sheet 关闭；点文件选文件后 chip 出现且 sheet 关闭。
- Miuix 主题：同上，弹层是 `GlassBottomSheet`，毛玻璃/背景采样正常，返回手势可关闭。
- 第一行只有图片、文件两个 tile；第二行 MCP 行带已启用数量。
- 无全局 enabled MCP：MCP 行禁用，点击提示去设置。
- 有 MCP：进子页勾选，切回首页数量更新；关闭再打开保持勾选；切会话后按各自 session 恢复。
- `mcp_servers` 仍列全局；`mcp_list` 只列当前会话选中的；`mcp_call` 调未选中的服务被拒绝。
- 文件 5 个 / 2 MB 边界：第 6 个或 >2 MB 拒绝并提示；chip 可移除。
- 三种 API format：Anthropic 发 document block；OpenAI/Ollama 发文本 data URI；历史不出现 base64。
- `AssistantGuideTest` 通过；编译通过。

## 9. 风险与取舍

- OpenAI/Ollama 的文件附件是文本 data URI，不是原生文件块；token 成本高，但保证跨供应商可用。
- 文件 base64 不进历史，避免 SharedPreferences JSON 膨胀；代价是重启后无法追溯文件内容。
- 会话 MCP 用 nullable Set 表示「未显式选择」，兼容老会话；全局 disabled 的 ID 先保留，重新 enable 后恢复用户选择。
- Miuix 用 `GlassBottomSheet` 与原主题一致；代价是两套容器各写一次，但 MAIN/MCP 内容 composable 共用。

## 10. 确认状态

- 前两轮 Q1-Q9 / Q1-Q10 已确认。
- 第三轮补充默认值已写入本文档；如需调整，在动代码前提出。
- 本文档确认后才进入实现阶段。
