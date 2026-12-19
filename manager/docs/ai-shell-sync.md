# AI 助手双外壳同步清单

AI 助手有两套可切换的界面外壳，都由 `AiFeatureProviderImpl` 按 `miuix: Boolean` 选择：

| 外壳 | 入口分发 | 聊天页 | 主页卡片（含设置页） |
| --- | --- | --- | --- |
| Miuix | `AiFeatureProviderImpl.kt` | `AiChatMiuix.kt` | `AiHomeCardMiuix.kt` + `AiSettingsSectionsMiuix.kt` + `AiProviderEditDialogMiuix.kt` |
| Material 3 | 同上 | `AiChatMaterial.kt` | `AiHomeCardMaterial.kt` + `AiSearchSettingsSection.kt` + `AiToolsSettingsSection.kt` + `AiProviderEditDialog.kt` |

外壳外壳并存是既定决策：**任何一侧的改造都要同步到另一侧**，只对齐信息架构与语义，观感交给各自的组件库（M3 不照抄 Miuix 的边框、蓝底、压暗等细节）。

## 一、必须放到共享层的东西

逻辑与文案规则不许在两侧各写一份，统一放 `app/src/main/java/com/sukisu/ultra/ai/AiSettingsLogic.kt`（全部 `internal`，同包直接调用）：

- `McpAuthMode` / `McpAuthInput` / `detectMcpAuth()` / `buildMcpHeaders()`：MCP 认证头的「方式 + 密钥」互转。
- `toggleSearchProvider()` / `reorderSearchProviders()`：联网搜索开关三态（关最后一个 → 关总闸；关着总闸点开某个 → 顺手开总闸）与排序。
- `nextNumberedName()` / `nextProviderName()`：新增条目一律带序号（提供商 1、会话 1……），按第一个未占用序号取名。
- `upsertProvider()` / `removeProvider()` / `removeProviderFromConfig()` / `fallbackProvider()`：提供商增删改与回落（删除含当前项回落、删空清旧字段的完整规则）。
- `AiSystemPromptPreset` / `mergePromptPreset()`：自定义指令预设与幂等追加。
- `isValidMcpUrl()`（在 `AiToolsSettingsSection.kt`，**委托 `AiMcpClient.isAllowedUrl`**，唯一尺子在 `AiMcpClient.kt`；备份清洗 `AiBackupCodec.isValidMcpUrl` 也委托它）、`parseHeaders()`（同文件）：URL 校验与请求头文本解析，两侧共用；`parseHeaders()` 会过滤非法头名/头值（复用 `AiMcpImport.isValidHeaderName/isValidHeaderValue`）。
- `AiImageUrlGuard`（`AiImageUrlGuard.kt`）：图片链接的白名单/重定向/DNS 复验守卫，生图落盘、预览、分享图共用。`redirectGuardInterceptor` 必须以 `.addNetworkInterceptor(...)` 注册（应用拦截器每次调用只跑一次，看不到重定向后的下一跳；网络拦截器在 OkHttp 每个网络跳上重入），并配合 `.dns(verifyingDns(...))` 在建连侧复验。
- `AiSettingsWarning` / `aiSettingsWarnings()` / `currentAiSettingsWarnings()` / `AiSettingsWarning.messageRes()`（在 `AiSettingsLogic.kt`）：设置页顶部警告的统一判定（Keystore 不可用 + 主设置 / 联网搜索 / MCP 三个域的 `isUndecryptable()`）与文案资源映射。两套设置页只负责遍历同一份列表画横幅，不在各自界面里重复判断标记；进入设置页时先在 IO 上让三个域各读一次，让 `isUndecryptable` 运行时标记反映磁盘现状。
- `MCP_IMAGE_DIR`、`MAX_IMAGE_PICK_BYTES`（20 MB）、`readBoundedBytes()`、`collectMessageImagePaths()`、`deleteMessageImageCache()`（在 `AiImageController.kt`）：图片/文件附件入口的有界读取（`attachImage` / `attachFile` 共用，超限出 `ai_image_too_large` / `ai_file_too_large`）与会话、消息、清历史、重新生成、编辑重发时按消息里的 `imagePath` / `imagePaths` 清理 `ai-generated-*` / `ai-edit-source-*` / `mcp_images/*` 缓存（只删 cacheDir 白名单文件，附件快照由 `AiSessionStore` 删除会话时顺带清理）。
- `AiMarkdownCommon.kt`：`isAllowedMarkdownLink()`（http/https/mailto 白名单）、`downloadCodeToDownloads()`（挂起、内部走 IO）、`base64WithinDecodeLimit()`（base64 解码前按体积拦）。
- `AiModelInfo.looksLikeImageModel()`（在 `AiHomeCardMaterial.kt`，已改 `internal`）。

