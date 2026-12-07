#!/usr/bin/env python3
"""
W1-1 拉取仓库全量 issue（含 label / 关闭原因），落 JSONL + 断点续跑。

用法
    export GITHUB_TOKEN=ghp_xxx          # 强烈建议；无 token 只有 60 次/小时
    python scripts/fetch_issues.py --repo spring-projects/spring-ai --out data/issues.jsonl

    # 只给测试集补「关联 PR / 时间线」（按 id 清单，避免对 3000 条全量抓取）
    python scripts/fetch_issues.py --repo spring-projects/spring-ai \
        --out data/issues.jsonl --enrich-ids data/test_ids.txt --enrich-out data/timeline.jsonl

设计要点（也是面试要讲的三点）
1. /issues 列表接口会同时返回 PR，必须过滤掉（判定：存在 "pull_request" 字段）
2. 断点续跑：每页落盘后写 data/.fetch_state.json，进程被杀也能接着跑
3. 限流：读 X-RateLimit-Remaining / X-RateLimit-Reset，403/429 按 Retry-After 或 reset 退避
"""

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

API = "https://api.github.com"
STATE_FILE = "data/.fetch_state.json"
MAX_SLEEP = 3600


def _open(url, token):
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "w1-fetch/0.1",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = "Bearer " + token
    return urllib.request.urlopen(
        urllib.request.Request(url, headers=headers), timeout=60
    )


def get_json(url, token=None):
    """带退避的 GET。返回 (payload, remaining, reset_epoch)。"""
    backoff = 2
    for attempt in range(8):
        try:
            with _open(url, token) as resp:
                payload = json.loads(resp.read().decode("utf-8"))
                return (
                    payload,
                    resp.headers.get("X-RateLimit-Remaining"),
                    resp.headers.get("X-RateLimit-Reset"),
                )
        except urllib.error.HTTPError as e:
            # 403 可能是限流也可能是权限；429 一定是限流
            if e.code in (403, 429):
                retry_after = e.headers.get("Retry-After")
                reset = e.headers.get("X-RateLimit-Reset")
                if retry_after:
                    wait = int(retry_after)
                elif reset:
                    wait = max(1, int(reset) - int(time.time()) + 2)
                else:
                    wait = backoff
                wait = min(wait, MAX_SLEEP)
                print(
                    f"[rate-limit] HTTP {e.code}，等待 {wait}s 后重试 "
                    f"(attempt {attempt + 1}/8)",
                    file=sys.stderr,
                )
                time.sleep(wait)
                backoff = min(backoff * 2, 300)
                continue
            if 500 <= e.code < 600:
                print(
                    f"[server] HTTP {e.code}，{backoff}s 后重试",
                    file=sys.stderr,
                )
                time.sleep(backoff)
                backoff = min(backoff * 2, 300)
                continue
            raise
        except urllib.error.URLError as e:
            print(f"[network] {e}，{backoff}s 后重试", file=sys.stderr)
            time.sleep(backoff)
            backoff = min(backoff * 2, 300)
            continue
        except OSError as e:
            # RemoteDisconnected / ConnectionReset / Timeout 都走这里；它们不是 URLError
            print(f"[conn] {type(e).__name__}: {e}，{backoff}s 后重试", file=sys.stderr)
            time.sleep(backoff)
            backoff = min(backoff * 2, 300)
            continue
    raise RuntimeError(f"重试耗尽: {url}")


def normalize(issue, repo):
    """压成一行紧凑记录；保留 body 但截断到 20k 字符，避免 JSONL 过大。"""
    body = issue.get("body") or ""
    return {
        "repo": repo,
        "number": issue["number"],
        "title": issue["title"],
        "body": body[:20000],
        "body_len": len(body),
        "state": issue.get("state"),
        "state_reason": issue.get("state_reason"),
        "created_at": issue.get("created_at"),
        "closed_at": issue.get("closed_at"),
        "labels": [lb["name"] for lb in issue.get("labels", [])],
        "assignees": [a.get("login") for a in (issue.get("assignees") or []) if a],
        "comments": issue.get("comments"),
        "author": (issue.get("user") or {}).get("login"),
        "is_pull_request": "pull_request" in issue,
        "html_url": issue.get("html_url"),
    }


def load_state(path):
    if os.path.exists(path):
        with open(path, "r", encoding="utf-8") as fh:
            return json.load(fh)
    return {"page": 1, "done": False}


def save_state(path, state):
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(state, fh)
    os.replace(tmp, path)


