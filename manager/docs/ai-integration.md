# AI 助手接入规范（manager）

适用于 `manager/` 下所有新功能。目标只有一个：**用户装出来的新功能，AI 助手知道它存在、知道能不能动它、动了会问。**

这份文档是规则正文；`manager/AGENTS.md` 第 5 节只是入口。

## 1. 判定：什么必须接入

| 改动类型 | 必须接入 | 说明 |
| --- | --- | --- |
| 新增用户可执行动作（写设置、改数据、安装/卸载、重启、清理、上传、评论） | ✅ | 工具 + 授权能力 + 目录条目 |
| 新增页面，或给已有页面加可跳转分区（tab / section） | ✅ | 目录条目，`open_page` 要能指路 |
| 新增设置页锚点（`SettingsSection`）或助手设置分节（`AiSettingsTarget`） | ✅ | 锚点也是入口：没落点时助手能滚过去却说不清那是啥 |
| 新增设置项（开关 / 数值 / 选择） | ✅ | `settings_*` 白名单 + 目录条目 |
| 新增只读数据，且属于已有能力域 | ✅（低成本） | 复用既有能力，只加工具 + 目录条目 + 指南条目 |
| 新增只读的**助手自身配置**元数据（如 MCP 清单） | ✅（低成本） | 不挂能力（与 `app_features` 同口径）：清单只回答「有哪些东西」，写操作照旧被能力开关拦住 |
| 纯样式调整、bug 修复、性能、内部重构、日志 | ❌ | 不接入；但被助手引用的文案要同步 |
| 只改 AI 模块自身 | ❌ | 跑契约测试即可 |

一句话口径：**用户能点的东西，助手也要能点，或者明确说清为什么不能点。**

## 2. 四层契约

| 层 | 位置 | 职责 |
| --- | --- | --- |
| 能力登记表 | `app/src/main/java/com/sukisu/ultra/ai/AiCapabilityRegistry.kt` | 授权粒度、默认值、风险等级，单一真值源 |
| 工具组 | `app/src/main/java/com/sukisu/ultra/ai/AiToolGroup.kt`（`AiToolGroups.all`） | 工具声明 `AiToolSpec` 与执行 `run` |
| 宿主 SPI | `app/src/main/java/com/sukisu/ultra/ai/api/AiHost.kt` + `app/src/main/java/com/sukisu/ultra/ai/host/*Controller.kt` | root、权限、文件选择、UI 侧动作 |
| 页面目录 | `app/src/main/java/com/sukisu/ultra/ai/host/AiFeatureCatalog.kt` | 助手能说清「有什么页面 / 在哪 / 能不能开」 |

## 3. 两档成本

**A 档：复用既有能力（大多数情况）**

动作落在已有能力域内（例如又一个备份操作、又一个模块操作），只加：`AiToolSpec` + `run` 分支 + 目录条目 + 文案。**不要**新增能力开关。

**B 档：出现新的授权边界才加 `AiCapability`**

判断标准：这个动作会让用户面临一类**以前没同意过的风险**（第一次读通讯录、第一次改内核参数、第一次联网上传）。是→B 档，共 8 处改动：

1. `AiCapability` 枚举加项；
2. `AiConfig` 加布尔字段（除只读域，默认值必须是关闭）；
3. `AiSettings` 的 load/save 接上偏好键；
4. 登记表 `entries` 加一条 `AiCapabilitySpec`（`configKey` / `prefKey` / `labelRes` / `summaryRes` / `read` / `write` / `section`，写操作给 `risk`）；
5. 补 label / summary / 风险正文三条字符串资源，中英文都要；
6. 宿主侧 controller 实现 SPI 方法，并在 `AiHostImpl` 转发；
7. 目录条目的 `capability = …` 指到新能力（关掉开关后该页面必须变成不可开）；
8. 需要「本次请求单独授权」时，补 `AiPermissionRequiredException(capability)` 的处理。

> 登记表**只增不改顺序**：它的顺序就是主页卡与设置页的渲染顺序。

## 4. 落地清单（六步）

