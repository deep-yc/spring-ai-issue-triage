# data/ 目录说明

**这个目录不入库**（见 `.gitignore`）。里面的文件都能用脚本重新生成。

## 怎么重新生成

```bash
# 1. 原始语料（约 30 MB，需要 GITHUB_TOKEN）
export GITHUB_TOKEN=github_pat_xxx
python scripts/fetch_issues.py --repo spring-projects/spring-ai --out data/issues.jsonl

# 2. 切分产物 + dev/demo 划分（免费，约 2 分钟）
python scripts/run_all.py --only dataset --force

# 3. 检索用的向量缓存（约 3 分钟，需要 QWEN_API_KEY）
python scripts/retrieval_eval.py --method dense
```

## 每个文件是什么

| 文件 | 来源 | 能不能重建 |
| --- | --- | --- |
| `issues.jsonl` | GitHub API 全量 3027 条 issue | ✅ 可重拉 |
| `split_type_temporal_{pool,test}.jsonl` | `build_dataset.py --task type` | ✅ 确定性 |
| `split_type_dev.jsonl` / `split_type_demo.jsonl` | `run_all.py` 从 pool 切分 | ✅ 确定性 |
| `split_module_cv_fold{1..5}.jsonl` | `build_dataset.py --task module` | ✅ 确定性 |
| `split_type_test_nonempty.jsonl` | 剔除无正文后的测试集 | ✅ 确定性 |
| `emb_*.npz` | DashScope `text-embedding-v4` | ✅ 可重算 |
| `backlog_triage.csv` | L3 交付物，**已入库** | ✅ 可重算 |
| `.fetch_state_*.json` | 断点续跑状态 | ⚠️ 拉取时自动生成 |

## 一个注意点

`fetch_issues.py` 有断点续跑：如果中途断了，重跑同一条命令会从断点接着拉。
如果换了仓库，断点文件会按仓库名自动区分，不会互相干扰。
