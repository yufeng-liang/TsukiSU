# 2026-12-17 全 App 审查修复记录

- 日期：2026-12-17
- 范围：`H:\sukisu\SukiSU-Ultra\manager` 源码、资源、测试
- 约束遵守：未 git commit；未动 `ref/`；未改已有 `part-B1…part-B9` 审查报告正文；未打 release 包。
- 用户指定跳过：Miuix 主题下混用 Material 图标一类（B4 P3-1、B6 P3-5、B7 P3-02）。

## 验证结果

- 编译：`.\gradlew.bat :app:compileDebugKotlin --console=plain` → BUILD SUCCESSFUL
- 单测：`.\gradlew.bat :app:testDebugUnitTest --console=plain` → BUILD SUCCESSFUL
- 用例统计：1520 tests, 0 failures, 0 errors, 4 skipped
- 日志：`fix-notes/gradle-test-3.log`、`fix-notes/gradle-compile-2.log`

## 逐卷状态

### B1 应用骨架与原生层（`part-B1-app-core-native.md`）
- P2-1 已修：ProGuard 规则改为真实嵌套类并补通用 `@JavascriptInterface` 保留规则。
- P2-2 已修：`jni.cc` 增加 UTF-8 字节长度校验、判空、有界拷贝（超长拒绝不截断），并补 `forkDontCareAndExecKsud` 字符串判空/释放。
- P2-3 已修：`KernelSUApplication` 拆分可重入 `ensureUnlockedInit()`，未解锁先注册 `USER_UNLOCKED`，解锁后补齐初始化；接收器成功后注销。
- P3-1 已修：`Payload` REPLACE 循环写 + `dataLength > Int.MAX_VALUE` 拒绝。
- P3-2 已修：`DataSourceChannel.readFully` 循环读满或返回 null；`fetchTotalSize` 放宽 `bytes */<size>` 并回退 Content-Length。
- P3-3 已修：`ExtractImage` STORED 拒绝 `size<=0` 并循环读满映射区。
- P3-4 已修：`appScope` 挂 `CoroutineExceptionHandler` 记录异常。
- P3-5 已修：原生 flags 改为 `-fstack-protector-strong` 与 `-Wl,-z,relro -Wl,-z,now`（未构建原生，需构建/真机验证）。
- P3-6 保留：`AppIconShortcutActivity` 保持 `exported=true` —— 桌面快捷方式由外部 Launcher 显式拉起，改 false 会使快捷方式失效；已在 Manifest 注释理由。
- 改进建议：`Natives.Profile` 默认集合改只读 `listOf()`；`fetchTotalSize` 已放宽。

### B2 备份与恢复（`part-B2-backup-restore.md`）
- P3-1 已修：WebDAV 下载与模块暂存拷贝改为带上限流式拷贝（`MAX_IMPORT_BYTES`，2 GiB），超限清理半截文件。
- P3-2 已修：`BackupRepository` 收敛为进程级共享 OkHttpClient。
- P3-3 已修：`ModuleZipArchive.safeId` 显式拒绝 `.`/`..` 回退 `module`（含单测）。
- P3-4 已修：`ZipModuleArchiver` 归档跳过符号链接（`isSymlink` 异常保守处理并注释限制）。
- 改进建议：备份进度对话框冗余条件简化；上限口径加注释。
- 保留：发布包 SHA-256 校验改动风险大，未改；`BackupOriginColors` 为集中语义色表未迁移（纯设计取舍）。

