/*
 * 邀请有礼 + 退出登录迁移 前端验证（Node.js + CDP，零依赖）
 *
 * 覆盖：
 *  1. 用户端 /invite：邀请码、动作按钮、数据卡、规则、邀请记录/奖励明细双 Tab
 *  2. 用户端 /settings：退出登录已迁入「账户与安全」，点击弹出确认
 *  3. 用户端 /mine：底部不再有退出登录按钮
 *  4. 后台 /admin/invite：统计卡、规则表、关系与明细 Tab
 *
 * 前置：后端 8090、用户端 5173、后台 8081 已启动；demo/demo1234 与 admin/123456 可登录。
 * 用法：node scripts/check-invite.js
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = process.env.XG_WEB || 'http://127.0.0.1:5173'
const ADMIN = process.env.XG_ADMIN_WEB || 'http://127.0.0.1:8081'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9366
const PROFILE = path.join(os.tmpdir(), 'xg-invite-check-' + process.pid)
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

async function openPage(url, size = { width: 430, height: 940 }, mobile = true) {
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
      expression: expr,
      returnByValue: true,
      awaitPromise: !!opts.await
    })
    if (r.result && r.result.exceptionDetails) return { __evalError: r.result.exceptionDetails.text }
    return r.result && r.result.result ? r.result.result.value : undefined
  }
  await send('Runtime.enable')
  await send('Page.enable')
  await send('Network.enable')
  await send('Emulation.setDeviceMetricsOverride', {
    width: size.width, height: size.height, deviceScaleFactor: 2, mobile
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
    '--no-first-run', '--window-size=430,940', 'about:blank'
  ], { stdio: 'ignore' })

  let page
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

    // ---------- 注入用户登录态 ----------
    page = await openPage(WEB + '/')
    await sleep(1200)
    const login = await page.js(`(async () => {
      const r = await fetch('/api/v1/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ account: 'demo', password: 'demo1234' })
      }).then(x => x.json())
      if (!r || r.code !== 0) return { ok: false, body: r }
      localStorage.setItem('xg_auth_token', r.data.token)
      return { ok: true }
    })()`, { await: true })
    check('用户登录注入成功', login && login.ok, JSON.stringify(login))

    // ---------- 邀请页 ----------
    console.log('\n[用户端 /invite]')
    await page.js(`location.hash = '#/invite'`)
    await sleep(220)
    await page.js(`location.reload()`)
    await sleep(4200)

    const inv = await page.js(`(() => ({
      hash: location.hash,
      title: document.querySelector('.navbar__title')?.textContent?.trim(),
      code: document.querySelector('.inv-hero__code-value')?.textContent?.trim(),
      buttons: [...document.querySelectorAll('.inv-hero__btn')].map(b => b.textContent.trim()),
      invited: document.querySelectorAll('.inv-stat')[0]?.querySelector('.inv-stat__n')?.textContent?.trim(),
      money: document.querySelectorAll('.inv-stat')[1]?.querySelector('.inv-stat__n')?.textContent?.trim(),
      bound: document.querySelectorAll('.inv-stat')[2]?.querySelector('.inv-stat__n')?.textContent?.trim(),
      ruleCount: document.querySelectorAll('.inv-rule').length,
      tabs: [...document.querySelectorAll('.inv-tab')].map(b => b.textContent.trim()),
      relRows: document.querySelectorAll('.inv-row').length,
      hasProgress: !!document.querySelector('.inv-progress i'),
      progressWidth: document.querySelector('.inv-progress i')?.style?.width
    }))()`)
    check('路由为 #/invite', inv?.hash === '#/invite', inv?.hash)
    check('标题为「邀请有礼」', inv?.title === '邀请有礼', inv?.title)
    check('邀请码为 8 位', /^[A-Z0-9]{8}$/.test(inv?.code || ''), inv?.code)
    check('复制码与分享链接按钮存在', inv?.buttons?.length === 2, JSON.stringify(inv?.buttons))
    check('已邀请人数 ≥ 4', Number(inv?.invited) >= 4, inv?.invited)
    check('已到账金额展示', (inv?.money || '').includes('¥'), inv?.money)
    check('待发奖数据展示', inv?.bound !== undefined && inv?.bound !== null, String(inv?.bound))
    check('规则卡 2 条', inv?.ruleCount === 2, `实际 ${inv?.ruleCount}`)
    check('双 Tab 存在', inv?.tabs?.length === 2, JSON.stringify(inv?.tabs))
    check('邀请记录有数据', inv?.relRows >= 4, `实际 ${inv?.relRows}`)
    check('进度条渲染', inv?.hasProgress === true, inv?.progressWidth)
    await shot(page, 'invite-page.png')

    // 切到奖励明细
    await page.js(`(() => {
      const b = [...document.querySelectorAll('.inv-tab')].find(x => x.textContent.includes('奖励明细'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(700)
    const rew = await page.js(`(() => {
      const rows = [...document.querySelectorAll('.inv-row')]
      return {
        count: rows.length,
        hasGranted: rows.some(r => r.textContent.includes('已到账')),
        hasRevoked: rows.some(r => r.textContent.includes('已回退')),
        hasSkip: rows.some(r => r.textContent.includes('已跳过')),
        hasRuleName: rows.some(r => r.textContent.includes('好友注册奖励'))
      }
    })()`)
    check('奖励明细有数据', rew?.count >= 4, `实际 ${rew?.count}`)
    check('含已到账状态', rew?.hasGranted === true)
    check('含已回退状态', rew?.hasRevoked === true)
    check('含已跳过状态（上限拦截留痕）', rew?.hasSkip === true)
    check('显示规则名称', rew?.hasRuleName === true)
    await shot(page, 'invite-rewards.png')

    // ---------- 设置页：退出登录 ----------
    console.log('\n[用户端 /settings 退出登录]')
    await page.js(`location.hash = '#/settings'`)
    await sleep(2200)
    const set = await page.js(`(() => ({
      title: document.querySelector('.navbar__title')?.textContent?.trim(),
      hasLogout: document.body.innerText.includes('退出登录'),
      hasDesc: document.body.innerText.includes('退出后需要重新登录才能查看订单与地址'),
      groupTitles: [...document.querySelectorAll('.st-group-title')].map(x => x.textContent.trim())
    }))()`)
    check('设置页标题正确', set?.title === '设置', set?.title)
    check('账户与安全中存在「退出登录」', set?.hasLogout === true)
    check('退出登录说明文案存在', set?.hasDesc === true)
    check('分组顺序含账户与安全', (set?.groupTitles || []).includes('账户与安全'), JSON.stringify(set?.groupTitles))
    check(
      '「关于」位于「账户与安全」之前',
      (() => {
        const g = set?.groupTitles || []
        const iAbout = g.indexOf('关于')
        const iAcc = g.indexOf('账户与安全')
        return iAbout > -1 && iAcc > -1 && iAbout < iAcc
      })(),
      JSON.stringify(set?.groupTitles)
    )
    await shot(page, 'settings-logout.png')

    // 点击退出登录 → 应弹确认框，不直接登出
    await page.js(`(() => {
      const row = [...document.querySelectorAll('.st-row')].find(x => x.textContent.includes('退出登录'))
      if (!row) return false
      row.click(); return true
    })()`)
    await sleep(700)
    const dialog = await page.js(`(() => ({
      stillLoggedIn: !!localStorage.getItem('xg_auth_token'),
      hasConfirmText: document.body.innerText.includes('退出后需要重新登录才能查看订单与地址。'),
      hasCancel: [...document.querySelectorAll('button')].some(b => b.textContent.trim() === '取消')
    }))()`)
    check('点击后弹出确认框（未直接登出）', dialog?.stillLoggedIn === true && dialog?.hasConfirmText === true, JSON.stringify(dialog))
    check('确认框有取消按钮', dialog?.hasCancel === true)

    // 关闭弹窗：点取消
    await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.trim() === '取消')
      if (b) b.click(); return !!b
    })()`)
    await sleep(500)

    // ---------- 我的页：不应再有退出登录 ----------
    console.log('\n[用户端 /mine]')
    await page.js(`location.hash = '#/mine'`)
    await sleep(2400)
    const mine = await page.js(`(() => ({
      title: document.querySelector('.mine-head__name')?.textContent?.trim(),
      hasLogoutBtn: !!document.querySelector('.mine-logout'),
      textHasLogout: document.body.innerText.includes('退出登录'),
      menuHasInvite: [...document.querySelectorAll('.list-row__label')].some(x => x.textContent.includes('邀请有礼'))
    }))()`)
    check('我的页不再有退出登录按钮', mine?.hasLogoutBtn === false && mine?.textHasLogout === false, JSON.stringify(mine))
    check('菜单含「邀请有礼」入口', mine?.menuHasInvite === true)

    // ---------- 后台邀请页 ----------
    console.log('\n[后台 /admin/invite]')
    adminPage = await openPage(ADMIN + '/admin/', { width: 1360, height: 900 }, false)
    await sleep(1200)
    const adminLogin = await adminPage.js(`(async () => {
      const r = await fetch('/api/v1/admin/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: 'admin', password: '123456' })
      }).then(x => x.json())
      if (!r || r.code !== 0) return { ok: false }
      localStorage.setItem('xg_admin_auth', JSON.stringify({
        token: r.data.token, name: r.data.name, role: r.data.role, roleLabel: r.data.roleLabel
      }))
      return { ok: true }
    })()`, { await: true })
    check('后台登录注入成功', adminLogin && adminLogin.ok)

    await adminPage.js(`location.href = '/admin/invite'`)
    await sleep(3600)
    const adm = await adminPage.js(`(() => ({
      path: location.pathname,
      title: document.querySelector('.page-head h2')?.textContent?.trim(),
      statCount: document.querySelectorAll('.stat').length,
      tabCount: document.querySelectorAll('.tab').length,
      // 规则页现在还有阶梯配置表，按第一个表格统计，避免把阶梯行算进来
      ruleRows: document.querySelectorAll('.tbl')[0]?.querySelectorAll('tbody tr').length || 0,
      ruleKeys: [...(document.querySelectorAll('.tbl')[0]?.querySelectorAll('tbody tr td:first-child') || [])]
        .map(x => x.textContent.trim()),
      hasMoneyCol: document.body.innerText.includes('发放总额'),
      hasRevokeCol: document.body.innerText.includes('已扣回')
    }))()`)
    check('未被踢回登录页', adm?.path === '/admin/invite', adm?.path)
    check('后台标题为「邀请有礼」', adm?.title === '邀请有礼', adm?.title)
    check('统计卡 8 个', adm?.statCount === 8, `实际 ${adm?.statCount}`)
    check('三个 Tab 存在', adm?.tabCount === 3, `实际 ${adm?.tabCount}`)
    check('规则表 2 行', adm?.ruleRows === 2, `实际 ${adm?.ruleRows}`)
    check('规则含注册与首单', (adm?.ruleKeys || []).join('|').includes('好友') === true, JSON.stringify(adm?.ruleKeys))
    check('统计含发放总额与已扣回', adm?.hasMoneyCol === true && adm?.hasRevokeCol === true)
    await shot(adminPage, 'admin-invite-rules.png')

    // 切到邀请关系
    await adminPage.js(`(() => {
      const b = [...document.querySelectorAll('.tab')].find(x => x.textContent.includes('邀请关系'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(1200)
    const relTab = await adminPage.js(`(() => ({
      rows: document.querySelectorAll('.tbl tbody tr').length,
      hasRevokeBtn: [...document.querySelectorAll('button')].some(b => b.textContent.includes('违规回退')),
      hasManual: document.body.innerText.includes('补绑')
    }))()`)
    check('关系表有数据', relTab?.rows >= 4, `实际 ${relTab?.rows}`)
    check('存在违规回退入口', relTab?.hasRevokeBtn === true)
    check('补绑来源可见', relTab?.hasManual === true)
    await shot(adminPage, 'admin-invite-relations.png')

    // 切到奖励明细
    await adminPage.js(`(() => {
      const b = [...document.querySelectorAll('.tab')].find(x => x.textContent.includes('奖励明细'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(1200)
    const rewTab = await adminPage.js(`(() => ({
      rows: document.querySelectorAll('.tbl tbody tr').length,
      hasSkip: document.body.innerText.includes('已跳过'),
      hasRevoked: document.body.innerText.includes('已回退')
    }))()`)
    check('奖励明细有数据', rewTab?.rows >= 4, `实际 ${rewTab?.rows}`)
    check('明细含已跳过与已回退', rewTab?.hasSkip === true && rewTab?.hasRevoked === true)
    await shot(adminPage, 'admin-invite-rewards.png')
  } finally {
    try { if (page) page.close() } catch (e) {}
    try { if (adminPage) adminPage.close() } catch (e) {}
    const kill = () => { try { edge.kill() } catch (e) {} }
    kill(); await sleep(700); kill()
    try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }

  console.log(`\n================ 结果：${passed} 通过 / ${failed} 失败 ================`)
  process.exit(failed ? 1 : 0)
}

main().catch((e) => {
  console.error('[UNEXPECTED]', e)
  process.exit(1)
})
