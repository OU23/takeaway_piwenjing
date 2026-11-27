/*
 * 启动冒烟：无头浏览器打开用户端首页，确认页面真实渲染（HTTP 200 不代表渲染正常）。
 * 用法：node scripts/tmp-smoke.js [url]   默认 http://127.0.0.1:9000/#/
 * 依赖本机 Edge；退出码 0=渲染正常，1=异常。
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')
const fs = require('fs')

const URL = process.argv[2] || 'http://127.0.0.1:9000/#/'
const PORT = 9381
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-smoke-' + process.pid)
const sleep = ms => new Promise(r => setTimeout(r, ms))

function req(p, method = 'GET') {
  return new Promise((res, rej) => {
    const r = http.request({ host: '127.0.0.1', port: PORT, path: p, method }, x => {
      let b = ''
      x.on('data', c => b += c)
      x.on('end', () => { try { res(JSON.parse(b)) } catch (e) { res(b) } })
    })
    r.on('error', rej); r.end()
  })
}

async function main() {
  try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', '--window-size=430,900', 'about:blank'
  ], { stdio: 'ignore' })
  let result
  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req('/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    if (!info || !info.webSocketDebuggerUrl) throw new Error('无头浏览器未就绪')
    const t = await req('/json/new?' + encodeURIComponent(URL), 'PUT')
    const ws = new WebSocket(t.webSocketDebuggerUrl)
    await new Promise(r => ws.onopen = r)
    let n = 0; const pending = new Map()
    ws.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id) }
    }
    const send = (method, params = {}) => new Promise(r => {
      const i = ++n; pending.set(i, r)
      ws.send(JSON.stringify({ id: i, method, params }))
    })
    const js = async expr => {
      const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true })
      return r.result && r.result.result ? r.result.result.value : undefined
    }
    await send('Runtime.enable'); await send('Page.enable'); await sleep(5500)
    result = {
      title: await js('document.title'),
      bodyLen: await js('document.body.innerText.length'),
      head: await js("document.body.innerText.slice(0, 60).replace(/\\n/g, '|')")
    }
    try { ws.close() } catch (e) {}
  } finally {
    const kill = () => { try { edge.kill() } catch (e) {} }
    kill(); await sleep(600); kill()
    try { fs.rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }
  const pass = result && result.title === '数创星光外卖' && result.bodyLen > 500
  console.log(pass ? '[OK] 首页渲染正常' : '[FAIL] 首页渲染异常', JSON.stringify(result))
  process.exit(pass ? 0 : 1)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
