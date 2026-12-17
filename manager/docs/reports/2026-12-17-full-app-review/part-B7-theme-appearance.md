# B7 外观与主题 代码审查分卷（part-B7-theme-appearance）

- 审查日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查方式：只读静态核对（未修改任何源码 / 资源 / 构建文件，未编译、未装机、未提交）
- 范围：`ui/theme/**`、`ui/component/themeimport/**`、`ui/component/appearance/**`、`ui/component/liquid/**`、`ui/component/miuix/effect/**`、`ui/component/background/**`、`ui/screen/colorpalette/**`、`ui/screen/dynamicwallpaper/**`、`ui/screen/backgroundcrop/**`、`ui/screen/appearanceoverlay/**`、`ui/screen/themestore/**`、`data/repository/Theme*.kt`（见下方覆盖清单）
- 说明：本分卷独立完成，未读其他分卷结论；跨范围引用的 `ui/util/ThemePackageStorage.kt`、`ui/util/AppearanceOverlay.kt` 仅为核对 ZIP 穿越 / 颜色解析安全属性而抽样阅读，结论以本分卷证据为准。

## 严重度统计

| 等级 | 数量 | 说明 |
| --- | --- | --- |
| P0 | 0 | 可直接越权 / 泄密 / 必现崩溃 / 数据破坏 |
| P1 | 0 | 高优先级安全兜底可绕开，或核心功能明显错误 |
| P2 | 0 | 常见场景功能错误 / 明显规范违背 |
| P3 | 6 | 打磨与边界加固 |

> 结论：本范围内未发现可达的越权、泄密、必现崩溃或数据破坏缺陷；ZIP 解压、下载完整性、鉴权、WebView 与本地服务的主要兜底均已闭环。以下问题集中在内存生命周期、双主题一致性收口与少量规范 / 加固项。

## 覆盖清单

### data/repository/Theme*.kt（10 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `data/repository/ThemeCnbPrefixes.kt` | 已读 | CNB 镜像前缀匹配，`..` 拒绝 |
| `data/repository/ThemeDownloadStore.kt` | 已读 | 下载条目 / 凭据 / 临时文件落盘 |
| `data/repository/ThemeMediaInterceptor.kt` | 已读 | 媒体响应解密、前缀嗅探、重定向凭据隔离 |
| `data/repository/ThemeStoreAccessRepository.kt` | 已读 | 来源 URL 校验、token 解析、HTTPS 强制、私有 / 回环判定 |
| `data/repository/ThemeStoreConsentStore.kt` | 已读 | 同意书落盘 `noBackupFilesDir` 明文 JSON（仅标记位） |
| `data/repository/ThemeStoreDefaults.kt` | 已读 | 默认主题数据 |
| `data/repository/ThemeStoreHistoryStore.kt` | 已读 | 历史条目模型；本机不存历史 |
| `data/repository/ThemeStorePreviewLoader.kt` | 已读 | Coil 专用 loader、并发 4、共享内存缓存 |
| `data/repository/ThemeStoreRepository.kt` | 已读（分段读完，1675 行） | 目录 / 下载 / 预览 / 评论 / 上传 / 鉴权编排，大小上限与 SHA-256 校验 |
| `data/repository/ThemeStoreResumableUploader.kt` | 已读 | 分片续传、分片大小 / 并发 / 校验、临时目录清理 |

### ui/theme（10 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/theme/AppearanceImageEffects.kt` | 已读 | 外观图像效果模型与解析 |
| `ui/theme/AppearanceOverlayColors.kt` | 已读 | 覆盖色令牌解析 |
| `ui/theme/Colors.kt` | 已读 | 兜底种子色、成功 / 警示色、种子色板 |
| `ui/theme/MaterialTheme.kt` | 已读 | Material 色方案映射 |
| `ui/theme/MiuixTheme.kt` | 已读 | Miuix 色方案映射 |
| `ui/theme/Shape.kt` | 已读 | 形状令牌 |
| `ui/theme/Theme.kt` | 已读 | 主题容器、本地上下文 |
| `ui/theme/ThemeExt.kt` | 已读 | 主题扩展判定 |
| `ui/theme/TopBarStyle.kt` | 已读 | 顶栏样式枚举 |
| `ui/theme/Type.kt` | 已读 | 字体令牌 |

