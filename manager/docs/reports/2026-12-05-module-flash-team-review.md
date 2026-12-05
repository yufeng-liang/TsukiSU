# 模块刷入功能 · 四路团队审查汇总

> 审查日期 2026-12-05 ｜ 四路只读审查（安全 / 契约 / UI / 集成）｜ 共 14 严重、30 中等、20 轻微

## 结论

功能主干可用（真机 8 项验证全部通过），但**不建议直接上线**。必修项集中在四类：

| 类别 | 严重数 | 核心风险 |
| --- | --- | --- |
| 安全 | 3 | 直链判定可被诱导打内网（SSRF）、重启缺 root 门禁、本地文件不验大小与 zip 魔数 |
| 生命周期 | 4 | 前台服务与通知永不释放、取消竞态把「已装成功」显示成「已取消」、并发刷入互相覆盖、进程被回收后不可恢复 |
| 语义正确性 | 4 | 清理失败被报成「没有残留」、直链刷入 moduleId 恒空致卸载按钮失效、已清理态不落盘、刷入中可退出浮层 |
| UI 完整性 | 3 | 浮层缺「发送给AI」、浮层日志被强制钉底、历史快照把「还在跑」渲染成「已完成 100%」 |

## 一、严重（阻断上线）

### A. 安全

**A1 直链判定可绕过 + SSRF** ｜ `app/.../ai/host/ModuleFlashManager.kt:536-651`
- `collectHops` 只比对网盘域名，无 scheme 白名单、无回环/私网拦截 → `http://127.0.0.1:8080/x.zip`、`10.0.0.5`、`169.254.169.254` 全部放行
- `validateHeaders:598` 写法 `if (contentType.isNotEmpty() && ...)` → Content-Type 缺失时直接放行
- HEAD 成功分支不读 body、不验 `PK\x03\x04`，而多数服务器对 HEAD 返回 200 → ZIP 魔数检查在主路径从不执行
- `downloadDirect:631` 交给系统 DownloadManager 全量下载，下载阶段不再校验
- 后果：提示注入后可盲打内网；工具描述宣称的四项校验实际只有一项生效
- 改法：入口加 scheme+host 白名单（拒 localhost / 127/8 / 10/8 / 172.16/12 / 192.168/16 / 169.254/16 / ::1 / fc00::/7），每跳重定向后的 host 都查；空 Content-Type 视为不通过；HEAD 分支也验魔数；下载落盘后再验魔数与大小

**A2 `module_flash_reboot` 缺 `requireRoot`** ｜ `ai/.../ModuleFlashToolGroup.kt:317-329`
- 只有 `requireCapability(MODULE_FLASH)` 就 confirm 后直接 `service.reboot()`，而同组其它写工具都有 `requireRoot()`
- 改法：`:318` 后补 `context.requireRoot()`

**A3 `rootFileUri` 不验大小 / 不是 zip / 不限目录** ｜ `ModuleFlashManager.kt:661-677`
- 整段只有 `[ -f path ]` → `cp` 到 cacheDir → `Uri.fromFile`；256MB 上限只在 url 路径生效
- 后果：可把任意 root 可读文件复制进 cacheDir 交给 ksud；5GB iso 会撑爆存储
- 改法：cp 前 `stat -c %s` 比上限，cp 后读前 4 字节验 `PK\x03\x04`

### B. 生命周期与并发

**B1 前台服务与通知永不释放** ｜ `app/.../ai/host/ModuleFlashService.kt:87-104`、`:51-57`
- 结束态只 `notify(...)` 就 `return@collect`，没有 stopForeground / stopSelf / cancel；注释写「随后自行收尾」但代码没有
- `stop()` 用 `startService(ACTION_STOP)`，Android 8+ 后台调用抛 IllegalStateException 被 runCatching 吞掉 → 保活服务长期挂着，通知无法划掉
- 改法：stop() 改 `stopService`；结束态补 `stopForeground(DETACH)` + `stopSelf()` + `cancel()`；通知 `setAutoCancel(true)` + `setOngoing(false)`

**B2 cancel 与 runFlash 竞态** ｜ `ModuleFlashManager.kt:322-329`、`:485-519`
- `flashWithIO` 是阻塞 JNI，不响应协程取消；cancel 读的是旧快照，可能 ksud 已装完却把状态写成 CANCELLED
- 后果：用户看到「已取消」，重启后模块却生效了
- 改法：终态不被 CancellationException 覆盖；CANCELLED 的 detail 写明「ksud 可能已执行完毕，请检查模块列表」

**B3 并发刷入互相覆盖单槽位** ｜ `ModuleFlashManager.kt:425-433`、`:449`、`:480`
- `requireIdle()` 与 `_state.value = ...` 之间隔着网络 suspend，两个请求都能通过；赋值无锁无 CAS，后到覆盖先到
- 后果：第一个任务结果永久不可见，其 `await` 挂满 30 分钟；先结束者的 finally 掐掉另一个的保活
- 改法：用锁把「检查空闲 + 占位」做成原子；finally 的 stop 改为「jobs 空了才 stop」

