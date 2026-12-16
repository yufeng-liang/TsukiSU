# AI 助手审查发现问题修复汇总（2026-12-16）

对应审查报告：`docs/reports/2026-12-16-ai-assistant-review.md`（含 7 份分卷 `docs/reports/2026-12-16-ai-assistant-review/part-*.md`）

## 0. 本轮约束与范围

- **未运行任何 gradle 构建 / 编译 / 单元测试 / 打包**（按用户最新要求：等用户明确说「可以构建」后再执行）。未执行 `git commit`。
- 修复覆盖：**P1 5 项、P2 22 项（报告表格编号 P2-1…P2-22）、P3 42 项**；**唯一不修项：P2-19（Miuix 分支使用 Material Icons，用户明确保留现状）**。
- 分区并行修复按文件所有权隔离，避免互相覆盖；新用户可见文案分别落在独立资源文件（`strings_ai_fixes_*.xml`，values 英文 + values-zh-rCN 中文），不改共享 `strings_ai.xml`（仅本代理补了 `proxy`/`extraCaPem` 高级键说明）；全量中英文键 861↔861 对齐。
- 行为保持可回退：高风险处（命令网关、备份恢复校验、权限确认）均保留拒绝/确认通道与旧数据兼容迁移，失败可降级不崩。

## 1. 要修 / 不修清单

| 类别 | 条目 | 处理 |
|---|---|---|
| 不修 | **P2-19** Miuix 分支 Material Icons（用户明确保留现状） | **保留**，未做任何图标库替换 |
| P1 | P1-1…P1-5 | 全部处理（P1-4 补测为部分：纯策略已补，Android 编排层见下） |
| P2 | P2-1…P2-22（除 P2-19） | 全部处理（P2-1、P2-4 部分修复；详见状态表） |
| P3 | P3-1…P3-42 | 全部处理（P3-13、P3-24、P3-35 部分；P3-23、P3-27 保留并说明理由） |

## 2. 总览统计

| 状态 | P1 | P2 | P3 | 合计 |
|---|---|---|---|---|
| 已修复 | 4 | 19 | 35 | 58 |
| 部分修复（有明确残留） | 1（P1-4） | 2（P2-1、P2-4） | 3（P3-13、P3-24、P3-35） | 6 |
| 保留（不修/评估后保留） | 0 | 1（P2-19 用户指定） | 2（P3-23、P3-27） | 3 |
| 合计 | 5 | 22 | 42 | **69** |

## 3. P1（5 项）

