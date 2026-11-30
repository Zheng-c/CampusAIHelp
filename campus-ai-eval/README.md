# campus-ai-eval — 毕设 RAG 校园客服 · 评测集与消融对照

> 对应后端工程：`D:\develop\bishe\代码\CampusAIHelp`（Spring Boot 3.2.5 多模块，**评测代码全部位于其 src/test 下，不修改任何后端主代码**）。
> 结论与论文实验章节草稿见同目录 [实验报告.md](实验报告.md)。

## 目录结构

```
campus-ai-eval/
├── dataset/
│   ├── kb-dump.json        # 知识库只读快照（13 条知识、分类、相似问），由 KbDump 生成
│   └── eval-set.json       # 80 条人工标注评测集（40 hit / 22 unhit / 10 multi / 8 combo）
├── results/                # 每次运行产物：retrieval-*.json/csv、threshold-sweep-*、multi-query-ablation-*、ablation-*.json/csv
├── tools/
│   ├── KbDump.java         # 把知识库导成 JSON 快照（JDK 17 单文件运行，仅 SELECT）
│   └── RestoreHitCount.java# 按快照还原 sys_knowledge_base.hit_count（跑评测前后各执行一次）
└── 实验报告.md              # 全部数字、结论、修复建议、论文草稿、面试话术
```

评测集 schema（`eval-set.json`）：

- `type`: `hit` 知识库可答 / `unhit` 知识库无覆盖（gold 为空、期望拒答）/ `multi` 多轮（带 history）/ `combo` 多轮+知识库
- `gold`: 应命中的知识条目 id 列表；`keyPoints`: `|` 分隔的同义要点，命中数 ≥ `minPoints` 判答准
- 判分口径：规则为主（数字型事实抽取 + 要点同义命中 + 拒答正则），LLM 复核为辅，详见 RagAblationEvalTest 类头注释

## 四个实验与复现命令

前置条件（每次都要）：

1. 环境变量 `JAVA_HOME=D:/develop/jdk`（PATH 上的 JDK 25 会编译失败，Lombok 版本不兼容）
2. 命令都在 `CampusAIHelp` 目录下执行
3. 本地 Maven 仓库已就绪，`-o` 离线模式可用
4. 控制台中文输出是 GBK 乱码，**以 results/ 下的 JSON/CSV 文件为准**，别读控制台

### 实验 0：生成/刷新知识库快照（跑评测前必做，用于事后还原 hit_count）

```bash
/d/develop/jdk/bin/java -cp postgresql-42.7.5.jar tools/KbDump.java \
  "D:/develop/bishe/代码/CampusAIHelp/start-module/src/main/resources/application.yml" \
  "D:/develop/bishe/代码/CampusAIHelp/start-module/src/main/resources/application-dev.yml" \
  "D:/develop/bishe/代码/campus-ai-eval/dataset/kb-dump.json"
```

说明：

- 第三个参数是**输出路径**；工具内置保护：输出路径含 `CampusAIHelp` 时拒绝写入（防止覆盖后端 yml，历史上踩过）
- 数据库地址/账号从两份 yml 解析（application-dev.yml 定义 `zzs.datasource.*`），可用环境变量 `EVAL_DB_URL/EVAL_DB_USER/EVAL_DB_PASS` 覆盖；凭据永不打印

### 实验 1：检索基线（recall@k / MRR / 误召回，不调用大模型，秒级）

```bash
mvn -o -pl start-module -am test -Dtest=RagEvalTest -Dsurefire.failIfNoSpecifiedTests=false
```

- 走生产同款链路：`buildRetrievalQuery` + `shouldSkipKnowledge` + `RagRetrieveService.retrieve(topN=10)`
- 产物：`results/retrieval-<ts>.json`（含 ALL / byType 汇总）+ CSV（带 BOM，Excel 直接打开）
- 副作用：`retrieve` 会累加 `hit_count`，跑完用 `RestoreHitCount` 还原
- 跑分口径：`-Deval.dir=<路径>` 指定评测目录（默认 `D:/develop/bishe/代码/campus-ai-eval`）

### 实验 2：两个调参消融（阈值扫描 / 多轮拼接，不调用大模型）

```bash
mvn -o -pl start-module -am test -Dtest=RagTuneEvalTest -Dsurefire.failIfNoSpecifiedTests=false
```

- `thresholdSweep()`：复刻生产打分（0.7 向量 + 0.2 关键词 + 0.1 优先级），扫阈值 0.40~0.70
- `multiQueryAblation()`：10 条多轮题，对比"裸问题检索" vs "拼接上轮问题检索"的 recall@1
- 无 hit_count 副作用；产物 `results/threshold-sweep-*.json/csv`、`results/multi-query-ablation-*.json`

