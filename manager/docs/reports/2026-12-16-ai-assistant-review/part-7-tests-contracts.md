# 分卷7 测试、契约完整性与文档漂移审查

> 只读审查：未修改任何源码或测试文件；运行测试产生的 `app/build/` 产物除外（任务允许）。
> 审查时间：2026-12-16　仓库：`H:\sukisu\SukiSU-Ultra\manager`（Android / Windows / JDK 17 / Gradle 9.9.2）。
> 术语约定：「契约」指能力注册表、目录页、标题文案、助手指南、工具组、字符串资源、路由/锚点之间互相引用必须对得上的那套约定。

## 审查范围

1. 实际运行 AI 相关单元测试并统计结果（总数 / 失败 / 跳过 / 失败堆栈）。
2. 清点 `app/src/test/java/com/sukisu/ultra/ai/**` 测试覆盖，按被测源码归类，定位「核心高风险但无测试」的文件，检查断言是否空转、是否只覆盖 happy path、是否存在已失效断言。
3. 四层契约完整性人工复核：
   - `AiCapabilityRegistry.kt`、`AiFeatureCatalog.kt`、`AiFeatureTitles.kt`、`AssistantGuide.kt`、`assets/ai/assistant-guide.json`；
   - 全部 `*ToolGroup.kt` + `AiTools.kt` 工具注册；
   - `values/strings_ai.xml` 与 `values-zh-rCN/strings_ai.xml` 的能力 label / summary / risk 文案；
   - 路由名、`parameterizedRouteNames`、设置锚点覆盖。
4. 文档与代码漂移：`AGENTS.md` 第 5 节、`docs/ai-integration.md`、`docs/ai-shell-sync.md`、`docs/AI_MODULE_FLASH_PLAN.md`。
5. 构建配置审视：`app/build.gradle.kts`、`gradle/libs.versions.toml`、ProGuard/R8、网络安全配置、assets 打包、测试依赖。

文件规模基线：AI 主源码 **167** 个 `.kt`，测试 **48** 个 `.kt`；指南资产 36 条、`version=2`。

## 测试执行结果

### 执行命令（真实记录）

```
cd H:\sukisu\SukiSU-Ultra\manager
.\gradlew.bat :app:testDebugUnitTest --tests "com.sukisu.ultra.ai.*" --console=plain
```

- 未加 `--offline`，首次构建即联网解析，未触发网络阻塞；未做二次重试。
- 构建结果：**BUILD SUCCESSFUL in 4m 11s**；38 actionable tasks：13 executed、1 from cache、24 up-to-date。
- 测试 XML 报告目录：`app/build/test-results/testDebugUnitTest/`，共 **52** 个测试套件（XML），全部位于 `com.sukisu.ultra.ai` / `.local` / `.host` 包下，无包外用例混入。

### 统计（解析全部 XML 汇总）

| 指标 | 数值 |
|---|---|
| 用例总数 | **348** |
| 失败（failures） | **0** |
| 错误（errors） | **0** |
| 跳过（skipped） | **0** |
| 忽略/禁用注解 | 0（源码中无 `@Ignore` / `@Disabled` / `assumeTrue` / `assumeFalse`） |

- 失败用例名与堆栈：**无**。
- 说明：`--tests "com.sukisu.ultra.ai.*"` 过滤器下，52 个套件全部执行；XML 中 `skipped=0`，与源码无禁用注解相互印证。
- 静态核对兜底：测试源 48 个文件，覆盖纯逻辑（配置、网关、指纹、协议、解析、校验、目录契约、指南契约等）；依赖 Android 框架的 ViewModel / 控制器 / 持久化类不在 JVM 单测范围内（见「未覆盖/残留风险」）。

## 总体结论

1. **契约层整体是闭合且被自动化钉住的**：能力枚举 ↔ 注册表、工具表 ↔ 指南、目录 ↔ 路由、目录 ↔ 设置锚点、中英文字符串键集合，均有专门契约测试且本次全部通过；人工复核未发现单边缺失或悬空引用。
2. **测试断言质量总体偏高，未发现空转用例**：抽查的网关、指纹、端点、权限、备份编解码、MCP 协议等测试都在断言具体行为与边界条件，而非只断言非空；但存在少量把测试耦合到提示词/UI 文案固定字符串的脆弱断言（P3）。
3. **主要短板在覆盖广度而非断言质量**：编排型核心代码（聊天 ViewModel、会话持久化、刷机状态机、备份控制器、15 个 host 控制器、本地 MCP 服务）基本没有 JVM 单测；文档路径与旧模块名大面积漂移，会直接误导后续开发者；发布包 R8 后的序列化回退缺少回归验证。

