#!/usr/bin/env python3
"""
跑 LLM few-shot 基线：读池做示例、对测试集逐条预测、输出 pred.jsonl。

零依赖（urllib）。支持任何 OpenAI 兼容端点（DeepSeek / OpenAI / Moonshot / 本地 vLLM）。

用法
    # 冒烟：只跑 10 条，验证 key 和解析逻辑
    $env:DEEPSEEK_API_KEY = "sk-..."
    python scripts/run_baseline.py --fewshot 12 --limit 10

    # 全量
    python scripts/run_baseline.py --fewshot 12

环境变量
    LLM_BASE_URL   默认 https://api.deepseek.com/v1
    LLM_MODEL      默认 deepseek-chat
    DEEPSEEK_API_KEY / OPENAI_API_KEY / LLM_API_KEY

产出
    reports/pred_type_baseline.jsonl    {"number":..,"pred":..,"raw":..}
    reports/run_baseline_stats.md       调用统计（条数、失败数、token、预估成本）

注意
    - 解析失败不丢样本，记 pred="__parse_error__"，score.py 会把它算错
    - 每条请求独立，无上下文；这样评测才是可复现的
"""

import argparse
import collections
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.request

LABELS = ["bug", "enhancement", "documentation", "question"]

LABEL_DESC = {
    "bug": "Something is broken or behaves incorrectly. Has a defect, wrong behavior, exception, NPE.",
    "enhancement": "New feature or improvement request. 'Add support for X', 'Allow Y', 'Improve Z'.",
    "documentation": "Docs, Javadoc, typos, examples, migration guides are wrong or missing.",
    "question": "Asking how to use something. No defect claimed, no feature requested.",
}

SYSTEM_V1 = """You are triaging issues in the spring-projects/spring-ai repository.
Classify each issue into exactly ONE of these four categories:

- bug: {bug}
- enhancement: {enhancement}
- documentation: {documentation}
- question: {question}

Rules:
- A user asking "how do I..." is question, NOT bug.
- "It doesn't work" without a defect claim is question.
- Add/allow/improve requests are enhancement, even if worded as a complaint.
- Reply with JSON only: {{"label": "<one of the four>"}}"""

SYSTEM_V2 = """You are triaging issues in the spring-projects/spring-ai repository.

Before choosing a label, answer this question:
  Does the issue body describe a CONCRETE existing defect?
  A concrete defect = a specific observable wrong behaviour: an exception or
  stack trace, a wrong numeric result, a crash, "expected A but got B", a
  regression tied to a version, or data loss.
  A vague complaint ("doesn't work", "broken", "not working", "confusing",
  "should be") with no observable detail does NOT count as a concrete defect.

Then assign exactly ONE label:

- bug: the issue reports a CONCRETE existing defect, and the fix corrects
  behaviour that is already wrong.
- enhancement: the issue asks for a capability that does not exist yet
  ("add support for", "make X configurable", "allow Y", "introduce Z",
  "use ... instead"). Issues whose TITLE is imperative (Use / Make / Add /
  Introduce / Validate / Remove / Support / Allow) default to enhancement,
  unless the body shows a concrete defect.
- documentation: the problem is in docs, Javadoc, examples, typos or migration notes.
- question: the author asks how to do something; no defect reported and no
  capability requested.

Reply with JSON only: {{"label": "<one of the four>"}}"""

PROMPTS = {1: SYSTEM_V1, 2: SYSTEM_V2}

MODULE_LABELS = [
    "other", "mcp", "tool calling", "vector store", "chat memory",
    "model client", "configuration", "embedding", "observability",
    "chat client", "options",
]

SYSTEM_MODULE = """You are triaging issues in the spring-projects/spring-ai repository.
Assign each issue to exactly ONE functional module:

- mcp: Model Context Protocol integration (MCP client/server, transports, annotations)
- tool calling: function / tool calling support (ToolCallback, tool execution)
- vector store: vector database integrations (pgvector, redis, milvus, qdrant, weaviate, ...)
- chat memory: conversation memory and history (ChatMemory, sessions)
- model client: provider-specific chat model clients (OpenAiChatModel, BedrockChatModel, ...)
- configuration: auto-configuration, properties, starters
- embedding: embedding model support
- observability: metrics, tracing, actuator
- chat client: the ChatClient fluent API and its advisors
- options: per-provider options / configuration classes (ChatOptions, ...)
- other: none of the above

Judge by the concrete classes and APIs named in the issue, not by the reporter's wording.
If the issue mentions a specific vector database or a specific provider SDK's chat model,
prefer "vector store" or "model client" over "other".

Reply with JSON only: {"label": "<one of the list above>"}"""

