#!/usr/bin/env python3
"""
一键复现评测：数据 → 数据集 → 检索 → （可选）LLM 基线 → 报告。

设计原则
    - 默认跳过已存在的产物，只补缺的；`--force` 才重跑
    - 会花钱的步骤（LLM 基线）默认不跑，加 `--with-llm` 才跑
    - 每一步失败就停下并打印该步的命令，方便单独重试

用法
    python scripts/run_all.py                  # 跑免费的部分
    python scripts/run_all.py --with-llm       # 加上 LLM 基线（需要 DEEPSEEK_API_KEY）
    python scripts/run_all.py --only dataset,retrieval
    python scripts/run_all.py --force
"""

import argparse
import os
import subprocess
import sys

PY = sys.executable
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def exists(*paths):
    return all(os.path.exists(os.path.join(ROOT, p)) for p in paths)


def run(args, label):
    print(f"\n=== {label} ===")
    print("$ " + " ".join(args))
    r = subprocess.run(args, cwd=ROOT)
    if r.returncode != 0:
        print(f"\n[失败] {label}，退出码 {r.returncode}", file=sys.stderr)
        print("单独重试： " + " ".join(args), file=sys.stderr)
        sys.exit(r.returncode)


def s(*parts):
    return os.path.join(ROOT, *parts)


def build_pool(folds, out_name, keep):
    """把指定的几个 fold 拼成一个 pool 文件。"""
    import json

    rows = []
    for i in keep:
        p = s("data", f"split_module_cv_fold{i}.jsonl")
        if not os.path.exists(p):
            return False
        with open(p, encoding="utf-8") as fh:
            rows.extend(json.loads(line) for line in fh if line.strip())
    with open(s("data", out_name), "w", encoding="utf-8") as fh:
        fh.write("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows))
    return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--with-llm", action="store_true", help="跑 LLM 基线（会花钱）")
    ap.add_argument("--force", action="store_true", help="已有产物也重跑")
    ap.add_argument(
        "--only", default="",
        help="逗号分隔：dataset,retrieval,baseline,score",
    )
    args = ap.parse_args()
    only = {x.strip() for x in args.only.split(",") if x.strip()}

    def want(stage):
        return not only or stage in only

    # 前置检查
    if not exists("data/issues.jsonl"):
        print("缺少 data/issues.jsonl，先跑：", file=sys.stderr)
        print("  python scripts/fetch_issues.py --repo spring-projects/spring-ai "
              "--out data/issues.jsonl", file=sys.stderr)
        sys.exit(2)

    produced = []

    # ---- 数据集 ----
    if want("dataset"):
        if args.force or not exists("data/split_type_temporal_temporal.jsonl"):
            run([PY, "-X", "utf8", "scripts/build_dataset.py",
                 "--task", "type", "--mode", "temporal", "--cutoff", "2025-10-01"],
                "T1 数据集（时序切分）")
        else:
            print("[skip] T1 数据集已存在")
        produced.append("reports/dataset_type_temporal.md")

        if args.force or not exists("data/split_module_cv_fold5.jsonl"):
            run([PY, "-X", "utf8", "scripts/build_dataset.py",
                 "--task", "module", "--mode", "cv", "--folds", "5"],
                "T2 数据集（5 折 CV）")
        else:
            print("[skip] T2 数据集已存在")
        produced.append("reports/dataset_module_cv.md")

        # dev / demo 划分（T1 的 dev 集，来自 pool 的后 100 条）
        import json

        pool = s("data", "split_type_temporal_pool.jsonl")
        if os.path.exists(pool):
            rows = [json.loads(l) for l in open(pool, encoding="utf-8") if l.strip()]
            rows.sort(key=lambda r: r["created_at"])
            dev, demo = rows[-100:], rows[:-100]
            for name, part in (("split_type_dev.jsonl", dev), ("split_type_demo.jsonl", demo)):
                with open(s("data", name), "w", encoding="utf-8") as fh:
                    fh.write("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in part))
            print(f"[ok] dev={len(dev)} demo={len(demo)}")

    # ---- 检索（免费，不需要 API key） ----
    if want("retrieval"):
        method = "both" if os.environ.get("QWEN_API_KEY") else "bm25"
        if args.force or not exists("reports/retrieval.md"):
            run([PY, "-X", "utf8", "scripts/retrieval_eval.py",
                 "--method", method, "--topk", "5"],
                f"T3 检索评测（method={method}）")
        else:
            print("[skip] reports/retrieval.md 已存在")
        produced.append("reports/retrieval.md")

    # ---- LLM 基线 ----
    if args.with_llm and want("baseline"):
        if not os.environ.get("DEEPSEEK_API_KEY"):
            print("[skip] 没有 DEEPSEEK_API_KEY", file=sys.stderr)
        else:
            run([PY, "-X", "utf8", "scripts/run_baseline.py",
                 "--fewshot", "12", "--prompt-version", "1"],
                "T1 LLM 基线（prompt v1，即最终采用版）")
            produced.append("reports/pred_type_baseline_v1.jsonl")

            # T2 五折
            for f in range(1, 6):
                keep = [i for i in range(1, 6) if i != f]
                if not build_pool(None, "tmp_pool.jsonl", keep):
                    print(f"[skip] fold{f} 数据缺失", file=sys.stderr)
                    continue
                run([PY, "-X", "utf8", "scripts/run_baseline.py", "--task", "module",
                     "--pool", "data/tmp_pool.jsonl",
                     "--test", f"data/split_module_cv_fold{f}.jsonl",
                     "--out", f"reports/pred_module_v2_fold{f}.jsonl"],
                    f"T2 模块分类 fold{f}")

    # ---- 评分 ----
    if want("score"):
        base_pred = "reports/pred_type_baseline_v1.jsonl"
        if exists(base_pred):
            run([PY, "-X", "utf8", "scripts/score.py",
                 "--gold", "data/split_type_temporal_temporal.jsonl",
                 "--pred", base_pred,
                 "--out", "reports/score_type_baseline.md"], "T1 评分（全量 170）")
            produced.append("reports/score_type_baseline.md")
            if exists("data/split_type_test_nonempty.jsonl"):
                run([PY, "-X", "utf8", "scripts/score.py",
                     "--gold", "data/split_type_test_nonempty.jsonl",
                     "--pred", base_pred,
                     "--out", "reports/score_type_nonempty.md"], "T1 评分（剔除无正文 146）")
                produced.append("reports/score_type_nonempty.md")
        if exists("reports/pred_module_v2_fold5.jsonl"):
            run([PY, "-X", "utf8", "scripts/aggregate_cv.py",
                 "--task", "module", "--folds", "5", "--suffix", "_v2",
                 "--out", "reports/cv_module_v2.md"], "T2 五折聚合")
            produced.append("reports/cv_module_v2.md")

    print("\n" + "=" * 50)
    print("完成。主要报告：")
    for p in produced:
        print("  " + p)


if __name__ == "__main__":
    main()