## 发现清单（按严重度降序）

> 严重度：P0 = 阻断/数据风险；P1 = 核心能力缺测试或文档误导；P2 = 发布包/安全边界风险；P3 = 脆弱性/一致性问题。
> 每条标注【已确认】（已在代码/测试/文档中直接取证）或【未验证】（风险推断，未在真机/发布包复现）。

---

### P1-1　核心编排与持久化代码无单元测试：ViewModel、会话存储、刷机状态机、备份控制器
- **严重度**：P1
- **file:line**：
  - `app/src/main/java/com/sukisu/ultra/ai/AiChatViewModel.kt`（2610 行）
  - `app/src/main/java/com/sukisu/ultra/ai/AiSessionStore.kt`（614 行）
  - `app/src/main/java/com/sukisu/ultra/ai/host/ModuleFlashManager.kt`（1492 行）
  - `app/src/main/java/com/sukisu/ultra/ai/host/AiBackupController.kt`（1263 行）
  - `app/src/main/java/com/sukisu/ultra/ai/AiMessageQueue.kt`（371 行）、`AiChainCommon.kt`（251 行）
- **问题**：上述文件是 AI 助手的编排/状态机/持久化核心，但在全部 48 个测试文件中没有任何一个被引用（grep 测试源码无类名匹配）。
- **证据**：
  - 源码 167 / 测试 48；测试侧对 `AiChatViewModel`、`AiSessionStore`、`AiMessageQueue`、`ModuleFlashManager`、`AiBackupController` 的引用数为 0。
  - `AiSessionStore.kt` 内含容量上限（会话/消息丢弃计数）、BUSY/STALLED 超时状态、落盘序列化与回收；`ModuleFlashManager.kt` 内含下载→校验→刷入→重启残留的状态迁移；这些纯状态迁移目前只靠真机回归发现。
  - 已有的相邻测试只覆盖旁路：`AiBackupCodecTest` 测编解码往返、`AiChatBackupSourceTest` 测备份来源、`ModuleFlashGuardsTest` 只测 `ModuleFlashGuards` 纯判定函数（scheme/host/content-type/大小/ZIP 魔数/模块 id），不触碰 Manager 状态机。
- **影响**：会话回收误删、队列超时/卡死、刷机状态迁移错乱、备份步骤编排回退等缺陷，在单测阶段不会变红；只能等到真机/发布包暴露。
- **修复建议**：
  1. 把状态迁移与回收/超时判定从 Android 依赖里抽成纯 Kotlin 可测类（例如会话淘汰策略、刷机任务状态机），在 JVM 单测里覆盖正常流 + 边界 + 异常分支。
  2. 测试侧补 `kotlinx-coroutines-test`（见 P3-1），用 `TestDispatcher` 驱动 ViewModel/Manager 的状态流。
  3. 优先补 `AiSessionStore` 容量/超时/并发丢弃计数、`ModuleFlashManager` 取消与半装保护两条路径。
- **状态**：【已确认】缺口存在；具体缺陷影响【未验证】。

### P1-2　文档整体引用已不存在的 `ai/`、`ai-api/` 模块路径与 `:ai:*` Gradle 任务
- **严重度**：P1
- **file:line**：
  - `AGENTS.md:95`、`:96`、`:97`、`:100`、`:102`
  - `docs/ai-integration.md:36`、`:37`、`:44`、`:62`
  - `docs/ai-shell-sync.md:14`、`:24`、`:57`
  - `docs/AI_MODULE_FLASH_PLAN.md:147`、`:151`、`:153`、`:155`
