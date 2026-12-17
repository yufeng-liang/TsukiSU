# B5「模块与超级用户」只读代码审查报告

- 审查日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查方式：只读源码核对（未修改任何源码 / 资源 / 构建文件，未编译、未装机、未提交）。
- 范围：`ui/screen/superuser/**`、`ui/screen/module/**`、`ui/screen/modulerepo/**`、`ui/screen/kernelmodules/**`、`ui/screen/kpm/**`、`data/repository/KpmRepository.kt`、`KpmRepositoryImpl.kt`、`ui/viewmodel/KpmDetailViewModel.kt`、`KpmViewModel.kt`。
- 边界说明：`data/repository` 其余文件、`ui/viewmodel` 其余文件（含 `SuperUserViewModel`、`ModuleViewModel`、`ModuleRepoViewModel`）由其他批次负责；本卷只在被审文件调用到它们时做了交叉核对，不重复下结论。

## 严重度统计

| 等级 | 数量 | 说明 |
|------|------|------|
| P0   | 0    | 无可直接越权 / 泄密 / 必现崩溃 / 数据破坏的可达缺陷 |
| P1   | 0    | 无高优先级安全兜底被绕开或核心功能明显错误 |
| P2   | 1    | 常见场景规范违背（i18n 文案未走 stringResource，成对出现两处） |
| P3   | 6    | 边界加固 / 打磨项 |

---

## 覆盖清单

下表「读取状态」：
- **完整读完**：源码内容已逐行核对；
- **分段读完**：大文件按逻辑段读取，渲染层未逐行；
- **未逐行（渲染层）**：仅读头部 / 结构层，未发现证据闭合的缺陷，未据此下结论。

### `ui/screen/superuser/`（4 个）

| 文件 | 读取状态 |
|------|----------|
| `SuperUserUiState.kt` | 完整读完 |
| `SuperUserScreen.kt` | 完整读完（页面只做装配，授权/撤销/配置写盘均转发给 `SuperUserViewModel`，属其他批次） |
| `SuperUserMaterial.kt` | 未逐行（渲染层） |
| `SuperUserMiuix.kt` | 未逐行（渲染层） |

### `ui/screen/module/`（16 个）

| 文件 | 读取状态 |
|------|----------|
| `ModulePreinit.kt` | 完整读完 |
| `ModuleShortcutState.kt` | 完整读完 |
| `ModuleSort.kt` | 完整读完 |
| `ModuleUtils.kt` | 完整读完 |
| `ModuleInfoBannerState.kt` | 完整读完 |
| `ModuleInfoDialogMaterial.kt` | 未逐行（渲染层） |
| `ModuleInfoDialogMiuix.kt` | 未逐行（渲染层） |
| `ModuleInfoRows.kt` | 完整读完 |
| `ModuleBanner.kt` | 完整读完（含 `ModuleBannerEditor` 写盘路径校验） |
| `ModuleFanFab.kt` | 完整读完 |
| `ModuleContributionEntry.kt` | 完整读完（打包 / 查收录 / 提交 / 会话令牌落盘） |
| `ModuleScreen.kt` | 完整读完（本地 zip 安装、更新下载、WebUI/Action 跳转装配） |
| `ModuleContributionController.kt` | 完整读完（收录状态缓存、投稿对话框、Turnstile 令牌闸） |
| `ModuleUiState.kt` | 完整读完 |
| `ModuleMaterial.kt` | 未逐行（渲染层） |
| `ModuleMiuix.kt` | 未逐行（渲染层） |

### `ui/screen/modulerepo/`（21 个）

