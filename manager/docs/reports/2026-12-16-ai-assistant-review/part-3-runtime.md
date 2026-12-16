# 分卷3 聊天核心运行时与网络流审查

> 只读审查，未修改任何源码。审查日期：2026-12-16。
> 仓库：`H:\sukisu\SukiSU-Ultra\manager`。AI 代码目录：`app/src/main/java/com/sukisu/ultra/ai/`。
> 参照实现（只读）：`manager/ref/rikkahub`；规范：`manager/AGENTS.md`、`docs/ai-integration.md`。

## 审查范围

本卷负责「聊天核心运行时 + 网络流 + 会话/模型数据模型」，覆盖以下文件：

| 文件 | 规模 | 审查重点 |
| --- | --- | --- |
| `AiChatViewModel.kt` | 2479 行 / 约 11.8 万字符 | 会话切换/新建/删除竞态、协程取消、状态覆盖、tool-call 循环终止、确认卡挂起/恢复/超时/取消、消息队列、进程重建恢复、泄漏、主线程阻塞 IO、生命周期/配置变更 |
| `AiApi.kt` | 1383 行 / 约 6.4 万字符 | 请求构建、SSE/NDJSON 解析（分块边界、JSON 拼接、tool_calls 增量、reasoning/thinking、usage）、OpenAI/Anthropic/Ollama 差异、超时/重试/取消、错误分类、多模态附件编码、参数传递 |
| `AiSessionStore.kt` | 551 行 | 序列化兼容、损坏文件恢复、并发读写、大小裁剪、恢复与在途保存竞态 |
| `AiTitleGenerator.kt` | 123 行 | 标题生成失败降级、请求参数、清洗 |
| `ModelCatalog.kt` | 548 行 | 目录缓存、损坏回退、provider/模型匹配归一化、跨目录合并 |
| `AiStreamingText.kt` | 73 行 | 流式显示状态在切会话/重生成时的对齐 |
| `AiImageController.kt` | 230 行 | 图片生成/编辑请求、响应大小限制、临时文件清理 |
| `AiSettings.kt` | 995 行 | 配置/会话/用量数据模型、序列化迁移、历史持久化 |
| `AiMessageQueue.kt` | 366 行 | 队列面板 UI（队列逻辑在 ViewModel） |

测试对照：`app/src/test/java/com/sukisu/ultra/ai/` 下的 `AiApiClientTest.kt`、`AiApiImageTest.kt`、`AiAttachmentPayloadTest.kt`、`ModelCatalogTest.kt` 等。

## 总体结论

- **未发现已确认的 P0（必现崩溃 / 数据丢失 / 严重错乱）**。会话切换、删除、停止生成、恢复写回的主路径都有代数（`historyGeneration` / `sendToken` / `restoreGeneration`）闸门，旧协程收尾不会覆盖新任务状态；持久化采用 tmp+rename 原子写与串行队列，序列化新字段均带默认值，兼容性处理到位。
- 主要风险集中在三类：**① 主线程磁盘/解码 IO**（会话缓存未命中时在主线程读 JSON，长历史下卡顿）；**② 工具调用循环的兜底不足**（纯提问轮次绕过 `maxToolRounds`；Ollama 流式工具调用未按 index 累加）；**③ 网络错误分类与重试偏粗**（400/404/422/5xx 合并为「服务端错误」，不读 `Retry-After`，流读取阶段不重试）。
- 现有单测只覆盖了三格式的请求体形状与基础流式文本/工具调用；**ViewModel 与 SessionStore 完全没有自动化测试**，竞态、队列续跑、持久化并发、取消语义均无回归保护（见「未覆盖/残留风险」）。
- 标注口径：**已确认**=代码可直接证实；**推测（需实机验证）**=依据协议与写法推断，触发条件需真机或抓包确认。

## 发现清单（按严重度降序）

### P2-1 【已确认】会话缓存未命中时在主线程读 JSON 并解码，长历史切换卡顿

