# 分卷4 设置、持久化、备份与分享审查

> 审查日期：2026-12-16
> 审查方式：只读静态审查，未修改任何源码；未在真机/模拟器跑恢复链路。
> 仓库：`H:\sukisu\SukiSU-Ultra\manager`；AI 代码：`app/src/main/java/com/sukisu/ultra/ai/`（`api/`、`host/`、`local/`）。
> 严重度定义：P0=密钥外泄/备份恢复破坏数据；P1=设置保存失效或隐私泄漏；P2=中等；P3=改进项。
> 每条标注「已确认」（代码证据可闭环）或「未验证」（需真机/测试环境复核）。

## 审查范围

本分卷只看**数据正确性与隐私**，不做视觉/交互审查：

1. 设置模型与持久化：`AiSettings.kt`、`AiSettingsLogic.kt`、`AiSearchSettings.kt`、`AiAdvancedOptions.kt`、`AiSecureStore.kt`、`AiMcpSettings.kt`。
2. 设置界面搬运逻辑：`AiSettingsScreen.kt`、`AiSettingsSectionsMiuix.kt`、`AiSettingsFocus.kt`、`AiSearchSettingsSection.kt`、`AiToolsSettingsSection.kt`、`AiProviderEditDialog.kt`、`AiMcpImport.kt`（保存/删除/校验/状态引用/导入导出键遗漏）。
3. 备份与恢复：`host/AiBackupCodec.kt`、`host/AiBackupController.kt`、`host/AiBackupSecrets.kt`、`host/AiChatBackupSource.kt`、`host/AiSettingsBackupSource.kt`；对照框架 `data/backup/BackupLimits.kt`、`AppSettingsBackupSource.kt`、`backup_rules.xml`。
4. 会话与分享导出：`AiSessionStore.kt`、`AiShareDialog.kt`、`AiShareImage.kt`。
5. 相关测试：`AiConfigTest.kt`、`AiSettingsEndpointTest.kt`、`AiSettingsLogicTest.kt`、`AiSearchSettingsTest.kt`、`AiBackupCodecTest.kt`、`AiChatBackupSourceTest.kt` 等。

不在本分卷：AI 工具执行链路、MCP 客户端协议细节、备份框架引擎（`BackupEngine`/`BackupRepository`）的事务与并发。

## 总体结论

- **未发现 P0**：API Key / provider 列表 / 搜索 Key / MCP 请求头均走 Android Keystore 加密（AES/GCM），敏感 prefs 文件在云备份规则中整份排除；恢复合并对空密钥做本机回填，不会把本机 Key 静默清空；24 个能力位与两个写入特性集合在恢复时锁本机，并有单测钉住。
- **主要风险集中在「恢复他人归档」这一面**：编解码层直接反序列化归档配置，恢复前对自定义 BaseURL、MCP 服务器、请求头、系统提示词不做来源/格式校验，恢复确认页也只给数量不列具体地址；恶意归档可把后续 AI 请求导向攻击者端点（本机 Key 随之被带去），并替换系统提示词。能力位虽然锁住了，但连接目标与提示词没有隔离。
- 次要问题：显式 `http://` 公网端点可保存并随归档恢复；恢复写回缺少事务回滚；个别死键与测试覆盖缺口。
- 分享出口（文本/长图）白名单干净：只渲染助手回复、可选用户提问、会话标题与品牌，不含设备信息、密钥、模型名或其他会话内容；超长内容按 6000px 分页切片，无截断丢失。

## 发现清单（按严重度降序）

### F1【P1｜已确认】恢复他人备份可注入自定义 BaseURL / MCP 服务器 / 请求头 / 系统提示词，恢复侧缺校验与逐项确认

- **file:line**
  - `host/AiBackupCodec.kt:101-118`（`parseSettingsWithMeta` 直接 `decodeFromJsonElement(AiConfig.serializer(), it)`，`mcpServers` 直接 decode `List<AiMcpServer>`，无 URL/格式/长度校验）
  - `host/AiSettingsBackupSource.kt:83-96`（`mergeSettings`/`overwriteSettings` 结果直接 `writeLocal` 写回本机）
  - `host/AiSettingsBackupSource.kt:129-133`（`writeLocal`：`AiSettings.save` → `AiMcpSettings.save` → `AiSearchSettings.save`）
  - `host/AiBackupController.kt:303-312`、`396-399`（恢复前提示只报 provider/MCP 数量与「是否含 Key」，不列端点 URL、MCP 地址、提示词内容）

