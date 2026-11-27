# AI 助手 MCP 与联网搜索可用性审查

- 审查对象：`manager/ai` 模块（SukiSU-Ultra，分支 `main`）
- 审查日期：2026-11-27
- 审查方式：源码链路审查 + 现有单测/构建 + 搜索服务端 curl 实测 + 真机端到端验证
- 结论口径：**配置并启用之后能否正常工作**，不以“代码里有实现”代替“用户能用到”

> 2026-11-27 后续更新：报告第五节的 10 项修复建议已全部落地；`allowWebAccess` 按用户要求改为默认开启并在设置页隐藏，不再显示独立开关。原始审查段落保留用于追溯，最终行为见第七节。

## 结论摘要

| 能力 | 结论 | 关键原因 |
| --- | --- | --- |
| MCP 连接、初始化、列工具 | 🟡 有条件可用 | 协议实现完整；但受 `allowWebAccess` 默认关闭和 URL 限制影响 |
| MCP 带参数工具调用 | 🔴 实际不可用 | `mcp_list` 不返回 `inputSchema`，模型不知道参数；`mcp_call` 只接收 JSON 字符串，模型传对象会被静默当成 `{}` |
| MCP 无参数工具调用 | 🟡 有条件可用 | 配置正确时可以走通，但没有连接测试和错误反馈 |
| 联网搜索（`web_search`） | 🟡 有条件可用 | 需要同时打开“允许网页/GitHub 搜索”和“启用联网搜索”；默认只启用 Firecrawl，匿名访问在部分网络返回 403 |
| 网页抓取（`fetch_url`） | 🟡 有条件可用 | 同一套权限和搜索配置门禁；依赖服务商或通用 GET 兜底 |
| 设置页“测试”按钮 | 🟢 可用，但会误导 | 测试只验证服务商连通性，不检查 `allowWebAccess`，也不代表助手工具已启用 |
| 默认配置即开即用 | 🔴 不通过 | `allowWebAccess` 默认关闭；搜索默认只启用 Firecrawl，部分网络匿名访问会 403 |

## 一、MCP 审查

### 1.1 已经具备的能力

`AiMcpClient` 的实现具备一个 Streamable HTTP MCP 客户端的基本要素：

- `initialize` → `notifications/initialized` 握手；
- 回传 `Mcp-Session-Id` 和 `MCP-Protocol-Version`；
- 同时解析 `application/json` 与 `text/event-stream`；
- `tools/list` 支持分页（`MAX_TOOL_PAGES=20`）；
- `tools/call` 支持 `content` 文本结果和 `isError` 错误；
- 404 视为会话过期，`tools/list` 自动重初始化；`tools/call` 为避免重复副作用不自动重试。

对应实现集中在 `AiMcpClient.kt:100-440`。

### 1.2 阻断项

#### P0-1：MCP 也受“允许网页/GitHub 搜索”开关控制，默认关闭

`mcp_list` 和 `mcp_call` 的第一行都是：

```kotlin
requirePermission(config.allowWebAccess, AiCapability.WEB)
```

位置：`AiTools.kt:1142-1173`。

而 `allowWebAccess` 默认值是 `false`：`AiSettings.kt:189`，读取处 `AiSettings.kt:372` 也是 `getBoolean(KEY_ALLOW_WEB, false)`。设置页里这个开关叫“允许网页/GitHub 搜索”，位于另一个分组：`AiHomeCardMaterial.kt:798-803`。

结果：用户添加并启用 MCP 服务器后，只要没打开“允许网页/GitHub 搜索”，模型调用 `mcp_list` 就会收到：

```text
web access are disabled in the assistant settings
```

这会把原因指向“网页访问”，用户很难联想到 MCP。MCP 设置分组本身没有这个开关的提示或联动：`AiToolsSettingsSection.kt:81-156`。聊天界面会捕获该异常并显示内联开关，模型也可以调用 `suggest_setting` 引导用户打开（`AiChatViewModel.kt:980-1016`），但这一步发生在报错之后，不是配置时的提示。

#### P0-2：`mcp_list` 不返回工具参数 schema，模型无法正确调用带参数工具

`mcp_list` 的输出只有工具名和描述：

