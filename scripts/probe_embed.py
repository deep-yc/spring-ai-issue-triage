#!/usr/bin/env python3
"""探测 DashScope 可用的 embedding 模型名。"""

import json
import os
import sys
import urllib.error
import urllib.request

CANDIDATES = [
    "text-embedding-v4",
    "text-embedding-v3",
    "text-embedding-v2",
    "text-embedding-v1",
]


def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass
    key = os.environ.get("QWEN_API_KEY")
    if not key:
        print("缺少 QWEN_API_KEY")
        return
    base = "https://dashscope.aliyuncs.com/compatible-mode/v1/embeddings"
    for model in CANDIDATES:
        body = json.dumps({"model": model, "input": ["hello world"]}).encode("utf-8")
        req = urllib.request.Request(
            base,
            data=body,
            headers={"Content-Type": "application/json", "Authorization": "Bearer " + key},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                d = json.loads(r.read().decode("utf-8"))
                dim = len(d["data"][0]["embedding"])
                print(f"{model}: OK dim={dim}")
        except urllib.error.HTTPError as e:
            payload = ""
            try:
                payload = e.read().decode("utf-8")[:220]
            except Exception:
                pass
            print(f"{model}: HTTP {e.code} {payload}")
        except Exception as e:  # noqa: BLE001
            print(f"{model}: ERR {type(e).__name__} {e}")


if __name__ == "__main__":
    main()