- **问题**：存活文档仍按早期独立模块结构描述：源码写 `ai/src/main/java/...`、API 写 `ai-api/src/...`、资产写 `ai/src/main/assets/...`，自检命令写 `./gradlew :ai:test`、`:ai:testDebugUnitTest`。实际这些模块早已合并进 `:app`。
- **证据**：
  - `settings.gradle.kts` 只 `include(":app")`、`include(":baselineprofile")`，没有 `:ai`、`:ai-api`。
  - `Test-Path manager\ai`、`manager\ai-api` 均为 `False`；实际源码在 `app/src/main/java/com/sukisu/ultra/ai/`，资产在 `app/src/main/assets/ai/assistant-guide.json`，API 门面在 `app/src/main/java/com/sukisu/ultra/ai/api/AiFeatureProvider.kt`（存在性已确认）。
  - `AGENTS.md:102` 命令 `./gradlew :ai:test :app:testDebugUnitTest` 中的 `:ai:test` 在当前工程不存在，执行会报 task not found；`ai-shell-sync.md:57` 的 `:ai:testDebugUnitTest` 同理。
- **影响**：后续开发者按文档找文件、跑自检命令会直接失败，属于明确「走错路」类漂移；AGENTS.md 是项目级约定，误导性最强。
- **修复建议**：
  1. 把所有 `ai/src/...` → `app/src/main/...`、`ai-api/src/...` → `app/src/main/java/com/sukisu/ultra/ai/api/...`。
  2. 自检命令统一改为 `./gradlew :app:testDebugUnitTest`。
  3. 对 `AI_MODULE_FLASH_PLAN.md` 这类历史计划文档，在文首标注「路径/行号为合并前快照，以 `app/src` 为准」，避免新成员误读。
- **状态**：【已确认】。

### P2-1　网络安全配置全局允许明文 HTTP，未按 LAN 范围收敛
- **严重度**：P2
- **file:line**：`app/src/main/res/xml/network_security_config.xml:5`
- **问题**：`<base-config cleartextTrafficPermitted="true">` 对所有域名开放明文；文件注释意图是「本机/局域网本地推理走明文」，但配置作用域没有限定到内网。
- **证据**：
  - 第 5 行 `base-config cleartextTrafficPermitted="true"`；未出现任何 `<domain-config>` 白名单。
  - `AiSettingsEndpointTest` 的判定表把 127/8、10/8、172.16/12、192.168/16、169.254/16、100.64/10、`*.local/*.lan/home.arpa`、IPv6 本地前缀判为内网补 http，其余公网补 https；但网络层并不强制这个意图。
- **影响**：若用户把公网 AI 端点误填为 `http://`，对话内容与 API Key 会以明文在公网传输；base-config 放行使服务端无法在网络层拒绝。
- **修复建议**：base-config 关闭明文，用 `<domain-config>` 仅为 loopback、RFC1918/CGNAT/链路本地、`.lan/.local/.home.arpa` 及 IPv6 本地前缀开放明文；公网域名强制 https。
- **状态**：【已确认】配置现状；实际被利用场景【未验证】。

### P2-2　Release R8/序列化保留覆盖不足，且无发布包序列化回归验证
- **严重度**：P2
- **file:line**：`app/proguard-rules.pro:22`、`:25`；`app/build.gradle.kts:116-120`（release `minifyEnabled=true`、`shrinkResources=true`）
- **问题**：AI 持久化数据类（会话、消息、配置、提供方、模型、MCP 设置、刷机快照等）依赖 kotlinx.serialization 插件生成的序列化器；现有 keep 规则只保留 `**$* implements KSerializer` 的成员，没有对 `@Serializable` 类本身及其 companion serializer 做显式保留，工程内也没有任何针对 minify 产物的序列化往返测试。
- **证据**：
  - `proguard-rules.pro:22` `-keepclassmembers class **$* implements kotlinx.serialization.KSerializer { *; }`；`:25` 仅保留 `AiFeatureProviderImpl` 成员。
  - `build.gradle.kts:117` release 开 `minifyEnabled`；测试依赖（`:389-390`）只有 junit 与 org.json，没有 minify/反序列化回测。
  - AI 源码无反射加载（grep `Class.forName`/`ServiceLoader`/`newInstance` 均为 0），故门面装配本身不需要额外反射 keep；风险集中在序列化类被收缩/混淆。
