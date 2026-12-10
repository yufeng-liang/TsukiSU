# 交接：rikkahub 参考源码路径的记忆与文档修正（2026-12-04）

> 本文是**给新会话的施工单**。读到这里的人不需要再回溯上一个会话的聊天记录，按第 5 节的清单逐条做即可。

## 0. 新会话开场提示词（直接复制粘贴）

```
读 H:\sukisu\SukiSU-Ultra\manager\docs\reports\2026-12-04-rikkahub-ref-path-memory-handoff.md，
按第 5 节的施工顺序逐条执行。注意：
1. 这是文档修正任务，不改任何 .kt 代码，不跑 gradle。
2. 工作区本来就有 178 条未提交改动（上一轮加号弹层留下的），别清理、别 stash、别顺手提交。
3. 改完不要 commit，交给我确认。
```

> 也可以只说「按 `docs/reports/2026-12-04-rikkahub-ref-path-memory-handoff.md` 做」，新会话的 agent 读到本文就知道全部背景。

---

## 1. 起因

上一个会话在做 SukiSU-Ultra manager 的 AI 助手「发送后滚动」bug 审查时，用户追问了一句：**为什么我让它参考 rikkahub，它找不到 rikkahub 在哪？是不是记忆召回坏了？**

排查结论：**记忆库没坏，是这条路径从来没被写进记忆；唯一留下文字记录的文档还写的是旧路径。** 本文把这个结论固化成待办。

## 2. 事实基线（2026-12-04 实测）

### 2.1 记忆库是健康的

`mnemon_status` 输出：v0.2.15，2 个记忆空间均 `active`，1801 条 insight、58575 条边、oplog 2754 条、db 51.7MB。没有索引损坏或写入失败的迹象。

### 2.2 但路径从来没进过记忆

- Host 侧 `mnemon_recall` 对 `rikkahub`、`ref/rikkahub`、`manager/ref` 等 8 组查询，**smart / keyword / basic 三种模式全部 0 命中**。
- 换 CLI `mnemon search` 词面兜底，能召回几条 RikkaHub 相关条目（`02101420` 加号弹层缩略图方案、`044797a4` MCP 界面调研、酷安 PHONE-RIKKAHUB.md 指南），但**没有一条带本地路径**。
- `mnemon_document_search` 只命中一份「AI 助手生成体验对齐 rikkahub（第 11 项）」，正文里也没有路径。

所以不是「被覆盖 / 被裁剪掉了」，而是从来就没人写过。

### 2.3 唯一的文字记录是过期路径

`manager/docs/superpowers/specs/2026-12-02-chat-plus-sheet-design.md:6` 写着：

```
- 参考实现：本地 clone `H:\sukisu\downloads\rikkahub` 的 `加号 → FilesPicker ModalBottomSheet → AttachmentGrid → MCP 子页` 结构。
```

但 `H:\sukisu\downloads\rikkahub` **已经不存在**（`downloads` 目录现在只剩一个 `ChunqiuNativeCheck-4.6.4(77).apk`）。实际位置是：

```
H:\sukisu\SukiSU-Ultra\manager\ref\rikkahub
```

`manager/ref/` 下现有三个参考仓库：`bettertext`、`hugeicons`、`rikkahub`。rikkahub 为 master 分支，2026-12-04 HEAD `496c631`（2026-12-03 11:52 +0800，`fix(google): 修复模型列表缺少 supportedGenerationMethods 时崩溃`），remote `https://github.com/rikkahub/rikkahub.git`。

### 2.4 为什么三处都查不到

| 渠道 | 结果 | 原因 |
| --- | --- | --- |
| 记忆库 | 0 命中 | 从未写入 |
| git 历史 | 0 命中 | `manager/.gitignore:15` 有 `ref/`，整个目录不进版本库 |
| 仓库文档 | 命中 1 条 | 唯一那条是旧路径 `downloads/rikkahub` |

`manager/.gitignore:13-15` 原文：

```
# AI 助手参考项目 RikkaHub 的本地 clone（上游独立仓库，只作本地参考，不入库）
ref/
```

注意 `.gitignore` 的注释只提了 RikkaHub，实际 `ref/` 下还有 bettertext 和 hugeicons 两个同样用途的参考仓库——注释口径偏窄。

### 2.5 全仓库扫描：只有这一处旧路径

对 `H:/sukisu/SukiSU-Ultra` 全量 grep `downloads[/\\]rikkahub`，**只有 `2026-12-02-chat-plus-sheet-design.md:6` 这一处**。同文件 L20 / L22 / L71 / L85 / L169 提到的 rikkahub 都是「参照某结构/某图标」的语义引用，不含路径，不需要改。

