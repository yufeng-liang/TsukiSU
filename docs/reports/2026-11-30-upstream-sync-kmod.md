# 上游同步报告（2026-11-30，sync/upstream-2026-11-30）

范围：SukiSU-Ultra 相对 upstream `shirkneko/SukiSU` main 的 39 个提交中，本轮实际落地的 manager / kernel / userspace 改动。

## 已同步

| 提交 | 内容 | 落地方式 |
| --- | --- | --- |
| 13 个 core（ec3e67754、67d94d5d6、4a1f6c52f、ed4dafb5e、e103dde41、747d62463、1bbd09e01 等） | KPM 命令发现与实时输出、kpm.ko 加载、KPM 默认开启、supercall 兼容、clippy | 前序会话已落地 |
| ec3e67754（安装页部分） | 安装页「作为内核模块安装」+ 测试加载 / 移除加载 | FlashUtils 新增 `InstallKpmModule`/`RemoveKpmModule`；KsuCli 新增 `KpmHost`/`getKpmHost()`；InstallUiState/InstallScreen/InstallMiuix/InstallMaterial 接线 |
| 169c61986 | kmod：松散内核模块安装与开机加载 | manager 新页面 5 文件（KernelModuleInstaller*）+ KoArchive.kt；删除旧 blocklist 页面 5 文件（保留 Model/Repository 供 AI 维护工具）；Module/Tools 入口与路由重接；116 条 `kmod_*` 文案 4 locale；ksud `kmod.rs` 1121 行 + cli/init_event/main 接线；`module_blacklist.c` 新增只读 get 与 0440 权限 |
| aa2344a5f | KPM 安装措辞统一 | 21 条 `install_kpm_*` 取自 upstream/main 回写 values / zh-rCN / zh-rTW / zh-rHK |
| e2b6a5a79 | LKM 内核上首页也显示 KPM 计数 | HomeViewModel 去 lkmMode 门槛 + unsupported 判定；HomeActions.onKpmClick；首页统计卡可点进 KPM 页 |
| 1ac18078e | 不走 `InputStream.readNBytes` 读 kpm.ko 头 | 本地已存在等价实现（手写 64 字节循环读） |
| 54d6da4e7 | 主题商店列表热更新（60 s 静默同步，304 时不动列表） | Repository `catalogDir`/`cachedCatalog`/`touch`，ViewModel `syncOnEnter`/`paintCachedCatalog`/`syncCatalogQuietly`/`buildItems`/`isMaintenance`，Screen 进入时触发 |
| 6067f1923 | 复用已学到的 CNB 下载前缀 | 本地 `ThemeCnbPrefixes.kt`、`ThemeStorePreviewLoader.kt` 与上游一致 |
| b7ae7612d | 从 zip 导入内核模块（带 vermagic 匹配与参数导入） | 随 HEAD 版 KernelModuleInstaller*/KoArchive/KoModuleInfo/KoModuleParams 一并带入 |

## 未同步（含原因）

- **6901ca388 / e9a8df60b / 6495a5332（主题商店选源简化）**：会删除本 fork 自研的「区域/VPN 选源 + extra sources 多源编辑」（`ThemeStoreDefaults.kt` 190 行、`ThemeStoreSourcesScreen.kt` 925 行），属于功能回退；其中 `6495a5332` 的目标地址 `https://themes.neko.shirkneko.top:8443/` 本地已是大陆默认源。`e9a8df60b` 的「离开页面自动落盘」bugfix 与删功能耦合，且本地有显式保存按钮，暂不移植。
- **862ed557d**：kpm.ko 伴随所有安装方式，需要重写 `FlashIt.Sequence`、`MainActivity`、`Routes`、`KernelFlashScreen` 共 406 行，超出本轮范围。
- **13 个 CI / CNB / 内置 token 提交**（8350b5000、ba7da5741、888947d36、35bd830ac、b12d30be9、69c1e5c1c、cf21980ab、0d1decfa2、2849e6005、478a7ea51、10126288e、eeeb52ea7 等）：与 fork 打包流程无关，按既定口径跳过。

## 验证

- `./gradlew :app:assembleDebug :ai:test :app:testDebugUnitTest` → BUILD SUCCESSFUL（1m 10s，日志 `test-artifacts/logs/gradle-final1.log`）。
- `cargo check -p ksud --target aarch64-linux-android` → 通过（15.04s，NDK 29）。
- 真机两套主题（miuix / Material）自检**未做**：`adb devices` 无设备。

## 已知差异 / 注意

- kmod 与 KPM 的文案在上游只有英文 + 简中，繁中（zh-rTW / zh-rHK）是本 fork 用 OpenCC 机器转换补齐的。
- 旧 blocklist 页面删除后，`AiMaintenanceController` 仍通过保留的 `KernelModulesParser` 读取 `block_modules`，AI 工具行为不变。