1. **定能力**：A/B 二选一，写下理由（一句话注释即可）。
2. **写工具**：加到对应工具组；新域就新建 `XxxToolGroup`（实现 `AiToolGroup`）并在 `AiToolGroups.all` 登记一行。`run` 里**先** `context.requireCapability(...)`，再 `context.requireRoot()`；写操作一律 `context.confirm(title, detail, force = true)`。
3. **接宿主**：`AiHost` 加方法 → `AiHostImpl` 转发 → 具体 controller。新 domain 就新建 controller，不要往 `AiChatViewModel` 里堆。
4. **可撤销**：不可撤销或影响设备的动作必须走确认卡；用户拒绝时返回 `context.denied()`，不要静默返回成功。
5. **进目录**：`AiFeatureCatalog.entries` 加 `entry(...)`，`target` 指到 `ManagerAiTarget.Push(Route.Xxx())` 或 `ManagerAiTarget.Tab(...)`。只有入口页才 `openable = true`；需要参数的详情页 `openable = false` + 写 `requires` 和 `solution`，同时把路由名登记进 `AiFeatureCatalog.parameterizedRouteNames`（这些页面由 `open_*` 工具按参数现造 target，目录里查不到）。
   - **设置项要带锚点**：新加 `SettingsSection` 常量时，目录里给一个 `ManagerAiTarget.Tab(BottomBarDestination.Setting, 新锚点)` 条目；不想单独立条目就在 `AiFeatureCatalogSettingsAnchorCoverageTest.foldedAnchors` 写清「由哪条条目代表 + 原因」。锚点没进 `ALL`、目录用了不存在的锚点，都会被测试拦下。
   - **助手设置分节**：AI 设置页加分组时，`AiSettingsTarget` 加枚举项 → `AiFeatureCatalog.aiSettingsTargetFor` 加锚点别名 → `AiSettingsScreen` 加 `BringIntoViewRequester` 与两套外壳的 `focusXxx` 参数。漏一处，`open_page(ai_settings, section=…)` 只能回到页顶。
6. **补文案**：label / summary 走字符串资源；工具 `description` 与同域现有工具口径保持一致。
   - **补指南条目**：新工具写进 `app/src/main/assets/ai/assistant-guide.json`——工具名加进某条的 `covers.tools`，并在该条 `body.en` / `body.zh` 里出现同一个名字。`AssistantGuideTest` 两条断言分别拦「工具没被任何条目覆盖」与「声明覆盖但正文没写」；中文正文必须 200–450 字。

**不要**再往 `AiTools.kt` 那个大 `when` 里加分支。工具组存在的唯一目的就是以后不再碰它。

## 5. 现有工具组对照

| 工具组 | 授权能力 | 工具名 |
| --- | --- | --- |
| `BackupToolGroup` | `BACKUP` | `backup_run` / `backup_restore` / `backup_delete` / `backup_import` / `backup_overview` / `backup_list` / `backup_auto` / `backup_cloud` |
| `PackageRenameToolGroup` | `PACKAGE_RENAME` | `package_rename_status` / `package_rename` |
| `ModuleOpsToolGroup` | `MODULE_DATA` + `MODULE_OPS` | `module_ops_detail` / `module_ops_set_enabled` / `module_ops_uninstall` / `module_ops_run_action` / `module_ops_check_updates` |
| `KmodToolGroup` | `MODULE_DATA`（仅 `kmod_list`）/ `MODULE_OPS`（其余 5 个） | `kmod_list` / `kmod_install` / `kmod_update` / `kmod_load` / `kmod_unload` / `kmod_remove` |
| `ProxyToolGroup` | `PROXY` | `proxy_status` / `proxy_resolve` / `proxy_set_mode` / `proxy_refresh` |
| `MaintenanceToolGroup` | `MAINTENANCE` | `maintenance_status` / `maintenance_read_sulog` / `maintenance_clean_sulog` / `maintenance_delete_sulog` / `maintenance_set_sulog_enabled` / `maintenance_set_selinux` / `maintenance_export_bugreport` / `maintenance_kernel_blocklist` / `maintenance_set_kernel_blocklist` |
| `SettingsToolGroup` | `SETTINGS` | `settings_keys` / `settings_read` / `settings_write` / `settings_set_dynamic_wallpaper` / `settings_clear_dynamic_wallpaper` |
| `ThemeStoreToolGroup` | `THEME_STORE_READ`（读）/ `THEME_STORE_WRITE`（写） | `theme_store_overview` / `search` / `downloads` / `history` / `comments` / `my_themes` / `download` / `delete_download` / `post_comment` / `follow` / `withdraw`（实际名均带 `theme_store_` 前缀） |
| `ModuleFlashToolGroup` | `MODULE_FLASH`（整组一个开关；`module_flash_repo` 另需 `MODULE_DATA` + `MODULES`） | `module_flash_local` / `module_flash_url` / `module_flash_repo` / `module_flash_status` / `module_flash_cancel` / `module_flash_uninstall` / `module_flash_reboot` |
| `McpToolGroup` | 无（纯本地只读元数据） | `mcp_servers`（设置里缓存的服务器清单：id / 名称 / 启停 / 工具数 / 内置本地工具集；不发网络请求，所以不受 `allowWebAccess` 限制；活体工具清单仍用 `mcp_list`） |