- **file:line**：`AiSessionStore.kt:242-258`；主线程调用点：`AiChatViewModel.kt:596`（`switchSession`）、`:635`（`deleteSession`）、`:1455`（`regenerate` → `persistHistory`）、`:1476`（`editAndResend`）、`:1983`（`buildInitialMessages`）、`:1344`（`setSessionMcpEnabled`）、`:580`（`renameSession`）。

- **问题**：`load(id)` 缓存未命中时直接 `file.readText()` + `json.decodeFromString<AiSession>(...)`，整条路径没有 `withContext(Dispatchers.IO)`；而调用方多为主线程事件（切会话、删会话、重生成、编辑重发、首轮建上下文）。进程内 LRU 缓存只有 16 条（`AiSessionStore.kt:121` `CACHE_SESSIONS = 16`），会话数超过 16 后切换必然落到磁盘读 + JSON 解码。

- **证据摘录 / 调用链**：
  ```kotlin
  // AiSessionStore.kt:250-255
  val file = File(dir(), fileNameFor(id))
  val session = if (file.isFile) {
      runCatching { json.decodeFromString<AiSession>(file.readText()) }.getOrNull()
  } else { null } ?: legacySession(id) ?: return null
  ```
  `switchSession`（ViewModel:594-596）→ `endActiveRunForSessionChange()` → `persistHistory()` → `AiSessionStore.load(activeId)`（ViewModel:2500）；切到目标会话又 `AiSessionStore.load(id)`（:596）。
  注：ViewModel:2498 注释称「load 命中内存缓存……主线程非阻塞」，但未命中分支没有同样保护。

- **触发场景**：会话数 >16 后来回切换；冷启动首轮对话；单会话历史接近 500 条上限（`MAX_TURNS_PER_SESSION`）。

- **影响**：主线程做文件 IO 与大 JSON 解码，表现为切会话掉帧/短暂卡顿；极端长历史下存在 ANR 风险。

- **修复建议**：
  1. `load` 未命中路径改 IO 协程读取，解码结果回填缓存；ViewModel 侧切换会话先在 IO 载好目标会话再一次性 `_uiState.update`。
  2. 顺带下沉 `persistHistory` 在主线程拼 turns 列表的 `filter/map`（ViewModel:2455-2515），每轮收尾都在主线程跑一次长列表变换。

- **同类排查结果**：`AiSessionStore.save` 已把落盘任务丢进串行 IO 队列（`:287-309`）；`AiSettings.saveHistory` 走 prefs `apply()`（异步 binder），但编码长 JSON 仍在调用线程。除上述主路径外，未发现其它在主线程直接 `readText()`/`decodeFromString` 的会话读取点。

### P2-2 【已确认】ask_user 纯提问轮次绕过工具轮次上限，模型反复追问可使主循环不退出

- **file:line**：`AiChatViewModel.kt:1757-1765`（对照轮次上限 `AiAdvancedOptions.kt:27` `maxToolRounds = 24`）。

- **问题**：tool-call 循环里，`onlyQuestions = toolCalls.all { it.name == AiTools.ASK_USER_TOOL }`；只有 `!onlyQuestions` 时才累加 `actionRounds` 并检查 `>= maxToolRounds`。也就是说**连续多轮纯提问（ask_user）不受 `maxToolRounds` 约束**，外层 `while (true)`（:1606）没有任何兜底轮次上限。若模型倾向反复追问、或工具被误判成提问类，主循环会一直挂到用户手动点停止。

- **证据摘录**：
  ```kotlin
  // AiChatViewModel.kt:1757-1764
  val onlyQuestions = toolCalls.all { it.name == AiTools.ASK_USER_TOOL }
  if (!onlyQuestions) {
      if (actionRounds >= config.advancedOptions().maxToolRounds) {
          appendErrorMessage(aiContext.getString(R.string.ai_error_tool_rounds))
          return
      }
      actionRounds++
  }
  ```