### B3 数据层（`part-B3-data-layer.md`）
- F1（P1）已修：`ColumnRollbackStore` 回滚卸载改传原始 `moduleId`（内层已校验并自行加引号）。
- F2 已修：`ProxyProberImpl` 放行 `CancellationException`。
- F3 已修：`ColumnSelfCheckRunnerImpl` 目录名先 `shellQuote`。
- F4 已修：`AccountRepository` 27 处网络 `runCatching` 改为可取消包装，保留同步/解析点并标注。
- F5 已修：`ColumnStepRunnerImpl` reboot 超时/异常销毁进程并在 finally 消费关闭输出流。
- F6 已修：`RepoSourceRepository` 公网 `http://` 拒绝、要求 HTTPS；loopback/私网/CGNAT 仍允许 http（避免破坏自建局域网源），补单测。
- F7 已修：`AccountRepository` 查询参数/路径段 `URLEncoder` 编码。
- F8 已修：`SettingsRepositoryImpl` 的 `themeStoreToken` 用 `CredentialCipher` 加密落盘，兼容读取旧明文并迁移，失败关闭。
- F9 + B4 P2-1/P3-2 已修：`TemplateRepositoryImpl` 模板 id 白名单校验、导入统计成功/失败（全失败返回失败），返回 `TemplateImportSummary`；调用方 `TemplateViewModel` 适配；补响应体上限 1 MiB。
- 改进建议：账号下载体上限 64 MiB；`RegistryUrls` 的 CGNAT 补全保留（`RepoSourceRepository` 本地辅助已覆盖，`RegistryUrls.kt` 未改）。

### B4 定制与扩展（`part-B4-customization-extensions.md`）
- P2-1 已修：模板导入全部失败不再报成功（B 组模板仓库 + 失败计数，UI 回调链路原已区分）。
- P2-2 已修：AppProfile（双主题）根 shell 调用移入 `Dispatchers.IO` 协程，结果回灌；`AppProfileScreen` 的 native 调用同步移出主线程。
- P2-3 已修：AppProfile/BuiltinZygisk/DynamicManagers/Template/ScriptRun/UmountManager 用户可见标签改资源（双主题成对，15 个新 key）。
- P3-1 保留：按用户要求跳过（Miuix 混用 Material 图标）。
- P3-2 已修：导入模板 id 白名单复用 `TemplateEditorUtils.isValidTemplateId`。
- P3-3 已修：`AxmlEditor.rewriteStrings` 补文件头与块边界检查，越界抛受控 `AxmlException`；新增单测。
- P3-4 已修：`PackageRenameController.refreshJournal` 的包查询/日志读取移入 IO。
- P3-5 已修：`LocalSigningKey` 降级明文写加 `Log.w` 安全提示；Keystore 恢复后读时自动迁移回硬件保护。
- 新增单测：`AxmlEditorBoundaryTest`、`TemplateEditorUtilsIdTest`。

### B5 模块与超级用户（`part-B5-module-superuser.md`）
- P2-1 已修：ColumnWizardScreen 两处 keybox 读取失败文案改资源。
- P3-1 已修：代码块高亮裸 hex 抽到 `ui/theme/CodeBlockPalette.kt` 命名常量（明暗两套）。
- P3-2 已修：KPM 选档改带上限流式拷贝（32 MiB）并在超限清理；ELF 校验增强到完整头/类别/字节序；新增单测。
- P3-3 已修：KPM `.conf` 临时文件在设置前清理陈旧残留（5 分钟年龄阈值）。
- P3-4 已修：keybox 读取改带上限（1 MiB），超限走新错误文案。
- P3-5 已修：`ModuleBanner` 远程横幅 URL 加 scheme/host/非私网门禁（`RepoUrlGate.isSafeBannerUrl`）。
- P3-6 已修：ModuleInfoRows 特性标签资源化；同根因修正 META/ZYGISK 徽标与仓库列表 ID 前缀（双主题）。
- 改进建议：删除 0 调用死代码 `KpmOperations.kt`；`KernelModuleInstallerScreen.reloadSnapshot` 失败补 `Log.w` 与取消分支；加耦合注释。

