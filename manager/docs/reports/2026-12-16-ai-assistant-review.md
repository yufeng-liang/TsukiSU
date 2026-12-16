# AI 助手功能全面审查报告

- 审查日期：2026-12-16
- 审查对象：TsukiSU 管理器（`H:\sukisu\SukiSU-Ultra\manager`，包名 `com.sukisu.ultra`）的 AI 助手功能
  - 主源码：`app/src/main/java/com/sukisu/ultra/ai/`（含 `api/`、`host/`、`local/`），共 167 个 `.kt`，约 325 万字符
  - 资源与资产：`app/src/main/res/values*/strings_ai*.xml`、`app/src/main/assets/ai/assistant-guide.json`
  - 测试：`app/src/test/java/com/sukisu/ultra/ai/**`（48 个测试源文件）
  - 关联：`AndroidManifest.xml`、`res/xml/backup_rules.xml`、`data_extraction_rules.xml`、`network_security_config.xml`、`proguard-rules.pro`、`app/build.gradle.kts`
  - 规范与文档：`manager/AGENTS.md`、`docs/ai-integration.md`、`docs/ai-shell-sync.md`、`docs/AI_MODULE_FLASH_PLAN.md`；参考实现 `manager/ref/rikkahub`（只读）
- 审查方式：**只读审查，未改动任何源码**。按 7 个独立分区并行审查，根代理对关键发现做本地复核后汇总去重：
  1. 安全与权限边界（分卷 1）
  2. 工具层与能力契约（分卷 2）
  3. 聊天核心运行时与网络流（分卷 3）
  4. 设置、持久化、备份与分享（分卷 4）
  5. 双主题 UI/UX 与规范合规（分卷 5）
  6. MCP、联网搜索与酷安本地工具（分卷 6）
  7. 测试、契约完整性与文档漂移（分卷 7）
- 分卷全文目录：`docs/reports/2026-12-16-ai-assistant-review/part-1-security.md` … `part-7-tests-contracts.md`
- 验证边界：静态审查 + 实际执行 AI 单元测试；**未编译 release 包、未装机、未抓包**。标注「推测/未验证」的条目需真机复核。

---

## 一、总体结论

**P0 = 0；P1 = 5；P2 = 23；P3 = 42。**

1. **没有发现可直接越权、必然崩溃或默认泄漏密钥的 P0 问题。** 整体设计偏保守：危险能力（root、超级用户、各类写权限、模块刷入）默认关闭；API Key / provider 列表 / 搜索 Key / MCP 请求头走 Android Keystore 加密（AES/GCM）；AI 敏感 prefs 与会话目录已从系统云备份/换机传输排除；本机 MCP 服务只绑定 `127.0.0.1` 并带 Bearer 鉴权；TLS 全部使用系统默认信任链，未发现关闭证书校验或硬编码密钥。
2. **最该先修的是 3 个运行时/安全 P1：**
   - 存量 `AiTools.kt` 里 **14 个写/危险工具的确认卡没传 `force=true`**，用户只要关掉「逐次确认」，这些动作（含装模块、卸载挂载、伪装改写）就不再弹卡；
   - **专家模式自定义请求头里的凭据明文落在 `ai_assistant.xml`**，而这份普通偏好文件未排除系统云备份/换机传输，App 自有备份的脱敏被绕开；
   - **恢复他人备份归档可注入自定义 BaseURL / MCP 服务器 / 请求头 / 系统提示词**，恢复确认页只显示数量、不列端点，本机已存的 API Key 可能被带去攻击者端点。
3. 另有 2 个工程类 P1：**核心编排/持久化代码（ViewModel、会话存储、刷入状态机、备份控制器）零单测**；**多份文档仍引用已删除的 `ai/`、`ai-api/` 模块和 `:ai` Gradle 任务**，照着跑会直接报 `task not found`。
4. 其余问题集中在：错误分类/重试偏粗、主线程读会话 JSON、MCP 协议只认单一版本且重定向不复验、网页固定 UTF-8 解码、命令网关硬拦截名单偏窄、双主题规范一致性（Miuix 侧图标/圆角/个别交互不对称）等。
5. **自动化测试现状良好**：在 `manager` 下执行
   `.\gradlew.bat :app:testDebugUnitTest --tests "com.sukisu.ultra.ai.*" --console=plain`
   → **BUILD SUCCESSFUL（4m 11s）**，52 个测试套件、**348 用例，失败 0、错误 0、跳过 0**。能力枚举↔注册表、工具↔指南、目录↔路由、设置锚点、中英文字符串键（各 828 个，无缺键）均由测试钉住；短板是编排层覆盖面。

