/*
 * 登录页「其他登录方式」验证（Node.js + CDP，零依赖）
 *
 * 覆盖：
 *  1. 点击「其他登录方式」打开底部弹层（不再只弹 toast）
 *  2. 弹层含一键体验 / 微信 / Apple 三种方式，后两者标注「待接入」
 *  3. 一键体验登录走真实接口，成功后跳转并写入令牌
 *  4. 点击微信登录给出待接入提示
 *
 * 前置：后端 8090、用户端 5173 已启动；demo/demo1234 可登录。
 * 用法：node scripts/check-login-other.js
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = process.env.XG_WEB || 'http://127.0.0.1:5173'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9368
const PROFILE = path.join(os.tmpdir(), 'xg-login-other-' + process.pid)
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
      expression: expr, returnByValue: true, awaitPromise: !!opts.await
    })
    if (r.result && r.result.exceptionDetails) return { __evalError: r.result.exceptionDetails.text }
    return r.result && r.result.result ? r.result.result.value : undefined
  }
  await send('Runtime.enable')
  await send('Page.enable')
  await send('Network.enable')
  await send('Emulation.setDeviceMetricsOverride', {
    width: 430, height: 940, deviceScaleFactor: 2, mobile: true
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

    page = await openPage(WEB + '/#/login')
    await sleep(3200)

    const base = await page.js(`(() => ({
      hash: location.hash,
      hasOtherBtn: [...document.querySelectorAll('button')].some(b => b.textContent.includes('其他登录方式')),
      sheetOpen: !!document.querySelector('.lp-sheet')
    }))()`)
    check('进入登录页', base?.hash.includes('/login'), base?.hash)
    check('存在「其他登录方式」入口', base?.hasOtherBtn === true)
    check('初始未展开弹层', base?.sheetOpen === false)

    // 点击入口
    const clicked = await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.includes('其他登录方式'))
      if (!b) return false
      b.click(); return true
    })()`)
    await sleep(600)
    const sheet = await page.js(`(() => ({
      open: !!document.querySelector('.lp-sheet'),
      title: document.querySelector('.lp-sheet__title')?.textContent?.trim(),
      options: [...document.querySelectorAll('.lp-oauth')].map(x => ({
        name: x.querySelector('.lp-oauth__name')?.textContent?.trim(),
        desc: x.querySelector('.lp-oauth__desc')?.textContent?.trim(),
        soon: x.querySelector('.lp-oauth__soon')?.textContent?.trim() || ''
      })),
      primary: document.querySelector('.lp-oauth--primary .lp-oauth__name')?.textContent?.trim(),
      hasTip: !!document.querySelector('.lp-sheet__tip'),
      hasClose: !!document.querySelector('.lp-sheet__close'),
      bodyHasToast: document.body.innerText.includes('其他登录方式为演示占位')
    }))()`)
    check('点击后打开弹层', clicked === true && sheet?.open === true, JSON.stringify(sheet?.open))
    check('弹层标题为「其他登录方式」', sheet?.title === '其他登录方式', sheet?.title)
    const names = (sheet?.options || []).map(o => o.name)
    check('四种基础登录方式齐全',
      ['一键体验登录', '微信登录', 'QQ 登录', 'Apple 登录'].every(n => names.includes(n)),
      JSON.stringify(names))
    check('平台渠道已加载（演示授权 + ApiBot）',
      names.includes('演示授权') && names.includes('ApiBot'), JSON.stringify(names))
    check('主推项为一键体验登录', sheet?.primary === '一键体验登录', sheet?.primary)
    check('微信、QQ 与 Apple 均标注待接入', sheet?.options?.filter(o => o.soon === '待接入').length === 3,
      JSON.stringify(sheet?.options))
    check('不再是纯占位提示', sheet?.bodyHasToast === false)
    check('弹层有底部说明与关闭按钮', sheet?.hasTip === true && sheet?.hasClose === true)
    await shot(page, 'login-other-sheet.png')

    // 点击微信 → 待接入提示
    await page.js(`(() => {
      const b = [...document.querySelectorAll('.lp-oauth')].find(x => x.textContent.includes('微信登录'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(600)
    const wechat = await page.js(`(() => ({
      toast: document.body.innerText.includes('微信开放平台'),
      sheetStillOpen: !!document.querySelector('.lp-sheet')
    }))()`)
    check('点击微信给出待接入提示', wechat?.toast === true)
    check('提示后弹层保持打开', wechat?.sheetStillOpen === true)

    // 点击 QQ → 待接入提示
    await page.js(`(() => {
      const b = [...document.querySelectorAll('.lp-oauth')].find(x => x.textContent.includes('QQ 登录'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(600)
    const qq = await page.js(`(() => ({
      toast: document.body.innerText.includes('QQ 互联'),
      sheetStillOpen: !!document.querySelector('.lp-sheet')
    }))()`)
    check('点击 QQ 给出待接入提示', qq?.toast === true)
    check('提示后弹层保持打开（QQ）', qq?.sheetStillOpen === true)

    // 一键体验登录
    const beforeToken = await page.js(`localStorage.getItem('xg_auth_token')`)
    await page.js(`(() => {
      const b = document.querySelector('.lp-oauth--primary')
      if (b) b.click(); return !!b
    })()`)
    await sleep(3200)
    const after = await page.js(`(() => ({
      hash: location.hash,
      hasToken: !!localStorage.getItem('xg_auth_token'),
      sheetOpen: !!document.querySelector('.lp-sheet'),
      nickname: document.querySelector('.mine-head__name')?.textContent?.trim() || ''
    }))()`)
    check('登录前无令牌', !beforeToken, String(beforeToken))
    check('一键体验登录成功并写入令牌', after?.hasToken === true)
    check('登录后跳转到站内页', !after?.hash.includes('/login'), after?.hash)
    check('登录后弹层关闭', after?.sheetOpen === false)
    await shot(page, 'login-other-success.png')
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