### B6 刷机与内核相关（`part-B6-flash-kernel.md`）
- P1-1 已修：`SuSFSConfig` 增加 16 个已知 key 白名单 + 校验，命令键/值统一 `shellQuote`；还原前过滤未知/注入键并提示；新增单测。
- P2-1 已修：`SuSFSPathManager` 五处手工引号改 `shellQuote`，扫描其余拼接。
- P2-2 已修：`InstallScreen` 伪装名/版本输入 400ms 防抖 + 共享 Mutex 串行写；离开页面取消防抖任务并按脏标记用独立作用域 flush 最新待写值，关闭开关时取消任务并在同一互斥内写 `default`。
- P3-1 已修：移除不可安全取消的死取消分支（`onCancel` 字段/按钮/调用点，双主题成对）。
- P3-2 已修：`KstatConfigContentMiuix` 按钮文案与 Material 对齐。
- P3-3 已修：同 P1-1（配置键引号/白名单）。
- P3-4 已修：`SuSFSRepository.cmdline` 去外层引号并统一 `shellQuote`。
- P3-5 保留：按用户要求跳过（Miuix 混用 Material 图标）。
- P3-6 已修：`SuSFSMiuix` 与 `InstallMiuix` 的 LazyColumn 整卡拆分为多个 item。
- P3-7 已修：`.ko` 增加 ELF 魔数+头部长度校验；boot 选择增加候选校验（非空/大小/魔数/扩展名），不合法提示。
- P3-8 已修：`SuSFSPathManager` 静默 catch 改 `Log.e`，编辑失败给 Toast。
- P3-9 部分修：新增进程级全局刷写互斥（获取失败提示、worker finally 释放）；**自动回滚保留**——失败自动刷回备份镜像可能刷错槽位/镜像，风险高，维持手动恢复提示（代码注释说明）。
- P3-10 已修：备份/还原组件 `printStackTrace` 改 `Log.e` + Toast（双主题）。
- 改进建议：SuSFSViewModel 报告标签资源化；`AppInfoCache` 加 LRU 200 条 + 30 分钟过期；`FlashPreflight` 补 Zip Slip 条目检查；KernelFlash 内 `mv/rm` 改 `shellQuote`。

### B7 外观与主题（`part-B7-theme-appearance.md`）
- P3-01 已修：裁剪页源 Bitmap 替换前与离开时回收。
- P3-02 保留：按用户要求跳过（Miuix 混用 Material 图标）。
- P3-03 已修：裁剪页「完成」主按钮从顶栏 actions 下移到内容区底部（双主题成对）。
- P3-04 已修：颜色种子改具名常量；样本表面色改主题 token；取色兜底 ARGB 抽具名常量。
- P3-05 已修：动态壁纸 `onFrame` data URL 预检 8 MiB + 解码后二次校验 + 4096px 尺寸上限，超限回退 onError。
- P3-06 已修：外观覆盖「重置」控件双主题统一为带文案次要按钮。
- 保留：`ColorBlendToken.kt`（上游示例镜像）、`AppearanceOverlayPresets.kt`（预设数据）、`ThemeStoreBrowse.kt`（服务端标签别名匹配集）合理保留；`ThemeStoreRepository` 两条中文异常文案超出本组文件范围，未改（记录为主代理评估项）。

### B8 设置、首页、上传与页面框架（`part-B8-settings-home-shell.md`）
- P3-1 已修：WebUI `spawn` 程序名与每个位置参数 `shellQuote`。
- P3-2 已修：`KsuCli` 的 forceStop/launch/restart 包名引号化；同文件扫描修复 `runModuleAction`、`installBoot`、`downloadBoot`、`lookupAppId`、`setBuiltinZygiskConfig` 等动态拼接。
- P3-3 已修：WebUI 下载文件名清洗补非法字符/控制字符/首尾点空格/裸点段；blob 注册与响应头双层清洗；新增单测。
- P3-4 已修：`ZipFileIntentHandler.copyUriToCache` 加 512 MB 上限、超限删半截并返回 null。
- P3-5 保留（最小方案）：`ThemePackageCrypto` 不改硬编码密钥/协议（避免破坏已分享主题包兼容），补明确注释声明仅防篡改/混淆、不存机密。
- P3-6 已修：`DownloadManager` 向后兼容新增失败回调（onFailed 可选形参 + markFailed 投递主线程，成功清理）。
- P3-7 已修：AccountScreen 未知 status 改用通用本地化文案；error 映射统一走 `mapAccountError`（细节日志）。
- 改进建议：HomeScreen 错误文案通用化 + 细节日志；`getSepolicy` 日志脱敏；WebUI base64/blob 下载加 512 MB 总字节上限；新增下载文件名单测。
- 保留：`ModuleUploadPrefs` token 明文存储未改（改动涉及上传登录/兼容迁移，未在本轮明确 Finding 范围）。