### 严重度口径

| 级别 | 含义 |
| --- | --- |
| P0 | 可直接越权/泄密、必现崩溃、数据破坏 |
| P1 | 高优先级：安全兜底可被绕开、恢复可注入、核心能力缺回归保护、会误导开发者的文档错误 |
| P2 | 中等：常见场景功能错误、明显规范违背、需要近期安排的加固 |
| P3 | 低：打磨、边界加固、代码卫生 |

---

## 二、P1（必须优先处理）

### P1-1 存量 `AiTools.kt` 14 个写/危险工具确认卡未传 `force=true`，关闭逐次确认即可绕过 `[已复核]`
- 位置：`app/src/main/java/com/sukisu/ultra/ai/AiTools.kt:2350-2360`（`confirm` 帮助函数，`force: Boolean = false`，短路逻辑 `(!config.requireConfirmation && !force) || approve(...)`）
- 受影响 `confirm(...)` 调用（全部未传 `force=true`）：
  `theme_set:663`、`theme_reset_appearance:676`、`custom_text_reset_all:689`、`clear_theme_image:706`、`custom_text_set:740`、`extension_set:755`、`version_spoof_set:779`、`cpu_spoof_set:791`、`umount_action:810`、`dynamic_manager_action:840`、`susfs_set:932`、`susfs_config_set:975`、`module_install:1008`、`module_install_github:1032`。
- 问题：`docs/ai-integration.md` §4.2 要求写操作一律 `confirm(force = true)`。当用户在设置里关掉「逐次确认」后，上述分支直接执行，能力开关仍在但不是最后一道人工确认；`module_install*`、`extension_set`、`version_spoof_set`、`cpu_spoof_set`、`umount_action`、`dynamic_manager_action`、`susfs_*` 还都是 `allowRemember` 默认 `true`。
- 对照正常：超级用户三工具 `:587/:619/:642`、KPM 写 `:902`、专栏 `reboot/rollback/mark_done` `:1163/:1181/:1204` 以及 10 个新工具组都传了 `force=true`。
- 建议：14 处补 `force = true`；不可逆/影响内核与设备项同时 `allowRemember = false`；后续写工具不要再加进 `AiTools.kt` 的 `when`。
- 同类排查：已逐一核对 `AiTools.kt` 全部 30 个 `confirm(` 调用点及 10 个 `*ToolGroup.kt`，仅上述 14 处缺失。

### P1-2 专家模式自定义请求头凭据明文落盘，且 `ai_assistant.xml` 未排除系统云备份/换机传输 `[已复核]`
- 位置：
  - `AiSettings.kt:482`（`PREFS_NAME = "ai_assistant"`）、`:583-584`（普通 `prefs()`）、`:778`（`putString(KEY_ADVANCED_OPTIONS, config.advancedOptionsJson)`）
  - `AiApi.kt:1237-1241`（`applyCustomHeaders` 原样加到请求头）
  - `host/AiBackupCodec.kt:346-376`（仅 App 自有备份导出前 `redactAdvancedOptions` 清空 headers）
  - `res/xml/backup_rules.xml:63-65`、`res/xml/data_extraction_rules.xml:35-37, 86-88`（只排除 `ai_secrets.xml` / `ai_mcp.xml` / `ai_search.xml`，未排除 `ai_assistant.xml`）
- 问题：专家模式允许 `advancedOptionsJson.headers` 写 `Authorization: Bearer …`、`X-API-Key: …` 等，这份 JSON 明文写进普通偏好文件。Android 自动备份按文件拷贝 XML，不经过 `redactAdvancedOptions`，于是凭据随云备份/换机传输外流。同一份 `ai_assistant.xml` 还包含 `systemPrompt`、端点配置，也会被系统备份带走。
- 影响：开启云备份/换机传输且专家模式填了凭据时，等同 API Key/令牌泄漏（条件触发，链路成立）。
- 建议：① 将 `advancedOptionsJson` 整体迁入 `secretPrefs()`（Keystore 加密），或在备份排除规则排除 `ai_assistant.xml`；② 保存时识别 `Authorization`/`X-API-Key`/`Cookie`/`token` 类头，强制加密存储；③ 评估是否把 `ai_assistant.xml` 也排除出云备份（含 `systemPrompt`）。
- 同类排查：`KEY_API_KEY`、`KEY_PROVIDERS` 已走 `secretPrefs()`；`AiMcpSettings`、`AiSearchSettings` 走 `AiSecureStore`；日志未发现打印密钥值；分享图/分享文本只渲染对话正文。

