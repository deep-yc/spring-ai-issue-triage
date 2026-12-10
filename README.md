# Issue 分诊服务 —— Java + Spring Boot + LLM

[![CI](https://github.com/deep-yc/spring-ai-issue-triage/actions/workflows/ci.yml/badge.svg)](https://github.com/deep-yc/spring-ai-issue-triage/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

> **两分钟版本**：[FINDINGS.md](FINDINGS.md) —— 10 条结论，每条带证据链接与置信度。
> 长报告按开发顺序索引在 [reports/README.md](reports/README.md)。

一个可运行的分诊后端：给一条新 issue，返回**类型判断**和**最相似的历史 issue**。

![Web UI](docs/images/ui.png)

## 它是干什么的

仓库维护者每天收到几十条新 issue，每条都要先判断两件事：

1. **这是 bug、需求、文档问题，还是纯提问？** —— 决定谁来看、优先级多高
2. **是不是已经有人报过了？** —— 重复的直接关掉，省下时间

这个服务把这两件事自动化。**打开 <http://localhost:8080> 就是上面这个页面**：
粘一条 issue 进去，点「分诊」，拿到类型 + 最相似的 5 条历史 issue（可直接点开原链接）。

不需要 Postman，不需要 curl，不需要懂 API。

语料是 `spring-projects/spring-ai` 仓库的 **3027 条真实 issue**，没有编造场景，也没有编造指标。

> **技术栈**：Java 21 · Spring Boot 3.3 · Maven ｜ 离线数据与评测用 Python
> **语料**：`spring-projects/spring-ai`（3027 条）+ `langchain4j`（2846 条，跨仓库验证）
> **模型**：`deepseek-chat` ｜ **审计**：`qwen-plus` + `glm-4-plus`
> 仓库：<https://github.com/deep-yc/spring-ai-issue-triage>

---

## 核心指标

| 任务 | 指标 | 基线 | 提升 |
| --- | --- | --- | --- |
| **类型分类**（4 类，时序切分） | macro-F1 **0.887** | 0.190 | **4.7×** |
| **模块归属**（11 类，5 折 CV） | acc **0.692** / macro-F1 **0.653** | 0.271 | **2.5×** || **近重复检索**（118 组） | Recall@5 **0.941** / MRR **0.853** | 0.0074 | **127×** |
| **积压实战**（1089 条无标签） | 检出 **20 组**近重复（可合并 20 条） | — | — |

> 检索这一行现在**服务里也在跑同一套混合检索**（BM25 + 稠密 + 线性融合），
> 并用 Java 侧 runner 独立复现：BM25 Recall@5 0.8983（与 Python 完全一致）、
> 稠密 0.8644、混合 **0.9661**（R@1 0.8729 / MRR 0.9155）。
> 见 [reports/java_retrieval.md](reports/java_retrieval.md) 与
> [reports/rerank.md](reports/rerank.md)（融合策略与重排的对照实验）。

---

## 为什么做这个

没有真实业务场景，所以不问「去哪找一个场景」，而是问 **「哪个公开语料天然带标签、带结局、带长尾」**。

答案是 GitHub Issue：输入真实、标签现成、结局可查、零成本可复现。

> 场景不能搜，数据能搜。

---

## 架构

```mermaid
flowchart TB
    subgraph Java["Java · Spring Boot 服务（service/）"]
        C[TriageController<br/>/api/triage · /api/similar] --> S[TriageService]
        S --> H[HybridRetriever<br/>RRF 融合]
        H --> R[Bm25Index<br/>内存倒排 · 3027 条]
        H --> V[DenseIndex<br/>3027×1024 向量]
        V -.启动时加载.-> N[(emb.npz<br/>离线缓存)]
        V --> E[EmbeddingClient<br/>query 侧一次调用]
        S --> K[Caffeine 缓存]
        S --> P[PromptBuilder<br/>few-shot 提示词]
        S --> L[LlmClient<br/>RestClient · 超时/重试]
        S --> LP[LabelParser<br/>结构化输出解析]
    end

    subgraph Py["Python · 离线工具（scripts/）"]
        F[fetch_issues] --> D[(issues.jsonl)]
        D --> BD[build_dataset<br/>聚类 + 分组切分]
        BD --> EV[run_baseline / score<br/>评测与置信区间]
        BD --> RT[retrieval_eval<br/>BM25 / 稠密 / RRF]
        EV --> AD[adjudicate<br/>双模型金标审计]
    end

    D -.启动时加载.-> R
```

**分工**：Java 是服务本体；Python 只负责数据抓取、聚类切分、离线评测——这是行业惯例，数据侧几乎都是 Python。

---

## Java 服务

### 一键启动

```bash
# Windows：双击 start.bat，或者在终端里
.\start.bat

# Linux / macOS
./start.sh
```

脚本自动完成：**检查 JDK → 加载 `.env` → 需要时 Maven 打包 → 启动服务**。

| 命令 | 作用 |
| --- | --- |
| `start.bat` / `./start.sh` | 起服务（`:8080`） |
| `start.bat -Eval` / `./start.sh --eval` | 跑离线评测（146 条） |
| `start.bat -Eval -Limit 5` / `./start.sh --eval 5` | 只评测前 5 条 |
| `start.bat -Rebuild` / `./start.sh --rebuild` | 强制重新打包 |
| `start.bat -SkipBuild` / `./start.sh --skip-build` | 跳过打包，直接跑现有 jar |

> Windows 上直接执行 `.ps1` 可能被执行策略拦住，用 `start.bat` 即可——它会带 `-ExecutionPolicy Bypass`。
>
> **两个脚本都是纯 ASCII**：Windows PowerShell 5.1 在没有 UTF-8 BOM 时按 GBK 解码 `.ps1`，中文会导致解析失败。

### 手动运行

```bash
cd service
./mvnw package
export TRIAGE_LLM_API_KEY=sk-...          # DeepSeek / 任意 OpenAI 兼容端点
java -jar target/triage-service-0.1.0.jar
```

服务起在 `:8080`，启动时把 3027 条 issue 载入内存并建好 BM25 索引（约 2 秒）。

### Docker

```bash
docker compose up -d --build     # 新版 Docker（带 compose 插件）
# 或，没装 compose 插件时：
docker-compose up -d --build

docker compose logs -f           # 看日志
docker compose down              # 停掉
```

前置：`data/` 下要有 `issues.jsonl` + `fewshot_v1.jsonl`（见 [data/README.md](data/README.md)），
仓库根目录有 `.env`——compose 会自动读它做变量替换，**不会把 `.env` 文件本身传进容器**。

`data/` 以只读方式挂载到容器的 `/data`，镜像本身不含语料。容器用**非 root**（uid 1001）运行，
`JAVA_OPTS` 默认 `-XX:MaxRAMPercentage=75`。

compose 会同时拉起一个 **PostgreSQL 16**（`triage-db`，带 `pg_isready` 健康检查），
应用通过 `SPRING_DATASOURCE_*` 指向它；容器内不再用内置 H2。
数据落在命名卷 `javaai_triage-db` 里，`docker compose down` 不会丢，除非加 `-v`。

不用 compose 也行：

```bash
docker build -t spring-ai-issue-triage:0.1.0 ./service
docker run -d --name triage -p 8080:8080 \
  -v "$PWD/data:/data:ro" \
  -e TRIAGE_LLM_API_KEY=sk-... \
  spring-ai-issue-triage:0.1.0
```

> **实测**：镜像约 515 MB，容器启动后约 3–5 秒 Spring 才就绪。
> **端口通了不代表能请求** —— 首次探活请用 `/actuator/health`，否则会拿到
> 「连接被意外关闭」。这是我在实测时踩到的坑。
>
> `docker-compose up` 拉起 triage + postgres 两个容器，批量分诊 2 条 → 1229 ms，
> 落库后 `/api/stats` 返回 `records=2`，`psql` 直查确认 PostgreSQL 里 1 条 bug + 1 条 enhancement。
>
> 本机环境：Docker 29.4.0。`docker compose`（插件形式）没注册，用的是
> 独立的 `docker-compose`（v5.1.2）；两者配置文件完全兼容。

### 接口文档

启动后打开 **<http://localhost:8080/swagger-ui.html>**，OpenAPI JSON 在 `/api-docs`。
每一个接口都能在页面上直接点「Try it out」调用。

![Swagger UI](docs/images/swagger.png)


### 接口

**`POST /api/triage`** —— 给一条新 issue 出分诊建议：

```bash
curl -X POST localhost:8080/api/triage -H 'Content-Type: application/json' -d '{
  "title": "MCP client hangs on startup",
  "body": "When I create the MCP client with the standard transport, the application blocks forever..."
}'
```

```json
{
  "label": "bug",
  "latencyMs": 760,
  "cacheHit": false,
  "similar": [
    {"number": 6169, "title": "WebMvc SSE transport: SseBuilder.send completes silently...", "score": 34.4},
    {"number": 6930, "title": "MCP client eagerly connects during context refresh...", "score": 25.9}
  ]
}
```

**`GET /api/similar?q=...&k=3`** —— 只做近重复检索，默认纯 BM25（不调模型、不花钱）：

```
#3573  12.95  When calling the Ollama chat model, Ollama responds slowly...
#3572  12.26  When calling the Ollama chat model, Ollama responds slowly...
```

> 这两个正是评测集里发现的真实重复对。检索能力在服务里是可用的，不是只存在于报告里。

加 `mode=hybrid` 走混合检索（BM25 + 稠密向量 RRF 融合），代价是多一次 query embedding 调用：

```bash
curl "localhost:8080/api/similar?q=MCP%20client%20hangs&k=3&mode=hybrid"
```

实测同一个 query，BM25 把泛化的「Lazy ToolCallbackConverterAutoConfiguration」排在第一，
混合检索则把语义更贴的 `#2881`（MCP client 断线不重连）提了上来 ——
词面不重合、语义重合的那类重复，只有第二路能捞到。
`GET /api/stats` 的 `retrieval` 字段会告诉你当前走的是 `HYBRID` 还是 `BM25`（无 key 时自动降级）。

**`POST /api/triage/batch`** —— 批量分诊，一次最多 50 条：

```bash
curl -X POST localhost:8080/api/triage/batch -H 'Content-Type: application/json' -d '{
  "items": [
    {"title": "MCP client hangs on startup"},
    {"title": "Remove explicit protobuf-java version properties"}
  ]
}'
```

每条跑一个虚拟线程，打到模型的并发被限制在 8；**单条失败不影响其它**，
失败原因写在对应条目的 `error` 字段里。

**`GET /api/stats`**、`GET /actuator/health|metrics`、`GET /api-docs`、`GET /swagger-ui.html`

### Agent 分诊（级联，默认开启）

上面三个接口都是 one-shot：检索 → 一次模型调用 → 解析标签。分类能回答「这条是什么」，
回答不了维护者真正要做的三件事：**该不该关成重复、该谁来做、该不该先要复现信息**。

这三件事都需要查证，一次调用做不到。所以新增一条链路，但**不清一色走 Agent**：

| 阶段 | 做什么 | 成本 |
| --- | --- | --- |
| 闸门 | 先跑 one-shot | 1 次调用（与原来完全一致） |
| 只在三种情况下升级 | 标签解析失败 / 检索零命中 / 标题高度重合，或报告人自称重复 | — |
| Agent | 最多 4 步、6 次工具调用，自己决定查什么、什么时候收口 | 额外 0–4 次调用 |

四个工具：

| 工具 | 作用 |
| --- | --- |
| `search_issues(query, k)` | 自己改写 query 再检索（异常类名 / 模块 / 配置项 / API 名） |
| `get_issue(number)` | 打开候选对照真实症状，而不是只看标题 |
| `check_linked_pr(number)` | 有没有 PR 已经在做（需 `GITHUB_TOKEN`；没配就诚实返回 `unavailable`，不假装「没有关联 PR」） |
| `propose_decision(...)` | 终止工具，带 schema：`label` / `action` / `duplicate_of` / `evidence` / `reply` |

`action` 四个取值：`close_duplicate`（必须给出 `duplicate_of`）、`assign_module`、
`ask_reporter`、`triage_now`。**没有 evidence 的判决不算数** ——
模型说「是重复」却指不出证据，维护者没有理由信它。

```bash
# 默认 cascade：只有拿不准的样本会升级成 Agent
curl -X POST localhost:8080/api/triage/agent -H 'Content-Type: application/json' \
  -d '{"title":"MCP client hangs on startup","body":"blocks forever"}'
```

响应里的 `escalated` / `escalationReason` / `steps` 是给回放和评测用的：
`GET /api/triage/agent/traces` 取最近 20 条，`agent_trace` 表里存了每一步的工具、参数与返回摘要。

配置在 `application.yml` 的 `triage.agent` 下：`mode=cascade|always|off`、
`max-steps`、`max-tool-calls`、`duplicate-title-overlap`。
`always` 用于 A/B 对照，`off` 完全退回改造前的行为。

**一次真实运行**（`mode=always`、`deepseek-chat`、本机 6.9 s、5 次工具调用）：

| 步 | 工具调用 | 结果 |
| --- | --- | --- |
| 1 | `get_issue(6930)` | 「MCP client eagerly connects during context refresh…」 |
| 1 | `get_issue(7355)` | 503 传输问题，与本条无关 |
| 2 | `search_issues("McpClientAutoConfiguration mcpSyncClients initialize request timeout")` | 命中 #6930 等 |
| 3 | `check_linked_pr(6930)` | 无关联 PR |
| 4 | `propose_decision` | `bug` / `close_duplicate` / `duplicate_of=6930` / 2 条证据 + 可直接粘贴的回复 |

第一版**不是**这样：模型连着查了 5 个候选、烧完工具预算也不收口，最后 `stopReason=max_steps`、零判决。
修法不是把 `max-steps` 调大，而是在最后一回合把 `tool_choice` 锁到 `propose_decision` ——
**预算见底时模型没有「继续查」这个选项**，这是服务端的刹车，不是提示词里的「请尽快决定」。

**三臂评测**（146 条测试样本，已从语料中剔除，避免检索命中自己；见 [reports/agent_eval.md](reports/agent_eval.md)）：

| 臂 | accuracy | macro-F1 | p50 | p95 |
| --- | --- | --- | --- | --- |
| off（one-shot） | 0.9041 | 0.8780 | 507 ms | 848 ms |
| cascade（默认） | 0.9041 | 0.8780 | 544 ms | 6716 ms |
| always（全量 Agent） | 0.8904 | 0.8702 | 5624 ms | 11109 ms |

**标签指标没有提升**（四版一致：cascade 与 one-shot 完全持平，always 低 0.8–3.4 个点）。

**动作层面做了一轮完整的「发现 → 修复 → 验证」**：

| 版本 | 改了什么 | `close_duplicate` | precision | 可用结论 |
| --- | --- | --- | --- | --- |
| v1 | 初版 | 29 条 | 6.9% | 124/146（84.9%） |
| v2 | 提示词加严 + 目标必须看过 | 26 条 | 3.8% | 116/146（79.5%） |
| v3 | **移除该动作** | **0 条** | — | 119/146（81.5%） |
| v4 | 收口失败后再补两次「只准交卷」 | 0 条 | — | **145/146（99.3%）** |

代理金标：146 条里只有 4 条真重复（2.7%），所以 v1/v2 判出的 26–29 条基本都是误关。
结论是**把 `close_duplicate` 从动作集里拿掉**，让 Agent 只做「摆候选 + 路由 / 要信息」。
详见 [reports/action_eval.md](reports/action_eval.md) 与 [reports/agent_eval.md](reports/agent_eval.md)。

**剩下的问题也很清楚**：v4 里 `triage_now` 仍占有结论样本的 89%（129/145），动作几乎没有区分度。
所以这套东西现在的定位是 **「候选 + 一条可粘贴的回复 + 可回放的 trace」**，不是决策器。

### MCP server（只读）

同一套检索也以 MCP server 暴露，Claude Desktop / Cursor 这类客户端可以直接调用：

```bash
java -jar service/target/triage-service-0.1.0.jar --mcp
```

- **传输**：stdio，一行一条 JSON-RPC 2.0（协议版本 `2024-11-05`）
- **方法**：`initialize` / `tools/list` / `tools/call` / `ping`
- **工具**：`search_issues`、`get_issue` —— **只有读，没有写**。一个能关 issue 的 MCP server
  等于把自动误关的风险交给任何接入它的客户端（这正是砍掉 `close_duplicate` 的原因，
  见 [reports/action_eval.md](reports/action_eval.md)）
- **stdout 只输出协议 JSON**：Spring 与 Logback 的日志在启动前就被整体改道到 stderr。
  混进一行日志，客户端就会解析失败 —— 这是 MCP stdio 最常见的坑

Claude Desktop 配置（`claude_desktop_config.json`）：

```json
{
  "mcpServers": {
    "issue-triage": {
      "command": "java",
      "args": ["-jar", "D:/path/to/triage-service-0.1.0.jar", "--mcp"],
      "env": {
        "TRIAGE_ISSUES": "D:/path/to/data/issues.jsonl",
        "TRIAGE_FEWSHOT": "D:/path/to/data/fewshot_v1.jsonl"
      }
    }
  }
}
```

> 客户端的工作目录不是项目根目录，所以**语料路径必须写绝对路径**，否则启动即报
> `Data file not found`。

冒烟（不需要 key、不需要起容器）：

```bash
printf '%s\n' '{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}' \
  | java -jar service/target/triage-service-0.1.0.jar --mcp
```

### 复现这份评测

上面每一张表都能从零跑出来（146 条、约 20 分钟、几块钱）：

```bash
# 1) held-out 语料：把 146 条测试样本从语料里剔除（否则检索会命中它自己）
python scripts/build_heldout.py
# [heldout] corpus=3027  test=146  kept=2881

# 2) 代理金标：拉真实关闭原因与评论（需要 GITHUB_TOKEN）
export GITHUB_TOKEN=ghp_xxx
python scripts/fetch_action_gold.py            # 146 条 × 2 次请求
# -> data/action_gold.jsonl、data/action_gold_comments.jsonl

# 3) 三臂评测（需要 TRIAGE_LLM_API_KEY；146 条 × 3 臂）
TRIAGE_ISSUES=../data/issues_heldout.jsonl \
  java -jar service/target/triage-service-0.1.0.jar \
  --spring.profiles.active=agent-eval --concurrency=4
# -> reports/agent_eval.{json,md}、reports/agent_eval_items.jsonl

# 4) 动作级统计（precision / recall / 动作分布）
python scripts/score_actions.py
# 想复现 v1 的 6.9%：--items reports/agent_eval_items_v1.jsonl
```

- Windows：`export` 换成 `$env:NAME='...'`，行尾的 `\` 去掉；
- `--concurrency` 不要超过账号并发上限（这里用 4；用 6 撞过一次 429，评测里留了 1 条降级记录）。

### 工程要点

| 点 | 做法 |
| --- | --- |
| 模型调用 | `RestClient` + 连接/读取超时 + 3 次重试 |
| 结构化输出 | `LabelParser` 容忍 markdown 包裹、退化正则 |
| 缓存 | Caffeine，按内容 SHA-256 作键；重复请求 **760ms → 1ms** |
| **检索（词法）** | 内存 BM25（k1=1.5, b=0.75），倒排索引 + 优先队列取 top-k；N/avgdl/df 全部按时间窗计算 |
| **检索（语义）** | 离线向量缓存（npz，Java 侧自己解析，不引 Python 运行时）+ query 侧一次 embedding |
| **融合** | 线性融合（min-max 归一化后等权，α=0.5），可切回 RRF（k=60）；两路各取 50 候选；任何一路失败自动退回纯 BM25 |
| **可复现** | Java runner 独立复现 Python 的检索指标（`--spring.profiles.active=retrieval-eval`） |
| **批量并发** | JDK 21 虚拟线程，信号量把上游并发压到 8；单条失败隔离 |
| **落库** | Spring Data JPA，内容 SHA-256 为唯一键；并发插入冲突时自动退化为 UPDATE |
| **一致性** | 插入/更新各自 `REQUIRES_NEW`，避免唯一键冲突把外层事务标记为 rollback-only |
| 校验 | Bean Validation（title 非空、长度上限、批量 ≤50） |
| 可观测 | Actuator + Micrometer |
| 测试 | JUnit 5，**114 个用例**（分词 / 解析 / BM25 / 稠密 / 融合 / 降级 / npz / 真实语料 fixture / 指标 / 控制器 / Agent 循环 / 闸门 / 级联） |

### 性能

检索路径（3027 条内存索引，纯检索不调模型）：

| 并发 | QPS | P50 | P95 | P99 | 错误 |
| --- | --- | --- | --- | --- | --- |
| 1 | 1,754 | 0 ms | 1 ms | 2 ms | 0 |
| 8 | 20,636 | 0 ms | 0 ms | 1 ms | 0 |
| **32** | **30,592** | 0 ms | 2 ms | **3 ms** | 0 |
| 64 | 27,546 | 1 ms | 5 ms | 7 ms | 0 |

> 32 并发是拐点，64 并发反而下降（CPU 抢占）。完整的压测方法、批量并发效果和
> **诚实的边界**见 [reports/loadtest.md](reports/loadtest.md)。

### 用 Java 复现同一组指标

```bash
java -jar target/triage-service-0.1.0.jar --spring.profiles.active=eval
```

会跑完 146 条评测集、打印 accuracy / macro-F1 / 分类别指标，并写出
`reports/java_eval.json` 与逐条预测 `reports/java_pred.jsonl`。

**结果：146 条中 145 条与 Python 侧一致**，唯一分歧是 `#6090`
（Python 判成 bug，Java 判 enhancement —— 人工看是 enhancement，这一条是 Python 侧错）。
这正好解释了两边的差值：Java 0.9110 / 0.8923 vs Python 0.9041 / 0.8874，
差的就是这 1 条（132/146 vs 133/146）。

---

## 快速开始（完整链路）

```bash
pip install numpy                       # 只有 dense 检索需要

export GITHUB_TOKEN=github_pat_xxx
python scripts/fetch_issues.py --repo spring-projects/spring-ai --out data/issues.jsonl
python scripts/run_all.py               # 数据集 + 检索评测（跳过已有产物）
```

---

## 方法要点

完整决策记录见 [`docs/adr/`](docs/adr/)。

1. **时间切分挡不住语义泄漏** → 先聚类，整簇不跨边界，再叠时间窗。污染率构造为 0，
   聚类精度经 Top-20 候选对人工核查为 0.95。
2. **70% 语料没有分类标签** → 只有 521 条有 type；但 1089 条挂着 `waiting-for-triage`
   且其中仅 4 条有 type，说明这是真实待办而非脏数据。
3. **Prompt 改动在 dev 有效、在 test 失效** → 两个方向都严格单向（4:0 与 0:9），
   不是噪声；推测与 2026-05 的一次批量分诊有关。**结论：ground truth 会漂移。**
4. **跨仓库不降反升** → langchain4j 零样本 acc 0.910，高于 spring-ai 同口径 0.847。
   若是记忆驱动，换仓库必然下降。说明难度在标签一致性，不在任务。
5. **标注员不合格** → 作者无该仓库维护者上下文，自判比双模型审计宽松 3 条且偏向自己。
   改用双模型独立审计，一致率 0.95 / **PABAK 0.90**，金标噪声 **6.7%**。
6. **检索示例不如精挑的静态示例** → 三臂 A/B/C 在 146 条上做过两轮配对检验：
   静态 0.9110 / 检索 0.9041 / 拼接 0.9110（v1），
   静态 0.9110±0.0000 / 检索 0.8995±0.0040 / 拼接 0.9132±0.0040（v2，有标签池 + 类平衡 + 3 次运行），
   CI 全跨 0、McNemar p ≥ 0.625。
   原因不是「检索没用」，而是标签稀疏 + 近邻同质；**负结果也是结果**。
7. **融合方式比「换更强的模型」更值得先做** → RRF 只用名次、丢掉分数幅度；
   线性融合把 R@1 从 0.7966 提到 0.8729、MRR 0.8609 → 0.9155（CI 不跨 0）。
   LLM 重排 R@1 更高一点（0.8814）但每条多 188 ms，且 Recall@5 反而更低，
   所以只保留代码、不进默认链路。
8. **同一套指标在 Java 侧全部可复现** → 类型分类 145/146 与 Python 一致；检索 BM25 完全对齐；
   模块分类 5 折 CV 在**更严的协议**下（示例只从其余折抽、不与测试折重叠）
   得到 acc 0.7046 ± 0.0323 / macro-F1 0.6597 ± 0.0282，与 Python 的 0.6917 / 0.6525 同量级。
   见 [reports/java_module_cv.md](reports/java_module_cv.md)。
9. **标签解析是这个项目翻车最多的一层**（`created_at`、单数 `label`、带空格模块标签各栽一次）。
   三次都表现为「服务照常运行、分数悄悄归零」，所以三类解析现在都有独立测试钉住。

---

## 附加能力：可贡献 issue 选题器

分诊系统能回答「这条是什么」，回答不了「这条还值不值得做」。
真去提 PR 之前，必须排除三种情况：**已有人认领**、**已经有代码引用它**、**维护者其实不想要**。

```bash
# 全量候选
python scripts/find_contrib.py --enrich 120 --top 25

# 只看自己关心的模块
python scripts/find_contrib.py --module mcp --enrich 40 --top 10

# 不调 API 的快速版
python scripts/find_contrib.py --skip-enrich

# 验证 timeline 提取逻辑（抽查已关闭 issue）
python scripts/find_contrib.py --validate 8
```

三个信号：

| 信号 | 来源 | 怎么用 |
| --- | --- | --- |
| **assignee** | `issues.jsonl` 的 `assignees` 字段 | 非空 → 排除 |
| **是否有代码引用** | 调 `/issues/{n}/timeline` | 出现 `referenced` / `connected` / `cross-referenced` → 排除 |
| **是否被 open PR 提及** | 扫所有 open PR 的标题+正文 | 出现该编号 → 排除 |
| **贡献标签** | `good first issue` / `help wanted` | 加权（+5 / +4） |

> **三个坑，都是实测踩出来的**
>
> 1. **timeline 里同仓库 PR 关闭 issue 的关系不可见**。实测 `#11 Add Redis as a Vector Store`（必然有 PR 修它）
>    既没有 `connected` 也没有 `cross-referenced`，只有 `referenced`（引用它的 commit）。
>    所以加了「有没有任何提交/PR 引用过它」作为代理信号，并用 `--validate` 在已关闭 issue 上验证过。
> 2. **只靠 timeline 会漏掉「已有人提 PR」**。实测 `#6723` 的 timeline 只有 3 个事件，
>    但已经有 **open PR #6743** 在做同样的修复——PR 正文里的编号不会产生 cross-referenced 事件。
>    因此新增「扫 open PR 提及」，这一条在 spring-ai 上排除了 **75/80** 条，在 langchain4j 上排除了 **281** 条。
> 3. **模块标签对最新 issue 失效**。最近的 issue 还堆在 `waiting-for-triage` 里没打标，
>    按 `--module mcp` 筛出来的全是旧的。对最新 issue 要用 `--keyword` + `--since`。

**实测命中率（重要）**：在 spring-ai 上抽查 7 条候选，**0 条可用** ——
分别被「代码路径已废弃 / 已在新版本修复 / 已被认领 / 已有 open PR / 用户配置问题」淘汰。

> 结论：**核心仓库的新人切入窗口极窄。** spring-ai 的 977 条无人认领 issue 过滤后只剩 22 条，
> 而 langchain4j 过滤后还有 381 条。**选题阶段工具能帮到，但「这条是不是真的还没修、够不够小」
> 只能靠人工逐条验证。**

> ⚠️ **工具只解决「选哪个」。** 读懂代码、写对修复、过 review 一点都省不了。
> 挑中之后仍要：看最新评论有没有人说「我在做」、搜一下是否已有 PR、
> 读 CONTRIBUTING.md、先在 issue 下留言。

---

## 诚实的局限

1. **没有人工验证。** 全部裁定来自两个 LLM，虽不同家族但同属当前一代。2. **LLM 有 run-to-run 波动。** 同一份代码、同一份数据，两次跑 accuracy 都是 0.8973，
   但 macro-F1 分别是 0.855 和 0.873。**±2 个点以内的差异不应被解读为改进**——
   这也是所有 prompt 改动都必须做配对检验的原因。
3. **样本量小。** 类型分类测试集 146 条（CI 约 ±5 点）；检索只有 118 条 query（语料 3.9%）。
4. **检索的 ground truth 是词法聚类产出的**，BM25 有主场优势；稠密向量拿 0.856 才算跨方法证据。
5. **模块分类有一折被用于调 prompt**，0.692 偏乐观，held-out 折是 0.637。
6. **无线上部署。** 服务可在本地运行，但没有真实用户流量。
7. **积压的分布对比是混淆的。** backlog 上 `documentation` 预测占比 3.1%，已分诊子集真实 16.6%；
   这个缺口既可能是协变量漂移，也可能是模型对该类保守（测试集 precision 1.000 / recall 0.846）。
   没有 backlog 金标，两者无法分离。
8. **「检索增强 few-shot」做了两轮，都没赢。**
   第一轮（`aug_prompt.md`）：静态 0.9110 / 检索 0.9041 / 拼接 0.9110；
   第二轮（`aug_prompt_v2.md`，把示例池换成 520 条有标签 issue、按类去重、每臂跑 3 次，
   覆盖率从 85/146 提到 144/146）：
   静态 **0.9110 ± 0.0000** / 检索 **0.8995 ± 0.0040** / 拼接 **0.9132 ± 0.0040**。
   两组配对比较的 95% CI 全部跨 0、McNemar p ≥ 0.625 —— **分不出高下**。
   拼接那臂点估计高 1 条，但 CI 下界恰好落在 0，**1 条不足以改默认值**。
   所以生产默认仍是静态示例，检索版作为可切换开关保留。
   两轮的意义：第一轮排掉了一个解析 bug，第二轮排掉了「池子没标签 / 示例同质 / 单次运行」
   三种解释 —— 这个负结论现在是站得住的。
9. **CI 覆盖的是「检索编排」，不是「整份语料」。** 混合检索、降级、few-shot 开关、
   窗口语义都有不需要 API key 的单元测试（CI 里会跑）；
   但 3027 条语料 + 真实 npz 的端到端链路仍只在本地验证过 ——
   把向量切一份小 fixture 进仓库是下一步。
10. **一个解析 bug 曾伪装成科学结论。** `fewshot_v1.jsonl` 用的是单数 `label`，
   而代码只读 `labels` 数组，于是 12 条示例全部渲染成 `{"label": "unknown"}`。
   `compare_dev_zero_vs_12.md` 里「示例几乎没起作用」这条结论，
   很大程度上是这个 bug 造成的，不能当成「few-shot 无效」的证据。

> **两个静默 bug 值得单独记一笔**：`Issue.createdAt` 漏了 `@JsonProperty("created_at")`，
> 导致所有时间窗口失效；检索 API 又把 `0` 同时当作「不限」和「窗口为空」。
> 两者都不会报错，指标看起来也「像那么回事」——直到把 Java 的数和 Python 的数并排放，
> R@1 差出 0.75 才对上号。教训写在 [reports/improvement-plan.md](reports/improvement-plan.md)：
> **数字对不上时，先怀疑口径，再怀疑精度。**

---

## 配套项目：PR Hunter

[PR Hunter](https://github.com/deep-yc/pr-hunter) 解决的是同一条链的另一端：

| | 本项目（Issue 分诊） | 配套项目（PR Hunter） |
|---|---|---|
| 用户 | 仓库维护者 | 代码贡献者 |
| 输入 | 一条新 issue | 一个仓库 / 一次改动 |
| 输出 | 类型 + 相似 issue | 该不该做、是不是真缺陷、能不能过 CI、PR 包 |
| ground truth | issue 的最终标签与结局 | 历史 PR 的合并 / 被拒记录 |

两个项目共用同一条方法论：**用真实结局当 ground truth，而不是自报指标**。
刻意分成两个仓库：用户不同、运行时依赖不同（一个要语料与向量，一个要起子进程跑构建）、
评测资产也不同。合并会让两边的可复现性一起变差。

## 项目状态（2026-12-10 暂停）

**已完成**

- 3027 条真实语料、时序切分 + 分组切分（污染率 0）、T1/T2/T3 三项任务与基线
- 类型分类 macro-F1 **0.887**（基线 0.190）、模块分类 acc **0.692**、近重复检索 Recall@5 **0.941**
- 跨仓库泛化 langchain4j 0-shot **acc 0.910**；双模型审计（qwen + glm）替代人工标注（ADR-0005）
- 84 份评测报告、5 篇 ADR、CI（`./mvnw verify` + Python compileall）全绿
- 级联 Agent（2026-12）：四个工具 + 步数/工具预算 + 参数非法自纠 + 收口补交 + trace 落库，
  默认只升级「标签失败 / 检索空 / 疑似重复」三类的样本；新增 35 个测试（85 → 120），
  `POST /api/triage` 行为不变；四轮评测：**标签持平、`close_duplicate` 已移除、可用结论 145/146**（见
  [reports/agent_eval.md](reports/agent_eval.md) 与 [reports/action_eval.md](reports/action_eval.md)）
- MCP server（2026-12）：`--mcp` 启动 stdio 版 JSON-RPC 服务，暴露 `search_issues` / `get_issue`
  两个只读工具（`initialize` / `tools/list` / `tools/call`），日志改道 stderr；新增 9 个测试（120 → 129）

**明确未做（不是遗漏）**

- 人工标注：标注员不合格，ADR-0005 决定改用双模型审计并公开局限
- T4 处理建议草稿：降级为 demo，不计分（状态类样本最多 34 条）
- 两篇计划中的博客：未写

**为什么停在这里**

模型与评测已经稳定，继续提升的边际收益小于把它讲清楚的成本。
配套的贡献者侧工具见 [PR Hunter](https://github.com/deep-yc/pr-hunter)。

**恢复时从这里开始**

1. 先改 `简历.md` 里的占位符（GPA、课程、数字），再投递。
2. 若要继续做：只碰 T1 的错误分析（bug↔enhancement 占 70%），不要重跑全量评测。
3. 评测口径任何改动都要新开一版并保留旧版——这是 ADR-0001 的硬约束。

## 目录

```
├── service/                 Java · Spring Boot 服务（主项目）
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd      Maven wrapper（CI 用它构建）
│   ├── Dockerfile           多阶段构建
│   ├── db/                  本地 H2 文件库（不入库）
│   └── src/main/java/com/cqupt/triage/
│       ├── web/             控制器与 DTO
│       ├── service/         分诊编排、批量并发、落库
│       ├── repository/      Spring Data JPA
│       ├── retrieval/       BM25 索引与分词
│       ├── llm/             模型调用、提示词、输出解析
│       ├── config/          配置、缓存、OpenAPI
│       └── eval/            评测入口与指标
├── docker-compose.yml       一条命令起服务（data/ 只读挂载）
├── scripts/                 Python · 离线数据与评测
├── data/                    语料（不入库，见 data/README.md）
├── reports/                 73 份评测报告（有索引：[reports/README.md](reports/README.md)）
├── docs/adr/                5 份架构决策记录
├── eval/                    评测集模板与标注协议
├── .github/workflows/       CI：./mvnw verify + Python compileall
├── start.bat / .ps1 / .sh   一键启动（纯 ASCII，见 CONTRIBUTING）
├── LICENSE                  MIT
├── CONTRIBUTING.md
├── 项目蓝图.md              计划与进度记录
└── 简历.md                  项目在简历里的写法
```