| 编号 | 状态 | 关键改动与位置 |
|---|---|---|
| **P1-1** 存量写/危险工具确认卡缺 `force=true` | **已修复** | `AiTools.kt` 14 个报告点全补 `force=true`；9 个不可逆/内核设备项同时 `allowRemember=false`（extension_set、version_spoof_set、cpu_spoof_set、umount_action、dynamic_manager_action、susfs_set、susfs_config_set、module_install、module_install_github）；额外补 3 个图片写（generate_image/edit_theme_image/set_theme_image）与专栏批量卡；`AiTools.kt` 私有 `confirm` 与 `AiToolGroup.kt` 的 `confirm` 去掉 `force` 默认值，编译期强制显式传参。静态扫描全部 `confirm(` 调用均带 `force=`（MCP 写调用 `AiTools.kt:1433-1434` 原先已带）。 |
| **P1-2** 专家模式 headers 明文 + 未排除系统备份 | **已修复** | `AiSettings.kt:726-738,749-752,812-816`：`advancedOptionsJson` 改走 `secretPrefs()`（AiSecureStore 加密），旧普通键一次性迁移（加密失败降级写回普通 prefs，不丢数据）；`res/xml/backup_rules.xml:72`、`data_extraction_rules.xml:39,92` 三段均排除 `ai_assistant.xml`。 |
| **P1-3** 恢复他人归档可注入 BaseURL/MCP/headers/systemPrompt | **已修复** | `host/AiBackupCodec.kt:146-233`：`parseSettingsWithAudit` + `sanitizeForRestore` 校验主端点、providers[].endpoint、mcpServers[].url，非法条目进 `RestoredSkip` 不写回；新 MCP 默认 `enabled=false`（`AiProvider` 本身无 enabled 字段，确认文案明确提示核对）；`host/AiBackupController.kt:434-496` 确认页列出主端点、供应商端点、MCP 地址、systemPrompt 预览与跳过原因。 |
| **P1-4** 核心编排/持久化零单测 | **部分修复** | 已新增 3 个纯 JVM 测试文件共 31 用例：`test/.../AiSessionPoliciesTest.kt`（effectiveSessionMcpIds、nextNumberedName、fileNameFor、sha256Hex、capTurns）、`host/ModuleFlashPoliciesTest.kt`（shellQuote、sanitizeFileName、cacheKey）、`host/AiBackupControllerPoliciesTest.kt`（parseMode/parseOrigin/parseKind/basePartition/shortHash/clamp/onOff/formatEpoch）；`build.gradle.kts` 加 `kotlinx-coroutines-test`；为实现可测性将 14 个纯函数 `private`→`internal`（不改逻辑）。**残留**：AiChatViewModel 状态机、ModuleFlashManager 取消/半装保护、AiBackupController 编排、AiSessionStore 持久化仍依赖 Android/Context/root/IO 队列，未补 Robolectric/集成单测。 |
| **P1-5** 文档引用已删除模块/任务 | **已修复** | `AGENTS.md` 第 5 节与 §0 路径、`docs/ai-integration.md`、`docs/ai-shell-sync.md`、`docs/AI_MODULE_FLASH_PLAN.md`（文首加「合并前路径/行号快照」声明）全部改为当前 `app/src/...` 与 `./gradlew :app:testDebugUnitTest --tests "com.sukisu.ultra.ai.*"`；grep 已无残留 `ai/src`、`:ai:test` 等。 |

## 4. P2（22 项）