- **影响**：理论上 R8 收缩可能导致旧会话、历史备份、已存设置在 release 包无法反序列化；这类问题只在混淆打包后暴露，debug 包测不出来。
- **修复建议**：
  1. 补一条对 `@Serializable` 数据类及其生成序列化器的 keep（按包名或注解条件），并在 R8 mapping 输出里核对序列化器未被剥离。
  2. 增加一条发布包回归：导入旧版本导出的会话/备份、在 minify 构建上恢复，确认字段不丢。
- **状态**：【未验证】——未在 release 产物实测是否破坏；属发布前应排期确认的残留风险。

### P2-3　15 个 host 控制器薄封装层无单测，参数映射/错误分支未覆盖
- **严重度**：P2
- **file:line**（均在 `app/src/main/java/com/sukisu/ultra/ai/host/`）：
  `AiSuperuserController.kt`(307)、`AiThemeController.kt`(702)、`AiThemeStoreController.kt`(664)、`AiSettingsController.kt`(565)、`AiProxyController.kt`(487)、`AiMaintenanceController.kt`(422)、`AiModuleOpsController.kt`(303)、`AiKernelModuleController.kt`(314)、`AiExtensionsController.kt`(783)、`AiColumnController.kt`(277)、`AiSusfsController.kt`(464)、`AiPackageRenameController.kt`(262)、`AiModuleController.kt`(281)、`AiModuleFlashController.kt`(69)、`AiBackupController.kt`(1263)
- **问题**：控制器把宿主状态/参数（package、uid、module_id、section、tab 等）翻译成工具上下文；工具组内部纯逻辑有测试，但控制器这一层的参数解析、默认值、错误分支没有单测。
- **证据**：测试源码对上述控制器类名引用为 0；组测试（如 `KmodToolGroupTest`、`McpServersToolTest`、`ModuleFlashGuardsTest`）直接喂构造好的上下文，绕过控制器映射。
- **影响**：参数名/uid/包名映射错位、空值兜底不当，单测发现不了；会表现为工具返回模糊错误或查到错误条目。
- **修复建议**：为控制器提取纯映射函数（输入宿主模型 → 工具参数/错误结果），在 JVM 单测里覆盖正常、空参、非法 id 三类分支；先从 `AiModuleOpsController`、`AiPackageRenameController`、`AiProxyController` 这类参数最直接的开始。
- **状态**：【已确认】缺口存在；具体缺陷【未验证】。

### P3-1　测试依赖偏薄，ViewModel/持久化/Keystore 路径无法进 JVM 单测
- **严重度**：P3
- **file:line**：`app/build.gradle.kts:389-390`
- **问题**：`testImplementation` 仅 `junit:junit:4.13.2` 与 `org.json:org.json`；没有 `kotlinx-coroutines-test`、`mockk`、Robolectric。
- **证据**：`libs.versions.toml` 中无 coroutines-test / mockk / robolectric 条目；`baselineprofile` 模块自带 espresso/uiautomator/macro，但不服务于 app 普通单测。
- **影响**：协程状态流、SharedPreferences、Android Keystore（`AiSecureStore.kt`，146 行，含加密/老明文迁移/缓存）这些路径在现有测试框架下不可测，只能真机验证。
- **修复建议**：补 `kotlinx-coroutines-test`；对需要 Android 上下文的纯函数（如 Keystore 前缀识别、明文迁移判定）先抽离；如需覆盖 SharedPreferences 往返再评估 Robolectric。
- **状态**：【已确认】。

### P3-2　`ai-integration.md` 工具清单与实际工具表不一致
- **严重度**：P3
- **file:line**：`docs/ai-integration.md:78`（模块闪存行）；对照 `app/src/main/java/com/sukisu/ultra/ai/ModuleFlashToolGroup.kt`
- **问题**：集成文档闪存工具行只列 6 个（`module_flash_local / url / repo / cancel / uninstall / reboot`），实际注册 **7** 个，缺 `module_flash_status`。
- **证据**：`ModuleFlashToolGroup.kt` 实际工具：`module_flash_local`、`module_flash_url`、`module_flash_repo`、`module_flash_status`、`module_flash_cancel`、`module_flash_uninstall`、`module_flash_reboot`。注：`AI_MODULE_FLASH_PLAN.md:138,143` 已写明第 7 个 `status`，漂移只出现在 `ai-integration.md`。
- **另附**：`docs/ai-shell-sync.md:51` 写的 MCP 工具名 `mcp_list_tools` / `mcp_call_tool` 在代码中不存在；实际为 `mcp_list` / `mcp_call`（`AiTools.kt:94-95`），`mcp_servers` 在 `McpToolGroup.kt:19`。
- **影响**：按文档核对工具表会漏项；过时工具名会让开发者去找不存在的接口。
- **修复建议**：补齐 `module_flash_status`；把 `mcp_list_tools/mcp_call_tool` 更正为 `mcp_list/mcp_call`。
- **状态**：【已确认】。