- **触发场景**：模型连续多轮向用户澄清；MCP/本地工具被映射到提问入口；异常返回让模型误以为需要再问一次。

- **影响**：`isSending` 长时间挂起，后续队列暂停等待；耗电、占协程；用户不主动停止就不会收尾。

- **修复建议**：对提问轮次也设软上限（例如连续 N 轮 `ask_user` 后结束本轮并提示「已多次提问，可直接描述需求」）；或给整个 tool-call 循环加一个绝对轮次兜底（不论是否提问）。

- **同类排查结果**：其余工具轮次 `actionRounds` 递增与上限判断正确；`rejectedTools`（工具被 400/404/422 拒绝）只去工具重试一次（:1652-1665），不会无限重试。

### P2-3 【推测，需实机/抓包验证】Ollama 流式工具调用按消息追加、未按 index 累加，分片参数会产生重复/残缺 tool_call

- **file:line**：`AiApi.kt:751-763`；对照 OpenAI 索引累加 `:498-514`、Anthropic 索引累加 `:1025-1058`。

- **问题**：Ollama 流解析里每条 NDJSON 消息都 `calls += AiToolCall(...)`，参数分片仅靠 `distinctBy { it.name to it.arguments }`（:772）去重——只能去掉**完全相同**的分片。如果网关把工具 arguments 拆成多个 chunk 下发，会得到多条残缺调用；若网关重复发送整段参数，去重也未必命中。OpenAI/Anthropic 路径都用 `MutableToolCall` + `StringBuilder` 按 index 累加，Ollama 路径与两者不一致。

- **证据摘录**：
  ```kotlin
  // AiApi.kt:751-763
  message?.arr("tool_calls")?.forEach { element ->
      val call = element as? JsonObject ?: return@forEach
      val fn = call.obj("function") ?: return@forEach
      val name = fn.str("name").orEmpty()
      if (name.isNotBlank()) {
          calls += AiToolCall(
              id = call.str("id")?.takeIf { it.isNotBlank() } ?: "tool_${calls.size}",
              name = name,
              arguments = fn["arguments"]?.toString() ?: "{}",
          )
      }
  }
  ```

- **触发场景**：Ollama 或兼容网关（vLLM / 本地 llama.cpp 等）流式返回工具参数分片；同一工具调用跨多条消息。

- **影响**：工具入参 JSON 残缺 → 工具执行报错或误操作；残缺/重复调用进入多轮上下文，造成对话错乱。

- **修复建议**：与 OpenAI 路径对齐，按 `index`/工具 id 累加 `MutableToolCall`，参数用 `StringBuilder.append` 拼接；非流式 Ollama（:793-803）直接取整条 arguments，无分片问题，可不动。

- **同类排查结果**：OpenAI 流的 `arguments` 分片累加（:507-512）、Anthropic `input_json_delta` 累加（:1055-1058）写法正确；遗留风险仅在 Ollama 流式分支。

### P2-4 【已确认】错误分类过粗：400/404/422/5xx 全部归为「服务端错误」，SSE 错误块缺状态码

- **file:line**：`AiUiCommon.kt:60-70`；错误抛出点 `AiApi.kt:479`（SSE error 块）、`:1209`（非 2xx 响应）。

- **问题**：异常翻译只细分了 401/403（未授权）、429（限流），其余一律 `network_server_error`：400（上下文过长 / 参数非法 / 网关拒绝工具定义）、404（模型名不存在）、422（请求体不被接受）、500（服务端故障）用户无法区分。SSE `data:` 内的 error 块抛 `AiApiException(it.errorText())` 时 `statusCode = null`（:479），落到「未知错误」分支；网关返回的 code/status 没有被透传。

- **证据摘录**：
  ```kotlin
  // AiUiCommon.kt:60-70
  internal fun mapAiErrorMessage(error: Throwable): String = when (error) {
      is AiApiException -> when (error.statusCode) {
          401, 403 -> ...R.string.ai_error_unauthorized
          429 -> ...R.string.ai_error_rate_limited
          else -> ...R.string.network_server_error
      }
      ...
  }
  ```

