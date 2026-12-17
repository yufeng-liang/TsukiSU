# 2026-12-17 全 App 审查修复——第二轮只读复审报告（FIX-REVIEW-2）

- 复审对象：工作区未提交改动，范围 `git diff f7ee6ca20 -- manager/`（另有 5 个未跟踪的新增测试文件、2 份本轮编译/单测日志、上一轮报告 `FIX-REVIEW.md`；`FIX-RECORD.md` 在 diff 内）
- 相对基线：上次提交 `f7ee6ca20`（父提交 `471ac85f6`）
- 复审方式：只读；由 2 个**新建**的只读复审子代理按「核心与数据」「UI 生命周期 + AI + 模板 + 脚本 + 记录」两个独立分区并行复审，主代理汇总交叉核对；未复用上一轮复审/修复子代理
- 约束执行：复审期间未修改任何源码/资源/测试，未 commit，未运行 gradle/编译/单测；编译与单测结论引用本轮修复阶段已产生的日志：`round2-compile.log`、`round2-unit-tests.log`
- 上一轮报告：`docs/reports/2026-12-17-full-app-review/fix-notes/FIX-REVIEW.md`（0 P0 / 2 P1 / 5 P2 / 12 P3）

## 复审结论

- **上一轮 19 条发现（2 P1 + 5 P2 + 12 P3）全部已修复**，并新增了对应回归单测；未发现本轮修复引入的 P0 / P1 / P2 回归。
- 本轮复审新发现 **3 条 P3**（无 P0/P1/P2）：
  1. `FIX-RECORD.md` 追加章节仍残留已删除的「非敏感头保留合并」描述，且测试计数与实际差 1（本轮修复新增用例后未同步）；
  2. `AiBackupController.aiSettingsFactsFrom` 中 MCP `custom request headers` 展示分支已不可达（归档经 sanitize 后 MCP headers 恒为空，头名只走 skip 列表）；
  3. `RegistryUrls.kt:211` 仍保留同款 IPv6 裸前缀判定（**父提交既有、本轮未改**，上一轮非 P 备注 5 已记录；属误拦方向，不是门禁绕过）。
- 编译与全量单测（修复完成后实际运行）：
  - `.\gradlew.bat :app:compileDebugKotlin --console=plain`：**BUILD SUCCESSFUL**
  - `.\gradlew.bat :app:testDebugUnitTest --console=plain`：**BUILD SUCCESSFUL**；186 个测试 XML suite，**1573 tests / 0 failures / 0 errors / 4 skipped**

### 本轮复审计数

| 分区 | 覆盖条目 | P0 | P1 | P2 | P3（新发现） |
|---|---|---:|---:|---:|---:|
| 核心与数据 | P1-1、P1-2、P2-3、P2-6、P3-1、P3-2、P3-3、P3-6 | 0 | 0 | 0 | 1（RegistryUrls，既有未改） |
| UI 生命周期 + AI + 模板 + 脚本 + 记录 | P2-4、P2-5、P2-7、P3-4、P3-5、P3-7、P3-8、P3-9、P3-10、P3-11、P3-12 | 0 | 0 | 0 | 2（FIX-RECORD 滞后、确认页死分支） |
| **合计** | | **0** | **0** | **0** | **3** |

## 一、上一轮 FIX-REVIEW 逐条核验

### P1

| 编号 | 条目 | 状态 | 核验证据 |
|---|---|---|---|
| P1-1 | `Natives.Profile` 默认 `groups/capabilities` 恢复可变，JNI `List.add` 可回填 | **已修复** | `Natives.kt:216-217` 为 `mutableListOf()`；`jni.cc:85-103/233-245` 反射调 `List.add` 语义匹配；`NativesProfileDefaultsTest.kt:11-21` 构造默认 Profile 强转 `MutableList` 后 `add` 断言，若退回 `listOf()` 会失败 |
| P1-2 | `theme_store_token` 旧明文清理真正提交、迁移/登出/失败关闭不回退 | **已修复** | `SettingsRepositoryImpl.kt:229-237/249/257` 清理改走 `edit { remove(THEME_TOKEN_KEY) }`（内部 apply 落盘）；迁移仅在密文写成功后删明文，加密失败提前返回保明文重试；`SettingsRepositoryImplTest.kt:35-80` 覆盖迁移删明文/登出清双份/失败清双份/迁移失败保明文，`FakeSharedPreferences.apply()` 即时落地 |

### P2

