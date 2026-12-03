---
name: delete-comment
description: 本仓注释清扫——逐块裁决（赘述/过时→删；借口→删+记欠账；决策记录→迁 ADR；契约与 why→留），去 @author/@date，重生成棘轮基线并验证 comment-gate。用于「清理注释 / 注释清扫 / delete comments / comment sweep」类请求。
---

# /delete-comment 注释清扫流程

依据：awesome-rules `steering/gtsp/08-comments-deprecated.md`。首轮清扫的口径与决策见 `docs/adr/0001-comment-decisions-all.md`，本流程不重述。

| 用途 | 路径 |
|---|---|
| 扫描/删除/基线/门禁 | `.lefthook/comment-gate.py`（`scan` `apply` `baseline` `check` `sync`） |
| 棘轮基线 | `.lefthook/comment-baseline.json` |
| 决策归宿 | `docs/adr/0001-comment-decisions-all.md`（追加 `### N.` 小节） |
| 欠账草稿 | `docs/comment-sweep-issues.md`（**转工单前须人工确认**，勿直接外发） |
| 去 `@author`/`@date` | 见步骤 2 |

## 流程

1. **扫描**：`python3 .lefthook/comment-gate.py scan --repo . --out /tmp/comment-scan.jsonl`。
   增量清扫时先跑 `check` 看基线，不必全量重判已裁决过的块。

2. **去 `@author`/`@date`**（规范 08 §1：不再强制，由 git 历史承载）：
   只删 `/** */` 块内整行 ` * @author x` / ` * @date x`；删后块内无正文的整块不动。
   删后必须做代码 token 等价校验（剥掉注释后与原文逐字符一致），不一致即回滚。
   `wop-java-sdk` 首轮用的是规范目录 `tools/strip_tags.py`（不在本仓），手工 Edit 少量文件亦可。

3. **逐块裁决**，每块必须对照下方代码读完再判：

   | 类别 | 判据 | 处置 |
   |---|---|---|
   | 赘述 | 删掉后读者失去的信息为零（命名直译、断言重述、分节横幅） | 删 |
   | 过时 | 与当前实现/测试矛盾，或引用已不存在的东西 | why 仍成立的改措辞；否则删 |
   | 借口 | 为 hacky 实现开脱（兜底/临时/绕过/先这样） | 删，并在 `docs/comment-sweep-issues.md` 追加欠账（根因/位置/修复方向） |
   | 决策记录 | 非显而易见的 why，且理由超过一句话 | 理由迁 ADR，源码最多留 1 行 |
   | 留 | 契约 Javadoc、码值映射、单位、null/边界语义、外部契约锚点、测试断言的外部依据（FR/AC 编号、联调事实） | 原样保留 |

   - 拿不准 → 留。宁多勿删。
   - 自动分桶（关键词启发式）只能用来排序，不能作为删除依据：首轮它标的 4 块「借口/兜底」全部是误判。
   - 含 `spec:<ID>` token 的注释原样保留（spec-check 门禁依赖）。
   - 逐块裁决结果落盘（块 id、类别、理由），不要只留在会话里。

4. **执行删除**：写 decisions 文件（`[{"action":"delete","id":"<块id>"}]`）后
   `python3 .lefthook/comment-gate.py apply --repo . --decisions <file>`。
   行尾注释删除后确认该行仍有代码。

5. **基线重生成**：`python3 .lefthook/comment-gate.py baseline --repo . --out .lefthook/comment-baseline.json`。
   基线只应下降；要上升必须在 ADR 追加理由。

6. **验证**：
   `python3 .lefthook/comment-gate.py check --repo . --baseline .lefthook/comment-baseline.json $(git ls-files '*.java')` 通过，
   并跑一次全量测试（JDK17：`JAVA_HOME=/Library/Java/JavaVirtualMachines/openjdk-17.jdk/Contents/Home mvnd -q -o test`）。

7. **收尾**：commit 即 push；MR 一律草稿，创建不等于合并授权。
   pre-push 门禁红时停下上报，不得 `--no-verify`。

## 门禁已知边界

- 只统计 Java（`comment-gate.py` 只认 `*.java`）。
- 基线是全树重算的单文件，多人并行清扫合并后由 post-merge `comment-sync` 重算。