**B4 进程回收后不可恢复** ｜ `ModuleFlashManager.kt:111-112`、`ModuleFlashService.kt:84`
- 状态纯内存 + `START_NOT_STICKY`，进程重启后卡片 flashId 匹配不到状态，`await` 只能等 30 分钟
- 改法：状态落 SharedPreferences，`current()` 内存空时从磁盘恢复并标 FAILED

### C. 语义正确性

**C1 `module_flash_uninstall` 忽略 `result.failed`** ｜ `ai/.../ModuleFlashToolGroup.kt:288-315`
- 只读 `changed` 与 `markedInstalledForRemoval`，从不读 `failed` → root 都没跑成时返回「Nothing to clean up」，模型据此告诉用户「已清干净」
- 这是把失败说成成功，优先级最高

**C2 直链刷入 `moduleId` 恒空** ｜ `ModuleFlashManager.kt:144`、`:485-519`
- `startUrl` 把 moduleId 写死为空，`runFlash` 收尾从不回填 → 直链失败后「卸载残留」按钮只弹「没有记录模块 id」
- 改法：下载完成后先 `readModuleId(localUri)` 再进刷入阶段

**C3 `flashCleanedIds` 不落盘** ｜ `AiChatViewModel.kt:206`、`:2308-2361`、`:380-396`
- 只在内存，重启 App 后历史卡片重新渲染成可点的「卸载残留」，用户以为上次白点了
- 改法：给 `AiFlashSnapshot` 加 `cleaned: Boolean = false`，恢复时灌回 `flashCleanedIds`

**C4 刷入中未拦返回键** ｜ 两个浮层
- 计划第 5 阶段明确要求，实现里没有 `BackHandler` / `dismissOnBackPress = false`
- 后果：脚本正等音量键时按返回浮层消失，用户失去唯一提示

### D. UI 完整性

**D1 浮层缺「发送给AI」** ｜ 两个浮层 + `AiChatScreen.kt:320-340`
- `onFlashAsk` 在 actions 里存在，但浮层签名没有这个参数也没传 → 用户读完日志想直接问 AI，必须先关浮层回聊天流找卡片

**D2 浮层日志被强制钉底** ｜ 两个浮层 `LaunchedEffect(logText, scrollState.maxValue) { scrollTo(maxValue) }`
- 用户上滑想看 `Error:` 那行，下一行日志一到就被拽回底部 → 浮层核心用途失效
- 改法：只在原本处于底部时才跟随；否则保持位置并给「跳到最新」按钮

**D3 历史快照语义失真** ｜ `AiSettings.kt:431-444` + `AiChatViewModel.kt:261-265`
- `flashSnapshotOf` 不判 `isRunning`，`await` 超时（30 分钟）时会把 DOWNLOADING/FLASHING 落盘；`toFlashState` 固定 `progress = 100`、`awaitingKey = false` → 恢复后显示「下载中 100%」且不再提示按键
- `toFlashState` 的 `?: SUCCESS` 把未知 phase 静默降级成绿色「已完成」
- 改法：`flashSnapshotOf` 里 `if (current.isRunning) return null`；未知 phase 兜底成 FAILED

## 二、中等（建议同批修）

