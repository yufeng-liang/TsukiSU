# 2026-12-17 全 App 审查修复——只读复审报告

- 复审对象：提交 `f7ee6ca20`（父提交 `471ac85f6`），共 154 个文件
- 复审方式：只读；按模块拆 5 个只读子代理（原生与核心 / 数据与模板备份 / UI 刷入 SuSFS 模块 / 组件 WebUI 账号主题 / AI 与新增测试），主代理做交叉核对与终审
- 约束执行：未修改源码、资源、测试，未 commit；仅新建本报告文件；未运行 gradle/编译/测试（会写 `build/`），结论均基于 `git diff/show`、源码阅读、grep 与内存中的字符串资源校验
- 跳过范围：审查报告正文与日志（`docs/reports/**` 中审查报告、`fix-notes/gradle-*.log`、`keys-*.md`）；按用户约定继续跳过「Miuix 混用 Material 图标」类

## 复审结论

本次修复覆盖了多数原审查问题，但**修复本身引入了 2 条 P1 回归和 5 条 P2 问题**，建议先修 P1/P2 再发布：

1. `Natives.Profile` 的 `groups/capabilities` 默认值被改成不可变 `listOf()`，JNI 仍往该列表 `add`——加载 root 配置时会抛 `UnsupportedOperationException`。
2. `themeStoreToken` 加密迁移/保存/清空三处清理旧明文 prefs 时漏调 `.apply()`——旧明文永远不会被删；在旧明文残留在 `prefs` 的前提下，登出或 Keystore 失败后会从 `prefs` 回退读出旧令牌，出现「旧令牌复活」。
3. 另有 Payload 短写定位错位、安装页伪装值防抖任务生命周期两处问题、RepoSource 明文 HTTP 门禁被公网域名前缀绕过、AI 恢复侧 MCP 请求头只按名字判定敏感（任意命名凭据头可写回）等 P2。

### 各模块发现计数

| 模块 | 覆盖范围 | P0 | P1 | P2 | P3 | 小计 |
|---|---|---:|---:|---:|---:|---:|
| A 原生与核心 | build/proguard/Manifest/jni.cc/KernelSUApplication/Natives/core tasks/core utils + 边界测试 | 0 | 1 | 1 | 3 | 5 |
| B 数据与模板备份 | data 层全部改动 + Template 仓库/ViewModel/UI + 相关测试 | 0 | 1 | 1 | 1 | 3 |
| C UI 刷入 SuSFS 模块 | SuSFS、Install、KernelModule、KPM、Module、ModuleRepo、ColumnWizard、PackageRename、KernelFlash + 相关测试 | 0 | 0 | 2 | 2 | 4 |
| D 组件 WebUI 账号主题 | ui/component、appearance/appprofile/backgroundcrop 等页面、theme、util(KsuCli/DownloadManager/ThemePackageCrypto)、webui、ZipFileIntentHandler、Account、strings + 测试 | 0 | 0 | 0 | 2 | 2 |
| E AI 与新增测试 | ai 10 个生产文件 + 8 个新增测试文件 | 0 | 0 | 1 | 2 | 3 |
| 跨模块/记录与测试 | 终审交叉核对（FIX-RECORD、AI 测试断言质量） | 0 | 0 | 0 | 2 | 2 |
| **合计** | | **0** | **2** | **5** | **12** | **19** |

## P1 发现

### [P1] Profile 默认集合改为不可变 listOf 后 JNI 仍对其 add，加载 root 配置将抛 UnsupportedOperationException — app/src/main/java/com/sukisu/ultra/Natives.kt:216

- **由哪次修复引入**：B1 改进建议「`Natives.Profile` 默认集合改只读 `listOf()`」；`Natives.kt:216-217` 把 `groups/capabilities` 从 `mutableListOf()` 改为 `listOf()`。
- **触发条件**：`Natives.getAppProfile()` 读回 `allowSu=true` 的已保存配置，且内核返回的 supplementary groups 非空或 effective capabilities 非空（root 配置常见），`SuperUserRepositoryImpl.loadAppList()` 会逐个 App 触发。
- **直接后果**：JNI 通过 `List.add` 回填不可变的 Kotlin `EmptyList`，抛 `UnsupportedOperationException`，导致 root 配置读取失败/异常；`capabilities` 字段同样受影响。
- **最小证据**：
  - `app/src/main/cpp/jni.cc:186` 用默认构造函数 `NewObject` 创建 `Profile`（`Natives.kt:241` 的 `constructor() : this("")` 使用默认 `listOf()`）。
  - `jni.cc:233-245` 取出 `groups`/`capabilities` 字段后调用 `fillIntArray(env, groupList, ...)` / `addIntToList(env, capList, ...)`。
  - `jni.cc:85-103` 的 `fillIntArray`/`addIntToList` 反射调用 `List.add(Object)`。
