# AI 聊天页内嵌模块刷入 — 实现现状与已知缺口

> 这份文档原来叫「实施计划」。链路已经落地，所以改成**实现现状 + 已知缺口**：计划里仍然成立的部分原样保留（它们是设计意图），与代码不一致的地方按实际签名改写并标出差异，还没修的集中收在「已知缺口」一节。
>
> 行号证据以当前代码为准；审查快照见 `docs/reports/2026-12-05-module-flash-team-review.md`（那份是审查结论，这份是待办）。

## 结论先行

用户设想的链路大部分可行，但有一处必须改：**刷入不可能「进刷入界面」**。现有 `flashModule` 在 `:app` 里跑 `ksud module install`，`:ai` 模块只依赖 `:ai-api`，无法反向调用。所以刷入界面不是「移植」，而是**在聊天页里重新实现一个进度卡片 + 全屏浮层**，执行器通过新增契约回宿主调用。

音量键不需要特殊处理：脚本自己读 `/dev/input`，与 App UI 无关。

## 实现现状总览

| 维度 | 计划写的 | 代码里的 |
| --- | --- | --- |
| 工具数量 | 5 个 | **7 个**，多出 `module_flash_repo`（第三阶段「模块商店」追加）与 `module_flash_status`（只读回读最近一次任务） |
| 工具返回 | `AiModuleFlashHandle` 句柄 | `String` 任务 id |
| 状态观察 | `observe(): StateFlow<…>` | `observe(listener): AutoCloseable` |
| 工具等待 | 计划未写 | `await(id)` 阻塞到任务收尾 |
| 软 / 硬重启 | `reboot(soft: Boolean)` | `reboot()` + `softRebootPreferred()`，软硬由宿主读设置 |
| 卸载残留返回 | `String` | `AiModuleCleanupResult` |
| 音量键正则 | `(音量|volume|key|按).{0,12}…` | `(音量|volume|按键|key).{0,16}(上|下|up|down|选择|choose)`，`IGNORE_CASE` |
| 快照落盘 | 计划未写 | `AiFlashSnapshot` 随消息存 |
| 「已清理」态 | 计划未写 | `flashCleanedIds` |
| 历史卡片接管 | 计划未写 | `adoptFlashState` |

逐条证据：

> 引用一律用**符号锚点**（文件 + 符号名），不写行号：行号会随每次改动错位，`grep 符号名` 永远找得到。

| 维度 | 证据 |
| --- | --- |
| 7 个工具 | `ModuleFlashToolGroup.kt` 的 `override val tools`：`module_flash_local` / `_url` / `_repo` / `_status` / `_cancel` / `_uninstall` / `_reboot` |
| 返回任务 id | `AiHostDomains.kt` 的 `AiModuleFlashService.startLocal` / `startUrl` / `startRepo`（返回 `String`） |
| `observe(listener)` | `AiHostDomains.kt` 的 `AiModuleFlashService.observe`；实现 `AiModuleFlashController.observe` |
| `previewRepo` | `AiHostDomains.kt` 的 `AiModuleFlashService.previewRepo`；实现 `ModuleFlashManager.previewRepo`（确认卡用它先解析后确认） |
| `await(id)` | `AiHostDomains.kt` 的 `AiModuleFlashService.await`；工具侧 `ModuleFlashToolGroup.startAndAwait` |
| `reboot()` / `softRebootPreferred()` | `AiHostDomains.kt` 的同名声明；实现 `AiModuleFlashController.reboot` / `softRebootPreferred` |
| `AiModuleCleanupResult` | `AiHostDomains.kt` 的 `AiModuleCleanupResult` 与 `uninstallResidue` |
| 音量键正则 | `ModuleFlashManager.kt` 的 `AWAITING_KEY` |
| 快照 | `AiSettings.kt` 的 `AiChatMessage.flashId` / `.flash`、`AiFlashSnapshot`、`toFlashState` / `toFlashSnapshot` |
| 已清理态 | `AiChatViewModel.kt` 的 `flashCleanedIds`；卡片 `AiModuleFlashCardMaterial.kt` 的 `cleaned` 分支 |
| 接管状态 | `AiChatViewModel.kt` 的 `adoptFlashState`；调用点 `AiTurnBlockMaterial.kt` 的 `AiToolExtrasMaterial` |

### 计划完全没写的三个机制