表的顺序与 `app/src/main/java/com/sukisu/ultra/ai/AiToolGroup.kt:107-122` 的 `AiToolGroups.groups` 一致，共 10 组；新工具组要在那里登记一行，否则工具不会被注册。`KmodToolGroup` 是 6 个内核模块工具（`KmodToolGroup.kt:12`），`ModuleFlashToolGroup` 是 7 个刷入工具（`ModuleFlashToolGroup.kt:12-25` 的类注释写明能力开关、root 门槛与「为什么阻塞到收尾」）。

存量工具（root 查询、超级用户、模块、扩展、主题、问答、导航等）仍在 `AiTools.kt` 的 `when` 里，只作为历史包袱；查某个能力的现有入口用 `grep -n "requireCapability" app/src/main/java/com/sukisu/ultra/ai/`。

## 6. 异步长任务型能力

第 5 节的工具大多是「一次调用、一个返回值」。刷入模块不是：宿主侧要下载、跑 `ksud`、等脚本收尾，用户可能切后台、杀进程、中途取消，结果还要能在几天后的历史会话里画得出来。这类能力（现有：模块刷入；将来若有刷机、备份还原、批量导出）走下面这套链路，**不要**照抄普通工具「立刻返回、结果塞一行文本」的写法。

### 6.1 五段链路

| 段 | 谁做 | 做什么 | 证据 |
| --- | --- | --- | --- |
| ① 提前交 id | 工具层 `context.onFlash(id)` | `start()` 拿到任务 id 后**先**交给界面，再去阻塞等结果 | `app/src/main/java/com/sukisu/ultra/ai/ModuleFlashToolGroup.kt`（`startAndAwait` 里调 `onFlash`）；`AiToolContext.onFlash` 定义在 `AiToolGroup.kt:37`，`AiTools.kt:234` 与 `:257` 转发 |
| ② 工具层阻塞 | `service.await(id)` | 一直挂到任务收尾，把宿主**已经渲染好**的文本原样当工具结果返回 | `ModuleFlashToolGroup.kt`（`startAndAwait`）；契约 `app/src/main/java/com/sukisu/ultra/ai/api/AiHostDomains.kt`（`AiModuleFlashService.await`） |
| ③ 界面订阅 | 卡片按 `flashId` 订阅宿主状态 | `observe(listener)` 返回 `AutoCloseable`；ViewModel 只订阅一次，界面销毁时关掉 | 契约 `AiHostDomains.kt:268`；实现 `app/src/main/java/com/sukisu/ultra/ai/host/AiModuleFlashController.kt:26-36`；订阅 `AiChatViewModel.kt:231-243` |
| ④ 收尾落快照 | 工具收尾时把 `AiModuleFlashState` 转成 `AiFlashSnapshot` 塞进这条助手消息 | 进程被回收后重进会话，卡片按快照原样重画（只读，进度类字段不再变） | `AiSettings.kt:410-430`（快照类型）、`:466-478`（状态→快照）、`:407`（消息字段 `flash`）；落盘时机 `AiChatViewModel.kt:1819`；取快照走 `:265-273` 的 `flashSnapshotOf`（读 `current()` 而不是 `uiState`，运行中的任务不落快照） |
| ⑤ 前台服务保活 | 刷入期间常驻通知 | 用户切后台 / 锁屏时任务不被回收；`setOngoing(isRunning)` 让结束态的通知可划走 | `app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashService.kt:70-83`（`onStartCommand`）、`:85-104`（终态收尾）、`:136`（`setOngoing`）；`app/src/main/AndroidManifest.xml:305` 声明 `foregroundServiceType="dataSync"` |