- **最小修复方向**：恢复 `mutableListOf()`；或 JNI 不修改传入列表，而是新建 `ArrayList` 回填后 `SetObjectField` 回写。
- **是否已本地复核**：是。已本地读码复核 `Natives.kt:201-242`、`jni.cc:85-103/180-246`；未编译/装机（只读约束）。

### [P1] theme_store_token 旧明文清理三处漏调 apply，登出/Keystore 失败后可复活旧令牌 — app/src/main/java/com/sukisu/ultra/data/repository/SettingsRepositoryImpl.kt:218

- **由哪次修复引入**：B3 F8（`themeStoreToken` 加密落盘、兼容旧明文迁移、失败关闭）新增的 `migratePlaintextThemeToken`/`saveThemeToken`。
- **触发条件**：旧版明文 `theme_store_token` 仍在 `prefs`（settings prefs）中时读取（触发迁移），或随后执行登出（写入空串）/Keystore 不可用导致加密失败清空令牌。
- **直接后果**：
  1. 清理旧明文的 Editor 从未提交，**明文 `theme_store_token` 继续留在普通 prefs 磁盘文件中**，迁移/失败关闭目标未达成。
  2. 登出或加密失败后 `themeAccessPrefs` 中已删键，但 `prefs` 中旧明文仍在；下次 `readThemeToken()` 回退读 `prefs`，命中旧明文并直接返回，**已登出的旧令牌复活并被继续使用**。
- **最小证据**：
  - `SettingsRepositoryImpl.kt:218`：`runCatching { prefs.edit().remove(THEME_TOKEN_KEY) }`；同病 `:228`、`:237`。`SharedPreferences.Editor.remove()` 只改缓冲，必须再 `apply()/commit()` 才落盘；`runCatching` 包住返回的 Editor 不会提交。
  - 同文件旧代码是正确的：`:181`、`:191` 均为 `prefs.edit().remove(key).apply()`；`:217/:227/:234` 用 `prefs.edit { ... }` 扩展（内部会 apply）。
  - 回退读取在 `:201-206`：`themeAccessPrefs.getString(...) ?: prefs.getString(...) ?: return ""`，无 `v1:` 前缀即 `return raw`。
- **最小修复方向**：三处改为 `prefs.edit { remove(THEME_TOKEN_KEY) }` 或补 `.apply()`；迁移路径仅在密文成功写入 `themeAccessPrefs` 后删 prefs 旧值；清空/保存失败路径也要真正落盘删除。补一条「先放 prefs 明文 → 读触发迁移 → 断言 prefs 键消失且 themeAccessPrefs 为密文」的单测。
- **是否已本地复核**：是。已本地读码并核对 Android `SharedPreferences.Editor` 提交语义；未编译/装机。

## P2 发现

### [P2] Payload REPLACE 短写重试循环未推进写偏移，第二次定位写覆盖已写头部 — app/src/main/java/com/sukisu/ultra/core/tasks/Payload.kt:303

- **由哪次修复引入**：B1 P3-1「Payload REPLACE 循环写」只把单次 `write(buffer, outOffset)` 包进 `while (dataBuffer.hasRemaining())`，定位参数仍用常量 `outOffset`。
- **触发条件**：`FileChannel.write(ByteBuffer, long)` 对 REPLACE 数据发生短写（允许行为，例如写入被中断/存储压力）。
- **直接后果**：第一次短写后 buffer position 前进，第二次仍从 `outOffset` 写剩余字节，覆盖已写头部，镜像数据错位；若 `write` 返回 0 还会死循环。
- **最小证据**：`Payload.kt:302-304` 循环中 `outChannel.write(dataBuffer, outOffset)` 恒用 `outOffset`；同文件 `REPLACE_BZ/REPLACE_XZ` 分支 `:319` 正确写为 `outChannel.write(buffer, outOffset + bytesWritten)`。
- **最小修复方向**：累计已写字节 `written`，每次 `write(buffer, outOffset + written)`，并对 `write <= 0` 判失败，避免死循环。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P2] 关闭伪装开关时未取消防抖落盘任务，陈旧值会回写覆盖关闭状态 — app/src/main/java/com/sukisu/ultra/ui/screen/install/InstallScreen.kt:626