| 编号 | 状态 | 关键改动与位置 |
|---|---|---|
| P2-1 网页抓取 DNS 重绑定 TOCTOU | **部分修复** | 新增 `AiWebVerifyingDns`（`AiWebUrlGuard.kt:142-154`）挂到 `AiWebSearch.kt:147-151`、`AiWebController.kt:84-89`、`CoolapkMiscTools.kt:90-100`；云元数据主机拦截；重定向逐跳校验保留；`host/ModuleFlashManager.kt:146-153` 的探测 client 也接入了该 Dns。**残留**：`downloadDirect` 走外部 `DownloadManager` 组件的全局 client，未接入自定义 DNS（落盘后仍有大小/魔数/哈希兜底）。 |
| P2-2 命令网关 BLOCKED 偏窄 | **已修复** | `AiCommandGate.kt:229-299, 565-571`：新增 setprop、resetprop 写旗标/两参、mount remount、settings put/delete/reset、pm grant/revoke/disable/enable/hide、input、appops、kill -9、truncate/shred、iptables/ip6tables、chown 关键路径；包装命令递归剥壳。 |
| P2-3 只读白名单 root 可读其他应用私有目录 | **已修复** | `AiCommandGate.kt:369-372, 713-728`：命中 `/data/data/<非本包>`、`/data/user/<id>/<非本包>`、`/data/app/*` 时降级 NEEDS_APPROVAL；`/proc`、`/sys`、`/system` 等不受影响。 |
| P2-4 全局 cleartext + 公网 http 端点 | **部分修复** | 运行时严格拦截：`AiSettings.kt:1070-1076 isEndpointUrlAllowed`（仅回环/RFC1918/CGNAT/链路本地/IPv6 ULA/短主机名/`.local/.lan/.home.arpa` 允许 http）；两个供应商弹窗保存校验（`AiProviderEditDialog.kt:45-46,105-112,143`、`AiProviderEditDialogMiuix.kt:58,112-121,198`）；恢复侧同口径（`AiBackupCodec.kt:219-233`）。**保留**：`network_security_config.xml:19` 全局 cleartext 未改——Android `<domain-config>` 无法表达私网 IP 段，收紧会破坏局域网 http 推理；已在 XML 注释记录取舍与残余风险。 |
| P2-5 专栏 select_tier 无能力门/确认 | **已修复** | `AiTools.kt:1123-1149`：补 `MODULE_DATA` 能力门 + `force=true` 确认卡，scope 锁 `column_select_tier:<columnId>/<topicId>#<tier>`，detail 展示档位。 |
| P2-6 kmod custom 自由 shell 命令 | **已修复** | `KmodToolGroup.kt:171-195,215-239`、`host/AiKernelModuleController.kt:326`：确认卡原样回显完整命令；新增 `customCommandDanger` 检测 `; | & $() \` > <` 换行等元字符并追加风险提示、有风险时 `allowRemember=false`；spec 描述同步约束。**跨仓库残留**：执行链查明 manager 侧用 `--command` 经 `shellQuote` 传给 ksud，`%s/%a` 替换在 ksud 守护进程内部完成（本仓库不可见），需 ksud 侧另行核实。 |
| P2-7 会话缓存未命中主线程读 JSON | **已修复** | `AiSessionStore.kt:315-350` 新增 `loadAsync`（IO 读盘+解码+回填缓存）；`AiChatViewModel.kt:595,614,651,1386,2098,2661` 调用切异步；`persistHistory:2585` 长列表变换/编码下沉 IO 协程；代数闸门语义保留。注：首帧 `initialState()` 仍同步读一次（StateFlow 初值设计限制）。 |
| P2-8 ask_user 绕过 maxToolRounds | **已修复** | `AiChatViewModel.kt:1711,1863-1879`：新增 `questionRounds` 与 `MAX_QUESTION_ROUNDS=6`，超限结束本轮并提示。 |
| P2-9 Ollama 流式 tool_call 未按 index 累加 | **已修复** | `AiApi.kt:746-804`：`sortedMapOf<Int, MutableToolCall>` 按 index（缺失按 id 哈希兜底）累加参数分片，对齐 OpenAI/Anthropic。 |
| P2-10 错误分类过粗 / SSE 无状态码 | **已修复** | `AiUiCommon.kt:60-77` 细分 401/403、429、400、404、413、422、5xx、未知并走资源；`AiApi.kt:1331-1341 errorStatusCode()` 从 SSE error 的 status/code 透传到 `AiApiException.statusCode`（OpenAI/Ollama/Anthropic/fetchModels 全路径）。 |
| P2-11 重试策略 | **已修复** | `AiApi.kt:1198-1244,1309-1322,1527-1537`：429/503 解析 `Retry-After`（秒数与 HTTP 日期）；读取阶段仅在尚未产出增量时重试一次；`AiAdvancedOptions.retryCount` 默认 0→1；取消/资源释放语义保留。 |
| P2-12 恢复写回无事务回滚 | **已修复** | `host/AiSettingsBackupSource.kt:94-118` 先快照三块配置，失败 `rollbackLocal`；`host/AiChatBackupSource.kt:113-182` 快照会话/历史/当前会话，失败 `rollbackChat`；返回 `RestoreWritePartial` 供控制器汇报。 |
| P2-13 MCP 协议版本单一 / stdio 不支持 | **已修复** | `AiMcpClient.kt:117-127,446,464-472` 兼容版本集合（含 2024-11-05/2024-10-07 回落协商，未知版本明确报错）；`AiMcpImport.kt:56-68` stdio/缺地址进 skipped 带明确原因；`AiMcpSettings.kt:35-39` 注释对齐。 |
| P2-14 MCP 重定向不复验 / 自定义头跨站 | **已修复** | `AiMcpClient.kt:192-196,507-528,538-629`：关闭自动重定向，手动逐跳 301/302/303/307/308（最多 5 跳），每跳 `validUrl` 复验，跨 host 清自定义头与会话头。 |
| P2-15 响应固定 UTF-8 | **已修复** | `AiWebUrlGuard.kt:164-243`：Content-Type charset → HTML meta charset → UTF-8 回退，截断按字符边界（`trimTrailingIncompleteChar`）；`AiWebSearch`/`AiWebController`/`CoolapkMiscTools.kt:545-551` 统一复用。 |
| P2-16 酷安 API 响应无字节上限 | **已修复** | `local/CoolapkHttpClient.kt:43-45,475-508,579-581`：2MB 上限常量 + `readApiBody` 有界分段读取（Content-Length 预检，超限抛 413），返回类型与错误语义不变。 |
| P2-17 本地 MCP 慢滴连接占 worker | **已修复** | `local/LocalMcpServer.kt:73,370-389,451-469`：每次 read 前比对 deadline，请求体 10s 总预算，超时关连接；限额保留。 |
| P2-18 R8 序列化 keep 不足 | **已修复** | `app/proguard-rules.pro` 补 `@Serializable` 类、Companion、serializer 成员的限定 keep（仅 `com.sukisu.ultra.ai.**`）。 |
| P2-19 Miuix 用 Material Icons | **保留（用户指定）** | 未改动任何图标库使用。 |
| P2-20 空欢迎页滚动开关不对称 | **已修复** | `AiChatMiuix.kt:451` 补 `userScrollEnabled = state.messages.isNotEmpty()`。 |
| P2-21 MCP 传输方式死选择器不对称 | **已修复** | `AiToolsSettingsSection.kt:503-520,541` 删 M3 死单选项及硬编码标签，保存显式 `transport="STREAMABLE_HTTP"`；Miuix 侧保持无该行、默认值兜底。 |
| P2-22 Miuix 圆角混用 RoundedCornerShape | **已修复** | 8 个 Miuix 文件按清单迁移到 squircle（`AiChatMiuix.kt`、`AiHomeCardMiuix.kt`、`AiTurnBlockMiuix.kt`、`AiMarkdownMiuix.kt`、`AiSettingsSectionsMiuix.kt`、`AiQuestionPanelMiuix.kt`、`local/ui/CoolapkAuthCardMiuix.kt`、`AiPlusAddMcpMiuix.kt`清理）；**保留**：`AiAttachmentRowsMiuix.kt:64,100,105` 图片缩略图内部裁切、`AiChatMiuix.kt:600,2670` 引擎/dropShadow 形状参数、`AiSettingsSectionsMiuix.kt:97` focus-ring helper 只接受 `Shape`、CircleShape 头像/圆钮。M3 分支不动。 |