### ui/component/themeimport（3 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/component/themeimport/ThemeImportDialog.kt` | 已读 | 导入确认壳，解析在 util 层 |
| `ui/component/themeimport/ThemeExportDialog.kt` | 已读 | 导出确认壳 |
| `ui/component/themeimport/ThemeOptionsDialog.kt` | 已读 | 导入选项（背景 / 卡片 / 贴纸 / 图标 / 文本 / 动态）成对分支 |

### ui/component/appearance（4 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/component/appearance/AppearanceColorPickerDialog.kt` | 已读 | 色相 / 饱和度明度取色、非法值解析、对比度提示 |
| `ui/component/appearance/AppearanceOverlayComponents.kt` | 已读 | 覆盖页通用组件 |
| `ui/component/appearance/AppearanceOverlayDialog.kt` | 已读 | 覆盖选项对话框，双主题分支 |
| `ui/component/appearance/AppearanceOverlayPresets.kt` | 已读 | 静态预设（hex 字符串数据） |

### ui/component/liquid（4 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/component/liquid/CombinedBackdrop.kt` | 已读 | 组合背景 |
| `ui/component/liquid/InnerShadow.kt` | 已读 | 内阴影 |
| `ui/component/liquid/Lens.kt` | 已读 | 透镜 / 虚化 |
| `ui/component/liquid/Vibrancy.kt` | 已读 | 活力混合 |

### ui/component/miuix/effect（7 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/component/miuix/effect/BgEffectBackground.kt` | 已读 | 背景效果容器 |
| `ui/component/miuix/effect/BgEffectConfig.kt` | 已读 | 效果配置模型 |
| `ui/component/miuix/effect/BgEffectModifier.kt` | 已读 | 效果修饰链 |
| `ui/component/miuix/effect/BgEffectPainter.kt` | 已读 | 自定义绘制 |
| `ui/component/miuix/effect/ColorBlendToken.kt` | 已读 | 混合层常量（镜像上游示例） |
| `ui/component/miuix/effect/DeviceType.kt` | 已读 | 设备类型判定 |
| `ui/component/miuix/effect/OS3BgFrag.kt` | 已读 | OS3 背景片段 |

### ui/component/background（2 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/component/background/DynamicWallpaperBackground.kt` | 已读（分段读完，796 行） | 动态壁纸 WebView、JS 桥接、loopback 媒体服务、range 校验 |
| `ui/component/background/DynamicWallpaperTransform.kt` | 已读 | 变换参数模型 |

### ui/screen/backgroundcrop（5 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/screen/backgroundcrop/BackgroundCropScreen.kt` | 已读 | 裁剪页状态编排、加载 / 保存 / 回收 |
| `ui/screen/backgroundcrop/BackgroundCropScreenMaterial.kt` | 已读 | Material 分支 |
| `ui/screen/backgroundcrop/BackgroundCropScreenMiuix.kt` | 已读 | Miuix 分支 |
| `ui/screen/backgroundcrop/CropBitmap.kt` | 已读 | 解码、EXIF 定向、裁剪位图、落盘 |
| `ui/screen/backgroundcrop/CropViewport.kt` | 已读 | 视口手势 / 变换 |

### ui/screen/appearanceoverlay（3 个，全部读完）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/screen/appearanceoverlay/AppearanceOverlayScreen.kt` | 已读 | 覆盖页状态编排、取色兜底 |
| `ui/screen/appearanceoverlay/AppearanceOverlayScreenMaterial.kt` | 已读（分段读完，591 行） | Material 分支 |
| `ui/screen/appearanceoverlay/AppearanceOverlayScreenMiuix.kt` | 已读（分段读完，576 行） | Miuix 分支 |

### ui/screen/dynamicwallpaper（4 个，Miuix / Material 分段抽样）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/screen/dynamicwallpaper/DynamicHomeCardStage.kt` | 已读 | 首页卡片预览舞台 |
| `ui/screen/dynamicwallpaper/DynamicWallpaperScreen.kt` | 已读 | 动态壁纸页状态编排、变换 / 静音 / FPS 回写 |
| `ui/screen/dynamicwallpaper/DynamicWallpaperScreenMiuix.kt` | 已读（分段读完 1–540 行 + 尾段 541–688） | Miuix 分支 |
| `ui/screen/dynamicwallpaper/DynamicWallpaperScreenMaterial.kt` | 抽样核对（前 120 行 + 风险点 grep） | Material 分支，与 Miuix 并行结构 |