TASK_LABELS = {"type": LABELS, "module": MODULE_LABELS}

SYSTEM_MODULE_V2 = """You are triaging issues in the spring-projects/spring-ai repository.
Assign each issue to exactly ONE functional module.

Step 1 — look for a concrete module signal.
  Does the title or body NAME something specific that belongs to one of the
  modules below? Examples of a concrete signal: a class name, a package path,
  a configuration property, a provider SDK, a database product, an API method.
  If there is NO such concrete signal, the answer is "other". Do not guess.

Step 2 — only if Step 1 found a concrete signal, pick the module:
- mcp: Model Context Protocol (MCP client/server, transports, MCP annotations)
- tool calling: function / tool calling support (ToolCallback, tool execution)
- vector store: vector database integrations (pgvector, redis, milvus, qdrant, weaviate)
- chat memory: conversation memory and history (ChatMemory, sessions)
- model client: provider-specific chat model clients (OpenAiChatModel, BedrockChatModel, ...)
- configuration: auto-configuration, properties, starters
- embedding: embedding model support
- observability: metrics, tracing, actuator
- chat client: the ChatClient fluent API and its advisors
- options: per-provider options / configuration classes (ChatOptions, ...)

Rules:
- "other" is a valid and COMMON answer: roughly a quarter of issues are "other".
- If two modules both look plausible and neither is named explicitly, answer "other".
- Do not infer the module from the reporter's tone, or from where the feature
  "ought to" live. Only from what is explicitly named.

Reply with JSON only: {"label": "<one of the list above>"}"""

MODULE_PROMPTS = {1: SYSTEM_MODULE, 2: SYSTEM_MODULE_V2}


def load_jsonl(path):
    rows = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def stratify(pool, k, seed):
    """按类别轮转取样，保证示例里四类都有。"""
    by = collections.defaultdict(list)
    for r in pool:
        by[r["label"]].append(r)
    rng = random.Random(seed)
    for v in by.values():
        rng.shuffle(v)
    picks, i = [], 0
    while len(picks) < k:
        added = False
        for lab in sorted(by):
            if i < len(by[lab]) and len(picks) < k:
                picks.append(by[lab][i])
                added = True
        if not added:
            break
        i += 1
    return picks


def clip(text, n):
    text = (text or "").strip()
    return text if len(text) <= n else text[:n] + "\n...[truncated]"


def build_messages(examples, item, system):
    shots = []
    for ex in examples:
        shots.append(
            f"### Issue #{ex['number']}\nTitle: {ex['title']}\n"
            f"Body: {clip(ex.get('body', ''), 600)}\n"
            f"Answer: {json.dumps({'label': ex['label']})}"
        )
    messages = [
        {
            "role": "system",
            "content": system,
        },
        {
            "role": "user",
            "content": "Here are labelled examples:\n\n"
            + "\n\n".join(shots)
            + f"\n\n### Issue #{item['number']} (classify this one)\n"
            f"Title: {item['title']}\nBody: {clip(item.get('body', ''), 1500)}\n\n"
            "Reply with JSON only.",
        },
    ]
    return messages


def call_api(base, key, model, messages, timeout=90):
    body = json.dumps(
        {
            "model": model,
            "messages": messages,
            "temperature": 0,
            "max_tokens": 64,
            "response_format": {"type": "json_object"},
        }
    ).encode("utf-8")
    req = urllib.request.Request(
        base.rstrip("/") + "/chat/completions",
        data=body,
        headers={
            "Content-Type": "application/json",
            "Authorization": "Bearer " + key,
        },
        method="POST",
    )
    backoff = 2
    for attempt in range(6):
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            if e.code in (429, 500, 502, 503, 504):
                time.sleep(backoff)
                backoff = min(backoff * 2, 60)
                continue
            raise
        except urllib.error.URLError:
            time.sleep(backoff)
            backoff = min(backoff * 2, 60)
    raise RuntimeError("API 重试耗尽")