## 5. P3（42 项）

### 安全（1–5）
| # | 状态 | 落点 |
|---|---|---|
| 1 包装层深度上限 3 | 已修复 | `AiCommandGate.kt:78-103,551-562` 超限降级 NEEDS_APPROVAL |
| 2 缓存授权不复校指纹 | 已修复 | `AiChatViewModel.kt:460,1198,2224-2236`（缓存 key→指纹，命中重比对，变化作废） |
| 3 备份脱敏只覆盖一层 | 已修复 | `host/AiBackupCodec.kt:480-521` 递归脱敏/检测凭据键 |
| 4 URL 校验不认多写法 IP | 已修复 | `AiWebUrlGuard.kt:73-82` 复用 `ModuleFlashGuards.privateHost` |
| 5 聊天导出敏感提示 | 已修复 | `host/AiBackupController.kt:481-496,675-677` 恢复/导出均追加提示 |

### 工具与契约（6–9）
| # | 状态 | 落点 |
|---|---|---|
| 6 settings_write root 描述 | 已修复 | `SettingsToolGroup.kt:53-56` |
| 7 未知键靠文案匹配 | 已修复 | `api/AiHostDomains.kt:92` 新增 `isWritable`，`host/AiSettingsController.kt:85` 实现，`SettingsToolGroup.kt:123-126` 使用结构化结果 |
| 8 仓库安装无 SHA-256 | 已修复 | `host/AiModuleController.kt:107-116,149-152`：有 sha256 字段（ReleaseAssetInfo.sha256 等）则下载校验；无摘要则文案明示「未经哈希校验」 |
| 9 刷入静态扫描可绕过 | 已修复 | `host/ModuleFlashScanner.kt`：扩展扫描目录、customize.sh 引用脚本告警、未知后缀带 shebang 脚本告警 |

