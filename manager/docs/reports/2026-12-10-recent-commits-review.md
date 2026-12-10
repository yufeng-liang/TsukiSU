# 近期提交审查报告

- 审查范围：`41d2a40ad..HEAD`（HEAD `6552b29d7`）
- 提交数：6；文件变更：189 个（15 新增、174 修改），+7784/−1819
- 审查方式：4 个独立子代理分别审查构建、安全、正确性、双主题 UI，根代理对关键 P1 做本地交叉核对
- 结论：**P0 = 0；P1 = 7；P2 = 15**。整体没有发现崩溃、提权或内核 ABI 破坏，但存在需要修复的功能回归、权限确认缺口和测试红灯，建议修复 P1 后再发布。

## 一、提交清单

| 提交 | 内容 | 结论 |
|---|---|---|
| `0399c4635` | 修复设置页跳转无反馈与玻璃组件透明问题 | 未发现 P0/P1 |
| `b4690f69b` | 合入上游 KPM 与 Zygisk 更新并修复审查问题 | 有 P1/P2，见下 |
| `2547f16fa` | 统一顶栏与搜索栏样式并修复玻璃组件问题 | 有 P1/P2，见下 |
| `82d412e28` | 将 ksud 安装 banner 从 SukiSU/Nova 改为 TsukiSU | 未发现代码问题 |
| `e6bf53ec0` | 统一管理器双主题界面并完善 KPM 与 AI 能力 | 有 P1/P2，见下 |
| `6552b29d7` | 统一玻璃组件采样源并修复透明残影 | 未发现 P0/P1 |

## 二、P1（必须修复）

### P1-1 KPM 详情页卸载/Unload 后重进会立即弹回列表
- 提交：`b4690f69b`
- 位置：`manager/app/src/main/java/com/sukisu/ultra/ui/screen/kpm/KpmDetailMiuix.kt:81`、`KpmDetailMaterial.kt:70`、`manager/app/src/main/java/com/sukisu/ultra/ui/viewmodel/KpmDetailViewModel.kt:33-37,201,207`、`manager/app/src/main/java/com/sukisu/ultra/ui/screen/kpm/KpmScreen.kt:57`
- 证据：详情页两套主题都有 `LaunchedEffect(state.finished) { if (state.finished) onBack() }`；`bind()` 先读旧 `finished=true`，然后才异步 `load()`，而 `finished=false` 的复位在 `loadData()` 协程体里。KPM 详情不是独立导航目的地，离开详情不会 clear `KpmDetailViewModel`，所以卸载或 Unload 后再次进入同一模块时，首帧读到 `finished=true`，直接触发 `onBack()`。
- 影响：用户卸载模块或执行 Unload 后，该模块详情页无法再次打开，只能重启进程/Activity；Unload 本来不应关闭详情页。
- 建议：`bind()` 中在 `load()` 前同步 `_uiState.update { it.copy(finished = false) }`；`unload()` 不要置 `finished=true`；或把 `finished` 改成一次性事件，不走持久状态驱动返回。

### P1-2 评论点赞缓存竞态：旧 GET 覆盖新点赞，红心/计数回退
- 提交：`e6bf53ec0`
- 位置：`manager/app/src/main/java/com/sukisu/ultra/ui/util/ModuleComments.kt:231,264`、`manager/app/src/main/java/com/sukisu/ultra/ui/viewmodel/ModuleCommentsViewModel.kt:267,305-310`、`manager/app/src/main/java/com/sukisu/ultra/ui/viewmodel/ModuleRepoViewModel.kt:77,107-128`
- 证据：`fetchLikeState()` 在返回前无条件 `cacheLikeState()`；`likeWriteGeneration++` 的作废判断发生在 fetch 返回之后，因此旧 GET 已经写入全局缓存。列表侧 `ModuleRepoViewModel` 又用 `cachedLikeState()` 覆盖列表红心与计数。
- 影响：弱网或请求乱序时，刚点亮/取消的点赞会被旧快照写回，红心错误熄灭或复亮、计数回退，且会跨页面持续。
- 建议：缓存写入从 util 层移到调用方，仅在 `generation == likeWriteGeneration` 通过后执行；`setLike` 成功后立即写缓存并继续用代际号丢弃过期 GET。

