# 上游吸收记录点

更新时间：2026-12-30

这份文档用来记录本 fork 已经从哪些上游提交吸收过内容，以及下一次继续吸收时的起点。它不是整包合并记录：本 fork 保留 `com.sukisu.ultra` 包名、自有管理器功能和界面实现，上游改动按需移植并做适配。

## 当前上游记录点

| 上游 | 远端 / 分支 | 最近核对提交 | 提交日期 | 说明 |
| --- | --- | --- | --- | --- |
| SukiSU | `upstream/main` (`shirkneko/SukiSU`) | `4af427006` | 2026-12-13 | `ksud, manager, ci: build android17-6.18 LKM per KMI generation (#4079)` |
| SukiSU Nova | `upstream-nova/main` (`SukiSU-Nova/SukiSU-Nova`) | `4d2be9208` | 2026-12-19 | 当前是浅克隆快照，单条提交，后续需要补全历史后再 diff |

下次继续时先执行：

```bash
git fetch upstream upstream-nova
git log --oneline 4af427006..upstream/main
```

`upstream/main` 里 `4af427006` 之后若有新提交，就从这里开始筛选；同时确认 `upstream-nova/main` 是否已经拉取了完整历史。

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

1. 更新上面两个上游远端，记录新的 `upstream/main` / `upstream-nova/main` 提交号。
2. 用 `git log <上次记录点>..<新上游>` 列出候选提交，按“功能移植 / 本地已有等价实现 / 不适用”三类登记。
3. 移植时保持双主题和本 fork 现有功能，不覆盖自研页面与包名。
4. 完成后把新增的本地提交号、上游提交号、验证结果补进本文档，并更新“当前上游记录点”。
