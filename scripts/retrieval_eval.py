#!/usr/bin/env python3
"""
T3 近重复检索评测：BM25（词法）vs 稠密向量（语义），同一套 ground truth。

任务
    给定一条新 issue，从「它创建之前的所有 issue」里找出与之重复的历史条目。

Ground truth
    近重复簇（同 ADR-0001）。簇内最晚一条当 query，更早的成员是正确答案。

为什么要两种方法
    ground truth 本身是用 Jaccard 聚类出来的（词法）。只测 BM25 等于同族互证。
    加入 embedding（另一族）才能看出：聚类结果是否在语义上也自洽，
    以及两种检索谁更强。这是跨方法一致性检验。

依赖
    numpy（切分/聚类本身不需要，但向量检索需要）

用法
    python scripts/retrieval_eval.py --method both --topk 5
    python scripts/retrieval_eval.py --method bm25      # 不需要 API key
"""

import argparse
import collections
import hashlib
import json
import math
import os
import re
import sys
import time
import urllib.error
import urllib.request

STOP = set(
    "the a an and or of to in for on with is are was were be been it this that "
    "i we you he she they my our your its not no do does did can could would "
    "should will shall may might must have has had if then than as at by from "
    "so such any all some more most other into out up down over under again "
    "when where why how what which who whom whose there here".split()
)


def load_jsonl(path):
    rows = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def tokens(text):
    text = (text or "").lower()
    ts = [t for t in re.findall(r"[a-z][a-z0-9_]{1,}", text) if t not in STOP]
    ts += re.findall(r"[\u4e00-\u9fff]", text)
    return ts


def jaccard(a, b):
    if not a or not b:
        return 0.0
    inter = len(a & b)
    return inter / len(a | b) if inter else 0.0


def build_clusters(titles, bodies, min_ts=0.7, pair_t=0.4, pair_b=0.3):
    title_sets = [set(tokens(t)) for t in titles]
    body_sets = [set(tokens(b[:2500])) for b in bodies]
    inv = collections.defaultdict(list)
    for i, ts in enumerate(title_sets):
        for t in ts:
            inv[t].append(i)
    for i, ts in enumerate(body_sets):
        for t in ts:
            inv[t].append(i)
    cands = set()
    for t, ids in inv.items():
        ids = sorted(set(ids))
        if len(ids) < 2 or len(ids) > 120:
            continue
        for a in range(len(ids)):
            for b in range(a + 1, len(ids)):
                cands.add((ids[a], ids[b]))
    parent = list(range(len(titles)))

    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    for a, b in cands:
        ts = jaccard(title_sets[a], title_sets[b])
        bs = jaccard(body_sets[a], body_sets[b])
        if ts >= min_ts or (ts >= pair_t and bs >= pair_b):
            ra, rb = find(a), find(b)
            if ra != rb:
                parent[rb] = ra
    groups = collections.defaultdict(list)
    for i in range(len(titles)):
        groups[find(i)].append(i)
    return list(groups.values())