- **触发场景**：填错模型名；上下文超出窗口；网关不接受某条工具定义；服务端 5xx；SSE 中途返回 error 事件。

- **影响**：排障困难，用户看不到「模型不存在 / 上下文过长 / 请求被拒绝」这类可操作提示，只能看到笼统的服务端错误。

- **修复建议**：按状态码细分 400（参数/上下文）、404（模型/地址不存在）、422（请求体非法）、413（过长）、500（服务端）；解析 SSE error 块里的 `code`/`status` 并透传进 `AiApiException.statusCode`；工具被拒的二次重试失败也带出具体原因。

- **同类排查结果**：`readError()` 已尽量提取网关 `message`（`AiApi.kt:1254-1261`），但上屏前被分类文案覆盖；`AiApiClientTest` 未覆盖任何非 2xx 分支。

### P2-5 【已确认】重试不读 Retry-After，流读取阶段不重试，退避固定

- **file:line**：`AiApi.kt:1177-1204`。

- **问题**：
  1. 可重试状态（408/425/429/500/502/503/504，`:1263`）与 `IOException` 按固定 `400ms * attempt` 退避（:1190、:1200），不解析响应头 `Retry-After`；
  2. `call.execute()` 成功返回后，body 读取/流式解析阶段抛出的 `IOException` 不再进入重试；
  3. 重试次数默认 0（仅高级模式 `retryCount` 可配，`AiAdvancedOptions.kt:36`），普通用户任何偶发网络抖动都直接失败。

- **证据摘录**：
  ```kotlin
  // AiApi.kt:1185-1201
  if (!candidate.isSuccessful && candidate.code in RETRYABLE_STATUS && attempt < retries) {
      candidate.close(); handle?.dispose(); handle = null
      attempt++; delay(400L * attempt); continue
  }
  ...
  } catch (error: IOException) {
      handle?.dispose(); handle = null
      if (attempt < retries) { attempt++; delay(400L * attempt); continue }
      throw error
  }
  ```

- **触发场景**：限流网关要求等待若干秒；流式中途断网/连接重置；弱网环境偶发握手失败。

- **影响**：偶发抖动直接报错；429 退避可能过快，触发二次限流。

- **修复建议**：429 优先采用 `Retry-After`（秒），缺省再用固定退避；读取阶段的可重试错误在重试预算内重试一次；可考虑把默认重试次数设为 1。

- **同类排查结果**：取消语义已正确接入——`invokeOnCompletion` 检测到 `CancellationException` 即 `call.cancel()`（:1180-1182）；`withCall` 用 `response.use { }` 保证连接释放（:1207）。

### P3-1 【推测】附件协程未校验会话/代数，切会话后图片或文件可能写进新会话输入

- **file:line**：`AiChatViewModel.kt:1239-1273`（`attachImage`）、`:1283-1323`（`attachFile`）。

- **问题**：`attachImage` 只比对了模型身份（:1250-1257：provider/endpoint/modelId），未比对 `activeSessionId` 或 `historyGeneration`；解码完成后 `_uiState.update { pendingImages += image }` 直接写回当前状态。`attachFile` 完全没有任何身份/代数校验。若用户选图/选文件后、解码完成前切到别的会话，附件会挂到新会话的输入框。

- **触发场景**：选图后立刻切会话；大文件解码/读取期间切换会话或新建会话。

- **影响**：上一会话的附件误挂到新会话输入；可能误发给新会话。

- **修复建议**：协程回调里比对会话 id 与发起时的代数，不一致则丢弃附件、不写状态。

- **同类排查结果**：`runCodeBlock` 的状态更新以消息 id 命中（:1141-1150），切会话后 id 不命中、自动落空，属于安全写法；`attachImage`/`attachFile` 是仅有的两处「异步结果直接追加输入」未做归属校验。