### B9 通用组件与双主题横切（`part-B9-components-crosscut.md`）
- F-1 已修：`ColumnWizardViewModel` 约 60 处用户可见中文迁移到资源（两语言；正则/持久化标记按原语义保留）。
- F-2 已修：删除 `BottomBarMiuix` 未调用私有 Composable 及闲置导入。
- F-3 已修：`ChooseKmiDialogMiuix` "Unknown" 改资源（Kmi unknown）。
- F-4 已修：`SplashScreen` 退出触发后帧循环 break。
- F-5 已修：启动页两处标语改资源。
- AI 旧审查复核项（非本轮 Finding，初版仅记录现状，**已由本文件末尾「追加：AI 旧审查残留全修」章节全部修复**）：P1-1/P1-5 已修；P1-2 本地 Keystore 不可用降级明文、P1-3 MCP 自定义头随备份写回与 systemPrompt 覆盖本机提示词、P1-4 核心编排类直测均已在该追加章节处理。以下为追加前历史记录：P1-2 本地 Keystore 不可用降级明文仍存在（文件已排除备份）；P1-3 MCP 自定义头随备份写回、systemPrompt 覆盖本机提示词仍存在（确认页已预览）；P1-4 核心编排类直测仍缺（仅有策略单测）。
- 横切：28 条跨组 key 合并入 `values/strings.xml` 与 `values-zh-rCN/strings.xml`，无重名/占位符一致；`Color(0xFF…)` 剩余均为主题种子/语法高亮/品牌/预设等合理集中位置。

## 未修/保留项汇总
1. Miuix 图标混用（用户指定跳过）：B4 P3-1、B6 P3-5、B7 P3-02。
2. B1 P3-6 `AppIconShortcutActivity exported=true`：桌面快捷方式依赖外部 Launcher 拉起。
3. B6 P3-9 自动回滚子项：风险高，保留手动恢复提示。
4. B8 P3-5 主题包密钥协议：保留兼容，仅补设计边界注释。
5. 设计/范围外项：`BackupOriginColors`、`ThemeStoreRepository` 中文异常文案、`ModuleUploadPrefs` token、`RegistryUrls` CGNAT 补全（已在 RepoSource 本地覆盖）。
6. AI 旧审查残留（P1-2/P1-3/P1-4 的残余加固/测试债）：已由末尾「追加：AI 旧审查残留全修」章节全部处理，本项不再保留。

## 新增/修改单测
- 新增：`AxmlEditorBoundaryTest`、`KpmFileGuardTest`、`SuSFSConfigTest`、`SuSFSBackupManagerTest`、`TemplateEditorUtilsIdTest`、`WebUIDownloadFileNameTest`。
- 补充：`ModuleZipArchiveTest`、`RepoSourceRepositoryTest`。

## 改动统计
- 110 个源代码/资源/测试文件（含删除 `KpmOperations.kt`、新增 `CodeBlockPalette.kt` 与 6 个新测试文件）；完整清单见 `git status`。
---

## 追加：AI 旧审查残留全修（用户批注「全修」，2026-12-17）

> 对应 B9 记录中的「AI 旧审查复核项」P1-2 / P1-3 / P1-4 三项残余；初版记录曾标为「保持现状」，现已按用户批注全部处理，不再保持现状。

### 1) P1-2：`AiSettings` Keystore 不可用时的明文降级路径
- **改动**：
  - `ai/AiAdvancedOptions.kt`：新增 `isCredentialName` / `containsSensitiveData` / `headerNames`。任意非空的 `headers` 值、名字像凭据的字段（key/token/secret/auth/password/passwd/credential/cookie/session）、无法解析的 JSON 都按敏感处理；解析失败保守判敏感。
  - `ai/AiSettings.kt`：
    - `save()`：Keystore 不可用时，含凭据的专家选项**失败关闭**，不再写回普通 `ai_assistant.xml`；同时若遗留的旧明文键含敏感内容会删除；不含凭据的专家选项（超时、代理等）仍允许降级到普通 prefs，避免正常设置整体丢失；`secureStoreUnavailable` 标记照旧驱动界面警告。
    - `loadAdvancedOptionsJson()`：旧明文迁移失败且内容含敏感数据时，保留本次读取兼容但置 `secureStoreUnavailable=true` 提示；迁移成功或读到加密值会删除旧明文键（与 `AiSecureStore`/`AccountTokenStore` 的一次性迁移口径一致）。
    - `defaultProviderName()`：资源取不到时兜底 `"Default"`（顺带规避 JVM 单测中 android.jar 桩返回 null 的问题，真机行为不变）。