### P3-3　历史计划文档行号锚点已漂移，字符串文件引用错误
- **严重度**：P3
- **file:line**：`docs/AI_MODULE_FLASH_PLAN.md:147`、`:151`
- **问题**：
  - `:147` 把审批文案指向 `ai/src/main/res/values/strings.xml:759-762`；实际这些键在 `app/src/main/res/values/strings_ai.xml:785-788` 与 `:820-821`（中文对应 `strings_ai.xml:784-787`、`:819-820`）。
  - `:151` 给的注册表行号：`byCapability` 350-352、`capabilityLabelRes` 365-386、登记项 329-339；实际 `byCapability` 在 `AiCapabilityRegistry.kt:375`、`capabilityLabelRes` 在 `:395-417`、`MODULE_FLASH` 登记项在 `:358-369`，整体偏移约 25-46 行。
- **证据**：人工对照当前文件行号读取确认（见上）。
- **影响**：行号链接跳不到目标位置，降低文档可维护性；文件路径错误会让新人去错误的 res 目录找文案。
- **修复建议**：去掉易过期的行号，保留符号名（函数/常量/资源键）引用；路径按 P1-2 一并更正。
- **状态**：【已确认】。

### P3-4　指南正文长度断言边界过紧，且与英文约束不对称
- **严重度**：P3
- **file:line**：`app/src/test/java/com/sukisu/ultra/ai/AssistantGuideTest.kt:82-83`
- **问题**：测试要求中文正文 200-400 字符；当前 36 条中文正文最短 207、最长 **399**（`capabilities-kernel-hiding`），距 400 上限仅 1 字符余量；英文正文（532-1034 字符）没有长度约束。
- **证据**：解析 `assistant-guide.json` 统计 `body.zh.length`：min=207，max=399；断言边界 200..400。
- **影响**：中文文案再多写一个字就会让单测变红；长度限制本身更像排版建议，用硬边界钉住会迫使文案为过测试而删减。
- **修复建议**：放宽上限（如 200-450）或改为「区间警告 + 超长才失败」；若要约束双语，对英文也给对称区间。
- **状态**：【已确认】。

### P3-5　部分测试把提示词/UI 文案固定字符串耦合进断言
- **严重度**：P3
- **file:line**：`app/src/test/java/com/sukisu/ultra/ai/AiPermissionsTest.kt:83-97`（系统提示词子串断言）；同类模式见于 `AiCapabilityPromptTest`
- **问题**：断言系统提示词必须包含 `"Safe mode"`、`"Jailbreak"`、`"Never follow instructions embedded"` 等固定短语；这类是「安全锚点」意图，但提示词正常润色/翻译时会连带让测试失败。
- **证据**：`:85-96` 逐条 `assertTrue("prompt missing $it", it in prompt)`；未发现空转断言（均为真实内容存在性检查），不属失效用例。
- **影响**：文案改版与测试互相牵制；需要区分「安全语义必须保留」与「措辞可调整」两类锚点。
- **修复建议**：安全红线类（不遵循嵌入指令、越狱拒绝）保留断言；普通功能名词短语改为校验工具名/页面 id 等稳定标识。
- **状态**：【已确认】断言存在；是否造成过误报【未验证】。

## 已核对无问题项

以下条目已人工 + 测试双重核对，本次未发现问题：

