# B3 数据层 代码审查分卷（part-B3-data-layer）

- 审查日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查方式：只读静态核对（未修改任何源码 / 资源 / 构建文件，未编译、未装机、未提交）
- 范围：`data/registry/**`、`data/proxy/**`、`data/column/**`、`data/model/**`、`data/script/**`、`data/repository/**`（按下方覆盖清单排除 Theme* / Kpm* 文件）
- 说明：本分卷只做数据层核对，不读其他分卷结论；UI 双主题（UiMode.Miuix / Material）分支属于界面层，B3 范围内没有 `UiMode` 分发代码，因此本卷不做双主题合规判定。

## 严重度统计

| 等级 | 数量 | 说明 |
| --- | --- | --- |
| P0 | 0 | 可直接越权 / 泄密 / 必现崩溃 / 数据破坏 |
| P1 | 1 | 高优先级安全兜底可绕开，或核心功能明显错误 |
| P2 | 0 | 常见场景功能错误 / 明显规范违背 |
| P3 | 9 | 打磨与边界加固 |

## 覆盖清单

### data/registry（7 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `data/registry/RegistryLocale.kt` | 已读 | 本地化归一化 |
| `data/registry/RegistryModels.kt` | 已读 | 索引 / 详情 / 版本数据模型 |
| `data/registry/RegistryParser.kt` | 已读 | 索引 JSON 解析、去重、回退 |
| `data/registry/RegistryUpdatePolicy.kt` | 已读 | 版本 / 更新 URL 比对策略 |
| `data/registry/RegistryClient.kt` | 已读 | 目录 / 详情 / README 拉取与缓存 |
| `data/registry/DownloadIntegrity.kt` | 已读 | SHA-256 校验、断点续传、落盘 |
| `data/registry/RegistryUrls.kt` | 已读 | 下载地址白名单、私网 / 回环地址判定 |

### data/proxy（4 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `data/proxy/GithubProxy.kt` | 已读 | 代理入口、条目、URL 归一化、运行时偏好 |
| `data/proxy/ProxyPreferenceImpl.kt` | 已读 | 代理偏好持久化 |
| `data/proxy/ProxyListRepositoryImpl.kt` | 已读 | 代理列表加载、缓存、后台刷新 |
| `data/proxy/ProxyProberImpl.kt` | 已读 | 代理可达性 / 首字节测速 |

### data/model（9 个已读；2 个按要求排除）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `data/model/AuthorLinks.kt` | 已读 | 酷安 / GitHub 主页链接归一化 |
| `data/model/GitHubRepoAddress.kt` | 已读 | 源码仓库地址归一化 |
| `data/model/ModuleUpdateInfo.kt` | 已读 | 更新信息模型 |
| `data/model/TemplateInfo.kt` | 已读 | Profile 模板模型与 JSON 互转 |
| `data/model/Module.kt` | 已读 | 已安装模块模型 |
| `data/model/AccountModels.kt` | 已读 | 账号 / 会话 / 评论 / 主题 DTO（全文 383 行已读完） |
| `data/model/AppInfo.kt` | 已读 | 超级用户列表模型 |
| `data/model/RepoColumn.kt` | 已读 | 专栏 / 专题 / 步骤 / 证据模型与新鲜度计算 |
| `data/model/RepoModule.kt` | 已读 | 仓库模块 / 版本 / 作者模型 |
| `data/model/ThemeStoreModels.kt` | **排除留给 B5** | 主题商店数据模型，不在本卷复核 |
| `data/model/KpmModule.kt` | **排除留给 B7** | KPM 模块模型，不在本卷复核 |

### data/script（5 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `data/script/ScriptCommand.kt` | 已读 | 脚本命令拼装、单引号转义、环境变量校验 |
| `data/script/ScriptPackage.kt` | 已读 | 脚本包解压、Zip Slip 防护、重复条目拒绝 |
| `data/script/ScriptParams.kt` | 已读 | 脚本参数解析与取值校验 |
| `data/script/ScriptRunRecord.kt` | 已读 | 运行记录模型 |
| `data/script/ScriptRepository.kt` | 已读 | 脚本准备 / 释放 / 持久化目录管理 |