### ui/screen/colorpalette（9 个；2 个大文件抽样核对）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/screen/colorpalette/AdaptiveThemeBuilderScreen.kt` | 已读 | 自适应主题构建页（Material3，见 F-观察 1） |
| `ui/screen/colorpalette/ColorPaletteScreen.kt` | 已读 | 调色板页状态编排 |
| `ui/screen/colorpalette/ColorPaletteScreenMaterial.kt` | 抽样核对（风险点 grep + 关键段 388 / 835 / 2392） | 2491 行，presentational |
| `ui/screen/colorpalette/ColorPaletteScreenMiuix.kt` | 抽样核对（风险点 grep + 关键段 838 / 1665） | 2461 行，presentational |
| `ui/screen/colorpalette/ColorPaletteUiState.kt` | 已读 | 状态模型 |
| `ui/screen/colorpalette/ThemePreview.kt` | 抽样核对（runCatching / File / AsyncImage 段 238 / 501 / 694 / 869 / 1277 / 1437） | 1661 行，预览布局，无手动位图 |
| `ui/screen/colorpalette/ThemePreviewDialog.kt` | 已读（40 行） | 预览对话框壳 |
| `ui/screen/colorpalette/ThemePreviewSamples.kt` | 已读 | 预览样本色与示例 |
| `ui/screen/colorpalette/ThemeSettingsCategory.kt` | 已读 | 分类枚举、AI 桥 section 映射 |

### ui/screen/themestore（21 个；ViewModel 与浏览 / 偏好 / 协议 / 格式化 / 测速 / 表情已读，其余页面抽样核对）

| 文件 | 状态 | 备注 |
| --- | --- | --- |
| `ui/screen/themestore/ThemeStoreViewModel.kt` | 已读（分段读完，2439 行） | 目录 / 详情 / 评论 / 上传 / 提交 / 历史编排、临时目录清理 |
| `ui/screen/themestore/ThemeStoreScreen.kt` | 抽样核对（头部 + 风险点 grep） | 2358 行，主页面 |
| `ui/screen/themestore/ThemeStoreUploadScreen.kt` | 抽样核对（前 120 行 + 风险点 grep） | 1193 行，投稿表单 |
| `ui/screen/themestore/ThemeStoreBrowse.kt` | 已读 | 浏览标签 / 别名匹配 |
| `ui/screen/themestore/ThemeStoreMarkdown.kt` | 已读 | Markdown → AnnotatedString，URL 限 http/https，无 WebView |
| `ui/screen/themestore/ThemeStorePreferences.kt` | 已读 | 同意书 / R18 偏好对话框与页面 |
| `ui/screen/themestore/ThemeStoreExpressive.kt` | 已读 | 卡片 / 徽章 / 状态标签组件 |
| `ui/screen/themestore/ThemeStoreColors.kt` | 已读 | 卡片 / 搜索 / 边框色令牌 |
| `ui/screen/themestore/ThemeStoreUi.kt` | 已读 | 来源显示名 |
| `ui/screen/themestore/ThemeTransferFormat.kt` | 已读 | 字节 / 时长格式化（ROOT  locale） |
| `ui/screen/themestore/TransferSpeedMeter.kt` | 已读 | 5 秒滑动窗口测速，`@Synchronized` |
| `ui/screen/themestore/ThemeStoreUploadResultScreen.kt` | 抽样核对（前 80 行） | 228 行，结果页 |
| `ui/screen/themestore/ThemeStoreAuthorScreen.kt` | 抽样核对（风险点 grep） | 352 行 |
| `ui/screen/themestore/ThemeStoreComments.kt` | 抽样核对（风险点 grep） | 945 行 |
| `ui/screen/themestore/ThemeStoreDetail.kt` | 抽样核对（风险点 grep） | 849 行 |
| `ui/screen/themestore/ThemeStoreDownloadsScreen.kt` | 抽样核对（风险点 grep） | 521 行 |
| `ui/screen/themestore/ThemeStoreHistoryScreen.kt` | 抽样核对（风险点 grep） | 562 行 |
| `ui/screen/themestore/ThemeStoreMessagesScreen.kt` | 抽样核对（风险点 grep） | 385 行 |
| `ui/screen/themestore/ThemeStoreSourcesScreen.kt` | 抽样核对（风险点 grep） | 901 行 |
| `ui/screen/themestore/ThemeStoreSubmissionsScreen.kt` | 抽样核对（风险点 grep） | 710 行 |