- **问题**：归档 JSON 只要 schema/version 对得上，里面的 `endpoint`、`providers[].endpoint`、`mcpServers[].url`、`mcpServers[].headers`、`systemPrompt` 就会原样写回。编解码层没有复用 UI 侧的 `isHttpEndpoint` / `AiMcpClient.validUrl` 校验；恢复确认页也不展示这些可外联目标。
- **证据摘录**：
  ```kotlin
  // AiBackupCodec.kt:109-113
  val config = root["config"]?.let { json.decodeFromJsonElement(AiConfig.serializer(), it) } ?: AiConfig()
  val servers = root["mcpServers"]?.let {
      json.decodeFromJsonElement(serversSerializer, it)
  } ?: emptyList()
  ```
  ```kotlin
  // AiBackupCodec.kt:175-182  归档 headers 非空即保留
  servers = archive.servers.map { server ->
      val current = local.servers.firstOrNull { it.id == server.id }
      if (current == null) server.copy(headers = server.headers.filterValues { it.isNotBlank() })
      else server.copy(headers = mergeSecrets(server.headers, current.headers))
  } + local.servers.filter { current -> archive.servers.none { it.id == current.id } },
  ```
- **影响**：用户恢复一份来自他人/来源不明的归档后，AI 助手后续请求（含本机保存的 API Key）可能被发往攻击者控制的 MCP 端点或自定义网关；归档携带的 `systemPrompt` 直接替换本机提示词，形成会话层面的引导注入。恢复操作本身是用户点击确认，但当前界面没有把这些外联目标摆出来供核对。
- **修复建议**：
  1. 恢复写回前对归档 `endpoint`、`providers[].endpoint`、`mcpServers[].url` 做与 `AiMcpClient.validUrl` 同口径的 scheme/host 校验；不合法的条目拒绝写回或进 skipped 列表。
  2. 恢复确认页列出归档带来的端点、MCP 地址与提示词预览；对归档新增的 provider/MCP 默认 `enabled=false`，由用户手动开启。
  3. 显式 `http://` 公网地址在恢复侧降级或拦截（见 F2）。
- **同类排查结果**：
  - 能力位/写入特性已锁本机：`AiBackupCodec.kt` `withLocalCapabilities`；`AiBackupCodecTest.kt:307-342` 用反射钉住 24 个 `allow*`/`requireConfirmation`/`toolCalling` 及两个特性集合，恢复不改变本机授权——这一面是干净的。
  - 搜索配置的旧 `endpoint` 字段在 `AiSearchSettings.kt:184-192` `normalizeForWrite` 中清空，迁移闭环。
  - 会话 id 走 `SAFE_ID` 正则校验，非安全 id 转 sha256 文件名（`AiSessionStore.kt:586-587`、`:613`），无路径穿越。

### F2【P2｜已确认】显式 `http://` 公网端点可保存并随归档恢复，API Key 存在明文出网风险

- **file:line**
  - `AiProviderEditDialog.kt:34-36`（`isHttpEndpoint` 只查 scheme+host，不区分本地/公网）
  - `AiSettings.kt:930-934`（`chatEndpointOf` 保留显式 scheme；裸地址才按本地/公网补 http/https）
  - `host/AiSettingsBackupSource.kt:130`（恢复写回不复查 scheme）

- **问题**：裸地址（不带协议）会走 `defaultSchemeFor`：本机/局域网补 http，公网补 https；但只要输入或归档里显式写了 `http://公网域名`，代码原样保留，不拦截、不警告。
- **证据摘录**：
  ```kotlin
  // AiProviderEditDialog.kt:34-36
  internal fun isHttpEndpoint(value: String): Boolean {
      val uri = runCatching { java.net.URI(value.trim()) }.getOrNull() ?: return false
      return (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
  }
  ```
  ```kotlin
  // AiSettings.kt:930-934
  val withScheme = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
      raw
  } else {
      defaultSchemeFor(raw) + "://" + raw
  }
  ```
- **影响**：主 API Key 与对话内容在公网上明文传输；该端点配置还会被备份归档带到新设备。备份归档（尤其 includeSecrets 场景）把这条链路一起复制。
- **修复建议**：http 仅放行回环/私网/CGNAT/内网后缀（复用 `AiSettings.isLocalEndpointHost` 那张表）；公网 http 在保存与恢复两侧都拦截，或在 UI 给出显著明文风险提示。
- **同类排查结果**：MCP 侧 `AiMcpClient.kt:663-675` `validUrl` 已按「https 或 http 本地回环/私网（仅 debug 包）」限制 scheme；搜索端点为内置固定地址，无自定义入口。主 provider 配置是唯一未限制 scheme 的外联面。