- **由哪次修复引入**：B6 P2-2「伪装名/版本输入 400ms 防抖 + 共享 Mutex + 离开页面取消防抖任务」。
- **触发条件**：在伪装输入框输入内容后 400ms 内关闭伪装开关。
- **直接后果**：关闭分支（`:626-632`）直接另起协程写 `default`，没有 `cancel()` 尚在 `delay(400)` 的 `spoofReleaseJob/spoofVersionJob`，也没有走 `spoofSaveMutex`；防抖 Job 稍后醒来用闭包捕获的旧文本写回，root 配置被旧伪装值覆盖。下次进入页面预填会重新出现旧值，关闭没有持久化。
- **最小证据**：`InstallScreen.kt:620-635` 关闭分支无 cancel；`:639-647`、`:653-661` 每个防抖 Job 捕获旧 `it` 且都调用 `saveUnameValue/saveBuildTimeValue`；只有 `:149-153` 的 `DisposableEffect` 会取消。
- **最小修复方向**：关闭分支先 `spoofReleaseJob?.cancel(); spoofVersionJob?.cancel()`，再在同一 `spoofSaveMutex` 内写 `default`。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P2] 离开页面直接取消未落盘的防抖任务，用户最后一次输入丢失 — app/src/main/java/com/sukisu/ultra/ui/screen/install/InstallScreen.kt:149

- **由哪次修复引入**：同 B6 P2-2 的防抖 + `DisposableEffect` 离开取消实现。
- **触发条件**：用户修改伪装 release/version 后 400ms 内离开安装页（返回/切换页面）。
- **直接后果**：`onDispose` 直接 `cancel()` 两个 Job（`:149-153`），最后一次输入从未写入 `SuSFSManager`；下次进页从内核读回旧值，改动丢失。修复前是输入即异步写，没有这段 400ms 确定丢数据的窗口。
- **最小证据**：`:149-153` 只有 cancel 没有 flush；唯一写盘入口在 `:640-647`、`:654-661` 的 `delay(400)` 之后，没有其他离开时落盘路径。
- **最小修复方向**：保存最新待写入值并在离开时用不随 composition 取消的作用域落盘（或取消前同步/异步 flush 最后值）；不要仅 cancel。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P2] IPv6 私网判定用裸前缀匹配，公网域名 fdic.gov/fc2.com/fe80.example.com 被放行明文 HTTP — app/src/main/java/com/sukisu/ultra/data/repository/RepoSourceRepository.kt:293

- **由哪次修复引入**：B3 F6 新增的 `isPrivateOrLoopbackHost` / `plaintextHttpAllowed`。
- **触发条件**：用户添加 `http://fdic.gov/...`、`http://fc2.com/...`、`http://fe80.example.com/...` 等公网 http 源。
- **直接后果**：`host.startsWith("fd") || host.startsWith("fc") || host.startsWith("fe80")` 未限定 IPv6 字面量（含冒号），公网域名被误判为私网，绕过「公网 http 必须 HTTPS」门禁，索引与模块包走明文链路，存在中间人替换面。
- **最小证据**：`RepoSourceRepository.kt:293` 为裸前缀判断；`:270-274` `plaintextHttpAllowed` 对 `http://` 直接调用该函数；单测 `RepoSourceRepositoryTest` 仅覆盖 IP 字面量与数字段边界，未覆盖域名前缀。
- **最小修复方向**：仅当 `host` 是 IPv6 字面量（如包含 `:`）才走 ULA/链路本地判断（按 IPv6 解析校验 `fc00::/7`、`fe80::/10`），域名一律按公网处理；补域名反例单测。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P2] MCP 恢复时敏感头只按头名关键字过滤，任意命名的凭据头仍会随归档写回 — app/src/main/java/com/sukisu/ultra/ai/host/AiBackupCodec.kt:242

