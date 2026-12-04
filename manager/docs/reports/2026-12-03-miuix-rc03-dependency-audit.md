# Miuix rc03 图标体系迁移与旧依赖移除审查

日期：2026-12-03

## 结论

旧 `miuix-icons-android:0.9.5-rc02` 已从版本目录、模块依赖与运行 classpath 中彻底移除；源码不再调用旧 `MiuixIcons.X / ImageVector` 图标体系，统一改为 `MiuixIcons.Symbol.X + rememberSymbolPainter(...)`。新 symbol artifact 仍提供 `MiuixIcons` 入口对象，因此 `import top.yukonga.miuix.kmp.icon.MiuixIcons` 保留在 54 个使用 Symbol 的文件里，但这不代表恢复旧 artifact。

## 依赖变更

- `SukiSU-Ultra/manager/gradle/libs.versions.toml`：删除 `miuix-icons = "0.9.5-rc02"` 与对应 library；保留 `miuix = "0.9.5-rc03"`、`miuix-icons-symbol = "0.9.5-rc03"`；`miuix-ui/nav/preference/blur/glass` 全部 `version.ref = "miuix"`，`miuix-icons-symbol` 指向 `top.yukonga.miuix.kmp:miuix-icons-symbol-android`。
- `SukiSU-Ultra/manager/app/build.gradle.kts`、`SukiSU-Ultra/manager/ai/build.gradle.kts`：删除 `implementation(libs.miuix.icons)`，保留 `implementation(libs.miuix.icons.symbol)`。
- 运行依赖报告：`SukiSU-Ultra/manager/test-artifacts/logs/final-dependency-report.log` 中 `miuix-icons-android` 0 命中；`miuix-icons-symbol-android:0.9.5-rc03` 多次命中（app/ai 的 runtime classpath）。

## 源码迁移与残留检查

- 删除 117 条 `import top.yukonga.miuix.kmp.icon.extended.<Name>`。
- 删除 58 条旧 `import top.yukonga.miuix.kmp.icon.MiuixIcons` 后，因 `MiuixIcons.Symbol.X` 仍需要入口对象，重新在 54 个含 `import top.yukonga.miuix.kmp.icon.symbol.*` 的文件中补回 `import top.yukonga.miuix.kmp.icon.MiuixIcons`。
- 旧调用 `MiuixIcons.(?!Symbol)` 0 命中；旧 `icon.extended.*` import 0 命中。
- 渲染统一为 `Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.X), ...)`。

## 验证记录

均在 `SukiSU-Ultra/manager` 下使用低内存 Gradle profile：`--no-daemon --no-parallel --max-workers=1 -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Dfile.encoding=UTF-8'`。

- `:ai:test` → `test-artifacts/logs/final-ai-test-2.log`，`EXIT=0`。
- `:app:compileDebugKotlin` → `test-artifacts/logs/final-app-compile.log`，`EXIT=0`。
- `:app:assembleDebug` → `test-artifacts/logs/final-app-assemble.log`，`EXIT=0`。
- `:app:testDebugUnitTest` → `test-artifacts/logs/final-app-test.log`，`EXIT=0`。
- 依赖报告生成 → `test-artifacts/logs/final-dependency-report.log`，`EXIT=0`。

## 风险与后续

- 本次验证覆盖编译、单测、打包与依赖图，未做真机双主题 UI 回归。按 `manager/AGENTS.md`，后续应在真机分别切到 miuix 与 Material，重点看图标是否显示、顶栏/底栏高光是否正常，并按 `test-artifacts/screenshots/YYYY-MM-DD/场景/` 留图。
- `MiuixIcons` 这个 import 名称看起来像旧体系，但实际由新 symbol artifact 提供；后续不要因为它出现就恢复 `miuix-icons-android`。
- 工作树含本次功能改动、迁移改动与本报告，未创建提交。
