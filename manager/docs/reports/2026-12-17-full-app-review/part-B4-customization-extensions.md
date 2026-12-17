# B4「定制与扩展」只读代码审查分卷

- 审查日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查范围：`core/pkgrename/**`；`ui/screen/` 下的 `extensions`、`builtinzygisk`、`dynamicmanagers`、`umountmanager`、`appprofile`、`appicon`、`template`、`templateeditor`、`pkgrename`、`scriptrun`、`customtext`。
- 审查方式：只读核对源码（未编译、未装机、未提交）。除本文件外未修改任何源码、资源或构建文件。
- 说明：本卷只报当前可达、证据闭合的问题；偏好/命名/重构类内容放入「改进建议」。

## 严重度统计

| 等级 | 数量 |
|------|------|
| P0（直接越权/泄密/必现崩溃/数据破坏） | 0 |
| P1（安全兜底可绕开或核心功能明显错误） | 0 |
| P2（常见场景功能错误 / 明显规范违背） | 3 |
| P3（打磨与边界加固） | 5 |

---

## 覆盖清单

### 一、`core/pkgrename/**`（11 个，全部完整读取）

| 文件 | 读取状态 |
|------|----------|
| `AxmlEditor.kt` | 完整读取 |
| `ApkV2Signer.kt` | 完整读取 |
| `X509SelfSigned.kt` | 完整读取 |
| `LocalSigningKey.kt` | 完整读取 |
| `ManagerKeyProvider.kt` | 完整读取 |
| `PackageNameUtils.kt` | 完整读取 |
| `PackageRenameCoordinator.kt` | 完整读取 |
| `ApkRepackager.kt` | 完整读取 |
| `PackageRenameEngine.kt` | 完整读取 |
| `PackageRenameInstaller.kt` | 完整读取 |
| `RenameJournal.kt` | 完整读取 |

### 二、`ui/screen/extensions/**`（14 个，全部完整读取）

`CpuSpoofScreen.kt`、`ExtensionCardText.kt`、`ExtensionCatalog.kt`、`ExtensionPill.kt`、`ExtensionsScreen.kt`、`VersionSpoofRepository.kt`、`VersionSpoofScreen.kt`、`VersionSpoofViewModel.kt`、`ExtensionsScreenMaterial.kt`、`VersionSpoofMaterial.kt`、`VersionSpoofMiuix.kt`、`CpuSpoofMiuix.kt`、`CpuSpoofMaterial.kt`、`ExtensionsScreenMiuix.kt`。

### 三、`ui/screen/builtinzygisk/**`（5 个）

| 文件 | 读取状态 |
|------|----------|
| `BuiltinZygiskUiState.kt` | 完整读取 |
| `BuiltinZygiskScreen.kt` | 完整读取 |
| `BuiltinZygiskViewModel.kt` | 完整读取 |
| `BuiltinZygiskMiuix.kt` | 完整读取 |
| `BuiltinZygiskMaterial.kt` | 部分读取（1–40、560–590；PID 标签位置经检索确认） |

### 四、`ui/screen/dynamicmanagers/**`（3 个）

| 文件 | 读取状态 |
|------|----------|
| `DynamicManagersScreen.kt` | 完整读取（含 135–161 行确认框分支） |
| `DynamicManagersMiuix.kt` | 完整读取 |
| `DynamicManagersMaterial.kt` | 部分读取（1–120；UID/bytes 标签位置经检索确认） |

### 五、`ui/screen/umountmanager/**`（5 个，全部完整读取）

`UmountManagerUiState.kt`、`UmountManagerUtils.kt`、`UmountManagerMaterial.kt`、`UmountManagerScreen.kt`、`UmountManagerMiuix.kt`。

### 六、`ui/screen/appprofile/**`（5 个）

| 文件 | 读取状态 |
|------|----------|
| `AppProfileUiState.kt` | 完整读取 |
| `AppProfileUtils.kt` | 完整读取 |
| `AppProfileScreen.kt` | 完整读取 |
| `AppProfileMiuix.kt` | 完整读取 |
| `AppProfileMaterial.kt` | 部分读取（1–180；模板列表/详情调用点经检索确认） |

