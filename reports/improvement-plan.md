# 打硬计划：现状、缺口、下一步

> 本轮工作把「报告里的检索指标」变成了「服务里的检索能力」，并顺带挖出两个静默 bug。
> 这份文档记录：做了什么、还差什么、先补哪个。

---

## 一、本轮做完的四件事

| # | 事项 | 产物 |
| --- | --- | --- |
| 1 | **混合检索落地到 Java 服务** | `retrieval/` 新增 `QueryEmbedder`、`EmbeddingClient`、`DenseIndex`、`HybridRetriever`、`NpzReader`、`Hit`；`/api/similar?mode=hybrid` |
| 2 | **Java 侧复现检索指标** | `eval/RetrievalEvalRunner` + `eval/NearDuplicateQueries`（Jaccard 聚类逐条对齐 Python），产出 `reports/java_retrieval.md` |
| 3 | **修掉两个静默 bug** | `Issue.createdAt` 未映射 `created_at`；检索 API 用 `0` 同时表示「不限」和「窗口为空」 |
| 4 | **测试从 22 → 51** | npz 解析、稠密余弦、RRF 融合、降级路径、窗口语义、字段映射、统计口径 |
| 5 | **检索增强 few-shot 的 A/B/C 实验** | `eval/AugEvalRunner` → `reports/aug_prompt.md`；**结论是负结果**，生产默认仍是 static |

### 复现命令

```bash
cd service
mvn -B package
# 需要 QWEN_API_KEY（文档向量缓存里的模型是 text-embedding-v4）
java -jar target/triage-service-0.1.0.jar --spring.profiles.active=retrieval-eval
```

首次运行会为 118 条 query 各调一次 embedding（约 40 秒），之后走
`data/emb_query_cache.jsonl` 缓存，**复现零成本、不依赖网络**。

### 对齐结果

| 方法 | Java Recall@5 | Python Recall@5 | Δ |
| --- | --- | --- | --- |
| BM25 | 0.8983 | 0.8983 | 0.0000 |
| 稠密（text-embedding-v4） | 0.8644 | 0.8559 | +0.0085 |
| 混合（RRF） | 0.9492 | 0.9407 | +0.0085 |

BM25 完全对齐；稠密/混合有不到 1 个点的差异，来源是 float32 点积顺序与并列名次的打破方式。
**在 1 个百分点以内算复现成功**，超过就说明文本切分或窗口口径已经不一致。

---

## 二、两个静默 bug（这段比指标值钱）

### Bug 1：`created_at` 没被映射，所有时间逻辑都在空转

`Issue` 是 record，字段叫 `createdAt`，而 jsonl 里的键是 `created_at`。
Jackson 默认不做 snake_case 转换 → **3027 条文档的 createdAt 全是空串**。

后果链：

1. `issues.sort(createdAt)` 变成空操作（幸好文件本身是时间有序的，所以没暴露）；
2. `countBefore(asOf)` 对任何 asOf 都返回 0；
3. 检索评测里「只看 query 之前的文档」这个防泄漏窗口彻底失效 —— 最早的一批 query
   把**整个语料**都当成了候选。

它为什么能活这么久：**窗口失效后指标看起来仍然「像那么回事」**（R@3 0.85、R@5 0.86），
没人会怀疑。直到把 Java 的数字和 Python 的摆在一起：R@1 0.076 vs 0.822，差得离谱才对上号。

### Bug 2：`0` 既表示「不限」又表示「窗口为空」

`search(query, topK, maxDocExclusive)` 最初写成 `maxDocExclusive <= 0 ? 全部 : 窗口`。
但评测里最早的 query 窗口**正好就是 0** —— 语义上应该是「一条候选都没有」，
结果被理解成「不限」，于是每次检索都把整个语料读进来。

修法是把两种语义拆开：`-1` 表示不限，`0` 表示空窗口。
并且补了两条回归测试（`zeroWindowMeansNothingNotUnlimited`）钉住这个约定 ——
这种「两个合法值撞车」的坑，不写测试一定会再踩。

