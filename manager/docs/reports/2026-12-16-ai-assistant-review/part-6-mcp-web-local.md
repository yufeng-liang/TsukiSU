# 分卷6 MCP、联网搜索与本地工具审查

> 审查方式：只读静态走查（未改源码、未编译、未实机跑）。
> 范围：`app/src/main/java/com/sukisu/ultra/ai/` 下的 MCP 客户端、联网搜索/网页读取、内置本地 MCP 服务与酷安工具。
> 严重度口径：**P0** 崩溃/功能完全不可用/严重安全问题；**P1** 常见场景错误；**P2** 中等；**P3** 改进。
> 证据标记：【已确认】= 代码路径可直接核对；【推测】= 需实机/网络环境验证。安全越权类问题由其他分卷主责，本卷仅在明显处记一条。

## 审查范围

### 1. MCP 客户端（外部服务器）
- `AiMcpClient.kt`：Streamable HTTP / SSE 解析、会话初始化、JSON-RPC id 匹配、tools/list 分页、工具调用、超时/取消、地址校验、错误映射。
- `AiMcpImport.kt`：mcp.json 导入（`mcpServers` / `servers` / 裸映射 / 单对象）、URL 复用校验、去重、headers 提取。
- `AiMcpSettings.kt`：服务器配置持久化、工具缓存、禁用工具、传输方式字段兼容。
- `McpToolGroup.kt`：只读元数据工具 `mcp_servers`。
- `AiMcpServerDetail.kt`（非 UI 部分）：工具列表刷新、内置服务目标解析、连接结果归类。

### 2. 联网搜索与网页读取
- `AiWebSearch.kt`：四家搜索服务商请求/解析、HTML 直连抓取、正文抽取、结果格式化、超时与故障转移。
- `AiWebController.kt`：搜索/抓取/ GitHub 仓库发现/发布资产解析编排。
- `AiWebUrlGuard.kt`：SSRF 校验（scheme、主机名、DNS 解析后的内网地址）、响应体有界读取。
- `AiLocalNetwork.kt`：Android 17 本地网络权限判定。

### 3. 本地 MCP 与酷安工具
- `local/LocalMcpServer.kt`、`LocalMcpProtocol.kt`、`LocalMcpRegistry.kt`、`LocalMcpTools.kt`：服务生命周期、HTTP 收发、协议分发、工具注册与懒加载、自检工具。
- `local/CoolapkHttpClient.kt`：鉴权头组装、限流、令牌桶、GET 缓存、重试/退避、验证码挑战、错误分类、图片下载。
- `local/CoolapkCredentials.kt`、`CoolapkRuntime.kt`、`CoolapkJson.kt`、`ProcessCompat.kt`：凭据读取、设备码缓存、JSON 容错。
- `local/tools/`：酷安搜索/浏览/发布/杂项工具与格式化层。
- `local/crypto/`：签名令牌、设备码、libauth blob、bcrypt、root shell（本卷只核对并发与资源释放，不审计算法正确性）。

## 总体结论

- 未发现 P0 级崩溃路径；主流程（连接握手 → 拉工具列表 → 调工具 → 取消释放）在代码层面闭环，取消会同步取消 OkHttp 调用，本地服务连接/线程/工具队列均有上限。
- 主要薄弱点集中在三处：**协议版本只认单一版本、不向下协商**；**响应体字符编码固定按 UTF-8，不识别页面声明的编码**；**酷安 API 响应体整包读进内存，没有字节上限**。
- 权限开关分层清晰：`allowWebAccess`（能力闸）在 `AiTools` 调用点统一把关，`searchEnabled`（搜索总闸）在控制器实现层把关；本卷扫描的所有 web/MCP 入口都经过调用点校验，未发现绕过。
- 酷安侧的并发状态（令牌缓存、GET 缓存、风控冷却、节流令牌、身份指纹）均有锁或代际保护；写操作不重试，避免重复提交。
- 以下发现中，涉及旧版 MCP 服务器、GBK 页面、异常大响应的条目均为静态推断，标注【推测】，需实机复测。

## 发现清单（按严重度降序）

### P2-1 【已确认 + 部分推测】MCP 协议版本只认 2025-03-26，不向下协商；stdio 传输未实现

