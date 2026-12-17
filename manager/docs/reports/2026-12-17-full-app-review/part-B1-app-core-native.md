# B1 应用骨架与原生层 — 只读代码审查分卷

- 审查日期：2026-12-17
- 工作根目录：`H:\sukisu\SukiSU-Ultra\manager`
- 审查方式：只读核对源码；未修改任何源码/资源/构建文件，未编译、未装机、未提交。
- 范围：根包 Application / Kernels / Natives、`core/tasks/**`、`core/utils/**`、`app/src/main/cpp/**`、`AndroidManifest.xml`、`res/xml/*`、根与 app Gradle 文件、版本目录、`proguard-rules.pro`、`baselineprofile/` 源码（已排除 `build/` 产物与 `ref/`）。

## 严重度统计

| 等级 | 数量 | 说明 |
| --- | --- | --- |
| P0 | 0 | 可直接越权 / 泄密 / 必现崩溃 / 数据破坏 |
| P1 | 0 | 高优先级安全兜底可绕开，或核心功能明显错误 |
| P2 | 3 | 常见场景功能错误 / 明显规范违背 / 边界加固缺口 |
| P3 | 6 | 打磨与边界加固 |

> 本卷未发现 shell 命令拼接注入点：Kotlin 侧本卷范围内没有 `Runtime.exec` / `ProcessBuilder` 拼命令；原生层 `execl` / `execve` 均以 argv 传参，不走 shell（见 jni.cc:491、adbroot.cc:100）。

## 覆盖清单

### 本卷直接读取（均已完整读完，无未读完项）

| 文件 | 读取状态 |
| --- | --- |
| `app/src/main/java/com/sukisu/ultra/KernelSUApplication.kt` | 全读 |
| `app/src/main/java/com/sukisu/ultra/Kernels.kt` | 全读 |
| `app/src/main/java/com/sukisu/ultra/Natives.kt` | 全读 |
| `app/src/main/java/com/sukisu/ultra/core/tasks/ExtractImage.kt` | 全读 |
| `app/src/main/java/com/sukisu/ultra/core/tasks/Payload.kt` | 全读 |
| `app/src/main/java/com/sukisu/ultra/core/tasks/BootKernelVersion.kt` | 全读 |
| `app/src/main/java/com/sukisu/ultra/core/utils/DataSourceChannel.kt` | 全读 |
| `app/src/main/cpp/adbroot.cc` | 全读 |
| `app/src/main/cpp/jni.cc` | 全读 |
| `app/src/main/cpp/ksu.cc` | 全读 |
| `app/src/main/cpp/ksu.h` | 全读 |
| `app/src/main/cpp/logging.h` | 全读 |
| `app/src/main/cpp/CMakeLists.txt` | 全读 |
| `app/src/main/AndroidManifest.xml` | 全读 |
| `app/src/main/res/xml/filepaths.xml` | 全读 |
| `app/src/main/res/xml/backup_rules.xml` | 全读 |
| `app/src/main/res/xml/data_extraction_rules.xml` | 全读 |
| `app/src/main/res/xml/network_security_config.xml` | 全读 |
| `app/build.gradle.kts` | 全读 |
| `build.gradle.kts` | 全读 |
| `settings.gradle.kts` | 全读 |
| `gradle.properties` | 全读 |
| `gradle/libs.versions.toml` | 全读 |
| `app/proguard-rules.pro` | 全读 |
| `baselineprofile/build.gradle.kts` | 全读 |
| `baselineprofile/src/main/java/com/sukisu/baselineprofile/BaselineProfileGenerator.kt` | 全读 |

### 为核对结论交叉读取（非本卷归属文件）

| 文件 | 用途 |
| --- | --- |
| `app/src/main/java/com/sukisu/ultra/ui/component/background/DynamicWallpaperBackground.kt`（:297-316, :376） | 核对壁纸桥接类真实包名/类名，用于判断 proguard 规则是否命中 |
| `app/src/main/java/com/sukisu/ultra/ui/AppIconShortcutActivity.kt`（:17-42） | 核对导出 Activity 是否有提权动作 |
| `app/src/main/java/com/sukisu/ultra/data/repository/SettingsRepositoryImpl.kt`（:152-166） | 核对 Application 中重复实例化是否持有非单例状态 |

### 明确未读（归属其他分卷，不在本卷范围）