> 共同教训：**两边数字对不上时，先怀疑口径，再怀疑精度。**
> 这两条都不是算法错，是「看起来能跑」的错。

### Bug 3（P0 时才发现）：`label` 字段没被解析，12 条 few-shot 全部渲染成 `unknown`

`PromptBuilder.goldLabel()` 读的是 `Issue.labels()`（数组），而 `fewshot_v1.jsonl` 里是单数
`label`。结果：**12 条示例的答案列全是 `{"label": "unknown"}`**。

这条 bug 特别坏，因为它会伪造出一个结论：`compare_dev_zero_vs_12.md` 里
「零样本 vs 12 样本：1:2，p=1.0，示例几乎没起作用」——示例当然没起作用，
它标的是错的。修完之后，Java 的 A 臂（静态 12-shot）从「明显低于 Python」
回到 acc 0.9110 / macro-F1 0.8923，与 Python 的 0.9041 / 0.8874 之间的差异落到运行波动范围内。

> 教训升级版：**评测结果解释不了的时候，先查输入，再查模型。**
> 一个解析 bug 可以伪装成一条「A/B 无效」的科学结论。

---

## 三、能力盘点

| 能力 | 状态 | 说明 |
| --- | --- | --- |
| 词法检索 | ✅ | 内存 BM25，全语料 3027 条，窗口语义正确 |
| 语义检索 | ✅ | 离线向量缓存 + query 侧在线 embedding，缺失自动降级 |
| 混合融合 | ✅ | RRF，k=60 不调参，服务侧真跑 |
| 指标复现 | ✅ | Java 侧独立复现，与 Python 对齐到 1 点以内 |
| 降级路径 | ✅ | 没 key / 向量文件坏 / 接口失败 → 退回纯 BM25，不 500 |
| 检索进 prompt | ✅ | 三臂实验已做：static / retrieved / hybrid，**负结果**，默认 static |
| rerank | ❌ | 只有召回，没有精排 |
| 动态 few-shot | ❌ | 试过检索版，没打赢静态版；类平衡采样还没试 |
| CI 覆盖检索 | ✅ | 57 个用例，混合检索 / 降级 / few-shot 开关 / 窗口语义 / 字段映射全在 CI 里跑 |
| 模块分类（11 类） | ⚠️ | 仍只在 Python 侧，Java 未复现 |
| CI 覆盖检索 | ❌ | CI 无 embedding key，混合检索路径未进 CI |

---

## 四、下一步（按「面试杀伤力」排序）

### P0：把检索结果喂进 prompt（已完成，结论是负结果）

做了三臂实验，同一批 146 条、同一个 system prompt、同一套渲染代码，唯一变量是示例来源：

| 方案 | accuracy | macro-F1 |
| --- | --- | --- |
| A 静态 12-shot | **0.9110** | **0.8923** |
| B 检索 3-shot | 0.9041 | 0.8619 |
| C 静态 + 检索 15-shot | 0.9110 | 0.8660 |

两组配对比较的 95% CI 全部跨 0，McNemar p 都是 1.0000，逐条分歧只有 1–2 条。
**结论：检索示例没有打赢静态 12 条。** 生产默认值保持 `static`，
`retrieved` / `hybrid` 作为可切换开关保留（`triage.llm.few-shot-mode`）。

失败原因有据可查：146 条里只有 85 条能凑齐 3 条**带标签**的近邻（语料 70% 无标签），
而且近邻高度同质，3 条常全是 `bug` —— 等于把一个偏向写进 prompt，
而静态 12 条是 4 类各 3 条挑出来的。所以这个负结果不是「检索没用」，
是「在标签稀疏 + 无类平衡的条件下，检索当示例还赢不了精挑的静态集」。

完整报告：[aug_prompt.md](aug_prompt.md)。

### P0.5：重做实验的三个前提（已完成）