### 七、`ui/screen/appicon/**`（6 个）

| 文件 | 读取状态 |
|------|----------|
| `AppIconGrid.kt` | 完整读取 |
| `AppIconPreview.kt` | 完整读取 |
| `AppIconUiState.kt` | 完整读取 |
| `AppIconScreen.kt` | 完整读取 |
| `AppIconScreenMiuix.kt` | 完整读取 |
| `AppIconScreenMaterial.kt` | 部分读取（1–50；结构与 Miuix 镜像，未发现额外问题） |

### 八、`ui/screen/template/**`（4 个）

| 文件 | 读取状态 |
|------|----------|
| `TemplateScreen.kt` | 完整读取 |
| `TemplateUiState.kt` | 完整读取 |
| `TemplateMiuix.kt` | 完整读取 |
| `TemplateMaterial.kt` | 部分读取（UID/GID 标签位置经检索确认；未完整通读） |

### 九、`ui/screen/templateeditor/**`（5 个）

| 文件 | 读取状态 |
|------|----------|
| `TemplateEditorUiState.kt` | 完整读取 |
| `TemplateEditorUtils.kt` | 完整读取 |
| `TemplateEditorScreen.kt` | 完整读取 |
| `TemplateEditorMiuix.kt` | 完整读取 |
| `TemplateEditorMaterial.kt` | 部分读取（1–60；结构与 Miuix 镜像） |

### 十、`ui/screen/pkgrename/**`（4 个）

| 文件 | 读取状态 |
|------|----------|
| `PackageRenameController.kt` | 完整读取 |
| `PackageRenameScreen.kt` | 完整读取 |
| `PackageRenameMiuix.kt` | 完整读取 |
| `PackageRenameMaterial.kt` | 部分读取（1–70；结构与 Miuix 镜像） |

### 十一、`ui/screen/scriptrun/**`（4 个）

| 文件 | 读取状态 |
|------|----------|
| `ScriptRunUiState.kt` | 完整读取 |
| `ScriptRunScreen.kt` | 完整读取 |
| `ScriptRunMiuix.kt` | 完整读取 |
| `ScriptRunMaterial.kt` | 部分读取（1–60；结构与 Miuix 镜像） |

### 十二、`ui/screen/customtext/**`（1 个，完整读取）

`CustomTextScreen.kt`。

### 十三、为核对安全/并发而读取的支撑文件（范围外但被上述文件直接调用）

| 文件 | 读取状态 |
|------|----------|
| `data/repository/ExtensionRepository.kt` | 完整读取 |
| `ui/viewmodel/ExtensionsViewModel.kt` | 完整读取 |
| `data/repository/TemplateRepositoryImpl.kt` | 完整读取 |
| `data/model/TemplateInfo.kt` | 完整读取 |
| `ui/viewmodel/TemplateViewModel.kt` | 完整读取 |
| `data/script/ScriptCommand.kt` | 完整读取 |
| `data/script/ScriptPackage.kt` | 完整读取 |
| `data/script/ScriptRepository.kt` | 完整读取 |
| `data/script/ScriptParams.kt` | 完整读取 |
| `ui/viewmodel/ScriptRunViewModel.kt` | 完整读取 |
| `ui/component/profile/TemporaryRoot.kt` | 完整读取 |
| `ui/util/AppIconPackStorage.kt` | 完整读取 |
| `ui/util/KsuCli.kt` | 分段读取（65、995–1035、1240–1320、1700–1790、1951、2182–2400） |
| `app/src/main/AndroidManifest.xml` | 检索核对（接收器导出属性） |

**未读完/未验证项**：见文末「未验证项」。

---

## Finding 列表

### P2-1 模板导入在全部条目失败时仍提示「导入成功」