### F3【P2｜已确认】设置/聊天恢复写回缺少事务回滚，中途失败会留下部分不一致状态

- **file:line**
  - `host/AiSettingsBackupSource.kt:129-133`（三份配置顺序写，互不依赖但无整体回滚）
  - `host/AiChatBackupSource.kt:120-128`（`applyRestore` → `saveHistory` → `switchActive`，分步写回）
  - `AiMcpSettings.kt:134-135`（落盘异常被 `runCatching` 吞掉，只打日志）

- **问题**：设置恢复依次写主配置、MCP、搜索；聊天恢复先写会话再写历史/当前会话。任一环节因 Keystore 不可用、磁盘写满等失败，前一项已落盘、后一项未写，恢复结果处于混合状态；代码没有快照回滚，也没把「哪几项已写、哪几项失败」显式报给界面。
- **证据摘录**：
  ```kotlin
  // AiSettingsBackupSource.kt:129-133
  fun writeLocal(bundle: AiBackupCodec.SettingsBundle) {
      AiSettings.save(bundle.config)
      AiMcpSettings.save(bundle.servers)
      AiSearchSettings.save(bundle.search)
  }
  ```
  ```kotlin
  // AiMcpSettings.kt:134-135
  runCatching { AiSecureStore.putString(p, KEY_SERVERS, json.encodeToString(next)) }
      .onFailure { Log.w("AiMcpSettings", "保存 MCP 服务器列表失败，未写入明文", it) }
  ```
- **影响**：恢复中断后用户难以判断当前生效的是哪一套配置；极端情况下主配置已换、MCP/搜索还是旧值，行为与用户预期不符。
- **修复建议**：恢复前把三份配置的当前值快照到临时位置，失败时整体回滚；或在恢复结果里逐项报告「已写/未写」，并在 Keystore 失败时阻断后续写盘。
- **同类排查结果**：会话恢复有超时兜底与 `STALLED` 状态（`AiSessionStore.kt:342-364`）；聊天恢复在生成中拒绝执行（`AiChatBackupSource.kt:105-107`）；归档体积有界（见「已核对无问题项」）。这些缓解了部分风险，但设置三份之间仍无一致性保障。

### F4【P3｜已确认】`AiMcpSettings` 落盘失败仍刷新内存缓存，进程内显示与磁盘不一致

- **file:line**：`AiMcpSettings.kt:132-137`
- **问题**：`save()` 里 `putString` 被 `runCatching` 包住，失败仅记日志；但紧接着无条件 `cache = next`。进程内 `list()` 命中缓存返回新列表，重启后回退到旧盘值。
- **证据摘录**：
  ```kotlin
  val next = unique.values.toList()
  runCatching { AiSecureStore.putString(p, KEY_SERVERS, json.encodeToString(next)) }
      .onFailure { Log.w("AiMcpSettings", "保存 MCP 服务器列表失败，未写入明文", it) }
  cache = next
  ```
- **影响**：用户以为服务器已保存/删除/更新，实际未持久化；Keystore 不可用时状态在内存与磁盘间分叉。
- **修复建议**：`putString` 成功后再刷新缓存；失败时保留旧缓存并通过回调/标记让设置页提示「保存失败」。
- **同类排查结果**：`AiSettings.save` 用 `secureStoreUnavailable` 布尔标记并供界面提示（`AiSettings.kt:721-725`）；`AiSearchSettings.save` 同样 `runCatching` 吞异常，但它无缓存分叉（每次读盘），风险更低。

### F5【P3｜已确认】死配置键 `title_effort`：写入但从不读取

- **file:line**：`AiSettings.kt:730`（写 `KEY_TITLE_EFFORT`）；`AiSettings.kt:628`（`load()` 硬编码 `titleEffort = AiThinkingMode.OFF`，不读该键）
- **问题**：快速任务推理档位已不对用户开放，但 `save()` 仍把 `config.titleEffort.name` 写进 prefs；加载路径完全忽略它，属于残留死键。
- **证据摘录**：
  ```kotlin
  // AiSettings.kt:627-628
  // 快速任务固定关闭推理：档位不再对用户开放，旧配置里残留的值也不再读。
  titleEffort = AiThinkingMode.OFF,
  ```
