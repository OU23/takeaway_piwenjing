/*
 * 首页 N+1 回归：确认首页加载不再逐店请求 /shops/{id}，
 * 热销菜品由 /home 的 shopDishes 一次返回并渲染。
 *
 * 用法：node scripts/check-home-n1.js
 * 退出码：0=全部通过，1=存在失败
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const URL = 'http://127.0.0.1:5173/#/'
const PORT = 9403
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-home-n1-' + process.pid)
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
    if (!info) throw new Error('无头浏览器未就绪')

    const t = await req('/json/new?' + encodeURIComponent('about:blank'), 'PUT')
    const ws = new WebSocket(t.webSocketDebuggerUrl)
    await new Promise(r => ws.onopen = r)
    let n = 0; const pending = new Map(); const apiUrls = []
    ws.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.method === 'Network.requestWillBeSent' && m.params?.request?.url) {
        apiUrls.push(m.params.request.url)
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

    await send('Runtime.enable'); await send('Page.enable'); await send('Network.enable')
    await send('Page.navigate', { url: URL })
    await sleep(5000)

    const detailCalls = apiUrls.filter(u => /\/api\/v1\/shops\/\d+(\?|$)/.test(u))
    const homeCalls = apiUrls.filter(u => u.includes('/api/v1/home'))
    const listCalls = apiUrls.filter(u => /\/api\/v1\/shops(\?|$)/.test(u))
    const ui = JSON.parse(await js(`JSON.stringify((function(){
      return {
        cards:document.querySelectorAll('.rc').length,
        dishStrips:document.querySelectorAll('.rc__dishes').length,
        empty:document.querySelector('.empty__title')?.textContent.trim() || ''
      };
    })())`))

    check('首页聚合接口只请求一次', homeCalls.length === 1, String(homeCalls.length))
    check('门店列表接口只请求一次', listCalls.length === 1, String(listCalls.length))
    check('不再逐店请求详情', detailCalls.length === 0, JSON.stringify(detailCalls.slice(0, 3)))
    check('门店卡片正常渲染', ui.cards === 12, String(ui.cards))
    check('热销菜品由聚合数据渲染', ui.dishStrips > 0 && !ui.empty, JSON.stringify(ui))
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