- **标题**：剪贴板模板逐条容错后，成功/失败计数缺失，0 条导入也走成功回调。
- **位置**：`data/repository/TemplateRepositoryImpl.kt:52-61`（`importTemplates`）；调用方 `ui/viewmodel/TemplateViewModel.kt:67-75`、`ui/screen/template/TemplateScreen.kt:86-93`。
- **触发条件**：从剪贴板粘贴一段非法/结构不匹配的模板 JSON（或每条的 `id` 都不合规），点「从剪贴板导入」。
- **直接后果**：`importTemplates` 内部对每条 `runCatching` 吞掉异常，外层 `runCatching` 永远不会抛错，因此返回 `Result.success`；界面弹出 `app_profile_template_import_success`，但实际没有写入任何模板。用户误以为导入成功，排查时容易误判。
- **最小证据**：
  ```kotlin
  (0 until array.length()).forEach { i ->
      runCatching {
          val template = array.getJSONObject(i)
          val id = template.getString("id")
          template.put("local", true)
          setAppProfileTemplate(id, template.toString())
      }.onFailure { e ->
          Log.e(TAG, "ignore invalid template: $array", e)
      }
  }
  ```
  没有成功计数器，也没有在「0 成功」时返回失败。
- **最小修复方向**：记录成功条数；`array.length() > 0 && successCount == 0`（或全部失败）时返回 `Result.failure(...)`，让界面走失败文案；可在成功文案里带上实际导入条数。
- **复核状态**：已本地复核（只读核对源码）；未真机验证。

### P2-2 应用配置页在主线程同步执行 root shell，存在卡顿/ANR 风险

- **标题**：`remember { listAppProfileTemplates() }` 与 `getTemplateInfoById(...)` 在组合/回调线程同步跑 root 命令。
- **位置**：
  - `ui/screen/appprofile/AppProfileMiuix.kt:232`（`val templates = remember { listAppProfileTemplates() }`）
  - `ui/screen/appprofile/AppProfileMaterial.kt:185`（同上）
  - `ui/screen/appprofile/AppProfileMiuix.kt:384`（模板下拉切换时 `getTemplateInfoById(selected)`，内部 `getAppProfileTemplate(id)` 同步 `exec()`）
  - 被调函数：`ui/util/KsuCli.kt:1019-1023`、`ui/viewmodel/TemplateViewModel.kt:84-90`。
- **触发条件**：进入某个应用的配置页（授权状态下模板分组会渲染）；或在模板下拉里切换到某个模板。
- **直接后果**：`remember`  lambda 运行在主线程，`Shell.exec()` 阻塞等待 daemon 返回；设备慢/daemon 忙时主线程被占用，表现为掉帧、弹窗迟滞，极端情况下触发 ANR。同页 `AppProfileScreen.kt:106-113` 已经把 `getSepolicy` 挪到 `Dispatchers.IO`，此处遗漏。
- **最小证据**：
  ```kotlin
  val templates = remember { listAppProfileTemplates() }   // 主线程同步 root shell

  // KsuCli.kt
  fun listAppProfileTemplates(): List<String> {
      val shell = getRootShell()
      return shell.newJob().add("${getKsuDaemonPath()} profile list-templates").to(ArrayList(), null).exec().out
  }
  ```
- **最小修复方向**：把模板列表/详情读取放到 `LaunchedEffect` + `Dispatchers.IO`，用状态（`State`/`mutableStateOf`）回灌；模板下拉切换的详情读取同样改为协程 + IO，避免在点击回调里阻塞主线程。
- **复核状态**：已本地复核（只读核对源码）；未真机/未压测。

### P2-3 多处用户可见文案硬编码，未走 stringResource（双主题均存在）

