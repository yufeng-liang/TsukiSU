# B8 分卷：设置、首页、上传与页面框架 代码审查

- 审查日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查方式：只读源码核对。未修改任何源码/资源/构建文件，未 git commit，未编译、未装机。
- 审查范围（`app/src/main/java/com/sukisu/ultra/`，已排除 `settings/backup/**` 与 `build/` 产物）：
  - `ui/screen/settings/**`（不含 backup）、`ui/screen/home/**`、`ui/screen/about/**`、`ui/screen/donate/**`、`ui/screen/upload/**`、`ui/screen/account/**`
  - `ui/webui/**`、`ui/navigation3/**`、`ui/util/**`
  - ui 根目录：`MainActivity.kt`、`KsuService.kt`、`UiMode.kt`、`AppIconShortcutActivity.kt`
- 说明：`AGENTS.md` 本次读取返回内容过期，双主题/i18n/AI 接入契约以代码现状与项目既有写法为准；凡依赖设计取舍或真机行为的结论均标注为「未验证」。

## 严重度统计

| 等级 | 数量 | 说明 |
| --- | --- | --- |
| P0 | 0 | 未发现可直接越权/泄密/必现崩溃/数据破坏的可达缺陷 |
| P1 | 0 | 未发现安全兜底可绕开或核心功能明显错误的可达缺陷 |
| P2 | 0 | 未发现常见场景功能错误或明显规范违背的可达缺陷 |
| P3 | 7 | 打磨项与边界加固，详见下文 |

> 定级口径：只计入当前可达、证据闭合的真实缺陷；偏好/命名/重构归入「改进建议」不计级。

## 覆盖清单

### A. 已通读（源码逐段核对，含分段读完的大文件）

#### ui 根目录
| 文件 | 状态 |
| --- | --- |
| `ui/MainActivity.kt` | 分段读完：Activity 生命周期、`intentChannel`、`onNewIntent`、主题分支、Intent 调度接入（约 247–537、1035–1075 行；其余 Compose 组装段落抽查） |
| `ui/KsuService.kt` | 通读 |
| `ui/UiMode.kt` | 通读 |
| `ui/AppIconShortcutActivity.kt` | 通读 |
| `AndroidManifest.xml` | 通读（组件 exported、权限、intent-filter、FileProvider、前台服务） |

#### navigation3
| 文件 | 状态 |
| --- | --- |
| `ui/navigation3/IntentDispatcher.kt` | 通读 |
| `ui/navigation3/ZipFileIntentHandler.kt` | 通读 |
| `ui/navigation3/Routes.kt` | 通读 |
| `ui/navigation3/Navigator.kt` | 通读 |
| `ui/navigation3/ZipFileType.kt` | 通读 |

#### webui
| 文件 | 状态 |
| --- | --- |
| `ui/webui/WebUIActivity.kt` | 通读 |
| `ui/webui/WebViewHelper.kt` | 通读（含来源判定 `isLocalWebUiUrl`、资产加载、图标拦截、导航拦截） |
| `ui/webui/WebViewInterface.kt` | 分段读完（来源校验、`exec`/`spawn`/选项、保存/下载回调、退出码回写） |
| `ui/webui/WebUIState.kt` | 通读 |
| `ui/webui/WebUIExecution.kt` | 通读 |
| `ui/webui/Insets.kt` | 通读 |
| `ui/webui/WebUIScreen.kt` | 通读 |
| `ui/webui/WebUIMaterial.kt` | 通读 |
| `ui/webui/MonetColorsProvider.kt` | 通读 |
| `ui/webui/BlobDownloadHandler.kt` | 通读 |
| `ui/webui/Download.kt` | 通读 |
| `ui/webui/file/KsuIO.kt` | 通读 |
| `ui/webui/file/FileInterface.kt` | 通读 |
| `ui/webui/file/FileInputStreamInterface.kt` | 通读 |
| `ui/webui/file/FileOutputStreamInterface.kt` | 通读 |
| `ui/webui/file/RandomAccessFileInterface.kt` | 通读 |
| `ui/webui/pm/KsuPm.kt` | 通读 |