### P1-3 标准顶栏下 Miuix 搜索胶囊丢失外边距，影响 5 个页面
- 提交：`2547f16fa`
- 位置：`manager/app/src/main/java/com/sukisu/ultra/ui/component/miuix/SuperSearchBar.kt:468-471,536-538`
- 证据：`outerModifier` 定义了 `padding(horizontal = 12.dp)` 与 `padding(top = searchBarTopPadding, bottom = 6.dp)`，但 `field` 的 Row 没有使用它，标准档分支只有 `else { field() }`。旧版 `2547f16fa^` 使用 `modifier = if (floating) Modifier.fillMaxWidth() else outerModifier`，标准档原本有边距。
- 影响：`TopBarStyle.STANDARD` 下搜索胶囊四边贴屏幕边缘，丢失 12dp 水平边距与上下间距；影响 `ModuleMiuix.kt:530`、`ModuleRepoMiuix.kt:365`、`SulogMiuix.kt:269`、`SuperUserMiuix.kt:396`、`ModuleUploadListMiuix.kt:408`。
- 建议：标准档也应用 `outerModifier`，例如让 `field` 接收 modifier，`else` 调用 `field(outerModifier)`，或统一在最外层 Box 上设置边距。

### P1-4 搜索栏图标/占位文字对比度被回退，浅色主题可读性变差
- 提交：`e6bf53ec0`（回退 `2547f16fa` 的修复）
- 位置：`manager/app/src/main/java/com/sukisu/ultra/ui/component/miuix/SuperSearchBar.kt:403-410,493-505,597-604`
- 证据：当前图标使用 `colorScheme.onSurfaceContainerHigh`，占位文字使用 `onSurfaceVariantSummary`。`2547f16fa` 的提交说明与注释曾明确写过：`onSurfaceContainerHigh` 在浅色主题为 `#A2A2A2`，放在玻璃/高亮胶囊上几乎看不清，所以当时统一改为 `onSurface`；`e6bf53ec0` 又改回低对比度 token，并把注释改成“与设置页搜索框视觉一致”。
- 影响：浅色主题、玻璃/半透明搜索胶囊上的搜索图标与占位词对比度不足，属于可访问性和视觉回归；搜索栏是主要入口。
- 建议：恢复 `onSurface` 或使用经对比度验证的语义 token；若产品要求与设置页一致，应同时修正设置页的颜色，而不是把搜索栏降到低对比度。

### P1-5 AI 的 KPM 安装/卸载绕过 ksud 所有权模型，可能覆盖或误删其它模块
- 提交：`e6bf53ec0`（新增 AI KPM 工具）
- 位置：`manager/app/src/main/java/com/sukisu/ultra/ui/screen/kpm/KpmOperations.kt:34-45,55-77`、`manager/ai/src/main/java/com/sukisu/ultra/ai/AiTools.kt:899-903`、`userspace/ksud/src/kpm.rs:1431-1439,1457-1465,1529-1560`
- 证据：`KpmOperations.install` 直接 `cp` 到 `/data/adb/kpm/$moduleId.kpm` 后加载，未检查文件是否被其它模块占用；`uninstall` 只删规范名 `$moduleId.kpm`，未按 `.kpm.info` 的 owner 清理。新 ksud 模型要求 `id` 等于 `.kpm.info name`，用 `owned_module_files`/`select_install_target` 防覆盖，并按所有者删除及清理 config/manifest。
- 影响：AI 工具可覆盖其它模块的 KPM 文件，卸载时可能误删不属于该模块的文件或出现假成功，破坏模块隔离。
- 建议：AI 的 install/uninstall 改走 `KpmRepositoryImpl.installModule/uninstallModule` 或与 ksud 相同的所有权检查；不要复用旧 `KpmOperations` 的裸文件路径。