| 文件 | 读取状态 |
|------|----------|
| `CoolapkBadge.kt` | 未逐行（渲染层） |
| `ModuleRepoSourceFilter.kt` | 完整读完 |
| `RepoDisclaimerDialogMaterial.kt` | 完整读完 |
| `RepoDisclaimerDialogMiuix.kt` | 未逐行（渲染层） |
| `ManageSourcesDialogMaterial.kt` | 完整读完（源增删 / 改名 / 启停装配；URL 校验在 ViewModel 侧） |
| `ManageSourcesDialogMiuix.kt` | 未逐行（渲染层） |
| `CoolapkModuleMeta.kt` | 完整读完（出处/上传者/UID 元数据拼装） |
| `CommentDraftStore.kt` | 完整读完（评论草稿落盘、容量淘汰、身份隔离） |
| `ColumnWizardScreen.kt` | 分段读完：975–1015、1960–2080、2130–2180、2438–2460、3204–3232、3235–3263；其余渲染层未逐行 |
| `RepoIndexCache.kt` | 完整读完（索引快照读 / 写 / 大小与 TTL 守卫） |
| `RepoUrlGate.kt` | 完整读完（外链 scheme 门禁 + host 白名单委托） |
| `ModuleRepoUiState.kt` | 完整读完 |
| `ModuleRepoModels.kt` | 完整读完（导航参数、releases/asset 拼装、安装状态判定） |
| `AssetDownloads.kt` | 完整读完（下载状态、对账、校验委托） |
| `ModuleColumnScreen.kt` | 分段读完：1–130、975–1015；其余渲染层未逐行 |
| `ModuleSourceBadge.kt` | 未逐行（渲染层） |
| `ModuleRepoScreen.kt` | 完整读完（列表 / 详情装配、详情抓取、安装前模块 id 核对） |
| `ModuleRepoMaterial.kt` | 未逐行（渲染层） |
| `ModuleRepoMiuix.kt` | 未逐行（渲染层） |
| `SourceErrorGroups.kt` | 完整读完 |
| `RepoDisclaimerText.kt` | 完整读完（免责正文加粗标记解析） |

### `ui/screen/kernelmodules/`（7 个）

| 文件 | 读取状态 |
|------|----------|
| `KernelModulesModel.kt` | 完整读完（解析 / 分类 / 依赖图，纯函数） |
| `KernelModulesRepository.kt` | 完整读完（静态根 shell 脚本，无外部输入拼接） |
| `KernelModuleInstallerModel.kt` | 完整读完（JSON 契约、名称校验、依赖图算法） |
| `KernelModuleInstallerRepository.kt` | 完整读完（ksud kmod 安装/更新/加载/卸载，参数逐个 shellQuote） |
| `KernelModuleInstallerScreen.kt` | 完整读完（选档 / 探测 / 安装确认 / 移除确认状态机） |
| `KernelModuleInstallerMaterial.kt` | 未逐行（渲染层，仅读头部导入与结构） |
| `KernelModuleInstallerMiuix.kt` | 未逐行（渲染层） |

### `ui/screen/kpm/`（13 个）

| 文件 | 读取状态 |
|------|----------|
| `kpmUtils.kt` | 完整读完（模块 id 安全校验、ELF 魔数校验、name 提取） |
| `KpmOperations.kt` | 完整读完（embed 安装 / 卸载根命令；当前无调用点，见改进建议） |
| `KpmDetailScreen.kt` | 完整读完（主题出口） |
| `KpmScreen.kt` | 完整读完（选档 / 安装 / 卸载 / 命令执行装配与状态机） |
| `KpmControlTemplate.kt` | 分段读完：1–300；用法串解析与表单拼装其余段未逐行 |
| `KpmUiState.kt` | 完整读完 |
| `KpmDetailUiState.kt` | 完整读完 |
| `KpmMaterial.kt` | 未逐行（渲染层，仅读头部） |
| `KpmControlMiuix.kt` | 未逐行（渲染层） |
| `KpmControlMaterial.kt` | 未逐行（渲染层） |
| `KpmDetailMiuix.kt` | 未逐行（渲染层，仅读头部 1–80） |
| `KpmMiuix.kt` | 未逐行（渲染层） |
| `KpmDetailMaterial.kt` | 完整读完 |

### `data/repository/` 与 `ui/viewmodel/`（4 个）

| 文件 | 读取状态 |
|------|----------|
| `KpmRepository.kt` | 完整读完（接口 + `parseKpmInfo` 兜底解析） |
| `KpmRepositoryImpl.kt` | 完整读完（KPM 概览 / 安装 / 卸载 / 配置读写 / 重载） |
| `KpmViewModel.kt` | 完整读完（列表轮询、命令执行、日志轮询、临时文件清理） |
| `KpmDetailViewModel.kt` | 完整读完（详情加载、启停 / 阶段 / 参数 / 配置 / 卸载操作，代际守卫） |

---

## Finding 列表

### P0

无。

### P1

无。

### P2

#### P2-1 专栏向导 keybox 读取失败文案硬编码中文，未走 stringResource（成对两处）

- **标题**：向导页选取 keybox 文件后，空文件 / 无权限的错误提示直接以中文字面量写入状态，未走国际化资源。
- **位置**：
  - `app/src/main/java/com/sukisu/ultra/ui/screen/modulerepo/ColumnWizardScreen.kt:999`（Miuix 分支）
  - `app/src/main/java/com/sukisu/ultra/ui/screen/modulerepo/ColumnWizardScreen.kt:2454`（Material 分支）