### P1-3 恢复他人备份归档可注入自定义 BaseURL / MCP 服务器 / 请求头 / 系统提示词，恢复侧缺校验与逐项确认
- 位置：`host/AiBackupCodec.kt:101-118`（直接 `decodeFromJsonElement(AiConfig.serializer(), …)`、`List<AiMcpServer>`，无 URL/格式/长度校验）、`host/AiSettingsBackupSource.kt:83-96, 129-133`（原样写回）、`host/AiBackupController.kt:303-312, 396-399`（确认页只报 provider/MCP 数量）
- 问题：归档 schema/version 对得上时，`endpoint`、`providers[].endpoint`、`mcpServers[].url`、`mcpServers[].headers`、`systemPrompt` 全部原样写回；没有复用 UI 侧 `isHttpEndpoint` / `AiMcpClient.validUrl` 校验；确认页不展示这些可外联目标。
- 影响：用户恢复来源不明的归档后，后续 AI 请求（含本机保存的 API Key）可能发往攻击者端点；归档里的 `systemPrompt` 直接替换本机提示词。能力位/写入特性在恢复时已锁本机（`withLocalCapabilities`，有单测钉住 24 个开关）——这一面是干净的。
- 建议：恢复写回前校验全部外联地址（scheme/host 口径与 `AiMcpClient.validUrl` 一致），不合法的进 skipped；确认页列出归档带来的端点、MCP 地址与提示词预览；归档新增的 provider/MCP 默认 `enabled=false`。
- 同类排查：会话 id 有 `SAFE_ID` 正则与 sha256 文件名兜底，无路径穿越；归档体积有 32 MiB / 128 MiB 解压上限；空密钥恢复时回填本机现值，不会清空本机 Key。

### P1-4 核心编排与持久化代码零单元测试（含 15 个 host 控制器无测试）
- 位置：`AiChatViewModel.kt`（2610 行）、`AiSessionStore.kt`（614 行）、`host/ModuleFlashManager.kt`（1492 行）、`host/AiBackupController.kt`（1263 行）、`AiMessageQueue.kt`（371 行）、`AiChainCommon.kt`（251 行）；`host/` 下 15 个 `*Controller.kt` 均无单测。
- 证据：48 个测试源文件中上述类名引用数为 0；已有测试只覆盖旁路纯逻辑（`AiBackupCodecTest`、`ModuleFlashGuardsTest` 等）。测试依赖仅 `junit` + `org.json`（`app/build.gradle.kts:389-390`），无 `kotlinx-coroutines-test` / `mockk` / Robolectric。
- 影响：会话淘汰/超时、队列续跑、取消语义、刷机状态迁移、备份步骤编排、控制器参数映射等缺陷在单测阶段不会变红，只能靠真机回归。
- 建议：把状态迁移/淘汰/超时判定抽成纯 Kotlin 可测类；补 `kotlinx-coroutines-test`；优先补 `AiSessionStore` 容量/超时/并发、`ModuleFlashManager` 取消与半装保护、ViewModel 代数闸门与队列续跑；控制器提取纯映射函数覆盖正常/空参/非法 id。
- 补充：断言质量抽查正常，未发现空转用例；中英文字符串 828↔828 键完全对齐。

### P1-5 文档引用已删除的 `ai/`、`ai-api/` 模块与 `:ai:*` Gradle 任务 `[已复核]`
- 位置：`manager/AGENTS.md:95-102`（第 5 节）；`docs/ai-integration.md:36-62`；`docs/ai-shell-sync.md:14, 24, 57`；`docs/AI_MODULE_FLASH_PLAN.md:147, 151, 153, 155`
- 证据：`settings.gradle.kts` 只 `include(":app")`、`include(":baselineprofile")`；`manager/ai`、`manager/ai-api` 目录不存在（已核实 `Test-Path` 为 False），实际源码在 `app/src/main/java/com/sukisu/ultra/ai/`、资产在 `app/src/main/assets/ai/`；文档写的 `./gradlew :ai:test` 会 `task not found`。
- 建议：全部 `ai/src/...` → `app/src/main/...`、`ai-api/src/...` → `app/src/main/java/com/sukisu/ultra/ai/api/...`；自检命令统一 `./gradlew :app:testDebugUnitTest`；历史计划文档文首注明「合并前快照」；顺手补 `ai-integration.md:78` 漏掉的 `module_flash_status`，把 `ai-shell-sync.md:51` 过时的 `mcp_list_tools/mcp_call_tool` 更正为 `mcp_list/mcp_call`。

---

## 三、P2（建议近期安排）

### 安全与权限

