#!/usr/bin/env python3
"""
拉取评测集样本的「真实结局」，作为动作级代理金标。

为什么要它
    标签有金标，动作没有。历史 issue 有最终标签，却没有「当时该 assign 还是 ask_reporter」的记录。
    唯一能用真实结局验证的动作是 close_duplicate：
      - GitHub 把关闭原因记成 state_reason=duplicate（2022-11 起可用）；
      - 评论里通常写着 "duplicate of #x"。
    两者都是代理，不是完美金标（见 reports/action_eval.md 的口径说明），但足以证伪
    「模型判出 20% 的重复」这种量级的偏差。

用法
    export GITHUB_TOKEN=ghp_xxx          # 无 token 只有 60 次/小时，不够用
    python scripts/fetch_action_gold.py
    python scripts/fetch_action_gold.py --limit 20 --sleep 0.2   # 抽样试跑

产物
    data/action_gold.jsonl            state / state_reason / closed_at / labels
    data/action_gold_comments.jsonl   comment_count / mentions_duplicate / mentioned_target
"""

import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

API = "https://api.github.com"

# 评论里「duplicate of #1234」这种写法；用于比 state_reason 更宽的第二个信号
TARGET_RE = re.compile(r"duplicate(?:s|d)?\s*(?:of|:)?\s*#(\d+)", re.IGNORECASE)
MENTION_RE = re.compile(r"\bduplicate\b|\bdupes?\b", re.IGNORECASE)


def get_json(url, token=None):
    """带退避的 GET；403/429 按 Retry-After 或 X-RateLimit-Reset 等。"""
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "action-gold/0.1",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = "Bearer " + token

    backoff = 2
    for _ in range(6):
        try:
            req = urllib.request.Request(url, headers=headers)
            with urllib.request.urlopen(req, timeout=60) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
            if e.code in (403, 429):
                wait = e.headers.get("Retry-After")
                if wait:
                    time.sleep(min(int(wait), 300))
                else:
                    time.sleep(backoff)
                    backoff = min(backoff * 2, 300)
                continue
            raise
        except urllib.error.URLError as e:
            print(f"  网络错误 {e.reason}，重试", file=sys.stderr)
            time.sleep(backoff)
            backoff = min(backoff * 2, 300)
    raise RuntimeError("多次重试后仍失败：" + url)


def load_numbers(path):
    nums = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                row = json.loads(line)
                if row.get("number") is not None:
                    nums.append(int(row["number"]))
    return nums


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", default="spring-projects/spring-ai")
    ap.add_argument("--eval", default="data/split_type_test_nonempty.jsonl")
    ap.add_argument("--out", default="data/action_gold.jsonl")
    ap.add_argument("--comments-out", default="data/action_gold_comments.jsonl")
    ap.add_argument("--limit", type=int, default=0, help="只抓前 N 条（试跑用）")
    ap.add_argument("--sleep", type=float, default=0.1, help="每次请求之间的间隔秒数")
    args = ap.parse_args()

    token = os.environ.get("GITHUB_TOKEN", "").strip()
    if not token:
        print("警告：没有 GITHUB_TOKEN，未认证只有 60 次/小时，146 条会跑不完", file=sys.stderr)

    try:
        numbers = load_numbers(args.eval)
    except FileNotFoundError as e:
        sys.exit(f"评测集不存在：{e.filename}")
    if args.limit > 0:
        numbers = numbers[: args.limit]

    gold, comments, failed = [], [], 0
    for i, num in enumerate(numbers, 1):
        issue = get_json(f"{API}/repos/{args.repo}/issues/{num}", token)
        if issue is None:
            failed += 1
            print(f"  #{num} 拉取失败（404）", file=sys.stderr)
            continue
        labels = [lb["name"] for lb in issue.get("labels", [])]
        gold.append({
            "number": num,
            "state": issue.get("state", ""),
            "state_reason": issue.get("state_reason") or "",
            "closed_at": issue.get("closed_at"),
            "labels": labels,
        })
        time.sleep(args.sleep)

        cmts = get_json(
            f"{API}/repos/{args.repo}/issues/{num}/comments?per_page=100", token
        ) or []
        text = "\n".join((c.get("body") or "") for c in cmts)
        m = TARGET_RE.search(text)
        comments.append({
            "number": num,
            "comment_count": len(cmts),
            "mentions_duplicate": bool(MENTION_RE.search(text)),
            "mentioned_target": int(m.group(1)) if m else 0,
        })
        time.sleep(args.sleep)

        if i % 25 == 0:
            print(f"  [{i}/{len(numbers)}]")

    with open(args.out, "w", encoding="utf-8") as fh:
        for row in gold:
            fh.write(json.dumps(row, ensure_ascii=False) + "\n")
    with open(args.comments_out, "w", encoding="utf-8") as fh:
        for row in comments:
            fh.write(json.dumps(row, ensure_ascii=False) + "\n")

    dups = sum(1 for r in gold if r["state_reason"] == "duplicate")
    print(f"[gold] fetched={len(gold)} failed={failed} state_reason=duplicate:{dups}")
    print(f"[gold] -> {args.out}")
    print(f"[gold] -> {args.comments_out}")
    print("下一步：python scripts/score_actions.py")


if __name__ == "__main__":
    main()