- **标题**：UID/GID/PID/USER/LOCAL/REMOTE/ID:/bytes/unknown 等标签在源码里写死，未进国际化资源。
- **位置**（行号已逐个核对）：
  - `ui/screen/appprofile/AppProfileMiuix.kt:300`（`"USER $userId"`）、`:306`（`"UID ..."`）；`AppProfileMaterial.kt:246`、`:252` 对应。
  - `ui/screen/builtinzygisk/BuiltinZygiskMiuix.kt:469`（`"PID $pid"`）；`BuiltinZygiskMaterial.kt:584` 对应。
  - `ui/screen/dynamicmanagers/DynamicManagersMiuix.kt:219`、`:246`（`"${it.certSize} bytes · ${it.hash}"`）；`DynamicManagersMaterial.kt:174`、`:201` 对应；`DynamicManagersScreen.kt:149`（`"unknown"` 与 bytes 摘要）、`:425`（`"UID $uid"`，Material 侧）/ Miuix 侧 `:455`。
  - `ui/screen/template/TemplateMiuix.kt:317`（`"LOCAL"`）、`:324`（`"REMOTE"`）、`:359`（`"UID: ..."`）、`:363`（`"GID: ..."`）；`TemplateMaterial.kt:243`（UID/GID 摘要）。
  - `ui/screen/scriptrun/ScriptRunScreen.kt:207`（`"ID: "` 前缀）。
- **触发条件**：非英文系统语言下打开上述页面。
- **直接后果**：标签与界面语言不一致；`bytes`、`unknown`、`LOCAL/REMOTE` 这类词无法本地化，属于规范违背（AGENTS 规则 3：用户可见文案必须走 `stringResource`）。
- **最小证据**：
  ```kotlin
  text = "LOCAL"                                   // TemplateMiuix.kt:317
  append("ID: ").append(id)                        // ScriptRunScreen.kt:207
  signatureLabel = signature?.let { "${it.certSize} bytes · ${it.hash}" } ?: "unknown"  // DynamicManagersScreen.kt:149
  ```
- **最小修复方向**：把这些标签/单位补进 `strings.xml`（带参数占位符，如 `dynamic_manager_signature_summary`、`template_local/remote`、`script_subtitle_id`），双主题统一引用；技术标签若确需保留英文，也应在资源里集中定义。
- **复核状态**：已本地复核（只读核对源码与行号）；未真机切换语言验证。

### P3-1 Miuix 分支混用 Material 图标，主题资源不统一

- **标题**：多个 Miuix 分支文件 `import androidx.compose.material.icons.*` 并直接喂给 miuix `Icon`，未用 `MiuixIcons`。
- **位置**（节选，均已核对导入与使用点）：
  - `ui/screen/appprofile/AppProfileMiuix.kt:40-42`（`AccountCircle`、`Check`），使用点 `:643`、`:677`。
  - `ui/screen/appicon/AppIconScreenMiuix.kt:36-39`（`AddToHomeScreen`、`ArrowBack`、`Check`、`FileUpload`），使用点 `:108`、`:257`、`:355`、`:421`。
  - `ui/screen/builtinzygisk/BuiltinZygiskMiuix.kt:11-13`（`CheckCircle`、`Extension`），使用点 `:403`、`:426`。
  - `ui/screen/template/TemplateMiuix.kt:40-44`（`Fingerprint`、`Group`、`Shield`、`Add`），使用点 `:190`、`:358`、`:362`、`:366`。
  - `ui/screen/extensions/VersionSpoofMiuix.kt:15-17`（`CheckCircle`、`ErrorOutline`）；`ui/screen/dynamicmanagers/DynamicManagersMiuix.kt:38-40`（`ArrowBack`、`Add`），使用点 `:133`、`:161`、`:292`、`:582`。
- **触发条件**：Miuix 主题下进入上述页面。
- **直接后果**：图标风格/笔画与 miuix 图标集不一致，暗色/动态配色下可能与 `colorScheme` 不跟随；属于规范偏离（AGENTS 规则 1）。
- **最小修复方向**：优先替换为 `MiuixIcons.Symbol.*` 对应语义；确无对应图标的，保留 Material 图标但在清单里注明理由。`PackageRenameMiuix.kt:443-458` 对 `ArrowDownward` 已写了选型注释，可作为先例。
- **复核状态**：已本地复核；未真机目检。