### 6.2 为什么不能立刻返回 id

「先把 id 返回给模型，让模型下一轮再问结果」看起来更简单，实际会丢结果：

1. **模型这一轮已经结束了。** 立刻返回的话模型只能回一句「开始了」，真正的结论（成没成功、要不要重启、要不要卸载残留）几十秒后才出现，而那时工具调用早已返回，模型不会自己回来再问一次。
2. **用户切回聊天时结果已经丢了。** 任务状态只活在宿主进程内存里，用户切走、锁屏、进程被回收，卡片就查不到这条任务了。
3. **所以工具必须阻塞到收尾**，模型才能在同一轮里读到 `describe()` 拼好的终态文本（`app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt:964-997`：阶段、exit code、module_id、重启提示、错误、输出尾部），并据此决定下一步。这段设计意图写在 `ModuleFlashToolGroup.kt:7-19` 的类注释里。

等待期间界面不卡：进度走 ③ 的订阅，与工具调用是否返回无关。兜底有两层：

1. **工具等待超时 3 分钟**（`ModuleFlashManager.kt:629-646`，`await(id, timeoutMs)` 默认 3 分钟）。这个上限压短是刻意的：工具阻塞期间整条对话被占住，设 30 分钟时「脚本等音量键」这类任务会把对话锁死半小时。超时不代表失败——后台照跑、卡片照更新，返回文案请模型告诉用户看卡片，用户随时可以点卡片上的「发送给AI」再问结果。
2. **刷入阶段看门狗 10 分钟**（`ModuleFlashManager.kt:92-100` `FLASH_TIMEOUT_MS`、`:841-862`）。进了刷入阶段后 `flashModule` 是阻塞 JNI，脚本/ksud 真挂起时下载、索引那两层的超时都不再兜底；超时后只把内存状态收敛成 `FAILED`、释放单槽位、停前台服务，结果以之后回读模块列表为准（可能已部分安装）。

### 6.3 新增一个异步长任务型能力要动的地方

| 处 | 改什么 | 证据 |
| --- | --- | --- |
| 契约 | `app/src/main/java/com/sukisu/ultra/ai/api/` 加 `XxxService` 接口：状态类带 `phase` 枚举与 `isRunning`，方法返回**已渲染文本**而不是结构化对象 | `AiHostDomains.kt`（`AiModuleFlashService`、`AiModuleFlashPhase`、`AiModuleFlashState`） |
| 宿主 SPI | `AiHost` 加可空属性，默认 `null`；宿主没接时工具直接回一句「没接入」 | `AiHost.kt:79-80`；`ModuleFlashToolGroup.kt:23-24`（`NO_SERVICE`） |
| 控制器 | `object` 实现接口；`observe` 用 `CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)` collect 管理器状态，返回 `AutoCloseable { job.cancel(); scope.cancel() }` | `AiModuleFlashController.kt:26-36` |
| 工具上下文 | `AiToolContext` 加 `onFlash`（默认空实现，老调用点不用改） | `AiToolGroup.kt:37`；`AiTools.kt:234`、`:257` |
| 工具 | 顺序固定：`start()` → `context.onFlash(id)` → `service.await(id)`；启动被拒时**原样回传** `AiModuleFlashRejected.message`，不加 `Error:` 前缀（那条消息本身就是给模型的行动指引） | `ModuleFlashToolGroup.kt:253-274` |
| 消息字段 | `AiChatMessage` 加 `flashId: String?` 与 `flash: AiFlashSnapshot?`，随会话一起序列化 | `AiSettings.kt:399-400`（`flashId`）、`:407`（`flash`）、`:410-430`（快照类型） |
| ViewModel | UI 状态 `flashState` / `flashSoftReboot` / `flashDialogVisible` / `flashCleanedIds` / `flashOwnerSessionId`（后两个负责「已清理」与跨会话隔离）+ `observeFlashState` / `adoptFlashState` / `flashSnapshotOf` | `AiChatViewModel.kt:199-208`、`:231-243`、`:251-257`、`:265-273` |
| UI | 进度卡片 + 全屏浮层，**两套外壳各一份**（Material / Miuix） | `AiTurnBlockMaterial.kt:692-705`、`AiModuleFlashCardMaterial.kt:56-65`、`AiModuleFlashDialogMaterial.kt`，以及对应的 Miuix 两个文件 |
| 保活 | 前台服务 + manifest 声明 | `ModuleFlashService.kt`；`AndroidManifest.xml:305` |