- `app/src/main/java/com/sukisu/ultra/core/pkgrename/**`（包名重命名链路）。
- `ui/`、`ai/`、`data/repository/` 下其余文件；`ref/` 参考源码。

---

## Finding 列表

### P2-1 ProGuard 保留规则引用了不存在的包名，动态壁纸 JS 桥接方法在 release 混淆后可能被剥离/改名

- **path:line**：`app/proguard-rules.pro:17`
- **触发条件**：出 release 包（`isMinifyEnabled = true`，见 `app/build.gradle.kts:117`）走 R8 收缩/混淆，且用户使用动态壁纸 WebView。
- **直接后果**：`addJavascriptInterface` 注入的桥接方法是被 JS 反射调用的，R8 在 Kotlin 侧看不到调用点；保留规则本应把这些方法钉住，但规则写的是 `com.sukisu.nova.ui.component.background.DynamicWallpaperBridge`，而源码里真实类是 `com.sukisu.ultra.ui.component.background.DynamicWallpaperBackground.kt:297` 的私有嵌套类 `DynamicWallpaperBridge`（三个 `@JavascriptInterface` 方法：`:302 onReady`、`:307 onError`、`:312 onFrame`）。规则按类名匹配，`nova` 包在源码中不存在，等于没保留；release 下方法可能被删或改名，WebView 侧回调 `undefined`，动态壁纸就绪/报错/帧回调链路失效。
- **最小证据**：
  - 规则原文：`-keepclassmembers class com.sukisu.nova.ui.component.background.DynamicWallpaperBridge { @android.webkit.JavascriptInterface <methods>; }`
  - 真实定义：`private class DynamicWallpaperBridge(...)`，所在文件包名 `com.sukisu.ultra.ui.component.background`。
- **最小修复方向**：把规则改成真实嵌套类 FQN（`...DynamicWallpaperBackground$DynamicWallpaperBridge`），或干脆加一条通用规则 `-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }`，避免以后再因包名改名漏掉桥接。
- **是否已本地复核**：已只读核对源码（包名/类名/方法注解三处闭合）；**未验证** release R8 产物是否实际剥离（需 `assembleRelease` 后看 `mapping.txt`，见「未验证项」）。

### P2-2 JNI 字符串入参：UTF-16 长度校验与 UTF-8 缓冲区不一致、`GetStringUTFChars` 未判空、模板/域名字符串 `strcpy` 无长度校验

- **path:line**：`app/src/main/cpp/jni.cc:145-152`（getAppProfile）、`jni.cc:267-274`（setAppProfile）、`jni.cc:298`（template_name）、`jni.cc:315-317`（selinux_domain）
- **触发条件**：
  1. `getAppProfile` 的 `pkg` 为 `null`（Kotlin 签名 `key: String?`，`Natives.kt:90`）时，`env->GetStringLength(pkg)` 对 jstring 空指针调用即未定义行为；
  2. 传入多字节字符（UTF-8 字节数 > UTF-16 码元数）时，第 145 / 267 行用 `GetStringLength`（UTF-16 长度）做上限判断，通过后 `strcpy(key, cpkg)` 按 UTF-8 字节拷入 `p_key_t`（`ksu.h:35`，`char[KSU_MAX_PACKAGE_NAME]`），存在越界写；
  3. `GetStringUTFChars` 在 OOM 等情况下可返回 `nullptr`，代码未判空就 `strcpy`，空指针解引用崩溃；
  4. `template_name`（:298）与 `selinux_domain`（:316）的 `strcpy` 完全没有长度校验，上游结构体缓冲区长度取决于 `uapi/ksu.h`（不在本目录），超长输入即越界写。
- **直接后果**：异常/超长输入下原生崩溃（崩溃发生在管理器进程，可能连带 root 配置读写失败）；多字节输入在边界上存在缓冲区溢出风险。
- **最小证据**：
  ```cpp
  // jni.cc:150-152
  auto cpkg = env->GetStringUTFChars(pkg, nullptr);
  strcpy(key, cpkg);
  env->ReleaseStringUTFChars(pkg, cpkg);
  ```
  长度判断：`if (env->GetStringLength(pkg) > KSU_MAX_PACKAGE_NAME) return nullptr;`（:145）——只比 UTF-16 长度，未比 UTF-8 字节长度。