### data/column（11 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `data/column/ColumnKeyboxFetcher.kt` | 已读 | 密钥材料拉取、校验、缓存读取 |
| `data/column/ColumnModuleFetcher.kt` | 已读 | 专栏模块 / APK 下载、跨宿主校验、ABI / 压缩包校验 |
| `data/column/ColumnAutomationService.kt` | 已读 | 专栏执行编排、进度记账、密钥缓存、自检调用 |
| `data/column/ColumnProgressStore.kt` | 已读 | 进度条目持久化、待恢复标记 |
| `data/column/ColumnStepRunnerImpl.kt` | 已读 | 各步骤执行器（装模块 / 写文件 / HMA 配置 / 命令 / 自检 / 重启） |
| `data/column/ColumnExecution.kt` | 已读 | 执行状态 / 结果模型 |
| `data/column/ColumnSelfCheckRunnerImpl.kt` | 已读 | 环境自检项探测与判定 |
| `data/column/ColumnHealthCache.kt` | 已读 | 自检健康结果缓存 |
| `data/column/ColumnHealth.kt` | 已读 | 健康状态模型 |
| `data/column/ColumnKeyboxCache.kt` | 已读 | 密钥材料磁盘缓存 |
| `data/column/ColumnRollbackStore.kt` | 已读 | 回滚账本、文件备份 / 还原、root IO 封装 |

### data/repository（23 个已读；10 个按要求排除）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `data/repository/ModuleRepository.kt` | 已读 | 模块仓库接口 |
| `data/repository/ModuleRepoRepository.kt` | 已读 | 模块源仓库接口 |
| `data/repository/RepoColumnRepository.kt` | 已读 | 专栏仓库接口 |
| `data/repository/SuperUserRepository.kt` | 已读 | 超级用户仓库接口 |
| `data/repository/TemplateRepository.kt` | 已读 | 模板仓库接口 |
| `data/repository/ExtensionRepository.kt` | 已读 | 扩展仓库接口 |
| `data/repository/ReleaseLinks.kt` | 已读 | GitHub 发布页 / 仓库页链接推导 |
| `data/repository/RepoCandidates.kt` | 已读 | 内置推荐仓库清单 |
| `data/repository/AssetUrlFallback.kt` | 已读 | 同宿主资产回退地址推导 |
| `data/repository/AppIconUpdateReceiver.kt` | 已读 | 包替换后恢复图标 |
| `data/repository/CiPackageInstallReceiver.kt` | 已读 | 自更新安装结果广播 |
| `data/repository/RepoColumnParser.kt` | 已读 | 专栏索引 JSON 解析（逐条容错） |
| `data/repository/ModuleRepoRepositoryImpl.kt` | 已读 | 模块源仓库实现 |
| `data/repository/RepoColumnRepositoryImpl.kt` | 已读 | 专栏仓库实现 |
| `data/repository/TemplateRepositoryImpl.kt` | 已读 | 模板仓库实现（本地 / 远端 / 导入导出） |
| `data/repository/AccountRepository.kt` | 已读 | 账号 / 会话 / 主题 / 评论网络仓库 |
| `data/repository/SettingsRepository.kt` | 已读 | 设置仓库接口 |
| `data/repository/SettingsRepositoryImpl.kt` | 已读 | 设置仓库实现（偏好持久化） |
| `data/repository/SuperUserRepositoryImpl.kt` | 已读 | 超级用户列表实现 |
| `data/repository/RepoSourceRepository.kt` | 已读 | 模块仓库源管理、索引拉取、聚合去重 |
| `data/repository/RepoModuleParser.kt` | 已读 | 仓库模块索引三种格式解析 |
| `data/repository/ModuleRepositoryImpl.kt` | 已读 | 已安装模块扫描与更新检查 |
| `data/repository/CiManagerUpdater.kt` | 已读 | 管理器自更新：下载 / 校验 / 安装 |
| `data/repository/KpmRepository.kt` | **排除留给 B7** | KPM 仓库接口，不在本卷复核 |
| `data/repository/KpmRepositoryImpl.kt` | **排除留给 B7** | KPM 仓库实现，不在本卷复核 |
| `data/repository/ThemeStoreAccessRepository.kt` | **排除留给 B5** | 主题接入仓库 |
| `data/repository/ThemeStoreHistoryStore.kt` | **排除留给 B5** | 主题历史存储 |
| `data/repository/ThemeStoreRepository.kt` | **排除留给 B5** | 主题商店仓库 |
| `data/repository/ThemeStoreResumableUploader.kt` | **排除留给 B5** | 断点续传上传 |
| `data/repository/ThemeStoreConsentStore.kt` | **排除留给 B5** | 同意记录存储 |
| `data/repository/ThemeStoreDefaults.kt` | **排除留给 B5** | 主题默认配置 |
| `data/repository/ThemeDownloadStore.kt` | **排除留给 B5** | 主题下载存储 |
| `data/repository/ThemeStorePreviewLoader.kt` | **排除留给 B5** | 预览图加载 |