### 运行时（10–16）
| # | 状态 | 落点 |
|---|---|---|
| 10 附件协程不校验会话/代数 | 已修复 | `AiChatViewModel.kt:1265,1273-1289,1324-1356` 记录发起会话+代数，不一致丢弃 |
| 11 损坏会话无隔离 | 已修复 | `AiSessionStore.kt:352-366`（改名 `.corrupt-<ts>.json` 保留）、`:279-300` 索引损坏从文件重建 |
| 12 恢复与在途保存窄窗竞态 | 已修复 | `AiSessionStore.kt:635` 把 `isGenerating` 检查与 `restoreGeneration++` 合并到同一 synchronized 临界区 |
| 13 重发/编辑附件仅内存态 | **部分修复** | `AiSessionStore.kt:63-86,223,445-483,616-621,694,775` 附件旁路快照（tmp+rename、24MB 上限）；`AiChatViewModel.kt:476-531,1497,1553` 冷启动挂回、重发取回、取不到弹失效提示并按纯文本重发。**残留**：消息 id 重建后按落盘轮次序号对齐，轮次集合变化时会错位走失效提示（完整恢复需给 turn 持久化消息 id） |
| 14 无代理/自定义证书入口 | 已修复 | `AiAdvancedOptions.kt:46,51,82-83,121-155` 加 `proxy`/`extraCaPem`；`AiApi.kt:1249-1256,1562-1659` 应用代理与「系统信任+额外 CA」；`AiImageController.kt:37-50,69,102,156,194,207` 同步；`AiApi` 不关闭证书校验。注：仅模型/图片客户端，其他独立 client（MCP/搜索/酷安/目录）未接入 |
| 15 OpenAI 固定 max_tokens | 已修复 | `AiApi.kt:383,1294-1303` o1/o3/o4 前缀改 `max_completion_tokens` |
| 16 ask_user 无超时 | 已修复 | `AiChatViewModel.kt:2148` `withTimeoutOrNull(10min)`，超时清理 pendingQuestion 并续跑，answerQuestion 幂等保留 |

### 设置/备份/导入（17–20）
| # | 状态 | 落点 |
|---|---|---|
| 17 AiMcpSettings 落盘失败仍刷缓存 | 已修复 | `AiMcpSettings.kt:121-148` 成功后才刷新缓存，失败保留旧缓存并返回 false |
| 18 死键 title_effort | 已修复 | `AiSettings.kt:507-508` 删除写入，仅留注释 |
| 19 归档版本严格 ==1 | 已修复 | `host/AiBackupCodec.kt:39-49,156-162,260` MIN_VERSION..VERSION 可读，未来版本明确拒；缺字段默认补齐 |
| 20 MCP 导入未预检 header | 已修复 | `AiMcpImport.kt:52-62,118-134`：header 名 token 校验、值禁 CR/LF、长度上限，非法整条拒绝 |

