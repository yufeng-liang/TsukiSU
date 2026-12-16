# 分卷2 工具层与能力契约审查

> 只读审查，未修改任何源码。审查时间：2026-12-16。
> 仓库：`H:\sukisu\SukiSU-Ultra\manager`；AI 代码：`app/src/main/java/com/sukisu/ultra/ai/`。
> 依据：`docs/ai-integration.md`（四层契约：能力登记表 → 工具组 → 宿主 SPI/Controller → 页面目录）、`manager/AGENTS.md` 第 5 节。

## 审查范围

- 存量工具大文件：`AiTools.kt`（约 16 万字符）。
- 工具组：`BackupToolGroup`、`PackageRenameToolGroup`、`ModuleOpsToolGroup`、`KmodToolGroup`、`ProxyToolGroup`、`MaintenanceToolGroup`、`SettingsToolGroup`、`ThemeStoreToolGroup`、`ModuleFlashToolGroup`、`McpToolGroup`，以及 `AiToolGroup.kt`、`AiToolArguments.kt`、`AiToolGroups` 注册表。
- 宿主实现：`host/` 下各 `*Controller.kt`、`AiManagerData.kt`、`ManagerAiHost.kt`、`AiFeatureCatalog.kt` 工具分发部分，以及 `ModuleFlashGuards` / `ModuleFlashManager` / `ModuleFlashScanner` / `ModuleFlashService` 异步刷入链路。
- 交叉检查：`AiCapabilityRegistry.kt` 能力与工具/页面的对应关系。

核对口径（对照 `ai-integration.md` §4.2）：每个写/危险工具应满足 **先 `requireCapability` → 再 `requireRoot` → 再 `confirm(force=true)`**，拒绝时返回 `denied()`；参数非法要报错而非静默成功；返回文本不得误导模型。

## 总体结论

1. 新建的 10 个工具组授权链路总体规范：能力门 → root → 强制确认卡的顺序一致，拒绝返回标准话术；目标按已安装列表/白名单解析，未发现任意包名、任意 ID 越权；刷入链路有并发互斥、超时兜底、取消上抛和残留清理防护。
2. 主要问题集中在**存量 `AiTools.kt` 的写操作**：14 个改主题/扩展/卸载/装模块的分支确认卡都没带 `force=true`，在用户关闭「逐次确认」后会被静默跳过，违背契约 §4.2；这是本批唯一的契约级（P1）系统性偏差。
3. 能力登记表与 21 个 `AiCapability` 枚举一一对应，每个能力都有工具引用，未发现悬空能力或「危险工具未挂能力」；但 `WEB`、`THEME`、`EXTENSIONS` 三项在页面目录 `AiFeatureCatalog` 中未见对应条目，需对照豁免清单确认是豁免还是漏登记。
4. 本卷为静态阅读结论，未跑编译/契约测试；宿主侧 root 命令拼接、内核模块加载链路未深入复核，相关条目已标注「未验证」。

## 发现清单（按严重度降序）

### P1-1 存量 `AiTools.kt` 写/危险工具确认卡未带 `force=true`，可被「关闭逐次确认」绕过

- **状态**：已确认（代码直读）。
- **位置**：`app/src/main/java/com/sukisu/ultra/ai/AiTools.kt:2350-2360`（`confirm` 帮助函数定义）；受影响分支见下方清单。
- **问题**：`confirm` 的默认形参 `force: Boolean = false`，短路逻辑为 `(!config.requireConfirmation && !force) || approve(...)`。当用户在设置里关掉逐次确认（`requireConfirmation=false`）且调用处没传 `force=true` 时，确认卡直接被跳过、操作继续执行。契约 §4.2 要求「写操作一律 `confirm(force=true)`」。
- **证据摘录**：
  ```kotlin
  // AiTools.kt:2350-2360
  private suspend fun confirm(
      config: AiConfig,
      approve: suspend (AiApprovalRequest) -> Boolean,
      tool: String,
      title: String,
      detail: String,
      force: Boolean = false,
      allowRemember: Boolean = true,
      scope: String = "",
  ): Boolean = (!config.requireConfirmation && !force) ||
      approve(AiApprovalRequest(tool, title, detail, allowRemember, scope))
  ```