- **最小修复方向**：先判 `pkg == nullptr`；用 `GetStringUTFLength`（UTF-8 字节）做上限校验；`GetStringUTFChars` 返回值判空；`strcpy` 全部换成带长度的 `strlcpy`/`snprintf`，模板名与域名字段同样截断到结构体缓冲区大小，绝不截断后当作合法值（`dynamicManagerCall` 已在注释里论证过这个坑，见 jni.cc:413-415）。
- **是否已本地复核**：已只读核对源码与 `ksu.h` 类型定义；**未验证**真机/构建下的实际崩溃路径（uapi 结构体尺寸未在本卷目录内展开）。

### P2-3 Application 在用户未解锁态早退，解锁后初始化缺失且 `USER_UNLOCKED` 接收器未注册

- **path:line**：`app/src/main/java/com/sukisu/ultra/KernelSUApplication.kt:118-120`（早退）、`:141-164`（接收器注册）、`:123`（改名恢复）、`:125-133`（图标应用）、`:135-139`（预测返回）、`:166-167`（加载应用列表）、`:169-175`（webroot / TMPDIR）、`:177-192`（okhttp 客户端）
- **触发条件**：进程在设备锁定 / 工作资料未解锁期间被拉起（`directBootAware="true"`，Manifest:61），`isUserUnlocked()` 为 false。
- **直接后果**：`onCreate` 在第 119 行直接 return，下面所有初始化全部跳过：包名重命名恢复、桌面图标别名校正、预测返回开关、应用列表接收器与首次 `loadAppList()`、`webroot` 目录、`TMPDIR` 环境变量、`okhttpClient` 都没建。而 Android 在用户解锁后**不会重新跑 `Application.onCreate`**；负责兜底的 `USER_UNLOCKED` 广播接收器（:163）也在早退分支之后才注册，等于解锁后收不到任何补做信号。后续 `newImageLoader()`（:97）仅靠 `::okhttpClient.isInitialized` 跳过客户端装配，图片/主题链路会拿到不完整的加载器。
- **最小证据**：
  ```kotlin
  if (!isUserUnlocked()) {
      return            // :118-120
  }
  PackageRenameRecovery.recoverAsync(this)   // :123 早退后不执行
  ...
  ContextCompat.registerReceiver(this, appListReceiver, IntentFilter().apply {
      addAction(Intent.ACTION.USER_UNLOCKED) // :163 接收器未注册
  }, ContextCompat.RECEIVER_NOT_EXPORTED)
  ```
- **最小修复方向**：把「解锁后必须补做」的初始化拆成可重入的 `ensureUnlockedInit()`，在 `onCreate` 解锁态直接调；未解锁态先注册 `USER_UNLOCKED` / `LOCKED_BOOT_COMPLETED` 接收器，解锁回调里再补做；`okhttpClient`、`appScope` 这类懒装配路径要补空值兜底，避免半成品状态。
- **是否已本地复核**：已只读核对源码；**未验证**真机/模拟器上解锁后进程是否被系统重启从而重跑 `onCreate`（见「未验证项」）。

### P3-1 `Payload.processOperation` 的 REPLACE 分支单次 `write` 忽略短写返回值，`dataLength.toInt` 无溢出保护

- **path:line**：`app/src/main/java/com/sukisu/ultra/core/tasks/Payload.kt:288-298`（对照解压分支 :300-315 的循环写法）
- **触发条件**：OTA payload 里 `REPLACE` 操作写入输出镜像时，`FileChannel.write` 出现短写；或 manifest 中 `dataLength` 异常大导致 `toInt` 截断。
- **直接后果**：常规文件上 `write` 通常一次写满，但接口契约允许短写；REPLACE 分支不像解压分支那样循环补写，短写会留下空洞/错位，而后续哈希校验是对整个文件算的，错位内容会导致哈希不匹配报错（功能失败），极端情况下产出错误镜像。`ByteBuffer.allocate(operation.dataLength.toInt())` 对 uint64 长度无上限保护。
- **最小证据**：
  ```kotlin
  InstallOperation.Type.REPLACE -> {
      outChannel.write(dataBuffer, outOffset)   // :297 未检查返回字节数
  }
  ```
- **最小修复方向**：REPLACE 分支改循环写直到 `dataBuffer` 耗尽（与解压分支一致）；`dataLength` 先做 `> Int.MAX_VALUE` 拒绝。
- **是否已本地复核**：已只读核对源码；短写是否在常规文件上实际发生**未验证**。