| 编号 | 发现 | 位置与证据 | 建议 |
| --- | --- | --- | --- |
| P2-1 | 网页抓取 SSRF 校验存在 DNS 重绑定（TOCTOU）窗口：校验时解析一次 DNS，OkHttp 连接时再解析一次，未固定 IP。（SSRF=服务端请求伪造；DNS 重绑定=域名先后解析到不同 IP 骗过校验） | `AiWebUrlGuard.kt:37-44`；`AiWebSearch.kt:470-500`；`AiWebController.kt:171` | 校验后固定解析 IP 连接（保留 Host 头），或连接侧二次校验；显式拦截云元数据地址 |
| P2-2 | 命令网关 BLOCKED 名单偏窄：`chown`、`setprop`/`resetprop -n/-p`、`mount -o remount`、`settings put`、`pm grant`、`input`、`appops`、`kill -9`、`truncate`/`shred`、`iptables`、`toybox/busybox` 包装命令只到「需确认」，未硬拦截 | `AiCommandGate.kt:130, 47-91`；`AiTools.kt:1232-1252` | 扩充 `commandDanger`；包装命令递归剥壳；`resetprop` 写旗标收紧 |
| P2-3 | 只读白名单命令以 root 身份免确认执行，不限定路径：`cat/head/tail/grep/stat` 在 ROOT 能力位开启后可读其他应用私有目录（含登录态、令牌） | `AiCommandGate.kt:271, 371`；`AiTools.kt:1238, 1252` | 访问 `/data/data/<非本应用>` 等路径时降级为人工确认 |
| P2-4 | 网络安全配置全局允许明文 HTTP，且显式 `http://` 公网端点被原样保留：`base-config cleartextTrafficPermitted="true"`，`isHttpEndpoint` 只查 scheme+host；API Key 与对话可能明文出网 | `res/xml/network_security_config.xml:5`；`AndroidManifest.xml:67`；`AiProviderEditDialog.kt:34-36`；`AiSettings.kt:930-934`；`AiSettingsBackupSource.kt:130` | 按 `<domain-config>` 仅对回环/私网/内网后缀开放明文；公网 http 在保存与恢复两侧拦截或显著警告 |

### 工具层与能力契约

| 编号 | 发现 | 位置与证据 | 建议 |
| --- | --- | --- | --- |
| P2-5 | 专栏 `select_tier` 写偏好既无能力门也无确认卡（同组 `run_step/reboot/rollback` 都有） | `AiTools.kt:1073-1079` | 补 `confirm(force=true)` 与对应能力门，scope 锁 `columnId/topicId` |
| P2-6 | kmod `method=custom` 时 `command` 为模型生成的自由 shell 命令，工具层不做白名单/转义（宿主/启动脚本如何拼接**未验证**） | `KmodToolGroup.kt:145, 178, 188, 215`；`host/AiKernelModuleController.kt:155-168, 206-219` | 复核加载链路是否用 `%s/%a` 模板占位替换而非命令行直拼；确认卡回显完整命令；危险分隔符告警 |

说明：分卷 2 曾报告「页面目录缺 `WEB`/`THEME`/`EXTENSIONS` 三项能力条目」，经根代理复核（`AiCapabilityRegistry.kt:136/203/222`），这三项是**写作用域能力**，页面目录按读能力（`THEME_READ`、`EXTENSION_DATA`）代表页面，路由/锚点完整性测试全绿——**不作为缺陷计入**。

### 聊天核心运行时

| 编号 | 发现 | 位置与证据 | 建议 |
| --- | --- | --- | --- |
| P2-7 | 会话缓存未命中时在主线程读文件并解码 JSON，长历史切换卡顿/极端 ANR 风险（LRU 缓存 16 条） | `AiSessionStore.kt:242-258`；主线程调用点 `AiChatViewModel.kt:596, 635, 1344, 1455, 1476, 1983, 580` | 未命中路径改 IO 协程读取后再一次性更新状态；下沉 `persistHistory` 的主线程列表变换 |
| P2-8 | `ask_user` 纯提问轮次不计入 `maxToolRounds`（默认 24），连续追问可使主循环不退出 | `AiChatViewModel.kt:1757-1765`；上限 `AiAdvancedOptions.kt:27` | 对提问轮次也设软上限，或给整个 tool-call 循环加绝对轮次兜底 |
| P2-9 | Ollama 流式工具调用按消息追加、未按 index 累加，分片 arguments 会产生重复/残缺 tool_call（**推测**，需抓包） | `AiApi.kt:751-763`；对照 OpenAI `:498-514`、Anthropic `:1025-1058` | 对齐 OpenAI 路径，按 index 累加 `MutableToolCall` |
| P2-10 | 错误分类过粗：400/404/422/5xx 合并为「服务端错误」，SSE error 块无状态码 | `AiUiCommon.kt:60-70`；`AiApi.kt:479, 1209` | 按状态码细分 400/404/413/422/5xx；透传 SSE error 的 code/status |
| P2-11 | 重试不读 `Retry-After`，流读取阶段不重试，退避固定 400ms×attempt，默认重试次数 0 | `AiApi.kt:1177-1204` | 429 优先用 `Retry-After`；读取阶段可重试一次；评估默认重试 1 次 |

