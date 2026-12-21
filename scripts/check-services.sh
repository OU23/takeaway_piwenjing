#!/usr/bin/env bash
# 一键检查当前所有服务实例状态。
# 用途：收到后台实例 exit 127 通知时，先跑本脚本确认「当前实例是否正常」，
#      而不是去追查已被替换的旧进程。旧实例终止属预期内，忽略即可。
#
# 用法： bash scripts/check-services.sh

cd "$(dirname "$0")/.." || exit 1

PASS=0
FAIL=0

# 端口监听检查
echo "========== 端口监听 =========="
for p in 3306 6379 8090 9000 5173 8081 8086 8082 9002; do
  if netstat -ano 2>/dev/null | grep -E ":${p}[[:space:]]" | grep -qi listening; then
    printf "  %-6s LISTENING\n" "$p"
    PASS=$((PASS+1))
  else
    printf "  %-6s 未监听\n" "$p"
    FAIL=$((FAIL+1))
  fi
done

# HTTP 入口检查
echo "========== HTTP 入口 =========="
check_url() {
  local label="$1" url="$2"
  local code
  code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$url")
  if [ "$code" = "200" ] || [ "$code" = "302" ]; then
    printf "  %-26s %s\n" "$label" "$code"
    PASS=$((PASS+1))
  else
    printf "  %-26s %s\n" "$label" "$code"
    FAIL=$((FAIL+1))
  fi
}
check_url "后端 /shops"     "http://127.0.0.1:8090/api/v1/shops"
check_url "后端 /home"      "http://127.0.0.1:8090/api/v1/home"
check_url "考试 /questions"  "http://127.0.0.1:8090/api/v1/exam/questions"
check_url "OAuth 渠道"       "http://127.0.0.1:8090/api/v1/auth/oauth/providers"
check_url "网关 /health"     "http://127.0.0.1:9000/health"
check_url "用户端 5173"      "http://127.0.0.1:5173/"
check_url "运营后台 8081"    "http://127.0.0.1:8081/admin/"
check_url "MinIO 健康"       "http://127.0.0.1:9002/minio/health/live"

echo "========== 结论 =========="
if [ "$FAIL" -eq 0 ]; then
  echo "当前实例全部正常（${PASS} 项通过）。旧实例终止通知可忽略。"
else
  echo "有 ${FAIL} 项异常、${PASS} 项正常，需检查对应服务。"
fi
exit 0
