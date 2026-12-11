/*
 * 后台客服工作台（/admin/cs）验证脚本（Node.js + CDP，零依赖）
 *
 * 覆盖：登录态注入 → 会话列表渲染 → 选中会话消息流 → 人工回复发送 → 截图
 * 前置：后端 8090、运营后台 8081 已启动；admin/123456 可登录；已有至少一条客服会话。
 * 用法：node scripts/check-admin-cs.js
 * 退出码 0=全部通过，1=有失败项。
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = process.env.XG_ADMIN_WEB || 'http://127.0.0.1:8081'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9364
const PROFILE = path.join(os.tmpdir(), 'xg-admin-cs-check-' + process.pid)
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

async function openPage(url) {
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
    width: 1360,
    height: 860,
    deviceScaleFactor: 1,
    mobile: false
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
    '--headless=new',
    `--remote-debugging-port=${PORT}`,
    `--user-data-dir=${PROFILE}`,
    '--no-first-run',
    '--window-size=1360,860',
    'about:blank'
  ], { stdio: 'ignore' })

  let page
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

    page = await openPage(WEB + '/admin/')
    await sleep(1200)

    const login = await page.js(`(async () => {
      const r = await fetch('/api/v1/admin/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: 'admin', password: '123456' })
      }).then(x => x.json())
      if (!r || r.code !== 0) return { ok: false, body: r }
      localStorage.setItem('xg_admin_auth', JSON.stringify({
        token: r.data.token,
        name: r.data.name,
        role: r.data.role,
        roleLabel: r.data.roleLabel
      }))
      return { ok: true, name: r.data.name, role: r.data.role }
    })()`, { await: true })
    check('后台登录注入成功', login && login.ok, JSON.stringify(login))

    // 整页跳转，让 store 从 localStorage 恢复登录态
    await page.js(`location.href = '/admin/cs'`)
    await sleep(3600)

    const home = await page.js(`(() => ({
      path: location.pathname,
      title: document.querySelector('.page-head h2')?.textContent?.trim(),
      sub: document.querySelector('.page-head .sub')?.textContent?.trim(),
      convCount: document.querySelectorAll('.cs-item').length,
      hasChat: !!document.querySelector('.cs-chat'),
      hasReply: !!document.querySelector('.cs-reply'),
      menuActive: [...document.querySelectorAll('aside a, .menu a, nav a')]
        .filter(a => a.className && String(a.className).includes('active'))
        .map(a => a.textContent.trim()).join('|')
    }))()`)
    check('未被踢回登录页', home?.path === '/admin/cs', home?.path)
    check('标题为「客服会话」', home?.title === '客服会话', home?.title)
    check('说明文案正确', (home?.sub || '').includes('客服与帮助'), home?.sub)
    check('会话列表 ≥ 1 条', home?.convCount >= 1, `实际 ${home?.convCount}`)
    check('右侧会话区存在', home?.hasChat === true)
    await shot(page, 'admin-cs-list.png')

    // 选中第一个会话
    const clicked = await page.js(`(() => {
      const b = document.querySelector('.cs-item')
      if (!b) return false
      b.click(); return true
    })()`)
    await sleep(1800)
    const detail = await page.js(`(() => ({
      msgCount: document.querySelectorAll('.cs-msg').length,
      hasReply: !!document.querySelector('.cs-reply'),
      who: document.querySelector('.cs-chat__who b')?.textContent?.trim(),
      status: document.querySelector('.cs-chat__head .tag')?.textContent?.trim(),
      userBubbles: document.querySelectorAll('.cs-msg--user').length,
      agentBubbles: document.querySelectorAll('.cs-msg--agent').length,
      // 打开会话后必须停在底部，否则最新消息在视野外
      scrolledBottom: (() => {
        const el = document.querySelector('.cs-chat__body')
        return el ? el.scrollTop + el.clientHeight >= el.scrollHeight - 8 : false
      })()
    }))()`)
    check('选中会话成功', clicked === true)
    check('消息流 ≥ 5 条', detail?.msgCount >= 5, `实际 ${detail?.msgCount}`)
    check('含用户消息', detail?.userBubbles >= 2, `实际 ${detail?.userBubbles}`)
    check('含客服消息', detail?.agentBubbles >= 1, `实际 ${detail?.agentBubbles}`)
    check('会话状态为进行中', detail?.status === '进行中', detail?.status)
    check('打开后滚动到底部', detail?.scrolledBottom === true, String(detail?.scrolledBottom))
    check('回复框存在', detail?.hasReply === true)
    await shot(page, 'admin-cs-chat.png')

    // 发送人工回复
    const before = detail?.msgCount || 0
    await page.js(`(() => {
      const el = document.querySelector('.cs-reply')
      if (!el) return false
      const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set
      setter.call(el, '后台验证：已收到您的反馈，客服正在跟进处理。')
      el.dispatchEvent(new Event('input', { bubbles: true }))
      return true
    })()`)
    await sleep(400)
    await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.includes('发送回复'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(1800)
    const after = await page.js(`(() => {
      const msgs = [...document.querySelectorAll('.cs-msg__bubble')]
      return {
        count: document.querySelectorAll('.cs-msg').length,
        last: msgs.slice(-1)[0]?.textContent?.trim(),
        replyEmpty: document.querySelector('.cs-reply')?.value === ''
      }
    })()`)
    check('回复后消息 +1', after?.count === before + 1, `前 ${before} 后 ${after?.count}`)
    check('最后一条是刚发的回复', (after?.last || '').includes('后台验证'), after?.last)
    check('发送后清空回复框', after?.replyEmpty === true)
    await shot(page, 'admin-cs-replied.png')
  } finally {
    try { if (page) page.close() } catch (e) {}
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