### 6.4 四个易踩的坑

| 坑 | 现象 | 正确做法 / 现状 |
| --- | --- | --- |
| 把快照当状态用 | 历史卡片显示「下载中 0%」永远不动 | 快照只存终态（`AiSettings.kt:413-414` 注释）；运行中进度一律走 ③ 订阅，历史卡片只读 |
| 未知 phase 默认成功 | 将来新增的失败态被画成成功 | 已修：`resolvedPhase()` 未知 phase 一律按 `FAILED` 展示，落盘里出现运行中阶段按 `CANCELLED` 展示（`AiSettings.kt:456-463`，注释在 `:449-455`） |
| 结束态不收前台服务 | 任务结束后通知一直挂着，要等下一次 `ACTION_STOP` | 已修：结束态 `notify` 之后 `detachForeground()` + `stopSelf()`（`ModuleFlashService.kt` 终态收尾）；原先无人调用的 `stop()`/`ACTION_STOP` 分支已删除，结束态只有这一条收尾路径 |
| 点历史卡片的按钮不接管状态 | 点「重启 / 卸载残留」时浮层拿到 `null`，按钮没反应 | 卡片上每个按钮先 `adopt()`（`AiTurnBlockMaterial.kt:695`），`adoptFlashState` 里有「有任务在跑就不接管、同 id 也不接管」的保护（`AiChatViewModel.kt:251-257`） |

## 7. 自检

| 测试 | 挡什么 |
| --- | --- |
| `app/src/test/.../ai/AiCapabilityContractTest.kt` | 能力登记四处漏一处、`prefKey` 与 `AiSettings` 不一致、默认值三处不一致、suggest 白名单越界、工具组重名 |
| `app/src/test/.../ai/host/AiFeatureCatalogCapabilityTest.kt` | 能力没登记却出现在页面、关掉能力后页面仍可开、`AiSettings` 分节锚点、条目 id 重复 |
| `app/src/test/.../ai/host/AiFeatureCatalogRoutingCompletenessTest.kt` | `Routes.kt` 新增了路由却没进目录，也没写豁免原因 |
| `app/src/test/.../ai/host/AiFeatureCatalogSettingsAnchorCoverageTest.kt` | `SettingsSection` 新增锚点没进目录也没写折叠原因、目录锚点不存在、`AiSettingsTarget` 新落点没有锚点、`ai_settings_*` 条目丢了 target |
| `app/src/test/.../ai/AssistantGuideTest.kt` | 新工具没进指南（模型不知道它存在）、`covers` 点名的工具/设置没写进正文、中文正文长度越界 |

跑法：`cd manager && ./gradlew :app:testDebugUnitTest --tests "com.sukisu.ultra.ai.*"`。

真机验收（两套 UI 主题各一遍）：

1. 打开助手，让它实际调用新工具，确认卡片文案与结果；
2. 关掉对应能力开关，再让它调一次，确认变成权限卡而不是执行；
3. 走一遍**用户拒绝**分支（确认卡点取消），确认助手回退而不是假装成功。

## 8. 豁免名单

本节收录三类「不进目录」的合法登记处：路由豁免（8.1）、设置锚点折叠（8.2）、页面目录豁免（8.3）。三者对象不同——路由管「页面要不要指路」，能力管「有没有页面」，锚点管「设置项要不要独立条目」——改错地方测试会红。

### 8.1 路由豁免

`AiFeatureCatalogRoutingCompletenessTest.exemptRoutes` 是「这个路由不需要助手」的唯一合法登记处。每条必须带一句原因：参数化详情页（必须带 id 才能开）、一次性流程（flash 中、安装中）、内部壳（`Main`）。

豁免不是永久的：页面后来真的需要助手指路时，把名字从名单里删掉并加目录条目，否则测试会在「豁免项已失效」那条断言上提醒你。