| 编号 | 条目 | 状态 | 核验证据 |
|---|---|---|---|
| P2-3 | Payload REPLACE 短写推进写偏移、0 字节失败关闭 | **已修复** | `Payload.kt:346-358` `writeBufferFully` 按累计 `written` 推进 `startOffset + written`，`count <= 0` 抛 `IOException`；REPLACE 分支 `:303-305` 已接入；REPLACE_BZ/XZ 分支 `:318-321` 原已正确推进偏移；`PayloadWriteTest.kt:14-38` 覆盖 2 字节短写定位序列与 0 字节抛错 |
| P2-4 | 关闭伪装开关先取消防抖 Job，并在共享 Mutex 内写 `default` | **已修复** | `InstallScreen.kt:665-677` 关闭分支先 cancel 两个防抖 Job、清引用与脏标记，再经 `persistSpoofValues`（`:162-170`）在同一 `spoofSaveMutex` 内写默认；被取消 Job 要么在锁内先写完（随后 default 覆盖），要么在 `delay` 挂起点取消不写；双主题共用同一处理器 |
| P2-5 | 离开安装页不丢最后一次输入，flush 最新待写值 | **已修复** | `InstallScreen.kt:157-158` 脏标记、`:183-197` `onDispose` 先取消再按 `spoofFlushValues`（`:72-87`）经独立作用域 `SupervisorJob()+Dispatchers.IO` 落盘；读最新 `spoofRelease/spoofVersion` 而非闭包旧值；`InstallSpoofFlushTest.kt` 覆盖纯判定函数 |
| P2-6 | RepoSource IPv6 私网判定限定字面量，公网域名不被放行明文 HTTP | **已修复** | `RepoSourceRepository.kt:279/301-306` 剥方括号后以 `contains(':')` 限定 IPv6 字面量，按首段十六进制判 `fc00::/7` 与 `fe80::/10`；`RepoSourceRepositoryTest.kt:244-248` 覆盖 `fdic.gov`/`fc2.com`/`fe80.example.com` 拒绝与 `[fd00::1]`/`[fe80::1]` 放行 |
| P2-7 | AI 恢复侧任意非空 MCP 请求头值不自动采用，确认页/跳过记录不回显值 | **已修复** | `AiBackupCodec.kt:237-248` 归档带来的每个非空头都记 `mcp-header` skip 且 server headers 置空；merge/overwrite（`:349-356`、`:373-380`）新服务器头为空，同 id 仅保留本机已有非空头 `localNonBlankHeaders`（`:486-490`）；旧 `cleanNewHeaders/mergeMcpHeaders/isSensitiveHeaderName` 已删除且全仓无残留引用；导出脱敏/`containsSecrets`/高级选项三处口径一致；`AiBackupRestoreSecurityTest.kt`、`AiBackupControllerFactsTest.kt`、`AiBackupConfirmGateTest.kt` 断言已同步并通过 |

### P3

