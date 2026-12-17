#!/usr/bin/env bash
# 后端 API 冒烟测试：覆盖登录/用户/门店/购物车/订单试算/邀请/客服/找回/OAuth/后台。
# 用法：bash scripts/api-smoke.sh [baseUrl]
# 默认：http://127.0.0.1:8090/api/v1
# 注意：会写入少量测试数据（购物车条目、客服消息、反馈、邀请校验记录），脚本末尾会清理购物车。

set -u
BASE="${1:-http://127.0.0.1:8090/api/v1}"
TMP="${TMPDIR:-/tmp}/xg_api_smoke.$$.json"
cleanup() { python -c "import os,sys; p=sys.argv[1]; os.path.exists(p) and os.remove(p)" "$TMP" 2>/dev/null || true; }
trap cleanup EXIT

USER_TOKEN=''
ADMIN_TOKEN=''
PASS=0
FAIL=0

json_get() {
  python -c "
import sys, json, io
d = json.load(io.TextIOWrapper(sys.stdin.buffer, encoding='utf-8'))
keys = '$1'.split('.')
for k in keys:
    d = (d or {}).get(k) if isinstance(d, dict) else None
print(d if d is not None else '')
"
}

req() {
  local name="$1" method="$2" path="$3" data="${4:-}" auth="${5:-}"
  local code out
  if [ -n "$data" ]; then
    out=$(curl -sS --max-time 12 -X "$method" "$BASE$path" \
      -H 'Content-Type: application/json' ${auth:+-H "$auth"} -d "$data" -w '\n%{http_code}')
  else
    out=$(curl -sS --max-time 12 -X "$method" "$BASE$path" ${auth:+-H "$auth"} -w '\n%{http_code}')
  fi
  code=$(printf '%s' "$out" | tail -1)
  local body
  body=$(printf '%s' "$out" | sed '$d')
  printf '%s' "$body" > "$TMP"
  local biz
  biz=$(python -c "
import sys, json, io
try:
    d = json.load(io.TextIOWrapper(sys.stdin.buffer, encoding='utf-8'))
    print('code=%s msg=%s' % (d.get('code'), str(d.get('message',''))[:40]))
except Exception:
    print('non-json: ' + sys.stdin.read()[:80])
" < "$TMP")
  if [ "$code" = "200" ] && printf '%s' "$biz" | grep -q 'code=0'; then
    printf 'PASS  %-34s HTTP %s  %s\n' "$name" "$code" "$biz"
    PASS=$((PASS+1))
  else
    printf 'FAIL  %-34s HTTP %s  %s\n' "$name" "$code" "$biz"
    FAIL=$((FAIL+1))
  fi
}

echo "BASE=$BASE"
echo '========== 1. 认证 =========='
req '用户登录' POST /auth/login '{"account":"demo","password":"demo1234"}'
USER_TOKEN=$(python -c "
import sys, json, io
d = json.load(io.TextIOWrapper(sys.stdin.buffer, encoding='utf-8'))
print(d.get('data', {}).get('token', ''))
" < "$TMP")
AUTH="Authorization: Bearer $USER_TOKEN"
req '当前用户' GET /auth/me '' "$AUTH"
req '健康检查' GET /meta/dict

echo '========== 2. 门店与首页 =========='
req '门店列表' GET '/shops?sort=recommend'
req '门店详情(102)' GET /shops/102
req '首页聚合' GET /home

echo '========== 3. 购物车与订单试算 =========='
req '加入购物车' POST /cart/items '{"dishId":321,"quantity":1}' "$AUTH"
req '购物车列表' GET '/cart?shopId=102' '' "$AUTH"
req '订单试算(PICKUP)' POST /orders/preview '{"shopId":102,"fulfillType":"PICKUP"}' "$AUTH"
req '订单分组计数' GET /orders/group-count '' "$AUTH"
req '清空购物车' DELETE '/cart?shopId=102' '' "$AUTH"

echo '========== 4. 邀请有礼 =========='
req '邀请概览' GET /invite/summary '' "$AUTH"
INVITE_CODE=$(python -c "
import sys, json, io
d = json.load(io.TextIOWrapper(sys.stdin.buffer, encoding='utf-8'))
print(d.get('data', {}).get('code', ''))
" < "$TMP")
req '邀请码校验' GET "/invite/validate?code=$INVITE_CODE"
req '邀请关系' GET '/invite/relations?status=ALL&pageNum=1&pageSize=5' '' "$AUTH"
req '奖励明细' GET '/invite/rewards?status=ALL' '' "$AUTH"
req '阶梯进度' GET /invite/milestones '' "$AUTH"
req '邀请排行' GET '/invite/ranking?limit=5' '' "$AUTH"

echo '========== 5. 客服与帮助 =========='
req 'FAQ 列表' GET '/help/faqs?pageNum=1&pageSize=5'
req '客服会话' GET /cs/conversation '' "$AUTH"
req '发送客服消息' POST /cs/messages '{"content":"冒烟测试：请忽略"}' "$AUTH"
req '拉取客服消息' GET /cs/messages '' "$AUTH"
req '提交反馈' POST /feedback '{"type":"OTHER","content":"冒烟测试：请忽略"}' "$AUTH"
req '我的反馈' GET /feedback/mine '' "$AUTH"

echo '========== 6. 找回账号（只查不重置）=========='
req '发送验证码' POST /auth/sms/code '{"phone":"13800001111"}'
req '找回查询' POST /auth/recover/lookup '{"phone":"13800001111","code":"8888"}'

echo '========== 7. 第三方登录框架 =========='
req 'OAuth 渠道列表' GET /auth/oauth/providers

echo '========== 8. 运营后台 =========='
req '后台登录' POST /admin/login '{"username":"admin","password":"123456"}'
ADMIN_TOKEN=$(python -c "
import sys, json, io
d = json.load(io.TextIOWrapper(sys.stdin.buffer, encoding='utf-8'))
print(d.get('data', {}).get('token', ''))
" < "$TMP")
ADMIN_AUTH="X-Admin-Token: $ADMIN_TOKEN"
req '后台邀请统计' GET /admin/invite/stats '' "$ADMIN_AUTH"
req '后台邀请规则' GET /admin/invite/rules '' "$ADMIN_AUTH"
req '后台邀请关系' GET '/admin/invite/relations?status=ALL&pageNum=1&pageSize=5' '' "$ADMIN_AUTH"
req '后台阶梯配置' GET /admin/invite/milestones '' "$ADMIN_AUTH"
req '后台客服会话' GET '/admin/cs/conversations?pageNum=1&pageSize=5' '' "$ADMIN_AUTH"

echo
echo "结果：$PASS/$((PASS+FAIL)) 通过"
[ "$FAIL" -eq 0 ]