def fetch_all(repo, out, token, per_page, state_path, max_pages=0):
    # 断点文件不存在 = 从头拉，必须覆盖而不是追加，否则数据翻倍
    fresh = not os.path.exists(state_path)
    state = load_state(state_path)
    if state.get("done"):
        print(f"[skip] {state_path} 显示已完成；删除该文件可重跑")
        return

    os.makedirs(os.path.dirname(out) or ".", exist_ok=True)
    kept = skipped_pr = 0

    with open(out, "w" if fresh else "a", encoding="utf-8") as fh:
        page = int(state.get("page", 1))
        while True:
            url = (
                f"{API}/repos/{repo}/issues"
                f"?state=all&sort=created&direction=asc"
                f"&per_page={per_page}&page={page}"
            )
            items, remaining, reset = get_json(url, token)

            if not items:
                state["done"] = True
                save_state(state_path, state)
                print(f"[done] 共保留 {kept} 条 issue，跳过 {skipped_pr} 条 PR")
                return

            for it in items:
                if "pull_request" in it:
                    skipped_pr += 1
                    continue
                fh.write(json.dumps(normalize(it, repo), ensure_ascii=False) + "\n")
                kept += 1
            fh.flush()

            page += 1
            state["page"] = page
            save_state(state_path, state)

            if max_pages and page > max_pages:
                print(f"[stop] 到达 --max-pages={max_pages}，冒烟测试结束")
                return

            print(
                f"[page {page - 1}] +{len(items)} 条，累计 issue {kept}，"
                f"remaining={remaining} reset={reset}",
                file=sys.stderr,
            )

            # 快用完配额时主动睡到 reset，别等 403
            if remaining is not None and int(remaining) <= 2 and reset:
                wait = max(1, int(reset) - int(time.time()) + 2)
                print(f"[preempt] 配额将尽，等待 {wait}s", file=sys.stderr)
                time.sleep(min(wait, MAX_SLEEP))


def enrich(repo, ids_file, out, token):
    with open(ids_file, "r", encoding="utf-8") as fh:
        numbers = [int(line.strip()) for line in fh if line.strip()]
    os.makedirs(os.path.dirname(out) or ".", exist_ok=True)
    with open(out, "a", encoding="utf-8") as fh:
        for idx, num in enumerate(numbers, 1):
            url = (
                f"{API}/repos/{repo}/issues/{num}/timeline"
                f"?per_page=100"
            )
            try:
                events, _, _ = get_json(url, token)
            except urllib.error.HTTPError as e:
                print(f"[warn] #{num} timeline 失败: {e}", file=sys.stderr)
                continue
            linked = []
            for ev in events:
                if ev.get("event") == "cross-referenced":
                    src = ev.get("source", {}).get("issue", {})
                    linked.append(
                        {
                            "number": src.get("number"),
                            "is_pr": "pull_request" in src,
                            "title": src.get("title"),
                            "state": src.get("state"),
                            "state_reason": src.get("state_reason"),
                            "html_url": src.get("html_url"),
                        }
                    )
            fh.write(
                json.dumps(
                    {"number": num, "linked": linked}, ensure_ascii=False
                )
                + "\n"
            )
            if idx % 20 == 0:
                print(f"[enrich] {idx}/{len(numbers)}", file=sys.stderr)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", default="spring-projects/spring-ai")
    ap.add_argument("--out", default="data/issues.jsonl")
    ap.add_argument("--per-page", type=int, default=100)
    ap.add_argument("--state", default="",
                    help="断点文件；留空则按 repo 自动命名，避免多仓库互相跳过")
    ap.add_argument("--enrich-ids")
    ap.add_argument("--enrich-out", default="data/timeline.jsonl")
    ap.add_argument(
        "--max-pages",
        type=int,
        default=0,
        help="只拉前 N 页做冒烟测试（0=全量）；配合 --state 用临时文件",
    )
    args = ap.parse_args()

    token = os.environ.get("GITHUB_TOKEN")
    if not args.state:
        # 每个仓库一个断点文件；共用一个会让第二次拉取直接被 [skip]
        args.state = "data/.fetch_state_" + args.repo.replace("/", "_") + ".json"
    if not token:
        print(
            "[warn] 未设置 GITHUB_TOKEN，限流 60 次/小时，全量拉取可能中途卡住",
            file=sys.stderr,
        )

    if args.enrich_ids:
        enrich(args.repo, args.enrich_ids, args.enrich_out, token)
    else:
        fetch_all(args.repo, args.out, token, args.per_page, args.state, args.max_pages)


if __name__ == "__main__":
    main()