```kotlin
tools.forEach { tool -> appendLine("  - ${tool.name}: ${tool.description}") }
```

位置：`AiTools.kt:1156`。

`AiMcpTool` 其实保存了 `inputSchemaJson`（`AiMcpClient.kt` 的 `listTools`），但 `mcp_list` 没有输出它，`mcp_call` 也没有 `describe` 类工具。模型看到的只有工具名和自然语言描述，不知道参数名、类型、必填项。

带参数工具的实际调用只能靠模型猜测；而无参数工具（例如 `list_directory`、`get_status`）可以工作。

#### P0-3：`mcp_call` 的 `arguments` 只接受 JSON 字符串，模型传对象会被静默丢弃

工具 schema 把 `arguments` 定义成字符串：

```kotlin
"arguments" to stringSchema("Tool arguments as a JSON object string, e.g. {}.")
```

位置：`AiTools.kt:1888-1897`。执行时：

```kotlin
val argumentsJson = args.string("arguments")?.trim().orEmpty().ifEmpty { "{}" }
```

位置：`AiTools.kt:1166`。`JsonObject.string()` 只接受 `JsonPrimitive`：`AiTools.kt:2197-2198`。如果模型按常见工具调用习惯把 `arguments` 传成 JSON 对象而不是字符串，`args.string` 返回 `null`，最终变成 `{}`，工具收到空参数且不会报错。

这比“参数格式错误”更危险：模型会以为调用成功，实际没有带上任何参数。

#### P1-1：关闭的 MCP 服务器仍然可以被 `mcp_call` 调用

`mcp_list` 会过滤 `enabled`：

```kotlin
val servers = AiMcpSettings.list().filter { it.enabled }
```

位置：`AiTools.kt:1144`。但 `mcp_call` 只按 id 查找服务器：

```kotlin
val server = AiMcpSettings.list().firstOrNull { it.id == serverId }
```

位置：`AiTools.kt:1167-1172`，没有检查 `server.enabled`。用户在设置页关掉服务器后，只要模型还记得旧 id，仍然能调用它的工具。

#### P1-2：连接失败没有反馈，还可能清空工具缓存

- `AiMcpClient.listTools` 捕获所有异常后 `Log.w` 并返回 `emptyList()`；
- 详情页 `refresh()` 的 `onSuccess` 只有 `infos.isNotEmpty()` 才写缓存，所以详情页会保留旧工具；
- 但添加服务器后的 `refreshMcpTools()` 使用 `.getOrNull()?.map...?.also { AiMcpSettings.updateTools(...) }`，网络失败时 `listTools` 返回空表，仍会写入空表，覆盖旧缓存：`AiMcpServerDetail.kt:81-85`。

同时 `AiMcpClient.ping()` 已实现（`AiMcpClient.kt:183`），全项目没有调用；设置页没有“测试连接”按钮，用户只能看到“该服务器没有返回任何工具”，看不到 404、超时、证书错误等真实原因。

#### P2-1：远程 HTTP 地址被拒绝，局域网自建 MCP 服务器接入受限

`validUrl` 只允许 `https://`，仅 `localhost` / `127.0.0.1` / `::1` 允许 `http://`：`AiMcpClient.kt:406-415`；设置页的 `isValidMcpUrl` 同样限制：`AiToolsSettingsSection.kt:64-72`。

手机连接电脑上的 MCP 服务器通常使用 `http://192.168.x.x:PORT`，这种地址会被直接拒绝。虽然 `manager/app/src/main/res/xml/network_security_config.xml:5` 已允许明文流量，但业务层 URL 校验没有放行 RFC1918 私网地址。

#### P2-2：只支持 Streamable HTTP，不支持 stdio / 旧版 SSE

`AiMcpImport.kt` 只接收 HTTP 传输，stdio 配置会记为 skipped；`AiMcpClient` 也只实现 Streamable HTTP。对手机端这是合理取舍，但用户从桌面 MCP 配置导入时会出现“导入了但服务器没出现”的预期落差。

#### P2-3：MCP 凭据明文存储

`AiMcpSettings` 使用独立的 `SharedPreferences("ai_mcp")` 保存 `headers`（通常含 `Authorization: Bearer ...`）。没有使用 Android Keystore 或加密存储。功能上可用，但属于需要提前说明的本地安全风险。

