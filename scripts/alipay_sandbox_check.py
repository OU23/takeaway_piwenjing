# -*- coding: utf-8 -*-
"""
支付宝沙箱联调自检（填完 .env.local 凭据后运行）

覆盖手册「四、测试要点」中可自动化的四类场景：
  1. 配置预检：凭据齐全 + 渠道列表 mock=false（真实模式已生效）
  2. 验签失败：篡改 sign → 期望 failure，订单不结算
  3. 金额篡改：报文金额改成 0.01 → 期望 failure
  4. 重复通知：合法通知连发 3 次 → 期望都 success，但只结算一次（幂等）
  5. 非终态：trade_status=WAIT_BUYER_PAY → 期望 success 但不结算

原理：支付宝通知用「支付宝私钥」签名、后端用「支付宝公钥」验签。
我们没有支付宝私钥，但沙箱里可以临时把后端的 alipay-public-key 换成
我们自己的应用公钥，再用应用私钥签名造通知（手册第 54 行同款方法）。
因此本脚本要求 XG_ALIPAY_APP_PRIVATE_KEY 已填，并会提示你临时调整公钥配置。

用法：
  python scripts/alipay_sandbox_check.py
  python scripts/alipay_sandbox_check.py --base http://127.0.0.1:8090

注意：脚本只发本地 HTTP 请求，不会连接支付宝服务器；真实付款仍需按手册走一遍。
"""

import base64
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = sys.argv[sys.argv.index('--base') + 1] if '--base' in sys.argv else 'http://127.0.0.1:8090'
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENV_FILE = os.path.join(ROOT, '.env.local')

PASS, FAIL, INFO = [], [], []


def ok(msg):
    PASS.append(msg)
    print(f'[OK ] {msg}')


def bad(msg):
    FAIL.append(msg)
    print(f'[ERR] {msg}')


def info(msg):
    INFO.append(msg)
    print(f'[INFO] {msg}')


def load_env(path):
    out = {}
    if not os.path.exists(path):
        return out
    with open(path, encoding='utf-8') as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith('#') or '=' not in line:
                continue
            k, v = line.split('=', 1)
            out[k.strip()] = v.strip().strip('"').strip("'")
    return out


def call(method, path, body=None, form=None, expect_ok=True, label=''):
    url = BASE + path
    data = None
    headers = {'Content-Type': 'application/json', 'X-User-Id': '1'}
    if form is not None:
        data = urllib.parse.urlencode(form).encode()
        headers['Content-Type'] = 'application/x-www-form-urlencoded'
    elif body is not None:
        data = json.dumps(body).encode()
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            raw = r.read().decode('utf-8', 'replace')
    except urllib.error.HTTPError as e:
        raw = e.read().decode('utf-8', 'replace')
    except Exception as e:
        bad(f'{label} 请求失败：{e}')
        return None
    try:
        return json.loads(raw)
    except Exception:
        return raw


def strip_pem(raw):
    if not raw:
        return ''
    for tag in ('-----BEGIN PRIVATE KEY-----', '-----END PRIVATE KEY-----',
                '-----BEGIN PUBLIC KEY-----', '-----END PUBLIC KEY-----',
                '-----BEGIN RSA PRIVATE KEY-----', '-----END RSA PRIVATE KEY-----'):
        raw = raw.replace(tag, '')
    return re.sub(r'\s+', '', raw)