def embed_texts(texts, key, model, cache_path, batch=10):
    import numpy as np

    if os.path.exists(cache_path):
        print(f"[cache] {cache_path}")
        return np.load(cache_path)["emb"]

    url = "https://dashscope.aliyuncs.com/compatible-mode/v1/embeddings"
    out = []
    for i in range(0, len(texts), batch):
        chunk = [t[:6000] if t else "(empty)" for t in texts[i : i + batch]]
        body = json.dumps({"model": model, "input": chunk}).encode("utf-8")
        req = urllib.request.Request(
            url,
            data=body,
            headers={"Content-Type": "application/json", "Authorization": "Bearer " + key},
            method="POST",
        )
        backoff = 2
        data = None
        for _ in range(5):
            try:
                with urllib.request.urlopen(req, timeout=90) as r:
                    data = json.loads(r.read().decode("utf-8"))
                break
            except urllib.error.HTTPError as e:
                if e.code in (429, 500, 502, 503, 504):
                    time.sleep(backoff)
                    backoff = min(backoff * 2, 60)
                    continue
                raise
            except OSError:
                time.sleep(backoff)
                backoff = min(backoff * 2, 60)
        if data is None:
            raise RuntimeError("embedding 重试耗尽")
        items = sorted(data["data"], key=lambda x: x["index"])
        out.extend([it["embedding"] for it in items])
        if (i // batch + 1) % 20 == 0:
            print(f"  [embed {i + len(chunk)}/{len(texts)}]")

    arr = np.array(out, dtype="float32")
    # L2 归一化，之后点积即余弦
    norms = np.linalg.norm(arr, axis=1, keepdims=True)
    norms[norms == 0] = 1.0
    arr = arr / norms
    os.makedirs(os.path.dirname(cache_path) or ".", exist_ok=True)
    np.savez_compressed(cache_path, emb=arr)
    return arr


def evaluate(rows, queries, topk, rank_fn, name):
    hits = []
    for q in queries:
        ranked = rank_fn(q)
        gold = q["gold"]
        rank = next((i + 1 for i, d in enumerate(ranked[:topk]) if d in gold), None)
        hits.append({"q": q["q"], "rank": rank, "n": q["n"], "gold": sorted(gold),
                     "hits": ranked[:topk], "all": ranked[:50]})
    n = len(hits)
    r1 = sum(1 for h in hits if h["rank"] == 1) / n
    r3 = sum(1 for h in hits if h["rank"] and h["rank"] <= 3) / n
    rk = sum(1 for h in hits if h["rank"] and h["rank"] <= topk) / n
    mrr = sum(1.0 / h["rank"] for h in hits if h["rank"]) / n
    rand = sum(min(topk, h["n"]) / max(h["n"], 1) for h in hits) / n
    return {"name": name, "n": n, "r1": r1, "r3": r3, "rk": rk, "mrr": mrr,
            "rand": rand, "hits": hits}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--in", dest="inp", default="data/issues.jsonl")
    ap.add_argument("--method", choices=["bm25", "dense", "both"], default="both")
    ap.add_argument("--topk", type=int, default=5)
    ap.add_argument("--k1", type=float, default=1.5)
    ap.add_argument("--b", type=float, default=0.75)
    ap.add_argument("--model", default="text-embedding-v4")
    ap.add_argument("--out", default="reports/retrieval.md")
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    rows = [r for r in load_jsonl(args.inp) if r.get("created_at")]
    rows.sort(key=lambda r: r["created_at"])
    print(f"[info] 文档 {len(rows)}")

    clusters = build_clusters(
        [r.get("title", "") for r in rows], [r.get("body", "") for r in rows]
    )
    multi = [c for c in clusters if len(c) >= 2]
    queries = []
    for cl in multi:
        cl = sorted(cl, key=lambda i: rows[i]["created_at"])
        queries.append({"q": cl[-1], "gold": set(cl[:-1])})
    queries.sort(key=lambda x: rows[x["q"]]["created_at"])
    print(f"[info] 簇 {len(clusters)}，多成员 {len(multi)}，query {len(queries)}")

    results = []

    if args.method in ("bm25", "both"):
        doc_tokens = [
            tokens((r.get("title", "") + " " + (r.get("body") or "")[:3000])) for r in rows
        ]
        lengths = [len(t) for t in doc_tokens]
        postings = collections.defaultdict(list)
        df = collections.Counter()
        state = {"N": 0, "total": 0}
        ptr = 0

        def add_doc(i):
            tf = collections.Counter(doc_tokens[i])
            for t, c in tf.items():
                postings[t].append((i, c))
                df[t] += 1
            state["total"] += lengths[i]
            state["N"] += 1

        def rank_bm25(q):
            qidx = q["q"]
            qtime = rows[qidx]["created_at"]
            nonlocal ptr
            while ptr < len(rows) and rows[ptr]["created_at"] < qtime:
                add_doc(ptr)
                ptr += 1
            N = state["N"]
            if N == 0:
                q["n"] = 0
                return []
            avgdl = state["total"] / N
            qt = set(tokens(rows[qidx].get("title", "") + " " + (rows[qidx].get("body") or "")[:3000]))
            scores = collections.defaultdict(float)
            for t in qt:
                plist = postings.get(t)
                if not plist:
                    continue
                idf = math.log(1 + (N - df[t] + 0.5) / (df[t] + 0.5))
                for d, tf in plist:
                    dl = lengths[d]
                    scores[d] += idf * tf * (args.k1 + 1) / (
                        tf + args.k1 * (1 - args.b + args.b * dl / avgdl)
                    )
            q["n"] = N
            return [d for d, _ in sorted(scores.items(), key=lambda x: -x[1])[:50]]

        results.append(evaluate(rows, queries, args.topk, rank_bm25, "BM25（词法）"))

    if args.method in ("dense", "both"):
        try:
            import numpy as np  # noqa: F401
        except ImportError:
            print("[skip] 没有 numpy，跳过 dense", file=sys.stderr)
        else:
            key = os.environ.get("QWEN_API_KEY")
            if not key:
                print("[skip] 缺 QWEN_API_KEY，跳过 dense", file=sys.stderr)
            else:
                texts = [
                    (r.get("title", "") + "\n" + (r.get("body") or "")[:2000]) for r in rows
                ]
                tag = hashlib.md5(
                    ("|".join(t[:80] for t in texts[:50]) + args.model).encode()
                ).hexdigest()[:8]
                cache = f"data/emb_{tag}.npz"
                import numpy as np

                emb = embed_texts(texts, key, args.model, cache)
                times = [r["created_at"] for r in rows]

                def rank_dense(q):
                    qidx = q["q"]
                    qtime = times[qidx]
                    mask = np.array([t < qtime for t in times])
                    q["n"] = int(mask.sum())
                    if q["n"] == 0:
                        return []
                    sims = emb[mask] @ emb[qidx]
                    idx = np.argsort(-sims)[:50]
                    sub = np.nonzero(mask)[0]
                    return [int(sub[i]) for i in idx]

                results.append(
                    evaluate(rows, queries, args.topk, rank_dense, f"稠密向量（{args.model}）")
                )

    # 混合检索：Reciprocal Rank Fusion，k=60 固定，不调参
    if len(results) == 2:
        A, B = results
        K = 60
        fused = []
        for ha, hb in zip(A["hits"], B["hits"]):
            scores = collections.defaultdict(float)
            for r, d in enumerate(ha["all"], 1):
                scores[d] += 1.0 / (K + r)
            for r, d in enumerate(hb["all"], 1):
                scores[d] += 1.0 / (K + r)
            ranked = [d for d, _ in sorted(scores.items(), key=lambda x: -x[1])[: args.topk]]
            gold = set(ha["gold"])
            rank = next((i + 1 for i, d in enumerate(ranked) if d in gold), None)
            fused.append({"q": ha["q"], "rank": rank, "n": ha["n"],
                          "gold": ha["gold"], "hits": ranked, "all": ranked})
        n = len(fused)
        results.append({
            "name": "混合（RRF，无调参）",
            "n": n,
            "r1": sum(1 for h in fused if h["rank"] == 1) / n,
            "r3": sum(1 for h in fused if h["rank"] and h["rank"] <= 3) / n,
            "rk": sum(1 for h in fused if h["rank"] and h["rank"] <= args.topk) / n,
            "mrr": sum(1.0 / h["rank"] for h in fused if h["rank"]) / n,
            "rand": A["rand"],
            "hits": fused,
        })

    # 报告
    out = []
    out.append(f"# 近重复检索评测（top-{args.topk}）\n")
    out.append(f"- 语料：**{len(rows)}** 条 issue")
    out.append(f"- 近重复簇：**{len(multi)}** 组")
    out.append(f"- query：**{len(queries)}** 条")
    out.append("")
    out.append("## 方法对比\n")
    out.append("| 方法 | Recall@1 | Recall@3 | Recall@%d | MRR | 随机基线 | 倍数 |" % args.topk)
    out.append("| --- | --- | --- | --- | --- | --- | --- |")
    for r in results:
        out.append(
            f"| {r['name']} | {r['r1']:.4f} | {r['r3']:.4f} | **{r['rk']:.4f}** | "
            f"**{r['mrr']:.4f}** | {r['rand']:.4f} | {r['rk']/max(r['rand'],1e-9):.0f}× |"
        )
    out.append("")
    if len(results) >= 2:
        base = results[0]
        out.append("## 相对 BM25 的差值\n")
        out.append("| 方法 | ΔRecall@%d | ΔMRR |" % args.topk)
        out.append("| --- | --- | --- |")
        for r in results[1:]:
            out.append(
                f"| {r['name']} | {r['rk']-base['rk']:+.4f} | {r['mrr']-base['mrr']:+.4f} |"
            )
        out.append("")
        best = max(results, key=lambda x: x["mrr"])
        out.append(f"> 按 MRR 最好的是 **{best['name']}**（{best['mrr']:.4f}）。")
        out.append("")
    out.append("## 重要局限\n")
    out.append(
        "> **ground truth 是用 Jaccard（词法）聚类出来的**，所以 BM25 的高分有一部分是"
        "「同族方法互相验证」。这正是要加入稠密向量的原因：如果另一种族的方法"
        "也能找回大部分簇，说明聚类结果在语义上自洽，而不只是词面重合。"
    )
    out.append("")
    out.append("> 另外，118 条 query 只占全部 3027 条的 3.9%，样本偏少，")
    out.append("> 结论应表述为「在已发现的 118 组近重复上」而非「所有重复 issue」。")

    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))
    print("\n".join(out))


if __name__ == "__main__":
    main()