- **同根因受影响分支（逐一核对，均未传 `force`）**：

  | # | 工具名 | 行号 | 动作性质 |
  | --- | --- | --- | --- |
  | 1 | `theme_set` | `AiTools.kt:663` | 写主题外观 |
  | 2 | `theme_reset_appearance` | `:676` | 重置外观（写） |
  | 3 | `custom_text_reset_all` | `:689`（调用体 `:690-693`） | 清空自定义文案（写） |
  | 4 | `clear_theme_image` | `:706` | 清除主题图片（写） |
  | 5 | `custom_text_set` | `:740` | 写自定义文案 |
  | 6 | `extension_set` | `:755` | 扩展开关（写 + root） |
  | 7 | `version_spoof_set` | `:779` | 版本伪装（写 + root） |
  | 8 | `cpu_spoof_set` | `:791` | CPU 伪装（写 + root） |
  | 9 | `umount_action` | `:810` | 卸载挂载（写 + root） |
  | 10 | `dynamic_manager_action` | `:840` | 动态管理器（写 + root） |
  | 11 | `susfs_set` | `:932` | SuSFS 运行时（写 + root） |
  | 12 | `susfs_config_set` | `:975` | SuSFS 配置（写 + root） |
  | 13 | `module_install` | `:1008` | 安装模块（写 + root，不可逆） |
  | 14 | `module_install_github` | `:1032` | GitHub 资产安装（写 + root，不可逆） |

- **对照（已正确带 `force=true` 的位置）**：超级用户三工具 `:587` / `:619` / `:642`；KPM 写 `:902`；专栏 `reboot` `:1163`、`rollback` `:1181`、`mark_done` `:1204`；新工具组全部写操作。
- **影响**：用户一旦关闭逐次确认，上述主题/扩展/卸载/装模块动作不再弹卡即可执行；能力开关仍在，但确认兜底被绕过，高危动作（模块安装、伪装改写、umount）缺最后一道人工确认。
- **修复建议**：
  1. 14 个分支的 `confirm(...)` 补 `force = true`；
  2. 不可逆/影响内核与设备的项（`module_install`、`module_install_github`、`extension_set`、`version_spoof_set`、`cpu_spoof_set`、`umount_action`、`dynamic_manager_action`、`susfs_*`）同时设 `allowRemember = false`，与新工具组口径一致；
  3. 后续不要再往 `AiTools.kt` 的 `when` 加写分支，按 §4.2 落到新工具组。

### P2-2 专栏 `select_tier` 写偏好既无能力门也无确认卡

- **状态**：已确认。
- **位置**：`AiTools.kt:1073-1079`。
- **问题**：`select_tier` 动作仅校验档位在索引中存在，随后直接 `column.selectTier(...)`；既没有 `requirePermission`/能力门，也没有确认卡。同工具组内 `run_step`/`reboot`/`rollback` 都过了能力门 + 强制确认，`select_tier` 口径不一致。
- **证据摘录**：
  ```kotlin
  "select_tier" -> {
      val tier = args.requiredString("tier").trim()
      AiColumnController.validateTier(columnId, topicId, tier)?.let { return it }
      column.selectTier(columnId, topicId, tier)
  }
  ```
- **影响**：模型可单方面改写用户在专栏/专题下选中的档位偏好（持久写）；虽可逆，但与其它写操作「先确认再落盘」的契约不符。
- **修复建议**：为 `select_tier` 补确认卡（至少 `force=true`，scope 锁 `columnId/topicId`）；若该偏好归属专栏能力，补对应能力门。

### P2-3 kmod `custom` 方法命令为自由 shell 命令，工具层未做转义/白名单（部分未验证）

- **状态**：工具层已确认；宿主/启动脚本拼接方式**未验证**。
- **位置**：`KmodToolGroup.kt:145`、`:178`（install）、`:188`、`:215`（update）；控制器 `AiKernelModuleController` 持久化 `command`。
- **问题**：`method=custom` 时 `command` 由模型生成，工具层只收字符串，不做命令白名单、不做转义；该命令最终随启动以 root 加载内核模块。与设置页 UI 同口径（UI 也允许自定义命令），但 AI 面把命令内容交给模型生成，扩大了暴露面。
- **影响**：若命令在宿主侧/启动脚本里被直接拼进 root shell，模型构造的命令可注入任意 root 操作；当前仍需用户确认，确认卡正文是否完整展示该命令需复核。
- **修复建议**：
  1. 复核内核模块加载链路：`command` 是否经 `shellQuote` 或模板占位 `%s`/`%a` 替换，而非直接拼命令行；
  2. 确认卡正文必须回显完整自定义命令；
  3. 工具层对命令中的危险分隔符（`;`、`|`、`&&`、`$()`、反引号等）给出告警或拒绝。

### P2-4 页面目录 `AiFeatureCatalog` 能力覆盖不全：`WEB` / `THEME` / `EXTENSIONS` 未见条目（需对照豁免清单）