## Finding 列表

> 定级：P0 可直接越权 / 泄密 / 必现崩溃 / 数据破坏；P1 高优先级安全兜底可绕开或核心功能明显错误；P2 常见场景功能错误 / 明显规范违背；P3 打磨与边界加固。本卷无 P0 / P1 / P2。

### P3-01 裁剪页加载的源 Bitmap 离开页面未回收，低内存设备上原生内存延迟释放

- **path:line**：`ui/screen/backgroundcrop/BackgroundCropScreen.kt:122-133`
- **触发条件**：进入背景裁剪页，`loadCropSource` 解码出大图后按返回 / 离开页面；或反复进出裁剪页。
- **直接后果**：源位图（ARGB_8888，2048px 约 16MB）在 composition 移除后仍被 `bitmap` 状态持有，直到 GC；低内存设备上原生内存回收被延迟，存在短时内存压力放大风险（不会直接崩溃，但不符合及时释放原则）。
- **最小证据**：
  - `DisposableEffect(sourcePath) { onDispose { ImageStorage.discardStaged(sourcePath) } }`（122–124 行）——只清理临时文件，未触点位图；
  - `LaunchedEffect(sourcePath) { val loaded = withContext(Dispatchers.IO) { loadCropSource(...) }; bitmap = loaded }`（126–133 行）——旧位图未在替换 / 退出前回收。
- **最小修复方向**：在 `onDispose` 中记录当前 `bitmap`，若非回收则 `recycle()`；或在加载下一张前回收上一张；注意输出已复制为文件，源位图回收不影响保存结果。
- **是否已本地复核**：已只读核对源码；真机内存曲线 / GC 行为未验证。

### P3-02 Miuix 分支使用 Material Icons 且压小尺寸，未走 MiuixIcons.Glass 体系

- **path:line**：
  - `ui/screen/backgroundcrop/BackgroundCropScreenMiuix.kt:22-27, 78, 90`
  - `ui/screen/appearanceoverlay/AppearanceOverlayScreenMiuix.kt:26-32`
  - `ui/screen/dynamicwallpaper/DynamicWallpaperScreenMiuix.kt:29-34`
  - `ui/screen/colorpalette/ColorPaletteScreenMiuix.kt:57-88`（抽查）
- **触发条件**：UiMode 为 Miuix 时进入上述页面。
- **直接后果**：图标语义与视觉密度与 Miuix 原生不一致；图标尺寸被压到 14–22dp，不符合「保持原生 28dp 不压小」的规范。
- **最小证据**：上述文件均 `import androidx.compose.material.icons.*` 并在 `Icon` / `IconButton` 中使用 `Icons.Rounded.*`；项目内 `MiuixIcons.Glass.*` 已在其他 Miuix 页面普遍使用（如 `ai/AiChatMiuix.kt`、`ui/component/miuix/SuperSearchBar.kt`）。
- **最小修复方向**：按 AGENTS 规则 1 将对应动作图标替换为 `MiuixIcons.Glass.*`，保持原生尺寸；缺失语义图标先在 Glass 体系补位。
- **备注**：该用法在项目内较普遍，属一致性收口项；非本卷独有，也不影响功能正确性。
- **是否已本地复核**：已只读核对源码；装机视觉未验证。

### P3-03 顶栏 actions 放置主操作按钮（TextButton / Button），与主操作位置规则不符

- **path:line**：
  - `ui/screen/backgroundcrop/BackgroundCropScreenMiuix.kt:95-100`（`TextButton`「完成」置于顶栏 actions）
  - `ui/screen/backgroundcrop/BackgroundCropScreenMaterial.kt:88-95`（`Button`「完成」置于顶栏 actions）