### P1-6 AI 破坏性 KPM 操作未禁用“始终允许”，可能静默执行
- 提交：`e6bf53ec0`
- 位置：`manager/ai/src/main/java/com/sukisu/ultra/ai/AiTools.kt:890-895`、`manager/ai/src/main/java/com/sukisu/ultra/ai/AiToolGroup.kt:64-71`、`manager/ai/src/main/java/com/sukisu/ultra/ai/AiChatViewModel.kt:2051-2053`
- 证据：KPM action 调用 `confirm(force = true)` 时没有传 `allowRemember = false`，而 `confirm` 的参数默认 `allowRemember = true`；`AiChatViewModel` 对 `allowRemember=true` 且命中 `autoApprovedGrants` 的请求直接返回 true。
- 影响：用户对某个 KPM 操作点过一次“始终允许”后，同一授权 key 下的 install/uninstall/clear_config/control 等破坏性操作可在同轮不再弹确认卡。
- 建议：破坏性 KPM 写操作一律 `allowRemember = false`；若确实允许记住，按 action/module 拆分 scope，并只对非破坏性操作开放。

### P1-7 `kpm_ids` 新增 Rust 单测本身失败
- 提交：`b4690f69b`
- 位置：`userspace/ksud/src/kpm_ids.rs:145-147`
- 证据：注释称“8 个四字节字符 = 32 字节”，但 `"模"` 是 3 字节 UTF-8，8 个只有 24 字节；`assert!(check_id(&"模".repeat(8)).is_err())` 因此失败。本地执行 `rustc --test --edition 2024 userspace/ksud/src/kpm_ids.rs` 得到 9 passed / 1 failed，exit 101。
- 影响：单元测试红灯；当前 CI 未执行该测试所以未阻断构建，但会掩盖后续 KPM 名称回归。
- 建议：改为 `"😀".repeat(8)`（4 字节字符）或 `"a".repeat(32)`；同时把 `cargo test --test kpm_ids` 接入 CI。

## 三、P2（建议修复）

### 安全与边界
- `kpm load` 未做 `validate_args`，可伪造 `cfg=` token（`userspace/ksud/src/kpm.rs:167-191` 与 `:1015-1026` 的解析路径不一致）。
- `apply_config_text` 并发/失败回滚不完整，却输出“previous config restored”（`userspace/ksud/src/kpm.rs:1130-1173`）。
- `KpmKernelModule` 用 `/sys/module` 集合差集识别 host，可能记录/rmmod 无关模块（`manager/app/src/main/java/com/sukisu/ultra/data/KpmKernelModule.kt:189-200`）。
- `ksud kpm install` 先 `fs::read` 再判 32 MiB，AI `stagePickedFile` 无上限（`userspace/ksud/src/kpm.rs:1427-1430`），大文件峰值内存偏高。
- KPM CLI 位置参数未统一使用 `--`，模块名以 `-h` 开头时可能被当成帮助参数（`manager/app/src/main/java/com/sukisu/ultra/data/KsuCli.kt:1458-1471`）。

### 正确性
- `EvidenceBlock` 有 `label` 时只渲染 label，丢掉 `headline` 中的状态/日期提示（`ModuleColumnScreen.kt:985-1029`，Miuix 孪生实现 `:1709-1748`）。
- KpmControl 在切换命令后再切回，`pendingTokens` 残留会让 `canRun=false`，必须再编辑一次才能恢复（`KpmControlMaterial.kt:133,150-156`，Miuix 同构）。
- `kpm install` 重装既有条目时无条件 `enabled=true`，且 `--args ""` 无法清空旧参数（`userspace/ksud/src/kpm.rs:1487-1496`）。
- 评论提交成功后只本地插入，注释称会刷新但未调用 `refresh()`（`ModuleCommentsViewModel.kt` 的 `submit()`）。