### P3-2 导入模板的 `id` 未套用编辑器侧的包名白名单

- **标题**：剪贴板导入路径只取 `id` 字符串，未经过 `isValidTemplateId` 正则校验；路径是否穿越取决于 daemon 落盘实现。
- **位置**：`data/repository/TemplateRepositoryImpl.kt:55-57`（`val id = template.getString("id"); setAppProfileTemplate(id, ...)`）；白名单在 `ui/screen/templateeditor/TemplateEditorUtils.kt:55-57`。
- **触发条件**：导入一份 `id` 含 `/`、`..`、反斜杠或控制字符的模板 JSON。
- **直接后果**：若 daemon 侧直接以 `id` 拼接模板文件路径，存在目录穿越/越权写文件的可能；当前仓库内看不到 daemon 落盘代码，无法闭合判定。Shell 层 `id` 已 `shellQuote`（`KsuCli.kt:1033`），无 shell 注入，但路径字符未过滤。
- **最小证据**：
  ```kotlin
  // 编辑器新建/保存走白名单
  fun isValidTemplateId(id: String): Boolean =
      Regex("""^([A-Za-z][A-Za-z\d_]*\.)*[A-Za-z][A-Za-z\d_]*$""").matches(id)

  // 导入路径未校验
  val id = template.getString("id")
  setAppProfileTemplate(id, template.toString())
  ```
- **最小修复方向**：在 `importTemplates` 里对每条 `id` 复用 `isValidTemplateId`，不合规即跳过并计入失败；同时确认 daemon 侧模板路径做了规范化与根目录约束。
- **复核状态**：部分复核（管理器侧已核对）；**daemon 侧落盘未验证**，见未验证项。

### P3-3 `AxmlEditor.rewriteStrings` 对截断/越界 chunk 缺少边界检查

- **标题**：遍历字符串池时直接读 `chunkSize` 并推进偏移，data 被截断时可能抛数组越界而非受控异常。
- **位置**：`core/pkgrename/AxmlEditor.kt`（`rewriteStrings` 内 `while (off < fileSize)` 分支，对照同文件 `listStrings` 的边界判断）。
- **触发条件**：待重打包 APK 的 `resources.arsc`/字符串池结构损坏或被截断。
- **直接后果**：`u32(data, off + 4)` 在越界时抛 `ArrayIndexOutOfBoundsException`，而不是包装成可理解的重打包失败；上层虽有 `try/catch`，但错误信息不够明确。
- **最小证据**：`listStrings` 里有 `if (off + chunkSize > data.size) throw ...` 一类边界判断；`rewriteStrings` 推进时未重复同等校验。
- **最小修复方向**：循环内补 `off + 4 <= data.size`、`chunkSize >= 0` 与 `off + chunkSize <= data.size` 判断，越界即抛 `IllegalStateException` 并带上偏移。
- **复核状态**：已本地复核；未构造损坏 APK 实测。

### P3-4 换包名控制器在主线程同步查询已安装包

- **标题**：`refreshJournal` 协程跑在 `Main.immediate`，`isPackageInstalled` 在主线程同步查 PackageManager。
- **位置**：`ui/screen/pkgrename/PackageRenameController.kt:160-199`（尤其 `:168`、`:187` 的 `isPackageInstalled(...)`）；作用域 `:32`。
- **触发条件**：进入换包名页面、journal 有待登记/已完成记录时。
- **直接后果**：PackageManager 查询虽通常较快，但在主线程执行属于 IO 越界；与 P2-2 同类，量级更小（一次查询）。
- **最小修复方向**：把 `isPackageInstalled` 判断包进 `withContext(Dispatchers.IO)`，结果回灌 `_state`。
- **复核状态**：已本地复核；未真机验证。

### P3-5 Keystore 不可用时降级为明文保存私钥（已知降级，建议加固）