`H:/sukisu/docs/reports/research/_rikka.md` 里的 rikka 命中全是上游 README 快照（官网、QQ 群、Star History 图），与本地路径无关，不用动。

## 3. 已完成的修复（不要再做一遍）

已用 CLI 写入一条记忆，id `d9ab0b9f-8ad1-4c94-b524-598bb6b06620`，category `context`，importance 4：

```
SukiSU-Ultra 第三方参考源码统一 clone 到 manager/ref/<仓库名>（现有 bettertext / hugeicons / rikkahub），
manager/.gitignore:15 已忽略 ref/，不进版本库。
Why：rikkahub 原先在 H:/sukisu/downloads/rikkahub，后来搬进 manager/ref/rikkahub，但没留任何记录；
manager/docs/superpowers/specs/2026-12-02-chat-plus-sheet-design.md:6 至今仍写旧路径（该目录已不存在），会主动误导后续检索。
Where：rikkahub 现址 H:/sukisu/SukiSU-Ultra/manager/ref/rikkahub（master，2026-12-04 HEAD 496c631）。git 里查不到，因为 ref/ 被 ignore。
Learned：找参考实现先扫 manager/ref/，不要信 docs 里的旧路径，也不要只靠记忆召回。
```

写入后复测：`mnemon_recall("rikkahub 参考源码 本地路径 manager/ref")` 已能正常召回该条（smart 模式第一条）。**记忆侧的缺口已补上，剩下的是文档侧和工具侧的活。**

## 4. 待修问题清单

### P1 — spec 文档里的旧路径（必须改）

- 文件：`manager/docs/superpowers/specs/2026-12-02-chat-plus-sheet-design.md`
- 位置：第 6 行
- 现状：`本地 clone \`H:\sukisu\downloads\rikkahub\``
- 改为：`本地 clone \`manager/ref/rikkahub\``（仓库相对路径更稳，避免换机器失效）
- 注意：这是**文档修正**，不是代码改动；改完不需要跑 gradle。

### P2 — `.gitignore` 注释口径（建议改）

- 文件：`manager/.gitignore` 第 13-14 行
- 现状注释只提 RikkaHub，但 `ref/` 下还有 bettertext、hugeicons
- 建议改成中性口径，例如：`# 第三方参考项目本地 clone（上游独立仓库，只作本地参考，不入库）：rikkahub / bettertext / hugeicons`
- 这样下一个 agent 扫到 `.gitignore` 时能一次知道 ref/ 下有哪几个仓库。

### P3 — `manager/AGENTS.md` 缺 ref/ 入口说明（建议加）

- 文件：`manager/AGENTS.md`，建议加在第 0 节表格之后或第 6 节收尾之前，单独一小节
- 现状：全文 grep `ref/` **零命中**，AGENTS.md 是「Agent 进入 manager 的第一入口」，却没告诉 agent 参考实现在哪
- 建议内容（供参考，可自行润色）：

```markdown
## 参考实现（本地 clone，不入库）

- 第三方参考源码统一放在 `manager/ref/<仓库名>/`，被 `.gitignore` 忽略，不进版本库。
- 现有：`rikkahub`（AI 助手 UI/交互主要参照）、`bettertext`、`hugeicons`。
- 找参考实现先 `ls manager/ref/`，**不要信 docs 里的历史路径**（早期写的是 `downloads/rikkahub`，已失效）。
```

### P4 — Host 侧 `mnemon_recall` 对短专有名词召回弱（需先复现再定性）

这是本次排查暴露的**工具侧疑点**，不是文档问题：

- 同一个查询意图，CLI `mnemon search` 能召回多条 RikkaHub 相关条目，Host 侧 `mnemon_recall` 8 组查询全 0。
- 但注意：**当时记忆库里确实没有带路径的条目**，所以 0 命中有一部分是「本来就没有」，不能直接判定成召回缺陷。
- 补写记忆后复测（`rikkahub 参考源码 本地路径 manager/ref`）**已能召回**，说明召回链路本身通。

因此 P4 的正确做法是**做一次对照实验再定性**，不要直接当 bug 修：

1. 构造 N 个已知存在于库里的短专有名词查询（如 `miuix`、`ksu`、`coolapk`、`rikkahub`），分别用 Host `mnemon_recall`（smart / keyword / basic）和 CLI `mnemon search` 跑。
2. 记录两边 top-5 命中集合与 score。
3. 只有当「库里确实有强相关条目、CLI 能召回、Host 召不回」成立时，才认定是 Host 侧召回缺陷。
4. 若确认，问题应报到 billion-context / Mnemon 侧，**不要在 SukiSU 仓库里改代码绕过**。

### P5 — `mnemon_remember` 在本运行环境委派失败（环境问题，非代码问题）