### P3-2 【已确认】会话文件损坏后无隔离/备份，条目从列表消失

- **file:line**：`AiSessionStore.kt:251-255`、`:550-560`（`decodeIndex`/`decodeLegacy` 失败回空列表）。

- **问题**：会话 JSON 解析失败时，`load` 回落 `legacySession(id)` 仍为 `null` → 返回 `null`，该条目不出现在会话列表；损坏文件残留在 `filesDir/ai_sessions/`，下次启动重复解析失败，既不改名隔离也不保留备份。索引/旧 blob 解码失败同样回空列表（:550-555、:557-560），无损坏计数或恢复入口。

- **触发场景**：写盘中途被杀（虽有 tmp+rename 兜底）、外部改动文件、版本字段不兼容导致反序列化异常。

- **影响**：历史会话「凭空消失」，用户无恢复途径；损坏文件长期占磁盘。

- **修复建议**：解析失败时把文件改名为 `.corrupt-<时间戳>` 隔离并在日志计数；可备份最近一份可读快照；索引损坏时尝试从会话文件重建索引。

- **同类排查结果**：迁移失败时旧 blob 保留不删（:399-418），迁移路径对「写不进去」是保守的；缺口只在「单会话文件已损坏」这一分支。

### P3-3 【已确认，窄窗】恢复与在途保存的竞态：旧快照可能被判 stale 丢弃

- **file:line**：`AiSessionStore.kt:467-474`（`restoreNow`）、`:287-308`（`save`）、`:425`、`:464-465`（`isStale`）。

- **问题**：`restoreNow` 先查 `AiChatActivity.isGenerating`，再在锁内 `restoreGeneration++`；在「检查之后、自增之前」这段窄窗内入队的 `Put` 携带旧代数，执行时 `isStale(generation)` 判为 `generation < restoreGeneration` 而被丢弃。窗口很短，但理论上会丢掉最后几条未落盘的消息。

- **触发场景**：备份/归档恢复与一轮对话收尾几乎同时发生；恢复队列积压时窗口被放大。

- **修复建议**：把 `isGenerating` 检查与 `restoreGeneration++` 合并到同一把锁内；或恢复期间对新 `Put` 排队延后执行，而不是直接判 stale 丢弃。

- **同类排查结果**：`Restore`/`Put`/`Delete` 走同一串行 `Channel`（:140、:192-195），彼此不交错；代数闸门主体正确，遗留仅为上述窄窗。

### P3-4 【已确认，设计限制】队列/重发/编辑重发的附件仅内存态，进程重建后丢失

- **file:line**：`AiChatViewModel.kt:1457-1461`（`regenerate`）、`:1477-1482`（`editAndResend`）；`AiChatMessage.images/files` 注释 :124-127。

- **问题**：用户消息携带的图片/文件不写入历史（只存在当前会话内存）；进程被杀、或切会话后，`regenerate`/`editAndResend` 重发时 `images`/`files` 为空，模型只看到纯文本。

- **触发场景**：长会话后点重新生成；带附件的消息退出会话再进入；排队消息在生成前切会话（队列本身切会话即清空，:604、:647）。

- **影响**：重发缺附件，上下文不完整；用户可能误以为附件已带上。

- **修复建议**：UI 上对「附件已失效」的重发给出提示；或将小附件落盘到 `cacheDir`，消息里存路径而非 base64。

- **同类排查结果**：`queuedMessages` 同样仅内存、切会话清空，行为一致；`AiImage`/`AiFileAttachment` 不落盘是有意为之（注释 :124-127），本项记为已知限制而非缺陷。

### P3-5 【已确认，观察项】AiApi 无自定义代理 / 自定义证书信任配置

- **file:line**：`AiApi.kt:168-176`（`defaultClient`）。

- **问题**：客户端走系统代理与系统信任，未提供 `proxy(...)`、自定义 `sslSocketFactory`/`hostnameVerifier` 入口；企业强制代理或自签模型网关场景下不可配。