- **由哪次修复引入**：P1-3 加固恢复过滤时，`sanitizeForRestore`/`cleanNewHeaders`/`mergeMcpHeaders` 只调用 `isSensitiveHeaderName(name)`（内部是 `AiAdvancedOptions.isCredentialName`，按 `key/token/secret/...` 子串）。
- **触发条件**：归档里 MCP 服务器的自定义请求头名字不含关键字（如 `X-My-Service-Id`、`CF-Access-Identity`），但值是凭据；恢复到新设备或恢复同 id 服务器时。
- **直接后果**：该值被保留/写入（同 id 时还会覆盖本机同名头）；确认页只展示头名、不展示值，用户无法从确认卡识别它是凭据，违背「敏感请求头不随归档跨设备写回」的口径。导出侧 `redact(AiMcpServer)`（`:647-648`）清空全部 MCP 头值，`containsSecrets`（`:300`）也把任意非空 MCP 头值算密钥，`AiAdvancedOptions`（`:147-148`）对任意非空 header 值判敏感，三处口径与本处不一致。
- **最小证据**：`AiBackupCodec.kt:240-252` 仅 `if (isSensitiveHeaderName(name))` 跳过，否则 `safeHeaders[name] = value`；`:496-497`、`:503-511` 同口径；`isSensitiveHeaderName` 定义在 `:270`。
- **最小修复方向**：恢复侧与导出/高级选项口径统一，对归档带来的 MCP 头值一律不自动采用（本机已有头保留），或把头值非空一律视为敏感并过滤；确需保留非敏感头时应在确认页同时明示值来源/风险并显式勾选。
- **是否已本地复核**：是。已本地读码复核 `AiBackupCodec.kt` 全部头处理与 `AiAdvancedOptions.kt:132-150`；未编译/装机。

## P3 发现

### [P3] ProGuard 保留规则指向不存在的「嵌套类」，实际桥接类是顶层类 — app/proguard-rules.pro:19

- **由哪次修复引入**：B1 P2-1 把旧 `com.sukisu.nova...DynamicWallpaperBridge` 改为 `...DynamicWallpaperBackground$DynamicWallpaperBridge`。
- **触发条件**：release R8 minify。
- **直接后果**：该条 `-keepclassmembers` 匹配不到任何类（空规则）；`app/.../ui/component/background/DynamicWallpaperBackground.kt:303` 是文件顶层 `private class DynamicWallpaperBridge`，JVM 类名不含 `$DynamicWallpaperBackground`。所幸 `proguard-rules.pro:23-25` 的通用 `@JavascriptInterface` 兜底仍保留方法，**未造成运行时断裂**。
- **最小证据**：`proguard-rules.pro:19` 的类名与 `DynamicWallpaperBackground.kt:303` 的顶层声明不一致。
- **最小修复方向**：规则改为 `com.sukisu.ultra.ui.component.background.DynamicWallpaperBridge`，并更正注释「私有嵌套类」。
- **是否已本地复核**：是。已本地读码核对；未跑 R8。

### [P3] STORED 条目把 size <= 0 一律判非法，零字节 STORED 文件被过度拦截 — app/src/main/java/com/sukisu/ultra/core/tasks/ExtractImage.kt:152

- **由哪次修复引入**：B1 P3-3「ExtractImage STORED 拒绝 size<=0 并循环读满映射区」。
- **触发条件**：待提取 zip 内存在合法空文件且以 STORED 方式存储（`size=0`）。
- **直接后果**：原本 `map(0)`/`slice(0)` 可正常产出空文件，现在直接抛 `IOException` 中断提取。
- **最小证据**：`ExtractImage.kt:152-154` 用 `entry.size <= 0`；`:162-163` 映射与切片长度本来就按 `entry.size` 计算。
- **最小修复方向**：仅拒绝 `entry.size < 0`；`size == 0` 直接创建空文件或短路返回，不调用 `FileChannel.map(0)`。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P3] fetchTotalSize 在 206 响应缺 Content-Range 时回退 Content-Length，会把分片长度当整包大小 — app/src/main/java/com/sukisu/ultra/core/utils/DataSourceChannel.kt:240