> 未读说明：`data/backup/**`、`data/modulezip/**`、`data/security/**` 不在 B3 划定范围，本卷未读取、未下结论。

## Finding 列表

### P1

#### F1. 回滚卸载把「已引号包裹」的模块 id 传给内部做正则校验的 uninstallModule，卸载必现失败

- **path:line**：`data/column/ColumnRollbackStore.kt:548`
- **触发条件**：专栏向导通过安装步骤记账了模块后，用户在向导 / 回滚入口执行回滚（`rollback()` 遍历 `ledger.installedModules`）。
- **直接后果**：`uninstallModule` 在 `ui/util/KsuCli.kt:347` 先用 `MODULE_ID_REGEX`（`^[A-Za-z][A-Za-z0-9._-]+$`）匹配入参；548 行传入的是 `ColumnRootIo.shellQuote(moduleId)` 的结果，即带单引号的形如 `'abc-xyz'`，正则不匹配，直接 `return false`。回滚报告记为「卸载模块失败」，模块仍留在 `/data/adb/modules`，只能到模块页手动卸载。回滚这一安全兜底路径在当前写法下必然走不通。
- **最小证据**：
  - `ColumnRollbackStore.kt:540-548`：先 `isValidColumnModuleId(moduleId)` 校验原始 id，随后 `uninstallModule(ColumnRootIo.shellQuote(moduleId))`。
  - `ui/util/KsuCli.kt:347-357`：`if (!MODULE_ID_REGEX.matches(id)) { Log.w(...); return false }`，通过后才 `id.shellQuote()` 拼进 `ksud module uninstall`。
  - 同功能其他调用点都传原始 id，未再引号：`ui/util/` 下 `AiModuleOpsController.kt:129` `uninstallModule(module.id)`、`ModuleFlashManager.kt:646` `uninstallModule(id)`。
  - 546-547 行注释自述是「防御纵深」，但 `uninstallModule` 内部已经做了正则校验与引号包裹，本层再加一次引号属于重复转义。
- **最小修复方向**：548 行改为 `uninstallModule(moduleId)`；原始 id 已在 540 行通过 `isValidColumnModuleId` 校验，KsuCli 内部会自行加引号。
- **复核状态**：只读核对源码 = 已复核；未在真机复现，未编译验证。

### P2

无。

### P3

#### F2. 测速函数的 catch 未放行 CancellationException，与同文件探测口径不一致

- **path:line**：`data/proxy/ProxyProberImpl.kt:209`
- **触发条件**：页面关闭 / 协程取消时，竞速中的代理正在读取响应体。
- **直接后果**：取消被 `catch (e: Exception) { null }` 吞成「这次没跑出来」，不向上传播；与同文件 `probeTarget`（167-171 行对 `TimeoutCancellationException` / `CancellationException` 分别处理并 `throw e`）口径不一致。阻塞 socket 读本身不会被 `withTimeout` 打断，因此实际影响有限，但取消语义被破坏。
- **最小证据**：195-213 行 `timeToFirstByte` 只有一个 `catch (e: Exception)` 分支；167-171 行存在专门的 `catch (e: CancellationException) { throw e }`。
- **最小修复方向**：在 209 行之前补 `catch (e: CancellationException) { throw e }`，与 `probeTarget` 对齐。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

#### F3. 自检探测出的目录名直接拼进第二条 shell 命令，缺少引号包裹（纵深加固）

- **path:line**：`data/column/ColumnSelfCheckRunnerImpl.kt:116-117`
- **触发条件**：`/data/adb/modules` 下存在名字含双引号、空格等 shell 元字符的目录（理论上模块 id 受正则限制，但磁盘目录名不强制等于 module id）。
- **直接后果**：Kotlin 先把 `dir` 插值进双引号命令行，目录名里的 `"` 会破坏引用配对，后续固定文本可能被 shell 按新语境解析。目前没有直接越权路径，属纵深加固项。
- **最小证据**：
  - 114 行：`val dir = shell.execCmd(probe).nonBlankLines.firstOrNull()`
  - 117 行：`"if [ -f \"$dir/module.prop\" ]; then sed -n 's/^version=//p' \"$dir/module.prop\" | head -n 1; fi"`
