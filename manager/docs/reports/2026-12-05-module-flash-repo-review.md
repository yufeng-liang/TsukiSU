# module_flash_repo 四路审查汇总（2026-12-05）

审查对象：AI 助手「按模块名在已启用模块源里搜索并下载刷入」的完整链路（`module_flash_repo`）。
方式：四路只读审查（安全围栏 / 流程正确性 / 契约一致性 / 体验与生命周期），关键结论均已回读源码复核。本轮未改任何代码。

## 一句话结论

能力可用，主链路（查索引 → 解析资产 → 下载 → 校验 → ksud 刷入 → 回报退出码与是否需重启）结构正确，权限门、单飞、取消、落盘恢复都做扎实了；
但**信任边界在 repo 这条路上是敞开的**（绕过了直链的四项校验、丢了体积上限），并且**回报的 module id 可能不是真实的**、**确认卡不告诉用户装的是什么**。这三条叠加，用户可能在不知情的情况下装错模块、或看到假的「失败」。

## P0 必修

### 1. repo 路径完全跳过直链的四项校验，且无下载体积上限

- `app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt:217-235` 的 `startRepo` 只做 `findRepoModule` → `resolveRepoTarget` → `startTask`，**没有** `probeDirectLink`；而 `:191` 的 `startUrl` 会先调它（实现 `:682` 起：`followRedirects=false`、逐跳 host 白名单、Content-Type、`MAX_PROBE_HOPS=5`）。
- 实际下载走 `ModuleFlashManager.kt:344-395` 的 `downloadRepoAsset` → `ui/util/Downloader.kt:51-61` 的 `download()`，参数表里**没有** `maxBytes`，`DownloadManager.enqueue`（`DownloadManager.kt:97`）默认 `null`，于是 `DownloadService.kt:271/:300` 的两处大小拦截对它失效；对比直链 `downloadDirect`（`ModuleFlashManager.kt:828-863`）显式传了 `maxBytes = ModuleFlashGuards.MAX_MODULE_BYTES`（= 256MB，`ModuleFlashGuards.kt:12`）。
- `app/src/main/res/xml/network_security_config.xml:5` 是 `<base-config cleartextTrafficPermitted="true" />`，所以源给出的 http 地址也能下。
- 后果：模块源索引（无签名，见 P1-3）给出的任意地址都会被下载并交给 ksud 以 root 执行 `install.sh`，体积只靠落盘后的 `zipProblem` 兜底——磁盘和流量已经消耗完。
- 改法：`startRepo` 对 `asset.downloadUrl` 复用 `probeDirectLink`；给 `Downloader.download` 加 `maxBytes` 参数并透传到 `enqueue`。

### 2. 成功下载会被误判成失败（2 秒宽限期依赖主线程回调）

- `ModuleFlashManager.kt:376-382`：`download()` 返回后只用 `withTimeoutOrNull(SUCCESS_CALLBACK_GRACE_MS){ outcome.join() }` 等 2 秒（`SUCCESS_CALLBACK_GRACE_MS = 2_000L`，`:85`）。
- 但成功回调是 `DownloadManager.kt:197-200` 用 `mainHandler.post` 投递的，`Downloader.kt:106-110` 拿到 COMPLETED 就 `return`，此刻主线程回调可能还没跑。主线程只要忙超 2 秒，`:380` 就把任务判成 `"the download finished without reporting a file"`。
- 后果：任务显示失败、`verifyDownloadedZip` / `scanDownloadedOrReject` 都没跑、zip 白留在下载目录，用户以为没装上。`onFailed`（`Downloader.kt:124`）同样受主线程延迟影响，延迟久了连「404 / 超时」的真实原因都会退化成「没有回报文件」。
- 改法：宽限期内直接读 `DownloadManager.downloads.value[id]` 的 `resultUri` 兜底，不要只靠回调。

## P1 应修

### 3. 确认卡不呈现解析结果，且宽松匹配单命中不回确认

- `ai/src/main/java/com/sukisu/ultra/ai/ModuleFlashToolGroup.kt:278-284` 的 detail 只有 `"module: " + 用户原话` 加三段固定文案（`ai_module_flash_repo_detail` / `ai_module_flash_scan_after_download` / `ai_risk_body_module_flash`），**没有**解析后的 moduleId、源名、版本 tag、下载 host、文件大小；`:279-280` 注释自认「下载地址要联网查，放在确认卡之后」。
- `findRepoModule`（`ModuleFlashManager.kt:267-284`）三级匹配：id 全等 → 名字全等 → `contains` 宽松匹配；`loose.size == 1` 时 `:273` **直接采用、不回报**。用户说「A」，实际装的可能是索引里包含 A 的另一个模块。
- 改法：把 `findRepoModule` / `resolveRepoTarget` 提到 `confirm` 之前，卡面列出 moduleName、moduleId、来源源名、版本、下载 host、体积；宽松单命中也在卡面显式标注「按包含匹配到 X」。