- **由哪次修复引入**：B1 P3-2「fetchTotalSize 放宽 `bytes */<size>` 并回退 Content-Length」。
- **触发条件**：服务器对 `Range: bytes=0-0` 返回 206 但缺少 `Content-Range`（不规范响应）。
- **直接后果**：206 响应的 `Content-Length` 是本次分片长度（通常为 1）而非整包大小，被当作总大小返回，后续读取按 1 字节提前结束或判断异常；旧行为是缺 `Content-Range` 直接报错。
- **最小证据**：`DataSourceChannel.kt:237-244` 的 `?: response.header("Content-Length")?.toLongOrNull()` 位于 206 分支内。
- **最小修复方向**：206 且缺少 `Content-Range` 时保持失败关闭抛 `Invalid Content-Range`；不要用分片 `Content-Length` 推导总大小。
- **是否已本地复核**：是。已本地读码复核；未跑网络请求。

### [P3] TemplateImportSummary 的失败条数被调用方丢弃，部分失败仍只提示「导入成功」 — app/src/main/java/com/sukisu/ultra/ui/screen/template/TemplateScreen.kt:88

- **由哪次修复引入**：B3 F9 / B4 P2-1/P3-2 接口改为 `Result<TemplateImportSummary>`。
- **触发条件**：剪贴板导入的模板中一部分 id 不合规或写入失败，其余成功。
- **直接后果**：`TemplateRepositoryImpl` 已正确计数，`TemplateViewModel:73-75` 也透传 `summary`，但 `TemplateScreen.kt:88` 成功回调 `onSuccess = { ... }` 不接参数，`failed` 永远不展示，用户只看到通用「导入成功」，不知有模板被跳过。
- **最小证据**：`TemplateScreen.kt:86-93` 回调体无 `summary` 引用；`TemplateViewModel.kt:68-76` 已把 `summary` 传给回调。
- **最小修复方向**：成功回调使用 `summary`，`failed > 0` 时展示「成功 X 条、跳过 Y 条」；或增加带计数的文案资源（中英成对）。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P3] keybox 选档：输入流为 null 被误判为「文件过大」 — app/src/main/java/com/sukisu/ultra/ui/screen/modulerepo/ColumnWizardScreen.kt:1028

- **由哪次修复引入**：B5 P3-4「keybox 读取带上限 1MiB，超限走新错误文案」；双主题同一逻辑，Material 侧在 `:2458`。
- **触发条件**：`contentResolver.openInputStream(uri)` 返回 `null`（provider 拒绝/无权限但未抛异常）。
- **直接后果**：`bytesResult.getOrNull()` 为 null 且不是 failure，落入 `bytes == null` 分支，提示 `column_wizard_keybox_too_large`（文件过大），而非空/无权限文案；提示误导，功能不中断。
- **最小证据**：`ColumnWizardScreen.kt:1018-1028`（Miuix）与 `:2447-2458`（Material）的 `?.use` 对流为 null 直接产出 null，`when` 无法区分「超上限」与「无流」。
- **最小修复方向**：在进入 reader 前先判 `openInputStream(uri) ?: 返回空/权限错误`；或让读函数返回可区分的失败原因。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P3] 横幅 URL 私网门禁复制了裸前缀 IPv6 判断，公网域名被误拦 — app/src/main/java/com/sukisu/ultra/ui/screen/modulerepo/RepoUrlGate.kt:58

- **由哪次修复引入**：B5 P3-5 新增 `isSafeBannerUrl`，其私有 `isPrivateOrLoopbackHost` 从 `RegistryUrls` 复制，保留 `startsWith("fd"/"fc"/"fe80")`。
- **触发条件**：模块远程横幅 URL 主机为 `fc2.com`、`fdic.gov`、`fe80.example.com` 等公网域名。
- **直接后果**：`isSafeBannerUrl` 误判为私网返回 false，横幅不加载（安全上为误拦，非绕过；与 P2 RepoSource 同根因）。
- **最小证据**：`RepoUrlGate.kt:58` 裸前缀判断；`isSafeBannerUrl` 在 `:36-40` 直接返回 `!isPrivateOrLoopbackHost(host)`；`ModuleBanner.kt:64-65` 不通过则 `return null`。
- **最小修复方向**：同 P2 RepoSource，仅在 IPv6 字面量下判 ULA/链路本地；最好抽公共工具，避免多处复制漂移。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P3] 取消入口移除后 cancelRun 成为无调用方死代码 — app/src/main/java/com/sukisu/ultra/ui/viewmodel/ScriptRunViewModel.kt:180