#### account
| 文件 | 状态 |
| --- | --- |
| `ui/screen/account/AccountViewModel.kt` | 通读 |
| `ui/screen/account/AccountScreen.kt` | 通读（登录/注册/设备登录/资料卡/找回密码对话框） |
| `data/security/AccountTokenStore.kt`（关联核对，非本卷目录） | 通读（Keystore AES/GCM、硬失败、旧明文迁移） |

#### upload
| 文件 | 状态 |
| --- | --- |
| `ui/screen/upload/ModuleUploadViewModel.kt` | 分段读完：状态机、staging 接入、会话/身份提交、轮询、吊销重试、清理分支（1–220、680–790、940–1010、1830–2010、2060–2150、2250–2300、2330–2440 行；其余段落抽查，未逐行核对全部回调分支） |
| `ui/screen/upload/ModuleUploadState.kt` | 通读 |
| `ui/screen/upload/ModuleUploadPrefs.kt` | 通读（密封落盘、降级兜底、身份承诺、待吊销队列） |
| `ui/screen/upload/ModuleUploadDraft.kt` | 通读（草稿边界：不存凭据，staging 路径校验） |
| `ui/screen/upload/ModuleUploadStaging.kt` | 通读（大小上限、中途取消清理） |
| `ui/screen/upload/ModuleUploadTaskManager.kt` | 通读（监督作用域、在途去重、异常收尾） |
| `ui/screen/upload/ModuleUploadCheckCache.kt` | 通读 |
| `ui/screen/upload/TurnstileTokenProvider.kt` | 通读（WebView 配置、来源主机校验、桥移除、空 token 不伪造） |
| `ui/screen/upload/CommentVerifyScreen.kt` | 通读 |

#### util（安全/ shell/路径/加密相关）
| 文件 | 状态 |
| --- | --- |
| `ui/util/KsuCli.kt` | 分段读完：shell 助手、模块目录/卸载、应用启停、重启、zygisk/susfs 配置；其余命令拼接点以 grep 复核（120–300、310–370、505–595、616、882、915–985、1038–1070、1200–1280、2180–2210、2330–2360 行） |
| `ui/util/ModuleContribution.kt` | 通读（URL/UID/ID/nonce 校验、网络与身份约定） |
| `ui/util/ContributionBatch.kt` | 通读（本地拒绝与错误拷贝） |
| `ui/util/DownloadDestination.kt` | 通读（文件名清洗、路径拼接） |
| `ui/util/KoArchive.kt` | 通读（缓存解压、名字打平，无 Zip Slip 出口） |
| `ui/util/ModuleProp.kt` | 通读（zip 条目大小闸、根目录精确匹配、解析容错） |
| `ui/util/ModuleZipDeletion.kt` | 通读（私有目录删除、符号链接拒绝、canonical 前缀校验） |
| `ui/util/GallerySaver.kt` | 通读（MediaStore/旧版目录、半成品清理） |
| `ui/util/Network.kt` | 通读（网络可达性、OkHttp 挂起包装、取消传递） |
| `ui/util/ThemePackageStorage.kt` | 通读（导出/导入/解压条目、大小闸、重复条目、镜像校验、临时文件清理） |
| `ui/util/ThemePackageCrypto.kt` | 通读（GCM 流式加解密、标签校验） |
| `ui/util/DownloadManager.kt` | 通读（状态表、回调合并、完成/失败收口、记录裁剪） |
| `ui/util/DownloadService.kt` | 关键段落通读 + grep 复核（前台服务通知、逐跳 host 白名单、大小闸、取消与异常收尾） |
| `ui/util/LogEvent.kt` | 通读（bugreport shell 路径均来自私有缓存目录） |

#### home / about / donate / settings
| 文件 | 状态 |
| --- | --- |
| `ui/screen/home/HomeScreen.kt` | 通读 |
| `ui/screen/about/AboutScreen.kt` | 通读 |
| `ui/screen/donate/DonateScreen.kt` | 通读 |
| `ui/screen/settings/SettingsScreen.kt` | 通读（动作回调、内置 Zygisk 推荐弹窗、双主题分支、锚点跳转） |
| `ui/screen/settings/MaintenanceScreen.kt` | 通读 |
| `ui/screen/settings/SettingsSection.kt` | 通读（锚点归一化、页面/卡片映射） |
| `ui/screen/settings/SettingsHighlight.kt` | 通读（跨页锚点交接、按页领取） |