- **影响**：无直接安全后果；留着死键容易在后续维护中被误当成可用配置。
- **修复建议**：删除 `KEY_TITLE_EFFORT` 的写入（或补回读取路径）；同步核对 `KEY_FAST_MODEL` 等同类键是否仍有读取路径（`fastModel` 有读取路径，保留）。
- **同类排查结果**：`AiSearchSettings` 的旧 `provider`/`apiKey`/`endpoint` 已在 `normalizeForWrite` 清空（`AiSearchSettings.kt:184-192`），迁移闭环；`AiSettings` 旧明文键 `api_key`/`providers_json` 在保存时 `remove`（`AiSettings.kt:782-783`）。

### F6【P3｜已确认】归档版本严格等于 1，无向前/向后兼容策略；解析失败静默回落

- **file:line**：`AiBackupCodec.kt:106-108`、`145-147`；`AiSettings.kt:787-790`；`AiAdvancedOptions.kt:87-90`
- **问题**：版本号不匹配直接 `require` 失败；当前版本无法读取未来版本归档。反序列化失败时多处静默回落默认值/空列表，排障时看不到「归档里有什么字段没识别」。
- **证据摘录**：
  ```kotlin
  // AiBackupCodec.kt:106-108
  require(root["version"]?.jsonPrimitive?.intOrNull == VERSION) {
      "unknown version: ${root["version"]}"
  }
  ```
  ```kotlin
  // AiSettings.kt:787-790
  fun loadProviders(): List<AiProvider> {
      val stored = loadSecretString(KEY_PROVIDERS) ?: return emptyList()
      return runCatching { json.decodeFromString<List<AiProvider>>(stored) }.getOrDefault(emptyList())
  }
  ```
- **影响**：未来版本归档在当前版本被拒（换机/降级场景）；手改坏的配置被静默清空，用户可能误以为供应商丢失。
- **修复建议**：版本号语义化（major 拒绝、minor 兼容）；解析失败在 UI 给出可识别原因并保留未识别字段；专家选项 JSON 解析失败时区分「损坏」与「默认」。
- **同类排查结果**：会话索引/历史损坏均有默认回落（`AiSessionStore.decodeIndex` 等）；聊天归档 schema 校验与设置归档同口径。

### F7【P3｜已确认】MCP 导入 JSON 未预检请求头名/CRLF，错误推迟到请求期

- **file:line**：`AiMcpImport.kt:98-106`；`AiMcpClient.kt:466-467`
- **问题**：粘贴导入的 MCP 配置，URL 过 `validUrl` 校验，但 `headers` 直接 `key.trim()` 收进 Map，不做 RFC token 字符集与 CRLF 预检；请求拼装时才把名字交给 OkHttp。
- **证据摘录**：
  ```kotlin
  // AiMcpImport.kt:98-106
  private fun JsonObject.headers(): Map<String, String> {
      val obj = this["headers"] as? JsonObject ?: return emptyMap()
      val result = LinkedHashMap<String, String>()
      obj.forEach { (key, value) ->
          val text = (value as? JsonPrimitive)?.content?.trim().orEmpty()
          if (key.isNotBlank() && text.isNotEmpty()) result[key.trim()] = text
      }
      return result
  }
  ```
- **影响**：非法头名/换行在录入阶段不提示，等到调用 MCP 时 OkHttp 才抛异常，排障链路长。
- **修复建议**：导入/保存前复用 `AiAdvancedOptions.isValidHeader` 同款校验（名字 token 字符集、值禁 CRLF、长度上限），拒绝非法头并提示。
- **同类排查结果**：专家选项 `headers` 已做名字字符集 + 值 CRLF 校验（`AiAdvancedOptions.kt:64-67`、`:94-100`）；MCP 手动表单走 `parseHeaders`（`AiToolsSettingsSection.kt:647-654`），同样未预检。

### F8【P3｜已确认】聊天归档含完整对话/工具参数/刷入快照；`ai_assistant.xml` 未排除系统云备份

- **file:line**
  - `host/AiChatBackupSource.kt:187-191`（整份 sessions + history 打包）
  - `AiSettings.kt:384-408`（`AiTurn` 含 `toolArguments`、`flash` 刷入快照：模块名/模块 ID/错误信息等）
  - `res/xml/backup_rules.xml:63-65`（`ai_secrets.xml`/`ai_mcp.xml`/`ai_search.xml` 已排除）；`ai_assistant.xml`（非密钥设置：端点、模型、`systemPrompt`、能力位）**不在排除列表**