| 编号 | 条目 | 状态 | 核验证据 |
|---|---|---|---|
| P3-1 | ProGuard 规则指向真实顶层桥接类 | **已修复** | `proguard-rules.pro:17-21` 改为 `com.sukisu.ultra.ui.component.background.DynamicWallpaperBridge` 并更正注释；对照 `DynamicWallpaperBackground.kt:303` 顶层类与包名一致；通用 `@JavascriptInterface` 兜底仍在 |
| P3-2 | ExtractImage 允许零字节 STORED，不再 `map(0)` | **已修复** | `ExtractImage.kt:152` 仅拒 `size < 0`；`:163` `size == 0L` 在 `TRUNCATE_EXISTING` 打开后短路产出空文件 |
| P3-3 | DataSourceChannel 206 缺 `Content-Range` 不再回退 `Content-Length` | **已修复** | `DataSourceChannel.kt:237-238` 缺 `Content-Range` 直接抛 `IOException`；`:239-244` 仅从 `Content-Range` 解析总大小，无分片 `Content-Length` 回退 |
| P3-4 | TemplateScreen 展示导入失败条数，中英字符串成对 | **已修复** | `TemplateScreen.kt:86-100` 接收 `summary`，`failed > 0` 显示部分导入文案；`values/strings.xml:255` 与 `values-zh-rCN/strings.xml:239` 的 `app_profile_template_import_partial` 占位符均为 `%1$d/%2$d`，与 `TemplateImportSummary` 参数顺序一致 |
| P3-5 | ColumnWizard keybox 空输入流不误报「文件过大」（双主题） | **已修复** | Miuix `ColumnWizardScreen.kt:1018-1020/1024-1030` 与 Material `:2448-2450/2454-2460` 均对 `openInputStream` 返回 null 抛 `IOException` 走空/权限文案；`readKeyboxLimited()` 超限返回 null 无异常仍走 `too_large` |
| P3-6 | 横幅门禁 IPv6 判定限定字面量，公网域名不误拦 | **已修复** | `RepoUrlGate.kt:48/59-62` 剥离方括号与 zone、先判 `contains(':')` 再判 ULA/链路本地；`RepoUrlGateTest.kt` 覆盖公网域名反例与 IPv4/IPv6 私网字面量 |
| P3-7 | 删除无调用 `cancelRun()` 死代码；`runJob` 仍被 `leave()/onCleared()` 使用而保留 | **已修复** | `ScriptRunViewModel.kt` 中 `cancelRun` 已移除且全仓 grep 0 命中；`runJob` 在 `:114/:169/:179/:194` 使用，保留合理 |
| P3-8 | 脚本运行页陈旧「取消」注释更新 | **已修复** | `ScriptRunScreen.kt:67` 改为运行期间返回被拦截、到终态后才能返回，与 `:70-74`、`:137` 行为一致 |
| P3-9 | 确认页读取本机 systemPrompt 失败按「已有」保守处理 | **已修复** | `AiBackupController.kt:443-454` 抽出 `localPromptForConfirmation`，读失败返回非空哨兵 `\u0000`（`:1337`），走 `:497-508` BLOCKED 分支；`AiBackupControllerFactsTest.kt:73-78` 新增用例断言 BLOCKED 且不出现 `no custom prompt` |
| P3-10 | 删除 AiChatViewModelTest 未使用 `waitUntil` | **已修复** | 方法已删除，该文件 grep `waitUntil` 0 命中，其余 import 仍被使用 |
| P3-11 | 删除 AiSettingsSecurityTest 永不失败的空断言 | **已修复** | `AiSettingsSecurityTest.kt:109-111` 残留断言与无用 import 已移除，用例仍保留真实等值断言，`prefs/secret` 在其他用例仍使用 |
| P3-12 | FIX-RECORD 前文与追加章节矛盾修正 | **已修复（但追加章节有新滞后，见新 P3-1）** | `FIX-RECORD.md:112` 加「已由末尾章节全部修复」引导并标注历史记录；`:121` 标「本项不再保留」，前后自相矛盾解除 |

## 二、本轮复审新发现问题

### [P3] FIX-RECORD 追加章节仍描述已删除的「非敏感头合并」口径且测试计数过期 — manager/docs/reports/2026-12-17-full-app-review/fix-notes/FIX-RECORD.md:151（另见 :73、:164）

- **由哪次修复引入**：P2-7 改为「归档任意非空 MCP 头值一律不采用」并新增一条确认页失败用例后，未同步更新追加章节。
- **触发条件**：读者按 `FIX-RECORD.md` 追加章节了解当前恢复策略或测试数量。
- **直接后果**：
  - `:151` 仍写「非敏感头保留并在确认页按名字展示……归档只补充/覆盖非敏感头（`cleanNewHeaders` / `mergeMcpHeaders`）」——这两个辅助函数已删除，当前口径是归档头值一律不采用；
  - `:164` 记 `AiBackupControllerFactsTest.kt`（4），实际为 5 个 `@Test`（新增 `localPromptReadFailureIsTreatedAsExistingPromptForBlocking`）；
  - `:73` B6 P2-2 仍只写「离开页面取消防抖任务」，未体现本轮新增的离页 flush 最新待写值。
- **最小证据**：`AiBackupCodec.kt:486-490`（`localNonBlankHeaders` 新实现）；`AiBackupControllerFactsTest.kt` 共 5 个 `@Test`；`FIX-RECORD.md:73/151/164`。
- **最小修复方向**：同步更新 `:151` 为「归档 MCP 头值一律不自动采用、仅同 id 保留本机已有非空头」；`:164` 计数改 5；`:73` 补离页 flush 描述。
- **归类**：本轮修复带来的文档滞后（非生产代码缺陷）。

### [P3] 确认页 MCP「custom request headers」展示分支已不可达 — manager/app/src/main/java/com/sukisu/ultra/ai/host/AiBackupController.kt:479-485