### B. 抽查 / grep 扫描（未逐行通读，未在这些文件内闭合新缺陷）

#### settings（非 backup）
`SettingsSearchScreen.kt`、`SettingsAnchorRegistry.kt`、`SettingsAnchorHighlight.kt`、`SettingsMaterial.kt`、`SettingsMiuix.kt`、`SettingsSearchMaterial.kt`、`SettingsSearchMiuix.kt`、`SettingsSearchIndex.kt`、`SettingsUiState.kt`、`SettingsRowColors.kt`、`MaintenanceMiuix.kt`、`MaintenanceMaterial.kt`、`ModuleSettingsScreen.kt`、`ModuleSettingsMaterial.kt`、`ModuleSettingsMiuix.kt`、`RootSecurityScreen.kt`、`RootSecurityMaterial.kt`、`RootSecurityMiuix.kt`、`ProxySettingsScreen.kt`、`tools/ToolsUiState.kt`、`tools/ToolsUtils.kt`、`tools/ToolsScreen.kt`、`tools/ToolsScreenMaterial.kt`、`tools/ToolsScreenMiuix.kt`。

扫描口径：硬编码 CJK 文案（`Text("…")`）、裸 `Color(0xFF…)`、`!!` 非空断言、LazyColumn 整卡、双主题分支成对性。非 backup 的 settings 目录未检出裸颜色与硬编码 CJK 文本；LazyColumn 行级拆分在 Miuix 侧有注释与逐条 `item` 落实；`ProxySettingsScreen` 列表行均为独立 `item`，未发现整卡塞单 item。

#### upload（其余展示层）
`ModuleUploadScreen.kt`、`ModuleUploadRules.kt`、`ModuleUploadSubmitHint.kt`、`ModuleUploadArchiveText.kt`、`ModuleUploadArchiveDialog.kt`、`ModuleUploadNoticeDialog.kt`、`UploadVerified.kt`、`UploadZipWallMaterial.kt`、`UploadZipWallMiuix.kt`、`ModuleUploadListMaterial.kt`、`ModuleUploadListMiuix.kt`、`ModuleUploadHistoryMaterial.kt`、`ModuleUploadHistoryMiuix.kt`、`ModuleUploadIdentityMaterial.kt`、`ModuleUploadIdentityMiuix.kt`、`ModuleUploadFormMaterial.kt`、`ModuleUploadFormMiuix.kt`、`ModuleUploadProgressMaterial.kt`、`MyCommentsScreen.kt`。

扫描口径：凭据/token/secret 落盘与日志、`SharedPreferences` 使用、LazyColumn 键与整卡。未检出把 token/secret 写进日志或普通 prefs 的路径；列表均带 `key`，行级拆分。

#### util（展示/转换/样式助手，未通读）
`AppIconCache.kt`、`AppIconPackStorage.kt`、`BackupNotifier.kt`、`BlockTaps.kt`、`BottomBarIcons.kt`、`BuiltinAppIcons.kt`、`Colors.kt`、`CoolapkLinks.kt`、`DeviceNameHelper.kt`、`ExtensionId.kt`、`FileSize.kt`、`HomeCardStickerTransform.kt`、`HomeStatusStyle.kt`、`LocaleHelper.kt`、`OemHelper.kt`、`PainterExt.kt`、`PinyinUtil.kt`、`SELinuxChecker.kt`、`Serialization.kt`、`ShellHighlight.kt`、`SulogHelper.kt`、`ThemeTrialManager.kt`、`UidGroupUtils.kt`、`ModuleTime.kt`、`AdaptiveTheme.kt`、`ThemeMediaCrypto.kt`、`UpdateFormat.kt`、`CustomTextConfig.kt`、`KoModuleInfo.kt`、`KoModuleParams.kt`、`ImageStorage.kt`、`AppearanceOverlay.kt`、`ModuleComments.kt`、`ModuleProgress.kt`、`NavTransitionStyle.kt`、`WindowSize.kt`、`AospTransition.kt`、`BackupText.kt`、`BackgroundNavTransition.kt`、`DeferredContent.kt`、`BlurExt.kt`、`ContentPadding.kt`、`ExternalCropper.kt`、`KpmBootPatch.kt`、`KpmKernelModule.kt`、`MiuixNavTransition.kt`、`MiuixTopBarSync.kt`、`ContributionText.kt`。