### UI（21–27）
| # | 状态 | 落点 |
|---|---|---|
| 21 硬编码可见文案 | 已修复 | `AiPlusAddMcpMaterial.kt:208`、`AiToolsSettingsSection.kt:509` 占位 URL 资源化；`AiQuickControls.kt:95-106` 模型分组走 `localizedModelLabel()`（双主题调用点已切）；新增资源 `strings_ai_fixes_ui.xml`（中英） |
| 22 死导入/死参数 | 已修复 | `AiQuestionPanelMiuix.kt` 删未用 TextField 导入；`AiChatMaterial.kt:2182-2186` 移除 `AiWelcomeMaterial` 未消费 `suggestions` 形参并更新调用 |
| 23 长 turn 单 item 粒度 | **保留（评估后）** | `AiChatMiuix.kt:503-526`、`AiChatMaterial.kt:494-520` 维持外层单 item：拆分与滚动锚点（末项锚高）、流式重组边界、SelectionContainer、刷入卡/图片行绑定耦合，风险高收益低，保留现状 |
| 24 离屏动画仍循环 | **部分修复** | `AiLoadingIndicator.kt:57,67,83` 新增 `visible` 参数，不可见时取消两个协程、可见重启；**残留**：宿主聊天列表尚未按 LazyListState 传入可见性（仍是默认 true） |
| 25 无障碍 contentDescription | 已修复 | `AiImagePreview.kt:46,79,131` 可预览图用资源描述；`AiChatMiuix.kt:2146` 刷新按钮用 `ai_suggestions_refresh`；`AiAttachmentRows*.kt` 文件图标用资源带参描述 |
| 26 M3 直接依赖 miuix 模糊引擎 | 已修复 | 新建 `AiBackdrop.kt` 封装 blur 入口；`AiChatMaterial.kt` 移除 7 个 miuix blur import，4 处调用走共享入口，视觉不变 |
| 27 设置页未用 LazyColumn | **保留（评估后）** | `AiSettingsScreen.kt:381-388,552-563` 维持 Column+verticalScroll：Miuix 侧 `pageScroll` 参与 BringIntoView 锚点定位与顶栏高度同步，改 LazyColumn 回归风险大 |

### MCP/联网/本地（28–37）
| # | 状态 | 落点 |
|---|---|---|
| 28 MCP 404 一律判会话过期 | 已修复 | `AiMcpClient.kt:553,590-597,855-865` 无会话 id 的 404 → ENDPOINT_NOT_FOUND 不重握手，文案区分 |
| 29 SSE 上限按 UTF-16 length | 已修复 | `AiMcpClient.kt:670,674,689,705-710` 改 UTF-8 字节累计 |
| 30 MCP 会话缓存竞态 | 已修复 | `AiMcpClient.kt:388-427` 按 server key Mutex 单飞，锁内二次查缓存 |
| 31 导入 id 用 hashCode | 已修复 | `AiMcpImport.kt:137-141` SHA-256 前 16 位 hex（旧 id 不变） |
| 32 搜索结果未去重 | 已修复 | `AiWebSearch.kt:571-602` 规范化 URL 去重 |
| 33 搜索条数口径不一致 | 已修复 | `AiWebSearch.kt:107` MAX_RESULTS 5→10，与 `AiWebController.kt:76` 一致；`AiTools.kt:503` 默认 8 无需改 |
| 34 酷安白名单不查 DNS | 已修复 | `local/tools/CoolapkMiscTools.kt:629-660` 白名单主机解析后复验私有地址，失败拒绝；建连侧挂 `AiWebVerifyingDns` |
| 35 本地 MCP 超时取消阻塞 IO | **部分修复** | `local/LocalMcpProtocol.kt:196-218` 提交前查中断、`cancel(true)` + runBlocking 取消协程、RootShell 等待中断后强杀 su；**残留**：不响应中断的阻塞 IO 仍靠 RootShell 25s 超时兜底（需改 RootShell/工具实现） |
| 36 LibauthBlob 双检无锁 | 已修复 | `local/crypto/LibauthBlob.kt:85,94-134` 加 `memoryLock` synchronized 双检 |
| 37 AiWebController 缺 callTimeout | 已修复 | `AiWebController.kt:84-89` 补 25s callTimeout |