- **由哪次修复引入**：B6 P3-1 移除脚本运行页顶栏取消按钮与 `ExecuteModuleActionScreenActions.onCancel`。
- **触发条件**：无运行路径调用；全仓 main/test grep `cancelRun(` 仅命中定义本身。
- **直接后果**：无运行时影响，残留公共 API 死代码与维护误导。
- **最小证据**：`ScriptRunViewModel.kt:174-184` 定义；`ScriptRunScreen.kt:135-140` 已无取消入口，全仓无引用。
- **最小修复方向**：确认不再需要取消能力后删除 `cancelRun()` 及 `runJob` 仅为其存在的状态；若保留则加注释说明预留用途。
- **是否已本地复核**：是。已本地/子代理 grep 全仓确认无调用；未编译。

### [P3] 脚本运行页注释仍指向已移除的「取消」入口 — app/src/main/java/com/sukisu/ultra/ui/screen/scriptrun/ScriptRunScreen.kt:67

- **由哪次修复引入**：同 B6 P3-1 移除取消入口。
- **触发条件**：阅读/维护代码时误导。
- **直接后果**：注释写「要退出走顶栏的『取消』入口」，但界面已无该入口，实际运行中返回被拦截、只能等结束；不影响运行。
- **最小证据**：`ScriptRunScreen.kt:67` 注释原文；`:68-72` 的 `isBackEnabled = running` 与 `onBack = if (finished) navigator.pop()`。
- **最小修复方向**：更新注释为「运行期间返回被拦截，执行完成到终态后可返回」。
- **是否已本地复核**：是。已本地读码对照；未编译。

### [P3] 确认页读取本机 systemPrompt 失败时按空处理，与注释声明的保守口径相反 — app/src/main/java/com/sukisu/ultra/ai/host/AiBackupController.kt:445

- **由哪次修复引入**：P1-3 抽出 `aiSettingsFactsFrom`/`aiSettingsFacts` 时，`runCatching { AiSettings.load().systemPrompt }.getOrNull().orEmpty()`。
- **触发条件**：`AiSettings.load()` 抛异常导致本机提示词读取失败（生产很少见）。
- **直接后果**：`localPrompt` 落为空串，确认页走「本机无提示词、归档提示词将应用」文案；但真实恢复时若本机其实有提示词会保留本机不覆盖，确认页与实际行为不一致，也违背 `:443-444` 注释「失败时按已有保守处理」。
- **最小证据**：`AiBackupController.kt:445` 的 `.getOrNull().orEmpty()`；`:443-444` 注释与 `:495-498` 分支文案。
- **最小修复方向**：读取失败时使用代表「本机已有提示词」的保守哨兵值，让确认页显示 BLOCKED/保留本机口径。
- **是否已本地复核**：是。已本地读码复核；未编译/装机。

### [P3] 新增测试 AiChatViewModelTest 留有未使用的 waitUntil 方法 — app/src/test/java/com/sukisu/ultra/ai/AiChatViewModelTest.kt:288

- **由哪次修复引入**：P1-4 新增该测试文件时带入。
- **触发条件**：编译该测试类即产生 unused 告警。
- **直接后果**：无运行影响，测试债；方法 `:288-294` 全文无调用点。
- **最小证据**：`AiChatViewModelTest.kt:288` 定义；同文件及测试目录 grep 仅有该定义。
- **最小修复方向**：删除该方法，或把同文件 `syncAfterRestore` 用例里的手写轮询替换为它。
- **是否已本地复核**：是。已本地/子代理 grep 确认；未编译。

### [P3] AiSettingsSecurityTest 末尾 assertNull 永不失败，未覆盖任何行为 — app/src/test/java/com/sukisu/ultra/ai/AiSettingsSecurityTest.kt:113

