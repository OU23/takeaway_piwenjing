/*
 * 第三方登录端到端验证（Node.js + CDP，零依赖）
 *
 * 覆盖：
 *  1. 登录页「其他登录方式」弹层出现「平台账号登录」区
 *  2. 渠道来自后端配置：mock 可用、apibot 显示「待配置」
 *  3. 点击 mock 渠道 → 整页跳转授权 → 回调 → 前端换令牌 → 进入站内
 *  4. 登录后昵称来自第三方资料
 *  5. 直接访问回调页带伪造 ticket → 显示错误态
 *
 * 前置：后端 8090（mock provider 启用）、前端 5173 已启动。
 * 用法：node scripts/check-oauth-login.js
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = process.env.XG_WEB || 'http://127.0.0.1:5173'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9370
const PROFILE = path.join(os.tmpdir(), 'xg-oauth-check-' + process.pid)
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

    // 打开其他登录方式
    await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.includes('其他登录方式'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(900)

    const sheet = await page.js(`(() => {
      const items = [...document.querySelectorAll('.lp-oauth')].map(x => ({
        name: x.querySelector('.lp-oauth__name')?.textContent?.trim(),
        desc: x.querySelector('.lp-oauth__desc')?.textContent?.trim() || '',
        soon: x.querySelector('.lp-oauth__soon')?.textContent?.trim() || '',
        disabled: x.classList.contains('lp-oauth--disabled')
      }))
      return {
        open: !!document.querySelector('.lp-sheet'),
        hasSection: !!document.querySelector('.lp-sheet__section'),
        sectionText: document.querySelector('.lp-sheet__section')?.textContent?.trim(),
        items
      }
    })()`)
    check('弹层已打开', sheet?.open === true)
    check('存在「平台账号登录」分区', sheet?.hasSection === true && sheet?.sectionText === '平台账号登录', sheet?.sectionText)
    const mockItem = (sheet?.items || []).find(i => i.name === '演示授权')
    const apibotItem = (sheet?.items || []).find(i => i.name === 'ApiBot')
    check('mock 渠道可用', !!mockItem && mockItem.disabled === false && mockItem.soon === '', JSON.stringify(mockItem))
    check('ApiBot 显示待配置', !!apibotItem && apibotItem.soon === '待配置' && apibotItem.disabled === true, JSON.stringify(apibotItem))
    await shot(page, 'login-oauth-providers.png')

    // 点击 mock 渠道 → 整页跳转授权 → 回调 → 换令牌
    await page.js(`(() => {
      const b = [...document.querySelectorAll('.lp-oauth')].find(x => x.textContent.includes('演示授权'))
      if (b) b.click(); return !!b
    })()`)
    await sleep(7000)

    const after = await page.js(`(() => ({
      hash: location.hash,
      hasToken: !!localStorage.getItem('xg_auth_token'),
      nickname: document.querySelector('.mine-head__name')?.textContent?.trim() || '',
      isBackendPage: location.port === '8090'
    }))()`)
    check('登录后写入令牌', after?.hasToken === true)
    check('未停留在后端地址', after?.isBackendPage === false, after?.hash)
    check('跳转到站内页', !after?.hash.includes('login') && !after?.hash.includes('oauth/callback'), after?.hash)
    check('昵称来自第三方资料', after?.nickname === '演示授权用户', after?.nickname)
    await shot(page, 'login-oauth-success.png')

    // 伪造 ticket：应显示错误态而不是白屏
    const badPage = await openPage(WEB + '/#/oauth/callback?ticket=forged.ticket')
    await sleep(3000)
    const bad = await badPage.js(`(() => ({
      hash: location.hash,
      hasError: document.body.innerText.includes('授权登录失败') || document.body.innerText.includes('授权凭证'),
      errorText: document.body.innerText.slice(0, 120)
    }))()`)
    check('伪造 ticket 显示错误态', bad?.hasError === true, bad?.errorText)
    const hasBack = await badPage.js(`[...document.querySelectorAll('button')].some(b => b.textContent.includes('返回登录'))`)
    check('错误态提供返回登录', hasBack === true)
    await shot(badPage, 'login-oauth-error.png')
    badPage.close()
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