- **触发条件**：在专栏向导里选择一个空文件，或选择了当前进程无读取权限的文件；`input.readBytes()` 得到空串。
- **直接后果**：非中文语言环境下用户看到的是写死的中文报错（`读取失败：文件是空的，或者没有读取权限`），违反 i18n 规范；两处分支各写一份，后续改文案 / 翻译容易漏一处。
- **最小证据**：
  - 999 / 2454 行：`keyboxError = "读取失败：文件是空的，或者没有读取权限"`；
  - 同文件其余文案均通过 `stringResource(R.string.…)` 取得；`res/values/strings.xml` 中检索不到该句的对应资源（已核对 0 命中）。
- **最小修复方向**：在 `strings.xml` 新增一条文案（如 `module_repo_keybox_read_failed`），两处改为 `keyboxError = stringResource(R.string.module_repo_keybox_read_failed)`；若需要区分「空文件」与「无权限」，可拆成两条资源。
- **本地复核**：已只读核对源码（行号经 Read 复核）；未在真机 / 编译环境验证。

### P3

#### P3-1 代码块语法高亮调色板使用裸 hex Color，未走主题 token

- **标题**：向导页 shell 命令代码块的背景与高亮配色以 `Color(0xFF…)` 裸值写死在文件内，未从 `MaterialTheme` / `MiuixTheme` 取色。
- **位置**：`app/src/main/java/com/sukisu/ultra/ui/screen/modulerepo/ColumnWizardScreen.kt:1982–2017`（`CodeBlockBackground`、`CodeBlockBackgroundLight`、`CodeBlockBorderLight`、`CommandHighlightLight`、`CommandHighlightDark`）。
- **触发条件**：任意主题下打开含 shell 步骤的专栏向导，查看命令块。
- **直接后果**：明暗两档是成对硬编码的，能工作；但与「禁止页面散落 `Color(0xFF…)`、配色跟随主题 token」的规范不一致，后续换主题 / 调色板时这两处会漏改。
- **最小证据**：1982–2017 行内 13 处 `Color(0xFF…)` 字面量；`CommandBlockMiuix`（2041 行）与 `CommandBlock`（3204 行）共用这套硬编码调色板。
- **最小修复方向**：将高亮所需的基底 / 文字 / 强调色收敛到主题色板（或至少抽成文件内命名常量并在两处主题分支各取一档），避免 hex 散落在绘制函数里。
- **本地复核**：已只读核对源码；未编译验证。

#### P3-2 KPM 安装选档时暂存文件无大小上限，ELF 校验只看前 4 字节

- **标题**：从文件选择器挑 KPM（ELF）文件后，整份文件先拷贝到缓存目录再做魔数校验，拷贝环节没有体积上限。
- **位置**：`app/src/main/java/com/sukisu/ultra/ui/screen/kpm/KpmScreen.kt:72–83`（`File.createTempFile(...)` → `source.copyTo(it)` → `isValidKpmFile(file)`）。
- **触发条件**：用户在选择器里挑了一个体积很大的文件（超大归档 / 镜像 / 误选的安装包）。
- **直接后果**：文件在被判定为「非 ELF」之前就被完整写入 `cacheDir`，可能短时占用较多磁盘 / 内存；对比商店下载链路（`AssetDownloads.kt:112` 用 `maxBytes` 做流式上限兜底），这里缺一道同等的体积守卫。
- **最小证据**：73 行建临时文件、76 行 `source.copyTo(it)` 整段拷贝；77 行 `isValidKpmFile` 仅读首 4 字节比对 `0x7f 45 4c 46`（见 `kpmUtils.kt:30–38`），未限制文件大小。
- **最小修复方向**：拷贝前 / 拷贝中按约定上限（如与下载链路一致的硬上限）截断或提前拒绝；超限直接走失败提示，不落地整份文件。
- **本地复核**：已只读核对源码；未真机验证大文件场景。

#### P3-3 KPM 配置落盘临时文件在异常路径下可能残留

