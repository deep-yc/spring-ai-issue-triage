# 近重复检索评测（BM25, top-5）

- 语料：**3027** 条 issue
- 近重复簇：**118** 组（含 ≥2 条）
- 可评测 query：**118** 条
- 平均候选池大小：**1749**

## 主指标

| 指标 | 值 |
| --- | --- |
| Recall@1 | **0.8220** (97/118) |
| Recall@3 | **0.8729** (103/118) |
| Recall@5 | **0.8983** (106/118) |
| MRR | **0.8524** |
| 随机基线 Recall@5 | 0.0074 |
| **相对随机倍数** | **121×** |

## 按是否有正文拆开

| 子集 | n | 命中@K | MRR |
| --- | --- | --- | --- |
| 正文非空 | 112 | 100/112 = 0.893 | 0.8512 |
| 正文为空 | 6 | 6/6 = 1.000 | 0.8750 |

> BM25 是词法检索：正文为空的 query 只剩标题可用，性能必然更低。这是词法方法的固有局限，也是后续换 embedding 的动机。

## 未命中的例子（前 8 条）

- `#2533` block()/blockFirst()/blockLast() are blocking, which is not supported in thread 
  - 正确答案：['#981']
- `#2820` Java 8 date/time type `java.time.Duration` not supported by default
  - 正确答案：['#2819']
- `#2841` MCP SSE endpoint can't  be customized
  - 正确答案：['#2702']
- `#3505` ToolContext is not supported by the MCP tools
  - 正确答案：['#3209']
- `#4136` openai stream Validation issues
  - 正确答案：['#1358']
- `#4261` Add Support for AzureOpenAI based64 format embedding responses
  - 正确答案：['#3786']
- `#4455` Support for AWS Bedrock BidirectionalStream
  - 正确答案：['#66']
- `#4591` Spring-ai does NOT work with io.github.bonigarcia:webdrivermanager
  - 正确答案：['#1145']