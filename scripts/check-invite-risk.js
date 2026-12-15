/*
 * 邀请风控最小版验证（Node.js，零依赖）
 *
 * 覆盖：
 *  1. 同 IP（伪造 X-Forwarded-For）连续注册：前 N 次成功，第 N+1 次被拒
 *  2. 注册来源 IP 写入 invite_relation.register_ip
 *  3. 运营后台关系列表返回该 IP
 *  4. 本机 IP 在默认配置下绕过限频（本地开发不被自己拦住）
 *
 * 前置：后端 8090（XG_REGISTER_IP_LIMIT 默认 5、本地绕过默认开）、demo 可登录。
 * 用法：node scripts/check-invite-risk.js
 */
const http = require('http')

const BASE = process.env.XG_API || 'http://127.0.0.1:8090/api/v1'
const LIMIT = Number(process.env.XG_REGISTER_IP_LIMIT || 5)
const IP = `10.77.${rnd(1, 200)}.${rnd(1, 250)}` // 每次运行用新 IP，避免上次计数残留

let passed = 0
let failed = 0

function check(name, cond, detail) {
  if (cond) { passed++; console.log(`  PASS  ${name}`) }
  else { failed++; console.log(`  FAIL  ${name}${detail ? '  → ' + detail : ''}`) }
}

function rnd(min, max) {
  return Math.floor(Math.random() * (max - min + 1)) + min
}

function request(method, path, body, headers = {}) {
  return new Promise((resolve, reject) => {
    const payload = body == null ? null : JSON.stringify(body)
    const h = Object.assign({}, headers)
    if (payload) {
      h['Content-Type'] = 'application/json'
      h['Content-Length'] = Buffer.byteLength(payload)
    }
    const req = http.request(BASE + path, { method, headers: h }, (res) => {
      let buf = ''
      res.on('data', (c) => (buf += c))
      res.on('end', () => {
        let json = null
        try { json = JSON.parse(buf) } catch (e) {}
        resolve({ status: res.statusCode, json, raw: buf.slice(0, 200) })
      })
    })
    req.on('error', reject)
    req.setTimeout(10000, () => req.destroy(new Error('请求超时')))
    if (payload) req.write(payload)
    req.end()
  })
}

async function main() {
  console.log(`\n模拟来源 IP：${IP}\n注册上限：${LIMIT}\n`)

  // demo 登录 → 邀请码
  const login = await request('POST', '/auth/login', { account: 'demo', password: 'demo1234' })
  const token = login.json?.data?.token
  check('demo 登录成功', !!token, login.raw)
  if (!token) process.exit(1)

  const summary = await request('GET', '/invite/summary', null, { Authorization: `Bearer ${token}` })
  const inviteCode = summary.json?.data?.code
  check('取得邀请码', /^[A-Z0-9]{8}$/.test(inviteCode || ''), inviteCode)
  if (!inviteCode) process.exit(1)

  const created = []
  const results = []

  // 同 IP 连续注册 LIMIT+1 次
  for (let i = 0; i <= LIMIT; i++) {
    const seq = `${Date.now()}${i}`.slice(-9)
    const phone = `13${seq}`
    const username = `risk${seq.slice(-6)}`
    const email = `${username}@test.com`

    await request('POST', '/auth/sms/code', { phone })
    const reg = await request('POST', '/auth/register', {
      username, email, phone, code: '8888', password: 'Test1234', inviteCode
    }, { 'X-Forwarded-For': IP })
    results.push({ code: reg.json?.code, message: reg.json?.message })
    if (reg.json?.code === 0) created.push({ username, phone })
  }

  const okCount = results.filter((r) => r.code === 0).length
  check(`前 ${LIMIT} 次同 IP 注册成功`, okCount === LIMIT, JSON.stringify(results))
  check('第 N+1 次被限频拒绝',
    results[LIMIT]?.code === 10001 && /注册过于频繁/.test(results[LIMIT]?.message || ''),
    JSON.stringify(results[LIMIT]))

  // 后台核对 IP 落库
  const adminLogin = await request('POST', '/admin/login', { username: 'admin', password: '123456' })
  const adminToken = adminLogin.json?.data?.token
  check('管理员登录成功', !!adminToken, adminLogin.raw)
  if (!adminToken) process.exit(1)

  const rel = await request('GET',
    `/admin/invite/relations?status=ALL&keyword=${encodeURIComponent(created[0].username)}&pageNum=1&pageSize=10`,
    null, { 'X-Admin-Token': adminToken })
  const row = rel.json?.data?.list?.[0]
  check('后台关系列表返回该关系', !!row, JSON.stringify(rel.json?.data || {}).slice(0, 160))
  check('注册 IP 正确落库并回显', row?.registerIp === IP, `${row?.registerIp}（期望 ${IP}）`)

  // 本机绕过：不带 XFF，远端地址为 127.0.0.1，应放行
  const seq = `${Date.now()}9`.slice(-9)
  const phone = `13${seq}`
  const username = `local${seq.slice(-6)}`
  await request('POST', '/auth/sms/code', { phone })
  const localReg = await request('POST', '/auth/register', {
    username, email: `${username}@test.com`, phone, code: '8888',
    password: 'Test1234', inviteCode
  })
  check('本机 IP 默认绕过限频', localReg.json?.code === 0, JSON.stringify(localReg.json))

  console.log(`\n================ 结果：${passed} 通过 / ${failed} 失败 ================`)
  console.log(`本次为验证创建 ${created.length} 个测试用户（均绑定 demo 邀请码）。`)
  process.exit(failed ? 1 : 0)
}

main().catch((e) => {
  console.error('[UNEXPECTED]', e.message)
  process.exit(1)
})