- **举一反三扫描**：
  - `AiMcpSettings.save` / `AiSearchSettings.writeConfig`：保存硬失败不写明文；`*_RECOVERY_STASH`  stash 的 `raw` 只在 `undecryptable`（读到 `enc1:` 密文但解密失败）分支产生，是密文不是明文，保留。
  - `CoolapkCredentials.saveManualCookie/saveManualDeviceCode`、`LocalMcpServer` token：均走 `AiSecureStore.putString`，无明文降级写路径；`manualDeviceCode` 读取旧明文保留兼容迁移（同 `AccountTokenStore`），无新增写明文。
  - `AiSettings.loadSecretString`：旧明文迁移失败保留本次读取，与参考实现一致，不改；新增高级选项敏感旧明文告警。
  - `ModuleFlashManager.persistState`、`AiSessionStore` 索引/会话写普通 prefs：内容为状态/聊天数据，不含凭据类请求头，保留。

### 2) P1-3：`AiBackupCodec` 恢复 MCP headers / systemPrompt
- **改动**：
  - `ai/host/AiBackupCodec.kt`：
    - `sanitizeForRestore()` 对归档带来的**任意非空** MCP 自定义请求头一律不自动采用，记录 `mcp-header` skip（只含头名与原因，不回显值），服务器 `headers` 置空；合并/覆盖时新服务器头为空，同 id 仅保留本机已有非空头（`localNonBlankHeaders`）。归档 MCP 头值不会跨设备写回，头名仅在确认页跳过清单展示。
    - `sanitizeForRestore()` / `mergeSettings()` / `overwriteSettings()`：本机已有自定义 `systemPrompt` 时，归档提示词默认不覆盖（也不能用空串清空），记录 `system-prompt` skip；仅本机提示词为空或调用方显式传 `allowSystemPromptOverride=true` 才应用归档提示词（默认 false，失败关闭）。
  - `ai/host/AiSettingsBackupSource.kt`：新增 `allowSystemPromptOverride: () -> Boolean = { false }` 并传入 sanitize/merge/overwrite；失败回滚改走注入的 `write`（便于 fake 验证，生产默认仍写三块）。
  - `ai/host/AiBackupController.kt`：抽出可直测纯函数 `aiSettingsFactsFrom(text, localPrompt)`；确认页事实新增 MCP 自定义请求头名字（值隐藏）、高级选项请求头名字、提示词覆盖状态（本机已有提示词时明确写 `System prompt override: BLOCKED`，本机无提示词时写将应用，归档无提示词时写保留本机）；敏感头以 `mcp-header ... not restored` 出现在 skipped 列表。
  - `ai/BackupToolGroup.kt`：确认卡标题取字符串 `.orEmpty()`（资源缺失不崩，真机行为不变）。
  - **未确认不写盘**：`BackupToolGroup.runRestore` 仍先 `service.inspect` 取闸门事实再 `context.confirm(force=true)`，用户拒绝直接返回 `AI_DENIED_MESSAGE`，不调用 `service.restore`；新增 `AiBackupConfirmGateTest` 直接验证。
- **举一反三**：`mergeSettings`/`overwriteSettings` 即使被直接调用（绕过 sanitize）也会过滤归档敏感头并保护本机非空提示词；确认页不显示任何请求头值。