| 机制 | 干什么 | 少了它会怎样 |
| --- | --- | --- |
| `flashSnapshot` 落盘 | 工具收尾时把终态快照写进这条助手消息；进程被回收后重进会话，卡片按快照重画（只读，进度类字段不再变） | 历史会话里卡片整块消失，只剩正文和工具行（`AiSettings.kt:405-407` 注释原话） |
| `flashCleanedIds` | 卸载残留成功后把 id 记进集合，卡片按钮变「已清理」并禁用 | 同一张卡片能被反复点「卸载残留」，第二次只剩报错 |
| `adoptFlashState` | 点历史卡片的「重启 / 卸载残留 / 让助手看看」时先把快照塞回宿主状态，浮层才有内容；有任务在跑、或同 id 时不接管 | 点历史卡片的按钮没反应，浮层拿到 `null` |

## 七个阶段（落地情况逐条标注）

### 1. 契约层（ai-api）

`ai-api/src/main/java/com/sukisu/ultra/ai/api/AiHost.kt` 新增：

```kotlin
interface AiModuleFlashService {
    /** 当前刷入任务快照；null 表示空闲。 */
    fun current(): AiModuleFlashState?
    fun observe(listener: (AiModuleFlashState?) -> Unit): AutoCloseable  // 不是 StateFlow
    /** 从本机文件刷入。uri 可为 content:// 或 file://；rawPath 为用户给的绝对路径。 */
    suspend fun startLocal(uri: Uri?, rawPath: String?, displayName: String): String  // 返回任务 id，不是句柄
    /** 从直链下载后刷入。 */
    suspend fun startUrl(url: String, displayName: String): String
    /** 第三阶段追加：按 id / 名称在模块源里找模块，下载后刷入。 */
    suspend fun startRepo(module: String, version: String?, displayName: String): String
    /** 阻塞到任务收尾，返回已经渲染好的终态文本（工具层就等这一句）。 */
    suspend fun await(id: String): String
    /** 用户在卡片上取消（仅限下载阶段）。 */
    fun cancel(id: String): Boolean
    /** 失败后卸载残留模块。 */
    suspend fun uninstallResidue(moduleId: String): AiModuleCleanupResult  // 不是 String
    /** 设置里选了软重启就返回 true；卡片按钮与 reboot 工具都用它。 */
    fun softRebootPreferred(): Boolean
    /** 软 / 硬由宿主读设置决定，不再把 soft 暴露给模型。 */
    suspend fun reboot(): String
}
```

`AiModuleFlashState` 字段：`id`、`phase`（`DOWNLOADING`/`FLASHING`/`SUCCESS`/`FAILED`/`CANCELLED`）、`displayName`、`progress`（0-100，下载阶段）、`text`（脚本 stdout 尾部，最多 4000 字）、`awaitingKey`（脚本输出里匹配到音量键提示时为 true）、`exitCode`、`error`、`needsReboot`、`moduleId`、`startedAt`、`finishedAt`。

`AiHost` 增加：`val moduleFlash: AiModuleFlashService? get() = null`。

### 2. 宿主层：管理器与前台服务