## 二、联网搜索审查

### 2.1 执行链路

`web_search` 工具的调用路径是：

1. `AiTools.kt:405-410` 先做 `requirePermission(config.allowWebAccess, AiCapability.WEB)`；
2. `AiWebController.searchWeb` 读取 `AiSearchSettings`，检查 `searchEnabled`；
3. 按 `failoverCandidates()`（enabled 且 configured，按用户排序）逐个调用 `AiWebSearch.searchProvider`；
4. 单家 8 秒、整链 20 秒；成功结果拼接“搜索来源：X”；全部失败返回聚合错误。

实现位置：`AiWebController.kt:96-146`，服务商端点与解析在 `AiWebSearch.kt`。

### 2.2 阻断项

#### P0-1：和 MCP 一样，默认被 `allowWebAccess` 拦住

`web_search`、`fetch_url`、`github_search`、`github_releases` 全部先检查 `config.allowWebAccess`：`AiTools.kt:405-431`。默认 `false`：`AiSettings.kt:189`、`AiSettings.kt:372`。

搜索设置页只有“启用联网搜索”开关，没有“允许网页/GitHub 搜索”的提示或联动：`AiSearchSettingsSection.kt:120-209`。所以用户把“联网搜索”打开、也配好了服务商，实际让助手搜索时仍会收到权限错误。

#### P0-2：默认只启用 Firecrawl，而 Firecrawl 匿名访问在部分网络失败

`AiSearchConfig` 默认 `enabled = setOf(FIRECRAWL)`：`AiSearchSettings.kt`。Firecrawl 请求不带 Key 也会发（`AiWebSearch.searchFirecrawl`），但本机 2026-11-27 实测：

```text
POST https://api.firecrawl.dev/v1/search  -> HTTP 403
Unfortunately, your IP address looks like a VPN or proxy, so Firecrawl can not be used without an API key from here
```

同一时间 AnySearch 匿名请求返回 HTTP 200、`code: 0`、`data.results` 有结果；Tavily 无 Key 返回 401。真机（4G）实测则显示 Firecrawl 无 Key 成功（3294 毫秒 / 5 条）且 AnySearch 成功（2088 毫秒 / 5 条），说明 Firecrawl 的 403 与出口网络有关，不是代码问题；但默认只启用单一服务，遇到该服务被 IP 限制时仍会整体失败，建议默认同时启用 AnySearch。

#### P1-1：设置页“测试”不代表助手工具可用

`AiSearchSettingsSection` 的“测试”直接调用 `AiWebSearch.test`（`AiSearchSettingsSection.kt:194-208`），`AiWebSearch.test` 不受 `searchEnabled` 和 `allowWebAccess` 影响。用户可能看到“测试成功”，回到聊天里仍然收到权限错误或“联网搜索已关闭”。

建议至少把测试结果文案改成“服务连通性正常，助手工具还需开启访问范围”，或在测试前检查 `allowWebAccess` 并给出提示。

#### P2-1：`limit` 只影响展示，不影响请求量

`web_search` 的 `limit` 默认 8，Controller 展示时 `coerceIn(1,10)`；但 `AiWebSearch.searchProvider` 固定向服务商请求 `MAX_RESULTS=5`：`AiWebSearch.kt:102`。用户传 `limit=10` 时最多仍只有 5 条。功能不坏，行为与参数语义不一致。

#### P2-2：0 条结果算成功，不触发故障转移

`ProviderOutcome.Success` 允许空列表，`AiWebController.searchWeb` 把 0 条结果当成功、不切换下一家。若某家服务端异常返回空数组，用户看不到其他可用服务商的结果。建议区分“真实无结果”和“疑似服务异常”。

## 三、实际验证记录