- **file:line**
  - `AiMcpClient.kt:104`：`private const val PROTOCOL_VERSION = "2025-03-26"`
  - `AiMcpClient.kt:391-405`：`initialize` 只把这一个版本写进 `protocolVersion`
  - `AiMcpSettings.kt:37-40`：`transport` 字段注释「SSE（legacy）握手尚未实现」
- **问题**：客户端不做协议版本协商，也未保留旧版本回退；对接仍在使用 `2024-11-05` / `2024-10-07` 的 MCP 服务器时，initialize 可能被拒绝，或服务器回旧版本后客户端仍按 2025 语义收发。stdio（`command` + `env`）传输完全未实现，导入时这类条目只进 `skipped`。
- **证据摘录**：`AiMcpClient.kt:90-91` 注释「只实现 Streamable HTTP 传输（协议版本 2025-03-26），不支持 stdio」；`AiMcpImport.kt:57-61` 无 URL 的条目跳过。
- **触发场景**：用户在设置页接入一台旧版 MCP 服务；或从 Claude Desktop / Cursor 配置里粘入 stdio 命令型条目。
- **影响**：旧服务初始化失败、工具拉不到；stdio 条目被静默丢弃（仅 skipped 列表提示）。
- **修复建议**：
  1. 初始化响应里若 `protocolVersion` 为旧版，按规范回落；或在错误提示里明确「服务器协议版本不兼容」。
  2. 导入路径对 stdio 条目给出明确「当前不支持命令行传输」的文案，而不是只列名字。
  3. 若未来要支持 stdio，需补子进程生命周期、stdin/stdout 帧解析与环境变量注入。
- **同类排查结果**：全仓仅 `AiMcpClient` 一处做 JSON-RPC 握手；`LocalMcpProtocol` 固定回 2025-03-26（`LocalMcpProtocol.kt:29`），内置服务与客户端版本一致，不受此问题影响。

### P2-2 【已确认】外部 MCP 请求未在重定向目标上复验；自定义请求头可能被带到跨站目标

- **file:line**
  - `AiMcpClient.kt:165-169`：`baseClient` 未设置 `followRedirects(false)`，OkHttp 默认跟随重定向
  - `AiMcpClient.kt:462-473`：请求组装，自定义头先注入、协议头后覆盖
  - `AiMcpClient.kt:663-675`：`validUrl` 只校验初始 URL
- **问题**：`validUrl` 只对用户填写的初始地址做 scheme/host/内网校验；后续 301/302/307/308 跳转由 OkHttp 自动跟随，跳转目标不再过 `validUrl`。OkHttp 会在跨 host 时剥离 `Authorization` 头，但其它自定义头（如 `X-Api-Key`、`X-Token`）不保证被剥离；同时跳转到内网/环回主机的场景未被二次拦截。
- **触发场景**：配置的 MCP 端点响应一个跳转到内网地址的 302；或端点被中间人改写成跨站跳转。
- **影响**：自定义凭据可能随跳转泄漏到第三方主机；跨站/内网跳转未被拦截。
- **修复建议**：
  1. 对 MCP 客户端关闭自动重定向（`followRedirects(false)`），像 `AiWebSearch.fetchHtml`（`AiWebSearch.kt:473-476`）那样逐跳 `requireSafeUrl` 复验。
  2. 跨 host 跳转时清空除协议必需头之外的自定义头。
- **同类排查结果**：内置本地服务只绑回环（`LocalMcpServer.kt:56-57,135`），不存在对外跳转；酷安图片下载已逐跳验域名（`CoolapkHttpClient.kt:386-421`），与本问题写法相反，可作为参照。
- **备注**：越权/SSRF 定性由安全分卷主责，本卷仅记录代码事实。

### P2-3 【已确认 + 推测】网页/API 响应固定按 UTF-8 解码，不识别 Content-Type 字符集与 HTML meta charset

- **file:line**
  - `AiWebUrlGuard.kt:117-138`：`readBodyLimited` 末尾固定 `output.toByteArray().toString(Charsets.UTF_8)`
  - `AiWebSearch.kt:496`：`fetchHtml` 经 `readBodyLimited(MAX_RESPONSE_BYTES)` 读正文
  - `CoolapkMiscTools.kt:550-562`：`charsetOf` 只从 Content-Type 解析，未读 HTML `<meta charset>`
