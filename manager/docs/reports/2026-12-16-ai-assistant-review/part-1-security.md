# 分卷1 安全与权限边界审查

> 审查日期：2026-12-16
> 审查方式：只读静态审查（未编译、未装机、未运行）。所有结论均标注「已确认」（代码路径已逐行核对）或「未验证推测」（依赖运行环境/厂商行为，静态代码无法证实）。
> 审查对象：`H:\sukisu\SukiSU-Ultra\manager` 内 `app/src/main/java/com/sukisu/ultra/ai/`（含 `api/`、`host/`、`local/`），对应测试 `app/src/test/java/com/sukisu/ultra/ai/`，以及 AI 相关的 Manifest、备份规则、网络安全配置。
> 说明：任务说明里提到的 `docs/ai-integration.md` 中 `ai/`、`ai-api/` 模块路径已过时，实际代码全部在 `app` 模块下，本次按实际路径核对。

## 审查范围

### 1. 授权与能力门控
- `AiPermissions.kt`、`AiCapabilityRegistry.kt`、`AiEnvironmentScopes.kt`、`AiRuntime.kt`、`AiPermissionFingerprint.kt`、`AiToolGroup.kt`、`AiChatViewModel.kt`（授权/审批/root 临时授权链路）、`AiSettings.kt`（能力位落盘与默认值）。

### 2. 命令与执行边界
- `AiCommandGate.kt`、`AiCodeExecutor.kt`、`AiTools.kt`（`run_shell` 路径）、`host/ManagerAiHost.kt`（root shell 执行宿主）、`local/crypto/RootShell.kt`、`local/CoolapkCredentials.kt`（`execSu`），并用 Grep 扫了 AI 目录内全部 `ProcessBuilder` / `Runtime.exec` / `executeRootShell` / `RootShell.run` 调用点。

### 3. 密钥与敏感数据
- `AiSecureStore.kt`、`AiSettings.kt`、`AiSessionStore.kt`、`AiSearchSettings.kt`、`AiMcpSettings.kt`；备份链路 `host/AiBackupSecrets.kt`、`host/AiBackupCodec.kt`、`host/AiChatBackupSource.kt`、`host/AiSettingsBackupSource.kt`；`AiShareDialog.kt`、`AiShareImage.kt`；`res/xml/backup_rules.xml`、`res/xml/data_extraction_rules.xml`；`AndroidManifest.xml` 中 AI 相关组件。

### 4. 网络与 URL 边界
- `AiWebUrlGuard.kt`、`AiLocalNetwork.kt`、`AiWebSearch.kt`、`AiWebController.kt`、`AiMcpClient.kt`、`local/LocalMcpServer.kt`、`local/LocalMcpProtocol.kt`、`local/CoolapkHttpClient.kt`、`api/AiGithubUrls.kt`、`host/ModuleFlashGuards.kt`。

### 5. 本地凭据 / 加解密
- `local/crypto/`（`CoolapkAuth.kt`、`LibauthBlob.kt`、`Bcrypt.kt`、`DeviceCode.kt`、`RootShell.kt`）、`local/CoolapkCredentials.kt`、`local/CoolapkHttpClient.kt`。

### 扫描方法（举一反三）
- 全目录 Grep：`ProcessBuilder|Runtime.getRuntime|Runtime.exec|executeRootShell|RootShell.run|execSu`；`TrustManager|HostnameVerifier|checkServerTrusted|ALLOW_ALL`；`Authorization|Bearer`；`Log.`；`http://|scheme`；`SecureStore|prefs`；`key|token|secret|cookie`。
- 同类调用点逐一核对：root shell 共 5 个入口（`ManagerAiHost.executeRootShell`、`RootShell.run`、`CoolapkCredentials.execSu`、`DeviceCode.runRoot`、`LibauthBlob.runRootLines`）；凭据落盘共 3 个加密存储（`AiSecureStore` 承载 AI key / MCP / 搜索 / 内置 MCP token）；备份排除共 3 份 XML（`backup_rules.xml`、`data_extraction_rules.xml` 的 cloud-backup 与 device-transfer 两段）。

## 总体结论