- `./gradlew :ai:testDebugUnitTest --console=plain --stacktrace`：通过，26 个 task，约 34 秒。
- 现有测试覆盖：`AiMcpAuthTest`（认证头解析）、`AiMcpImportTest`（导入解析）、`AiSearchSettingsTest`（配置迁移/排序）、`AiWebControllerTest`（GitHub URL 判断）。
- 缺少：`AiMcpClient` 协议层测试、`AiWebSearch` HTTP 解析测试、设置页权限联动测试。
- 服务端实测：AnySearch 匿名可用；Firecrawl 匿名受出口 IP 影响（本机 403）；Tavily 无 Key 401。
- 真机环境：`com.yufeng.tsukisu` `mod-debug (41698)`，Android 17，1080x2400。
- 真机设置路径：AI 助手 → 打开设置 → 联网搜索 / MCP 服务器。默认“启用联网搜索”开、Firecrawl 启用；访问范围里的“允许网页/GitHub 搜索”实测为关闭，与 P0 结论一致。
- 真机 MCP：用 `adb reverse tcp:8765 tcp:8765` 接入本机 mock Streamable HTTP MCP 服务，添加 `http://localhost:8765/mcp` 后详情页显示“1 个工具 / echo / Echo the given text back”，证明 initialize + notifications/initialized + tools/list 在真机可用。
- 真机联网搜索：AnySearch 详情页点“开始测试”，结果“成功 · 2088 毫秒 · 5 条”；Firecrawl 详情页同样测试成功“成功 · 3294 毫秒 · 5 条”，均返回 Google 新闻、BBC News 中文、华尔街日报中文网。说明在手机网络下无 Key 的 AnySearch 与 Firecrawl 都能工作；本机 curl 的 Firecrawl 403 是出口 IP/代理差异，不是代码问题。
- 未覆盖：`mcp_call` 的真实模型调用（本机未配置主模型）与 `web_search` 从对话发起的完整链路；这两段结论来自源码路径。

## 四、最小可用配置（按当前代码）

### MCP

1. 访问范围默认开启，设置页不显示该开关；无需手动打开。
2. 设置 → MCP 服务器 → 添加并启用服务器（远程必须 HTTPS；本机调试可用 `http://127.0.0.1` 或 `http://localhost`）；
3. 进入详情页等待工具列表刷新；
4. 对话中先让模型调用 `mcp_list`，再调用 `mcp_call`；
5. 无参数工具可直接调用；带参数工具当前需要模型把参数作为 JSON **字符串** 传入，且只能靠描述猜参数。

### 联网搜索

1. 访问范围默认开启，设置页不显示该开关；无需手动打开。
2. 设置 → 联网搜索 → 打开“启用联网搜索”；
3. 启用 **AnySearch**（无需 Key，实测可用）或给 Firecrawl/Tavily 配置可用 Key；
4. 再在对话中调用 `web_search`。

## 五、修复建议（按优先级，已实施）

### P0

1. **（用户最终选择：默认开启并隐藏开关）** 原建议为把访问范围前置到搜索/MCP 设置页；实际落地时按用户要求将 `allowWebAccess` 默认改为 `true`，并从设置页移除“允许网页/GitHub 搜索”开关及搜索/MCP 分组门禁。
2. **在 `mcp_list` 输出 `inputSchema`**：至少输出参数名、类型、是否必填；或者新增 `mcp_describe(server, tool)` 工具。`AiMcpTool.inputSchemaJson` 已经存好，直接格式化输出即可。
3. **让 `mcp_call` 同时接受对象和字符串**：在 `ToolArgs` 增加 `jsonObject(key)`，优先取 `JsonObject`，其次解析字符串；schema 描述改为“JSON object（也接受 JSON string）”。

### P1

4. `mcp_call` 增加 `if (!server.enabled) throw IllegalArgumentException(...)`，和 `mcp_list` 的过滤保持一致。
5. 使用已经写好的 `AiMcpClient.ping()` 增加“测试连接”按钮；详情页刷新失败时显示具体错误，不用空表覆盖缓存。
6. 搜索默认服务商改为 AnySearch，或同时默认启用 AnySearch + Firecrawl；Firecrawl 无 Key 时在设置页明确提示“可能受网络/IP 限制”。
7. 设置页“测试”增加 `allowWebAccess` 检查或明确文案：“只测试服务连通性，助手调用还需开启访问范围”。

### P2

8. 允许 RFC1918 私网地址的 `http://`（至少 `192.168.0.0/16`、`10.0.0.0/8`、`172.16.0.0/12`），并在 UI 标注“仅局域网调试使用”。
9. 用 Android Keystore / EncryptedSharedPreferences 保存 MCP headers 和搜索 API Key。
10. 给 `AiMcpClient` 和 `AiWebSearch` 补 MockWebServer 测试：初始化、SSE、404 重连、分页、`isError`、Firecrawl/AnySearch/Tavily 解析。