新增这类规则时先写进共享层 + `app/src/test/java/com/sukisu/ultra/ai/AiSettingsLogicTest.kt` 单测，再让两套外壳各调一次。

## 二、逐条同步清单

改动任一侧后，对着这张表把另一侧过一遍：

1. **提供商列表**：平铺行列表（当前项高亮 + ✓ + 「编辑」+ 删除图标，最后一个也允许删除，删空后只剩「新增提供商」）；不要退回下拉框 + 独立弹窗的旧形态。删除统一走共享层 `removeProviderFromConfig()`（删当前项回落到第一个剩下的；删空时清空旧单配置字段，避免重新迁移出 legacy 提供商）。删除入口（列表行与编辑弹窗）都要先弹二次确认（`ai_provider_delete_title` / `ai_provider_delete_message` / `ai_delete_message_confirm`）。地址校验只留 `isEndpointUrlAllowed()` 一个口径（明文 http 放行并在输入框下方给 `ai_endpoint_plain_http_hint` 灰色提示）。
2. **模型选择**：主模型、会话标题模型、生图模型三处都是「下拉 + 获取模型」；打开下拉即触发拉取，菜单底部可手填模型 ID；切换模型和手填模型 ID 都把推理档位重置为 `AiThinkingMode.AUTO`（`selectModel` 与 `applyModelId` 要一致）。编辑提供商保存后：新增项切为当前，编辑已有项只有它本来就是当前才保持当前（`becomesCurrent`）。
3. **生图模型位置**：在「高级 API 模式」开关**上方**，带一句说明（`ai_image_model_summary`）。
4. **会话标题**：模型下拉（含「跟随主模型」）+ 「标题生成默认关闭推理」说明；不提供推理档位选择（`titleEffort` 固定 `OFF`）。
5. **自定义指令**：独立分组（不塞在连接卡里），说明 + 预设 chips（风趣幽默 / 亲和力强 / 通俗易懂 / 专业严谨 / 简洁直接 / 先确认再执行）+ 多行输入；「清空 ×」和「放大编辑」都收在输入框内部右下角（Miuix 用 `TextField.trailingIcon`、M3 用 `OutlinedTextField.trailingIcon`），框外不再单独占一行，放大后编辑的是同一份草稿。
6. **联网搜索**：总开关 + 服务行（拖拽排序、每行开关、缺 Key 提示）；总闸关闭时整组压暗但可操作；空链与缺 Key 数量要明说。
7. **MCP 服务器**：认证方式三档（Bearer / X-API-Key / 自定义）+ 只填密钥的输入框（默认打码，右侧眼睛切换）+ 默认收起的「其他请求头」。禁止回到「一个多行请求头文本框」。
8. **顶栏图标**：清空聊天记录 `DeleteSweep`、会话 `History`、设置 `Tune`，两侧一致。
9. **下拉/选择框边框**：Miuix 用 1dp `outline` 描边，M3 用 `OutlinedTextField` 自带描边，观感不同但都要有边界感。
10. **文案改动**：中英两份 `strings_ai.xml` 都要加，英文串不能出现裸单引号（AAPT 会报 `does not contain a valid string resource`）。
11. **主页「隐藏环境进行中」卡片**：和其它卡片同一套底——默认 `surfaceBright`、无描边，进度只体现在圆环与文案上（M3 在 `HomeMaterial.kt` 的 `HideEnvCard`，Miuix 在 `HomeMiuix.kt` 的 `HideEnvCardMiuix`）。
12. **输入框快捷条**：模型名（点击换模型）、推理强度 `Speed`、联网搜索 `Language`；生效中的图标用 primary 色，关闭时回落普通色。推理强度弹窗的滑杆要按档位画刻度点（Miuix `steps` + `showKeyPoints`）并在落档时给触感；档位名居中压在滑杆正上方，底部留 16dp，别让大字贴着轨道。弹窗里的「助手设置」带落点：`AiSettingsTarget`（Model / Search）+ `AiSettingsFocus` 一次性信使，设置页用 `bringIntoViewRequester` 滚到目标分组、描边 1.4s 后淡出，别把用户丢在页面顶部。
13. **新增图标**：运行时图标来自 `app/libs/material-icons-custom.jar`（165 个 rounded 图标），`material-icons-extended` 不在运行依赖里。加图标前先 `unzip -l app/libs/material-icons-custom.jar | grep 图标名` 核对，否则编译通过、真机 `ClassNotFoundException`（踩过 `Bolt`、`Public`）。
14. **会话列表**：只列有内容的会话 + 当前会话（空会话在弹窗里堆成一片「新对话」没法认），每行右侧红色 `DeleteOutline` 删除按钮必须先弹二次确认；当前会话已经空着时点「新对话」不新建（`AiChatViewModel.newSession` 里守卫），删掉当前会话优先退到最近一个有内容的会话，一条不剩才新建。列表过滤规则统一走 `visibleSessions()`（在 `AiSettingsLogic.kt`）。
15. **MCP 添加服务器是两入口**：点「添加服务器」先出选择弹窗（`McpAddChoiceDialog*`，标题「添加 MCP 服务器」），两个整行可点入口——「导入 JSON 配置」和「手动填写」，底部取消。选导入进粘贴弹窗（`McpImportDialog*`），选手动进表单弹窗（`McpServerAddDialog*`，参数带 `prefill`）。三种界面由 `McpAddServerMode { Choose, Import, Form }` 驱动，统一在 `McpAddServerFlow*` 里 `when(mode)` 切换，不要再用「表单弹窗里塞一个 showImport 状态」的老结构。
    - 导入弹窗的输入框必须有 7 行的示例占位符（`ai_mcp_import_placeholder`），排版按真实配置的缩进写：`{` → `"mcpServers"` → 服务器名 → `"url"`，每级缩进 2 个空格。XML 里普通连续空格会被 aapt 折叠，缩进必须写成 `\u0020`；示例 URL 用短的 `https://example.com`，否则窄屏会把值折到下一行。
    - 高度要容得下整段占位符：Miuix `minLines = 7`、Material `minLines = 7`（`maxLines = 12`）。Material 的占位符 `Text` 用 `bodySmall`，正文输入字号不变；并且**不要给 M3 那个输入框加 label**——有 label 时占位符只在聚焦后才出现，空态会看到一片空框。
    - 解析统一走 `importMcpServers()`（在 `AiMcpImport.kt`）：兼容 `mcpServers` 包裹、单个服务器对象（`url` / `serverUrl` / `endpoint`）、名称到配置的裸映射；只收 HTTP 传输，`command` 型记进 `skipped` 并 toast 提示。解析出 1 台就切到表单并预填（用户还能改名补密钥），多台直接落库并关闭整个向导。
    - 落库统一走 `AiMcpSettings.add`：同一 URL 的服务器合并到已有项（保留原 id、已发现工具与工具禁用名单），不会出现两条同地址服务器；不要在 UI 侧自己判重。
    - 添加向导的每种弹窗（选择 / 导入 / 表单）底部都要有取消按钮。