## Finding 列表（P0 → P3）

### P3

#### P3-1　WebUI `spawn` 的位置参数未做 shell 转义，含空格/元字符的参数会被拆词或注入
- **path:line**：`app/src/main/java/com/sukisu/ultra/ui/webui/WebViewInterface.kt:152-157`
- **触发条件**：模块 WebUI 脚本调用 `ksu.spawn(program, args, options, cb)`，`args` 数组中的某项包含空格、引号、`;`、`$()`、`|`、反引号等 shell 元字符。
- **直接后果**：拼接出的命令把参数拆成多个词；元字符可改变 shell 语义（命令注入）。`cwd`/`env` 走了 `shellQuote()`，唯独位置参数没有。
- **最小证据**：
  ```kotlin
  if (args.isNotEmpty()) {
      finalCommand.append(command).append(" ")
      val argsArray = JSONArray(args)
      for (i in 0 until argsArray.length()) {
          finalCommand.append(argsArray.getString(i)).append(" ")   // 未 quote
      }
  }
  ```
- **缓解事实**：同一桥的 `exec(cmd)` 本就向模块 WebUI 开放任意 root 命令，且来源校验只放行本地资产域；因此该缺陷并未在既有信任边界之外扩大权限，现实风险主要是「带特殊字符的参数执行失败/被拆词」。
- **最小修复方向**：每个位置参数用现成的 `shellQuote()` 包裹后再追加；`command` 作为程序名同样建议校验字符集。
- **复核状态**：已只读核对源码；未构造恶意模块真机验证（见未验证项）。

#### P3-2　`forceStopApp`/`launchApp`/`restartApp` 的包名未引号化拼进 root shell
- **path:line**：`app/src/main/java/com/sukisu/ultra/ui/util/KsuCli.kt:1047`、`1056`、`1062-1063`
- **触发条件**：传入的 `packageName` 包含 shell 元字符（空格、`;`、`|`、`$()` 等）。
- **直接后果**：命令被拆词或出现非预期命令执行。当前调用方包名来自 `PackageManager` 已安装应用列表，AOSP 包名字符集受限，现实触发面很小；但函数本身没有防御。
- **最小证据**：
  ```kotlin
  val result = shell.newJob().add("am force-stop$userArg $packageName").exec()
  // …
  .add("cmd package resolve-activity --brief$userArg $packageName | tail -n 1 | xargs cmd activity start-activity$userArg -n")
  ```
  同文件其他路径（如 `deleteAppProfileTemplate`、`rm -rf`）已对动态值调用 `shellQuote()`，此处口径不一致。
- **最小修复方向**：`packageName` 用 `shellQuote()` 包裹；`userId` 为整数可保持原样。
- **复核状态**：已只读核对源码；未真机验证。

#### P3-3　WebUI 下载文件名清洗未剥离引号与控制字符，可破坏 Content-Disposition 头
- **path:line**：`app/src/main/java/com/sukisu/ultra/ui/webui/Download.kt:15-29`；拼接处见 `ui/webui/BlobDownloadHandler.kt`（Content-Disposition 头）
- **触发条件**：模块 WebUI 触发下载时给出的文件名包含 `"`、换行/回车、`:`、`*`、`?`、`<`、`>`、`|` 等字符。
- **直接后果**：路径穿越已被 `substringAfterLast('/')`/`'\\'` 挡住，但文件名里的 `"` 会打断 Content-Disposition 的引号字符串；控制字符可能造成响应头异常。
- **最小证据**：
  ```kotlin
  val candidate = trimmed
      .substringAfterLast('/')
      .substringAfterLast('\\')
      .trim()
  // 未剔除 " : * ? < > | 与 \r \n 等控制字符
  ```
- **最小修复方向**：在清洗阶段统一剔除文件系统非法字符与 ASCII 控制字符；写文件前对同名文件做覆盖保护。
- **复核状态**：已只读核对源码；未真机验证。