- **标题**：设备/系统 Keystore 取密钥失败时，`LocalSigningKey` 回退到应用私有目录的明文私钥文件。
- **位置**：`core/pkgrename/LocalSigningKey.kt`（`read()`/`write()` 中 Keystore 异常分支）；`X509SelfSigned.kt`、`ManagerKeyProvider.kt` 配套。
- **触发条件**：Keystore 不可用、条目损坏或被系统重置。
- **直接后果**：换包名自签私钥以明文落盘；应用私有目录下普通应用不可直接读，但 root 进程/备份可能获取。代码注释已说明这是降级路径。
- **最小修复方向**：降级时在界面/日志明确提示安全等级下降；评估是否改用口令派生 + 可逆加密，或在 Keystore 恢复后自动迁移回硬件保护。
- **复核状态**：已本地复核；Keystore 各分支未在真机触发验证。

---

## 改进建议（不计入缺陷）

1. **脚本取消的进程语义**：`ScriptRunViewModel.cancelRun()`（`ui/viewmodel/ScriptRunViewModel.kt:180-184`）只取消协程，阻塞中的 root shell 不会被回滚；代码注释已如实说明。若后续需要「停止脚本」能力，应在 shell 层记录 pid 并在取消时终止进程组，而不仅是收尾目录。
2. **模板导入结果反馈**：`TemplateViewModel.importTemplates`（`ui/viewmodel/TemplateViewModel.kt:67-75`）可把仓库返回的成功条数透传到界面，避免成功文案与实际条数不符。
3. **Miuix 卡片整卡组合**：`AppProfileMiuix`、`CustomTextScreenMiuix`、`TemplateMiuix` 等在一个 `item`/`Card` 内放多行偏好项；当前分组/条目数量有限，性能可接受。若后续条目变长，可按 AGENTS 规则 9 把每行拆成独立 `item`。
4. **重复的双主题镜像**：`AppProfileMaterial`、`TemplateEditorMaterial`、`ScriptRunMaterial` 等与 Miuix 结构高度镜像，后续改文案/字段时注意双分支成对修改，避免单边遗漏（本卷未发现单边行为缺失）。
5. **日志中的敏感信息**：`KsuCli.kt:1007` 等把 `sepolicy`/模板内容打进 `Log.i`；建议 release 包下调日志级别，避免脚本规则/配置泄露到 logcat。

## 测试覆盖缺口（单列，不算缺陷）

- `core/pkgrename/**`：未看到针对 `AxmlEditor` 字符串池重写、V2 签名校验、journal 读写/回滚的单元测试或仪器测试。
- `data/script/**`：未看到 `ScriptPackage` 解压校验（Zip Slip、符号链接、重复条目、炸弹预算）与 `ScriptParams` 参数校验的测试用例。
- 模板导入/导出、应用配置写入与回滚：未看到针对「导入全失败」「sepolicy 写入失败后不残留授权」「临时授权到期撤销」的自动化测试。
- 图标包导入：未看到 ZIP 大小/条目数/位图维度上限相关的测试。

## 未验证项

1. **daemon 侧模板落盘路径**：P3-2 的路径穿越结论取决于 ksud daemon 如何用 `id` 拼模板文件路径，本仓库内未包含该实现，未闭合判定。
2. **真机主线程 IO 影响**：P2-2、P3-4 的卡顿/ANR 仅按源码路径推断，未在真机或慢速环境压测。
3. **脚本取消后的 shell 进程**：取消后底层 shell 是否仍在后台执行、目录清理是否完整，未真机验证；代码 `finally` 已用 `removeAsRoot(dir)` 兜底。
4. **Keystore 降级分支**：P3-5 的明文落盘仅在 Keystore 失败时触发，未在真机复现该分支。
5. **部分 Material 镜像文件**：`TemplateMaterial`、`TemplateEditorMaterial`、`ScriptRunMaterial`、`PackageRenameMaterial`、`AppIconScreenMaterial`、`BuiltinZygiskMaterial`、`DynamicManagersMaterial` 为部分读取，按与 Miuix 镜像结构核对，未发现额外行为缺陷；如需逐行确认应补读剩余段落。