- **问题**：所有文本响应都按 UTF-8 解码。对声明 GBK / GB2312 / GB18030 的中文页面，以及未在 Content-Type 声明编码、只在 HTML meta 里标注编码的页面，正文会乱码；截断边界处还可能把一个多字节字符切一半。
- **触发场景**：抓取一个老式中文论坛/资讯页；或搜索结果命中一篇 GBK 编码的页面。
- **影响**：模型看到的正文乱码，网页读取功能在这类站点上基本不可用。
- **修复建议**：
  1. 解析 `Content-Type` 的 `charset`；缺失时回退到 HTML `<meta charset>` / `<meta http-equiv="Content-Type">`。
  2. 按识别出的 `Charset` 解码；无法识别时再回落 UTF-8。
  3. 截断边界按字符回退，避免半个多字节字符。
- **同类排查结果**：酷安 API 与 GitHub 接口均返回 UTF-8 JSON，不受影响；`AiWebController.fetch`（`AiWebController.kt:435-452`）同样走 `readBodyLimited`，存在同一编码问题。

### P2-4 【已确认】酷安 API 响应体整包 `string()` 读取，无原始字节上限

- **file:line**：`CoolapkHttpClient.kt:540-543`
  ```
  Triple(resp.code, resp.header("Retry-After"), resp.body.string())
  ```
- **问题**：图片下载路径有 `IMAGE_MAX_BYTES` 分段读取上限（`CoolapkHttpClient.kt:450-470`），但 API 接口路径直接 `response.body.string()` 整包进内存，没有字节封顶。异常响应（HTML 错误页、被灌大的 JSON）会把内存吃上去。
- **触发场景**：服务端返回一个数 MB 的错误页/调试输出；或网络被劫持返回大体积响应。
- **影响**：内存压力下可能 OOM；与图片路径的防护口径不一致。
- **修复建议**：参照 `readImageBody` 写一个有界分段读取（先看 Content-Length，再边读边累计，超限即断）；API JSON 正常体量小，上限可取 1–2 MB。
- **同类排查结果**：MCP 客户端整包 JSON 有 `MAX_JSON_BODY_BYTES` 上限（`AiMcpClient.kt:141,540-552`）；web 直连抓取有 `MAX_RESPONSE_BYTES`（`AiWebSearch.kt:109,496`）；本地工具网页抓取有 `MAX_PAGE_BYTES`（`CoolapkMiscTools.kt:53,525-541`）。仅酷安 API 路径缺这道闸。

### P2-5 【已确认 + 推测】本地 MCP 请求头/请求体读取 deadline 仅在循环内检查，慢滴数据可占住 worker 线程

- **file:line**
  - `LocalMcpServer.kt:412-427`：`readLine` 仅在每 256 字节校验一次 `deadline`
  - `LocalMcpServer.kt:453-463`：`readBody` 按 `contentLength` 读，无总时长预算
- **问题**：请求头的 5 秒 deadline（`HEADER_DEADLINE_MS`）只在循环里每 256 字节检查一次；首个 `input.read()` 阻塞由 30 秒 `soTimeout` 兜底。请求体读取阶段不再有 deadline，只靠单次 read 的 soTimeout。一个本机进程按 29 秒发一个字节的慢滴连接，会长时间占用 worker。
- **触发场景**：本机其它进程（或被植入的恶意进程）连到 127.0.0.1:端口，慢慢滴数据不发完。
- **影响**：16 个 worker 被慢速连接占满后，正常 MCP 调用排队；本机服务是回环绑定，攻击面有限，但存在资源被拖死的可能。
- **修复建议**：在 `readLine`/`readBody` 每次 read 前都比对 `System.currentTimeMillis()` 与 deadline；请求体也分配一个总时长预算（如 10 秒），超时即关连接。
- **同类排查结果**：web 抓取侧每跳都有超时与重定向次数上限（`AiWebSearch.kt:477-502`）；本地服务的连接数上限 `MAX_CONNECTIONS=24`、worker 上限 `WORKER_THREADS=16` 已在 `LocalMcpServer.kt:75-78,231-235` 落地。