- **问题**：聊天归档落到 WebDAV/共享目录即等于复制整段聊天记录（含工具参数、模块刷入结果）；系统云备份会带走 `ai_assistant.xml` 里的 `systemPrompt` 与端点配置。当前导出/备份链路没有针对这类内容做二次脱敏或显著提示。
- **证据摘录**：
  ```kotlin
  // AiChatBackupSource.kt:187-191
  fun readLocal(): AiBackupCodec.ChatBundle = AiBackupCodec.ChatBundle(
      activeSessionId = AiSessionStore.activeId().ifBlank { null },
      sessions = AiSessionStore.list(),
      history = AiSettings.loadHistory(),
  )
  ```
- **影响**：备份归档静态保密性依赖存放位置；提示词与对话内容随云备份/换机传输扩散。
- **修复建议**：备份导出页明确告知「归档含完整聊天记录」；评估是否把 `ai_assistant.xml` 也排除出系统云备份（`systemPrompt` 属用户内容）；敏感工具结果在归档侧提供可选脱敏。
- **同类排查结果**：`ai_sessions/` 目录与 `ai_sessions.xml` 索引已排除云备份（`backup_rules.xml:73-74`）；聊天归档体积有 128 MiB 解压上限（`BackupLimits.kt:44`）；分享出口不携带其他会话（见下）。

### F9【P3｜未验证】测试覆盖缺口

- **已有覆盖**：编解码合并/密钥回填/能力位锁本机/会话时间戳平局/搜索迁移与故障转移顺序/端点 scheme 表/高级选项凭据不落归档（`AiBackupCodecTest.kt`、`AiConfigTest.kt`、`AiSettingsEndpointTest.kt`、`AiSettingsLogicTest.kt`、`AiSearchSettingsTest.kt`、`AiChatBackupSourceTest.kt`）。
- **未覆盖（建议补回归测试）**：
  1. `AiSessionStore` 存取/恢复/越权 id/索引损坏回落无单测；
  2. `AiShareDialog`/`AiShareImage` 内容白名单（不渲染设备/密钥/模型/其他会话）无测试；
  3. `AiSettingsBackupSource` 恢复写回路径（合并/覆盖/空密钥回填）无单测；
  4. `AiMcpSettings` 去重/删除/缓存失效无单测；
  5. `AiBackupSecrets` 本机偏好隔离（恢复不写回该开关）无单测；
  6. 恶意归档注入场景：坏 URL、重复 provider id、超长提示词、伪造 MCP 头、未知版本号，无回归测试。
- **说明**：以上为静态比对测试目录得出，未运行测试套件复核。

## 已核对无问题项

