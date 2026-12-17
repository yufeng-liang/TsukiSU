# B2「备份与恢复」只读代码审查报告

- 日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查范围（以 Glob 实际结果为准，已排除 `build/` 产物）：
  - `app/src/main/java/com/sukisu/ultra/data/backup/**`
  - `app/src/main/java/com/sukisu/ultra/data/security/**`
  - `app/src/main/java/com/sukisu/ultra/data/modulezip/**`
  - `app/src/main/java/com/sukisu/ultra/ui/screen/settings/backup/**`
- 审查方式：只读静态核对源码，未修改任何源码 / 资源 / 构建文件，未编译、未装机、未提交。本批次未读取其他分卷结论，独立完成。
- 前置阅读：`AGENTS.md`（双主题 UiMode.Miuix / Material 规范、国际化、AI 接入契约）。

## 严重度统计

| 等级 | 数量 | 说明 |
| --- | --- | --- |
| P0 | 0 | 可直接越权 / 泄密 / 必现崩溃 / 数据破坏 |
| P1 | 0 | 高优先级安全兜底可绕开，或核心功能明显错误 |
| P2 | 0 | 常见场景功能错误 / 明显规范违背 |
| P3 | 4 | 打磨与边界加固 |

> 本批次未发现 P0/P1/P2 可达缺陷。备份/恢复主链路的路径校验、加解密、校验闸、回滚与取消处理整体闭环，详见下文各 Finding 的正向核对结论。

## 覆盖清单

### `data/backup/`（34 个，均已通读）

| 文件 | 读取情况 |
| --- | --- |
| `CredentialCipher.kt` | 已通读 |
| `DeterministicZip.kt` | 已通读 |
| `Redaction.kt` | 已通读 |
| `WebDavPaths.kt` | 已通读 |
| `RootFiles.kt` | 已通读 |
| `ShellRootFiles.kt` | 已通读 |
| `RunCatchingCancellable.kt` | 已通读 |
| `ZipModuleArchiver.kt` | 已通读 |
| `TransferProgress.kt` | 已通读 |
| `CloudProfiles.kt` | 已通读 |
| `BackupStorage.kt` | 已通读 |
| `KernelKmi.kt` | 已通读 |
| `KeystoreKeyProvider.kt` | 已通读 |
| `KsuModuleRestorer.kt` | 已通读 |
| `PartitionSnapshotSource.kt` | 已通读 |
| `StagingArea.kt` | 已通读 |
| `PartitionIo.kt` | 已通读 |
| `BackupManifest.kt` | 已通读 |
| `BackupPolicies.kt` | 已通读 |
| `Sha256.kt` | 已通读 |
| `WebDavBackupStorage.kt` | 已通读 |
| `WebDavPresets.kt` | 已通读 |
| `BackupRepository.kt` | 已通读 |
| `ArchiveNaming.kt` | 已通读 |
| `BackupEngine.kt` | 已通读 |
| `RepoConfigBackupSource.kt` | 已通读 |
| `BackupModels.kt` | 已通读 |
| `BackupLimits.kt` | 已通读 |
| `BackupReason.kt` | 已通读 |
| `AutoBackupRecord.kt` | 已通读 |
| `ModuleBackupSource.kt` | 已通读 |
| `BackupSource.kt` | 已通读 |
| `LocalBackupStorage.kt` | 已通读 |
| `AppSettingsBackupSource.kt` | 已通读 |

### `data/security/`（1 个，已通读）

| 文件 | 读取情况 |
| --- | --- |
| `AccountTokenStore.kt` | 已通读 |

### `data/modulezip/`（1 个，已通读）

| 文件 | 读取情况 |
| --- | --- |
| `ModuleZipArchive.kt` | 已通读 |

### `ui/screen/settings/backup/`（17 个）

| 文件 | 读取情况 |
| --- | --- |
| `BackupScreen.kt`（分发壳） | 已通读 |
| `BackupScreenMaterial.kt` | 已分块通读（大文件，按段读取） |
| `BackupScreenMiuix.kt` | 已分块通读（大文件，按段读取） |
| `BackupDetailMaterial.kt` | 已通读 |
| `BackupDetailMiuix.kt` | 已通读 |
| `BackupProgressDialogMaterial.kt` | 已通读 |
| `BackupProgressDialogMiuix.kt` | 已通读 |
| `RestoreProgressDialogMaterial.kt` | 已通读 |
| `RestoreProgressDialogMiuix.kt` | 已通读 |
| `BackupUiState.kt` | 已通读 |
| `BackupGrouping.kt` | 已通读 |
| `RestoreGate.kt` | 已通读 |
| `BackupLabels.kt` | 已通读 |
| `BackupListFormatter.kt` | 已通读 |
| `BackupLocation.kt` | 已通读 |
| `BackupOriginColors.kt` | 已通读 |
| `ModuleOptionText.kt` | 已通读 |