- **触发场景**：内网自签证书的模型网关；必须走 HTTP 代理的网络环境。

- **影响**：连接失败，需要改代码才能接入。

- **修复建议**：高级选项里预留代理主机/端口与可选信任开关（默认保持系统信任，不放松证书校验）。

- **同类排查结果**：`AiLocalNetwork` 只做本地网络权限判定（:24-35），不涉及代理；`AiImageController` 客户端（:36-40）同样未配代理，口径一致。

### P3-6 【已确认】OpenAI 请求固定 `max_tokens`，未按 o-series 切换 `max_completion_tokens`

- **file:line**：`AiApi.kt:363`。

- **问题**：OpenAI 路径一律 `put("max_tokens", maxTokens)`；部分新模型网关只接受 `max_completion_tokens`，收到 `max_tokens` 会报 400。代码未按模型能力分支。

- **触发场景**：接入 o1/o3 类模型，或只认新字段名的兼容网关。

- **影响**：首轮即 400，请求失败。

- **修复建议**：依据模型能力（目录/模型声明）区分输出字段名；不识别时保持现状。

- **同类排查结果**：Anthropic 走 `max_tokens`（:833）、Ollama 走 `num_predict`（:692），各自符合对应协议；缺口仅在 OpenAI 新字段兼容。

### P3-7 【已确认】提问卡（ask_user）等待无超时，依赖 stop/取消收尾

- **file:line**：`AiChatViewModel.kt:2033-2070`（`requestQuestion`）。

- **问题**：`requestQuestion` 直接 `deferred.await()`，没有超时（注释 :2063-2064 说明刻意不设任意计时）；对比审批 `APPROVAL_TIMEOUT_MS` 10 分钟（:2111）、root `ROOT_REQUEST_TIMEOUT_MS` 10 分钟（:2081）、文件选择 5 分钟（:889），唯独提问没有兜底。若用户始终不点、又不退出，协程一直挂起，`pendingQuestion` 留在状态里，后续队列不续。

- **触发场景**：弹出提问后用户切后台不回来；面板被其它页面遮挡未察觉。

- **影响**：挂起协程占用至 ViewModel 销毁；队列暂停、不自动续跑。

- **修复建议**：跟随生命周期（`onStop` 时取消并视为放弃本次提问），或给提问加与审批一致的超时兜底；超时后把提问消息标记为已放弃。

- **同类排查结果**：`answerQuestion` 有 `isCompleted` 幂等保护（:2016-2017）；`stop()` 会取消 `questionDeferred`（:1184-1185），主动停止路径完整。

## 已核对无问题项