### P3-2 `DataSourceChannel.readFully` 短读直接返回部分数据，未循环填满

- **path:line**：`app/src/main/java/com/sukisu/ultra/core/utils/DataSourceChannel.kt:96-105`
- **触发条件**：底层 HTTP Range / 文件通道一次读不满请求长度（网络分片、通道截断）。
- **直接后果**：`readFully` 在 `bytesRead > 0` 时就把 `ByteArray(bytesRead)` 返回，调用方（如 `Payload` 探测路径）拿到的是不完整块，解析/解压失败后可能误判为包损坏；短读与「读到 EOF」在返回值上无法区分。
- **最小证据**：
  ```kotlin
  val bytesRead = read(buffer, position)
  if (bytesRead <= 0) return null
  buffer.flip()
  val data = ByteArray(bytesRead)   // 未按 length 循环填满
  ```
- **最小修复方向**：循环读到 `length` 或 EOF，仍不足时返回 `null` 并记录实际长度，与 `readFully` 的语义对齐。
- **是否已本地复核**：已只读核对源码；实际短读触发概率**未验证**。

### P3-3 `ExtractImage` STORED 分支内存映射后单次 `read`，未校验拷入完整

- **path:line**：`app/src/main/java/com/sukisu/ultra/core/tasks/ExtractImage.kt:152-162`
- **触发条件**：工厂镜像包 / 内层 image-zip 里的 STORED 条目落到映射页时，底层切片一次没读满。
- **直接后果**：映射页剩余部分为零，写出的 boot.img 尾部损坏；条目大小为 0 时 `map(..., 0, 0)` 也会触发映射长度异常。
- **最小证据**：
  ```kotlin
  val mapped = fileChannel.map(FileChannel.MapMode.READ_WRITE, 0, entry.size)
  val sourceChannel = channel.slice(entry.dataOffset, entry.size)
  sourceChannel.read(mapped)   // :161 返回值未核对
  ```
- **最小修复方向**：循环 `read` 直到 `mapped.remaining() == 0`；先拒绝 `entry.size <= 0`。
- **是否已本地复核**：已只读核对源码；未做构建/真机验证。

### P3-4 应用级协程作用域未挂 `CoroutineExceptionHandler`，子协程异常被静默吞掉

- **path:line**：`app/src/main/java/com/sukisu/ultra/KernelSUApplication.kt:78`
- **触发条件**：`appScope` 内启动的任务抛未捕获异常。
- **直接后果**：`SupervisorJob` 本身不向上抛子异常，作用域又没有 `CoroutineExceptionHandler`，异常只留在默认 handler 里，调用方拿不到失败信号，可能出现「刷入后自动备份静默没跑」这类半成品状态；注释声称「失败栈落到同一个名字上」，实际没有落地点。
- **最小证据**：`val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)`——无 handler。
- **最小修复方向**：挂一个统一的 `CoroutineExceptionHandler`，至少 `Log.e` 记录作用域名 + 异常栈；关键任务自行 try/catch 后发布明确的失败状态。
- **是否已本地复核**：已只读核对源码。

### P3-5 原生构建关闭栈保护、链接关闭 RELRO，内存安全加固偏弱

- **path:line**：`app/build.gradle.kts:96-101`（`-fno-stack-protector`）、`app/build.gradle.kts:138`（`-Wl,-z,norelro`）
- **触发条件**：release 原生库（`libkernelsu.so`、`libadbroot.so`）按当前 flags 编译链接。
- **直接后果**：栈溢出金丝雀与 GOT 重定位保护均关闭，一旦原生层出现越界写（见 P2-2），利用门槛更低；属加固打磨项，非当前可达缺陷。
- **最小证据**：
  ```kotlin
  "-Wall", "-Qunused-arguments", "-fvisibility=hidden", ...,
  "-fno-stack-protector", ...
  // 链接：-Wl,--gc-sections ... -Wl,-z,norelro
  ```
- **最小修复方向**：评估去掉 `-fno-stack-protector`（至少开 `stack-protector-strong`）与 `-z,norelro`；如为体积/性能刻意关闭，建议在文件头注释写明取舍。
- **是否已本地复核**：已只读核对构建脚本；未做 ABI 产物对比。