- **状态**：已确认目录引用缺失；是否由豁免名单覆盖**未验证**。
- **位置**：`host/AiFeatureCatalog.kt`。
- **问题**：人工 grep 目录中 `capability = AiCapability.*` 的去重结果为：`BACKUP, EXTENSION_DATA, MAINTENANCE, MODULE_DATA, MODULE_FLASH, MODULE_OPS, MODULES, PACKAGE_RENAME, PROXY, SETTINGS, SUPERUSER, SUPERUSER_ROOT, SUPERUSER_SWITCH, SUPERUSER_TEMP_ROOT, THEME_READ, THEME_STORE_READ, THEME_STORE_WRITE`；枚举中另有 `WEB`、`THEME`、`EXTENSIONS` 三项在目录里没有对应页面条目。
- **影响**：用户问「主题设置 / 扩展设置在哪」时，目录可能给不出导航入口；模型只能凭提示词泛答。需确认这三项是按 §8.3 页面目录豁免登记，还是漏登记。
- **修复建议**：对照 `ai-integration.md` §8.3 豁免名单与 `exemptCapabilities`，逐项标注「豁免（代表条目）」或补登记条目。

### P3-5 `settings_write` 工具描述的 root 口径与实现不一致

- **状态**：已确认。
- **位置**：`SettingsToolGroup.kt:54-55`（spec 描述）对照 `:119`（实现）。
- **问题**：spec 写 "Needs the settings capability and root"，但实现只在键为 `builtin_zygisk` 时才 `requireRoot()`；其余键是普通 SharedPreferences 读写，不要 root。
- **影响**：模型可能误判「无 root 时所有设置写都不可用」，对普通偏好操作也去索要 root；文案误导。
- **修复建议**：改描述为「仅 `builtin_zygisk` 需要 root，其余为普通偏好写入」。

### P3-6 `settings_write` 未知键判定依赖宿主返回文案字符串匹配，属脆弱耦合

- **状态**：已确认。
- **位置**：`SettingsToolGroup.kt:122-123`。
- **问题**：是否为未知键，靠读一次快照后匹配 `startsWith("Error:")` 或 `contains("not a writable setting")` 判断；宿主一旦改文案、改返回结构，这道早退校验就静默失效。
- **证据摘录**：
  ```kotlin
  val snapshot = service.read(listOf(key))
  if (snapshot.startsWith("Error:") || snapshot.contains("not a writable setting")) return snapshot
  ```
- **影响**：非法键可能落到确认卡甚至写入路径；报错文案漂移时不易察觉。
- **修复建议**：契约层返回结构化结果（如 `isUnknownKey: Boolean` / 错误枚举），工具层据此判断，不靠自然语言文案匹配。

### P3-7 模块仓库安装无 SHA-256 校验（与 UI 同口径的已知取舍）

- **状态**：已确认；为既有设计取舍，非新引入缺陷。
- **位置**：`host/AiModuleController.kt:30-35`（注释）、`:81-146`（`install`）。
- **问题**：注册表详情文档不携带摘要，从模块源下载的 ZIP 不做哈希校验；GitHub 资产在发布了 SHA-256 时才校验（`:161-184`）。
- **影响**：第三方源模块包的完整性依赖下载通道；供应链风险高于有摘要的资产。
- **修复建议**：工具返回文案持续明示「注册表来源未做哈希校验」；后续在仓库索引侧补 digest 字段，下载路径补齐校验。

### P3-8 刷入本地路径由模型提供，静态扫描可被伪装绕过（设计已声明的残留风险）

- **状态**：已确认；扫描器自述不兜底，属残留风险。
- **位置**：`host/ModuleFlashScanner.kt:120-128`（`wanted` 后缀/目录规则）；`ModuleFlashManager` 本地路径入口。
- **问题**：扫描只认 `.sh/.prop/.rc` 与 `bin/`、`system/bin/` 下无后缀条目；藏在其它后缀、二进制伪装或脚本内嵌的 `./bin/xxx` 可能绕过。扫描器注释明确「只做静态扫描，不承诺识别所有恶意代码」，确认卡仍保留风险说明。
- **影响**：静态预检是辅助信息，不能当作安全背书；模型不得据此向用户承诺「已查杀」。
- **修复建议**：维持现有确认卡风险说明；可在扫描器里补 `customize.sh` 调用的相对路径条目（如 `bin/` 之外的可执行引用），降低漏网面。

## 已核对无问题项

### 能力登记表 ↔ 枚举 ↔ 工具引用

- `AiCapability` 枚举 21 项（`AiTools.kt:51-73`）与 `AiCapabilityRegistry` 21 条登记（`AiCapabilityRegistry.kt:75-369`）一一对应；`of()` 对缺失项直接 `error()`。
- 每个能力都有工具/分支引用，未发现「登记了但没人用」的悬空能力，也未发现「危险工具没挂能力」。
- `suggest_setting` 只放低风险可撤回开关（`inSuggestWhitelist`），`AiTools.kt:1473-1475` 用 `SETTING_TOGGLES` 白名单拦截未知键，确认卡 `force=true`、`allowRemember=false`（`:1479-1488`）。

### 新工具组授权链路