### P3-1 【已确认】HTTP 404 一律判为会话过期，URL 不存在/端点 404 也会触发一次重握手

- **file:line**：`AiMcpClient.kt:753`（`sessionExpired = statusCode == 404`）；`AiMcpClient.kt:358-387`（`withSession` 过期重握手流程）
- **问题**：规范上 404 常表示会话失效，但端点不存在、路径拼错、服务临时下线同样返回 404。后者会被误判为会话过期，清缓存后重新 initialize 一次；第二次仍 404 才抛出。
- **触发场景**：配置的 MCP 地址路径错误；服务器把未知端点回 404。
- **影响**：多一次无效握手；最终错误仍是通用 HTTP 404，用户看不出是「地址不对」还是「会话过期」。
- **修复建议**：结合响应头/正文区分会话失效（带 `Mcp-Session-Id` 相关语义）与端点 404；错误文案里区分「地址不可达/不存在」与「登录态过期」。

### P3-2 【已确认】SSE 两道字节上限按 UTF-16 字符长度计数，多字节字符会低估字节数

- **file:line**：`AiMcpClient.kt:575`（`totalBytes += line.length + 1`）；`AiMcpClient.kt:604`（`data.length > MAX_SSE_EVENT_BYTES`）
- **问题**：中文/emoji 在 UTF-8 里占 3–4 字节，但计数按 `String.length`（UTF-16 码元）算，单事件/累计流的字节上限被实际放宽。
- **触发场景**：服务器推送一条含大量中文的响应或心跳。
- **影响**：内存上限比设计值宽松，极端情况下多吃内存；不影响正确性。
- **修复建议**：按 `line.toByteArray(Charsets.UTF_8).size` 累计字节，或在拿到 UTF-8 字节流后直接按字节计数。

### P3-3 【已确认】会话缓存 check-then-act 竞态：并发同一服务器可能重复握手

- **file:line**：`AiMcpClient.kt:363-376`
- **问题**：`withSession` 先读 `sessions[key]`，再在 `block` 内使用；两个并发协程命中同一台服务器且都遇到会话过期时，可能各自 remove + initialize，重复握手。`sessions` 本身是 `synchronizedMap`，但检查与使用不在同一把锁内。
- **触发场景**：一次对话里模型并发调用两个 MCP 工具，恰好服务器会话刚过期。
- **影响**：多一次握手/少量网络往返；不会串会话（会话键已含鉴权头摘要）。
- **修复建议**：把「取缓存 → 过期重握手」收进同一把锁，或按服务器 key 做单飞（single-flight）初始化。
- **同类排查结果**：会话键 `sessionKey` 用 SHA-256 含 `server.id`、规范化 URL、排序后的请求头（`AiMcpClient.kt:438-450`），旧实现的 A/B 会话串味问题已修掉。

### P3-4 【已确认】MCP 导入持久化 id 用 32 位 `String.hashCode()`，存在理论碰撞

- **file:line**：`AiMcpImport.kt:78`（`id = idPrefix + Integer.toHexString(normalized.hashCode())`）
- **问题**：两个不同规范化 URL 可能算出相同 32 位哈希，后者覆盖前者；进程内会话键已用 SHA-256 规避，但落库 id 没有。
- **触发场景**：导入多台服务器，恰好出现哈希碰撞（概率很低）。
- **影响**：一条服务器被另一条覆盖，设置页少一个条目。
- **修复建议**：落库 id 也改用 SHA-256 摘要前 16 位十六进制，与会话键口径统一。

### P3-5 【已确认】搜索结果未按 URL 去重

- **file:line**：`AiWebSearch.kt:564-579`（`formatResults` 只过滤空 URL）
- **问题**：同一服务商返回重复链接、或不同段落重复同一 URL 时，结果列表不合并；跨服务商故障转移链只取一家成功结果，跨家重复在当前编排下不出现。
- **触发场景**：搜索词命中一篇被服务商多次收录的页面。
- **影响**：结果列表占名额、上下文字数增加；不影响答案正确性。
- **修复建议**：格式化前按规范化 URL 去重，保留首次出现的标题与摘要。

### P3-6 【已确认】搜索结果条数口径不一致：工具层可传 10，服务商内部封顶 5

