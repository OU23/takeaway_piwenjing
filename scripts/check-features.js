/*
 * 功能介绍页回归：验证公开可达、8 个模块信息完整、桌面三列/移动单列、
 * 无横向溢出，以及登录页与「我的」菜单两个入口。
 *
 * 用法：node scripts/check-features.js
 * 退出码：0=全部通过，1=存在失败
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const WEB = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8090/api/v1'
const PORT = 9399
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-features-check-' + process.pid)
const sleep = ms => new Promise(r => setTimeout(r, ms))
let passed = 0, failed = 0
const check = (name, ok, extra = '') => {
  if (ok) { passed++; console.log(`PASS ${name}`) }
  else { failed++; console.log(`FAIL ${name}${extra ? ' → ' + extra : ''}`) }
}

function req(port, p, method = 'GET', body = null) {
  return new Promise((res, rej) => {
    const payload = body ? JSON.stringify(body) : null
    const r = http.request({
      host: '127.0.0.1', port, path: p, method,
      headers: payload ? { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(payload) } : {}
    }, x => {
      let b = ''; x.on('data', c => b += c)
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    })
    r.on('error', rej)
    if (payload) r.write(payload)
    r.end()
  })
}

async function main() {
  try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', '--window-size=1440,900', 'about:blank'
  ], { stdio: 'ignore' })

  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req(PORT, '/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    if (!info) throw new Error('无头浏览器未就绪')

    const t = await req(PORT, '/json/new?' + encodeURIComponent('about:blank'), 'PUT')
    const ws = new WebSocket(t.webSocketDebuggerUrl)
    await new Promise(r => ws.onopen = r)
    let n = 0; const pending = new Map()
    ws.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
    }
    const send = (method, params = {}) => new Promise(r => {
      const i = ++n; pending.set(i, r); ws.send(JSON.stringify({ id: i, method, params }))
    })
    const js = async expr => {
      const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true })
      return r.result && r.result.result ? r.result.result.value : undefined
    }
    const navigate = async (url, wait = 2500) => {
      await send('Page.navigate', { url })
      await sleep(wait)
    }
    const snapshot = async () => JSON.parse(await js(`JSON.stringify((function(){
      var grid=document.querySelector('.features-grid');
      return {
        hash:location.hash,
        title:document.title,
        h1:document.querySelector('.features-hero__title')?.textContent.trim() || '',
        cards:document.querySelectorAll('.feature-card').length,
        names:[].slice.call(document.querySelectorAll('.feature-card h3')).map(function(x){return x.textContent.trim()}),
        labelCounts:[].slice.call(document.querySelectorAll('.feature-card')).map(function(c){
          return ['用途说明','适用场景','简要亮点'].filter(function(t){return c.innerText.includes(t)}).length
        }),
        columns:grid?getComputedStyle(grid).gridTemplateColumns.split(' ').length:0,
        overflow:document.documentElement.scrollWidth - innerWidth,
        viewport:innerWidth+'x'+innerHeight
      };
    })())`))

    await send('Runtime.enable'); await send('Page.enable'); await send('Network.enable')

    // 桌面：三列
    await send('Emulation.setDeviceMetricsOverride', { width: 1440, height: 900, deviceScaleFactor: 1, mobile: false })
    await navigate(`${WEB}/#/features`, 3000)
    const desktop = await snapshot()
    check('公开路由可达', desktop.hash === '#/features' && desktop.title === '数创星光外卖', JSON.stringify(desktop).slice(0, 120))
    check('主标题正确', desktop.h1.includes('从点餐到售后'), desktop.h1)
    check('9 个功能模块完整', desktop.cards === 9, String(desktop.cards))
    check('每卡含三类信息', desktop.labelCounts.every(x => x === 3), JSON.stringify(desktop.labelCounts))
    check('桌面三列布局', desktop.columns === 3, String(desktop.columns))
    check('桌面无横向溢出', desktop.overflow <= 1, String(desktop.overflow))
    const shot1 = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    if (shot1.result && shot1.result.data) fs.writeFileSync('D:/外卖/docs/screenshots/features-desktop.png', Buffer.from(shot1.result.data, 'base64'))

    // 移动：单列
    await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true })
    await navigate(`${WEB}/#/features`, 2500)
    const mobile = await snapshot()
    check('移动单列布局', mobile.columns === 1, String(mobile.columns))
    check('移动 9 个模块完整', mobile.cards === 9, String(mobile.cards))
    check('移动无横向溢出', mobile.overflow <= 1, String(mobile.overflow))
    const shot2 = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    if (shot2.result && shot2.result.data) fs.writeFileSync('D:/外卖/docs/screenshots/features-mobile.png', Buffer.from(shot2.result.data, 'base64'))

    // 登录页入口：本地演示身份会让 /auth/me 自动返回 demo 用户，
    // 这里临时阻断该接口，模拟生产环境「未登录」状态，验证 guestOnly 放行。
    await send('Network.setBlockedURLs', { urls: ['*api/v1/auth/me*'] })
    await js('localStorage.clear()')
    await send('Page.reload', { ignoreCache: true })
    await sleep(1800)
    await navigate(`${WEB}/#/login`, 2200)
    const loginDiag = await js(`(function(){
      var btns=[].slice.call(document.querySelectorAll('button')).filter(function(x){return x.textContent.includes('功能介绍')});
      return {hash:location.hash, count:btns.length, texts:btns.map(function(x){return x.textContent.trim()}), token:localStorage.getItem('xg_auth_token')};
    })()`)
    await js(`(function(){
      var b=[].slice.call(document.querySelectorAll('button')).find(function(x){return x.textContent.includes('功能介绍')});
      if(b) b.click();
    })()`)
    await sleep(1000)
    const afterLoginClick = await js('location.hash')
    check('登录页入口可跳转', afterLoginClick === '#/features', JSON.stringify(loginDiag) + ' after=' + afterLoginClick)
    await send('Network.setBlockedURLs', { urls: [] })

    // 我的页入口：注入真实令牌
    const login = await req(8090, '/api/v1/auth/login', 'POST', { account: 'demo', password: 'demo1234' })
    const token = login?.data?.token || ''
    check('获取演示令牌', !!token)
    await send('Page.addScriptToEvaluateOnNewDocument', {
      source: `try{localStorage.setItem('xg_auth_token', ${JSON.stringify(token)})}catch(e){}`
    })
    // 当前文档是 hash 跳转，不会重新执行注入脚本；强制刷新后再进我的页
    await send('Page.reload', { ignoreCache: true })
    await sleep(2200)
    await navigate(`${WEB}/#/mine`, 2500)
    const clicked = await js(`(function(){
      var r=[].slice.call(document.querySelectorAll('.list-row')).find(function(x){return x.textContent.includes('功能介绍')});
      if(!r) return false; r.click(); return true;
    })()`)
    await sleep(800)
    check('我的页入口存在', clicked === true)
    check('我的页入口可跳转', (await js('location.hash')) === '#/features')

    try { ws.close() } catch (e) {}
  } finally {
    const kill = () => { try { edge.kill() } catch (e) {} }
    kill(); await sleep(600); kill()
    try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }

  console.log(`结果：${passed}/${passed + failed} 通过`)
  process.exit(failed ? 1 : 0)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
