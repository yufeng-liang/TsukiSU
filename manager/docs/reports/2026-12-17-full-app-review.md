# TsukiSU 管理器全 App 代码审查总报告

- 日期：2026-12-17
- 对象：`H:\sukisu\SukiSU-Ultra\manager`（包名 `com.sukisu.ultra`）
- 方式：只读静态审查（9 个批次并行）+ 修复后编译与 JVM 单元测试验证；未打 release 包、未真机装机。
- 范围：`app/src/main/java/com/sukisu/ultra/**`、`app/src/main/cpp/**`、`AndroidManifest.xml`、`res/`、`assets/`、构建配置与 `app/src/test/**`；不含 `ref/`。
- 分卷：`docs/reports/2026-12-17-full-app-review/part-B1…part-B9`
- 修复记录：`docs/reports/2026-12-17-full-app-review/fix-notes/FIX-RECORD.md`

## 一、总体结论

| 批次 | 范围 | P0 | P1 | P2 | P3 |
| --- | --- | --- | --- | --- | --- |
| B1 | 应用骨架、原生层、Manifest、构建配置 | 0 | 0 | 3 | 6 |
| B2 | 备份与恢复 | 0 | 0 | 0 | 4 |
| B3 | 数据层（repository / registry / column / proxy / script） | 0 | 1 | 0 | 9 |
| B4 | 定制与扩展（pkgrename / extensions / template / appprofile 等） | 0 | 0 | 3 | 5 |
| B5 | 模块、超级用户、仓库、内核模块、KPM | 0 | 0 | 1 | 6 |
| B6 | 刷机、内核刷写、安装、SuSFS、模块动作 | 0 | 1 | 2 | 10 |
| B7 | 外观与主题（主题商店、调色板、动态壁纸、裁剪） | 0 | 0 | 0 | 6 |
| B8 | 设置、首页、上传、账号、WebUI、页面框架、工具 | 0 | 0 | 0 | 7 |
| B9 | 通用组件、双主题横切、i18n、AI 旧审查复核 | 0 | 0 | 1 | 4 |
| **合计** | | **0** | **2** | **10** | **57** |

**结论**：无 P0；2 条 P1 均为根 shell 命令拼装/参数校验缺陷，已在修复轮全部修掉；其余 P2/P3 除用户指定跳过的「Miuix 主题混用 Material 图标」类外，均已修复或按理由保留。备份/恢复、加解密、ZIP 解压、主题包、WebView 等主链路原有兜底整体闭环。

## 二、P1（已修复）

| 编号 | 位置 | 问题 | 修复 |
| --- | --- | --- | --- |
| B3-F1 | `data/column/ColumnRollbackStore.kt:548`、`ui/util/KsuCli.kt:347` | 回滚卸载传入已带单引号的模块 id，`uninstallModule` 内正则校验必失败，模块残留 | 改传原始 `moduleId`，由 `KsuCli` 校验并加引号 |
| B6-P1-1 | `ui/screen/susfs/util/SuSFSBackupManager.kt:197-208`、`SuSFSConfig.kt:60-70` | 备份 JSON 配置键名未做白名单、未引号化即拼入 root shell，可命令注入 | 增加已知配置 key 白名单；键与值统一 `shellQuote`；还原时过滤非法 key 并提示；补单测 |

## 三、P2（已修复，10 条）

| 编号 | 位置 | 问题 |
| --- | --- | --- |
| B1-P2-1 | `app/proguard-rules.pro:17` | ProGuard 规则包名写成不存在的 `com.sukisu.nova`，动态壁纸 JS 桥方法 release 混淆后可能被剥离；改为真实嵌套类并补通用 `@JavascriptInterface` 保留规则 |
| B1-P2-2 | `cpp/jni.cc` | JNI 字符串入参 UTF-16 长度当 UTF-8 用、`GetStringUTFChars` 未判空、`strcpy` 无界；改 UTF-8 字节长度校验、判空、有界拷贝、超长拒绝 |
| B1-P2-3 | `KernelSUApplication.kt:118-120` | 未解锁态早退后初始化缺失且 `USER_UNLOCKED` 未注册；拆分可重入 `ensureUnlockedInit()` 并在解锁后补做 |
| B4-P2-1 / B3-F9 | `TemplateRepositoryImpl.kt`、`TemplateViewModel.kt` | 模板导入全失败仍报成功；改为统计成功/失败、全失败返回失败，id 加白名单 |
| B4-P2-2 | `AppProfileMiuix/Material.kt` | 组合/回调线程同步跑 root shell；移除列表与详情读取到 `Dispatchers.IO` 协程 |
| B4-P2-3 / B5-P2-1 / B9-F-1 | 多页面 + `ColumnWizardViewModel.kt` | 用户可见文案硬编码中文；迁移到 `strings.xml`（中英文成对），保留解析正则/协议常量 |
| B6-P2-1 | `ui/screen/susfs/util/SuSFSPathManager.kt:174,221,312,345,348` | 手工单引号包裹路径/映射参数未转义；统一改 `shellQuote` |
| B6-P2-2 | `ui/screen/install/InstallScreen.kt:614-633` | 伪装内核名/版本每键触发一次 root shell 写配置；加 400ms 防抖 + Mutex 串行写 |