- **触发条件**：`aiSettingsFactsFrom` 的输入归档已经 `parseSettingsWithAudit` → `sanitizeForRestore(..., local = SettingsBundle())` 清洗，`AiBackupCodec.kt:248` 把 MCP `headers` 恒置空 Map。
- **直接后果**：`server.headers.keys` 恒为空，`headerNote` 恒为空串，`"custom request headers: ..."` MCP 展示分支永远走不到；MCP 头名现在只通过 skip 列表展示。无错误输出、无安全问题，属遗留死分支。
- **最小证据**：`AiBackupController.kt:479-485`；`AiBackupCodec.kt:159/248`。
- **最小修复方向**：删除该 MCP `headerNote` 分支，或加注释说明保留原因；高级选项头名分支（`:489-494`）仍可达，不要误删。
- **归类**：本轮 P2-7 修复后带来的死分支。

### [P3] RegistryUrls 仍保留同款 IPv6 裸前缀判定（父提交既有，本轮未改） — manager/app/src/main/java/com/sukisu/ultra/data/registry/RegistryUrls.kt:211

- **触发条件**：unverified download hop 主机为 `fc2.com`、`fdic.gov`、`fe80.example.com` 等公网域名。
- **直接后果**：`:200-213` 无 `contains(':')` 守卫，公网域名命中 `startsWith("fd"/"fc"/"fe80")` 被判私网；`:196` `return !isPrivateOrLoopbackHost(host)` 使跳转被误拦（可用性误拦，**不是**门禁绕过）。
- **最小证据**：`RegistryUrls.kt:211` 裸前缀判断；对照已修的 `RepoSourceRepository.kt:301-306`、`RepoUrlGate.kt:59-62`。
- **最小修复方向**：与另两处统一为「仅含冒号的 IPv6 字面量才判 ULA/链路本地」，建议抽公共 host 判定工具消除复制漂移。
- **归类**：父提交既有，上一轮 FIX-REVIEW 非 P 备注 5 已记录；不计入本轮修复回归。

## 三、非 P 级备注 / 测试覆盖缺口

1. **DataSourceChannel** 206 缺 `Content-Range` 失败关闭为静态闭合，`core/utils` 下暂无对应单测；建议后续补「206 且无 Content-Range → 抛 IOException」用例。
2. **ExtractImage** 零字节 STORED 短路分支（`:163`）无测试覆盖，可后续补空文件 STORED 提取用例。
3. **InstallSpoofFlushTest** 只覆盖纯判定函数 `spoofFlushValues`；`onDispose` 实际落盘接线、互斥串行、关闭/离页交错无 Compose/协程测试，属测试补强建议。
4. **TemplateScreen** 部分导入（`summary.failed > 0`）分支无仓库/UI 单测；`app_profile_template_import_partial` 仅提供 en + zh-rCN，其余语言回退英文，符合项目现有本地化模式。
5. **Payload REPLACE_BZ/XZ** 分支若 `write` 返回 0 理论上原地重试，但真实磁盘通道极罕见且为既有写法，本轮未改，不计缺陷。
6. 既有未改项：`AiMcpImport` 是用户本机粘贴自有 MCP 配置、头值随导入保留属自有设备路径，与跨设备归档恢复口径不同；`AiAdvancedOptions.isCredentialName` 子串匹配误杀属失败关闭方向。

## 四、测试有效性核对

- 本轮新增/更新的 AI 用例均静态核对驱动真实目标分支：`AiBackupRestoreSecurityTest` 断言 sanitize 后头为空、四类头（含非关键字 `X-Trace`）全部 skip 且不回显值、真实 merge/overwrite 注入 writer 保本机头不采用归档头；`AiBackupControllerFactsTest` 5 个用例含新增读取失败哨兵用例；`AiBackupConfirmGateTest` 断言确认卡以 skip 记录展示头名、不含凭据值。
- 新增 5 组测试（`NativesProfileDefaultsTest`、`PayloadWriteTest`、`SettingsRepositoryImplTest`、`RepoSourceRepositoryTest` 扩充、`RepoUrlGateTest`）均落到目标分支，无空断言、无 `@Ignore` 跳过、无只在 stub 上通过的用例；`FakeSharedPreferences.apply()/commit()` 即时落地。
- `SettingsRepositoryImpl` 新增 `internal` 全参构造并保留公共无参构造；全仓调用点均用无参构造，未发现签名破坏。

## 复审局限

- 按只读要求，本轮复审未运行 gradle/编译/单测/R8/真机；编译与测试数据来自修复阶段日志与 `app/build/test-results/testDebugUnitTest/*.xml` 统计。未做运行时复现（防抖/离页交互、真实 206 响应、真机 R8 规则命中）。
- 按用户约定，本轮复审只报告不再修改代码；上述 3 条新 P3 留待后续按需处理。