#### P3-4　外部 ZIP/主题包复制进应用缓存时无大小上限
- **path:line**：`app/src/main/java/com/sukisu/ultra/ui/navigation3/ZipFileIntentHandler.kt:247-257`
- **触发条件**：通过「打开/分享」进入管理器的文件体积异常大（或数据源流不受限）。
- **直接后果**：`copyUriToCache` 边读边写缓存目录，中途没有字节闸；极端情况下可占满存储。对比：投稿 staging 路径（`ModuleUploadStaging.kt`）有声明大小预判 + 拷贝循环内 `maxBytes` 闸 + 取消清理，本路径缺同一道兜底。
- **最小证据**：
  ```kotlin
  context.contentResolver.openInputStream(uri)?.use { input ->
      destFile.outputStream().use { output -> input.copyTo(output) }
  }
  ```
- **最小修复方向**：增加与场景匹配的字节上限（可复用 staging 的读取循环计数方式），超限即删半截副本并返回失败。
- **复核状态**：已只读核对源码；未真机验证。

#### P3-5　主题包 AES 密钥硬编码在 APK 内，仅具备混淆/防篡改强度，不能作为机密存储
- **path:line**：`app/src/main/java/com/sukisu/ultra/ui/util/ThemePackageCrypto.kt:25-34`
- **触发条件**：需要把主题包当作「内容保密」的载体时；或逆向 APK 取出密钥后伪造/解密主题包。
- **直接后果**：硬编码密钥可被提取，GCM 机密性不成立；当前主题包本身是对外分享文件，加密主要用于结构防篡改，所以这更像设计边界而非线上漏洞。
- **最小证据**：
  ```kotlin
  private val HASH_BYTES = byteArrayOf(0x41, 0xdc, … /* 32 字节 AES 密钥 */)
  private val secretKey = SecretKeySpec(HASH_BYTES.copyOfRange(0, 32), "AES")
  ```
- **最小修复方向**：在代码注释/文档中明确该密钥仅用于防篡改与混淆，不要把任何敏感凭据写入主题包；若后续需要机密性，改走设备绑定的 Keystore 信封（参考 `AccountTokenStore`/`ModuleUploadPrefs`）。
- **复核状态**：已只读核对源码；密钥用途的产品定级未确认（见未验证项）。

#### P3-6　`DownloadManager.markFailed` 静默丢弃已注册的完成回调，调用方拿不到失败通知
- **path:line**：`app/src/main/java/com/sukisu/ultra/ui/util/DownloadManager.kt:203-220`
- **触发条件**：下载失败时，该记录此前通过 `onCompleted` 注册过回调。
- **直接后果**：`markFailed` 直接 `completionCallbacks.remove(id)`，没有像 `markCompleted` 那样回投失败；调用方只能通过轮询 `downloads` 状态发现失败，基于回调的联动（例如失败后刷新列表/解锁按钮）不会触发。
- **最小证据**：
  ```kotlin
  internal fun markFailed(id: Int, error: String, …) {
      _downloads.update { … }
      completionCallbacks.remove(id)   // 未回投失败回调
  }
  ```
- **最小修复方向**：为完成回调补一个失败语义（例如回调签名增加 `Result<Uri>`，或另存 `onFailed` 回调在失败时投递）。
- **复核状态**：已只读核对源码；未真机验证回调联动。

#### P3-7　账号页把原始 error 文案与未知 status 直接上屏
- **path:line**：`app/src/main/java/com/sukisu/ultra/ui/screen/account/AccountScreen.kt:367`、`370`、`599`
- **触发条件**：登录/注册/拉取资料返回内部错误；或服务端返回了客户端未识别的 `status` 值。
- **直接后果**：原始异常消息（可能含 URL、内部字段、堆栈片段）直接展示给用户；未知状态落到 `else -> user.status` 原样显示，缺少兜底文案。
- **最小证据**：
  ```kotlin
  if (state.message != null) { Text(state.message, …) }
  if (state.error != null)  { Text(state.error, …) }
  // …
  else -> user.status
  ```