## 四、P3 与改进建议处理摘要

- **安全/边界加固**：`Payload`/`ExtractImage` 循环读满与长度上限、`DataSourceChannel` 循环读；备份/模块暂存/KPM/账号/模板/keybox/WebUI/Intent 缓存等文件拷贝补字节上限；`RepoSourceRepository` 公网强制 HTTPS；`themeStoreToken` 改加密存储并兼容旧明文；URL 参数编码；`ModuleBanner` 远程 URL 门禁；`WebViewInterface.spawn` 参数与 `KsuCli` 包名等动态拼接补 `shellQuote`；WebUI 下载文件名清洗；`SuSFSConfig`/`PathManager` 引号统一；`.ko`/boot 候选加魔数/大小校验；动态壁纸帧加 8 MiB/4096px 上限。
- **并发/生命周期/IO**：`ProxyProberImpl` 与 `AccountRepository` 等放行 `CancellationException`；reboot 进程超时销毁并消费流；主线程 `PackageManager`/root/native 调用移 IO；`appScope` 挂异常处理；裁剪页 Bitmap 回收；`SplashScreen` 退出后停止帧循环；KernelFlash 加全局刷写互斥；`BackupRepository` 共享 OkHttpClient。
- **规范/体验**：裸 `Color(0xFF…)` 收敛为命名常量/token；Miuix/Material 控件与文案成对修正；`LazyColumn` 整卡拆分；`DownloadManager` 增加失败回调；账号/首页错误文案本地化；删除死代码 `KpmOperations.kt` 与 `BottomBarMiuix` 未用私有 Composable；`AppInfoCache` 加 LRU 与过期清理。
- **AI 旧审查残留（用户批注全修）**：`AiSettings` 敏感高级选项在 Keystore 不可用时失败关闭不写明文；`AiBackupCodec` 恢复过滤 MCP 敏感请求头、默认不覆盖本机 `systemPrompt`，确认页展示请求头名/覆盖拦截状态；为 `AiChatViewModel`、`AiSessionStore`、`ModuleFlashManager`、`AiBackupController` 补 41 条直接单测。
- **保留项（含理由）**：
  1. Miuix 分支混用 Material 图标（B4-P3-1、B6-P3-5、B7-P3-02）——用户指定跳过。
  2. `AppIconShortcutActivity` 保持 `exported=true`——桌面快捷方式需外部 Launcher 拉起，已补注释。
  3. B6-P3-9 自动回滚子项——失败自动刷回风险高，保留手动恢复提示，仅加全局互斥。
  4. B8-P3-5 主题包硬编码密钥——改协议会破坏已分发主题包兼容，仅补 KDoc 说明只做防篡改/混淆。
  5. `BackupOriginColors` 集中色表、`ModuleUploadPrefs` 上传凭据存储、`ThemeStoreRepository` 两条中文异常文案等低风险设计取舍项未改。

## 五、验证结果

- 编译：`.\gradlew.bat :app:compileDebugKotlin --console=plain` → BUILD SUCCESSFUL
- 单测：`.\gradlew.bat :app:testDebugUnitTest --console=plain` → BUILD SUCCESSFUL
- 统计：**181 个测试类，1561 tests / 0 failures / 0 errors / 4 skipped**（审查前基线约 1520，新增 41 条 AI 直接单测及 6 个边界/守卫测试文件）
- 验证边界：仅 JVM 编译与单测；未构建 release 包（ProGuard/R8 与原生 flag 改动需 CI 构建验证）、未真机安装、未实测 root 命令注入路径。