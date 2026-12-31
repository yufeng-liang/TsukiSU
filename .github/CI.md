# GitHub Actions CI

仓库的自动构建跑在 GitHub 托管 runner 上，入口都在 `.github/workflows/`。
（`.github/scripts/ci/`、`.github/image/` 与 `scripts/host/` 下是早期自托管 Forgejo CI
留下的脚本/镜像定义，除 `manager-guards.sh` 外当前工作流不再引用。）

## 工作流一览

| 工作流 | 触发 | 作用 |
| --- | --- | --- |
| `build-manager.yml` | push `main`/`dev`、PR、手动、`release.yml` 调用 | 主流水线：`classify` 计算版本号并判断是否全量重编；全量时编译 9 个 KMI 的 LKM、ksuinit、ksud（arm64 + armv7）；仅改管理器时复用最近一次匹配的 ksud；随后编译管理器 APK 并发布 `manager-ci` 滚动预发布 |
| `build-lkm.yml` | 被 `build-manager.yml` 调用 | 各 KMI 的 `kernelsu.ko` |
| `ddk-lkm.yml` | 被 `build-lkm.yml` 调用 | DDK 方式编译单个 KMI |
| `ksud.yml` | 被 `build-manager.yml` 调用 | 单个目标的 ksud 编译，并把 LKM / ksuinit 打进 `bin/<arch>` |
| `ksuinit.yml` | 被 `build-manager.yml` 调用 | 各架构的 ksuinit |
| `release.yml` | 推送 `v*` tag、手动 | 全量构建正式版并发布 GitHub Release |
| `manager-guards.yml` | push / PR（管理器源码或资源改动） | 字符串键、双主题隔离等静态护栏 |
| `clang-format.yml` | push / PR（内核 C/H 改动） | 只做 `make check-format` 检查，不改写文件 |
| `clippy.yml` | push / PR（`userspace/**` 改动） | Rust clippy（arm64 + x86_64） |
| `rustfmt.yml` | push / PR（`userspace/**` 改动） | `cargo fmt --all --check` |
| `shellcheck.yml` | push / PR（`*.sh` 改动） | ShellCheck |

## 几个约定

- **版本号 / LKM 指纹**：由 `build-manager.yml` 的 `classify` 统一计算
  （`40000 + git rev-list --count HEAD - 2815` 与 `HEAD:kernel` 的短 tree hash），
  再传给 LKM、ksud 和 Gradle，保证内核、ksud、管理器三处一致。
- **ksud 快通道**：仅改动 `manager/**` 等不影响内核/用户态产物的路径时，
  `classify` 输出 `full=false`，`reuse-ksud` 会按目录树指纹从最近成功的运行里
  复用 ksud 产物；改到 `kernel/`、`userspace/`、`Cargo.*` 或构建这些产物的
  脚本/工作流时才全量重编。改这两处判断条件时必须同步修改 `chain_hash` 的路径列表。
- **并发**：`build-manager.yml` 同一 ref 串行排队（不取消进行中的运行，避免打断
  `publish-manager-ci` 删建 release 的窗口）；几个 lint 工作流对同一 ref 自动取消旧 run。
- **内置 Zygisk 已移除**：管理器不再提供内置 Zygisk 开关，ksud 只保留对 Zygisk
  提供者模块（Zygisk Next、ReZygisk 等）的检测与 `ksud zygisk info` 状态上报。

旧的 Forgejo 自托管 CI 说明已删除；如需查历史，可翻 git 记录。
