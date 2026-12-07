# 27 条判错的人工初判（待复试）

> ⚠️ **这份初判有循环风险**：判据就是我自己写进 prompt 的那套定义，
> 让我来判断「模型对还是金标对」，天然偏向模型。
> 所以下面是**初判**，必须由你复核后才能作为结论。

标注含义：`M` = 模型对、金标有问题 ｜ `G` = 金标对、模型错 ｜ `B` = 边界模糊 ｜ `?` = 信息不足

---

## 一、先说结论：27 条里 13 条是「正文为空」

| 子集 | 条数 | 模型准确率 | 说明 |
| --- | --- | --- | --- |
| 正文为空 | **24** | **0.4583** | 占测试集 14%，金标 79% 是 bug，但标题全是祈使句 |
| 正文非空 | **146** | **0.9041** | |
| 全部 | 170 | 0.8412 | |

24 条空正文 issue 里，**19 条被标成 `bug`**，可标题长这样：

```
#6746 Use full length hash
#6751 Make tool resolution fallback configurable
#6754 Use temporary directory for cache
#6760 Introduce maxSessions and sessionIdleTimeout
#6764 Validate resolved resource path
#7167 Fix Logical Grouping
```

**没有任何文本信息能推断出 `bug`。** 模型判 enhancement 是合理推断，金标也没错
（维护者可能知道上下文），但**这个任务对模型不成立**。

> 这 13 条不该算进模型错误。它们是评测集的缺陷。

## 二、非空正文的 14 条，逐条初判

| # | 标题 | 金标 → 预测 | 初判 | 理由 |
| --- | --- | --- | --- | --- |
| 4643 | Can @ConditionalOnMissingBean be added… | bug → enhancement | **B** | 正文写了「Current Behavior」有冲突，可算 bug；但诉求是「加个注解」，两说 |
| 5106 | CitationDocument does not support cache_control | bug → enhancement | **M** | 「does not support X」= 请求支持，金标应为 enhancement |
| 5455 | cleanup TOOL_CALL_HISTORY from McpMeta | bug → enhancement | **M** | 祈使句清理任务，不是缺陷 |
| 6130 | configuring the embeddings shouldn't be required | bug → enhancement | **M** | 正文原话「Please remove the need to…」，是请求 |
| 5021 | Remove default temperature option | documentation → enhancement | **G** | 正文原话「Update the docs on upgrading to 2.0.0.M1」，**模型错** |
| 5991 | OpenHuskyAgent — 平台推广 | documentation → question | **?** | 推广贴，既不是 docs 也不是 question，建议从评测集剔除 |
| 5108 | Confusing WARN log while AWS region resolving | enhancement → bug | **B** | 正文自述「Bug description」并指出文档与实际不符，两说 |
| 5530 | returns finish_reason not supported by enum | enhancement → bug | **M** | 有具体错误值 + 示例响应，是 bug |
| 6043 | Ollama doesnt work in a graalvm native image | enhancement → bug | **B** | 「doesn't work」+ 给了 workaround，缺陷还是配置缺失，两说 |
| 6090 | Exclude jackson-dataformat-yaml | enhancement → bug | **M** | 祈使句「Exclude X」，是依赖调整请求 |
| 6148 | Deprecate Pixtral models | enhancement → bug | **M** | 祈使句，是废弃任务 |
| 6334 | Restore compatibility with Spring Framework | enhancement → bug | **M** | 正文是「Replace A by B」，改造请求 |
| 6427 | GraalVM for mcp annotations doesn't work | enhancement → bug | **M** | 正文附了完整堆栈，是具体缺陷 |
| 5727 | Support for Google ADK for Java | question → enhancement | **M** | 「Can we have support」= 功能请求，不是提问 |

**汇总：M = 9，G = 1，B = 3，? = 1**

## 三、校正后的口径

| 口径 | 分母 | accuracy | 说明 |
| --- | --- | --- | --- |
| 原始 | 170 | 0.8412 | 含 24 条无正文 |
| 剔除空正文 | 146 | **0.9041** | 公平比较的基数 |
| 剔除空正文 + 采信初判的 9 条 M | 146 | **0.9658** | **乐观上界，等你复核** |

## 四、必须复核的三点

1. **13 条空正文是否真的该剔除？** 我的理由：无信息 → 任务不成立。
   你的理由是维护者视角，可能不同。
2. **9 条 M 你同意几条？** 只要有一条改成 G，上界就变。
3. **#5991 是推广贴**，建议直接剔除并记入数据清洗日志。

## 五、这件事本身的价值

面试时如果被问「你的 0.84 是不是有点低」，现在有一个硬答案：

> 「0.84 里包含了 24 条正文为空的 issue，占比 14%，模型在那上面只有 46%。
> 剔除后是 0.9041。我又人工复查了剩余 14 条错误，其中 9 条是金标问题。
> 所以真实能力在 0.90–0.96 之间，我不会报 0.96 那个数，因为它依赖我的主观判定。」

**主动报低、并解释为什么低**，比报个漂亮的数字可信得多。