> 未读完：无。两个大文件（`BackupScreenMaterial.kt` / `BackupScreenMiuix.kt`）为分段通读，合规项另经静态 grep 复核（裸色值、硬编码中文、miuix/material 串味）。

## 正向核对结论（重点维度）

### 1. 打包 / 解包路径校验、Zip Slip、解压炸弹 / 大小上限、条目过滤

- **目录穿越**：`ArchiveNaming.safeFileName` 先剥离 `/`、`\`，再对 `.` / `..` 显式兜底；`StagingArea.file` 用 `substringAfterLast('/')` 压平单层；`ModuleZipArchive.fileFor` 走 `safeId`（分隔符已被替换）。落盘路径不含分隔符，当前不可达穿越。
- **Zip Slip**：app 侧不把不可信 zip 解包到磁盘；模块 zip 的解包交给 `ksud module install`（ksud 侧行为，本批次 app 代码未复核）。app 侧仅 `ModuleProp.parseModuleProp` 读取 `module.prop`，不递归解压条目。
- **大小上限**：文本类归档解压后按 kind 设上限（`MAX_ENTRY_TEXT_BYTES` 32 MiB / `MAX_CHAT_TEXT_BYTES` 128 MiB，`BackupLimits.kt:34-44`），索引 / 边车文本 8 MiB，SAF 导入 `MAX_IMPORT_BYTES` 2 GiB；`readEntryBounded` / `readBoundedText` / `copyBoundedTo` 超限即抛，不把超出字节读进内存。分区 gzip 解压在 `PartitionSnapshotSource.restore` 用分区实际大小作为解压上限。
- **条目过滤**：模块归档排除 `disable` / `remove` / `update` 控制标记（运行期状态由 meta 记录，恢复时补写）；模块目录遍历时过滤控制标记并排序以保证确定性字节与 sha256。

### 2. 恢复前校验与确认页展示

- **完整性校验**：`BackupEngine.restore` 用 `VerifyingInputStream` 包住原始流，恢复消费到 EOF 后比对 sha256；`BackupEngine.importFrom` 在入库前复核实际字节数与摘要。
- **身份一致性**：模块恢复先解析暂存 zip 的 `module.prop.id` 与条目 `entryId` 比对（`ModuleBackupSource.kt:156-162`），避免「恢复 A 实际装上 B」；模块 id 先过 `isValidModuleId` 白名单；`KsuModuleRestorer.setDisabled` 再复核一次 id。
- **分区闸**：分区名白名单、meta / 文件名 / 条目 id 交叉核对、大小一致、分区表快照核对；KMI 不一致时只做 UI 警告不硬拒（`KernelKmi.changed`，两边都认不出才给 null）。
- **确认页流程**：`RestoreGate` 按「只分区 / 只非分区 / 混选」决定分区确认与恢复方式两道闸；分区行在勾选时整组联动（配对集不可拆散）；跨本机/云端同内容去重（`oneCopyPerContent`）。

### 3. 失败回滚与半成品状态

- **导入失败**：`BackupEngine.importFrom` 索引写回失败时 best-effort 删除已写归档与边车；本地后端先写临时名再原子改名；WebDAV 走 `.part` 暂存 + MOVE，不支持 MOVE 才退回覆盖。
- **部分写入**：管理器设置类恢复按文件逐份提交，中途失败记 `RestoreWritePartial(appliedFiles, failedFiles)`，不把已提交的部分回滚成「全失败」；模块 / 分区为单条原子操作，失败即该条失败、其余继续。
- **取消**：`runCatchingCancellable` 不吞 `CancellationException`，协程取消原样上抛；WebDAV 调用注册 `invokeOnCancellation` 收尾；暂存半截副本在 catch 中删除，不留给陈旧清理任务。

### 4. 加解密与密钥 / IV 管理

- 凭据信封：`KeystoreKeyProvider` 生成 AndroidKeyStore AES-256-GCM 密钥，随机 IV；`CredentialCipher` 每封单独带 IV 与 128-bit tag；IV 不跨记录复用。
- 落盘：WebDAV 密码 / 云端草稿密码经信封加密后入 SharedPreferences，明文不落盘；`AccountTokenStore` 在密钥不可用时失败关闭（不写明文）；`AppSettingsBackupSource` 排除敏感密钥类键。
- 脱敏：进入 `BackupFailure.cause` / UI 文案的 URL 先过 `Redaction.redactUrl`，抹掉 `user:pass@` 段。

### 5. 备份介质访问权限（SAF 与临时文件）

- SAF 导入一次性读取，不申请持久化权限；导入先落 staging 暂存再入库，暂存文件在 finally 清理。
- 本地后端目录固定；云端后端按配置地址，相对路径拼接经 `WebDavPaths.joinBase` 规范化（恰好一个分隔符）。
- 暂存区 `StagingArea` 按用途分根，6 小时陈旧清理；只读路径走「关闭即删」流，不在 cache 留整份归档副本。

### 6. 明文落盘 / 主线程 IO / 协程与生命周期

- **明文**：见上「加解密」一节；内存中明文仅限表单编辑期，落盘前加密。
- **主线程 IO**：`BackupRepository` 各公开方法统一 `withContext(Dispatchers.IO)`；暂存拷贝 `copyCancellable` 在 IO 调度器；大分区镜像全程流式，不读成 ByteArray。
- **资源关闭**：流普遍 `use {}` / `openAndDelete`；`BackupActions` 回调链在页面离开后由结构化并发收尾。

### 7. 双主题与规范合规

- 分发壳 `BackupScreen.kt` 按 `LocalUiMode.current` 分 Miuix / Material 两支；grep 复核：Material 文件未引 `top.yukonga.miuix`，Miuix 文件未串入 M3 组件；用户可见文案走 `stringResource`，源码中 CJK 仅出现在注释；UI 层状态为 `@Immutable data class`。
- 已知一处集中裸色值（`BackupOriginColors.kt`，见改进建议 1），其余颜色取主题 token。

## Finding 列表

### P3-1 恢复下载 / 模块暂存拷贝未设字节上限（防御加固缺口）

- **等级**：P3
- **位置**：
  - `data/backup/WebDavBackupStorage.kt:151`（`get` 下载到 staging，`copyCancellable` 无字节参数）
  - `data/backup/StagingArea.kt:81-93`（`copyCancellable` 无上限、无 limit 形参）
  - `data/backup/ModuleBackupSource.kt:152`（恢复时把流拷到暂存 zip，`input.copyTo(it)` 无上限）
- **触发条件**：远端 WebDAV 上的归档被改成超大文件（或被他人写坏 / 塞入大文件）；恢复该条目时，整份先落本地 staging 缓存，sha256 校验在整份下载完成之后才发生。
- **直接后果**：缓存分区被写满（disk fill），可能挤占其他应用空间；对照 SAF 导入路径已有 `copyBoundedTo(MAX_IMPORT_BYTES)`，恢复下载路径未复用同一道闸。
- **最小证据**：`BackupLimits.kt:97-112` 已有带上限的 `copyBoundedTo`；`WebDavBackupStorage.kt:151` 走的是无上限的 `StagingArea.copyCancellable`；`ModuleBackupSource.kt:152` 直接 `copyTo`。
- **最小修复方向**：`get` 与模块暂存拷贝复用 `copyBoundedTo`（或给 `copyCancellable` 增加 limit 形参），上限对齐 `MAX_IMPORT_BYTES`；超限抛 `EntryTooLarge` / `ImportTooLarge`，在摘要校验之前就截断。
- **复核状态**：只读核对源码＝已复核；真机 / 构建未验证。

### P3-2 OkHttpClient 每次装配新建且从不关闭 / 不共享

- **等级**：P3
- **位置**：`data/backup/BackupRepository.kt:137-142`（`cloudStorage()` 每次 `OkHttpClient.Builder()…build()`）
- **触发条件**：每次备份 / 列表 / 恢复 / 测连接装配云端后端时新建一个 client；client 既不跨操作复用，也没有 `close()` / `shutdown`。
- **直接后果**：旧 client 及其连接池、守护线程依赖 GC 回收，回收前空闲连接与线程占着；频繁操作会累积多个 client 实例，线程 / 连接池清理不及时。属资源清理问题，不是持久状态泄漏。
- **最小证据**：`BackupRepository.kt:161-162` 注释自述「后端也只有云端那个要现建 OkHttp 客户端」；全文件未见 client 复用或关闭。
- **最小修复方向**：进程级共享一个 `OkHttpClient`（按统一超时配置复用连接池），或在后端不再使用时 `close()`；把多份连接池收敛到单一 client。
- **复核状态**：只读核对源码＝已复核；真机未验证。

### P3-3 留存包 id 清洗未显式拒绝 `.` / `..` 段（与命名口径不一致）

- **等级**：P3
- **位置**：`data/modulezip/ModuleZipArchive.kt:296-297`（`safeId`）；对照 `ArchiveNaming.safeFileName` 显式拒绝 `"."` / `".."`。
- **触发条件**：当前**不可达穿越**——`/`、`\` 已被 `replace` 成 `_`，落盘文件名不含分隔符；仅在未来清洗规则放宽时可能留下口子。
- **直接后果**：防御深度与 `ArchiveNaming` 口径不一致；非当前可达缺陷。
- **最小证据**：`ModuleZipArchive.kt:297` 仅替换非 `[A-Za-z0-9._-]` 字符，未对 `.` / `..` 兜底；`fileFor` → `File(root, fileNameFor(id))` 依赖分隔符已被剥离。
- **最小修复方向**：`safeId` 结果再对 `"."` / `".."` 显式兜底回退到 `"module"`，与 `ArchiveNaming` 口径对齐。
- **复核状态**：只读核对源码＝已复核。

### P3-4 模块目录归档未识别 / 跳过符号链接

- **等级**：P3
- **位置**：`data/backup/ZipModuleArchiver.kt:52-63`（`addEntry` 递归 + `SuFileInputStream.open` 跟随链接）
- **触发条件**：已安装模块目录内若存在指向目录外的符号链接，归档会把链接目标内容读进 zip；符号链接目录也可能被递归跟随。
- **直接后果**：归档内容可能混入模块目录之外的文件。恢复由 ksud 解包，app 侧不直接写盘，风险低。
- **最小证据**：`addEntry` 仅按 `isDirectory` 分流，未做符号链接判断；`SuFileInputStream.open(file)` 直接读取目标内容。
- **最小修复方向**：遍历时判断符号链接（`SuFile` 对应 API 或 `Files.isSymbolicLink`），跳过链接并记录；或归档时保留链接类型而非跟随读取。
- **复核状态**：只读核对源码＝已复核；模块内符号链接场景未在真机验证。

## 改进建议（不计数）

1. **集中裸色值迁入主题语义色表**：`ui/screen/settings/backup/BackupOriginColors.kt:37-44` 裸写 8 个 `Color(0xFF…)` 常量。与 `AGENTS.md` 第 2.8 / 4 节「颜色只用 token」字面规则有出入；当前已是集中语义色对象且按 WCAG 7:1 调色，建议迁入 MiuixTheme / MaterialTheme 的语义色表，保持规则一致性。
2. **冗余条件简化**：`ui/screen/settings/backup/BackupProgressDialogMaterial.kt:275` `.padding(top = if (rowIndex == 0) 10.dp else 10.dp)` 两个分支同值，条件冗余，可简化为单一 `10.dp`。
3. **解压上限口径注释**：文本类归档解压上限按 kind 区分（32 MiB / 128 MiB），建议在源码注释里再点明「上限量的是解压后字节、不是盘上 gzip 体积」，避免后续误按盘上体积判断。
4. **`ArchiveNaming.safeId` 与 `ModuleZipArchive.safeId` 两处清洗逻辑重复**，可收敛到同一处，避免口径再次漂移。

## 测试覆盖缺口（单列，不算缺陷）

- 恢复路径（WebDAV `get` 下载、模块暂存拷贝）缺少超大文件 / 截断流的单测；现有 `copyBoundedTo` 覆盖的是 SAF 导入路径。
- OkHttp client 装配 / 复用 / 关闭行为无测试。
- 模块目录含符号链接的归档用例无测试。
- 双主题 UI 本批次未跑真机；合规核对基于源码静态 grep（无裸色值 / 硬编码中文 / miuix 与 material 串味）。
- `ModuleBackupSource` 同版本启用 / 禁用状态同步的分支（合并模式下状态差异同步）建议补 JVM 单测钉住极性判断。

## 未验证项

- 真机两套主题各跑一遍备份 / 恢复 / 导出 / 导入全流程（含取消、中断、半写状态）。
- WebDAV 实际服务商（坚果云 / Nextcloud / Synology / AList）的 MOVE、409 冲突、重定向与长时上传行为。
- 分区刷写（boot / init_boot）在真实设备上的大小核对、KMI 警告与取消行为。
- ksud 安装模块 zip 的实际解包与 Zip Slip 防护（解包在 ksud 侧，本批次 app 代码未提取不可信 zip 到磁盘）。
- 云端草稿 / 已保存凭据在密钥库失效、被系统抹除后的降级表现（代码路径为失败关闭 / 密码留空重填，真机行为未验证）。