- **密钥落盘加密**：API Key、provider 列表（每个 provider 的 apiKey）、搜索 Key、MCP 请求头均经 `AiSecureStore`（Keystore AES/GCM，密文 `enc1:` 前缀）；`ai_secrets.xml`/`ai_mcp.xml`/`ai_search.xml` 在云备份规则整份排除（`backup_rules.xml:63-65`）；老明文迁移成功后从 `ai_assistant.xml` 删除（`AiSettings.kt:703-716`、`:782-783`）。
- **酷安凭据落盘**：手动 cookie/deviceCode 经 `AiSecureStore` 加密进 `coolapk_mcp.xml`（`CoolapkRuntime.kt:17`）；本地 MCP 端点令牌存 `ai_mcp_local.xml`（`LocalMcpServer.kt:61`）；两份文件均在云备份规则排除（`backup_rules.xml:54-55`）；AI 设置归档只读 `AiSettings`/`AiMcpSettings`/`AiSearchSettings`，不读这两份 prefs，不随备份带出。
- **备份默认不含密钥**：`AiBackupSecrets.includeSecrets` 默认 `false`（`AiBackupSecrets.kt:22-24`）；该开关键名含 `secret`，导出/恢复被 `AppSettingsBackupSource.isSensitive/skipOnRestore` 拦截（`AppSettingsBackupSource.kt:187-193`、`:213-218`），恢复别处归档不能替本机打开密钥开关。
- **恢复合并不丢本机 Key**：归档空值回填本机现值；脱敏归档恢复时同 id provider 用本机 key 回填；MCP 空 header 丢弃，不留 `Authorization: ""`（`AiBackupCodec.kt:170-184`、`193-200`；`AiBackupCodecTest.kt:70-92`、`267-304`）。
- **能力位锁本机**：24 个 `allow*`/`requireConfirmation`/`toolCalling` + `themeWriteFeatures`/`extensionWriteFeatures` 恢复时取本机值，测试用反射钉住字段数量与取值（`AiBackupCodec.kt` `withLocalCapabilities`；`AiBackupCodecTest.kt:307-342`）。
- **备份体积与解压有界**：设置归档 32 MiB、聊天归档 128 MiB 解压上限；gzip 解压有界读取，超限立即报错不进内存（`BackupLimits.kt:34`、`:44`、`:60-94`）；聊天导出前预检解压体积（`AiChatBackupSource.kt:60-70`）。
- **会话存储安全**：id 正则 `[A-Za-z0-9._-]{1,64}`，非安全 id 转 sha256 文件名，无路径穿越；索引/文件 tmp+rename 原子写；1000 会话 / 500 轮上限；删除会话同时清当前会话 id（`AiSessionStore.kt:311-321`、`:586-587`、`:613`）。
- **分享出口白名单**：`AiShareDialog` 只接收助手文本、会话标题、可选用户提问（`AiChatScreen.kt:389-395`）；`AiShareImage.kt` 只渲染品牌、标题（超长截断 `ellipsize`，`:475-479`）、可选提问、助手正文、页脚声明；不含设备信息、密钥、模型名、其他会话；超长正文按 6000px 分页切片，内容不截断（`AiShareImage.kt:377-393`、`:523-548`）。
- **设置即时落盘**：`updateDraft` 在高级 JSON 合法时立即 `model.updateConfig` → `AiSettings.save`；非法专家 JSON 不持久化，保留上次有效配置（`AiSettingsScreen.kt:265-272`）。
- **搜索设置闭环**：Key 去空白、空 Key 丢弃、order 去重、旧字段清空；弹窗关闭时补写未到 debounce 的草稿（`AiSearchSettingsSection.kt:311-325`；Miuix 版 `AiSettingsSectionsMiuix.kt:380-396`）。
- **MCP 增删改**：`add`/`update` 按 id 去重，`remove` 清列表；变更经订阅回灌设置页（`AiMcpSettings.kt:142-174`）；导入 URL 过 `AiMcpClient.validUrl`（`AiMcpImport.kt:64-68`）。
- **高级选项取值有界**：maxOutputTokens/temperature/topP/惩罚值/超时/轮次/历史长度均 `coerceIn`；头名字符集与值 CRLF 校验；body 键名长度与数量上限（`AiAdvancedOptions.kt:43-72`、`:94-100`）。
- **默认值核对**：`allowRootAccess`/`allowModuleAccess`/`allowSuperuser*`/`allowModuleInstall` 等写能力默认 `false`；`allowWebAccess`、`toolCalling` 默认 `true`，属登记表有意配置（`AiCapabilityRegistry.kt:129`、`:142`、`:276`），与规范「除只读域默认关闭」的偏离需产品确认。
- **崩溃降级**：密文解不开时标记 `undecryptable` 并留证（`config_unreadable`/`servers_unreadable`），下次保存先抄旧密文再覆盖，避免证据被抹掉（`AiSearchSettings.kt:106`、`:197-206`；`AiMcpSettings.kt:65`、`:124-130`）。

## 未覆盖/残留风险

1. **真机/模拟器未验证**：恢复链路（合并/覆盖、Keystore 失败、部分失败回滚）未跑过；`secureStoreUnavailable`/`undecryptable` 在真机上的 UI 提示是否可达，未验证。
2. **备份框架引擎不在本分卷**：`BackupEngine`/`BackupRepository` 的事务、并发、云端校验、损坏归档处理未深入；本分卷结论仅覆盖 AI 各 Source 与编解码层。
3. **归档静态保密性**：includeSecrets=false 的归档不含密钥，但聊天归档含完整对话；归档落在第三方网盘/WebDAV 上时的保密性依赖存放位置，代码侧未做额外加密或脱敏。
4. **`ai_assistant.xml` 云备份取舍**：当前未排除系统云备份，会带走 `systemPrompt`/端点/能力位；是否需要排除待产品确认（见 F8）。
5. **未来版本兼容**：归档版本号策略为单点 `VERSION=1`，尚无向前兼容与降级读取设计（见 F6）。
6. **注入面待加固**：恢复侧对归档外联目标（BaseURL/MCP/请求头/提示词）的校验与二次确认是当前最值得补的一环（见 F1、F2、F7）。