- **会话切换/新建/删除的状态闸门**：`endActiveRunForSessionChange()` 递增 `historyGeneration` 并取消旧 job（ViewModel:1215-1222）；旧协程 finally 以 `generation == historyGeneration` 与 `sendToken` 双闸门判断是否允许收尾改状态（:1561-1587），用户停止后立刻发新消息时，旧 finally 只补落盘、不复位 `isSending`、不续队。
- **协程/订阅取消**：`viewModelScope` 随 ViewModel 销毁取消；`flashSubscription` 在 `onCleared` 关闭（:2592-2594）；请求层 `invokeOnCompletion` 检测取消即 `call.cancel()`（AiApi:1180-1182）；全目录未见 `GlobalScope`。
- **审批 / root / 文件选择挂起恢复**：均有超时兜底，`finally` 清理 deferred 并复位面板状态（:2103-2116、:2077-2100、:871-894）；「始终允许」按 grantKey 记格（:453、:1160-1167），本轮开始时清空（:1516）。
- **持久化原子性**：会话文件先写 `.tmp` 再 `renameTo`，rename 失败退回直接写（SessionStore:602-611）；先写会话文件、再写索引；恢复走串行队列；迁移失败保留旧 blob 不删（:399-418）。
- **序列化兼容**：`AiTurn`/`AiSession`/`AiProvider`/`AiUsage` 新字段均带默认值，`ignoreUnknownKeys = true`（AiSettings:131-134、SessionStore:131-134）；旧版本 JSON 可解码。
- **标题生成失败降级**：`AiTitleGenerator.request` 整体 `runCatching`，任何异常返回 `null`，不影响主回复（AiTitleGenerator:88-126）；OFF 不被支持的网关回落 LOW 重试一次（:113-124）。
- **附件上限与丢弃**：图片 5 张 / 4MB base64、文件 5 个 / 10MB，超限与空载荷丢弃并记 warning（AiApi:1352-1428）；坏图不会让整个请求失败。
- **Context 类型**：宿主 `context` 为 Application（`ManagerAiHost.kt:44`），未持有 Activity，无 Activity 泄漏。
- **状态更新效率**：`replaceById` 单遍替换消息，避免流式高频 `any`+`map` 两趟遍历（ViewModel:2399-2414）；流式增量走 50ms / 100ms 合并缓冲（:2247-2307）。
- **配置变更**：ViewModel 保留，`uiState` 为 `StateFlow`，UI 用 `collectAsStateWithLifecycle` 订阅（AiChatScreen.kt:75）；切换供应商/模型时未决附件会被清并提示（:716-734）。
- **进程重建恢复**：冷启动经 `initialState()`（:466-484）从 `AiSessionStore` 快照恢复消息与会话列表；`restoredMessages()`（:492-516）按 turn 映射；在途轮次受 `AiChatActivity` 计数保护，备份恢复不会覆盖半截状态（SessionStore:467-474）。重建后不会自动续跑被杀时未完成的生成，待发队列与未决附件不保留（设计如此，见 P3-4）。
- **模型目录匹配**：provider/模型 key 归一化（小写、`_`/空格 → `-`），跨 provider 兜底合并能力（ModelCatalog:405-453）；缓存文件损坏删除后重新下载（:340-348）；下载走 `catalogMutex` 防并发重复拉取（:68、:334）。
- **图片生成/编辑**：响应大小限制 64MB、解码校验、临时编辑文件在 `finally` 删除（AiImageController:145-205、:220-245）；下载图片仅允许 HTTPS（:195）。

## 未覆盖/残留风险

1. **待实机/抓包确认**：P2-3（Ollama 流式工具调用分片）、P3-1（异步附件跨会话写入）、P3-7（提问卡挂起时长）需真机或网络抓包验证触发条件；本报告未运行应用。
2. **ViewModel / SessionStore 无单测**：会话切换竞态、队列续跑、重生成/编辑重发、审批挂起恢复、代数防覆盖、持久化并发与恢复写回，均无自动化回归保护；建议优先补 `AiChatViewModelTest`（用假 `AiApiClient`/宿主）与 `AiSessionStoreTest`（临时目录 + 串行队列）。
3. **API 测试缺口**（对照 `AiApiClientTest`/`AiApiImageTest`/`AiAttachmentPayloadTest`）：
   - usage 解析（三格式）；`reasoning_content` / `thinking_delta` / `reasoning` 回退键；
   - 非 2xx 错误分类、SSE error 块透传；重试与取消语义；
   - Ollama 流式工具调用按 index 累加（见 P2-3）；
   - SSE 分片跨包边界、NDJSON 空行/注释行；Anthropic `tool_use` 初始 input + 增量拼接；
   - 图片/文件超限丢弃在 Ollama、Anthropic 路径的断言（现有图片测试以 OpenAI/Ollama 为主，文件测试以 OpenAI/Anthropic 为主）。
4. **超出本卷范围**：工具执行（`AiTools`/宿主控制器）的并发与 root 授权链路、MCP 客户端长连接、Coolapk 本地运行时，由其它分卷审查；本卷未深入。
5. **构建未触发**：按偏好费时构建走 GitHub Actions；本只读审查未编译、未装机，结论以静态代码证据为准。
