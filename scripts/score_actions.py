#!/usr/bin/env python3
"""
动作级统计：把三臂评测的逐条结果和代理金标 join 起来，算 close_duplicate 的 precision / recall。

为什么要单独一个脚本
    标签指标（macro-F1）回答不了「判成重复这个动作能不能信」。而动作没有直接金标，
    只有真实结局能当代理。这个脚本把两边的 jsonl 按 issue 编号 join，输出可核对的数字 ——
    reports/action_eval.md 里的表就是它跑出来的。

用法
    python scripts/score_actions.py
    python scripts/score_actions.py --items reports/agent_eval_items_v1.jsonl   # 复现 v1 的 6.9%
    python scripts/score_actions.py --out reports/action_eval.json

前置产物
    reports/agent_eval_items.jsonl    （agent-eval profile 跑出来的逐条结果）
    data/action_gold.jsonl            （fetch_action_gold.py 拉的真实结局）
    data/action_gold_comments.jsonl   （同上，评论信号）
"""

import argparse
import collections
import json
import os
import sys


def load_jsonl(path):
    rows = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--items", default="reports/agent_eval_items.jsonl")
    ap.add_argument("--gold", default="data/action_gold.jsonl")
    ap.add_argument("--comments", default="data/action_gold_comments.jsonl")
    ap.add_argument("--out", default="", help="可选：把汇总写成 JSON")
    args = ap.parse_args()

    for path in (args.items, args.gold):
        if not os.path.exists(path):
            sys.exit(f"缺少 {path} —— 先跑 agent-eval 与 scripts/fetch_action_gold.py")

    items = load_jsonl(args.items)
    gold = {int(r["number"]): r for r in load_jsonl(args.gold)}
    comments = {}
    if os.path.exists(args.comments):
        comments = {int(r["number"]): r for r in load_jsonl(args.comments)}

    n = len(items)
    flagged = [r for r in items if r.get("action") == "close_duplicate"]
    true_dup = [r for r in items
                if gold.get(int(r["number"]), {}).get("state_reason") == "duplicate"]

    tp_reason = [r for r in flagged
                 if gold.get(int(r["number"]), {}).get("state_reason") == "duplicate"]
    tp_comment = [r for r in flagged
                  if comments.get(int(r["number"]), {}).get("mentions_duplicate")]
    target_ok = [r for r in flagged
                 if r.get("duplicate_of", 0)
                 and comments.get(int(r["number"]), {}).get("mentioned_target", 0) == r["duplicate_of"]]

    usable = [r for r in items
              if r.get("action") not in ("", "unknown", None)]
    actions = collections.Counter(r.get("action") or "none" for r in items)
    stops = collections.Counter(r.get("stop_reason") or "none" for r in items)

    def ratio(num, den):
        return f"{num}/{den} = {num / den:.1%}" if den else f"0/{den} = n/a"

    print("=============== action-level (proxy gold) ===============")
    print(f"items                    {n}")
    print(f"truly duplicate          {len(true_dup)}  (state_reason=duplicate)")
    print(f"agent flagged duplicate  {len(flagged)}")
    print(f"precision (state_reason) {ratio(len(tp_reason), len(flagged))}")
    print(f"recall    (state_reason) {ratio(len(tp_reason), len(true_dup))}")
    print(f"precision (comment)      {ratio(len(tp_comment), len(flagged))}")
    print(f"target matched comment   {ratio(len(target_ok), len(flagged))}")
    print(f"usable decisions         {ratio(len(usable), n)}")
    print(f"actions                  {dict(sorted(actions.items()))}")
    print(f"stop reasons             {dict(sorted(stops.items()))}")
    print("========================================================")
    print("口径：state_reason 在 spring-ai 用得很少，是下界；评论信号会漏「dup of」与中文写法。")
    print("两个信号都只报 2-4 条，与「判出 20%」的量级差距不是噪声能解释的。")

    if args.out:
        out = {
            "items": n,
            "truly_duplicate": len(true_dup),
            "flagged": len(flagged),
            "true_positive_state_reason": len(tp_reason),
            "true_positive_comment": len(tp_comment),
            "precision_state_reason": (len(tp_reason) / len(flagged)) if flagged else None,
            "recall_state_reason": (len(tp_reason) / len(true_dup)) if true_dup else None,
            "usable": len(usable),
            "actions": dict(actions),
            "stop_reasons": dict(stops),
            "note": "代理金标：state_reason=duplicate 是下界；动作没有直接金标",
        }
        with open(args.out, "w", encoding="utf-8") as fh:
            json.dump(out, fh, ensure_ascii=False, indent=2)
        print(f"written: {args.out}")


if __name__ == "__main__":
    main()
