# 上游吸收记录点

更新时间：2026-12-31

这份文档用来记录本 fork 已经从哪些上游提交吸收过内容，以及下一次继续吸收时的起点。它不是整包合并记录：本 fork 保留 `com.sukisu.ultra` 包名、自有管理器功能和界面实现，上游改动按需移植并做适配。

上游分两条线：

- **直接上游 SukiSU**：`shirkneko/SukiSU` 与 `SukiSU-Nova/SukiSU-Nova`，包含已经适配过的 kernel、ksud 和 manager 功能。
- **上上游 KernelSU**：`tiann/KernelSU`，主要是 kernel 与 ksud 核心改动；SukiSU 通常会先带入这些修复，因此直接从 KernelSU 吸收前要先确认 SukiSU 是否已有对应适配版本。

可执行工作流见 [`.agents/skills/upstream-absorption/SKILL.md`](../.agents/skills/upstream-absorption/SKILL.md)。

## 当前上游记录点

| 上游 | 远端 / 分支 | 最近核对提交 | 提交日期 | 说明 |
| --- | --- | --- | --- | --- |
| SukiSU | `upstream/main` (`shirkneko/SukiSU`) | `4af427006` | 2026-12-13 | `ksud, manager, ci: build android17-6.18 LKM per KMI generation (#4079)` |
| SukiSU Nova | `upstream-nova/main` (`SukiSU-Nova/SukiSU-Nova`) | `4d2be9208` | 2026-12-19 | 当前是浅克隆快照，单条提交，后续需要补全历史后再 diff |
| KernelSU（上上游） | `kernelsu/main` (`tiann/KernelSU`) | `388134249` | 2026-12-31 | `fix(kernel): Fix SELinux policy reads after rule updates (#4148)`；首次登记，覆盖截至该提交的核对范围 |

下次继续时先执行：

```powershell
git fetch upstream
git fetch upstream-nova
git log --oneline 4af427006..upstream/main
```

需要直接从 KernelSU 吸收时（`kernelsu` 远端已配置）：

```powershell
git fetch kernelsu
git log --oneline 388134249..kernelsu/main
```

`upstream/main` 里 `4af427006` 之后若有新提交，就从这里开始筛选；同时确认 `upstream-nova/main` 是否已经拉取了完整历史。

## 2026-12-31 本轮已吸收 / 已核对

| 上游提交 | 内容 | 本地落地提交 |
| --- | --- | --- |
| `388134249` | 修复 SELinux 规则更新后策略序列化长度计算不准，导致 `/sys/fs/selinux/policy` 可能打不开（#4148） | `5b4f5919a` |

首次登记 KernelSU 记录点：`kernelsu/main` 核对到 `388134249`。2026-12-15 至 12-30 的 KernelSU 提交已由本地既有提交覆盖（`a3958a6a5`、`3a9ade2f2`、`28e7f5edc` 合并在 `fb73f27cb`；`8c3ea7f80`→`e9df736b6`；`7f89b9fcc`→`e2e502243`；`7e19efce4`→`e280803b7`；`11cfc2326`、`bdba5bb5d`、`0c92351d6`→`70a824007`；`a142d8961`、`aa2bf79f1`→`319a5a6d4`；`dc48a9d7b`→`c7a0cb56f`；Miuix `747fc27a7`、`069328106`→`e2f243eda`、`f31e0d06b`；其余 `6f02d3014`、`861089b5a` 亦已在本地）。本轮仅剩 `388134249` 未吸收，现已按上游原改动移植，保留本 fork 的 sepolicy 备份与类型元数据逻辑。

## 2026-12-30 本轮已吸收 / 已核对

| 上游提交 | 内容 | 本地落地提交 |
| --- | --- | --- |
| `b53dcf17e` | 开机时连按音量上键 3 次触发 fastbootd 救援（内核 + ksud 后端） | `ee59d8284`；说明页、入口、环境检测与帮助集成在 `6f290924a`（本 fork 补充） |
| `4517d0ab0` | 用 Kotlin 原生 SVG 渲染器替换 AndroidSVG | `0f35ed9d4` |
| `d059e1ac1` | README 徽章内嵌 SVG logo 渲染 | 已包含在 `0f35ed9d4` 的 SVG 渲染器实现与测试中 |

同一批提交里还有本 fork 自行开发和审查修正的内容，不属于上游直接移植：模块仓库图标、Material 配色与卡片底色统一、AI 助手 Material 样式、下拉菜单锚定、WebUI 注入时序、帮助文案清理等。

## 更早的吸收记录

- 2026-11-30：见 [`reports/2026-11-30-upstream-sync-kmod.md`](reports/2026-11-30-upstream-sync-kmod.md)，包含当轮已同步提交、未同步原因和验证结果。
- 2026-12-14：
  - `479e41d86` 吸收 UID 策略快照与变更通知，KPM 与 `dynamic_manager` 改用 manager appid 访问器。
  - `a40a5e8b8` 搬入第四轮上游 8 项（AnyKernel3 刷写、调色板性能、WebUI 包查询等）。
- 2026-12-22：
  - `d37cf0ce4` 吸收 4 条上游修复（外部文件弹窗、意图 MIME、CI 镜像、软重启计数）。
  - `8420dc3e5` 吸收 `86be1f15c`，将 KSU 标记与 `TIF_SYSCALL_TRACEPOINT` 分离。
- 模块文档与界面适配的零散吸收：`f934ae7d6`（上游 `f3526f164`）、`c6b08f54a`（上游 `e85c7863c`）、`2f68ad494`（上游 `cbe5ad486`）、`712232b10`（上游 `b38dab521`）、`38d768ac2`（上游 `f7ddde0f9`）。

## 已知不直接合入的内容

- 上游把管理器包名改为 `com.sukisu.nova` 及整包重命名类提交：本 fork 继续使用 `com.sukisu.ultra`，只挑选功能改动适配。
- 上游 CI / Codeberg / CNB / Docker 构建等提交：与本 fork 打包、发布流程不一致，除非明确需要否则跳过。
- 上游移除本 fork 自研功能的提交（例如主题商店多源选择简化）：保留本 fork 功能，不做回退。
- Miuix HyperOS 4 玻璃顶栏/底栏整批改造：本 fork 已有自己的 Miuix 实现，按具体问题单独评估，不整批覆盖。

## 下次吸收时的做法

1. 先判断这次吸收的是直接上游 SukiSU，还是上上游 KernelSU；更新对应远端，记录新的 `upstream/main`、`upstream-nova/main` 或 `kernelsu/main` 提交号。
2. 用 `git log <上次记录点>..<新上游>` 列出候选提交，按“功能移植 / 本地已有等价实现 / 不适用”三类登记。
3. 从 KernelSU 吸收时，先检查 SukiSU 是否已带入同一修复或后续兼容补丁；已带入的就记“经 SukiSU 吸收”，不重复移植。
4. 移植时保持双主题和本 fork 现有功能，不覆盖自研页面与包名。
5. 完成后把新增的本地提交号、上游提交号、来源、验证结果补进本文档，并更新“当前上游记录点”。
