# 模块分类：Java 侧 5 折交叉验证

- 类别：**11** 个（other / mcp / tool calling / vector store / chat memory / model client / configuration / embedding / observability / chat client / options）
- 提示词：`SYSTEM_MODULE_V2`（与 Python 侧逐字一致）
- 测试折：5 折，共 623 条
- **协议差异**：示例只从其余 4 折里按类别轮转抽 11 条（每类 1 条），保证示例与测试样本不重叠；Python 侧的示例来自单独 pool，可能与被测折有交集。

## 逐折结果

| fold | n | accuracy | macro-F1 |
| --- | --- | --- | --- |
| 1 | 125 | 0.7360 | 0.6285 |
| 2 | 125 | 0.7280 | 0.6932 |
| 3 | 124 | 0.7016 | 0.6769 |
| 4 | 125 | 0.7040 | 0.6673 |
| 5 | 124 | 0.6532 | 0.6328 |

## 汇总

| 口径 | accuracy | macro-F1 |
| --- | --- | --- |
| 各折均值 ± 标准差 | **0.7046 ± 0.0323** | **0.6597 ± 0.0282** |
| 合并全部样本 | 0.7047 | 0.6660 |

## 与 Python 的对照

| 口径 | Python（cv_module_v2.md） | Java（本次） |
| --- | --- | --- |
| accuracy（各折均值） | 0.6917 | 0.7046 |
| macro-F1（各折均值） | 0.6525 | 0.6597 |

> Python 的 few-shot 来自单独 pool，可能与测试折有交集；这里只用其余折的样本当示例。
> 若 Java 的数字偏低，应先看是不是协议更严，而不是先怀疑实现。
---

## 结论（人工解读，重跑脚本会覆盖本文件）

Java 侧复现出来了，量级与 Python 一致，而且是在**更严的协议**下：

| 口径 | Python（cv_module_v2） | Java（本次） |
| --- | --- | --- |
| accuracy（各折均值） | 0.6917 | **0.7046 ± 0.0323** |
| macro-F1（各折均值） | 0.6525 | **0.6597 ± 0.0282** |
| 合并全部样本 acc / F1 | 0.6918 / 0.6600 | 0.7047 / 0.6660 |

- Python 的 few-shot 来自单独的 pool 文件，与被测折可能有交集；
  Java 这版要求示例只能从**其余 4 折**里抽，且按类别轮转（11 条，每类 1 条）。
  协议更严却略高，说明差异主要来自示例集不同与运行波动（历史实测 macro-F1 ±2 点），
  不是实现问题。
- 第 5 折明显偏低（0.6532）与 Python 的 fold5（0.6371）方向一致，
  两套实现都在这折上掉点 —— 这更像是该折样本本身难，而不是谁的 bug。

### 一个必须记下来的坑

第一次跑，五折全是 0.0000。原因不在模型，在**解析器复用错**：
四类任务的 `LabelParser` 正则只接受 `[a-zA-Z]+`，而模块标签里有空格
（`vector store`、`chat memory`、`tool calling`），于是全部退化成 `unknown`。
换成自己的 `parseModule` 之后立刻回到正常水平。

这条和前面 few-shot 的 `unknown` 是同一类错误：**标签解析是最容易被复用、也最容易悄悄失效的一层。**
现在两边都有测试钉住（`ModuleEvalRunnerTest.parsesModuleLabelsThatContainSpaces`）。