整体安全姿态偏保守：能力位默认全部关闭、危险能力需显式风险确认；API Key / MCP 头 / 搜索 Key 走 Android Keystore 加密，备份归档默认脱敏且不含密钥；本机 MCP 只绑回环并带 Bearer 鉴权；TLS 全程使用系统默认信任链，未发现关闭证书校验或硬编码密钥。未发现可直接越权执行的 P0 漏洞。

主要问题集中在三处：一是专家模式自定义请求头里的凭据会明文落到普通偏好文件并被 Android 自动备份带走（绕过了 App 自有备份的脱敏链路）；二是网页抓取的 SSRF 校验存在 DNS 重绑定 TOCTOU 窗口；三是命令网关的硬拦截名单偏窄，部分危险命令只到「需人工确认」而非「硬拦截」。另有若干 P3 级加固项（嵌套包装深度、授权缓存指纹复校、IP 字面量解析等）。

本次为静态审查，未在真机上验证自动备份是否实际发生、DNS 重绑定是否可触发；标注「未验证」的项需要运行期复核。

## 发现清单（按严重度降序）

### P1-1 专家模式自定义请求头中的凭据明文落盘，并随 Android 自动备份外流（已确认代码路径，实际备份是否触发未验证）

- **严重度**：P1
- **标题**：`advancedOptionsJson` 内 `Authorization: Bearer …` 等凭据存于普通偏好文件，未被备份排除规则覆盖
- **file:line**：
  - `app/src/main/java/com/sukisu/ultra/ai/AiSettings.kt:482`（主偏好文件名 `ai_assistant`）、`:583-584`（普通 `prefs()`）、`:778`（`putString(KEY_ADVANCED_OPTIONS, config.advancedOptionsJson)`，写入普通偏好文件，非 `secretPrefs()`）
  - `app/src/main/java/com/sukisu/ultra/ai/AiApi.kt:1237-1241`（`applyCustomHeaders` 把专家模式 headers 原样加到请求）
  - `app/src/main/java/com/sukisu/ultra/ai/host/AiBackupCodec.kt:346-376`（`redactAdvancedOptions` 只在 App 自有备份归档里脱敏）
  - `app/src/main/res/xml/backup_rules.xml:63-65` 与 `data_extraction_rules.xml:35-37、86-88`（只排除 `ai_secrets.xml` / `ai_mcp.xml` / `ai_search.xml`，未排除承载 `advancedOptionsJson` 的 `ai_assistant.xml`）
- **问题**：专家模式允许用户在 `advancedOptionsJson.headers` 里塞自定义请求头，最典型就是 `Authorization: Bearer sk-…` 或 `X-API-Key: …`。这份 JSON 明文写进普通偏好文件（`ai_assistant.xml`）。App 自有备份（`AiBackupCodec`）在导出前会 `redactAdvancedOptions` 清空 headers，但 **Android Auto Backup / 换机传输是直接拷贝偏好文件 XML，不经过这份脱敏代码**；备份排除规则又没有把这份普通偏好文件排除，因此专家模式配的凭据会随云备份/换机离开本机。
- **证据 / 调用链**：
  1. 用户在专家模式填 `headers.Authorization = "Bearer sk-xxx"` → `AiSettings.save` → `AiSettings.kt:778` 明文写主偏好文件。
  2. 运行期 `AiApi.kt:1239` 读取并加到出站请求头。
  3. 自有备份导出走 `AiBackupCodec.redact`（`AiBackupCodec.kt:351`），headers 被清空；但系统自动备份按 `backup_rules.xml` / `data_extraction_rules.xml` 文件粒度拷贝 XML，主配置文件不在排除清单内，原始明文 XML 被带走。
- **影响**：在开启了云备份或换机传输的设备上，专家模式配置的 API Key / 令牌可被他人从备份恢复，等同账号凭据泄漏。仅当用户确实在专家模式 headers 里填了凭据、且备份开关开启时触发（条件性，但链路成立）。
- **修复建议**：
  1. 短期：把 `advancedOptionsJson` 整体迁入 `secretPrefs()`（与 `KEY_API_KEY` 同一路径，Keystore 加密）；或在备份排除规则里排除承载专家选项的主偏好文件。
  2. 中期：保存入口对 headers 做键名识别（`Authorization` / `X-API-Key` / `Cookie` / `token` 等），这类键强制进加密存储。
  3. 复核 `AiBackupCodec.redactAdvancedOptions` 只覆盖一层对象；嵌套结构里的凭据键需同样脱敏（见 P3-3）。