def parse_label(text, labels):
    raw = (text or "").strip()
    fence = re.search(r"\{.*\}", raw, re.S)
    cand = fence.group(0) if fence else raw
    try:
        obj = json.loads(cand)
        lab = str(obj.get("label", "")).strip().lower()
        if lab in labels:
            return lab
    except Exception:
        pass
    low = raw.lower()
    # 先匹配带空格的标签（tool calling / vector store / ...），再匹配单词
    for lab in sorted(labels, key=len, reverse=True):
        if " " in lab:
            if lab in low:
                return lab
        elif re.search(r"\b" + re.escape(lab) + r"\b", low):
            return lab
    return "__parse_error__"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--pool", default="data/split_type_temporal_pool.jsonl")
    ap.add_argument("--test", default="data/split_type_temporal_temporal.jsonl")
    ap.add_argument("--task", choices=["type", "module"], default="type")
    ap.add_argument("--out", default="")
    ap.add_argument(
        "--prompt-version", type=int, choices=[1, 2], default=2,
        help="1=按标题语气判（基线） 2=先判有无具体缺陷再定类"
    )
    ap.add_argument("--fewshot", type=int, default=12)
    ap.add_argument("--limit", type=int, default=0, help="只跑前 N 条，用于冒烟")
    ap.add_argument("--seed", type=int, default=42)
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    base = os.environ.get("LLM_BASE_URL", "https://api.deepseek.com/v1")
    model = os.environ.get("LLM_MODEL", "deepseek-chat")
    key = (
        os.environ.get("DEEPSEEK_API_KEY")
        or os.environ.get("OPENAI_API_KEY")
        or os.environ.get("LLM_API_KEY")
    )
    if not key:
        print("缺少 API key：设 DEEPSEEK_API_KEY / OPENAI_API_KEY / LLM_API_KEY", file=sys.stderr)
        sys.exit(2)

    pool = load_jsonl(args.pool)
    test = load_jsonl(args.test)
    if args.limit:
        test = test[: args.limit]

    if args.task == "module":
        labels = MODULE_LABELS
        system = MODULE_PROMPTS[args.prompt_version]
    else:
        labels = LABELS
        system = PROMPTS[args.prompt_version].format(**LABEL_DESC)
    if not args.out:
        tag = "module" if args.task == "module" else f"type_v{args.prompt_version}"
        args.out = f"reports/pred_{tag}_baseline.jsonl"

    examples = stratify(pool, args.fewshot, args.seed)
    print(
        f"[info] base={base} model={model} prompt=v{args.prompt_version} "
        f"fewshot={len(examples)} test={len(test)}"
    )

    dist = collections.Counter(ex["label"] for ex in examples)
    print(f"[info] fewshot 类别分布: {dict(dist)}")

    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    ok = fail = 0
    tok_in = tok_out = 0
    parse_err = 0

    with open(args.out, "w", encoding="utf-8") as fh:
        for idx, item in enumerate(test, 1):
            try:
                resp = call_api(base, key, model, build_messages(examples, item, system))
                raw = resp["choices"][0]["message"]["content"]
                usage = resp.get("usage") or {}
                tok_in += usage.get("prompt_tokens", 0)
                tok_out += usage.get("completion_tokens", 0)
                pred = parse_label(raw, labels)
                if pred == "__parse_error__":
                    parse_err += 1
                ok += 1
            except Exception as e:  # noqa: BLE001
                raw, pred = f"__error__: {e}", "__error__"
                fail += 1

            fh.write(
                json.dumps(
                    {"number": item["number"], "pred": pred, "raw": raw},
                    ensure_ascii=False,
                )
                + "\n"
            )
            fh.flush()
            if idx % 20 == 0:
                print(f"[{idx}/{len(test)}] ok={ok} fail={fail} parse_err={parse_err}")

    per_call = (tok_in + tok_out) / max(ok, 1)
    out = [
        "# 基线运行统计\n",
        f"- 端点：`{base}`  模型：`{model}`",
        f"- few-shot 示例：**{len(examples)}** 条（类别分布 {dict(dist)}）",
        f"- 测试条数：**{len(test)}**  成功 **{ok}**  失败 **{fail}**  解析失败 **{parse_err}**",
        f"- token：输入 **{tok_in}** / 输出 **{tok_out}**，平均 **{per_call:.0f}** token/条",
        "",
        "## 下一步\n",
        "```bash",
        f"python scripts/score.py --gold {args.test} --pred {args.out} "
        f"--out reports/score_type_baseline.md",
        "```",
        "",
        "> 把这份 score 报告和 majority 基线（acc 0.6118 / macro-F1 0.1898）放在一起看。",
        "> **只有 macro-F1 明显超过 0.19 才算模型真的学到了东西。**",
    ]
    stats_path = "reports/run_baseline_stats.md"
    with open(stats_path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))
    print("\n".join(out))


if __name__ == "__main__":
    main()