- **标题**：保存 KPM 配置时在 `cacheDir` 建临时 `.conf` 文件，若进程 / 根命令在创建与 `finally` 删除之间中断，临时文件会残留。
- **位置**：`app/src/main/java/com/sukisu/ultra/ui/screen/kpm/../../data/repository/KpmRepositoryImpl.kt:131–139`（`setConfig`）。
- **触发条件**：保存配置过程中 App 被系统回收、根 shell 卡住被杀，或写入临时文件后、删除前崩溃。
- **直接后果**：`cacheDir` 下遗留 `.conf` 临时文件；容量很小，但长期累积不会被主动清理。另注：128 行的 64 KiB 上限按 UTF-8 字节数校验，与详情页 `KPM_CONFIG_LIMIT`（64 KiB）口径一致，不算缺陷。
- **最小证据**：131 行 `File.createTempFile("kpm-config-", ".conf", context.cacheDir)`；133 行 `temp.writeText(text)`；137–139 行 `finally { temp.delete() }`——删除只覆盖正常返回路径，进程消亡时不执行。
- **最小修复方向**：在 App 启动 / 缓存清理时扫描 `kpm-config-*.conf` 陈旧临时文件；或在写入失败 / 取消的异常分支里也尝试删除。
- **本地复核**：已只读核对源码；未真机验证残留路径。

#### P3-4 向导页读取 keybox 文件按整份 `readBytes()`，无体积上限

- **标题**：选取 keybox 文件后一次性把整份文件读进内存，没有大小守卫。
- **位置**：`app/src/main/java/com/sukisu/ultra/ui/screen/modulerepo/ColumnWizardScreen.kt:994`（Miuix）与 `:2449`（Material）。
- **触发条件**：用户在选择器里挑了一个很大的纯文本 / 二进制文件。
- **直接后果**：大文件被整体读入内存，存在短时内存压力；空文件 / 无权限时才走 P2-1 的错误分支，体积异常本身没有拦截。
- **最小证据**：`input.readBytes().toString(Charsets.UTF_8)`；`runCatching` 内未读取任何长度上限（对比 `ModuleBanner.kt:65` 的 `source.request(MAX_BANNER_BYTES + 1)` 守卫）。
- **最小修复方向**：读取前先查文件大小，超限直接提示「文件过大」；或按上限分段读取，超出即放弃。
- **本地复核**：已只读核对源码；未真机验证。

#### P3-5 模块横幅远程 URL 拉取未做 host 白名单

- **标题**：横幅支持 http/https 远程地址，拉取时未像商店外链那样经过 host 白名单门禁（体积守卫已有）。
- **位置**：`app/src/main/java/com/sukisu/ultra/ui/screen/module/ModuleBanner.kt:61–67`（`readBanner`）。
- **触发条件**：已安装模块的 `module.prop` 里 `banner=` 写了一个 http/https 地址。
- **直接后果**：横幅图会按该 URL 在设备侧发起请求；来源是本机已装模块的属性文件（非第三方可直接改写的远端索引），暴露面有限，但缺少与 `RepoUrlGate` 一致的 host 收口。注：体积已有 `MAX_BANNER_BYTES` 守卫（65 行 `source.request(MAX_BANNER_BYTES + 1)`），本项只针对 host 门禁。
- **最小证据**：62 行 `ksuApp.okhttpClient.newCall(Request.Builder().url(banner).build())`；未调用 `RegistryUrls.isWebUrl` 类校验。
- **最小修复方向**：远程横幅 URL 复用商店外链的 scheme + host 门禁；不在白名单内则回退到不显示横幅。
- **本地复核**：已只读核对源码；未真机验证。

#### P3-6 模块信息对话框特性标签以英文常量拼入展示串，未本地化

- **标题**：特性行（WebUI / Action / MetaModule / Zygisk）直接把英文常量拼进 features 展示串，标签本身未走资源。
- **位置**：`app/src/main/java/com/sukisu/ultra/ui/screen/module/ModuleInfoRows.kt:63–69`。
- **触发条件**：打开任一模块的长按信息对话框，查看「特性」一行。
- **直接后果**：非中文（或多语言）环境下这几个标签固定显示英文；标签偏品牌词性质，影响有限，故列 P3。
- **最小证据**：64–67 行 `if (module.hasWebUi) add("WebUI")` 等；该行的行标题 `R.string.module_info_features` 已走资源，仅值标签未本地化。
- **最小修复方向**：把这几个特性名也补成 `stringResource` 标签，或在确实属于品牌固定词时在注释里说明保留英文。
- **本地复核**：已只读核对源码；未编译验证。

---

## 改进建议（不计入 Finding）