### P3-6 `AppIconShortcutActivity` 导出但无 intent-filter，可收窄为不导出

- **path:line**：`app/src/main/AndroidManifest.xml:280-285`（对照实现 `ui/AppIconShortcutActivity.kt:17-42`）
- **触发条件**：任意三方应用用显式 ComponentName 拉起该 Activity。
- **直接后果**：实现里只做 launcher 入口解析并跳转 `MainActivity`，**没有提权动作**；风险面很小，但导出本身没有必要，属于最小暴露面加固项。
- **最小证据**：`android:exported="true"`，且该 Activity 节点下没有任何 `<intent-filter>`。
- **最小修复方向**：确认快捷方式不依赖外部显式拉起后，改为 `android:exported="false"`；若系统快捷方式要求导出，保留并在注释说明。
- **是否已本地复核**：已只读核对 Manifest 与实现。

---

## 改进建议（不计入缺陷）

1. **网络明文配置的残余风险**：`res/xml/network_security_config.xml:19` 全局 `cleartextTrafficPermitted="true"`，XML 注释已说明私网网段无法按域名单独放行、公网明文拦截放在运行时校验（`AiProviderEditDialog` / `AiSettings.isEndpointUrlAllowed` / `AiBackupCodec.sanitizeForRestore`，均属其他分卷）。建议后续新增外联面时复用同一套运行时校验，不要依赖该 XML 兜底。
2. **miuix 版本文档漂移**：`gradle/libs.versions.toml:23` 为 `miuix = "0.9.5-rc06"`，而 `AGENTS.md:11` 记载 `0.9.4`；建议同步文档，避免新代码按旧版本 API 直觉编写。
3. **备份规则防漂移**：`backup_rules.xml` 与 `data_extraction_rules.xml`（cloud-backup / device-transfer 三段）目前已人工对齐；建议加一个 CI 脚本比对两份文件排除的 prefs/文件清单，防止后续只改一份导致凭据随换机外流。
4. **`fetchTotalSize` 响应格式**：`DataSourceChannel.kt:216` 正则只接受 `bytes 0-0/<size>`；若个别镜像源返回 `bytes */<size>` 会判失败，可放宽正则并回退读 `Content-Length`。
5. **`Natives.Profile` 可变集合默认值**：`Natives.kt:216-217` `groups` / `capabilities` 默认 `mutableListOf()`，在 `@Immutable` data class 内建议改为只读空列表，避免上游反序列化后被就地修改。

## 测试覆盖缺口（单列，不算缺陷）

- **JNI 边界**：包名 / 模板名 / 域名字符串的超长、null、多字节场景无单测；`dynamicManagerCall` 的超长参数拒绝分支也无覆盖。
- **OTA / 镜像解析**：`Payload`（损坏 manifest、哈希不匹配、BZ/XZ 解压截断、未知操作类型）与 `ExtractImage`（压缩方法不符、内层 zip 找不到、空条目）的失败分支无测试。
- **通道读取**：`DataSourceChannel` 短读、非 206 响应、缺失/非法 `Content-Range`、切片越界无测试。
- **Application 生命周期**：锁定态早退、解锁后补做初始化、接收器注册与注销路径无测试；`appScope` 异常处理无测试。
- **基线 profile 采集器**：`BaselineProfileGenerator.kt` 为真机 macro 测试，无本地 JVM 单测；其文本导航依赖当前文案，文案改名会静默点空（代码内已有 `assertFullUiOrFail` 降级态兜底）。

## 未验证项

1. **Release R8 实际剥离情况**：P2-1 是否真的导致壁纸桥接方法被删/改名，需 `:app:assembleRelease` 后检查 `mapping.txt` 与 WebView 回调行为；本卷未编译。
2. **解锁后进程重启行为**：P2-3 中「用户解锁后系统是否重启进程使 `onCreate` 重跑」依赖 ROM 行为，需真机/模拟器在锁定态拉起后解锁观察接收器与 `okhttpClient` 状态。
3. **FileChannel 短写**：P3-1 / P3-3 所依赖的短写在常规文件上是否真实发生，未做运行期验证；按文件通道惯例常规文件通常一次写满。
4. **uapi 结构体尺寸**：`uapi/ksu.h` 不在本卷目录（由 NDK include 路径引入），P2-2 中各字段缓冲区精确长度未在本卷展开核对。