### 实验 3：三条件对话消融（无 RAG / 有 RAG / 有 RAG+多轮记忆，**调用真实大模型**）

```bash
# 冒烟（每种条件 1 题，约 1 分钟）
mvn -o -pl start-module -am test -Dtest=RagAblationEvalTest -Dsurefire.failIfNoSpecifiedTests=false \
  -Deval.limit=1

# 全量（80 题 × 3 条件 = 240 次大模型调用，约 15~30 分钟，消耗 SiliconFlow 额度）
mvn -o -pl start-module -am test -Dtest=RagAblationEvalTest -Dsurefire.failIfNoSpecifiedTests=false
```

- 条件：A 无 RAG（上下文为空、无历史、不检索）/ B 有 RAG（检索注入、单轮）/ C 有 RAG+多轮记忆（拼接检索 + 注入题目自带历史）
- 指标：答准率（可答题）、平均要点命中、事实错误率（对金标准）、对上下文不忠实率、不可答题的拒答率/编造率、TTFT 中位/p95（剔除工具轮次）、异常轮次
- 调参旋钮（可组合）：`-Deval.limit=N`（每题每条件跑 N 道，快速验证）、`-Deval.types=hit,unhit,multi,combo`、`-Deval.conditions=A,B,C`
- 产物：`results/ablation-<ts>.json` + CSV（CSV 每行落盘，中途失败不丢数据）
- 判分口径详见 `RagAblationEvalTest` 类头注释（数字型事实抽取为幻觉率下界、A 组上下文恒空所以"不忠实"恒计、拒答正则等）

### 实验 4（修复动作）：相似问批量写入

`sys_knowledge_question` 表为空导致第二条向量召回链路（vectorSearchSimilar）完全失效，评测已证明误召回 45.5%、多轮 recall@1 只有 20% 与此有关。素材在 `dataset/similar-questions.json`（12 条有效知识 × 5 个同义问法，垃圾条目 #17 不配）。

```bash
# 先干跑看计划（默认 dry-run）
JAVA_HOME=D:/develop/jdk mvn -o -pl start-module -am test -Dtest=SimilarQuestionSeederTest \
    -Dsurefire.failIfNoSpecifiedTests=false

# 真正写库
JAVA_HOME=D:/develop/jdk mvn -o -pl start-module -am test -Dtest=SimilarQuestionSeederTest \
    -Dsurefire.failIfNoSpecifiedTests=false -Deval.apply=true
```

- 字段语义复刻 `AdminSimilarQuestionServiceImpl.addSimilar`（status=1、embed_status 先 2 后 1、EmbeddingService 向量化，带抖动重试）
- 幂等：已存在的 (kbId, question) 自动跳过；产物 `results/similar-seed-<ts>.csv` + `similar-rollback-<ts>.sql` 回滚脚本
- **必须在消融跑分结束后再执行**，否则污染对照实验的检索结果；执行后重跑实验 1 对比前后 recall/误召回

### 收尾：还原 hit_count

```bash
/d/develop/jdk/bin/java -cp postgresql-42.7.5.jar tools/RestoreHitCount.java \
  "D:/develop/bishe/代码/CampusAIHelp/start-module/src/main/resources/application.yml" \
  "D:/develop/bishe/代码/CampusAIHelp/start-module/src/main/resources/application-dev.yml" \
  "D:/develop/bishe/代码/campus-ai-eval/dataset/kb-dump.json"
```

- 按快照逐行还原并打印 `before -> after` 差异；**跑评测前后各执行一次**，保证线上数据无污染

## 关键数字速览（详见实验报告）

| 实验 | 结果 |
|---|---|
| 检索基线（80 题，扩充前） | recall@1 **89.7%** / recall@3 93.1% / MRR 91.4%；不可答题误召回 **45.5%**（10/22） |
| 检索基线（80 题，扩充后） | recall@1 **94.8%** / MRR 95.7% / 漏检 3.5%；误召回 59.1%（+3 题，全在 0.40~0.46 边界带） |
| 阈值扫描（扩充前） | 0.60 可清零误召回但 recall@1 掉到 55.2% |
| 阈值扫描（扩充后） | **0.45 白捡**：recall@1 保持 94.8%，误召回回 45.5% |
| 多轮拼接消融 | 拼接上轮问题后 multi recall@1 从 20.0% → **80.0%** |
| 对话消融（240 轮全量） | 答准率 A 无 RAG 72.4% → B 有 RAG **91.4%** → C +记忆 **94.8%**；TTFT 中位 306/312/300ms；B 组事实错误率 0.0% |
| 核心结论 | **幻觉的源头在检索层误召回，不在大模型；RAG 值 19pp 且不付延迟** |