### UI 与双主题
- 模块页玻璃 FAB 应用背景被重复合成：`ModuleMiuix.kt:371,726` 先得到已合成 backdrop，`ModuleFanFab.kt:185` 传给 `GlassFab`，`GlassFab.kt:46` 又执行 `rememberPageGlassBackdrop()`；自定义壁纸下颜色会加深、模糊失真。建议 `GlassFab` 对已合成输入不再二次合成。
- `GlassTopBars` 对整行 actions 应用 `28/24` 缩放（`GlassTopBars.kt:91-99,142-153`）；多 action 时测量宽度与绘制尺寸不一致，建议只缩放单个 24dp 图标，不缩放整行 Row。
- Material 悬浮底栏模糊固定关闭（`BottomBarMaterial.kt:87-88,97-105,159-181`），Miuix 仍跟随设置（`BottomBarMiuix.kt:160`），同一设置项在双主题下行为不一致；应在 Material 恢复模糊或隐藏/禁用设置项并说明。
- `WarningCard.Notice` 使用 `tertiaryContainer`（`WarningCard.kt:87-96`），警示语义弱化；建议使用项目 warning 语义色。
- 本地化：本区间默认 `values/strings.xml` 新增 45 个 key，`values-ja` 缺 13 个、`values-zh-rHK` 缺 3 个。日语缺失：`builtin_zygisk_opt_detach_init`、`builtin_zygisk_opt_detach_init_summary`、`builtin_zygisk_recommend_continue`、`builtin_zygisk_recommend_github`、`builtin_zygisk_recommend_message`、`builtin_zygisk_recommend_telegram`、`builtin_zygisk_recommend_title`、`builtin_zygisk_status_detached`、`module_repo_search_hint`、`module_verify_uid_missing`、`module_verify_uid_ready`、`module_verify_uid_section`、`sulog_search_hint`；港繁缺 `builtin_zygisk_opt_detach_init`、`builtin_zygisk_opt_detach_init_summary`、`builtin_zygisk_status_detached`。

### 构建与测试
- 新增 Rust 单测未接入 CI：`.github/workflows/ksud.yml:100` 只执行 `cargo build`，全仓库没有 `cargo test`；建议增加 `cargo test --test kpm_ids`，避免 P1-7 这类红灯被漏掉。

## 四、已验证无问题的区域
- 双主题分派：app+ai 共 121 处 `UiMode.Miuix ->` 与 121 处 `UiMode.Material ->` 按文件配平；抽查 `KpmDetailScreen.kt`、`BottomBar.kt`、`Dialog.kt`、`ChooseKmiDialog.kt` 均成对。
- 主题隔离：本区间 `*Miuix.kt` 未发现使用 `MaterialTheme`，`*Material.kt` 未发现使用 `MiuixTheme`；`ModuleRepoMiuix.kt:135-137` 的 M3 导入为基线既有，未计入本区间。
- `0399c4635` 的设置页锚点/高亮生命周期、`6552b29d7` 的玻璃采样 helper 与 10 个调用点、`82d412e28` 的 banner 改动，均未发现 P0/P1。
- 构建验证：`:app:assembleDebug :ai:test :app:testDebugUnitTest` 成功（ai 257 tests 0 failed；app 1081 tests 0 failed、3 skipped）；`git diff --check` 干净；`cargo check --tests --target aarch64-linux-android` 通过。

## 五、验证限制与建议顺序
- 本次未执行真机 UI 回归；设备 `192.168.10.87:32783` 在线但前台是 `com.tencent.tmgp.sgame/.SGameActivity`（王者荣耀），按用户偏好未自动打断。P1-1 建议真机复现：进入 KPM 模块详情 → Unload → 页面自动关闭 → 再点同一模块。P1-3/P1-4 建议两套主题、浅色/玻璃背景各截图一次。
- 建议顺序：先修 P1-1、P1-2、P1-5、P1-6（功能/权限），再修 P1-3、P1-4、P1-7（UI/测试），最后处理 P2；修完重新跑 `:app:assembleDebug :ai:test :app:testDebugUnitTest` 与 KPM 真机回归。