- **触发条件**：打开背景裁剪页。
- **直接后果**：顶栏同时承担导航与主操作，按钮在窄屏 / 玻璃浮顶栏下拥挤；与「主操作按钮置于内容区 / 对话框 / 下拉菜单，顶栏只留导航与次要图标动作」的规则不一致。
- **最小证据**：两个分支均在 `actions = { ... }` 槽内直接渲染 `TextButton` / `Button` 完成确认动作；`IconButton` 仅用于「原图 / 关闭」等次要动作。
- **最小修复方向**：将「完成」下移到内容区底部主按钮区或确认对话框；顶栏 actions 只保留次要图标动作。
- **是否已本地复核**：已只读核对源码；布局真机效果未验证。

### P3-04 裸 ARGB 色值散落在主题层与页面样本中

- **path:line**：
  - `ui/theme/Colors.kt:45-61`（`keyColorOptions` 15 个 `Color(0xFF…)`）
  - `ui/screen/colorpalette/ThemePreviewSamples.kt:161`（`Color(0xFF1C1B1F)` / `Color(0xFFE7E0EC)` 明暗表面色）
  - `ui/screen/appearanceoverlay/AppearanceOverlayScreen.kt:98-100`（`0xFF000000` / `0xFFFFFFFF` 取色兜底 ARGB）
- **触发条件**：浏览种子色板 / 预览样本 / 打开覆盖取色器。
- **直接后果**：色值未集中收口，后续换主题 / 暗色适配时容易遗漏；样本明暗表面色绕过了主题令牌。
- **最小证据**：上述行直接写 `Color(0xFF…)` 或裸 `0xFF….toInt()`，未引用 `MaterialTheme.colorScheme.*` / `MiuixTheme.colorScheme.*` / 命名常量。
- **最小修复方向**：种子色板抽成命名常量或令牌表；预览样本明暗表面色走令牌；取色兜底 ARGB 提取为具名常量并注释用途。
- **是否已本地复核**：已只读核对源码。

### P3-05 动态壁纸 WebView 桥接 `onFrame` 的 data URL 未做字节上限校验

- **path:line**：`ui/component/background/DynamicWallpaperBackground.kt:313-327`
- **触发条件**：本地被导入的主题包 HTML / JS 通过 `onFrame(dataUrl)` 回传超大 base64 帧数据。
- **直接后果**：`decodeDynamicWallpaperFrame` 在 IO 线程直接 `Base64.decode` + `decodeByteArray`，未限制 payload 字节数；异常超大 payload 会挤占内存。当前页面由本地受控素材生成、前端有节流，实际风险低，但缺一道兜底。
- **最小证据**：
  - 桥接 `@JavascriptInterface fun onFrame(dataUrl: String)` 直接回调（312–315 行）；
  - `decodeDynamicWallpaperFrame` 仅判空分隔符与 `bytes.isEmpty()`，无大小上限（319–327 行）。
- **最小修复方向**：解码前校验 base64 字节数上限（例如与预览上限对齐，8MB），超限丢弃并走 `onError`；同时限制单帧位图尺寸。
- **是否已本地复核**：已只读核对源码；真机大 payload 行为未验证。

### P3-06 外观覆盖页「重置」控件双分支形态不一致

- **path:line**：
  - `ui/screen/appearanceoverlay/AppearanceOverlayScreenMaterial.kt`（Material 侧 `TextButton` 文字「重置」）
  - `ui/screen/appearanceoverlay/AppearanceOverlayScreenMiuix.kt`（Miuix 侧 `IconButton` + `Icons.Rounded.RestartAlt` 图标重置）
- **触发条件**：在两种 UiMode 下分别打开外观覆盖页。
- **直接后果**：同一操作在双主题下控件形态、文案曝光方式不一致，影响成对体验；不属于功能错误。
- **最小证据**：Material 分支用文字按钮承载重置，Miuix 分支用图标按钮；两侧未对齐同一控件与语义。
- **最小修复方向**：对齐控件形态（建议统一为带文案的次要按钮，或统一为带 `contentDescription` 的图标按钮），并核对双分支可见性 / 禁用状态一致。
- **是否已本地复核**：已只读核对源码；装机视觉未验证。