### 设置与备份

| 编号 | 发现 | 位置与证据 | 建议 |
| --- | --- | --- | --- |
| P2-12 | 设置/聊天恢复写回无事务回滚：主配置→MCP→搜索、会话→历史→当前会话分步写，中途失败留部分不一致状态 | `host/AiSettingsBackupSource.kt:129-133`；`host/AiChatBackupSource.kt:120-128`；`AiMcpSettings.kt:134-135` | 恢复前快照当前值，失败整体回滚；或逐项报告已写/未写 |

### MCP / 联网 / 本地工具

| 编号 | 发现 | 位置与证据 | 建议 |
| --- | --- | --- | --- |
| P2-13 | MCP 协议版本只认 `2025-03-26`、不向下协商；stdio 传输未实现（导入只进 skipped） | `AiMcpClient.kt:104, 391-405`；`AiMcpSettings.kt:37-40`；`AiMcpImport.kt:57-61` | 初始化响应按旧版回落或明确报版本不兼容；导入时对 stdio 条目给出明确不支持文案 |
| P2-14 | 外部 MCP 请求未关闭自动重定向，跳转目标不复验，自定义头可能被带到跨站目标 | `AiMcpClient.kt:165-169, 462-473, 663-675` | `followRedirects(false)` 逐跳复验；跨 host 清空自定义头（参考 `AiWebSearch.fetchHtml:473-476`） |
| P2-15 | 网页/API 响应固定按 UTF-8 解码，不识别 `Content-Type` 字符集与 HTML `<meta charset>`，GBK/GB2312 页面乱码（**推测**需复测） | `AiWebUrlGuard.kt:117-138`；`AiWebSearch.kt:496`；`AiWebController.kt:435-452` | 解析 charset，缺失回退 meta，再回退 UTF-8；截断按字符边界 |
| P2-16 | 酷安 API 响应整包 `body.string()` 进内存，无原始字节上限（图片路径有 15MB 上限） | `CoolapkHttpClient.kt:540-543` | 参照 `readImageBody` 做有界分段读取（1–2MB） |
| P2-17 | 本地 MCP 请求头/请求体读取 deadline 仅循环内检查，慢滴连接可长期占用 worker 线程 | `LocalMcpServer.kt:412-427, 453-463` | 每次 read 前比对 deadline；请求体分配总时长预算 |

### 构建、测试与 UI 规范

| 编号 | 发现 | 位置与证据 | 建议 |
| --- | --- | --- | --- |
| P2-18 | Release R8/序列化保留覆盖不足：keep 仅保留 `**$* implements KSerializer` 成员，未显式保留 `@Serializable` 类及 companion，无发布包序列化回归（**未验证**是否实际破坏） | `app/proguard-rules.pro:22, 25`；`app/build.gradle.kts:116-120`（release `minifyEnabled=true`） | 补 `@Serializable` 相关 keep，R8 mapping 核对；加旧会话/备份在 minify 包的恢复回归 |
| P2-19 | Miuix 分支普遍使用 Material Icons（`Icons.Rounded.*`），与 AGENTS.md 铁律 1「Miuix 分支用 MiuixIcons」冲突；10 个文件（`AiChatMiuix.kt:91-102` 24 处、`AiHomeCardMiuix.kt`、`AiComposerQuickBarMiuix.kt`、`AiTurnBlockMiuix.kt`、`AiSettingsSectionsMiuix.kt` 等）。注意 app 既有 miuix 页面同样使用 Material Icons，**需先定调**再批量替换 | 见 `part-5-ui.md` P2-1 清单 | 统一口径：要么补齐 `MiuixIcons.Symbol`，要么放宽铁律文本并同步 |
| P2-20 | 聊天空欢迎页滚动开关双主题不对称：M3 `userScrollEnabled = state.messages.isNotEmpty()`，Miuix `LazyColumn` 未限制，空页可拖拽回弹 | `AiChatMaterial.kt:394`；`AiChatMiuix.kt:445-468` | Miuix 侧补齐同样限制 |
| P2-21 | MCP 新增表单「传输方式」行双主题不对称：M3 有仅含单选项的死控件，Miuix 整行缺失（行为中性，模型默认 STREAMABLE_HTTP） | `AiToolsSettingsSection.kt:508-529`；`AiSettingsSectionsMiuix.kt:1081-1098` | 两侧都删掉死选择器，或两侧都补同构行 |
| P2-22 | Miuix 分支圆角形状混用 `RoundedCornerShape`+`clip`，可点击卡片/气泡/输入框未走 squircle 修饰符（10 个文件：`AiChatMiuix.kt` 16 处、`AiHomeCardMiuix.kt` 9 处、`AiTurnBlockMiuix.kt` 5 处等） | 见 `part-5-ui.md` P2-4 清单；对照已用 squircle 的 `AiModuleFlashCardMiuix.kt` | Miuix 侧可点击表面换 `squircleBackground/Border/Clip`，M3 不动 |