- **同类排查结果**：AI 目录内另有 `KEY_PROVIDERS`、`KEY_API_KEY` 已在 `secretPrefs()` 加密（`AiSettings.kt:721-723`）；`AiMcpSettings`、`AiSearchSettings` 同样走 `AiSecureStore`；未发现第二处把凭据写普通偏好文件的路径。
- **验证状态**：代码路径已确认；真机上自动备份是否实际拷贝该 XML、OEM 备份策略如何，**未验证**。

### P2-1 网页抓取 SSRF 校验存在 DNS 重绑定（TOCTOU）窗口（已确认代码缺口，可触发性未验证）

- **严重度**：P2
- **标题**：入口校验解析一次 DNS，HTTP 客户端连接时再次解析，未固定校验 IP
- **file:line**：`app/src/main/java/com/sukisu/ultra/ai/AiWebUrlGuard.kt:37-44`（`InetAddress.getAllByName(host)` 解析后校验地址，返回规范化 URL）；`AiWebSearch.kt:470-500`（`fetchHtml` 逐跳重定向校验）；`AiWebController.kt:171`（入口 `requireSafeUrl`）
- **问题**：`requireSafeUrl` 在校验阶段做一次 DNS 解析，确认解析结果不是回环/私网/链路本地/组播后放行；真正发起请求时 OkHttp 会重新解析域名。若目标域名配合 DNS 重绑定（先返回公网 IP 过校验，连接时再返回 `127.0.0.1` / `169.254.169.254` / 内网地址），第二次解析结果不再经过 `isForbiddenAddress`。校验与连接之间没有 IP 固定（pinning）或重解析复判。
- **证据 / 调用链**：
  - 校验：`AiWebUrlGuard.kt:39` `InetAddress.getAllByName(host)` → `:44` `addresses.none { isForbiddenAddress(it) }`。
  - 连接：`AiWebSearch.kt:485` `htmlClient.newCall(request).execute()`，客户端自行解析，未把校验通过的 IP 写死到请求。
  - 重定向：`AiWebSearch.kt:491` 每跳 `resolveRedirect` 复跑 `requireSafeUrl`，但每一跳都有同样的重绑定窗口。
- **影响**：模型被诱导抓取攻击者控制的域名时，可借此访问本机回环服务、内网设备或云元数据地址（`169.254.169.254`），属于 SSRF 残留面。
- **修复建议**：
  1. 校验通过后把解析到的公网 IP 固定下来，连接时直连该 IP（Host 头保留原域名），或在 `execute` 前对连接地址再跑一次 `isForbiddenAddress`。
  2. 对 `169.254.169.254`、`metadata.google.internal` 等云元数据入口显式加入拦截名单。
  3. 兜底：响应侧不回显内网探测结果，缩小信息泄露面。
- **同类排查结果**：`ModuleFlashGuards.kt:47-66` 对下载直链有同类公私网判定，但同样依赖请求前 DNS；`AiMcpClient.kt:663-675` 的 MCP 地址校验是配置态（用户自填），不经过模型，风险低。
- **验证状态**：代码缺口已确认；重绑定在真机网络环境下是否可被利用，**未验证**。

### P2-2 命令网关硬拦截名单偏窄：部分危险命令仅到「需人工确认」，未硬拦截（已确认）

- **严重度**：P2
- **标题**：`chown` / `setprop` / `resetprop -n/-p` / `mount remount` / `settings put` / `pm grant` / `input` / `appops` / `kill` / `truncate` 等未进 BLOCKED 名单
- **file:line**：`app/src/main/java/com/sukisu/ultra/ai/AiCommandGate.kt:130`（`commandDanger` 危险规则集）、`:47-91`（`classify` 分级）；`AiTools.kt:1232-1252`（非 BLOCKED 走人工确认卡）
- **问题**：BLOCKED 名单覆盖了 `mkfs/format/wipe`、`dd` 写块设备、`rm` 删关键分区、`find -delete/-exec`、`chmod 777` 根目录、`setenforce 0`、`pm/cmd uninstall` 系统包、强制 `reboot -f`，但下列同样会改设备状态或提权的命令未被识别为硬拦截，命中后只落到 `NEEDS_APPROVAL`（人工确认）：
  - `chown -R` 改系统文件属主；`setprop` / `resetprop -n/-p` 写属性；`mount -o remount,rw` 重挂系统分区；`settings put` 改系统设置；`pm grant` 授权限；`input` 注入触控按键；`appops` 改应用 ops；`kill -9`；`truncate` / `shred`；`iptables` 改防火墙；`toybox` / `busybox` 包装的同类命令（`stripMultiplexers` 只剥一层，内层危险名仍需规则覆盖）。