「必须带参数才能开」的页面不算豁免，登记在实现侧的 `AiFeatureCatalog.parameterizedRouteNames`（有 `open_*` 工具按参数现造 target），测试会把它算作已覆盖。两条路径的区别：豁免=助手确实不需要这个页面；参数化=助手需要，但要用户先给参数。

### 8.2 设置锚点折叠

设置锚点同理：不需要独立条目的锚点登记在 `AiFeatureCatalogSettingsAnchorCoverageTest.foldedAnchors`，写「由哪条条目代表 + 原因」；锚点后来有了独立条目时要从表里删掉，否则「已失效」断言会提醒你。

### 8.3 页面目录豁免（`exemptCapabilities`）

8.1 管的是「路由要不要助手指路」，这里管的是**能力有没有独立页面**：`AiFeatureCatalog.capabilitiesWithoutPage()`（`app/src/main/java/com/sukisu/ultra/ai/host/AiFeatureCatalog.kt:1128-1131`）把登记表里所有能力减去目录里被引用过的能力（`pageCapabilities()`，`:1134`），剩下的必须逐个写进 `app/src/test/java/com/sukisu/ultra/ai/host/AiFeatureCatalogCapabilityTest.kt:26-31` 的 `exemptCapabilities`。断言是**双向严格相等**（`:44-49` 的 `assertEquals(..., exemptCapabilities, withoutPage)`）：多一个、少一个都红。

现名单只有四项：`ROOT` / `WEB` / `THEME` / `EXTENSIONS`（`AiFeatureCatalogCapabilityTest.kt:26-31`），各自原因写在测试注释里（`:20-25`）。

`MODULE_FLASH` **不在**豁免名单里。它确实没有独立管理页，但在目录里有一条真实条目 `ai_module_flash`（`AiFeatureCatalog.kt:1092-1103`：`capability = AiCapability.MODULE_FLASH`、`target = ManagerAiTarget.Push(Route.AiAssistant)`）——落点就是助手聊天页本身，进度卡片与全屏浮层都长在那儿，由 `module_flash_*` 工具驱动。目录注释写明了这样选的理由：「挂上 MODULE_FLASH 让目录如实反映『这个能力有落点』，而不是在测试的豁免名单里留一条例外」（`:1090-1091`）。

判据三条：

1. **有独立页面** → 加目录条目（`AiFeatureCatalog.entries`），**不要**加豁免。
2. **没有独立页面，但落点在已有页面里**（刷入就落在聊天页）→ **加目录条目并挂能力**，`target` 指向那个页面；**不要**塞进 `exemptCapabilities`。豁免只留给「目录里确实指不出任何地方」的能力。
3. **将来真加了刷入历史页 / 独立管理页** → 改 `ai_module_flash` 那条的 `target` 指过去即可，**不要**新增豁免条目（新增了会撞双向断言）。

豁免只表示「没有页面」，**不表示不需要授权**：`MODULE_FLASH` 的能力开关照旧登记在 `AiCapabilityRegistry.kt:329-339`（`configKey = allowModuleFlash`、`risk = AiRiskKind.MODULE_FLASH`、`section = WRITE`），关掉后工具走权限卡。

## 9. 助手不代做的三类事

接入不是「全都给工具」。下面三类保持「只指路、不动手」，并且在目录条目里写明原因：

| 类别 | 例子 | 原因 |
| --- | --- | --- |
| 助手自身的接入配置 | MCP 服务器增删 / 启停、权限作用域开关、模型连接 | 助手改这些等于给自己扩权（新增服务器=新增任意工具，改作用域=放宽自己的边界），只能用户在设置页里点。**只读清单不在此列**：`mcp_servers` 可以报告现有配置（不含认证头与地址），因为「我配了什么」不构成扩权 |
| 需要用户先选文件的流程 | 模块投稿上传、主题包上传、内核刷写、背景裁剪 | 文件选择器在 UI 线程把用户带走，助手无法替用户选；工具能做的那半段（装模块、导入备份）已单独有工具 |
| 跳出本 App 的登录 / 授权 | 主题商店账号 | 会话在外部页面，助手看不到也拿不到结果；只能给入口和步骤。酷安的人机验证（易盾）不在此列：它由 App 内的验证窗口完成，网络层命中挑战会自己弹窗并在通过后重试原请求，`coolapk_captcha` 只是显式补验入口 |