### 4. repo 路径不回填真实 module id

- `startRepo` 把索引里的 `target.moduleId` 直接当任务 id（`ModuleFlashManager.kt:226`），而 `startUrl` 会在下载后 `readModuleId(uri)` 回填（`:201-202`；`readModuleId` 定义在 `:1077`）。`startLocal` 同样回填（`:178`）。
- 后果：索引谎报 id 时，`describe`（`:1199-1202`）回报给模型的 `module_id` 是错的（工具描述承诺返回真实 id），`uninstallResidue`（`:446-510`）按错 id 清 `/data/adb/modules*`，清不掉或清错目录。
- 改法：`startRepo` 的 produce 块里补 `readModuleId(uri)` 并 `update(id){ it.copy(moduleId = ...) }`，与 `:201-202` 对齐。

### 5. 失败文案是 ksud 的 stderr 原文

- `ModuleFlashManager.kt:658` `error = if (succeeded) "" else errorText.ifBlank { output }.take(1_200)`；`ai/.../AiModuleFlashCardMiuix.kt:159-169` 直接 maxLines=3 展示。
- 用户看到的是英文技术输出，且没有「下一步做什么」；卡片虽有「卸载残留」按钮（`:204-245`），但与失败原因之间没有关联指引。
- 改法：按退出码映射人话 + 固定建议（重试 / 换源 / 用本地 zip / 清理残留）。

### 6. 全链路零单测

- `manager/ai/src/test` 与 `manager/app/src/test` 里 grep `module_flash_repo|startRepo|findRepoModule|resolveRepoTarget` **均无命中**；`app/src/test/.../ModuleFlashGuardsTest.kt:17-97` 只测了 guards 的纯函数；`ai/src/test/.../AiCapabilityContractTest.kt:78/:302/:327` 只断言能力常量与 labelRes。
- 三级匹配、多候选格式化、版本过滤、网盘拒绝全靠人工走查——改一行匹配顺序或 `ignoreCase` 就能刷错模块而测试全绿。
- 改法：把版本过滤与候选格式化抽成纯函数，照 `ModuleFlashGuardsTest` 风格补表驱动用例。

## P2 可改进

- **第三方源的 sha256 被静默丢弃**：`ModuleFlashManager.kt:353-354` `ExpectedFile.parse(asset.size, asset.sha256)?.takeIf { RegistryUrls.isAllowedReleaseDownloadUrl(url) }`，而 `data/registry/RegistryUrls.kt:119-141` 只认 `github.com/<owner>/<repo>/releases/download/...`。非 GitHub 源即便给了哈希也不校验。建议：非白名单源也校验哈希，或在卡面明示「无完整性校验」。
- **模块源索引无签名、可明文传输**：`data/repository/RepoSourceRepository.kt:107-145` 的 `addSource` 只用 `fetchIndexModules` 解析一遍 JSON 作合法性判据，无签名/pledge；`network_security_config.xml:5` 允许 cleartext。
- **工具描述承诺 30 分钟，实际 3 分钟**：`ModuleFlashToolGroup.kt:58`、`:79-80`、`:102-103` 三处写 "after 30 minutes"，而 `ModuleFlashManager.kt:423` 是 `await(id, timeoutMs = 3 * 60 * 1000L)`，`:419-421` 注释明说「上限压到 3 分钟是刻意的」。模型会把 30 分钟转述给用户。建议：描述不写死数值。
- **多候选只抛英文文本**：`ModuleFlashManager.kt:280-284` 抛 `"Several modules match "$query": $names..."`（最多 8 条，英文），用户只能在工具详情里看等宽原文（`AiTurnBlockMiuix.kt:867`）。建议返回结构化候选。
- **刷入阶段阻塞对话 3 分钟**：`await` 期间 `isSending` 为真，用户发不出消息（`ModuleFlashManager.kt:417-421` 自述）。
- **内外层超时矛盾**：外层 `DOWNLOAD_TIMEOUT_MS = 10 分钟`（`:76`、`:384`）先到，`Downloader.kt:178-186` 按体积算出的内层上限（封顶 30 分钟）永远不可达；256MB 包要 10 分钟下完需 ≥437KB/s。
- **失败残留要模型主动再调一次**：ksud 失败会在 `/data/adb/modules_update/<id>` 留半成品，`describe`（`:1207-1210`）只报 error 不提示清理。
- **取消失败静默**：`ai/.../AiChatViewModel.kt:396-399` `cancelFlash()` 只 `runCatching { ... cancel(id) }`、无 toast，而同文件 `:301-312`（重启）与 `:319+`（清残留）都有反馈。
- **刷入结果不进模型上下文**：喂模型的历史被 `filter { it.role != "tool" }` 过滤（`AiChatViewModel.kt:1924`、`:2416`），六个工具里也没有只读的状态查询工具（`ModuleFlashToolGroup.kt:48/72/93/120/134/147`），下一轮模型不知道刚刷过什么、退出码多少。
- **计划文档行号全线错位**：`manager/docs/AI_MODULE_FLASH_PLAN.md` 已入库但引用全部对不上（如说 `module_flash_repo` 在 `:75`，实际 `ModuleFlashToolGroup.kt:93`）。建议改用不带行号的锚点。
- **指南 zh 正文 399/400 字符**：`ai/src/main/assets/ai/assistant-guide.json:1470` 实测 399，`AssistantGuideTest.kt:83` 硬上限 400，任何措辞微调都会红。建议压到 380 以内。