16. **MCP 服务器详情页**：列表行点进去是全屏详情页（`McpServerDetailPage*`，用 `Dialog(usePlatformDefaultWidth = false)` 全屏弹出，不新增导航路由，系统返回键天然可用），顶栏 = 返回 + 服务器名 + 红色 `DeleteOutline`（二次确认后 `AiMcpSettings.remove`）；内容是可二次编辑的名称 / 地址 / 认证字段 + 保存按钮。
    - 打开详情页、以及新增服务器保存后，都自动 `refreshMcpTools(server)` 拉一遍 `tools/list`，结果写进 `AiMcpServer.tools`（`AiMcpToolInfo` 只存名字和描述），离线打开也先画上次的清单。
    - 工具列表逐行一个开关，关掉的工具名记在 `AiMcpServer.disabledTools`：`mcp_list` 不再列出它们，`mcp_call` 直接拒绝（`MCP tool '...' is disabled in the assistant settings`）。列表行上顺带显示「N 个工具」。

17. **危险操作统一红色文字，不铺红底**：Miuix 0.9.4 的 `ButtonDefaults` 只有 `buttonColors` / `buttonColorsPrimary` / `textButtonColors` / `textButtonColorsPrimary` 四个预设，**没有 danger/destructive 变体**（源码 `miuix-ui/.../basic/Button.kt` 全文无 error/danger），主题只给 `error` / `onError` / `errorContainer` / `onErrorContainer`。所以确认框里的删除类按钮写成 `ButtonDefaults.textButtonColors(textColor = colorScheme.error)`（灰底红字）；**不要**写 `textButtonColors(color = colorScheme.error)`——那个 `color` 是按钮底色，会得到一整块红底，太扎眼。M3 侧对应 `ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)`（透明底红字）。详情页里的二次确认必须自己画遮罩（`McpConfirmOverlay`），不能在 `Dialog(usePlatformDefaultWidth = false)` 里用 `OverlayDialog` / `AlertDialog`——那层窗口里两者都不绘制。

