#!/usr/bin/env python3
"""探测某个 OpenAI 兼容端点是否可用，并打印原始报错。

用法
    python scripts/probe.py <name>
    python scripts/probe.py qwen glm kimi openai
"""

import json
import os
import sys
import urllib.error
import urllib.request

from adjudicate import PROVIDERS


def main():
    names = sys.argv[1:] or list(PROVIDERS)
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    for name in names:
        cfg = PROVIDERS.get(name)
        if not cfg:
            print(f"[{name}] 未知 provider")
            continue
        key = os.environ.get(cfg["key_env"])
        if not key:
            print(f"[{name}] 缺少 {cfg['key_env']}")
            continue
        base = os.environ.get(name.upper() + "_BASE_URL", cfg["base"])
        model = os.environ.get(name.upper() + "_MODEL", cfg["model"])
        body = json.dumps(
            {
                "model": model,
                "messages": [{"role": "user", "content": "Reply with the single word OK."}],
                "temperature": 0,
                "max_tokens": 20,
            }
        ).encode("utf-8")
        req = urllib.request.Request(
            base.rstrip("/") + "/chat/completions",
            data=body,
            headers={"Content-Type": "application/json", "Authorization": "Bearer " + key},
            method="POST",
        )
        print(f"\n=== {name} base={base} model={model} ===")
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                d = json.loads(r.read().decode("utf-8"))
                print("OK ->", json.dumps(d, ensure_ascii=False)[:400])
        except urllib.error.HTTPError as e:
            payload = ""
            try:
                payload = e.read().decode("utf-8")[:600]
            except Exception:
                pass
            print(f"HTTP {e.code} -> {payload}")
        except Exception as e:  # noqa: BLE001
            print(f"ERR {type(e).__name__}: {e}")


if __name__ == "__main__":
    main()
