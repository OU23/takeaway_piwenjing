/*
 * 登录页 OAuth 渠道刷新回归：后端配置从「待配置」变为就绪后，
 * 不刷新整页、只关闭再打开「其他登录方式」弹层，ApiBot 应从禁用变可点。
 *
 * 用法：node scripts/check-oauth-providers-refresh.js
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const URL = 'http://127.0.0.1:5173/#/login'
const PORT = 9397
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-oauth-refresh-' + process.pid)
const sleep = ms => new Promise(r => setTimeout(r, ms))
let passed = 0, failed = 0
const check = (name, ok, extra = '') => {
  if (ok) { passed++; console.log(`PASS ${name}`) }
  else { failed++; console.log(`FAIL ${name}${extra ? ' → ' + extra : ''}`) }
}

function req(p, method = 'GET') {
  return new Promise((res, rej) => {
    const r = http.request({ host: '127.0.0.1', port: PORT, path: p, method }, x => {
      let b = ''; x.on('data', c => b += c)
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    }); r.on('error', rej); r.end()
  })
}

async function main() {
  try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', '--window-size=390,844', 'about:blank'
  ], { stdio: 'ignore' })
  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req('/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    const t = await req('/json/new?' + encodeURIComponent('about:blank'), 'PUT')
    const ws = new WebSocket(t.webSocketDebuggerUrl)
    await new Promise(r => ws.onopen = r)
    let n = 0; const pending = new Map()
    let ready = false

    const providersBody = () => Buffer.from(JSON.stringify({
      code: 0, message: 'success',
      data: [
        { key: 'apibot', name: 'ApiBot', ready,
          reason: ready ? '' : '缺少授权参数（授权地址 / token 地址 / 用户信息地址 / clientId / clientSecret）' },
        { key: 'mock', name: '演示授权', ready: true, reason: '' }
      ]
    })).toString('base64')

    ws.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.method === 'Fetch.requestPaused') {
        ws.send(JSON.stringify({
          id: ++n, method: 'Fetch.fulfillRequest',
          params: {
            requestId: m.params.requestId, responseCode: 200,
            responseHeaders: [{ name: 'Content-Type', value: 'application/json; charset=utf-8' }],
            body: providersBody()
          }
        }))
      }
      if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
    }
    const send = (method, params = {}) => new Promise(r => {
      const i = ++n; pending.set(i, r); ws.send(JSON.stringify({ id: i, method, params }))
    })
    const js = async expr => {
      const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true })
      return r.result && r.result.result ? r.result.result.value : undefined
    }
    const openSheet = async () => {
      await js(`(function(){
        var b=[].slice.call(document.querySelectorAll('button')).find(function(x){return x.textContent.includes('其他登录方式')});
        if(b) b.click();
      })()`)
      await sleep(1200)
    }
    const closeSheet = async () => {
      await js(`document.querySelector('.lp-sheet__close')?.click()`)
      await sleep(400)
    }
    const snapshot = async () => JSON.parse(await js(`JSON.stringify((function(){
      var sheet=document.querySelector('.lp-sheet');
      var bot=[].slice.call(document.querySelectorAll('.lp-oauth')).find(function(x){return x.textContent.includes('ApiBot')});
      return {open:!!sheet, text:sheet?sheet.innerText:'', disabled:bot?bot.classList.contains('lp-oauth--disabled'):null};
    })())`))

    await send('Runtime.enable'); await send('Page.enable')
    await send('Fetch.enable', { patterns: [{ urlPattern: '*api/v1/auth/oauth/providers*', requestStage: 'Request' }] })
    await send('Page.navigate', { url: URL })
    await sleep(3500)

    ready = false
    await openSheet()
    const before = await snapshot()
    check('首次打开显示待配置', before.open && before.text.includes('待配置') && before.disabled === true,
      JSON.stringify(before).slice(0, 160))

    await closeSheet()
    ready = true
    await openSheet()
    const after = await snapshot()
    check('重开弹层刷新为已就绪', after.open && !after.text.includes('待配置') && after.disabled === false,
      JSON.stringify(after).slice(0, 160))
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