- **由哪次修复引入**：P1-4 新增该测试文件。
- **触发条件**：该用例从未保存过 `advanced_options`。
- **直接后果**：`assertNull(prefs.rawString("advanced_options"))` 只是确认初始为空，不会发现回归；虽然其他用例已覆盖核心敏感/非敏感分支，但该断言给人已覆盖额外路径的错觉。
- **最小证据**：`AiSettingsSecurityTest.kt:88-113` 全程只调用 `AiAdvancedOptions` 纯函数，无 `AiSettings.save`；`prefs.rawString` 此时必为 null。
- **最小修复方向**：删除该断言，或先写入一个含凭据 JSON 调用 `AiSettings.save` 后再断言普通 prefs 无该键（与 `staleSensitivePlaintextIsRemovedOnFailedSave` 合并/相互独立均可）。
- **是否已本地复核**：是。已本地读码复核；未编译。

### [P3] FIX-RECORD 前文仍写 AI 残留“保持现状”，与追加章节“全修”自相矛盾 — docs/reports/2026-12-17-full-app-review/fix-notes/FIX-RECORD.md:112

- **由哪次修复引入**：追加「AI 旧审查残留全修」章节时未回改前文 B9 记录与保留项汇总。
- **触发条件**：文档读者按前文判断修复状态。
- **直接后果**：`FIX-RECORD.md:112` 还写 P1-2 明文降级仍存在、P1-3 原样写回仍存在、P1-4 直测仍缺；`:121` 保留项汇总仍列「AI 旧审查残留…保持现状并记录」；但 `:131-184` 已声明三项全修。文档自相矛盾，易误判当前状态。
- **最小证据**：`:112`、`:121` 与 `:133`、`:135-173` 文本相互冲突。
- **最小修复方向**：更新 B9 记录与保留项汇总，标注「已于 2026-12-17 追加章节全部处理」，或明确该段为历史快照并加指向追加章节的提示。
- **是否已本地复核**：是。已本地读文件核对。

## 非 P 级建议 / 备注

1. `jni.cc:179`、`:317` 两处 `copyBounded(...)` 返回值未检查；入口已按同长度校验实际不会失败，建议补齐与其它调用点一致的失败分支（健壮性，不计 P 级）。
2. `AiAdvancedOptions.isCredentialName` 使用子串匹配（如 `key`），可能把 `X-Monkey-Id` 之类的无害头判敏感；属于失败关闭方向，可后续按分词边界降低误杀。
3. `TemplateRepositoryImpl.importTemplates` 在校验失败时抛 `Exception("invalid templates: $jsonString")`、全失败抛英文 `no valid templates imported`，界面直接显示 `it.message`；若面向中文用户建议改资源/本地化文案（非本次引入的异常信息片段，全失败文案为本次新增）。
4. `plaintextHttpAllowed` 只按字面 IP 判定，局域网主机名（如 `http://nas.local`）会被按公网拒绝；与「不解析 DNS」的口径一致，如需支持可后续评估。
5. 既有但非本次引入、不计入本轮发现：`AiSettings.save()` 主 prefs 块在密钥加密失败时仍会 `remove(KEY_API_KEY)`/`remove(KEY_PROVIDERS)`（`AiSettings.kt:817-818`，父提交已存在）；`RegistryUrls.kt:211` 有同款 IPv6 裸前缀判定（本次未改）。

## 各审查维度核对结论