v1 的负结论有三个可攻击的前提，逐个补掉之后重跑（`AugEvalRunnerV2`，报告见
[aug_prompt_v2.md](aug_prompt_v2.md)）：

| 前提问题 | v2 的修法 | 覆盖率变化 |
| --- | --- | --- |
| 候选池含大量无标签文档 | 只拿 **520 条有标签** issue 建示例池 | 85/146 → **144/146** |
| 示例同质（3 条常全是 bug） | 按标签去重，每类最多 1 条 | — |
| 每臂只跑一次 | 每臂 **3 次**，报均值±标准差，多数票做配对 | std 有了来源 |

结果（146 条，均值 ± 标准差）：

| 方案 | accuracy | macro-F1 |
| --- | --- | --- |
| A 静态 12-shot | **0.9110 ± 0.0000** | **0.8923 ± 0.0000** |
| B 检索 3-shot（类平衡） | 0.8995 ± 0.0040 | 0.8554 ± 0.0021 |
| C 静态 + 检索 | 0.9132 ± 0.0040 | 0.8852 ± 0.0168 |

配对检验：A→B Δacc -0.0137，CI [-0.041, +0.014]；A→C Δacc +0.0068，CI [+0.000, +0.021]，
McNemar p = 1.0000。**两条都分不出高下，负结论没有变。**

值得记的两点：

1. 排除掉「池子没标签」「示例同质」「单次运行」三个解释之后，结论依然成立 ——
   这次负结果不是实验设计的问题；
2. C 臂点估计高 1 条，但 CI 下界恰好为 0，**1 条不足以改默认值**。
   把「就差一点点」写进报告，比把它改成「显著提升」诚实得多。

### P1：把检索纳入 CI（已完成）

CI 里没有 embedding key，所以不能跑真实接口。做法不是「造假 key」，而是**把外部依赖抽成接口**：

1. `QueryEmbedder` 接口 + 测试里的假实现（固定返回一个方向向量）；
2. `TriageServiceTest`（5 个用例）：示例渲染的是真标签、`few-shot-mode` 开关真的换示例来源、
   近邻不足时整段退回静态、缓存命中不调模型；
3. `TriageControllerTest` 增加 `mode=hybrid` 的路由断言；
4. `HybridRetrieverTest` / `DenseIndexTest` / `NpzReaderTest` / `AugEvalRunnerTest`
   覆盖 RRF 顺序、降级、窗口语义、npz 解析、统计口径。

结果：**57 个用例、`mvnw verify` 全绿、零 API key**。CI 因此从「只测分词和控制器」
变成「检索主链路有回归保护」。

仍然缺的一块：**3027 条语料 + 真实 npz 的端到端**。那需要一个小的向量 fixture 进仓库
（把 60 条 × 1024 维切成 ~250 KB），属于 P1.5，优先级排在 P0.5 之后。

### P2：rerank 与动态 few-shot

- rerank：先用现成的 BM25 分数 + 余弦做线性融合对比 RRF，再考虑 LLM 精排（成本要算）；
- 动态 few-shot：按检索到的近邻标签做类平衡采样，避免 5 条示例全落在 `bug` 上。

### P3：Java 复现模块分类

模块任务（11 类、5 折 CV）目前只有 Python 结果。补一个 `ModuleEvalRunner`，
让「Java 复现全部指标」这句话成立 —— 否则简历上那句话是有条件的。

---

## 五、一句话

服务侧现在有了**可复现、可降级、和离线报告对得上**的混合检索；
「检索结果喂进 prompt」也做了，但**配对检验说它没赢**，所以默认值没有改。
这个负结果比一个漂亮的 +2 个点更有用：它说明了「检索增强」在标签稀疏、
不做类平衡的条件下还站不住，也挡掉了一次没有证据的默认值变更。

下一个真正值得做的是 **P1（把检索纳入 CI）** 和 **P0.5 的三个前提**——
先让实验可信，再谈优化。