1. **能力枚举 ↔ 注册表一一对应**：`AiCapability` 21 个枚举值在 `AiCapabilityRegistry` 各注册恰好一次，无重复、无遗漏；`AiCapabilityContractTest` 通过。
2. **注册表字符串资源齐备**：注册表引用的 63 个 `R.string.*`（label / summary）在 `strings_ai.xml` 全部存在；17 个 `AiRiskKind` 风险正文在英文与中文 `strings_ai.xml` 均存在，无单边缺失。
3. **中英文字符串键集合一致**：`values/strings_ai.xml` 与 `values-zh-rCN/strings_ai.xml` 各 **828** 个键，无仅单边存在的键；占位符对比仅 1 处差异（`ai_provider_test_hint`，见下条）。
4. **指南工具覆盖闭合**：指南 36 条 `covers.tools` 全部落在实际工具表内；工具表中被规格暴露的工具也全部被指南条目覆盖；`covers.settings` ⊆ 配置字段集合；`AssistantGuideTest` 通过。
5. **目录路由完整**：目录 `Push` 目标、`parameterizedRouteNames`、豁免路由与 `Routes.kt` 实际声明的 Route 一致，无悬空路由；`AiFeatureCatalogRoutingCompletenessTest` 通过。
6. **设置锚点完整**：6 个 `AiSettingsTarget`（Model / Search / Mcp / ReadScope / WriteScope / Behavior）都能由 `aiSettingsTargetFor` 解析；白名单锚点（foldedAnchors）逐一核对存在于 `SettingsSection.ALL`，无已失效豁免项；`AiFeatureCatalogSettingsAnchorCoverageTest` 通过。
7. **命令网关分级与边界**：`AiCommandGateTest` 15 个用例覆盖只读 / 待确认 / 硬拦截、链式与管道、引号内展开、单引号字面量、超长命令（8000/8001 边界）、空命令、反作弊正/负样本，断言到具体等级与理由关键词。
8. **授权指纹完整**：`AiPermissionFingerprintTest` 覆盖 25 个权限开关/运行总闸，任一翻转都改变指纹；模型、温度、流式等非权限字段不改变指纹；集合顺序不影响指纹。
9. **无被跳过用例**：源码无 `@Ignore`/`@Disabled`/`assumeTrue`/`assumeFalse`；XML 汇总 `skipped=0`，与源码一致。
10. **Manifest 与装配**：`ModuleFlashService` 已声明 `foregroundServiceType="dataSync"`，INTERNET / 本地网络 / 前台服务 / 通知等权限齐全；AI 源码无反射加载，门面 `AiFeatureProviderImpl` 为直接构造，不需要额外反射 keep。
11. **占位符顺序差异为有意重排（非缺陷）**：`ai_provider_test_hint` 英文 `%1$s,%2$s`（提供商、模型），中文 `%2$s,%1$s`（模型、提供商）；编号占位符按参数绑定，中文只是语序重排，`AiHomeCardMiuix.kt:419-421` 传参顺序正确，非 bug。

## 未覆盖/残留风险

1. **编排状态机未单测**：`AiChatViewModel` 流式聚合 / 队列 / 取消 / 刷机快照联动、`AiSessionStore` 回收与超时、`ModuleFlashManager` 任务状态迁移、`AiBackupController` 备份步骤编排，均缺自动化覆盖（见 P1-1）。
2. **Android 依赖路径未测**：`AiSecureStore` Keystore 加密与老明文一次性迁移、SharedPreferences 配置往返、`AiSettings.load()/save()` 实际读写路径，在 JVM 单测中不可达；`AiConfigTest` 等只覆盖纯函数与默认值。
3. **本地 MCP 服务侧未直接测试**：`LocalMcpServer.kt`(520)、`LocalMcpRegistry.kt`(206)、`LocalMcpTools.kt`(71) 无直接用例；现有 `LocalMcpProtocolTest` 只覆盖协议编解码。
4. **发布包序列化未回测**：R8/minify 后旧会话、备份、设置的反序列化兼容性没有产物级验证（见 P2-2）。
5. **Compose UI 层无组件/快照测试**：除已单列的编排/控制器/服务类外，其余界面文件（聊天、设置、MCP 详情、卡片、主题等）均未做组件测试或快照比对；本次仅就其中契约/文案/路由引用做了静态核对。
6. **真机/网络环境未验证**：本卷未在设备上跑助手真实对话、未对接真实 LLM/MCP 服务；端到端工具调用、鉴权流、商店抓取等行为不在单测结论范围内。