- **最小修复方向**：先对 `dir` 做单引号 shellQuote（参照 `ColumnRootIo.shellQuote`），再拼命令；或改用 `ColumnRootIo` 风格的路径操作。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

#### F4. 账号网络仓库的 runCatching 把 CancellationException 一并捕获为 Result.failure，取消未传播

- **path:line**：`data/repository/AccountRepository.kt:291`（同类写法遍布 326、444、527、555、603、625、647、672、698、728、757、785、809、846、873、906、941、957、1000 等请求）
- **触发条件**：登录 / 列表 / 评论等请求进行中页面退出、协程被取消。
- **直接后果**：取消被映射成普通 `Result.failure`；阻塞 HTTP 调用不会被中断，线程仍跑到响应返回。影响有限，但与 `TemplateRepositoryImpl.kt:36/99` 已有的「取消外抛」口径不一致。
- **最小证据**：各请求体均为 `withContext(Dispatchers.IO) { runCatching { ... } }`，`runCatching` 内部先 `catch (e: CancellationException) { throw e }` 之外无单独取消分支。
- **最小修复方向**：封装一个 `runCatchingCancellable`，先放行 `CancellationException`，其余异常再转 `Result.failure`。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

#### F5. reboot 进程的 stdout/stderr 未消费，超时后未销毁进程

- **path:line**：`data/column/ColumnStepRunnerImpl.kt:996`
- **触发条件**：重启步骤在设备上拉起 `su -c reboot`，3 秒内进程未返回。
- **直接后果**：进程流残留；`waitFor` 超时后未 `process.destroy()`。重启会杀掉系统，实际影响很小，但属资源清理不完整。
- **最小证据**：996 行 `ProcessBuilder("su", "-c", "reboot").start()`；998 行只 `waitFor(3, TimeUnit.SECONDS)`，无读流、无销毁。
- **最小修复方向**：超时分支补 `process.destroy()`；或统一走 root shell 路径管理进程生命周期。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

#### F6. 新增仓库索引接受 http:// 明文地址，缺少 https 收敛

- **path:line**：`data/repository/RepoSourceRepository.kt:322`
- **触发条件**：用户手动添加一个 `http://` 的模块索引地址。
- **直接后果**：明文索引可被中间人改写模块列表 / 下载地址；下载侧有 sha256 兜底，但索引元数据（作者、链接、版本号）没有完整性校验。
- **最小证据**：322 行 `if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return emptyList()`，http 与 https 同等放行。
- **最小修复方向**：按部署策略收敛到 https；若必须保留 http，应在界面给出明确风险提示并落一个风险标记。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

#### F7. 部分 URL 路径 / 查询参数未做 URL 编码

- **path:line**：`data/repository/AccountRepository.kt:447`、`:851`、`:945`
- **触发条件**：`deviceCode` / `kind` / `themeId` 含 URL 保留字符（服务端签发值通常受限，现实触发概率低）。
- **直接后果**：参数可能被截断或串到下一个查询项。
- **最小证据**：
  - 447 行：`api + "auth/device/poll?deviceCode=" + deviceCode`
  - 851 行：`api + "history?kind=" + kind + "&limit=" + limit`
  - 945 行：`api + "my-themes/" + id + "/download?history=0"`
- **最小修复方向**：查询参数用 `URLEncoder.encode` 拼接；路径段做对应编码。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

#### F8. themeStoreToken 明文落私有 SharedPreferences，与 WebDAV 密码加密口径不一致

- **path:line**：`data/repository/SettingsRepositoryImpl.kt:354-356`（存取helper 见 166-190 行）
- **触发条件**：读取设置偏好，或设备被 root 后直接翻 prefs。
- **直接后果**：账号 token 明文存盘；同文件 WebDAV 密码走 `CredentialCipher` 加密（732-741 行），themeStoreToken 走普通 prefs（`theme_device_access`）。非 root 设备在应用沙箱内风险低。
- **最小证据**：355 行 `themeAccessSetting("theme_store_token")`；183-185 行 `saveThemeAccessSetting` 直接 `putString`，无加解密。
- **最小修复方向**：评估是否复用 `CredentialCipher`，把敏感凭据统一加密落盘。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