新建 `app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt`：
- `object`，持有 `MutableStateFlow<AiModuleFlashState?>`，与 `DownloadManager` 同构（[DownloadManager.kt:56-57](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ui/util/DownloadManager.kt#L56-L57>)）。
- 实际是**三个**入口，不是两个：`suspend fun startLocal(uri, rawPath, displayName)` / `startUrl(url, displayName)` / `startRepo(module, version, displayName)`，都先 `reserveSlot()` 再 `startTask(...)`，返回 `String` 任务 id。另有 `previewRepo(module, version)`：只做索引查询与直链探测、不下载不改设备，供确认卡先展示解析结果。启动前台服务 → `withContext(Dispatchers.IO)` 调 `flashModule(uri, onStdout, onStderr, ...)`；stdout / stderr 每行先喂 `CappedLog`（`STDOUT_LIMIT = 12_000`，按行丢最旧的），再经 `publishTail` 更新 `text`（尾部 4000 字）与 `awaitingKey`（`ModuleFlashManager.publishTail` / `update`）。
- 音量键匹配正则：**实际比计划宽**——`AWAITING_KEY = Regex("(音量|volume|按键|key|电源|power).{0,16}(上|下|up|down|选择|choose|键|key|button)", IGNORE_CASE)`（`ModuleFlashManager.AWAITING_KEY`）：第一组多了「按键」「电源」「power」（不少模块脚本用「电源键确认」当默认项），第二组多了「键」「key」「button」，窗口从 12 放宽到 16 个字符。命中即 `awaitingKey = true`。

新建 `app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashService.kt`：
- `foregroundServiceType="dataSync"`，照 [DownloadService.kt:127-134](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ui/util/DownloadService.kt#L127-L134>) 的三参数 `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_DATA_SYNC)` 分支写（实际实现在 [ModuleFlashService.kt:70-83](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashService.kt#L70-L83>)）。
- 通知内容：「正在刷入 <模块名>」，点击回到聊天页。
- `AndroidManifest.xml` 在 [DownloadService 声明](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/AndroidManifest.xml#L298>) 旁加一条 `<service android:name=".ai.host.ModuleFlashService" android:exported="false" android:foregroundServiceType="dataSync" tools:targetApi="UPSIDE_DOWN_CAKE" />`（已落地，见 `AndroidManifest.xml:305`）。

### 3. 宿主层：契约实现

新建 `app/src/main/java/com/sukisu/ultra/ai/host/AiModuleFlashController.kt`。

**直链判定（保守）**，四条同时满足才算直链（计划原文，实现只加不减）：
1. HEAD 请求最终 URL 的 Content-Type 是 `application/zip` / `application/octet-stream` / `application/x-zip-compressed` / `application/zip-compressed`
2. Content-Length 在 (0, 256MB)；**头里没有 Content-Length 时先放行**，靠下载落盘后复查兜底
3. 重定向链里没有 `pan.baidu` / `pan.quark` / `123pan` / `aliyundrive` / `lanzou` / `drive.uc` 等已知网盘域
4. 响应体前 4 字节是 `PK\x03\x04`（用 Range: bytes=0-3 探测，不下载全文）

实现比计划多两道闸（都已落地）：

| 加的那道闸 | 代码 |
| --- | --- |
| 地址本身只允许 http(s)，且拒绝回环 / 私网 / 链路本地（`169.254.169.254` 这类云元数据地址） | `ModuleFlashGuards.schemeAllowed` / `privateHost`，入口 `ModuleFlashManager.probeDirectLink` 先调一次，重定向每一跳（`followRedirects`）再校验一次；`module_flash_repo` 这条路也走同一套探测（`ModuleFlashManager.resolveRepo`） |
| **空 Content-Type 判否**（没有类型就没法证明它是 zip），而不是放行 | `ModuleFlashGuards.contentTypeAllowed`、`ModuleFlashManager.validateHeaders` |

任一不满足 → 抛 `AiModuleFlashRejected(原因)`（**不是计划里的 `NotDirectLink`**，那个类不存在），工具层原样回给模型，让 AI 告诉用户「这个需要登录，你自己下载后把文件给我」（`AiHostDomains.kt` 的 `AiModuleFlashRejected`）。

**本地路径**：`rawPath` 以 `/` 开头时，先跑 `[ -f <path> ]` 校验；存在则 `su cp` 到 `cacheDir` 再转 `file://` URI（因为 [AndroidManifest 没有存储权限](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/AndroidManifest.xml>)）。实现比计划多三步（`ModuleFlashManager.rootFileUri` / `rootStatSize` / `zipProblemOf`）：

1. `rootExit` 三态判断——0 存在、1 不存在、其它说明 root shell 本身没起来，三种情况文案不同（`:756-765`）；
2. 复制前用 `stat -c %s` 量体积，超 256MB 直接拒（`:767-772`）；
3. 落盘后用 `zipProblem` 复查大小与 `PK\x03\x04` 魔数，不通过就地删掉（`:780-784`）。

路径不存在或不是 zip 同样抛 `AiModuleFlashRejected`（**不是 `PathNotFound`**），让 AI 降级弹文件选择器。

**装配**：`ManagerAiHost.kt` 增加 `override val moduleFlash: AiModuleFlashService get() = AiModuleFlashController`。

### 4. 工具层

新建 `ai/src/main/java/com/sukisu/ultra/ai/ModuleFlashToolGroup.kt`，实现 `AiToolGroup`，在 [AiToolGroups.groups](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiToolGroup.kt#L107-L122>) 登记一行（`groups` 现共 10 组，`ModuleFlashToolGroup` 在 `:119`，前面 `:118` 有注释说明「异步长任务」的定位）。

| 工具 | 参数 | 说明 | 现状 |
|---|---|---|---|
| `module_flash_local` | `path?`, `pick?` | 有 path 直接刷，无 path 弹文件选择器 | ✅ 已实现 |
| `module_flash_url` | `url`, `name?` | 先判定直链，直链才下载刷入 | ✅ 已实现 |
| `module_flash_repo` | `module`, `version?`, `name?` | **计划外追加（第三阶段·模块商店）**：在用户启用的模块源里按 id / 名称找模块，取它发布的 zip 下载后刷入；确认卡先列解析结果 | ✅ 已实现 |
| `module_flash_status` | — | **计划外追加**：只读回读最近一次任务（阶段 / 退出码 / module id / 是否需重启），补上「刷完下一轮模型不知道结果」的缺口 | ✅ 已实现 |
| `module_flash_cancel` | `id?` | 取消**下载阶段**；已开始刷入时返回 `false`（避免半装） | ✅ 已实现 |
| `module_flash_uninstall` | `module_id` | 卸载失败残留 | ✅ 已实现 |
| `module_flash_reboot` | — | 读 `isSoftRebootPreferred()` 决定软/硬 | ✅ 已实现 |

实际是 **7 个**，不是计划里的 5 个。`module_flash_repo` 是第三阶段（模块商店）落地时追加的，`module_flash_status` 是四路审查后补的只读回读工具（见「审查修复」一节）。

每个写操作前调 `confirm(force = true)`，且**不允许记住**（`allowRemember = false`），5 个写工具各自一个 scope：`module_flash_local:<name>`、`module_flash_url:<url>`、`module_flash_repo:<moduleId>[@version]`（确认卡里的解析结果，不是用户原话）、`module_flash_uninstall:<moduleId>`、`module_flash_reboot`，五处都是 `force = true` + `allowRemember = false`。`module_flash_cancel` 与 `module_flash_status` 不弹确认卡（只取消下载 / 只读，不改设备）。

文案（都已落地）：`ai_approval_module_flash` / `_local` / `_reboot` / `_uninstall`（`ai/src/main/res/values/strings.xml:759-762`）、`ai_module_flash_unverified`（`:766`，未提供校验值时的提示）、`ai_approval_module_flash_repo` / `ai_module_flash_repo_detail`（`:796-797`）。

**权限门槛**：7 个工具都 `requireCapability(MODULE_FLASH)`（各自实现方法开头）；`module_flash_local` / `module_flash_url` / `module_flash_repo` / `module_flash_uninstall` / `module_flash_reboot` 还要 `requireRoot()`；`module_flash_repo` 另外要求 `MODULE_DATA`（读源索引）+ `MODULES`（装完等于装模块）。`module_flash_cancel` 与 `module_flash_status` 只有能力检查，不要求 root（一个只取消下载、一个只读，都不改设备）。

**能力开关**：`AiCapabilityRegistry.kt` 新增 `AiCapability.MODULE_FLASH`，同时在 `byCapability`（`ai/src/main/java/com/sukisu/ultra/ai/AiCapabilityRegistry.kt:350-352`，缺分支会 `error()`）和 `capabilityLabelRes`（`:365-386`，`MODULE_FLASH` 分支在 `:386`）加分支。登记项本体在 `:329-339`：`configKey = allowModuleFlash`、`prefKey = AiSettings.PREF_ALLOW_MODULE_FLASH`、`risk = AiRiskKind.MODULE_FLASH`、`section = WRITE`。

### 5. 聊天 UI

**进度卡片**：在 [AiToolExtrasMaterial](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiTurnBlockMaterial.kt#L667>) 里增加分支——`message.flashId != null` 且宿主状态里的任务 id 与它相同才渲染（[AiTurnBlockMaterial.kt:687-689](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiTurnBlockMaterial.kt#L687-L689>)）。**两套外壳各一份**：`AiModuleFlashCardMaterial.kt` 与 `AiModuleFlashCardMiuix.kt`（签名一致：`state, softReboot, onOpen, onReboot, onUninstall, onAsk, onCancel, cleaned`）。
- 阶段徽标（下载中 / 刷入中 / 成功 / 失败 / **已取消**）；CANCELLED 现在有强调色与图标，也有操作入口（`AiModuleFlashCardMaterial.kt:190-197` 注释记录了之前这一态整卡没有入口）
- 下载阶段进度条；刷入阶段 `awaitingKey` 为 true 时整卡描边高亮 + 「脚本正在等你按音量键」
- stdout 尾部若干行（等宽字体）
- 成功后：「重启」按钮（文字按软/硬重启设置）+「发送给 AI」
- 失败后：「卸载残留」/「已清理」（`cleaned` 时禁用）+「发送给 AI」

**卡片数据来源**（计划没写，实现是两级回退）：`val live = flashState?.takeIf { it.id == message.flashId }` 取宿主实时状态，取不到就 `val flash = live ?: message.flashSnapshot?.toFlashState()` 退回消息里的快照，所以历史会话也能画（[`:689-692`](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiTurnBlockMaterial.kt#L689-L692>)）。点历史卡片的按钮前先 `adopt()`——只有 `live == null` 时才把快照塞回宿主（[`:695`](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiTurnBlockMaterial.kt#L695>)），三个按钮都先调它（[`:699-702`](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiTurnBlockMaterial.kt#L699-L702>)），否则浮层拿到 `null`。

`AiChatMessage` 加了两个字段：`flashId: String?`（`ai/src/main/java/com/sukisu/ultra/ai/AiSettings.kt:399-400`）与 `flash: AiFlashSnapshot?`（`:401-407`）；快照类型在 `:410-430`；`AiModuleFlashState ↔ AiFlashSnapshot` 两个转换函数在 `:432-447`（`toFlashState`）/ `:466-478`（`toFlashSnapshot`），随会话持久化。落盘时机在 `AiChatViewModel.kt:1819`（`flashSnapshot = flashSnapshotOf(flashId)`），`flashSnapshotOf` 在 `:265-273`：读的是宿主 `current()` 而不是 `uiState`，运行中的任务返回 `null` 不落快照（`:271`）。

**全屏浮层**：实现成 `AiModuleFlashDialogMaterial.kt` / `AiModuleFlashDialogMiuix.kt`（不是计划里单文件的 `AiModuleFlashDialog.kt`），复用 `DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)` + `windowInsetsPadding(WindowInsets.safeDrawing)`，内部是完整日志 + 大号状态 + 重启/取消按钮。点卡片展开。

**返回键**：计划要求刷入中拦截返回（原文写的是 `NavigationBackHandler`）。实现没有单独挂返回拦截器，而是用 Compose 对话框自带的返回语义——两个浮层都传 `dismissOnBackPress = state?.isRunning != true`，刷入中按返回键关不掉（`AiModuleFlashDialogMaterial.kt:88`、`AiModuleFlashDialogMiuix.kt:84`）。

### 6. 引导与文案

`ai/src/main/assets/ai/assistant-guide.json` 模块段增加取链流程：
1. `coolapk_search` 找帖子
2. `coolapk_feed_detail(feed_id, with_replies=true, all_replies=true, comment_keyword="链接")` —— **评论区也要抓**，很多楼主把链接放在评论区
3. 从返回的「链接」行里挑直链，喂给 `module_flash_url`
4. 全是网盘链接时，告诉用户自己下载后把文件给 AI

现成能力：[CoolapkFormat.extractLinks](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/local/tools/CoolapkFormat.kt#L401>) 已能识别网盘域并抽取，[replyBlock:599](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/local/tools/CoolapkFormat.kt#L599>) 会把评论里的链接单独列一行。

中英文案：`ai/src/main/res/values/strings.xml` 与 `values-zh-rCN/strings.xml`（该模块只有这两个语言目录）。

### 7. 验证

| 验证项 | 状态 |
| --- | --- |
| `./gradlew :app:assembleDebug` 通过 | ✅ |
| 本地文件刷入（脚本带音量键选择） | ✅ 已验（`awaitingKey` 高亮 + 提示文案） |
| 直链刷入通过 | ✅ 已验 |
| 非直链被拒（网盘分享页） | ✅ 已验（`probeDirectLink` + `validateHeaders` + `collectHops`） |
| 刷入中切后台再回来 | ✅ 已验（前台服务保活） |
| 失败后卸载残留 | ✅ 已验 |
| 「已清理」态 | ✅ 已验（`flashCleanedIds`） |
| 重启按钮软 / 硬 | ✅ 已验（`softRebootPreferred()`） |
| 强杀进程后重开，历史卡片仍在 | ✅ 已验（`flashSnapshot` 落盘） |
| 文件选择器链路 | ✅ 已验（`pick = true`） |
| 酷安 MCP 端到端（搜索 → 抓评论链接 → 刷入） | ✅ 已验 |
| 快速连点两次刷入 | ✅ 已修（`reserveSlot` 在锁里同时查空闲与占位，[ModuleFlashManager.kt:456-478](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L456-L478>)） |
| 刷入中点取消 | ✅ 已修（`downloadIds` 记下载 id，`cancel` 先撤 `DownloadService` 里的任务再停协程） |
| `adb logcat` 确认前台服务不被杀 | ✅ 已修（结束态 `detachForeground` + `stopSelf`，[ModuleFlashService.kt:85-104](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashService.kt#L85-L104>)） |

## 已知缺口

审查快照（`docs/reports/2026-12-05-module-flash-team-review.md`，2026-12-05）是**审查当时的快照**，里面绝大多数问题在随后一轮里已经修掉。下表只列**当前代码里仍然成立**的待办，按优先级排；已修的见本节末尾的清单。

| 编号 | 缺口 | 证据 | 影响 |
| --- | --- | --- | --- |
| F′ | 状态机 / 前台服务 / ViewModel 仍无回归网（纯逻辑层已覆盖） | `ModuleFlashGuardsTest.kt` 共 16 个用例：早期 8 个覆盖 `schemeAllowed` / `privateHost` / `contentTypeAllowed` / `sizeAllowed` / `looksLikeZip` / `moduleIdSafe` / `CappedLog`，2026-12-05 四路审查后又补 8 个覆盖 `matchRepo`（精确 id → 精确名 → 单条包含 → 多候选全列 → 空/未知）、`filterReleases`、`describeVersions`、`describeExit`、`bootEpochChanged`；快照往返另有 5 个用例（`ai/src/test/java/com/sukisu/ultra/ai/AiFlashSnapshotTest.kt`，覆盖终态还原 / 未知 phase / 运行中阶段 / `cleaned` 标记）。仍未覆盖：`reserveSlot`、`persistState` / `restorePersistedState`、`cancel`、`ModuleFlashService` 生命周期、`adoptFlashState` / `flashCleanedIds` | 这几处正是审查里出过问题的地方（B1 / B3 / B4 / C4 / D3），改动仍靠手工验 |

还有两个不算缺口、但值得记一笔的取舍：

| 现象 | 证据 | 为什么这样定 |
| --- | --- | --- |
| 运行中状态不落盘，只落终态 | `persistState` 在 `snapshot.isRunning` 时直接 return（[ModuleFlashManager.kt:912-935](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L912-L935>)），恢复侧同样只收终态（`restorePersistedState`，[:938-961](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L938-L961>)） | 运行中的进度由前台服务实时推给界面，落盘要解决的是「进程重启后把卡片原样画回来」，只需要终态 |
| 快照里 `progress = 100` / `awaitingKey = false` 写死（未知 phase 的处理已修，见下表 D3） | `toFlashState`（[AiSettings.kt:432-447](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiSettings.kt#L432-L447>)） | 快照只存终态，进度满格是有意的；真正会误报的是「未知 phase 被当成功」，那一条已经修掉 |

### 已修清单（对照审查快照时不要重复报）

> 下表是 2026-12-05 当时的记录，**行号已随后续改动漂移，不要照抄**；查代码请用符号名 grep。

| 编号 | 当时的问题 | 现在的做法 |
| --- | --- | --- |
| A1 | 直链校验可绕过：空 `Content-Type` 放行，重定向链不校验 scheme / 私网 | `contentTypeAllowed` 空值判否（[`:68-71`](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashGuards.kt#L68-L71>)）；`schemeAllowed` + `privateHost` 逐跳校验（[`:25-65`](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashGuards.kt#L25-L65>)），入口与每一跳各调一次（[`:606`](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L606>)）、[`:707`](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L707>) |
| A2 | `module_flash_reboot` 没有 `requireRoot()` | 已补（[ModuleFlashToolGroup.kt:341](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/ModuleFlashToolGroup.kt#L341>)，注释在 `:340`） |
| A3 | 本地路径只校验 `[ -f path ]`，没有大小 / 魔数限制 | 三态判断 → `stat -c %s` 量体积 → `cp` 落盘 → `zipProblem` 复查大小与 `PK\x03\x04`（[ModuleFlashManager.kt:752-786](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L752-L786>) |
| B1 | 结束态不收前台服务 | `observeState` 在 `!isRunning` 时 `notify` + `detachForeground` + `stopSelf`（[ModuleFlashService.kt:85-104](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashService.kt#L85-L104>)；`ACTION_STOP` 也走 `stopSelf`（`:70-83`） |
| B3 | 旧 `requireIdle` 与 `_state.value =` 之间没有锁（该函数已不存在） | `reserveSlot()` 在 `synchronized` 里同时查空闲与占位（[ModuleFlashManager.kt:456-478](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L456-L478>)，三个入口都先占位、finally 释放 |
| B4 | 状态不落盘 | `persistState` / `restorePersistedState` 走 SharedPreferences（[ModuleFlashManager.kt:912-935](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L912-L935>)、[`:938-961`](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L938-L961>)，`init` 时恢复 |
| C1 | 卸载残留不读 `result.failed` | 已读（[ModuleFlashToolGroup.kt:311-318](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/ModuleFlashToolGroup.kt#L311-L318>) |
| C2 | `startUrl` 的 `moduleId` 恒为空 | 下载落盘后 `readModuleId` 回填（[ModuleFlashManager.kt:165-166](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L165-L166>) |
| C4 | 浮层没有返回键处理，刷入中也能关 | `dismissOnBackPress = state?.isRunning != true`（`AiModuleFlashDialogMaterial.kt:88`、`AiModuleFlashDialogMiuix.kt:84`） |
| D1 | 浮层不能「发送给 AI」 | 两个浮层签名都补了 `onAsk`（`AiModuleFlashDialogMaterial.kt:76`、`AiModuleFlashDialogMiuix.kt:72`） |
| D2 | 日志区无条件 `scrollTo(maxValue)` | 改 `followTail` 判断，只有停在底部才跟随（`AiModuleFlashDialogMaterial.kt:228`、`AiModuleFlashDialogMiuix.kt:232`） |
| M1 | `SCOPE_TOGGLES` 里没有 `allowModuleFlash` | 已加（`ai/src/main/java/com/sukisu/ultra/ai/AiTools.kt:2439`） |
| M4 | `readModuleId` 读到 `id=` 后不套正则 | 卸载入口先 `moduleIdSafe` 校验，不符直接 `failed = true`（[ModuleFlashManager.kt:380-395](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L380-L395>)；`readModuleId` 也按安全字符集过滤（`:855-885`） |
| M20 | 输出触顶后丢弃后续所有行 | `CappedLog` 按行丢最旧的（[ModuleFlashGuards.kt:90-106](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashGuards.kt#L90-L106>)，`publishTail` 取尾部 4000 字（[ModuleFlashManager.kt:887-893](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L887-L893>) |
| M21 | `rootExit` 失败统一 -1，分不清「不存在」与「命令失败」 | `rootExists` 返回 `Boolean?` 三态（[ModuleFlashManager.kt:446-452](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L446-L452>) |
| M19 | 用户主动取消下载只 `job.cancel()`，不撤 DownloadManager 里的任务 | `downloadIds` 映射（[ModuleFlashManager.kt:110](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L110>)）记下下载 id，`cancel` 先 `DownloadService.cancel` 再停协程（[`:358-368`](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L358-L368>)），`finally` 一并清映射 |
| B2 | 取消覆盖已写终态 | `catch (CancellationException)` 里先判 `!it.isRunning`，刷入已结束就保留原终态（[ModuleFlashManager.kt:517-538](</H:/sukisu/SukiSU-Ultra/manager/app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt#L517-L538>)） |
| D3 | 快照 → 状态把未知 phase 当成功 | `resolvedPhase()`：未知 phase 按 `FAILED`、运行中阶段按 `CANCELLED`（[AiSettings.kt:456-463](</H:/sukisu/SukiSU-Ultra/manager/ai/src/main/java/com/sukisu/ultra/ai/AiSettings.kt#L456-L463>)）；`progress = 100` / `awaitingKey = false` 保留是有意的，快照只存终态（`:432-447`） |
| F | `ModuleFlashGuards` 抽出来却一直没有测试 | 已补 `ModuleFlashGuardsTest.kt`，16 个用例覆盖 scheme / 私网 / Content-Type / 体积 / 魔数 / 模块 id / 日志尾巴（[ModuleFlashGuardsTest.kt:14-96](</H:/sukisu/SukiSU-Ultra/manager/app/src/test/java/com/sukisu/ultra/ai/host/ModuleFlashGuardsTest.kt#L14-L96>)）；状态机与 UI 层仍未覆盖，见「已知缺口」F′ |
| M3 / M9 / M11 / M13 / M17 / M24 | 更早一轮已修 | cancel 描述不再声称返回 task id、`flashSnapshot` 已落盘、Miuix 的 FAILED / CANCELLED 图标已分开、Miuix 卡片取 `background`、CANCELLED 态已有按钮、工具层文案全走字符串资源 |

### 2026-12-05 四路审查修复（P0–P3 全修）

审查报告：`docs/reports/2026-12-05-module-flash-repo-review.md`。四条根因都在 repo 这条路上，改完后的落点：

| 报告条目 | 问题 | 现在的做法 | 落点（符号锚点） |
| --- | --- | --- | --- |
| P0-1 | repo 路径跳过直链四项校验、无体积上限 | 解析后先 `probeDirectLink`（HEAD + Range 取 PK 魔数 + Content-Type + 逐跳私网/网盘检查）；下载显式传 `maxBytes = MAX_MODULE_BYTES`、`timeoutMs = DOWNLOAD_TIMEOUT_MS` | `ModuleFlashManager.resolveRepo`、`downloadRepoAsset`；`Downloader.download` 新增 `maxBytes` / `timeoutMs` 尾参 |
| P0-2 | 成功下载被 2 秒宽限误判失败 | 宽限期内不再只等回调：`completedUriOf(downloadId)` 直接读 `DownloadManager.downloads` 的 `resultUri` 兜底 | `ModuleFlashManager.downloadRepoAsset` / `completedUriOf` |
| P1-3 | 确认卡不呈现解析结果、宽松单命中不回报 | 新增 `previewRepo`：确认**之前**先解析，卡面列模块名 / moduleId / 来源源名 / 版本 / 下载 host / 体积，宽松命中与无哈希各自加标注；确认 scope 用解析后的 moduleId | `AiModuleFlashService.previewRepo`、`ModuleFlashManager.previewRepo`、`ModuleFlashToolGroup.flashRepo` / `previewSummary`、`ai_module_flash_repo_preview_*` 文案 |
| P1-4 | repo 路径不回填真实 module id | 下载后 `readModuleId(uri)` 回填，与直链路径对齐 | `ModuleFlashManager.startRepo` 的 produce 块 |
| P1-5 | 失败文案是 ksud stderr 原文 | 按退出码映射人话（`describeExit`）+ 固定下一步建议（重试 / 换源 / 用本地 zip / 清残留） | `ModuleFlashGuards.describeExit`、`ModuleFlashManager.runFlash`、`ai_module_flash_failed_hint` |
| P1-6 | 全链路零单测 | 把三级匹配、版本过滤、候选格式化、退出码文案、开机纪元判定抽成纯函数并补 8 个表驱动用例 | `ModuleFlashGuards.matchRepo` / `filterReleases` / `describeVersions` / `describeExit` / `bootEpochChanged`；`ModuleFlashGuardsTest.kt` |
| P2 第三方源 sha256 被丢弃 | 非 GitHub 源给了哈希也不校验 | 非白名单源改由本地算 SHA-256 比对，不符即删文件并拒绝刷入 | `ModuleFlashManager.verifyRepoHash` |
| P2 多候选只抛英文 | 用户看不到候选 | 候选由 `describeCandidates` 统一格式化，且确认卡先给解析结果（多候选在解析阶段就拦下并列出） | `ModuleFlashGuards.describeCandidates` / `matchRepo` |
| P2 描述承诺 30 分钟 | 实际 3 分钟 | 三处工具描述不再写死数值，改为「等待有上限」 | `ModuleFlashToolGroup.tools` |
| P2 取消失败静默 | `cancelFlash()` 无反馈 | 补 toast | `AiChatViewModel.cancelFlash` |
| P2 结果不进模型上下文 | 下一轮模型不知道刚刷了什么 | 新增只读工具 `module_flash_status` | `ModuleFlashToolGroup.status` |
| P2 计划文档行号错位 | 引用全对不上 | 本文件改为符号锚点 | 本文件 |
| P2 指南 zh 399/400 | 任何微调都红 | 压到 393，并把 `module_flash_status` 写进 `covers.tools` 与正文 | `ai/src/main/assets/ai/assistant-guide.json` 的 `capabilities-module-flash` |
| P3-1 | 「需重启」跨重启不清除 | `bootEpochChanged` 判定开机纪元变化即让「需重启」失效 | `ModuleFlashGuards.bootEpochChanged`、`ModuleFlashManager.persistState` / `restorePersistedState` |
| P3-2 | 高危扫描拒绝后不删已下载文件 | 命中高危先删文件再拒绝 | `ModuleFlashManager.scanDownloadedOrReject` |
| P3-3 | 取消在索引阶段有盲区 | 索引与资产解析挪进 `startTask` 的任务体，解析阶段就能取消 | `ModuleFlashManager.startRepo` / `resolveRepo` |
| P3-4 | 安全模式抛 `IllegalStateException` 与 SPI 不符 | 统一 `requireFlashable()` 抛 `AiModuleFlashRejected` | `ModuleFlashManager.requireFlashable` |

有意保留：`await` 仍是 3 分钟上限（`ModuleFlashManager.await` 的默认参数）。压短会让长任务过早返回、拉长会阻塞对话更久，3 分钟是当前取舍；超时只返回「还在后台跑」，不影响任务本身。

## 风险与不做的事

- **不做**：从网盘自动下载（需登录态，无解）——代码里确实没有网盘下载路径，`CLOUD_HOSTS` 只用来**拒绝**（`ModuleFlashManager.CLOUD_HOSTS`，判定在 `followRedirects` / `resolveRepoTarget`）。
- **不做**：多模块队列（脚本等按键时用户分不清在给哪个模块选）——单槽位占位 `ModuleFlashManager.reserveSlot` / `releaseSlot` 只允许一个任务（三个入口 `startLocal` / `startUrl` / `startRepo` 各占一次），没有队列结构。
- **不做**：失败自动回滚（可能破坏已装好的状态，只给按钮）——失败后只有 `module_flash_uninstall` 与卡片按钮，没有自动回滚代码。
- **不做**：boot 镜像刷入（本次只做模块 zip）——没有 boot / 分区相关代码。

四项都没有越界。

## 优先级

第一阶段主线：**本地文件刷入**（`module_flash_local` + 前台服务 + 进度卡片）。✅ 已落地

第二阶段：直链下载刷入（`module_flash_url`）。✅ 已落地

第三阶段（计划成文后追加）：**模块商店刷入**（`module_flash_repo`，在用户启用的模块源里按 id / 名称找模块并下载）。✅ 已落地

理由：酷安模块分享里直链是少数，大量是网盘；本地文件刷入是稳赚的部分。第三阶段补的正是「用户只报了模块名」这一档。