- 顺序一致：先 `requireCapability(...)` → 后 `requireRoot()` → 再 `confirm(...)`；拒绝返回 `context.denied()`。
- `ModuleOpsToolGroup`：读详情/查更新走 `MODULE_DATA`，启用/卸载/执行脚本走 `MODULE_OPS`；卸载、执行脚本 `allowRemember=false`，启用/可逆操作保留记住。
- `KmodToolGroup`：`kmod_list` 走 `MODULE_DATA`，其余写走 `MODULE_OPS`；方法/启动阶段枚举校验，非法值在弹卡前返回。
- `ProxyToolGroup`：只读不弹卡；`set_mode`/`refresh` `force=true`、`allowRemember=false`；`pinned` 缺 `pinned_id` 早退。
- `MaintenanceToolGroup`：模块名规范化后做字符集/长度/字节上限校验；黑名单整表替换、写入前后校验，控制器有备份与失败回滚。
- `SettingsToolGroup`：键白名单在控制器；fps/speed 做枚举与区间钳制，NaN 拒绝。
- `ThemeStoreToolGroup`：读 `THEME_STORE_READ`，五个写动作 `THEME_STORE_WRITE`，全部 `force=true`、`allowRemember=false`，scope 带主题 id/版本/作者/方向。
- `ModuleFlashToolGroup`：`repo` 路径先解析出具体包（真名/id/来源/版本/主机/体积）再弹卡，避免盲签；`uninstall`/`reboot`/`local`/`url` 均 `force=true`、`allowRemember=false`；`status` 只读。
- `PackageRenameToolGroup`：弹卡前做包名语法预检（段数/字符集/长度/保留前缀），控制器再做权威校验；`force=true`、`allowRemember=false`。
- `BackupToolGroup`：只读概览/列举走能力 + 按需 root；导入/自动开关配置 `force=true`。

### 宿主控制器与刷入链路

- 目标解析均基于已安装列表/白名单：超级用户 `resolveTarget` 排除管理器自身 profile、特殊/UID 守卫、写后回读；模块操作按已安装模块匹配；代理节点按列表校验；主题 id 走正则 `^[a-z0-9][a-z0-9-]{0,63}$`。未发现任意包名/ID 越权。
- 刷入并发：管理器对任务槽位互斥，重复/在跑任务被拒并回传原因；`await` 有 30 分钟超时，超时返回「仍在运行」而非失败；`CancellationException` 继续上抛，不被折成普通工具结果。
- 残留卸载按 `moduleIdSafe` 做路径穿越防护；刷入结束态回收前台服务、`stopSelf()`，不挂残留通知。
- 超级用户三工具能力门 + `force=true` 确认；root shell 调用经命令门禁（`AiCommandGate`）分类：BLOCKED 硬拦、NEEDS_APPROVAL 强制确认、只读放行。
- 参数解析 `AiToolArguments.kt`：必填字符串/布尔/整型缺失或非法均抛 `IllegalArgumentException`；数组元素不认也抛错，不静默丢弃。
- MCP 调用：`WEB` 能力、启用检查、被禁用工具拦截、只读/写分类，写工具 `force=true`；`mcp_servers` 为纯本地元数据，不发网络请求、不打印认证头/完整地址，按设计不挂联网能力。

## 未覆盖 / 残留风险

1. **未逐行精读的宿主文件**：`AiBackupController.kt`（约 66KB）、`AiExtensionsController.kt`（约 37KB）、`AiThemeController.kt`（约 33KB）、`AiColumnController.kt`、`AiThemeImageStore.kt`、`AiEnvironment.kt`、`AiModuleServiceHost.kt`、`AiBackupSecrets.kt`、`AiChatBackupSource.kt`、`AiSettingsBackupSource.kt`、`AiBackupCodec.kt`。已抽查只读环境快照的 `runCatching` 用法，写路径未全量追溯；这些文件里若有「吞异常后返回成功」的写分支，本卷未发现。
2. **root 命令拼接/转义未深入**：ksud、SuSFS 命令、kmod 自定义命令在宿主侧与启动脚本里如何被拼接执行，超出 AI 目录范围，标为未验证（见 P2-3）。
3. **存量大文件 spec↔run 未逐条比对**：`AiTools.kt` 170-340 的规格声明与 1429-2390 的辅助分支（图片生成、Web 检索、KPM、SuSFS、专栏）仅抽查安全敏感分支；工具描述与实际行为是否逐条一致，未做全量 diff。
4. **未运行编译与契约测试**：结论基于静态阅读；`AiCapabilityContractTest` 等测试是否全部通过，本卷未执行。
5. **目录映射**：`WEB`/`THEME`/`EXTENSIONS` 是否在 §8.3 豁免名单内，需对照豁免配置与页面路由二次确认（见 P2-4）。
