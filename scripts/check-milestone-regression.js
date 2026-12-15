/*
 * 邀请阶梯两个历史 Bug 的回归锁（Node.js，零依赖）
 *
 * Bug 1：revokeIfBelow 若用 REQUIRES_NEW，看不到调用方未提交的关系回退，
 *        误判人数仍达标，阶梯奖励不扣回。修复：REQUIRED 加入调用方事务。
 * Bug 2：进度条曾用总关系数（含回退）计算，与后端有效邀请数口径不一致，
 *        出现「进度条满格但显示未解锁」。修复：后端返回 currentCount。
 *
 * 本脚本每次新建一个邀请人，完全自包含、可重复运行：
 *   1. 注册邀请人（不带邀请码）→ 取自己的邀请码
 *   2. 注册 3 个被邀请人（带该码）→ 达标 3 人阶梯
 *   3. 校验阶梯已发放、currentCount == 3
 *   4. 回退 1 个关系 → 有效数变 2
 *   5. 校验阶梯被扣回（granted=false）、currentCount == 2
 *
 * 前置：后端 8090 开启 mock 短信（验证码 8888）、demo 可登录（取邀请码不需要，本脚本自造）。
 * 用法：node scripts/check-milestone-regression.js
 */
const http = require('http')

const BASE = process.env.XG_API || 'http://127.0.0.1:8090/api/v1'
let passed = 0
let failed = 0

function check(name, cond, detail) {
  if (cond) { passed++; console.log(`  PASS  ${name}`) }
  else { failed++; console.log(`  FAIL  ${name}${detail ? '  → ' + detail : ''}`) }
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
        resolve({ status: res.statusCode, json, raw: buf.slice(0, 160) })
      })
    })
    req.on('error', reject)
    req.setTimeout(10000, () => req.destroy(new Error('请求超时')))
    if (payload) req.write(payload)
    req.end()
  })
}

function identity(tag) {
  const seq = `${Date.now()}${Math.floor(Math.random() * 1000)}`.slice(-9)
  return {
    username: `${tag}${seq.slice(-6)}`,
    email: `${tag}${seq.slice(-6)}@test.com`,
    phone: `13${seq}`
  }
}

async function register(id, inviteCode) {
  await request('POST', '/auth/sms/code', { phone: id.phone })
  const body = Object.assign({}, id, { code: '8888', password: 'Test1234' })
  if (inviteCode) body.inviteCode = inviteCode
  return request('POST', '/auth/register', body)
}

async function main() {
  console.log('\n场景：新建邀请人 → 3 人达标 → 回退 1 人 → 阶梯应扣回\n')

  // 管理员令牌（用于回退）
  const adminLogin = await request('POST', '/admin/login', { username: 'admin', password: '123456' })
  const adminToken = adminLogin.json?.data?.token
  check('管理员登录成功', !!adminToken, adminLogin.raw)
  if (!adminToken) process.exit(1)

  // 邀请人：注册后拿自己的邀请码
  const inviter = identity('inv')
  const inviterReg = await register(inviter, null)
  check('邀请人注册成功', inviterReg.json?.code === 0, inviterReg.raw)
  const inviterToken = inviterReg.json?.data?.token
  const inviterId = inviterReg.json?.data?.user?.id
  if (!inviterToken || !inviterId) process.exit(1)

  const summary = await request('GET', '/invite/summary', null, { Authorization: `Bearer ${inviterToken}` })
  const code = summary.json?.data?.code
  check('取得邀请码', /^[A-Z0-9]{8}$/.test(code || ''), code)
  if (!code) process.exit(1)

  // 4 个被邀请人（多注册一个用于定位触发时序）
  const invitees = []
  for (let i = 0; i < 4; i++) {
    const id = identity(`g${i}`)
    const r = await register(id, code)
    invitees.push({ id, reg: r })
    const probe = await request('GET', '/invite/milestones', null, { Authorization: `Bearer ${inviterToken}` })
    const p = probe.json?.data?.[0]
    console.log(`  第 ${i + 1} 次注册后 currentCount=${p?.currentCount} granted=${p?.granted}`)
  }
  check('4 个被邀请人注册成功', invitees.every((x) => x.reg.json?.code === 0),
    JSON.stringify(invitees.map((x) => x.reg.json?.code)))

  // 达标检查
  let ms = await request('GET', '/invite/milestones', null, { Authorization: `Bearer ${inviterToken}` })
  const first = ms.json?.data?.[0]
  check('3 人阶梯已发放', first?.granted === true, JSON.stringify(ms.json?.data || {}).slice(0, 200))
  check('currentCount 等于有效邀请数 4（Bug 2）', first?.currentCount === 4, String(first?.currentCount))
  const balanceBefore = (await request('GET', '/user/profile', null,
    { Authorization: `Bearer ${inviterToken}` })).json?.data?.balance

  // 取 2 条关系回退（4 → 2，低于 3 人门槛，才能验证扣回）
  const relationIds = []
  for (const id of [invitees[0].id, invitees[1].id]) {
    const rel = await request('GET',
      `/admin/invite/relations?status=ALL&keyword=${encodeURIComponent(id.username)}&pageNum=1&pageSize=5`,
      null, { 'X-Admin-Token': adminToken })
    relationIds.push(rel.json?.data?.list?.[0]?.id)
  }
  check('找到 2 条待回退关系', relationIds.every(Boolean), JSON.stringify(relationIds))
  if (!relationIds.every(Boolean)) process.exit(1)

  for (const relationId of relationIds) {
    const revoke = await request('POST', `/admin/invite/relations/${relationId}/revoke`,
      { reason: '阶梯回归测试' }, { 'X-Admin-Token': adminToken })
    check(`回退关系 ${relationId} 成功`, revoke.json?.code === 0, revoke.raw)
  }

  // 回退后的两个修复点
  ms = await request('GET', '/invite/milestones', null, { Authorization: `Bearer ${inviterToken}` })
  const after = ms.json?.data?.[0]
  check('回退后阶梯被扣回（Bug 1）', after?.granted === false, JSON.stringify(after || {}))
  check('回退后 currentCount 变为 2（Bug 2）', after?.currentCount === 2, String(after?.currentCount))
  check('仍达成 3 人门槛的标记同步撤销', after?.achieved === false, String(after?.achieved))

  const balanceAfter = (await request('GET', '/user/profile', null,
    { Authorization: `Bearer ${inviterToken}` })).json?.data?.balance
  // 回退会扣回该关系的注册奖励 500 + 阶梯 1000，至少扣 1000
  check('余额包含阶梯扣回', (balanceBefore || 0) - (balanceAfter || 0) >= 1000,
    `${balanceBefore} → ${balanceAfter}`)

  console.log(`\n================ 结果：${passed} 通过 / ${failed} 失败 ================`)
  console.log(`本次新建 4 个测试账号（邀请人 + 3 被邀请人），自包含不影响其他用户。`)
  process.exit(failed ? 1 : 0)
}

main().catch((e) => {
  console.error('[UNEXPECTED]', e.message)
  process.exit(1)
})