- **最小修复方向**：错误文案走映射/本地化兜底（内部细节只进日志）；未知 `status` 显示通用「状态未知」文案。
- **复核状态**：已只读核对源码；未真机验证错误文案实际内容。

## 改进建议（不计入缺陷等级）

1. **首页错误文案同样直上屏**：`ui/screen/home/HomeScreen.kt:195、205` 的 `state.error` 直接 `Text` 展示，建议与账号页一并改为友好的本地化文案，内部细节进日志。
2. **`setBuiltinZygiskConfig` 入参未引号化**：`ui/util/KsuCli.kt:2199` 拼接 `zygisk config set $key $value`。当前调用方只传固定字面量（`anonymous_memory`/`custom_linker`/`plt_engine`，值为 `1/0`、`yukiplt/lsplt`），无可注入面；建议补 `shellQuote()` 防回归。
3. **上传凭据 prefs 的明文降级兜底**：`ui/screen/upload/ModuleUploadPrefs.kt:44-47` 已文档化「Keystore 不可用时明文落盘 + 备份排除兜底」。建议后续与 `AccountTokenStore` 的硬失败口径对齐，或加遥测统计降级占比，避免个别 ROM 上长期明文留存 90 天会话令牌。
4. **WebUI 来源放行窗口**：`ui/webui/WebViewInterface.kt:61-64` 在 `webView?.url == null`（首帧加载中）时保守放行。当前导航层已拦外链、桥在页面加载后注册，风险很低；可考虑在 `onPageStarted` 之后再向 JS 暴露桥对象，收窄这个时间窗。
5. **WebUI 分片下载写入缺大小闸**：`ui/webui/Download.kt:31-62` 的 `writeWebUIDownload` 逐块写出但无总字节上限；建议按场景补一个上限，与 P3-4 同源加固。
6. **双主题合规抽查结论**：本卷范围内设置/首页/投稿/评论等展示层均有成对的 Material/Miuix 分支；`AccountScreen` 由 `MainActivity` 显式包在 `MaterialExpressivePalette` 内（`MainActivity.kt:635`），属刻意的单主题页面，未按缺陷计。捐赠页 `DonateScreen.kt:28-29` 的微信绿/支付宝蓝为渠道品牌色常量，建议在注释里注明属于品牌色例外。

## 测试覆盖缺口（只列缺口，不算缺陷）

1. **WebUI 桥与边界**：来源判定、`exec`/`spawn`/文件接口/进程接口/下载保存的权限边界、JS 桥移除时机，缺少单测与集成测试。
2. **外部 Intent 分流**：深链 token 校验、ZIP/APK/主题包（`.sukisu`）识别分流、SAF/剪贴板多 URI 去重与缓存清理，缺少测试。
3. **凭据与会话**：Keystore 密封/解密、明文降级与旧盘迁移、会话过期判定、吊销失败重试队列、身份承诺生成，缺少测试。
4. **投稿 staging 与校验**：大小上限、中途取消清理、半成品副本删除、缺失安装器/模块.prop 的判定，缺少测试。
5. **设置锚点映射**：`normalize`/`pageFor`/`cardFor` 的别名与兜底分支、跨页锚点按页领取，缺少测试。
6. **双主题成对性**：缺少自动化扫描保证新增页面同时提供 Material 与 Miuix 分支，以及裸颜色/硬编码文案的静态检查。

## 未验证项

1. 本卷全部结论基于只读源码核对；**未编译、未装机、未真机点击**。标注「未真机验证」的条目均需在设备上复现后再定修复优先级。
2. P3-1 的注入可达性取决于模块 WebUI 的信任边界：已安装模块本身可在安装脚本里获得 root 权限，本桥未在该边界之外扩权；未构造恶意模块做端到端验证。
3. P3-5 主题包硬编码密钥的安全定级（仅防篡改 / 需要机密性）需产品或设计确认。
4. `ModuleUploadViewModel.kt` 为大文件分段读取，未逐行核对全部回调分支；其网络请求与后端契约的完整性不在本卷结论内。
5. `ui/util` 展示/转换类助手（见覆盖清单 B 节）未通读，仅做了 shell/路径/颜色/文案/空断言的静态扫描；若后续发现这些文件参与 root 命令拼接或落盘，应补一轮定向核对。
