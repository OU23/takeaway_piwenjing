/*
 * 第三方登录渠道自检（Node.js，零依赖）
 *
 * 用途：填完平台参数后，一条命令确认三件事——
 *   1. 该渠道是否已启用且参数齐全（缺哪项直接打印）
 *   2. authorize 是否 302 到正确的平台授权页，且 client_id / redirect_uri / state 拼接正确
 *   3. mock 渠道额外跑完回调与换令牌，验证整条链路
 *
 * 用法：
 *   node scripts/check-oauth-provider.js apibot
 *   node scripts/check-oauth-provider.js mock
 *
 * 退出码 0=通过，1=有失败项（真实渠道未配置时属于预期失败，会打印缺项）。
 */
const http = require('http')

const BASE = process.env.XG_API || 'http://127.0.0.1:8090/api/v1'
const PROVIDER = (process.argv[2] || 'apibot').trim().toLowerCase()
const FRONTEND = process.env.XG_WEB || 'http://127.0.0.1:5173'

let passed = 0
let failed = 0

function check(name, cond, detail) {
  if (cond) { passed++; console.log(`  PASS  ${name}`) }
  else { failed++; console.log(`  FAIL  ${name}${detail ? '  → ' + detail : ''}`) }
}

/** 发一个不跟随重定向的请求，返回 status / headers / body */
function request(url) {
  return new Promise((resolve, reject) => {
    const req = http.request(url, { method: 'GET' }, (res) => {
      let body = ''
      res.on('data', (c) => (body += c))
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, body }))
    })
    req.on('error', reject)
    req.setTimeout(8000, () => req.destroy(new Error('请求超时')))
    req.end()
  })
}

function postJson(url, data) {
  return new Promise((resolve, reject) => {
    const payload = JSON.stringify(data)
    const req = http.request(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(payload) }
    }, (res) => {
      let body = ''
      res.on('data', (c) => (body += c))
      res.on('end', () => resolve({ status: res.statusCode, body }))
    })
    req.on('error', reject)
    req.setTimeout(8000, () => req.destroy(new Error('请求超时')))
    req.write(payload)
    req.end()
  })
}

async function main() {
  console.log(`\n检查渠道：${PROVIDER}\n后端：${BASE}\n`)

  // 1. 渠道是否就绪
  const listRes = await request(`${BASE}/auth/oauth/providers`)
  const list = JSON.parse(listRes.body).data || []
  const item = list.find((x) => x.key === PROVIDER)
  if (!item) {
    console.error(`[CHANNEL_NOT_FOUND] 后端没有名为 ${PROVIDER} 的渠道，请在 application.yml 的 providers 下配置`)
    process.exit(1)
  }
  check(`渠道已启用且参数齐全（${item.name}）`, item.ready === true, item.reason)
  if (!item.ready) {
    console.log(`\n缺项：${item.reason}`)
    console.log(`按 docs/第三方登录接入清单.md 补齐环境变量后重启后端再试。`)
    process.exit(1)
  }

  // 2. authorize 是否正确跳转
  const authorizeUrl = `${BASE}/auth/oauth/${PROVIDER}/authorize?frontend=${encodeURIComponent(FRONTEND)}`
  const auth = await request(authorizeUrl)
  check('authorize 返回 302', auth.status === 302, `实际 ${auth.status}`)

  const loc = auth.headers.location || ''
  check('Location 非空', loc.length > 0, loc.slice(0, 80))

  const target = new URL(loc)
  if (PROVIDER === 'mock') {
    check('mock 直接回调本服务', target.pathname.includes('/auth/oauth/mock/callback'), target.pathname)
    check('mock 携带授权码与 state',
      target.searchParams.get('code') === 'mock-code' && !!target.searchParams.get('state'),
      loc.slice(0, 100))

    // 3. mock 跑完整链路：回调 → ticket → 换令牌
    const cb = await request(loc)
    const ticketLoc = cb.headers.location || ''
    check('回调 302 回前端', cb.status === 302 && ticketLoc.includes('/#/oauth/callback'), ticketLoc.slice(0, 100))
    // 前端是 hash 路由：#/oauth/callback?ticket=xxx，参数在 hash 内，不在 search 里
    const hash = new URL(ticketLoc).hash || ''
    const qIdx = hash.indexOf('?')
    const ticket = qIdx >= 0 ? new URLSearchParams(hash.slice(qIdx + 1)).get('ticket') : null
    check('回调携带 ticket', !!ticket, String(ticket).slice(0, 24))

    const exchange = await postJson(`${BASE}/auth/oauth/exchange`, { ticket })
    const exchBody = JSON.parse(exchange.body)
    check('ticket 换令牌成功', exchBody.code === 0 && !!exchBody.data?.token,
      exchBody.message || '无 token')
    check('返回用户信息', !!exchBody.data?.user?.username || !!exchBody.data?.user?.nickname,
      JSON.stringify(exchBody.data?.user || {}))
  } else {
    // 真实渠道：只做静态校验，真正授权需要浏览器
    check('跳转到平台域名（非本服务）', target.host !== '127.0.0.1:8090' && target.host !== 'localhost:8090',
      target.host)
    check('携带 client_id', !!target.searchParams.get('client_id'), target.searchParams.get('client_id'))
    check('response_type=code', target.searchParams.get('response_type') === 'code',
      target.searchParams.get('response_type'))
    check('携带 state', !!target.searchParams.get('state'))
    const redirectUri = target.searchParams.get('redirect_uri')
    const expected = `http://127.0.0.1:8090/api/v1/auth/oauth/${PROVIDER}/callback`
    check('redirect_uri 指向后端回调', redirectUri === expected, `${redirectUri}（期望 ${expected}）`)
    console.log(`\n平台授权地址：${target.origin}${target.pathname}`)
    console.log('下一步：在浏览器完成一次真实授权（登录页 → 其他登录方式 → 该渠道）。')
  }

  console.log(`\n================ 结果：${passed} 通过 / ${failed} 失败 ================`)
  process.exit(failed ? 1 : 0)
}

main().catch((e) => {
  console.error('[UNEXPECTED]', e.message)
  process.exit(1)
})