说明：分卷 7 的「15 个 host 控制器无单测」已并入 P1-4。

---

## 四、P3（打磨与加固，按域归并）

### 安全（5）
1. 命令包装层（`sh -c`/`su -c`/`eval`）深度上限 3，超限内层不再做危险规则扫描 — `AiCommandGate.kt:44, 107-121`
2. 「本轮始终允许」缓存授权命中时不复校权限指纹（仅本请求生命周期） — `AiChatViewModel.kt:2103-2106, 1836-1843`
3. 备份归档脱敏只覆盖一层 JSON，嵌套凭据键未剥离 — `host/AiBackupCodec.kt:360-376`
4. URL 校验未覆盖十进制/八进制/十六进制 IP 字面量（与 `ModuleFlashGuards.kt:68-97` 口径不一） — `AiWebUrlGuard.kt:33-44`
5. 聊天导出可能夹带用户粘贴的敏感信息（自动备份已排除会话目录，手动导出原文带出） — `host/AiChatBackupSource.kt:187-191`

### 工具与契约（4）
6. `settings_write` 描述写「需要 root」，实际仅 `builtin_zygisk` 需要 — `SettingsToolGroup.kt:54-55` vs `:119`
7. `settings_write` 未知键判定靠 `contains("not a writable setting")` 文案匹配，宿主改文案即失效 — `SettingsToolGroup.kt:122-123`
8. 模块仓库安装无 SHA-256 校验（与 UI 同口径的已知取舍） — `host/AiModuleController.kt:30-35, 81-146`
9. 刷入本地路径静态扫描可被伪装绕过（扫描器已声明残留风险） — `host/ModuleFlashScanner.kt:120-128`

### 运行时（7）
10. 附件协程未校验会话/代数，选图后切会话可能写进新会话输入 — `AiChatViewModel.kt:1239-1273, 1283-1323`
11. 会话文件损坏后无隔离/备份，条目从列表消失 — `AiSessionStore.kt:251-255, 550-560`
12. 恢复与在途保存的窄窗竞态（旧快照可能被判 stale 丢弃） — `AiSessionStore.kt:467-474, 287-308`
13. 队列/重发/编辑重发的附件仅内存态，进程重建后丢失 — `AiChatViewModel.kt:1457-1461, 1477-1482`
14. 无自定义代理/自定义证书入口 — `AiApi.kt:168-176`
15. OpenAI 请求固定 `max_tokens`，未按 o-series 切 `max_completion_tokens` — `AiApi.kt:363`
16. `ask_user` 提问卡等待无超时，依赖 stop/取消收尾 — `AiChatViewModel.kt:2033-2070`

### 设置/备份/导入（4）
17. `AiMcpSettings` 落盘失败仍刷新内存缓存，进程内与磁盘不一致 — `AiMcpSettings.kt:132-137`
18. 死配置键 `title_effort`：写入但加载硬编码 `OFF` 不读 — `AiSettings.kt:730, 628`
19. 归档版本严格 `== 1`，无向前/向后兼容，解析失败静默回落 — `host/AiBackupCodec.kt:106-108, 145-147`
20. MCP 导入 JSON 未预检请求头名/CRLF，错误推迟到请求期 — `AiMcpImport.kt:98-106`

