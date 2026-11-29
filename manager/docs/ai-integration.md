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
| 能力登记表 | `ai/src/main/java/com/sukisu/ultra/ai/AiCapabilityRegistry.kt` | 授权粒度、默认值、风险等级，单一真值源 |
| 工具组 | `ai/src/main/java/com/sukisu/ultra/ai/AiToolGroup.kt`（`AiToolGroups.all`） | 工具声明 `AiToolSpec` 与执行 `run` |
| 宿主 SPI | `ai-api/src/main/java/com/sukisu/ultra/ai/api/AiHost.kt` + `app/src/main/java/com/sukisu/ultra/ai/host/*Controller.kt` | root、权限、文件选择、UI 侧动作 |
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
   - **补指南条目**：新工具写进 `ai/src/main/assets/ai/assistant-guide.json`——工具名加进某条的 `covers.tools`，并在该条 `body.en` / `body.zh` 里出现同一个名字。`AssistantGuideTest` 两条断言分别拦「工具没被任何条目覆盖」与「声明覆盖但正文没写」；中文正文必须 200–400 字。

**不要**再往 `AiTools.kt` 那个大 `when` 里加分支。工具组存在的唯一目的就是以后不再碰它。

## 5. 现有工具组对照

| 工具组 | 授权能力 | 工具名 |
| --- | --- | --- |
| `BackupToolGroup` | `BACKUP` | `backup_run` / `backup_restore` / `backup_delete` / `backup_import` / `backup_overview` / `backup_list` / `backup_auto` / `backup_cloud` |
| `PackageRenameToolGroup` | `PACKAGE_RENAME` | `package_rename_status` / `package_rename` |
| `ModuleOpsToolGroup` | `MODULE_DATA` + `MODULE_OPS` | `module_ops_detail` / `module_ops_set_enabled` / `module_ops_uninstall` / `module_ops_run_action` / `module_ops_check_updates` |
| `ProxyToolGroup` | `PROXY` | `proxy_status` / `proxy_resolve` / `proxy_set_mode` / `proxy_refresh` |
| `MaintenanceToolGroup` | `MAINTENANCE` | `maintenance_status` / `maintenance_read_sulog` / `maintenance_clean_sulog` / `maintenance_delete_sulog` / `maintenance_set_sulog_enabled` / `maintenance_set_selinux` / `maintenance_export_bugreport` / `maintenance_kernel_blocklist` / `maintenance_set_kernel_blocklist` |
| `SettingsToolGroup` | `SETTINGS` | `settings_keys` / `settings_read` / `settings_write` / `settings_set_dynamic_wallpaper` / `settings_clear_dynamic_wallpaper` |
| `ThemeStoreToolGroup` | `THEME_STORE_READ`（读）/ `THEME_STORE_WRITE`（写） | `theme_store_overview` / `search` / `downloads` / `history` / `comments` / `my_themes` / `download` / `delete_download` / `post_comment` / `follow` / `withdraw`（实际名均带 `theme_store_` 前缀） |
| `McpToolGroup` | 无（纯本地只读元数据） | `mcp_servers`（设置里缓存的服务器清单：id / 名称 / 启停 / 工具数 / 内置本地工具集；不发网络请求，所以不受 `allowWebAccess` 限制；活体工具清单仍用 `mcp_list`） |

存量工具（root 查询、超级用户、模块、扩展、主题、问答、导航等）仍在 `AiTools.kt` 的 `when` 里，只作为历史包袱；查某个能力的现有入口用 `grep -n "requireCapability" ai/src/main/java/com/sukisu/ultra/ai/`。

## 6. 自检

| 测试 | 挡什么 |
| --- | --- |
| `ai/src/test/.../AiCapabilityContractTest.kt` | 能力登记四处漏一处、`prefKey` 与 `AiSettings` 不一致、默认值三处不一致、suggest 白名单越界、工具组重名 |
| `app/src/test/.../ai/host/AiFeatureCatalogCapabilityTest.kt` | 能力没登记却出现在页面、关掉能力后页面仍可开、`AiSettings` 分节锚点、条目 id 重复 |
| `app/src/test/.../ai/host/AiFeatureCatalogRoutingCompletenessTest.kt` | `Routes.kt` 新增了路由却没进目录，也没写豁免原因 |
| `app/src/test/.../ai/host/AiFeatureCatalogSettingsAnchorCoverageTest.kt` | `SettingsSection` 新增锚点没进目录也没写折叠原因、目录锚点不存在、`AiSettingsTarget` 新落点没有锚点、`ai_settings_*` 条目丢了 target |
| `ai/src/test/.../AssistantGuideTest.kt` | 新工具没进指南（模型不知道它存在）、`covers` 点名的工具/设置没写进正文、中文正文长度越界 |

跑法：`cd manager && ./gradlew :ai:test :app:testDebugUnitTest`。

真机验收（两套 UI 主题各一遍）：

1. 打开助手，让它实际调用新工具，确认卡片文案与结果；
2. 关掉对应能力开关，再让它调一次，确认变成权限卡而不是执行；
3. 走一遍**用户拒绝**分支（确认卡点取消），确认助手回退而不是假装成功。

## 7. 豁免名单

`AiFeatureCatalogRoutingCompletenessTest.exemptRoutes` 是「这个路由不需要助手」的唯一合法登记处。每条必须带一句原因：参数化详情页（必须带 id 才能开）、一次性流程（flash 中、安装中）、内部壳（`Main`）。

豁免不是永久的：页面后来真的需要助手指路时，把名字从名单里删掉并加目录条目，否则测试会在「豁免项已失效」那条断言上提醒你。

「必须带参数才能开」的页面不算豁免，登记在实现侧的 `AiFeatureCatalog.parameterizedRouteNames`（有 `open_*` 工具按参数现造 target），测试会把它算作已覆盖。两条路径的区别：豁免=助手确实不需要这个页面；参数化=助手需要，但要用户先给参数。

设置锚点同理：不需要独立条目的锚点登记在 `AiFeatureCatalogSettingsAnchorCoverageTest.foldedAnchors`，写「由哪条条目代表 + 原因」；锚点后来有了独立条目时要从表里删掉，否则「已失效」断言会提醒你。

## 8. 助手不代做的三类事

接入不是「全都给工具」。下面三类保持「只指路、不动手」，并且在目录条目里写明原因：

| 类别 | 例子 | 原因 |
| --- | --- | --- |
| 助手自身的接入配置 | MCP 服务器增删 / 启停、权限作用域开关、模型连接 | 助手改这些等于给自己扩权（新增服务器=新增任意工具，改作用域=放宽自己的边界），只能用户在设置页里点。**只读清单不在此列**：`mcp_servers` 可以报告现有配置（不含认证头与地址），因为「我配了什么」不构成扩权 |
| 需要用户先选文件的流程 | 模块投稿上传、主题包上传、内核刷写、背景裁剪 | 文件选择器在 UI 线程把用户带走，助手无法替用户选；工具能做的那半段（装模块、导入备份）已单独有工具 |
| 跳出本 App 的登录 / 授权 | 主题商店账号、酷安签名验证 | 会话在外部页面，助手看不到也拿不到结果；只能给入口和步骤 |