- **证据 / 调用链**：`dangerReason` → `commandDanger` 未命中 → `classify` 第 5 步（`AiCommandGate.kt:91`）返回 `NEEDS_APPROVAL` → `AiTools.kt:1239` 弹确认卡。即这些命令不会被网关直接拒绝，依赖用户在确认卡上识别命令内容。
- **影响**：用户在确认卡上看错/误点时，这些命令可以拿到 root 执行；当前仍有人工确认兜底，未达 P1，但属于纵深防御缺口。
- **修复建议**：
  1. 扩充 `commandDanger` 黑名单：把提权/改分区/改安全策略类命令纳入 BLOCKED，其余保留确认。
  2. 对 `toybox` / `busybox` 包装递归剥壳后再判内层命令名（现 `stripMultiplexers` 只剥一层）。
  3. 对 `resetprop` 的写旗标（`-n` / `-p`）在只读判定里收紧，与现有 `resetprop` 只读规则对齐。
- **同类排查结果**：`AiCodeExecutor.kt:46` 复用同一 `classify`，扩名单后两个入口同时受益；`run_shell` 与代码块执行共用同一闸门。
- **验证状态**：已确认（静态名单比对）。

### P2-3 只读白名单命令以 root 身份免确认读取任意应用私有数据（已确认，受 ROOT 能力位约束）

- **严重度**：P2
- **标题**：`cat/head/tail/grep/stat` 等只读命令不做路径限定，root 下可读其它应用私有目录
- **file:line**：`AiCommandGate.kt:271`（`segmentIsReadOnly`）、`:371`（只读分区白名单）；`AiTools.kt:1238`（ROOT 能力校验）、`:1252`（READ_ONLY 直接 `executeRootShell`，不弹确认）
- **问题**：只读白名单按命令名放行，不校验参数路径。`cat /data/data/com.coolapk.market/shared_prefs/...`、`grep secret /data/data/<其它包>/...` 这类命令被判为 READ_ONLY，在 ROOT 能力位开启后以 root 执行且不再弹确认卡。读取本身不写设备，但可以跨应用捞取凭据/隐私数据。
- **证据 / 调用链**：`segmentIsReadOnly` 命中 `cat` → `READ_ONLY` → `AiTools.kt:1238` `requirePermission(rootGranted || config.allowRootAccess, ROOT)` 通过后，`:1252` 直接执行；READ_ONLY 分支不进入 `:1239` 的确认卡。
- **影响**：开启 Root 能力后，模型可借只读命令遍历其它应用私有目录（含登录态、令牌）。ROOT 能力位默认关闭（见「已核对无问题项」），所以是条件性风险。
- **修复建议**：
  1. 只读命令增加路径域判断：访问 `/data/data/<非本应用包名>`、`/data/user/<id>/<非本应用>` 时降级为人工确认。
  2. 或在系统提示/工具结果里约束模型只读助手管理所需路径。
- **同类排查结果**：`DeviceCode.kt`、`LibauthBlob.kt`、`CoolapkCredentials.kt` 内部 root 命令的路径全部是常量或过白名单的包名（见 P2-3 同类排查与 P3-2），未把外部输入拼进 shell。
- **验证状态**：已确认。

### P3-1 命令包装层深度上限为 3，超限嵌套不再静态检查（已确认）