### UI（7）
21. 硬编码可见文案/占位符：`https://example.com/mcp`、`"Streamable HTTP"`、中文「默认」、`QwenWork 标准/高级` — `AiPlusAddMcpMaterial.kt:208`、`AiToolsSettingsSection.kt:512, 534`、`AiSettings.kt:820, 843`、`AiQuickControls.kt:55-56`
22. 死导入/死参数：`AiQuestionPanelMiuix.kt:45` 未用 `TextField` 导入；`AiChatMaterial.kt:2188-2189` 的 `suggestions` 形参未使用
23. 长 turn 整条打包进单个 `LazyColumn` item，回收/重组粒度粗 — `AiChatMiuix.kt:505-525`、`AiChatMaterial.kt:495-520`
24. `AiLoadingIndicator` 滚出视口后仍在无限循环动画 — `AiLoadingIndicator.kt:88-114`
25. 无障碍：预览图片与个别功能图标 `contentDescription = null` — `AiImagePreview.kt:46, 79, 131`、`AiChatMiuix.kt:2145`
26. M3 分支直接依赖 miuix 模糊引擎（非组件，边界观察项） — `AiChatMaterial.kt:168-173, 318, 348, 526, 700`
27. 设置页双主题均为 `Column + verticalScroll`，未用 `LazyColumn`（与 app 既有设置页一致） — `AiSettingsScreen.kt:381-388, 552-563`

### MCP / 联网 / 本地工具（10）
28. MCP HTTP 404 一律判为会话过期，端点不存在也会多一次重握手 — `AiMcpClient.kt:753, 358-387`
29. MCP SSE 两道字节上限按 UTF-16 `String.length` 计数，多字节字符低估 — `AiMcpClient.kt:575, 604`
30. MCP 会话缓存 check-then-act 竞态，并发过期可能重复握手 — `AiMcpClient.kt:363-376`
31. MCP 导入持久化 id 用 32 位 `String.hashCode()`，理论碰撞 — `AiMcpImport.kt:78`
32. 搜索结果未按 URL 去重 — `AiWebSearch.kt:564-579`
33. 搜索结果条数口径不一致：控制器允许 10、工具可传 10、服务商封顶 5 — `AiTools.kt:503`、`AiWebSearch.kt:102, 169`、`AiWebController.kt:76, 110`
34. 酷安本地网页抓取白名单只按主机名字面判断，不解析 DNS — `local/tools/CoolapkMiscTools.kt:642-663`
35. 本地 MCP 工具超时 `future.cancel(true)` 后，阻塞式 IO（root shell/OkHttp）未必及时响应中断 — `LocalMcpProtocol.kt:193-200`
36. `LibauthBlob` 内存缓存双检无锁，并发首次加载可能重复提取 — `local/crypto/LibauthBlob.kt:94-131`
37. `AiWebController` 的 GitHub/web 客户端缺独立 `callTimeout`，仅靠 readTimeout 30s 兜底 — `AiWebController.kt:82-85, 435-452`

### 测试工程与文档（5）
38. 测试依赖偏薄：仅 junit + org.json，无 `coroutines-test`/`mockk`/Robolectric — `app/build.gradle.kts:389-390`
39. `docs/ai-integration.md:78` 工具表漏 `module_flash_status`；`docs/ai-shell-sync.md:51` 工具名 `mcp_list_tools/mcp_call_tool` 过时
40. 历史计划文档行号锚点漂移：`docs/AI_MODULE_FLASH_PLAN.md:147, 151` 指向已不存在的 `ai/src/.../strings.xml` 行号
41. 指南中文正文长度断言 200–400，当前最长 399（余量 1 字符） — `app/src/test/java/com/sukisu/ultra/ai/AssistantGuideTest.kt:82-83`
42. 部分断言与提示词固定短语耦合（`"Safe mode"`、`"Jailbreak"` 等） — `AiPermissionsTest.kt:83-97`（同类见 `AiCapabilityPromptTest`）

---

## 五、已核对无问题项（摘要）

