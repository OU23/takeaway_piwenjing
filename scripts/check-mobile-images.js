/*
 * 手机端图片加载回归：无头浏览器打开门店页，确认所有 <img> 真实加载成功。
 *
 * 用途：图片直链切内网 IP 后，验证手机尺寸下图片能从新地址渲染
 *       （HTTP 200 不代表 <img> 能加载，必须查 naturalWidth）。
 *
 * 用法：node scripts/check-mobile-images.js [shopId]   默认 104
 * 退出码：0=全部图片加载成功，1=存在加载失败或页面异常
 */
const { spawn } = require('child_process')
const http = require('http')
const os = require('os')
const path = require('path')

const SHOP_ID = process.argv[2] || '104'
const PORT = 9383
const GATEWAY = 'http://127.0.0.1:9000'
const EDGE = process.env.XG_EDGE || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const PROFILE = path.join(os.tmpdir(), 'xg-mobile-img-' + process.pid)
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
  try { require('fs').rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  const edge = spawn(EDGE, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE}`,
    '--no-first-run', '--window-size=375,667', 'about:blank'
  ], { stdio: 'ignore' })
  let result
  try {
    let info
    for (let i = 0; i < 40; i++) {
      try { info = await req('/json/version'); if (info.webSocketDebuggerUrl) break } catch (e) {}
      await sleep(500)
    }
    if (!info || !info.webSocketDebuggerUrl) throw new Error('无头浏览器未就绪')
    const t = await req('/json/new?' + encodeURIComponent(`${GATEWAY}/#/shop/${SHOP_ID}`), 'PUT')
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
    await send('Runtime.enable'); await send('Page.enable')
    await sleep(6000)
    result = JSON.parse(await js(`JSON.stringify((function(){
      var imgs=[].slice.call(document.querySelectorAll('img'));
      var loaded=imgs.filter(function(i){return i.complete && i.naturalWidth>0});
      var broken=imgs.filter(function(i){return i.complete && i.naturalWidth===0}).map(function(i){return i.src});
      return {shopId:'${SHOP_ID}',total:imgs.length,loaded:loaded.length,broken:broken,
        sampleSrc:imgs.length?imgs[0].src:'',shopRendered:document.body.innerText.length>100};
    })())`))
    try { ws.close() } catch (e) {}
  } finally {
    const kill = () => { try { edge.kill() } catch (e) {} }
    kill(); await sleep(600); kill()
    try { require('fs').rmSync(PROFILE, { recursive: true, force: true }) } catch (e) {}
  }
  const pass = result && result.shopRendered && result.total > 0 && result.loaded === result.total && result.broken.length === 0
  console.log(pass ? '[OK] 手机端图片全部加载' : '[FAIL] 手机端图片加载异常', JSON.stringify(result))
  process.exit(pass ? 0 : 1)
}

main().catch(e => { console.error('FATAL', e.message); process.exit(1) })