| # | 问题 | 位置 |
| --- | --- | --- |
| M1 | `SCOPE_TOGGLES` 缺 8 个开关（含 `allowModuleFlash`），与系统提示自相矛盾 | `AiTools.kt:2429-2444` |
| M2 | 确认卡对 content:// 只显示原始 URI，无文件名/大小/来源 | `ModuleFlashToolGroup.kt:163-166` |
| M3 | `module_flash_cancel` 描述称「返回 task id」但从不返回 | `ModuleFlashToolGroup.kt:100-109` |
| M4 | `module.prop` 的 id 未套 `MODULE_ID_PATTERN` 就回灌模型（提示注入面） | `ModuleFlashManager.kt:698-726` |
| M5 | 安装脚本 stdout 原样回灌模型，无「非指令」围栏 | `ModuleFlashManager.kt:761-790` |
| M6 | content:// 无 `takePersistableUriPermission`，确认卡停留久后读取失败 | `AiChatViewModel.kt:722-724` |
| M7 | 切会话不重置 `flashDialogVisible`，浮层跨会话泄漏 | `AiChatViewModel.kt:443-520` |
| M8 | `adoptFlashState` 无会话归属，可把别的会话历史状态顶到当前浮层 | `AiChatViewModel.kt:249-253` |
| M9 | 进程被杀时 `flashSnapshot` 从未写入 → 卡片整条消失 | `AiChatViewModel.kt:1750-1751` |
| M10 | 浮层缺 `cleaned`，FAILED 已清理后浮层按钮仍可点 | 两个浮层 |
| M11 | Miuix 把 FAILED 与 CANCELLED 合并成同一个叉号图标 | `AiModuleFlashCardMiuix.kt:378-383` |
| M12 | awaitingKey 强制 `resetToTail(animate=false)` 硬跳，打断上滑阅读 | `AiChatMaterial.kt:245-249` / `AiChatMiuix.kt:290-294` |
| M13 | Miuix 卡片 `color = surface` 与页面同色，卡片无边界 | `AiModuleFlashCardMiuix.kt:68` |
| M14 | 浮层 `Column` 不可滚动，横屏下日志区被压到 0 高、按钮被挤出 | 两个浮层 |
| M15 | `error` 文本无 `maxLines`，长错误吃掉布局 | 两个浮层 |
| M16 | 浅色主题成功绿字 `#4CAF50` 对比度约 2.8:1，不达 WCAG AA | `AiUiKit.kt:609-622` |
| M17 | CANCELLED 态两版都没有任何按钮 | 两张卡片 |
| M18 | `rebootAfterFlash` 完全静默，失败无反馈 | `AiChatViewModel.kt:277-280` |
| M19 | 取消下载后 DownloadManager 仍在跑，孤儿下载不清理 | `ModuleFlashManager.kt:626-651` |
| M20 | `appendCapped` 触顶后丢弃后续所有行，用户看到的是第 8000-12000 字符而非最新进度 | `ModuleFlashManager.kt:728-740` |
| M21 | `rootFileUri` 把 rootExit 的 -1 当「文件不存在」 | `ModuleFlashManager.kt:661-677` |
| M22 | `docs/ai-integration.md` 完全没提 ModuleFlashToolGroup 与异步长任务模式 | `docs/ai-integration.md:68-77` |
| M23 | 页面目录层用测试豁免代替条目，豁免理由只活在测试注释里 | `AiFeatureCatalogCapabilityTest.kt:26-32` |
| M24 | 四条文案是死资源，实际走硬编码英文（违反 stringResource 规则） | `ModuleFlashToolGroup.kt:23` 等 |
| M25 | 计划写 5 个工具，实现 6 个（多 `module_flash_repo`），文档滞后 | `docs/AI_MODULE_FLASH_PLAN.md:69-75` |

## 三、测试缺口

当前 1280 个测试全绿，但**本功能运行行为零覆盖**：
- `ModuleFlashManager` 的 cancel 三拒、await 超时、`uninstallResidue` 六种组合：无测试
- `AiFlashSnapshot` 的 phase 往返与未知 phase：无测试（M 级 D3 就是这么溜过去的）
- `permissionFingerprint`（含 `allowModuleFlash`）：无测试
- `flashCleanedIds` 写入与渲染：无测试（C3 就是这么溜过去的）

## 四、已检查且无问题

- 审批不可绕过：五个写工具全部 `force=true` + `allowRemember=false`；审批超时返回 false；审批后重新比对权限指纹
- 主题零串味：miuix 与 Material 四个 UI 文件双向零交叉 import
- 关闭图标：四处全部用 `Icons.Rounded.Close`，正确避开 `Symbol.Close2`（电源）与 `Clear`（橡皮擦）
- i18n：40 条 `ai_module_flash_*` 中英键集合差集为空，4 个 UI 文件无中文硬编码
- 路径穿越：`MODULE_ID_PATTERN` + ksud 侧 `validate_module_id` 双保险
- 多会话隔离：卡片层 `takeIf { it.id == message.flashId }` 足够；单槽位 + `requireIdle` 挡多任务
- 向后兼容：`AiFlashSnapshot` 全字段有默认值，`ignoreUnknownKeys = true`，老会话不会崩
- 调试残留：全仓 `println/Log.d/TODO/FIXME` 零命中
- 计划里「不做」的四项（网盘自动下载、多模块队列、失败自动回滚、boot 镜像刷入）代码没有越界

## 五、修复批次建议

| 批次 | 内容 | 预估 |
| --- | --- | --- |
| A 安全 | A1-A3 | 中 |
| B 生命周期 | B1-B4 + M19/M20/M21 | 大 |
| C 语义 | C1-C4 + M7/M8/M9/M10 | 中 |
| D UI | D1-D3 + M11-M18 | 中 |
| E 模型可见性 | M1-M6/M24 | 小 |
| F 测试 | 三个新测试类 | 中 |
| G 文档 | M22/M23/M25 | 小 |

真机回归（A/B/C 改完后必跑）：本地刷入含音量键、直链通过 + 拒绝、切后台保活、失败卸载残留、已清理态、软/硬重启、刷入中杀进程再开 App、快速连点两次刷入、刷入中点取消。