1. **修复是否真正解决原问题**：大部分成立（如 `ColumnRollbackStore` 传原始 moduleId、Proxy 取消放行、KsuCli/WebView spawn 引号化、WebUI 文件名清洗、ZipFileIntentHandler 512MB 上限、KernelFlash 全局锁释放、AI 设置敏感选项失败关闭与确认闸门、41 条 AI 测试数量与断言都真实存在）。但 P1-2 迁移清理漏 `apply`、P1-3 MCP 任意命名头值未过滤、B1 `listOf` 改动导致 JNI 失败，属于未真正闭合或修复引入回归。
2. **回归/兼容重点项**：
   - KernelSUApplication 解锁拆分：未发现重复初始化/接收器泄漏，结构正确。
   - JNI 字符串拷贝边界：`copyBounded` 方向正确，未发现新的越界；但 `Natives.kt` 的 `listOf` 改动是明确回归（P1）。
   - ProGuard：规则类名写错（P3），通用注解兜底仍保留，未见 release 必崩。
   - RepoSource 拒绝公网 http：主体生效，但 IPv6 裸前缀判定可被 `fdic.gov`/`fc2.com` 等域名绕过（P2）。
   - themeStoreToken 加密与旧明文迁移：加密/读取逻辑正确，但三处清理 prefs 漏 apply（P1）。
   - TemplateImportSummary / AmendTemplate：接口与调用方均已适配；失败计数 UI 未用（P3）；`TemplateEditorUtilsIdTest` 真实驱动白名单。
   - KsuCli 引号化：`shellQuote/shellArg/ksudShellArg` 语义一致，未发现破坏原命令。
   - SuSFSConfig 白名单：17 个 key 与 Rust 侧一致，全仓调用均使用 `KEY_*` 常量，无合法配置被误删或注入绕过；键值均 `shellQuote`。
   - InstallScreen 防抖：互斥串行化正确，但关闭开关不取消、离开直接取消两个生命周期缺口（两条 P2）。
   - DownloadManager 失败回调：默认 null 向后兼容，成功/失败/复用竞态处理正确。
   - ColumnWizardViewModel 字符串资源：资源 key 中英成对、占位符一致；keybox 空流误报（P3）。
   - WebViewInterface spawn：程序名与每个 argv 均引号化，正确。
   - ZipFileIntentHandler 上限：超限删半截返回 null，调用方兼容，正确。
   - Bitmap recycle：BackgroundCrop 两处 recycle 有 `!isRecycled`/`!==loaded` 守卫，保存期间关闭按钮/返回被禁用；未发现可复现复用崩溃路径（子代理静态复核通过）。
   - LazyColumn 拆分：SuSFSMiuix/InstallMiuix 拆为独立 item，未改变原有可见性与排列顺序。
   - KernelFlash 全局锁：获取失败、`tryStartFlashing` 失败、`start()` 异常及 worker 成功/失败/取消 finally 均释放，持有者匹配无双放。
   - AI 设置失败关闭：敏感高级选项不写明文、非敏感可降级、遗留敏感明文会删、旧值本次可读；新增测试覆盖真实分支。既有 `AiSettings.kt:817-818` 清理行为非本次引入。
   - AI 备份过滤 headers/systemPrompt：确认闸门与 systemPrompt 保护、同 id 保留本机头逻辑成立；MCP 头仅按名字判定存在任意命名凭据头缺口（P2）。
   - AI 41 条测试：文件、数量、断言与 FIX-RECORD 一致；fake 真实驱动目标类，无 `@Ignore`/错误原因通过；仅 1 个无意义断言与 1 个未用 helper（两条 P3）。
3. **双主题成对**：抽查的 SuSFS/Install/BackgroundCrop/AppProfile/Template/Module/Kstat/BackupRestore 等 Material/Miuix 改动成对；未发现新成对缺失（继续跳过图标混用）。
4. **资源 key 与占位符**：全量解析结果 `values/strings.xml` 3208 key、`values-zh-rCN/strings.xml` 3207 key；唯一缺失为既有 `module_update_progress_percent`（英文侧 `translatable="false"`，父提交已存在、本次未改，不计）；所有同名 key 占位符数量/类型一致（0 处不匹配）。本次提交新增/修改 key 双边成对。
5. **过度修改/死代码**：`ScriptRunViewModel.cancelRun` 死代码、`ScriptRunScreen` 陈旧注释、测试未用 `waitUntil`（三条 P3）；未发现超范围功能改动。
6. **FIX-RECORD 一致性**：AI 追加章节的文件清单、41 条测试统计与代码一致；B9/保留项汇总未同步更新造成自相矛盾（P3）；B3 F8「旧明文迁移」声明受 P1 缺陷影响未完全成立；B6 P2-2「离开取消」行为带来 P2 丢输入问题。

## 复审局限

- 按用户「只读」要求，本轮未执行 `gradlew test`/编译/R8/真机验证，未复跑上一轮测试；所有结论为静态代码与 diff 证据闭合，未做运行时复现。
- 未覆盖审查报告正文与日志文件的文本正确性（按任务要求可略过代码审查）。