- **file:line**
  - `AiTools.kt:503`：`limit = args.string("limit")?.toIntOrNull() ?: 8`
  - `AiWebSearch.kt:102`：`MAX_RESULTS = 5`
  - `AiWebSearch.kt:169`：`limit = maxResults.coerceIn(1, MAX_RESULTS)`
  - `AiWebController.kt:76,110`：控制器上限 `MAX_RESULTS_PER_QUERY = 10`
- **问题**：控制器允许 10 条，服务商解析层夹到 5 条；模型按工具描述传 10 时实际只拿到 5。
- **触发场景**：模型要求一次返回较多搜索结果。
- **影响**：结果条数低于预期；属于口径不一致，不是功能错误。
- **修复建议**：统一上限（要么服务商放开到 10，要么工具描述/控制器夹到 5），并在工具 schema 里写明实际条数。

### P3-7 【已确认】DNS 校验存在 TOCTOU 窗口；本地工具白名单只按主机名字面判断

- **file:line**
  - `AiWebUrlGuard.kt:37-45`：先 `InetAddress.getAllByName(host)` 校验内网，连接时 OkHttp 再解析一次
  - `CoolapkMiscTools.kt:642-663`：`rejectReasonOf` 只做 scheme/主机名/字面内网判断，不解析 DNS
- **问题**：校验时解析一次 DNS，真正建连时再解析一次；两次解析之间若 DNS 记录变化（rebinding），校验结果可能失真。本地酷安网页抓取的白名单（coolapk.com 等子域）不解析 DNS，只看主机名字面。
- **触发场景**：域名 DNS 被短暂切到内网地址；或域名伪装成白名单后缀。
- **影响**：SSRF 防护存在窗口；回环绑定 + 酷安域白名单把实际风险压得较低。
- **修复建议**：校验通过后固定解析结果，连接时使用该 IP 并带 Host 头；或在连接侧二次校验解析出的 IP。本地白名单可加 Public Suffix 风格的后缀严格匹配（当前 `endsWith("." + it)` 已能挡 `evil-coolapk.com` 类伪造）。

### P3-8 【已确认】工具超时 `cancel(true)` 后，阻塞式 IO 未必及时响应中断

- **file:line**：`LocalMcpProtocol.kt:193-200`
- **问题**：工具调用超时后 `future.cancel(true)`；`runBlocking` 包裹的挂起调用在阻塞 IO（root shell、OkHttp）上不一定立即响应线程中断。取消后后台请求仍可能跑满 read/call 超时，继续占工具线程。
- **触发场景**：某个酷安工具阻塞在 root shell 等待或慢网络上，60 秒工具超时到点。
- **影响**：工具线程池（4 线程）被在途慢请求占住；取消语义落在 OkHttp 层（`CoolapkHttpClient.kt:531-533`），root shell 侧中断未闭环。
- **修复建议**：为 root shell 进程句柄补中断/销毁路径；确认阻塞调用在 `cancel(true)` 后能抛 `InterruptedException` 并释放线程。

### P3-9 【已确认】libauth blob 缓存无锁双检，并发首次加载可能重复提取

- **file:line**：`LibauthBlob.kt:94-131`
- **问题**：`load` 先读 `memory`，未命中再读落盘缓存，提取后写回；`memory` 是 `@Volatile`，但双检未加锁。两个并发首次调用可能都走提取/解压 APK 路径。
- **触发场景**：进程启动后第一次并发调用酷安工具。
- **影响**：重复一次 APK 解析开销；不影响缓存正确性。
- **修复建议**：双检加同一把锁，或按 blob 路径做单飞。

### P3-10 【已确认】GitHub/通用 web 客户端缺独立 callTimeout，挂起读取仅靠 readTimeout 兜底

- **file:line**：`AiWebController.kt:82-85`（`client` 仅 connect/readTimeout）；`AiWebController.kt:435-452`（`fetch`）
- **问题**：GitHub 仓库/发布资产接口复用的 `client` 只设了 connect 15s、read 30s，没有 callTimeout；慢响应体分段读取会一直吃到 readTimeout。
- **触发场景**：GitHub 接口返回慢、连接挂起但不断开。
- **影响**：单请求最长占 30 秒左右；与 MCP/酷安客户端的 callTimeout 口径不一致。
- **修复建议**：为该 `client` 补 callTimeout（如 20–30 秒），与 `AiWebSearch.client`（`AiWebSearch.kt:141-143`）对齐。