- **严重度**：P3
- **标题**：`sh -c` / `su -c` / `eval` 最多递归三层，更深嵌套绕过静态危险扫描
- **file:line**：`AiCommandGate.kt:44`（`MAX_WRAPPER_DEPTH = 3`）、`107-121`（`dangerReason` 递归）
- **问题**：嵌套超过三层时，内层命令不再进入危险规则扫描。外层命令名是 `sh`，不在只读白名单，因此不会被误判为 READ_ONLY，最终落到 `NEEDS_APPROVAL`；但本应 BLOCKED 的内层危险命令可能只到确认档，未被硬拦截。
- **影响**：降低网关硬拦截覆盖率，仍有人工确认兜底。
- **修复建议**：深度耗尽后保守降级为 `NEEDS_APPROVAL`（现状）或 BLOCKED；规则上把深层嵌套整体按不可信处理。
- **验证状态**：已确认。

### P3-2 「本轮始终允许」缓存授权命中时未复校权限指纹（已确认，作用域仅限本次请求）

- **严重度**：P3
- **标题**：`autoApprovedGrants` 命中不重新比对 `AiPermissionFingerprint`
- **file:line**：`AiChatViewModel.kt:2103-2106`（缓存命中直接 `return true`）；`AiChatViewModel.kt:1836-1843`（审批回调时才比对指纹）；`AiPermissionFingerprint.kt:15-43`
- **问题**：审批弹出时会在回调里复校指纹（`1840-1841`）；但「始终允许」写入 `autoApprovedGrants` 后，同请求内后续同类工具直接命中缓存（`2106`），不再复校指纹。若本轮审批通过后、后续工具调用前用户关掉了某个权限开关，缓存授权不会随之作废。
- **影响**：缓存按请求生命周期清空（`AiChatViewModel.kt:1516`），不跨请求持久化；窗口窄、影响有限。
- **修复建议**：缓存命中时同样比对一次 `AiPermissionFingerprint.of(AiSettings.load())`，指纹变化则作废缓存重新走确认。
- **验证状态**：已确认。

### P3-3 备份归档脱敏只覆盖一层 JSON，嵌套凭据键未剥离（已确认）

- **严重度**：P3
- **标题**：`redactAdvancedOptions` 对 `headers` / `extraBody` 只做一层处理
- **file:line**：`app/src/main/java/com/sukisu/ultra/ai/host/AiBackupCodec.kt:360-376`
- **问题**：`headers` 的值清空、`extraBody` 按键名剔除凭据；若 `extraBody` 里嵌套了一层对象、对象内再放 `token` / `authorization` 类键，当前实现不会递归到内层。解析失败整体丢空（保守方向正确）。
- **影响**：仅影响 App 自有备份归档，且依赖用户在专家选项里塞了嵌套凭据；风险低。
- **修复建议**：脱敏逻辑改为递归遍历，凭据键名（`CREDENTIAL_MARKERS`）在任意层级命中即清空/剔除。
- **验证状态**：已确认。

### P3-4 网页 URL 校验未覆盖十进制/八进制/十六进制 IP 字面量（已确认）

- **严重度**：P3
- **标题**：`AiWebUrlGuard` 只按主机名字面量判私网，未像 `ModuleFlashGuards` 那样解析 inet_aton 多写法
- **file:line**：`AiWebUrlGuard.kt:33-44`；对照 `host/ModuleFlashGuards.kt:68-97`（`parseIpv4` 支持十进制/八进制/十六进制）
- **问题**：`http://2130706433`（127.0.0.1 十进制）、`0x7f000001` 这类写法，URI.host 不是点分四段，`isForbiddenHostname` 与地址解析前的主机名判断识别不到；部分写法会在 `getAllByName` 阶段抛 UnknownHostException 被挡掉，但口径不一致，存在漏判可能。
- **影响**：SSRF 防护口径不统一，具体哪些写法被 Java 解析接受需运行期验证。
- **修复建议**：复用/下沉 `ModuleFlashGuards` 的 IP 多写法解析到 URL 校验层，统一公私网判定。
- **验证状态**：解析行为**未验证**，静态代码已确认两处实现口径不一致。

### P3-5 聊天记录导出可能夹带用户自行粘贴的敏感信息（已确认，用户主动行为）