### 测试工程与文档（38–42）
| # | 状态 | 落点 |
|---|---|---|
| 38 测试依赖薄弱 | 已修复 | `gradle/libs.versions.toml` 加 `kotlinx-coroutines-test`（对齐 1.11.0）；`app/build.gradle.kts` 加 `testImplementation(libs.kotlinx.coroutines.test)`；未加 mockk/Robolectric |
| 39 工具表漂移 | 已修复 | `docs/ai-integration.md:78` 补 `module_flash_status` 共 7 个；`docs/ai-shell-sync.md:51` 改 `mcp_list`/`mcp_call`；其余工具表核对一致 |
| 40 计划文档行号漂移 | 已修复 | `docs/AI_MODULE_FLASH_PLAN.md` 文首加快照声明，失效行号改符号名引用 |
| 41 指南长度断言过紧 | 已修复 | `test/.../AssistantGuideTest.kt:83` zh 上限 400→450（下限 200 保持） |
| 42 断言耦合固定短语 | 已修复 | `test/.../AiPermissionsTest.kt:83-97` 改为稳定标识 + 安全红线核心语义 + 同义词集合；`AiCapabilityPromptTest` 为注册表契约断言未动 |

## 6. 新增 / 变更的测试与资源

- 新增测试文件（31 用例，纯 JVM，**未运行**）：
  - `app/src/test/java/com/sukisu/ultra/ai/AiSessionPoliciesTest.kt`（12）
  - `app/src/test/java/com/sukisu/ultra/ai/host/ModuleFlashPoliciesTest.kt`（8）
  - `app/src/test/java/com/sukisu/ultra/ai/host/AiBackupControllerPoliciesTest.kt`（11）
- 既有测试同步改动：`AiCommandGateTest.kt`、`AiWebUrlGuardTest.kt`、`AiWebSearchTest.kt`、`AiMcpImportTest.kt`、`AiBackupCodecTest.kt`、`AiSettingsEndpointTest.kt`、`AiApiClientTest.kt`、`AiAdvancedOptionsTest.kt`、`AssistantGuideTest.kt`、`AiPermissionsTest.kt`。
- 新建文案文件（values + values-zh-rCN 各一份，键前缀 `ai_fix_`）：
  `strings_ai_fixes_security.xml`、`_runtime.xml`、`_api.xml`（预留空）、`_tools.xml`、`_mcp.xml`、`_backup.xml`、`_ui.xml`。
- 共享 `strings_ai.xml`（中英）：仅补充高级选项帮助文本中的 `proxy`、`extraCaPem` 两个键说明。
- 新建源码：`app/src/main/java/com/sukisu/ultra/ai/AiBackdrop.kt`。

## 7. 静态核对结果（未编译 / 未运行测试）

| 检查 | 结果 |
|---|---|
| `strings_ai*.xml` XML 解析（values + zh-rCN） | 全部良构 |
| 中英文资源键集合对齐 | 861 ↔ 861，无缺键/多键（含新增 fix 文件） |
| 代码中 `R.string.ai_fix_*` 引用 vs 资源定义 | 26 个引用键全部存在；使用它们的文件均正确 import `com.sukisu.ultra.R` |
| `confirm(` 调用是否都带 `force=` | 全量扫描 AiTools + 工具组 + 测试：唯一命中 `AiTools.kt:1422`，经核对 `force=true, allowRemember=false` 在 1433-1434 行，无遗漏 |
| `AiHostDomains.isWritable` 实现方 | 唯一实现 `AiSettingsController.kt:85`；调用点 `SettingsToolGroup.kt:124` |
| `AiMcpSettings.save` 返回值变更影响 | 两处调用方都忽略返回值，Kotlin 兼容 |
| 文档残留 `ai/src` / `ai-api/` / `:ai:test` | 已清理（仅历史声明中作为说明出现） |
| 工作树 | 104 files changed（含此前已有未提交改动）；未 git commit |

## 8. 待构建验证清单（等用户明确说「可以构建」后执行）

> 用户已要求暂停一切构建/编译/测试，以下均**尚未运行**，当前所有「已修复」仅为静态代码层面的结论。

1. **编译检查（优先）**
   - 命令：`cd H:\sukisu\SukiSU-Ultra\manager && .\gradlew.bat :app:compileDebugKotlin :app:compileDebugUnitTestKotlin --console=plain`
   - 覆盖风险点：新 `AiBackdrop.kt` 类型/参数是否与 miuix blur 引擎签名一致（P3-26）；Miuix squircle 修饰符调用（P2-22）；`AiHostDomains.isWritable` 接口/实现（P3-7）；新资源键 `R.string.ai_fix_*`；`AiSessionStore.loadAsync` 等调用点（P2-7）；`AiMcpSettings.save` 返回类型（P3-17）；`ModuleFlashManager` 的 `AiWebVerifyingDns` 可见性（P2-1）。
