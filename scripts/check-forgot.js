/*
 * 找回账号前端验证（Node.js + CDP，零依赖）
 *
 * 覆盖：
 *  1. 登录页「找回账号」进入 /forgot
 *  2. 手机号 + 获取验证码 → 演示码提示
 *  3. 提交 → 展示脱敏账号（用户名/邮箱/手机号）
 *  4. 重置密码 → 完成态
 *
 * 前置：后端 8090（XG_MOCK_SMS=true）、前端 5173 已启动；demo 手机号 13800001111。
 * 注意：脚本会真实修改 demo 密码为 Test5678，运行后需用 SQL 恢复。
 * 用法：node scripts/check-forgot.js
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = process.env.XG_WEB || 'http://127.0.0.1:5173'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PORT = 9372
const PROFILE = path.join(os.tmpdir(), 'xg-forgot-check-' + process.pid)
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

const setInput = (selector, value) => `(() => {
  const el = document.querySelector('${selector}')
  if (!el) return false
  const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set
  setter.call(el, ${JSON.stringify(value)})
  el.dispatchEvent(new Event('input', { bubbles: true }))
  return true
})()`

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
    await sleep(3000)

    // 从登录页点「找回账号」
    const jumped = await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.trim() === '找回账号')
      if (b) b.click(); return !!b
    })()`)
    await sleep(2200)

    const entry = await page.js(`(() => ({
      hash: location.hash,
      title: document.querySelector('.auth__title')?.textContent?.trim(),
      hasPhone: !!document.querySelector('#fg-phone'),
      hasCode: !!document.querySelector('#fg-code'),
      hasSend: !!document.querySelector('.fg-code__send')
    }))()`)
    check('登录页可跳转到找回页', jumped === true && entry?.hash === '#/forgot', entry?.hash)
    check('标题为「找回账号」', entry?.title === '找回账号', entry?.title)
    check('手机号与验证码输入存在', entry?.hasPhone === true && entry?.hasCode === true)
    check('获取验证码按钮存在', entry?.hasSend === true)

    // 填手机号 → 点发送
    await page.js(setInput('#fg-phone', '13800001111'))
    await sleep(300)
    await page.js(`(() => { const b = document.querySelector('.fg-code__send'); if (b) b.click(); return !!b })()`)
    await sleep(1600)
    const sent = await page.js(`(() => ({
      hint: document.querySelector('.fg-hint')?.textContent?.trim() || '',
      countdown: document.querySelector('.fg-code__send')?.textContent?.trim() || ''
    }))()`)
    check('发送后显示演示验证码', (sent?.hint || '').includes('8888'), sent?.hint)
    check('按钮进入倒计时', /s 后重发/.test(sent?.countdown || ''), sent?.countdown)

    // 填验证码 → 提交
    await page.js(setInput('#fg-code', '8888'))
    await sleep(200)
    await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.trim() === '找回账号')
      if (b) b.click(); return !!b
    })()`)
    await sleep(2000)

    const account = await page.js(`(() => {
      const vals = [...document.querySelectorAll('.fg-account__value')].map(x => x.textContent.trim())
      return {
        title: document.querySelector('.auth__title')?.textContent?.trim(),
        values: vals,
        hasResetBtn: [...document.querySelectorAll('button')].some(b => /重置密码|设置密码/.test(b.textContent)),
        hasBack: [...document.querySelectorAll('button')].some(b => b.textContent.trim() === '返回登录')
      }
    })()`)
    check('进入账号展示步', account?.title === '找到你的账号', account?.title)
    check('用户名脱敏正确（dem***）', (account?.values || []).includes('dem***'), JSON.stringify(account?.values))
    check('邮箱脱敏正确（de***@xingguang.com）', (account?.values || []).includes('de***@xingguang.com'), JSON.stringify(account?.values))
    check('手机号脱敏正确（138****1111）', (account?.values || []).includes('138****1111'), JSON.stringify(account?.values))
    check('提供重置密码入口', account?.hasResetBtn === true)
    check('提供返回登录', account?.hasBack === true)
    await shot(page, 'forgot-account.png')

    // 重置密码
    await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => /重置密码|设置密码/.test(x.textContent))
      if (b) b.click(); return !!b
    })()`)
    await sleep(800)
    const resetForm = await page.js(`(() => ({
      title: document.querySelector('.auth__title')?.textContent?.trim(),
      hasPwd: !!document.querySelector('#fg-pwd'),
      hasConfirm: !!document.querySelector('#fg-confirm')
    }))()`)
    check('进入设置新密码步', resetForm?.title === '设置新密码', resetForm?.title)
    check('新密码与确认输入存在', resetForm?.hasPwd === true && resetForm?.hasConfirm === true)

    // 先试弱密码，应就地报错且不跳走
    await page.js(setInput('#fg-pwd', '123'))
    await page.js(setInput('#fg-confirm', '123'))
    await sleep(200)
    await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.trim() === '保存新密码')
      if (b) b.click(); return !!b
    })()`)
    await sleep(800)
    const weak = await page.js(`(() => ({
      stillReset: document.querySelector('.auth__title')?.textContent?.trim() === '设置新密码',
      err: document.querySelector('.afld__err')?.textContent?.trim() || ''
    }))()`)
    check('弱密码就地拦截', weak?.stillReset === true && (weak?.err || '').length > 0, weak?.err)

    // 正确密码
    await page.js(setInput('#fg-pwd', 'Test5678'))
    await page.js(setInput('#fg-confirm', 'Test5678'))
    await sleep(200)
    await page.js(`(() => {
      const b = [...document.querySelectorAll('button')].find(x => x.textContent.trim() === '保存新密码')
      if (b) b.click(); return !!b
    })()`)
    await sleep(2200)

    const done = await page.js(`(() => ({
      title: document.querySelector('.fg-done__title')?.textContent?.trim(),
      desc: document.querySelector('.fg-done__desc')?.textContent?.trim(),
      hasGoLogin: [...document.querySelectorAll('button')].some(b => b.textContent.trim() === '去登录')
    }))()`)
    check('完成后进入成功态', done?.title === '密码已更新', done?.title)
    check('提示使用新密码登录', (done?.desc || '').includes('新密码'), done?.desc)
    check('提供去登录按钮', done?.hasGoLogin === true)
    await shot(page, 'forgot-done.png')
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