- **授权模型**：21 个 `AiCapability` 枚举与 `AiCapabilityRegistry` 一一对应，无悬空能力、无危险工具缺能力；危险能力默认关闭；`requireCapability → requireRoot → confirm` 顺序在 10 个新工具组一致；root 临时授权按请求隔离；`run_shell` 强制 `allowRemember = false`。
- **加密与备份**：API Key / providers / 搜索 Key / MCP 头 / 内置 MCP token / 酷安凭据均为 Keystore AES/GCM 或 `AiSecureStore` 密文；敏感 prefs 与 `ai_sessions/`、`coolapk_auth_blob.bin*` 在云备份与换机传输两段均排除；AI 自有备份默认 `includeSecrets=false`，恢复时空密钥回填本机值，24 个能力位 + 两个特性集合锁本机并有反射测试钉住；归档解压有界；分享出口白名单只含对话正文/标题/品牌，不含设备信息、密钥、模型名、其他会话。
- **网络边界**：网页 URL guard 拦截回环/私网/链路本地/CGNAT，重定向逐跳校验（最多 5 跳）；本地 MCP 只绑 `127.0.0.1`、token 用 `SecureRandom` 生成、`MessageDigest.isEqual` 常量时间比较、鉴权在读 body 之前、连接/线程/队列均有上限；远端 MCP `validUrl` 正式包仅 https；酷安客户端只接受相对路径、图片下载逐跳验域名 + 15MB 上限；TLS 全部系统默认信任链；未发现硬编码密钥或 `java.util.Random` 用于安全凭据；AI 相关组件 `exported=false`。
- **运行时正确性**：会话切换/删除/停止生成有 `historyGeneration`/`sendToken`/`restoreGeneration` 代数闸门；会话文件 tmp+rename 原子写与串行队列；序列化新字段带默认值 `ignoreUnknownKeys`；标题生成失败降级 `null`；附件有数量/大小上限；审批/root/文件选择均有超时兜底；流式增量 50/100ms 合并；无 `GlobalScope`；`context` 为 Application 不泄漏 Activity。
- **契约与国际化**：能力 label/summary/risk 中英文 resource 齐备；指南 36 条 covers 工具全部闭合、中英文键集 828↔828 对齐、占位符仅 1 处有意重排（`ai_provider_test_hint`，调用方传参正确）；目录 Push/parameterized/豁免路由与 `Routes.kt` 一致；6 个 `AiSettingsTarget` 全部可解析；`foldedAnchors` 豁免项均有效；无 `@Ignore/@Disabled`。
- **双主题结构**：聊天/欢迎/能力卡/附件行/快捷条/提问面板/MCP 表单/刷入卡/供应商弹窗/分享弹窗均成对实现，交互角色两侧无遗漏；状态统一 `collectAsStateWithLifecycle`；未散落 `Color(0xFF…)`；Miuix 未引 material3 组件、M3 未引 miuix 组件（模糊引擎除外）；IME/inset 与生命周期清理两侧一致。
- **测试**：本次运行 AI 过滤测试 **348/348 通过**，0 跳过；断言抽查无空转。

### 待产品确认（不计缺陷）
- `allowWebAccess`、`toolCalling` 默认 `true`（`AiCapabilityRegistry.kt:129, 142` 为只读/运行开关），与规范「除只读域默认关闭」不冲突，但 `toolCalling` 默认开是否符合预期建议确认。
- Miuix 图标集口径（AGENTS.md 铁律 vs app 既有页面写法）需先定调，见 P2-19。

---

## 六、未验证 / 残留风险

1. **运行期未验证**：DNS 重绑定可利用性、自动备份是否实际拷贝 `ai_assistant.xml`（各 OEM 策略不同）、Ollama 流式 tool_call 分片、GBK 页面乱码、酷安大响应内存表现、慢滴连接占用、R8 后序列化兼容性——均标「推测/未验证」，需真机或发布包复核。
2. **未覆盖文件**：`AiBackupController.kt`（66KB）写路径仅抽查；`AiExtensionsController.kt`、`AiThemeController.kt`、`AiColumnController.kt`、`AiShareImage.kt` Canvas 排版、`AiMarkdown*` 内部渲染、`AiMcpServerDetail.kt` M3 交互、`Coolapk*` 数据层细节未逐行通读；备份框架引擎（`BackupEngine`/`BackupRepository`）事务与并发不在本次范围。
3. **未审计**：酷安加密算法（bcrypt/V3 令牌/libauth blob）仅核对并发与资源释放，未逐行验证与参考实现一致性；第三方库已知漏洞未做版本比对。
4. **本次未编译/装机**：按项目偏好费时构建走 GitHub Actions；UI 观感、滚动/键盘/折叠屏/大字体需真机两套主题各走一遍。

---

## 七、建议修复顺序

1. **立刻（P1-1 / P1-2 / P1-3）**：补 14 处 `force=true`（顺手 `allowRemember=false`）；把 `advancedOptionsJson` 迁入加密存储或排除 `ai_assistant.xml` 云备份；恢复侧校验外联目标 + 确认页展示端点/提示词。
2. **同批（P1-5）**：修 `AGENTS.md` 第 5 节与 `docs/ai-integration.md` / `ai-shell-sync.md` / `AI_MODULE_FLASH_PLAN.md` 的路径、命令、工具表。
3. **近期（P2）**：收敛 `network_security_config.xml` 明文范围并拦截公网 `http://`；扩命令网关黑名单 + 只读路径降级；MCP 关闭自动重定向并逐跳复验；主线程会话读取下沉 IO；`ask_user` 轮次上限；恢复写回回滚；补 `AiSessionStore`/`AiChatViewModel`/`ModuleFlashManager` 核心单测；定调 Miuix 图标/圆角规范后统一。
4. **排期（P3）**：按分卷清单逐项打磨。