## 改进建议（不计入 Finding 数量）

1. **ZIP / 主题包安全已闭环**：导入解析在 `ui/util/ThemePackageStorage.kt`（跨范围抽样核对）按条目名精确匹配，解压落到 `cacheDir/createTempFile`，不使用条目名作为路径；单条目大小、聚合解压图片字节数有上限，重复条目拒绝，图片先 `inJustDecodeBounds` 预校验。未发现 Zip Slip 或越界写入路径。
2. **下载完整性与临时文件清理**：目录体 8MB、预览 8MB、包体 128MB 上限；落盘前校验条目大小与 SHA-256，校验失败删除临时文件并校验 receipt；上传准备的工作目录在 `finally` 中清理（成功 / 失败 / 取消均覆盖）。
3. **鉴权与凭据隔离**：来源 URL 拒绝 userinfo / query / fragment，强制 HTTPS（回环除外）；token 走正则白名单；重定向到跨源主机时凭据被剥离（`protectThemeStoreRedirectCredentials`）。Repository 内未见 token 明文落盘或日志打印。
4. **同意书 / 历史存储**：同意书为 `noBackupFilesDir` 明文 JSON，仅存「已接受 + 时间戳 + R18 标记」，不含密钥；历史由账号侧维护，本机不落历史。
5. **WebView / 本地服务收紧项**：动态壁纸 WebView 关闭文件 / 内容访问、DOM 存储、混合内容，禁用多窗口；顶层导航被 `shouldOverrideUrlLoading` 拦截；本地媒体服务走 loopback + token，媒体名白名单 + 拒绝 `..` + 目录规范化校验，仅支持单 Range。
6. **颜色解析**：非法颜色经 `parseColorValue` 返回 `null`，外观 JSON 有 `MAX_BYTES` 上限与 schema 版本校验；取色器在非法输入时不回写半成品状态。建议后续补一组颜色边界单测（见测试缺口）。
7. **主题商店页面为有意 Material 表面**：`MainActivity.kt` 中 ThemeStore / Adaptive Builder 路由统一包裹 `MaterialExpressivePalette`，这些页面按 Material3 呈现，并非漏写 Miuix 分支；若产品后续要求双主题一致，再补 Miuix 分支。
8. **测速与并发**：`TransferSpeedMeter` 五秒滑动窗口 + 同步锁；预览 loader 并发 4、共享内存缓存，避免快滑扇出大量图片下载。

## 测试覆盖缺口（单列，不算缺陷）

- 主题包 ZIP：路径穿越、单条目 / 聚合超大解压、重复条目、损坏 / 未知 schema JSON、非法颜色值的单元测试未见。
- 主题商店：下载 SHA-256 不匹配、续传断点恢复、分片失败重试、上传分片恢复 / 取消清理的测试未见。
- 颜色与对比度：`#RGB` / `#ARGB`、越界 alpha、对比度阈值边界、非法字符串回退的测试未见。
- 动态壁纸：WebView 桥接异常回调、超大 data URL、渲染进程被杀 / 离开页面后的资源释放回归测试未见。
- 双主题一致性：Miuix / Material 分支控件形态、文案、禁用状态成对的快照或参数化测试未见。

## 未验证项

- 本分卷未编译、未装机；P3-01 内存回收、P3-02/03/06 视觉与布局、P3-05 大 payload 行为均需真机或构建验证。
- 抽样核对的大页面（`ThemeStoreScreen`、`ThemeStoreUploadScreen`、`ThemeStoreDetail`、`ThemeStoreComments`、`ThemeStoreSubmissionsScreen`、`ColorPaletteScreenMaterial/Miuix`、`ThemePreview.kt` 等）未逐行读完；已按高危模式（WebView / exec / 明文落盘 / 裸色 / 中文文案 / 协程与文件操作）grep 并抽读关键段，未发现高危路径。如需逐行补审，可在后续轮次展开。
- 跨范围的 `ui/util/ThemePackageStorage.kt`、`ui/util/AppearanceOverlay.kt`、`data/model/ThemeStoreModels.kt` 由其他分卷主审，本分卷仅为核对安全属性做了交叉引用，未对其完整性下结论。