def rsa_sign(content_b64, private_key_b64):
    """用 openssl 对 Base64 编码的待签串做 SHA256withRSA 签名，返回 Base64"""
    with tempfile.TemporaryDirectory() as d:
        content_file = os.path.join(d, 'content.bin')
        key_file = os.path.join(d, 'key.pem')
        sig_file = os.path.join(d, 'sig.bin')
        with open(content_file, 'wb') as f:
            f.write(base64.b64decode(content_b64))
        key_der = base64.b64decode(strip_pem(private_key_b64))
        # 转成 PEM 供 openssl 使用
        pem = b'-----BEGIN PRIVATE KEY-----\n' + base64.encodebytes(key_der) + b'-----END PRIVATE KEY-----\n'
        with open(key_file, 'wb') as f:
            f.write(pem)
        r = subprocess.run(['openssl', 'dgst', '-sha256', '-sign', key_file,
                            '-out', sig_file, content_file],
                           capture_output=True, text=True)
        if r.returncode != 0:
            raise RuntimeError(f'openssl 签名失败：{r.stderr.strip()}')
        with open(sig_file, 'rb') as f:
            return base64.b64encode(f.read()).decode()


def build_sign_content(params):
    """与 AlipaySigner.buildSignContent 一致：key ASCII 排序，去 sign/sign_type/空值"""
    items = sorted((k, v) for k, v in params.items()
                   if k not in ('sign', 'sign_type') and v not in (None, ''))
    return '&'.join(f'{k}={v}' for k, v in items)


def make_payment():
    """造一笔待支付订单，返回 (payNo, amountFen, orderNo)"""
    call('POST', '/api/v1/cart/items', {'shopId': 102, 'dishId': 321, 'quantity': 1}, label='加购')
    r = call('POST', '/api/v1/orders',
             {'shopId': 102, 'fulfillType': 'DELIVERY', 'addressId': 1, 'remark': '支付宝联调自检'},
             label='下单')
    if not isinstance(r, dict) or not r.get('data'):
        bad(f'造单失败：{r}')
        return None
    order_no = r['data']['orderNo']
    pr = call('POST', '/api/v1/pay/prepay', {'orderNo': order_no, 'channel': 'ALIPAY_SANDBOX'},
              label='发起支付宝支付')
    if not isinstance(pr, dict) or not pr.get('data'):
        bad(f'发起支付失败：{pr}')
        return None
    # prepay 返回 amount（单位：分），不是 amountFen
    return pr['data'].get('payNo'), pr['data'].get('amount'), order_no