- **严重度**：P3
- **标题**：会话备份正文为用户聊天内容，不做内容脱敏
- **file:line**：`host/AiChatBackupSource.kt:187-191`（导出 `sessions` + `history` 原文）；`AiSessionStore.kt`（会话落盘）
- **问题**：用户若在对话里粘贴过 Cookie、密码、令牌，这些文本会进会话存档。自动备份规则已把 `ai_sessions/` 与 `ai_sessions.xml` 排除（`backup_rules.xml:73-74`、`data_extraction_rules.xml:39-40、90-91`），但 App 自有的「导出聊天备份」仍会原样带上。
- **影响**：属于用户主动导出，需用户自行判断；不构成默认泄漏。
- **修复建议**：导出前提示「对话中可能包含敏感信息」；可选提供凭据键值正则脱敏选项。
- **验证状态**：已确认。

### P3-6 全局允许明文流量，且显式 `http://` 公网端点会被保留（已确认，触发依赖用户配置）

- **严重度**：P3
- **标题**：`network_security_config.xml` 全局 `cleartextTrafficPermitted="true"`，专家/自定义端点可走明文
- **file:line**：`app/src/main/res/xml/network_security_config.xml:5`（`<base-config cleartextTrafficPermitted="true" />`）；`AndroidManifest.xml:67`（引用该配置）；`AiSettings.kt:930-934`（用户显式写的 `http://` 不被改写为 https）
- **问题**：为兼容本地推理服务（Ollama / LM Studio / 局域网自建），全局放开了明文流量；代码侧只对「裸地址」按公网/内网补协议，用户若在自定义端点里直接写 `http://公网域名`，该配置会被原样保留，模型 API Key 与对话内容就可能走明文链路。
- **影响**：中间人可在不可信网络上读取请求凭据与对话；前提是用户确实配置了公网 http 端点，默认内置端点不受影响。
- **修复建议**：按域名做差异化配置——只给回环/私网网段放开明文（`<domain-config>` 限定 `127.0.0.1`、`localhost`、RFC1918、`::1`），公网域名强制 https；或在端点保存时对公网 http 给出明确警告/二次确认。
- **同类排查结果**：MCP 客户端（`AiMcpClient.kt:663-675`）已把非回环/非私网（调试包）的 http 拒绝掉；酷安图片下载强制 https；只有主聊天端点与全局配置是宽口径。
- **验证状态**：已确认。

## 已核对无问题项

### 授权与能力门控
- **危险能力默认关闭**：`AiCapabilityRegistry.kt` 中 ROOT / SUPERUSER / 各 WRITE / MODULE_FLASH / BACKUP 等规格 `default = false`（`85-86、96、108、119、157、175、193、212、231、249、266、278、290、307、318、331、343、355、367`）；仅 THEME_READ（`129`）、WEB（`142`）、THEME_STORE_READ（`276`）三个只读能力默认 true，与 `AiSettings.kt:637-639、656` 的读取默认值一致。
- **先能力后执行**：各工具经 `AiToolGroup.requireCapability` / `requireRoot`（`AiToolGroup.kt:45-54`）校验；`run_shell` 在起进程前先 `requirePermission(..., ROOT)`（`AiTools.kt:1238`），不存在「先执行后校验」。
- **root 临时授权按请求隔离**：`rootGrantedForRequest` 在每次用户请求开始时清零（`AiChatViewModel.kt:1516` 附近），单次授权不串到下一轮；ROOT 能力位与临时授权都在 `requireRoot` 口径内。
- **审批指纹**：`AiPermissionFingerprint.of` 覆盖全部能力位与特性子集（`AiPermissionFingerprint.kt:15-43`）；审批等待期间改开关会复校指纹（`AiChatViewModel.kt:1840-1841`）。授权格 `grantKey` 区分工具级与专题级 scope（`AiTools.kt:23-45`）；`run_shell` 强制 `allowRemember = false`（`AiTools.kt:1248`），不会被「始终允许」自动放行。
- **并发**：审批/deferred 单挂在 `approvalDeferred` / `rootRequestDeferred`（`AiChatViewModel.kt:2078-2116`），授权集合为请求内内存态；未发现跨工具串用同一授权格的路径。