#### F9. 远端模板 id 直接进入 String.format；importTemplates 逐条吞异常且全失败仍返回 success

- **path:line**：`data/repository/TemplateRepositoryImpl.kt:91-94`、`:39-63`
- **触发条件**：索引里模板 id 含 `%` 等格式符；或导入一批 JSON 非法的模板。
- **直接后果**：`String.format` 抛错被 `runCatching` 吞掉；导入后统计为 0 成功，外层仍返回 `Result.success`，界面可能看到「导入成功」但实际没有模板落地。
- **最小证据**：
  - 94 行：`TEMPLATE_URL.format(id)`，id 来自 91 行 `remoteTemplateIds.getString(i)`，未做字符白名单校验。
  - 53-60 行：每条模板 `runCatching { ... }.onFailure { Log.e(...) }`，失败不计入结果。
  - 40 行：外层 `runCatching` 不因 0 条成功而失败。
- **最小修复方向**：导入后统计成功 / 失败条数并返回；id 先做白名单校验再进入 `format`。
- **复核状态**：只读核对源码 = 已复核；未真机验证。

## 改进建议（不计数）

1. **下载响应体大小上限**：`AccountRepository.downloadToFile`（957 行起）未设响应体字节上限；注册表、自更新、专栏下载链路都有 `MAX_BYTES` 兜底，建议主题包 / 图片下载并入同一套大小上限。
2. **私网 / 回环地址判定补全**：`RegistryUrls.isPrivateOrLoopbackHost` 未覆盖 CGNAT `100.64.0.0/10` 与部分 IPv6 私网段；内网地址判定可补全。
3. **索引条目 / 文本长度上限**：`RepoModuleParser`、`RepoColumnParser`、`RegistryParser` 对超大索引全量解析进内存，建议加条目数 / 字节上限并截断，避免极端索引压垮列表。
4. **远端模板正文读取**：`TemplateRepositoryImpl.fetchRemoteTemplates` 逐模板 `readBody { it.string() }` 无大小上限，可并入第 1 条统一兜底。
5. **会话 / 历史列表竞态**：`AccountRepository` 内存 `StateFlow` 的刷新与旧值合并未单独压测，建议补一次并发刷新的回归测试。

## 测试覆盖缺口

- **data/column/** 全部 11 个文件无对应单元测试（进度存储、回滚账本、密钥缓存、自检、执行器、密钥获取、编排服务），是当前最薄弱的区域。
- 无直接测试覆盖：`AccountRepository`、`SettingsRepositoryImpl`、`ModuleRepositoryImpl`、`SuperUserRepositoryImpl`、`TemplateRepositoryImpl`、`CiManagerUpdater`。
- 现有测试集中在 parser、registry、proxy、script、model 与部分 repository（`app/src/test/java/com/sukisu/ultra/data/**` 下已有 `RegistryUrlsTest`、`DownloadVerifierTest`、`DownloadStoreTest`、`GithubProxyTest`、`ProxyProberTargetsTest`、`ScriptCommandTest`、`ScriptPackageTest`、`ScriptParamsTest`、`RepoModuleParserTest`、`RepoSourceRepositoryTest`、`AssetUrlFallbackTest`、`ReleaseLinksTest`、`AuthorLinksTest`、`GitHubRepoAddressTest` 等）。
- 缺这类回归用例：shell 引号转义边界、SHA-256 不匹配 / 断流续传、Zip Slip 与目录穿越、空 / 坏 JSON 边界、空列表与默认值边界。

## 未验证项

- F1 的真机行为（是否确实卸载失败、是否存在别的兜底卸载路径）未在设备上复现；静态证据闭合，需装机验证。
- 所有 P3 项均未编译 / 装机验证；其拦截条件（含元字符目录名、含 `%` 模板 id、http 明文索引等）在现有线上数据下难触发。
- `AccountRepository` 凭据实际落盘格式、SharedPreferences 是否会被 Android 备份导出，未做运行时核查。
- 本卷未运行任何测试，以上「测试覆盖缺口」依据 `app/src/test` 目录文件清单核对得出。