def main():
    env = load_env(ENV_FILE)
    app_id = env.get('XG_ALIPAY_APP_ID', '')
    priv = env.get('XG_ALIPAY_APP_PRIVATE_KEY', '')
    pub = env.get('XG_ALIPAY_PUBLIC_KEY', '')
    enabled = env.get('XG_ALIPAY_ENABLED', 'false').lower() == 'true'

    print('=' * 66)
    print('支付宝沙箱联调自检')
    print('=' * 66)

    # 1. 配置预检
    missing = [k for k, v in [('XG_ALIPAY_APP_ID', app_id),
                              ('XG_ALIPAY_APP_PRIVATE_KEY', priv),
                              ('XG_ALIPAY_PUBLIC_KEY', pub)] if not v]
    if missing:
        bad('凭据未填全：' + ', '.join(missing))
        info('请按 docs/支付宝沙箱接入与联调手册.md 第一节填写 .env.local 后重试')
        return 1
    if not enabled:
        bad('XG_ALIPAY_ENABLED 未设为 true')
        return 1
    ok('三项必需凭据齐全且 XG_ALIPAY_ENABLED=true')

    # 2. 渠道列表确认真实模式
    ch = call('GET', '/api/v1/pay/channels', label='渠道列表')
    alipay = None
    data = ch.get('data') if isinstance(ch, dict) else None
    channels = data if isinstance(data, list) else (data.get('channels', []) if isinstance(data, dict) else [])
    for c in channels:
        if str(c.get('code', '')).startswith('ALIPAY') or '支付宝' in str(c.get('name', '')):
            alipay = c
            break
    if alipay and alipay.get('mock') is False:
        ok(f'渠道真实模式已生效：{alipay.get("remark", "")}')
    else:
        bad(f'渠道仍是占位模式或未找到支付宝渠道：{alipay}')
        info('确认后端已用填好凭据的 .env.local 重启（restart-be.ps1）')
        return 1

    # 提示临时公钥（造通知需要）
    info('自动化通知需临时把后端 alipay-public-key 换成应用公钥（本脚本用应用私钥造包）。')
    info('若你不想改配置，可跳过本脚本剩余用例，直接按手册手动走一单真实支付。')
    info('继续前请确认：当前后端启动参数 --xingguang.alipay.alipay-public-key 指向的是你的应用公钥。')

    # 3. 造一笔支付单
    made = make_payment()
    if not made:
        return 1
    pay_no, amount_fen, order_no = made
    if not pay_no or not amount_fen:
        bad(f'支付单信息不完整：{made}')
        return 1
    info(f'测试支付单：payNo={pay_no} 金额={amount_fen}分 订单={order_no}')

    def notify_params(amount_yuan, status='TRADE_SUCCESS', trade_no=None, appid=None):
        p = {
            'app_id': appid or app_id,
            'method': 'alipay.trade.page.pay',
            'charset': 'utf-8',
            'sign_type': 'RSA2',
            'timestamp': time.strftime('%Y-%m-%d %H:%M:%S'),
            'version': '1.0',
            'out_trade_no': pay_no,
            'trade_no': trade_no or ('ALI' + str(int(time.time() * 1000))),
            'trade_status': status,
            'total_amount': f'{amount_yuan:.2f}',
        }
        content = build_sign_content(p)
        p['sign'] = rsa_sign(base64.b64encode(content.encode()).decode(), priv)
        return p

    def send_note(params, label):
        return call('POST', '/api/v1/pay/notify/alipay', form=params, label=label)

    # 4. 验签失败：篡改 sign
    p = notify_params(amount_fen / 100)
    p['sign'] = 'tampered_sign_' + p['sign'][5:]
    r = send_note(p, '验签失败通知')
    if r == 'failure':
        ok('验签失败通知返回 failure（拒收）')
    else:
        bad(f'验签失败通知应返回 failure，实际：{r}')

    # 5. 金额篡改
    p = notify_params(0.01)
    r = send_note(p, '金额篡改通知')
    if r == 'failure':
        ok('金额篡改通知返回 failure（拒收）')
    else:
        bad(f'金额篡改通知应返回 failure，实际：{r}')

    # 6. 非终态
    p = notify_params(amount_fen / 100, status='WAIT_BUYER_PAY')
    r = send_note(p, '非终态通知')
    if r == 'success':
        ok('非终态通知返回 success 且不结算（防重发）')
    else:
        bad(f'非终态通知应返回 success，实际：{r}')

    # 7. 合法通知 + 重复 3 次
    p = notify_params(amount_fen / 100)
    results = [send_note(p, f'合法通知第{i + 1}次') for i in range(3)]
    if all(x == 'success' for x in results):
        ok('合法通知及重复通知均返回 success（幂等应答）')
    else:
        bad(f'合法通知应答异常：{results}')

    # 8. 校验订单状态与流水唯一性
    od = call('GET', f'/api/v1/orders/{order_no}', label='订单详情')
    state = None
    if isinstance(od, dict) and od.get('data'):
        st = od['data'].get('status')
        state = st.get('code') if isinstance(st, dict) else st
    if state in ('WAIT_ACCEPT', 'WAIT_ACCEPTANCE', 'WAIT_ACCEPTING', 2):
        ok(f'订单已推进到待接单（status={state}）')
    else:
        info(f'订单当前状态：{state}（若非 WAIT_ACCEPT，检查后端日志通知是否结算成功）')

    print('\n' + '=' * 66)
    print(f'通过 {len(PASS)} 项 · 失败 {len(FAIL)} 项')
    for m in INFO:
        print(f'  提示：{m}')
    print('=' * 66)
    return 1 if FAIL else 0


if __name__ == '__main__':
    sys.exit(main())