## 已核对无问题项

### MCP 协议与传输
- **JSON-RPC id 匹配**：`readEventStream` 按 `message["id"] == expectedId` 匹配，带 id 的通知/响应才更新 `lastResponse`（`AiMcpClient.kt:587-593,621-634`）。
- **SSE 多行 `data:` 拼接**：同一事件多行 data 用 `\n` 拼接，空行结束事件；`event:` 非 `message` 的事件不冒充结果（`AiMcpClient.kt:583-613`）。
- **注释/心跳忽略**：`:` 开头行、`id:`/`retry:` 行显式忽略（`AiMcpClient.kt:599,616`）。
- **tools/list 分页**：`cursor` 翻页 + `MAX_TOOL_PAGES=20` 防死循环（`AiMcpClient.kt:144,223-259`）。
- **协程取消释放**：`invokeOnCompletion` 在取消时 `call.cancel()`；`handle` 在 finally 释放（`AiMcpClient.kt:487-492,530-532`）。
- **会话隔离**：会话键含 id/URL/排序请求头的 SHA-256 摘要，避免 A 服务器鉴权会话被拿去请求 B（`AiMcpClient.kt:438-450`）。
- **通知不消费事件流**：`expectedId == null` 的 SSE 响应直接给空对象，不读流（`AiMcpClient.kt:506-509`）。
- **整包 JSON 有界**：非 SSE 响应体卡 `MAX_JSON_BODY_BYTES=2MB`，超限抛「响应体过大」（`AiMcpClient.kt:141,511-515,540-552`）。
- **错误分类**：JSON-RPC `error`、缺 `result`、非 JSON、坏参数、非法工具、HTTP 错误各有独立码与本地化文案；原始报文只进日志（`AiMcpClient.kt:700-711,776-801`）。

### 配置导入与持久化
- **mcp.json 兼容**：识别 `mcpServers` / `servers` / 裸映射 / 单对象四种写法；URL 复用 `AiMcpClient.validUrl` 校验；同一规范化地址导入去重（`AiMcpImport.kt:35-86`）。
- **headers 提取**：只收字符串值，空键/空值丢弃（`AiMcpImport.kt:97-106`）。
- **持久化容错**：配置解析失败回落空列表；密文解不开时留恢复线索，不被新配置覆盖；写盘失败只告警不崩页（`AiMcpSettings.kt:92-139`）。
- **离线缓存**：刷新工具列表成功才写回缓存；网络失败保留旧清单，不用空表覆盖（`AiMcpServerDetail.kt:109-117`）。

### 联网搜索与网页读取
- **权限闸一致性**：`web_search` / `fetch_url` / `github_search` / `github_releases` 与 MCP 列表/工具调用在 `AiTools` 统一 `requirePermission(config.allowWebAccess, WEB)`（`AiTools.kt:500-525,1272-1314`）；实现层 `searchEnabled` 为搜索总闸（`AiWebController.kt:102,174`）。本卷扫描的调用点无绕过。
- **SSRF 校验覆盖**：scheme 白名单、主机名黑名单、DNS 解析后的环回/私有/链路本地/组播/CGNAT 地址全部拦截；IPv4-mapped IPv6 按内嵌 IPv4 判断（`AiWebUrlGuard.kt:20-110`）。
- **逐跳重定向校验**：通用 HTML 抓取关闭 OkHttp 自动跟随，每跳 `resolveRedirect` 再过 guard，最多 5 跳（`AiWebSearch.kt:473-492`）。
- **故障转移编排**：候选按用户顺序、跳过未启用/缺 Key；0 条结果换下一家；整链 20 秒预算、剩余不足 1 秒跳过；聚合错误每家截断 120 字、整体 4000 字（`AiWebController.kt:96-161`）。
- **正文抽取**：去注释/脚本/样式，块级标签转行，压缩空白；正文回给模型卡 `MAX_PAGE_CHARS=12000`（`AiWebSearch.kt:496-497,506`）。
- **本地网络权限判定**：Android 17+ 按端点是否 LAN 地址判定是否需要 `ACCESS_LOCAL_NETWORK`；环回单独处理（`AiLocalNetwork.kt:16-54`）。