### 3) P1-4：核心类直接单元测试（fake 替身、不依赖真机/网络）
- 新增测试支撑：`ai/AiTestSupport.kt`（内存 `FakeSharedPreferences`、临时目录 `FakeContext`、最小 `FakeAiHost`；JVM 无 AndroidKeyStore 天然覆盖 Keystore 不可用路径）。
- 新增测试文件与覆盖点：
  1. `ai/AiSettingsSecurityTest.kt`（4）：敏感专家选项失败关闭不写明文；保存失败清理遗留敏感明文；非敏感专家选项仍可兼容降级；敏感检测/头名提取边界。
  2. `ai/host/AiBackupRestoreSecurityTest.kt`（6）：sanitize 过滤敏感 MCP 头并记录 skip 且不回显值；merge 恢复保留本机 Authorization/提示词；overwrite 同样保护且归档新 MCP 仍禁用；提示词仅本机为空或显式确认时应用；显式确认覆盖生效；写失败通过注入 writer 回滚快照。
  3. `ai/host/AiBackupControllerFactsTest.kt`（5）：确认页事实列出端点/头名/skip/提示词 BLOCKED 且不泄露值；本机无提示词时提示将应用；归档无提示词时保留本机；本机提示词读取失败按已有保守处理走 BLOCKED；非法归档与未知 origin/kind 错误路径。
  4. `ai/AiBackupConfirmGateTest.kt`（3）：未确认不调用 restore 且确认卡含敏感事实；确认后调用一次并返回闸门事实；缺 entry_id 只列清单不弹卡不恢复。
  5. `ai/AiSessionStoreTest.kt`（8）：持久化/索引/删除；`capTurns`；1000 条淘汰最旧并删文件；覆盖/合并恢复计数/删除文件/epoch；生成中 BUSY；队列阻塞超时 STALLED；调用方取消不被吞；写文件失败计入 failed 且不进索引。
  6. `ai/ModuleFlashManagerTest.kt`（6）：下载阶段取消文案干净；刷入阶段取消提示结果未确认；已终态不被取消覆盖；`await` 超时文案不暴露内部 id；无匹配任务 cancel 返回 false；`uninstallResidue` 空/非法 id 失败路径。
  7. `ai/AiChatViewModelTest.kt`（10）：初始状态加载配置与会话历史；禁用失败路径；未配置端点/模型失败路径；生成中排队/停止暂停队列/编辑删除队列；更新配置落盘与 refresh；新建会话切换；重命名长度/空校验；恢复后 syncAfterRestore 重载且重载期间拦发送；接管刷入状态归属会话与浮层作用域；删除非当前会话只更新列表。
- 为可测性新增的最小 internal 测试 seam：
  - `ai/AiSessionStore.kt`：`restoreTimeoutMsForTest`、`resetForTest()`、`awaitIdleForTest()`（队列 Barrier）。
  - `ai/AiRuntime.kt`：`AiAssistant.resetForTest()`（避免 fake host 泄漏到后续测试）。
  - `ai/host/ModuleFlashManager.kt`：抽出 `cancelledStateAfter(...)` 纯函数，生产取消分支改为调用它。
  - `ai/AiChatViewModel.kt`：会话默认名模板/错误文案资源缺失兜底（不改变真机行为）。

### 改动文件（本轮）
- 生产：`app/src/main/java/com/sukisu/ultra/ai/AiAdvancedOptions.kt`、`AiSettings.kt`、`AiChatViewModel.kt`、`AiRuntime.kt`、`AiSessionStore.kt`、`BackupToolGroup.kt`、`host/AiBackupCodec.kt`、`host/AiBackupController.kt`、`host/AiSettingsBackupSource.kt`、`host/ModuleFlashManager.kt`。
- 测试（新增）：`app/src/test/java/com/sukisu/ultra/ai/AiTestSupport.kt`、`AiSettingsSecurityTest.kt`、`AiSessionStoreTest.kt`、`ModuleFlashManagerTest.kt`、`AiChatViewModelTest.kt`、`AiBackupConfirmGateTest.kt`、`host/AiBackupRestoreSecurityTest.kt`、`host/AiBackupControllerFactsTest.kt`。
- 未提交 git、未打 release；未改动其他分组文件。

### 验证结果
- 先跑 AI 定向：`.\gradlew.bat :app:testDebugUnitTest --tests "com.sukisu.ultra.ai.*" --console=plain` → **BUILD SUCCESSFUL**（日志：`fix-notes/gradle-ai-tests-4.log`）。
- 再跑全量：`.\gradlew.bat :app:testDebugUnitTest --console=plain` → **BUILD SUCCESSFUL**（日志：`fix-notes/gradle-test-ai-residual-full.log`）。
- 统计（`app/build/test-results/testDebugUnitTest/TEST-*.xml`）：**181 个测试类，1561 tests / 0 failures / 0 errors / 4 skipped**（上一轮基线 1520 tests；本轮新增 41 条 AI 直接单测）。
- 未在真机安装运行（仅源码/单测验证）。