### 命令与执行边界
- **超时与截断**：`ManagerAiHost.kt:74-108` root 命令 60s 超时、输出 20_000 字符截断；`AiCodeExecutor.kt:14-16、66-78` 同口径；`RootShell.kt:19、76-121` 25s 超时强杀、丢弃半截输出；`CoolapkCredentials.kt:722-736` 超时强杀、非零退出返回 null。
- **反作弊红线**：`AiCommandGate.isAntiCheatRequest`（`329-339`）在 `run_shell` 与代码块入口先于执行拦截（`AiTools.kt:1226-1230`、`AiCodeExecutor.kt:41-43`）。
- **动态展开扫描**：`$()`、`${}`、反引号、进程替换在静态分词前单独过危险规则（`AiCommandGate.kt:62-67、503-567`）；发现展开时白名单整体失效、降级确认。
- **固定路径 root 命令**：`DeviceCode.kt:15、117、121`、`LibauthBlob.kt:40、388-391`、`CoolapkCredentials.kt:111-112、583、606-627` 命令路径为常量；包名/文件名复用 `SAFE_SHELL_SEGMENT = ^[A-Za-z0-9._]+$` 白名单（`CoolapkCredentials.kt:606、621-627`），未发现外部输入拼接进 shell 字符串。

### 密钥与敏感数据
- **加密存储**：`AiSecureStore.kt` 使用 Android Keystore AES-256/GCM、随机 12 字节 IV、128 位 GCM tag（`35-37、97-113、119-129`）；保存硬失败、不回退明文（`69-79`）；明文迁移一次性读出后加密回写（`52-58、85-89`）；进程内缓存上限 32 条（`38、47-50`）。
- **落盘范围**：模型 API Key 与 providers 列表在 `ai_secrets.xml`（`AiSettings.kt:502、587、722`）；MCP 服务器/请求头在 `ai_mcp.xml`（`AiMcpSettings.kt:56、96、134`）；搜索 Key 在 `ai_search.xml`（`AiSearchSettings.kt:133、204`）；内置 MCP token 在 `ai_mcp_local.xml`（`LocalMcpServer.kt:61-62、361-363`）。
- **备份排除**：`backup_rules.xml` 与 `data_extraction_rules.xml` 的 cloud-backup、device-transfer 两段均排除 `ai_secrets.xml`、`ai_mcp.xml`、`ai_search.xml`、`ai_mcp_local.xml`、`coolapk_mcp.xml`、`ai_sessions/`、`ai_sessions.xml`、`coolapk_auth_blob.bin(.meta/.tmp)`（`data_extraction_rules.xml:30-43、81-93`）。
- **自有备份脱敏**：`AiBackupCodec.kt:346-392` 导出前清空 `apiKey`、providers key、MCP headers、专家选项 headers/extraBody 凭据键；恢复时空值回填本机现有凭据，不覆盖删除（`170-219`）；`AiBackupSecrets.kt:22-24` 密钥随备份导出默认关闭，且该开关本身不进归档。
- **日志脱敏**：AI 目录内 `Log` 仅打印键名/状态码/异常类名，未发现打印 Key、Token、Cookie 值的语句（Grep `Log.*(key|token|secret|password|auth|cookie)` 命中均为键名或状态文案）；`CoolapkCredentials.kt:178-194` 诊断摘要经 `redactSecrets` 对 SESSID/uid/token/username/cookie/SHUZILM 打码。
- **分享链路**：`AiShareDialog.kt`、`AiShareImage.kt` 只渲染对话正文与表格，不渲染请求头/凭据；未发现把 Key 带进分享图。