## P3 低优先

- **「需重启」跨重启不清除**：`persistState` 只存不失效（`ModuleFlashManager.kt:1134`、`:1123`、`:626` 清终态），全仓无 `BOOT_COMPLETED` 清理，`AiEnvironment.buildSnapshot:67-95` 无 uptime/boot_id，重启后卡片仍显示「重启后生效」。
- **高危扫描拒绝后不删已下载文件**：`scanDownloadedOrReject`（`:1026-1038`）命中即抛不删，而 `verifyDownloadedZip`（`:1040-1049`）会删。
- **取消在索引阶段有盲区**：`cancel`（`:405-414`）要求 `phase == DOWNLOADING`，而 `startRepo` 在 `startTask` 之前（`:221-224`）就做索引查询与资产解析，此刻没有可取消的 id。
- **安全模式抛错类型不一致**：`ModuleFlashManager.kt:161/:188/:220` 三处 `check(!Natives.isSafeMode)` 抛 `IllegalStateException`，而 SPI KDoc（`ai-api/.../AiHostDomains.kt:307-313`）只声明抛 `AiModuleFlashRejected`；工具层（`ModuleFlashToolGroup.kt:320-321`）因此加 `"Error: "` 前缀，模型会当成程序故障。
- `CLOUD_HOSTS` 子串匹配（`ModuleFlashManager.kt:315-316`）方向是 fail-closed，只会误拒，无安全风险。

## 已核查无问题

- 权限门：`ModuleFlashToolGroup.kt:269-272` 三能力（MODULE_FLASH / MODULE_DATA / MODULES）+ `requireRoot`；`:285-292` `force = true`、`allowRemember = false`（刷入不可撤销，不复用同意）；拒绝即 `denied()` 干净返回。
- 单飞与并发：`reserveSlot`（`ModuleFlashManager.kt:528-542`）`synchronized(slotLock)` 三重闸；`jobs[id] = job`（`:622`）先于 `releaseSlot`（`:233`），无窗口。
- 取消能真中断：`DownloadService.kt:158-164` `activeJobs.cancel() + activeCalls.cancel()` 真中断 okhttp；`finally` 删半成品，`invokeOnCompletion` 补 "Cancelled"。
- 成功判定不依赖 ksud 输出字符串：`succeeded = result.code == 0`（`ModuleFlashManager.kt:651`），`needsReboot` 由 `KsuCli.kt:374-387` 读 zip 内 `module.prop` 并查 `/data/adb/modules/<id>` 与 `update` 标记决定。
- 协程取消不误伤：`scope = SupervisorJob + IO`（`:127`），调用方断开后任务继续、卡片照更新，`CancellationException` 分支（`:582-604`）不覆盖已写终态。
- 四层接入完整：能力登记 `AiCapabilityRegistry.kt:357-368`（MODULE_FLASH）、工具组 `AiToolGroup.kt:119`、宿主 SPI + Controller（`AiModuleFlashController.kt:48-49` 签名与 SPI 逐字一致）、页面目录 `AiFeatureCatalog.kt:1092-1103`。
- 指南与文案合规：`covers.tools` 含 `module_flash_repo`（`assistant-guide.json:1481`），正文 en `:1469` / zh `:1470` 均点名，`covers.settings` 含 `allowModuleFlash`（`:1486-1488`）；`ai_approval_module_flash_repo` / `ai_module_flash_repo_detail` 中英文案齐全（`values/strings.xml:797-798`、`values-zh-rCN/strings.xml:796-797`），工具组内无硬编码中文。

## 建议修复顺序

1 → 2 → 4 → 3 → 5 → 6（先堵信任边界与假失败，再修错 id 与卡面，然后补文案与测试）。