2. **AI 单元测试**
   - 命令：`.\gradlew.bat :app:testDebugUnitTest --tests "com.sukisu.ultra.ai.*" --console=plain`
   - 期望：原有 348 用例 + 新增（3 个策略测试 31 用例 + API/安全/MCP/备份代理新增的用例）全部通过；重点看：`AiCommandGateTest`（行为有意收紧：mount remount/settings put/resetprop 等改 BLOCKED）、`AiWebUrlGuardTest`、`AiWebSearchTest`、`AiMcpImportTest`（skipped 文案格式变化）、`AiBackupCodecTest`、`AiSettingsEndpointTest`、`AiApiClientTest`、`AiAdvancedOptionsTest`、`AssistantGuideTest`、`AiPermissionsTest`。
   - 若纯 JVM 下 `AiSessionStore` 对象初始化触发异步迁移告警：将 `fileNameFor/sha256Hex/capTurns` 抽为顶层纯函数（测试侧不初始化 object）或引入 Robolectric。
3. **全量单测与打包**（费时，建议按偏好放 GitHub Actions）
   - `.\gradlew.bat :app:testDebugUnitTest --console=plain`
   - `.\gradlew.bat :app:assembleDebug`（或由 GitHub Actions 跑 `assembleRelease`，顺带验证 P2-18 proguard keep 对 release 反序列化的实际效果）
4. **真机/发布包回归重点**
   - P1-1：关闭「逐次确认」后 theme_set/extension_set/module_install 等仍弹卡；不可逆项不出现「本轮始终允许」。
   - P1-2/P1-3：旧版本升级后高级选项 JSON 不丢（明文迁移到加密）；恢复包含公网 http / 恶意 MCP / systemPrompt 的归档被拦截并在确认页列明细；系统自动备份产物不含 `ai_assistant.xml`。
   - P2-1/P2-4/P2-6/P2-7：网页抓取正常、私网 http 推理仍可用、公网 http 保存被拒；kmod custom 确认卡回显完整命令；长会话切换不卡主线程。
   - P2-9/P2-11：Ollama 流式工具调用分片正常；429 尊重 Retry-After；默认重试 1 次。
   - P2-13/P2-14/P3-20/P3-28：旧版 MCP 服务器可协商；跨站重定向不带自定义头；导入非法 header 被拒；端点 404 不反复重握手。
   - P3-13/P3-16/P3-24/P3-35：进程重建后重发附件（或弹失效提示）；提问卡 10 分钟超时；离屏动画暂停（如宿主接入后）；本地 MCP 超时取消及时返回。
   - UI 双主题（P2-20/21/22、P3-21/25）：Material 与 Miuix 两套主题目测 MCP 表单、空欢迎页、squircle 卡片/气泡、Miuix 语义色与无障碍描述。

## 9. 未验证 / 残留风险

- 上述全部改动**未经过编译器与测试运行验证**；任何语法/类型/签名/资源问题需在第 8 节构建时暴露。
- 保留/部分项：P1-4、P2-1、P2-4、P3-13、P3-23、P3-24、P3-27、P3-35 及 P2-19（用户指定）；各自理由见上表。
- 跨仓库/外部组件：ksud 内部 `%s/%a` 替换安全性（P2-6）、`DownloadManager` 直链下载 DNS（P2-1）、其他独立 OkHttp client 未接入新代理/自签 CA（P3-14）、RootShell 不响应中断的阻塞 IO（P3-35）。
- 本轮未运行真机/抓包验证（DNS 重绑定、GBK 解码、Ollama 分片、恢复回滚、Keystore 迁移降级等仍标「需真机复核」）。