本次调用 `mnemon_remember` 返回：

```json
{"delegated":true,"action":"failed","summary":"写入未完成：…本次运行环境只放行了结果回传接口，缺少列举记忆空间与写入记忆的工具（mnemon_memory_bodies / mnemon_remember 等），其他工具调用一律被拒绝…"}
```

**记忆库未发生任何改动**。绕行方案是改用 CLI：

```bash
mnemon remember "正文…" --cat context --imp 4 \
  --tags sukisu,ref-dir,rikkahub,convention,path \
  --entities SukiSU-Ultra,rikkahub,manager/ref \
  --source agent
```

（本次就是这么落库的。）如果新会话里 `mnemon_remember` 仍然报同样的错，**直接走 CLI**，不要再重试 Host 工具浪费时间。

## 5. 施工顺序与验收

| 序 | 事项 | 文件 | 验收 |
| --- | --- | --- | --- |
| 1 | 改旧路径 | `docs/superpowers/specs/2026-12-02-chat-plus-sheet-design.md:6` | 全仓库 grep `downloads[/\\]rikkahub` 返回 0 条 |
| 2 | 改 .gitignore 注释 | `manager/.gitignore:13-14` | 注释覆盖 ref/ 下三个仓库 |
| 3 | AGENTS.md 加参考实现小节 | `manager/AGENTS.md` | 新 agent 只读 AGENTS.md 就能找到 `manager/ref/rikkahub` |
| 4 | P4 对照实验 | 无文件改动 | 产出结论：是 / 不是 Host 召回缺陷 |

**不需要做的事**：

- 不需要改任何 `.kt` 代码（本任务全程只涉及文档、`.gitignore`、记忆库）。
- 不需要跑 `./gradlew`。
- 不需要重新 `git pull` rikkahub（已是 master `496c631`，上一个会话已确认 `Already up to date.`）。

**收尾检查**：

- [ ] **别被 `git status` 吓到**：这个工作区本来就有大量未提交改动（2026-12-04 实测 178 条），主要是上一轮「加号弹层 / 附件」功能留下的，与本次任务无关。**不要清理、不要 stash、不要顺手提交它们。**
- [ ] 本次任务只应该新增/修改这三个文件，不碰别的
- [ ] 不擅自 commit（按 `manager/AGENTS.md` 第 6 节：提交信息格式 `<type>: <描述>`，由维护者决定是否入库）
- [ ] 注意 `AGENTS.md` 第 108 行明确写了「本文件是给 Agent 用的辅助文档，是否入库由维护者决定，别顺手 commit」——改完 AGENTS.md 后**不要自己 commit**
- [ ] 顺带事实：`manager/docs/superpowers/` 与 `manager/docs/AI_MODULE_FLASH_PLAN.md` 目前整个是 untracked（`??` 状态），那份 spec 文档压根没进过版本库——改它不会有 diff 噪音，但也别以为 git 里有历史可查
- [ ] `AGENTS.md` 与 `CLAUDE.md` 被仓库根 `.gitignore:2-3` 忽略（`git check-ignore -v` 已复核），改它们不会产生 git 改动

## 6. 附：本次排查用到的命令

```bash
# 确认 rikkahub 版本（上一个会话已执行，结果如下）
cd /h/sukisu/SukiSU-Ultra/manager/ref/rikkahub && git pull --ff-only
# → Already up to date.  branch master  HEAD 496c631

# 确认旧路径已不存在
ls -1 /h/sukisu/downloads/
# → ChunqiuNativeCheck-4.6.4(77).apk（没有 rikkahub）

# 确认 ref/ 下三个仓库
ls -1 /h/sukisu/SukiSU-Ultra/manager/ref/
# → bettertext  hugeicons  rikkahub

# 全仓库扫旧路径（应只剩 spec:6 一条）
grep -rn 'downloads[/\\]rikkahub' /h/sukisu/SukiSU-Ultra
```

## 7. 相关记忆条目（排查时可 `mnemon show <id>` 展开）

| id | 内容 |
| --- | --- |
| `d9ab0b9f-8ad1-4c94-b524-598bb6b06620` | **本次新增**：manager/ref/ 参考源码约定 + 旧路径陷阱 |
| `02101420-d044-47b9-bef8-4700367fd037` | 加号弹层缩略图删除按钮对齐 RikkaHub 方案 |
| `044797a4-2279-41cf-80c0-1146c7c32a5f` | RikkaHub MCP 服务器添加/编辑界面调研 |
| `02420d52-b128-4149-bef9-1cab62f47744` | miuix 手册本地快照位置（同属「参考文档放哪」类问题） |

注意：`mnemon show` 的 id **必须传完整 id**，传前缀会报 `sql: no rows in result set`。