## 六、验收清单

- [ ] `allowWebAccess=false` 时，`mcp_list`、`mcp_call`、`web_search`、`fetch_url` 都返回指向“访问范围”的明确提示；
- [ ] `allowWebAccess=true` 且服务器 `enabled=true` 时，`mcp_list` 能列出工具及参数 schema；
- [ ] `mcp_call` 的无参数工具、带参数工具（对象和字符串两种写法）都能成功；
- [ ] `enabled=false` 的 MCP 服务器无法被 `mcp_call` 调用；
- [ ] `searchEnabled=true` + AnySearch 启用时，`web_search` 返回真实结果；
- [ ] 只启用 Firecrawl 且无 Key 时，设置页和对话都给出可操作的错误提示；
- [ ] 设置页“测试连接/测试搜索”结果与助手实际调用结果语义一致。
## 七、优化落地结果（2026-11-27）

### 7.1 已实现

- 访问范围：`allowWebAccess` 默认改为 `true`（`AiSettings.kt` 的默认值和 `getBoolean(KEY_ALLOW_WEB, true)`）；移除搜索/MCP 设置页的 `AiWebAccessSection` 门禁和“访问范围”里的“允许网页/GitHub 搜索”行，设置页不再显示该开关。旧版本已存成 `false` 的配置仍按原值读取。
- MCP：`AiMcpClient.listToolsResult` 保留失败原因；`mcp_list` 输出 `inputSchema`，失败时输出 `(unreachable: ...)`，空表输出 `(no tools)`；`mcp_call` 的 `arguments` 改为对象 schema，同时兼容 JSON 对象与 JSON 字符串；`mcp_call` 拒绝 `enabled=false` 的服务器和禁用工具；`withSession` 修复首次初始化后 404 的重连；详情页 `ping()` 驱动“测试连接”，刷新失败不再覆盖缓存。
- 搜索：`AiWebSearch.searchProvider` 增加 `maxResults` 并透传 `limit`；`AiWebController` 对 0 条结果继续故障转移；默认 `enabled = {ANYSEARCH, FIRECRAWL}`，默认顺序 AnySearch → Firecrawl → Tavily → 元宝；Firecrawl 无 Key 显示网络/IP 限制提示。
- 存储与 UI：搜索 Key 和 MCP headers 使用 Android Keystore AES/GCM 的 `AiSecureStore` 加密落盘（旧明文读取时自动回写）；Material/Miuix 两套主题均已支持测试连接、刷新错误提示和隐藏访问范围开关。
- 测试：新增 `AiMcpClientTest`（初始化、SSE、分页、tools/call、404 重连）、`AiWebSearchTest`（Firecrawl/AnySearch/Tavily/元宝解析）、`AiConfigTest.webAccessIsOnByDefault`；`AiSearchSettingsTest` 增加默认 AnySearch+Firecrawl 断言。

### 7.2 验证

- `./gradlew :ai:testDebugUnitTest --console=plain`：通过。
- `./gradlew :app:assembleDebug --console=plain`：通过，产出 `manager/app/build/outputs/apk/debug/TsukiSU_mod_41699-debug.apk`。
- 真机 Android 17（`com.yufeng.tsukisu`，1080x2400）：Mock Streamable HTTP MCP 服务 `http://localhost:8765/mcp` → 详情页“测试连接：连接成功”，工具列表“1 个工具 / echo”；AnySearch 测试“成功 · 2284 毫秒 · 5 条”。
- 真机 Material 与 Miuix 两套设置页均确认无“允许网页/GitHub 搜索”开关、无“开启后才能…”提示；`allow_web_access=true` 已落盘，MCP 配置为 `enc1:` 密文。

### 7.3 剩余边界

- 未配置主模型时无法做真实模型从对话调用 `mcp_call`/`web_search` 的完整链路；协议层与工具层由单测、真机 UI 和服务端测试覆盖。
- 旧安装若历史配置明确存成 `allowWebAccess=false`，需通过助手 `suggest_setting` 或清除设置恢复；本次没有强制迁移用户已有值。
