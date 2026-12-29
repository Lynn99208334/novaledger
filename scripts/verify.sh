#!/usr/bin/env bash
# 用法：scripts/verify.sh                完整測試
#       scripts/verify.sh CardServiceTest  只跑指定測試（可用逗號或萬用字元）
# 完整輸出寫進 scripts/logs/，畫面只印結果摘要。
set -uo pipefail
cd "$(dirname "$0")/.."
export PATH="$PATH:$HOME/.orbstack/bin"

args=(mvn -B clean test -Dskip.npm=true)
[ $# -gt 0 ] && args+=("-Dtest=$1" -Dsurefire.failIfNoSpecifiedTests=false)

mkdir -p scripts/logs
log="scripts/logs/verify-$(date +%Y%m%d-%H%M%S).log"
compose=(docker compose -f docker-compose.test.yml)
trap '"${compose[@]}" down >/dev/null 2>&1' EXIT

start=$SECONDS
"${compose[@]}" run --rm -T mvn "${args[@]}" >"$log" 2>&1
status=$?

grep -E 'Tests run: [0-9]+, Failures: [0-9]+, Errors: [0-9]+, Skipped: [0-9]+$' "$log"
grep -E 'BUILD (SUCCESS|FAILURE)' "$log"
[ $status -ne 0 ] && grep -E '^\[ERROR\]|FAIL|[Ee]rror response' "$log" | head -30
echo "exit=$status 耗時=$((SECONDS - start))s log=$log"
exit $status