### 网络与 URL 边界
- **TLS 默认信任链**：全 AI 目录 Grep 未发现 `TrustManager` / `HostnameVerifier` / `checkServerTrusted` / `ALLOW_ALL` 覆盖；OkHttp 均走系统默认证书校验（`AiApi.kt`、`AiWebController.kt:82-85`、`AiWebSearch.kt:141`、`CoolapkHttpClient.kt:141-148`、`AiMcpClient.kt`）。
- **网页 URL scheme 与内网拦截**：`AiWebUrlGuard.kt:20-46` 只放行 http/https，挡回环/私网/链路本地/组播/CGNAT；`file` / `content` / `javascript` 等 scheme 不在白名单；重定向逐跳 `resolveRedirect` 复校（`AiWebUrlGuard.kt:49-53`、`AiWebSearch.kt:471-491`，`followRedirects(false)` + `followSslRedirects(false)`）。
- **本地 MCP 服务**：`LocalMcpServer.kt:56` 只绑 `127.0.0.1`；token 由 `SecureRandom` 生成、加密落盘（`83、362-363`）；`MessageDigest.isEqual` 常量时间比较（`370-377`）；鉴权在读请求体之前（`308-318`）；body/单行/请求头字节上限、连接数上限、头读取超时齐备（`66-78、334-342`）。
- **远端 MCP 客户端校验**：`AiMcpClient.kt:663-675` 只放行 https；http 仅回环或（调试包）私网；正式包私网 http 拒绝。
- **酷安客户端**：`CoolapkHttpClient.kt:270-273、1117-1127` 只接受相对路径，避免把 Cookie/设备码发到任意 host；图片下载 https + 域名白名单（`1179-1189`）；无 TLS 关闭；token 仅内存缓存、代际失效（`176-183、240-245、729-772`）。
- **GitHub 地址校验**：`AiGithubUrls.kt:11-33` 只认 https、github.com、443 端口，拒绝 userInfo/query/fragment 与路径穿越段；`AiWebController.kt:254-256` 调用方固定 `api.github.com`。

### 本地凭据 / 加解密
- **无硬编码密钥**：Grep `sk-`、`apiKey="`、`password="`、`secret="` 未发现字面量凭据；`CoolapkAuth.kt` 内常量为版本号/包名/bcrypt cost 与协议算法常量，不是密钥。
- **盐值/随机数**：`Bcrypt.kt` 盐由协议规定的时间戳+MD5 派生（复刻上游 V3 签名协议，不引入随机口令）；`LocalMcpServer` 唯一需要密码学随机的 token 用 `SecureRandom`；未发现 `java.util.Random` 用于安全凭据。
- **凭据不落日志**：酷安登录态解析（`CoolapkCredentials.kt`）仅在内存拼装 Cookie/Token，诊断输出走 `redactSecrets`；设备码读取经 root 但命令路径固定。
- **blob 签名材料**：`LibauthBlob.kt` 落盘前 `restrictToSelf` 收紧到本应用可读（`367-375`），并已列入备份排除；内存缓存与 APK 身份绑定，换机/升级自动作废（`272-307`）。

### Manifest / 组件
- `ModuleFlashService`（`AndroidManifest.xml:322-324`）`exported="false"`；AI 目录内未发现导出的 Service / Receiver / Provider；其它 exported=true 的 Activity 为既有页面，不在本次 AI 分区范围内。

## 未覆盖 / 残留风险

1. **运行期行为未验证**：本次未编译、未装机、未抓包。自动备份是否实际拷贝 `ai_assistant.xml`、DNS 重绑定在当前网络是否可触发、各 OEM 换机传输的实际拷贝范围，均需真机复核。
2. **App 自有备份之外的备份后端**：WebDAV / 网盘备份链路在 `AiBackupController.kt`，本次只核对了 AI 归档序列化层的脱敏；备份后端的传输加密与服务端存储未在本分区展开。
3. **宿主控制器深层逻辑**：`host/` 下刷入、模块操作、代理、维护等控制器的 root 调用只抽查了闸门与超时口径，未逐条复核每个参数拼接；本分区聚焦命令边界与凭据，具体动作级授权建议在功能分卷中复核。
4. **非 AI 目录**：全局 `network_security_config.xml` 的 `cleartextTrafficPermitted="true"`（`5`）是全 App 配置；P3-6 只从 AI 助手端点角度评估，其它模块的明文流量面不在本分区结论内。
5. **第三方库**：OkHttp / Kotlinx Serialization / 加密库本身的已知漏洞未做版本比对。
6. **测试覆盖**：现有测试已覆盖命令网关（`AiCommandGateTest`）、指纹（`AiPermissionFingerprintTest`）、能力契约（`AiCapabilityContractTest`）、URL 守卫（`AiWebUrlGuardTest`）、MCP 鉴权（`AiMcpAuthTest`）、备份脱敏（`AiBackupCodecTest`）；P2-1 的 DNS 重绑定、P3-4 的 IP 多写法解析暂无对应用例，建议补测。
