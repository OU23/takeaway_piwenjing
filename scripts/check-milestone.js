/*
 * 邀请阶梯与排行榜前端验证（Node.js + CDP，零依赖）
 *
 * 覆盖：
 *  1. 用户端 /invite：阶梯进度卡（3 档）与排行榜卡（当前用户高亮）
 *  2. 后台 /admin/invite：规则页的阶梯配置表（3 档可编辑）
 *
 * 前置：后端 8090、用户端 5173、后台 8081 已启动；demo/demo1234、admin/123456 可登录。
 * 用法：node scripts/check-milestone.js
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = process.env.XG_WEB || 'http://127.0.0.1:5173'
const ADMIN = process.env.XG_ADMIN_WEB || 'http://127.0.0.1:8081'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9374
const PROFILE = path.join(os.tmpdir(), 'xg-milestone-check-' + process.pid)
const SHOTS = path.join(process.cwd(), 'docs', 'screenshots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

let passed = 0
let failed = 0

function check(name, cond, detail) {
  if (cond) { passed++; console.log(`  PASS  ${name}`) }
  else { failed++; console.log(`  FAIL  ${name}${detail ? '  → ' + detail : ''}`) }
}

function req(p, method = 'GET') {
  return new Promise((res, rej) => {
    const r = http.request({ host: '127.0.0.1', port: PORT, path: p, method }, (x) => {
      let b = ''
      x.on('data', (c) => (b += c))
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    })
    r.on('error', rej)
    r.end()
  })
}

async function openPage(url, size) {
  const t = await req('/json/new?' + encodeURIComponent(url), 'PUT')
  const ws = new WebSocket(t.webSocketDebuggerUrl)
  await new Promise((r) => (ws.onopen = r))
  let n = 0
  const pending = new Map()
  ws.onmessage = (e) => {
    const m = JSON.parse(e.data)
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
  }
  const send = (method, params = {}) => new Promise((r) => {
    const i = ++n
    pending.set(i, r)
    ws.send(JSON.stringify({ id: i, method, params }))
  })
  const js = async (expr, opts = {}) => {
    const r = await send('Runtime.evaluate', {
      expression: expr, returnByValue: true, awaitPromise: !!opts.await
    })
    if (r.result && r.result.exceptionDetails) return { __evalError: r.result.exceptionDetails.text }
    return r.result && r.result.result ? r.result.result.value : undefined
  }
  await send('Runtime.enable')
  await send('Page.enable')
  await send('Network.enable')
  await send('Emulation.setDeviceMetricsOverride', {
    width: size.width, height: size.height, deviceScaleFactor: 2, mobile: size.mobile
  })
  return { send, js, close: () => { try { ws.close() } catch (e) {} } }
}

async function shot(page, name) {
  try {
    fs.mkdirSync(SHOTS, { recursive: true })
    const r = await page.send('Page.captureScreenshot', { format: 'png' })
    if (r.result && r.result.data) {
      const file = path.join(SHOTS, name)
      fs.writeFileSync(file, Buffer.from(r.result.data, 'base64'))
      console.log(`  截图  ${file}`)
    }
  } catch (e) {
    console.log(`  截图失败（不影响断言）：${e.message}`)
  }
}

async function main() {
  try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', '--window-size=1360,940', 'about:blank'
  ], { stdio: 'ignore' })

  let userPage
  let adminPage
  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req('/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    if (!info || !info.webSocketDebuggerUrl) {
      console.error('[CDP_UNAVAILABLE] 无头浏览器启动失败')
      process.exit(1)
    }

    // ---------- 用户端 ----------
    userPage = await openPage(WEB + '/', { width: 430, height: 940, mobile: true })
    await sleep(2600)
    const token = await userPage.js(`(async () => {
      const r = await fetch('/api/v1/auth/login', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ account: 'demo', password: 'demo1234' })
      }).then(x => x.json())
      if (!r || r.code !== 0) return ''
      localStorage.setItem('xg_auth_token', r.data.token)
      return r.data.token
    })()`, { await: true })
    check('demo 登录注入成功', !!token)

    await userPage.js(`location.hash = '#/invite'`)
    await sleep(300)
    await userPage.js(`location.reload()`)
    await sleep(4200)

    const ui = await userPage.js(`(() => {
      const cards = [...document.querySelectorAll('.card')]
      const msCard = cards.find(c => c.textContent.includes('邀请阶梯'))
      const rkCard = cards.find(c => c.textContent.includes('邀请排行'))
      return {
        hash: location.hash,
        hasMs: !!msCard,
        msRows: msCard ? msCard.querySelectorAll('.inv-ms').length : 0,
        msText: msCard ? msCard.textContent.replace(/\\s+/g, ' ').slice(0, 180) : '',
        msBars: msCard ? msCard.querySelectorAll('.inv-ms__bar i').length : 0,
        hasRank: !!rkCard,
        rankRows: rkCard ? rkCard.querySelectorAll('.inv-rank').length : 0,
        meRows: rkCard ? rkCard.querySelectorAll('.inv-rank--me').length : 0,
        rankText: rkCard ? rkCard.textContent.replace(/\\s+/g, ' ').slice(0, 120) : ''
      }
    })()`)
    check('路由为邀请页', ui?.hash === '#/invite', ui?.hash)
    check('阶梯卡存在且有 3 档', ui?.hasMs === true && ui?.msRows === 3, JSON.stringify(ui))
    check('阶梯进度条渲染 3 条', ui?.msBars === 3, String(ui?.msBars))
    check('阶梯显示门槛与奖励', /3 人/.test(ui?.msText || '') && /¥/.test(ui?.msText || ''), ui?.msText)
    check('排行卡存在且有数据', ui?.hasRank === true && ui?.rankRows >= 1, String(ui?.rankRows))
    if (ui?.meRows > 0) {
      check('排行榜高亮当前用户', ui.meRows === 1, String(ui.meRows))
    } else {
      console.log('  SKIP  当前用户未进入排行榜前 10，跳过高亮断言')
    }
    check('昵称已脱敏', /\*\*\*/.test(ui?.rankText || ''), ui?.rankText)
    await shot(userPage, 'invite-milestone-ranking.png')

    // ---------- 后台 ----------
    adminPage = await openPage(ADMIN + '/admin/', { width: 1360, height: 900, mobile: false })
    await sleep(2400)
    const adminToken = await adminPage.js(`(async () => {
      const r = await fetch('/api/v1/admin/login', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: 'admin', password: '123456' })
      }).then(x => x.json())
      if (!r || r.code !== 0) return ''
      localStorage.setItem('xg_admin_auth', JSON.stringify({
        token: r.data.token, name: r.data.name, role: r.data.role, roleLabel: r.data.roleLabel
      }))
      return r.data.token
    })()`, { await: true })
    check('后台登录注入成功', !!adminToken)

    await adminPage.js(`location.href = '/admin/invite'`)
    await sleep(3400)
    const adm = await adminPage.js(`(() => {
      const block = [...document.querySelectorAll('.ms-admin')][0]
      return {
        path: location.pathname,
        hasBlock: !!block,
        title: block?.querySelector('.ms-admin__title')?.textContent?.trim(),
        rows: block ? block.querySelectorAll('tbody tr').length : 0,
        inputs: block ? block.querySelectorAll('input').length : 0,
        hasSave: block ? [...block.querySelectorAll('button')].some(b => b.textContent.trim() === '保存') : false
      }
    })()`)
    check('后台在邀请有礼页', adm?.path === '/admin/invite', adm?.path)
    check('阶梯配置区存在', adm?.hasBlock === true && adm?.title === '阶梯奖励配置', JSON.stringify(adm))
    check('阶梯配置 3 行', adm?.rows === 3, String(adm?.rows))
    check('每行门槛与奖励可编辑', adm?.inputs === 6, String(adm?.inputs))
    check('保存按钮存在', adm?.hasSave === true)
    await shot(adminPage, 'admin-invite-milestones.png')
  } finally {
    try { if (userPage) userPage.close() } catch (e) {}
    try { if (adminPage) adminPage.close() } catch (e) {}
    const kill = () => { try { edge.kill() } catch (e) {} }
    kill(); await sleep(700); kill()
    try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }

  console.log(`\n================ 结果：${passed} 通过 / ${failed} 失败 ================`)
  process.exit(failed ? 1 : 0)
}

main().catch((e) => {
  console.error('[UNEXPECTED]', e.message)
  process.exit(1)
})