### 本地 MCP 服务与酷安工具
- **回环绑定**：只绑 `127.0.0.1`，端口由系统分配，不对外暴露（`LocalMcpServer.kt:56-57,135`）。
- **鉴权恒定时间比较**：Bearer token 用 `MessageDigest.isEqual` 比对，避免计时侧信道（`LocalMcpServer.kt:370-378`）。
- **连接/线程/队列限流**：连接上限 24、HTTP worker 16、工具线程 4、工具排队 16；队列满直接回「服务繁忙」（`LocalMcpServer.kt:75-78,231-235`；`LocalMcpProtocol.kt:47-50,187-191`）。
- **参数校验**：required 字段缺失、声明类型不符回 `-32602`；多余参数刻意放行；arguments 字符串化 JSON 显式解析（`LocalMcpProtocol.kt:177-186,215-246`）。
- **取消语义**：工具层 `runTool`/`guarded` 对 `CancellationException` 原样上抛，其余异常转 `isError=true` 文本结果；协议层 ExecutionException 把 cause 文案带回（`CoolapkSearchTools.kt:22-31`；`LocalMcpProtocol.kt:192-206`）。
- **分页/列表/回复上限**：页码硬上限 1000、搜索页大小 20、列表正文 400 字、回复最多 60 条、子回复最多 3 条、图片/链接各有上限（`CoolapkFormat.kt:22-51`；`CoolapkMiscTools.kt:47-59`）。
- **酷安并发状态保护**：令牌缓存、GET 缓存、风控/验证码冷却、节流令牌、身份指纹均有锁或代际；`invalidate()` 自增代际，在途旧计算写不回（`CoolapkHttpClient.kt:153-173,239-255,699-706,732-775`）。
- **重试口径**：仅 GET 重试；写操作遇到业务错误/网络异常直接抛，不重放；重试带指数退避与服务端 `Retry-After` 上限（`CoolapkHttpClient.kt:317-361`）。
- **图片下载防护**：图床域名白名单、每跳复验、15MB 分段上限、4 跳封顶；MIME 先看 content-type 再看扩展名再看魔数（`CoolapkHttpClient.kt:379-447,450-470`）。
- **懒加载与降级**：酷安工具首次访问才构造；构造失败退避 3 秒后自动重试，失败时仅暴露自检工具并带回原因（`LocalMcpRegistry.kt:138-199`）。
- **凭据/设备码缓存**：手动 Cookie/设备码优先；设备码进程内缓存，手动值改动后立即失效；凭据每次请求重新解析，UI 改完立刻生效（`CoolapkRuntime.kt:49-75`；`CoolapkHttpClient.kt:777-798`）。
- **JSON 容错**：数字以字符串返回、data 为 null/缺失、顶层数组、风控 HTML 页均有容错路径，不在解析层抛未捕获异常（`CoolapkJson.kt:18-90`）。

## 未覆盖/残留风险

1. **未实机验证**：旧版 MCP 服务器握手、GBK/GB2312 页面抓取、异常大响应内存表现、慢滴连接占用，均为静态推断；相关条目标【推测】，需在真机复测并补日志/压测证据。
2. **加密算法未审计**：bcrypt、V3 令牌、libauth blob 提取只核对了并发与资源释放，未逐行验证算法正确性与参考实现一致性；签名材料落盘权限在 `LibauthBlob.kt:367-375` 已收紧。
3. **验证码凭证存储未逐行核对**：`CoolapkCaptchaStore` 的落盘内容、清理时机与凭证有效期只做了调用点核对，未展开审计。
4. **工具返回文案未逐条验证**：酷安工具错误/降级文案是否面向模型可读、是否泄漏内部路径，未逐条比对。
5. **stdio 传输缺口**：当前客户端不支持命令行 MCP 服务；若后续接入外部 stdio 工具，需要补子进程管理、帧解析与超时取消。
6. **MCP 服务端能力协商**：内置本地服务固定回 2025-03-26，不处理旧版本客户端；若将来有外部旧客户端直连本机服务，需要补版本协商。