18. **AI 设置页的跳转落点信使**：快捷条弹窗里点「助手设置」写入 `AiSettingsFocus`，设置页进来后读取并滚动高亮，读完要在离开设置页时 `AiSettingsFocus.clear()`（设置页根 composable 里 `DisposableEffect(Unit) { onDispose { AiSettingsFocus.clear() } }`），否则下次从别处进设置页会被旧落点劫持。`AiSettingsFocus` 自身带 10 秒过期（防止落点后页面没打开也会残留）。
19. **设置页顶部警告横幅（双外壳共 4 条）**：Keystore 不可用 / 主设置不可解密 / 联网搜索不可解密 / MCP 不可解密。判定与文案映射只走共享层 `aiSettingsWarnings()` + `messageRes()`，Material 用 `Surface(errorContainer)` + `bodySmall`，Miuix 用 `WarningCard`；新增警告项时先加枚举与纯函数，再让两套外壳的 `AiSettingsWarning*` 各自渲染，不要在界面里直接读 `AiSettings.secureStoreUnavailable` / `isUndecryptable()`。
20. **附件入口大小限制**：选图（`AiChatViewModel.attachImage` → `decodeForUpload`）有界读取 `MAX_IMAGE_PICK_BYTES = 20 MB`，超过提示 `ai_image_too_large`（中英两份 `strings_ai.xml`）；选文件（`attachFile`）同样用 `readBoundedBytes(MAX_FILE_BYTES = 10 MB)`，声明大小不可信时也不会把整个流读进内存，超过提示 `ai_file_too_large`。当前没有粘贴图片、分享导入图片的输入入口（分享功能只有 AI 导出方向），以后若加入图片入口，必须走同一个共享有界读取/限额常量，不要自写 `readBytes()`。

## 三、验收流程

1. `cd manager && export JAVA_HOME="E:/.jdks/ms-17.0.15" && ./gradlew :app:testDebugUnitTest :app:assembleDebug --offline`——资源错误只有 `:app:assembleDebug` 会暴露。
2. `adb install -r app/build/outputs/apk/debug/TsukiSU_mod_*-debug.apk`（先 `export MSYS_NO_PATHCONV=1`；设备有多条 adb 连接时补 `-s` 序列号）。
3. 切到被改的那一侧，逐屏截图：主页卡片 → 助手设置（提供商 / 模型 / 自定义指令 / 联网搜索 / MCP）。
4. 再切到另一侧，同样逐屏过一遍，只核对语义与信息架构，不追像素级一致。
5. 截图放 `test-artifacts/screenshots/YYYY-MM-DD/场景/`，不提交。
