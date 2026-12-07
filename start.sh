#!/usr/bin/env bash
# Issue 分诊服务一键启动（Linux / macOS）
#
#   ./start.sh              # 起服务
#   ./start.sh --eval       # 跑离线评测
#   ./start.sh --eval 5     # 只跑前 5 条
#   ./start.sh --rebuild    # 强制重新打包
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SVC="$ROOT/service"
JAR="$SVC/target/triage-service-0.1.0.jar"

MODE="serve"
LIMIT=0
REBUILD=0
SKIP_BUILD=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --eval) MODE="eval"; shift ;;
    --rebuild) REBUILD=1; shift ;;
    --skip-build) SKIP_BUILD=1; shift ;;
    [0-9]*) LIMIT="$1"; shift ;;
    *) echo "未知参数: $1"; exit 1 ;;
  esac
done

step() { printf '\033[36m==> %s\033[0m\n' "$1"; }
ok()   { printf '\033[32m    %s\033[0m\n' "$1"; }
warn() { printf '\033[33m    ! %s\033[0m\n' "$1"; }
die()  { printf '\033[31m    x %s\033[0m\n' "$1"; exit 1; }

# 1. JDK
step "检查 JDK"
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]]; then
  JAVA="$JAVA_HOME/bin/java"
elif command -v java >/dev/null 2>&1; then
  JAVA="$(command -v java)"
else
  die "找不到 java，请安装 JDK 21+"
fi
ok "$("$JAVA" -version 2>&1 | head -1)"

# 2. .env
step "加载配置"
if [[ -f "$ROOT/.env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source "$ROOT/.env"
  set +a
  ok ".env 已加载"
else
  warn "没有 .env"
fi
if [[ -z "${TRIAGE_LLM_API_KEY:-}" && -n "${DEEPSEEK_API_KEY:-}" ]]; then
  TRIAGE_LLM_API_KEY="$DEEPSEEK_API_KEY"
fi
if [[ -z "${TRIAGE_LLM_API_KEY:-}" ]]; then
  warn "没有 TRIAGE_LLM_API_KEY，/api/triage 会失败"
else
  ok "API key 已就绪"
fi

# 3. 数据
step "检查数据文件"
[[ -f "$ROOT/data/issues.jsonl" ]] || die "缺少 data/issues.jsonl，先跑 fetch_issues.py"
[[ -f "$ROOT/data/fewshot_v1.jsonl" ]] || die "缺少 data/fewshot_v1.jsonl，先跑 run_all.py --only dataset"
export TRIAGE_ISSUES="$ROOT/data/issues.jsonl"
export TRIAGE_FEWSHOT="$ROOT/data/fewshot_v1.jsonl"
export TRIAGE_EVAL="$ROOT/data/split_type_test_nonempty.jsonl"
ok "数据就绪"

# 4. 打包
if [[ "$SKIP_BUILD" -eq 0 ]]; then
  step "检查构建"
  NEED=0
  [[ "$REBUILD" -eq 1 || ! -f "$JAR" ]] && NEED=1
  if [[ "$NEED" -eq 0 ]]; then
    if find "$SVC/src" -newer "$JAR" -type f | head -1 | grep -q .; then
      NEED=1; ok "源码有更新"
    fi
  fi
  if [[ "$NEED" -eq 1 ]]; then
    command -v mvn >/dev/null 2>&1 || die "找不到 mvn，或用 --skip-build"
    (cd "$SVC" && mvn -B -q -DskipTests package)
    ok "打包完成"
  else
    ok "jar 已是最新"
  fi
fi

# 5. 启动
cd "$SVC"
if [[ "$MODE" == "eval" ]]; then
  step "运行离线评测"
  if [[ "$LIMIT" -gt 0 ]]; then
    exec "$JAVA" -jar "$JAR" --spring.profiles.active=eval --limit="$LIMIT"
  else
    exec "$JAVA" -jar "$JAR" --spring.profiles.active=eval
  fi
else
  echo ""
  echo "  分诊服务：  http://localhost:8080"
  echo "    POST  /api/triage"
  echo "    GET   /api/similar?q=ollama%20timeout&k=3"
  echo "    GET   /api/stats"
  echo "    GET   /actuator/health"
  echo ""
  exec "$JAVA" -jar "$JAR" --server.port=8080
fi