1. **死代码排查：`KpmOperations.kt` 全对象无调用点。** 全仓检索 `KpmOperations.` 0 命中。其中 embed 分支先把文件拷到 `/data/adb/kpm/$moduleId.kpm`，但随后 `loadKpmModule(tempFile.absolutePath)` 加载的是临时文件而非落盘目标路径（`KpmOperations.kt:35–48`）。建议确认该对象是否为旧版遗留：要么接入现行安装路径，要么删除，避免后续误用。
2. **刷新失败被静默吞掉的回退策略。** `KernelModuleInstallerScreen.kt:191–198` 的 `reloadSnapshot()` 捕获 `Exception` 后不更新界面状态（注释说明是为了不把可见的失败态冲掉）。建议在日志或下一次手动刷新时留有可观测线索，避免「根命令一直失败但页面看起来正常」。
3. **`ModuleColumnScreen.kt:989` 的标题归一化依赖中文字面量。** 索引标题「三项全绿」在展示层替换为「谷歌三绿」；这是远端数据的中文归一化，非 UI 文案硬编码，但一旦索引改词或换语言就会失效，建议在注释中标注该耦合关系。
4. **跨主题桥接导入复核。** `ModuleMaterial.kt:164` 引入了 `top.yukonga.miuix.kmp.nav.gesture.WindowNavigationEventBridge`（导航手势桥接，`dynamicmanagers` 下同类用法）。这是跨主题复用的桥接组件而非组件串味，建议在代码评审时确认其确实不携带 Miuix 视觉样式。
5. **KPM 命令执行的日志轮询周期。** `KpmViewModel.kt:193–204` 在命令执行期间每 800ms 拉一次 dmesg 过滤结果；短命令场景可接受，若后续出现长驻命令，可考虑在输出稳定后降低频率（属性能打磨，当前无调用频率 / 成本证据，不单独计数）。

## 测试覆盖缺口（仅列缺口，不算缺陷）

- KPM 安装 / 卸载 / 启停 / 阶段与参数落盘、配置 capture/clear/reload：本卷未看到对应的单元测试或仪器测试；`KpmRepositoryImpl` 的成功 / 失败分支、`KpmDetailViewModel` 的代际守卫（旧任务结果丢弃）缺乏测试兜底。
- KPM 用法串解析模板（`KpmControlTemplate.kt`）：可选/必选/数值/范围/变长参数/`--flag=value` 等形状的解析与回写没有表驱动测试；非法取值返回 null 的分支需要测试覆盖。
- 内核模块安装器：名称校验（`isSafeKmodName`）、`.ko` 归档候选探测、依赖图环检测、移除/加载顺序，未见对应单测。
- 商店外链门禁与下载校验：`RepoUrlGate` scheme 判定、`AssetDownloads` 对账（死 `isDownloading` 标志复位）、`ExpectedFile` 大小 / SHA-256 校验委托，本卷未见直接测试。
- 评论草稿 `CommentDraftStore`：容量 LRU 淘汰、身份隔离（anon 桶）、坏 JSON 条目清理，未见测试。

## 未验证项

1. **ZIP / `.ko` 归档解压的 Zip Slip 防护**：`scanKoArchive`、`extractKoArchiveCandidate`、`probeKoModule`、`ModuleProp.parseModuleProp`、`ZipModuleArchiver` 均位于 `ui/util` 与 `data/backup`（其他批次范围）。本卷只核对了上层入口的名称 / 路径校验，未深入解压实现；归档条目路径穿越是否被拦截，需对应批次复核。
2. **超级用户授权 / 撤销 / 配置写盘的权限边界**：实际写盘逻辑在 `SuperUserViewModel` 及其配置仓库（其他批次）。本卷的超级用户页面只做事件装配，未在本卷内验证落盘口径、默认授权策略或撤销路径。
3. **模块安装 / 卸载 / 启停 / 刷入的根 shell 拼接**：对应命令在 `ui/util/KsuCli.kt` 与 `ModuleViewModel`（其他批次）。本卷交叉核对到的 KPM / kmod 命令均对模块 id / 名称 / 参数 / 路径做了白名单校验并逐个 `shellQuote`（见 `KsuCli.kt:1611–1683`、`KernelModuleInstallerRepository.kt:182–185`）；模块 ZIP 安装链路的拼接与包名核对需对应批次确认。
4. **下载完整性校验**：大小 / SHA-256 比对在 `DownloadManager` / `data/registry`（其他批次），本卷只看到委托入口（`AssetDownloads.kt:109–119`），未复核校验失败后的删包与拒绝安装路径。
5. 所有 P3 与 P2 条目均基于静态源码核对，未在真机执行；编译 / 装机行为以其他环节为准。
